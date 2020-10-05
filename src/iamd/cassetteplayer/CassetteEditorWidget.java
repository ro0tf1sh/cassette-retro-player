package iamd.cassetteplayer;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Font;
import java.awt.GridLayout;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.awt.event.MouseEvent;
import java.awt.event.MouseListener;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;

import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JMenuItem;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.border.Border;
import javax.swing.border.EmptyBorder;
import javax.swing.border.LineBorder;
import javax.swing.border.TitledBorder;
import javax.swing.table.DefaultTableModel;

import iamd.cassetteplayer.Cassette.Side;
import iamd.ui.BorderListPanelGenerator;
import iamd.ui.ErrorMessage;
import iamd.ui.TextLineEditor;

@SuppressWarnings("serial")
public class CassetteEditorWidget extends JPanel
{
    public interface Listener
    {
        public void onLeave();
    }
    
    final private ArrayList<Listener> listeners = new ArrayList<Listener>();

    public void addListener(Listener listener)
    {
        this.listeners.add(listener);
    }

    class CassetteTrackObject
    {
        final private MP3FilePlayer file;
        
        public CassetteTrackObject(MP3FilePlayer file)
        {
            this.file = file;
        }
        
        public String toString()
        {
            return this.file.title;
        }
    }
    
    final private DefaultTableModel tableModelA = new DefaultTableModel()
    {
        @Override
        public boolean isCellEditable(int row, int column)
        {
           return false;
        }
    };

    final private DefaultTableModel tableModelB = new DefaultTableModel()
    {
        @Override
        public boolean isCellEditable(int row, int column)
        {
           return false;
        }
    };

    public String headerLineA = "", bodyTextA = "";
    public String headerLineB = "", bodyTextB = "";
    
    private TextLineEditor headerLineEditorA = new TextLineEditor();
    private TextLineEditor headerLineEditorB = new TextLineEditor();
    private TextLineEditor bodyTextEditorA = new TextLineEditor();
    private TextLineEditor bodyTextEditorB = new TextLineEditor();
    
    private Cassette currentCassette;

    static protected JComponent componentWithBorder(JComponent component, Border border)
    {
        JPanel panel = new JPanel(new BorderLayout());
        panel.setBorder(border);
        panel.add(component);
        return panel;
    }

