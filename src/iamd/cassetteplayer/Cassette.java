package iamd.cassetteplayer;

import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.Shape;
import java.awt.geom.AffineTransform;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedList;
import java.util.function.Predicate;

import org.jaudiotagger.audio.exceptions.CannotReadException;
import org.jaudiotagger.audio.exceptions.InvalidAudioFrameException;
import org.jaudiotagger.audio.exceptions.ReadOnlyFileException;
import org.jaudiotagger.tag.TagException;

import iamd.cassetteplayer.audio.MP3FilePlayerWrapper;
import iamd.cassetteplayer.audio.MP3FilePlayerWrapper.MP3CachedData;
import iamd.cassetteplayer.model.CassetteDesignDataModel;
import iamd.cassetteplayer.model.CassettePlayerDataModel;
import javazoom.jl.decoder.JavaLayerException;

public class Cassette
{
    public enum Side
    {
        A, B;

        public Side reverse()
        {
            if (this == A)
                return B;
            else
                return A;
        }
    }
    
    final private CassettePlayerDataModel playerDataModel;
    
    final private CassetteDesignDataModel designDataModel = new CassetteDesignDataModel();
    
    final private CassettePainter cassettePainter = new CassettePainter();
    
    final private CassetteSide sides[] = new CassetteSide[2];

    private Side currentSide = Side.A;
    
    public Cassette(CassettePlayerDataModel playerDataModel, File ... audioFiles) throws FileNotFoundException, IOException, JavaLayerException, CannotReadException, TagException, ReadOnlyFileException, InvalidAudioFrameException
    {        
        this.playerDataModel = playerDataModel;
        
        LinkedList<File> audioFilesList = new LinkedList<File>(Arrays.asList(audioFiles));
        
        CassetteSide sideA = this.sides[Side.A.ordinal()] = new CassetteSide(Side.A);
        CassetteSide sideB = this.sides[Side.B.ordinal()] = new CassetteSide(Side.B);

        // Fork: the sides are balanced by playing time, not by the number of frames (see initialize)
        while (!audioFilesList.isEmpty())
        {
            if (sideA.getDurationSeconds() <= sideB.getDurationSeconds())
                sideA.getAudioPlayers().add(MP3FilePlayerWrapper.createFromFile(playerDataModel, audioFilesList.removeFirst()));
            else
                sideB.getAudioPlayers().add(0, MP3FilePlayerWrapper.createFromFile(playerDataModel, audioFilesList.removeLast()));
        }
        
        this.initialize();
    }

    public Cassette(CassettePlayerDataModel playerDataModel, ArrayList<MP3CachedData> audioFilesA, ArrayList<MP3CachedData> audioFilesB) throws FileNotFoundException, IOException, JavaLayerException, CannotReadException, TagException, ReadOnlyFileException, InvalidAudioFrameException
    {        
        this.playerDataModel = playerDataModel;
        
        CassetteSide sideA = this.sides[Side.A.ordinal()] = new CassetteSide(Side.A);
        CassetteSide sideB = this.sides[Side.B.ordinal()] = new CassetteSide(Side.B);

        for (MP3CachedData file : audioFilesA)
            sideA.getAudioPlayers().add(MP3FilePlayerWrapper.createFromFile(playerDataModel, file));

        for (MP3CachedData file : audioFilesB)
            sideB.getAudioPlayers().add(MP3FilePlayerWrapper.createFromFile(playerDataModel, file));

        this.initialize();
    }

    /** Fork: a cassette whose two sides are given, as from two playlists. */
    static public Cassette createFromSides(CassettePlayerDataModel playerDataModel, String name, java.util.List<File> sideA, java.util.List<File> sideB)
            throws FileNotFoundException, IOException, JavaLayerException, CannotReadException, TagException, ReadOnlyFileException, InvalidAudioFrameException
    {
        ArrayList<MP3CachedData> tracksA = new ArrayList<>(), tracksB = new ArrayList<>();

        for (File file : sideA)
            tracksA.add(MP3FilePlayerWrapper.readFile(playerDataModel, file));

        for (File file : sideB)
            tracksB.add(MP3FilePlayerWrapper.readFile(playerDataModel, file));

        Cassette cassette = new Cassette(playerDataModel, tracksA, tracksB);

        cassette.getCassetteSide(Side.A).setHeaderLine(name);
        cassette.getCassetteSide(Side.B).setHeaderLine(name);

        return cassette;
    }

