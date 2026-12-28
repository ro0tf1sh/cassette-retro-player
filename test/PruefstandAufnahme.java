import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.*;
import java.util.*;
import javax.imageio.ImageIO;

import iamd.cassetteplayer.Cassette;
import iamd.cassetteplayer.CassetteSide;
import iamd.cassetteplayer.Main;
import iamd.cassetteplayer.audio.*;
import iamd.cassetteplayer.model.*;
import iamd.cassetteplayer.model.CassettePlayerDataModel.Status;
import iamd.cassetteplayer.ui.*;

/** Pruefstand Stufe 5: Aufnahme. Die Tonquelle ist ein von ffmpeg erzeugter Testton (cassette.record.input),
 *  nie der echte Ton des Rechners. Aufruf wie die anderen Staende, dazu
 *  -Dcassette.record.input="-readrate 1 -readrate_initial_burst 0.02 -f lavfi -i sine=frequency=440:sample_rate=48000".
 *  Argumente: Ordner mit den Testdateien, Ordner fuer Bilder. */
public class PruefstandAufnahme
{
    static int ok = 0, fehler = 0;
    static void pruefe(String was, boolean b) { if (b) ok ++; else fehler ++; System.out.println((b ? "ok     " : "FEHLER ") + was); }
    interface Tun { void tun() throws Exception; }
    static void auf(Tun t) throws Exception { javax.swing.SwingUtilities.invokeAndWait(() -> { try { t.tun(); } catch (Exception e) { throw new RuntimeException(e); } }); }
    interface Frage { boolean gilt() throws Exception; }
    static boolean warte(double sekunden, Frage f) throws Exception
    {
        long ende = System.currentTimeMillis() + (long) (sekunden * 1000);
        boolean[] r = { false };
        while (System.currentTimeMillis() < ende) { auf(() -> r[0] = f.gilt()); if (r[0]) return true; Thread.sleep(25); }
        return false;
    }
    static MainWindow main; static CassettePlayerDataModel pm; static Cassette c;
    static BufferedImage male() { BufferedImage b = new BufferedImage(960, 132, BufferedImage.TYPE_INT_RGB); main.deckPanel.setSize(960, 132); Graphics2D g = b.createGraphics(); main.deckPanel.paint(g); g.dispose(); return b; }
    static boolean druecke(String tip) throws Exception { boolean[] r = { false }; auf(() -> { male(); r[0] = main.deckPanel.press(tip); }); return r[0]; }
    static int titel(Cassette.Side s) { return c.getCassetteSide(s).getAudioPlayersWithNoNoise().size(); }
    static List<File> dateien(File ordner) throws Exception { List<File> l = new ArrayList<>(); if (ordner.isDirectory()) try (var s = Files.walk(ordner.toPath())) { s.filter(Files::isRegularFile).forEach(p -> l.add(p.toFile())); } Collections.sort(l); return l; }
    static long ffmpegReste() { try { Loudness.waitUntilIdle(30000); } catch (InterruptedException e) { } return ProcessHandle.current().descendants().filter(p -> p.isAlive() && p.info().command().orElse("").contains("ffmpeg")).count(); }
    static double dauer(File f) throws Exception { return Double.parseDouble(Ffmpeg.run(Arrays.asList(Ffmpeg.getFfprobe(), "-v", "error", "-show_entries", "format=duration", "-of", "csv=p=0", f.getPath()), 20).trim()); }
    /** Pegel eines Tons dieser Frequenz in der Datei, in dB unter Vollaussteuerung (Goertzel ueber die Mitte der Datei). */
    static double pegel(File f, double hertz) throws Exception
    {
        File roh = File.createTempFile("pegel", ".raw");
        try
        {
            Ffmpeg.run(Arrays.asList(Ffmpeg.getFfmpeg(), "-v", "error", "-y", "-i", f.getPath(), "-ac", "1", "-ar", "48000", "-f", "s16le", roh.getPath()), 30);
            byte[] b = Files.readAllBytes(roh.toPath());
            int n = Math.min(48000, b.length / 2 - 9600), ab = (b.length / 2 - n) / 2;
            double re = 0, im = 0;
            for (int i = 0; i < n; i ++)
            {
                double s = (short) ((b[2 * (ab + i) + 1] << 8) | (b[2 * (ab + i)] & 0xff)) / 32768.0, w = 0.5 - 0.5 * Math.cos(2 * Math.PI * i / n);
                re += s * w * Math.cos(2 * Math.PI * hertz * i / 48000); im += s * w * Math.sin(2 * Math.PI * hertz * i / 48000);
            }
            return 20 * Math.log10(Math.max(1e-9, 4 * Math.sqrt(re * re + im * im) / n));
        }
        finally { roh.delete(); }
    }
    static String probe(File f, String was) throws Exception { return Ffmpeg.run(Arrays.asList(Ffmpeg.getFfprobe(), "-v", "error", "-show_entries", was, "-of", "csv=p=0", f.getPath()), 20).trim(); }

