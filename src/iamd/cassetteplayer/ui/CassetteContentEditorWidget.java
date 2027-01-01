package iamd.cassetteplayer.ui;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.GridLayout;
import java.awt.Insets;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import javax.swing.AbstractAction;
import javax.swing.AbstractButton;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.KeyStroke;
import javax.swing.border.TitledBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.filechooser.FileFilter;
import javax.swing.table.DefaultTableModel;

import iamd.cassetteplayer.Cassette;
import iamd.cassetteplayer.Cassette.Side;
import iamd.cassetteplayer.CassetteSide;
import iamd.cassetteplayer.Texts;
import iamd.cassetteplayer.audio.AudioFormats;
import iamd.cassetteplayer.audio.MP3FilePlayer;
import iamd.cassetteplayer.audio.MP3FilePlayerWrapper;
import iamd.cassetteplayer.audio.MP3FilePlayerWrapper.MP3CachedData;
import iamd.cassetteplayer.model.CassetteLibraryDataModel;
import iamd.cassetteplayer.model.MusicFolder;
import iamd.ui.ErrorMessage;

/**
 * The songs of a cassette and what is written on it.
 *
 * Fork: written anew. Songs could only be moved and removed in a menu of the right mouse key, which never opened on
 * Linux, where that key reports itself when it is pressed and not when it is let go. Now there are keys in sight.
 */
@SuppressWarnings("serial")
public class CassetteContentEditorWidget extends JPanel
{
    public interface Listener
    {
        public void onLeave();

        /** The songs of this cassette are about to change. */
        public void beforeChange(Cassette cassette);

        /** Reads files. What cannot be read goes to <code>skipped</code>. */
        public List<MP3CachedData> read(List<File> files, List<File> skipped) throws Exception;
    }

    static final private String ADD = "Add songs...", UP = "Move up", DOWN = "Move down", OTHER_SIDE = "To the other side", REMOVE = "Remove", DONE = "Done";

    private Listener listener = null;
    private Cassette currentCassette = null;
    private File lastFolder = null;
    final private Map<Side, SidePanel> sides = new EnumMap<Side, SidePanel>(Side.class);
    final private JButton doneButton = new JButton(Texts.t(DONE));

    public void setListener(Listener listener)
    {
        this.listener = listener;
    }

    public CassetteContentEditorWidget(CassetteLibraryDataModel libraryDataModel)
    {
        super(new BorderLayout());

        JPanel both = new JPanel(new GridLayout(2, 1, 0, 6));

        for (Side side : Side.values())
        {
            SidePanel panel = new SidePanel(side);

            this.sides.put(side, panel);
            both.add(panel);
        }

        both.setBorder(BorderFactory.createEmptyBorder(8, 10, 8, 10));
        this.doneButton.addActionListener(e ->
        {
            this.currentCassette = null;

            if (this.listener != null)
                this.listener.onLeave();
        });

        this.add(both, BorderLayout.CENTER);
        this.add(this.doneButton, BorderLayout.SOUTH);
    }

    public void setCassette(Cassette cassette)
    {
        this.currentCassette = cassette;

        for (SidePanel panel : this.sides.values())
            panel.show(cassette.getCassetteSide(panel.side));
    }

    // ---- also for tests

    /** A key by its English name; without a side the one that closes the editor. */
    public AbstractButton getKey(Side side, String name)
    {
        return side == null ? this.doneButton : this.sides.get(side).keys.get(name);
    }

    public JTable getTable(Side side)
    {
        return this.sides.get(side).table;
    }

    public void select(Side side, int... rows)
    {
        this.sides.get(side).select(rows);
    }

    public void setPrinted(Side side, String name, String text)
    {
        this.sides.get(side).name.setText(name);
        this.sides.get(side).text.setText(text);
    }

