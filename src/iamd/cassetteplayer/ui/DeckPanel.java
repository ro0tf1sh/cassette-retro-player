package iamd.cassetteplayer.ui;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;
import java.util.ArrayList;

import javax.swing.JComponent;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.ToolTipManager;

import iamd.cassetteplayer.Cassette;
import iamd.cassetteplayer.CassetteSide;
import iamd.cassetteplayer.audio.LevelMeter;
import iamd.cassetteplayer.audio.TapeMachine;
import iamd.cassetteplayer.audio.MP3FilePlayerWrapper;
import iamd.cassetteplayer.model.CassetteLibraryDataModel;
import iamd.cassetteplayer.model.CassettePlayerDataModel;
import iamd.cassetteplayer.model.DeckSettings;

/**
 * Fork: the front panel of the deck between the cassette and the transport keys: tape counter with
 * reset key, time, two level meters, the title under the head and the switches. Everything is painted, the
 * panel is designed for a width of {@link #REF_WIDTH} and scales with the window.
 */
@SuppressWarnings("serial")
public class DeckPanel extends JComponent
{
    public interface Listener
    {
        /** Wind to the start of the next (+1) or of this or the previous (-1) track and play. */
        public void onSearchTrack(int direction);

        /** A switch was moved. */
        public void onSettingsChanged();

        /** A key of the panel was pressed (for the click of the mechanism). */
        public void onKeyPressed();

        /** Show or hide the case of the cassette with its track list. */
        public void onCaseKey();

        /** The record key: start a take, or end the running one. */
        default public void onRecordKey() { }

        /** The find key: search a track in all cassettes. */
        default public void onFindKey() { }

        /** The mini key: show the player as a small window that stays on top. */
        default public void onMiniKey() { }
    }

    static final public int REF_WIDTH = 1004, REF_HEIGHT = 132;
    static final private double MIN_SCALE = 0.45, MAX_SCALE = 1.35;

    /** Level that puts the needle on 0 VU, in dB below full scale. Loud modern masters sit around here. */
    static final private double ZERO_VU_DB = -11;
    /** Time constant of the needle. A VU meter needs about 300 ms to reach its reading, four of these. */
    static final private double NEEDLE_SECONDS = 0.075;

    static final private Color PANEL_TOP = new Color(0x2e3035), PANEL_BOTTOM = new Color(0x1c1d20);
    static final private Color TEXT = new Color(0xb9bcc2), TEXT_DIM = new Color(0x7d8088);
    static final protected Color AMBER = new Color(0xffb000), RED = new Color(0xe5484d), GREEN = new Color(0x53d769);
    static final private Color KEY = new Color(0x3a3c42), KEY_DARK = new Color(0x121315);
    static final private Color FACE_TOP = new Color(0xf4ecd2), FACE_BOTTOM = new Color(0xe2d5ab);

    /** A place on the panel that reacts to the mouse. Collected anew with every repaint. */
    static private class Hit
    {
        final Shape shape;
        final Runnable action;
        final String tip;

        Hit(Shape shape, String tip, Runnable action)
        {
            this.shape = shape;
            this.tip = tip;
            this.action = action;
        }
    }


    // Fork: the three sources of a take, in the order of Recorder.Source: on the key, in the tip of REC, in the tip of the key
    static final private String[] RECORD_KEY = { "PC", "MIC", "P+M" };
    static final private String[] RECORD_WHAT = { "what the computer is playing", "the microphone", "what the computer is playing and the microphone together" };
    static final private String[] RECORD_SOURCE = { "what the computer is playing", "the microphone (the default input of the computer)",
            "what the computer is playing and the microphone, mixed (in a call that is the others and you)" };
    final private ArrayList<Listener> listeners = new ArrayList<Listener>();
    final private ArrayList<Hit> hits = new ArrayList<Hit>();

    final protected CassetteLibraryDataModel libraryDataModel;
    final protected CassettePlayerDataModel playerDataModel;
    final protected DeckSettings settings;
    final protected TapeMachine tapeMachine;
    private java.util.function.BooleanSupplier caseShown = null;
    private iamd.cassetteplayer.audio.Recorder recorder = null;

    private double scale = 1, offsetX = 0;

    /** Needle positions, 0 = rest, 1 = 0 VU. */
    final private double[] needle = new double[2];
    final private long[] peakUntil = new long[2];
    private long lastTick = System.nanoTime();

    // What moves all the time (counter, time, needles) is on the left, x 0..532 of the panel. Only this part
    // is painted again 20 times a second, and only if something in it has moved. The whole panel follows
    // every 0.4 seconds and at once after a click. Painting everything every time cost a fifth of a core.
    static final private double FAST_WIDTH = 532;
    /** Every so many ticks (0.1 seconds) the still part is looked at, and at the latest after SLOW_LIMIT ticks made again. */
    static final private int SLOW_EVERY = 2, SLOW_LIMIT = 40;
    private int slowTicks = 0;
    final private double[] paintedNeedle = { -1, -1 };
    final private boolean[] paintedPeak = new boolean[2];
    private double paintedCounter = Double.NaN;

    private java.awt.Rectangle getFastRegion()
    {
        return new java.awt.Rectangle(0, 0, (int) Math.floor(this.offsetX + FAST_WIDTH * this.scale), this.getHeight());
    }

    private boolean hasMoved()
    {
        long now = System.nanoTime();

        for (int channel = 0; channel < 2; channel ++)
        {
            if (Math.abs(this.needle[channel] - this.paintedNeedle[channel]) > 0.002 || (now < this.peakUntil[channel]) != this.paintedPeak[channel])
                return true;
        }

        // also true while it was never painted (NaN)
        return !(Math.abs(this.getCounter() - this.paintedCounter) < 0.004);
    }

    private CassetteSide counterSide = null;
    private double counterZero = 0;

    public DeckPanel(CassetteLibraryDataModel libraryDataModel, CassettePlayerDataModel playerDataModel, DeckSettings settings, TapeMachine tapeMachine)
    {
        this.tapeMachine = tapeMachine;
        this.libraryDataModel = libraryDataModel;
        this.playerDataModel = playerDataModel;
        this.settings = settings;

        this.setFocusable(false);
        this.setOpaque(true);

        ToolTipManager.sharedInstance().registerComponent(this);

        this.addMouseListener(new MouseAdapter()
        {
            @Override
            public void mousePressed(MouseEvent e)
            {
                if (!SwingUtilities.isLeftMouseButton(e))
                    return;

                if (overVolume(e))
                {
                    volumeHeld = true;
                    setVolumeAt(e);

                    return;
                }

                Hit hit = findHit(e);

                if (hit != null && hit.action != null)
                {
                    for (Listener listener : listeners)
                        listener.onKeyPressed();

                    hit.action.run();
                    repaint();
                }
            }
        });

        this.addMouseListener(new MouseAdapter()
        {
            @Override
            public void mouseReleased(MouseEvent e)
            {
                volumeHeld = false;
            }
        });

        this.addMouseMotionListener(new java.awt.event.MouseMotionAdapter()
        {
            @Override
            public void mouseDragged(MouseEvent e)
            {
                if (volumeHeld)
                    setVolumeAt(e);
            }
        });

        this.addMouseWheelListener(new java.awt.event.MouseWheelListener()
        {
            @Override
            public void mouseWheelMoved(java.awt.event.MouseWheelEvent e)
            {
                // over the fader the wheel moves it; anywhere else on the panel the wheel is passed on untouched
                if (volume != null && overVolume(e))
                    volume.setValue(volume.getValue() - (int) Math.round(2 * e.getPreciseWheelRotation()));
                else if (getParent() != null)
                    getParent().dispatchEvent(SwingUtilities.convertMouseEvent(DeckPanel.this, e, getParent()));
            }
        });

        // 20 pictures a second: the needles are damped like real ones, more would not be seen
        Timer timer = new Timer(50, new ActionListener()
        {
            @Override
            public void actionPerformed(ActionEvent e)
            {
                tick();
            }
        });

        timer.setRepeats(true);
        timer.start();
    }

    public void addListener(Listener listener)
    {
        this.listeners.add(listener);
    }

    protected void fireSettingsChanged()
    {
        for (Listener listener : this.listeners)
            listener.onSettingsChanged();
    }

    private Hit findHit(MouseEvent e)
    {
        double x = (e.getX() - this.offsetX) / this.scale, y = e.getY() / this.scale;

        for (Hit hit : this.hits)
        {
            if (hit.shape.contains(x, y))
                return hit;
        }

        return null;
    }

    @Override
    public String getToolTipText(MouseEvent e)
    {
        Hit hit = findHit(e);

        // The tip itself stays English: keys are found by it (press). Shown is its translation.
        return hit != null ? iamd.cassetteplayer.Texts.sentences(hit.tip) : null;
    }