    public CassetteEditorWidget(CassetteLibraryDataModel libraryDataModel)
    {
        this.setLayout(new BorderLayout());
        
        this.tableModelA.setColumnIdentifiers(new Object[] { "Title", "Artist", "Album", "Duration"});
        this.tableModelB.setColumnIdentifiers(new Object[] { "Title", "Artist", "Album", "Duration"});

        JTable tableA = new JTable();
        tableA.setAutoCreateColumnsFromModel(true);
        tableA.setModel(this.tableModelA);
        
        JTable tableB = new JTable();
        tableB.setAutoCreateColumnsFromModel(true);
        tableB.setModel(this.tableModelB);

        BorderListPanelGenerator generatorA = new BorderListPanelGenerator(BorderLayout.NORTH);

        {
            JPanel messagePanel = new JPanel(new BorderLayout());
            messagePanel.add(componentWithBorder(new JLabel("Header line:"), new EmptyBorder(2, 5, 2, 5)), BorderLayout.WEST);
            headerLineEditorA.bindValue(this, "headerLineA");
            messagePanel.add(headerLineEditorA);
            generatorA.add(componentWithBorder(messagePanel, new EmptyBorder(2, 2, 2, 2)));
        }
        
        {
            JPanel messagePanel = new JPanel(new BorderLayout());
            messagePanel.add(componentWithBorder(new JLabel("Body text:"), new EmptyBorder(2, 5, 2, 5)), BorderLayout.WEST);
            bodyTextEditorA.bindValue(this, "bodyTextA");
            messagePanel.add(bodyTextEditorA);
            generatorA.add(componentWithBorder(messagePanel, new EmptyBorder(2, 2, 2, 2)));
        }

        BorderListPanelGenerator tableAGenerator = new BorderListPanelGenerator(BorderLayout.NORTH);
        tableAGenerator.add(tableA.getTableHeader());
        tableAGenerator.add(tableA);
        generatorA.add(componentWithBorder(componentWithBorder(tableAGenerator.extractPanel(), new LineBorder(Color.LIGHT_GRAY)), new EmptyBorder(2, 2, 2, 2)));
        
        BorderListPanelGenerator generatorB = new BorderListPanelGenerator(BorderLayout.NORTH);

        {
            JPanel messagePanel = new JPanel(new BorderLayout());
            messagePanel.add(componentWithBorder(new JLabel("Header line:"), new EmptyBorder(2, 5, 2, 5)), BorderLayout.WEST);
            headerLineEditorB.bindValue(this, "headerLineB");
            messagePanel.add(headerLineEditorB);
            generatorB.add(componentWithBorder(messagePanel, new EmptyBorder(2, 2, 2, 2)));
        }
        
        {
            JPanel messagePanel = new JPanel(new BorderLayout());
            messagePanel.add(componentWithBorder(new JLabel("Body text:"), new EmptyBorder(2, 5, 2, 5)), BorderLayout.WEST);
            bodyTextEditorB.bindValue(this, "bodyTextB");
            messagePanel.add(bodyTextEditorB);
            generatorB.add(componentWithBorder(messagePanel, new EmptyBorder(2, 2, 2, 2)));
        }

        BorderListPanelGenerator tableBGenerator = new BorderListPanelGenerator(BorderLayout.NORTH);
        tableBGenerator.add(tableB.getTableHeader());
        tableBGenerator.add(tableB);
        generatorB.add(componentWithBorder(componentWithBorder(tableBGenerator.extractPanel(), new LineBorder(Color.LIGHT_GRAY)), new EmptyBorder(2, 2, 2, 2)));
        
        JButton returnToLibraryButton = new JButton("Return to library");
        returnToLibraryButton.addActionListener(new ActionListener()
        {
            @Override
            public void actionPerformed(ActionEvent e)
            {
                if (currentCassette != null)
                {
                    currentCassette.getSide(Side.A).setPrintedText(headerLineA, bodyTextA);
                    currentCassette.getSide(Side.B).setPrintedText(headerLineB, bodyTextB);
                }
                
                currentCassette = null;
                
                for (Listener listener : CassetteEditorWidget.this.listeners)
                    listener.onLeave();
            }
        });
        
        JPanel bottomPanel = new JPanel(new GridLayout(1, 2));
        bottomPanel.add(returnToLibraryButton);
        
        TitledBorder sideABorder = new TitledBorder("Side A");
        sideABorder.setTitleFont(sideABorder.getTitleFont().deriveFont(14.f).deriveFont(Font.BOLD));
        
        TitledBorder sideBBorder = new TitledBorder("Side B");
        sideBBorder.setTitleFont(sideABorder.getTitleFont());
        
        BorderListPanelGenerator generator = new BorderListPanelGenerator(BorderLayout.NORTH);
        generator.add(componentWithBorder(componentWithBorder(generatorA.extractPanel(), sideABorder), new EmptyBorder(15, 15, 15, 15)));
        generator.add(componentWithBorder(componentWithBorder(generatorB.extractPanel(), sideBBorder), new EmptyBorder(15, 15, 15, 15)));
        
        this.add(new JScrollPane(generator.extractPanel()));
        this.add(bottomPanel, BorderLayout.SOUTH);
        
        MouseListener tableMouseListener = new MouseListener()
        {
            @Override
            public void mouseReleased(MouseEvent e)
            {
                JTable table = ((JTable) e.getSource());
                
                int row = table.rowAtPoint(e.getPoint());
                
                if (row != -1)
                {
                    table.setRowSelectionInterval(row, row);
                    
                    CassetteTrackObject track = (CassetteTrackObject) table.getModel().getValueAt(row, 0);
                    
                    if (e.isPopupTrigger())
                    {
                        JPopupMenu menu = new JPopupMenu();
                        
                        JMenuItem openFileLocationMenuItem = new JMenuItem("Open file location...");
                        
                        openFileLocationMenuItem.addActionListener(new ActionListener()
                        {
                            @Override
                            public void actionPerformed(ActionEvent e)
                            {
                                try
                                {
                                    System.out.println("EXPLORE \"" + track.file.file + "\""); //$NON-NLS-1$ //$NON-NLS-2$
                                    
                                    Runtime.getRuntime().exec("explorer.exe /select,\"" + track.file.file + "\""); //$NON-NLS-1$ //$NON-NLS-2$
                                }
                                catch(IOException e1)
                                {
                                    ErrorMessage.showErrorMessage(e1);
                                }
                            }
                        });
                        
                        menu.add(openFileLocationMenuItem);
                        menu.show(e.getComponent(), e.getX(), e.getY());
                    }
                }
            }
            
            @Override
            public void mousePressed(MouseEvent e)
            {
            }
            
            @Override
            public void mouseExited(MouseEvent e)
            {
            }
            
            @Override
            public void mouseEntered(MouseEvent e)
            {
            }
            
            @Override
            public void mouseClicked(MouseEvent e)
            {
            }
        };
        
        tableA.addMouseListener(tableMouseListener);
        tableB.addMouseListener(tableMouseListener);
    }

    public void setCassete(Cassette cassette)
    {
        this.currentCassette = cassette;
        
        this.headerLineA = cassette.getSide(Side.A).getHeaderLine();
        this.headerLineB = cassette.getSide(Side.B).getHeaderLine();
        this.bodyTextA = cassette.getSide(Side.A).getBodyText();
        this.bodyTextB = cassette.getSide(Side.B).getBodyText();
        
        this.headerLineEditorA.initializeValue(this.headerLineA);
        this.headerLineEditorB.initializeValue(this.headerLineB);
        this.bodyTextEditorA.initializeValue(this.bodyTextA);
        this.bodyTextEditorB.initializeValue(this.bodyTextB);
        
        while (this.tableModelA.getRowCount() > 0)
            this.tableModelA.removeRow(0);
    
        while (this.tableModelB.getRowCount() > 0)
            this.tableModelB.removeRow(0);
    
        for (MP3FilePlayer file : Arrays.asList(cassette.getSide(Side.A).getAllAudioPlayers()))
        {
            if (file.file == null)
                break;
            
            this.tableModelA.addRow(
                    new Object[] { new CassetteTrackObject(file), file.artist, file.album, file.getTrackLengthAsString() });
        }

        for (MP3FilePlayer file : Arrays.asList(cassette.getSide(Side.B).getAllAudioPlayers()))
        {
            if (file.file == null)
                break;
            
            this.tableModelB.addRow(
                    new Object[] { new CassetteTrackObject(file), file.artist, file.album, file.getTrackLengthAsString() });
        }
    }
}
