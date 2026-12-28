package iamd.cassetteplayer.model;

import java.io.File;
import java.io.IOException;
import java.nio.file.FileVisitOption;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.ToDoubleFunction;
import java.util.prefs.Preferences;

import iamd.cassetteplayer.Cassette;
import iamd.cassetteplayer.audio.AudioFormats;
import iamd.cassetteplayer.audio.MP3FilePlayerWrapper;

/**
 * Fork: the folder where the user keeps the music. The player only reads in it. It is asked for once and
 * serves two things: the list of music that is on no cassette yet, and the mixtape made from that list.
 */
final public class MusicFolder
{
    /** A scan stops here and says so. Far more than a collection has, it only keeps a wrong folder (a whole disk) from filling the memory. */
    static final public int LIMIT = 200_000;

    /** How deep folders are followed. Links to folders are followed too, a loop of links ends here at the latest. */
    static final private int DEPTH = 24;

    static final private Preferences preferences = Preferences.userNodeForPackage(MusicFolder.class);

    private MusicFolder() { }

    /** The chosen folder, null if none was chosen yet or it is not there (a drive that is not connected). */
    static public File get()
    {
        String path = preferences.get("musicFolder", null);

        if (path == null || path.isEmpty())
            return null;

        File folder = new File(path);

        return folder.isDirectory() ? folder : null;
    }

    /** The chosen folder as it was stored, even if it is not there now. Null if none was chosen. */
    static public File getStored()
    {
        String path = preferences.get("musicFolder", null);

        return path == null || path.isEmpty() ? null : new File(path);
    }

    static public void set(File folder)
    {
        if (folder == null)
            preferences.remove("musicFolder");
        else
            preferences.put("musicFolder", folder.getAbsolutePath());
    }

    /**
     * A folder to start the question from: the deepest one that holds at least four fifths of the music
     * that is on the cassettes. Null if there is no such folder below the top of the disk.
     */
    static public File suggest(Cassette[] cassettes)
    {
        Map<File, Integer> counts = new HashMap<File, Integer>();
        int files = 0;

        for (File file : getFilesOnTape(cassettes))
        {
            files ++;

            for (File folder = file.getAbsoluteFile().getParentFile(); folder != null; folder = folder.getParentFile())
                counts.merge(folder, 1, Integer::sum);
        }

        File best = null;
        int bestDepth = 0;

        for (Map.Entry<File, Integer> entry : counts.entrySet())
        {
            int depth = depth(entry.getKey());

            // not the top of the disk, and not a folder right below it such as /home
            if (entry.getValue() * 5 >= files * 4 && depth > Math.max(1, bestDepth) && entry.getKey().isDirectory())
            {
                best = entry.getKey();
                bestDepth = depth;
            }
        }

        return best;
    }

    static private int depth(File folder)
    {
        int depth = 0;

        for (File parent = folder.getParentFile(); parent != null; parent = parent.getParentFile())
            depth ++;

        return depth;
    }

    /** Every music file of every cassette, each once. */
    static public List<File> getFilesOnTape(Cassette[] cassettes)
    {
        List<File> files = new ArrayList<File>();
        Set<File> seen = new HashSet<File>();

        for (Cassette cassette : cassettes)
        {
            for (Cassette.Side side : Cassette.Side.values())
            {
                for (MP3FilePlayerWrapper track : cassette.getCassetteSide(side).getAudioPlayersWithNoNoise())
                {
                    if (track.file != null && seen.add(track.file.getAbsoluteFile()))
                        files.add(track.file.getAbsoluteFile());
                }
            }
        }

        return files;
    }

    /** What a scan found. */
    static public class Scan
    {
        /** The music files, sorted by their path without regard to case. */
        final public List<File> files = new ArrayList<File>();
        /** Folders that could not be read. */
        public int unreadable = 0;
        /** True if the scan stopped at LIMIT files. */
        public boolean truncated = false;
        /** True if it was cancelled. */
        public boolean cancelled = false;
    }

