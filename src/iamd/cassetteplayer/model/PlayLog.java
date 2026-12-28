package iamd.cassetteplayer.model;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.prefs.Preferences;

/**
 * Fork: what was listened to. The player writes one line for every track that was heard, into a file in the
 * home folder, and the window "Your year on tape" adds these lines up. Nothing of it leaves the computer.
 *
 * The file only grows: a line is added, never changed. So a crash costs at most the track that was playing,
 * and a line that cannot be read is skipped.
 */
public class PlayLog
{
    /** A track counts once it was heard for this long, or for half of its length if it is shorter. */
    static final public double MIN_SECONDS = 30;
    /** A track that was left alone for this long is done: what is heard later is a new play. */
    static final private long IDLE_MILLIS = 10 * 60 * 1000L;
    /** Between two looks at the deck no more than this is counted, so that a sleeping computer adds nothing. */
    static final private double MAX_STEP_SECONDS = 2;

    static final private String PREF_ENABLED = "playLog";
    static final private Preferences preferences = Preferences.userNodeForPackage(PlayLog.class);

    /** One track that was heard. */
    static public class Entry
    {
        /** when it was heard last, milliseconds since 1970 */
        public long time;
        public double seconds;
        public String cassette = "", side = "", path = "", artist = "", title = "";
    }

    /** A track or a cassette in a summary. */
    static public class Count
    {
        public String label = "";
        /** the file of a track, null for a cassette */
        public File file;
        public double seconds;
        public int plays;
    }

    /** A year, added up. */
    static public class Year
    {
        public int year;
        public double seconds;
        public int plays, days;
        final public double[] months = new double[12];
        /** most played first */
        final public List<Count> tracks = new ArrayList<Count>(), cassettes = new ArrayList<Count>();
    }

    final private File store;

    private Entry pending = null;
    private String pendingKey = null;
    private double pendingLength = 0;
    private long lastNanos = 0;
    private boolean lastPlaying = false, failed = false;

    public PlayLog(File store)
    {
        this.store = store;
    }

    static public File getDefaultStore()
    {
        return new File(System.getProperty("user.home"), ".cassettelibrary.plays.tsv");
    }

    public File getStore()
    {
        return this.store;
    }

    static public boolean isEnabled()
    {
        return preferences.getBoolean(PREF_ENABLED, true);
    }

    static public void setEnabled(boolean enabled)
    {
        preferences.putBoolean(PREF_ENABLED, enabled);
    }

    /**
     * Looks at the deck. Called a few times a second.
     *
     * @param playing  the deck plays music right now
     * @param file     the track under the head, null if there is none (blank tape)
     * @param length   length of the track in seconds, 0 if unknown
     * @param nanos    a clock that only runs forward (System.nanoTime)
     * @param millis   the time of day (System.currentTimeMillis)
     */
    public synchronized void tick(boolean playing, String cassette, String side, File file, String artist, String title, double length, long nanos, long millis)
    {
        if (!isEnabled())
        {
            this.pending = null;
            this.lastPlaying = false;

            return;
        }

        if (!playing || file == null)
        {
            this.lastPlaying = false;

            if (this.pending != null && millis - this.pending.time > IDLE_MILLIS)
                this.flush();

            return;
        }

        String key = clean(cassette) + "\t" + clean(side) + "\t" + file.getPath();

        if (this.pending == null || !key.equals(this.pendingKey))
        {
            this.flush();

            this.pending = new Entry();
            this.pending.cassette = clean(cassette);
            this.pending.side = clean(side);
            this.pending.path = file.getPath();
            this.pendingKey = key;
            this.lastPlaying = false;
        }

        // tags may arrive after the track has started
        this.pending.artist = clean(artist);
        this.pending.title = clean(title);
        this.pendingLength = length;

        if (this.lastPlaying)
            this.pending.seconds += Math.max(0, Math.min(MAX_STEP_SECONDS, (nanos - this.lastNanos) / 1e9));

        this.pending.time = millis;
        this.lastNanos = nanos;
        this.lastPlaying = true;
    }