    private double getScaleFor(int width)
    {
        return Math.max(MIN_SCALE, Math.min(MAX_SCALE, 1. * width / REF_WIDTH));
    }

    @Override
    public Dimension getPreferredSize()
    {
        int width = this.getParent() != null && this.getParent().getWidth() > 0 ? this.getParent().getWidth() : REF_WIDTH;

        return new Dimension(width, (int) Math.ceil(REF_HEIGHT * getScaleFor(width)));
    }

    private void tick()
    {
        long now = System.nanoTime();
        double seconds = Math.min(0.2, (now - this.lastTick) / 1e9);

        this.lastTick = now;

        if (!this.isShowing())
            return;

        this.advance(seconds);

        // The height follows the width of the window
        if (this.getHeight() != this.getPreferredSize().height)
            this.revalidate();

        // The whole panel when something of its still part changed, looked at every 0.1 seconds, and every
        // two seconds in any case. It used to be made again 2.5 times a second whether or not anything changed.
        if (++ this.slowTicks % SLOW_EVERY == 0)
        {
            String shown = this.getStillState();

            if (!shown.equals(this.shownStillState) || this.slowTicks >= SLOW_LIMIT)
            {
                this.slowTicks = 0;
                this.shownStillState = shown;
                this.repaint();

                return;
            }
        }

        if (this.hasMoved())
            this.repaint(this.getFastRegion());
    }

    private String shownStillState = null;

    /** What the still part of the panel shows and what changes without a key being pressed. */
    private String getStillState()
    {
        StringBuilder state = new StringBuilder();
        Cassette cassette = this.libraryDataModel.getCurrentCassette();

        state.append(this.playerDataModel.getStatus()).append('|').append(this.getWidth()).append('|').append(this.volume != null ? this.volume.getValue() : -1).append('|');

        if (cassette != null)
        {
            CassetteSide side = cassette.getCurrentCassetteSide();

            state.append(System.identityHashCode(cassette)).append(side.getSide()).append(side.getCurrentTrackIndex()).append('/').append(side.getAudioPlayers().size());
        }

        boolean recording = this.isRecording();

        state.append('|').append(recording);

        if (this.recorder != null)
        {
            state.append(this.recorder.isAvailable());

            if (recording)
                state.append((int) this.recorder.getSeconds()).append(this.recorder.isStopping()).append(System.nanoTime() / 400_000_000L % 2);
        }

        TapeMachine.State machine = this.tapeMachine.getState();

        state.append('|').append(machine).append(this.tapeMachine.getLastError()).append(this.tapeMachine.hasSettings()).append(this.settings.isTapeStage());

        if (machine == TapeMachine.State.BUSY)
            state.append(System.nanoTime() / 300_000_000L % 2);

        return state.toString();
    }

    /** Moves the needles on by this time. Separate from the timer so a test can call it. */
    public void advance(double seconds)
    {
        long now = System.nanoTime();
        double follow = 1 - Math.exp(-seconds / NEEDLE_SECONDS);

        for (int channel = 0; channel < 2; channel ++)
        {
            double target = Math.min(1.6, Math.pow(10, (LevelMeter.getLevelDb(channel) - ZERO_VU_DB) / 20));

            this.needle[channel] += (target - this.needle[channel]) * follow;

            if (this.needle[channel] > Math.pow(10, 3. / 20))
                this.peakUntil[channel] = now + 350_000_000L;
        }
    }

    /** Position of the needle of a channel for a test: 0 = rest, 1 = 0 VU. */
    public double getNeedle(int channel)
    {
        return this.needle[channel];
    }

    // ---------------------------------------------------------------- counter

    /**
     * Reading of a mechanical tape counter: it counts the turns of the take-up reel, which runs fast while
     * the reel is empty and slow when it is full. So the counter is not a clock, as on a real deck.
     *
     * @param position seconds from the start of the side
     * @param duration length of the side in seconds
     */
    static public double getCounterReading(double position, double duration)
    {
        if (duration <= 0 || position <= 0)
            return 0;

        // Hub 11 mm, full reel 25 mm, 4.76 cm/s. The thickness of the tape follows from the length of the side.
        final double hub = 0.011, full = 0.025, speed = 0.0476;
        double thickness = Math.PI * (full * full - hub * hub) / (speed * duration);
        double radius = Math.sqrt(hub * hub + speed * thickness * Math.min(position, duration) / Math.PI);

        // The counter is geared down: one count for two turns
        return (radius - hub) / thickness / 2;
    }

    private CassetteSide getSide()
    {
        Cassette cassette = this.libraryDataModel.getCurrentCassette();

        return cassette != null ? cassette.getCurrentCassetteSide() : null;
    }

    /** What the counter shows, 0 to 999.99. It wraps like the real thing: below zero comes 999. */
    public double getCounter()
    {
        CassetteSide side = getSide();

        if (side == null)
            return 0;

        // Another cassette or the other side: the counter starts anew
        if (side != this.counterSide)
        {
            this.counterSide = side;
            this.counterZero = 0;
        }

        double reading = getCounterReading(side.getPositionSeconds() + getTakeSeconds(), side.getDurationSeconds() + getTakeSeconds()) - this.counterZero;

        return ((reading % 1000) + 1000) % 1000;
    }

    /** The counter without its wrap at 999: negative before the place where it was set to 000. */
    public double getCounterUnwrapped()
    {
        getCounter();

        CassetteSide side = getSide();

        return side == null ? 0 : getCounterReading(side.getPositionSeconds() + getTakeSeconds(), side.getDurationSeconds() + getTakeSeconds()) - this.counterZero;
    }

    public void resetCounter()
    {
        CassetteSide side = getSide();

        if (side != null)
        {
            this.counterSide = side;
            this.counterZero = getCounterReading(side.getPositionSeconds() + getTakeSeconds(), side.getDurationSeconds() + getTakeSeconds());
        }
    }

    // ---------------------------------------------------------------- painting

    /** The panel without what moves, and the picture that goes to the screen. */
    private java.awt.image.BufferedImage still = null, frame = null;

    static private void setQuality(Graphics2D g2)
    {
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        g2.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
    }

    /**
     * The panel is made in pictures in memory and then copied to the screen. Painted straight to the screen,
     * every smoothed shape went to the display server as a mask of its own.
     *
     * There are two layers. Everything that stands still (the plate, the faces of the meters with their
     * scales, the keys, the display) is one picture, made again only when the whole panel is asked for (a key was pressed, or tick() saw that it shows something else). What
     * moves (the needles, the peak lamps, the wheels of the counter, the time) is painted on a copy of it. A
     * running tape asks for the moving part alone, 20 times a second, and that is then a copy and a few lines.
     */
    @Override
    protected void paintComponent(Graphics g)
    {
        int width = this.getWidth(), height = this.getHeight();

        if (width <= 0 || height <= 0)
            return;

        // as sharp as the screen: on a display with scaling the pictures have that many more pixels
        java.awt.GraphicsConfiguration configuration = ((Graphics2D) g).getDeviceConfiguration();
        double pixels = configuration == null ? 1 : Math.max(1, configuration.getDefaultTransform().getScaleX());
        int frameWidth = (int) Math.ceil(width * pixels), frameHeight = (int) Math.ceil(height * pixels);
        java.awt.Rectangle asked = g.getClipBounds();

        if (this.frame == null || this.frame.getWidth() != frameWidth || this.frame.getHeight() != frameHeight)
        {
            this.still = new java.awt.image.BufferedImage(frameWidth, frameHeight, java.awt.image.BufferedImage.TYPE_INT_RGB);
            this.frame = new java.awt.image.BufferedImage(frameWidth, frameHeight, java.awt.image.BufferedImage.TYPE_INT_RGB);
            asked = null;
        }

        // Only the moving part was asked for: the still layer and the places of the keys stay as they are
        boolean movingOnly = asked != null && asked.width < width && this.getFastRegion().contains(asked);

        if (!movingOnly)
            this.paintStill(width, height, pixels);

        Graphics2D g2 = this.frame.createGraphics();

        try
        {
            g2.scale(pixels, pixels);
            g2.setClip(asked != null ? asked : new java.awt.Rectangle(0, 0, width, height));
            g2.drawImage(this.still, 0, 0, width, height, null);

            setQuality(g2);
            g2.translate(this.offsetX, 0);
            g2.scale(this.scale, this.scale);

            paintCounterMoving(g2, 16, 8);
            paintMeterMoving(g2, 192, 8, 0);
            paintMeterMoving(g2, 362, 8, 1);

            long now = System.nanoTime();

            for (int channel = 0; channel < 2; channel ++)
            {
                this.paintedNeedle[channel] = this.needle[channel];
                this.paintedPeak[channel] = now < this.peakUntil[channel];
            }

            this.paintedCounter = this.getCounter();
        }
        finally
        {
            g2.dispose();
        }

        g.drawImage(this.frame, 0, 0, width, height, null);
    }

