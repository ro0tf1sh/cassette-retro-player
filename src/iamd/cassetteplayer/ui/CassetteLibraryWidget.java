package iamd.cassetteplayer.ui;

import iamd.cassetteplayer.Texts;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.Shape;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseMotionAdapter;
import java.awt.event.MouseWheelEvent;
import java.awt.event.MouseWheelListener;
import java.awt.geom.AffineTransform;
import java.awt.geom.RoundRectangle2D;
import java.io.File;
import java.util.prefs.Preferences;

import javax.swing.SwingUtilities;

import iamd.cassetteplayer.Cassette;
import iamd.cassetteplayer.Cassette.Side;
import iamd.cassetteplayer.model.CassetteLibraryDataModel;
import iamd.cassetteplayer.CassettePainter;
import iamd.cassetteplayer.audio.MP3FilePlayerWrapper;
import iamd.ui.GraphicsPanel;
import iamd.ui.ScopedAffineTransform;

@SuppressWarnings("serial")
public class CassetteLibraryWidget extends GraphicsPanel
{
    Font font = new Font("Arial", Font.BOLD, 40);
    
    CassetteLibraryDataModel dataModel;
    protected Point currentMouseLocation;
    private int hoverCassette, forceHoverCassette;

    /** Fork: true while the mouse is over a cassette, false over the free part of the shelf. */
    public boolean isOverCassette() { return this.hoverCassette != -1; }
    /** Fork: where the tile without a cassette, the first of the shelf, was painted last, null while it is scrolled out of sight. */
    private Shape newTileOutline = null;
    /** Fork: true if this point is on the first tile, which offers what the shelf can do. */
    public boolean isOverNewTile(Point point) { return this.newTileOutline != null && point != null && this.newTileOutline.contains(point); }
    /** Where each cassette was painted last, by its number in the shelf. */
    final private java.util.Map<Integer, Shape> paintedOutlines = new java.util.HashMap<Integer, Shape>();

    // Fork: the shelf no longer shrinks every cassette to fit the window. It shows a fixed number of
    // columns (Ctrl + mouse wheel changes it) and scrolls vertically with the mouse wheel.
    static final private int MIN_COLUMNS = 2, MAX_COLUMNS = 10, DEFAULT_COLUMNS = 4;
    static final private String PREF_COLUMNS = "libraryColumns";
    final private Preferences preferences = Preferences.userNodeForPackage(CassetteLibraryWidget.class);
    private int columns = Math.max(MIN_COLUMNS, Math.min(MAX_COLUMNS, preferences.getInt(PREF_COLUMNS, DEFAULT_COLUMNS)));
    // Fork: every cassette sits in a tile of its own, with its name underneath. The idea of the tiles follows the
    // shelf of Cassette Retro Player 0.2.0 by Ismael Aguilera (Apache-2.0); the drawing code is written for this fork.
    /** Height of one row of the shelf in scene units: the cassette, made a little smaller, and its name below. */
    static final private double ROW_HEIGHT = 600;
    static final private double TILE_INSET = 14, TILE_ROUND = 44, CASSETTE_SCALE = 0.84, CASSETTE_TOP = 40, NAME_BASELINE = 540;
    static final private Color TILE = new Color(58, 60, 66, 215), TILE_OVER = new Color(74, 77, 85, 235), TILE_EDGE = new Color(0, 0, 0, 120);
    static final private Color TILE_LIGHT = new Color(0xffb000), NAME = new Color(0xd6d8dd), NAME_OVER = Color.WHITE, HINT = new Color(0xa9acb3);
    static final private Font NAME_FONT = new Font(Font.SANS_SERIF, Font.PLAIN, 46);

    static private Shape tile()
    {
        return new RoundRectangle2D.Double(TILE_INSET, TILE_INSET, CassettePainter.CASSETTE_IMAGE_SIZE.getWidth() - 2 * TILE_INSET,
                ROW_HEIGHT - 2 * TILE_INSET, TILE_ROUND, TILE_ROUND);
    }

