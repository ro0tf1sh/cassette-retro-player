import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import javax.imageio.ImageIO;

import iamd.cassetteplayer.Cassette;
import iamd.cassetteplayer.Main;
import iamd.cassetteplayer.model.*;
import iamd.cassetteplayer.model.CassettePlayerDataModel.Status;
import iamd.cassetteplayer.ui.*;

/** Pruefstand "Dein Jahr auf Band": der Hoerzaehler, das Zusammenzaehlen eines Jahres, das Fenster und das Deck, das mitschreibt.
 *  Arbeitet nur im eigenen Probe-Heim. Argumente: Ordner mit den Testtoenen, Bildordner. */
public class PruefstandJahr
{
    static int ok = 0, fehler = 0;
    static void pruefe(String was, boolean b) { if (b) ok ++; else fehler ++; System.out.println((b ? "ok     " : "FEHLER ") + was); }
    interface Tun { void tun() throws Exception; }
    interface Frage { boolean gilt() throws Exception; }
    static void auf(Tun t) throws Exception { javax.swing.SwingUtilities.invokeAndWait(() -> { try { t.tun(); } catch (Exception e) { throw new RuntimeException(e); } }); }
    static boolean warte(double sekunden, Frage f) throws Exception { long ende = System.nanoTime() + (long) (sekunden * 1e9); while (System.nanoTime() < ende) { if (f.gilt()) return true; Thread.sleep(50); } return f.gilt(); }
    static void layout(java.awt.Container c) { c.doLayout(); for (java.awt.Component k : c.getComponents()) if (k instanceof java.awt.Container) layout((java.awt.Container) k); }
    static void male(javax.swing.JComponent p, int w, int h, File ziel) throws Exception
    {
        auf(() -> { p.setSize(w, h); layout(p); });
        auf(() -> { BufferedImage b = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB); Graphics2D g = b.createGraphics(); p.paint(g); g.dispose(); ImageIO.write(b, "png", ziel); });
    }

    // eine Uhr zum Stellen: Sekunden seit Beginn
    static double uhr = 0;
    static final long BEGINN = ZonedDateTime.of(2026, 3, 10, 12, 0, 0, 0, ZoneId.of("Europe/Berlin")).toInstant().toEpochMilli();
    /** Laesst einen Titel so viele Sekunden laufen, in Schritten wie der Player (250 ms). */
    static void spiele(PlayLog log, String kassette, String seite, File datei, String kuenstler, String titel, double laenge, double sekunden)
    {
        log.tick(true, kassette, seite, datei, kuenstler, titel, laenge, (long) (uhr * 1e9), BEGINN + (long) (uhr * 1000));
        for (double t = 0.25; t <= sekunden + 1e-9; t += 0.25) { uhr += 0.25; log.tick(true, kassette, seite, datei, kuenstler, titel, laenge, (long) (uhr * 1e9), BEGINN + (long) (uhr * 1000)); }
    }
    static void ruhe(PlayLog log, double sekunden) { uhr += sekunden; log.tick(false, "", "", null, "", "", 0, (long) (uhr * 1e9), BEGINN + (long) (uhr * 1000)); }
    static List<String> zeilen(File f) throws Exception { return f.isFile() ? Files.readAllLines(f.toPath(), StandardCharsets.UTF_8) : new ArrayList<>(); }
    static PlayLog.Entry eintrag(ZonedDateTime wann, double sekunden, String kassette, String pfad, String kuenstler, String titel)
    {
        PlayLog.Entry e = new PlayLog.Entry(); e.time = wann.toInstant().toEpochMilli(); e.seconds = sekunden; e.cassette = kassette; e.side = "A"; e.path = pfad; e.artist = kuenstler; e.title = titel; return e;
    }
    static String zeile(PlayLog.Entry e) { return e.time + "\t" + Math.round(e.seconds) + "\t" + e.cassette + "\t" + e.side + "\t" + e.path + "\t" + e.artist + "\t" + e.title; }

    public static void main(String[] a) throws Exception
    {
        Thread.setDefaultUncaughtExceptionHandler((faden, fehlerfall) -> { fehlerfall.printStackTrace(); if (faden.getName().equals("main")) Runtime.getRuntime().halt(3); });
        File dir = new File(a[0]), bilder = new File(a[1]); bilder.mkdirs();
        File heim = new File(System.getProperty("user.home"));
        ZoneId berlin = ZoneId.of("Europe/Berlin");

        // --- der Zaehler, mit gestellter Uhr
        File ablage = new File(heim, "zaehler.tsv"); PlayLog log = new PlayLog(ablage);
        File eins = new File("/musik/Eins.flac"), zwei = new File("/musik/Zwei.mp3"), kurz = new File("/musik/Kurz.ogg");
        pruefe("Zaehlen ist von Haus aus an, die Ablage liegt im Heimatordner (" + PlayLog.getDefaultStore().getName() + ")", PlayLog.isEnabled() && PlayLog.getDefaultStore().getParentFile().equals(heim));
        spiele(log, "Kassette 1", "A", eins, "Wer", "Lied Eins", 300, 40);
        pruefe("solange der Titel laeuft, steht nichts in der Datei", zeilen(ablage).isEmpty());
        spiele(log, "Kassette 1", "A", zwei, "", "", 300, 10);
        List<PlayLog.Entry> l = PlayLog.read(ablage);
        pruefe("40 s gehoert, dann der naechste Titel: eine Zeile mit 40 s (" + (l.isEmpty() ? "keine" : l.get(0).seconds + " s, " + l.get(0).cassette + ", " + l.get(0).side + ", " + l.get(0).artist + ", " + l.get(0).title) + ")",
                l.size() == 1 && l.get(0).seconds == 40 && l.get(0).cassette.equals("Kassette 1") && l.get(0).side.equals("A") && l.get(0).path.equals(eins.getPath()) && l.get(0).artist.equals("Wer") && l.get(0).title.equals("Lied Eins") && l.get(0).time == BEGINN + 40000);
        spiele(log, "Kassette 1", "A", kurz, "", "Kurz", 8, 5);
        pruefe("10 s von einem langen Titel zaehlen nicht", PlayLog.read(ablage).size() == 1);
        spiele(log, "Kassette 1", "B", eins, "Wer", "Lied Eins", 300, 20);
        l = PlayLog.read(ablage);
        pruefe("5 s von einem Titel, der 8 s lang ist, zaehlen (mehr als die Haelfte)", l.size() == 2 && l.get(1).path.equals(kurz.getPath()) && l.get(1).seconds == 5);
        ruhe(log, 300);
        spiele(log, "Kassette 1", "B", eins, "Wer", "Lied Eins", 300, 20);
        log.flush(); l = PlayLog.read(ablage);
        pruefe("Pause von 5 Minuten mitten im Titel: ein Eintrag mit 20 + 20 s (" + l.get(l.size() - 1).seconds + ")", l.size() == 3 && l.get(2).seconds == 40 && l.get(2).side.equals("B"));
        spiele(log, "Kassette 2", "A", zwei, "", "", 200, 35);
        ruhe(log, 601); ruhe(log, 1);
        pruefe("zehn Minuten liegen gelassen: der Titel ist aufgeschrieben, ohne dass ein neuer kam", PlayLog.read(ablage).size() == 4);
        spiele(log, "Kassette 2", "A", zwei, "", "", 200, 35); log.flush(); l = PlayLog.read(ablage);
        pruefe("danach derselbe Titel noch einmal: ein zweiter Eintrag", l.size() == 5 && l.get(4).path.equals(zwei.getPath()) && l.get(4).seconds == 35);
        // der Rechner schlaeft mitten im Titel eine Stunde
        spiele(log, "Kassette 2", "A", eins, "", "", 300, 30); uhr += 3600; spiele(log, "Kassette 2", "A", eins, "", "", 300, 5); log.flush(); l = PlayLog.read(ablage);
        pruefe("eine Stunde Schlaf des Rechners mitten im Titel zaehlt hoechstens 2 s (" + l.get(l.size() - 1).seconds + " s statt 3635)", l.size() == 6 && l.get(5).seconds >= 35 && l.get(5).seconds <= 37);
        log.flush(); log.flush();
        pruefe("zweimal abschliessen schreibt nichts doppelt", PlayLog.read(ablage).size() == 6);
        spiele(log, "Mit\tTab\nund Zeile", "A", new File("/musik/Tab.flac"), " Wer\r\n", "Ti\ttel", 100, 31); log.flush(); l = PlayLog.read(ablage);
        pruefe("Tabulator und Zeilenumbruch in Namen zerlegen die Zeile nicht (" + l.get(l.size() - 1).cassette + " | " + l.get(l.size() - 1).artist + " | " + l.get(l.size() - 1).title + ")",
                l.size() == 7 && zeilen(ablage).size() == 7 && l.get(6).cassette.equals("Mit Tab und Zeile") && l.get(6).artist.equals("Wer") && l.get(6).title.equals("Ti tel"));
        spiele(log, "Kassette 1", "A", null, "", "", 0, 60); log.flush();
        pruefe("Leerband (kein Titel unter dem Kopf) zaehlt nicht", PlayLog.read(ablage).size() == 7);
        PlayLog.setEnabled(false);
        spiele(log, "Kassette 1", "A", eins, "", "", 300, 60); log.flush();
        pruefe("Zaehlen aus: nichts wird aufgeschrieben", !PlayLog.isEnabled() && PlayLog.read(ablage).size() == 7);
        spiele(log, "Kassette 1", "A", eins, "", "", 300, 20); PlayLog.setEnabled(true); spiele(log, "Kassette 1", "A", eins, "", "", 300, 31); log.flush(); l = PlayLog.read(ablage);
        pruefe("wieder an: gezaehlt wird erst ab dann (" + l.get(l.size() - 1).seconds + " s)", l.size() == 8 && l.get(7).seconds == 31);
        // eine Ablage, die sich nicht schreiben laesst
        PlayLog taub = new PlayLog(new File(heim, "gibt/es/nicht/zaehler.tsv")); boolean ruhig = true;
        try { spiele(taub, "K", "A", eins, "", "", 300, 40); taub.flush(); spiele(taub, "K", "A", zwei, "", "", 300, 40); taub.flush(); } catch (Throwable t) { ruhig = false; }
        pruefe("Ablage nicht schreibbar: der Player laeuft weiter", ruhig);
        // Muell in der Datei
        Files.write(ablage.toPath(), ("\n\nkein Eintrag\nabc\t12\tK\tA\t/x\t\t\n" + (BEGINN + 5) + "\tviel\tK\tA\t/x\t\t\n" + (BEGINN + 5) + "\t-3\tK\tA\t/x\t\t\n" + (BEGINN + 5) + "\t33\tK\tA\t\t\t\n").getBytes(StandardCharsets.UTF_8), StandardOpenOption.APPEND);
        Files.write(ablage.toPath(), new byte[] { 0, (byte) 0xff, (byte) 0xfe, 9, 9, 10 }, StandardOpenOption.APPEND);
        Files.write(ablage.toPath(), ((BEGINN + 9000) + "\t33\tK\tA\t/musik/Nach dem Muell.flac\t\t\tspaeteres Feld\n").getBytes(StandardCharsets.UTF_8), StandardOpenOption.APPEND);
        l = PlayLog.read(ablage);
        pruefe("unlesbare Zeilen in der Datei werden uebergangen, die brauchbaren bleiben (" + l.size() + ")", l.size() == 9 && new File(l.get(8).path).getName().equals("Nach dem Muell.flac"));
        pruefe("eine Ablage, die es nicht gibt, ist leer und kein Fehler", PlayLog.read(new File(heim, "fehlt.tsv")).isEmpty() && PlayLog.read(null).isEmpty());

        // --- ein Jahr zusammenzaehlen
        List<PlayLog.Entry> j = new ArrayList<>();
        j.add(eintrag(ZonedDateTime.of(2026, 1, 5, 20, 0, 0, 0, berlin), 200, "Rot", "/m/a.flac", "Anna", "Alpha"));
        j.add(eintrag(ZonedDateTime.of(2026, 1, 5, 21, 0, 0, 0, berlin), 200, "Rot", "/m/a.flac", "Anna", "Alpha"));
        j.add(eintrag(ZonedDateTime.of(2026, 2, 1, 9, 0, 0, 0, berlin), 200, "Blau", "/m/a.flac", "Anna", "Alpha neu"));
        j.add(eintrag(ZonedDateTime.of(2026, 2, 2, 9, 0, 0, 0, berlin), 1000, "Blau", "/m/b.mp3", "", ""));
        j.add(eintrag(ZonedDateTime.of(2026, 7, 9, 9, 0, 0, 0, berlin), 500, "Blau", "/m/b.mp3", "", ""));
        j.add(eintrag(ZonedDateTime.of(2026, 7, 9, 10, 0, 0, 0, berlin), 90, "", "/m/c.ogg", "", "Nur Titel"));
        j.add(eintrag(ZonedDateTime.of(2025, 12, 31, 23, 59, 0, 0, berlin), 60, "Alt", "/m/alt.ogg", "", "Silvester"));
        j.add(eintrag(ZonedDateTime.of(2027, 1, 1, 0, 0, 30, 0, berlin), 70, "Neu", "/m/neu.ogg", "", "Neujahr"));
        PlayLog.Year y = PlayLog.summarize(j, 2026, berlin);
        pruefe(String.format("2026: %.0f s, %d Titel, %d Tage", y.seconds, y.plays, y.days), y.seconds == 2190 && y.plays == 6 && y.days == 4);
        pruefe("2026 nach Monaten: Januar 400, Februar 1200, Juli 590, sonst nichts", y.months[0] == 400 && y.months[1] == 1200 && y.months[6] == 590 && Arrays.stream(y.months).sum() == 2190);
        pruefe("Titel nach Haeufigkeit: " + y.tracks.get(0).plays + " x " + y.tracks.get(0).label + ", " + y.tracks.get(1).plays + " x " + y.tracks.get(1).label + ", " + y.tracks.get(2).plays + " x " + y.tracks.get(2).label,
                y.tracks.size() == 3 && y.tracks.get(0).label.equals("Anna \u2013 Alpha neu") && y.tracks.get(0).plays == 3 && y.tracks.get(0).seconds == 600 && y.tracks.get(1).label.equals("b") && y.tracks.get(1).plays == 2 && y.tracks.get(2).label.equals("Nur Titel")
                        && y.tracks.get(0).file.equals(new File("/m/a.flac")));
        pruefe("Kassetten nach Dauer: " + y.cassettes.get(0).label + " " + y.cassettes.get(0).seconds + ", " + y.cassettes.get(1).label + " " + y.cassettes.get(1).seconds + "; ein Titel ohne Kassette zaehlt bei keiner",
                y.cassettes.size() == 2 && y.cassettes.get(0).label.equals("Blau") && y.cassettes.get(0).seconds == 1700 && y.cassettes.get(1).label.equals("Rot") && y.cassettes.get(1).seconds == 400);
        pruefe("Jahre: " + PlayLog.getYears(j, berlin) + ", Silvester 23:59 gehoert zu 2025, Neujahr 0:00 zu 2027", PlayLog.getYears(j, berlin).equals(new TreeSet<>(Arrays.asList(2025, 2026, 2027)))
                && PlayLog.summarize(j, 2025, berlin).plays == 1 && PlayLog.summarize(j, 2027, berlin).plays == 1);
        pruefe("dieselben Eintraege in einer anderen Zeitzone: Neujahr in Berlin ist in New York noch 2026", PlayLog.summarize(j, 2026, ZoneId.of("America/New_York")).plays == 7);
        List<PlayLog.Entry> gleich = new ArrayList<>(); for (String n : new String[] { "c", "a", "b" }) gleich.add(eintrag(ZonedDateTime.of(2026, 5, 1, 9, 0, 0, 0, berlin), 100, "K", "/m/" + n + ".ogg", "", ""));
        List<PlayLog.Entry> gedreht = new ArrayList<>(gleich); Collections.reverse(gedreht);
        pruefe("gleich oft und gleich lang gehoert: die Reihenfolge haengt nicht von der Reihenfolge in der Datei ab", PlayLog.summarize(gleich, 2026, berlin).tracks.get(0).label.equals("a") && PlayLog.summarize(gedreht, 2026, berlin).tracks.get(0).label.equals("a"));
        PlayLog.Year leer = PlayLog.summarize(j, 2020, berlin);
        pruefe("ein Jahr ohne Eintraege: alles null", leer.plays == 0 && leer.seconds == 0 && leer.days == 0 && leer.tracks.isEmpty() && leer.cassettes.isEmpty());
        pruefe("Zeiten: " + YearPanel.getTime(59) + ", " + YearPanel.getTime(3599) + ", " + YearPanel.getTime(7500) + ", " + YearPanel.getTime(360000), YearPanel.getTime(59).equals("1 min") && YearPanel.getTime(3599).equals("1 h 00 min") && YearPanel.getTime(7500).equals("2 h 05 min") && YearPanel.getTime(360000).equals("100 h 00 min"));

        // --- das Fenster
        File jahrAblage = new File(heim, "jahr.tsv"); List<String> zl = new ArrayList<>(); for (PlayLog.Entry e : j) zl.add(zeile(e));
        for (int i = 0; i < 40; i ++) zl.add(zeile(eintrag(ZonedDateTime.of(2026, 1 + i % 12, 1 + i % 28, 18, 0, 0, 0, berlin), 60 + 240 * i, "Kassette mit einem sehr langen Namen, der nicht in die Zeile passt " + i, "/m/viele/" + i + ".opus", "Kuenstler " + i, "Ein Titel mit einem langen Namen " + i)));
        Files.write(jahrAblage.toPath(), zl, StandardCharsets.UTF_8);
        List<List<File>> uebergeben = new ArrayList<>(); int[] jahrGerufen = { 0 }; boolean[] zu = { false };
        YearPanel[] f = { null };
        auf(() -> f[0] = new YearPanel(() -> PlayLog.read(jahrAblage), berlin, 2026, (jahr, titel) -> { jahrGerufen[0] = jahr; uebergeben.add(titel); return true; }, () -> zu[0] = true));
        pruefe("Fenster 2026: " + f[0].getTotalText() + "; " + f[0].getTrackRowCount() + " Titel, " + f[0].getCassetteRowCount() + " Kassetten gelistet",
                f[0].getYear() == 2026 && f[0].getTotalText().contains("46 tracks") && f[0].getTotalText().contains("of music") && f[0].getTrackRowCount() == YearPanel.TRACKS && f[0].getCassetteRowCount() == YearPanel.CASSETTES);
        pruefe("Fenster, erste Zeilen: " + f[0].getTrackRow(0) + " | " + f[0].getCassetteRow(0), f[0].getTrackRow(0).startsWith("3 \u00d7") && f[0].getTrackRow(0).endsWith("Anna \u2013 Alpha neu") && f[0].getCassetteRow(0).contains("h ") && f[0].getCassetteRow(0).endsWith("passt 39"));
        pruefe("Fenster: frueher und spaeter moeglich, Kassette moeglich, Zaehlen angehakt", f[0].canEarlier() && f[0].canLater() && f[0].canMakeCassette() && f[0].isCounting());
        male(f[0], 780, 600, new File(bilder, "jahr-1-2026.png"));
        BufferedImage bild = ImageIO.read(new File(bilder, "jahr-1-2026.png")); int orange = 0, dunkel = 0;
        for (int x = 0; x < bild.getWidth(); x ++) for (int yy = 0; yy < bild.getHeight(); yy ++) { int p = bild.getRGB(x, yy), r = (p >> 16) & 255, g = (p >> 8) & 255, b = p & 255; if (r > 200 && g > 110 && g < 170 && b < 40) orange ++; if (r + g + b < 200) dunkel ++; }
        pruefe("Bild des Fensters: Monatsbalken gemalt (" + orange + " Bildpunkte), Schrift gemalt (" + dunkel + ")", orange > 3000 && dunkel > 3000);
        auf(() -> f[0].pressMakeCassette());
        pruefe("Fenster, Kassette aus den meistgehoerten: Jahr " + jahrGerufen[0] + ", " + (uebergeben.isEmpty() ? 0 : uebergeben.get(0).size()) + " Titel, der meistgehoerte zuerst", jahrGerufen[0] == 2026 && uebergeben.size() == 1 && uebergeben.get(0).size() == YearPanel.TRACKS && uebergeben.get(0).get(0).equals(new File("/m/a.flac")));
        auf(() -> f[0].pressEarlier());
        pruefe("Fenster, ein Jahr frueher: " + f[0].getYear() + ", " + f[0].getTotalText(), f[0].getYear() == 2025 && f[0].getTotalText().contains("1 track,") && f[0].getTrackRowCount() == 1 && !f[0].canEarlier() && f[0].canLater());
        auf(() -> { f[0].pressLater(); f[0].pressLater(); });
        pruefe("Fenster, zwei Jahre spaeter: " + f[0].getYear() + ", weiter geht es nicht", f[0].getYear() == 2027 && !f[0].canLater() && f[0].canEarlier());
        auf(() -> f[0].pressLater());
        pruefe("Fenster: am letzten Jahr bleibt es stehen", f[0].getYear() == 2027);
        auf(() -> f[0].pressCount());
        pruefe("Fenster, Haken weg: Zaehlen ist aus und das Fenster sagt es (" + f[0].getHintText() + ")", !PlayLog.isEnabled() && !f[0].isCounting() && f[0].getHintText().startsWith("Counting is switched off"));
        auf(() -> f[0].pressCount());
        pruefe("Fenster, Haken wieder dran: Zaehlen ist an", PlayLog.isEnabled() && f[0].isCounting());
        YearPanel[] neu = { null };
        auf(() -> neu[0] = new YearPanel(() -> PlayLog.read(new File(heim, "fehlt.tsv")), berlin, 2026, (jahr, titel) -> false, () -> { }));
        pruefe("Fenster ohne Eintraege: " + neu[0].getTotalText() + " / " + neu[0].getHintText(), neu[0].getTotalText().equals("Nothing counted in 2026 yet") && neu[0].getHintText().startsWith("From now on") && !neu[0].canMakeCassette() && !neu[0].canEarlier() && !neu[0].canLater() && neu[0].getTrackRowCount() == 0);
        male(neu[0], 780, 600, new File(bilder, "jahr-2-leer.png"));

        // --- das Deck schreibt mit
        CassetteLibraryDataModel lib = new CassetteLibraryDataModel();
        CassettePlayerDataModel pm = new CassettePlayerDataModel();
        MainWindow[] fenster = { null };
        auf(() -> { fenster[0] = new MainWindow(lib, pm); Main.wire(fenster[0], lib, pm); });
        MainWindow main = fenster[0];
        Cassette c = Cassette.createFromSides(pm, "Jahr Probe", Arrays.asList(new File(dir, "ton.opus"), new File(dir, "ton.flac")), Arrays.asList(new File(dir, "ton.ogg")));
        auf(() -> { lib.addCassette(c); lib.setCurrentCassetteIndex(null, 0); });
        File echt = Main.playLog.getStore();
        pruefe("der Player schreibt in das Probe-Heim (" + echt + ")", echt.getParentFile().equals(heim) && !echt.exists());
        auf(() -> main.playerButtonWidget.doClick(Status.PLAY));
        Thread.sleep(4600);
        auf(() -> main.playerButtonWidget.doClick(Status.STOP));
        Thread.sleep(600);
        Main.playLog.flush(); l = PlayLog.read(echt);
        pruefe("4,6 s vom ersten Titel (6 s lang) gespielt, Stopp: " + (l.isEmpty() ? "kein Eintrag" : l.get(0).seconds + " s, Kassette " + l.get(0).cassette + ", Seite " + l.get(0).side + ", " + new File(l.get(0).path).getName()),
                l.size() == 1 && l.get(0).seconds >= 3 && l.get(0).seconds <= 6 && l.get(0).cassette.equals("Jahr Probe") && l.get(0).side.equals("A") && new File(l.get(0).path).getName().equals("ton.opus") && Math.abs(l.get(0).time - System.currentTimeMillis()) < 20000);
        int vorher = l.size();
        auf(() -> { c.setCurrentFrame(c.getCassetteSide(c.getCurrentSide()).getTrackStartFrame(1)); main.playerButtonWidget.doClick(Status.PLAY); });
        Thread.sleep(1500);
        auf(() -> main.playerButtonWidget.doClick(Status.STOP));
        Main.playLog.flush();
        pruefe("1,5 s vom zweiten Titel angespielt: kein Eintrag", PlayLog.read(echt).size() == vorher);
        auf(() -> main.playerButtonWidget.doClick(Status.FFWD));
        Thread.sleep(1500);
        auf(() -> main.playerButtonWidget.doClick(Status.STOP));
        Main.playLog.flush();
        pruefe("Vorspulen zaehlt nicht", PlayLog.read(echt).size() == vorher);

        // --- die Kassette aus den meistgehoerten
        List<File> weg = new ArrayList<>();
        List<File> wahl = Main.getBestOf(pm, Arrays.asList(new File(dir, "ton.opus"), new File(dir, "gibt es nicht.mp3"), new File(dir, "ton.flac"), new File(dir, "ton.ogg"), new File(dir, "ton.wav"), new File(dir, "ton.mp3")), 9.5, weg);
        pruefe("Beste aus sechs Titeln auf 2 x 9,5 s (jeder gut 6 s): " + wahl.size() + " passen, in der Reihenfolge der Liste; " + weg.size() + " ist verschwunden",
                wahl.size() == 3 && wahl.get(0).getName().equals("ton.opus") && wahl.get(1).getName().equals("ton.flac") && wahl.get(2).getName().equals("ton.ogg") && weg.size() == 1 && weg.get(0).getName().equals("gibt es nicht.mp3"));
        weg.clear();
        pruefe("ein Titel, der laenger ist als eine Seite, bleibt draussen", Main.getBestOf(pm, Arrays.asList(new File(dir, "ton.opus")), 4, weg).isEmpty() && weg.isEmpty());

        System.out.println("Ergebnis: " + ok + " ok, " + fehler + " Fehler");
        System.exit(fehler == 0 ? 0 : 1);
    }
}