    /** Everything that stands still, and with it the places of the keys. */
    private void paintStill(int width, int height, double pixels)
    {
        Graphics2D g2 = this.still.createGraphics();

        try
        {
            this.scale = getScaleFor(width);
            this.offsetX = Math.max(0, (width - REF_WIDTH * this.scale) / 2);

            // the plate with the faces of the meters on it: what never changes
            g2.drawImage(this.getPlate(this.still.getWidth(), this.still.getHeight(), pixels), 0, 0, null);
            g2.scale(pixels, pixels);
            setQuality(g2);

            g2.translate(this.offsetX, 0);
            g2.scale(this.scale, this.scale);

            this.hits.clear();

            paintCounter(g2, 16, 8);
            paintDisplay(g2, 540, 8, 404, 30);
            paintSwitches(g2, 540, 44, 404);
            paintVolume(g2, 954, 8, 38, 116);
        }
        finally
        {
            g2.dispose();
        }
    }

    private java.awt.image.BufferedImage plate = null;
    private double plateScale = 0, plateOffset = 0;

    /**
     * The plate itself: brushed metal, lighter at the top, with a bevel at its upper and lower edge. The
     * brushing is fine streaks along the plate. Made once for a size, because the still part of the panel is
     * made again every few seconds and the plate never changes. The faces of the meters are part of it.
     */
    private java.awt.image.BufferedImage getPlate(int width, int height, double density)
    {
        if (this.plate != null && this.plate.getWidth() == width && this.plate.getHeight() == height && this.plateScale == this.scale && this.plateOffset == this.offsetX)
            return this.plate;

        this.plateScale = this.scale;
        this.plateOffset = this.offsetX;

        java.util.Random random = new java.util.Random(11);
        int[] pixels = new int[width * height];
        final int streak = 48;
        double[] noise = new double[width + streak];

        for (int y = 0; y < height; y ++)
        {
            double share = height > 1 ? 1. * y / (height - 1) : 0;
            double red = PANEL_TOP.getRed() + (PANEL_BOTTOM.getRed() - PANEL_TOP.getRed()) * share;
            double green = PANEL_TOP.getGreen() + (PANEL_BOTTOM.getGreen() - PANEL_TOP.getGreen()) * share;
            double blue = PANEL_TOP.getBlue() + (PANEL_BOTTOM.getBlue() - PANEL_TOP.getBlue()) * share;
            // a line of the brush: one tone for the whole row, and streaks that run along it
            double row = (random.nextDouble() - 0.5) * 5;
            double sum = 0;

            for (int x = 0; x < noise.length; x ++)
            {
                noise[x] = random.nextDouble() - 0.5;

                if (x < streak)
                    sum += noise[x];
            }

            for (int x = 0; x < width; x ++)
            {
                double value = row + sum / streak * 38 + (random.nextDouble() - 0.5) * 2.5;

                sum += noise[x + streak] - noise[x];

                int r = (int) Math.max(0, Math.min(255, Math.round(red + value)));
                int g = (int) Math.max(0, Math.min(255, Math.round(green + value)));
                int b = (int) Math.max(0, Math.min(255, Math.round(blue + value * 1.05)));

                pixels[y * width + x] = (r << 16) | (g << 8) | b;
            }
        }

        java.awt.image.BufferedImage image = new java.awt.image.BufferedImage(width, height, java.awt.image.BufferedImage.TYPE_INT_RGB);

        image.setRGB(0, 0, width, height, pixels, 0, width);

        Graphics2D g2 = image.createGraphics();

        // a soft light across the upper part, the bevel at the upper edge, the shadow at the lower one
        g2.setPaint(new GradientPaint(0, 0, new Color(255, 255, 255, 20), 0, height * 0.45f, new Color(255, 255, 255, 0)));
        g2.fillRect(0, 0, width, height);
        g2.setColor(new Color(255, 255, 255, 46));
        g2.fillRect(0, 0, width, 1);
        g2.setColor(new Color(255, 255, 255, 16));
        g2.fillRect(0, 1, width, 1);
        g2.setColor(new Color(0, 0, 0, 70));
        g2.fillRect(0, height - 2, width, 1);
        g2.setColor(new Color(0, 0, 0, 150));
        g2.fillRect(0, height - 1, width, 1);

        // The faces of the meters with their scales, their glass and the covers of the needles. They are
        // the most work of the still part and always the same.
        g2.scale(density, density);
        setQuality(g2);
        g2.translate(this.offsetX, 0);
        g2.scale(this.scale, this.scale);

        paintMeter(g2, 192, 8, "L");
        paintMeter(g2, 362, 8, "R");

        g2.dispose();

        return this.plate = image;
    }

    /** Text that gives off light, as on a display: a soft glow around it. */
    static private void glow(Graphics2D g2, String text, double x, double y)
    {
        Color color = g2.getColor();

        g2.setColor(new Color(color.getRed(), color.getGreen(), color.getBlue(), 34));

        for (double[] shift : new double[][] { { -1.1, 0 }, { 1.1, 0 }, { 0, -1.1 }, { 0, 1.1 }, { -0.8, -0.8 }, { 0.8, 0.8 }, { -0.8, 0.8 }, { 0.8, -0.8 } })
            g2.drawString(text, (float) (x + shift[0]), (float) (y + shift[1]));

        g2.setColor(color);
        g2.drawString(text, (float) x, (float) y);
    }

    static private Font font(int size, boolean bold)
    {
        return new Font(Font.SANS_SERIF, bold ? Font.BOLD : Font.PLAIN, size);
    }

    protected void label(Graphics2D g2, String text, double x, double y)
    {
        g2.setFont(font(9, true));
        g2.setColor(new Color(0, 0, 0, 120));
        g2.drawString(text, (float) x, (float) (y + 0.8));
        g2.setColor(TEXT_DIM);
        g2.drawString(text, (float) x, (float) y);
    }

    private void inset(Graphics2D g2, Shape shape, Color fill)
    {
        Rectangle2D bounds = shape.getBounds2D();

        // the lower rim of the opening catches the light
        g2.setStroke(new BasicStroke(1.4f));
        g2.setColor(new Color(255, 255, 255, 34));
        g2.draw(java.awt.geom.AffineTransform.getTranslateInstance(0, 1.1).createTransformedShape(shape));

        g2.setColor(fill);
        g2.fill(shape);

        // its upper rim throws a shadow into it
        Shape oldClip = g2.getClip();

        g2.clip(shape);
        g2.setPaint(new GradientPaint(0, (float) bounds.getMinY(), new Color(0, 0, 0, 150), 0, (float) (bounds.getMinY() + 6), new Color(0, 0, 0, 0)));
        g2.fill(shape);
        g2.setClip(oldClip);

        g2.setStroke(new BasicStroke(1.2f));
        g2.setColor(new Color(0, 0, 0, 200));
        g2.draw(shape);
    }

    private void paintCounter(Graphics2D g2, double x, double y)
    {
        label(g2, "COUNTER", x, y + 9);

        double wheelWidth = WHEEL_WIDTH, wheelHeight = WHEEL_HEIGHT, top = y + 16;

        inset(g2, new RoundRectangle2D.Double(x - 3, top - 3, 3 * wheelWidth + 10, wheelHeight + 6, 6, 6), KEY_DARK);

        Shape oldClip = g2.getClip();

        for (int i = 0; i < 3; i ++)
        {
            Rectangle2D wheel = new Rectangle2D.Double(x + 2 + i * wheelWidth, top, wheelWidth - 2, wheelHeight);

            g2.setClip(oldClip);
            g2.clip(wheel);
            g2.setPaint(new GradientPaint(0, (float) top, new Color(0x8f8a78), 0, (float) (top + wheelHeight / 2), new Color(0xf7f2e2), true));
            g2.fill(wheel);
        }

        g2.setClip(oldClip);

        // Reset key
        Shape key = new Ellipse2D.Double(x + 3 * wheelWidth + 18, top + 6, 26, 26);

        double knobX = x + 3 * wheelWidth + 31, knobY = top + 19;

        g2.setColor(new Color(0, 0, 0, 110));
        g2.fill(new Ellipse2D.Double(knobX - 13.5, knobY - 11.5, 28, 28));
        g2.setPaint(new GradientPaint(0, (float) (top + 6), new Color(0x777a82), 0, (float) (top + 32), new Color(0x1d1e21)));
        g2.fill(key);
        g2.setPaint(new java.awt.RadialGradientPaint(new java.awt.geom.Point2D.Double(knobX - 3, knobY - 4), 15f,
                new float[] { 0f, 1f }, new Color[] { new Color(0x62656d), new Color(0x2b2c31) }));
        g2.fill(new Ellipse2D.Double(knobX - 10.5, knobY - 10.5, 21, 21));
        g2.setColor(KEY_DARK);
        g2.setStroke(new BasicStroke(1.2f));
        g2.draw(key);
        label(g2, "RESET", x + 3 * wheelWidth + 14, top + 46);

        this.hits.add(new Hit(key, "Counter reset: sets the counter to 000 at this place of the tape", new Runnable()
        {
            @Override
            public void run()
            {
                resetCounter();
            }
        }));

        key(g2, x + 134, y + 70, 36, 18, "MEM", this.settings.isMemoryStop(), true, "Memory stop: rewinding stops where the counter reads 000", new Runnable()
        {
            @Override
            public void run()
            {
                settings.setMemoryStop(!settings.isMemoryStop());
                fireSettingsChanged();
            }
        });

        label(g2, "TIME", x, y + 98);
        label(g2, "REMAINING", x + 66, y + 98);
    }

