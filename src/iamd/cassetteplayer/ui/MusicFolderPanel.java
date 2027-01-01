package iamd.cassetteplayer.ui;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Window;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.Transferable;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;

import javax.swing.BorderFactory;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextField;
import javax.swing.KeyStroke;
import javax.swing.SwingWorker;
import javax.swing.TransferHandler;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;

import iamd.cassetteplayer.Cassette;
import iamd.cassetteplayer.Texts;
import iamd.cassetteplayer.model.MusicFolder;

/**
 * Fork: the window "New cassette from my music". It lists the music of the music folder that is on no cassette
 * of the shelf. From the list a cassette can be made, or files dragged onto the shelf. The folder is only
 * read, and the search runs beside the window so that a big collection does not freeze it.
 */
public class MusicFolderPanel extends JPanel
{
    /** What the window asks the player to do. */
    public interface Actions
    {
        /** Asks the user for the music folder. Null if the user gave none. */
        public File chooseFolder();

        /** Makes a cassette of these files and puts it on the shelf. False if it was not made. */
        public boolean makeCassette(List<File> files);

        /** Offers a mixtape drawn from these files. True if one was taken. */
        public boolean mixtape(List<File> candidates);
    }

    /** At most this many rows are shown at once. The count says how many there are, the filter finds the others. */
    static final public int ROWS = 2000;

    final private Supplier<Cassette[]> cassettes;
    final private Actions actions;
    final private Runnable close;

    final private JLabel folderLabel = new JLabel(" ");
    final private JLabel status = new JLabel(" ");
    final private JTextField filter = new JTextField();
    final private DefaultListModel<File> model = new DefaultListModel<File>();
    final private JList<File> list = new JList<File>(model)
    {
        // rows are as wide as the window: a long name is cut in its row instead of scrolling sideways
        @Override
        public boolean getScrollableTracksViewportWidth()
        {
            return true;
        }
    };
    final private JButton changeButton = new JButton(Texts.t("Another music folder..."));
    final private JButton againButton = new JButton(Texts.t("Search again"));
    final private JButton cassetteButton = new JButton(Texts.t("Cassette of the marked songs..."));
    final private JButton mixtapeButton = new JButton(Texts.t("Have a mixtape drawn..."));
    final private JButton closeButton = new JButton(Texts.t("Close"));

    private File root = null;
    private MusicFolder.Scan scan = null;
    private List<File> rest = new ArrayList<File>();
    private SwingWorker<?, ?> worker = null;
    private AtomicBoolean cancelled = new AtomicBoolean(false);

    /**
     * @param close closes the window this panel sits in
     */
    public MusicFolderPanel(Supplier<Cassette[]> cassettes, Actions actions, Runnable close)
    {
        super(new BorderLayout(0, 8));

        this.cassettes = cassettes;
        this.actions = actions;
        this.close = close;

        this.build();
        this.setPreferredSize(new Dimension(760, 560));
    }

    /**
     * Opens the window and searches the music folder. The window does not block the player, so that files
     * can be dragged from it onto the shelf. Tell it with {@link #refresh()} when the shelf has changed.
     */
    static public JDialog showDialog(Window owner, Supplier<Cassette[]> cassettes, Actions actions)
    {
        final JDialog dialog = new JDialog(owner, Texts.t("New cassette from my music"), JDialog.ModalityType.MODELESS);
        final MusicFolderPanel panel = new MusicFolderPanel(cassettes, actions, dialog::dispose);

        dialog.setContentPane(panel);
        dialog.setDefaultCloseOperation(JDialog.DISPOSE_ON_CLOSE);
        dialog.pack();
        dialog.setLocationRelativeTo(owner);
        dialog.getRootPane().registerKeyboardAction(e -> dialog.dispose(), KeyStroke.getKeyStroke("ESCAPE"), JComponent.WHEN_IN_FOCUSED_WINDOW);
        dialog.addWindowListener(new java.awt.event.WindowAdapter()
        {
            @Override
            public void windowClosed(java.awt.event.WindowEvent e)
            {
                // a search that still runs is told to stop
                panel.cancelled.set(true);
            }
        });

        panel.search();
        dialog.setVisible(true);

        // the first time there is no folder yet: ask for it right away instead of showing an empty window
        if (MusicFolder.getStored() == null)
            javax.swing.SwingUtilities.invokeLater(() -> panel.changeButton.doClick(0));

        return dialog;
    }

