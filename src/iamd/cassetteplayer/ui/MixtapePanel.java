package iamd.cassetteplayer.ui;

import java.awt.BorderLayout;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GridLayout;
import java.awt.Window;
import java.io.File;
import java.util.function.IntConsumer;

import javax.swing.BorderFactory;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.KeyStroke;
import javax.swing.SwingWorker;

import iamd.cassetteplayer.Texts;
import iamd.cassetteplayer.audio.MP3FilePlayer;
import iamd.cassetteplayer.model.MusicFolder;

/**
 * Fork: the proposal of a mixtape. It shows both sides before anything is made. "Another one" draws anew,
 * "Take it" hands the mixtape back, closing the window makes nothing.
 */
public class MixtapePanel extends JPanel
{
    final private Drawer draw;
    final private Runnable close;
    final private String name;

    final private JLabel title = new JLabel(" ");
    final private JLabel labelA = new JLabel(" "), labelB = new JLabel(" ");
    final private DefaultListModel<String> modelA = new DefaultListModel<String>(), modelB = new DefaultListModel<String>();
    final private JButton takeButton = new JButton(Texts.t("Take it"));
    final private JButton anotherButton = new JButton(Texts.t("Another one"));
    final private JButton cancelButton = new JButton(Texts.t("Cancel"));

    private long drawing = 0;
    private MusicFolder.Mix shown = null, taken = null;
    private boolean closed = false;

    /** Draws a mixtape. Runs beside the window. */
    public interface Drawer
    {
        /**
         * @param number   0, 1, 2 ...; the same number gives the same mixtape
         * @param progress to be told how many files were looked at so far
         */
        public MusicFolder.Mix draw(long number, IntConsumer progress);
    }

