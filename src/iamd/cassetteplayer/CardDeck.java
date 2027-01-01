package iamd.cassetteplayer;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;

import javax.swing.SwingUtilities;
import javax.swing.Timer;

import iamd.cassetteplayer.model.CassetteLibraryDataModel;
import iamd.cassetteplayer.model.CassettePlayerDataModel;
import iamd.cassetteplayer.model.CassettePlayerDataModel.Status;
import iamd.cassetteplayer.model.TrackSearch;
import iamd.cassetteplayer.serialize.CassetteLibrarySerialization;
import iamd.cassetteplayer.ui.MainWindow;
import iamd.cassetteplayer.ui.MainWindow.CardPanel;

/**
 * Fork: cassettes that are put into the deck with NFC cards. A card laid on the reader plays its cassette, side
 * A and then side B. Cards laid on meanwhile wait in the order they came. All of this happens on the event thread.
 */
final public class CardDeck
{
    final private MainWindow main;
    final private CassetteLibraryDataModel libraryDataModel;
    final private CassettePlayerDataModel playerDataModel;
    final private List<Cassette> waiting = new ArrayList<Cassette>();
    /** The cassette a card has put into the deck, null if the one in there was put in by hand. */
    private Cassette playing = null;
    private boolean starting = false;
    private Consumer<String> unknownCard = null, listener = null;
    private CardReader reader = null;
    /** The reader that is plugged in, null if there is none. */
    private String readerName = null;
    private List<String> foundReaders = new ArrayList<String>();
    private boolean available = true;
    static final private java.util.prefs.Preferences preferences = java.util.prefs.Preferences.userNodeForPackage(CardDeck.class);

    /** Looks for blank tape at the end of a side, which nobody wants to sit through. Runs only while a card plays. */
    final private Timer blankTape = new Timer(250, e -> this.skipBlankTape());

    public CardDeck(MainWindow main, CassetteLibraryDataModel libraryDataModel, CassettePlayerDataModel playerDataModel)
    {
        this.main = main;
        this.libraryDataModel = libraryDataModel;
        this.playerDataModel = playerDataModel;

        libraryDataModel.addListener(new CassetteLibraryDataModel.Listener()
        {
            @Override
            public void onCasseteListUpdated()
            {
                List<Cassette> shelf = Arrays.asList(libraryDataModel.getCassettes());

                if (waiting.retainAll(shelf))
                    show();
            }

            @Override
            public void onCasseteClicked(java.awt.event.MouseEvent e, Cassette cassette)
            {
                // somebody puts in a cassette by hand: that is what is wanted now
                if (!starting && (e == null || !e.isPopupTrigger()))
                    clear();
            }
        });
    }

    // ------------------------------------------------------------ the reader

    /** Starts to watch the reader if a cassette has a card. Nobody else pays for it. */
    public void startIfUsed()
    {
        for (Cassette cassette : this.libraryDataModel.getCassettes())
        {
            if (!cassette.getCards().isEmpty())
            {
                this.startReader();
                return;
            }
        }
    }

    public void startReader()
    {
        if (this.reader != null || "off".equalsIgnoreCase(System.getProperty("cassette.cards", "")))
            return;

        final CardReader[] started = new CardReader[1];

        this.reader = started[0] = new CardReader(line -> SwingUtilities.invokeLater(() ->
        {
            // a word of one that was replaced meanwhile is out of date
            if (this.reader == started[0])
                this.onLine(line);
        }), CardReader.getCommand(getAllowedReaders()));
        this.reader.start();
    }

    /** Readers the user has said are for cassettes. Nothing else that is plugged in is spoken to. */
    static public List<String> getAllowedReaders()
    {
        List<String> names = new ArrayList<String>();

        for (String name : preferences.get("cardReaders", "").split("\t"))
        {
            if (!name.isEmpty())
                names.add(name);
        }

        return names;
    }

    /** The user says that this is a reader for cassettes. */
    public void allowReader(String name)
    {
        List<String> names = getAllowedReaders();

        if (!names.contains(name))
            names.add(name);

        // no more than the storage takes: the oldest goes
        while (names.size() > 1 && String.join("\t", names).length() > java.util.prefs.Preferences.MAX_VALUE_LENGTH)
            names.remove(0);

        preferences.put("cardReaders", String.join("\t", names));

        if (this.reader != null)
        {
            this.reader.close();
            this.reader = null;
            this.startReader();
        }
    }

    /** What CardBridge says, line by line. */
    public void onLine(String line)
    {
        // it lay there already when the player or the reader started: nobody has asked for music.
        // In the window that waits for a card it is the one that is meant
        if (line.startsWith("lying "))
        {
            if (this.listener != null)
                this.listener.accept("card " + line.substring(6));

            return;
        }

        if (line.startsWith("card "))
        {
            this.onCard(line.substring(5));
            return;
        }

        if (line.equals("unavailable"))
            this.available = false;
        else if (line.startsWith("reader") || line.startsWith("found "))
        {
            this.available = true;
            this.readerName = line.startsWith("reader ") ? line.substring(7) : null;
            this.foundReaders = line.startsWith("found ") ? Arrays.asList(line.substring(6).split("\t")) : new ArrayList<String>();
        }

        if (this.listener != null)
            this.listener.accept(line);
    }

    /** Whether this computer can have a card reader at all. */
    public boolean isAvailable() { return this.available; }
    public String getReaderName() { return this.readerName; }
    /** Devices that could be a card reader, but nobody has said so. */
    public List<String> getFoundReaders() { return this.foundReaders; }

