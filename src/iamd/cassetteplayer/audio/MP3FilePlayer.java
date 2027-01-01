package iamd.cassetteplayer.audio;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;

import javax.sound.sampled.FloatControl;
import javax.swing.SwingUtilities;

import org.jaudiotagger.audio.AudioFile;
import org.jaudiotagger.audio.AudioFileIO;
import org.jaudiotagger.audio.AudioHeader;
import org.jaudiotagger.audio.exceptions.CannotReadException;
import org.jaudiotagger.audio.exceptions.InvalidAudioFrameException;
import org.jaudiotagger.audio.exceptions.ReadOnlyFileException;
import org.jaudiotagger.tag.FieldKey;
import org.jaudiotagger.tag.Tag;
import org.jaudiotagger.tag.TagException;

import iamd.cassetteplayer.model.CassettePlayerDataModel;
import iamd.ui.ErrorMessage;
import javazoom.jl.decoder.JavaLayerException;

public class MP3FilePlayer implements TrackPlayer
{
    final private ArrayList<Listener> listeners = new ArrayList<Listener>();

    public void addListener(Listener listener)
    {
        this.listeners.add(listener);
    }
    
    final private CassettePlayerDataModel playerDataModel;
    
    final public File file;
    final public String artist, album, title, year;
    final public double frameTime;
    final public String bitrate;
    final public String channels;

    /** Only the blank tape (no file) is kept in memory. A file is read from the disk while it plays. */
    private byte[] mediaContent = null;
    private AudioPlayer player = null;
    private int currentFrame = 0;
    private int frameCount;
    
    private Thread thread;

    public MP3FilePlayer(CassettePlayerDataModel playerDataModel, File file, InputStream fis, double frameTime, int knownFrameCount) throws IOException, JavaLayerException, CannotReadException, TagException, ReadOnlyFileException, InvalidAudioFrameException
    {
        this.playerDataModel = playerDataModel;
        
        // Fork: the number of frames the tags and the size of the file speak for, -1 if unknown
        long expectedFrameCount = -1;

        if (file != null)
        {
            AudioFile f = AudioFileIO.read(file);
            Tag tag = f.getTag();
            this.file = file;
            this.artist = tag.getFirst(FieldKey.ARTIST);
            this.album = tag.getFirst(FieldKey.ALBUM);
            this.title = tag.getFirst(FieldKey.TITLE);
            this.year = tag.getFirst(FieldKey.YEAR);
            
            if (frameTime > 0)
            {
                this.frameTime = frameTime;
                this.bitrate = null;
                this.channels = null;
            }
            else
            {
                AudioHeader ah = f.getAudioHeader();
                
                String bitrate;
                try
                {
                    bitrate = Integer.parseInt(ah.getBitRate()) + " Kbps";
                }
                catch(NumberFormatException e)
                {
                    bitrate = ah.getBitRate();
                }

                this.bitrate = bitrate;
                this.channels = ah.getChannels();
                this.frameTime = ah.getPreciseTrackLength() / ah.getNoOfSamples();

                if (ah.getNoOfSamples() != null)
                    expectedFrameCount = ah.getNoOfSamples();
            }
        }
        else
        {
            this.file = null;
            this.artist = this.album = this.title = this.year = null;
            this.frameTime = frameTime;
            this.bitrate = null;
            this.channels = null;
        }
            
        // Fork: the blank tape (no file) is the same ten seconds of noise in every piece of every cassette. It
        // used to be read, copied and counted through again for each piece: thousands of times for a library.
        if (file == null && blankContent != null)
        {
            this.mediaContent = blankContent;
            this.frameCount = blankFrameCount;

            return;
        }

        // Fork: a file is counted through as it comes from the disk. It used to be read into memory as a
        // whole and to stay there for as long as the program ran, every track that was ever opened.
        if (file != null)
        {
            // Fork: the library knows the length since the file was counted through for the first time. Reading
            // all of it again took long on a network drive. A file that was replaced meanwhile is counted again.
            if (knownFrameCount > 0 && (expectedFrameCount > 0 && Math.abs(knownFrameCount - expectedFrameCount) <= SAME_LENGTH
                    || MP3Position.endsAfter(file, knownFrameCount)))
            {
                this.frameCount = knownFrameCount;

                return;
            }

            // Fork: a file that is new to the library tells its length at its beginning and its end. Only if that is
            // in doubt all of it is read.
            int countedFrames = MP3Position.count(file);

            if (countedFrames > 0)
            {
                this.frameCount = countedFrames;

                return;
            }

            AudioPlayer audioPlayer = new AudioPlayer(new java.io.BufferedInputStream(fis, 1 << 18), new javazoom.jl.player.NullAudioDevice());

            while (audioPlayer.skipFrame()) { /* Skip frames until the end */ }

            this.frameCount = audioPlayer.getCurrentFrame();

            return;
        }

        byte[] buffer = new byte[1024 * 1024];
        
        try (ByteArrayOutputStream baos = new ByteArrayOutputStream())
        {
            int read = 0;
            
            while ((read = fis.read(buffer)) != -1)
                baos.write(buffer, 0, read);
            
            this.mediaContent = baos.toByteArray();
        }
        
        try (ByteArrayInputStream bais = new ByteArrayInputStream(this.mediaContent))
        {
            // Fork: counting needs no sound device, opening one took a fifth of a second of every start
            AudioPlayer audioPlayer = new AudioPlayer(bais, new javazoom.jl.player.NullAudioDevice());
            
            while (audioPlayer.skipFrame()) { /* Skip frames until the end */ }
            
            this.frameCount = audioPlayer.getCurrentFrame();
        }

        blankFrameCount = this.frameCount;
        blankContent = this.mediaContent;
    }