    /** Puts files and playlists at the end of a side. A song that is on the cassette already is left out. */
    public void add(Side side, File[] dropped)
    {
        if (this.currentCassette == null)
            return;

        final Cassette cassette = this.currentCassette;

        try
        {
            java.util.Set<String> known = new java.util.HashSet<String>();

            for (Side each : Side.values())
            {
                for (MP3FilePlayerWrapper track : cassette.getCassetteSide(each).getAudioPlayersWithNoNoise())
                    known.add(MusicFolder.key(track.file));
            }

            List<File> wanted = new ArrayList<File>(), twice = new ArrayList<File>(), skipped = new ArrayList<File>();

            for (File file : AudioFormats.expand(dropped))
                (known.add(MusicFolder.key(file)) ? wanted : twice).add(file);

            List<MP3CachedData> read = wanted.isEmpty() ? new ArrayList<MP3CachedData>() : this.listener.read(wanted, skipped);

            if (!read.isEmpty())
            {
                Map<Side, List<MP3FilePlayerWrapper>> tracks = this.getTracks();
                int first = tracks.get(side).size();
                int[] rows = new int[read.size()];

                for (int i = 0; i < rows.length; i ++)
                {
                    tracks.get(side).add(cassette.createTrack(read.get(i)));
                    rows[i] = first + i;
                }

                this.arrange(tracks, side, rows);
            }

            String message = (twice.isEmpty() ? "" : Texts.t("Already on this cassette and left out: %s", name(twice)) + "\n")
                    + (skipped.isEmpty() ? "" : Texts.t("Could not be read and was left out: %s", name(skipped)));

            if (!message.isEmpty() && !java.awt.GraphicsEnvironment.isHeadless())
                JOptionPane.showMessageDialog(this, message.trim(), Texts.t("Add songs to side %s", side), JOptionPane.INFORMATION_MESSAGE);
        }
        catch (java.util.concurrent.CancellationException e)
        {
            // called off: the cassette stays as it was
        }
        catch (Exception e)
        {
            ErrorMessage.showErrorMessage(e);
        }
    }

    static private String name(List<File> files)
    {
        return files.size() == 1 ? files.get(0).getName() : Texts.t("%s and %d more", files.get(0).getName(), files.size() - 1);
    }

    private Map<Side, List<MP3FilePlayerWrapper>> getTracks()
    {
        Map<Side, List<MP3FilePlayerWrapper>> tracks = new EnumMap<Side, List<MP3FilePlayerWrapper>>(Side.class);

        for (Side side : Side.values())
            tracks.put(side, new ArrayList<MP3FilePlayerWrapper>(this.currentCassette.getCassetteSide(side).getAudioPlayersWithNoNoise()));

        return tracks;
    }

    private void arrange(Map<Side, List<MP3FilePlayerWrapper>> tracks, Side side, int[] selection) throws Exception
    {
        if (this.listener != null)
            this.listener.beforeChange(this.currentCassette);

        this.currentCassette.arrange(tracks.get(Side.A), tracks.get(Side.B));
        this.setCassette(this.currentCassette);
        this.select(side, selection);
    }

    private void press(Side side, String key)
    {
        if (this.currentCassette == null)
            return;

        if (key.equals(ADD))
        {
            this.choose(side);
            return;
        }

        int[] rows = this.sides.get(side).table.getSelectedRows();

        if (rows.length == 0)
            return;

        Map<Side, List<MP3FilePlayerWrapper>> all = this.getTracks();
        List<MP3FilePlayerWrapper> tracks = all.get(side);
        Side selected = side;
        int[] selection = new int[0];

        if (key.equals(UP) || key.equals(DOWN))
        {
            int step = key.equals(UP) ? -1 : 1;

            if (rows[0] + step < 0 || rows[rows.length - 1] + step >= tracks.size())
                return;

            selection = new int[rows.length];

            for (int i = 0; i < rows.length; i ++)
            {
                int row = rows[step < 0 ? i : rows.length - 1 - i];

                tracks.add(row + step, tracks.remove(row));
                selection[i] = row + step;
            }
        }
        else
        {
            List<MP3FilePlayerWrapper> taken = new ArrayList<MP3FilePlayerWrapper>();

            for (int i = rows.length - 1; i >= 0; i --)
                taken.add(0, tracks.remove(rows[i]));

            if (key.equals(OTHER_SIDE))
            {
                selected = side.reverse();
                selection = new int[taken.size()];

                for (int i = 0; i < selection.length; i ++)
                    selection[i] = all.get(selected).size() + i;

                all.get(selected).addAll(taken);
            }
            else if (!tracks.isEmpty())
            {
                // the next one is marked, to go on removing
                selection = new int[] { Math.min(rows[0], tracks.size() - 1) };
            }
        }

        try
        {
            this.arrange(all, selected, selection);
        }
        catch (Exception e)
        {
            ErrorMessage.showErrorMessage(e);
        }
    }

