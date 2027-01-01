import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.*;
import javax.imageio.ImageIO;

import iamd.cassetteplayer.Cassette;
import iamd.cassetteplayer.CassetteSide;
import iamd.cassetteplayer.Main;
import iamd.cassetteplayer.Texts;
import iamd.cassetteplayer.audio.*;
import iamd.cassetteplayer.audio.MechanicSounds.Sound;
import iamd.cassetteplayer.model.*;
import iamd.cassetteplayer.model.TrackSearch;
import iamd.cassetteplayer.model.CassettePlayerDataModel.Status;
import iamd.cassetteplayer.ui.*;

/** Pruefstand Stufe 3: faehrt den ganzen Player ohne Bildschirm. Zaehlwerk, Zeiger, Titelsuche, Auto-Reverse, Geraeusche.
 *  Aufruf mit -Djava.awt.headless=true -Dcassette.silent=true -Duser.home=PROBE -Djava.util.prefs.userRoot=PROBE/prefs.
 *  Argumente: Ordner mit den Testdateien, Ordner fuer Bilder. */
public class PruefstandDeck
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
    static void layoutAll(java.awt.Container k) { k.doLayout(); for (java.awt.Component x : k.getComponents()) if (x instanceof java.awt.Container) layoutAll((java.awt.Container) x); }
    static void bild(DeckPanel p, int breite, File ziel) throws Exception
    {
        auf(() -> { p.setSize(breite, (int) Math.ceil(DeckPanel.REF_HEIGHT * Math.max(0.45, Math.min(1.35, breite / 960.))));
            BufferedImage b = new BufferedImage(p.getWidth(), p.getHeight(), BufferedImage.TYPE_INT_RGB);
            Graphics2D g = b.createGraphics(); p.paint(g); g.dispose(); ImageIO.write(b, "png", ziel); });
    }
    /** Fragt den Player ueber den Sitzungsbus, wie es der Schreibtisch tut: bus("Get", Eigenschaft) oder bus(Methode). */
    static String bus(String... was) throws Exception
    {
        List<String> befehl = new ArrayList<String>(Arrays.asList("gdbus", "call", "--session", "--dest", "org.mpris.MediaPlayer2.cassetteretroplayer", "--object-path", "/org/mpris/MediaPlayer2", "--method"));
        if (was[0].equals("Get")) befehl.addAll(Arrays.asList("org.freedesktop.DBus.Properties.Get", "org.mpris.MediaPlayer2.Player", was[1]));
        else befehl.add("org.mpris.MediaPlayer2.Player." + was[0]);
        return Ffmpeg.run(befehl, 10).trim();
    }

    static int stand() throws Exception { int[] r = { 0 }; auf(() -> r[0] = c.getCurrentFrame()); return r[0]; }
    static void pegel(double dbLinks, double dbRechts)
    {
        short[] s = new short[2304];
        for (int i = 0; i < 1152; i ++) { double w = Math.sin(2 * Math.PI * 440 * i / 44100.) * Math.sqrt(2) * 32768;
            s[2 * i] = (short) (w * Math.pow(10, dbLinks / 20)); s[2 * i + 1] = (short) (w * Math.pow(10, dbRechts / 20)); }
        LevelMeter.feed(s, s.length, 2);
    }

    public static void main(String[] a) throws Exception
    {
        // Ein Fehler im Pruefstand selbst beendet den Lauf, statt ihn bis zur Zeitgrenze haengen zu lassen
        Thread.setDefaultUncaughtExceptionHandler((faden, fehler) -> { fehler.printStackTrace(); if (faden.getName().equals("main")) Runtime.getRuntime().halt(3); });
        File dir = new File(a[0]), bilder = new File(a[1]); bilder.mkdirs();

        // --- Zaehlwerk (reine Rechnung)
        double T = 44 * 60;
        double voll = DeckPanel.getCounterReading(T, T), halb = DeckPanel.getCounterReading(T / 2, T);
        pruefe(String.format("Zaehlwerk: 0 am Anfang, %.0f am Ende von 44 min, %.0f zur Halbzeit (laeuft anfangs schneller)", voll, halb),
                DeckPanel.getCounterReading(0, T) == 0 && voll > 400 && voll < 700 && halb > 0.55 * voll && halb < 0.7 * voll);
        boolean steigt = true; for (int i = 1; i <= 100; i ++) steigt &= DeckPanel.getCounterReading(T * i / 100, T) > DeckPanel.getCounterReading(T * (i - 1) / 100, T);
        pruefe("Zaehlwerk: steigt durchgehend", steigt);
        pruefe("Zeit: " + DeckPanel.time(0) + " " + DeckPanel.time(59.999) + " " + DeckPanel.time(60) + " " + DeckPanel.time(2640.4), DeckPanel.time(59.999).equals("00:59") && DeckPanel.time(60).equals("01:00") && DeckPanel.time(2640.4).equals("44:00"));

        // --- Geraeusche (reine Rechnung): nicht stumm, nicht uebersteuert, enden still, Schleife ohne Sprung
        for (Sound s : Sound.values())
        {
            double[] x = MechanicSounds.render(s); double spitze = 0, summe = 0, sprung = 0;
            for (int i = 0; i < x.length; i ++) { spitze = Math.max(spitze, Math.abs(x[i])); summe += x[i] * x[i]; if (i > 0) sprung = Math.max(sprung, Math.abs(x[i] - x[i - 1])); }
            double rms = Math.sqrt(summe / x.length), naht = Math.abs(x[0] - x[x.length - 1]);
            boolean gut = spitze > 0.05 && spitze < 0.95 && (s == Sound.WIND ? naht <= sprung : Math.abs(x[x.length - 1]) < 0.002);
            pruefe(String.format("Geraeusch %-9s %.2f s, Spitze %.2f, Mittel %.3f%s", s, x.length / 44100., spitze, rms, s == Sound.WIND ? String.format(", Naht %.4f bei groesstem Schritt %.4f", naht, sprung) : ""), gut);
        }

        // --- der ganze Player
        CassetteLibraryDataModel lib = new CassetteLibraryDataModel();
        pm = new CassettePlayerDataModel();
        auf(() -> { main = new MainWindow(lib, pm); Main.wire(main, lib, pm); main.playerWidget.masterGainWidget.slider.setValue(0); });
        c = Cassette.createFromSides(pm, "Deck Probe", Arrays.asList(new File(dir, "ton.opus"), new File(dir, "ton.flac"), new File(dir, "ton.m4a")), Arrays.asList(new File(dir, "ton.ogg"), new File(dir, "ton.wav")));
        auf(() -> { lib.addCassette(c); lib.setCurrentCassetteIndex(null, 0); });
        { int k0 = main.playerButtonWidget.getClickCount(); main.playerButtonWidget.setClickEnabled(false); main.playerButtonWidget.playClick(); int k1 = main.playerButtonWidget.getClickCount(); main.playerButtonWidget.setClickEnabled(true); main.playerButtonWidget.playClick();
          pruefe("Geraeusche: Tastenklick schweigt mit SND aus und klickt mit SND an", k1 == k0 && main.playerButtonWidget.getClickCount() == k0 + 1); }
        pruefe("Geraeusche: Lautstaerke " + MechanicSounds.readVolume() + " Prozent (Vorgabe " + MechanicSounds.DEFAULT_VOLUME + ")", MechanicSounds.readVolume() == MechanicSounds.DEFAULT_VOLUME && MechanicSounds.DEFAULT_VOLUME <= 50);
        MechanicSounds ton = main.mechanicSounds; DeckPanel deck = main.deckPanel;
        pruefe("Kassette eingelegt: Zustand STOP, Geraeusch Einlegen", pm.getStatus() == Status.STOP && ton.getPlayCount(Sound.INSERT) == 1);
        bild(deck, 960, new File(bilder, "deck-0.png"));
        ArrayList<String> tasten = deck.getKeyTips();
        pruefe("Frontplatte: " + tasten.size() + " Tasten", tasten.size() >= 14);

        int t1 = c.getCassetteSide(Cassette.Side.A).getTrackStartFrame(1), t2 = c.getCassetteSide(Cassette.Side.A).getTrackStartFrame(2);

        // Zaehlwerk am Geraet: Nulltaste
        auf(() -> c.setCurrentFrame(t2));
        double z1 = deck.getCounter();
        auf(() -> deck.press("Counter reset"));
        double z2 = deck.getCounter();
        auf(() -> c.setCurrentFrame(t1));
        double z3 = deck.getCounter();
        auf(() -> c.setCurrentFrame(0));
        pruefe(String.format("Nulltaste: %.2f -> %.2f, davor liegt %.2f (laeuft rueckwaerts ueber 999)", z1, z2, z3), z1 > 0.5 && z2 == 0 && z3 > 990);

        // Zeiger: links 0 VU, rechts 9 dB darunter
        for (int i = 0; i < 20; i ++) { pegel(-11, -20); deck.advance(0.033); }
        pruefe(String.format("Zeiger nach 0,66 s: links %.2f (Soll 1,00), rechts %.2f (Soll 0,35)", deck.getNeedle(0), deck.getNeedle(1)), Math.abs(deck.getNeedle(0) - 1) < 0.03 && Math.abs(deck.getNeedle(1) - 0.355) < 0.03);
        bild(deck, 960, new File(bilder, "deck-1-zeiger.png"));
        LevelMeter.reset(); deck.advance(0.075);
        pruefe(String.format("Zeiger faellt: nach 75 ms auf %.2f", deck.getNeedle(0)), deck.getNeedle(0) > 0.3 && deck.getNeedle(0) < 0.45);

        // Titelsuche vorwaerts aus Titel 1
        auf(() -> { c.setCurrentFrame(50); deck.press("Track search forward"); });
        Thread.sleep(70);
        pruefe("Titelsuche vor: spult, Spulgeraeusch an", pm.getStatus() == Status.FFWD && ton.isWinding());
        pruefe("Titelsuche vor: spielt von allein weiter", warte(4, () -> pm.getStatus() == Status.PLAY));
        Thread.sleep(300);
        int s1 = stand();
        pruefe("Titelsuche vor: steht am Anfang von Titel 2 (" + s1 + ", Anfang " + t1 + "), Spulgeraeusch aus", s1 >= t1 && s1 < t1 + 40 && !ton.isWinding());
        // rueckwaerts: mehr als 3 s im Titel -> an dessen Anfang
        auf(() -> { main.playerButtonWidget.doClick(Status.STOP); c.setCurrentFrame(t1 + 160); deck.press("Track search back"); });
        pruefe("Titelsuche zurueck: spult zurueck und spielt", warte(4, () -> pm.getStatus() == Status.PLAY));
        Thread.sleep(300);
        int s2 = stand();
        pruefe("Titelsuche zurueck: Anfang desselben Titels (" + s2 + ", Anfang " + t1 + ")", s2 >= t1 && s2 < t1 + 40);
        // rueckwaerts kurz nach Titelanfang -> der Titel davor
        auf(() -> { main.playerButtonWidget.doClick(Status.STOP); c.setCurrentFrame(t1 + 40); deck.press("Track search back"); });
        pruefe("Titelsuche zurueck (kurz nach Anfang): spielt", warte(4, () -> pm.getStatus() == Status.PLAY));
        Thread.sleep(300);
        int s3 = stand();
        pruefe("Titelsuche zurueck: Anfang des Titels davor (" + s3 + ")", s3 < 40);
        // waehrend der Suche Stopp: Suche ist vergessen
        auf(() -> { main.playerButtonWidget.doClick(Status.STOP); c.setCurrentFrame(10); deck.press("Track search forward"); });
        Thread.sleep(60);
        auf(() -> main.playerButtonWidget.doClick(Status.STOP));
        Thread.sleep(500);
        int s4 = stand();
        pruefe("Stopp bricht die Suche ab (Stand " + s4 + ", bleibt vor " + t1 + ")", pm.getStatus() == Status.STOP && s4 < t1 && !ton.isWinding());
        // hinter dem letzten Musikstueck gibt es nichts zu suchen
        auf(() -> { c.setCurrentFrame(t2 + 20); deck.press("Track search forward"); });
        Thread.sleep(120);
        pruefe("Titelsuche im letzten Titel: tut nichts", pm.getStatus() == Status.STOP && stand() == t2 + 20);

        // Auto-Reverse aus: Bandende -> Stopp
        int stopps = ton.getPlayCount(Sound.AUTO_STOP), wenden = ton.getPlayCount(Sound.REVERSE);
        auf(() -> { deck.press("Auto reverse off"); c.setCurrentFrame(c.getTotalFrameCount() - 40); main.playerButtonWidget.doClick(Status.PLAY); });
        pruefe("Auto-Reverse aus: am Bandende Stopp auf Seite A", warte(5, () -> pm.getStatus() == Status.STOP) && c.getCurrentSide() == Cassette.Side.A && ton.getPlayCount(Sound.AUTO_STOP) == stopps + 1);
        // einmal: A -> B, am Ende von B Stopp
        auf(() -> { deck.press("Auto reverse once"); c.setCurrentFrame(c.getTotalFrameCount() - 40); main.playerButtonWidget.doClick(Status.PLAY); });
        pruefe("Auto-Reverse einmal: wendet auf Seite B und spielt", warte(5, () -> c.getCurrentSide() == Cassette.Side.B) && pm.getStatus() == Status.PLAY && ton.getPlayCount(Sound.REVERSE) == wenden + 1);
        Thread.sleep(400);
        int s5 = stand();
        pruefe("Auto-Reverse einmal: Seite B laeuft von vorn (" + s5 + ")", s5 > 3 && s5 < 80);
        auf(() -> { c.setCurrentFrame(c.getTotalFrameCount() - 40); c.play(); });
        pruefe("Auto-Reverse einmal: am Ende von B Stopp", warte(5, () -> pm.getStatus() == Status.STOP) && c.getCurrentSide() == Cassette.Side.B);
        // Schleife: B -> A -> B
        auf(() -> { deck.press("Auto reverse loop"); c.setCurrentFrame(c.getTotalFrameCount() - 40); main.playerButtonWidget.doClick(Status.PLAY); });
        boolean aufA = warte(5, () -> c.getCurrentSide() == Cassette.Side.A);
        pruefe("Auto-Reverse Schleife: wendet auf A (Seite " + c.getCurrentSide() + ", Zustand " + pm.getStatus() + ", Stand " + stand() + " von " + c.getTotalFrameCount() + ")", aufA && pm.getStatus() == Status.PLAY);
        auf(() -> { c.setCurrentFrame(c.getTotalFrameCount() - 40); c.play(); });
        pruefe("Auto-Reverse Schleife: wendet wieder auf B", warte(5, () -> c.getCurrentSide() == Cassette.Side.B) && pm.getStatus() == Status.PLAY);
        // --- Schlaf-Taste
        {
            // die Blende selbst, auf dem Zeichen-Thread gerechnet, damit der Zeitgeber des Players nicht dazwischenfaehrt:
            // halbe Lautstaerke wird in kleinen Schritten erreicht, nie mit einem Sprung
            final short[] gleich = new short[48000 * 2], laut2 = new short[48000 * 2], danach = new short[] { 12345, -12345 }; final byte[] bytes = new byte[48000 * 4];
            java.util.Arrays.fill(gleich, (short) 20000); java.util.Arrays.fill(laut2, (short) 20000);
            for (int i = 0; i < bytes.length; i += 2) { bytes[i] = (byte) (-20000 & 0xff); bytes[i + 1] = (byte) (-20000 >> 8); }
            auf(() -> {
                iamd.cassetteplayer.audio.SleepFade.set(0.5f); iamd.cassetteplayer.audio.SleepFade.apply(gleich, gleich.length, 2, 48000);
                iamd.cassetteplayer.audio.SleepFade.set(0f); iamd.cassetteplayer.audio.SleepFade.apply(bytes, bytes.length, 2, 48000);
                iamd.cassetteplayer.audio.SleepFade.set(1f); iamd.cassetteplayer.audio.SleepFade.apply(laut2, laut2.length, 2, 48000);
                iamd.cassetteplayer.audio.SleepFade.apply(danach, 2, 2, 48000); });
            int sprung = 0; for (int i = 2; i < gleich.length; i ++) sprung = Math.max(sprung, Math.abs(gleich[i] - gleich[i - 2]));
            pruefe("Schlaf-Blende: aus 20000 wird " + gleich[gleich.length - 1] + ", groesster Schritt " + sprung, Math.abs(gleich[gleich.length - 1] - 10000) <= 1 && sprung <= 3 && gleich[0] > 19900);
            int letzter = (bytes[bytes.length - 2] & 0xff) | (bytes[bytes.length - 1] << 8), erster = (bytes[0] & 0xff) | (bytes[1] << 8);
            pruefe("Schlaf-Blende, Bytes mit Vorzeichen: von " + erster + " bis " + letzter, letzter == 0 && erster < -9900 && erster > -10100);
            pruefe("Schlaf-Blende zurueck auf voll: " + laut2[laut2.length - 1] + ", danach bleibt der Ton unberuehrt", laut2[laut2.length - 1] == 20000 && danach[0] == 12345 && danach[1] == -12345);

            // am Bandende bei Auto-Reverse Schleife: Stopp statt Wenden, ohne Geraeusch, Taste geht aus
            auf(() -> main.playerButtonWidget.doClick(Status.STOP));
            Cassette.Side seite = c.getCurrentSide(); int w0 = ton.getPlayCount(Sound.REVERSE), s0 = ton.getPlayCount(Sound.AUTO_STOP);
            auf(() -> { deck.press("Sleep"); c.setCurrentFrame(c.getTotalFrameCount() - 40); main.playerButtonWidget.doClick(Status.PLAY); });
            pruefe("Schlaf-Taste gedrueckt: an", main.deckSettings.isSleep());
            pruefe("Schlaf-Taste am Bandende trotz Schleife: Stopp auf derselben Seite, kein Wenden, kein Geraeusch, Taste aus",
                    warte(5, () -> pm.getStatus() == Status.STOP) && c.getCurrentSide() == seite && ton.getPlayCount(Sound.REVERSE) == w0 && ton.getPlayCount(Sound.AUTO_STOP) == s0 && !main.deckSettings.isSleep()
                    && iamd.cassetteplayer.audio.SleepFade.get() == 1f);

            // am Ende der Musik, lange vor dem Bandende
            // die kuerzere Seite hat Leerband hinter der Musik
            Cassette.Side kurz = c.getCassetteSide(Cassette.Side.A).getMusicEndSeconds() <= c.getCassetteSide(Cassette.Side.B).getMusicEndSeconds() ? Cassette.Side.A : Cassette.Side.B;
            auf(() -> c.setCurrentSide(kurz));
            iamd.cassetteplayer.CassetteSide lauf = c.getCassetteSide(kurz);
            double musik = lauf.getMusicEndSeconds(), band = lauf.getDurationSeconds();
            System.out.println(String.format("       Seite %s: die Musik endet bei %.1f s, das Band bei %.1f s", kurz, musik, band));
            if (musik > 6 && musik < band - 5)
            {
                auf(() -> { deck.press("Sleep"); c.setCurrentFrame(lauf.getFrameAtSeconds(musik - 4)); main.playerButtonWidget.doClick(Status.PLAY); });
                boolean leiser = warte(2, () -> iamd.cassetteplayer.audio.SleepFade.get() < 0.2f && iamd.cassetteplayer.audio.SleepFade.get() > 0f);
                float faktor = iamd.cassetteplayer.audio.SleepFade.get();
                int k0 = ton.getPlayCount(Sound.AUTO_STOP);
                boolean halt = warte(8, () -> pm.getStatus() == Status.STOP);
                double stelle = lauf.getPositionSeconds();
                pruefe(String.format("Schlaf-Taste vor dem Musikende: wird leiser (Faktor %.2f), haelt bei %.1f s von %.0f s Band, Taste aus, Lautstaerke wieder voll", faktor, stelle, band),
                        leiser && halt && stelle < band - 5 && Math.abs(stelle - musik) < 3 && !main.deckSettings.isSleep() && iamd.cassetteplayer.audio.SleepFade.get() == 1f && ton.getPlayCount(Sound.AUTO_STOP) == k0);
                pruefe("Schlaf-Taste: die Geraeusche der Mechanik sind danach wieder wie eingestellt", ton.isEnabled() == main.deckSettings.isSounds());
            }
            else
                pruefe("Schlaf-Taste vor dem Musikende: die Pruefkassette hat kein Leerband hinter der Musik", false);

            // ohne Spielen bleibt die Lautstaerke voll, und zweimal druecken schaltet wieder aus
            auf(() -> deck.press("Sleep")); Thread.sleep(600);
            pruefe("Schlaf-Taste bei Stopp: an, Lautstaerke voll", main.deckSettings.isSleep() && iamd.cassetteplayer.audio.SleepFade.get() == 1f);
            auf(() -> deck.press("Sleep"));
            pruefe("Schlaf-Taste noch einmal: aus", !main.deckSettings.isSleep());
            auf(() -> c.setCurrentFrame(c.getTotalFrameCount() - 400));
        }
        // nach dem Spulen ans Ende wird nicht gewendet
        auf(() -> { main.playerButtonWidget.doClick(Status.STOP); c.setCurrentFrame(c.getTotalFrameCount() - 100); main.playerButtonWidget.doClick(Status.FFWD); });
        pruefe("Spulen ans Bandende: Stopp, kein Wenden", warte(4, () -> pm.getStatus() == Status.STOP) && c.getCurrentSide() == Cassette.Side.B);
        Thread.sleep(80);
        pruefe("Spulgeraeusch nach dem Bandende aus", !ton.isWinding());

        // Schalter Geraeusche
        int vorher = ton.getPlayCount(Sound.REVERSE);
        auf(() -> { deck.press("Noises of the mechanism"); main.playerButtonWidget.doClick(Status.STOP); });
        bild(deck, 960, new File(bilder, "deck-2.png"));
        bild(deck, 620, new File(bilder, "deck-3-schmal.png"));
        pruefe("Geraeusche aus: gemerkt", !main.deckSettings.isSounds() && !new DeckSettings().isSounds());
        auf(() -> deck.press("Noises of the mechanism"));
        pruefe("Geraeusche wieder an", main.deckSettings.isSounds());

        // Beide Seiten sind gleich lang in Spielzeit, obwohl ihre Titel verschieden lange Datenbloecke haben
        iamd.cassetteplayer.CassetteSide sa = c.getCassetteSide(Cassette.Side.A), sb = c.getCassetteSide(Cassette.Side.B);
        pruefe(String.format("Seiten gleich lang: A %.3f s, B %.3f s (in Bloecken %d und %d)", sa.getDurationSeconds(), sb.getDurationSeconds(), sa.getTotalFrameCount(), sb.getTotalFrameCount()),
                Math.abs(sa.getDurationSeconds() - sb.getDurationSeconds()) < 0.03);
        double[] ort = new double[4];
        auf(() -> { main.playerButtonWidget.doClick(Status.STOP); c.setCurrentSide(Cassette.Side.A); c.setCurrentFrame(c.getTotalFrameCount() / 3); ort[0] = sa.getPositionSeconds();
            c.reverse(); ort[1] = sb.getPositionSeconds(); c.reverse(); ort[2] = sa.getPositionSeconds();
            c.setCurrentFrame(0); c.reverse(); ort[3] = sb.getPositionSeconds(); c.reverse(); });
        pruefe(String.format("Wenden haelt die Bandstelle: A bei %.2f s, gewendet B bei %.2f s (Rest %.2f), zurueck A bei %.2f s; Bandanfang A ist Bandende B", ort[0], ort[1], sa.getDurationSeconds() - ort[0], ort[2]),
                Math.abs(ort[1] - (sa.getDurationSeconds() - ort[0])) < 0.06 && Math.abs(ort[2] - ort[0]) < 0.06 && Math.abs(ort[3] - sb.getDurationSeconds()) < 0.03);

        // Bibliotheken von 0.1.2 haben nur eine Etikettfarbe: der Design-Editor darf daran nicht scheitern
        c.getDesignDataModel().setLabelColor(new java.awt.Color[] { java.awt.Color.ORANGE });
        boolean[] offen = { false };
        pruefe("der Gestaltungs-Editor wird erst gebaut, wenn er gebraucht wird", !main.isDesignEditorMade());
        auf(() -> { main.getDesignEditor().setCassette(c); main.selectPanel(MainWindow.CardPanel.DESIGN_EDITOR); offen[0] = main.getDesignEditor().isVisible(); main.selectPanel(MainWindow.CardPanel.PLAYER); });
        pruefe("Design-Editor oeffnet eine Kassette mit nur einer Etikettfarbe", offen[0] && c.getDesignDataModel().getLabelColor().length == 2
                && c.getDesignDataModel().getLabelColor()[1].equals(java.awt.Color.ORANGE));
        c.getDesignDataModel().setLabelColor(null);
        pruefe("ohne Etikettfarbe: weiss", c.getDesignDataModel().getLabelColor()[0].equals(java.awt.Color.white));

        // Memory-Stopp: Ruecklauf haelt, wo das Zaehlwerk auf 000 gestellt wurde
        auf(() -> { main.playerButtonWidget.doClick(Status.STOP); c.setCurrentSide(Cassette.Side.A); c.setCurrentFrame(t1 + 30); deck.press("Counter reset"); c.setCurrentFrame(t2 + 60); });
        pruefe("Memory-Taste schaltet ein", deck.press("Memory stop") && main.deckSettings.isMemoryStop());
        auf(() -> main.playerButtonWidget.doClick(Status.RWND));
        pruefe("Memory-Stopp: Ruecklauf haelt von allein", warte(6, () -> pm.getStatus() == Status.STOP));
        pruefe(String.format("Memory-Stopp: steht bei 000 (Stand %d, Nullstelle %d, Zaehlwerk %.3f)", c.getCurrentFrame(), t1 + 30, deck.getCounterUnwrapped()), Math.abs(c.getCurrentFrame() - (t1 + 30)) <= 1);
        auf(() -> main.playerButtonWidget.doClick(Status.RWND));
        pruefe("Memory-Stopp: von der Nullstelle aus spult der Ruecklauf bis zum Bandanfang", warte(6, () -> pm.getStatus() == Status.STOP && c.getCurrentFrame() == 0));
        auf(() -> { c.setCurrentFrame(t2 + 60); deck.press("Memory stop"); main.playerButtonWidget.doClick(Status.RWND); });
        pruefe("Memory aus: Ruecklauf geht ueber die Nullstelle bis zum Bandanfang", !main.deckSettings.isMemoryStop() && warte(6, () -> pm.getStatus() == Status.STOP && c.getCurrentFrame() == 0));

        // Mini-Player: dieselbe Ansicht in klein, die kleinen Tasten druecken die grossen
        MiniStrip mini = main.miniStrip;
        auf(() -> { main.selectPanel(MainWindow.CardPanel.PLAYER); main.playerButtonWidget.doClick(Status.STOP); c.setCurrentFrame(0); });
        pruefe("Mini: vorher das ganze Deck, der kleine Streifen ist nicht zu sehen", !main.isMini() && main.deckPanel.isVisible() && main.playerButtonWidget.isVisible() && !mini.isVisible());
        auf(() -> deck.press("Mini player"));
        pruefe("Mini: Taste MINI am Deck schaltet um, Deck und grosse Tasten weg, Streifen da", main.isMini() && !main.deckPanel.isVisible() && !main.playerButtonWidget.isVisible() && mini.isVisible());
        pruefe("Mini: Streifen hat 8 Tasten und sagt, was laeuft (" + mini.getTrackText() + " | " + mini.getPlaceText() + ")", mini.getKeyCount() == 8 && !mini.getTrackText().isEmpty() && mini.getPlaceText().matches("[AB] 01/\\d\\d   \\d\\d:\\d\\d   -\\d\\d:\\d\\d"));
        auf(() -> mini.press("Play"));
        pruefe("Mini: kleine Taste Wiedergabe startet das Band und leuchtet", warte(4, () -> pm.getStatus() == Status.PLAY && c.getCurrentFrame() > 0) && mini.isDown("Play") && main.playerButtonWidget.isButtonPressed(Status.PLAY));
        auf(() -> mini.press("Pause"));
        pruefe("Mini: kleine Taste Pause haelt an und leuchtet", main.playerButtonWidget.isPaused() && mini.isDown("Pause"));
        auf(() -> mini.press("Pause"));
        pruefe("Mini: Pause noch einmal laesst weiterlaufen", !main.playerButtonWidget.isPaused() && !mini.isDown("Pause"));
        auf(() -> mini.press("Stop"));
        pruefe("Mini: kleine Taste Stopp haelt das Band", warte(3, () -> pm.getStatus() == Status.STOP) && !mini.isDown("Play"));
        Cassette.Side seiteVorher = c.getCurrentSide();
        auf(() -> mini.press("Flip"));
        pruefe("Mini: kleine Taste Wenden dreht die Kassette um", warte(3, () -> c.getCurrentSide() != seiteVorher));
        auf(() -> mini.press("Flip"));
        warte(3, () -> c.getCurrentSide() == seiteVorher);
        auf(() -> c.setCurrentFrame(t2 + 60)); // mitten im Band: vom Anfang aus waere der Ruecklauf vorbei, bevor jemand hinsieht
        auf(() -> mini.press("Fast forward"));
        pruefe("Mini: kleine Taste Vorspulen spult und leuchtet", warte(3, () -> pm.getStatus() == Status.FFWD) && mini.isDown("Fast forward"));
        auf(() -> mini.press("Rewind"));
        pruefe("Mini: kleine Taste Zurueckspulen spult zurueck", warte(3, () -> pm.getStatus() == Status.RWND) && mini.isDown("Rewind") && !mini.isDown("Fast forward"));
        auf(() -> mini.press("Stop"));
        warte(3, () -> pm.getStatus() == Status.STOP);
        auf(() -> { LevelMeter.reset(); mini.advance(2); });
        pruefe("Mini: ohne Ton stehen die Zeiger in Ruhe", mini.getNeedle(0) < 0.01 && mini.getNeedle(1) < 0.01);
        auf(() -> { main.setSize(380, 311); layoutAll(main); BufferedImage b = new BufferedImage(380, 311, BufferedImage.TYPE_INT_RGB); Graphics2D g = b.createGraphics(); main.paint(g); g.dispose(); ImageIO.write(b, "png", new File(bilder, "deck-5-mini.png")); });
        BufferedImage miniBild = ImageIO.read(new File(bilder, "deck-5-mini.png")); int gelb = 0, creme = 0;
        for (int px = 0; px < miniBild.getWidth(); px ++) for (int py = 230; py < miniBild.getHeight(); py ++) { int f = miniBild.getRGB(px, py), r = (f >> 16) & 255, gr = (f >> 8) & 255, bl = f & 255; if (r > 230 && gr > 150 && gr < 225 && bl < 140) gelb ++; if (r > 225 && gr > 215 && bl > 180 && bl < 215) creme ++; }
        pruefe("Mini: im Bild stehen unten der Titel in Gelb (" + gelb + " Bildpunkte) und zwei helle Zeigerfelder (" + creme + ")", gelb > 150 && creme > 2000);
        auf(() -> mini.press("Back to the whole player"));
        pruefe("Mini: Taste zurueck stellt das ganze Deck wieder her", !main.isMini() && main.deckPanel.isVisible() && main.playerButtonWidget.isVisible() && !mini.isVisible());
        auf(() -> { main.setMini(true); main.selectPanel(MainWindow.CardPanel.LIBRARY); });
        pruefe("Mini: wer zum Regal wechselt, bekommt den ganzen Player zurueck", !main.isMini() && main.deckPanel.isVisible() && main.getSelectedPanel() == MainWindow.CardPanel.LIBRARY);
        auf(() -> main.setMini(true));
        pruefe("Mini: im Regal gibt es keine Mini-Ansicht", !main.isMini());
        auf(() -> { main.selectPanel(MainWindow.CardPanel.PLAYER); main.setMini(true); main.setMini(true); main.setMini(false); main.setMini(false); });
        pruefe("Mini: doppelt ein und doppelt aus bringt nichts durcheinander", !main.isMini() && main.deckPanel.isVisible() && !mini.isVisible());

        // Sprache: jeder Hinweis einer Taste hat eine deutsche Fassung, Platzhalter stimmen ueberein
        ArrayList<String> unuebersetzt = new ArrayList<String>(), platzhalter = new ArrayList<String>();
        for (String tipp : deck.getKeyTips()) { String rein = tipp.startsWith("(off) (off) ") ? tipp.substring(6) : tipp; if (Texts.toGerman(rein).equals(rein) && Texts.toGerman(rein.replaceFirst("^\\(off\\) ", "")).equals(rein.replaceFirst("^\\(off\\) ", ""))) unuebersetzt.add(rein); }
        for (Map.Entry<String, String> e : Texts.getGerman().entrySet()) if (e.getKey().split("%d", -1).length != e.getValue().split("%d", -1).length || e.getKey().split("%s", -1).length != e.getValue().split("%s", -1).length || e.getValue().replace("%d", "").replace("%s", "").contains("%")) platzhalter.add(e.getKey());
        pruefe("Sprache: alle " + deck.getKeyTips().size() + " Tastenhinweise haben eine deutsche Fassung " + unuebersetzt, unuebersetzt.isEmpty());
        pruefe("Sprache: " + Texts.getGerman().size() + " Texte, Platzhalter stimmen ueberein " + platzhalter, platzhalter.isEmpty() && Texts.getGerman().size() > 60);
        String meldung = Texts.toGerman("band-aus reported a problem (exit code 1). Run it in a terminal to see what.");
        pruefe("Sprache: Meldung der Bandmaschine deutsch: " + meldung, meldung.equals("band-aus meldet ein Problem (Rückgabewert 1). Im Terminal ausgeführt zeigt es, welches."));
        String satz = Texts.toGerman("Level: every track plays at the same loudness. New tracks are measured once in the background. Still to measure: 12");
        pruefe("Sprache: Saetze einzeln, Zahl bleibt: " + satz, satz.equals("Pegel: jeder Titel spielt gleich laut. Neue Titel werden einmal im Hintergrund gemessen. Noch zu messen: 12"));
        pruefe("Sprache: Pruefstand laeuft englisch, Unbekanntes bleibt wie es ist", !Texts.isGerman() && Texts.t("Move up").equals("Move up") && Texts.toGerman("No such text. At all").equals("No such text. At all"));

        // Medientasten: der Schreibtisch sieht den Player und steuert ihn (eigener Sitzungsbus des Pruefstands)
        if (main.mediaKeys.waitUntilActive(8000))
        {
            auf(() -> { c.setCurrentSide(Cassette.Side.A); c.setCurrentFrame(0); });
            pruefe("Medientasten: Player ist auf dem Bus, mit Kassette und stehendem Band 'Paused'", warte(4, () -> bus("Get", "PlaybackStatus").contains("Paused")) && bus("Get", "CanPlay").contains("true"));
            bus("PlayPause");
            pruefe("Medientasten: Play/Pause startet die Wiedergabe", warte(4, () -> pm.getStatus() == Status.PLAY));
            pruefe("Medientasten: Zustand 'Playing', Titel und Kassette gemeldet: " + bus("Get", "Metadata").replaceAll("\\s+", " "),
                    warte(4, () -> bus("Get", "PlaybackStatus").contains("Playing")) && bus("Get", "Metadata").contains("Pruef Titel") && bus("Get", "Metadata").contains("Deck Probe (A)") && bus("Get", "Metadata").contains("mpris:length"));
            Thread.sleep(1200);
            String mikro = bus("Get", "Position").replaceAll("u?int[0-9]+", "").replaceAll("[^0-9]", "");
            pruefe("Medientasten: Position laeuft mit (" + mikro + " Mikrosekunden nach gut einer Sekunde)", !mikro.isEmpty() && Long.parseLong(mikro) > 700_000 && Long.parseLong(mikro) < 4_000_000);
            String ersterTitel = bus("Get", "Metadata");
            bus("Next");
            pruefe("Medientasten: Weiter spult zum naechsten Titel und spielt", warte(6, () -> pm.getStatus() == Status.PLAY && c.getCurrentFrame() >= t1 && c.getCurrentFrame() < t1 + 60));
            pruefe("Medientasten: neuer Titel wird gemeldet", warte(4, () -> !bus("Get", "Metadata").equals(ersterTitel) && bus("Get", "Metadata").contains("Pruef Titel")));
            bus("Pause");
            pruefe("Medientasten: Pause haelt an, Zustand 'Paused'", warte(4, () -> pm.getStatus() == Status.STOP) && warte(4, () -> bus("Get", "PlaybackStatus").contains("Paused")));
            bus("Pause");
            Thread.sleep(300);
            pruefe("Medientasten: Pause bei stehendem Band tut nichts", pm.getStatus() == Status.STOP);
            bus("Previous");
            pruefe("Medientasten: Zurueck spult zum Titelanfang und spielt", warte(6, () -> pm.getStatus() == Status.PLAY));
            bus("Stop");
            pruefe("Medientasten: Stop haelt an", warte(4, () -> pm.getStatus() == Status.STOP));
        }
        else
        {
            System.out.println("hinweis Medientasten nicht geprueft: kein Sitzungsbus oder kein python3 mit GLib");
        }

        // Auswerfen
        auf(() -> main.playerButtonWidget.eject());
        pruefe("Auswerfen: Zustand MENU, Geraeusch Auswerfen", pm.getStatus() == Status.MENU && ton.getPlayCount(Sound.EJECT) == 1);
        Loudness.waitUntilIdle(30000);
        long reste = ProcessHandle.current().descendants().filter(h -> h.isAlive() && h.info().command().orElse("").contains("ffmpeg")).count();
        pruefe("kein ffmpeg-Prozess uebrig", reste == 0);

        // --- Suche ueber alle Kassetten
        Cassette c2 = Cassette.createFromSides(pm, "Zweite Probe", Arrays.asList(new File(dir, "laut.opus")), Arrays.asList(new File(dir, "leise.opus"), new File(dir, "laut.mp3")));
        auf(() -> lib.addCassette(c2));
        java.util.List<TrackSearch.Hit> alle = TrackSearch.find(lib.getCassettes(), "  PRUEF   kuenstler ", 50), leise = TrackSearch.find(lib.getCassettes(), "pegel leise", 50),
                zweite = TrackSearch.find(lib.getCassettes(), "zweite", 50), nichts = TrackSearch.find(lib.getCassettes(), "pegel gibtsnicht", 50);
        pruefe("Suche: faltet Umlaute und Akzente (" + TrackSearch.fold("Bj\u00f6rk Caf\u00e9 Stra\u00dfe") + ")", TrackSearch.fold("Bj\u00f6rk Caf\u00e9 Stra\u00dfe").equals("bjork cafe strasse"));
        pruefe("Suche: 'PRUEF kuenstler' in Grossschrift und mit Leerzeichen findet " + alle.size() + " Titel der ersten Kassette", alle.size() == 5 && alle.get(0).cassetteIndex == 0 && alle.get(4).side == Cassette.Side.B);
        pruefe("Suche: zwei Woerter grenzen ein: " + leise, leise.size() == 1 && leise.get(0).cassetteIndex == 1 && leise.get(0).side == Cassette.Side.B && leise.get(0).trackIndex == 0);
        pruefe("Suche: Name der Kassette findet ihre " + zweite.size() + " Titel, Unbekanntes und leere Frage nichts", zweite.size() == 3 && nichts.isEmpty() && TrackSearch.find(lib.getCassettes(), "  ", 50).isEmpty());
        pruefe("Suche: Grenze der Trefferzahl gilt", TrackSearch.find(lib.getCassettes(), "o", 2).size() == 2);
        TrackSearch.Hit ziel = zweite.get(2);
        boolean[] ging = { false };
        auf(() -> ging[0] = Main.goTo(main, lib, pm, ziel));
        Thread.sleep(400);
        int anfang = c2.getCassetteSide(Cassette.Side.B).getTrackStartFrame(1);
        pruefe("Suche: aus dem Regal zum Treffer: Kassette 2, Seite B, spielt ab Titel 2 (" + c2.getCurrentFrame() + ", Anfang " + anfang + ", " + ziel.getPlaceText() + ")",
                ging[0] && lib.getCurrentCassette() == c2 && c2.getCurrentSide() == Cassette.Side.B && pm.getStatus() == Status.PLAY && c2.getCurrentFrame() >= anfang && c2.getCurrentFrame() < anfang + 40);
        TrackSearch.Hit ziel2 = alle.get(2);
        auf(() -> ging[0] = Main.goTo(main, lib, pm, ziel2));
        Thread.sleep(400);
        int steht2 = c2.getCurrentFrame();
        Thread.sleep(200);
        pruefe("Suche: aus laufender Kassette zur anderen: Kassette 1, Seite A, Titel 3 (" + c.getCurrentFrame() + ", Anfang " + t2 + "), die alte steht",
                ging[0] && lib.getCurrentCassette() == c && c.getCurrentSide() == Cassette.Side.A && pm.getStatus() == Status.PLAY && c.getCurrentFrame() >= t2 && c.getCurrentFrame() < t2 + 40 && c2.getCurrentFrame() == steht2);
        // erst anhalten, dann loeschen: geloescht wird in der Oberflaeche nur aus dem Regal, wenn nichts spielt
        pruefe("Suche: Wiedergabetaste ist gedrueckt", main.playerButtonWidget.isButtonPressed(Status.PLAY));
        auf(() -> main.playerButtonWidget.doClick(Status.STOP));
        Thread.sleep(200);
        pruefe("Suche: Stopptaste haelt den gefundenen Titel an", pm.getStatus() == Status.STOP);
        auf(() -> lib.removeCassette(c2));
        auf(() -> ging[0] = Main.goTo(main, lib, pm, ziel));
        pruefe("Suche: Treffer einer inzwischen geloeschten Kassette wird abgelehnt", !ging[0]);
        // die Lautheitsmessung im Hintergrund ist auch ein ffmpeg: erst fertig werden lassen
        Loudness.waitUntilIdle(30000);
        pruefe("Suche: danach kein ffmpeg-Prozess uebrig " + ProcessHandle.current().descendants().filter(h -> h.isAlive() && h.info().command().orElse("").contains("ffmpeg")).map(h -> h.info().commandLine().orElse("?")).collect(java.util.stream.Collectors.toList()), ProcessHandle.current().descendants().filter(h -> h.isAlive() && h.info().command().orElse("").contains("ffmpeg")).count() == 0);

        // --- Fehlende Dateien neu zuordnen
        File alt = new File(dir, "umzug/alt"), neu = new File(dir, "umzug/neu");
        new File(neu, "tief").mkdirs(); new File(neu, "a").mkdirs(); new File(neu, "b").mkdirs(); new File(neu, "alt").mkdirs(); alt.mkdirs();
        File eins = new File(alt, "eins.opus"), zwei = new File(alt, "zwei.mp3"), drei = new File(alt, "drei.opus"), vier = new File(alt, "vier.opus"), fuenf = new File(alt, "fuenf.opus");
        for (File f : new File[] { eins, drei, vier, fuenf }) java.nio.file.Files.copy(new File(dir, "ton.opus").toPath(), f.toPath());
        java.nio.file.Files.copy(new File(dir, "ton.mp3").toPath(), zwei.toPath());
        Cassette c3 = Cassette.createFromSides(pm, "Umzug Probe", Arrays.asList(eins, zwei, new File(dir, "ton.flac")), Arrays.asList(drei, vier, fuenf));
        auf(() -> { lib.addCassette(c3); c3.getCassetteSide(Cassette.Side.A).setPrintedText("Mein Etikett", "handgeschrieben"); try { c3.setCurrentFrame(300); } catch (Exception e) { throw new RuntimeException(e); } });
        double bandVorher = c3.getCurrentCassetteSide().getPositionSeconds();
        pruefe("Umzug: nichts fehlt, solange alles da ist", Relocator.getMissing(lib.getCassettes()).isEmpty());
        java.nio.file.Files.move(eins.toPath(), new File(neu, "tief/eins.opus").toPath());                 // verschoben
        java.nio.file.Files.copy(new File(dir, "ton.opus").toPath(), new File(neu, "zwei.opus").toPath()); zwei.delete();   // umgewandelt: andere Endung
        java.nio.file.Files.copy(drei.toPath(), new File(neu, "a/drei.opus").toPath()); java.nio.file.Files.move(drei.toPath(), new File(neu, "b/drei.opus").toPath());   // zweimal da, kein Ordner passt
        java.nio.file.Files.copy(vier.toPath(), new File(neu, "a/vier.opus").toPath()); java.nio.file.Files.move(vier.toPath(), new File(neu, "alt/vier.opus").toPath()); // zweimal da, ein Ordner heisst wie der alte
        fuenf.delete();                                                                                     // ganz weg
        java.util.List<File> fehlt = Relocator.getMissing(lib.getCassettes()), doppelt = new ArrayList<File>();
        Map<File, File> fund = Relocator.search(fehlt, neu, doppelt);
        pruefe("Umzug: 5 Dateien fehlen, 3 eindeutig gefunden, 1 mehrdeutig (" + doppelt + ")", fehlt.size() == 5 && fund.size() == 3 && doppelt.size() == 1 && doppelt.get(0).equals(drei));
        pruefe("Umzug: verschoben, andere Endung und gleichnamiger Ordner richtig zugeordnet", new File(neu, "tief/eins.opus").equals(fund.get(eins)) && new File(neu, "zwei.opus").equals(fund.get(zwei)) && new File(neu, "alt/vier.opus").equals(fund.get(vier)));
        int[] geaendert = { 0 };
        auf(() -> { try { geaendert[0] = Relocator.apply(lib.getCassettes(), fund); } catch (Exception e) { throw new RuntimeException(e); } });
        CassetteSide u = c3.getCassetteSide(Cassette.Side.A);
        pruefe("Umzug: 3 Titel umgestellt, Reihenfolge bleibt", geaendert[0] == 3 && u.getAudioPlayersWithNoNoise().size() == 3 && u.getAudioPlayersWithNoNoise().get(0).file.equals(new File(neu, "tief/eins.opus"))
                && u.getAudioPlayersWithNoNoise().get(1).file.equals(new File(neu, "zwei.opus")) && u.getAudioPlayersWithNoNoise().get(2).file.getName().equals("ton.flac"));
        pruefe(String.format("Umzug: Etikett bleibt (%s / %s), Band steht weiter bei %.2f s (vorher %.2f)", u.getHeaderLine(), u.getBodyText(), c3.getCurrentCassetteSide().getPositionSeconds(), bandVorher),
                u.getHeaderLine().equals("Mein Etikett") && u.getBodyText().equals("handgeschrieben") && Math.abs(c3.getCurrentCassetteSide().getPositionSeconds() - bandVorher) < 0.06);
        pruefe("Umzug: danach fehlen noch 2 (mehrdeutig und ganz weg), Seiten gleich lang", Relocator.getMissing(lib.getCassettes()).size() == 2
                && Math.abs(u.getDurationSeconds() - c3.getCassetteSide(Cassette.Side.B).getDurationSeconds()) < 0.03);
        auf(() -> { lib.setCurrentCassetteIndex(null, 1); main.playerButtonWidget.doClick(Status.PLAY); });
        pruefe("Umzug: die umgestellte Kassette spielt", warte(4, () -> pm.getStatus() == Status.PLAY && c3.getCurrentFrame() > 320));
        auf(() -> main.playerButtonWidget.doClick(Status.STOP));
        Loudness.waitUntilIdle(30000);

        System.out.println("Ergebnis: " + ok + " ok, " + fehler + " Fehler");
        System.exit(fehler == 0 ? 0 : 1);
    }
}