    /**
     * @param name  the name the cassette will get
     * @param draw  draws the mixtapes
     * @param close closes the window this panel sits in
     */
    public MixtapePanel(String name, Drawer draw, Runnable close)
    {
        super(new BorderLayout(0, 8));

        this.name = name;
        this.draw = draw;
        this.close = close;

        JPanel sides = new JPanel(new GridLayout(1, 2, 10, 0)), keys = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));

        this.setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));
        this.setPreferredSize(new Dimension(760, 460));
        this.title.setFont(this.title.getFont().deriveFont(16f));

        sides.add(side(this.labelA, this.modelA));
        sides.add(side(this.labelB, this.modelB));

        keys.add(this.anotherButton);
        keys.add(this.takeButton);
        keys.add(this.cancelButton);

        this.add(this.title, BorderLayout.NORTH);
        this.add(sides, BorderLayout.CENTER);
        this.add(keys, BorderLayout.SOUTH);

        this.anotherButton.setToolTipText(Texts.t("Draws other music. Nothing is made until you take one."));
        this.anotherButton.addActionListener(e -> draw(drawing + 1, true));
        this.cancelButton.addActionListener(e -> close());
        this.takeButton.addActionListener(e ->
        {
            taken = shown;
            close();
        });
    }

    static private JPanel side(JLabel label, DefaultListModel<String> model)
    {
        JPanel panel = new JPanel(new BorderLayout(0, 4));
        JList<String> list = new JList<String>(model)
        {
            // rows are as wide as the list: a long name is cut in its row instead of scrolling sideways
            @Override
            public boolean getScrollableTracksViewportWidth()
            {
                return true;
            }

            // and the whole name is there when the mouse rests on it
            @Override
            public String getToolTipText(java.awt.event.MouseEvent e)
            {
                int row = this.locationToIndex(e.getPoint());

                return row >= 0 && this.getCellBounds(row, row).contains(e.getPoint()) ? this.getModel().getElementAt(row) : null;
            }
        };

        javax.swing.ToolTipManager.sharedInstance().registerComponent(list);

        list.setFocusable(false);
        panel.add(label, BorderLayout.NORTH);
        panel.add(new JScrollPane(list), BorderLayout.CENTER);

        return panel;
    }

    /** Opens the window and returns the mixtape that was taken, null if none was. */
    static public MusicFolder.Mix showDialog(Window owner, String name, Drawer draw)
    {
        final JDialog dialog = new JDialog(owner, Texts.t("Mixtape of the week"), JDialog.ModalityType.APPLICATION_MODAL);
        final MixtapePanel panel = new MixtapePanel(name, draw, dialog::dispose);

        dialog.setContentPane(panel);
        dialog.setDefaultCloseOperation(JDialog.DISPOSE_ON_CLOSE);
        dialog.pack();
        dialog.setLocationRelativeTo(owner);
        dialog.getRootPane().registerKeyboardAction(e -> panel.close(), KeyStroke.getKeyStroke("ESCAPE"), JComponent.WHEN_IN_FOCUSED_WINDOW);
        dialog.addWindowListener(new java.awt.event.WindowAdapter()
        {
            @Override
            public void windowClosed(java.awt.event.WindowEvent e)
            {
                panel.closed = true;
            }
        });

        panel.draw(0, true);
        dialog.setVisible(true);

        return panel.taken;
    }

    private void close()
    {
        this.closed = true;
        this.close.run();
    }

    /**
     * Draws mixtape number <code>number</code> and shows it.
     *
     * @param beside true: beside the window, false: at once (for tests)
     */
    public void draw(final long number, boolean beside)
    {
        this.drawing = number;
        this.shown = null;
        this.title.setText(Texts.t("Drawing a mixtape ..."));
        this.modelA.clear();
        this.modelB.clear();
        this.labelA.setText(" ");
        this.labelB.setText(" ");
        this.updateKeys(false);

        if (!beside)
        {
            this.present(this.draw.draw(number, null));
            return;
        }

        this.setCursor(Cursor.getPredefinedCursor(Cursor.WAIT_CURSOR));

        new SwingWorker<MusicFolder.Mix, Integer>()
        {
            @Override
            protected MusicFolder.Mix doInBackground()
            {
                return draw.draw(number, count -> publish(count));
            }

            @Override
            protected void process(java.util.List<Integer> counts)
            {
                if (!closed && drawing == number && shown == null && !counts.isEmpty())
                    title.setText(Texts.t("Drawing a mixtape ... %d files looked at", counts.get(counts.size() - 1)));
            }

            @Override
            protected void done()
            {
                // an answer that comes after the window was closed, or after another draw was asked for
                if (closed || drawing != number)
                    return;

                setCursor(Cursor.getDefaultCursor());

                try
                {
                    present(this.get());
                }
                catch (Exception e)
                {
                    Throwable cause = e.getCause() != null ? e.getCause() : e;

                    title.setText(Texts.t("The mixtape could not be drawn: %s", cause.getMessage() != null ? cause.getMessage() : cause.toString()));
                    updateKeys(true);
                }
            }
        }.execute();
    }

    private void present(MusicFolder.Mix mix)
    {
        this.shown = mix;

        if (mix == null || mix.isEmpty())
        {
            this.shown = null;
            this.title.setText(Texts.t("No mixtape: the music that is on no cassette yet has no tracks short enough for one"));
            this.updateKeys(true);

            return;
        }

        this.title.setText(this.name);
        this.labelA.setText(Texts.t("Side A") + "  \u00b7  " + MP3FilePlayer.getTrackLengthAsString(mix.secondsA));
        this.labelB.setText(Texts.t("Side B") + "  \u00b7  " + MP3FilePlayer.getTrackLengthAsString(mix.secondsB));

        for (File file : mix.sideA)
            this.modelA.addElement(row(mix, file));

        for (File file : mix.sideB)
            this.modelB.addElement(row(mix, file));

        this.updateKeys(true);
    }

    static private String row(MusicFolder.Mix mix, File file)
    {
        Double seconds = mix.seconds.get(file);
        String name = file.getName();
        int dot = name.lastIndexOf('.');

        return (seconds == null ? "" : MP3FilePlayer.getTrackLengthAsString(seconds) + "   ") + (dot > 0 ? name.substring(0, dot) : name);
    }

    private void updateKeys(boolean idle)
    {
        this.takeButton.setEnabled(idle && this.shown != null);
        this.anotherButton.setEnabled(idle);
    }

    // ---- for tests

    public MusicFolder.Mix getShown()  { return this.shown; }
    public MusicFolder.Mix getTaken()  { return this.taken; }
    public String getTitleText()       { return this.title.getText(); }
    public String getSideText(boolean a) { return (a ? this.labelA : this.labelB).getText(); }
    public int getRowCount(boolean a)  { return (a ? this.modelA : this.modelB).size(); }
    public boolean canTake()           { return this.takeButton.isEnabled(); }
    public void pressTake()            { this.takeButton.doClick(0); }
    public void pressAnother()         { this.anotherButton.doClick(0); }
}
