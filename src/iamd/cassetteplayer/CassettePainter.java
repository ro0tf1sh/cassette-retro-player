package iamd.cassetteplayer;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.geom.AffineTransform;
import java.awt.geom.Area;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.ArrayList;

import javax.imageio.ImageIO;

import iamd.cassetteplayer.model.CassetteDesignDataModel;
import iamd.cassetteplayer.ui.CassettePlayerWidget;
import iamd.ui.ScopedAffineTransform;

public class CassettePainter
{
	static final public Dimension CASSETTE_IMAGE_SIZE = new Dimension(792, 496);

    static final public BufferedImage CASSETTE_IMAGE;

    static 
    {
        try
        {
            CASSETTE_IMAGE = ImageIO.read(CassettePlayerWidget.class.getResourceAsStream("cassette.png"));
        }
        catch(IOException e)
        {
            throw new RuntimeException(e);
        }
    }
    
    static final private Shape CASSETTE_OUTLINE = createAdvancedSymmetricalShape(385, 0, 483, 52);

    static final private RoundRectangle2D.Double LEFT_LATERAL = new RoundRectangle2D.Double(370, 303, 20, 125, 15, 15);
    static final private RoundRectangle2D.Double RIGHT_LATERAL = new RoundRectangle2D.Double(-391, 303, 20, 125, 15, 15);

    static final private Path2D.Double CASSETTE_TRAPEZOID = new Path2D.Double();
    {
        CASSETTE_TRAPEZOID.moveTo(230, 378);
        CASSETTE_TRAPEZOID.lineTo(260, 483);
        CASSETTE_TRAPEZOID.lineTo(-260, 483);
        CASSETTE_TRAPEZOID.lineTo(-230, 378);
        CASSETTE_TRAPEZOID.lineTo(230, 378);
    }
    
    static final private Shape TRAPEZOID_HOLES[] = new Shape[]
    {
        new Ellipse2D.Double(165, 437, 36, 36),
        new Ellipse2D.Double(-202, 437, 36, 36),
        new RoundRectangle2D.Double(89, 425, 30, 30, 20, 20),
        new RoundRectangle2D.Double(-120, 425, 30, 30, 20, 20)
    };
    
    static final private double SPOOL_X_DECENTERING = 158.5;
    static final private double SPOOL_Y = 221;
    static final private double SPOOL_RADIUS = 44.5;
    static final private double TAPE_MIN_SIZE = 90, TAPE_MAX_SIZE = 160;

    static final private Point2D.Double SPOOL_CENTER = 
            new Point2D.Double(SPOOL_X_DECENTERING, SPOOL_Y);
    
    /** Fork: tape brown, on the light inside of the shell seen through the window. */
    static final private Color TAPE = new Color(0x3a2a22), TAPE_EDGE = new Color(0x1c1310), WINDOW_BACK = new Color(0xc9c5bb);

    static final private Ellipse2D.Double SPOOL_CIRCLE = 
            new Ellipse2D.Double(- SPOOL_RADIUS, - SPOOL_RADIUS, 2 * SPOOL_RADIUS, 2 * SPOOL_RADIUS);
    
    static final private Rectangle2D.Double CENTER_RECT_CLIP = new Rectangle2D.Double(- 158 / 2, 182, 158, 81);

    static final private Point2D[] SCREW_CENTERS = new Point2D[] { new Point2D.Double(   0, 408),
			 new Point2D.Double( 360,  23),
			 new Point2D.Double(-360,  23),
			 new Point2D.Double( 360, 460),
			 new Point2D.Double(-360, 460), };

    static final private double SCREW_RADIUS = 12.5;
    
    static final private Shape LABEL_OUTLINE = createAdvancedSymmetricalShape(349, 33, 364, 32);

	static final private Shape LABEL_HOLE = createAdvancedSymmetricalShape(233, 158, 286, 32);

	BufferedImage image;

    // Fork: these areas never change, they used to be built again for every picture
    static final private Area AROUND_SPOOLS, SHELL, MOVING_PARTS;

