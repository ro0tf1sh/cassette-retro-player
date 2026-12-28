package iamd.cassetteplayer.ui;

import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridLayout;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Arc2D;
import java.awt.geom.Line2D;
import java.awt.geom.RoundRectangle2D;
import java.util.ArrayList;
import java.util.function.BooleanSupplier;

import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.Timer;

import iamd.cassetteplayer.Cassette;
import iamd.cassetteplayer.CassetteSide;
import iamd.cassetteplayer.Texts;
import iamd.cassetteplayer.audio.LevelMeter;
import iamd.cassetteplayer.audio.MP3FilePlayerWrapper;
import iamd.cassetteplayer.model.CassetteLibraryDataModel;
import iamd.cassetteplayer.model.CassettePlayerDataModel;
import iamd.cassetteplayer.model.CassettePlayerDataModel.Status;

/**
 * Fork: what the mini player shows under the cassette: two level meters, the track under the head, and the
 * transport keys in small. The keys press the keys of the deck, so they do exactly what those do.
 */
@SuppressWarnings("serial")
public class MiniStrip extends JPanel
{
    static final private Color BACK = new Color(0x1c1d20), FACE = new Color(0xefe6c8), FACE_EDGE = new Color(0x0d0e10), SCALE = new Color(0x3a3324), RED = new Color(0xc2362b);
    static final private Color AMBER = new Color(0xffb000), TITLE = new Color(0xffd27a), DIM = new Color(0xa9acb3);
    /** As on the deck: this level is 0 VU, and so fast the needle follows. */
    static final private double ZERO_VU_DB = -11, NEEDLE_SECONDS = 0.075;

    final private CassetteLibraryDataModel libraryDataModel;
    final private CassettePlayerDataModel playerDataModel;
    final private CassettePlayerButtonWidget buttons;
    final private Face face = new Face();
    final private ArrayList<Key> keys = new ArrayList<Key>();
    final private double[] needle = new double[2];
    private long lastAdvance = 0;
    private String shownState = "";

    /**
     * @param buttons the transport keys of the deck, which the small keys press
     * @param big     back to the whole player
     */
    public MiniStrip(CassetteLibraryDataModel libraryDataModel, CassettePlayerDataModel playerDataModel, final CassettePlayerButtonWidget buttons, final Runnable big)
    {
        super(new BorderLayout());

        this.libraryDataModel = libraryDataModel;
        this.playerDataModel = playerDataModel;
        this.buttons = buttons;

        JPanel row = new JPanel(new GridLayout(1, 8));

        row.setOpaque(true);
        row.setBackground(BACK);
        row.setPreferredSize(new Dimension(360, 34));

        this.addKey(row, TransportKey.Symbol.EJECT, null, "Eject: back to the shelf", () -> false, buttons::eject);
        this.addKey(row, TransportKey.Symbol.STOP, null, "Stop", () -> false, () -> buttons.doClick(Status.STOP));
        this.addKey(row, TransportKey.Symbol.RWND, TransportKey.GREEN, "Rewind", () -> playerDataModel.getStatus() == Status.RWND, () -> buttons.doClick(Status.RWND));
        this.addKey(row, TransportKey.Symbol.PLAY, TransportKey.GREEN, "Play", () -> playerDataModel.getStatus() == Status.PLAY, () -> buttons.doClick(Status.PLAY));
        this.addKey(row, TransportKey.Symbol.FFWD, TransportKey.GREEN, "Fast forward", () -> playerDataModel.getStatus() == Status.FFWD, () -> buttons.doClick(Status.FFWD));
        this.addKey(row, TransportKey.Symbol.PAUSE, TransportKey.AMBER, "Pause", buttons::isPaused, buttons::togglePause);
        this.addKey(row, TransportKey.Symbol.FLIP, null, "Flip: turn the cassette over", () -> false, buttons::flip);
        this.addKey(row, TransportKey.Symbol.FULL, null, "Back to the whole player (key M)", () -> false, big);

        this.setOpaque(true);
        this.setBackground(BACK);
        this.face.setPreferredSize(new Dimension(360, 46));
        this.add(this.face, BorderLayout.CENTER);
        this.add(row, BorderLayout.SOUTH);

        // only while it can be seen: the needles move and the keys follow the deck
        Timer timer = new Timer(50, e -> this.tick());

        timer.start();
    }

