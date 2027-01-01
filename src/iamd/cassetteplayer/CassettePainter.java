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
    // picture. The shell (case, label, screws, gloss, its shadow) is one picture with holes where the reels
    // show through. A reel hub is one small picture for each of its positions. What lies behind the tinted
    // field (the windings and the reel discs) is a third picture, made again only when a winding has grown or
    // shrunk by half a pixel. While a tape runs, a picture of the cassette is three copies and the marks on
    // the reel discs. Because the layers are made once, they can be drawn with care: light from the upper
    // left, bevelled edges, grain, a tinted field that shows the tape. None of that costs anything per picture.

    /** The tinted field of the shell: everything behind it can move. */
    static final private Area MOVING_PARTS = new Area(LABEL_HOLE);

    /** The hubs have six teeth, the drive spindle in them has three wings: after twenty steps both look the same again. */
    static final private int HUB_STEPS = 20;

    static final private int REEL_MARKS = 23;
    static final private double REEL_MARK_START = SPOOL_RADIUS + 7.5, REEL_MARK_END = TAPE_MIN_SIZE - 12.5, REEL_LONG_MARK_END = TAPE_MIN_SIZE - 7.5;

    /** How far the shadow of the cassette reaches beyond its outline, in the units of the cassette. */
    static final private double SHADOW_LEFT = 26, SHADOW_TOP = 20, SHADOW_RIGHT = 38, SHADOW_BOTTOM = 46;

    /** The layers, valid for {@link #layerKey}: scale and position within a pixel. */
    private BufferedImage shell = null;
    private int shellX, shellY;
    final private BufferedImage[][] hubs = new BufferedImage[2][HUB_STEPS];
    final private java.awt.Rectangle[] hubBounds = new java.awt.Rectangle[2];
    private double[] layerKey = null;
    /** What the shell shows, see {@link #contentOf}. */
    private java.util.List<Object> layerContent = null;
    /** How many shells were drawn since the start, by all painters: the slow part of every picture. */
    static final private java.util.concurrent.atomic.AtomicInteger shellsMade = new java.util.concurrent.atomic.AtomicInteger();

    static public int getShellsMade()
    {
        return shellsMade.get();
    }
    private int hubColor;

    /** What lies behind the tinted field, valid for {@link #sceneKey}: the size of both windings in half pixels. */
    private BufferedImage scene = null;
    private java.awt.Rectangle sceneBounds = null;
    private long sceneKey = -1;

    private java.awt.Rectangle movingBounds = null;
    final private java.awt.Rectangle[] reelBounds = new java.awt.Rectangle[2];

    /**
     * Where the two reels turn, in the coordinates of the component: what a running tape changes from one
     * picture to the next. Painting these two parts instead of the whole field between them leaves the
     * window in the middle alone, which is two fifths of the pixels. The windings grow so slowly that the
     * whole picture, which follows twice a second, is early enough for them. Null before the first picture.
     */
    public java.awt.Rectangle[] getMovingParts()
    {
        if (this.movingBounds == null || this.reelBounds[0] == null)
            return null;

        return new java.awt.Rectangle[] { new java.awt.Rectangle(this.reelBounds[0]), new java.awt.Rectangle(this.reelBounds[1]) };
    }

    /**
     * Where the reels and the tape were painted last, in the coordinates of the component. While the tape
     * runs only this part has to be painted again. Null before the first picture.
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

    static private Shape circle(double x, double y, double radius)
    {
        return new Ellipse2D.Double(x - radius, y - radius, 2 * radius, 2 * radius);
    }

    static private Color mix(Color from, Color to, double share)
    {
        return new Color((int) Math.round(from.getRed() + (to.getRed() - from.getRed()) * share),
                (int) Math.round(from.getGreen() + (to.getGreen() - from.getGreen()) * share),
                (int) Math.round(from.getBlue() + (to.getBlue() - from.getBlue()) * share));
    }

    static private Color lighter(Color color, double share)
    {
        return mix(color, Color.white, share);
    }

    static private Color darker(Color color, double share)
    {
        return mix(color, Color.black, share);
    }

    static private Color black(double opacity)
    {
        return new Color(0, 0, 0, (int) Math.round(255 * opacity));
    }

    static private Color white(double opacity)
    {
        return new Color(255, 255, 255, (int) Math.round(255 * opacity));
    }

    static private BasicStroke line(double width, double scale)
    {
        return new BasicStroke((float) Math.max(0.5, width * scale));
    }

    /**
     * An edge under light from the upper left. A raised form gets a light edge at the upper left and a dark
     * one at the lower right, a recessed one the other way round. Two steps of half the strength each make
     * the edge soft.
     */
    static private void edge(Graphics2D g2, Shape form, double depth, boolean raised, double light, double dark)
    {
        for (int step = 1; step <= 2; step ++)
        {
            double shift = depth * step / 2;

            Area upperLeft = new Area(form);
            upperLeft.subtract(new Area(AffineTransform.getTranslateInstance(shift, shift).createTransformedShape(form)));

            Area lowerRight = new Area(form);
            lowerRight.subtract(new Area(AffineTransform.getTranslateInstance(-shift, -shift).createTransformedShape(form)));

            g2.setColor(raised ? white(light / 2) : black(dark / 2));
            g2.fill(upperLeft);
            g2.setColor(raised ? black(dark / 2) : white(light / 2));
            g2.fill(lowerRight);
        }
    }

    /** Fine grain, as plastic and paper have it: every pixel a little lighter or darker. Always the same. */
    static private BufferedImage grain(int width, int height, int strength, long seed)
    {
        java.util.Random random = new java.util.Random(seed);

        int[] pixels = new int[width * height];

        for (int n = 0; n < pixels.length; n ++)
        {
            int value = random.nextInt(2 * strength + 1) - strength;

            pixels[n] = value >= 0 ? (value << 24) | 0xffffff : (-value << 24);
        }

        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);

        image.setRGB(0, 0, width, height, pixels, 0, width);

        return image;
    }

    /** Blurs the opacity of a black picture: averaged three times, which comes close to a bell curve. */
    static private void blur(BufferedImage image, int radius)
    {
        int w = image.getWidth(), h = image.getHeight();

        if (radius < 1 || w < 2 || h < 2)
            return;

        int[] pixels = image.getRGB(0, 0, w, h, null, 0, w);
        int[] opacity = new int[w * h], other = new int[w * h];

        for (int n = 0; n < pixels.length; n ++)
            opacity[n] = pixels[n] >>> 24;

        int size = 2 * radius + 1;

        for (int pass = 0; pass < 3; pass ++)
        {
            for (int y = 0; y < h; y ++)
            {
                long sum = 0;

                for (int x = -radius; x < w; x ++)
                {
                    if (x + radius < w)
                        sum += opacity[y * w + x + radius];
                    if (x - radius - 1 >= 0)
                        sum -= opacity[y * w + x - radius - 1];
                    if (x >= 0)
                        other[y * w + x] = (int) (sum / size);
                }
            }

            for (int x = 0; x < w; x ++)
            {
                long sum = 0;

                for (int y = -radius; y < h; y ++)
                {
                    if (y + radius < h)
                        sum += other[(y + radius) * w + x];
                    if (y - radius - 1 >= 0)
                        sum -= other[(y - radius - 1) * w + x];
                    if (y >= 0)
                        opacity[y * w + x] = (int) (sum / size);
                }
            }
        }

        for (int n = 0; n < pixels.length; n ++)
            pixels[n] = opacity[n] << 24;

        image.setRGB(0, 0, w, h, pixels, 0, w);
    }

    /**
     * Everything of a cassette that is to be seen on its shell. As long as this stays the same the shell is
     * not drawn again: not when the window is shown, not when another cassette is added, not after the deck.
     * Whatever a label prints in addition has to be added here.
     */
    static private java.util.List<Object> contentOf(CassetteDesignDataModel model, CassetteSide side)
    {
        return java.util.Arrays.asList(model.getDesign(), model.getCaseColor(), model.getLabelColor()[0], model.getLabelColor()[1], model.getTextColor(),
                model.getHeaderFont(), model.getBodyTextFont(), side.getSide(), side.getHeaderLine(), side.getBodyText(),
                side.getChannelQuality(), side.getQualityBitRate(), side.getDurationAsSecs() / 60);
    }

    /**
     * Makes sure the layers fit this transform. They are as large as the cassette with its shadow and remember
     * the scale and the position within a pixel they were made for: a cassette can move by whole pixels
     * (scrolling) without being made again, and is made again by itself when the scale changes.
     */
    private void prepareLayers(AffineTransform tx2, CassetteDesignDataModel cassettePainterDataModel, CassetteSide cassetteSide)
    {
        double[] key = new double[] { tx2.getScaleX(), tx2.getScaleY(), tx2.getShearX(), tx2.getShearY(),
                tx2.getTranslateX() - Math.floor(tx2.getTranslateX()), tx2.getTranslateY() - Math.floor(tx2.getTranslateY()) };

        java.awt.Rectangle bounds = tx2.createTransformedShape(new Rectangle2D.Double(
                -CASSETTE_IMAGE_SIZE.width / 2. - SHADOW_LEFT, -SHADOW_TOP,
                CASSETTE_IMAGE_SIZE.width + SHADOW_LEFT + SHADOW_RIGHT, CASSETTE_IMAGE_SIZE.height + SHADOW_TOP + SHADOW_BOTTOM)).getBounds();

        java.util.List<Object> content = contentOf(cassettePainterDataModel, cassetteSide);

        boolean valid = this.shell != null && this.layerKey != null && content.equals(this.layerContent);

        for (int n = 0; valid && n < key.length; n ++)
            valid = Math.abs(key[n] - this.layerKey[n]) < (n < 4 ? 1e-9 : 1e-3);

        int spoolColor = cassettePainterDataModel.getSpoolColor().getRGB();

        if (!valid || spoolColor != this.hubColor)
        {
            for (BufferedImage[] hub : this.hubs)
                java.util.Arrays.fill(hub, null);

            this.scene = null;
            this.hubColor = spoolColor;
        }

        for (int i = 0; i < 2; i ++)
        {
            this.hubBounds[i] = tx2.createTransformedShape(circle((i == 0 ? 1 : -1) * SPOOL_CENTER.getX(), SPOOL_CENTER.getY(), SPOOL_RADIUS)).getBounds();
            this.hubBounds[i].grow(1, 1);
        }

        this.sceneBounds = tx2.createTransformedShape(LABEL_HOLE).getBounds();
        this.sceneBounds.grow(1, 1);

        for (int i = 0; i < 2; i ++)
        {
            // as far as the long mark reaches, with half its width and a pixel
            this.reelBounds[i] = tx2.createTransformedShape(circle((i == 0 ? 1 : -1) * SPOOL_CENTER.getX(), SPOOL_CENTER.getY(), REEL_LONG_MARK_END + 2.6)).getBounds();
            this.reelBounds[i].grow(2, 2);
            this.reelBounds[i] = this.reelBounds[i].intersection(this.sceneBounds);
        }

        this.shellX = bounds.x;
        this.shellY = bounds.y;

        if (valid)
            return;

        this.layerKey = key;
        this.layerContent = content;
        shellsMade.incrementAndGet();

        AffineTransform imageTransform = AffineTransform.getTranslateInstance(-bounds.x, -bounds.y);
        imageTransform.concatenate(tx2);

        this.shell = this.renderShell(Math.max(1, bounds.width), Math.max(1, bounds.height), imageTransform, cassettePainterDataModel, cassetteSide);
    }

    /** The shell of the cassette with its shadow: everything that never moves, with holes for the reel hubs. */
    private BufferedImage renderShell(int width, int height, AffineTransform tx, CassetteDesignDataModel model, CassetteSide cassetteSide)
    {
        final double scale = Math.abs(tx.getScaleX());
        final Color caseColor = model.getCaseColor();
        final Shape outline = tx.createTransformedShape(CASSETTE_OUTLINE);
        final Rectangle2D outlineBounds = outline.getBounds2D();
        final BufferedImage grain = grain(width, height, 10, 7);

        BufferedImage body = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);

        Graphics2D g2 = body.createGraphics();

        try
        {
            setQuality(g2);

            // the grips at the sides
            g2.setColor(darker(model.getLateralColor(), 0.15));
            g2.fill(tx.createTransformedShape(LEFT_LATERAL));
            g2.fill(tx.createTransformedShape(RIGHT_LATERAL));

            // the case: lighter at the top, grain, a soft gloss at the top and one streak of light across
            g2.setPaint(new java.awt.GradientPaint(0, (float) outlineBounds.getMinY(), lighter(caseColor, 0.16),
                    0, (float) outlineBounds.getMaxY(), darker(caseColor, 0.22)));
            g2.fill(outline);

            g2.setClip(outline);
            g2.drawImage(grain, 0, 0, null);

            g2.setPaint(new java.awt.LinearGradientPaint(tx.transform(new Point2D.Double(0, 0), null), tx.transform(new Point2D.Double(0, 150), null),
                    new float[] { 0f, 0.25f, 1f }, new Color[] { white(0.18), white(0.08), white(0) }));
            g2.fill(outline);

            Path2D.Double streak = new Path2D.Double();
            streak.moveTo(-330, 0);
            streak.lineTo(-150, 0);
            streak.lineTo(-360, 483);
            streak.lineTo(-540, 483);
            streak.closePath();

            g2.setPaint(new java.awt.LinearGradientPaint(tx.transform(new Point2D.Double(-380, 240), null), tx.transform(new Point2D.Double(-200, 240), null),
                    new float[] { 0f, 0.5f, 1f }, new Color[] { white(0), white(0.085), white(0) }));
            g2.fill(tx.createTransformedShape(streak));
            g2.setClip(null);

            // the label: paper, slightly recessed
            Shape labelOutline = createAdvancedSymmetricalShape(340, 38, 357, 32);

            Area label = new Area(labelOutline);
            label.subtract(new Area(LABEL_HOLE));

            Shape labelForm = tx.createTransformedShape(label);

            g2.setColor(new Color(0xf3efe4));
            g2.fill(labelForm);

            g2.setClip(labelForm);

            try (ScopedAffineTransform sat = new ScopedAffineTransform(tx))
            {
                tx.translate(-340, 38);

                model.paintLabel(g2, tx, cassetteSide, 680, 320);
            }

            g2.setClip(labelForm);
            g2.drawImage(grain(width, height, 4, 21), 0, 0, null);
            g2.setPaint(new java.awt.GradientPaint(0, (float) outlineBounds.getMinY(), new Color(255, 250, 235, 0),
                    0, (float) outlineBounds.getMaxY(), new Color(120, 90, 40, 16)));
            g2.fill(labelForm);
            g2.setClip(null);

            Shape labelEdge = tx.createTransformedShape(labelOutline);

            edge(g2, labelEdge, 2.2 * scale, false, 0.30, 0.50);
            g2.setColor(black(0.47));
            g2.setStroke(line(0.8, scale));
            g2.draw(labelEdge);

            // the field around the reels: tinted plastic one can look through, in its middle the clear window
            Area field = new Area(LABEL_HOLE);
            field.subtract(new Area(circle(SPOOL_CENTER.getX(), SPOOL_CENTER.getY(), SPOOL_RADIUS)));
            field.subtract(new Area(circle(-SPOOL_CENTER.getX(), SPOOL_CENTER.getY(), SPOOL_RADIUS)));

            Area tinted = new Area(field);
            tinted.subtract(new Area(CENTER_RECT_CLIP));

            Color tint = darker(caseColor, 0.35);

            g2.setComposite(java.awt.AlphaComposite.Src);
            g2.setColor(new Color(tint.getRed(), tint.getGreen(), tint.getBlue(), 128));
            g2.fill(tx.createTransformedShape(tinted));
            g2.setColor(white(0.055));
            g2.fill(tx.createTransformedShape(CENTER_RECT_CLIP));
            g2.setComposite(java.awt.AlphaComposite.SrcOver);

            // what the plastic of the field mirrors
            g2.setClip(tx.createTransformedShape(field));

            for (double[] band : new double[][] { { -205, 46, 0.26 }, { -140, 14, 0.17 }, { 96, 30, 0.15 }, { 150, 9, 0.11 } })
            {
                Path2D.Double mirror = new Path2D.Double();
                mirror.moveTo(band[0] + 62, 150);
                mirror.lineTo(band[0] + 62 + band[1], 150);
                mirror.lineTo(band[0] + band[1], 294);
                mirror.lineTo(band[0], 294);
                mirror.closePath();

                g2.setPaint(new java.awt.LinearGradientPaint(tx.transform(new Point2D.Double(band[0] + 31, 222), null),
                        tx.transform(new Point2D.Double(band[0] + 31 + band[1], 222), null),
                        new float[] { 0f, 0.5f, 1f }, new Color[] { white(0), white(band[2]), white(0) }));
                g2.fill(tx.createTransformedShape(mirror));
            }

            g2.setClip(null);

            Shape fieldEdge = tx.createTransformedShape(LABEL_HOLE);

            edge(g2, fieldEdge, 2.4 * scale, false, 0.35, 0.60);
            g2.setColor(black(0.67));
            g2.setStroke(line(1.1, scale));
            g2.draw(fieldEdge);

            // the frame of the window and the scale below it
            Shape window = tx.createTransformedShape(new RoundRectangle2D.Double(CENTER_RECT_CLIP.x, CENTER_RECT_CLIP.y, CENTER_RECT_CLIP.width, CENTER_RECT_CLIP.height, 6, 6));

            edge(g2, window, 1.6 * scale, false, 0.40, 0.60);
            g2.setColor(black(0.59));
            g2.setStroke(line(0.9, scale));
            g2.draw(window);

            g2.setColor(white(0.59));

            for (int n = 0; n <= 10; n ++)
            {
                double x = CENTER_RECT_CLIP.x + 8 + n * (CENTER_RECT_CLIP.width - 16) / 10;

                g2.fill(tx.createTransformedShape(new Rectangle2D.Double(x - 0.6, CENTER_RECT_CLIP.y + CENTER_RECT_CLIP.height + 5, 1.2, n % 5 == 0 ? 8 : 4.5)));
            }

            // the trapezoid with its fine ribs and the openings for the tape
            Shape trapezoid = tx.createTransformedShape(CASSETTE_TRAPEZOID);
            Rectangle2D trapezoidBounds = trapezoid.getBounds2D();

            g2.setPaint(new java.awt.GradientPaint(0, (float) trapezoidBounds.getMinY(), lighter(model.getTrapezoidColor(), 0.10),
                    0, (float) trapezoidBounds.getMaxY(), darker(model.getTrapezoidColor(), 0.30)));
            g2.fill(trapezoid);

            g2.setClip(trapezoid);
            g2.drawImage(grain, 0, 0, null);
            g2.setClip(null);

            for (int n = 0; n < 4; n ++)
            {
                double y = 386 + n * 5.5, half = 232 + (y - 378) * 30 / 105 - 24;

                for (int side = -1; side <= 1; side += 2)                // a gap around the screw in the middle
                {
                    double x = side < 0 ? -half : 24;

                    g2.setColor(black(0.27));
                    g2.fill(tx.createTransformedShape(new Rectangle2D.Double(x, y, half - 24, 1.3)));
                    g2.setColor(white(0.13));
                    g2.fill(tx.createTransformedShape(new Rectangle2D.Double(x, y + 1.3, half - 24, 1.0)));
                }
            }

            edge(g2, trapezoid, 2.0 * scale, true, 0.30, 0.45);
            g2.setColor(black(0.59));
            g2.setStroke(line(0.9, scale));
            g2.draw(trapezoid);

            for (Shape trapozoidHole : TRAPEZOID_HOLES)
            {
                Shape hole = tx.createTransformedShape(trapozoidHole);

                g2.setComposite(java.awt.AlphaComposite.Src);
                g2.setColor(black(0.59));                              // a dark shaft, what lies behind shimmers through
                g2.fill(hole);
                g2.setComposite(java.awt.AlphaComposite.SrcOver);

                edge(g2, hole, 2.4 * scale, false, 0.30, 0.65);
                g2.setColor(black(0.82));
                g2.setStroke(line(1.0, scale));
                g2.draw(hole);
            }

            for (Point2D p : SCREW_CENTERS)
                createScrew(g2, tx, p.getX(), p.getY(), SCREW_RADIUS, scale);

            // the bevel all around
            edge(g2, outline, 3.0 * scale, true, 0.42, 0.50);
            g2.setColor(black(0.75));
            g2.setStroke(line(1.0, scale));
            g2.draw(outline);
        }
        finally
        {
            g2.dispose();
        }

        // the shadow below the cassette, then the body with holes for the hubs, then what the rim of each hole
        // throws onto the hub below it
        BufferedImage shadow = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);

        g2 = shadow.createGraphics();
        setQuality(g2);
        g2.setColor(Color.black);
        g2.fill(AffineTransform.getTranslateInstance(5 * scale, 13 * scale).createTransformedShape(outline));
        g2.dispose();

        blur(shadow, (int) Math.round(9 * scale));

        BufferedImage shell = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);

        g2 = shell.createGraphics();

        try
        {
            setQuality(g2);

            Area visible = new Area(new java.awt.Rectangle(0, 0, width, height));

            Area shaded = new Area(visible);
            shaded.subtract(new Area(tx.createTransformedShape(LABEL_HOLE)));

            g2.setClip(shaded);                                          // no shadow on what shows through the tinted field
            g2.setComposite(java.awt.AlphaComposite.getInstance(java.awt.AlphaComposite.SRC_OVER, 0.62f));
            g2.drawImage(shadow, 0, 0, null);
            g2.setComposite(java.awt.AlphaComposite.SrcOver);

            for (int i = 0; i < 2; i ++)
                visible.subtract(new Area(tx.createTransformedShape(circle((i == 0 ? 1 : -1) * SPOOL_CENTER.getX(), SPOOL_CENTER.getY(), SPOOL_RADIUS))));

            g2.setClip(visible);
            g2.drawImage(body, 0, 0, null);
            g2.setClip(null);

            for (int i = 0; i < 2; i ++)
            {
                Shape hole = tx.createTransformedShape(circle((i == 0 ? 1 : -1) * SPOOL_CENTER.getX(), SPOOL_CENTER.getY(), SPOOL_RADIUS));

                edge(g2, hole, 3.4 * scale, false, 0, 0.60);
                g2.setColor(black(0.82));
                g2.setStroke(line(1.2, scale));
                g2.draw(hole);
            }
        }
        finally
        {
            g2.dispose();
        }

        return shell;
    }

    /**
     * The picture of one hub (0 right, 1 left) in one of its positions, made when it is first needed: the dark
     * shaft, the spindle of the drive with its three wings, and the ring with six teeth that it turns.
     */
    private BufferedImage getHub(int i, int step, AffineTransform tx2, Color spoolColor)
    {
        if (this.hubs[i][step] != null)
            return this.hubs[i][step];

        java.awt.Rectangle bounds = this.hubBounds[i];

        BufferedImage hub = new BufferedImage(Math.max(1, bounds.width), Math.max(1, bounds.height), BufferedImage.TYPE_INT_ARGB);

        AffineTransform tx = AffineTransform.getTranslateInstance(-bounds.x, -bounds.y);
        tx.concatenate(tx2);
        tx.translate((i == 0 ? 1 : -1) * SPOOL_CENTER.getX(), SPOOL_CENTER.getY());

        final double scale = Math.abs(tx.getScaleX());
        final double angle = 2 * Math.PI * -step / 60;

        Graphics2D g2 = hub.createGraphics();

        try
        {
            setQuality(g2);

            Shape shaft = tx.createTransformedShape(circle(0, 0, SPOOL_RADIUS));

            g2.setPaint(new java.awt.RadialGradientPaint(tx.transform(new Point2D.Double(0, 0), null), (float) (SPOOL_RADIUS * scale),
                    new float[] { 0f, 0.7f, 1f }, new Color[] { new Color(0x2c2e31), new Color(0x141516), new Color(0x08090a) }));
            g2.fill(shaft);

            g2.setClip(shaft);

            AffineTransform turned = new AffineTransform(tx);
            turned.rotate(angle);

            g2.setColor(new Color(0x8d9094));

            for (int wing = 0; wing < 3; wing ++)
            {
                g2.fill(turned.createTransformedShape(new RoundRectangle2D.Double(8, -3.2, 17, 6.4, 3, 3)));

                turned.rotate(2 * Math.PI / 3);
            }

            g2.setPaint(new java.awt.RadialGradientPaint(tx.transform(new Point2D.Double(-4, -5), null), (float) (16 * scale),
                    new float[] { 0f, 0.5f, 1f }, new Color[] { new Color(0xfafafa), new Color(0xb4b7ba), new Color(0x5d6064) }));
            g2.fill(tx.createTransformedShape(circle(0, 0, 11)));

            Area ring = new Area(tx.createTransformedShape(circle(0, 0, 47.5)));
            ring.subtract(new Area(tx.createTransformedShape(circle(0, 0, 36.5))));

            for (int tooth = 0; tooth < 6; tooth ++)
            {
                AffineTransform at = new AffineTransform(tx);
                at.rotate(angle + 2 * Math.PI * tooth / 6);

                ring.add(new Area(at.createTransformedShape(new RoundRectangle2D.Double(29, -5, 22, 10, 3, 3))));
            }

            g2.setColor(black(0.43));
            g2.fill(AffineTransform.getTranslateInstance(1.5 * scale, 2 * scale).createTransformedShape(ring));

            g2.setPaint(new java.awt.LinearGradientPaint(tx.transform(new Point2D.Double(-40, -40), null), tx.transform(new Point2D.Double(40, 40), null),
                    new float[] { 0f, 1f }, new Color[] { lighter(spoolColor, 0.35), darker(spoolColor, 0.30) }));
            g2.fill(ring);

            edge(g2, ring, 1.3 * scale, true, 0.55, 0.45);
            g2.setColor(black(0.67));
            g2.setStroke(line(0.9, scale));
            g2.draw(ring);
        }
        finally
        {
            g2.dispose();
        }

        return this.hubs[i][step] = hub;
    }

    /**
     * What lies behind the tinted field and stands still for a while: the light inside of the shell, both
     * windings with their layers and the light on them, and the reel discs. Made again when a winding has
     * changed by half a pixel, which on a running tape is every few seconds.
     */
    private BufferedImage getScene(AffineTransform tx2, Color spoolColor, double progress)
    {
        final double scale = Math.abs(tx2.getScaleX());

        double tapeSizes[] = new double[] {
                TAPE_MIN_SIZE + (TAPE_MAX_SIZE - TAPE_MIN_SIZE) * progress,
                TAPE_MAX_SIZE + (TAPE_MIN_SIZE - TAPE_MAX_SIZE) * progress, };

        long key = Math.round(2 * tapeSizes[0] * scale) * 100003L + Math.round(2 * tapeSizes[1] * scale);

        java.awt.Rectangle bounds = this.sceneBounds;

        if (this.scene != null && this.sceneKey == key && this.scene.getWidth() == bounds.width && this.scene.getHeight() == bounds.height)
            return this.scene;

        BufferedImage scene = new BufferedImage(Math.max(1, bounds.width), Math.max(1, bounds.height), BufferedImage.TYPE_INT_RGB);

        AffineTransform tx = AffineTransform.getTranslateInstance(-bounds.x, -bounds.y);
        tx.concatenate(tx2);

        Graphics2D g2 = scene.createGraphics();

        try
        {
            setQuality(g2);

            g2.setPaint(new java.awt.GradientPaint(0, 0, new Color(0xd6d2c6), 0, bounds.height, new Color(0xb4b0a4)));
            g2.fillRect(0, 0, bounds.width, bounds.height);

            for (int i = 0; i < 2; i ++)
            {
                double x = (i == 0 ? 1 : -1) * SPOOL_CENTER.getX(), y = SPOOL_CENTER.getY();

                Point2D center = tx.transform(new Point2D.Double(x, y), null);
                Shape winding = tx.createTransformedShape(circle(x, y, tapeSizes[i]));

                // the shadow of the winding on the inside of the shell
                g2.setColor(black(0.24));
                g2.fill(AffineTransform.getTranslateInstance(2.5 * scale, 3.5 * scale).createTransformedShape(winding));

                // the winding: fine layers, darker towards its edge
                final int layers = 9;

                float inner = (float) (TAPE_MIN_SIZE / tapeSizes[i]) * 0.98f;
                float[] stops = new float[layers + 2];
                Color[] colors = new Color[layers + 2];

                stops[0] = 0;
                colors[0] = TAPE;

                for (int n = 0; n <= layers; n ++)
                {
                    stops[n + 1] = Math.min(0.9999f, inner + (1 - inner) * n / layers) + 0.00001f * (n + 1);
                    colors[n + 1] = n % 2 == 0 ? lighter(TAPE, 0.07) : darker(TAPE, 0.12);
                }

                stops[layers + 1] = 1f;
                colors[layers + 1] = TAPE_EDGE;

                g2.setPaint(new java.awt.RadialGradientPaint(center, (float) Math.max(1, tapeSizes[i] * scale), stops, colors));
                g2.fill(winding);

                // the light on the winding stands still, because the lamp does
                Area tape = new Area(winding);
                tape.subtract(new Area(tx.createTransformedShape(circle(x, y, TAPE_MIN_SIZE))));

                g2.setClip(tape);

                for (double degrees : new double[] { 118, 298 })
                {
                    double from = Math.toRadians(degrees - 13), to = Math.toRadians(degrees + 13);

                    g2.setPaint(new java.awt.LinearGradientPaint(
                            tx.transform(new Point2D.Double(x + 170 * Math.cos(from), y - 170 * Math.sin(from)), null),
                            tx.transform(new Point2D.Double(x + 170 * Math.cos(to), y - 170 * Math.sin(to)), null),
                            new float[] { 0f, 0.5f, 1f }, new Color[] { new Color(255, 240, 220, 0), new Color(255, 240, 220, 46), new Color(255, 240, 220, 0) }));
                    g2.fill(tx.createTransformedShape(new java.awt.geom.Arc2D.Double(x - 170, y - 170, 340, 340, degrees - 13, 26, java.awt.geom.Arc2D.PIE)));
                }

                g2.setClip(null);

                // the reel disc
                Shape disc = tx.createTransformedShape(circle(x, y, TAPE_MIN_SIZE));

                g2.setPaint(new java.awt.RadialGradientPaint(tx.transform(new Point2D.Double(x - 30, y - 34), null), (float) Math.max(1, 150 * scale),
                        new float[] { 0f, 1f }, new Color[] { lighter(spoolColor, 0.25), darker(spoolColor, 0.22) }));
                g2.fill(disc);
                g2.setColor(black(0.47));
                g2.setStroke(line(1.0, scale));
                g2.draw(disc);
            }
        }
        finally
        {
            g2.dispose();
        }

        this.sceneKey = key;

        return this.scene = scene;
    }

    /** The marks on both reel discs: the only thing behind the tinted field that is drawn for every picture. */
    private void paintMarks(Graphics2D g2, AffineTransform tx2, Color spoolColor, int rotation)
    {
        final double scale = Math.abs(tx2.getScaleX());

        Color markColor = darker(spoolColor, 0.30), longMarkColor = new Color(0xd23a2e);

        // how far a mark can reach beyond its line: half its width, and a pixel
        double reach = 2.6 + 2 / Math.max(1e-6, scale);

        Rectangle2D field = LABEL_HOLE.getBounds2D();
        Rectangle2D.Double seen = new Rectangle2D.Double(field.getX() - reach, field.getY() - reach, field.getWidth() + 2 * reach, field.getHeight() + 2 * reach);

        // All marks are one path and go to the renderer once. Drawn one by one, each of the 46 lines set the
        // renderer up anew, and that cost more than the lines themselves.
        Path2D.Double marks = this.markPath, longMarks = this.longMarkPath;

        marks.reset();
        longMarks.reset();

        Point2D.Double from = new Point2D.Double(), to = new Point2D.Double();

        java.awt.Rectangle asked = g2.getClipBounds();

        for (int i = 0; i < 2; i ++)
        {
            // only the reel that was asked for
            if (asked != null && !asked.intersects(this.reelBounds[i]))
                continue;

            double centerX = (i == 0 ? 1 : -1) * SPOOL_CENTER.getX(), centerY = SPOOL_CENTER.getY();

            for (int r = 0; r < REEL_MARKS; r ++)
            {
                double angle = 2 * Math.PI * (1. * -rotation / 80 + 1. * r / REEL_MARKS);
                double end = r == 0 ? REEL_LONG_MARK_END : REEL_MARK_END;
                double cos = Math.cos(angle), sin = Math.sin(angle);

                from.setLocation(centerX + REEL_MARK_START * cos, centerY + REEL_MARK_START * sin);
                to.setLocation(centerX + end * cos, centerY + end * sin);

                if (!seen.intersectsLine(from.x, from.y, to.x, to.y))
                    continue;

                // The mark as a filled form: a bar with ends of five edges each, which at this size cannot
                // be told from round ones. Along the mark s, across it l.
                Path2D.Double path = r == 0 ? longMarks : marks;

                for (int n = 0; n < MARK_FORM.length; n ++)
                {
                    double s = MARK_FORM[n][0] < 0 ? REEL_MARK_START + MARK_FORM[n][0] + MARK_HALF_WIDTH : end + MARK_FORM[n][0] - MARK_HALF_WIDTH;
                    double l = MARK_FORM[n][1];

                    from.setLocation(centerX + s * cos - l * sin, centerY + s * sin + l * cos);
                    tx2.transform(from, from);

                    if (n == 0)
                        path.moveTo(from.x, from.y);
                    else
                        path.lineTo(from.x, from.y);
                }

                path.closePath();
            }
        }

        g2.setColor(markColor);
        g2.fill(marks);
        g2.setColor(longMarkColor);
        g2.fill(longMarks);
    }

    static final private double MARK_HALF_WIDTH = 2.6;

    /**
     * The outline of a mark. The first value is the place along the mark, negative ones counted from its
     * inner end and positive ones from its outer end, both beyond the end by half the width as a round end
     * is. The second value is the place across it.
     */
    static final private double[][] MARK_FORM = createMarkForm();

    static private double[][] createMarkForm()
    {
        final double w = MARK_HALF_WIDTH;
        final double[] degrees = { 90, 45, 0, -45, -90 };

        double[][] form = new double[2 * degrees.length][];

        for (int n = 0; n < degrees.length; n ++)
        {
            double angle = Math.toRadians(degrees[n]);

            // the inner end, from one side around to the other, then the outer end back
            form[n] = new double[] { -w - w * Math.cos(angle), w * Math.sin(angle) };
            form[degrees.length + n] = new double[] { w + w * Math.cos(angle), -w * Math.sin(angle) };
        }

        return form;
    }

    final private Path2D.Double markPath = new Path2D.Double(), longMarkPath = new Path2D.Double();

    /**
     * Fork: makes the pictures the cassette is put together from, if they are not there yet, without painting
     * them. Different cassettes can be prepared at the same time: every one has a painter of its own.
     */
    void prepare(AffineTransform transform, CassetteDesignDataModel cassettePainterDataModel, CassetteSide cassetteSide, int currentFrame, int frameCount, int rotation)
    {
        AffineTransform tx2 = new AffineTransform(transform);

        tx2.translate(CASSETTE_IMAGE_SIZE.getWidth() / 2, 7);

        this.prepareLayers(tx2, cassettePainterDataModel, cassetteSide);

        Color spoolColor = cassettePainterDataModel.getSpoolColor();

        this.getScene(tx2, spoolColor, frameCount == 0 ? 0 : Math.abs(1. * currentFrame / frameCount));

        for (int i = 0; i < 2; i ++)
            this.getHub(i, Math.floorMod(rotation, HUB_STEPS), tx2, spoolColor);
    }

    public Shape paintCassette(Graphics2D g2, Dimension screenSize, AffineTransform tx2, CassetteDesignDataModel cassettePainterDataModel, CassetteSide cassetteSide, int currentFrame, int frameCount, int rotation)
    {
        // Fork: painting stays inside the area that was asked for. It used to replace that area by its own,
        // so a request for the moving part alone (see getMovingBounds) still painted the whole cassette.
        final Shape outerClip = g2.getClip();

        try (ScopedAffineTransform gast = new ScopedAffineTransform(tx2))
        {
            tx2.translate(CASSETTE_IMAGE_SIZE.getWidth() / 2, 7);

            this.prepareLayers(tx2, cassettePainterDataModel, cassetteSide);

            this.movingBounds = new java.awt.Rectangle(this.sceneBounds);
            this.movingBounds.grow(2, 2);

            if (outerClip == null || outerClip.intersects(this.sceneBounds))
            {
                Color spoolColor = cassettePainterDataModel.getSpoolColor();

                double progress = frameCount == 0 ? 0 : Math.abs(1. * currentFrame / frameCount);

                g2.drawImage(this.getScene(tx2, spoolColor, progress), this.sceneBounds.x, this.sceneBounds.y, null);

                g2.clip(this.sceneBounds);

                Object antialiasing = g2.getRenderingHint(RenderingHints.KEY_ANTIALIASING);
                Object strokeControl = g2.getRenderingHint(RenderingHints.KEY_STROKE_CONTROL);

                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);

                java.awt.Stroke stroke = g2.getStroke();

                this.paintMarks(g2, tx2, spoolColor, rotation);

                g2.setStroke(stroke);
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, antialiasing);
                g2.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, strokeControl);

                int step = Math.floorMod(rotation, HUB_STEPS);

                for (int i = 0; i < 2; i ++)
                    g2.drawImage(this.getHub(i, step, tx2, spoolColor), this.hubBounds[i].x, this.hubBounds[i].y, null);

                g2.setClip(outerClip);
            }

            g2.drawImage(this.shell, this.shellX, this.shellY, null);

            return tx2.createTransformedShape(CASSETTE_OUTLINE);
        }
    }

    /** A cross-head screw of metal in its countersink. Every screw is turned a little differently. */
    private void createScrew(Graphics2D g2, AffineTransform tx, double x, double y, double radius, double scale)
    {
        Shape sink = tx.createTransformedShape(circle(x, y, radius + 2.5));

        g2.setColor(black(0.35));
        g2.fill(sink);

        edge(g2, sink, 1.6 * scale, false, 0.35, 0.55);

        g2.setPaint(new java.awt.RadialGradientPaint(tx.transform(new Point2D.Double(x - 3.5, y - 4), null), (float) Math.max(1, radius * 1.5 * scale),
                new float[] { 0f, 0.45f, 1f }, new Color[] { new Color(0xf2f2ee), new Color(0xa9aaa6), new Color(0x55575a) }));

        Shape head = tx.createTransformedShape(circle(x, y, radius));

        g2.fill(head);
        g2.setColor(black(0.59));
        g2.setStroke(line(0.9, scale));
        g2.draw(head);

        AffineTransform turned = new AffineTransform(tx);
        turned.translate(x, y);
        turned.rotate(Math.PI / 6 + x * 0.01 + y * 0.013);

        for (int slot = 0; slot < 2; slot ++)
        {
            Shape form = turned.createTransformedShape(new RoundRectangle2D.Double(-8, -1.7, 16, 3.4, 2, 2));

            g2.setColor(new Color(0x2a2b2d));
            g2.fill(form);

            edge(g2, form, 0.8 * scale, false, 0.5, 0.6);

            turned.rotate(Math.PI / 2);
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