    static
    {
        Area leftSpool = new Area(new Ellipse2D.Double(SPOOL_X_DECENTERING - SPOOL_RADIUS, SPOOL_Y - SPOOL_RADIUS, 2 * SPOOL_RADIUS, 2 * SPOOL_RADIUS));
        Area rightSpool = new Area(new Ellipse2D.Double(-SPOOL_X_DECENTERING - SPOOL_RADIUS, SPOOL_Y - SPOOL_RADIUS, 2 * SPOOL_RADIUS, 2 * SPOOL_RADIUS));

        AROUND_SPOOLS = new Area(new Rectangle2D.Double(-CASSETTE_IMAGE_SIZE.width, 0, 2 * CASSETTE_IMAGE_SIZE.width, CASSETTE_IMAGE_SIZE.height));
        AROUND_SPOOLS.subtract(leftSpool);
        AROUND_SPOOLS.subtract(rightSpool);

        SHELL = new Area(CASSETTE_OUTLINE);
        SHELL.subtract(leftSpool);
        SHELL.subtract(rightSpool);

        for (Shape trapozoidHole : TRAPEZOID_HOLES)
            SHELL.subtract(new Area(trapozoidHole));

        SHELL.subtract(new Area(CENTER_RECT_CLIP));

        // What changes while the tape runs: the reels and the tape behind the window
        MOVING_PARTS = new Area(CENTER_RECT_CLIP);
        MOVING_PARTS.add(leftSpool);
        MOVING_PARTS.add(rightSpool);
    }

    private java.awt.Rectangle movingBounds = null;

    // The four areas painting is limited to, cut to the part that was asked for. Cutting them is slow and the
    // result only changes with the size of the window or the part, so it is kept.
    final private Shape[] clips = new Shape[4];
    final private String[] clipKeys = new String[4];

    private Shape getClip(int index, Shape outerClip, AffineTransform tx2, Shape shape)
    {
        java.awt.geom.Rectangle2D outer = outerClip == null ? null : outerClip.getBounds2D();
        String key = tx2.getScaleX() + " " + tx2.getShearX() + " " + tx2.getShearY() + " " + tx2.getScaleY() + " " + tx2.getTranslateX() + " " + tx2.getTranslateY()
                + " " + (outer == null ? "" : outer.getX() + " " + outer.getY() + " " + outer.getWidth() + " " + outer.getHeight());

        if (!key.equals(this.clipKeys[index]) || (outerClip != null && !(outerClip instanceof java.awt.geom.Rectangle2D)))
        {
            Area area = new Area(tx2.createTransformedShape(shape));

            if (outerClip != null)
                area.intersect(new Area(outerClip));

            if (outerClip != null && !(outerClip instanceof java.awt.geom.Rectangle2D))
                return area;

            this.clips[index] = area;
            this.clipKeys[index] = key;
        }

        return this.clips[index];
    }

    /**
     * Where the reels and the tape window were painted last, in the coordinates of the component. While the
     * tape runs only this part has to be painted again, about a tenth of the cassette. Null before the first
     * picture.
     */
    public java.awt.Rectangle getMovingBounds()
    {
        return this.movingBounds == null ? null : new java.awt.Rectangle(this.movingBounds);
    }
	private int imageX, imageY;
	private double[] imageKey = new double[4];
    
