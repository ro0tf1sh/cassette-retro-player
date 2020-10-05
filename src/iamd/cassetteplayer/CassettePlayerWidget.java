package iamd.cassetteplayer;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.geom.AffineTransform;
import java.awt.geom.Rectangle2D;
import java.util.ArrayList;

import javax.swing.Timer;

import iamd.cassetteplayer.CassettePlayerDataModel.Status;
import iamd.ui.GraphicsPanel;

@SuppressWarnings("serial")
public class CassettePlayerWidget extends GraphicsPanel
{
    public interface Listener
    {
        public void autoStop();
    }
    
    final private ArrayList<Listener> listeners = new ArrayList<Listener>();

    public void addListener(Listener listener)
    {
        this.listeners.add(listener);
    }


    private int rotation;
    
    final private CassetteLibraryDataModel libraryDataModel;
    
    final private CassettePlayerDataModel cassettePlayerDataModel;

    private CassettePainter cassettePainter;
    
    public CassettePlayerWidget(CassetteLibraryDataModel libraryDataModel, CassettePlayerDataModel cassettePlayerDataModel)
    {
        super(PanelMovement.NO, Reverse.NO);
        
        this.libraryDataModel = libraryDataModel;
        
        this.cassettePlayerDataModel = cassettePlayerDataModel;
        
        this.addComponentListener(new ComponentAdapter()
        {
            @Override
            public void componentShown(ComponentEvent e)
            {
                this.componentResized(e);
            }
            
            @Override
            public void componentResized(ComponentEvent e)
            {
                CassettePlayerWidget.this.initializeBoundingBox(
                        new Rectangle2D.Double(0, 0, 
                                CassettePainter.CASSETTE_IMAGE_SIZE.width, 
                                CassettePainter.CASSETTE_IMAGE_SIZE.height));

                if (CassettePlayerWidget.this.cassettePainter != null)
                    CassettePlayerWidget.this.cassettePainter.invalidateCache();
            }
        });
        
        Timer timer = new Timer(30, new ActionListener()
        {
            @Override
            public void actionPerformed(ActionEvent e)
            {
                CassettePlayerWidget.this.tick();
            }
        });
        
        timer.setRepeats(true);
        timer.start();
    }
    
    public void setCassete(Cassette cassette)
    {
        if (this.cassettePainter != null)
            this.cassettePainter.invalidateCache();
        
        if (cassette == null)
        {
            this.cassettePainter = null;
        }
        else
        {
            this.cassettePainter = cassette.getCassettePainter();
        
            this.cassettePainter.invalidateCache();
        }
    }
    
    protected void tick()
    {
        Cassette currentCassette = this.libraryDataModel.getCurrentCassette();
        
        if (currentCassette != null)
        {
            int currentFrame = currentCassette.getCurrentFrame();
            
            int frameCount = currentCassette.getTotalFrameCount();
            
            Status status = this.cassettePlayerDataModel.getStatus();
            
            double factor = 0;
            
            if (status == Status.PLAY)
                factor = 1;
            
            if (status == Status.RWND)
                factor = -2.5;
    
            if (status == Status.FFWD)
                factor = 2.5;
    
            if (currentFrame == frameCount && factor > 0)
            {
                for (Listener listener : listeners)
                    listener.autoStop();
    
                factor = 0;
            }
            
            if (currentFrame == 0 && factor < 0)
            {
                for (Listener listener : listeners)
                    listener.autoStop();
    
                factor = 0;
            }
            
            this.rotation += factor;
            
            repaint();
        }
    }

    @Override
    protected void paint(Graphics2D g2, AffineTransform tx2, Dimension size)
    {
        g2.setColor(Color.pink);
        g2.fillRect(0, 0, size.width, size.height);
        
        int currentFrame = this.libraryDataModel.getCurrentCassette().getCurrentFrame();
        int frameCount = this.libraryDataModel.getCurrentCassette().getTotalFrameCount();
        
        if (this.cassettePainter != null)
            this.cassettePainter.paintCassette(g2, getSize(), tx2, currentFrame, frameCount, this.rotation);
    }
}