    static final private double WHEEL_WIDTH = 26, WHEEL_HEIGHT = 38;
    static final private Color WHEEL_DIGIT = new Color(0x1a1a1a), WHEEL_LAST_DIGIT = new Color(0xb32025);
    static final private Font WHEEL_FONT = font(28, true), TIME_FONT = new Font(Font.MONOSPACED, Font.BOLD, 15);

    /** What moves at the counter: the digits on the wheels and the time. */
    private void paintCounterMoving(Graphics2D g2, double x, double y)
    {
        double value = getCounter();
        int whole = (int) Math.floor(value);
        double roll = value - whole;
        int[] digits = { whole / 100 % 10, whole / 10 % 10, whole % 10 };
        // A wheel turns only while the wheel to its right passes from 9 to 0
        double[] rolls = { digits[1] == 9 && digits[2] == 9 ? roll : 0, digits[2] == 9 ? roll : 0, roll };

        double wheelWidth = WHEEL_WIDTH, wheelHeight = WHEEL_HEIGHT, top = y + 16;

        Shape oldClip = g2.getClip();

        g2.setFont(WHEEL_FONT);

        FontMetrics metrics = g2.getFontMetrics();

        for (int i = 0; i < 3; i ++)
        {
            Rectangle2D wheel = new Rectangle2D.Double(x + 2 + i * wheelWidth, top, wheelWidth - 2, wheelHeight);

            g2.setClip(oldClip);
            g2.clip(wheel);
            g2.setColor(i == 2 ? WHEEL_LAST_DIGIT : WHEEL_DIGIT);

            // the digit that shows, and the next one while the wheel turns
            for (int step = 0; step < (rolls[i] > 0 ? 2 : 1); step ++)
            {
                String digit = String.valueOf((digits[i] + step) % 10);
                double baseline = top + wheelHeight / 2 + metrics.getAscent() * 0.36 + (step - rolls[i]) * wheelHeight;

                g2.drawString(digit, (float) (wheel.getCenterX() - metrics.stringWidth(digit) / 2.), (float) baseline);
            }
        }

        g2.setClip(oldClip);

        // Time: played and what is left of this side
        CassetteSide side = getSide();
        // While a take runs the time runs with it; what is left stays, the take makes the side longer
        double remaining = side != null ? Math.max(0, side.getDurationSeconds() - side.getPositionSeconds()) : 0;
        double position = side != null ? side.getPositionSeconds() + getTakeSeconds() : 0;

        g2.setFont(TIME_FONT);
        g2.setColor(AMBER);
        g2.drawString(time(position), (float) x, (float) (y + 84));
        g2.setColor(TEXT);
        g2.drawString("-" + time(remaining), (float) (x + 66), (float) (y + 84));
    }

    static public String time(double seconds)
    {
        int whole = (int) Math.floor(seconds + 1e-6);

        return String.format("%02d:%02d", whole / 60, whole % 60);
    }

    static final private double METER_WIDTH = 160, METER_HEIGHT = 116, METER_RADIUS = 118, METER_SWEEP = Math.toRadians(32);
    static final private double METER_FULL_SCALE = Math.pow(10, 3. / 20);
    static final private Color PEAK_GLOW = new Color(229, 72, 77, 70), PEAK_SHINE = new Color(255, 255, 255, 170), PEAK_SHINE_OFF = new Color(255, 255, 255, 50);
    static final private Color NEEDLE_COVER = new Color(0x1b1b1d), NEEDLE_COVER_EDGE = new Color(255, 255, 255, 26);
    static final private double NEEDLE_COVER_HEIGHT = 9;
    static final private BasicStroke NEEDLE_STROKE_BUTT = new BasicStroke(1.6f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND);
    static final private Color PEAK_OFF = new Color(0x7a1f22), NEEDLE = new Color(0x101010), NEEDLE_SHADOW = new Color(0, 0, 0, 50);
    static final private BasicStroke NEEDLE_SHADOW_STROKE = new BasicStroke(2.2f);

    /** The face of a meter with its scale. The needle and the peak lamp come from paintMeterMoving. */
    private void paintMeter(Graphics2D g2, double x, double y, String name)
    {
        double width = METER_WIDTH, height = METER_HEIGHT;
        Shape face = new RoundRectangle2D.Double(x, y, width, height, 8, 8);

        inset(g2, new RoundRectangle2D.Double(x - 3, y - 3, width + 6, height + 6, 10, 10), KEY_DARK);
        g2.setPaint(new GradientPaint(0, (float) y, FACE_TOP, 0, (float) (y + height), FACE_BOTTOM));
        g2.fill(face);

        Shape oldClip = g2.getClip();

        g2.clip(face);

        // the lamp of the meter sits below the face, the frame throws a shadow onto its upper edge
        g2.setPaint(new java.awt.RadialGradientPaint(new java.awt.geom.Point2D.Double(x + width / 2, y + height + 10), (float) (width * 0.75),
                new float[] { 0f, 1f }, new Color[] { new Color(255, 250, 225, 105), new Color(255, 250, 225, 0) }));
        g2.fill(face);
        g2.setPaint(new GradientPaint(0, (float) y, new Color(60, 40, 0, 70), 0, (float) (y + 12), new Color(60, 40, 0, 0)));
        g2.fill(face);
        g2.setPaint(new GradientPaint((float) x, 0, new Color(60, 40, 0, 40), (float) (x + 14), 0, new Color(60, 40, 0, 0)));
        g2.fill(face);
        g2.setPaint(new GradientPaint((float) (x + width), 0, new Color(60, 40, 0, 40), (float) (x + width - 14), 0, new Color(60, 40, 0, 0)));
        g2.fill(face);

        // The needle turns around a point below the face
        double pivotX = x + width / 2, pivotY = y + height + 30, radius = METER_RADIUS;
        double sweep = METER_SWEEP;
        double fullScale = METER_FULL_SCALE;

        g2.setStroke(new BasicStroke(1.4f));

        int[] marks = { -20, -10, -7, -5, -3, -2, -1, 0, 1, 2, 3 };

        for (int mark : marks)
        {
            double angle = -sweep + 2 * sweep * Math.pow(10, mark / 20.) / fullScale;
            double sin = Math.sin(angle), cos = Math.cos(angle);

            g2.setColor(mark >= 0 ? RED.darker() : new Color(0x2a2a2a));
            g2.draw(new Line2D.Double(pivotX + sin * radius, pivotY - cos * radius, pivotX + sin * (radius + (mark % 5 == 0 || mark == -7 || mark >= 0 ? 9 : 6)), pivotY - cos * (radius + (mark % 5 == 0 || mark == -7 || mark >= 0 ? 9 : 6))));

            if (mark == -20 || mark == -10 || mark == -5 || mark == -3 || mark == 0 || mark == 3)
            {
                String text = mark > 0 ? "+" + mark : String.valueOf(Math.abs(mark));

                g2.setFont(font(9, true));
                g2.drawString(text, (float) (pivotX + sin * (radius + 16) - g2.getFontMetrics().stringWidth(text) / 2.), (float) (pivotY - cos * (radius + 16) + 3));
            }
        }

        // Red zone from 0 to +3
        double zero = -sweep + 2 * sweep / fullScale;
        Path2D redZone = new Path2D.Double();

        for (int i = 0; i <= 12; i ++)
        {
            double angle = zero + (sweep - zero) * i / 12;

            if (i == 0)
                redZone.moveTo(pivotX + Math.sin(angle) * (radius - 3), pivotY - Math.cos(angle) * (radius - 3));
            else
                redZone.lineTo(pivotX + Math.sin(angle) * (radius - 3), pivotY - Math.cos(angle) * (radius - 3));
        }

        g2.setColor(RED);
        g2.setStroke(new BasicStroke(3f));
        g2.draw(redZone);

        g2.setFont(font(11, true));
        g2.setColor(new Color(0x2a2a2a));
        g2.drawString("VU", (float) (pivotX - g2.getFontMetrics().stringWidth("VU") / 2.), (float) (y + height - 22));
        g2.setFont(font(10, true));
        g2.drawString(name, (float) (x + 9), (float) (y + height - 9));

        // what the glass in front of the face mirrors
        Path2D glass = new Path2D.Double();

        glass.moveTo(x, y);
        glass.lineTo(x + width * 0.62, y);
        glass.lineTo(x + width * 0.30, y + height);
        glass.lineTo(x, y + height);
        glass.closePath();
        g2.setPaint(new GradientPaint((float) x, (float) y, new Color(255, 255, 255, 70), (float) (x + width * 0.45), (float) (y + height * 0.5), new Color(255, 255, 255, 0)));
        g2.fill(glass);

        // the cover over the foot of the needle, and the peak lamp while it is dark: they stand still
        g2.setColor(NEEDLE_COVER);
        g2.fill(new RoundRectangle2D.Double(pivotX - 27, y + height - NEEDLE_COVER_HEIGHT, 54, NEEDLE_COVER_HEIGHT + 12, 12, 12));
        g2.setColor(NEEDLE_COVER_EDGE);
        g2.fill(new Rectangle2D.Double(pivotX - 21, y + height - NEEDLE_COVER_HEIGHT + 1, 42, 1));
        g2.setColor(PEAK_OFF);
        g2.fill(new Ellipse2D.Double(x + width - 18, y + height - 18, 9, 9));
        g2.setColor(PEAK_SHINE_OFF);
        g2.fill(new Ellipse2D.Double(x + width - 16.2, y + height - 16.4, 3.2, 2.6));

        g2.setClip(oldClip);
    }

