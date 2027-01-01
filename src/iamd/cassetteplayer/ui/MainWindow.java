package iamd.cassetteplayer.ui;

import iamd.cassetteplayer.Texts;
import iamd.cassetteplayer.audio.TapeMachine;
import iamd.cassetteplayer.audio.MechanicSounds;
import iamd.cassetteplayer.model.DeckSettings;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.io.IOException;

import javax.swing.JPanel;

import iamd.cassetteplayer.model.CassetteLibraryDataModel;
import iamd.cassetteplayer.model.CassettePlayerDataModel;
import iamd.ui.BorderListPanelGenerator;

@SuppressWarnings("serial")
public class MainWindow extends JPanel
{
    public static enum CardPanel
    {
        LIBRARY, PLAYER, DESIGN_EDITOR, CONTENT_EDITOR
    }

    private CardPanel currentCardPanel;
    final private CassetteLibraryDataModel libraryDataModel;

    /** Fork: which cassettes come next, when they were laid on as NFC cards. */
    final public javax.swing.JLabel cardsLabel = new javax.swing.JLabel();
    /** Fork: the cassettes that are played with NFC cards, set when the player is wired. */
    public iamd.cassetteplayer.CardDeck cards = null;
    
    final public CassetteLibraryWidget libraryWidget;
    final public CassettePlayerWidget playerWidget;
    /** Fork: made when it is opened for the first time, see {@link #getDesignEditor()}. */
    private CassetteDesignEditorWidget designEditorWidget = null;
    private CassetteDesignEditorWidget.Listener designEditorListener = null;
    final public CassetteContentEditorWidget contentEditorWidget;
    final public CassettePlayerButtonWidget playerButtonWidget;
    final public TipJLabel masterVolumeError;
    // Fork
    final public DeckSettings deckSettings = new DeckSettings();
    final public DeckPanel deckPanel;
    /** Fork: what the mini player shows under the cassette in place of the deck. */
    final public MiniStrip miniStrip;
    final private TipJLabel[] playerTips;
    final public MechanicSounds mechanicSounds = new MechanicSounds();
    final public TapeMachine tapeMachine = TapeMachine.locate();
    final public iamd.cassetteplayer.audio.Recorder recorder = new iamd.cassetteplayer.audio.Recorder();
    /** Why the last take was not kept, or null. */
    public volatile String lastRecordingError = null;
    /** Fork: the media keys of the desktop, set when the player is wired. */
    public iamd.cassetteplayer.MediaKeys mediaKeys = null;

    public MainWindow(CassetteLibraryDataModel libraryDataModel, CassettePlayerDataModel playerDataModel) throws IOException
    {
        super(new CardLayout());

        this.libraryDataModel = libraryDataModel;

        this.libraryWidget = new CassetteLibraryWidget(libraryDataModel);
        this.playerWidget = new CassettePlayerWidget(libraryDataModel, playerDataModel);
        this.contentEditorWidget = new CassetteContentEditorWidget(libraryDataModel);
        this.playerButtonWidget = new CassettePlayerButtonWidget(playerDataModel);
        this.deckPanel = new DeckPanel(libraryDataModel, playerDataModel, this.deckSettings, this.tapeMachine);
        this.deckPanel.setCaseShown(() -> this.playerWidget.isCaseShown());
        this.deckPanel.setRecorder(this.recorder);
        this.playerWidget.setRecording(() -> this.recorder.isRecording());

        JPanel libraryPanelContainerGenerator = new JPanel(new BorderLayout());
        libraryPanelContainerGenerator.add(this.libraryWidget);
        libraryPanelContainerGenerator.add(new TipJLabel(Texts.t("Tip: Left-click on cassette to play it. Right-click for additional options"), true), BorderLayout.NORTH);
        
        BorderListPanelGenerator playerPanelContainerGenerator = new BorderListPanelGenerator(BorderLayout.NORTH);
        playerPanelContainerGenerator.add(this.masterVolumeError = new TipJLabel(Texts.t("Error: master volume adjustment is not available."), new Color(0xfdc1c5), false));
        TipJLabel volumeTip = new TipJLabel(Texts.t("Tip: Use mouse wheel to adjust master volume."), true);
        playerPanelContainerGenerator.add(volumeTip);
        this.cardsLabel.setVisible(false);
        this.cardsLabel.setBorder(javax.swing.BorderFactory.createEmptyBorder(5, 10, 5, 10));
        playerPanelContainerGenerator.add(this.cardsLabel);
        this.playerTips = new TipJLabel[] { this.masterVolumeError, volumeTip };

        JPanel playerPanel = new JPanel(new BorderLayout());
        playerPanel.add(playerPanelContainerGenerator.extractPanel(this.playerWidget));
        JPanel deck = new JPanel(new BorderLayout());
        deck.add(this.deckPanel, BorderLayout.NORTH);
        deck.add(this.playerButtonWidget, BorderLayout.SOUTH);
        this.miniStrip = new MiniStrip(libraryDataModel, playerDataModel, this.playerButtonWidget, () -> this.setMini(false));
        this.miniStrip.setVisible(false);
        deck.add(this.miniStrip, BorderLayout.CENTER);
        playerPanel.add(deck, BorderLayout.SOUTH);
        
        this.masterVolumeError.setVisible(false);
        
        JPanel contentEditorPanel = new JPanel(new BorderLayout());
        contentEditorPanel.add(this.contentEditorWidget);
        contentEditorPanel.add(new TipJLabel(Texts.t("Tip: Mark songs and use the keys below the list. Music files and playlists can also be dragged into a list."), true), BorderLayout.NORTH);

        this.currentCardPanel = CardPanel.LIBRARY;
        
        this.add(libraryPanelContainerGenerator, CardPanel.LIBRARY.name());
        this.add(playerPanel, CardPanel.PLAYER.name());
        this.add(contentEditorPanel, CardPanel.CONTENT_EDITOR.name());
    }