    public BufferedImage createCassette(Dimension screenSize, AffineTransform tx2, CassetteDesignDataModel cassettePainterDataModel, CassetteSide cassetteSide, int rotation)
    {
        // Fork: the cached image used to be as large as the window and was only valid for the place
        // where the cassette was painted first. It is now as large as the cassette and remembers the scale
        // and the sub-pixel position it was rendered for, so a cassette can move (scrolling) without being
        // rendered again and is rendered again by itself when the scale changes.
        double scaleX = tx2.getScaleX(), scaleY = tx2.getScaleY();
        double fractionX = tx2.getTranslateX() - Math.floor(tx2.getTranslateX());
        double fractionY = tx2.getTranslateY() - Math.floor(tx2.getTranslateY());

        java.awt.Rectangle bounds = tx2.createTransformedShape(new Rectangle2D.Double(
                -CASSETTE_IMAGE_SIZE.width / 2. - 8, -8, CASSETTE_IMAGE_SIZE.width + 16, CASSETTE_IMAGE_SIZE.height + 16)).getBounds();

        this.imageX = bounds.x;
        this.imageY = bounds.y;

        if (this.image != null
                && this.image.getWidth() == Math.max(1, bounds.width) && this.image.getHeight() == Math.max(1, bounds.height)
                && Math.abs(scaleX - this.imageKey[0]) < 1e-9 && Math.abs(scaleY - this.imageKey[1]) < 1e-9
                && Math.abs(fractionX - this.imageKey[2]) < 1e-3 && Math.abs(fractionY - this.imageKey[3]) < 1e-3)
            return this.image;

        this.imageKey = new double[] { scaleX, scaleY, fractionX, fractionY };

        AffineTransform imageTransform = AffineTransform.getTranslateInstance(-bounds.x, -bounds.y);
        imageTransform.concatenate(tx2);
        tx2 = imageTransform;
        
        this.image = new BufferedImage(Math.max(1, bounds.width), Math.max(1, bounds.height), BufferedImage.TYPE_INT_RGB);
        
        Graphics2D g2 = this.image.createGraphics();

        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_COLOR_RENDERING, RenderingHints.VALUE_COLOR_RENDER_QUALITY);
        g2.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        g2.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        
        g2.setStroke(new BasicStroke());
        
        g2.setColor(cassettePainterDataModel.getLateralColor());
        g2.fill(tx2.createTransformedShape(LEFT_LATERAL));
        g2.fill(tx2.createTransformedShape(RIGHT_LATERAL));

        g2.setColor(cassettePainterDataModel.getCaseColor());
        g2.fill(tx2.createTransformedShape(CASSETTE_OUTLINE));
        
        g2.setColor(Color.white);
        g2.fill(tx2.createTransformedShape(LABEL_OUTLINE));

        g2.setColor(cassettePainterDataModel.getCaseColor());
        g2.fill(tx2.createTransformedShape(createAdvancedSymmetricalShape(350, 32, 362, 32)));

        g2.setColor(cassettePainterDataModel.getTrapezoidColor());
        g2.fill(tx2.createTransformedShape(CASSETTE_TRAPEZOID));

        Shape labelHole = LABEL_HOLE;
        Shape labelOutline = createAdvancedSymmetricalShape(340, 38, 357, 32);
        
        Area area2 = new Area(CASSETTE_OUTLINE);
        area2.subtract(new Area(labelHole));
        g2.setClip(tx2.createTransformedShape(area2));
        g2.clip(tx2.createTransformedShape(labelOutline));

        try (ScopedAffineTransform sat = new ScopedAffineTransform(tx2))
        {
            tx2.translate(-340, 38);
            
            cassettePainterDataModel.paintLabel(g2, tx2, cassetteSide, 680, 320);
        }
        
        g2.setClip(null);

        g2.setStroke(new BasicStroke((int) (2 * tx2.getScaleX())));
        
        g2.setColor(Color.black);
        g2.draw(tx2.createTransformedShape(labelHole));
        g2.draw(tx2.createTransformedShape(labelOutline));

        g2.setStroke(new BasicStroke((int) (11 * tx2.getScaleX())));
        
        g2.setColor(cassettePainterDataModel.getSpoolColor());
        
        g2.setClip(null);

        g2.setStroke(new BasicStroke((int) (2 * tx2.getScaleX())));
        
        // Central screw
        for (Point2D p : SCREW_CENTERS)
        {
	        createScrew(g2, tx2, p.getX(), p.getY(), SCREW_RADIUS);
        }

        g2.setColor(Color.black);
        
        g2.draw(tx2.createTransformedShape(CASSETTE_TRAPEZOID));
        
        for (Shape trapozoidHole : TRAPEZOID_HOLES)
            g2.draw(tx2.createTransformedShape(trapozoidHole));

        g2.setColor(Color.white);
        g2.draw(tx2.createTransformedShape(new Line2D.Double(-230, 378, 230, 378)));
        g2.draw(tx2.createTransformedShape(new Line2D.Double(-230, 378, -260, 483)));

        g2.dispose();
        
