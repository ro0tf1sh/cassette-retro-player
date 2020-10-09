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
import org.jaudiotagger.audio.exceptions.CannotReadException;
import org.jaudiotagger.audio.exceptions.InvalidAudioFrameException;
import org.jaudiotagger.audio.exceptions.ReadOnlyFileException;
import org.jaudiotagger.tag.TagException;

import iamd.cassetteplayer.audio.MP3FilePlayer;
import iamd.cassetteplayer.model.CassetteDesignDataModel;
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
    
    final private CassetteDesignDataModel designDataModel = new CassetteDesignDataModel();
    
    final private CassettePainter cassettePainter = new CassettePainter();
    
    final private CassetteSide sides[] = new CassetteSide[2];

    private Side currentSide = Side.A;
    
    public Cassette(File ... audioFiles) throws FileNotFoundException, IOException, JavaLayerException, CannotReadException, TagException, ReadOnlyFileException, InvalidAudioFrameException
    {        
        LinkedList<File> audioFilesList = new LinkedList<File>(Arrays.asList(audioFiles));
        
        CassetteSide sideA = this.sides[Side.A.ordinal()] = new CassetteSide(Side.A);
        CassetteSide sideB = this.sides[Side.B.ordinal()] = new CassetteSide(Side.B);

        int sideASideBFrameDiff = sideA.getTotalFrameCount() - sideB.getTotalFrameCount();
        
        while (!audioFilesList.isEmpty())
        {
            if (sideASideBFrameDiff <= 0)
                sideA.getAudioPlayers().add(MP3FilePlayer.createFromFile(audioFilesList.removeFirst()));
            else
                sideB.getAudioPlayers().add(0, MP3FilePlayer.createFromFile(audioFilesList.removeLast()));
            
            sideASideBFrameDiff = sideA.getTotalFrameCount() - sideB.getTotalFrameCount();
        }
        
        this.initialize();
    }

    public Cassette(ArrayList<File> audioFilesA, ArrayList<File> audioFilesB) throws FileNotFoundException, IOException, JavaLayerException, CannotReadException, TagException, ReadOnlyFileException, InvalidAudioFrameException
    {        
        CassetteSide sideA = this.sides[Side.A.ordinal()] = new CassetteSide(Side.A);
        CassetteSide sideB = this.sides[Side.B.ordinal()] = new CassetteSide(Side.B);

        for (File file : audioFilesA)
            sideA.getAudioPlayers().add(MP3FilePlayer.createFromFile(file));

        for (File file : audioFilesB)
            sideB.getAudioPlayers().add(MP3FilePlayer.createFromFile(file));

        this.initialize();
    }
    
    void initialize() throws IOException, JavaLayerException, CannotReadException, TagException, ReadOnlyFileException, InvalidAudioFrameException
    {
        CassetteSide sideA = this.getCassetteSide(Side.A);
        CassetteSide sideB = this.getCassetteSide(Side.B);

        int sideASideBFrameDiff = sideA.getTotalFrameCount() - sideB.getTotalFrameCount();
        
        while (sideASideBFrameDiff < 0)
        {
            sideA.getAudioPlayers().add(MP3FilePlayer.createNoise(-sideASideBFrameDiff));
            
            sideASideBFrameDiff = sideA.getTotalFrameCount() - sideB.getTotalFrameCount();
        }
        
        while (sideASideBFrameDiff > 0)
        {
            sideB.getAudioPlayers().add(MP3FilePlayer.createNoise(sideASideBFrameDiff));
            
            sideASideBFrameDiff = sideA.getTotalFrameCount() - sideB.getTotalFrameCount();
        }
        
        sideA.initialize();
        sideB.initialize();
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

    public void debug()
    {
        this.getCurrentCassetteSide().debug();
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
        return 1. * this.getCurrentFrame() / this.getTotalFrameCount();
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
        int currentFrame = this.getCurrentFrame();
        
        this.currentSide = this.currentSide.reverse();

        this.setCurrentFrame(this.getTotalFrameCount() - currentFrame);
    }

    public CassetteDesignDataModel getDesignDataModel()
    {
        return this.designDataModel;
    }

    public Shape paint(Graphics2D g2, Dimension size, AffineTransform tx2, Side side, int rotation)
    {
        return this.cassettePainter.paintCassette(g2, size, tx2, this.designDataModel, 
                this.getCassetteSide(side), this.getCurrentFrame(), this.getTotalFrameCount(), rotation);
    }

    public void invalidateCache()
    {
        this.cassettePainter.invalidateCache();
    }
}