    /**
     * All music files below a folder. Hidden folders (their name starts with a dot) are left out. A folder
     * that cannot be read is counted and skipped. Nothing is opened, only names are read.
     *
     * @param cancelled asked now and then, null: never cancelled
     */
    static public Scan scan(File root, final BooleanSupplier cancelled) throws IOException
    {
        final Scan scan = new Scan();
        final Path top = root.toPath();

        Files.walkFileTree(top, EnumSet.of(FileVisitOption.FOLLOW_LINKS), DEPTH, new SimpleFileVisitor<Path>()
        {
            @Override
            public FileVisitResult preVisitDirectory(Path folder, BasicFileAttributes attributes)
            {
                if (cancelled != null && cancelled.getAsBoolean())
                {
                    scan.cancelled = true;
                    return FileVisitResult.TERMINATE;
                }

                Path name = folder.getFileName();

                return !folder.equals(top) && name != null && name.toString().startsWith(".") ? FileVisitResult.SKIP_SUBTREE : FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFile(Path path, BasicFileAttributes attributes)
            {
                File file = path.toFile();

                if (attributes.isRegularFile() && !file.getName().startsWith(".") && AudioFormats.isAudio(file))
                {
                    if (scan.files.size() >= LIMIT)
                    {
                        scan.truncated = true;
                        return FileVisitResult.TERMINATE;
                    }

                    scan.files.add(file);
                }

                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFileFailed(Path path, IOException e)
            {
                // a folder without permission, a loop of links, a file that vanished meanwhile
                scan.unreadable ++;
                return FileVisitResult.CONTINUE;
            }
        });

        Collections.sort(scan.files, (a, b) ->
        {
            int order = a.getPath().compareToIgnoreCase(b.getPath());

            return order != 0 ? order : a.getPath().compareTo(b.getPath());
        });

        return scan;
    }

    /**
     * The name a file is compared by: its real path, so that a link and its target are the same music.
     * A file that is gone is compared by its plain path.
     */
    static public String key(File file)
    {
        try
        {
            return file.toPath().toRealPath().toString();
        }
        catch (IOException | RuntimeException e)
        {
            return file.getAbsoluteFile().toPath().normalize().toString();
        }
    }

    /** The files of a scan that are on no cassette, in the order of the scan. */
    static public List<File> getNotOnTape(List<File> scanned, Cassette[] cassettes)
    {
        Set<String> onTape = new HashSet<String>();

        for (File file : getFilesOnTape(cassettes))
            onTape.add(key(file));

        List<File> rest = new ArrayList<File>();
        Set<String> seen = new HashSet<String>();

        for (File file : scanned)
        {
            String key = key(file);

            // the same music twice in the scan (a link next to its target) is listed once
            if (!onTape.contains(key) && seen.add(key))
                rest.add(file);
        }

        return rest;
    }

    /** A mixtape: the files of its two sides and how long each side plays. */
    static public class Mix
    {
        final public List<File> sideA = new ArrayList<File>(), sideB = new ArrayList<File>();
        public double secondsA = 0, secondsB = 0;
        /** The length of each file of the two sides, in seconds. */
        final public Map<File, Double> seconds = new HashMap<File, Double>();
        /** How many files were looked at for their length. */
        public int examined = 0;

        public boolean isEmpty()
        {
            return this.sideA.isEmpty() && this.sideB.isEmpty();
        }
    }

    /** A track longer than this share of a side is no track for a mixtape (a whole album or DJ set in one file). */
    static final public double LONGEST_TRACK = 0.4;

    /** A side is full when less than this is left on it, in seconds: hardly a track is that short. On a very short side it is a tenth of the side. */
    static final private double FULL = 150;

    /** At most this many files are opened to learn their length, so that a mixtape never takes minutes. */
    static final private int EXAMINE = 200;

    /**
     * Fills the two sides of a cassette with music drawn from the candidates. The same candidates and the
     * same seed give the same mixtape, whatever order the candidates come in.
     *
     * @param sideSeconds length of one side
     * @param length      the length of a file in seconds; 0 or less: cannot be played, left out
     */
    static public Mix mix(List<File> candidates, long seed, double sideSeconds, ToDoubleFunction<File> length)
    {
        return mix(candidates, seed, sideSeconds, length, null);
    }

    /** A file bigger than this is looked at last: it is rather a whole set in one file than a track. */
    static final private long BIG = 80L * 1024 * 1024;

    /**
     * The same, telling how far it is.
     *
     * @param progress is told after every file how many were looked at, null: nobody listens
     */
    static public Mix mix(List<File> candidates, long seed, double sideSeconds, ToDoubleFunction<File> length, java.util.function.IntConsumer progress)
    {
        return mix(candidates, seed, sideSeconds, length, progress, 1);
    }

    /**
     * The same, opening several files at a time. The mixtape is the same whatever the number of threads.
     *
     * @param threads how many files are opened at once; more than 1 only if <code>length</code> may be called from several threads
     */
    static public Mix mix(List<File> candidates, long seed, double sideSeconds, final ToDoubleFunction<File> length, java.util.function.IntConsumer progress, int threads)
    {
        List<File> shuffled = new ArrayList<File>(candidates);

        Collections.sort(shuffled, (a, b) -> a.getPath().compareTo(b.getPath()));
        Collections.shuffle(shuffled, new Random(seed));

        // Learning the length of a file means opening it, and only so many are opened. So the files that
        // are likely to be single tracks come first, in their drawn order, the very big ones after them.
        List<File> order = new ArrayList<File>(), big = new ArrayList<File>();

        for (File file : shuffled)
            (file.length() > BIG ? big : order).add(file);

        order.addAll(big);

        Mix mix = new Mix();
        double full = Math.min(FULL, sideSeconds / 10);
        // lengths read ahead of the file the loop is at; a file that cannot be read has 0
        Map<File, Double> ahead = new HashMap<File, Double>();
        java.util.concurrent.ExecutorService pool = threads > 1 ? java.util.concurrent.Executors.newFixedThreadPool(threads, runnable ->
        {
            Thread thread = new Thread(runnable, "mixtape");

            thread.setDaemon(true);

            return thread;
        }) : null;

        try
        {
            for (int index = 0; index < order.size(); index ++)
            {
                File file = order.get(index);

                if (mix.examined >= EXAMINE || (sideSeconds - mix.secondsA < full && sideSeconds - mix.secondsB < full))
                    break;

                if (!ahead.containsKey(file))
                    readAhead(order, index, Math.min(Math.max(1, threads), EXAMINE - mix.examined), length, pool, ahead);

                double seconds = ahead.get(file);

                mix.examined ++;

                if (progress != null)
                    progress.accept(mix.examined);

                add(mix, file, seconds, sideSeconds);
            }
        }
        finally
        {
            if (pool != null)
                pool.shutdownNow();
        }

        return mix;
    }

    /** Reads the lengths of the next files, several at once if there is a pool. What fails counts as 0. */
    static private void readAhead(List<File> order, int from, int count, final ToDoubleFunction<File> length, java.util.concurrent.ExecutorService pool, Map<File, Double> ahead)
    {
        List<File> files = new ArrayList<File>(order.subList(from, Math.min(order.size(), from + count)));

        if (pool == null)
        {
            for (File file : files)
                ahead.put(file, safely(length, file));

            return;
        }

        List<java.util.concurrent.Future<Double>> results = new ArrayList<java.util.concurrent.Future<Double>>();

        for (final File file : files)
            results.add(pool.submit(() -> safely(length, file)));

        for (int i = 0; i < files.size(); i ++)
        {
            double seconds = 0;

            try
            {
                seconds = results.get(i).get();
            }
            catch (InterruptedException e)
            {
                Thread.currentThread().interrupt();
            }
            catch (java.util.concurrent.ExecutionException | java.util.concurrent.CancellationException e)
            {
                // counts as a file that cannot be read
            }

            ahead.put(files.get(i), seconds);
        }
    }

    static private double safely(ToDoubleFunction<File> length, File file)
    {
        try
        {
            double seconds = length.applyAsDouble(file);

            return seconds > 0 ? seconds : 0;
        }
        catch (RuntimeException | LinkageError e)
        {
            return 0;
        }
    }

    /** Puts a track on the side that has room for it. */
    static private void add(Mix mix, File file, double seconds, double sideSeconds)
    {
        if (!(seconds > 0) || seconds > sideSeconds * LONGEST_TRACK)
            return;

        // The side with less music on it gets the track, so that both sides grow alike and a small
        // collection gives two short sides instead of one full and one empty.
        boolean fitsA = mix.secondsA + seconds <= sideSeconds, fitsB = mix.secondsB + seconds <= sideSeconds;

        if (fitsA && (mix.secondsA <= mix.secondsB || !fitsB))
        {
            mix.sideA.add(file);
            mix.seconds.put(file, seconds);
            mix.secondsA += seconds;
        }
        else if (fitsB)
        {
            mix.sideB.add(file);
            mix.seconds.put(file, seconds);
            mix.secondsB += seconds;
        }
    }

    /**
     * Splits files into two sides of about the same playing time, keeping their order: side A takes files
     * until it holds half of the time.
     *
     * @return the number of files on side A
     */
    static public int split(double[] seconds)
    {
        double total = 0, sum = 0;

        for (double value : seconds)
            total += Math.max(0, value);

        for (int i = 0; i < seconds.length; i ++)
        {
            double with = sum + Math.max(0, seconds[i]);

            // this file goes to the side where it brings the two closer together
            if (with > total / 2)
                return Math.abs(total / 2 - sum) <= Math.abs(with - total / 2) && i > 0 ? i : i + 1;

            sum = with;
        }

        return seconds.length;
    }
}
