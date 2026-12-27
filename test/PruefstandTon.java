import java.io.File;
import java.nio.file.*;
import java.util.*;

import iamd.cassetteplayer.Cassette;
import iamd.cassetteplayer.CassetteSide;
import iamd.cassetteplayer.audio.*;
import iamd.cassetteplayer.model.*;
import iamd.cassetteplayer.serialize.CassetteLibrarySerialization;

/** Pruefstand Stufe 2: Formate ueber ffmpeg, Wiedergabelisten. Spielt nur fast stumme Testtoene (-60 dB) bei
 *  kleinster Lautstaerke. Aufruf: -Duser.home=LEERER_PROBEORDNER, Argument: Ordner mit den Testdateien. */
public class PruefstandTon
{
    static int ok = 0, fehler = 0;
    static void pruefe(String was, boolean b) { if (b) ok ++; else fehler ++; System.out.println((b ? "ok     " : "FEHLER ") + was); }
    static void edt() throws Exception { javax.swing.SwingUtilities.invokeAndWait(() -> { }); }
    interface Tun { void tun() throws Exception; }
    static void auf(Tun t) throws Exception { javax.swing.SwingUtilities.invokeAndWait(() -> { try { t.tun(); } catch (Exception e) { throw new RuntimeException(e); } }); }