    public static void main(String[] a) throws Exception
    {
        // Ein Fehler im Pruefstand selbst beendet den Lauf, statt ihn bis zur Zeitgrenze haengen zu lassen
        Thread.setDefaultUncaughtExceptionHandler((faden, fehler) -> { fehler.printStackTrace(); if (faden.getName().equals("main")) Runtime.getRuntime().halt(3); });
        File dir = new File(a[0]), bilder = new File(a[1]); bilder.mkdirs();
        File heim = new File(System.getProperty("user.home")), ablage = new File(heim, "Cassette recordings");
        String ton = System.getProperty("cassette.record.input");
        if (ton == null || !ton.contains("lavfi")) { System.out.println("FEHLER ohne Testquelle laeuft dieser Stand nicht (er naehme sonst den echten Ton auf)"); System.exit(2); }

        CassetteLibraryDataModel lib = new CassetteLibraryDataModel();
        pm = new CassettePlayerDataModel();
        auf(() -> { main = new MainWindow(lib, pm); Main.wire(main, lib, pm); main.playerWidget.masterGainWidget.slider.setValue(0); });
        Recorder rec = main.recorder; DeckPanel deck = main.deckPanel;

        pruefe("Ablage im Probeordner: " + Recorder.getFolder("Ein/Name: mit?Zeichen"), Recorder.getFolder("Ein/Name: mit?Zeichen").equals(new File(ablage, "Ein_Name_ mit_Zeichen")) && Recorder.getFolder(" ").getName().equals("Tape") && Recorder.getFolder("../x").getParentFile().equals(ablage));
        pruefe("ohne Kassette im Laufwerk: Taste ohne Funktion", !druecke("Record") && !rec.isRecording());

        c = Cassette.createFromSides(pm, "Aufnahme Probe", Arrays.asList(new File(dir, "ton.opus"), new File(dir, "ton.flac")), Arrays.asList(new File(dir, "ton.ogg")));
        auf(() -> { lib.addCassette(c); lib.setCurrentCassetteIndex(null, 0); });
        CassetteSide A = c.getCassetteSide(Cassette.Side.A);
        String kopf = A.getHeaderLine(), text = A.getBodyText();

        // --- Aufnahme aus laufender Wiedergabe heraus
        auf(() -> main.playerButtonWidget.doClick(Status.PLAY));
        pruefe("Wiedergabe laeuft", warte(4, () -> pm.getStatus() == Status.PLAY && c.getCurrentFrame() > 20));
        pruefe("Taste REC startet die Aufnahme, das Laufwerk steht", druecke("Record") && rec.isRecording() && pm.getStatus() == Status.STOP);
        int stand = c.getCurrentFrame();
        double zaehler0 = main.deckPanel.getCounterUnwrapped(), spule0 = main.playerWidget.getRotation();
        Thread.sleep(2600);
        double zaehler1 = main.deckPanel.getCounterUnwrapped(), spule1 = main.playerWidget.getRotation();
        pruefe(String.format("waehrend der Aufnahme laeuft das Zaehlwerk (%.2f -> %.2f) und drehen die Spulen (%.0f -> %.0f)", zaehler0, zaehler1, spule0, spule1), zaehler1 > zaehler0 + 0.2 && spule1 > spule0 + 40);
        double sek = rec.getSeconds(), db = LevelMeter.getLevelDb(0);
        pruefe(String.format("nach 2,6 s: %.2f s aufgenommen, Pegel %.1f dB, Quelle %s", sek, db, rec.getSourceName()), sek > 1.8 && sek < 3.6 && db > -26 && db < -14 && rec.getSourceName().equals("TEST"));
        pruefe("Band steht waehrend der Aufnahme", c.getCurrentFrame() == stand);
        BufferedImage[] b = { null }; auf(() -> { b[0] = male(); }); ImageIO.write(b[0], "png", new File(bilder, "aufnahme-laeuft.png"));
        pruefe("Datei entsteht als .part", dateien(ablage).size() == 1 && dateien(ablage).get(0).getName().endsWith(".flac.part"));

        pruefe("Taste REC beendet die Aufnahme", druecke("Record") && warte(8, () -> !rec.isRecording()));
        List<File> d = dateien(ablage);
        File erste = d.isEmpty() ? null : d.get(0);
        pruefe("eine FLAC-Datei im Ordner der Kassette, kein Rest: " + d, d.size() == 1 && erste.getName().endsWith(".flac") && erste.getParentFile().getName().equals("Aufnahme Probe"));
        double lang = dauer(erste);
        pruefe(String.format("Datei: %.2f s, %s, Titel \"%s\", Album \"%s\"", lang, probe(erste, "stream=codec_name,sample_rate,channels"), probe(erste, "format_tags=title"), probe(erste, "format_tags=album")),
                lang > 2.3 && lang < 4.5 && probe(erste, "stream=codec_name,sample_rate,channels").equals("flac,48000,2") && probe(erste, "format_tags=title").startsWith("Recording ") && probe(erste, "format_tags=album").equals("Aufnahme Probe"));
        pruefe("Kassette: Seite A hat 3 Titel, B weiter 1, der neue ist der letzte", titel(Cassette.Side.A) == 3 && titel(Cassette.Side.B) == 1 && A.getAudioPlayersWithNoNoise().get(2).file.equals(erste));
        pruefe("Beschriftung bleibt, der neue Titel steht dabei: " + A.getHeaderLine() + " / " + A.getBodyText(), A.getHeaderLine().equals(kopf) && A.getBodyText().startsWith(text) && A.getBodyText().contains("Recording "));
        pruefe("Band steht am Anfang der Aufnahme (Stand " + c.getCurrentFrame() + ", Titelanfang " + A.getTrackStartFrame(2) + ", Titel " + A.getCurrentTrackIndex() + ")", c.getCurrentFrame() == A.getTrackStartFrame(2) + 1 && A.getCurrentTrackIndex() == 2);
        pruefe("Seiten weiter gleich lang", Math.abs(A.getDurationSeconds() - c.getCassetteSide(Cassette.Side.B).getDurationSeconds()) < 0.03);
        File bib = new File(heim, ".cassettelibrary.json");
        pruefe("Bibliothek sofort gespeichert, mit der neuen Datei", bib.isFile() && new String(Files.readAllBytes(bib.toPath()), "UTF-8").contains(erste.getName()));
        pruefe("kein Fehler gemeldet, kein ffmpeg uebrig", main.lastRecordingError == null && ffmpegReste() == 0);

        // --- Quelle der Aufnahme am Deck
        pruefe("Taste Quelle: stellt auf Mikrofon", druecke("Source of a take") && main.deckSettings.getRecordSource() == Recorder.Source.MICROPHONE && rec.getSource() == Recorder.Source.MICROPHONE);
        pruefe("Taste Quelle: stellt auf Rechner und Mikrofon zusammen", druecke("Source of a take") && main.deckSettings.getRecordSource() == Recorder.Source.BOTH && rec.getSource() == Recorder.Source.BOTH);
        pruefe("Taste Quelle: gemerkt fuer den naechsten Start", new iamd.cassetteplayer.model.DeckSettings().getRecordSource() == Recorder.Source.BOTH);
        pruefe("Taste Quelle: stellt zurueck auf den Rechner", druecke("Source of a take") && main.deckSettings.getRecordSource() == Recorder.Source.COMPUTER && rec.getSource() == Recorder.Source.COMPUTER);
        double spule2 = main.playerWidget.getRotation();
        Thread.sleep(300);
        pruefe("ohne Aufnahme stehen die Spulen", main.playerWidget.getRotation() == spule2);

        // --- die Aufnahme abspielen
        auf(() -> main.playerButtonWidget.doClick(Status.PLAY));
        boolean laut = warte(5, () -> pm.getStatus() == Status.PLAY && LevelMeter.getLevelDb(0) > -30);
        pruefe(String.format("Wiedergabe der Aufnahme: Pegel %.1f dB (die Testtitel liegen bei -78)", LevelMeter.getLevelDb(0)), laut);

        // --- Transporttaste waehrend der Aufnahme beendet nur die Aufnahme
        auf(() -> main.playerButtonWidget.doClick(Status.STOP));
        druecke("Record"); Thread.sleep(1700);
        auf(() -> main.playerButtonWidget.doClick(Status.PLAY));
        pruefe("Taste PLAY waehrend der Aufnahme: beendet sie, spielt nicht", warte(8, () -> !rec.isRecording()) && pm.getStatus() == Status.STOP && titel(Cassette.Side.A) == 4 && main.playerButtonWidget.getPressedButton() == null);

        // --- zu kurz: wird verworfen, ohne Fehler
        druecke("Record"); druecke("Record");
        boolean w1 = warte(8, () -> !rec.isRecording());
        pruefe("Aufnahme unter einer Sekunde wird verworfen (A " + titel(Cassette.Side.A) + ", Dateien " + dateien(ablage).size() + ", Fehler " + main.lastRecordingError + ")", w1 && titel(Cassette.Side.A) == 4 && dateien(ablage).size() == 2 && main.lastRecordingError == null);

        // --- auf Seite B
        auf(() -> main.playerButtonWidget.eject());
        auf(() -> { lib.setCurrentCassetteIndex(null, 0); c.setCurrentSide(Cassette.Side.B); });
        druecke("Record"); Thread.sleep(1600); druecke("Record");
        boolean w2 = warte(8, () -> !rec.isRecording());
        pruefe("Seite B: Aufnahme landet auf B (A " + titel(Cassette.Side.A) + ", B " + titel(Cassette.Side.B) + ", Seite " + c.getCurrentSide() + ", Zustand " + pm.getStatus() + ")", w2 && titel(Cassette.Side.B) == 2 && titel(Cassette.Side.A) == 4 && c.getCurrentSide() == Cassette.Side.B);

        // --- Auswerfen waehrend der Aufnahme
        druecke("Record"); Thread.sleep(1600);
        auf(() -> main.playerButtonWidget.eject());
        pruefe("Auswerfen waehrend der Aufnahme: Aufnahme ist auf der Kassette, Laufwerk leer", warte(8, () -> !rec.isRecording()) && titel(Cassette.Side.B) == 3 && pm.getStatus() == Status.MENU);
        auf(() -> { lib.setCurrentCassetteIndex(null, 0); c.setCurrentSide(Cassette.Side.A); });

        // --- Zeitgrenze
        System.setProperty("cassette.record.maxminutes", "0.04");
        druecke("Record");
        boolean selbst = warte(10, () -> !rec.isRecording());
        File letzte = dateien(ablage).get(dateien(ablage).size() - 1);
        pruefe(String.format("Zeitgrenze 2 s: endet von selbst, Datei %.2f s, auf der Kassette", dauer(letzte)), selbst && titel(Cassette.Side.A) == 5 && dauer(letzte) > 1.7 && dauer(letzte) < 2.9);
        System.clearProperty("cassette.record.maxminutes");

        // --- Programmende waehrend der Aufnahme
        druecke("Record"); Thread.sleep(1500);
        auf(() -> rec.stopAndWait());
        pruefe("Programmende: Aufnahme ist fertig, wenn stopAndWait zurueckkehrt (A " + titel(Cassette.Side.A) + ", Reste " + ffmpegReste() + ")", !rec.isRecording() && titel(Cassette.Side.A) == 6 && ffmpegReste() == 0);

        // --- Quelle faellt aus
        int vorher = dateien(ablage).size();
        System.setProperty("cassette.record.input", "-f lavfi -i gibtsnicht=1");
        druecke("Record");
        boolean w3 = warte(10, () -> !rec.isRecording());
        pruefe("kaputte Quelle: Fehler gemeldet (" + main.lastRecordingError + "), nichts abgelegt (A " + titel(Cassette.Side.A) + ", Dateien " + dateien(ablage).size() + " vorher " + vorher + ")", w3 && main.lastRecordingError != null && titel(Cassette.Side.A) == 6 && dateien(ablage).size() == vorher);
        System.setProperty("cassette.record.input", ton);
        druecke("Record"); Thread.sleep(1500); druecke("Record");
        pruefe("danach geht es wieder, der Fehler ist weg", warte(8, () -> !rec.isRecording()) && titel(Cassette.Side.A) == 7 && main.lastRecordingError == null);

        // --- Titelwechsel nach mehrfachem Neuaufbau der Seite: genau einen Titel weiter (vorher sprang das Laufwerk)
        int t1 = A.getTrackStartFrame(1);
        auf(() -> { c.setCurrentFrame(t1 - 50); main.playerButtonWidget.doClick(Status.PLAY); });
        boolean weiter = warte(6, () -> A.getCurrentTrackIndex() >= 1);
        Thread.sleep(700);
        int[] idx = { 0 }; auf(() -> idx[0] = A.getCurrentTrackIndex());
        pruefe("Titelende nach sieben Aenderungen der Seite: weiter bei Titel 2 (ist " + (idx[0] + 1) + ")", weiter && idx[0] == 1 && pm.getStatus() == Status.PLAY);
        auf(() -> main.playerButtonWidget.doClick(Status.STOP));

        // --- Leerkassette: aufnehmen, ohne vorher eine Musikdatei zu haben
        Cassette[] leer = { null };
        auf(() -> { leer[0] = Main.addBlankCassette(lib, pm, 46); lib.setCurrentCassetteIndex(null, lib.getCassettes().length - 1); });
        CassetteSide LA = leer[0].getCassetteSide(Cassette.Side.A), LB = leer[0].getCassetteSide(Cassette.Side.B);
        pruefe(String.format("Leerkassette C46 im Laufwerk: %.2f s je Seite, kein Titel", LA.getDurationSeconds()), lib.getCurrentCassette() == leer[0] && Math.abs(LA.getDurationSeconds() - 1380) < 0.05 && Math.abs(LB.getDurationSeconds() - 1380) < 0.05 && LA.getAudioPlayersWithNoNoise().isEmpty());
        pruefe("Leerkassette: REC startet die Aufnahme", druecke("Record") && rec.isRecording());
        Thread.sleep(2600);
        pruefe("Leerkassette: REC beendet die Aufnahme", druecke("Record") && warte(8, () -> !rec.isRecording()) && warte(8, () -> LA.getAudioPlayersWithNoNoise().size() == 1));
        File aufLeer = LA.getAudioPlayersWithNoNoise().isEmpty() ? null : LA.getAudioPlayersWithNoNoise().get(0).file;
        pruefe(String.format("Leerkassette: die Aufnahme ist der erste Titel der Seite A (%s), die Seite bleibt %.2f s lang, Seite B bleibt leer, der Name bleibt %s", aufLeer, LA.getDurationSeconds(), LA.getHeaderLine()),
                aufLeer != null && aufLeer.isFile() && aufLeer.getParentFile().equals(new File(ablage, "C46")) && LA.getAudioPlayers().get(0).file != null && Math.abs(LA.getDurationSeconds() - 1380) < 0.05
                && Math.abs(LB.getDurationSeconds() - 1380) < 0.05 && LB.getAudioPlayersWithNoNoise().isEmpty() && "C46".equals(LA.getHeaderLine()) && LA.getBodyText() != null && LA.getBodyText().startsWith("Recording "));
        int anfang = leer[0].getCurrentFrame();
        auf(() -> main.playerButtonWidget.doClick(Status.PLAY));
        pruefe("Leerkassette: das Band steht am Anfang der Aufnahme (" + anfang + ") und PLAY spielt sie", anfang <= 2 && warte(4, () -> pm.getStatus() == Status.PLAY && leer[0].getCurrentFrame() > anfang + 20));
        auf(() -> main.playerButtonWidget.doClick(Status.STOP));

        // --- Zwei Quellen zusammen: der Rechner (Testton 440 Hz) und das Mikrofon (Testton 1000 Hz) landen in einer Aufnahme
        System.setProperty("cassette.record.input2", "-readrate 1 -readrate_initial_burst 0.02 -f lavfi -i sine=frequency=1000:sample_rate=16000");
        auf(() -> { main.deckSettings.setRecordSource(Recorder.Source.BOTH); rec.setSource(Recorder.Source.BOTH); });
        pruefe("zwei Quellen: REC startet", druecke("Record") && rec.isRecording());
        Thread.sleep(3000);
        double sekBeide = rec.getSeconds();
        pruefe("zwei Quellen: REC beendet", druecke("Record") && warte(8, () -> !rec.isRecording()) && warte(8, () -> LA.getAudioPlayersWithNoNoise().size() == 2));
        File beide = LA.getAudioPlayersWithNoNoise().size() == 2 ? LA.getAudioPlayersWithNoNoise().get(1).file : null;
        double p440 = beide == null ? -99 : pegel(beide, 440), p1000 = beide == null ? -99 : pegel(beide, 1000), p700 = beide == null ? -99 : pegel(beide, 700);
        pruefe(String.format("zwei Quellen: %.2f s, in der Datei stecken beide Toene (440 Hz %.1f dB, 1000 Hz %.1f dB, dazwischen bei 700 Hz %.1f dB), Stereo 48 kHz: %s", sekBeide, p440, p1000, p700, beide == null ? "" : probe(beide, "stream=channels,sample_rate")),
                beide != null && sekBeide > 2.0 && sekBeide < 4.2 && p440 > -30 && p1000 > -30 && Math.abs(p440 - p1000) < 3 && p700 < -60 && probe(beide, "stream=channels,sample_rate").replace("\n", "").matches(".*(2,48000|48000,2).*"));
        auf(() -> { main.deckSettings.setRecordSource(Recorder.Source.COMPUTER); rec.setSource(Recorder.Source.COMPUTER); });
        System.clearProperty("cassette.record.input2");

        pruefe("am Ende: " + dateien(ablage).size() + " Dateien, alle .flac, kein ffmpeg uebrig", dateien(ablage).stream().allMatch(f -> f.getName().endsWith(".flac")) && ffmpegReste() == 0);
        auf(() -> { b[0] = male(); }); ImageIO.write(b[0], "png", new File(bilder, "aufnahme-fertig.png"));

        // Windows nimmt von den Toneingaengen auf, die ffmpeg dort auflistet
        java.util.List<Recorder.WindowsInput> eingaenge = Recorder.parseWindowsInputs(
                "[in#0 @ 0000026bbfb15cc0] Could not enumerate video devices (or none found).\n"
                + "[in#0 @ 0000026bbfb15cc0] \"Line In (High Definition Audio Device)\" (audio)\r\n"
                + "[in#0 @ 0000026bbfb15cc0]   Alternative name \"@device_cm_{33D9A762}\\wave_{3FCDFE55}\"\r\n"
                + "[dshow @ 1] \"USB Camera\" (video)\n[dshow @ 1]   Alternative name \"@device_pnp_x\"\n"
                + "[dshow @ 1] \"Stereomix (Realtek(R) Audio)\" (audio)\n[dshow @ 1]   Alternative name \"@device_cm_{33D9A762}\\wave_{AAAA}\"\n"
                + "[dshow @ 1] \"Mikrofon (USB \"Pro\")\" (audio)\nError opening input file dummy.\n");
        pruefe("Windows: drei Toneingaenge aus der Liste von ffmpeg gelesen, die Kamera nicht (" + eingaenge.size() + ")", eingaenge.size() == 3
                && eingaenge.get(0).name.equals("Line In (High Definition Audio Device)") && eingaenge.get(0).address.equals("@device_cm_{33D9A762}\\wave_{3FCDFE55}") && !eingaenge.get(0).isLoopback()
                && eingaenge.get(1).isLoopback() && eingaenge.get(1).address.endsWith("wave_{AAAA}")
                && eingaenge.get(2).name.equals("Mikrofon (USB \"Pro\")") && eingaenge.get(2).address.equals(eingaenge.get(2).name) && !eingaenge.get(2).isLoopback());

        // Ohne Eingang fuer den Rechnerton: klare Meldung statt eines Fehlers aus einem fehlenden Programm
        String system = System.getProperty("os.name");
        System.clearProperty("cassette.record.input");
        System.setProperty("os.name", "Windows 11");
        String meldung = null;
        try { new iamd.cassetteplayer.audio.Recorder().start(new File(ablage, "windows.flac"), null, null); }
        catch (java.io.IOException e) { meldung = e.getMessage(); }
        finally { System.setProperty("os.name", system); if (ton != null) System.setProperty("cassette.record.input", ton); }
        pruefe("Windows ohne Eingang fuer den Rechnerton: klare Meldung: " + meldung, meldung != null && meldung.startsWith("Windows offers no sound input here that carries what the computer is playing"));
        pruefe("Windows: keine Datei angelegt", !new File(ablage, "windows.flac").exists() && !new File(ablage, "windows.flac.part").exists());

        System.out.println("Ergebnis: " + ok + " ok, " + fehler + " Fehler");
        System.exit(fehler == 0 ? 0 : 1);
    }
}
