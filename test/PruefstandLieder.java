import java.io.File;
import java.util.*;
import java.util.stream.Collectors;
import javax.swing.*;

import iamd.cassetteplayer.*;
import iamd.cassetteplayer.audio.Loudness;
import iamd.cassetteplayer.audio.MP3FilePlayerWrapper;
import iamd.cassetteplayer.model.*;
import iamd.cassetteplayer.serialize.CassetteLibrarySerialization;
import iamd.cassetteplayer.ui.*;
import iamd.cassetteplayer.ui.MainWindow.CardPanel;

/** "Change the songs": hinzufuegen, entfernen, umordnen mit sichtbaren Knoepfen. Argument: Ordner mit den Testtoenen. */
public class PruefstandLieder
{
    static int ok = 0, fehler = 0;
    static void pruefe(String was, boolean b) { if (b) ok ++; else fehler ++; System.out.println((b ? "ok     " : "FEHLER ") + was); }
    interface Tun { void tun() throws Exception; }
    static void auf(Tun t) throws Exception { SwingUtilities.invokeAndWait(() -> { try { t.tun(); } catch (Exception e) { throw new RuntimeException(e); } }); }

    static Cassette c;
    static String seite(Cassette.Side s) { return c.getCassetteSide(s).getAudioPlayersWithNoNoise().stream().map(t -> t.file.getName()).collect(Collectors.joining(" ")); }
    static String liste() { return seite(Cassette.Side.A) + " | " + seite(Cassette.Side.B); }

