import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.*;
import java.time.LocalDate;
import java.util.*;
import javax.imageio.ImageIO;

import iamd.cassetteplayer.Cassette;
import iamd.cassetteplayer.Main;
import iamd.cassetteplayer.model.*;
import iamd.cassetteplayer.ui.*;

/** Pruefstand Musikordner: Suche im Ordner, Musik auf keiner Kassette, Kassette aus der Auswahl, Mixtape der Woche.
 *  Arbeitet nur in einem eigenen Probeordner. Argumente: Ordner mit den Testtoenen, Bildordner. */
public class PruefstandOrdner
{
    static int ok = 0, fehler = 0;
    static void pruefe(String was, boolean b) { if (b) ok ++; else fehler ++; System.out.println((b ? "ok     " : "FEHLER ") + was); }
    interface Tun { void tun() throws Exception; }
    static void auf(Tun t) throws Exception { javax.swing.SwingUtilities.invokeAndWait(() -> { try { t.tun(); } catch (Exception e) { throw new RuntimeException(e); } }); }
    static void male(javax.swing.JComponent p, int w, int h, File ziel) throws Exception
    {
        auf(() -> { p.setSize(w, h); layout(p); });
        auf(() -> { BufferedImage b = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB); Graphics2D g = b.createGraphics(); p.paint(g); g.dispose(); ImageIO.write(b, "png", ziel); });
    }
    static void layout(java.awt.Container c) { c.doLayout(); for (java.awt.Component k : c.getComponents()) if (k instanceof java.awt.Container) layout((java.awt.Container) k); }
    static List<String> namen(List<File> l) { List<String> n = new ArrayList<>(); for (File f : l) n.add(f.getName()); return n; }

    public static void main(String[] a) throws Exception
    {
        Thread.setDefaultUncaughtExceptionHandler((faden, fehlerfall) -> { fehlerfall.printStackTrace(); if (faden.getName().equals("main")) Runtime.getRuntime().halt(3); });
        Path ton = Paths.get(a[0]); File bilder = new File(a[1]); bilder.mkdirs();
        Path musik = ton.resolveSibling("musik");
        Files.createDirectories(musik.resolve("Alben/Erstes")); Files.createDirectories(musik.resolve("einzeln")); Files.createDirectories(musik.resolve(".versteckt")); Files.createDirectories(musik.resolve("gesperrt"));
        String[][] plan = { { "ton.opus", "Alben/Erstes/01 Anfang.opus" }, { "ton.flac", "Alben/Erstes/02 Mitte.flac" }, { "ton.m4a", "Alben/Erstes/03 Ende.m4a" }, { "ton.ogg", "einzeln/Lied Eins.ogg" },
                { "ton.wav", "einzeln/Lied Zwei.wav" }, { "ton.mp3", "einzeln/lied drei.mp3" }, { "laut.opus", "Oben.opus" }, { "leise.opus", ".versteckt/Geheim.opus" }, { "laut.mp3", "gesperrt/Zu.mp3" } };
        for (String[] p : plan) Files.copy(ton.resolve(p[0]), musik.resolve(p[1]));
        Files.write(musik.resolve("einzeln/Notiz.txt"), "kein Ton".getBytes()); Files.write(musik.resolve("einzeln/kaputt.mp3"), "das ist keine Musik".getBytes());
        Files.createSymbolicLink(musik.resolve("einzeln/Verweis auf Anfang.opus"), musik.resolve("Alben/Erstes/01 Anfang.opus"));
        Files.createSymbolicLink(musik.resolve("Alben/Schleife"), musik);
        boolean gesperrt = musik.resolve("gesperrt").toFile().setReadable(false, false) && !musik.resolve("gesperrt").toFile().canRead();

        CassetteLibraryDataModel lib = new CassetteLibraryDataModel();
        CassettePlayerDataModel pm = new CassettePlayerDataModel();
        MainWindow[] fenster = { null };
        auf(() -> { fenster[0] = new MainWindow(lib, pm); Main.wire(fenster[0], lib, pm); });

        // --- der gemerkte Ordner
        pruefe("ohne Wahl: kein Musikordner", MusicFolder.get() == null && MusicFolder.getStored() == null);
        MusicFolder.set(musik.toFile());
        pruefe("gewaehlt: " + MusicFolder.get(), musik.toFile().equals(MusicFolder.get()));
        MusicFolder.set(new File(musik.toFile(), "gibt es nicht"));
        pruefe("Ordner verschwunden: get() liefert nichts, der gemerkte Pfad bleibt (" + MusicFolder.getStored().getName() + ")", MusicFolder.get() == null && MusicFolder.getStored() != null);
        MusicFolder.set(musik.toFile());

        // --- Suche
        long t0 = System.nanoTime();
        MusicFolder.Scan suche = MusicFolder.scan(musik.toFile(), null);
        double dauer = (System.nanoTime() - t0) / 1e9;
        List<String> gefunden = namen(suche.files);
        System.out.println("       gefunden: " + gefunden + ", nicht lesbar " + suche.unreadable);
        pruefe("Suche: Musikdateien gefunden, Textdatei und versteckter Ordner nicht (" + gefunden.size() + " Dateien in " + String.format("%.2f", dauer) + " s)",
                gefunden.containsAll(Arrays.asList("01 Anfang.opus", "02 Mitte.flac", "03 Ende.m4a", "Lied Eins.ogg", "Lied Zwei.wav", "lied drei.mp3", "Oben.opus", "kaputt.mp3", "Verweis auf Anfang.opus"))
                && !gefunden.contains("Notiz.txt") && !gefunden.contains("Geheim.opus"));
        pruefe("Suche: Schleife aus Verweisen endet, jede Datei einmal (" + gefunden.size() + ")", gefunden.size() == (gesperrt ? 9 : 10) && new HashSet<>(suche.files).size() == gefunden.size() && !suche.truncated && !suche.cancelled);
        pruefe("Suche: gesperrter Ordner und Schleife gezaehlt statt Abbruch (" + suche.unreadable + ")", suche.unreadable >= (gesperrt ? 2 : 1) && (!gesperrt || !gefunden.contains("Zu.mp3")));
        List<File> sortiert = new ArrayList<>(suche.files); sortiert.sort((x, y) -> x.getPath().compareToIgnoreCase(y.getPath()));
        pruefe("Suche: nach Pfad sortiert, Gross- und Kleinschreibung egal", sortiert.equals(suche.files));
        MusicFolder.Scan abbruch = MusicFolder.scan(musik.toFile(), () -> true);
        pruefe("Suche: laesst sich abbrechen", abbruch.cancelled && abbruch.files.isEmpty());
        boolean wirft = false; try { MusicFolder.scan(new File(musik.toFile(), "gibt es nicht"), null); } catch (java.io.IOException e) { wirft = true; }
        MusicFolder.Scan leer = wirft ? null : MusicFolder.scan(new File(musik.toFile(), "gibt es nicht"), null);
        pruefe("Suche in einem Ordner, den es nicht gibt: Fehler oder leer, kein Absturz", wirft || leer.files.isEmpty());

        // --- auf keiner Kassette
        List<File> rest0 = MusicFolder.getNotOnTape(suche.files, lib.getCassettes());
        pruefe("leeres Regal: alles noch auf keiner Kassette, Verweis und Ziel nur einmal (" + rest0.size() + " von " + suche.files.size() + ")", rest0.size() == suche.files.size() - 1);
        pruefe("leeres Regal: kein Vorschlag fuer den Ordner", MusicFolder.suggest(lib.getCassettes()) == null);
        Cassette erste = Cassette.createFromSides(pm, "Erste", Arrays.asList(musik.resolve("Alben/Erstes/01 Anfang.opus").toFile(), musik.resolve("Alben/Erstes/02 Mitte.flac").toFile()), Arrays.asList(musik.resolve("einzeln/Lied Eins.ogg").toFile()));
        auf(() -> lib.addCassette(erste));
        List<File> rest1 = MusicFolder.getNotOnTape(suche.files, lib.getCassettes());
        System.out.println("       auf keiner Kassette: " + namen(rest1));
        pruefe("nach einer Kassette mit 3 Titeln: diese drei fehlen in der Liste, auch der Verweis auf einen davon (" + rest1.size() + ")",
                rest1.size() == rest0.size() - 3 && !namen(rest1).contains("01 Anfang.opus") && !namen(rest1).contains("Verweis auf Anfang.opus") && !namen(rest1).contains("Lied Eins.ogg") && namen(rest1).contains("03 Ende.m4a"));
        File vorschlag = MusicFolder.suggest(lib.getCassettes());
        pruefe("Vorschlag fuer den Ordner aus den Kassetten: " + (vorschlag == null ? null : musik.getParent().relativize(vorschlag.toPath())), musik.toFile().equals(vorschlag));
        pruefe("Titel auf Kassetten, jeder einmal: " + MusicFolder.getFilesOnTape(lib.getCassettes()).size(), MusicFolder.getFilesOnTape(lib.getCassettes()).size() == 3);

        // --- zwei Seiten aus einer Reihe
        pruefe("Teilen 4 gleiche: " + MusicFolder.split(new double[] { 100, 100, 100, 100 }) + ", ein langer vorn: " + MusicFolder.split(new double[] { 300, 10, 10 }) + ", ein langer hinten: " + MusicFolder.split(new double[] { 10, 10, 300 })
                + ", einer: " + MusicFolder.split(new double[] { 10 }) + ", keiner: " + MusicFolder.split(new double[0]) + ", 60/50/40/30: " + MusicFolder.split(new double[] { 60, 50, 40, 30 }),
                MusicFolder.split(new double[] { 100, 100, 100, 100 }) == 2 && MusicFolder.split(new double[] { 300, 10, 10 }) == 1 && MusicFolder.split(new double[] { 10, 10, 300 }) == 2
                && MusicFolder.split(new double[] { 10 }) == 1 && MusicFolder.split(new double[0]) == 0 && MusicFolder.split(new double[] { 60, 50, 40, 30 }) == 2);

        // --- Mixtape, gerechnet ohne Dateien: 300 Kandidaten, jeder vierte viel zu lang
        List<File> kandidaten = new ArrayList<>(); Map<File, Double> laenge = new HashMap<>();
        for (int i = 0; i < 300; i ++) { File f = new File("/nirgends/Titel " + i + ".mp3"); kandidaten.add(f); laenge.put(f, i % 4 == 0 ? 3600.0 : i % 7 == 0 ? 0.0 : 150 + (i * 37) % 240); }
        int[] gelesen = { 0 };
        MusicFolder.Mix m1 = MusicFolder.mix(kandidaten, 202653000L, 2700, f -> { gelesen[0] ++; return laenge.get(f); });
        List<File> umgekehrt = new ArrayList<>(kandidaten); Collections.reverse(umgekehrt);
        MusicFolder.Mix m2 = MusicFolder.mix(umgekehrt, 202653000L, 2700, laenge::get), m3 = MusicFolder.mix(kandidaten, 202653001L, 2700, laenge::get);
        Set<File> alle = new HashSet<>(m1.sideA); alle.addAll(m1.sideB); boolean kurz = true; for (File f : alle) kurz &= laenge.get(f) > 0 && laenge.get(f) <= 2700 * MusicFolder.LONGEST_TRACK;
        pruefe(String.format("Mixtape: Seite A %d Titel %.0f s, Seite B %d Titel %.0f s von je 2700 s, %d Dateien gelesen", m1.sideA.size(), m1.secondsA, m1.sideB.size(), m1.secondsB, m1.examined),
                m1.secondsA <= 2700 && m1.secondsB <= 2700 && m1.secondsA > 2700 - 390 && m1.secondsB > 2700 - 390 && Math.abs(m1.sideA.size() - m1.sideB.size()) <= 3 && m1.examined == gelesen[0] && m1.examined <= 200);
        pruefe("Mixtape: kein Titel doppelt, keiner zu lang, keiner unlesbar", alle.size() == m1.sideA.size() + m1.sideB.size() && kurz);
        pruefe("Mixtape: dieselbe Woche gibt dasselbe Band, egal in welcher Reihenfolge die Musik ankommt", m1.sideA.equals(m2.sideA) && m1.sideB.equals(m2.sideB));
        pruefe("Mixtape: die naechste Ziehung ist ein anderes Band", !m1.sideA.equals(m3.sideA));
        List<File> nurLang = new ArrayList<>(); for (File f : kandidaten) if (laenge.get(f) > 2000 || laenge.get(f) == 0) nurLang.add(f);
        pruefe("Mixtape aus lauter zu langen und unlesbaren Dateien: leer (" + nurLang.size() + " Kandidaten)", MusicFolder.mix(nurLang, 1, 2700, laenge::get).isEmpty());
        // wenig Musik: zwei kurze Seiten statt einer vollen und einer leeren
        List<File> wenig = new ArrayList<>(); for (File x : kandidaten) if (laenge.get(x) > 0 && laenge.get(x) < 1000 && wenig.size() < 8) wenig.add(x);
        MusicFolder.Mix mw = MusicFolder.mix(wenig, 7, 2700, laenge::get); int[] zuletzt = { 0 };
        pruefe(String.format("Mixtape aus 8 Titeln: beide Seiten bekommen Musik, A %d Titel %.0f s, B %d Titel %.0f s", mw.sideA.size(), mw.secondsA, mw.sideB.size(), mw.secondsB),
                mw.sideA.size() + mw.sideB.size() == 8 && Math.abs(mw.secondsA - mw.secondsB) < 400 && mw.sideA.size() >= 3 && mw.sideB.size() >= 3);
        MusicFolder.Mix mp = MusicFolder.mix(kandidaten, 9, 2700, laenge::get, n -> zuletzt[0] = n);
        pruefe("Mixtape meldet den Fortschritt: zuletzt " + zuletzt[0] + " von " + mp.examined + " angesehenen Dateien", zuletzt[0] == mp.examined && mp.examined > 0);
        MusicFolder.Mix m4 = MusicFolder.mix(kandidaten, 202653000L, 2700, laenge::get, null, 4);
        pruefe("Mixtape mit vier Dateien gleichzeitig: dasselbe Band wie nacheinander", m1.sideA.equals(m4.sideA) && m1.sideB.equals(m4.sideB) && m1.examined == m4.examined);
        pruefe("Mixtape ohne Kandidaten: leer", MusicFolder.mix(new ArrayList<>(), 1, 2700, laenge::get).isEmpty());
        pruefe("Mixtape: eine Datei, deren Laenge nicht lesbar ist, bricht nichts ab", !MusicFolder.mix(kandidaten, 5, 2700, f -> { if (f.getName().contains("Titel 3")) throw new IllegalStateException("kaputt"); return laenge.get(f); }).isEmpty());
        LocalDate montag = LocalDate.of(2026, 12, 28), sonntag = LocalDate.of(2027, 1, 3), danach = LocalDate.of(2027, 1, 4);
        pruefe("Name: " + Main.getMixtapeName(montag) + ", am Sonntag darauf " + Main.getMixtapeName(sonntag) + ", am Montag " + Main.getMixtapeName(danach),
                Main.getMixtapeName(montag).equals("Week 53 / 2026") && Main.getMixtapeName(sonntag).equals("Week 53 / 2026") && Main.getMixtapeName(danach).equals("Week 1 / 2027"));
        pruefe("Ziehung: dieselbe Woche derselbe Startwert, andere Woche und andere Ziehung ein anderer", Main.getMixtapeSeed(montag, 0) == Main.getMixtapeSeed(sonntag, 0) && Main.getMixtapeSeed(montag, 0) != Main.getMixtapeSeed(danach, 0) && Main.getMixtapeSeed(montag, 0) != Main.getMixtapeSeed(montag, 1));

        // --- Laenge echter Dateien und Kassette aus einer Auswahl
        double l1 = Main.getSeconds(pm, musik.resolve("Alben/Erstes/03 Ende.m4a").toFile()), l2 = Main.getSeconds(pm, musik.resolve("einzeln/kaputt.mp3").toFile()), l3 = Main.getSeconds(pm, new File("/gibt/es/nicht.mp3"));
        pruefe(String.format("Laenge: echte Datei %.1f s, kaputte %.1f, fehlende %.1f", l1, l2, l3), Math.abs(l1 - 6) < 0.5 && l2 == 0 && l3 == 0);
        List<File> auswahl = Arrays.asList(musik.resolve("Alben/Erstes/03 Ende.m4a").toFile(), musik.resolve("einzeln/kaputt.mp3").toFile(), musik.resolve("einzeln/Lied Zwei.wav").toFile(), musik.resolve("einzeln/lied drei.mp3").toFile(), musik.resolve("Oben.opus").toFile());
        List<File> ausgelassen = new ArrayList<>();
        Cassette zweite = Main.createCassette(pm, "Auswahl", auswahl, ausgelassen);
        pruefe("Kassette aus 5 gewaehlten Dateien: kaputte ausgelassen (" + namen(ausgelassen) + "), Seite A " + zweite.getCassetteSide(Cassette.Side.A).getAudioPlayersWithNoNoise().size() + " Titel, Seite B "
                + zweite.getCassetteSide(Cassette.Side.B).getAudioPlayersWithNoNoise().size() + ", Name " + zweite.getCassetteSide(Cassette.Side.A).getHeaderLine(),
                namen(ausgelassen).equals(Arrays.asList("kaputt.mp3")) && zweite.getCassetteSide(Cassette.Side.A).getAudioPlayersWithNoNoise().size() == 2 && zweite.getCassetteSide(Cassette.Side.B).getAudioPlayersWithNoNoise().size() == 2
                && "Auswahl".equals(zweite.getCassetteSide(Cassette.Side.A).getHeaderLine()));
        List<File> nix = new ArrayList<>();
        pruefe("Kassette aus lauter kaputten Dateien: keine", Main.createCassette(pm, "Nichts", Arrays.asList(musik.resolve("einzeln/kaputt.mp3").toFile()), nix) == null && nix.size() == 1);

        // --- das Fenster
        int[] gerufen = { 0, 0 }; List<List<File>> uebergeben = new ArrayList<>();
        MusicFolderPanel[] feld = { null };
        auf(() -> feld[0] = new MusicFolderPanel(lib::getCassettes, new MusicFolderPanel.Actions()
        {
            @Override public File chooseFolder() { return null; }
            @Override public boolean makeCassette(List<File> files) { gerufen[0] ++; uebergeben.add(files); try { Cassette c = Main.createCassette(pm, "Aus dem Fenster", files, null); if (c != null) lib.addCassette(c); return c != null; } catch (Exception e) { throw new RuntimeException(e); } }
            @Override public boolean mixtape(List<File> candidates) { gerufen[1] ++; uebergeben.add(candidates); return false; }
        }, () -> { }));
        MusicFolderPanel f = feld[0];
        pruefe("Fenster vor der Suche: Tasten fuer Kassette und Mixtape aus", !f.canMakeCassette() && !f.canMixtape());
        auf(() -> f.setResult(musik.toFile(), suche, rest1));
        System.out.println("       Statuszeile: " + f.getStatusText());
        pruefe("Fenster: zeigt " + f.getShownCount() + " Dateien, Ordner " + new File(f.getFolderText()).getName(), f.getShownCount() == rest1.size() && f.getFolderText().equals(musik.toString()) && f.getStatusText().contains(suche.files.size() + " music files") && f.getStatusText().contains(rest1.size() + " of them"));
        pruefe("Fenster: Mixtape moeglich, Kassette erst nach einer Auswahl", f.canMixtape() && !f.canMakeCassette());
        auf(() -> f.setFilter("EINZELN lied"));
        List<String> gefiltert = new ArrayList<>(); for (int i = 0; i < f.getShownCount(); i ++) gefiltert.add(f.getShown(i).getName());
        pruefe("Fenster, Filter \"EINZELN lied\": " + gefiltert, gefiltert.equals(Arrays.asList("lied drei.mp3", "Lied Zwei.wav")) && f.getStatusText().contains("2 fit the filter"));
        male(f, 760, 420, new File(bilder, "ordner-1-filter.png"));
        int vorher = lib.getCassettes().length;
        auf(() -> { f.select(0, 1); });
        pruefe("Fenster: mit Auswahl ist die Taste an", f.canMakeCassette());
        auf(() -> f.pressMakeCassette());
        pruefe("Fenster, Kassette aus der Auswahl: die zwei gewaehlten Dateien uebergeben, Kassette im Regal", gerufen[0] == 1 && namen(uebergeben.get(0)).equals(Arrays.asList("lied drei.mp3", "Lied Zwei.wav")) && lib.getCassettes().length == vorher + 1);
        auf(() -> f.setFilter(""));
        pruefe("Fenster danach: die zwei sind aus der Liste verschwunden (" + f.getShownCount() + ")", f.getShownCount() == rest1.size() - 2);
        auf(() -> f.pressMixtape());
        pruefe("Fenster, Mixtape: bekommt genau die Musik, die auf keiner Kassette liegt (" + uebergeben.get(1).size() + ")", gerufen[1] == 1 && uebergeben.get(1).size() == rest1.size() - 2);
        male(f, 760, 420, new File(bilder, "ordner-2-liste.png"));
        auf(() -> f.setResult(musik.toFile(), new MusicFolder.Scan(), new ArrayList<>()));
        pruefe("Fenster, leerer Ordner: nichts zu zeigen, Tasten aus (" + f.getStatusText() + ")", f.getShownCount() == 0 && !f.canMixtape() && !f.canMakeCassette() && f.getStatusText().startsWith("0 music files"));

        auf(() -> f.mixtapeWhenReady());
        pruefe("Mixtape aus leerem Ordner: sagt warum nichts geschieht (" + f.getStatusText() + ")", f.getStatusText().startsWith("There is no music"));
        auf(() -> f.setResult(musik.toFile(), suche, new ArrayList<>()));
        auf(() -> f.mixtapeWhenReady());
        pruefe("Mixtape ohne uebrige Musik: sagt warum nichts geschieht", f.getStatusText().startsWith("All music of this folder is on your cassettes"));

        // --- der Vorschlag des Mixtapes, mit allen echten Dateien des Ordners und einer Seite von 16 Sekunden (zwei Titel zu 6 s)
        List<File> echte = suche.files;
        MixtapePanel[] vor = { null }; boolean[] zu = { false };
        auf(() -> vor[0] = new MixtapePanel("Week 53 / 2026", (zug, fortschritt) -> MusicFolder.mix(echte, Main.getMixtapeSeed(montag, zug), 16, x -> Main.getSecondsOnce(pm, x), fortschritt), () -> zu[0] = true));
        auf(() -> vor[0].draw(0, false));
        MusicFolder.Mix gezeigt = vor[0].getShown();
        pruefe("Vorschlag: " + vor[0].getTitleText() + ", " + vor[0].getSideText(true) + " mit " + vor[0].getRowCount(true) + " Titeln, " + vor[0].getSideText(false) + " mit " + vor[0].getRowCount(false),
                gezeigt != null && vor[0].canTake() && vor[0].getRowCount(true) == 2 && vor[0].getRowCount(false) == 2 && vor[0].getTitleText().equals("Week 53 / 2026") && vor[0].getSideText(true).contains("0:12") && !namen(gezeigt.sideA).contains("kaputt.mp3") && !namen(gezeigt.sideB).contains("kaputt.mp3"));
        male(vor[0], 760, 300, new File(bilder, "ordner-3-mixtape.png"));
        auf(() -> vor[0].pressTake());
        pruefe("Vorschlag genommen: Fenster schliesst, das gezeigte Band kommt zurueck", zu[0] && vor[0].getTaken() == gezeigt);
        MixtapePanel[] ohne = { null };
        auf(() -> { ohne[0] = new MixtapePanel("Week 53 / 2026", (zug, fortschritt) -> MusicFolder.mix(echte, zug, 14, x -> 0.0), () -> { }); ohne[0].draw(0, false); });
        pruefe("Vorschlag ohne brauchbare Musik: sagt es und laesst sich nicht nehmen (" + ohne[0].getTitleText() + ")", !ohne[0].canTake() && ohne[0].getTitleText().startsWith("No mixtape"));

        musik.resolve("gesperrt").toFile().setReadable(true, false);
        System.out.println("Ergebnis: " + ok + " ok, " + fehler + " Fehler");
        System.exit(fehler == 0 ? 0 : 1);
    }
}
