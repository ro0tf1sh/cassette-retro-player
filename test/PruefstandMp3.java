import java.io.File;
import java.nio.file.Files;
import java.nio.file.Paths;

import org.json.JSONObject;

import iamd.cassetteplayer.audio.MP3FilePlayerWrapper;
import iamd.cassetteplayer.audio.MP3FilePlayerWrapper.MP3CachedData;
import iamd.cassetteplayer.model.CassettePlayerDataModel;

/** Eine MP3 mit bekannter Laenge wird beim Oeffnen und beim Weiterspielen nicht mehr ganz gelesen (Netzlaufwerk). */
public class PruefstandMp3
{
    static int ok = 0, fehler = 0;
    static void pruefe(String was, boolean b) { if (b) ok ++; else fehler ++; System.out.println((b ? "ok     " : "FEHLER ") + was); }
    interface Tun { void tun() throws Exception; }
    static void auf(Tun t) throws Exception { javax.swing.SwingUtilities.invokeAndWait(() -> { try { t.tun(); } catch (Exception e) { throw new RuntimeException(e); } }); }

    /** Bytes, die dieses Programm bisher gelesen hat (Linux). */
    static long gelesen() throws Exception
    {
        for (String zeile : Files.readAllLines(Paths.get("/proc/self/io")))
            if (zeile.startsWith("rchar:"))
                return Long.parseLong(zeile.substring(6).trim());
        throw new IllegalStateException("rchar fehlt");
    }

    static MP3FilePlayerWrapper ausBibliothek(CassettePlayerDataModel pm, MP3CachedData daten, int rahmen) throws Exception
    {
        JSONObject json = daten.toJSONObject();
        json.put("totalFrameCount", rahmen);
        return MP3FilePlayerWrapper.createFromFile(pm, new MP3CachedData(new JSONObject(json.toString())));
    }

    /** Oeffnet das Stueck, wie es beim Vorbereiten geschieht: ein Schritt vor, einer zurueck. */
    static void oeffne(MP3FilePlayerWrapper w) throws Exception { auf(() -> { w.ffwd(); w.rwnd(); }); }

    static void bisZumEnde(String was, MP3FilePlayerWrapper w, int ab) throws Exception
    {
        int[] gemeldet = { 0 };
        w.setListener(() -> gemeldet[0] ++);
        int rahmen = w.getTotalFrameCount();
        auf(() -> { w.setCurrentFrame(ab); w.play(); });
        for (int i = 0; i < 80 && gemeldet[0] == 0; i ++) Thread.sleep(100);
        pruefe(was + ": Ende " + gemeldet[0] + " mal gemeldet, steht bei " + w.getCurrentFrame() + " von " + rahmen, gemeldet[0] == 1 && w.getCurrentFrame() == w.getTotalFrameCount());
        auf(() -> w.stop());
    }