    /** What moves at a meter: the peak lamp and the needle. */
    private void paintMeterMoving(Graphics2D g2, double x, double y, int channel)
    {
        double width = METER_WIDTH, height = METER_HEIGHT;
        double pivotX = x + width / 2, pivotY = y + height + 30, radius = METER_RADIUS;

        Shape oldClip = g2.getClip();

        g2.clip(new RoundRectangle2D.Double(x, y, width, height, 8, 8));

        // Peak lamp
        boolean peak = System.nanoTime() < this.peakUntil[channel];

        // The lamp at rest is part of the still layer
        if (peak)
        {
            g2.setColor(PEAK_GLOW);
            g2.fill(new Ellipse2D.Double(x + width - 22, y + height - 22, 17, 17));
            g2.setColor(RED);
            g2.fill(new Ellipse2D.Double(x + width - 18, y + height - 18, 9, 9));
            g2.setColor(PEAK_SHINE);
            g2.fill(new Ellipse2D.Double(x + width - 16.2, y + height - 16.4, 3.2, 2.6));
        }

        // Needle, a little beyond full scale is the stop
        double position = Math.min(1.06, this.needle[channel] / METER_FULL_SCALE);
        double angle = -METER_SWEEP + 2 * METER_SWEEP * position;

        // The needle comes out from under its cover, which is part of the still layer: it starts at the
        // upper edge of the cover and not at the point it turns around.
        double sin = Math.sin(angle), cos = Math.cos(angle);
        double start = (30 + NEEDLE_COVER_HEIGHT) / cos, end = radius + 6;

        g2.setColor(NEEDLE_SHADOW);
        g2.setStroke(NEEDLE_SHADOW_STROKE);
        g2.draw(new Line2D.Double(pivotX + 2 + sin * (start + 2 / cos), pivotY + 2 - cos * (start + 2 / cos), pivotX + 2 + sin * end, pivotY + 2 - cos * end));
        g2.setColor(NEEDLE);
        g2.setStroke(NEEDLE_STROKE_BUTT);
        g2.draw(new Line2D.Double(pivotX + sin * start, pivotY - cos * start, pivotX + sin * end, pivotY - cos * end));

        g2.setClip(oldClip);
    }

    /** The title under the head, as on the display of a late deck. */
    private void paintDisplay(Graphics2D g2, double x, double y, double width, double height)
    {
        inset(g2, new RoundRectangle2D.Double(x, y, width, height, 6, 6), new Color(0x0c0f0c));

        Shape glassShape = new RoundRectangle2D.Double(x, y, width, height, 6, 6);
        Shape displayClip = g2.getClip();

        try
        {
            g2.clip(glassShape);
            this.paintDisplayText(g2, x, y, width, height);

            // the fine lines of the display, and what its glass mirrors
            g2.setColor(new Color(0, 0, 0, 46));

            for (double line = y + 1; line < y + height; line += 2)
                g2.fill(new Rectangle2D.Double(x, line, width, 0.7));

            g2.setPaint(new GradientPaint(0, (float) y, new Color(255, 255, 255, 26), 0, (float) (y + height * 0.55), new Color(255, 255, 255, 0)));
            g2.fill(new RoundRectangle2D.Double(x + 1, y + 1, width - 2, height * 0.5, 6, 6));
        }
        finally
        {
            g2.setClip(displayClip);
        }
    }

    private void paintDisplayText(Graphics2D g2, double x, double y, double width, double height)
    {

        Cassette cassette = this.libraryDataModel.getCurrentCassette();

        if (cassette == null)
            return;

        if (isRecording())
        {
            // the display of a deck while it records: the lamp, the length of the take, the source
            g2.setFont(new Font(Font.MONOSPACED, Font.BOLD, 14));
            g2.setColor(RED);

            String place = "REC " + cassette.getCurrentSide();

            glow(g2, place, (x + 10), y + height / 2 + 5);

            double left = x + 10 + g2.getFontMetrics().stringWidth(place) + 14;

            g2.setFont(font(14, true));
            g2.setColor(new Color(0xffd27a));
            glow(g2, fit(g2.getFontMetrics(), time(this.recorder.getSeconds()) + "   " + this.recorder.getSourceName(), x + width - 10 - left), left, y + height / 2 + 5);

            return;
        }

        CassetteSide side = cassette.getCurrentCassetteSide();
        ArrayList<MP3FilePlayerWrapper> tracks = side.getAudioPlayers();
        int music = side.getAudioPlayersWithNoNoise().size();
        int index = side.getCurrentTrackIndex();
        String text;

        if (tracks.isEmpty())
            text = "NO TAPE";
        else if (tracks.get(index).file == null)
            // a side with nothing on it, as on a blank cassette, has no end to announce
            text = music == 0 ? "BLANK TAPE" : "END OF SIDE " + side.getSide();
        else
        {
            MP3FilePlayerWrapper track = tracks.get(index);
            String artist = track.getArtist(), title = track.getTitle();

            text = (artist != null && !artist.isEmpty() ? artist + " \u2013 " : "") + (title != null && !title.isEmpty() ? title : track.file.getName());
        }

        String place = side.getSide() + (tracks.isEmpty() || tracks.get(index).file == null ? "" : String.format(" %02d/%02d", index + 1, music));

        g2.setFont(new Font(Font.MONOSPACED, Font.BOLD, 14));
        g2.setColor(AMBER);
        glow(g2, place, (x + 10), y + height / 2 + 5);

        double left = x + 10 + g2.getFontMetrics().stringWidth(place) + 14;

        g2.setFont(font(14, true));
        g2.setColor(new Color(0xffd27a));
        glow(g2, fit(g2.getFontMetrics(), text, x + width - 10 - left), left, y + height / 2 + 5);
    }

    static protected String fit(FontMetrics metrics, String text, double width)
    {
        if (metrics.stringWidth(text) <= width)
            return text;

        while (text.length() > 1 && metrics.stringWidth(text + "\u2026") > width)
            text = text.substring(0, text.length() - 1);

        return text.trim() + "\u2026";
    }