    /**
     * Fork: the editor for the look of a cassette. It lists every font of the computer, which took a quarter
     * of the time the player needed to start, and most of the time nobody opens it: it is made when it is needed.
     */
    public CassetteDesignEditorWidget getDesignEditor()
    {
        if (this.designEditorWidget == null)
        {
            this.designEditorWidget = new CassetteDesignEditorWidget(this.libraryDataModel);

            if (this.designEditorListener != null)
                this.designEditorWidget.addListener(this.designEditorListener);

            this.add(this.designEditorWidget, CardPanel.DESIGN_EDITOR.name());
        }

        return this.designEditorWidget;
    }

    /** True once the editor for the look was opened. */
    public boolean isDesignEditorMade()
    {
        return this.designEditorWidget != null;
    }

    /** Who is told when the editor for the look is left. To be set once, before it is opened. */
    public void setDesignEditorListener(CassetteDesignEditorWidget.Listener listener)
    {
        this.designEditorListener = listener;
    }

    // ------------------------------------------------------------ Fork: the mini player

    /** The mini player as it first appears, and the smallest it can be made. */
    static final public Dimension MINI_SIZE = new Dimension(380, 340), MINI_MINIMUM = new Dimension(260, 230);
    static final private java.util.prefs.Preferences preferences = java.util.prefs.Preferences.userNodeForPackage(MainWindow.class);

    private boolean mini = false;
    private boolean[] tipsShown = null;
    private java.awt.Rectangle bigBounds = null;
    private Dimension bigMinimum = null;
    private int bigState = java.awt.Frame.NORMAL;

    public boolean isMini()
    {
        return this.mini;
    }