    private void choose(Side side)
    {
        JFileChooser chooser = new JFileChooser(this.lastFolder != null ? this.lastFolder : MusicFolder.get());

        chooser.setMultiSelectionEnabled(true);
        chooser.setDialogTitle(Texts.t("Add songs to side %s", side));
        chooser.setFileFilter(new FileFilter()
        {
            @Override
            public boolean accept(File file)
            {
                return file.isDirectory() || AudioFormats.isAudio(file) || AudioFormats.isPlaylist(file);
            }

            @Override
            public String getDescription()
            {
                return Texts.t("Music files and playlists");
            }
        });

        if (chooser.showOpenDialog(this) != JFileChooser.APPROVE_OPTION)
            return;

        this.lastFolder = chooser.getCurrentDirectory();
        this.add(side, chooser.getSelectedFiles());
    }

    /** One side: what is written on it, its songs, and the keys for them. */
    private class SidePanel extends JPanel
    {
        final private Side side;
        final private TitledBorder border;
        final private JTextField name = new JTextField(), text = new JTextField();
        final private Map<String, JButton> keys = new java.util.LinkedHashMap<String, JButton>();
        final private DefaultTableModel model = new DefaultTableModel(new Object[] { Texts.t("Title"), Texts.t("Artist"), Texts.t("Length") }, 0)
        {
            @Override
            public boolean isCellEditable(int row, int column)
            {
                return false;
            }
        };
        final private JTable table = new JTable(this.model);
        private boolean filling = false;

        private SidePanel(final Side side)
        {
            super(new BorderLayout(0, 4));

            this.side = side;
            this.border = new TitledBorder("");
            this.border.setTitleFont(this.getFont().deriveFont(Font.BOLD, 14f));
            this.setBorder(this.border);

            JPanel written = new JPanel(new GridBagLayout());

            this.addField(written, 0, "Name of the cassette:", this.name);
            this.addField(written, 1, "Text on the label:", this.text);

            this.table.setFillsViewportHeight(true);
            this.table.setRowHeight(22);
            this.table.setShowVerticalLines(false);
            this.table.setGridColor(new Color(225, 225, 225));
            this.table.getTableHeader().setReorderingAllowed(false);
            this.table.getColumnModel().getColumn(0).setPreferredWidth(380);
            this.table.getColumnModel().getColumn(1).setPreferredWidth(240);
            this.table.getColumnModel().getColumn(2).setPreferredWidth(60);
            this.table.getSelectionModel().addListSelectionListener(e -> this.updateKeys());
            this.table.addMouseListener(new MouseAdapter()
            {
                // Windows reports the menu when the key is let go, Linux and the Mac when it is pressed
                @Override
                public void mousePressed(MouseEvent e)
                {
                    showMenu(e);
                }

                @Override
                public void mouseReleased(MouseEvent e)
                {
                    showMenu(e);
                }
            });
            this.table.getInputMap(JComponent.WHEN_FOCUSED).put(KeyStroke.getKeyStroke(KeyEvent.VK_DELETE, 0), REMOVE);
            this.table.getActionMap().put(REMOVE, new AbstractAction()
            {
                @Override
                public void actionPerformed(ActionEvent e)
                {
                    press(side, REMOVE);
                }
            });

            JPanel row = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));

            for (String key : new String[] { ADD, UP, DOWN, OTHER_SIDE, REMOVE })
            {
                JButton button = new JButton(Texts.t(key));

                button.setName(key);
                button.setMargin(new Insets(3, 8, 3, 8));
                button.addActionListener(e -> press(side, key));
                this.keys.put(key, button);
                row.add(button);
            }

            JScrollPane scroll = new JScrollPane(this.table);

            this.add(written, BorderLayout.NORTH);
            this.add(scroll, BorderLayout.CENTER);
            this.add(row, BorderLayout.SOUTH);

