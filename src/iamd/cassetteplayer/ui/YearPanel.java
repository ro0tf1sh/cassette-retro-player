package iamd.cassetteplayer.ui;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridLayout;
import java.awt.RenderingHints;
import java.awt.Window;
import java.io.File;
import java.time.Month;
import java.time.ZoneId;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.TreeSet;
import java.util.function.Supplier;

import javax.swing.BorderFactory;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.KeyStroke;

import iamd.cassetteplayer.Texts;
import iamd.cassetteplayer.model.PlayLog;

/**
 * Fork: "Your year on tape". What was listened to in a year: how long, on how many days, month by month, the
 * tracks heard most often and the cassettes heard longest. The tracks heard most often can be made a cassette.
 */
@SuppressWarnings("serial")
public class YearPanel extends JPanel
{
    /** So many tracks and cassettes are listed. */
    static final public int TRACKS = 30, CASSETTES = 15;

    /** What the window asks of the player. */
    public interface Actions
    {
        /** Makes a cassette of these tracks, most played first. Returns false if none was made. */
        public boolean makeCassette(int year, List<File> tracks);
    }

    final private Supplier<List<PlayLog.Entry>> entries;
    final private ZoneId zone;
    final private Actions actions;

    final private JLabel yearLabel = new JLabel("", JLabel.CENTER), totalLabel = new JLabel(" "), hintLabel = new JLabel(" ");
    final private JButton earlierButton = new JButton("\u25c0"), laterButton = new JButton("\u25b6");
    final private JButton cassetteButton = new JButton(Texts.t("Make a cassette of the most played")), closeButton = new JButton(Texts.t("Close"));
    final private JCheckBox countBox = new JCheckBox(Texts.t("Count what I listen to"));
    final private DefaultListModel<String> trackModel = new DefaultListModel<String>(), cassetteModel = new DefaultListModel<String>();
    final private Months months = new Months();

    private TreeSet<Integer> years = new TreeSet<Integer>();
    private PlayLog.Year shown = null;
    private int year;

    /**
     * @param entries  reads what was listened to
     * @param year     the year to start with
     * @param close    closes the window
     */
    public YearPanel(Supplier<List<PlayLog.Entry>> entries, ZoneId zone, int year, Actions actions, Runnable close)
    {
        super(new BorderLayout(8, 10));

        this.entries = entries;
        this.zone = zone;
        this.actions = actions;
        this.year = year;

        this.build();

        this.earlierButton.addActionListener(e -> this.step(-1));
        this.laterButton.addActionListener(e -> this.step(1));
        this.closeButton.addActionListener(e -> close.run());
        this.countBox.addActionListener(e ->
        {
            PlayLog.setEnabled(this.countBox.isSelected());
            this.present();
        });
        this.cassetteButton.addActionListener(e ->
        {
            if (this.shown != null)
                this.actions.makeCassette(this.shown.year, this.getTopFiles());
        });

        this.refresh();
    }

    /** Opens the window. It does not block the player. */
    static public JDialog showDialog(Window owner, Supplier<List<PlayLog.Entry>> entries, ZoneId zone, int year, Actions actions)
    {
        final JDialog dialog = new JDialog(owner, Texts.t("Your year on tape"), JDialog.ModalityType.MODELESS);

        dialog.setContentPane(new YearPanel(entries, zone, year, actions, dialog::dispose));
        dialog.setDefaultCloseOperation(JDialog.DISPOSE_ON_CLOSE);
        dialog.pack();
        dialog.setLocationRelativeTo(owner);
        dialog.getRootPane().registerKeyboardAction(e -> dialog.dispose(), KeyStroke.getKeyStroke("ESCAPE"), JComponent.WHEN_IN_FOCUSED_WINDOW);
        dialog.setVisible(true);

        return dialog;
    }

