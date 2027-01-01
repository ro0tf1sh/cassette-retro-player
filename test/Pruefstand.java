import java.awt.Graphics2D;
import java.awt.event.*;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.*;
import javax.imageio.ImageIO;

import iamd.cassetteplayer.Cassette;
import iamd.cassetteplayer.model.*;
import iamd.cassetteplayer.serialize.CassetteLibrarySerialization;
import iamd.cassetteplayer.ui.CassetteLibraryWidget;

/** Pruefstand des Forks ohne Fenster: Regal rendern, Maus nachstellen, Speichern der Bibliothek pruefen.
 *  Aufruf mit -Djava.awt.headless=true -Duser.home=PROBEORDNER (dort liegt eine KOPIE der Bibliothek). Argument: Bildordner. */
public class Pruefstand
{
    static int ok = 0, fehler = 0;
    // ---- Messwerkzeug fuer die Bandstufe: Toene als Stereo-Samples, Pegel eines Tons, Effektivwert, Tonhoehenschwankung
    static short[] ton(double hertz, double hoehe, double sekunden, int fs, int kanaele)
    {
        short[] p = new short[(int) (sekunden * fs) * kanaele];
        for (int i = 0; i < p.length / kanaele; i ++) for (int c = 0; c < kanaele; c ++) p[i * kanaele + c] = (short) Math.round(32767 * hoehe * Math.sin(2 * Math.PI * hertz * i / fs));
        return p;
    }
    /** Pegel des Tons dieser Frequenz in dB unter Vollaussteuerung, linker Kanal, zweite Haelfte. Gemittelt ueber kurze
     *  Fenster (2048 Samples), damit die gewollte Tonhoehenschwankung den Ton nicht aus dem Messfenster schiebt. */
    static double tonDb(short[] p, int kanaele, double hertz, int fs)
    {
        int alle = p.length / kanaele, n = 2048, fenster = 0; double leistung = 0;
        for (int ab = alle / 2; ab + n <= alle; ab += n / 2, fenster ++)
        {
            double re = 0, im = 0;
            for (int i = 0; i < n; i ++)
            {
                double s = p[(ab + i) * kanaele] / 32768.0, w = 0.5 - 0.5 * Math.cos(2 * Math.PI * i / n);
                re += s * w * Math.cos(2 * Math.PI * hertz * i / fs); im += s * w * Math.sin(2 * Math.PI * hertz * i / fs);
            }
            leistung += 16 * (re * re + im * im) / ((double) n * n);
        }
        return 10 * Math.log10(Math.max(1e-18, leistung / Math.max(1, fenster)));
    }
    /** Pegel eines einzelnen Tons ueber seinen Effektivwert (zweite Haelfte, alle Kanaele), in dB unter Vollaussteuerung als Spitze. */
    static double spitzeDb(short[] p) { return effektivDb(p, p.length / 2) + 3.0103; }
    static double effektivDb(short[] p, int ab)
    {
        double q = 0; for (int i = ab; i < p.length; i ++) q += (p[i] / 32768.0) * (p[i] / 32768.0);
        return 10 * Math.log10(Math.max(1e-12, q / (p.length - ab)));
    }
    /** Groesste Abweichung der Tonhoehe vom Soll, als Teil von 1 (0.001 = 0,1 %), ab 0,3 s, linker Kanal. */
    static double schwankung(short[] p, int kanaele, double hertz, int fs)
    {
        int block = fs / 100, bloecke = p.length / kanaele / block;
        double vor = 0, summe = 0, groesste = 0; java.util.ArrayList<Double> f = new java.util.ArrayList<>();
        for (int b = 0; b < bloecke; b ++)
        {
            double re = 0, im = 0;
            for (int i = 0; i < block; i ++) { int k = b * block + i; double s = p[k * kanaele] / 32768.0; re += s * Math.cos(2 * Math.PI * hertz * k / fs); im -= s * Math.sin(2 * Math.PI * hertz * k / fs); }
            double phase = Math.atan2(im, re), d = phase - vor; vor = phase;
            while (d > Math.PI) d -= 2 * Math.PI; while (d < -Math.PI) d += 2 * Math.PI;
            if (b >= 30) f.add(d / (2 * Math.PI) * 100 / hertz);
        }
        for (double d : f) summe += d; double mitte = summe / f.size();
        for (double d : f) groesste = Math.max(groesste, Math.abs(d - mitte));
        return groesste;
    }
    static short[] durchsBand(short[] ein, int kanaele, int fs, iamd.cassetteplayer.audio.TapeStage.Tape band, boolean dolby)
    {
        iamd.cassetteplayer.audio.TapeStage.configure(true, band, dolby); iamd.cassetteplayer.audio.TapeStage.reset();
        short[] p = ein.clone();
        // in Stuecken wie beim Abspielen, nicht in einem Zug
        for (int ab = 0; ab < p.length; ab += 2304) { short[] s = java.util.Arrays.copyOfRange(p, ab, Math.min(p.length, ab + 2304)); iamd.cassetteplayer.audio.TapeStage.process(s, s.length, kanaele, fs); System.arraycopy(s, 0, p, ab, s.length); }
        return p;
    }