    /** Fork: so many frames (a quarter of a second) may tags and size differ from the counted length. */
    static final private int SAME_LENGTH = 10;
    /** Fork: fewer frames than this are skipped by reading them, that is as fast as looking for the place. */
    static final private int SHORT_SKIP = 200;

    /**
     * Fork: a player that stands before the given frame. If the place of the frame can be calculated, nothing
     * before it is read, else the file is read up to there as before.
     */
    private AudioPlayer openAt(int frame) throws IOException, JavaLayerException
    {
        long place = this.file != null && frame > SHORT_SKIP ? MP3Position.find(this.file, frame) : MP3Position.NOT_FOUND;

        if (place != MP3Position.NOT_FOUND)
        {
            java.io.FileInputStream file = new java.io.FileInputStream(this.file);

            try
            {
                file.getChannel().position(place);
            }
            catch (IOException e)
            {
                file.close();

                throw e;
            }

            return new AudioPlayer(new java.io.BufferedInputStream(file, 1 << 16), frame);
        }

        AudioPlayer player = new AudioPlayer(this.openStream());

        for (int i = 0; i < frame; i ++)
            player.skipFrame();

        return player;
    }

    private InputStream openStream() throws IOException
    {
        if (this.file == null)
            return new ByteArrayInputStream(this.mediaContent);

        return new java.io.BufferedInputStream(new java.io.FileInputStream(this.file), 1 << 16);
    }

    /** The noise of blank tape, shared by all its pieces. Only read from, never changed. */
    static private volatile byte[] blankContent = null;
    static private volatile int blankFrameCount = 0;