    public static void main(String[] a) throws Exception
    {
        Thread.setDefaultUncaughtExceptionHandler((faden, f) -> { f.printStackTrace(); if (faden.getName().equals("main")) Runtime.getRuntime().halt(3); });
        CassettePlayerDataModel pm = new CassettePlayerDataModel();
        pm.setMasterGain(0);
        iamd.cassetteplayer.audio.Loudness.setEnabled(false); // misst im Hintergrund mit ffmpeg, dessen Bytes wuerden mitgezaehlt
        new MP3CachedData(new JSONObject(MP3FilePlayerWrapper.readFile(pm, new File(a[0], "ton.mp3")).toJSONObject().toString())); // Klassen laden

        for (String name : new String[] { "lang-fest.mp3", "lang-ohne-kopf.mp3", "lang-wechselnd.mp3" })
        {
            File datei = new File(a[0], name);
            long anfang = gelesen();
            MP3CachedData daten = MP3FilePlayerWrapper.readFile(pm, datei);
            long neu = gelesen() - anfang;
            pruefe(name + ": Laenge einer neuen Datei kostet " + neu / 1000 + " von " + datei.length() / 1000 + " kB", neu < 1000000);
            int rahmen = daten.getTotalFrameCount();
            pruefe(name + ": gezaehlt " + rahmen + " Rahmen, " + daten.trackLength + " s", Math.abs(daten.trackLength - 600) < 1);

            // Die schnell bestimmte Laenge muss sich auch wirklich bis zum Ende spielen lassen, sonst bleibt das Band stehen
            MP3FilePlayerWrapper ende = MP3FilePlayerWrapper.createFromFile(pm, datei);
            auf(() -> { ende.setCurrentFrame(rahmen - 40); ende.play(); });
            for (int i = 0; i < 60 && ende.getCurrentFrame() < rahmen; i ++) Thread.sleep(100);
            pruefe(name + ": neue Datei spielt bis zum letzten Rahmen (" + ende.getCurrentFrame() + " von " + rahmen + ")", ende.getCurrentFrame() == rahmen && ende.getTotalFrameCount() == rahmen);

            MP3FilePlayerWrapper w = ausBibliothek(pm, daten, rahmen);
            long vorher = gelesen();
            oeffne(w);
            long menge = gelesen() - vorher;
            pruefe(name + ": Oeffnen liest " + menge / 1000 + " von " + datei.length() / 1000 + " kB", menge < 1000000);
            pruefe(name + ": Laenge bleibt " + w.getTotalFrameCount(), w.getTotalFrameCount() == rahmen);

            int stelle = rahmen - 2000;
            auf(() -> w.setCurrentFrame(stelle));
            vorher = gelesen();
            auf(() -> w.play());
            Thread.sleep(1500);
            auf(() -> w.stop());
            menge = gelesen() - vorher;
            int stand = w.getCurrentFrame();
            pruefe(name + ": spielt ab " + stelle + ", steht nach 1,5 s bei " + stand, stand > stelle + 20 && stand < stelle + 200);
            // Bei wechselnder Bitrate laesst sich die Stelle nicht ausrechnen, dort wird weiter durchgezaehlt
            if (!name.equals("lang-wechselnd.mp3"))
                pruefe(name + ": Weiterspielen fast am Ende liest " + menge / 1000 + " kB", menge < 1000000);

            // Die Datei wurde ausgetauscht, die Bibliothek kennt noch die alte Laenge: neu zaehlen
            MP3FilePlayerWrapper alt = ausBibliothek(pm, daten, rahmen / 2);
            oeffne(alt);
            pruefe(name + ": falsche gespeicherte Laenge wird berichtigt: " + alt.getTotalFrameCount(), alt.getTotalFrameCount() == rahmen);
        }

        // Abgebrochener Download: der Kopf nennt noch die ganze Laenge, da ist aber nur die Haelfte
        for (String name : new String[] { "lang-fest.mp3", "lang-wechselnd.mp3" })
        {
            byte[] alles = Files.readAllBytes(Paths.get(a[0], name));
            File halb = new File(a[0], "halb-" + name);
            Files.write(halb.toPath(), java.util.Arrays.copyOf(alles, alles.length / 2));
            int rahmen = MP3FilePlayerWrapper.readFile(pm, halb).getTotalFrameCount(), ganz = MP3FilePlayerWrapper.readFile(pm, new File(a[0], name)).getTotalFrameCount();
            pruefe(name + ", nur zur Haelfte da: " + rahmen + " von " + ganz + " Rahmen", rahmen > ganz * 0.4 && rahmen < ganz * 0.6);
        }

        // Stille an den Raendern, innen wechselnde Bitrate, kein Kopf: 400 Sekunden, nicht das Dreifache
        double raender = MP3FilePlayerWrapper.readFile(pm, new File(a[0], "stille-raender.mp3")).trackLength;
        pruefe("wechselnde Bitrate ohne Kopf mit stillen Raendern: " + raender + " s statt 400", Math.abs(raender - 400) < 1);

        // Jedes Stueck muss von vorn bis zum Ende laufen und das Ende melden, sonst steht das Band
        byte[] kurz = Files.readAllBytes(Paths.get(a[0], "kurz-fest.mp3"));
        Files.write(Paths.get(a[0], "kurz-abgeschnitten.mp3"), java.util.Arrays.copyOf(kurz, kurz.length - 100));
        byte[] schaden = Files.readAllBytes(Paths.get(a[0], "kurz-ohne-kopf.mp3"));
        java.util.Arrays.fill(schaden, schaden.length * 3 / 10, schaden.length * 3 / 10 + 1300, (byte) 0); // einige Rahmen zerstoert
        Files.write(Paths.get(a[0], "kurz-schaden.mp3"), schaden);

        for (String name : new String[] { "kurz-fest.mp3", "kurz-ohne-kopf.mp3", "kurz-wechselnd.mp3", "kurz-abgeschnitten.mp3", "kurz-schaden.mp3" })
            bisZumEnde(name + " von vorn", MP3FilePlayerWrapper.createFromFile(pm, new File(a[0], name)), 0);

        // Auch eine falsche Laenge, die schon in der Bibliothek steht, haelt das Band nicht an
        MP3FilePlayerWrapper zuLang = MP3FilePlayerWrapper.createFromFile(pm, new File(a[0], "kurz-fest.mp3"));
        java.lang.reflect.Method setze = MP3FilePlayerWrapper.class.getDeclaredMethod("setTotalFrameCount", int.class);
        setze.setAccessible(true);
        int echt = zuLang.getTotalFrameCount();
        setze.invoke(zuLang, echt + 300);
        bisZumEnde("zu lange Laenge", zuLang, echt - 40);
        setze.invoke(zuLang, echt + 300);
        bisZumEnde("hinter dem wirklichen Ende gestartet", zuLang, echt + 200);

        // Anhalten ist kein Ende
        MP3FilePlayerWrapper halt = MP3FilePlayerWrapper.createFromFile(pm, new File(a[0], "kurz-fest.mp3"));
        int[] gemeldet = { 0 };
        halt.setListener(() -> gemeldet[0] ++);
        auf(() -> halt.play());
        Thread.sleep(800);
        auf(() -> halt.stop());
        Thread.sleep(300);
        pruefe("Anhalten meldet kein Ende, steht bei " + halt.getCurrentFrame(), gemeldet[0] == 0 && halt.getCurrentFrame() > 5 && halt.getCurrentFrame() < 80);

        System.out.println("Ergebnis: " + ok + " ok, " + fehler + " Fehler");
        System.exit(fehler == 0 ? 0 : 1);
    }
}
