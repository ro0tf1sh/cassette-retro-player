import java.awt.Component;
import java.io.File;
import java.util.*;
import javax.swing.*;

import iamd.cassetteplayer.Cassette;
import iamd.cassetteplayer.CassettePainter;
import iamd.cassetteplayer.Main;
import iamd.cassetteplayer.audio.Loudness;
import iamd.cassetteplayer.model.*;
import iamd.cassetteplayer.ui.*;

/** Menues des Regals, und dass weder Menue noch Start auf langsame Dateien (Netzlaufwerk) warten.
 *  Argument: Ordner mit den Testtoenen. */
public class PruefstandMenue
{
    static int ok = 0, fehler = 0;
    static void pruefe(String was, boolean b) { if (b) ok ++; else fehler ++; System.out.println((b ? "ok     " : "FEHLER ") + was); }
    interface Tun { void tun() throws Exception; }
    static void auf(Tun t) throws Exception { SwingUtilities.invokeAndWait(() -> { try { t.tun(); } catch (Exception e) { throw new RuntimeException(e); } }); }

    /** Eine Datei, deren Abfrage so lange dauert wie auf einem Netzlaufwerk ohne gemerkte Ordnerliste. */
    static class Langsam extends File
    {
        static volatile int abfragen = 0;
        Langsam(String pfad) { super(pfad); }
        private void warte() { abfragen ++; try { Thread.sleep(100); } catch (InterruptedException e) { } }
        @Override public boolean isFile() { warte(); return super.isFile(); }
        @Override public long length() { warte(); return super.length(); }
        @Override public long lastModified() { warte(); return super.lastModified(); }
    }

    static int[] male(JComponent was)
    {
        java.awt.image.BufferedImage b = new java.awt.image.BufferedImage(was.getWidth(), was.getHeight(), java.awt.image.BufferedImage.TYPE_INT_RGB);
        java.awt.Graphics2D g = b.createGraphics();
        was.paint(g); g.dispose();
        return b.getRGB(0, 0, b.getWidth(), b.getHeight(), null, 0, b.getWidth());
    }

    static List<String> namen(JPopupMenu m)
    {
        List<String> n = new ArrayList<>();
        for (Component c : m.getComponents()) if (c instanceof JMenuItem) n.add(c.getName());
        return n;
    }

