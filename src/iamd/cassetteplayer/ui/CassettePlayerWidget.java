package iamd.cassetteplayer.ui;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.awt.event.MouseWheelListener;
import java.awt.geom.AffineTransform;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.ArrayList;

import javax.imageio.ImageIO;
import javax.swing.Timer;
import iamd.cassetteplayer.Cassette;
import iamd.cassetteplayer.model.CassetteLibraryDataModel;
import iamd.cassetteplayer.model.CassettePlayerDataModel;
import iamd.cassetteplayer.model.CassettePlayerDataModel.Status;
import iamd.cassetteplayer.CassettePainter;
import iamd.cassetteplayer.Main;
import iamd.ui.GraphicsPanel;

@SuppressWarnings("serial")
public class CassettePlayerWidget extends GraphicsPanel
{
    public interface Listener
    {
        public void autoStop();
        
        public void onCassetteClicked(MouseEvent e);
    }
    
    final private ArrayList<Listener> listeners = new ArrayList<Listener>();

    public void addListener(Listener listener)
    {
        this.listeners.add(listener);
    }

    /** Steps the reels have turned. Winding is 2.5 steps at a time, which a whole number cut to 2 and 3. */
    private double rotation;
    private java.util.function.BooleanSupplier recording = null;

    /** Fork: tells whether a take is being recorded, the reels turn then. */
    public void setRecording(java.util.function.BooleanSupplier recording) { this.recording = recording; }

    /** For tests: how far the reels have turned. */
    public double getRotation() { return this.rotation; }


    // Fork: the case with the track list lies on top of the deck
    private boolean caseShown = false;

    public boolean isCaseShown()
    {
        return this.caseShown;
    }

    public void setCaseShown(boolean caseShown)
    {
        this.caseShown = caseShown;

        this.repaint();
    }
    
    final private CassetteLibraryDataModel libraryDataModel;
    
    final private CassettePlayerDataModel cassettePlayerDataModel;

    final public CassettePlayerSliderWidget masterGainWidget;
    
    public CassettePlayerWidget(CassetteLibraryDataModel libraryDataModel, CassettePlayerDataModel cassettePlayerDataModel) throws IOException
    {
        super(PanelMovement.NO, Reverse.NO);
        
        this.setLayout(new BorderLayout());
        
        this.libraryDataModel = libraryDataModel;
        
        this.cassettePlayerDataModel = cassettePlayerDataModel;

        BufferedImage volumeIcon = ImageIO.read(Main.class.getResourceAsStream("buttons/volume.png"));
        
        this.masterGainWidget = new CassettePlayerSliderWidget(volumeIcon);
        
        this.add(this.masterGainWidget, BorderLayout.NORTH);
        
        this.masterGainWidget.setVisible(false);
        
        this.addMouseWheelListener(new MouseWheelListener()
        {
            Timer timer = new Timer(3000, new ActionListener()
            {
                @Override
                public void actionPerformed(ActionEvent e)
                {
                    masterGainWidget.setVisible(false);
                }
            });
            
            {
                timer.setRepeats(false);
            }
            
            @Override
            public void mouseWheelMoved(MouseWheelEvent e)
            {
                masterGainWidget.setVisible(true);
                
                masterGainWidget.slider.setValue(
                		masterGainWidget.slider.getValue() - (int) (2 * e.getPreciseWheelRotation()));
                
                timer.restart();
            }
        });
        
        this.addMouseListener(new MouseAdapter()
        {
			// Fork: the context menu trigger arrives on press under Linux
			@Override
			public void mousePressed(MouseEvent e)
			{
				if (e.isPopupTrigger() && !caseShown)
				{
					for (Listener listener : CassettePlayerWidget.this.listeners)
						listener.onCassetteClicked(e);
				}
			}

			@Override
			public void mouseReleased(MouseEvent e) 
			{
				// Fork: a click puts the case away
				if (caseShown && !e.isPopupTrigger())
				{
					setCaseShown(false);
					return;
				}

				for (Listener listener : CassettePlayerWidget.this.listeners)
					listener.onCassetteClicked(e);
			}
		});
        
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
            	final int BORDER_SIZE_INV = 20;
            	
                CassettePlayerWidget.this.initializeBoundingBox(
                        new Rectangle2D.Double(
                        		-CassettePainter.CASSETTE_IMAGE_SIZE.width / BORDER_SIZE_INV, 
                                -CassettePainter.CASSETTE_IMAGE_SIZE.height / BORDER_SIZE_INV, 
                                (BORDER_SIZE_INV + 2) * CassettePainter.CASSETTE_IMAGE_SIZE.width / BORDER_SIZE_INV, 
                                (BORDER_SIZE_INV + 2) * CassettePainter.CASSETTE_IMAGE_SIZE.height / BORDER_SIZE_INV));

                if (libraryDataModel.getCurrentCassette() != null)
                    libraryDataModel.getCurrentCassette().invalidateCache();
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
        if (this.libraryDataModel.getCurrentCassette() != null)
            this.libraryDataModel.getCurrentCassette().invalidateCache();
    }
    