    /** The name of a cassette as it stands under it: what is written on its label, both sides if they differ. */
    static public String nameOf(Cassette cassette)
    {
        String a = cassette.getCassetteSide(Side.A).getHeaderLine(), b = cassette.getCassetteSide(Side.B).getHeaderLine();

        a = a == null ? "" : a.trim();
        b = b == null ? "" : b.trim();

        return a.isEmpty() ? b : b.isEmpty() || a.equals(b) ? a : a + " / " + b;
    }

    /** Shortens a text with an ellipsis until it fits. */
    static private String fit(String text, java.awt.FontMetrics metrics, double room)
    {
        if (metrics.stringWidth(text) <= room)
            return text;

        while (text.length() > 1 && metrics.stringWidth(text + "\u2026") > room)
            text = text.substring(0, text.length() - 1);

        return text.stripTrailing() + "\u2026";
    }

    /** Vertical scroll position in scene units (one row is ROW_HEIGHT high). */
    private double scrollY = 0;
    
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
            public void onCasseteClicked(MouseEvent event, Cassette cassette)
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
                if (settling != null)
                    settling.restart();

                refresh();
            }
        });
        
        this.addMouseMotionListener(new MouseMotionAdapter()
        {
            @Override
            public void mouseMoved(MouseEvent e)
            {
                currentMouseLocation = e.getPoint();

                // Fork: the shelf is painted again only when the mouse is over another cassette than before.
                // It used to be painted completely at every movement of the mouse.
                int over = -1;

                for (java.util.Map.Entry<Integer, Shape> outline : paintedOutlines.entrySet())
                {
                    if (outline.getValue().contains(currentMouseLocation))
                        over = outline.getKey();
                }

                // Fork: the first tile can be clicked, the hand says so
                setCursor(over == -1 && isOverNewTile(currentMouseLocation) ? java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR) : java.awt.Cursor.getDefaultCursor());

                if (forceHoverCassette == -1 && over == hoverCassette)
                    return;

                forceHoverCassette = -1;
                
                repaint();
            }
        });
        
        this.addMouseListener(new MouseAdapter()
        {
            // The context menu trigger arrives on press under Linux and macOS and on release under Windows.
            // The original only looked at the release, so the menu never appeared on Linux.
            @Override
            public void mousePressed(MouseEvent e)
            {
                if (e.isPopupTrigger() && hoverCassette != -1)
                {
                    dataModel.setCurrentCassetteIndex(e, hoverCassette);
                }
            }

            @Override
            public void mouseReleased(MouseEvent e)
            {
                if (hoverCassette == -1)
                    return;

                if (e.isPopupTrigger() || SwingUtilities.isLeftMouseButton(e))
                {
                    dataModel.setCurrentCassetteIndex(e, hoverCassette);
                }
            }
        });

        this.addMouseWheelListener(new MouseWheelListener()
        {
            @Override
            public void mouseWheelMoved(MouseWheelEvent e)
            {
                if (e.isControlDown())
                {
                    setColumns(columns + (e.getPreciseWheelRotation() > 0 ? 1 : -1));
                }
                else
                {
                    scrollTo(scrollY + e.getPreciseWheelRotation() * ROW_HEIGHT / 3);
                }

                currentMouseLocation = e.getPoint();
                forceHoverCassette = -1;
            }
        });
    }

    /** Screen pixels per scene unit: the columns always fill the width of the panel. */
    private double getShelfScale()
    {
        return Math.max(1, getWidth()) / (this.columns * CassettePainter.CASSETTE_IMAGE_SIZE.getWidth());
    }

    /** Number of rows including the tile for new cassettes, which comes before the first one. */
    private int getRowCount()
    {
        return (this.dataModel.getCassettes().length + this.columns) / this.columns;
    }

    /** Fork: tiles before the first cassette. The one for new cassettes stands first: on a full shelf its end is far away. */
    static final private int NEW_TILES = 1;

    private double getMaxScrollY()
    {
        double visibleHeight = getHeight() / getShelfScale();

        return Math.max(0, getRowCount() * ROW_HEIGHT - visibleHeight);
    }

    private void scrollTo(double newScrollY)
    {
        // Whole screen pixels only: the cached cassette images stay valid while scrolling.
        double scale = getShelfScale();

        this.scrollY = Math.max(0, Math.min(getMaxScrollY(), Math.rint(newScrollY * scale) / scale));

        this.repaint();
    }

    private void scrollToCassette(int index)
    {
        if (index < 0)
            return;

        double rowHeight = ROW_HEIGHT;
        double top = ((index + NEW_TILES) / this.columns) * rowHeight;
        double visibleHeight = getHeight() / getShelfScale();

        if (top < this.scrollY)
            scrollTo(top);
        else if (top + rowHeight > this.scrollY + visibleHeight)
            scrollTo(top + rowHeight - visibleHeight);
    }

    public int getColumns()
    {
        return this.columns;
    }

    public void setColumns(int newColumns)
    {
        newColumns = Math.max(MIN_COLUMNS, Math.min(MAX_COLUMNS, newColumns));

        if (newColumns == this.columns)
            return;

        // Keep the row that is at the top of the window at the top.
        int topIndex = (int) (this.scrollY / ROW_HEIGHT) * this.columns;

        this.columns = newColumns;
        this.preferences.putInt(PREF_COLUMNS, newColumns);

        // the pictures of the old size are of no use any more, also those out of sight
        for (Cassette cassette : this.dataModel.getCassettes())
            cassette.invalidateCache();

        this.scrollY = (topIndex / newColumns) * ROW_HEIGHT;

        refresh();
    }
    
    /** Fork: a cassette knows itself whether its picture still fits. All of them used to be drawn anew here. */
    public void refresh()
    {
        scrollTo(this.scrollY);
    }

    /** How long the size of a new window has to stay the same before the cassettes are drawn. */
    static final private int SETTLE_MILLISECONDS = 40;

    private javax.swing.Timer settling = null;
    private boolean settled = false;

    /**
     * Fork: a new window gets its final size from the desktop only after it was painted once. The cassettes
     * were drawn for both sizes, which doubled the wait. The first picture is now the shelf with its names,
     * the cassettes follow as soon as the size stands still.
     */
    private boolean isSettled()
    {
        // painted into a picture, without a window: there is nothing to wait for
        if (this.settled || !this.isShowing())
            return true;

        if (this.settling == null)
        {
            this.settling = new javax.swing.Timer(SETTLE_MILLISECONDS, e ->
            {
                this.settled = true;
                this.settling = null;
                this.repaint();
            });

            this.settling.setRepeats(false);
            this.settling.start();
        }

        return false;
    }

    /** From the corner of a tile to the cassette on it. */
    static private void toCassette(AffineTransform tx2)
    {
        tx2.translate(CassettePainter.CASSETTE_IMAGE_SIZE.getWidth() * (1 - CASSETTE_SCALE) / 2, CASSETTE_TOP);
        tx2.scale(CASSETTE_SCALE, CASSETTE_SCALE);
    }

    /**
     * Fork: makes the pictures of the visible cassettes, as many at a time as the computer has processors.
     * One after the other, as they were painted, they took most of the time between the start and the shelf.
     */
    private void prepare(Cassette[] cassettes, AffineTransform shelf, int from, int to)
    {
        java.util.stream.IntStream.range(Math.max(0, from), Math.min(cassettes.length, to)).parallel().forEach(i ->
        {
            int tile = i + NEW_TILES;

            AffineTransform tx2 = new AffineTransform(shelf);
            // in the steps in which it is painted, so that it is the same transform to the last digit
            tx2.translate((tile % this.columns) * CassettePainter.CASSETTE_IMAGE_SIZE.getWidth(), (tile / this.columns) * ROW_HEIGHT);
            toCassette(tx2);

            cassettes[i].prepare(tx2, cassettes[i].getCurrentSide(), 0);
        });
    }

    @Override
    protected void paint(Graphics2D g2, AffineTransform tx2, Dimension size)
    {
        RetroPainter.paintBackground(g2, size);
        
        this.hoverCassette = -1;
        this.paintedOutlines.clear();
        this.newTileOutline = null;
        
        Shape currentCassetteOutline = null;
        
        Cassette[] cassettes = dataModel.getCassettes();
        
        int cols = this.columns;
        int rows = getRowCount();

        double rowHeight = ROW_HEIGHT;
        double scale = getShelfScale();

        this.scrollY = Math.max(0, Math.min(getMaxScrollY(), this.scrollY));

        // The transformation of the base class fits a bounding box into the window. The shelf uses its own:
        // fixed scale, shifted by the scroll position.
        tx2 = new AffineTransform();
        tx2.scale(scale, scale);
        tx2.translate(0, -this.scrollY);

        int firstRow = (int) Math.floor(this.scrollY / rowHeight);
        int lastRow = (int) Math.floor((this.scrollY + size.getHeight() / scale) / rowHeight);

        final boolean settled = this.isSettled();

        if (settled)
            this.prepare(cassettes, tx2, Math.max(0, firstRow) * cols - NEW_TILES, Math.min(rows, lastRow + 1) * cols - NEW_TILES);

        for (int r = Math.max(0, firstRow); r < rows && r <= lastRow; r ++)
        {
            for (int c = 0, i = r * cols - NEW_TILES; c < cols && i < cassettes.length; c ++)
            {
                try (ScopedAffineTransform gast = new ScopedAffineTransform(tx2))
                {
                    tx2.translate(
                            c * CassettePainter.CASSETTE_IMAGE_SIZE.getWidth(),
                            r * ROW_HEIGHT);
    
                    if (i >= 0)
                    {
                        // the tile is what the mouse points at, not only the cassette on it
                        Shape outline = tx2.createTransformedShape(tile());

                        this.paintedOutlines.put(i, outline);

                        boolean over = this.forceHoverCassette == i ||
                                (this.forceHoverCassette != i && this.currentMouseLocation != null && outline.contains(this.currentMouseLocation));

                        g2.setColor(over ? TILE_OVER : TILE);
                        g2.fill(outline);
                        g2.setStroke(new BasicStroke(1f));
                        g2.setColor(TILE_EDGE);
                        g2.draw(outline);

                        try (ScopedAffineTransform smaller = new ScopedAffineTransform(tx2))
                        {
                            toCassette(tx2);

                            if (settled)
                                cassettes[i].paint(g2, size, tx2, cassettes[i].getCurrentSide(), 0);
                        }

                        try (ScopedAffineTransform sat = new ScopedAffineTransform(g2))
                        {
                            g2.transform(tx2);
                            g2.setFont(NAME_FONT);
                            g2.setColor(over ? NAME_OVER : NAME);

                            String name = fit(nameOf(cassettes[i]), g2.getFontMetrics(), CassettePainter.CASSETTE_IMAGE_SIZE.getWidth() - 2 * TILE_INSET - 60);

                            g2.drawString(name, (float) ((CassettePainter.CASSETTE_IMAGE_SIZE.getWidth() - g2.getFontMetrics().stringWidth(name)) / 2), (float) NAME_BASELINE);
                        }

                        if (over)
                        {
                            this.hoverCassette = i;
                            
                            String sideAHeaderLine = cassettes[i].getCassetteSide(Side.A).getHeaderLine();
                            String sideBHeaderLine = cassettes[i].getCassetteSide(Side.B).getHeaderLine();

                            if (sideAHeaderLine.equals(sideBHeaderLine))
                                this.setToolTipText(sideAHeaderLine);
                            else
                                this.setToolTipText("A:" + sideAHeaderLine + " - B: " + sideBHeaderLine);
                            
                            currentCassetteOutline = outline;
                        }
                    }
                    else
                    {
                        g2.setColor(HINT);
                        
                        RoundRectangle2D.Double border = new RoundRectangle2D.Double(TILE_INSET + 6, TILE_INSET + 6, 
                                CassettePainter.CASSETTE_IMAGE_SIZE.getWidth() - 2 * TILE_INSET - 12,
                                ROW_HEIGHT - 2 * TILE_INSET - 12, TILE_ROUND, TILE_ROUND);
                        
                        String message1 = Texts.t("New cassette and more");
                        String message2 = Texts.t("Click here"), message3 = Texts.t("or drag music files onto the shelf.");

                        if (this.currentMouseLocation != null && tx2.createTransformedShape(border).contains(this.currentMouseLocation))
                            this.setToolTipText(null);

                        try (ScopedAffineTransform sat = new ScopedAffineTransform(g2))
                        {
                            g2.transform(tx2);
                            g2.translate(CassettePainter.CASSETTE_IMAGE_SIZE.getWidth() / 2, ROW_HEIGHT / 2);

                            g2.setStroke(new BasicStroke(16f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                            g2.drawLine(-50, -125, 50, -125);
                            g2.drawLine(0, -175, 0, -75);

                            // every line is set smaller if it does not fit between the dashes
                            double room = CassettePainter.CASSETTE_IMAGE_SIZE.getWidth() - 140;

                            drawCentred(g2, message1, font.deriveFont(54f), room, 35);
                            drawCentred(g2, message2, font, room, 120);
                            drawCentred(g2, message3, font, room, 175);
                        }

                        float strokeScale = Math.max(.001f, (float) tx2.getScaleX());
                        
                        g2.setStroke(new BasicStroke(5f * strokeScale, BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND, 10.0f, 
                                new float[] { 30.f * strokeScale, 26.f * strokeScale }, 0f));
                        this.newTileOutline = tx2.createTransformedShape(border);
                        g2.draw(this.newTileOutline);
                    }

                    i ++;
                }
            }
        }
        
        if (currentCassetteOutline != null)
        {
            g2.setStroke(new BasicStroke(2.2f));
            g2.setColor(TILE_LIGHT);
            g2.draw(currentCassetteOutline);
            g2.setStroke(new BasicStroke(1));
        }

        paintScrollBar(g2, size, scale);
    }

    static private void drawCentred(Graphics2D g2, String text, Font font, double room, int y)
    {
        int wide = g2.getFontMetrics(font).stringWidth(text);

        g2.setFont(wide > room ? font.deriveFont((float) (font.getSize2D() * room / wide)) : font);
        g2.drawString(text, - g2.getFontMetrics().stringWidth(text) / 2, y);
    }

    /** A slim position marker at the right edge. Only visible when there is something to scroll. */
    private void paintScrollBar(Graphics2D g2, Dimension size, double scale)
    {
        double totalHeight = getRowCount() * ROW_HEIGHT * scale;

        if (totalHeight <= size.getHeight() + 1)
            return;

        double barHeight = Math.max(30, size.getHeight() * size.getHeight() / totalHeight);
        double barTop = (size.getHeight() - barHeight) * (this.scrollY / getMaxScrollY());

        g2.setColor(new Color(255, 255, 255, 110));
        g2.fill(new RoundRectangle2D.Double(size.getWidth() - 9, barTop + 2, 6, barHeight - 4, 6, 6));
    }

	public void openCurrentCassette()
	{
		if (this.hoverCassette != -1)
        {
			this.dataModel.setCurrentCassetteIndex(null, this.hoverCassette);
        }
	}
	
	public void selectAnotherCassette(int x, int y)
	{
		Cassette[] cassettes = dataModel.getCassettes();
		
		int numCassettes = cassettes.length;
		
		if (this.hoverCassette == -1)
        {
			if (numCassettes > 0)
				this.forceHoverCassette = this.hoverCassette = 0;
        }
		else
		{
			int newHoverCassette = this.hoverCassette + x + this.columns * y;
			
			if (newHoverCassette >= 0 && newHoverCassette < numCassettes)
				this.forceHoverCassette = newHoverCassette;
        }

		scrollToCassette(this.forceHoverCassette);
		
		this.repaint();
	}

	public boolean selectCassetteFromFolder(File folder)
	{
		Cassette[] cassettes = dataModel.getCassettes();
		
		for (int i = 0; i < cassettes.length; i ++)
		{
			Cassette cassette = cassettes[i];
			
			int eq = 0, df = 0;
			
			for (Side side : Side.values())
			{
				for (MP3FilePlayerWrapper audioPlayer : cassette.getCassetteSide(side).getAllAudioPlayers())
				{
					if (audioPlayer.file != null)
					{
						if (audioPlayer.file.getParentFile().equals(folder))
							eq ++;
						else
							df ++;
					}
				}
			}
			
			if (eq > 0 && df == 0)
			{
				this.hoverCassette = i;
				scrollToCassette(i);
				return true;
			}
		}
		
		return false;
	}

	public void selectLastCassette()
	{
		this.forceHoverCassette = this.hoverCassette = dataModel.getCassettes().length - 1;
		scrollToCassette(this.hoverCassette);
	}
}
