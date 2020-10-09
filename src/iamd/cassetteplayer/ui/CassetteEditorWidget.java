package iamd.cassetteplayer.ui;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.GridLayout;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseListener;
import java.awt.geom.AffineTransform;
import java.awt.geom.Rectangle2D;
import java.io.File;
import java.io.IOException;
import java.lang.reflect.Field;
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

import org.jaudiotagger.audio.exceptions.CannotReadException;
import org.jaudiotagger.audio.exceptions.InvalidAudioFrameException;
import org.jaudiotagger.audio.exceptions.ReadOnlyFileException;
import org.jaudiotagger.tag.TagException;

import iamd.cassetteplayer.Cassette;
import iamd.cassetteplayer.CassetteDesign;
import iamd.cassetteplayer.model.CassetteLibraryDataModel;
import iamd.cassetteplayer.model.CassetteDesignDataModel;
import iamd.cassetteplayer.CassettePainter;
import iamd.cassetteplayer.Cassette.Side;
import iamd.cassetteplayer.audio.MP3FilePlayer;
import iamd.ui.AttributeEditorListener;
import iamd.ui.BorderListPanelGenerator;
import iamd.ui.ColorEditor;
import iamd.ui.ComboBoxEditor;
import iamd.ui.ErrorMessage;
import iamd.ui.GraphicsPanel;
import iamd.ui.GraphicsPanel.PanelMovement;
import iamd.ui.GraphicsPanel.Reverse;
import iamd.ui.TextLineEditor;
import javazoom.jl.decoder.JavaLayerException;
import net.iharder.dnd.FileDrop;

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
    public Color labelColor0 = Color.white;
    public Color labelColor1 = Color.white;
    public Color textColor  = Color.white;
    public String headerFontFamily = "Arial";
    public String bodyTextFontFamily = "Arial";
    
    public String headerLineA = "", bodyTextA = "";
    public String headerLineB = "", bodyTextB = "";
    
    private TextLineEditor headerLineEditorA = new TextLineEditor();
    private TextLineEditor headerLineEditorB = new TextLineEditor();
    private TextLineEditor bodyTextEditorA = new TextLineEditor();
    private TextLineEditor bodyTextEditorB = new TextLineEditor();
    
    private ColorEditor caseColorEditor = new ColorEditor(this.getParent());
    private ColorEditor labelColorEditor[] = new ColorEditor[] {
        new ColorEditor(this.getParent()),
        new ColorEditor(this.getParent())
    };
    private ColorEditor textColorEditor = new ColorEditor(this.getParent());
    private ColorEditor spoolColorEditor = new ColorEditor(this.getParent());

    private String[] fontFamilyNames = GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames();
    private ComboBoxEditor<CassetteDesign> designComboEditor = new ComboBoxEditor<>(CassetteDesign.values());
    private ComboBoxEditor<String> headerFontFamilyComboEditor = new ComboBoxEditor<>(fontFamilyNames);
    private ComboBoxEditor<String> bodyTextFontFamilyComboEditor = new ComboBoxEditor<>(fontFamilyNames);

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
        
        generatorPainter.add(createComboBoxEditor(this.designComboEditor, "Design:", this, "design"));
        generatorPainter.add(createColorEditor("Case color:", this,  "caseColor", this.caseColorEditor));
        generatorPainter.add(createColorEditor("Label color:", this, new String[] { "labelColor0", "labelColor1" }, this.labelColorEditor));
        generatorPainter.add(createColorEditor("Text color:", this,  "textColor", this.textColorEditor));
        generatorPainter.add(createColorEditor("Spool color:", this, "spoolColor", this.spoolColorEditor));
        generatorPainter.add(createComboBoxEditor(this.headerFontFamilyComboEditor, "Header font:", this, "headerFontFamily"));
        generatorPainter.add(createComboBoxEditor(this.bodyTextFontFamilyComboEditor, "Text font:", this, "bodyTextFontFamily"));
        
        this.designComboEditor.addAttributeEditionListener(new AttributeEditorListener<CassetteDesign>()
        {
            @Override
            public void attributeModified(Object editingObject, Field editingField, CassetteDesign value)
            {
                for (int i = 0; i < labelColorEditor.length; i ++)
                    labelColorEditor[i].setVisible(i < design.numColors);
            }
        });
        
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

        MouseListener tableMouseListener = new MouseAdapter()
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
                        
                        JMenuItem moveUpMenuItem = new JMenuItem("Move up");
                        moveUpMenuItem.setEnabled(row > 0 || table == tableB);
                        moveUpMenuItem.addActionListener(new ActionListener()
                        {
                            @Override
                            public void actionPerformed(ActionEvent e)
                            {
                                try
                                {
                                    currentCassette.moveTrackUp(table == tableA ? Side.A : Side.B, row);
                                }
                                catch (IOException | JavaLayerException
                                        | CannotReadException | TagException
                                        | ReadOnlyFileException
                                        | InvalidAudioFrameException e1)
                                {
                                    ErrorMessage.showErrorMessage(e1);
                                }
                                
                                CassetteEditorWidget.this.setCassette(currentCassette);
                            }
                        });
                        menu.add(moveUpMenuItem);

                        JMenuItem moveDownMenuItem = new JMenuItem("Move down");
                        moveDownMenuItem.setEnabled(row < table.getRowCount() || table == tableA);
                        moveDownMenuItem.addActionListener(new ActionListener()
                        {
                            @Override
                            public void actionPerformed(ActionEvent e)
                            {
                                try
                                {
                                    currentCassette.moveTrackDown(table == tableA ? Side.A : Side.B, row);
                                }
                                catch (IOException | JavaLayerException
                                        | CannotReadException | TagException
                                        | ReadOnlyFileException
                                        | InvalidAudioFrameException e1)
                                {
                                    ErrorMessage.showErrorMessage(e1);
                                }
                                
                                CassetteEditorWidget.this.setCassette(currentCassette);
                            }
                        });
                        menu.add(moveDownMenuItem);
                        
                        JMenuItem removeMenuItem = new JMenuItem("Remove");
                        removeMenuItem.addActionListener(new ActionListener()
                        {
                            @Override
                            public void actionPerformed(ActionEvent e)
                            {
                                try
                                {
                                    currentCassette.removeTrack(table == tableA ? Side.A : Side.B, row);
                                }
                                catch (IOException | JavaLayerException
                                        | CannotReadException | TagException
                                        | ReadOnlyFileException
                                        | InvalidAudioFrameException e1)
                                {
                                    ErrorMessage.showErrorMessage(e1);
                                }
                                
                                CassetteEditorWidget.this.setCassette(currentCassette);
                            }
                        });
                        menu.add(removeMenuItem);
                        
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
        };
        
        tableA.addMouseListener(tableMouseListener);
        tableB.addMouseListener(tableMouseListener);
        
        new FileDrop(tableA, new FileDrop.Listener()
        {
            @Override
            public void filesDropped(File[] files)
            {
                try
                {
                    currentCassette.addTracks(Side.A, files);
                }
                catch (IOException | JavaLayerException | CannotReadException
                        | TagException | ReadOnlyFileException
                        | InvalidAudioFrameException e1)
                {
                    ErrorMessage.showErrorMessage(e1);
                }
                
                setCassette(currentCassette);
            }
        });
        
        new FileDrop(tableB, new FileDrop.Listener()
        {
            @Override
            public void filesDropped(File[] files)
            {
                try
                {
                    currentCassette.addTracks(Side.B, files);
                }
                catch (IOException | JavaLayerException | CannotReadException
                        | TagException | ReadOnlyFileException
                        | InvalidAudioFrameException e1)
                {
                    ErrorMessage.showErrorMessage(e1);
                }
                
                setCassette(currentCassette);
            }
        });
        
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
        
        this.add(new JScrollPane(generator.extractPanel(), 
                JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED, 
                JScrollPane.HORIZONTAL_SCROLLBAR_NEVER));
        this.add(bottomPanel, BorderLayout.SOUTH);
    }

    private Component createColorEditor(String label, Object o, String fieldName, ColorEditor colorEditor)
    {
        colorEditor.bindValue(o, fieldName);
        colorEditor.addAttributeEditionListener(new AttributeEditorListener<Color>()
        {
            @Override
            public void attributeModified(Object editingObject, Field editingField, Color value)
            {
                updateCassette();
            }
        });
        BorderListPanelGenerator colorPanel = new BorderListPanelGenerator(BorderLayout.WEST);
        colorPanel.add(componentWithBorder(new JLabel(label), new EmptyBorder(2, 5, 2, 5)));
        colorPanel.add(colorEditor);
        return componentWithBorder(colorPanel.extractPanel(), new EmptyBorder(2, 2, 2, 2));
    }

    private Component createColorEditor(String label, Object o, String[] fieldNames, ColorEditor[] colorEditors)
    {
        JPanel gridPanel = new JPanel(new GridLayout(1, fieldNames.length));

        for (int i = 0; i < fieldNames.length; i ++)
        {
            colorEditors[i].bindValue(o, fieldNames[i]);
            colorEditors[i].addAttributeEditionListener(new AttributeEditorListener<Color>()
            {
                @Override
                public void attributeModified(Object editingObject, Field editingField, Color value)
                {
                    updateCassette();
                }
            });
            gridPanel.add(colorEditors[i]);
        }
        BorderListPanelGenerator colorPanel = new BorderListPanelGenerator(BorderLayout.WEST);
        colorPanel.add(componentWithBorder(new JLabel(label), new EmptyBorder(2, 5, 2, 5)));
        colorPanel.add(gridPanel);
        return componentWithBorder(colorPanel.extractPanel(), new EmptyBorder(2, 2, 2, 2));
    }

    private <T> Component createComboBoxEditor(ComboBoxEditor<T> comboEditor, String label, Object object, String fieldName)
    {
        JPanel messagePanel = new JPanel(new BorderLayout());
        messagePanel.add(componentWithBorder(new JLabel(label), new EmptyBorder(2, 5, 2, 5)), BorderLayout.WEST);
        comboEditor.bindValue(object, fieldName);
        comboEditor.addAttributeEditionListener(new AttributeEditorListener<T>()
        {
            @Override
            public void attributeModified(Object editingObject, Field editingField, T value)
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
        lineEditor.addAttributeEditionListener(new AttributeEditorListener<String>()
        {
            @Override
            public void attributeModified(Object editingObject, Field editingField, String value)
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
        CassetteDesignDataModel designDataModel = this.currentCassette.getDesignDataModel();
        
        designDataModel.setDesign    (this.design);
        designDataModel.setCaseColor (this.caseColor);
        designDataModel.setLabelColor(new Color[] { this.labelColor0, this.labelColor1 });
        designDataModel.setTextColor (this.textColor);
        designDataModel.setSpoolColor(this.spoolColor);
        designDataModel.setHeaderFontFamily(this.headerFontFamily);
        designDataModel.setBodyTextFontFamily(this.bodyTextFontFamily);
        
        this.currentCassette.getCassetteSide(Side.A).setPrintedText(this.headerLineA, this.bodyTextA);
        this.currentCassette.getCassetteSide(Side.B).setPrintedText(this.headerLineB, this.bodyTextB);
        
        this.currentCassette.invalidateCache();
        
        this.cassettePreviewPanel.repaint();
    }

    public void setCassette(Cassette cassette)
    {
        this.currentCassette = cassette;
        
        CassetteDesignDataModel cassettePainterModel = this.currentCassette.getDesignDataModel();

        this.design = cassettePainterModel.getDesign();
        this.caseColor = cassettePainterModel.getCaseColor();
        this.labelColor0 = cassettePainterModel.getLabelColor()[0];
        this.labelColor1 = cassettePainterModel.getLabelColor()[1];
        this.textColor = cassettePainterModel.getTextColor();
        this.spoolColor = cassettePainterModel.getSpoolColor();
        this.headerFontFamily = cassettePainterModel.getHeaderFontFamily();
        this.bodyTextFontFamily = cassettePainterModel.getBodyTextFontFamily();
        
        this.headerLineA = cassette.getCassetteSide(Side.A).getHeaderLine();
        this.headerLineB = cassette.getCassetteSide(Side.B).getHeaderLine();
        this.bodyTextA = cassette.getCassetteSide(Side.A).getBodyText();
        this.bodyTextB = cassette.getCassetteSide(Side.B).getBodyText();
        
        this.designComboEditor.initializeValue(this.design);
        this.headerFontFamilyComboEditor.initializeValue(this.headerFontFamily);
        this.bodyTextFontFamilyComboEditor.initializeValue(this.bodyTextFontFamily);

        this.caseColorEditor.initializeValue(this.caseColor);
        this.labelColorEditor[0].initializeValue(this.labelColor0);
        this.labelColorEditor[1].initializeValue(this.labelColor1);
        this.textColorEditor.initializeValue(this.textColor);
        this.spoolColorEditor.initializeValue(this.spoolColor);
        
        this.headerLineEditorA.initializeValue(this.headerLineA);
        this.headerLineEditorB.initializeValue(this.headerLineB);
        this.bodyTextEditorA.initializeValue(this.bodyTextA);
        this.bodyTextEditorB.initializeValue(this.bodyTextB);
        
        for (int i = 0; i < this.labelColorEditor.length; i ++)
            this.labelColorEditor[i].setVisible(i < this.design.numColors);
        
        while (this.tableModelA.getRowCount() > 0)
            this.tableModelA.removeRow(0);
    
        while (this.tableModelB.getRowCount() > 0)
            this.tableModelB.removeRow(0);
        
        double totalTrackLengthA = 0;
        double totalNoiseLengthA = 0;
        
        for (MP3FilePlayer file : Arrays.asList(cassette.getCassetteSide(Side.A).getAllAudioPlayers()))
        {
            if (file.file == null)
            {
                totalNoiseLengthA += file.getTrackLength();
            }
            else
            {
                totalTrackLengthA += file.getTrackLength();
                
                if (totalNoiseLengthA > 0)
                    throw new AssertionError();
                
                this.tableModelA.addRow(
                        new Object[] { new CassetteTrackObject(file), file.artist, file.album, file.getTrackLengthAsString() });
            }
        }
        
        double totalNoiseLengthB = 0;
        double totalTrackLengthB = 0;
        
        for (MP3FilePlayer file : Arrays.asList(cassette.getCassetteSide(Side.B).getAllAudioPlayers()))
        {
            if (file.file == null)
            {
                totalNoiseLengthB += file.getTrackLength();
            }
            else
            {
                totalTrackLengthB += file.getTrackLength();
                
                if (totalNoiseLengthB > 0)
                    throw new AssertionError();
                
                this.tableModelB.addRow(
                        new Object[] { new CassetteTrackObject(file), file.artist, file.album, file.getTrackLengthAsString() });
            }
        }
        
        System.out.println(totalNoiseLengthA + ":" + totalNoiseLengthB + " / " + totalTrackLengthA + ":" + totalTrackLengthB + " / " + 
                (totalNoiseLengthA + totalTrackLengthA) + " / " +
                ((totalNoiseLengthA + totalTrackLengthA) - (totalNoiseLengthB + totalTrackLengthB)));
        
        if (totalNoiseLengthA > 0 && totalNoiseLengthB > 0)
            throw new AssertionError();
        
        if (this.currentCassette.getCassetteSide(Side.A).getTotalFrameCount() != this.currentCassette.getCassetteSide(Side.B).getTotalFrameCount())
            throw new AssertionError();

        this.currentCassette.invalidateCache();
    }
}