            // drag and drop needs a screen, a test bench has none
            if (!java.awt.GraphicsEnvironment.isHeadless())
                FileDropZone.install(scroll, files -> CassetteContentEditorWidget.this.add(side, files));
        }

        private void addField(JPanel panel, int row, String label, JTextField field)
        {
            GridBagConstraints left = new GridBagConstraints(), right = new GridBagConstraints();

            left.gridy = right.gridy = row;
            left.anchor = GridBagConstraints.WEST;
            left.insets = new Insets(1, 2, 1, 8);
            right.weightx = 1;
            right.fill = GridBagConstraints.HORIZONTAL;
            right.insets = new Insets(1, 0, 1, 2);
            panel.add(new JLabel(Texts.t(label)), left);
            panel.add(field, right);

            field.getDocument().addDocumentListener(new DocumentListener()
            {
                @Override public void insertUpdate(DocumentEvent e)  { write(); }
                @Override public void removeUpdate(DocumentEvent e)  { write(); }
                @Override public void changedUpdate(DocumentEvent e) { write(); }
            });
        }

        private void write()
        {
            if (this.filling || currentCassette == null)
                return;

            currentCassette.getCassetteSide(this.side).setPrintedText(this.name.getText(), this.text.getText());
            currentCassette.invalidateCache();
        }

        private void show(CassetteSide content)
        {
            double seconds = 0;

            this.filling = true;
            this.name.setText(content.getHeaderLine());
            this.text.setText(content.getBodyText());
            this.name.setCaretPosition(0);
            this.text.setCaretPosition(0);
            this.filling = false;
            this.model.setRowCount(0);

            for (MP3FilePlayerWrapper track : content.getAudioPlayersWithNoNoise())
            {
                String title = track.getTitle();

                seconds += track.getTrackLength();
                this.model.addRow(new Object[] { title == null || title.trim().isEmpty() ? track.file.getName() : title, track.getArtist(), track.getTrackLengthAsString() });
            }

            this.border.setTitle(Texts.t("Side " + this.side.name()) + "  \u00b7  " + MP3FilePlayer.getTrackLengthAsString(seconds));
            this.updateKeys();
            this.repaint();
        }

        private void select(int[] rows)
        {
            this.table.clearSelection();

            for (int row : rows)
                this.table.addRowSelectionInterval(row, row);

            if (rows.length > 0)
                this.table.scrollRectToVisible(this.table.getCellRect(rows[rows.length - 1], 0, true));
        }

        private void updateKeys()
        {
            int first = this.table.getSelectionModel().getMinSelectionIndex(), last = this.table.getSelectionModel().getMaxSelectionIndex();

            this.keys.get(UP).setEnabled(first > 0);
            this.keys.get(DOWN).setEnabled(last >= 0 && last < this.model.getRowCount() - 1);
            this.keys.get(OTHER_SIDE).setEnabled(first >= 0);
            this.keys.get(REMOVE).setEnabled(first >= 0);
        }

        private void showMenu(MouseEvent e)
        {
            int row = this.table.rowAtPoint(e.getPoint());

            if (!e.isPopupTrigger())
                return;

            if (row >= 0 && !this.table.isRowSelected(row))
                this.table.setRowSelectionInterval(row, row);

            JPopupMenu menu = new JPopupMenu();

            for (Map.Entry<String, JButton> key : this.keys.entrySet())
            {
                JMenuItem item = new JMenuItem(key.getValue().getText());

                item.setEnabled(key.getValue().isEnabled());
                item.addActionListener(event -> press(this.side, key.getKey()));
                menu.add(item);
            }

            if (row >= 0 && currentCassette != null)
            {
                File file = currentCassette.getCassetteSide(this.side).getAudioPlayersWithNoNoise().get(row).file;
                JMenuItem item = new JMenuItem(Texts.t("Open file location..."));

                item.addActionListener(event -> openFolder(file));
                menu.addSeparator();
                menu.add(item);
            }

            menu.show(e.getComponent(), e.getX(), e.getY());
        }
    }

    static private void openFolder(File file)
    {
        try
        {
            if (System.getProperty("os.name", "").startsWith("Windows"))
                Runtime.getRuntime().exec(new String[] { "explorer.exe", "/select," + file });
            else if (file.getParentFile() != null)
                java.awt.Desktop.getDesktop().open(file.getParentFile());
        }
        catch (IOException | RuntimeException e)
        {
            ErrorMessage.showErrorMessage(e);
        }
    }
}