    /** Rows of switches. Returns nothing, subclasses and later stages add rows below. */
    protected void paintSwitches(Graphics2D g2, double x, double y, double width)
    {
        label(g2, "AUTO REVERSE", x, y + 9);

        DeckSettings.AutoReverse autoReverse = this.settings.getAutoReverse();
        String[] tips = {
                "Auto reverse off: the deck stops at the end of the side",
                "Auto reverse once: plays the other side, then stops",
                "Auto reverse loop: turns at every end of the tape until you stop it" };

        for (final DeckSettings.AutoReverse mode : DeckSettings.AutoReverse.values())
        {
            key(g2, x + mode.ordinal() * 42, y + 13, 40, 22, mode.name(), mode == autoReverse, true, tips[mode.ordinal()], new Runnable()
            {
                @Override
                public void run()
                {
                    settings.setAutoReverse(mode);
                    fireSettingsChanged();
                }
            });
        }

        label(g2, "SLEEP", x + 130, y + 9);

        key(g2, x + 130, y + 13, 38, 22, "ZZZ", this.settings.isSleep(), true,
                "Sleep: the deck stops when the music of this side ends, whatever auto reverse says. The last half minute gets quieter, and the stop makes no noise. Switches itself off afterwards", new Runnable()
        {
            @Override
            public void run()
            {
                settings.setSleep(!settings.isSleep());
                fireSettingsChanged();
            }
        });

        label(g2, "TRACK SEARCH", x + 176, y + 9);

        for (final int direction : new int[] { -1, 1 })
        {
            key(g2, x + 176 + (direction < 0 ? 0 : 38), y + 13, 36, 22, direction < 0 ? "<<" : ">>", false, true,
                    direction < 0 ? "Track search back: winds to the start of this track, pressed again to the one before (Page Up)"
                                  : "Track search forward: winds to the start of the next track and plays (Page Down)",
                    new Runnable()
                    {
                        @Override
                        public void run()
                        {
                            for (Listener listener : listeners)
                                listener.onSearchTrack(direction);
                        }
                    });
        }

        label(g2, "SIZE", x + 254, y + 9);

        key(g2, x + 254, y + 13, 28, 22, "MINI", false, true, "Mini player: a small window that stays on top of the others, with the cassette, the track, two meters and the transport keys (key M)", new Runnable()
        {
            @Override
            public void run()
            {
                for (Listener listener : listeners)
                    listener.onMiniKey();
            }
        });

        label(g2, "MECH", x + 286, y + 9);

        key(g2, x + 286, y + 13, 27, 22, "SND", this.settings.isSounds(), true, "Noises of the mechanism: motor while winding, the cassette door, the head turning", new Runnable()
        {
            @Override
            public void run()
            {
                settings.setSounds(!settings.isSounds());
                fireSettingsChanged();
            }
        });

        label(g2, "LEVEL", x + 316, y + 9);

        key(g2, x + 316, y + 13, 32, 22, "AUTO", this.settings.isLevelling(), true,
                "Level: every track plays at the same loudness. New tracks are measured once in the background"
                + (this.settings.isLevelling() && iamd.cassetteplayer.audio.Loudness.getPending() > 0 ? ". Still to measure: " + iamd.cassetteplayer.audio.Loudness.getPending() : ""), new Runnable()
        {
            @Override
            public void run()
            {
                settings.setLevelling(!settings.isLevelling());
                fireSettingsChanged();
            }
        });

        label(g2, "CASE", x + 354, y + 9);

        key(g2, x + 380, y + 13, 24, 22, "FIND", false, true, "Find: search a track in all cassettes (Ctrl+F)", new Runnable()
        {
            @Override
            public void run()
            {
                for (Listener listener : listeners)
                    listener.onFindKey();
            }
        });

        key(g2, x + 354, y + 13, 24, 22, "LIST", this.caseShown != null && this.caseShown.getAsBoolean(), true, "The case of the cassette with the track list of both sides (key I)", new Runnable()
        {
            @Override
            public void run()
            {
                for (Listener listener : listeners)
                    listener.onCaseKey();
            }
        });

        paintTapeMachine(g2, x, y + 44);
        paintRecord(g2, x + 330, y + 44);
    }

    // ---------------------------------------------------------------- volume

    // Fork: the volume as a fader on the panel. It moves the same slider as the mouse wheel over the cassette.
    // The place of a fader at the right end of the deck follows Cassette Retro Player 0.2.0 by Ismael Aguilera
    // (Apache-2.0); the drawing code is written for this fork.
    private javax.swing.JSlider volume = null;
    private boolean volumeHeld = false;
    /** Where the cap of the fader can travel, in the units of the panel: x, top, width, travel. */
    private double[] volumeTrack = null;

    /** The slider that holds the volume. Without one the panel has no fader. */
    public void setVolume(javax.swing.JSlider volume)
    {
        this.volume = volume;

        volume.addChangeListener(new javax.swing.event.ChangeListener()
        {
            @Override
            public void stateChanged(javax.swing.event.ChangeEvent e)
            {
                repaint();
            }
        });
    }

    private boolean overVolume(MouseEvent e)
    {
        if (this.volume == null || this.volumeTrack == null)
            return false;

        double x = (e.getX() - this.offsetX) / this.scale, y = e.getY() / this.scale;

        return x >= this.volumeTrack[0] && x <= this.volumeTrack[0] + this.volumeTrack[2] && y >= this.volumeTrack[1] - 10 && y <= this.volumeTrack[1] + this.volumeTrack[3] + 10;
    }

    private void setVolumeAt(MouseEvent e)
    {
        if (this.volume == null || this.volumeTrack == null)
            return;

        double share = 1 - (e.getY() / this.scale - this.volumeTrack[1]) / this.volumeTrack[3];
        int range = this.volume.getMaximum() - this.volume.getMinimum();

        this.volume.setValue(this.volume.getMinimum() + (int) Math.round(Math.max(0, Math.min(1, share)) * range));
    }

    /** The fader for the volume with its scale, at the right end of the panel. */
    private void paintVolume(Graphics2D g2, double x, double y, double width, double height)
    {
        if (this.volume == null)
            return;

        int range = Math.max(1, this.volume.getMaximum() - this.volume.getMinimum());
        double share = 1. * (this.volume.getValue() - this.volume.getMinimum()) / range;
        double top = y + 22, travel = height - 48, middle = x + width / 2;

        this.volumeTrack = new double[] { x, top, width, travel };

        g2.setFont(font(9, true));
        label(g2, "VOL", middle - g2.getFontMetrics().stringWidth("VOL") / 2., y + 9);

        // the scale: a line for every fifth, longer at both ends and in the middle
        g2.setStroke(new BasicStroke(1f));

        for (int i = 0; i <= 10; i ++)
        {
            double tick = top + travel * i / 10, half = i % 5 == 0 ? 6 : 3.5;

            g2.setColor(new Color(0, 0, 0, 110));
            g2.draw(new Line2D.Double(middle - 7 - half, tick + 0.8, middle - 7, tick + 0.8));
            g2.draw(new Line2D.Double(middle + 7, tick + 0.8, middle + 7 + half, tick + 0.8));
            g2.setColor(TEXT_DIM);
            g2.draw(new Line2D.Double(middle - 7 - half, tick, middle - 7, tick));
            g2.draw(new Line2D.Double(middle + 7, tick, middle + 7 + half, tick));
        }

        // the slot the fader runs in
        inset(g2, new RoundRectangle2D.Double(middle - 2.5, top - 5, 5, travel + 10, 5, 5), new Color(0x0c0d0e));

        // the cap, with an amber line where it points
        double cap = top + travel * (1 - share);
        Shape body = new RoundRectangle2D.Double(middle - 12, cap - 7, 24, 14, 4, 4);

        g2.setColor(new Color(0, 0, 0, 110));
        g2.fill(new RoundRectangle2D.Double(middle - 12.6, cap - 6, 25.2, 16, 5, 5));
        g2.setPaint(new GradientPaint(0, (float) (cap - 7), new Color(0x6a6d75), 0, (float) (cap + 7), new Color(0x2a2c31)));
        g2.fill(body);
        g2.setStroke(new BasicStroke(1.1f));
        g2.setColor(KEY_DARK);
        g2.draw(body);
        g2.setStroke(new BasicStroke(1f));
        g2.setColor(new Color(255, 255, 255, 60));
        g2.draw(new Line2D.Double(middle - 9, cap - 5.6, middle + 9, cap - 5.6));
        g2.setStroke(new BasicStroke(1.8f));
        g2.setColor(AMBER);
        g2.draw(new Line2D.Double(middle - 9, cap, middle + 9, cap));
        g2.setStroke(new BasicStroke(1f));

        String percent = Math.round(share * 100) + "%";

        g2.setFont(font(9, true));
        g2.setColor(TEXT);
        g2.drawString(percent, (float) (middle - g2.getFontMetrics().stringWidth(percent) / 2.), (float) (y + height - 3));

        this.hits.add(new Hit(new Rectangle2D.Double(x, top - 10, width, travel + 20), "Volume: drag the fader or turn the mouse wheel", null));
    }

    /** The recorder behind the record key. Without one the key stays dark. */
    public void setRecorder(iamd.cassetteplayer.audio.Recorder recorder)
    {
        this.recorder = recorder;
    }

    /** How long the running take is, 0 without one: counter and time run with it. */
    private double getTakeSeconds()
    {
        return isRecording() ? Math.max(0, this.recorder.getSeconds()) : 0;
    }

