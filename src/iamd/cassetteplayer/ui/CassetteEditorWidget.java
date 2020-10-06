package iamd.cassetteplayer.ui;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.GridLayout;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.MouseEvent;
import java.awt.event.MouseListener;
import java.awt.geom.AffineTransform;
import java.awt.geom.Rectangle2D;
import java.io.IOException;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;

import javax.swing.JButton;
import javax.swing.JColorChooser;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JMenuItem;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.border.Border;
import javax.swing.border.EmptyBorder;
import javax.swing.border.EtchedBorder;
import javax.swing.border.LineBorder;
import javax.swing.border.TitledBorder;
import javax.swing.table.DefaultTableModel;

import iamd.cassetteplayer.Cassette;
import iamd.cassetteplayer.CassetteDesign;
import iamd.cassetteplayer.model.CassetteLibraryDataModel;
import iamd.cassetteplayer.model.CassetteDesignDataModel;
import iamd.cassetteplayer.CassettePainter;
import iamd.cassetteplayer.Cassette.Side;
import iamd.cassetteplayer.audio.MP3FilePlayer;
import iamd.ui.AttributeEditorListener;
import iamd.ui.BorderListPanelGenerator;
import iamd.ui.ComboBoxEditor;
import iamd.ui.ErrorMessage;
import iamd.ui.GraphicsPanel;
import iamd.ui.GraphicsPanel.PanelMovement;
import iamd.ui.GraphicsPanel.Reverse;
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

    public CassetteDesign design = CassetteDesign.BASIC;
    public Color caseColor = Color.white;
    public Color spoolColor = Color.white;
    public Color labelColor = Color.white;
    public Color textColor  = Color.white;
    public String headerFontFamily = "Arial";
    public String bodyTextFontFamily = "Arial";
    
    public String headerLineA = "", bodyTextA = "";
    public String headerLineB = "", bodyTextB = "";
    
    private TextLineEditor headerLineEditorA = new TextLineEditor();
    private TextLineEditor headerLineEditorB = new TextLineEditor();
    private TextLineEditor bodyTextEditorA = new TextLineEditor();
    private TextLineEditor bodyTextEditorB = new TextLineEditor();
    
    private Cassette currentCassette;

    JPanel cassettePreviewPanel = new GraphicsPanel(PanelMovement.NO, Reverse.NO)
    {
        {
            this.addComponentListener(new ComponentAdapter()
            {
                @Override
                public void componentShown(ComponentEvent e)
                {
                    this.componentResized(e);
                }
                
                @Override
                public void componentResized(ComponentEvent e)
                {
                    initializeBoundingBox(
                            new Rectangle2D.Double(0, 0, 
                                    CassettePainter.CASSETTE_IMAGE_SIZE.width, 
                                    CassettePainter.CASSETTE_IMAGE_SIZE.height));

                    if (currentCassette != null)
                        currentCassette.invalidateCache();
                }
            });
        }

        @Override
        protected void paint(Graphics2D g2, AffineTransform tx2, Dimension size)
        {
            if (currentCassette != null)
                currentCassette.paint(g2, getSize(), tx2, currentCassette.getCurrentSide(), 0);
        }
    };

    public CassetteEditorWidget(CassetteLibraryDataModel libraryDataModel)
    {
        this.setLayout(new BorderLayout());
        
        BorderListPanelGenerator generatorPainter = new BorderListPanelGenerator(BorderLayout.NORTH);
        
        generatorPainter.add(createComboBoxEditor("Design:", this, "design", CassetteDesign.values()));
        
        generatorPainter.add(createColorEditor("Case color:",  this, "caseColor"));
        generatorPainter.add(createColorEditor("Label color:", this, "labelColor"));
        generatorPainter.add(createColorEditor("Text color:",  this, "textColor"));
        generatorPainter.add(createColorEditor("Spool color:", this, "spoolColor"));
        
        String[] fontFamilyNames = GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames();
        generatorPainter.add(createComboBoxEditor("Header font:", this, "headerFontFamily", fontFamilyNames));
        generatorPainter.add(createComboBoxEditor("Text font:", this, "bodyTextFontFamily", fontFamilyNames));
        
        JPanel painterPanel = new JPanel(new GridLayout(1, 2));
        painterPanel.add(generatorPainter.extractPanel());
        painterPanel.add(this.cassettePreviewPanel);
        
        
        this.tableModelA.setColumnIdentifiers(new Object[] { "Title", "Artist", "Album", "Duration"});
        this.tableModelB.setColumnIdentifiers(new Object[] { "Title", "Artist", "Album", "Duration"});

        JTable tableA = new JTable();
        tableA.setAutoCreateColumnsFromModel(true);
        tableA.setModel(this.tableModelA);
        
        JTable tableB = new JTable();
        tableB.setAutoCreateColumnsFromModel(true);
        tableB.setModel(this.tableModelB);

        BorderListPanelGenerator generatorA = new BorderListPanelGenerator(BorderLayout.NORTH);
        generatorA.add(createTextLineEditor(headerLineEditorA, "Header line:", this, "headerLineA"));
        generatorA.add(createTextLineEditor(bodyTextEditorA,   "Body text:",   this, "bodyTextA"));

        BorderListPanelGenerator tableAGenerator = new BorderListPanelGenerator(BorderLayout.NORTH);
        tableAGenerator.add(tableA.getTableHeader());
        tableAGenerator.add(tableA);
        generatorA.add(componentWithBorder(componentWithBorder(tableAGenerator.extractPanel(), new LineBorder(Color.LIGHT_GRAY)), new EmptyBorder(2, 2, 2, 2)));
        
        BorderListPanelGenerator generatorB = new BorderListPanelGenerator(BorderLayout.NORTH);
        generatorB.add(createTextLineEditor(headerLineEditorB, "Header line:", this, "headerLineB"));
        generatorB.add(createTextLineEditor(bodyTextEditorB,   "Body text:",   this, "bodyTextB"));

        BorderListPanelGenerator tableBGenerator = new BorderListPanelGenerator(BorderLayout.NORTH);
        tableBGenerator.add(tableB.getTableHeader());
        tableBGenerator.add(tableB);
        generatorB.add(componentWithBorder(componentWithBorder(tableBGenerator.extractPanel(), new LineBorder(Color.LIGHT_GRAY)), new EmptyBorder(2, 2, 2, 2)));
        
        TitledBorder painterBorder = new TitledBorder("Cassette");
        painterBorder.setTitleFont(painterBorder.getTitleFont().deriveFont(14.f).deriveFont(Font.BOLD));
        
        TitledBorder sideABorder = new TitledBorder("Side A");
        sideABorder.setTitleFont(painterBorder.getTitleFont());
        
        TitledBorder sideBBorder = new TitledBorder("Side B");
        sideBBorder.setTitleFont(sideABorder.getTitleFont());
        
        BorderListPanelGenerator generator = new BorderListPanelGenerator(BorderLayout.NORTH);
        generator.add(componentWithBorder(componentWithBorder(painterPanel, painterBorder), new EmptyBorder(15, 15, 15, 15)));
        generator.add(componentWithBorder(componentWithBorder(generatorA.extractPanel(), sideABorder), new EmptyBorder(15, 15, 15, 15)));
        generator.add(componentWithBorder(componentWithBorder(generatorB.extractPanel(), sideBBorder), new EmptyBorder(15, 15, 15, 15)));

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
        
        JButton returnToLibraryButton = new JButton("Return to library");
        returnToLibraryButton.addActionListener(new ActionListener()
        {
            @Override
            public void actionPerformed(ActionEvent e)
            {
                if (currentCassette != null)
                    updateCassette();
                
                currentCassette = null;
                
                for (Listener listener : CassetteEditorWidget.this.listeners)
                    listener.onLeave();
            }
        });
        
        JPanel bottomPanel = new JPanel(new GridLayout(1, 2));
        bottomPanel.add(returnToLibraryButton);
        
        this.add(new JScrollPane(generator.extractPanel()));
        this.add(bottomPanel, BorderLayout.SOUTH);
    }

    private Component createColorEditor(String label, Object o, String fieldName)
    {
        JPanel panel = new JPanel()
        {
            public void paint(Graphics g)
            {
                try
                {
                    g.setColor((Color) o.getClass().getField(fieldName).get(o));
                    g.fillRect(0, 0, this.getWidth(), this.getHeight());
                }
                catch (IllegalArgumentException | IllegalAccessException
                        | NoSuchFieldException | SecurityException e1)
                {
                    ErrorMessage.showErrorMessage(e1);
                }
            }
        };

        panel.addMouseListener(new MouseListener()
        {
            @Override
            public void mouseReleased(MouseEvent e)
            {
                try
                {
                    Field colorField = o.getClass().getField(fieldName);
                    
                    Color initialColor = (Color) colorField.get(o);
                    
                    Color newColor = JColorChooser.showDialog(CassetteEditorWidget.this.getParent(), "Select color", initialColor);
                    
                    if (newColor != null)
                    {
                        colorField.set(o, newColor);
                    
                        panel.repaint();
                    
                        updateCassette();
                    }
                }
                catch (IllegalArgumentException | IllegalAccessException
                        | NoSuchFieldException | SecurityException e1)
                {
                    ErrorMessage.showErrorMessage(e1);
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
        });
        
        panel.setPreferredSize(new Dimension(50, 1));
        
        BorderListPanelGenerator colorPanel = new BorderListPanelGenerator(BorderLayout.WEST);
        colorPanel.add(componentWithBorder(new JLabel(label), new EmptyBorder(2, 5, 2, 5)));
        colorPanel.add(componentWithBorder(panel, new EtchedBorder()));
        return componentWithBorder(colorPanel.extractPanel(), new EmptyBorder(2, 2, 2, 2));
    }

    private <T> Component createComboBoxEditor(String label, Object object, String fieldName, T[] values)
    {
        JPanel messagePanel = new JPanel(new BorderLayout());
        messagePanel.add(componentWithBorder(new JLabel(label), new EmptyBorder(2, 5, 2, 5)), BorderLayout.WEST);
        ComboBoxEditor<T> comboEditor = new ComboBoxEditor<>(values);
        comboEditor.bindValue(object, fieldName);
        comboEditor.addAttributeEditionListener(new AttributeEditorListener()
        {
            @Override
            public void attributeModified(Object editingObject, Field editingField,
                    Object value)
            {
                updateCassette();
            }
        });
        messagePanel.add(comboEditor);
        return componentWithBorder(messagePanel, new EmptyBorder(2, 2, 2, 2));
    }

    private Component createTextLineEditor(TextLineEditor lineEditor, String label, Object object, String fieldName)
    {
        JPanel messagePanel = new JPanel(new BorderLayout());
        messagePanel.add(componentWithBorder(new JLabel(label), new EmptyBorder(2, 5, 2, 5)), BorderLayout.WEST);
        lineEditor.bindValue(object, fieldName);
        lineEditor.addAttributeEditionListener(new AttributeEditorListener()
        {
            @Override
            public void attributeModified(Object editingObject, Field editingField,
                    Object value)
            {
                updateCassette();
            }
        });
        messagePanel.add(lineEditor);
        return componentWithBorder(messagePanel, new EmptyBorder(2, 2, 2, 2));
    }

    static private JComponent componentWithBorder(JComponent component, Border border)
    {
        JPanel panel = new JPanel(new BorderLayout());
        panel.setBorder(border);
        panel.add(component);
        return panel;
    }

    protected void updateCassette()
    {
        CassetteDesignDataModel cassettePainterModel = this.currentCassette.getDesignDataModel();
        
        cassettePainterModel.setDesign    (this.design);
        cassettePainterModel.setCaseColor (this.caseColor);
        cassettePainterModel.setLabelColor(this.labelColor);
        cassettePainterModel.setTextColor (this.textColor);
        cassettePainterModel.setSpoolColor(this.spoolColor);
        cassettePainterModel.setHeaderFamily(this.headerFontFamily);
        cassettePainterModel.setBodyTextFamily(this.bodyTextFontFamily);
        
        this.currentCassette.getCassetteSide(Side.A).setPrintedText(this.headerLineA, this.bodyTextA);
        this.currentCassette.getCassetteSide(Side.B).setPrintedText(this.headerLineB, this.bodyTextB);
        
        this.currentCassette.invalidateCache();
        
        this.cassettePreviewPanel.repaint();
    }

    public void setCassete(Cassette cassette)
    {
        this.currentCassette = cassette;
        
        CassetteDesignDataModel cassettePainterModel = this.currentCassette.getDesignDataModel();

        this.design = cassettePainterModel.getDesign();
        this.caseColor = cassettePainterModel.getCaseColor();
        this.labelColor = cassettePainterModel.getLabelColor();
        this.textColor = cassettePainterModel.getTextColor();
        this.spoolColor = cassettePainterModel.getSpoolColor();
        this.headerFontFamily = cassettePainterModel.getHeaderFontFamily();
        this.bodyTextFontFamily = cassettePainterModel.getBodyTextFontFamily();
        
        this.headerLineA = cassette.getCassetteSide(Side.A).getHeaderLine();
        this.headerLineB = cassette.getCassetteSide(Side.B).getHeaderLine();
        this.bodyTextA = cassette.getCassetteSide(Side.A).getBodyText();
        this.bodyTextB = cassette.getCassetteSide(Side.B).getBodyText();
        
        this.headerLineEditorA.initializeValue(this.headerLineA);
        this.headerLineEditorB.initializeValue(this.headerLineB);
        this.bodyTextEditorA.initializeValue(this.bodyTextA);
        this.bodyTextEditorB.initializeValue(this.bodyTextB);
        
        while (this.tableModelA.getRowCount() > 0)
            this.tableModelA.removeRow(0);
    
        while (this.tableModelB.getRowCount() > 0)
            this.tableModelB.removeRow(0);
    
        for (MP3FilePlayer file : Arrays.asList(cassette.getCassetteSide(Side.A).getAllAudioPlayers()))
        {
            if (file.file == null)
                break;
            
            this.tableModelA.addRow(
                    new Object[] { new CassetteTrackObject(file), file.artist, file.album, file.getTrackLengthAsString() });
        }

        for (MP3FilePlayer file : Arrays.asList(cassette.getCassetteSide(Side.B).getAllAudioPlayers()))
        {
            if (file.file == null)
                break;
            
            this.tableModelB.addRow(
                    new Object[] { new CassetteTrackObject(file), file.artist, file.album, file.getTrackLengthAsString() });
        }
        
        this.currentCassette.invalidateCache();
    }
}