    private void build()
    {
        JPanel top = new JPanel(new BorderLayout(8, 6)), yearRow = new JPanel(new FlowLayout(FlowLayout.CENTER, 10, 0));
        JPanel lists = new JPanel(new GridLayout(1, 2, 10, 0)), bottom = new JPanel(new BorderLayout(8, 6)), keys = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        JPanel middle = new JPanel(new BorderLayout(8, 10));

        this.setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));
        this.setPreferredSize(new Dimension(780, 600));

        this.yearLabel.setFont(this.yearLabel.getFont().deriveFont(Font.BOLD, this.yearLabel.getFont().getSize2D() + 8f));
        this.yearLabel.setPreferredSize(new Dimension(110, 34));
        this.earlierButton.setToolTipText(Texts.t("The year before"));
        this.laterButton.setToolTipText(Texts.t("The year after"));
        yearRow.add(this.earlierButton);
        yearRow.add(this.yearLabel);
        yearRow.add(this.laterButton);

        this.totalLabel.setHorizontalAlignment(JLabel.CENTER);
        this.totalLabel.setFont(this.totalLabel.getFont().deriveFont(this.totalLabel.getFont().getSize2D() + 2f));
        top.add(yearRow, BorderLayout.NORTH);
        top.add(this.totalLabel, BorderLayout.SOUTH);

        this.months.setPreferredSize(new Dimension(760, 150));

        lists.add(titled(Texts.t("Heard most often"), this.trackModel));
        lists.add(titled(Texts.t("Cassettes heard longest"), this.cassetteModel));
        middle.add(this.months, BorderLayout.NORTH);
        middle.add(lists, BorderLayout.CENTER);

        this.countBox.setToolTipText(Texts.t("The player writes down every track it has played for half a minute, in a file in your home folder. Nothing of it leaves this computer"));
        this.cassetteButton.setToolTipText(Texts.t("Puts the tracks heard most often in this year on a cassette, as many as fit on 2 x 45 minutes"));
        keys.add(this.cassetteButton);
        keys.add(this.closeButton);
        bottom.add(this.hintLabel, BorderLayout.NORTH);
        bottom.add(this.countBox, BorderLayout.WEST);
        bottom.add(keys, BorderLayout.EAST);

        this.add(top, BorderLayout.NORTH);
        this.add(middle, BorderLayout.CENTER);
        this.add(bottom, BorderLayout.SOUTH);
    }

    static private JPanel titled(String title, DefaultListModel<String> model)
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
        JLabel label = new JLabel(title);

        if (!java.awt.GraphicsEnvironment.isHeadless())
            javax.swing.ToolTipManager.sharedInstance().registerComponent(list);

        label.setFont(label.getFont().deriveFont(Font.BOLD));
        panel.add(label, BorderLayout.NORTH);
        panel.add(new JScrollPane(list), BorderLayout.CENTER);

        return panel;
    }

    /** Reads again what was listened to and shows the year. */
    public void refresh()
    {
        List<PlayLog.Entry> all = this.entries.get();

        this.years = PlayLog.getYears(all, this.zone);
        this.shown = PlayLog.summarize(all, this.year, this.zone);
        this.present();
    }

    private void step(int by)
    {
        Integer next = by < 0 ? this.years.lower(this.year) : this.years.higher(this.year);

        if (next == null)
            return;

        this.year = next;
        this.refresh();
    }

    private void present()
    {
        PlayLog.Year y = this.shown;

        this.yearLabel.setText(Integer.toString(y.year));
        this.earlierButton.setEnabled(this.years.lower(y.year) != null);
        this.laterButton.setEnabled(this.years.higher(y.year) != null);
        this.countBox.setSelected(PlayLog.isEnabled());

        this.trackModel.clear();
        this.cassetteModel.clear();

        for (int i = 0; i < y.tracks.size() && i < TRACKS; i ++)
            this.trackModel.addElement(String.format("%d \u00d7   %s", y.tracks.get(i).plays, y.tracks.get(i).label));

        for (int i = 0; i < y.cassettes.size() && i < CASSETTES; i ++)
            this.cassetteModel.addElement(String.format("%s   %s", getTime(y.cassettes.get(i).seconds), y.cassettes.get(i).label));

        this.months.set(y.months);
        this.cassetteButton.setEnabled(!y.tracks.isEmpty());

        if (y.plays == 0)
        {
            this.totalLabel.setText(Texts.t("Nothing counted in %d yet", y.year));
            this.hintLabel.setText(PlayLog.isEnabled() ? Texts.t("From now on the player counts every track that plays for half a minute.") : Texts.t("Counting is switched off. Nothing is written down."));
        }
        else
        {
            this.totalLabel.setText(Texts.t(y.plays == 1 ? "%s of music, 1 track, on %d of its days" : "%s of music, %d tracks, on %d of its days",
                    y.plays == 1 ? new Object[] { getTime(y.seconds), y.days } : new Object[] { getTime(y.seconds), y.plays, y.days }));
            this.hintLabel.setText(PlayLog.isEnabled() ? " " : Texts.t("Counting is switched off. Nothing is written down."));
        }
    }

    /** 2 h 05 min, or 7 min below an hour. */
    static public String getTime(double seconds)
    {
        long minutes = Math.round(seconds / 60);

        return minutes >= 60 ? String.format("%d h %02d min", minutes / 60, minutes % 60) : String.format("%d min", minutes);
    }

    /** The tracks of the shown year that are listed, most played first. */
    public List<File> getTopFiles()
    {
        List<File> files = new ArrayList<File>();

        for (int i = 0; this.shown != null && i < this.shown.tracks.size() && i < TRACKS; i ++)
            files.add(this.shown.tracks.get(i).file);

        return files;
    }

    // for the tests
    public int getYear()                 { return this.shown.year; }
    public String getTotalText()         { return this.totalLabel.getText(); }
    public String getHintText()          { return this.hintLabel.getText(); }
    public int getTrackRowCount()        { return this.trackModel.size(); }
    public int getCassetteRowCount()     { return this.cassetteModel.size(); }
    public String getTrackRow(int row)   { return this.trackModel.get(row); }
    public String getCassetteRow(int row){ return this.cassetteModel.get(row); }
    public boolean canEarlier()          { return this.earlierButton.isEnabled(); }
    public boolean canLater()            { return this.laterButton.isEnabled(); }
    public boolean canMakeCassette()     { return this.cassetteButton.isEnabled(); }
    public boolean isCounting()          { return this.countBox.isSelected(); }
    public void pressEarlier()           { this.earlierButton.doClick(0); }
    public void pressLater()             { this.laterButton.doClick(0); }
    public void pressMakeCassette()      { this.cassetteButton.doClick(0); }
    public void pressCount()             { this.countBox.doClick(0); }

    /** The twelve months as bars. Paints itself. */
    static private class Months extends JComponent
    {
        static final private Color BAR = new Color(0xe08a00), EMPTY = new Color(0, 0, 0, 28);

        private double[] seconds = new double[12];

        void set(double[] seconds)
        {
            this.seconds = seconds.clone();
            this.repaint();
        }

        @Override
        protected void paintComponent(Graphics g)
        {
            Graphics2D g2 = (Graphics2D) g.create();
            FontMetrics metrics = g2.getFontMetrics();
            int width = this.getWidth(), height = this.getHeight(), text = metrics.getHeight();
            double most = 0, step = width / 12.0;
            Locale locale = Texts.isGerman() ? Locale.GERMAN : Locale.ENGLISH;

            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);

            for (double s : this.seconds)
                most = Math.max(most, s);

            // above the bar its hours, below it the month
            int room = Math.max(1, height - 2 * text - 8);

            for (int m = 0; m < 12; m ++)
            {
                int x = (int) Math.round(m * step) + 4, w = (int) Math.round((m + 1) * step) - 4 - x;
                int bar = most > 0 ? (int) Math.round(room * this.seconds[m] / most) : 0;
                String name = Month.of(m + 1).getDisplayName(TextStyle.SHORT, locale);

                if (this.seconds[m] > 0)
                    bar = Math.max(2, bar);

                g2.setColor(EMPTY);
                g2.fillRect(x, text + 4 + room - 1, w, 1);
                g2.setColor(BAR);
                g2.fillRoundRect(x, text + 4 + room - bar, w, bar, 4, 4);
                g2.setColor(this.getForeground());
                g2.drawString(name, x + (w - metrics.stringWidth(name)) / 2, height - metrics.getDescent() - 1);

                if (this.seconds[m] > 0)
                {
                    String hours = getShort(this.seconds[m]);

                    g2.drawString(hours, x + (w - metrics.stringWidth(hours)) / 2, text + 4 + room - bar - 3);
                }
            }

            g2.dispose();
        }

        /** 12 h, 1.5 h, 20 min: short enough to stand above a bar. */
        static private String getShort(double seconds)
        {
            double hours = seconds / 3600;

            return hours >= 10 ? String.format("%.0f h", hours) : hours >= 1 ? String.format(Locale.ROOT, "%.1f h", hours) : String.format("%d min", Math.max(1, Math.round(seconds / 60)));
        }
    }
}