    private boolean isRecording()
    {
        return this.recorder != null && this.recorder.isRecording();
    }

    /** Record key with its lamp, at the right end of the second row. */
    private void paintRecord(Graphics2D g2, double x, double y)
    {
        boolean recording = isRecording();
        boolean loaded = this.playerDataModel.getStatus() != CassettePlayerDataModel.Status.MENU && this.libraryDataModel.getCurrentCassette() != null;
        boolean available = this.recorder != null && this.recorder.isAvailable();
        boolean blink = (System.nanoTime() / 400_000_000L) % 2 == 0;
        String tip;

        if (!available)
            tip = "(off) Record: needs ffmpeg";
        else if (!loaded)
            tip = "(off) Record: put a cassette into the deck first";
        else if (recording)
            tip = "Recording: press again (or stop) to end the take";
        else
            tip = "Record " + RECORD_WHAT[this.settings.getRecordSource().ordinal()] + " onto this side of the cassette, as a new track at its end";

        label(g2, "RECORD", x, y + 9);

        key(g2, x + 50, y + 13, 24, 22, RECORD_KEY[this.settings.getRecordSource().ordinal()],
                this.settings.getRecordSource() != iamd.cassetteplayer.audio.Recorder.Source.COMPUTER, available && !recording,
                "Source of a take: " + RECORD_SOURCE[this.settings.getRecordSource().ordinal()] + ". Press to change", new Runnable()
        {
            @Override
            public void run()
            {
                settings.setRecordSource(settings.getRecordSource().next());
                fireSettingsChanged();
            }
        });

        key(g2, x, y + 13, 34, 22, "REC", recording, available && loaded, tip, new Runnable()
        {
            @Override
            public void run()
            {
                for (Listener listener : listeners)
                    listener.onRecordKey();
            }
        });

        Shape lamp = new java.awt.geom.Ellipse2D.Double(x + 38, y + 20, 8, 8);

        g2.setColor(recording && (blink || this.recorder.isStopping()) ? RED : new Color(0x3a1517));
        g2.fill(lamp);
        g2.setStroke(new BasicStroke(1f));
        g2.setColor(new Color(0, 0, 0, 170));
        g2.draw(lamp);
    }

    /** Tells the panel whether the case is on screen, so its key can light up. */
    public void setCaseShown(java.util.function.BooleanSupplier caseShown)
    {
        this.caseShown = caseShown;
    }

    /** Called when a command of the tape machine has finished, on any thread. */
    private void tapeMachineDone()
    {
        SwingUtilities.invokeLater(new Runnable()
        {
            @Override
            public void run()
            {
                // the tape sound of the player itself depends on whether the tape machine runs
                fireSettingsChanged();
                repaint();

                String error = tapeMachine.getLastError();

                if (error != null && !java.awt.GraphicsEnvironment.isHeadless())
                    javax.swing.JOptionPane.showMessageDialog(DeckPanel.this, iamd.cassetteplayer.Texts.sentences(error), iamd.cassetteplayer.Texts.t("Tape machine"), javax.swing.JOptionPane.WARNING_MESSAGE);
            }
        });
    }

    private void applyTapeSound(DeckSettings.TapeType before)
    {
        this.applyTapeSound(before, null);
    }

    /** @param resume whether the tape machine runs afterwards, null: as before */
    private void applyTapeSound(DeckSettings.TapeType before, Boolean resume)
    {
        if (this.tapeMachine.getState() != TapeMachine.State.MISSING && this.tapeMachine.hasSettings())
        {
            this.tapeMachine.applySound(before, this.settings.getTapeType(), this.settings.isDolby(), resume, new Runnable()
            {
                @Override
                public void run()
                {
                    tapeMachineDone();
                }
            });
        }
    }

    /**
     * Second row where there is no external tape machine: the same keys switch the tape sound of the player
     * itself (TapeStage). It changes within the sound that is playing, nothing restarts.
     */
    private void paintTapeStage(Graphics2D g2, double x, double y)
    {
        final boolean on = this.settings.isTapeStage();

        label(g2, "TAPE MACHINE", x, y + 9);

        key(g2, x, y + 13, 70, 22, on ? "ON" : "OFF", on, true,
                "Tape sound " + (on ? "on" : "off") + ": the music saturates, loses the top of the treble, wavers a little and hisses, as from a cassette. Built into the player", new Runnable()
        {
            @Override
            public void run()
            {
                settings.setTapeStage(!on);
                fireSettingsChanged();
            }
        });

        lamp(g2, x + 76, y + 20, GREEN, on);

        label(g2, "TAPE", x + 100, y + 9);

        String[] names = { "CONF", "I", "II", "IV", "TUBE" };
        String[] tips = {
                "(off) Tape: the settings file of an external tape machine. There is none here",
                "Tape type I, normal: warm, saturates early, soft treble",
                "Tape type II, chrome: clearer, less saturation",
                "Tape type IV, metal: clearest, least saturation",
                "Tube: only the warmth, as from a valve stage. Saturation and a little more bass, no hiss, nothing wavers, full treble" };
        // without a choice the tape is type I
        final DeckSettings.TapeType chosen = this.settings.getTapeType() == DeckSettings.TapeType.CONF ? DeckSettings.TapeType.I : this.settings.getTapeType();
        double left = x + 100;

        for (final DeckSettings.TapeType type : DeckSettings.TapeType.values())
        {
            double width = tapeKeyWidth(type);

            key(g2, left, y + 13, width, 22, names[type.ordinal()], on && chosen == type, on && type != DeckSettings.TapeType.CONF, tips[type.ordinal()], new Runnable()
            {
                @Override
                public void run()
                {
                    settings.setTapeType(type);
                    fireSettingsChanged();
                }
            });

            left += width + 2;
        }

        boolean hisses = on && chosen != DeckSettings.TapeType.TUBE;

        label(g2, "DOLBY NR", x + 268, y + 9);

        key(g2, x + 268, y + 13, 50, 22, this.settings.isDolby() ? "ON" : "OFF", this.settings.isDolby() && hisses, hisses,
                "Noise reduction: on takes the hiss of the tape away, off lets it hiss. Works with tape type I, II or IV.", new Runnable()
        {
            @Override
            public void run()
            {
                settings.setDolby(!settings.isDolby());
                fireSettingsChanged();
            }
        });
    }

    /** The keys of the tape switch share one row with the noise reduction, so the two with a word on them are wider. */
    static private double tapeKeyWidth(DeckSettings.TapeType type)
    {
        switch (type)
        {
            case CONF:
            case TUBE: return 40;
            case I: return 24;
            default: return 26;
        }
    }