    public static void main(String[] a) throws Exception
    {
        Thread.setDefaultUncaughtExceptionHandler((faden, f) -> { f.printStackTrace(); if (faden.getName().equals("main")) Runtime.getRuntime().halt(3); });
        Loudness.setEnabled(false);
        Cassette.Side A = Cassette.Side.A, B = Cassette.Side.B;
        File[] t = new File[5]; int n = 0;
        for (String s : new String[] { "ton.opus", "ton.flac", "ton.m4a", "ton.ogg", "ton.wav" }) t[n ++] = new File(a[0], s);
        CassetteLibraryDataModel lib = new CassetteLibraryDataModel(); CassettePlayerDataModel pm = new CassettePlayerDataModel(); pm.setMasterGain(0);
        MainWindow[] w = { null };
        auf(() -> { w[0] = new MainWindow(lib, pm); Main.wire(w[0], lib, pm); });
        c = Cassette.createFromSides(pm, "Meine Kassette", Arrays.asList(t[0], t[1], t[2]), Arrays.asList(t[3]));
        auf(() -> { lib.addCassette(c); w[0].selectPanel(CardPanel.LIBRARY); w[0].contentEditorWidget.setCassette(c); w[0].selectPanel(CardPanel.CONTENT_EDITOR); });
        CassetteContentEditorWidget e = w[0].contentEditorWidget;
        String name = c.getCassetteSide(A).getHeaderLine();

        boolean da = true; for (Cassette.Side s : Cassette.Side.values()) for (String k : new String[] { "Add songs...", "Move up", "Move down", "To the other side", "Remove" }) da &= e.getKey(s, k) != null && e.getKey(s, k).getText().length() > 0;
        pruefe("jede Seite hat sichtbare Knoepfe fuer hinzufuegen, hoch, runter, andere Seite, entfernen", da);
        pruefe("ohne markiertes Lied geht nur hinzufuegen", e.getKey(A, "Add songs...").isEnabled() && !e.getKey(A, "Remove").isEnabled() && !e.getKey(A, "Move up").isEnabled());

        auf(() -> e.select(A, 0));
        pruefe("erstes Lied: nur nach unten, nicht nach oben", !e.getKey(A, "Move up").isEnabled() && e.getKey(A, "Move down").isEnabled() && e.getKey(A, "Remove").isEnabled());
        auf(() -> e.getKey(A, "Move down").doClick(0));
        pruefe("nach unten: " + liste(), liste().equals("ton.flac ton.opus ton.m4a | ton.ogg"));
        auf(() -> e.getKey(A, "Move down").doClick(0));
        pruefe("das Lied bleibt markiert, noch einmal nach unten: " + liste(), liste().equals("ton.flac ton.m4a ton.opus | ton.ogg") && !e.getKey(A, "Move down").isEnabled());
        pruefe("der Name der Kassette bleibt: " + c.getCassetteSide(A).getHeaderLine(), name.equals("Meine Kassette") && c.getCassetteSide(A).getHeaderLine().equals(name) && c.getCassetteSide(B).getHeaderLine().equals(name));
        auf(() -> { e.select(A, 0, 1); e.getKey(A, "To the other side").doClick(0); });
        pruefe("zwei Lieder auf die andere Seite: " + liste(), liste().equals("ton.opus | ton.ogg ton.flac ton.m4a"));
        auf(() -> { e.select(A, 0); e.getKey(A, "Remove").doClick(0); });
        pruefe("letztes Lied einer Seite entfernen: " + liste(), liste().equals(" | ton.ogg ton.flac ton.m4a"));
        auf(() -> e.add(A, new File[] { t[4], t[0], t[1], t[4] }));
        pruefe("auf eine leere Seite hinzufuegen, was schon auf der Kassette ist, kommt nicht doppelt: " + liste(), liste().equals("ton.wav ton.opus | ton.ogg ton.flac ton.m4a"));
        auf(() -> e.add(B, new File[] { new File(a[0], "gibt-es-nicht.opus") }));
        pruefe("unlesbare Datei kommt nicht auf die Kassette", liste().equals("ton.wav ton.opus | ton.ogg ton.flac ton.m4a"));
        pruefe("beide Seiten sind gleich lang", Math.abs(c.getCassetteSide(A).getDurationSeconds() - c.getCassetteSide(B).getDurationSeconds()) < 0.1);
        auf(() -> e.setPrinted(A, "Neuer Name", "Mein Text"));
        auf(() -> { e.select(A, 0); e.getKey(A, "Move down").doClick(0); });
        pruefe("geaenderter Name und Text bleiben beim Umordnen", c.getCassetteSide(A).getHeaderLine().equals("Neuer Name") && c.getCassetteSide(A).getBodyText().equals("Mein Text"));

        // zurueck ins Regal speichert
        auf(() -> e.getKey(null, "Done").doClick(0));
        CassetteLibraryDataModel neu = new CassetteLibraryDataModel();
        CassetteLibrarySerialization.open(pm, neu);
        Cassette alt = c; c = neu.getCassettes()[0];
        pruefe("gleich gespeichert, zurueck im Regal: " + liste() + " " + w[0].getSelectedPanel() + " " + c.getCassetteSide(A).getHeaderLine(), w[0].getSelectedPanel() == CardPanel.LIBRARY && liste().equals("ton.opus ton.wav | ton.ogg ton.flac ton.m4a") && c.getCassetteSide(A).getHeaderLine().equals("Neuer Name"));
        c = alt;

        // waehrend die Kassette spielt
        auf(() -> { lib.setCurrentCassetteIndex(null, 0); c.setCurrentFrame(c.getCurrentCassetteSide().getTrackStartFrame(1) + 50); w[0].playerButtonWidget.doClick(CassettePlayerDataModel.Status.PLAY); });
        Thread.sleep(500);
        auf(() -> { e.setCassette(c); w[0].selectPanel(CardPanel.CONTENT_EDITOR); e.select(A, 0, 1); e.getKey(A, "Remove").doClick(0); });
        pruefe("spielende Kassette geleert: Deck steht, nichts bricht ab", pm.getStatus() != CassettePlayerDataModel.Status.PLAY && seite(A).isEmpty());
        auf(() -> e.getKey(null, "Done").doClick(0));
        pruefe("und man kommt zurueck zum Deck", w[0].getSelectedPanel() == CardPanel.PLAYER);

        // ein Lied, das die Seite gewechselt hat, nimmt die alte Seite nicht mit
        Cassette zwei = Cassette.createFromSides(pm, "Zwei", Arrays.asList(t[0], t[1], t[2]), Arrays.asList(t[3], t[4]));
        auf(() -> { lib.addCassette(zwei); lib.setCurrentCassetteIndex(null, 1); zwei.getCassetteSide(A).play(); });
        Thread.sleep(300);
        auf(() -> { zwei.stop(); e.setCassette(zwei); w[0].selectPanel(CardPanel.CONTENT_EDITOR); e.select(A, 0); e.getKey(A, "To the other side").doClick(0); e.getKey(B, "Move up").doClick(0); e.getKey(B, "Move up").doClick(0); });
        auf(() -> { zwei.getCassetteSide(A).setCurrentFrame(0); zwei.setCurrentSide(B); zwei.setCurrentFrame(zwei.getCassetteSide(B).getTrackStartFrame(1) - 10); e.getKey(null, "Done").doClick(0); w[0].playerButtonWidget.doClick(CassettePlayerDataModel.Status.PLAY); });
        Thread.sleep(2500);
        int[] stand = new int[2];
        auf(() -> { stand[0] = zwei.getCassetteSide(A).getCurrentFrame(); stand[1] = zwei.getCassetteSide(B).getCurrentFrame() - zwei.getCassetteSide(B).getTrackStartFrame(1); w[0].playerButtonWidget.doClick(CassettePlayerDataModel.Status.STOP); });
        pruefe("nach dem Seitenwechsel eines Liedes spielt nur eine Seite: A bei " + stand[0] + ", B im zweiten Lied bei " + stand[1], stand[0] == 0 && stand[1] > 0);

        // die Musik war beim ersten Versuch noch nicht da (Netzlaufwerk nach dem Anmelden)
        File spaet = new File(System.getProperty("user.home"), "spaet.opus");
        java.nio.file.Files.copy(t[0].toPath(), spaet.toPath());
        iamd.cassetteplayer.audio.MP3FilePlayerWrapper lied = MP3FilePlayerWrapper.createFromFile(pm, MP3FilePlayerWrapper.readFile(pm, spaet));
        java.nio.file.Files.delete(spaet.toPath());
        boolean[] ging = new boolean[2];
        auf(() -> ging[0] = lied.play());
        java.nio.file.Files.copy(t[0].toPath(), spaet.toPath());
        int[] wo = new int[2];
        auf(() -> { wo[0] = lied.getCurrentFrame(); lied.play(); });
        Thread.sleep(300);
        auf(() -> { lied.stop(); wo[1] = lied.getCurrentFrame(); });
        pruefe("ist der Ordner wieder da, bleibt das Band am Ende stehen und springt nicht zurueck: " + wo[0] + " -> " + wo[1] + " von " + lied.getTotalFrameCount(), wo[0] == lied.getTotalFrameCount() && wo[1] >= wo[0]);
        auf(() -> { lied.setCurrentFrame(0); ging[1] = lied.play(); });
        auf(() -> lied.stop());
        pruefe("ist der Ordner wieder da, spielt das Lied nach dem Zurueckspulen ohne Neustart", !ging[0] && ging[1]);

        // beim Einlegen wird das Lied, vor dem das Band steht, schon im Hintergrund geoeffnet
        File einzulegen = new File(System.getProperty("user.home"), "einlegen.opus"); java.nio.file.Files.copy(t[0].toPath(), einzulegen.toPath());
        iamd.cassetteplayer.audio.MP3FilePlayerWrapper.MP3CachedData bekannt = MP3FilePlayerWrapper.readFile(pm, einzulegen);
        Cassette drei = new Cassette(pm, new ArrayList<>(Arrays.asList(new iamd.cassetteplayer.audio.MP3FilePlayerWrapper.MP3CachedData(bekannt.toJSONObject()))), new ArrayList<>());
        iamd.cassetteplayer.audio.MP3FilePlayerWrapper erstes = drei.getCassetteSide(A).getAudioPlayersWithNoNoise().get(0);
        boolean[] offen = new boolean[2];
        auf(() -> { drei.setCurrentFrame(7); lib.addCassette(drei); offen[0] = erstes.isOpened(); lib.setCurrentCassetteIndex(null, lib.getCassettes().length - 1); });
        for (int i = 0; i < 100 && !erstes.isOpened(); i ++) Thread.sleep(30);
        pruefe("im Regal bleibt die Datei zu, beim Einlegen wird sie geoeffnet: " + offen[0] + " -> " + erstes.isOpened() + ", Band steht bei " + drei.getCurrentFrame(), !offen[0] && erstes.isOpened() && drei.getCurrentFrame() == 7);

        // viele Lieder: die Liste laesst sich rollen
        pruefe("lange Listen lassen sich rollen", SwingUtilities.getAncestorOfClass(JScrollPane.class, e.getTable(A)) != null);
        pruefe("Uebersetzungen vollstaendig", PruefstandMenue.deutsch("Add songs...", "Move up", "Move down", "To the other side", "Remove", "Done", "Name of the cassette:", "Text on the label:", "Open file location..."));

        System.out.println("Ergebnis: " + ok + " ok, " + fehler + " Fehler");
        System.exit(fehler == 0 ? 0 : 1);
    }
}