    static void pruefe(String was, boolean bedingung) { if (bedingung) ok ++; else fehler ++; System.out.println((bedingung ? "ok     " : "FEHLER ") + was); }

    static void bild(CassetteLibraryWidget w, File ziel) throws Exception
    {
        BufferedImage b = new BufferedImage(w.getWidth(), w.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D g = b.createGraphics(); w.paint(g); g.dispose();
        ImageIO.write(b, "png", ziel);
    }

    public static void main(String[] a) throws Exception
    {
        // Ein Fehler im Pruefstand selbst beendet den Lauf, statt ihn bis zur Zeitgrenze haengen zu lassen
        Thread.setDefaultUncaughtExceptionHandler((faden, fehler) -> { fehler.printStackTrace(); if (faden.getName().equals("main")) Runtime.getRuntime().halt(3); });
        File bilder = new File(a[0]); bilder.mkdirs();
        Path datei = Paths.get(System.getProperty("user.home"), ".cassettelibrary.json");
        CassetteLibraryDataModel lib = new CassetteLibraryDataModel();
        CassettePlayerDataModel player = new CassettePlayerDataModel();
        CassetteLibrarySerialization.open(player, lib);
        int n = lib.getCassettes().length;
        pruefe("Bibliothek geladen, Kassetten: " + n, n > 0);

        CassetteLibraryWidget w = new CassetteLibraryWidget(lib);
        w.setSize(1400, 900);
        final MouseEvent[] gemeldet = { null }; final int[] anzahl = { 0 };
        lib.addListener(new CassetteLibraryDataModel.Listener() {
            public void onCasseteListUpdated() {}
            public void onCasseteClicked(MouseEvent e, Cassette c) { gemeldet[0] = e; anzahl[0] ++; }
        });
        bild(w, new File(bilder, "regal-1-oben.png"));
        pruefe("Spalten = 4", w.getColumns() == 4);

        // Maus ueber das zweite Feld der ersten Reihe (im ersten steht die Flaeche fuer Neues, also Kassette 1), dann neu zeichnen (das Zeichnen bestimmt, was unter der Maus liegt)
        int x = 1400 / 4 + 175, y = 110;
        for (MouseMotionListener l : w.getMouseMotionListeners()) l.mouseMoved(new MouseEvent(w, MouseEvent.MOUSE_MOVED, 0, 0, x, y, 0, false));
        bild(w, new File(bilder, "regal-2-maus.png"));
        // Rechtsklick wie unter Linux: Menue-Signal beim Druecken, nicht beim Loslassen
        for (MouseListener l : w.getMouseListeners()) l.mousePressed(new MouseEvent(w, MouseEvent.MOUSE_PRESSED, 0, InputEvent.BUTTON3_DOWN_MASK, x, y, 1, true, MouseEvent.BUTTON3));
        pruefe("Rechtsklick meldet Menue-Signal", anzahl[0] == 1 && gemeldet[0] != null && gemeldet[0].isPopupTrigger());
        for (MouseListener l : w.getMouseListeners()) l.mouseReleased(new MouseEvent(w, MouseEvent.MOUSE_RELEASED, 0, 0, x, y, 1, false, MouseEvent.BUTTON3));
        pruefe("Loslassen der rechten Taste oeffnet keine Kassette", anzahl[0] == 1);
        for (MouseListener l : w.getMouseListeners()) l.mouseReleased(new MouseEvent(w, MouseEvent.MOUSE_RELEASED, 0, 0, x, y, 1, false, MouseEvent.BUTTON1));
        pruefe("Linksklick oeffnet die Kassette", anzahl[0] == 2 && !gemeldet[0].isPopupTrigger() && lib.getCurrentCassette() == lib.getCassettes()[0]);

        // Mausrad: 12 Rasten nach unten, dann weit ueber das Ende hinaus
        for (int i = 0; i < 12; i ++) for (MouseWheelListener l : w.getMouseWheelListeners()) l.mouseWheelMoved(new MouseWheelEvent(w, MouseEvent.MOUSE_WHEEL, 0, 0, x, y, 0, false, MouseWheelEvent.WHEEL_UNIT_SCROLL, 3, 1));
        bild(w, new File(bilder, "regal-3-gescrollt.png"));
        for (int i = 0; i < 400; i ++) for (MouseWheelListener l : w.getMouseWheelListeners()) l.mouseWheelMoved(new MouseWheelEvent(w, MouseEvent.MOUSE_WHEEL, 0, 0, x, y, 0, false, MouseWheelEvent.WHEEL_UNIT_SCROLL, 3, 1));
        bild(w, new File(bilder, "regal-4-ende.png"));
        // Strg + Mausrad: mehr Spalten, danach zurueck
        for (MouseWheelListener l : w.getMouseWheelListeners()) l.mouseWheelMoved(new MouseWheelEvent(w, MouseEvent.MOUSE_WHEEL, 0, InputEvent.CTRL_DOWN_MASK, x, y, 0, false, MouseWheelEvent.WHEEL_UNIT_SCROLL, 3, 1));
        pruefe("Strg+Mausrad: 5 Spalten", w.getColumns() == 5);
        w.setColumns(4);
        // Pfeiltasten-Auswahl bis zur letzten Kassette muss mitscrollen und darf nicht abstuerzen
        w.selectLastCassette(); w.selectAnotherCassette(0, -1); w.selectAnotherCassette(1, 0);
        bild(w, new File(bilder, "regal-5-tasten.png"));

        // Speichern 0: eine Bibliothek im Format von 0.1.2 (nur Pfade) wird einmal mit den Titeldaten gespeichert,
        // damit der naechste Start nicht wieder jede Datei lesen muss. Eine im neuen Format bleibt, wie sie ist.
        boolean alt = !new String(Files.readAllBytes(datei), "UTF-8").contains("\"totalFrameCount\"");
        CassetteLibrarySerialization.save(lib);
        pruefe("erstes Speichern: Titeldaten stehen in der Datei" + (alt ? " (war altes Format, umgewandelt)" : ""), new String(Files.readAllBytes(datei), "UTF-8").contains("\"totalFrameCount\""));
        // Speichern 1: nichts geaendert, Datei darf nicht angefasst werden
        long m0 = Files.getLastModifiedTime(datei).toMillis(); byte[] b0 = Files.readAllBytes(datei);
        Thread.sleep(1100);
        CassetteLibrarySerialization.save(lib);
        pruefe("unveraendert: Datei nicht angefasst", Files.getLastModifiedTime(datei).toMillis() == m0 && java.util.Arrays.equals(b0, Files.readAllBytes(datei)));
        // Speichern 2: fremde Aenderung waehrend der Player offen ist und der Player hat selbst geaendert
        Files.write(datei, (new String(b0, "UTF-8") + "\n").getBytes("UTF-8"));
        byte[] fremd = Files.readAllBytes(datei);
        lib.removeCassette(lib.getCassettes()[n - 1]);
        try { CassetteLibrarySerialization.save(lib); } catch (java.awt.HeadlessException e) { /* der Hinweisdialog kann ohne Bildschirm nicht erscheinen */ }
        pruefe("fremde Aenderung bleibt stehen", java.util.Arrays.equals(fremd, Files.readAllBytes(datei)));
        long kopien; try (var s = Files.list(datei.getParent())) { kopien = s.filter(p -> p.getFileName().toString().startsWith(".cassettelibrary.json.player-")).count(); }
        pruefe("Stand des Players als Kopie daneben gesichert", kopien == 1);
        // Speichern 3: frisch laden, aendern, speichern -> Datei ersetzt, gueltig, kein Rest
        Files.write(datei, b0);
        CassetteLibraryDataModel lib2 = new CassetteLibraryDataModel();
        CassetteLibrarySerialization.open(new CassettePlayerDataModel(), lib2);
        lib2.removeCassette(lib2.getCassettes()[n - 1]);
        CassetteLibrarySerialization.save(lib2);
        CassetteLibraryDataModel lib3 = new CassetteLibraryDataModel();
        CassetteLibrarySerialization.open(new CassettePlayerDataModel(), lib3);
        pruefe("geaendert: gespeichert und wieder lesbar, Kassetten: " + lib3.getCassettes().length, lib3.getCassettes().length == n - 1);
        long reste; try (var s = Files.list(datei.getParent())) { reste = s.filter(p -> p.getFileName().toString().endsWith(".tmp")).count(); }
        pruefe("keine Zwischendatei uebrig", reste == 0);
        // Leerkassette: ein Band ohne Musikdatei, in der Laenge, die draufsteht
        pruefe("ohne Leerkassette steht keine Bandlaenge in der Datei", !new String(Files.readAllBytes(datei), "UTF-8").contains("tapeMinutes"));
        long t0 = System.nanoTime();
        iamd.cassetteplayer.Cassette leer = iamd.cassetteplayer.Main.addBlankCassette(lib3, new CassettePlayerDataModel(), 60);
        long ms = (System.nanoTime() - t0) / 1000000;
        iamd.cassetteplayer.CassetteSide la = leer.getCassetteSide(iamd.cassetteplayer.Cassette.Side.A), lb = leer.getCassetteSide(iamd.cassetteplayer.Cassette.Side.B);
        pruefe(String.format("Leerkassette C60 im Regal: Seiten %.2f s und %.2f s Leerband, kein Titel, Name %s, angelegt in %d ms", la.getDurationSeconds(), lb.getDurationSeconds(), la.getHeaderLine(), ms),
                Math.abs(la.getDurationSeconds() - 1800) < 0.05 && Math.abs(lb.getDurationSeconds() - 1800) < 0.05 && la.getAudioPlayersWithNoNoise().isEmpty() && lb.getAudioPlayersWithNoNoise().isEmpty()
                && "C60".equals(la.getHeaderLine()) && "C60".equals(lb.getHeaderLine()) && leer.getTapeMinutes() == 60 && lib3.getCassettes().length == n && lib3.getCassettes()[n - 1] == leer && ms < 5000);
        leer.setProgress(0.25);
        CassetteLibrarySerialization.save(lib3);
        CassetteLibraryDataModel lib4 = new CassetteLibraryDataModel();
        CassetteLibrarySerialization.open(new CassettePlayerDataModel(), lib4);
        iamd.cassetteplayer.Cassette wieder = lib4.getCassettes().length == n ? lib4.getCassettes()[n - 1] : null;
        pruefe("Leerkassette gespeichert und wieder gelesen: Laenge, Name und Bandstelle bleiben", wieder != null && wieder.getTapeMinutes() == 60
                && Math.abs(wieder.getCassetteSide(iamd.cassetteplayer.Cassette.Side.A).getDurationSeconds() - 1800) < 0.05 && Math.abs(wieder.getCassetteSide(iamd.cassetteplayer.Cassette.Side.B).getDurationSeconds() - 1800) < 0.05
                && "C60".equals(wieder.getCassetteSide(iamd.cassetteplayer.Cassette.Side.A).getHeaderLine()) && wieder.getCassetteSide(iamd.cassetteplayer.Cassette.Side.A).getAudioPlayersWithNoNoise().isEmpty()
                && Math.abs(wieder.getProgress() - 0.25) < 0.001);
        pruefe("die uebrigen Kassetten sind unveraendert wieder da", lib4.getCassettes().length == n && lib4.getCassettes()[0].getTapeMinutes() == 0
                && Math.abs(lib4.getCassettes()[0].getCassetteSide(iamd.cassetteplayer.Cassette.Side.A).getDurationSeconds() - lib3.getCassettes()[0].getCassetteSide(iamd.cassetteplayer.Cassette.Side.A).getDurationSeconds()) < 0.001);
        boolean falsch = false; try { iamd.cassetteplayer.Cassette.createBlank(new CassettePlayerDataModel(), 0); } catch (IllegalArgumentException e) { falsch = true; }
        pruefe("eine Leerkassette ohne Laenge wird abgelehnt", falsch);
        // --- Eingebaute Bandstufe: gemessen an Testtoenen, ohne Tonausgabe
        {
            final int fs = 48000;
            iamd.cassetteplayer.audio.TapeStage.Tape I = iamd.cassetteplayer.audio.TapeStage.Tape.I, II = iamd.cassetteplayer.audio.TapeStage.Tape.II, IV = iamd.cassetteplayer.audio.TapeStage.Tape.IV;
            short[] leise = ton(1000, 0.1, 2, fs, 2), laut = ton(1000, 0.9, 2, fs, 2), hoch = ton(15000, 0.1, 2, fs, 2), tief = ton(90, 0.1, 3, fs, 2), still = new short[4 * fs], pruefton = ton(3000, 0.3, 4, fs, 2);

            iamd.cassetteplayer.audio.TapeStage.configure(false, I, true); iamd.cassetteplayer.audio.TapeStage.reset();
            short[] aus = laut.clone(); iamd.cassetteplayer.audio.TapeStage.process(aus, aus.length, 2, fs);
            pruefe("Bandstufe aus: der Ton bleibt Bit fuer Bit gleich", java.util.Arrays.equals(aus, laut));

            double l1 = spitzeDb(durchsBand(leise, 2, fs, I, true));
            pruefe(String.format("Bandstufe, leiser Ton 1 kHz bei -20 dB: kommt mit %.2f dB heraus (unveraendert laut)", l1), Math.abs(l1 + 20) < 0.5);

            double[] druck = new double[3], klirr = new double[3], hoehen = new double[3], rausch = new double[3], gleichlauf = new double[3]; int k = 0;
            for (iamd.cassetteplayer.audio.TapeStage.Tape band : new iamd.cassetteplayer.audio.TapeStage.Tape[] { I, II, IV })
            {
                short[] durch = durchsBand(laut, 2, fs, band, true);
                druck[k] = tonDb(durch, 2, 1000, fs) - tonDb(laut, 2, 1000, fs); klirr[k] = tonDb(durch, 2, 3000, fs) - tonDb(durch, 2, 1000, fs);
                hoehen[k] = spitzeDb(durchsBand(hoch, 2, fs, band, true)) + 20;
                rausch[k] = effektivDb(durchsBand(still, 2, fs, band, false), fs);
                gleichlauf[k] = schwankung(durchsBand(pruefton, 2, fs, band, true), 2, 3000, fs); k ++;
            }
            double[] hoehenDruck = new double[3]; short[] hochLaut = ton(8000, 0.7, 2, fs, 2), hochLeise = ton(8000, 0.07, 2, fs, 2); k = 0;
            for (iamd.cassetteplayer.audio.TapeStage.Tape band : new iamd.cassetteplayer.audio.TapeStage.Tape[] { I, II, IV })
            { hoehenDruck[k ++] = (tonDb(durchsBand(hochLaut, 2, fs, band, true), 2, 8000, fs) - tonDb(hochLaut, 2, 8000, fs)) - (tonDb(durchsBand(hochLeise, 2, fs, band, true), 2, 8000, fs) - tonDb(hochLeise, 2, 8000, fs)); }
            pruefe(String.format("Bandstufe, lauter Ton 1 kHz: Saettigung drueckt die Spitze um %.1f / %.1f / %.1f dB (I / II / IV)", druck[0], druck[1], druck[2]), druck[0] < druck[1] && druck[1] < druck[2] && druck[0] > -2 && druck[2] < 0.5);
            pruefe(String.format("Bandstufe, lauter Ton 8 kHz: Hoehen saettigen viel frueher, gedrueckt um %.1f / %.1f / %.1f dB (I / II / IV)", hoehenDruck[0], hoehenDruck[1], hoehenDruck[2]),
                    hoehenDruck[0] < druck[0] - 2 && hoehenDruck[0] < hoehenDruck[1] - 0.5 && hoehenDruck[1] < hoehenDruck[2] - 0.3 && hoehenDruck[0] > -12);
            pruefe(String.format("Bandstufe, lauter Ton: dritte Oberwelle bei %.1f / %.1f / %.1f dB unter dem Ton, Sorte I verzerrt am meisten", klirr[0], klirr[1], klirr[2]), klirr[0] > klirr[1] + 2 && klirr[1] > klirr[2] + 2 && klirr[0] < -15 && klirr[0] > -40);
            pruefe(String.format("Bandstufe, 15 kHz: %.1f / %.1f / %.1f dB, Sorte I verliert die meisten Hoehen", hoehen[0], hoehen[1], hoehen[2]), hoehen[0] < hoehen[1] - 0.8 && hoehen[1] < hoehen[2] - 0.5 && hoehen[0] < -3 && hoehen[2] > -3);
            double bass = spitzeDb(durchsBand(tief, 2, fs, I, true)) + 20;
            pruefe(String.format("Bandstufe, 90 Hz: um %.2f dB angehoben (Kopfspiegelresonanz)", bass), bass > 1.0 && bass < 2.0);
            double mitDolby = effektivDb(durchsBand(still, 2, fs, I, true), fs);
            double zischen = tonDb(durchsBand(still, 2, fs, I, false), 2, 8000, fs) - tonDb(durchsBand(still, 2, fs, I, true), 2, 8000, fs);
            pruefe(String.format("Bandstufe, Rauschen bei Stille: %.1f / %.1f / %.1f dB (I / II / IV); Rauschunterdrueckung nimmt bei 8 kHz %.1f dB weg, insgesamt %.1f dB", rausch[0], rausch[1], rausch[2], zischen, rausch[0] - mitDolby),
                    Math.abs(rausch[0] + 60) < 1.5 && Math.abs(rausch[1] + 63) < 1.5 && Math.abs(rausch[2] + 65) < 1.5 && Math.abs(zischen - 10) < 1 && rausch[0] - mitDolby > 3);
            short[] brumm = ton(100, 0.9, 3, fs, 2);
            double atmen = tonDb(durchsBand(brumm, 2, fs, I, false), 2, 8050, fs) - tonDb(durchsBand(new short[brumm.length], 2, fs, I, false), 2, 8050, fs);
            pruefe(String.format("Bandstufe: das Rauschen steigt mit lauter Musik um %.1f dB (Modulationsrauschen)", atmen), atmen > 6 && atmen < 20);
            short[] nurLinks = laut.clone(); for (int i = 1; i < nurLinks.length; i += 2) nurLinks[i] = 0;
            short[] ueber = durchsBand(nurLinks, 2, fs, I, true), rechts = new short[ueber.length]; for (int i = 0; i + 1 < ueber.length; i += 2) rechts[i] = ueber[i + 1];
            double sprechen = tonDb(rechts, 2, 1000, fs) - tonDb(ueber, 2, 1000, fs);
            pruefe(String.format("Bandstufe: der linke Kanal ist im rechten mit %.1f dB zu hoeren (Uebersprechen)", sprechen), Math.abs(sprechen + 42) < 2);
            // TUBE: nur die Waerme. Saettigung und Bass wie Sorte I, sonst nichts vom Band
            {
                iamd.cassetteplayer.audio.TapeStage.Tape TUBE = iamd.cassetteplayer.audio.TapeStage.Tape.TUBE;
                short[] durchTube = durchsBand(laut, 2, fs, TUBE, true);
                double druckTube = tonDb(durchTube, 2, 1000, fs) - tonDb(laut, 2, 1000, fs), klirrTube = tonDb(durchTube, 2, 3000, fs) - tonDb(durchTube, 2, 1000, fs);
                pruefe(String.format("TUBE, lauter Ton 1 kHz: Saettigung %.1f dB und dritte Oberwelle %.1f dB, wie Sorte I (%.1f und %.1f)", druckTube, klirrTube, druck[0], klirr[0]), Math.abs(druckTube - druck[0]) < 0.3 && Math.abs(klirrTube - klirr[0]) < 1.5);
                double bassTube = spitzeDb(durchsBand(tief, 2, fs, TUBE, true)) + 20;
                pruefe(String.format("TUBE, 90 Hz: um %.2f dB angehoben, wie Sorte I", bassTube), Math.abs(bassTube - bass) < 0.2);
                double hoehenTube = spitzeDb(durchsBand(hoch, 2, fs, TUBE, true)) + 20;
                pruefe(String.format("TUBE, 15 kHz: %.1f dB, die Hoehen bleiben (Sorte I %.1f dB)", hoehenTube, hoehen[0]), hoehenTube > -1.0 && hoehenTube < 0.5);
                short[] stilleTube = durchsBand(still, 2, fs, TUBE, false); int lautestes = 0; for (int i = 2 * fs; i < stilleTube.length; i ++) lautestes = Math.max(lautestes, Math.abs(stilleTube[i]));
                pruefe("TUBE, Stille: kein Rauschen, groesster Wert nach der ersten Sekunde " + lautestes + " von 32768, auch ohne Rauschunterdrueckung", lautestes <= 1);
                double gleichlaufTube = schwankung(durchsBand(pruefton, 2, fs, TUBE, true), 2, 3000, fs);
                pruefe(String.format("TUBE, Gleichlauf: Schwankung %.4f %% (Sorte I %.4f %%), nichts leiert", gleichlaufTube, gleichlauf[0]), gleichlaufTube < gleichlauf[0] / 20);
                short[] ueberTube = durchsBand(nurLinks, 2, fs, TUBE, true); int rechtsLautestes = 0; for (int i = 2 * fs + 1; i < ueberTube.length; i += 2) rechtsLautestes = Math.max(rechtsLautestes, Math.abs(ueberTube[i]));
                pruefe("TUBE: kein Uebersprechen, der rechte Kanal bleibt nach der ersten Sekunde bei " + rechtsLautestes + " von 32768", rechtsLautestes <= 1);
                short[] langTube = durchsBand(ton(1000, 0.3, 120, fs, 2), 2, fs, TUBE, true); double kleinstes = 1e9, groesstes = -1e9;
                for (int st = 50; st < langTube.length / 2 / 480; st ++) { double q = 0; for (int i = 0; i < 480; i ++) { double v = langTube[(st * 480 + i) * 2] / 32768.0; q += v * v; } double db = 10 * Math.log10(q / 480 + 1e-12); kleinstes = Math.min(kleinstes, db); groesstes = Math.max(groesstes, db); }
                pruefe(String.format("TUBE: in zwei Minuten kein Aussetzer, die Lautstaerke schwankt um %.3f dB", groesstes - kleinstes), groesstes - kleinstes < 0.05);
            }
            // Aussetzer: zwei Minuten Dauerton, die Lautstaerke in Stuecken von 10 ms
            long vorher = System.nanoTime(); short[] lang = durchsBand(ton(1000, 0.3, 120, fs, 2), 2, fs, I, true); double rechenzeit = (System.nanoTime() - vorher) / 1e9;
            int aussetzer = 0; double tiefster = 0, mittel = 0; boolean drin = false; int stuecke = lang.length / 2 / 480; double[] laute = new double[stuecke];
            for (int s = 0; s < stuecke; s ++) { double q = 0; for (int i = 0; i < 480; i ++) { double v = lang[(s * 480 + i) * 2] / 32768.0; q += v * v; } laute[s] = 10 * Math.log10(q / 480 + 1e-12); if (s >= 50) mittel += laute[s]; }
            mittel /= stuecke - 50;
            for (int s = 50; s < stuecke; s ++) { double d = laute[s] - mittel; tiefster = Math.min(tiefster, d); if (d < -0.5 && !drin) { aussetzer ++; drin = true; } else if (d > -0.2) drin = false; }
            pruefe(String.format("Bandstufe, Sorte I: in zwei Minuten %d kurze Aussetzer, der tiefste nimmt %.1f dB weg", aussetzer, -tiefster), aussetzer >= 1 && aussetzer <= 12 && tiefster > -3.3);
            pruefe(String.format("Bandstufe: zwei Minuten Stereo sind in %.1f s gerechnet (%.0f mal schneller als das Abspielen)", rechenzeit, 120 / rechenzeit), 120 / rechenzeit > 8);
            pruefe(String.format("Bandstufe, Gleichlauf: Tonhoehe schwankt um hoechstens %.3f / %.3f / %.3f %% (I / II / IV)", gleichlauf[0] * 100, gleichlauf[1] * 100, gleichlauf[2] * 100),
                    gleichlauf[0] > 0.0010 && gleichlauf[0] < 0.0022 && gleichlauf[0] > gleichlauf[2] + 0.0002 && gleichlauf[2] > 0.0006);

            short[] alsShort = durchsBand(laut, 2, fs, II, true);
            iamd.cassetteplayer.audio.TapeStage.configure(true, II, true); iamd.cassetteplayer.audio.TapeStage.reset();
            byte[] alsByte = new byte[laut.length * 2]; for (int i = 0; i < laut.length; i ++) { alsByte[2 * i] = (byte) laut[i]; alsByte[2 * i + 1] = (byte) (laut[i] >> 8); }
            for (int ab = 0; ab < alsByte.length; ab += 4608) { byte[] s = java.util.Arrays.copyOfRange(alsByte, ab, Math.min(alsByte.length, ab + 4608)); iamd.cassetteplayer.audio.TapeStage.process(s, s.length, 2, fs); System.arraycopy(s, 0, alsByte, ab, s.length); }
            boolean gleichB = true; for (int i = 0; i < laut.length; i ++) gleichB &= alsShort[i] == (short) ((alsByte[2 * i] & 0xff) | (alsByte[2 * i + 1] << 8));
            pruefe("Bandstufe: beide Tonwege (MP3 und ffmpeg) liefern dasselbe", gleichB);

            double mono = spitzeDb(durchsBand(ton(1000, 0.1, 2, 44100, 1), 1, 44100, I, true));
            pruefe(String.format("Bandstufe: Mono mit 44,1 kHz geht, 1 kHz bei %.2f dB", mono), Math.abs(mono + 20) < 0.5);

            // Einschalten mitten im Ton: kein Knack, der Ton blendet ueber
            iamd.cassetteplayer.audio.TapeStage.configure(false, I, true); iamd.cassetteplayer.audio.TapeStage.reset();
            short[] um = ton(200, 0.5, 1, fs, 2), vorn = java.util.Arrays.copyOfRange(um, 0, fs), hinten = java.util.Arrays.copyOfRange(um, fs, 2 * fs);
            iamd.cassetteplayer.audio.TapeStage.process(vorn, vorn.length, 2, fs);
            iamd.cassetteplayer.audio.TapeStage.configure(true, I, true);
            iamd.cassetteplayer.audio.TapeStage.process(hinten, hinten.length, 2, fs);
            int sprung = Math.abs(hinten[0] - vorn[vorn.length - 2]), groesster = 0; for (int i = 2; i < hinten.length; i += 2) groesster = Math.max(groesster, Math.abs(hinten[i] - hinten[i - 2]));
            pruefe("Bandstufe: Einschalten mitten im Ton ohne Knack (groesster Schritt " + Math.max(sprung, groesster) + " von 32768)", java.util.Arrays.equals(vorn, java.util.Arrays.copyOfRange(um, 0, fs)) && Math.max(sprung, groesster) < 700);
            iamd.cassetteplayer.audio.TapeStage.configure(false, I, true); iamd.cassetteplayer.audio.TapeStage.reset();
        }
        // Gezogene Dateien: Adressen, wie Dateimanager sie schicken, auch mit nicht maskierten eckigen Klammern
        var gezogen = iamd.cassetteplayer.ui.FileDropZone.parseUriList(
                "file:///home/x/Musik/Aitch,%20AJ%20-%20TEST%20(feat.%20AJ)%20[eoB_zDaBR88].opus\r\n"
                + "# Kommentar\r\nfile:///tmp/B%C3%A4r%20%E2%9A%A1%20100%25.mp3\r\nfile://localhost/tmp/a+b.flac\r\n"
                + "file://anderer-rechner/tmp/c.mp3\r\nhttps://example.org/d.mp3\r\n/tmp/e f.ogg\r\nfile:/tmp/50%.wav\r\n");
        String[] erwartet = { "/home/x/Musik/Aitch, AJ - TEST (feat. AJ) [eoB_zDaBR88].opus", "/tmp/B\u00e4r \u26a1 100%.mp3", "/tmp/a+b.flac", "/tmp/e f.ogg", "/tmp/50%.wav" };
        boolean gleich = gezogen.size() == erwartet.length;
        for (int i = 0; gleich && i < erwartet.length; i ++) gleich = gezogen.get(i).getPath().equals(erwartet[i]);
        pruefe("gezogene Dateien: eckige Klammern, Umlaute, fremde Rechner und Webadressen richtig gelesen, Dateien: " + gezogen.size(), gleich);
        System.out.println("Ergebnis: " + ok + " ok, " + fehler + " Fehler");
        System.exit(fehler == 0 ? 0 : 1);
    }
}