        return this.image;
    }
    
    public Shape paintCassette(Graphics2D g2, Dimension screenSize, AffineTransform tx2, CassetteDesignDataModel cassettePainterDataModel, CassetteSide cassetteSide, int currentFrame, int frameCount, int rotation)
    {
        // Fork: painting stays inside the area that was asked for. It used to replace that area by its own,
        // so a request for the tape window alone (see getMovingBounds) still painted the whole cassette.
        final Shape outerClip = g2.getClip();

        try (ScopedAffineTransform gast = new ScopedAffineTransform(tx2))
        {
            tx2.translate(CASSETTE_IMAGE_SIZE.getWidth() / 2, 7);

            this.movingBounds = tx2.createTransformedShape(MOVING_PARTS).getBounds();
            this.movingBounds.grow(3, 3);

            for (int i = 0; i < 2; i ++)
            {
                try (ScopedAffineTransform sat = new ScopedAffineTransform(tx2))
                {
                    tx2.translate((i == 0 ? 1 : -1) * SPOOL_CENTER.getX(), SPOOL_CENTER.getY());
    
                    g2.setClip(this.getClip(i, outerClip, tx2, SPOOL_CIRCLE));
    
                    double radius = 42;
                    Ellipse2D.Double circle = new Ellipse2D.Double(-radius, -radius, 2 * radius, 2 * radius);
                    
                    g2.setColor(Color.black);
                    g2.setStroke(new BasicStroke((int) (13 * tx2.getScaleX())));
                    g2.draw(tx2.createTransformedShape(circle));
    
                    Line2D.Double rect = new Line2D.Double(32, 0, 50, 0);
                    
                    g2.setStroke(new BasicStroke((int) Math.abs(13 * tx2.getScaleX())));

                    for (int r = 0; r < 6; r ++)
                    {
                        try (ScopedAffineTransform sat2 = new ScopedAffineTransform(tx2))
                        {
                            tx2.rotate(2 * Math.PI * (1. * -rotation / 60 + 1. * r / 6));
                            
                            g2.setColor(Color.black);
                            g2.draw(tx2.createTransformedShape(rect));
                        }
                    }
                    
                    g2.setStroke(new BasicStroke((int) Math.abs(10 * tx2.getScaleX())));

                    for (int r = 0; r < 6; r ++)
                    {
                        try (ScopedAffineTransform sat2 = new ScopedAffineTransform(tx2))
                        {
                            tx2.rotate(2 * Math.PI * (1. * -rotation / 60 + 1. * r / 6));
                            
                            g2.setColor(cassettePainterDataModel.getSpoolColor());
                            g2.draw(tx2.createTransformedShape(rect));
                        }
                    }
                    
                    g2.setColor(cassettePainterDataModel.getSpoolColor());
                    g2.setStroke(new BasicStroke((int) Math.abs(11 * tx2.getScaleX())));
                    g2.draw(tx2.createTransformedShape(circle));
                }
            }
            
            double progress = Math.abs(1. * currentFrame / frameCount);

            double tapeSizes[] = new double[] { 
                    TAPE_MIN_SIZE + (TAPE_MAX_SIZE - TAPE_MIN_SIZE) * progress, 
                    TAPE_MAX_SIZE + (TAPE_MIN_SIZE - TAPE_MAX_SIZE) * progress, };
            
            g2.setClip(this.getClip(2, outerClip, tx2, AROUND_SPOOLS));

            // Fork: the window used to show the background of the program. On the dark background the
            // dark tape could not be seen any more, so the window now has the light inside of a shell behind it
            g2.setColor(WINDOW_BACK);
            g2.fill(tx2.createTransformedShape(CENTER_RECT_CLIP));

            for (int i = 0; i < 2; i ++)
            {
                AffineTransform sat = new AffineTransform();

                sat.translate((i == 0 ? 1 : -1) * SPOOL_CENTER.getX(), SPOOL_CENTER.getY());
                
                g2.setStroke(new BasicStroke());
                
                g2.setColor(TAPE);
                Ellipse2D.Double circle = new Ellipse2D.Double(- tapeSizes[i], - tapeSizes[i], 2 * tapeSizes[i], 2 * tapeSizes[i]);
                g2.fill(tx2.createTransformedShape(sat.createTransformedShape(circle)));
                g2.setColor(TAPE_EDGE);
                g2.draw(tx2.createTransformedShape(sat.createTransformedShape(circle)));
                
                g2.setColor(cassettePainterDataModel.getSpoolColor());
                Ellipse2D.Double baseCircle = new Ellipse2D.Double(- TAPE_MIN_SIZE, - TAPE_MIN_SIZE, 2 * TAPE_MIN_SIZE, 2 * TAPE_MIN_SIZE);
                g2.fill(tx2.createTransformedShape(sat.createTransformedShape(baseCircle)));

                g2.setColor(Color.BLACK);
                g2.draw(tx2.createTransformedShape(sat.createTransformedShape(baseCircle)));

                Line2D.Double microRect = new Line2D.Double(SPOOL_RADIUS, 0, TAPE_MIN_SIZE - 10, 0);
                Line2D.Double longMicroRect = new Line2D.Double(SPOOL_RADIUS, 0, TAPE_MIN_SIZE - 5, 0);
                
                g2.setStroke(new BasicStroke((int) (11 * tx2.getScaleX())));
                
                double numMicroRects = 23;
                
                for (int r = 0; r < numMicroRects; r ++)
                {
                    AffineTransform satr = new AffineTransform(sat);
        
                    satr.rotate(2 * Math.PI * (1. * -rotation / 80 + 1. * r / numMicroRects));
                    
                    if (r == 0)
                    {
                        g2.setColor(Color.RED);
                        g2.draw(tx2.createTransformedShape(satr.createTransformedShape(longMicroRect)));
                    }
                    else
                    {
                        g2.setColor(cassettePainterDataModel.getSpoolColor().darker().darker());
                        g2.draw(tx2.createTransformedShape(satr.createTransformedShape(microRect)));
                    }
                }
            }

            BufferedImage bufferedImage = createCassette(screenSize, tx2, cassettePainterDataModel, cassetteSide, -rotation);
            
            g2.setClip(this.getClip(3, outerClip, tx2, SHELL));

            g2.drawImage(bufferedImage, this.imageX, this.imageY, null);

            g2.setClip(outerClip);

            g2.setStroke(new BasicStroke());
            
            g2.setColor(Color.black);

            for (int i = 0; i < 2; i ++)
            {
                try (ScopedAffineTransform sat = new ScopedAffineTransform(tx2))
                {
                    tx2.translate((i == 0 ? 1 : -1) * SPOOL_CENTER.getX(), SPOOL_CENTER.getY());
                
                    g2.draw(tx2.createTransformedShape(SPOOL_CIRCLE));
                }
            }

            for (Shape trapozoidHole : TRAPEZOID_HOLES)
                g2.draw(tx2.createTransformedShape(trapozoidHole));

            g2.draw(tx2.createTransformedShape(CENTER_RECT_CLIP));
            g2.draw(tx2.createTransformedShape(CASSETTE_OUTLINE));
            
            return tx2.createTransformedShape(CASSETTE_OUTLINE);
        }
    }
    
    private void createScrew(Graphics2D g2, AffineTransform tx2, double x, double y, double radius)
    {
        try (ScopedAffineTransform sat = new ScopedAffineTransform(tx2))
        {
            tx2.translate(x, y);
            
            tx2.rotate(Math.PI / 6);
            
            Shape outline = new Ellipse2D.Double(- radius, - radius, 2 * radius, 2 * radius);
            
            g2.setColor(Color.darkGray);
            g2.fill(tx2.createTransformedShape(outline));
    
            
            Shape screwLine = new Rectangle2D.Double(
                    -1 * radius, -0.2 * radius, 2 * radius, 0.4 * radius);
            
            g2.setColor(Color.DARK_GRAY.darker());
            g2.fill(tx2.createTransformedShape(screwLine));

            g2.setColor(Color.BLACK);
            g2.draw(tx2.createTransformedShape(outline));
            g2.draw(tx2.createTransformedShape(screwLine));
        }
    }

    static private Shape createAdvancedSymmetricalShape(double x, double y0, double yF, double r)
    {
        return new RoundRectangle2D.Double(-x, y0, 2 * x, yF - y0, r, r);
    }

    public void invalidateCache()
    {
        this.image = null;
    }
}