    /** While somebody listens, cards go there and do not play: "card UID" and the other lines of CardBridge. */
    public void setListener(Consumer<String> listener) { this.listener = listener; }

    /** Is told the number of a card that belongs to no cassette. */
    public void setUnknownCard(Consumer<String> unknownCard) { this.unknownCard = unknownCard; }

    // ------------------------------------------------------------ cards and cassettes

    public List<Cassette> getCassettes(String card)
    {
        List<Cassette> cassettes = new ArrayList<Cassette>();

        for (Cassette cassette : this.libraryDataModel.getCassettes())
        {
            if (cassette.getCards().contains(card))
                cassettes.add(cassette);
        }

        return cassettes;
    }

    /** Gives the card to this cassette and stores that at once. together: the cassettes that have it already keep it. */
    public void assign(String card, Cassette cassette, boolean together)
    {
        if (!together)
        {
            for (Cassette other : this.getCassettes(card))
                other.getCards().remove(card);
        }

        cassette.getCards().add(card);

        CassetteLibrarySerialization.save(this.libraryDataModel);
    }

    /** The cassette has no card any more. */
    public void release(Cassette cassette)
    {
        cassette.getCards().clear();

        CassetteLibrarySerialization.save(this.libraryDataModel);
    }

    // ------------------------------------------------------------ playing

    /** A card was laid on the reader. */
    public void onCard(String card)
    {
        if (this.listener != null)
        {
            this.listener.accept("card " + card);
            return;
        }

        // never into a running take, and not away from under somebody who is writing on a cassette
        if (this.main.recorder.isRecording() || (this.main.getSelectedPanel() != CardPanel.LIBRARY && this.main.getSelectedPanel() != CardPanel.PLAYER))
            return;

        List<Cassette> cassettes = this.getCassettes(card);

        if (cassettes.isEmpty())
        {
            if (this.unknownCard != null)
                this.unknownCard.accept(card);

            return;
        }

        boolean queue = this.isPlaying() && this.playerDataModel.getStatus() != Status.STOP;

        // the deck stands still or plays something put in by hand: the card is what is wanted now
        if (!queue)
            this.waiting.clear();

        for (Cassette cassette : cassettes)
        {
            if (!this.waiting.contains(cassette) && !(queue && cassette == this.playing))
                this.waiting.add(cassette);
        }

        if (queue)
            this.show();
        else
            this.next();
    }

    private boolean isPlaying()
    {
        return this.playing != null && this.playing == this.libraryDataModel.getCurrentCassette() && this.main.getSelectedPanel() == CardPanel.PLAYER;
    }

    /** Whether a card has put this cassette into the deck. */
    public boolean isInDeck(Cassette cassette)
    {
        return this.isPlaying() && this.playing == cassette;
    }

    public List<Cassette> getWaiting()
    {
        return new ArrayList<Cassette>(this.waiting);
    }

    /** Forgets who is waiting. The cassette in the deck goes on, as one put in by hand. */
    public void clear()
    {
        this.playing = null;
        this.waiting.clear();
        this.show();
    }

    /**
     * The side that plays is over: the other side, or the next cassette. True if the deck plays on, false if
     * nothing comes any more, or if the cassette in the deck was not put in with a card.
     */
    public boolean advance()
    {
        if (!this.isPlaying())
            return false;

        if (this.playing.getCurrentSide() == Cassette.Side.A && hasMusic(this.playing, Cassette.Side.B))
            return this.play(this.playing, Cassette.Side.B);

        return this.next();
    }

    private boolean next()
    {
        while (!this.waiting.isEmpty())
        {
            Cassette cassette = this.waiting.remove(0);
            Cassette.Side side = hasMusic(cassette, Cassette.Side.A) ? Cassette.Side.A : Cassette.Side.B;

            if (hasMusic(cassette, side) && this.play(cassette, side))
                return true;
        }

        this.show();

        return false;
    }

    static private boolean hasMusic(Cassette cassette, Cassette.Side side)
    {
        return !cassette.getCassetteSide(side).getAudioPlayersWithNoNoise().isEmpty();
    }

    private boolean play(Cassette cassette, Cassette.Side side)
    {
        int index = Arrays.asList(this.libraryDataModel.getCassettes()).indexOf(cassette);

        if (index < 0)
            return false;

        boolean turned = cassette == this.playing && this.isPlaying();

        this.starting = true;

        try
        {
            this.playing = cassette;

            if (!Main.goTo(this.main, this.libraryDataModel, this.playerDataModel, new TrackSearch.Hit(cassette, index, side)))
            {
                this.playing = null;
                return false;
            }
        }
        finally
        {
            this.starting = false;
            this.show();
        }

        if (turned)
            this.main.mechanicSounds.play(iamd.cassetteplayer.audio.MechanicSounds.Sound.REVERSE);

        return true;
    }

    private void skipBlankTape()
    {
        if (!this.isPlaying() || this.playerDataModel.getStatus() != Status.PLAY || this.main.playerButtonWidget.isPaused() || this.main.deckSettings.isSleep())
            return;

        CassetteSide side = this.playing.getCurrentCassetteSide();

        if (side.getPositionSeconds() > side.getMusicEndSeconds())
            this.advance();
    }

    private void show()
    {
        StringBuilder names = new StringBuilder();

        for (Cassette cassette : this.waiting)
            names.append(names.length() > 0 ? ", " : "").append(TrackSearch.getName(cassette));

        this.main.cardsLabel.setText(names.length() > 0 ? Texts.t("Next: %s", names) : "");
        this.main.cardsLabel.setVisible(names.length() > 0);

        if (this.playing != null)
            this.blankTape.start();
        else
            this.blankTape.stop();
    }
}