    private void addKey(JPanel row, TransportKey.Symbol symbol, Color light, String tip, BooleanSupplier down, Runnable action)
    {
        Key key = new Key(symbol, light, down, action);

        key.setToolTipText(Texts.sentences(tip));
        key.tip = tip;
        this.keys.add(key);
        row.add(key);
    }

    private void tick()
    {
        if (!this.isShowing())
        {
            this.lastAdvance = 0;
            return;
        }

        long now = System.nanoTime();

        this.advance(this.lastAdvance == 0 ? 0.05 : Math.min(0.5, (now - this.lastAdvance) / 1e9));
        this.lastAdvance = now;

        // the text and the keys are painted again only when they have changed, the meters while they move
        String state = this.getTrackText() + "|" + this.getPlaceText() + "|" + this.playerDataModel.getStatus() + "|" + this.buttons.isPaused();

        if (!state.equals(this.shownState))
        {
            this.shownState = state;
            this.repaint();
        }
        else if (this.needle[0] > 0.004 || this.needle[1] > 0.004)
        {
            this.face.repaint(0, 0, Face.METERS_WIDTH, this.face.getHeight());
        }
    }

    /** Moves the needles on by this time. Separate from the timer so that a test can call it. */
    public void advance(double seconds)
    {
        double follow = 1 - Math.exp(-seconds / NEEDLE_SECONDS);

        for (int channel = 0; channel < 2; channel ++)
        {
            double target = Math.min(1.6, Math.pow(10, (LevelMeter.getLevelDb(channel) - ZERO_VU_DB) / 20));

            this.needle[channel] += (target - this.needle[channel]) * follow;
        }
    }

    /** Position of a needle: 0 = rest, 1 = 0 VU. */
    public double getNeedle(int channel)
    {
        return this.needle[channel];
    }

    /** What plays: artist and title, or what the tape is doing where there is no music. */
    public String getTrackText()
    {
        Cassette cassette = this.libraryDataModel.getCurrentCassette();

        if (cassette == null)
            return "";

        try
        {
            CassetteSide side = cassette.getCurrentCassetteSide();
            ArrayList<MP3FilePlayerWrapper> tracks = side.getAudioPlayers();
            int index = side.getCurrentTrackIndex();

            if (tracks.isEmpty())
                return "NO TAPE";

            if (tracks.get(index).file == null)
                return side.getAudioPlayersWithNoNoise().isEmpty() ? "BLANK TAPE" : "END OF SIDE " + side.getSide();

            MP3FilePlayerWrapper track = tracks.get(index);
            String artist = track.getArtist(), title = track.getTitle();

            return (artist != null && !artist.isEmpty() ? artist + " \u2013 " : "") + (title != null && !title.isEmpty() ? title : track.file.getName());
        }
        catch (RuntimeException e)
        {
            // a track that cannot say what it is
            return "";
        }
    }

    /** Side, number of the track, time played and time left on the side. */
    public String getPlaceText()
    {
        Cassette cassette = this.libraryDataModel.getCurrentCassette();

        if (cassette == null)
            return "";

        try
        {
            CassetteSide side = cassette.getCurrentCassetteSide();
            ArrayList<MP3FilePlayerWrapper> tracks = side.getAudioPlayers();
            int index = side.getCurrentTrackIndex(), music = side.getAudioPlayersWithNoNoise().size();
            double position = side.getPositionSeconds(), duration = side.getDurationSeconds();

            return side.getSide() + (tracks.isEmpty() || tracks.get(index).file == null ? "" : String.format(" %02d/%02d", index + 1, music))
                    + "   " + DeckPanel.time(position) + "   -" + DeckPanel.time(Math.max(0, duration - position));
        }
        catch (RuntimeException e)
        {
            return "";
        }
    }

    /** Presses the key whose tip starts like this, for the tests and the keyboard. False if there is none. */
    public boolean press(String tipStart)
    {
        for (Key key : this.keys)
        {
            if (key.tip.startsWith(tipStart))
            {
                key.action.run();

                return true;
            }
        }

        return false;
    }

    /** For the tests: whether the key whose tip starts like this is shown pressed. */
    public boolean isDown(String tipStart)
    {
        for (Key key : this.keys)
        {
            if (key.tip.startsWith(tipStart))
                return key.down.getAsBoolean();
        }

        return false;
    }

    public int getKeyCount()
    {
        return this.keys.size();
    }

    /** One small transport key, drawn like the big ones. */
    static private class Key extends JComponent
    {
        final private TransportKey.Symbol symbol;
        final private Color light;
        final private BooleanSupplier down;
        final private Runnable action;
        private boolean held = false;
        String tip = "";

