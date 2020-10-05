package iamd.cassetteplayer;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.Shape;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.MouseEvent;
import java.awt.event.MouseListener;
import java.awt.event.MouseMotionListener;
import java.awt.geom.AffineTransform;
import java.awt.geom.Area;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;

import iamd.cassetteplayer.Cassette.Side;
import iamd.ui.GraphicsPanel;
import iamd.ui.ScopedAffineTransform;

@SuppressWarnings("serial")
public class CassetteLibraryWidget extends GraphicsPanel
{
    Font font = new Font("Arial", Font.BOLD, 40);
    
    CassetteLibraryDataModel dataModel;
    protected Point currentMouseLocation;
    private int hoverCassette;
    
    public CassetteLibraryWidget(CassetteLibraryDataModel dataModel)
    {
        super(PanelMovement.NO, Reverse.NO);
        
        this.dataModel = dataModel;
        
        this.dataModel.addListener(new CassetteLibraryDataModel.Listener()
        {
            @Override
            public void onCasseteListUpdated()
            {
                refresh();
            }

            @Override
            public void onCasseteSelected(MouseEvent event, Cassette cassette)
            {
                // Do nothing
            }
        });
        
        this.addComponentListener(new ComponentAdapter()
        {
            @Override
            public void componentShown(ComponentEvent e)
            {
                refresh();
            }
            
            @Override
            public void componentResized(ComponentEvent e)
            {
                refresh();
            }
        });
        
        this.addMouseMotionListener(new MouseMotionListener()
        {
            @Override
            public void mouseMoved(MouseEvent e)
            {
                currentMouseLocation = e.getPoint();
                
                repaint();
            }
            
            @Override
            public void mouseDragged(MouseEvent e)
            {
                // Do nothing
            }
        });
        
        this.addMouseListener(new MouseListener()
        {
            @Override
            public void mouseReleased(MouseEvent e)
            {
                if (hoverCassette != -1)
                {
                    dataModel.setCurrentCassetteIndex(e, hoverCassette);
                }
            }
            
            @Override
            public void mousePressed(MouseEvent e)
            {
                // Do nothing
            }
            
            @Override
            public void mouseExited(MouseEvent e)
            {
                // Do nothing
            }
            
            @Override
            public void mouseEntered(MouseEvent e)
            {
                // Do nothing
            }
            
            @Override
            public void mouseClicked(MouseEvent e)
            {
                // Do nothing
            }
        });
    }
    
    public void refresh()
    {
        int rows = (int) Math.ceil(Math.sqrt(this.dataModel.getCassettes().length + 1));
        int cols = rows;
        
        this.initializeBoundingBox(
                new Rectangle2D.Double(0, 0, 
                        rows * CassettePainter.CASSETTE_IMAGE_SIZE.getWidth(), 
                        cols * CassettePainter.CASSETTE_IMAGE_SIZE.getHeight()));

        for (Cassette cassette : this.dataModel.getCassettes())
            cassette.getCassettePainter().invalidateCache();
        
        this.repaint();
    }

    @Override
    protected void paint(Graphics2D g2, AffineTransform tx2, Dimension size)
    {
        g2.setColor(new Color(0x98fb98));
        g2.fillRect(0, 0, size.width, size.height);
        
        this.hoverCassette = -1;
        
        Shape currentCassetteOutline = null;
        
        Cassette[] cassettes = dataModel.getCassettes();
        
        int rows = (int) Math.ceil(Math.sqrt(cassettes.length + 1));
        int cols = rows;
        
        for (int i = 0, r = 0; r < rows && i <= cassettes.length; r ++)
        {
            for (int c = 0; c < cols && i <= cassettes.length; c ++)
            {
                try (ScopedAffineTransform gast = new ScopedAffineTransform(tx2))
                {
                    tx2.translate(
                            c * CassettePainter.CASSETTE_IMAGE_SIZE.getWidth(),
                            r * CassettePainter.CASSETTE_IMAGE_SIZE.getHeight());
    
                    if (i < cassettes.length)
                    {
                        int currentFrame = cassettes[i].getCurrentFrame();
                        int frameCount = cassettes[i].getTotalFrameCount();
                        
                        CassettePainter cassettePainter = cassettes[i].getCassettePainter();
                        
                        Shape outline = cassettePainter.paintCassette(g2, size, tx2, currentFrame, frameCount, 0);
                        
                        if (outline.contains(this.currentMouseLocation))
                        {
                            this.hoverCassette = i;
                            
                            String sideAHeaderLine = cassettes[i].getSide(Side.A).getHeaderLine();
                            String sideBHeaderLine = cassettes[i].getSide(Side.B).getHeaderLine();

                            if (sideAHeaderLine.equals(sideBHeaderLine))
                                this.setToolTipText(sideAHeaderLine);
                            else
                                this.setToolTipText("A:" + sideAHeaderLine + " - B: " + sideBHeaderLine);
                            
                            currentCassetteOutline = outline;
                        }
                    }
                    else
                    {
                        g2.setColor(Color.BLACK);
                        
                        RoundRectangle2D.Double border = new RoundRectangle2D.Double(50, 50, 
                                CassettePainter.CASSETTE_IMAGE_SIZE.getWidth() - 100,
                                CassettePainter.CASSETTE_IMAGE_SIZE.getHeight() - 100, 50, 50);
                        
                        String message1 = "Drag music files";
                        String message2 = "to create a new cassette.";
                        
                        g2.setFont(font);
                        
                        try (ScopedAffineTransform sat = new ScopedAffineTransform(g2))
                        {
                            g2.transform(tx2);
                            g2.translate(CassettePainter.CASSETTE_IMAGE_SIZE.getWidth() / 2,
                                    CassettePainter.CASSETTE_IMAGE_SIZE.getHeight() / 2);
                            
                            g2.drawString(message1, - g2.getFontMetrics().stringWidth(message1) / 2, -50);
                            g2.drawString(message2, - g2.getFontMetrics().stringWidth(message2) / 2, 50);
                        }
                        
                        g2.draw(tx2.createTransformedShape(border));
                    }

                    i ++;
                }
            }
        }
        
        if (currentCassetteOutline != null)
        {
            Area area = new Area(new Rectangle2D.Double(0, 0, getWidth(), getHeight()));
            area.subtract(new Area(currentCassetteOutline));
            
            g2.setClip(area);
            g2.setStroke(new BasicStroke(10));
            g2.setColor(Color.YELLOW);
            g2.draw(currentCassetteOutline);
    
            g2.setClip(null);
            g2.setStroke(new BasicStroke(1));
            g2.setColor(Color.BLACK);
            g2.draw(currentCassetteOutline);
        }
    }
}