    public static void main(String[] a) throws Exception
    {
        Thread.setDefaultUncaughtExceptionHandler((faden, f) -> { f.printStackTrace(); if (faden.getName().equals("main")) Runtime.getRuntime().halt(3); });
        File ton = new File(a[0], "ton.opus");

        // --- die Messung der Lautstaerke haelt niemanden auf
        List<File> dateien = new ArrayList<>();
        for (int i = 0; i < 20; i ++) dateien.add(new Langsam("/gibt/es/nicht/" + i + ".opus"));
        dateien.add(new Langsam(ton.getPath()));
        long t = System.nanoTime();
        Loudness.request(dateien, false);
        double s = (System.nanoTime() - t) / 1e9;
        pruefe(String.format("Messen anmelden mit 21 langsamen Dateien kehrt nach %.3f s zurueck", s), s < 0.1);
        pruefe("solange noch nachgesehen wird, gilt das Messen nicht als fertig", !Loudness.waitUntilIdle(0));
        t = System.nanoTime();
        Loudness.request(Collections.singletonList(new File(a[0], "ton.flac")), true);
        for (int i = 0; i < 100 && !Loudness.isKnown(new File(a[0], "ton.flac")); i ++) Thread.sleep(20);
        s = (System.nanoTime() - t) / 1e9;
        pruefe(String.format("was gleich gespielt wird, wartet nicht auf die Durchsicht der anderen (%.1f s)", s), Loudness.isKnown(new File(a[0], "ton.flac")) && !Loudness.isKnown(ton));
        pruefe("danach sind alle vorhandenen Dateien gemessen", Loudness.waitUntilIdle(30000) && Loudness.isKnown(ton));
        int vorher = Langsam.abfragen;
        Loudness.request(new ArrayList<>(), false);
        pruefe("leere Anmeldung: nichts zu tun", Loudness.waitUntilIdle(2000) && Langsam.abfragen == vorher);

        // --- die Menues
        CassetteLibraryDataModel lib = new CassetteLibraryDataModel();
        CassettePlayerDataModel pm = new CassettePlayerDataModel();
        MainWindow[] w = { null };
        auf(() -> { w[0] = new MainWindow(lib, pm); Main.wire(w[0], lib, pm); });
        Cassette c = Cassette.createFromSides(pm, "Probe", Arrays.asList(ton), Arrays.asList(ton));
        auf(() -> lib.addCassette(c));

        // --- das Regal zeichnet eine Kassette nur neu, wenn an ihr etwas anders ist
        CassetteLibraryWidget bretter = w[0].libraryWidget;
        int[] z = new int[8];
        int[][] bild = new int[3][];
        auf(() ->
        {
            bretter.setSize(640, 480);
            bild[0] = male(bretter); z[0] = CassettePainter.getShellsMade();
            for (java.awt.event.ComponentListener h : bretter.getComponentListeners()) { h.componentResized(new java.awt.event.ComponentEvent(bretter, 101)); h.componentShown(new java.awt.event.ComponentEvent(bretter, 102)); }
            bild[1] = male(bretter); z[1] = CassettePainter.getShellsMade();
            c.getCassetteSide(Cassette.Side.A).setHeaderLine("Anderer Name"); male(bretter); z[2] = CassettePainter.getShellsMade();
            c.setCurrentSide(Cassette.Side.B); male(bretter); z[3] = CassettePainter.getShellsMade();
            c.getDesignDataModel().setCaseColor(java.awt.Color.RED); male(bretter); z[4] = CassettePainter.getShellsMade();
            c.getDesignDataModel().setHeaderFontFamily("Serif"); male(bretter); z[5] = CassettePainter.getShellsMade();
            c.getCassetteSide(Cassette.Side.B).setBodyText("Anderer Text"); bild[2] = male(bretter); z[6] = CassettePainter.getShellsMade();
            c.invalidateCache(); z[7] = Arrays.equals(bild[2], male(bretter)) ? 1 : 0;
            c.setCurrentSide(Cassette.Side.A); c.getCassetteSide(Cassette.Side.A).setHeaderLine("Probe");
        });
        pruefe("gleiche Groesse noch einmal gemeldet: kein Bild neu gezeichnet (" + (z[1] - z[0]) + "), Regal unveraendert", z[1] == z[0] && Arrays.equals(bild[0], bild[1]));
        pruefe("Name, Seite, Farbe, Schrift oder Text anders: je genau ein Bild neu", z[2] - z[1] == 1 && z[3] - z[2] == 1 && z[4] - z[3] == 1 && z[5] - z[4] == 1 && z[6] - z[5] == 1);
        pruefe("und es ist dasselbe Bild wie ganz frisch gezeichnet", z[7] == 1);
        JPopupMenu[] m = { null, null };
        auf(() -> { m[0] = Main.createShelfMenu(w[0], lib, pm); m[1] = Main.createCassetteMenu(w[0], lib, pm, c); });
        System.out.println("       Regal:    " + namen(m[0]));
        System.out.println("       Kassette: " + namen(m[1]));
        pruefe("Menue des Regals: neue Kassetten, Jahr, Reparatur", namen(m[0]).equals(Arrays.asList("Choose songs myself...", "Have a mixtape drawn...", "Blank tape to record on", "What I listened to this year...", "Music moved? Repair cassettes...")));
        pruefe("Menue einer Kassette: nur, was diese Kassette betrifft", namen(m[1]).equals(Arrays.asList("Change the songs...", "Change look and label...", "NFC card...", "Delete this cassette")));
        boolean erklaert = true, an = true;
        for (JPopupMenu p : m) for (Component k : p.getComponents()) if (k instanceof JMenuItem) { erklaert &= ((JMenuItem) k).getText().contains("<small>"); an &= k.isEnabled(); }
        pruefe("unter jedem Punkt steht, was er tut", erklaert);
        pruefe("kein Punkt ist grau", an);
// die Flaeche fuer Neues steht als erste links oben, Kassette 1 daneben
        CassetteLibraryWidget regal = w[0].libraryWidget;
        for (int i = 0; i < 30; i ++) { Cassette k = Cassette.createFromSides(pm, "Nr " + i, Arrays.asList(ton), Arrays.asList(ton)); auf(() -> lib.addCassette(k)); }
        auf(() -> { regal.setSize(800, 600); java.awt.image.BufferedImage b = new java.awt.image.BufferedImage(800, 600, 1); java.awt.Graphics2D g = b.createGraphics(); regal.paint(g); g.dispose();
            javax.imageio.ImageIO.write(b, "png", new File(a[1], "regal-oben.png")); });
        double breite = 800. / regal.getColumns();
        pruefe("die leere Flaeche steht auch bei vollem Regal ganz links oben", regal.isOverNewTile(new java.awt.Point((int) (breite / 2), 60)) && !regal.isOverNewTile(new java.awt.Point((int) (breite * 1.5), 60)));
        auf(() -> regal.dispatchEvent(new java.awt.event.MouseEvent(regal, java.awt.event.MouseEvent.MOUSE_MOVED, 0, 0, (int) (breite * 1.5), 60, 0, false)));
        auf(() -> { java.awt.Graphics2D g = new java.awt.image.BufferedImage(800, 600, 1).createGraphics(); regal.paint(g); g.dispose(); });
        pruefe("daneben liegt die erste Kassette: " + regal.getToolTipText(), regal.isOverCassette() && "Probe".equals(regal.getToolTipText()));
        auf(() -> { regal.selectLastCassette(); java.awt.Graphics2D g = new java.awt.image.BufferedImage(800, 600, 1).createGraphics(); regal.paint(g); g.dispose(); });
        pruefe("eine neue Kassette wird gezeigt: " + regal.getToolTipText(), regal.isOverCassette() && "Nr 29".equals(regal.getToolTipText()) && !regal.isOverNewTile(new java.awt.Point((int) (breite / 2), 60)));

        // --- leeres Band
        int n = lib.getCassettes().length;
        auf(() -> { JMenu leer = null; for (Component k : m[0].getComponents()) if (k instanceof JMenu) leer = (JMenu) k; leer.getItem(1).doClick(0); });
        pruefe("leeres Band C60 steht am Ende des Regals", lib.getCassettes().length == n + 1 && lib.getCassettes()[n].getTapeMinutes() == 60);

        pruefe("Uebersetzungen vollstaendig", deutsch("Choose songs myself...", "Have a mixtape drawn...", "Blank tape to record on", "What I listened to this year...", "Music moved? Repair cassettes...", "Change the songs...", "Change look and label...", "Delete this cassette", "New cassette", "New cassette and more", "Other"));

        System.out.println("Ergebnis: " + ok + " ok, " + fehler + " Fehler");
        System.exit(fehler == 0 ? 0 : 1);
    }

    static boolean deutsch(String... texte) throws Exception
    {
        Class<?> k = Class.forName("iamd.cassetteplayer.TextsGerman");
        boolean alle = true;
        java.lang.reflect.Method f = k.getDeclaredMethod("fill", Map.class);
        f.setAccessible(true);
        Map<String, String> m = new HashMap<>();
        f.invoke(null, m);
        for (String s : texte) if (!m.containsKey(s)) { System.out.println("       fehlt: " + s); alle = false; }
        return alle;
    }
}
