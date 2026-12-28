package iamd.cassetteplayer.ui;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Component;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;

/**
 * Fork: how a key of the transport row is drawn. A dark key in the colours of the deck, with a symbol, its
 * name and a small light above them that is on while the key is down.
 * The layout (symbol, name, light bar) follows the transport row of Cassette Retro Player 0.2.0 by
 * Ismael Aguilera (Apache-2.0); the drawing code is written for this fork.
 */
final class TransportKey
{
    enum Symbol { EJECT, STOP, RWND, PLAY, FFWD, PAUSE, FLIP, FULL }

    static final Color GREEN = new Color(0x53d769), AMBER = new Color(0xffb000);

    static final private Color BACK = new Color(0x1c1d20), TOP = new Color(0x41444b), BOTTOM = new Color(0x2c2e33);
    static final private Color TOP_DOWN = new Color(0x1f2023), BOTTOM_DOWN = new Color(0x2a2c31);
    static final private Color EDGE = new Color(0x0d0e10), SHINE = new Color(255, 255, 255, 34), LIGHT_OFF = new Color(0x15161a);
    static final private Color INK = new Color(0xd6d8dd), INK_DOWN = new Color(0xffffff);
    static final private Font FONT = new Font(Font.SANS_SERIF, Font.BOLD, 11);

    private TransportKey()
    {
    }

    static void paint(Component c, Graphics g, boolean down, Symbol symbol, String name, Color light)
    {
        Graphics2D g2 = (Graphics2D) g.create();
        int w = c.getWidth(), h = c.getHeight();

        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        g2.setColor(BACK);
        g2.fillRect(0, 0, w, h);

        RoundRectangle2D key = new RoundRectangle2D.Double(2.5, 2.5, w - 5, h - 5, 7, 7);

        g2.setPaint(new GradientPaint(0, 2, down ? TOP_DOWN : TOP, 0, h - 2, down ? BOTTOM_DOWN : BOTTOM));
        g2.fill(key);
        g2.setColor(EDGE);
        g2.setStroke(new BasicStroke(1.4f));
        g2.draw(key);

        if (!down)
        {
            g2.setColor(SHINE);
            g2.setStroke(new BasicStroke(1f));
            g2.draw(new Line2D.Double(7, 4.2, w - 7, 4.2));
        }

        int push = down ? 1 : 0;
        double barWidth = Math.min(30, w * 0.28);
        RoundRectangle2D bar = new RoundRectangle2D.Double((w - barWidth) / 2, 8 + push, barWidth, 3.5, 3.5, 3.5);

        if (down && light != null)
        {
            g2.setColor(new Color(light.getRed(), light.getGreen(), light.getBlue(), 60));
            g2.fill(new RoundRectangle2D.Double(bar.getX() - 3, bar.getY() - 2.5, barWidth + 6, 8.5, 8, 8));
            g2.setColor(light);
        }
        else
            g2.setColor(LIGHT_OFF);

        g2.fill(bar);

        // symbol and name next to each other; the name is left out when the key is too narrow for it
        g2.setFont(FONT);
        FontMetrics metrics = g2.getFontMetrics();
        boolean withName = name != null && w >= 26 + metrics.stringWidth(name) + 22;
        double size = 13, gap = 9, total = size + (withName ? gap + metrics.stringWidth(name) : 0);
        double left = (w - total) / 2, middle = h / 2.0 + 5 + push;

        g2.setColor(down ? INK_DOWN : INK);
        symbol(g2, symbol, left, middle - size / 2, size);

        if (withName)
            g2.drawString(name, (float) (left + size + gap), (float) (middle + (metrics.getAscent() - metrics.getDescent()) / 2.0 - 0.5));

        g2.dispose();
    }

    static private void symbol(Graphics2D g2, Symbol symbol, double x, double y, double s)
    {
        switch (symbol)
        {
        case STOP:
            g2.fill(new RoundRectangle2D.Double(x + 1, y + 1, s - 2, s - 2, 2, 2));
            break;
        case PLAY:
            g2.fill(triangle(x + 1.5, y, s - 2, s, true));
            break;
        case FFWD:
            g2.fill(triangle(x - 1, y + 1, s * 0.58, s - 2, true));
            g2.fill(triangle(x - 1 + s * 0.52, y + 1, s * 0.58, s - 2, true));
            break;
        case RWND:
            g2.fill(triangle(x + 1 + s * 0.52, y + 1, s * 0.58, s - 2, false));
            g2.fill(triangle(x + 1, y + 1, s * 0.58, s - 2, false));
            break;
        case PAUSE:
            g2.fill(new Rectangle2D.Double(x + 1.5, y + 0.5, s * 0.29, s - 1));
            g2.fill(new Rectangle2D.Double(x + s - 1.5 - s * 0.29, y + 0.5, s * 0.29, s - 1));
            break;
        case EJECT:
        {
            Path2D up = new Path2D.Double();

            up.moveTo(x + s / 2, y + 0.5);
            up.lineTo(x + s, y + s * 0.6);
            up.lineTo(x, y + s * 0.6);
            up.closePath();
            g2.fill(up);
            g2.fill(new Rectangle2D.Double(x, y + s * 0.76, s, s * 0.2));
            break;
        }
        case FULL:
        {
            // a small window that grows into a big one: back from the mini player
            g2.setStroke(new BasicStroke(1.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g2.draw(new RoundRectangle2D.Double(x + 0.5, y + 1.5, s - 1, s - 3, 2, 2));
            g2.fill(new Rectangle2D.Double(x + 0.5, y + 1.5, s - 1, 2.6));
            g2.fill(new Rectangle2D.Double(x + 3, y + s * 0.55, s * 0.36, s * 0.24));
            break;
        }
        case FLIP:
        {
            // two arrows, one each way: the cassette is turned over
            double a = y + s * 0.27, b = y + s * 0.73, head = s * 0.24;

            g2.setStroke(new BasicStroke(1.7f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g2.draw(new Line2D.Double(x, a, x + s, a));
            g2.draw(new Line2D.Double(x + s, a, x + s - head, a - head));
            g2.draw(new Line2D.Double(x + s, a, x + s - head, a + head));
            g2.draw(new Line2D.Double(x, b, x + s, b));
            g2.draw(new Line2D.Double(x, b, x + head, b - head));
            g2.draw(new Line2D.Double(x, b, x + head, b + head));
            break;
        }
        }
    }

    static private Path2D triangle(double x, double y, double w, double h, boolean right)
    {
        Path2D path = new Path2D.Double();

        path.moveTo(right ? x : x + w, y);
        path.lineTo(right ? x + w : x, y + h / 2);
        path.lineTo(right ? x : x + w, y + h);
        path.closePath();

        return path;
    }
}
