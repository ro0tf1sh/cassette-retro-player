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

        // Maus ueber die zweite Kassette der ersten Reihe, dann neu zeichnen (das Zeichnen bestimmt, was unter der Maus liegt)
        int x = 1400 / 4 + 175, y = 110;
        for (MouseMotionListener l : w.getMouseMotionListeners()) l.mouseMoved(new MouseEvent(w, MouseEvent.MOUSE_MOVED, 0, 0, x, y, 0, false));
        bild(w, new File(bilder, "regal-2-maus.png"));
        // Rechtsklick wie unter Linux: Menue-Signal beim Druecken, nicht beim Loslassen
        for (MouseListener l : w.getMouseListeners()) l.mousePressed(new MouseEvent(w, MouseEvent.MOUSE_PRESSED, 0, InputEvent.BUTTON3_DOWN_MASK, x, y, 1, true, MouseEvent.BUTTON3));
        pruefe("Rechtsklick meldet Menue-Signal", anzahl[0] == 1 && gemeldet[0] != null && gemeldet[0].isPopupTrigger());
        for (MouseListener l : w.getMouseListeners()) l.mouseReleased(new MouseEvent(w, MouseEvent.MOUSE_RELEASED, 0, 0, x, y, 1, false, MouseEvent.BUTTON3));
        pruefe("Loslassen der rechten Taste oeffnet keine Kassette", anzahl[0] == 1);
        for (MouseListener l : w.getMouseListeners()) l.mouseReleased(new MouseEvent(w, MouseEvent.MOUSE_RELEASED, 0, 0, x, y, 1, false, MouseEvent.BUTTON1));
        pruefe("Linksklick oeffnet die Kassette", anzahl[0] == 2 && !gemeldet[0].isPopupTrigger() && lib.getCurrentCassette() == lib.getCassettes()[1]);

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