    void initialize() throws IOException, JavaLayerException, CannotReadException, TagException, ReadOnlyFileException, InvalidAudioFrameException
    {
        CassetteSide sideA = this.getCassetteSide(Side.A);
        CassetteSide sideB = this.getCassetteSide(Side.B);

        Predicate<MP3FilePlayerWrapper> noiseSelector = new Predicate<MP3FilePlayerWrapper>()
        {
            @Override
            public boolean test(MP3FilePlayerWrapper t)
            {
                return t.file == null;
            }
        };
        
        sideA.getAudioPlayers().removeIf(noiseSelector);
        sideB.getAudioPlayers().removeIf(noiseSelector);
        
        // Fork: a tape is as long on one side as on the other, in time. The original made both sides
        // the same number of frames, which is the same time only while every track has frames of the same
        // length. With Opus (24 ms a frame) next to MP3 (26 ms) the sides differed by up to minutes.
        // The shorter side is filled with blank tape up to the length of the longer one, to the frame.
        // A blank cassette has the length that is printed on it, as long as what is recorded on it fits.
        double sideSeconds = Math.max(Math.max(sideA.getDurationSeconds(), sideB.getDurationSeconds()), this.tapeMinutes * 30.);

        for (CassetteSide side : new CassetteSide[] { sideA, sideB })
        {
            int blankFrames = (int) Math.round((sideSeconds - side.getDurationSeconds()) / BLANK_FRAME_SECONDS);

            while (blankFrames > 0)
            {
                MP3FilePlayerWrapper blank = MP3FilePlayerWrapper.createNoise(this.playerDataModel, blankFrames);

                if (blank.getTotalFrameCount() <= 0)
                    break;

                side.getAudioPlayers().add(blank);
                blankFrames -= blank.getTotalFrameCount();
            }
        }
        
        sideA.initialize();
        sideB.initialize();
    }

    /** Fork: the lengths a blank cassette is sold in, in minutes for both sides together. */
    static final public int[] TAPE_LENGTHS = { 46, 60, 90, 120 };

    /** Fork: minutes of tape on both sides together, as printed on a blank cassette (60 for a C60). 0: as long as its tracks. */
    private int tapeMinutes = 0;

    /**
     * Fork: a blank cassette, for recording. Both sides are blank tape of half the length, and it stays
     * that long while what is recorded on a side fits. Its name is its length, "C60".
     */
    static public Cassette createBlank(CassettePlayerDataModel playerDataModel, int minutes)
            throws FileNotFoundException, IOException, JavaLayerException, CannotReadException, TagException, ReadOnlyFileException, InvalidAudioFrameException
    {
        if (minutes <= 0)
            throw new IllegalArgumentException("A blank cassette needs a length: " + minutes);

        Cassette cassette = new Cassette(playerDataModel, new ArrayList<MP3CachedData>(), new ArrayList<MP3CachedData>());

        cassette.setTapeMinutes(minutes);

        for (Side side : Side.values())
            cassette.getCassetteSide(side).setPrintedText("C" + minutes, "");

        return cassette;
    }

    public int getTapeMinutes()
    {
        return this.tapeMinutes;
    }

    /** Fork: sets the length of the tape, see createBlank. What is written on the cassette is printed anew. */
    public void setTapeMinutes(int minutes) throws IOException, JavaLayerException, CannotReadException, TagException, ReadOnlyFileException, InvalidAudioFrameException
    {
        this.tapeMinutes = Math.max(0, minutes);

        this.initialize();
    }

    /** Fork: length of a frame of the blank tape (MP3 at 44.1 kHz). */
    static final private double BLANK_FRAME_SECONDS = 1152. / 44100;

    /** Fork: the numbers of the NFC cards that play this cassette, see CardDeck. */
    final private java.util.TreeSet<String> cards = new java.util.TreeSet<String>();

    public java.util.Set<String> getCards()
    {
        return this.cards;
    }

    public CassetteSide getCassetteSide(Side side)
    {
        return this.sides[side.ordinal()];
    }
    
    public Side getCurrentSide()
    {
        return this.currentSide;
    }
    
