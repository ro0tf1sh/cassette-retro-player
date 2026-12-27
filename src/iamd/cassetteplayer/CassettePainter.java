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

    // Fork: the cassette is put together from finished layers instead of being drawn shape by shape for every
    // picture. The shell (label, screws, all outlines) is one picture with holes where the reels and the tape
    // show through. A reel hub is one small picture for each of its positions. Only the tape behind the window
    // is still drawn, and of that only what the window shows. Measured on a running tape, drawing the shapes
    // of the cassette was the largest single share of the processor time.

    /** What changes while the tape runs: the reels and the tape behind the window. */
    static final private Area MOVING_PARTS;

    /** The shell without what shows through it: the reels, the window and the holes of the trapezoid. */
    static final private Area SHELL;

    static
    {
        Area leftSpool = new Area(new Ellipse2D.Double(SPOOL_X_DECENTERING - SPOOL_RADIUS, SPOOL_Y - SPOOL_RADIUS, 2 * SPOOL_RADIUS, 2 * SPOOL_RADIUS));
        Area rightSpool = new Area(new Ellipse2D.Double(-SPOOL_X_DECENTERING - SPOOL_RADIUS, SPOOL_Y - SPOOL_RADIUS, 2 * SPOOL_RADIUS, 2 * SPOOL_RADIUS));

        SHELL = new Area(CASSETTE_OUTLINE);
        SHELL.subtract(leftSpool);
        SHELL.subtract(rightSpool);

        for (Shape trapozoidHole : TRAPEZOID_HOLES)
            SHELL.subtract(new Area(trapozoidHole));

        SHELL.subtract(new Area(CENTER_RECT_CLIP));

        MOVING_PARTS = new Area(CENTER_RECT_CLIP);
        MOVING_PARTS.add(leftSpool);
        MOVING_PARTS.add(rightSpool);
    }

    /** A hub has six teeth and turns by a sixtieth per step: after ten steps it looks the same again. */
    static final private int HUB_STEPS = 10;

    static final private double HUB_RING_RADIUS = 42;
    static final private Ellipse2D.Double HUB_RING = new Ellipse2D.Double(-HUB_RING_RADIUS, -HUB_RING_RADIUS, 2 * HUB_RING_RADIUS, 2 * HUB_RING_RADIUS);
    static final private Line2D.Double HUB_TOOTH = new Line2D.Double(32, 0, 50, 0);

    static final private Ellipse2D.Double REEL_BASE = new Ellipse2D.Double(-TAPE_MIN_SIZE, -TAPE_MIN_SIZE, 2 * TAPE_MIN_SIZE, 2 * TAPE_MIN_SIZE);
    static final private int REEL_MARKS = 23;
    static final private double REEL_MARK_END = TAPE_MIN_SIZE - 10, REEL_LONG_MARK_END = TAPE_MIN_SIZE - 5;

    /** The layers, valid for {@link #layerKey}: scale and position within a pixel. */
    private BufferedImage shell = null;
    private int shellX, shellY;
    final private BufferedImage[][] hubs = new BufferedImage[2][HUB_STEPS];
    final private java.awt.Rectangle[] hubBounds = new java.awt.Rectangle[2];
    private double[] layerKey = null;
    private int hubColor;

    private java.awt.Rectangle movingBounds = null;

    /**
     * Where the reels and the tape window were painted last, in the coordinates of the component. While the
     * tape runs only this part has to be painted again, about a tenth of the cassette. Null before the first
     * picture.
     */
    public java.awt.Rectangle getMovingBounds()
    {
        return this.movingBounds == null ? null : new java.awt.Rectangle(this.movingBounds);
    }

    static private void setQuality(Graphics2D g2)
    {
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_COLOR_RENDERING, RenderingHints.VALUE_COLOR_RENDER_QUALITY);
        g2.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        g2.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
    }

    /** The width of a line in whole pixels, as the original computes it. */
    static private BasicStroke stroke(double width, AffineTransform tx2)
    {
        return new BasicStroke((int) Math.abs(width * tx2.getScaleX()));
    }

    /**
     * Makes sure the layers fit this transform. They are as large as the cassette and remember the scale and
     * the position within a pixel they were made for: a cassette can move by whole pixels (scrolling) without
     * being made again, and is made again by itself when the scale changes.
     */
    private void prepareLayers(AffineTransform tx2, CassetteDesignDataModel cassettePainterDataModel, CassetteSide cassetteSide)
    {
        double[] key = new double[] { tx2.getScaleX(), tx2.getScaleY(), tx2.getShearX(), tx2.getShearY(),
                tx2.getTranslateX() - Math.floor(tx2.getTranslateX()), tx2.getTranslateY() - Math.floor(tx2.getTranslateY()) };

        java.awt.Rectangle bounds = tx2.createTransformedShape(new Rectangle2D.Double(
                -CASSETTE_IMAGE_SIZE.width / 2. - 8, -8, CASSETTE_IMAGE_SIZE.width + 16, CASSETTE_IMAGE_SIZE.height + 16)).getBounds();

        boolean valid = this.shell != null && this.layerKey != null;

        for (int n = 0; valid && n < key.length; n ++)
            valid = Math.abs(key[n] - this.layerKey[n]) < (n < 4 ? 1e-9 : 1e-3);

        int spoolColor = cassettePainterDataModel.getSpoolColor().getRGB();

        if (!valid || spoolColor != this.hubColor)
        {
            for (BufferedImage[] hub : this.hubs)
                java.util.Arrays.fill(hub, null);

            this.hubColor = spoolColor;
        }

        for (int i = 0; i < 2; i ++)
        {
            try (ScopedAffineTransform sat = new ScopedAffineTransform(tx2))
            {
                tx2.translate((i == 0 ? 1 : -1) * SPOOL_CENTER.getX(), SPOOL_CENTER.getY());

                this.hubBounds[i] = tx2.createTransformedShape(SPOOL_CIRCLE).getBounds();
                this.hubBounds[i].grow(1, 1);
            }
        }

        this.shellX = bounds.x;
        this.shellY = bounds.y;

        if (valid)
            return;

        this.layerKey = key;

        AffineTransform imageTransform = AffineTransform.getTranslateInstance(-bounds.x, -bounds.y);
        imageTransform.concatenate(tx2);

        int width = Math.max(1, bounds.width), height = Math.max(1, bounds.height);

        BufferedImage body = this.renderBody(width, height, imageTransform, cassettePainterDataModel, cassetteSide);

        this.shell = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);

        Graphics2D g2 = this.shell.createGraphics();

        try
        {
            setQuality(g2);

            // the body, with holes where the reels, the window and the holes of the trapezoid are
            g2.setClip(new Area(imageTransform.createTransformedShape(SHELL)));
            g2.drawImage(body, 0, 0, null);
            g2.setClip(null);

            // all outlines that lie above the moving parts
            g2.setStroke(new BasicStroke());
            g2.setColor(Color.black);

            for (int i = 0; i < 2; i ++)
            {
                try (ScopedAffineTransform sat = new ScopedAffineTransform(imageTransform))
                {
                    imageTransform.translate((i == 0 ? 1 : -1) * SPOOL_CENTER.getX(), SPOOL_CENTER.getY());

                    g2.draw(imageTransform.createTransformedShape(SPOOL_CIRCLE));
                }
            }

            for (Shape trapozoidHole : TRAPEZOID_HOLES)
                g2.draw(imageTransform.createTransformedShape(trapozoidHole));

            g2.draw(imageTransform.createTransformedShape(CENTER_RECT_CLIP));
            g2.draw(imageTransform.createTransformedShape(CASSETTE_OUTLINE));
        }
        finally
        {
            g2.dispose();
        }
    }

    /** The body of the cassette: case, label, screws, trapezoid. Everything that never moves. */
    private BufferedImage renderBody(int width, int height, AffineTransform tx2, CassetteDesignDataModel cassettePainterDataModel, CassetteSide cassetteSide)
    {
        BufferedImage body = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);

        Graphics2D g2 = body.createGraphics();

        setQuality(g2);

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

        return body;
    }

    /** The picture of one hub (0 right, 1 left) in one of its positions, made when it is first needed. */
    private BufferedImage getHub(int i, int step, AffineTransform tx2, Color spoolColor)
    {
        if (this.hubs[i][step] != null)
            return this.hubs[i][step];

        java.awt.Rectangle bounds = this.hubBounds[i];

        BufferedImage hub = new BufferedImage(Math.max(1, bounds.width), Math.max(1, bounds.height), BufferedImage.TYPE_INT_ARGB);

        AffineTransform tx = AffineTransform.getTranslateInstance(-bounds.x, -bounds.y);
        tx.concatenate(tx2);
        tx.translate((i == 0 ? 1 : -1) * SPOOL_CENTER.getX(), SPOOL_CENTER.getY());

        Graphics2D g2 = hub.createGraphics();

        try
        {
            setQuality(g2);

            g2.setClip(new Area(tx.createTransformedShape(SPOOL_CIRCLE)));

            g2.setColor(Color.black);
            g2.setStroke(new BasicStroke((int) (13 * tx.getScaleX())));
            g2.draw(tx.createTransformedShape(HUB_RING));

            // the teeth: black ones first, narrower ones in the colour of the reel on top
            for (int pass = 0; pass < 2; pass ++)
            {
                g2.setStroke(stroke(pass == 0 ? 13 : 10, tx));
                g2.setColor(pass == 0 ? Color.black : spoolColor);

                for (int r = 0; r < 6; r ++)
                {
                    try (ScopedAffineTransform sat = new ScopedAffineTransform(tx))
                    {
                        tx.rotate(2 * Math.PI * (1. * -step / 60 + 1. * r / 6));

                        g2.draw(tx.createTransformedShape(HUB_TOOTH));
                    }
                }
            }

            g2.setColor(spoolColor);
            g2.setStroke(stroke(11, tx));
            g2.draw(tx.createTransformedShape(HUB_RING));
        }
        finally
        {
            g2.dispose();
        }

        return this.hubs[i][step] = hub;
    }

    /**
     * The tape behind the window: both windings and the rims of the reels with their marks. All of it lies
     * under the shell, only the window shows it. Of the 46 marks only the few are drawn that reach the window.
     */
    private void paintWindow(Graphics2D g2, AffineTransform tx2, Color spoolColor, double progress, int rotation)
    {
        double tapeSizes[] = new double[] {
                TAPE_MIN_SIZE + (TAPE_MAX_SIZE - TAPE_MIN_SIZE) * progress,
                TAPE_MAX_SIZE + (TAPE_MIN_SIZE - TAPE_MAX_SIZE) * progress, };

        // Fork: the window used to show the background of the program. On the dark background the
        // dark tape could not be seen any more, so the window now has the light inside of a shell behind it
        g2.setColor(WINDOW_BACK);
        g2.fill(tx2.createTransformedShape(CENTER_RECT_CLIP));

        Color markColor = spoolColor.darker().darker();
        BasicStroke thin = new BasicStroke(), markStroke = new BasicStroke((int) (11 * tx2.getScaleX()));

        // how far a mark can reach beyond its line: half its width at the square ends, and a pixel
        double reach = 8 + 2 / Math.max(1e-6, Math.abs(tx2.getScaleX()));
        Rectangle2D.Double window = new Rectangle2D.Double(CENTER_RECT_CLIP.x - reach, CENTER_RECT_CLIP.y - reach,
                CENTER_RECT_CLIP.width + 2 * reach, CENTER_RECT_CLIP.height + 2 * reach);

        for (int i = 0; i < 2; i ++)
        {
            double centerX = (i == 0 ? 1 : -1) * SPOOL_CENTER.getX(), centerY = SPOOL_CENTER.getY();

            AffineTransform sat = AffineTransform.getTranslateInstance(centerX, centerY);

            g2.setStroke(thin);

            Ellipse2D.Double circle = new Ellipse2D.Double(- tapeSizes[i], - tapeSizes[i], 2 * tapeSizes[i], 2 * tapeSizes[i]);
            Shape winding = tx2.createTransformedShape(sat.createTransformedShape(circle));

            g2.setColor(TAPE);
            g2.fill(winding);
            g2.setColor(TAPE_EDGE);
            g2.draw(winding);

            Shape base = tx2.createTransformedShape(sat.createTransformedShape(REEL_BASE));

            g2.setColor(spoolColor);
            g2.fill(base);
            g2.setColor(Color.BLACK);
            g2.draw(base);

            g2.setStroke(markStroke);

            for (int r = 0; r < REEL_MARKS; r ++)
            {
                double angle = 2 * Math.PI * (1. * -rotation / 80 + 1. * r / REEL_MARKS);
                double end = r == 0 ? REEL_LONG_MARK_END : REEL_MARK_END;
                double cos = Math.cos(angle), sin = Math.sin(angle);

                if (!window.intersectsLine(centerX + SPOOL_RADIUS * cos, centerY + SPOOL_RADIUS * sin, centerX + end * cos, centerY + end * sin))
                    continue;

                AffineTransform satr = new AffineTransform(sat);

                satr.rotate(angle);

                g2.setColor(r == 0 ? Color.RED : markColor);
                g2.draw(tx2.createTransformedShape(satr.createTransformedShape(new Line2D.Double(SPOOL_RADIUS, 0, end, 0))));
            }
        }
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

            this.prepareLayers(tx2, cassettePainterDataModel, cassetteSide);

            Color spoolColor = cassettePainterDataModel.getSpoolColor();
            int step = Math.floorMod(rotation, HUB_STEPS);

            for (int i = 0; i < 2; i ++)
            {
                if (outerClip == null || outerClip.intersects(this.hubBounds[i]))
                    g2.drawImage(this.getHub(i, step, tx2, spoolColor), this.hubBounds[i].x, this.hubBounds[i].y, null);
            }

            Shape window = tx2.createTransformedShape(CENTER_RECT_CLIP);

            if (outerClip == null || outerClip.intersects(window.getBounds2D()))
            {
                g2.clip(new Area(window));

                this.paintWindow(g2, tx2, spoolColor, Math.abs(1. * currentFrame / frameCount), rotation);

                g2.setClip(outerClip);
            }

            g2.drawImage(this.shell, this.shellX, this.shellY, null);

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
        this.shell = null;
    }
}
