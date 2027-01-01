package iamd.cassetteplayer;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

/**
 * Fork: starts the player minimized when the user logs in, so that an NFC card can be laid on at any time.
 *
 * This is an entry in the autostart folder of the desktop (freedesktop.org Desktop Application Autostart
 * Specification). The system settings show the same entry and can switch it off as well. The entry itself is the
 * setting, nothing is stored elsewhere. Only where the program that starts the player has told its name.
 */
final public class Autostart
{
    static final public String BACKGROUND = "--background";

    final private File file;
    final private String launcher, classes;

    /** @param classes the folder of classes the launcher was asked for, or null */
    public Autostart(File folder, String launcher, String classes)
    {
        this.file = new File(folder, "cassette-retro-player.desktop");
        this.launcher = launcher == null || launcher.isEmpty() ? null : launcher;
        this.classes = classes == null || classes.isEmpty() ? null : classes;
    }

    static public Autostart ofThisPlayer()
    {
        String config = System.getenv("XDG_CONFIG_HOME");
        File folder = config != null && new File(config).isAbsolute() ? new File(config) : new File(System.getProperty("user.home"), ".config");

        return new Autostart(new File(folder, "autostart"), System.getProperty("cassette.launcher", System.getenv("CASSETTE_LAUNCHER")), System.getenv("CLASSES"));
    }

    public boolean isAvailable()
    {
        return this.launcher != null && File.separatorChar == '/';
    }

    public boolean isOn()
    {
        try
        {
            // the second is how GNOME switches an entry off
            return this.file.isFile() && !Files.readAllLines(this.file.toPath(), StandardCharsets.UTF_8).stream().map(line -> line.replace(" ", ""))
                    .anyMatch(line -> line.equalsIgnoreCase("Hidden=true") || line.equalsIgnoreCase("X-GNOME-Autostart-enabled=false"));
        }
        catch (IOException | java.io.UncheckedIOException e)
        {
            return false;
        }
    }

    public void set(boolean on) throws IOException
    {
        if (!on)
        {
            Files.deleteIfExists(this.file.toPath());
            return;
        }

        List<String> lines = new ArrayList<String>();

        lines.add("[Desktop Entry]");
        lines.add("Type=Application");
        lines.add("Name=Cassette Retro Player");
        lines.add("Exec=" + (this.classes == null ? "" : "env " + quote("CLASSES=" + this.classes) + " ") + quote(this.launcher) + " " + BACKGROUND);
        lines.add("Icon=cassette-retro-player");
        lines.add("Terminal=false");

        Files.createDirectories(this.file.getParentFile().toPath());
        Files.write(this.file.toPath(), lines, StandardCharsets.UTF_8);
    }

    /** If it is on: the entry names the program that started the player this time, it may have been moved. */
    public void refresh() throws IOException
    {
        if (this.isAvailable() && this.isOn())
            this.set(true);
    }

    /** As the Desktop Entry Specification wants it: quoted for the command line, and its backslashes once more for the file. */
    static private String quote(String text)
    {
        return ("\"" + text.replaceAll("([\"`$\\\\])", "\\\\$1").replace("%", "%%") + "\"").replace("\\", "\\\\");
    }
}
