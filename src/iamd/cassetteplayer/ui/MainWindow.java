package iamd.cassetteplayer.ui;

import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.io.IOException;

import javax.swing.JPanel;

import iamd.cassetteplayer.model.CassetteLibraryDataModel;
import iamd.cassetteplayer.model.CassettePlayerDataModel;

@SuppressWarnings("serial")
public class MainWindow extends JPanel
{
    public static enum CardPanels
    {
        LIBRARY, PLAYER, EDITOR
    }

    final public CassetteLibraryWidget libraryWidget;
    final public CassettePlayerWidget playerWidget;
    final public CassetteEditorWidget editorWidget;
    final public CassettePlayerButtonWidget playerButtonWidget;

    public MainWindow(CassetteLibraryDataModel libraryDataModel, CassettePlayerDataModel playerDataModel) throws IOException
    {
        super(new CardLayout());

        this.libraryWidget = new CassetteLibraryWidget(libraryDataModel);
        this.playerWidget = new CassettePlayerWidget(libraryDataModel, playerDataModel);
        this.editorWidget = new CassetteEditorWidget(libraryDataModel);
        this.playerButtonWidget = new CassettePlayerButtonWidget(playerDataModel);

        JPanel playerPanel = new JPanel(new BorderLayout());
        playerPanel.add(this.playerWidget);
        playerPanel.add(this.playerButtonWidget, BorderLayout.SOUTH);
        
        this.add(this.libraryWidget, CardPanels.LIBRARY.name());
        this.add(playerPanel, CardPanels.PLAYER.name());
        this.add(this.editorWidget, CardPanels.EDITOR.name());
    }

    public void selectPanel(CardPanels panel)
    {
        ((CardLayout) this.getLayout()).show(this, panel.name());
    }
}