    /** Second row: the tape machine, a program of its own that this deck only switches. */
    private void paintTapeMachine(Graphics2D g2, double x, double y)
    {
        final TapeMachine.State state = this.tapeMachine.getState();
        boolean available = state != TapeMachine.State.MISSING;

        if (!available)
        {
            paintTapeStage(g2, x, y);
            return;
        }

        boolean idle = state == TapeMachine.State.ON || state == TapeMachine.State.OFF;
        boolean blink = (System.nanoTime() / 300_000_000L) % 2 == 0;
        // TUBE is made by the player itself while the tape machine is off. Then the key switches that sound.
        // Should the tape machine run all the same (switched on elsewhere), the key switches it off first.
        final boolean tube = this.settings.getTapeType() == DeckSettings.TapeType.TUBE && state == TapeMachine.State.OFF;
        final boolean tubeOn = tube && this.settings.isTapeStage();

        label(g2, "TAPE MACHINE", x, y + 9);

        String tip;

        if (!available)
            tip = "Tape machine not found (band-an and band-aus). The player works without it. Other place: start with -Dcassette.tapemachine=<folder>";
        else if (state == TapeMachine.State.BUSY)
            tip = "Tape machine: working ...";
        else if (this.tapeMachine.getLastError() != null)
            tip = "Tape machine: " + this.tapeMachine.getLastError();
        else if (tube)
            tip = "Tube " + (tubeOn ? "on" : "off") + ": the warmth comes from the player itself, the tape machine rests";
        else
            tip = "Tape machine " + (state == TapeMachine.State.ON ? "on" : "off") + ": sends the sound through a tape simulation (also that of the other programs it takes care of)";

        boolean lit = state == TapeMachine.State.ON || tubeOn;

        key(g2, x, y + 13, 70, 22, lit ? "ON" : state == TapeMachine.State.BUSY ? "..." : "OFF", lit, available && idle, tip, new Runnable()
        {
            @Override
            public void run()
            {
                if (tube)
                {
                    settings.setTapeStage(!tubeOn);
                    fireSettingsChanged();
                    return;
                }

                tapeMachine.switchTo(state != TapeMachine.State.ON, new Runnable()
                {
                    @Override
                    public void run()
                    {
                        tapeMachineDone();
                    }
                });
            }
        });

        lamp(g2, x + 76, y + 20, state == TapeMachine.State.BUSY ? AMBER : this.tapeMachine.getLastError() != null ? RED : GREEN,
                state == TapeMachine.State.ON || tubeOn || (state == TapeMachine.State.BUSY && blink) || (available && this.tapeMachine.getLastError() != null));

        boolean sound = available && idle && this.tapeMachine.hasSettings();

        label(g2, "TAPE", x + 100, y + 9);

        String[] names = { "CONF", "I", "II", "IV", "TUBE" };
        String[] tips = {
                "Tape: the sound as the settings file of the tape machine says, the player changes nothing",
                "Tape type I, normal: warm, saturates early, soft treble",
                "Tape type II, chrome: clearer, less saturation",
                "Tape type IV, metal: clearest, least saturation",
                "Tube: only the warmth, as from a valve stage. Saturation and a little more bass, no hiss, nothing wavers, full treble" };
        double left = x + 100;

        for (final DeckSettings.TapeType type : DeckSettings.TapeType.values())
        {
            double width = tapeKeyWidth(type);

            key(g2, left, y + 13, width, 22, names[type.ordinal()], this.settings.getTapeType() == type, sound,
                    tips[type.ordinal()] + (!sound ? "" : type == DeckSettings.TapeType.TUBE ? ". The player makes it itself and switches the tape machine off for it."
                            : ". A running tape machine restarts, a short gap in the sound."), new Runnable()
                    {
                        @Override
                        public void run()
                        {
                            DeckSettings.TapeType before = settings.getTapeType();

                            if (before == type)
                                return;

                            Boolean resume = null;

                            if (type == DeckSettings.TapeType.TUBE)
                            {
                                // the warmth is on if the tape machine was
                                settings.setTapeStage(state == TapeMachine.State.ON);
                            }
                            else if (before == DeckSettings.TapeType.TUBE)
                            {
                                // and the tape machine runs again if the warmth was on, or if it runs anyway
                                resume = Boolean.valueOf(settings.isTapeStage() || state == TapeMachine.State.ON);
                            }

                            settings.setTapeType(type);
                            fireSettingsChanged();
                            applyTapeSound(before, resume);
                        }
                    });

            left += width + 2;
        }

        boolean dolbyAvailable = sound && this.settings.getTapeType() != DeckSettings.TapeType.CONF && this.settings.getTapeType() != DeckSettings.TapeType.TUBE;

        label(g2, "DOLBY NR", x + 268, y + 9);

        key(g2, x + 268, y + 13, 50, 22, this.settings.isDolby() ? "ON" : "OFF", this.settings.isDolby() && dolbyAvailable, dolbyAvailable,
                "Noise reduction: on takes the hiss of the tape away, off lets it hiss. Works with tape type I, II or IV.", new Runnable()
                {
                    @Override
                    public void run()
                    {
                        settings.setDolby(!settings.isDolby());
                        fireSettingsChanged();
                        applyTapeSound(settings.getTapeType());
                    }
                });
    }

    /** A key of the panel. A lit key shows its label in amber. "<<" and ">>" are drawn as arrows. */
    protected void key(Graphics2D g2, double x, double y, double width, double height, String text, boolean lit, boolean enabled, String tip, Runnable action)
    {
        Shape shape = new RoundRectangle2D.Double(x, y, width, height, 5, 5);

        // the gap around the key and its shadow on the plate
        g2.setColor(new Color(0, 0, 0, 90));
        g2.fill(new RoundRectangle2D.Double(x - 0.8, y - 0.2, width + 1.6, height + 2.2, 6, 6));

        g2.setPaint(new GradientPaint(0, (float) y, lit ? new Color(0x554c38) : new Color(0x45474e), 0, (float) (y + height), lit ? new Color(0x262214) : new Color(0x1f2023)));
        g2.fill(shape);

        if (lit)
        {
            // the lamp behind a lit key
            g2.setPaint(new java.awt.RadialGradientPaint(new java.awt.geom.Point2D.Double(x + width / 2, y + height / 2), (float) Math.max(8, width * 0.6),
                    new float[] { 0f, 1f }, new Color[] { new Color(255, 176, 0, 50), new Color(255, 176, 0, 0) }));
            g2.fill(shape);
        }

        g2.setStroke(new BasicStroke(1.1f));
        g2.setColor(KEY_DARK);
        g2.draw(shape);
        g2.setStroke(new BasicStroke(1f));
        g2.setColor(new Color(255, 255, 255, 44));
        g2.draw(new Line2D.Double(x + 3, y + 1.2, x + width - 3, y + 1.2));
        g2.setColor(new Color(0, 0, 0, 70));
        g2.draw(new Line2D.Double(x + 3, y + height - 1.2, x + width - 3, y + height - 1.2));

        Color color = !enabled ? new Color(0x55575d) : lit ? AMBER : TEXT;

        g2.setColor(color);

        if (text.equals("<<") || text.equals(">>"))
        {
            // Two triangles and a bar: wind to the next mark
            double direction = text.equals(">>") ? 1 : -1;
            double centerX = x + width / 2, centerY = y + height / 2;

            for (int i = 0; i < 2; i ++)
            {
                double tip0 = centerX + direction * (i * 8 - 2);
                Path2D triangle = new Path2D.Double();

                triangle.moveTo(tip0, centerY);
                triangle.lineTo(tip0 - direction * 8, centerY - 5);
                triangle.lineTo(tip0 - direction * 8, centerY + 5);
                triangle.closePath();
                g2.fill(triangle);
            }

            g2.fill(new Rectangle2D.Double(centerX + direction * 8 - 1, centerY - 5, 2, 10));
        }
        else
        {
            g2.setFont(font(10, true));

            FontMetrics metrics = g2.getFontMetrics();

            double textX = x + (width - metrics.stringWidth(text)) / 2., textY = y + height / 2 + metrics.getAscent() * 0.36;

            if (lit && enabled)
                glow(g2, text, textX, textY);
            else
                g2.drawString(text, (float) textX, (float) textY);
        }

        this.hits.add(new Hit(shape, tip, enabled ? action : null));
    }

    /** A small lamp. */
    protected void lamp(Graphics2D g2, double x, double y, Color color, boolean on)
    {
        if (on)
        {
            g2.setPaint(new java.awt.RadialGradientPaint(new java.awt.geom.Point2D.Double(x + 4, y + 4), 9f,
                    new float[] { 0.3f, 1f }, new Color[] { new Color(color.getRed(), color.getGreen(), color.getBlue(), 110), new Color(color.getRed(), color.getGreen(), color.getBlue(), 0) }));
            g2.fill(new Ellipse2D.Double(x - 5, y - 5, 18, 18));
        }

        // the socket, then the lens with the light point on it
        g2.setColor(new Color(0, 0, 0, 190));
        g2.fill(new Ellipse2D.Double(x - 1, y - 1, 10, 10));

        Color dark = new Color(color.getRed() / 4, color.getGreen() / 4, color.getBlue() / 4);
        Color bright = new Color((color.getRed() + 255) / 2, (color.getGreen() + 255) / 2, (color.getBlue() + 255) / 2);

        g2.setPaint(new java.awt.RadialGradientPaint(new java.awt.geom.Point2D.Double(x + 3.2, y + 3), 6f,
                new float[] { 0f, 1f }, on ? new Color[] { bright, color } : new Color[] { dark.brighter(), dark }));
        g2.fill(new Ellipse2D.Double(x, y, 8, 8));
        g2.setColor(new Color(255, 255, 255, on ? 150 : 50));
        g2.fill(new Ellipse2D.Double(x + 1.8, y + 1.5, 2.6, 2));
    }

    /** For tests: presses whatever lies at this place of the reference layout. Returns false if nothing is there. */
    public boolean pressAt(double x, double y)
    {
        for (Hit hit : this.hits)
        {
            if (hit.shape.contains(x, y) && hit.action != null)
            {
                hit.action.run();
                return true;
            }
        }

        return false;
    }

    /** For tests: the tips of everything that can be pressed, in the order of painting. */
    public ArrayList<String> getKeyTips()
    {
        ArrayList<String> tips = new ArrayList<String>();

        for (Hit hit : this.hits)
            tips.add((hit.action == null ? "(off) " : "") + hit.tip);

        return tips;
    }

    /** For tests: presses the key whose tip starts with this text. */
    public boolean press(String tipStart)
    {
        for (Hit hit : new ArrayList<Hit>(this.hits))
        {
            if (hit.tip.startsWith(tipStart) && hit.action != null)
            {
                hit.action.run();
                return true;
            }
        }

        return false;
    }
}