    public CassetteSide getCurrentCassetteSide()
    {
        return this.getCassetteSide(this.currentSide);
    }
    
    public int getTotalFrameCount()
    {
        return this.getCurrentCassetteSide().getTotalFrameCount();
    }

    public int getCurrentFrame()
    {
        return this.getCurrentCassetteSide().getCurrentFrame();
    }

    public boolean ffwd() throws JavaLayerException, IOException, InterruptedException
    {
        return this.getCurrentCassetteSide().ffwd();
    }

    public boolean rwnd() throws IOException, InterruptedException
    {
        return this.getCurrentCassetteSide().rwnd();
    }

    public boolean play() throws IOException, JavaLayerException
    {
        return this.getCurrentCassetteSide().play();
    }

    public void stop() throws IOException, InterruptedException
    {
        this.getCurrentCassetteSide().stop();
    }

    public void setCurrentFrame(int frame) throws IOException, InterruptedException
    {
        this.getCurrentCassetteSide().setCurrentFrame(frame);
    }

    public double getProgress()
    {
        int total = this.getTotalFrameCount();

        // a cassette without anything on it: 0, not 0/0 (which the library file cannot store)
        return total > 0 ? 1. * this.getCurrentFrame() / total : 0;
    }

    public void setProgress(double progress) throws IOException, InterruptedException
    {
        int frame = (int) Math.round(progress * this.getTotalFrameCount());
        
        if (frame < 0)
            frame = 0;
        
        if (frame >= this.getTotalFrameCount())
            frame = this.getTotalFrameCount();
        
        this.setCurrentFrame(frame);
    }

    public void setCurrentSide(Side side) throws IOException, InterruptedException
    {
        if (this.currentSide != side)
            reverse();
    }

    public void reverse() throws IOException, InterruptedException
    {
        // Fork: turning the cassette keeps the place on the tape, in time (see initialize)
        double played = this.getCurrentCassetteSide().getPositionSeconds();

        this.currentSide = this.currentSide.reverse();

        CassetteSide side = this.getCurrentCassetteSide();

        this.setCurrentFrame(side.getFrameAtSeconds(side.getDurationSeconds() - played));
    }

    public CassetteDesignDataModel getDesignDataModel()
    {
        return this.designDataModel;
    }

    /** Fork: the part of the last picture that changes while the tape runs, see CassettePainter. */
    /** Fork: the two parts of it where the reels turn, see CassettePainter. */
    public java.awt.Rectangle[] getMovingParts()
    {
        return this.cassettePainter.getMovingParts();
    }

    public java.awt.Rectangle getMovingBounds()
    {
        return this.cassettePainter.getMovingBounds();
    }

    public Shape paint(Graphics2D g2, Dimension size, AffineTransform tx2, Side side, int rotation)
    {
        return this.cassettePainter.paintCassette(g2, size, tx2, this.designDataModel, 
                this.getCassetteSide(side), (int) Math.round(this.getCurrentCassetteSide().getPositionSeconds() * 100),
                Math.max(1, (int) Math.round(this.getCurrentCassetteSide().getDurationSeconds() * 100)), rotation);
    }

    /** Fork: what {@link #paint} needs is made ready, see CassettePainter. Can run beside that of other cassettes. */
    public void prepare(AffineTransform tx2, Side side, int rotation)
    {
        this.cassettePainter.prepare(tx2, this.designDataModel,
                this.getCassetteSide(side), (int) Math.round(this.getCurrentCassetteSide().getPositionSeconds() * 100),
                Math.max(1, (int) Math.round(this.getCurrentCassetteSide().getDurationSeconds() * 100)), rotation);
    }

    public void invalidateCache()
    {
        this.cassettePainter.invalidateCache();
    }

