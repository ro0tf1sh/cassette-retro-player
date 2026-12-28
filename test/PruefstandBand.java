import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.*;
import java.util.*;
import javax.imageio.ImageIO;

import iamd.cassetteplayer.Cassette;
import iamd.cassetteplayer.Main;
import iamd.cassetteplayer.audio.*;
import iamd.cassetteplayer.model.*;
import iamd.cassetteplayer.model.CassettePlayerDataModel.Status;
import iamd.cassetteplayer.ui.*;

/** Pruefstand Stufe 4: Schalter der Bandmaschine gegen eine ATTRAPPE (nie gegen die echte), Bandsorte, Dolby, Huelle.
 *  Aufruf mit -Djava.awt.headless=true -Dcassette.silent=true -Duser.home=PROBE -Djava.util.prefs.userRoot=PROBE/prefs
 *  -Dcassette.tapemachine=ATTRAPPE -Dcassette.tapemachine.state=ATTRAPPE/laeuft.
 *  Argumente: Attrappenordner, Bildordner, Wiedergabeliste einer Seite A. */
public class PruefstandBand
{
    static int ok = 0, fehler = 0;
    static void pruefe(String was, boolean b) { if (b) ok ++; else fehler ++; System.out.println((b ? "ok     " : "FEHLER ") + was); }
    interface Tun { void tun() throws Exception; }
    static void auf(Tun t) throws Exception { javax.swing.SwingUtilities.invokeAndWait(() -> { try { t.tun(); } catch (Exception e) { throw new RuntimeException(e); } }); }
    static MainWindow main;
    static void ruhe() throws Exception { long ende = System.currentTimeMillis() + 15000; while (main.tapeMachine.getState() == TapeMachine.State.BUSY && System.currentTimeMillis() < ende) Thread.sleep(20); auf(() -> { }); }
    static void male(javax.swing.JComponent p, int w, int h, File ziel) throws Exception
    {
        auf(() -> p.setSize(w, h)); auf(() -> { });
        auf(() -> { BufferedImage b = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB); Graphics2D g = b.createGraphics(); p.paint(g); g.dispose(); ImageIO.write(b, "png", ziel); });
    }
    /** Erst malen (die Tasten entstehen beim Malen, wie im laufenden Programm), dann druecken. */
    static void druecke(String tip) throws Exception { auf(() -> { BufferedImage b = new BufferedImage(960, 132, BufferedImage.TYPE_INT_RGB); main.deckPanel.setSize(960, 132); main.deckPanel.paint(b.createGraphics()); if (!main.deckPanel.press(tip)) throw new IllegalStateException("Taste nicht bedienbar: " + tip); }); }
    static String protokoll(Path dir) throws Exception { Path p = dir.resolve("protokoll"); return Files.exists(p) ? String.join(" ", Files.readAllLines(p)) : ""; }

    public static void main(String[] a) throws Exception
    {
        // Ein Fehler im Pruefstand selbst beendet den Lauf, statt ihn bis zur Zeitgrenze haengen zu lassen
        Thread.setDefaultUncaughtExceptionHandler((faden, fehler) -> { fehler.printStackTrace(); if (faden.getName().equals("main")) Runtime.getRuntime().halt(3); });
        Path dir = Paths.get(a[0]); File bilder = new File(a[1]); bilder.mkdirs();
        Path conf = dir.resolve("einstellung.conf"), sicherung = dir.resolve("einstellung.conf.vor-player");
        byte[] original = Files.readAllBytes(conf);

        CassetteLibraryDataModel lib = new CassetteLibraryDataModel();
        CassettePlayerDataModel pm = new CassettePlayerDataModel();
        auf(() -> { main = new MainWindow(lib, pm); Main.wire(main, lib, pm); main.playerWidget.masterGainWidget.slider.setValue(0); });
        TapeMachine band = main.tapeMachine; DeckPanel deck = main.deckPanel;
        pruefe("Attrappe gefunden: " + band.getFolder(), dir.toFile().equals(band.getFolder()) && band.getState() == TapeMachine.State.OFF && band.hasSettings());

        // echte Kassette aus einem Listenpaar (nur lesend), fuer Huelle und Anzeige
        File liste = new File(a[2]);
        List<String> aus = new ArrayList<>();
        Cassette c = Cassette.createFromSides(pm, AudioFormats.getCassetteName(liste), AudioFormats.readPlaylist(liste, aus), AudioFormats.readPlaylist(AudioFormats.getOtherSide(liste), aus));
        auf(() -> { lib.addCassette(c); lib.setCurrentCassetteIndex(null, 0); c.setCurrentFrame(c.getCassetteSide(Cassette.Side.A).getTrackStartFrame(2) + 400); });
        pruefe("Kassette aus Listenpaar: " + c.getCassetteSide(Cassette.Side.A).getHeaderLine() + ", A " + c.getCassetteSide(Cassette.Side.A).getAudioPlayersWithNoNoise().size() + " Titel, B "
                + c.getCassetteSide(Cassette.Side.B).getAudioPlayersWithNoNoise().size() + " Titel, ausgelassen " + aus.size(), aus.isEmpty() && c.getCassetteSide(Cassette.Side.A).getAudioPlayersWithNoNoise().size() > 3);
        male(deck, 960, 132, new File(bilder, "band-0-aus.png"));

        // Band an
        druecke("Tape machine off");
        ruhe();
        pruefe("Band an: band-an gerufen, Zustand ON (" + protokoll(dir) + ")", protokoll(dir).equals("an") && band.getState() == TapeMachine.State.ON && band.getLastError() == null);
        pruefe("Einstellungsdatei beim Schalten unberuehrt", Arrays.equals(original, Files.readAllBytes(conf)) && !Files.exists(sicherung));
        male(deck, 960, 132, new File(bilder, "band-1-an.png"));

        // Bandsorte II bei laufendem Band: aus, schreiben, an
        druecke("Tape type II");
        ruhe();
        Map<String, String> w = TapeMachine.read(conf.toFile());
        pruefe("Sorte II: aus und wieder an (" + protokoll(dir) + "), Zustand ON", protokoll(dir).equals("an aus an") && band.getState() == TapeMachine.State.ON);
        pruefe("Sorte II: Tape Type " + w.get("Tape Type") + ", Saturation " + w.get("Saturation") + ", Lowpass " + w.get("Lowpass Frequency") + ", Noise Amount " + w.get("Noise Amount") + ", Noise Enabled " + w.get("Noise Enabled"),
                "1".equals(w.get("Tape Type")) && "22".equals(w.get("Saturation")) && "16000".equals(w.get("Lowpass Frequency")) && "5".equals(w.get("Noise Amount")) && "0".equals(w.get("Noise Enabled")));
        pruefe("Sorte II: eigene Einstellung gesichert", Files.exists(sicherung) && Arrays.equals(original, Files.readAllBytes(sicherung)));
        // alles ausser den fuenf Werten bleibt Zeile fuer Zeile gleich, Kommentare bleiben in ihrer Spalte
        List<String> vor = Arrays.asList(new String(original, "UTF-8").split("\n", -1)), nach = Files.readAllLines(conf);
        int geaendert = 0; boolean spalten = true;
        for (int i = 0; i < Math.min(vor.size(), nach.size()); i ++) if (!vor.get(i).equals(nach.get(i))) { geaendert ++; spalten &= vor.get(i).indexOf('#') == nach.get(i).indexOf('#'); }
        pruefe("Sorte II: " + geaendert + " Zeilen geaendert, Kommentare in ihrer Spalte, Wow und Flutter unberuehrt", geaendert >= 1 && geaendert <= 5 && spalten && "7".equals(w.get("Wow")) && "3".equals(w.get("Flutter")));

        // Dolby aus: Rauschen an
        druecke("Noise reduction");
        ruhe();
        pruefe("Dolby aus: Noise Enabled " + TapeMachine.read(conf.toFile()).get("Noise Enabled") + " (" + protokoll(dir) + ")", "1".equals(TapeMachine.read(conf.toFile()).get("Noise Enabled")) && protokoll(dir).equals("an aus an aus an"));
        male(deck, 960, 132, new File(bilder, "band-2-sorte.png"));

        // Band aus, Sorte IV bei ausgeschaltetem Band: nur die Datei, kein Kommando
        druecke("Tape machine on");
        ruhe();
        String p1 = protokoll(dir);
        druecke("Tape type IV");
        ruhe();
        pruefe("Sorte IV bei Band aus: kein Kommando, Tape Type " + TapeMachine.read(conf.toFile()).get("Tape Type"), protokoll(dir).equals(p1) && p1.endsWith("aus") && "2".equals(TapeMachine.read(conf.toFile()).get("Tape Type")) && band.getState() == TapeMachine.State.OFF);
        pruefe("Sicherung weiter die eigene Einstellung", Arrays.equals(original, Files.readAllBytes(sicherung)));

        // TUBE macht der Player selbst: Band aus, eigene Einstellung zurueck in die Datei, eingebauter Klang an
        druecke("Tape machine off");
        ruhe();
        pruefe("vor TUBE: Band an, eingebauter Klang aus", band.getState() == TapeMachine.State.ON && !iamd.cassetteplayer.audio.TapeStage.isOn());
        String p2 = protokoll(dir);
        druecke("Tube: only the warmth");
        ruhe();
        pruefe("TUBE bei laufendem Band: genau ein band-aus (" + protokoll(dir).substring(p2.length()).trim() + "), Zustand OFF", protokoll(dir).equals(p2 + " aus") && band.getState() == TapeMachine.State.OFF && band.getLastError() == null);
        pruefe("TUBE: Einstellungsdatei wieder Byte fuer Byte die eigene", Arrays.equals(original, Files.readAllBytes(conf)));
        pruefe("TUBE: eingebauter Klang an, Sorte " + iamd.cassetteplayer.audio.TapeStage.getTape(), iamd.cassetteplayer.audio.TapeStage.isOn() && iamd.cassetteplayer.audio.TapeStage.getTape() == iamd.cassetteplayer.audio.TapeStage.Tape.TUBE);
        boolean dolbyBeiTube = false, tasteAn = false; auf(() -> { BufferedImage b = new BufferedImage(960, 132, BufferedImage.TYPE_INT_RGB); deck.paint(b.createGraphics()); });
        for (String t : deck.getKeyTips()) { dolbyBeiTube |= t.startsWith("(off) Noise reduction"); tasteAn |= t.startsWith("Tube on"); }
        pruefe("TUBE: Dolby-Taste ohne Funktion, Taste TAPE MACHINE zeigt die Roehre als an", dolbyBeiTube && tasteAn);
        male(deck, 960, 132, new File(bilder, "band-2-tube.png"));
        druecke("Tube on");
        ruhe();
        pruefe("TUBE aus: eingebauter Klang aus, kein Kommando, Band bleibt aus", !iamd.cassetteplayer.audio.TapeStage.isOn() && protokoll(dir).equals(p2 + " aus") && band.getState() == TapeMachine.State.OFF);
        druecke("Tube off");
        ruhe();
        pruefe("TUBE wieder an: eingebauter Klang an, kein Kommando", iamd.cassetteplayer.audio.TapeStage.isOn() && protokoll(dir).equals(p2 + " aus"));
        druecke("Tape type IV");
        ruhe();
        Map<String, String> zur = TapeMachine.read(conf.toFile());
        pruefe("von TUBE auf IV: genau ein band-an, Zustand ON, eingebauter Klang aus, Tape Type " + zur.get("Tape Type") + ", Wow " + zur.get("Wow"),
                protokoll(dir).equals(p2 + " aus an") && band.getState() == TapeMachine.State.ON && !iamd.cassetteplayer.audio.TapeStage.isOn() && "2".equals(zur.get("Tape Type")) && "7".equals(zur.get("Wow")));
        pruefe("von TUBE auf IV: Sicherung die eigene Einstellung", Arrays.equals(original, Files.readAllBytes(sicherung)));
        // bei ausgeschaltetem Band: TUBE bleibt aus, und der Rueckweg schaltet nichts ein
        druecke("Tape machine on");
        ruhe();
        String p3 = protokoll(dir);
        druecke("Tube: only the warmth");
        ruhe();
        pruefe("TUBE bei Band aus: kein Kommando, eingebauter Klang aus, Datei die eigene", protokoll(dir).equals(p3) && !iamd.cassetteplayer.audio.TapeStage.isOn() && Arrays.equals(original, Files.readAllBytes(conf)));
        druecke("Tape type IV");
        ruhe();
        pruefe("von stummer TUBE auf IV: kein Kommando, Band bleibt aus, Tape Type " + TapeMachine.read(conf.toFile()).get("Tape Type"), protokoll(dir).equals(p3) && band.getState() == TapeMachine.State.OFF && "2".equals(TapeMachine.read(conf.toFile()).get("Tape Type")));
        // laeuft das Band trotz TUBE (anderswo eingeschaltet), schweigt der eingebaute Klang: nie zwei Baender
        druecke("Tube: only the warmth");
        ruhe();
        druecke("Tube off");
        ruhe();
        Files.write(dir.resolve("laeuft"), new byte[0]);
        auf(() -> Main.applyTapeStage(main));
        pruefe("TUBE, Band laeuft von aussen: eingebauter Klang schweigt", band.getState() == TapeMachine.State.ON && !iamd.cassetteplayer.audio.TapeStage.isOn());
        Files.delete(dir.resolve("laeuft"));
        auf(() -> Main.applyTapeStage(main));
        pruefe("TUBE, Band wieder aus: eingebauter Klang an", iamd.cassetteplayer.audio.TapeStage.isOn());
        druecke("Tube on");
        ruhe();

        // zurueck auf CONF: Datei wieder wie vorher, Byte fuer Byte
        druecke("Tape: the sound as");
        ruhe();
        pruefe("CONF: Einstellungsdatei wieder Byte fuer Byte wie vorher", Arrays.equals(original, Files.readAllBytes(conf)));
        boolean dolbyAus = false; for (String t : deck.getKeyTips()) dolbyAus |= t.startsWith("(off) Noise reduction");
        auf(() -> { BufferedImage b = new BufferedImage(960, 132, BufferedImage.TYPE_INT_RGB); deck.paint(b.createGraphics()); });
        for (String t : deck.getKeyTips()) dolbyAus |= t.startsWith("(off) Noise reduction");
        pruefe("CONF: Dolby-Taste ohne Funktion", dolbyAus);
        pruefe("Schalterstellungen gemerkt", new DeckSettings().getTapeType() == DeckSettings.TapeType.CONF && !new DeckSettings().isDolby());

        // band-an scheitert: Fehler sichtbar, Zustand OFF
        Files.write(dir.resolve("kaputt"), new byte[0]);
        druecke("Tape machine off");
        ruhe();
        pruefe("band-an scheitert: Zustand OFF, Fehler gemeldet (" + band.getLastError() + ")", band.getState() == TapeMachine.State.OFF && band.getLastError() != null);
        male(deck, 960, 132, new File(bilder, "band-3-fehler.png"));
        Files.delete(dir.resolve("kaputt"));

        // Huelle
        druecke("The case of the cassette");
        pruefe("Huelle: Taste zeigt sie", main.playerWidget.isCaseShown());
        male(main.playerWidget, 1100, 620, new File(bilder, "huelle.png"));
        male(main.playerWidget, 640, 420, new File(bilder, "huelle-klein.png"));
        auf(() -> main.playerButtonWidget.eject());
        pruefe("Huelle: Auswerfen legt sie weg", !main.playerWidget.isCaseShown() && pm.getStatus() == Status.MENU);

        // ohne Bandmaschine
        System.setProperty("cassette.tapemachine", dir.resolve("gibtsnicht").toString());
        TapeMachine keine = TapeMachine.locate();
        pruefe("ohne Bandmaschine: Zustand MISSING, Schalten tut nichts", keine.getState() == TapeMachine.State.MISSING && !keine.hasSettings());
        keine.switchTo(true, null);
        pruefe("ohne Bandmaschine: weiter MISSING", keine.getState() == TapeMachine.State.MISSING);

        System.out.println("Ergebnis: " + ok + " ok, " + fehler + " Fehler");
        System.exit(fehler == 0 ? 0 : 1);
    }
}