    /**
     * Makes the player a small window that stays on top of the others and shows only the cassette, the track,
     * two meters and the transport keys, or makes it whole again. Only with a cassette in the deck.
     */
    public void setMini(boolean mini)
    {
        if (mini == this.mini || (mini && this.currentCardPanel != CardPanel.PLAYER))
            return;

        java.awt.Window window = javax.swing.SwingUtilities.getWindowAncestor(this);

        this.mini = mini;

        if (mini)
        {
            // a tip that was put away stays away afterwards
            this.tipsShown = new boolean[this.playerTips.length];

            for (int i = 0; i < this.playerTips.length; i ++)
            {
                this.tipsShown[i] = this.playerTips[i].isVisible();
                this.playerTips[i].setVisible(false);
            }

            this.playerWidget.setCaseShown(false);
        }
        else
        {
            for (int i = 0; this.tipsShown != null && i < this.playerTips.length; i ++)
                this.playerTips[i].setVisible(this.tipsShown[i]);
        }

        this.deckPanel.setVisible(!mini);
        this.playerButtonWidget.setVisible(!mini);
        this.miniStrip.setVisible(mini);

        if (window != null)
        {
            try
            {
                if (mini)
                {
                    if (window instanceof java.awt.Frame)
                    {
                        this.bigState = ((java.awt.Frame) window).getExtendedState();
                        ((java.awt.Frame) window).setExtendedState(java.awt.Frame.NORMAL);
                    }

                    this.bigBounds = window.getBounds();
                    this.bigMinimum = window.isMinimumSizeSet() ? window.getMinimumSize() : null;
                    window.setMinimumSize(MINI_MINIMUM);
                    place(window, getMiniBounds(window));
                }
                else
                {
                    // where the small window was put and how big it was made is where it comes back
                    java.awt.Rectangle small = window.getBounds();

                    preferences.putInt("miniX", small.x);
                    preferences.putInt("miniY", small.y);
                    preferences.putInt("miniWidth", small.width);
                    preferences.putInt("miniHeight", small.height);

                    window.setMinimumSize(this.bigMinimum);

                    if (this.bigBounds != null)
                        place(window, this.bigBounds);

                    if (window instanceof java.awt.Frame)
                        ((java.awt.Frame) window).setExtendedState(this.bigState);
                }

                if (window.isAlwaysOnTopSupported())
                    window.setAlwaysOnTop(mini);
            }
            catch (RuntimeException e)
            {
                // a desktop that does not let a window be moved or kept on top: the small view is there all the same
                System.err.println("Mini player: " + e);
            }
        }

        this.revalidate();
        this.repaint();
    }

    private int placing = 0;

    /**
     * Puts the window somewhere and looks a moment later whether it has arrived there. Some window managers
     * put a window lower than asked, by the part of the title bar the toolkit does not know of; asked again
     * and again, the window would wander down the screen. What it is off by is taken back once.
     */
    private void place(final java.awt.Window window, final java.awt.Rectangle bounds)
    {
        final int mine = ++ this.placing;

        window.setBounds(bounds);

        javax.swing.Timer check = new javax.swing.Timer(250, e ->
        {
            java.awt.Rectangle now = window.getBounds();
            int dx = now.x - bounds.x, dy = now.y - bounds.y;

            // only if nothing else has moved it since, and only by what a title bar can be
            if (mine == this.placing && (dx != 0 || dy != 0) && Math.abs(dx) <= 120 && Math.abs(dy) <= 120 && now.width == bounds.width && now.height == bounds.height)
                window.setLocation(bounds.x - dx, bounds.y - dy);
        });

        check.setRepeats(false);
        check.start();
    }

    /** Where the mini player appears: where it was left, else in the lower right corner of the screen of the window. */
    static private java.awt.Rectangle getMiniBounds(java.awt.Window window)
    {
        java.awt.Rectangle stored = new java.awt.Rectangle(preferences.getInt("miniX", Integer.MIN_VALUE), preferences.getInt("miniY", Integer.MIN_VALUE),
                preferences.getInt("miniWidth", 0), preferences.getInt("miniHeight", 0));

        if (stored.x != Integer.MIN_VALUE && stored.y != Integer.MIN_VALUE && stored.width >= MINI_MINIMUM.width && stored.height >= MINI_MINIMUM.height)
        {
            // only if its title bar is still on one of the screens: a screen may have been unplugged since
            java.awt.Rectangle grip = new java.awt.Rectangle(stored.x, stored.y, Math.min(stored.width, 120), 30);

            for (java.awt.GraphicsDevice device : java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment().getScreenDevices())
            {
                if (device.getDefaultConfiguration().getBounds().contains(grip))
                    return stored;
            }
        }

        java.awt.GraphicsConfiguration configuration = window.getGraphicsConfiguration();
        java.awt.Rectangle screen = configuration.getBounds();
        java.awt.Insets insets = java.awt.Toolkit.getDefaultToolkit().getScreenInsets(configuration);

        return new java.awt.Rectangle(screen.x + screen.width - insets.right - MINI_SIZE.width - 24, screen.y + screen.height - insets.bottom - MINI_SIZE.height - 24, MINI_SIZE.width, MINI_SIZE.height);
    }

    public void selectPanel(CardPanel panel)
    {
        // the mini player shows the deck only: whatever leads elsewhere makes the player whole first
        if (panel != CardPanel.PLAYER)
            this.setMini(false);

    	this.currentCardPanel = panel;
    	
        ((CardLayout) this.getLayout()).show(this, panel.name());
    }

	public CardPanel getSelectedPanel()
	{
		return this.currentCardPanel;
	}
}