    /**
     * Fork: gives the cassette these tracks in this order. What is written on it stays, except where it was only the
     * list of its tracks; the tape stands where it stood, or at its end if it is shorter now.
     */
    public void arrange(java.util.List<MP3FilePlayerWrapper> tracksA, java.util.List<MP3FilePlayerWrapper> tracksB) throws IOException, JavaLayerException, CannotReadException, TagException, ReadOnlyFileException, InvalidAudioFrameException, InterruptedException
    {
        this.stop();

        CassetteSide[] sides = { this.getCassetteSide(Side.A), this.getCassetteSide(Side.B) };
        String[] headers = new String[2], bodies = new String[2];
        double position = this.getCurrentCassetteSide().getPositionSeconds();

        for (int i = 0; i < 2; i ++)
        {
            headers[i] = sides[i].getHeaderLine();
            bodies[i] = sides[i].getBodyText();
            sides[i].autoWritePrintedText();

            if (java.util.Objects.equals(headers[i], sides[i].getHeaderLine()))
                headers[i] = null;

            // null: to be written anew from the tracks. An empty text was emptied on purpose.
            if (java.util.Objects.equals(bodies[i], sides[i].getBodyText()))
                bodies[i] = null;
            else if (bodies[i] == null)
                bodies[i] = "";
        }

        sides[0].getAudioPlayers().clear();
        sides[0].getAudioPlayers().addAll(tracksA);
        sides[1].getAudioPlayers().clear();
        sides[1].getAudioPlayers().addAll(tracksB);

        // the place on the tape is counted anew below
        for (CassetteSide side : sides)
            side.setCurrentFrame(0);

        this.initialize();

        for (int i = 0; i < 2; i ++)
            sides[i].setPrintedText(headers[i] != null ? headers[i] : sides[i].getHeaderLine(), bodies[i] != null ? bodies[i] : sides[i].getBodyText());

        this.setCurrentFrame(this.getCurrentCassetteSide().getFrameAtSeconds(Math.min(position, this.getCurrentCassetteSide().getDurationSeconds())));
        this.invalidateCache();
    }

    /** Fork: a track for this cassette, of a file that was read already. */
    public MP3FilePlayerWrapper createTrack(MP3CachedData file) throws IOException, JavaLayerException, CannotReadException, TagException, ReadOnlyFileException, InvalidAudioFrameException
    {
        return MP3FilePlayerWrapper.createFromFile(this.playerDataModel, file);
    }

    /**
     * Fork: puts other files in the place of tracks (old file to new file), for music that was moved or
     * converted. What is written on the cassette and where the tape stands (in time) stay. Returns how many
     * tracks changed.
     */
    public int relocate(java.util.Map<File, File> moved) throws IOException, JavaLayerException, CannotReadException, TagException, ReadOnlyFileException, InvalidAudioFrameException, InterruptedException
    {
        int changed = 0;

        for (Side side : Side.values())
        {
            for (MP3FilePlayerWrapper track : this.getCassetteSide(side).getAudioPlayers())
            {
                if (track.file != null && moved.get(track.file) != null)
                    changed ++;
            }
        }

        if (changed == 0)
            return 0;

        this.stop();

        CassetteSide[] sides = { this.getCassetteSide(Side.A), this.getCassetteSide(Side.B) };
        String[] headers = { sides[0].getHeaderLine(), sides[1].getHeaderLine() };
        String[] bodies = { sides[0].getBodyText(), sides[1].getBodyText() };
        double position = this.getCurrentCassetteSide().getPositionSeconds();

        for (CassetteSide side : sides)
        {
            ArrayList<MP3FilePlayerWrapper> tracks = side.getAudioPlayers();

            for (int i = 0; i < tracks.size(); i ++)
            {
                File now = tracks.get(i).file != null ? moved.get(tracks.get(i).file) : null;

                if (now != null)
                    tracks.set(i, MP3FilePlayerWrapper.createFromFile(this.playerDataModel, now));
            }
        }

        this.initialize();

        for (int i = 0; i < 2; i ++)
            sides[i].setPrintedText(headers[i], bodies[i]);

        this.setCurrentFrame(this.getCurrentCassetteSide().getFrameAtSeconds(Math.min(position, this.getCurrentCassetteSide().getDurationSeconds())));
        this.invalidateCache();

        return changed;
    }

    public void addTracks(Side side, File[] files) throws FileNotFoundException, IOException, JavaLayerException, CannotReadException, TagException, ReadOnlyFileException, InvalidAudioFrameException
    {
        ArrayList<MP3FilePlayerWrapper> audioPlayersA = this.getCassetteSide(side).getAudioPlayers();
        
        for (File file : files)
        {
            audioPlayersA.add(MP3FilePlayerWrapper.createFromFile(this.playerDataModel, file));
        }
        
        this.initialize();
    }
}
