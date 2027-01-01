import java.io.*;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import javax.smartcardio.*;
import javax.swing.SwingUtilities;

import iamd.cassetteplayer.*;
import iamd.cassetteplayer.audio.MechanicSounds.Sound;
import iamd.cassetteplayer.model.*;
import iamd.cassetteplayer.model.CassettePlayerDataModel.Status;
import iamd.cassetteplayer.serialize.CassetteLibrarySerialization;
import iamd.cassetteplayer.ui.*;
import iamd.cassetteplayer.ui.MainWindow.CardPanel;

/** NFC-Karten: der Leser (nachgestellt, es braucht kein Geraet) und was der Player tut, wenn eine Karte aufliegt.
 *  Argument: Ordner mit den Testtoenen. */
public class PruefstandKarte
{
    static int ok = 0, fehler = 0;
    static void pruefe(String was, boolean b) { if (b) ok ++; else fehler ++; System.out.println((b ? "ok     " : "FEHLER ") + was); }
    interface Tun { void tun() throws Exception; }
    static void auf(Tun t) throws Exception { SwingUtilities.invokeAndWait(() -> { try { t.tun(); } catch (Exception e) { throw new RuntimeException(e); } }); }
    interface Frage { boolean gilt() throws Exception; }
    static boolean warte(double sekunden, Frage f) throws Exception
    {
        long ende = System.currentTimeMillis() + (long) (sekunden * 1000);
        boolean[] r = { false };
        while (System.currentTimeMillis() < ende) { auf(() -> r[0] = f.gilt()); if (r[0]) return true; Thread.sleep(25); }
        return false;
    }

    /** Ein Leser, wie ihn PC/SC zeigt. karte == null: nichts liegt auf. */
    static class Leser extends CardTerminal
    {
        final String name; volatile byte[] karte = null; volatile int stoerungen = 0, sw = 0x9000, verbunden = 0, gefragt = 0;
        Leser(String name) { this.name = name; }
        public String getName() { return name; }
        public boolean isCardPresent() { gefragt ++; return karte != null; }
        public boolean waitForCardPresent(long t) { return karte != null; }
        public boolean waitForCardAbsent(long t) { return karte == null; }
        public Card connect(String p) throws CardException
        {
            verbunden ++;
            if (karte == null || stoerungen -- > 0) throw new CardException("Karte antwortet nicht");
            return new Card()
            {
                public ATR getATR() { return new ATR(new byte[] { 0x3b, (byte) 0x8f, (byte) 0x80, 1 }); }
                public String getProtocol() { return "T=1"; }
                public CardChannel getBasicChannel()
                {
                    Card diese = this;
                    return new CardChannel()
                    {
                        public Card getCard() { return diese; }
                        public int getChannelNumber() { return 0; }
                        public ResponseAPDU transmit(CommandAPDU c)
                        {
                            byte[] k = karte; boolean uid = Arrays.equals(c.getBytes(), new byte[] { (byte) 0xff, (byte) 0xca, 0, 0, 0 });
                            if (!uid || k == null || sw != 0x9000) return new ResponseAPDU(new byte[] { 0x63, 0 });
                            byte[] r = Arrays.copyOf(k, k.length + 2); r[k.length] = (byte) 0x90; return new ResponseAPDU(r);
                        }
                        public int transmit(ByteBuffer c, ByteBuffer r) { throw new UnsupportedOperationException(); }
                        public void close() { }
                    };
                }
                public CardChannel openLogicalChannel() { throw new UnsupportedOperationException(); }
                public void beginExclusive() { }
                public void endExclusive() { }
                public byte[] transmitControlCommand(int c, byte[] d) { return new byte[0]; }
                public void disconnect(boolean reset) { }
            };
        }
    }

    static byte[] hex(String s) { byte[] b = new byte[s.length() / 2]; for (int i = 0; i < b.length; i ++) b[i] = (byte) Integer.parseInt(s.substring(2 * i, 2 * i + 2), 16); return b; }

    static MainWindow main; static CassettePlayerDataModel pm; static CassetteLibraryDataModel lib; static CardDeck deck;
    static Cassette drin() { return lib.getCurrentCassette(); }
    static boolean spielt(Cassette c, Cassette.Side s) { return drin() == c && c.getCurrentSide() == s && pm.getStatus() == Status.PLAY && main.getSelectedPanel() == CardPanel.PLAYER; }
    static void ansEnde() throws Exception { auf(() -> drin().setCurrentFrame(drin().getTotalFrameCount())); }

