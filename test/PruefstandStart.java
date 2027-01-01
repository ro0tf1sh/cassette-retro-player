import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import javax.swing.*;

import iamd.cassetteplayer.*;
import iamd.cassetteplayer.model.*;
import iamd.cassetteplayer.ui.MainWindow;

/** Selbststart beim Anmelden, und dass der Player nur einmal laeuft (zwei wuerden dieselbe Bibliothek ueberschreiben). Argument: leerer Ordner. */
public class PruefstandStart
{
    static int ok = 0, fehler = 0;
    static void pruefe(String was, boolean b) { if (b) ok ++; else fehler ++; System.out.println((b ? "ok     " : "FEHLER ") + was); }

    /** Ein zweites Programm: haelt den Platz, bis es beendet wird, und schreibt, was es hoert. */
    static Process kind(File heim) throws Exception
    {
        return new ProcessBuilder(System.getProperty("java.home") + "/bin/java", "-cp", System.getProperty("java.class.path"), "PruefstandStart", "halte", heim.getPath()).redirectErrorStream(true).start();
    }

    static JMenuItem punkt(JPopupMenu m, String name) { for (java.awt.Component c : m.getComponents()) if (c instanceof JMenuItem && name.equals(c.getName())) return (JMenuItem) c; return null; }

    public static void main(String[] a) throws Exception
    {
        if (a[0].equals("halte"))
        {
            SingleStart s = new SingleStart(new File(a[1]));
            System.out.println(s.begin("") == SingleStart.Result.FIRST ? "erster" : "nicht erster");
            s.listen(wunsch -> System.out.println("gehoert:" + wunsch));
            Thread.sleep(60000);
            return;
        }

        Thread.setDefaultUncaughtExceptionHandler((faden, f) -> { f.printStackTrace(); if (faden.getName().equals("main")) Runtime.getRuntime().halt(3); });
        File ordner = new File(a[0]);

        // --- Selbststart
        File ab = new File(ordner, "config/autostart");
        Autostart start = new Autostart(ab, "/home/x/Mein \"Ordner\" $a/run.sh", "freigabe");
        File datei = new File(ab, "cassette-retro-player.desktop");
        pruefe("anfangs aus, und es wurde nichts angelegt", !start.isOn() && !ab.exists());
        start.set(true);
        List<String> z = Files.readAllLines(datei.toPath());
        System.out.println("       " + z);
        pruefe("an: Eintrag ist da und startet im Hintergrund, Sonderzeichen sind geschuetzt", start.isOn() && z.get(0).equals("[Desktop Entry]")
                && z.contains("Exec=env \"CLASSES=freigabe\" \"/home/x/Mein \\\\\"Ordner\\\\\" \\\\$a/run.sh\" --background"));
        Process gueltig = new ProcessBuilder("sh", "-c", "command -v desktop-file-validate > /dev/null || exit 0; desktop-file-validate \"$0\"", datei.getPath()).redirectErrorStream(true).start();
        String meldung = new String(gueltig.getInputStream().readAllBytes());
        pruefe("der Eintrag haelt sich an die Norm " + meldung, gueltig.waitFor() == 0);
        new Autostart(ab, "cassette-retro-player", null).refresh();
        pruefe("anderes Startprogramm (nach einem Umzug): Eintrag folgt", Files.readAllLines(datei.toPath()).contains("Exec=\"cassette-retro-player\" --background"));
        Files.write(datei.toPath(), Arrays.asList("[Desktop Entry]", "Type=Application", "Exec=x", "Hidden=true"));
        pruefe("im System abgeschaltet: gilt als aus", !start.isOn());
        start.refresh();
        pruefe("und bleibt es auch", !start.isOn() && Files.readAllLines(datei.toPath()).contains("Hidden=true"));
        Files.write(datei.toPath(), Arrays.asList("[Desktop Entry]", "Type=Application", "Exec=x", "X-GNOME-Autostart-enabled=false"));
        start.refresh();
        pruefe("auch so, wie GNOME abschaltet", !start.isOn() && Files.readAllLines(datei.toPath()).contains("X-GNOME-Autostart-enabled=false"));
        start.set(true);
        pruefe("wieder an", start.isOn());
        start.set(false);
        pruefe("aus: Eintrag ist weg", !start.isOn() && !datei.exists());
        start.refresh();
        pruefe("ein Start des Players schaltet ihn nicht wieder ein", !datei.exists());
        pruefe("ohne bekanntes Startprogramm gibt es den Selbststart nicht", !new Autostart(ab, null, null).isAvailable() && start.isAvailable());

        // --- im Menue
        CassetteLibraryDataModel lib = new CassetteLibraryDataModel(); CassettePlayerDataModel pm = new CassettePlayerDataModel();
        MainWindow[] w = { null }; JPopupMenu[] m = { null, null, null };
        SwingUtilities.invokeAndWait(() -> { try { w[0] = new MainWindow(lib, pm); Main.wire(w[0], lib, pm); m[0] = Main.createShelfMenu(w[0], lib, pm); } catch (IOException e) { throw new RuntimeException(e); } });
        String name = "Start when I log in";
        pruefe("Menue: fehlt, wenn es ihn nicht gibt", punkt(m[0], name) == null);
        System.setProperty("cassette.launcher", "cassette-retro-player");
        SwingUtilities.invokeAndWait(() -> { m[1] = Main.createShelfMenu(w[0], lib, pm); punkt(m[1], name).doClick(); m[2] = Main.createShelfMenu(w[0], lib, pm); });
        File echt = new File(System.getProperty("user.home"), ".config/autostart/cassette-retro-player.desktop");
        pruefe("Menue: ein Klick schaltet ein, danach steht ein Haken da", !punkt(m[1], name).equals(punkt(m[2], name)) && punkt(m[2], name).isSelected() && echt.isFile());
        SwingUtilities.invokeAndWait(() -> punkt(m[2], name).doClick());
        pruefe("Menue: noch ein Klick schaltet aus", !echt.exists());

        // --- nur einmal
        File heim = new File(ordner, "heim"); heim.mkdirs();
        Process erster = kind(heim);
        BufferedReader r = new BufferedReader(new InputStreamReader(erster.getInputStream()));
        pruefe("der erste darf laufen", "erster".equals(r.readLine()));
        pruefe("ein zweiter merkt es und gibt seinen Wunsch weiter", new SingleStart(heim).begin("show") == SingleStart.Result.HANDED_OVER && "gehoert:show".equals(r.readLine()));
        pruefe("auch ein Ordner mit Umlaut kommt an", new SingleStart(heim).begin("/Musik/Bär & Co") == SingleStart.Result.HANDED_OVER && "gehoert:/Musik/Bär & Co".equals(r.readLine()));
        Process dritter = kind(heim);
        pruefe("auch ein eigenes Programm wird abgewiesen", "nicht erster".equals(new BufferedReader(new InputStreamReader(dritter.getInputStream())).readLine()));
        dritter.destroyForcibly();
        File zweit = new File(ordner, "heim2"); zweit.mkdirs();
        pruefe("ein anderes Heimatverzeichnis ist ein anderer Player", new SingleStart(zweit).begin("") == SingleStart.Result.FIRST);
        File sauber = new File(ordner, "heim4"); sauber.mkdirs();
        { SingleStart kurz = new SingleStart(sauber); kurz.begin(""); kurz.listen(x -> { }); }
        for (int i = 0; i < 5; i ++) { System.gc(); Thread.sleep(100); }
        Process sechster = kind(sauber);
        pruefe("der Platz bleibt belegt, auch wenn Java den Speicher aufraeumt", "nicht erster".equals(new BufferedReader(new InputStreamReader(sechster.getInputStream())).readLine()));
        sechster.destroyForcibly();
        File lang = new File(ordner, "ein-sehr-langer-ordnername-".repeat(5)); lang.mkdirs();
        SingleStart weit = new SingleStart(lang); weit.begin(""); BlockingQueue<String> fern = new LinkedBlockingQueue<>(); weit.listen(fern::add);
        pruefe("auch bei sehr langem Heimatpfad kommt der zweite Start an", new SingleStart(lang).begin("show") == SingleStart.Result.HANDED_OVER && "show".equals(fern.poll(5, TimeUnit.SECONDS)));
        erster.destroyForcibly().waitFor();
        SingleStart danach = new SingleStart(heim);
        pruefe("hart beendet: der naechste darf sofort", danach.begin("") == SingleStart.Result.FIRST);
        BlockingQueue<String> da = new LinkedBlockingQueue<>();
        danach.listen(da::add);
        Process vierter = kind(heim);
        pruefe("und hoert wieder zu", "nicht erster".equals(new BufferedReader(new InputStreamReader(vierter.getInputStream())).readLine()) && "".equals(da.poll(5, TimeUnit.SECONDS)));
        vierter.destroyForcibly();
        // Ein Platzhalter ohne Zuhoerer, etwa weil der erste gerade erst startet oder haengt
        File stumm = new File(ordner, "heim3"); stumm.mkdirs();
        SingleStart still = new SingleStart(stumm);
        still.begin("");
        long t = System.nanoTime();
        pruefe("laeuft, antwortet aber nicht: wird gesagt statt doppelt gestartet", new SingleStart(stumm).begin("show") == SingleStart.Result.NO_ANSWER && System.nanoTime() - t < 12e9);
        File fest = new File(ordner, "gibt/es/nicht");
        pruefe("laesst sich nicht pruefen (Ordner fehlt): der Player startet trotzdem", new SingleStart(fest).begin("") == SingleStart.Result.FIRST);

        System.out.println("Ergebnis: " + ok + " ok, " + fehler + " Fehler");
        System.exit(fehler == 0 ? 0 : 1);
    }
}