    /** Writes down the track that is being counted, if it was heard long enough. Call it before the player ends. */
    public synchronized void flush()
    {
        Entry entry = this.pending;

        this.pending = null;
        this.pendingKey = null;
        this.lastPlaying = false;

        if (entry == null)
            return;

        double needed = this.pendingLength > 0 ? Math.min(MIN_SECONDS, this.pendingLength / 2) : MIN_SECONDS;

        if (entry.seconds < needed)
            return;

        String line = entry.time + "\t" + Math.round(entry.seconds) + "\t" + entry.cassette + "\t" + entry.side + "\t" + entry.path.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ')
                + "\t" + entry.artist + "\t" + entry.title + "\n";

        try
        {
            Files.write(this.store.toPath(), line.getBytes(StandardCharsets.UTF_8), StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            this.failed = false;
        }
        catch (IOException | RuntimeException e)
        {
            // said once, not for every track
            if (!this.failed)
                System.err.println("Cannot write " + this.store + ": " + e);

            this.failed = true;
        }
    }

    static private String clean(String text)
    {
        return text == null ? "" : text.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ').trim();
    }

    /** Everything that was written down, oldest first as written. Lines that cannot be read are skipped. */
    static public List<Entry> read(File store)
    {
        List<Entry> entries = new ArrayList<Entry>();

        if (store == null || !store.isFile())
            return entries;

        // read this way, bytes that are no text become a replacement sign instead of ending the reading
        try (BufferedReader reader = new BufferedReader(new java.io.InputStreamReader(Files.newInputStream(store.toPath()), StandardCharsets.UTF_8)))
        {
            for (String line = reader.readLine(); line != null; line = reader.readLine())
            {
                String[] parts = line.split("\t", -1);

                if (parts.length < 7)
                    continue;

                try
                {
                    Entry entry = new Entry();

                    entry.time = Long.parseLong(parts[0]);
                    entry.seconds = Double.parseDouble(parts[1]);
                    entry.cassette = parts[2];
                    entry.side = parts[3];
                    entry.path = parts[4];
                    entry.artist = parts[5];
                    entry.title = parts[6];

                    if (entry.time > 0 && entry.seconds > 0 && !Double.isInfinite(entry.seconds) && !entry.path.isEmpty())
                        entries.add(entry);
                }
                catch (NumberFormatException e)
                {
                    // not a line of this file
                }
            }
        }
        catch (IOException | RuntimeException e)
        {
            // what was read so far is shown
            System.err.println("Cannot read " + store + ": " + e);
        }

        return entries;
    }

    /** The years something was heard in, oldest first. */
    static public TreeSet<Integer> getYears(List<Entry> entries, ZoneId zone)
    {
        TreeSet<Integer> years = new TreeSet<Integer>();

        for (Entry entry : entries)
            years.add(Instant.ofEpochMilli(entry.time).atZone(zone).getYear());

        return years;
    }

    /** What a track is called: artist and title from its tags, else the name of its file without the ending. */
    static public String getLabel(Entry entry)
    {
        if (!entry.title.isEmpty())
            return entry.artist.isEmpty() ? entry.title : entry.artist + " \u2013 " + entry.title;

        String name = new File(entry.path).getName();
        int dot = name.lastIndexOf('.');

        return dot > 0 ? name.substring(0, dot) : name;
    }

    /** Adds up one year. */
    static public Year summarize(List<Entry> entries, int year, ZoneId zone)
    {
        Year result = new Year();
        Map<String, Count> tracks = new HashMap<String, Count>(), cassettes = new HashMap<String, Count>();
        Set<LocalDate> days = new HashSet<LocalDate>();

        result.year = year;

        for (Entry entry : entries)
        {
            LocalDate day = Instant.ofEpochMilli(entry.time).atZone(zone).toLocalDate();

            if (day.getYear() != year)
                continue;

            result.seconds += entry.seconds;
            result.plays ++;
            result.months[day.getMonthValue() - 1] += entry.seconds;
            days.add(day);

            Count track = tracks.get(entry.path);

            if (track == null)
            {
                track = new Count();
                track.file = new File(entry.path);
                tracks.put(entry.path, track);
            }

            // the newest line knows the tags best
            track.label = getLabel(entry);
            track.seconds += entry.seconds;
            track.plays ++;

            if (!entry.cassette.isEmpty())
            {
                Count cassette = cassettes.get(entry.cassette);

                if (cassette == null)
                {
                    cassette = new Count();
                    cassette.label = entry.cassette;
                    cassettes.put(entry.cassette, cassette);
                }

                cassette.seconds += entry.seconds;
                cassette.plays ++;
            }
        }

        result.days = days.size();
        result.tracks.addAll(tracks.values());
        result.cassettes.addAll(cassettes.values());

        // a track by how often it was heard, a cassette by how long; ties by the other, then by name, so that the order never wavers
        Collections.sort(result.tracks, (a, b) -> a.plays != b.plays ? b.plays - a.plays : a.seconds != b.seconds ? Double.compare(b.seconds, a.seconds) : a.label.compareTo(b.label));
        Collections.sort(result.cassettes, (a, b) -> a.seconds != b.seconds ? Double.compare(b.seconds, a.seconds) : a.label.compareTo(b.label));

        return result;
    }
}