    public static void main(String[] a) throws Exception
    {
        Thread.setDefaultUncaughtExceptionHandler((faden, f) -> { f.printStackTrace(); if (faden.getName().equals("main")) Runtime.getRuntime().halt(3); });

        // --- der Leser
        List<CardTerminal> leser = new CopyOnWriteArrayList<>();
        List<String> zeilen = new CopyOnWriteArrayList<>();
        CardBridge bruecke = new CardBridge(() -> new ArrayList<>(leser), zeilen::add, Arrays.asList("ACS ACR1252 Dual Reader [ACR1252 Dual Reader PICC]"));
        bruecke.look();
        pruefe("ohne Leser: " + zeilen, zeilen.equals(Arrays.asList("reader")));
        Leser schluessel = new Leser("Yubico YubiKey OTP+FIDO+CCID 00 00"); schluessel.karte = hex("01020304");
        leser.add(schluessel); bruecke.look(); bruecke.look();
        pruefe("ein Sicherheitsschluessel zaehlt nicht als Leser und wird nie angesprochen", zeilen.size() == 1 && schluessel.verbunden == 0);
        Leser fremd = new Leser("Feitian ePass2003 00 00"); fremd.karte = hex("01020304");
        leser.add(fremd); bruecke.look(); bruecke.look();
        pruefe("ein Geraet, das niemand erlaubt hat, wird nur genannt und nie angesprochen: " + zeilen, zeilen.equals(Arrays.asList("reader", "found Feitian ePass2003")) && fremd.verbunden == 0 && fremd.gefragt == 0);
        leser.remove(fremd); bruecke.look(); zeilen.remove(2); zeilen.remove(1);
        Leser acs = new Leser("ACS ACR1252 Dual Reader [ACR1252 Dual Reader PICC] 01 00");
        leser.add(acs); bruecke.look(); bruecke.look();
        pruefe("Leser angesteckt wird einmal gemeldet: " + zeilen.get(zeilen.size() - 1), zeilen.size() == 2 && zeilen.get(1).equals("reader ACS ACR1252 Dual Reader [ACR1252 Dual Reader PICC]"));
        leser.add(fremd); for (int i = 0; i < 3; i ++) bruecke.look();
        pruefe("auch neben dem erlaubten Leser bleibt das fremde Geraet unberuehrt", zeilen.size() == 2 && fremd.verbunden == 0 && fremd.gefragt == 0);
        leser.remove(fremd);
        acs.karte = hex("04A1B2C3D4E5F6");
        for (int i = 0; i < 5; i ++) bruecke.look();
        pruefe("aufgelegte Karte wird einmal gemeldet, auch wenn sie liegen bleibt: " + zeilen.get(zeilen.size() - 1), zeilen.size() == 3 && zeilen.get(2).equals("card 04A1B2C3D4E5F6"));
        acs.karte = null; bruecke.look(); acs.karte = hex("04A1B2C3D4E5F6"); bruecke.look();
        pruefe("abgenommen und wieder aufgelegt: noch einmal gemeldet", zeilen.size() == 4);
        acs.karte = null; bruecke.look(); acs.stoerungen = 2; acs.karte = hex("04000000000001"); for (int i = 0; i < 4; i ++) bruecke.look();
        pruefe("wackliges Auflegen: beim naechsten Versuch gelesen", zeilen.size() == 5 && zeilen.get(4).equals("card 04000000000001"));
        acs.karte = null; bruecke.look(); acs.sw = 0x6300; acs.karte = hex("04000000000002"); for (int i = 0; i < 20; i ++) bruecke.look();
        pruefe("unlesbare Karte: eine Meldung, keine Endlosschleife: " + zeilen.get(zeilen.size() - 1), zeilen.size() == 6 && zeilen.get(5).equals("unreadable"));
        acs.karte = null; acs.sw = 0x9000; bruecke.look(); acs.karte = hex("08A1B2C3"); bruecke.look();
        pruefe("Handy mit wechselnder Nummer wird als ungeeignet gemeldet", zeilen.size() == 7 && zeilen.get(6).equals("changing"));
        leser.remove(acs); bruecke.look();
        pruefe("Leser abgezogen wird gemeldet", zeilen.size() == 8 && zeilen.get(7).equals("reader"));

        acs.karte = hex("04A1B2C3D4E5F6"); leser.add(acs); bruecke.look(); bruecke.look();
        pruefe("liegt beim Anstecken oder Starten schon eine Karte, gilt sie nicht als aufgelegt: " + zeilen.get(zeilen.size() - 1), zeilen.size() == 10 && zeilen.get(9).equals("lying 04A1B2C3D4E5F6"));
        acs.karte = null; bruecke.look(); acs.karte = hex("04A1B2C3D4E5F6"); bruecke.look();
        pruefe("neu aufgelegt zaehlt sie wieder", zeilen.size() == 11 && zeilen.get(10).equals("card 04A1B2C3D4E5F6"));

        // --- der eigene Prozess, mit einem nachgestellten Programm: der echte Kartendienst wird nie gefragt
        List<String> befehl = CardReader.getCommand(Arrays.asList("Leser Eins"));
        pruefe("der Leseprozess bekommt die erlaubten Leser genannt", befehl.contains(CardBridge.class.getName()) && befehl.get(befehl.size() - 1).equals("Leser Eins"));
        BlockingQueue<String> worte = new LinkedBlockingQueue<>();
        CardReader echt = new CardReader(worte::add, Arrays.asList("/bin/sh", "-c", "echo reader Probe; exec cat"));
        echt.start();
        String erstes = worte.poll(15, TimeUnit.SECONDS);
        pruefe("Leseprozess laeuft und meldet: " + erstes, "reader Probe".equals(erstes));
        ProcessHandle kind = echt.getProcess();
        echt.close();
        pruefe("Leseprozess endet mit dem Schliessen", kind.onExit().get(5, TimeUnit.SECONDS) != null);
        worte.clear();
        CardReader fehlt = new CardReader(worte::add, Arrays.asList("/bin/sh", "-c", "echo unavailable"), 50);
        fehlt.start();
        boolean zweimal = "unavailable".equals(worte.poll(5, TimeUnit.SECONDS)) && "unavailable".equals(worte.poll(5, TimeUnit.SECONDS));
        fehlt.close();
        pruefe("fehlt der Kartendienst, wird spaeter wieder nachgesehen", zweimal);

        // --- der Player
        File dir = new File(a[0]);
        File opus = new File(dir, "ton.opus"), flac = new File(dir, "ton.flac"), wav = new File(dir, "ton.wav");
        lib = new CassetteLibraryDataModel(); pm = new CassettePlayerDataModel();
        auf(() -> { main = new MainWindow(lib, pm); Main.wire(main, lib, pm); main.playerWidget.masterGainWidget.slider.setValue(0); });
        deck = main.cards;
        Cassette eins = Cassette.createFromSides(pm, "Eins", Arrays.asList(opus), Arrays.asList(flac));
        Cassette zwei = Cassette.createFromSides(pm, "Zwei", Arrays.asList(wav), new ArrayList<>());
        Cassette drei = Cassette.createFromSides(pm, "Drei", Arrays.asList(opus), Arrays.asList(opus, flac, wav));
        auf(() -> { lib.addCassette(eins); lib.addCassette(zwei); lib.addCassette(drei); });
        eins.getCards().add("01"); zwei.getCards().add("02"); drei.getCards().add("03");
        eins.setCurrentSide(Cassette.Side.B);

        auf(() -> deck.onCard("01"));
        pruefe("Karte aufgelegt: Kassette spielt, Seite A von vorn", warte(3, () -> spielt(eins, Cassette.Side.A)) && eins.getCurrentFrame() < eins.getTotalFrameCount() / 2);
        auf(() -> { deck.onCard("02"); deck.onCard("03"); deck.onCard("02"); deck.onCard("01"); });
        pruefe("weitere Karten stellen sich an, jede nur einmal: " + main.cardsLabel.getText(), spielt(eins, Cassette.Side.A) && deck.getWaiting().equals(Arrays.asList(zwei, drei)));
        pruefe("was als Naechstes kommt, steht im Fenster", main.cardsLabel.isVisible() && main.cardsLabel.getText().contains("Zwei") && main.cardsLabel.getText().contains("Drei"));
        ansEnde();
        pruefe("Ende Seite A: wendet, auch wenn das Wenden am Deck aus ist", main.deckSettings.getAutoReverse() == DeckSettings.AutoReverse.OFF && warte(3, () -> spielt(eins, Cassette.Side.B)) && eins.getCurrentFrame() < eins.getTotalFrameCount() / 2);
        ansEnde();
        pruefe("Ende Seite B: die naechste Kassette", warte(3, () -> spielt(zwei, Cassette.Side.A)) && deck.getWaiting().equals(Arrays.asList(drei)));
        auf(() -> main.playerButtonWidget.doClick(Status.STOP));
        pruefe("Stop vergisst die Reihe nicht", warte(2, () -> pm.getStatus() == Status.STOP) && deck.getWaiting().size() == 1);
        Thread.sleep(200);
        auf(() -> main.playerButtonWidget.doClick(Status.PLAY));
        ansEnde();
        pruefe("leere Seite B wird uebersprungen", warte(3, () -> spielt(drei, Cassette.Side.A)) && deck.getWaiting().isEmpty() && !main.cardsLabel.isVisible());
        // Seite A (6 s) ist viel kuerzer als Seite B (18 s): danach kaeme leeres Band
        auf(() -> drei.setCurrentFrame(drei.getCurrentCassetteSide().getFrameAtSeconds(drei.getCurrentCassetteSide().getMusicEndSeconds() + 0.2)));
        pruefe("leeres Band am Ende von Seite A wird nicht abgewartet", warte(3, () -> spielt(drei, Cassette.Side.B)));
        auf(() -> main.deckSettings.setAutoReverse(DeckSettings.AutoReverse.ONCE));
        ansEnde();
        pruefe("nach der letzten Seite B ist Schluss, es wird nicht zurueckgewendet", warte(3, () -> pm.getStatus() == Status.STOP) && drei.getCurrentSide() == Cassette.Side.B);
        auf(() -> main.deckSettings.setAutoReverse(DeckSettings.AutoReverse.OFF));

        Thread.sleep(200);
        auf(() -> deck.onCard("01"));
        pruefe("neue Karte nach dem Ende spielt sofort", warte(3, () -> spielt(eins, Cassette.Side.A)));
        auf(() -> { deck.onCard("02"); main.playerButtonWidget.eject(); });
        pruefe("Auswerfen leert die Reihe", warte(2, () -> main.getSelectedPanel() == CardPanel.LIBRARY) && deck.getWaiting().isEmpty() && !main.cardsLabel.isVisible());
        Thread.sleep(200);

        // von Hand eingelegt: die Karte loest ab
        auf(() -> { lib.setCurrentCassetteIndex(null, 0); main.playerButtonWidget.doClick(Status.PLAY); });
        auf(() -> deck.onCard("03"));
        pruefe("von Hand eingelegte Kassette: die Karte loest sie ab", warte(3, () -> spielt(drei, Cassette.Side.A)) && deck.getWaiting().isEmpty());
        auf(() -> { deck.onCard("02"); main.playerButtonWidget.eject(); }); Thread.sleep(200);
        auf(() -> { lib.setCurrentCassetteIndex(null, 0); main.playerButtonWidget.doClick(Status.PLAY); });
        ansEnde();
        pruefe("von Hand eingelegt und ohne Karte: am Ende der Seite steht das Deck wie bisher", warte(3, () -> pm.getStatus() == Status.STOP) && drin() == eins && eins.getCurrentSide() == Cassette.Side.B == false);
        auf(() -> main.playerButtonWidget.eject()); Thread.sleep(200);

        // eine Karte fuer mehrere Kassetten
        zwei.getCards().add("99"); drei.getCards().add("99");
        auf(() -> deck.onCard("99"));
        pruefe("eine Karte fuer zwei Kassetten: beide der Reihe nach", warte(3, () -> spielt(zwei, Cassette.Side.A)) && deck.getWaiting().equals(Arrays.asList(drei)));
        auf(() -> lib.removeCassette(drei));
        pruefe("geloeschte Kassette verschwindet aus der Reihe", deck.getWaiting().isEmpty());
        auf(() -> main.playerButtonWidget.eject()); Thread.sleep(200);

        // Bearbeiten wird nicht gestoert
        auf(() -> { main.contentEditorWidget.setCassette(eins); main.selectPanel(CardPanel.CONTENT_EDITOR); deck.onCard("01"); });
        pruefe("waehrend eine Kassette bearbeitet wird, tut eine Karte nichts", main.getSelectedPanel() == CardPanel.CONTENT_EDITOR && pm.getStatus() != Status.PLAY);
        auf(() -> main.selectPanel(CardPanel.LIBRARY));

        // unbekannte Karte und Zuordnen
        String[] gefragt = { null };
        auf(() -> { deck.setUnknownCard(k -> gefragt[0] = k); deck.onCard("77"); });
        pruefe("unbekannte Karte: es wird gefragt, nichts spielt", "77".equals(gefragt[0]) && pm.getStatus() != Status.PLAY);
        auf(() -> deck.assign("77", zwei, false));
        auf(() -> deck.assign("77", eins, false));
        pruefe("Karte umgezogen: nur noch eine Kassette hat sie", eins.getCards().contains("77") && !zwei.getCards().contains("77"));
        auf(() -> deck.assign("77", zwei, true));
        pruefe("Karte fuer beide", eins.getCards().contains("77") && zwei.getCards().contains("77"));

        // Speichern und Laden
        File datei = new File(System.getProperty("user.home"), ".cassettelibrary.json");
        pruefe("Zuordnung steht sofort in der Bibliothek", datei.isFile() && new String(Files.readAllBytes(datei.toPath()), StandardCharsets.UTF_8).contains("\"cards\""));
        Files.write(datei.toPath(), new String(Files.readAllBytes(datei.toPath()), StandardCharsets.UTF_8).replaceFirst("\"77\"", "1234").getBytes(StandardCharsets.UTF_8));
        CassetteLibraryDataModel verdreht = new CassetteLibraryDataModel(); CassetteLibrarySerialization.open(pm, verdreht);
        pruefe("eine von Hand verdrehte Karte haelt das Regal nicht auf", verdreht.getCassettes().length == 2);
        CassetteLibrarySerialization.save(lib);
        CassetteLibraryDataModel neu = new CassetteLibraryDataModel();
        CassetteLibrarySerialization.open(pm, neu);
        pruefe("nach dem Laden sind die Karten wieder da: " + neu.getCassettes()[0].getCards(), neu.getCassettes().length == 2 && neu.getCassettes()[0].getCards().equals(eins.getCards()) && neu.getCassettes()[1].getCards().equals(zwei.getCards()));

        // der Leser wird einmal bestaetigt
        auf(() -> deck.onLine("found Mein Leser\tAnderes Geraet"));
        pruefe("unbekannte Leser stehen zur Wahl: " + deck.getFoundReaders(), deck.getFoundReaders().equals(Arrays.asList("Mein Leser", "Anderes Geraet")) && deck.getReaderName() == null);
        auf(() -> deck.allowReader("Mein Leser"));
        pruefe("bestaetigt und gemerkt", CardDeck.getAllowedReaders().equals(Arrays.asList("Mein Leser")));
        auf(() -> deck.onLine("unavailable"));
        boolean weg = !deck.isAvailable();
        auf(() -> deck.onLine("reader Mein Leser"));
        pruefe("der Kartendienst ist wieder da", weg && deck.isAvailable() && "Mein Leser".equals(deck.getReaderName()) && deck.getFoundReaders().isEmpty());
        auf(() -> { deck.onLine("lying 01"); });
        pruefe("eine schon liegende Karte startet nichts", pm.getStatus() != Status.PLAY);
        String[] gehoert = { null };
        auf(() -> { deck.setListener(z -> gehoert[0] = z); deck.onLine("lying 99"); deck.setListener(null); });
        pruefe("im Fenster zum Zuordnen zaehlt sie", "card 99".equals(gehoert[0]));

        // Menue
        javax.swing.JPopupMenu[] m = { null };
        auf(() -> m[0] = Main.createCassetteMenu(main, lib, pm, eins));
        boolean punkt = false; for (java.awt.Component k : m[0].getComponents()) punkt |= "NFC card...".equals(k.getName());
        pruefe("Menue der Kassette bietet die NFC-Karte an", punkt);
        pruefe("Uebersetzungen vollstaendig", PruefstandMenue.deutsch("NFC card...", "Lay a card on the reader and this cassette plays.", "Next: %s", "Use this reader: %s", "Found a device that could be your card reader. The player leaves it alone until you say that it is yours."));

        System.out.println("Ergebnis: " + ok + " ok, " + fehler + " Fehler");
        System.exit(fehler == 0 ? 0 : 1);
    }
}