    public boolean play() throws IOException, JavaLayerException
    {
        if (this.currentFrame == this.frameCount)
            return false;
        
        if (this.thread == null)
        {
            this.player = this.openAt(this.currentFrame - 1);
            // Fork: the blank tape (no file) is never levelled
            this.player.levelFile = this.file;
            this.player.gain = Loudness.getFactor(this.file);
            
            final int lastFrame = this.frameCount;

            this.thread = new Thread()
            {
                public void run()
                {
                    // Fork: this thread and its player, to tell later whether the track was stopped
                    // (and maybe started again) in the meantime
                    final Thread self = this;
                    final AudioPlayer player = MP3FilePlayer.this.player;
                    CassettePlayerDataModel.Listener playerDataModelListener = null;
                    
                    try
                    {
                        // Fork: false as soon as the file has no more frames, or the track was stopped
                        boolean more = player.play(1);
                        
                        final FloatControl masterGainControl = more ? player.getControl(FloatControl.Type.MASTER_GAIN) : null;

                        final boolean hasGain = more;

                        playerDataModelListener = new CassettePlayerDataModel.Listener()
                        {
                            @Override
                            public void onMasterGainChanged(int masterGainPercentage)
                            {
                                if (!hasGain)
                                    return;

                                if (masterGainControl == null)
                                {
                                    playerDataModel.setMasterGain(-1);
                                }
                                else
                                {
                                    MasterGain.set(masterGainControl, masterGainPercentage);
                                }
                            }
                        };
                        
                        playerDataModel.addListener(playerDataModelListener);
                        
                        int masterGain = playerDataModel.getMasterGain();
                        
                        if (masterGain != -2)
                        	playerDataModelListener.onMasterGainChanged(masterGain);
                        
                        // Fork: up to the last frame, wherever the track was begun. From its start it used to play one too many.
                        if (more)
                            more = player.play(lastFrame - player.getCurrentFrame());

                        if (more)
                            player.finish();

                        // Fork: the file ended before the length that was told for it. That is the end of the track too,
                        // else the tape would stand still there and never go on.
                        final boolean endOfFile = !more && player.isComplete();

                        player.closeStream();
                        
                        SwingUtilities.invokeLater(new Runnable()
                        {
                            @Override
                            public void run()
                            {
                                // Fork: someone stopped the track in the meantime, and maybe started it
                                // again. This notice of the old run used to stop the new one: the deck showed
                                // PLAY and stood still, and at the end of a side it did not turn.
                                if (MP3FilePlayer.this.thread != self)
                                    return;

                                try
                                {
                                    MP3FilePlayer.this.stop();

                                    if (endOfFile)
                                        MP3FilePlayer.this.currentFrame = MP3FilePlayer.this.frameCount;
                                }
                                catch (IOException | InterruptedException e1)
                                {
                                    ErrorMessage.showErrorMessage(e1);
                                }
                                
                                if (MP3FilePlayer.this.getCurrentFrame() == MP3FilePlayer.this.frameCount)
                                {
                                    for (Listener listener : MP3FilePlayer.this.listeners)
                                        listener.onStop();
                                }
                            }
                        });
                    }
                    catch (RuntimeException e1)
                    {
                        // Stopped in the first moments, while the sound card was being set up: the decoder
                        // then finds its output gone. Not an error. Anything else is one: it is shown and the
                        // track is stopped. Thrown on, it ended this thread and left the deck standing in PLAY.
                        SwingUtilities.invokeLater(new Runnable()
                        {
                            @Override
                            public void run()
                            {
                                if (MP3FilePlayer.this.thread != self)
                                    return;

                                try
                                {
                                    MP3FilePlayer.this.stop();
                                }
                                catch (IOException | InterruptedException | RuntimeException e2)
                                {
                                    // the report of the first failure follows
                                }

                                ErrorMessage.showErrorMessage(e1);
                            }
                        });
                    }
                    catch (JavaLayerException | IOException e1)
                    {
                        SwingUtilities.invokeLater(new Runnable()
                        {
                            @Override
                            public void run()
                            {
                                ErrorMessage.showErrorMessage(e1);
                            }
                        });
                    }
                    finally
                    {
                        if (playerDataModelListener != null)
                            playerDataModel.removeListener(playerDataModelListener);

                        // on every way out: the file is not left open
                        try
                        {
                            player.closeStream();
                        }
                        catch (IOException e)
                        {
                            // it was only read from
                        }
                    }
                }
            };
            
            this.thread.start();
        }
        
        return true;
    }

    public void stop() throws IOException, InterruptedException
    {
        if (this.thread != null)
        {
            this.player.close();
            
            this.thread.join();

            this.currentFrame = this.player.getCurrentFrame();

            this.thread = null;
            
            this.player = null;
        }
    }

    @Override public File getFile()       { return this.file; }
    @Override public String getArtist()   { return this.artist; }
    @Override public String getAlbum()    { return this.album; }
    @Override public String getTitle()    { return this.title; }
    @Override public String getYear()     { return this.year; }
    @Override public String getBitrate()  { return this.bitrate; }
    @Override public String getChannels() { return this.channels; }

    public void setTotalFrameCount(int frameCount)
    {
        this.frameCount = frameCount;
    }
    
    public int getTotalFrameCount()
    {
        return this.frameCount;
    }

    public int getCurrentFrame()
    {
        if (this.thread != null)
            return this.player.getCurrentFrame();
        else
            return this.currentFrame;
    }

    public boolean ffwd() throws JavaLayerException, IOException, InterruptedException
    {
        if (this.thread != null)
            this.stop();
            
        if (this.currentFrame < this.frameCount)
        {
            this.currentFrame ++;
            return true;
        }
        
        return false;
    }

    public boolean rwnd() throws IOException, InterruptedException
    {
        if (this.thread != null)
            this.stop();
            
        if (this.currentFrame > 0)
        {
            this.currentFrame --;
            return true;
        }
        
        return false;
    }

    public void setCurrentFrame(int frame) throws IOException, InterruptedException
    {
        if (this.thread != null)
            this.stop();
            
        this.currentFrame = frame;
    }
    
    public double getTrackLength()
    {
        return this.getTotalFrameCount() * this.frameTime;
    }

    public String getTrackLengthAsString()
    {
        return MP3FilePlayer.getTrackLengthAsString(this.getTrackLength());
    }
    
    static public String getTrackLengthAsString(double trackLengthDbl)
    {
        int trackLength = (int) Math.round(trackLengthDbl);

        int durationSec = trackLength % 60;
        int durationMin = trackLength / 60;
        
        if (durationMin >= 60)
        {
            int durationHour = durationMin / 60;

            durationMin %= 60;

            return String.format("%d:%02d:%02d", durationHour, durationMin, durationSec);
        }
        else
            return String.format("%d:%02d", durationMin, durationSec);
    }
}