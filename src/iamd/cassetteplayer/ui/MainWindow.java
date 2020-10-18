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

        JPanel libraryPanelContainerGenerator = new JPanel(new BorderLayout());
        libraryPanelContainerGenerator.add(this.libraryWidget);
        libraryPanelContainerGenerator.add(new TipJLabel("Tip: Left-click on cassette to play it. Right-click for additional options"), BorderLayout.NORTH);

        JPanel playerPanelContainerGenerator = new JPanel(new BorderLayout());
        playerPanelContainerGenerator.add(new TipJLabel("Tip: Use mouse wheel to adjust master volume."), BorderLayout.NORTH);
        playerPanelContainerGenerator.add(this.playerWidget);
        playerPanelContainerGenerator.add(this.playerButtonWidget, BorderLayout.SOUTH);

        JPanel editorPanelContainerGenerator = new JPanel(new BorderLayout());
        editorPanelContainerGenerator.add(this.editorWidget);
        editorPanelContainerGenerator.add(new TipJLabel("Tip: Right-click on tracks to change tracklist. Drag MP3 files into tracklists to add new tracks."), BorderLayout.NORTH);

        this.add(libraryPanelContainerGenerator, CardPanels.LIBRARY.name());
        this.add(playerPanelContainerGenerator, CardPanels.PLAYER.name());
        this.add(editorPanelContainerGenerator, CardPanels.EDITOR.name());
    }

    public void selectPanel(CardPanels panel)
    {
        ((CardLayout) this.getLayout()).show(this, panel.name());
    }
}