    private int idleTicks = 0;
    private long shownAtWholePicture = Long.MIN_VALUE;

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
    
            if (currentFrame >= frameCount && factor > 0)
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
            
            // Fork: the tape runs while a take is recorded
            if (factor == 0 && status == Status.STOP && this.recording != null && this.recording.getAsBoolean())
                factor = 1;

            this.rotation += factor;

            // Fork: the whole picture about twice a second, which is enough for everything that changes
            // slowly. In between only the reels and the tape window, and only while they move and can be
            // seen. Painting everything 33 times a second kept one processor core busy.
            // While nothing moves and nothing has changed since the last whole picture, a whole picture
            // every two seconds is enough.
            long shown = 31L * System.identityHashCode(currentCassette) + currentFrame + (currentCassette.getCurrentSide().ordinal() << 28)
                    + (this.caseShown ? 1L << 40 : 0) + (this.masterGainWidget.isVisible() ? 1L << 41 : 0) + ((long) this.cassettePlayerDataModel.getMasterGain() << 44);
            boolean still = factor == 0 && shown == this.shownAtWholePicture;

            if (++ this.idleTicks >= (still ? 66 : 14))
            {
                this.idleTicks = 0;
                this.shownAtWholePicture = shown;
                repaint();
            }
            else if (factor != 0 && !this.caseShown && (Math.abs(factor) > 1 || this.idleTicks % 2 == 0))
            {
                // Playing, the reels turn slowly: every second step is enough (17 pictures a second).
                // Winding they are painted at every step.
                // The two reels, each for itself and at once: asked for with repaint(), the two parts would be
                // put together to one that also holds the window between them.
                java.awt.Rectangle[] moving = currentCassette.getMovingParts();

                if (moving == null)
                    repaint();
                else
                    for (java.awt.Rectangle part : moving)
                        if (!part.isEmpty())
                            paintImmediately(part);
            }
        }
    }

    private java.awt.image.BufferedImage frame = null;

    /**
     * Fork: as in GraphicsPanel, the picture is made in a buffer and then copied to the screen, with the same
     * quality settings. But only the part that was asked for is made again: the base class painted the whole
     * panel every time, also when only the reels had moved.
     */
    @Override
    public void paint(java.awt.Graphics g)
    {
        int width = this.getWidth(), height = this.getHeight();

        if (width <= 0 || height <= 0)
            return;

        java.awt.Rectangle part = g.getClipBounds();

        if (this.frame == null || this.frame.getWidth() != width || this.frame.getHeight() != height)
        {
            this.frame = new java.awt.image.BufferedImage(width, height, java.awt.image.BufferedImage.TYPE_INT_RGB);
            part = null;
        }

        Graphics2D g2 = this.frame.createGraphics();

        try
        {
            g2.setClip(part != null ? part : new java.awt.Rectangle(0, 0, width, height));

            g2.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g2.setRenderingHint(java.awt.RenderingHints.KEY_TEXT_ANTIALIASING, java.awt.RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g2.setRenderingHint(java.awt.RenderingHints.KEY_COLOR_RENDERING, java.awt.RenderingHints.VALUE_COLOR_RENDER_QUALITY);
            g2.setRenderingHint(java.awt.RenderingHints.KEY_STROKE_CONTROL, java.awt.RenderingHints.VALUE_STROKE_PURE);
            g2.setRenderingHint(java.awt.RenderingHints.KEY_RENDERING, java.awt.RenderingHints.VALUE_RENDER_QUALITY);

            this.paint(g2, this.getTransform(), this.getSize());
        }
        finally
        {
            g2.dispose();
        }

        g.drawImage(this.frame, 0, 0, null);
    }

    @Override
    protected void paint(Graphics2D g2, AffineTransform tx2, Dimension size)
    {
        RetroPainter.paintBackground(g2, size);
        
        Cassette currentCassette = this.libraryDataModel.getCurrentCassette();

        // Fork: no cassette in the deck (between eject and the shelf)
        if (currentCassette == null)
            return;

        currentCassette.paint(g2, getSize(), tx2, currentCassette.getCurrentSide(), (int) Math.floor(this.rotation));

        if (this.caseShown)
            CassetteCasePainter.paint(g2, size, currentCassette);
        
        if (this.masterGainWidget.isVisible())
            this.masterGainWidget.paint(g2);
    }
}