    private void build()
    {
        JPanel content = this;
        JPanel top = new JPanel(new BorderLayout(8, 6)), folderRow = new JPanel(new BorderLayout(8, 0)), folderKeys = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        JPanel bottom = new JPanel(new BorderLayout(8, 6)), keys = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));

        content.setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));

        folderKeys.add(this.againButton);
        folderKeys.add(this.changeButton);
        folderRow.add(this.folderLabel, BorderLayout.CENTER);
        folderRow.add(folderKeys, BorderLayout.EAST);
        JPanel searchRow = new JPanel(new BorderLayout(8, 0));

        searchRow.add(new JLabel(Texts.t("Search:")), BorderLayout.WEST);
        searchRow.add(this.filter, BorderLayout.CENTER);
        top.add(new JLabel("<html><b>" + Texts.t("This music is on no cassette yet.") + "</b><br>"
                + Texts.t("Mark songs (several with Ctrl or Shift), then press \"Cassette of the marked songs\" below.") + "</html>"), BorderLayout.NORTH);
        top.add(folderRow, BorderLayout.CENTER);
        top.add(searchRow, BorderLayout.SOUTH);

        this.filter.setToolTipText(Texts.t("Type to narrow the list: part of a file or folder name, several words narrow further"));
        final Row row = new Row();

        this.list.setCellRenderer((owner, file, index, selected, focus) ->
        {
            row.name = file.getName();
            row.place = getPlace(file);
            row.setFont(owner.getFont());
            row.setBackground(selected ? owner.getSelectionBackground() : owner.getBackground());
            row.setForeground(selected ? owner.getSelectionForeground() : owner.getForeground());
            row.placeColor = selected ? owner.getSelectionForeground() : Color.GRAY;

            return row;
        });

        // Files can be dragged out of the list, onto the shelf or into a file manager. Copies only.
        // (a machine without a screen has nothing to drag with, and Swing refuses the call there)
        if (!java.awt.GraphicsEnvironment.isHeadless())
            this.list.setDragEnabled(true);

        this.list.setTransferHandler(new TransferHandler()
        {
            @Override
            public int getSourceActions(JComponent c)
            {
                return COPY;
            }

            @Override
            protected Transferable createTransferable(JComponent c)
            {
                final List<File> files = new ArrayList<File>(list.getSelectedValuesList());

                return new Transferable()
                {
                    @Override public DataFlavor[] getTransferDataFlavors()             { return new DataFlavor[] { DataFlavor.javaFileListFlavor }; }
                    @Override public boolean isDataFlavorSupported(DataFlavor flavor)  { return DataFlavor.javaFileListFlavor.equals(flavor); }
                    @Override public Object getTransferData(DataFlavor flavor)         { return files; }
                };
            }
        });

        this.filter.getDocument().addDocumentListener(new DocumentListener()
        {
            @Override public void insertUpdate(DocumentEvent e)  { fill(); }
            @Override public void removeUpdate(DocumentEvent e)  { fill(); }
            @Override public void changedUpdate(DocumentEvent e) { fill(); }
        });

        this.list.addListSelectionListener(e -> updateKeys());

        this.changeButton.addActionListener(e ->
        {
            File folder = actions.chooseFolder();

            if (folder != null)
            {
                MusicFolder.set(folder);
                search();
            }
        });

        this.againButton.addActionListener(e -> search());
        this.closeButton.addActionListener(e -> close.run());

        this.cassetteButton.addActionListener(e ->
        {
            if (actions.makeCassette(new ArrayList<File>(list.getSelectedValuesList())))
                refresh();
        });

        this.mixtapeButton.addActionListener(e ->
        {
            if (actions.mixtape(new ArrayList<File>(rest)))
                refresh();
        });

        keys.add(this.mixtapeButton);
        keys.add(this.cassetteButton);
        keys.add(this.closeButton);
        bottom.add(this.status, BorderLayout.CENTER);
        bottom.add(keys, BorderLayout.SOUTH);

        content.add(top, BorderLayout.NORTH);
        content.add(new JScrollPane(this.list), BorderLayout.CENTER);
        content.add(bottom, BorderLayout.SOUTH);

        this.updateKeys();
    }

    /**
     * A row of the list: the name of the file, and at the right, in grey, its folder. It paints itself, so
     * that it needs no layout, and a long name is cut with an ellipsis instead of pushing the folder out.
     */
    static private class Row extends JComponent
    {
        String name = "", place = "";
        Color placeColor = Color.GRAY;

        @Override
        public Dimension getPreferredSize()
        {
            java.awt.FontMetrics bold = this.getFontMetrics(this.getFont().deriveFont(Font.BOLD)), plain = this.getFontMetrics(this.getFont().deriveFont(Font.PLAIN));

            return new Dimension(12 + bold.stringWidth(this.name) + 24 + plain.stringWidth(this.place) + 12, bold.getHeight() + 8);
        }

        @Override
        protected void paintComponent(java.awt.Graphics g)
        {
            java.awt.Graphics2D g2 = (java.awt.Graphics2D) g.create();
            int width = this.getWidth(), height = this.getHeight();
            Font boldFont = this.getFont().deriveFont(Font.BOLD), plainFont = this.getFont().deriveFont(Font.PLAIN);
            java.awt.FontMetrics bold = g2.getFontMetrics(boldFont), plain = g2.getFontMetrics(plainFont);
            int baseline = (height - bold.getHeight()) / 2 + bold.getAscent();

            g2.setRenderingHint(java.awt.RenderingHints.KEY_TEXT_ANTIALIASING, java.awt.RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g2.setColor(this.getBackground());
            g2.fillRect(0, 0, width, height);

            // the folder gets at most two fifths of the row, the name the rest
            String folder = DeckPanel.fit(plain, this.place, Math.max(0, (width - 24) * 0.4));
            int folderWidth = this.place.isEmpty() ? 0 : plain.stringWidth(folder);

            g2.setFont(plainFont);
            g2.setColor(this.placeColor);

            if (folderWidth > 0)
                g2.drawString(folder, width - 8 - folderWidth, baseline);

            g2.setFont(boldFont);
            g2.setColor(this.getForeground());
            g2.drawString(DeckPanel.fit(bold, this.name, Math.max(0, width - 8 - folderWidth - (folderWidth > 0 ? 16 : 0) - 8)), 8, baseline);
            g2.dispose();
        }

        // a renderer is painted, never laid out or repainted: these calls cost time for nothing
        @Override public void validate() { }
        @Override public void invalidate() { }
        @Override public void revalidate() { }
        @Override public void repaint(long tm, int x, int y, int width, int height) { }
        @Override public void repaint(java.awt.Rectangle r) { }
    }

    /** The folder of a file, seen from the music folder. */
    private String getPlace(File file)
    {
        File parent = file.getParentFile();

        if (parent == null || this.root == null)
            return "";

        String folder = parent.getPath(), top = this.root.getPath();

        if (folder.equals(top))
            return "";

        return folder.startsWith(top + File.separator) ? folder.substring(top.length() + 1) : folder;
    }

    /** Reads the music folder anew, beside the window. */
    public void search()
    {
        this.root = MusicFolder.get();
        this.scan = null;
        this.rest = new ArrayList<File>();
        this.cancelled.set(true);

        final File folder = this.root;
        final File stored = MusicFolder.getStored();

        this.fill();

        if (folder == null)
        {
            this.folderLabel.setText(stored == null ? Texts.t("No music folder chosen yet")
                    : Texts.t("The music folder is not there: %s", stored.getPath()));
            this.status.setText(Texts.t("Choose the folder where your music is. The player only reads in it."));
            this.updateKeys();

            return;
        }

        final AtomicBoolean stop = this.cancelled = new AtomicBoolean(false);
        final Cassette[] shelf = this.cassettes.get();

        this.folderLabel.setText(folder.getPath());
        this.folderLabel.setToolTipText(folder.getPath());
        this.status.setText(Texts.t("Searching the music folder ..."));
        this.setCursor(Cursor.getPredefinedCursor(Cursor.WAIT_CURSOR));

        this.worker = new SwingWorker<Object[], Void>()
        {
            @Override
            protected Object[] doInBackground() throws Exception
            {
                MusicFolder.Scan found = MusicFolder.scan(folder, stop::get);

                return new Object[] { found, MusicFolder.getNotOnTape(found.files, shelf) };
            }

            @Override
            @SuppressWarnings("unchecked")
            protected void done()
            {
                if (stop.get())
                    return;

                setCursor(Cursor.getDefaultCursor());
                worker = null;

                try
                {
                    Object[] result = this.get();

                    setResult(folder, (MusicFolder.Scan) result[0], (List<File>) result[1]);

                    if (mixtapeWanted)
                        mixtapeWhenReady();
                }
                catch (Exception e)
                {
                    Throwable cause = e.getCause() != null ? e.getCause() : e;

                    status.setText(Texts.t("The music folder could not be read: %s", cause.getMessage() != null ? cause.getMessage() : cause.toString()));
                    updateKeys();
                }
            }
        };

        this.updateKeys();
        this.worker.execute();
    }

    private boolean mixtapeWanted = false;

    /** Offers a mixtape, now or as soon as the music folder has been searched. */
    public void mixtapeWhenReady()
    {
        this.mixtapeWanted = this.scan == null;

        if (!this.mixtapeWanted && this.rest.isEmpty())
        {
            String why = this.scan.files.isEmpty() ? Texts.t("There is no music in this folder, so no mixtape can be drawn.")
                    : Texts.t("All music of this folder is on your cassettes already. There is nothing left to draw a mixtape from.");

            this.status.setText(why);

            if (!java.awt.GraphicsEnvironment.isHeadless())
                javax.swing.JOptionPane.showMessageDialog(this, why, Texts.t("Have a mixtape drawn..."), javax.swing.JOptionPane.INFORMATION_MESSAGE);
        }
        else if (!this.mixtapeWanted && this.mixtapeButton.isEnabled())
            javax.swing.SwingUtilities.invokeLater(() -> this.mixtapeButton.doClick(0));
    }

    /** After the shelf changed: what is on no cassette now, without reading the folder again. */
    public void refresh()
    {
        if (this.scan == null)
            return;

        this.setResult(this.root, this.scan, MusicFolder.getNotOnTape(this.scan.files, this.cassettes.get()));
    }

    /** Shows what a search found. Public for tests, which have no second thread to wait for. */
    public void setResult(File folder, MusicFolder.Scan found, List<File> notOnTape)
    {
        this.root = folder;
        this.scan = found;
        this.rest = notOnTape;
        this.folderLabel.setText(folder.getPath());

        this.fill();
    }

    static private boolean matches(File file, String[] words)
    {
        String path = file.getPath().toLowerCase(Locale.ROOT);

        for (String word : words)
        {
            if (!path.contains(word))
                return false;
        }

        return true;
    }

    /** Fills the list with what the filter lets through. */
    private void fill()
    {
        String text = this.filter.getText().trim().toLowerCase(Locale.ROOT);
        String[] words = text.isEmpty() ? new String[0] : text.split("\\s+");
        int matching = 0;

        this.model.clear();

        for (File file : this.rest)
        {
            if (!matches(file, words))
                continue;

            if (matching < ROWS)
                this.model.addElement(file);

            matching ++;
        }

        if (this.scan != null)
        {
            String found = this.scan.files.size() == 1 ? Texts.t("1 music file in the folder") : Texts.t("%d music files in the folder", this.scan.files.size());
            String open = this.rest.size() == 1 ? Texts.t("1 of them on no cassette yet") : Texts.t("%d of them on no cassette yet", this.rest.size());
            String line = found + ", " + open;

            if (words.length > 0)
                line += ". " + (matching == 1 ? Texts.t("1 fits the filter") : Texts.t("%d fit the filter", matching));

            if (matching > ROWS)
                line += ". " + Texts.t("The first %d are shown", ROWS);

            if (this.scan.truncated)
                line += ". " + Texts.t("The search stopped at %d files, is this really a music folder?", MusicFolder.LIMIT);

            if (this.scan.unreadable > 0)
                line += ". " + (this.scan.unreadable == 1 ? Texts.t("1 folder or file could not be read") : Texts.t("%d folders or files could not be read", this.scan.unreadable));

            this.status.setText(line);
        }

        this.updateKeys();
    }

    private void updateKeys()
    {
        boolean ready = this.scan != null;

        this.againButton.setEnabled(this.root != null && (ready || this.worker == null));
        this.filter.setEnabled(ready);
        this.cassetteButton.setEnabled(ready && !this.list.isSelectionEmpty());
        this.cassetteButton.setToolTipText(Texts.t("Select files in the list first (Ctrl or Shift for several). They can also be dragged onto the shelf."));
        this.mixtapeButton.setEnabled(ready && !this.rest.isEmpty());
        this.mixtapeButton.setToolTipText(Texts.t("A cassette of 90 minutes, drawn from the music that is on no cassette yet. You see it before it is made."));
    }

    // ---- for tests

    public int getShownCount()            { return this.model.size(); }
    public File getShown(int index)       { return this.model.get(index); }
    public String getStatusText()         { return this.status.getText(); }
    public String getFolderText()         { return this.folderLabel.getText(); }
    public void setFilter(String text)    { this.filter.setText(text); }
    public void select(int... rows)       { this.list.setSelectedIndices(rows); }
    public boolean canMakeCassette()      { return this.cassetteButton.isEnabled(); }
    public boolean canMixtape()           { return this.mixtapeButton.isEnabled(); }
    public void pressMakeCassette()       { this.cassetteButton.doClick(0); }
    public void pressMixtape()            { this.mixtapeButton.doClick(0); }
}