        Key(TransportKey.Symbol symbol, Color light, BooleanSupplier down, Runnable action)
        {
            this.symbol = symbol;
            this.light = light;
            this.down = down;
            this.action = action;

            this.addMouseListener(new MouseAdapter()
            {
                @Override
                public void mousePressed(MouseEvent e)
                {
                    if (javax.swing.SwingUtilities.isLeftMouseButton(e))
                    {
                        held = true;
                        repaint();
                    }
                }

                @Override
                public void mouseReleased(MouseEvent e)
                {
                    boolean was = held;

                    held = false;
                    repaint();

                    // as with any key: let go outside of it and nothing happens
                    if (was && javax.swing.SwingUtilities.isLeftMouseButton(e) && contains(e.getPoint()))
                        Key.this.action.run();
                }
            });
        }

        @Override
        protected void paintComponent(Graphics g)
        {
            TransportKey.paint(this, g, this.held || this.down.getAsBoolean(), this.symbol, null, this.light);
        }
    }

    /** The two meters and the two lines of text. Paints itself. */
    private class Face extends JComponent
    {
        static final int METER_WIDTH = 62, METERS_WIDTH = 8 + 2 * METER_WIDTH + 6 + 8;

        @Override
        protected void paintComponent(Graphics g)
        {
            Graphics2D g2 = (Graphics2D) g.create();
            int width = this.getWidth(), height = this.getHeight();

            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
            g2.setColor(BACK);
            g2.fillRect(0, 0, width, height);

            for (int channel = 0; channel < 2; channel ++)
                this.paintMeter(g2, 8 + channel * (METER_WIDTH + 6), 5, METER_WIDTH, height - 9, needle[channel], channel == 0 ? "L" : "R");

            int left = METERS_WIDTH + 2;
            double room = width - left - 8;

            if (room > 20)
            {
                Font titleFont = new Font(Font.SANS_SERIF, Font.BOLD, 13), placeFont = new Font(Font.MONOSPACED, Font.BOLD, 11);
                FontMetrics title = g2.getFontMetrics(titleFont), place = g2.getFontMetrics(placeFont);

                g2.setFont(titleFont);
                g2.setColor(TITLE);
                g2.drawString(DeckPanel.fit(title, getTrackText(), room), left, height / 2 - 3);
                g2.setFont(placeFont);
                g2.setColor(AMBER);
                g2.drawString(DeckPanel.fit(place, getPlaceText(), room), left, height / 2 + 13);
            }

            g2.dispose();
        }

        private void paintMeter(Graphics2D g2, double x, double y, double w, double h, double value, String name)
        {
            RoundRectangle2D face = new RoundRectangle2D.Double(x, y, w, h, 6, 6);
            // the needle turns around a point below the face, from 50 degrees left to 50 degrees right
            double cx = x + w / 2, cy = y + h + w * 0.28, radius = h + w * 0.28 - 7;

            g2.setColor(FACE);
            g2.fill(face);
            g2.setColor(FACE_EDGE);
            g2.setStroke(new BasicStroke(1.2f));
            g2.draw(face);

            java.awt.Shape clip = g2.getClip();

            g2.clip(face);
            g2.setStroke(new BasicStroke(1.3f));
            g2.setColor(SCALE);
            g2.draw(new Arc2D.Double(cx - radius, cy - radius, 2 * radius, 2 * radius, 90 - angle(1), angle(1) + 50, Arc2D.OPEN));
            g2.setColor(RED);
            g2.setStroke(new BasicStroke(2.2f));
            g2.draw(new Arc2D.Double(cx - radius, cy - radius, 2 * radius, 2 * radius, 40, 50 - angle(1), Arc2D.OPEN));

            g2.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 8));
            g2.setColor(SCALE);
            g2.drawString(name, (float) x + 4, (float) (y + h - 4));

            double a = Math.toRadians(angle(value));

            g2.setColor(new Color(0x1a1a1a));
            g2.setStroke(new BasicStroke(1.4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g2.draw(new Line2D.Double(cx, cy, cx + Math.sin(a) * (radius + 3), cy - Math.cos(a) * (radius + 3)));
            g2.setClip(clip);
        }

        /** Where the needle stands, in degrees from upright: rest is 50 to the left, 0 VU 22 to the right. */
        private double angle(double value)
        {
            return -50 + Math.min(1.4, Math.max(0, value)) * 72;
        }
    }
}