    public static void main(String[] a) throws Exception
    {
        // Ein Fehler im Pruefstand selbst beendet den Lauf, statt ihn bis zur Zeitgrenze haengen zu lassen
        Thread.setDefaultUncaughtExceptionHandler((faden, fehler) -> { fehler.printStackTrace(); if (faden.getName().equals("main")) Runtime.getRuntime().halt(3); });
        File dir = new File(a[0]);
        CassettePlayerDataModel pm = new CassettePlayerDataModel();
        pm.setMasterGain(0);
        pruefe("ffmpeg gefunden", Ffmpeg.isAvailable());

        for (String name : new String[] { "ton.opus", "ton.flac", "ton.m4a", "ton.ogg", "ton.wav", "hoch.flac" })
        {
            FfmpegFilePlayer p = new FfmpegFilePlayer(pm, new File(dir, name));
            double len = p.getTrackLength();
            boolean tags = name.equals("ton.wav") || (p.getArtist().equals("Pruef Kuenstler") && p.getTitle().equals("Pruef Titel") && p.getYear().equals("1999"));
            pruefe(name + ": Laenge " + String.format("%.2f", len) + " s, " + p.getBitrate() + ", " + p.getChannels() + ", Tags " + p.getArtist() + "/" + p.getTitle() + "/" + p.getYear(),
                    Math.abs(len - 6.0) < 0.15 && tags);

            final int[] ende = { 0 };
            p.addListener(() -> ende[0] ++);
            pruefe(name + ": spielt", p.play());
            Thread.sleep(1500);
            int f1 = p.getCurrentFrame();
            double pegel = LevelMeter.getLevelDb(0);
            auf(() -> p.stop());
            int f2 = p.getCurrentFrame();
            double sek = f1 * len / p.getTotalFrameCount();
            pruefe(name + ": nach 1,5 s bei " + String.format("%.2f", sek) + " s, Pegel " + String.format("%.1f", pegel) + " dB, Stand " + f1 + " -> " + f2, sek > 1.0 && sek < 1.7 && pegel > -87 && pegel < -78 && f2 >= f1 && f2 - f1 <= 5);
            edt();
            pruefe(name + ": Stopp meldet kein Titelende", ende[0] == 0);
            auf(() -> p.setCurrentFrame(p.getTotalFrameCount() - 30));
            auf(() -> p.play());
            Thread.sleep(2200);
            edt();
            pruefe(name + ": Titelende gemeldet, steht am Ende", ende[0] == 1 && p.getCurrentFrame() == p.getTotalFrameCount() && !p.play());
        }

        // Spulen und Stopp waehrend des Spielens, zehnmal schnell hintereinander: nichts darf haengen
        FfmpegFilePlayer q = new FfmpegFilePlayer(pm, new File(dir, "ton.opus"));
        long t0 = System.currentTimeMillis();
        for (int i = 0; i < 10; i ++) { q.setCurrentFrame(i * 10); q.play(); Thread.sleep(40); q.ffwd(); q.play(); q.stop(); }
        pruefe("zehnmal Start/Spulen/Stopp in " + (System.currentTimeMillis() - t0) + " ms, keine Reste", System.currentTimeMillis() - t0 < 6000 && q.getCurrentFrame() >= 91);
        long reste = ProcessHandle.current().children().filter(ProcessHandle::isAlive).count();
        pruefe("kein ffmpeg-Prozess uebrig", reste == 0);

        // Wiedergabelisten
        Path la = dir.toPath().resolve("Probe Mix - Seite A.m3u8"), lb = dir.toPath().resolve("Probe Mix - Seite B.m3u8"), solo = dir.toPath().resolve("Einzeln.m3u");
        Files.write(la, ("\uFEFF#EXTM3U\n#EXTINF:6,x\nton.opus\n" + new File(dir, "ton.flac").getAbsolutePath() + "\nhttps://example.org/a.mp3\nfehlt.opus\n").getBytes("UTF-8"));
        Files.write(lb, ("#EXTM3U\n" + new File(dir, "ton.m4a").toURI() + "\nton.mp3\n\n").getBytes("UTF-8"));
        Files.write(solo, "ton.ogg\nton.wav\nton.mp3\n".getBytes("UTF-8"));
        List<String> aus = new ArrayList<>();
        List<File> fa = AudioFormats.readPlaylist(la.toFile(), aus), fb = AudioFormats.readPlaylist(lb.toFile(), aus);
        pruefe("Liste A: 2 Titel, 2 ausgelassen (Netzadresse, fehlende Datei)", fa.size() == 2 && aus.size() == 2);
        pruefe("Liste B: 2 Titel (file-Adresse und MP3)", fb.size() == 2);
        pruefe("Seitenpaar erkannt", lb.toFile().equals(AudioFormats.getOtherSide(la.toFile())) && AudioFormats.getOtherSide(solo.toFile()) == null);
        pruefe("Kassettenname: " + AudioFormats.getCassetteName(la.toFile()) + " / " + AudioFormats.getCassetteName(solo.toFile()),
                AudioFormats.getCassetteName(la.toFile()).equals("Probe Mix") && AudioFormats.getCassetteName(solo.toFile()).equals("Einzeln"));

        // Kassette aus dem Paar, gemischt aus Opus, FLAC, AAC und MP3
        Cassette c = Cassette.createFromSides(pm, "Probe Mix", fa, fb);
        CassetteSide sa = c.getCassetteSide(Cassette.Side.A), sb = c.getCassetteSide(Cassette.Side.B);
        pruefe("Kassette: A 2 Titel, B 2 Titel, beide Seiten gleich lang (" + sa.getTotalFrameCount() + " / " + sb.getTotalFrameCount() + ")",
                sa.getAudioPlayersWithNoNoise().size() == 2 && sb.getAudioPlayersWithNoNoise().size() == 2 && sa.getTotalFrameCount() == sb.getTotalFrameCount());
        pruefe("Kassette: Aufschrift " + sa.getHeaderLine(), "Probe Mix".equals(sa.getHeaderLine()));
        // Uebergang von Titel 1 (Opus) zu Titel 2 (FLAC) von allein
        int t1 = sa.getAudioPlayers().get(0).getTotalFrameCount();
        auf(() -> { c.setCurrentFrame(t1 - 30); c.play(); });
        Thread.sleep(2500);
        edt();
        int[] j = { 0 };
        auf(() -> { j[0] = c.getCurrentFrame(); c.stop(); });
        int jetzt = j[0];
        pruefe("Kassette: laeuft von Titel 1 in Titel 2 (" + (t1 - 30) + " -> " + jetzt + ", Grenze " + t1 + ")", jetzt > t1 + 20 && jetzt < t1 + 110);
        // Seite B: AAC, dann MP3 ueber den eingebauten Dekoder
        auf(() -> c.reverse());
        int b1 = sb.getAudioPlayers().get(0).getTotalFrameCount();
        auf(() -> { c.setCurrentFrame(b1 - 30); c.play(); });
        Thread.sleep(2500);
        edt();
        auf(() -> { j[0] = c.getCurrentFrame(); c.stop(); });
        jetzt = j[0];
        pruefe("Kassette: laeuft von AAC in MP3 (" + (b1 - 30) + " -> " + jetzt + ", Grenze " + b1 + ")", jetzt > b1 + 20 && jetzt < b1 + 110);

        // Bibliothek: speichern, laden, alles wieder da; eine Datei verschwindet -> Kassette bleibt, Titel wird uebersprungen
        CassetteLibraryDataModel lib = new CassetteLibraryDataModel();
        CassetteLibrarySerialization.open(pm, lib);
        lib.addCassette(c);
        CassetteLibrarySerialization.save(lib);
        Files.move(dir.toPath().resolve("ton.opus"), dir.toPath().resolve("ton.weg"));
        CassetteLibraryDataModel lib2 = new CassetteLibraryDataModel();
        CassetteLibrarySerialization.open(pm, lib2);
        pruefe("Bibliothek: Kassette wieder da", lib2.getCassettes().length == 1);
        Cassette c2 = lib2.getCassettes()[0];
        CassetteSide a2 = c2.getCassetteSide(Cassette.Side.A);
        pruefe("Bibliothek: Laenge und Titel erhalten (" + a2.getTotalFrameCount() + ")", a2.getTotalFrameCount() == sa.getTotalFrameCount() && a2.getAudioPlayersWithNoNoise().size() == 2
                && "Pruef Titel".equals(a2.getAudioPlayers().get(0).getTitle()));
        c2.setCurrentSide(Cassette.Side.A);
        c2.setCurrentFrame(0);
        boolean spielt = c2.play();
        Thread.sleep(700);
        int pos = c2.getCurrentFrame();
        c2.stop();
        pruefe("fehlende Datei: uebersprungen, Titel 2 spielt (Stand " + pos + ", Grenze " + t1 + ")", spielt && pos > t1 && a2.getAudioPlayers().get(0).isMissing());
        Files.move(dir.toPath().resolve("ton.weg"), dir.toPath().resolve("ton.opus"));

        // MP3 (und damit auch das Leerband): stoppen und im selben Augenblick neu starten. Die Endmeldung des
        // alten Laufs hat frueher den neuen gestoppt, das Laufwerk zeigte PLAY und stand.
        File mp3 = new File(dir, "ton.mp3");
        Cassette m = Cassette.createFromSides(pm, "MP3 Neustart", Arrays.asList(mp3, mp3), Arrays.asList(mp3, mp3));
        int steht = 0;
        for (int r = 0; r < 6; r ++)
        {
            auf(() -> { m.stop(); m.setCurrentFrame(20); m.play(); });
            Thread.sleep(250);
            auf(() -> { m.stop(); m.setCurrentFrame(60); m.play(); });
            Thread.sleep(450);
            int[] f = { 0, 0 }; auf(() -> f[0] = m.getCurrentFrame()); Thread.sleep(350); auf(() -> f[1] = m.getCurrentFrame());
            if (f[1] <= f[0]) steht ++;
        }
        auf(() -> m.stop());
        pruefe("MP3 stoppen und sofort neu starten: laeuft in 6 von 6 Faellen weiter (steht in " + steht + ")", steht == 0);
        // dasselbe am Bandende: Titel laeuft aus, sofort danach wird neu gestartet
        Cassette e = Cassette.createFromSides(pm, "MP3 Ende", Arrays.asList(mp3), Arrays.asList(mp3));
        int ende = e.getTotalFrameCount(); steht = 0;
        for (int r = 0; r < 6; r ++)
        {
            auf(() -> { e.stop(); e.setCurrentFrame(ende - 12); e.play(); });
            long start = System.currentTimeMillis(); int[] g = { 0 };
            while (System.currentTimeMillis() - start < 3000) { auf(() -> g[0] = e.getCurrentFrame()); if (g[0] >= ende) break; Thread.sleep(3); }
            auf(() -> { e.setCurrentFrame(ende - 120); e.play(); });
            Thread.sleep(450);
            int[] f = { 0, 0 }; auf(() -> f[0] = e.getCurrentFrame()); Thread.sleep(350); auf(() -> f[1] = e.getCurrentFrame());
            if (f[1] <= f[0]) steht ++;
        }
        auf(() -> e.stop());
        pruefe("MP3 am Titelende sofort neu starten: laeuft in 6 von 6 Faellen weiter (steht in " + steht + ")", steht == 0);

        // Gleiche Lautstaerke: laut und leise messen, dann muessen beide gleich laut spielen
        File laut = new File(dir, "laut.opus"), leise = new File(dir, "leise.opus"), lautMp3 = new File(dir, "laut.mp3");
        Loudness.setEnabled(true);
        pruefe("Lautheit: ungemessen spielt unveraendert (Faktor 1)", Loudness.getFactor(laut) == 1f && !Loudness.isKnown(leise));
        Loudness.request(Arrays.asList(laut, leise, lautMp3, new File(dir, "ton.opus")), false);
        pruefe("Lautheit: vier Dateien im Hintergrund gemessen", Loudness.waitUntilIdle(30000) && Loudness.isKnown(laut) && Loudness.isKnown(leise) && Loudness.isKnown(lautMp3));
        double gl = Loudness.getGainDb(laut), gs = Loudness.getGainDb(leise);
        pruefe("Lautheit: laut " + String.format("%.1f", Loudness.getLufs(laut)) + " LUFS wird um " + String.format("%.1f", gl) + " dB leiser", Math.abs(Loudness.getLufs(laut) + 9.7) < 1 && Math.abs(gl - (Loudness.TARGET_LUFS - Loudness.getLufs(laut))) < 0.01 && gl < -3);
        pruefe("Lautheit: leise " + String.format("%.1f", Loudness.getLufs(leise)) + " LUFS wird um " + String.format("%.1f", gs) + " dB lauter, begrenzt auf " + Loudness.MAX_BOOST_DB, Math.abs(gs - Loudness.MAX_BOOST_DB) < 0.01);
        pruefe("Lautheit: Stille (" + String.format("%.1f", Loudness.getLufs(new File(dir, "ton.opus"))) + " LUFS) bleibt unveraendert", Loudness.getGainDb(new File(dir, "ton.opus")) == 0);
        File merk = new File(System.getProperty("user.home"), ".cassettelibrary.loudness.tsv");
        pruefe("Lautheit: Messwerte gespeichert (" + (merk.isFile() ? Files.readAllLines(merk.toPath()).size() : -1) + " Zeilen)", merk.isFile() && Files.readAllLines(merk.toPath()).size() >= 4);
        double[] gespielt = new double[4]; int nr = 0;
        for (boolean an : new boolean[] { false, true })
        {
            Loudness.setEnabled(an);
            for (File f : new File[] { laut, lautMp3 })
            {
                Cassette k = Cassette.createFromSides(pm, "Pegel", Arrays.asList(f), Arrays.asList(f));
                LevelMeter.reset();
                auf(() -> k.play());
                Thread.sleep(1200);
                gespielt[nr ++] = LevelMeter.getLevelDb(0);
                auf(() -> k.stop());
            }
        }
        pruefe("Lautheit: Opus spielt mit Angleichung um " + String.format("%.1f", gespielt[0] - gespielt[2]) + " dB leiser (Soll " + String.format("%.1f", -gl) + ")", Math.abs(gespielt[0] - gespielt[2] + gl) < 1);
        pruefe("Lautheit: MP3 spielt mit Angleichung um " + String.format("%.1f", gespielt[1] - gespielt[3]) + " dB leiser", Math.abs(gespielt[1] - gespielt[3] + Loudness.getGainDb(lautMp3)) < 1);
        // Umschalten mitten im Titel wirkt sofort, nicht erst ab dem naechsten Titel
        for (File f : new File[] { laut, lautMp3 })
        {
            Loudness.setEnabled(false);
            Cassette k = Cassette.createFromSides(pm, "Umschalten", Arrays.asList(f), Arrays.asList(f));
            LevelMeter.reset();
            auf(() -> k.play());
            Thread.sleep(1200);
            double ohne = LevelMeter.getLevelDb(0);
            Loudness.setEnabled(true);
            Thread.sleep(1200);
            double mit = LevelMeter.getLevelDb(0);
            Loudness.setEnabled(false);
            Thread.sleep(1200);
            double wiederOhne = LevelMeter.getLevelDb(0);
            auf(() -> k.stop());
            String art = f.getName().endsWith(".mp3") ? "MP3" : "Opus";
            pruefe("Lautheit: " + art + ", AUTO im laufenden Titel eingeschaltet wirkt sofort (" + String.format("%.1f", mit - ohne) + " dB)", Math.abs(mit - ohne - Loudness.getGainDb(f)) < 1);
            pruefe("Lautheit: " + art + ", AUTO im laufenden Titel ausgeschaltet nimmt es sofort zurueck (" + String.format("%.1f", wiederOhne - ohne) + " dB)", Math.abs(wiederOhne - ohne) < 1);
        }
        Loudness.setEnabled(true);

        System.out.println("Ergebnis: " + ok + " ok, " + fehler + " Fehler");
        System.exit(fehler == 0 ? 0 : 1);
    }
}
