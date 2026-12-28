package iamd.cassetteplayer.audio;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import javax.swing.SwingUtilities;

/**
 * Fork: the record key of the deck. Records what the computer is playing (the monitor of the default
 * output of PulseAudio or PipeWire), the microphone (the default input), or both mixed, into a FLAC file,
 * with ffmpeg doing the work. One take is one file.
 *
 * Nothing of the audio set-up is changed: the recorder only opens a recording stream, as any recording
 * program does.
 *
 * System properties:
 * cassette.record.source      name of the source to record instead of the monitor of the default output
 * cassette.record.input       complete input arguments for ffmpeg, separated by blanks (for the test bench)
 * cassette.record.input2      the same for the second input of a mixed take (for the test bench)
 * cassette.record.folder      where the takes are stored
 * cassette.record.maxminutes  a take ends by itself after this time (default 60), so a forgotten
 *                             recording cannot fill the disk
 */
final public class Recorder
{
    public interface Listener
    {
        /**
         * Called once per take on the event thread. file is null if nothing was kept (shorter than a second,
         * or an error, then error says why).
         */
        public void onRecordingEnded(File file, double seconds, String error);
    }

    static final public int SAMPLE_RATE = 48000, CHANNELS = 2;

    /** Takes shorter than this are a slip of the finger and are thrown away. */
    static final private double MIN_SECONDS = 1.0;

    private Process process = null;
    private Thread reader = null;
    private Listener listener = null;
    private File target = null, part = null, log = null;
    private String sourceName = "";
    private volatile long frames = 0;
    private volatile boolean stopping = false;

    private boolean delivered = true;
    private File resultFile = null;
    private double resultSeconds = 0;
    private String resultError = null;

    /** What a take records. */
    public enum Source
    {
        /** What the computer is playing: the monitor of the default output. In a call that is the others. */
        COMPUTER,
        /** The microphone: the default input. */
        MICROPHONE,
        /** Both mixed into one take. In a call that is the others and oneself. */
        BOTH;

        public Source next()
        {
            return values()[(this.ordinal() + 1) % values().length];
        }
    }

    private volatile Source source = Source.COMPUTER;

    /** What the next take records. */
    public void setSource(Source source) { this.source = source == null ? Source.COMPUTER : source; }
    public Source getSource()            { return this.source; }

    public boolean isAvailable()
    {
        return Ffmpeg.isAvailable();
    }

    /** True from the start of a take until its result has been handed to the listener. */
    public synchronized boolean isRecording()
    {
        return this.process != null;
    }

    /** True once the take was told to stop and is being finished. */
    public boolean isStopping()
    {
        return this.stopping && isRecording();
    }

    public double getSeconds()
    {
        return (double) this.frames / SAMPLE_RATE;
    }

    /** What is being recorded, for the display. */
    public synchronized String getSourceName()
    {
        return this.sourceName;
    }

    static public int getMaxSeconds()
    {
        try
        {
            return Math.max(1, (int) Math.round(Double.parseDouble(System.getProperty("cassette.record.maxminutes", "60")) * 60));
        }
        catch (NumberFormatException e)
        {
            return 3600;
        }
    }

    /** Folder for the takes of one cassette. */
    static public File getFolder(String cassetteName)
    {
        String property = System.getProperty("cassette.record.folder");
        File home = new File(System.getProperty("user.home"));
        File root;

        if (property != null && !property.isEmpty())
            root = new File(property);
        else
            root = new File(home, "Cassette recordings");

        String name = cassetteName == null ? "" : cassetteName.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", "_").trim();

        while (name.startsWith("."))
            name = name.substring(1);

        if (name.length() > 80)
            name = name.substring(0, 80).trim();

        return new File(root, name.isEmpty() ? "Tape" : name);
    }

    /** The inputs of a take for ffmpeg: one, or two that are mixed. */
    static final private class Input
    {
        final List<String> arguments = new ArrayList<String>();
        int count = 0;
        String name = "";

        /** One more input. Each one ends by itself at the time limit. */
        void add(List<String> input)
        {
            this.arguments.addAll(Arrays.asList("-t", String.valueOf(getMaxSeconds())));
            this.arguments.addAll(input);
            this.count ++;
        }
    }

    static private String property(String key)
    {
        String value = System.getProperty(key);

        return value == null ? "" : value.trim();
    }

    static private String findMonitor() throws IOException
    {
        String sink;

        try
        {
            sink = Ffmpeg.run(Arrays.asList("pactl", "get-default-sink"), 5).trim();
        }
        catch (IOException e)
        {
            throw new IOException("Cannot find out what the computer is playing (pactl get-default-sink). "
                    + "Name the source with -Dcassette.record.source=<source>.", e);
        }

        if (sink.isEmpty())
            throw new IOException("The computer has no sound output to record from.");

        return sink + ".monitor";
    }

    static private String findMicrophone() throws IOException
    {
        String source;

        try
        {
            source = Ffmpeg.run(Arrays.asList("pactl", "get-default-source"), 5).trim();
        }
        catch (IOException e)
        {
            throw new IOException("Cannot find the microphone (pactl get-default-source).", e);
        }

        // Without any input the sound server offers the monitor of the output as its default source
        if (source.isEmpty() || source.endsWith(".monitor"))
            throw new IOException("The computer has no microphone or other sound input.");

        return source;
    }

    /** A sound input of Windows: the name it shows, and the name that never changes and has no special characters. */
    static final public class WindowsInput
    {
        final public String name, address;

        WindowsInput(String name, String address)
        {
            this.name = name;
            this.address = address;
        }

        /** True for an input that carries what the computer is playing. Sound cards name it in these ways. */
        public boolean isLoopback()
        {
            return this.name.toLowerCase(java.util.Locale.ROOT).matches(".*(stereo ?mix|stereomischpult|stereomix|what u hear|wave out|wave-out|loopback|mixage st.r.o|mezcla est.reo).*");
        }
    }

    /**
     * Reads the sound inputs from what "ffmpeg -list_devices true -f dshow -i dummy" prints: a line with the
     * name in quotes and "(audio)", followed by a line with the alternative name.
     */
    static public List<WindowsInput> parseWindowsInputs(String listing)
    {
        List<WindowsInput> inputs = new ArrayList<WindowsInput>();
        String name = null;

        for (String line : listing.split("\\R"))
        {
            int first = line.indexOf('"'), last = line.lastIndexOf('"');

            if (first < 0 || last <= first)
                continue;

            String quoted = line.substring(first + 1, last);

            if (line.contains("Alternative name"))
            {
                if (name != null)
                    inputs.add(new WindowsInput(name, quoted));

                name = null;
            }
            else
            {
                // a device without an alternative name is addressed by the name it shows
                if (name != null)
                    inputs.add(new WindowsInput(name, name));

                name = line.substring(last + 1).contains("(audio)") ? quoted : null;
            }
        }

        if (name != null)
            inputs.add(new WindowsInput(name, name));

        return inputs;
    }

    static private List<WindowsInput> findWindowsInputs() throws IOException
    {
        // ffmpeg prints the list as messages and ends with an error, because "dummy" is no device: both are meant
        Process process = new ProcessBuilder(Ffmpeg.getFfmpeg(), "-hide_banner", "-list_devices", "true", "-f", "dshow", "-i", "dummy")
                .redirectInput(ProcessBuilder.Redirect.from(new File(nullDevice())))
                .redirectErrorStream(true)
                .start();

        try (InputStream is = process.getInputStream())
        {
            java.io.ByteArrayOutputStream output = new java.io.ByteArrayOutputStream();

            is.transferTo(output);

            if (!process.waitFor(10, TimeUnit.SECONDS))
                throw new IOException("ffmpeg did not list the sound inputs within 10 s.");

            return parseWindowsInputs(new String(output.toByteArray(), StandardCharsets.UTF_8));
        }
        catch (InterruptedException e)
        {
            Thread.currentThread().interrupt();
            throw new IOException(e);
        }
        finally
        {
            process.destroyForcibly();
        }
    }

    static private String nullDevice()
    {
        return new File("/dev/null").exists() ? "/dev/null" : "NUL";
    }

    /**
     * Windows has no sound server that hands out what the computer is playing. A take comes from the sound
     * inputs: the microphone or line input, and for the sound of the computer an input like "Stereo Mix",
     * which some sound cards offer.
     */
    static private Input getWindowsInput(Source source, String named) throws IOException
    {
        Input input = new Input();

        if (!named.isEmpty())
        {
            input.add(Arrays.asList("-f", "dshow", "-i", "audio=" + named));
            input.name = "LINE";

            return input;
        }

        WindowsInput computer = null, microphone = null;

        for (WindowsInput candidate : findWindowsInputs())
        {
            if (candidate.isLoopback())
                computer = computer == null ? candidate : computer;
            else
                microphone = microphone == null ? candidate : microphone;
        }

        if (source != Source.MICROPHONE && computer == null)
            throw new IOException("Windows offers no sound input here that carries what the computer is playing (some sound cards have one, named \"Stereo Mix\"). "
                    + "Press the key next to REC to record from the microphone or line input instead.");

        if (source != Source.COMPUTER && microphone == null)
            throw new IOException("The computer has no microphone or other sound input.");

        if (source != Source.MICROPHONE)
            input.add(Arrays.asList("-f", "dshow", "-i", "audio=" + computer.address));

        if (source != Source.COMPUTER)
            input.add(Arrays.asList("-f", "dshow", "-i", "audio=" + microphone.address));

        input.name = source == Source.BOTH ? "PC+MIC" : source == Source.MICROPHONE ? "MIC" : "MONITOR";

        return input;
    }

    static private Input getInput(Source source) throws IOException
    {
        Input input = new Input();
        String test = property("cassette.record.input");

        if (!test.isEmpty())
        {
            input.add(Arrays.asList(test.split("\\s+")));

            if (source == Source.BOTH)
            {
                String second = property("cassette.record.input2");

                input.add(Arrays.asList((second.isEmpty() ? test : second).split("\\s+")));
            }

            input.name = "TEST";

            return input;
        }

        if (System.getProperty("os.name", "").startsWith("Windows"))
            return getWindowsInput(source, property("cassette.record.source"));

        String named = property("cassette.record.source");

        if (!named.isEmpty())
        {
            input.add(Arrays.asList("-f", "pulse", "-i", named));
            input.name = named.endsWith(".monitor") ? "MONITOR" : "LINE";

            return input;
        }

        if (source != Source.MICROPHONE)
            input.add(Arrays.asList("-f", "pulse", "-i", findMonitor()));

        if (source != Source.COMPUTER)
            input.add(Arrays.asList("-f", "pulse", "-i", findMicrophone()));

        input.name = source == Source.BOTH ? "PC+MIC" : source == Source.MICROPHONE ? "MIC" : "MONITOR";

        return input;
    }

    /** Two inputs become one sound: both to the format of the take, added without making either quieter, peaks held below full scale. */
    static final private String MIX = "[0:a:0]aresample=" + SAMPLE_RATE + ":async=1,aformat=sample_fmts=fltp:channel_layouts=stereo[one];"
            + "[1:a:0]aresample=" + SAMPLE_RATE + ":async=1,aformat=sample_fmts=fltp:channel_layouts=stereo[two];"
            + "[one][two]amix=inputs=2:duration=longest:normalize=0,alimiter=limit=0.95:level=0,asplit=2[file][meter]";

    /**
     * Starts a take. Returns at once, the listener gets the result when the take has ended: after
     * {@link #stop()}, at the time limit, or when the source goes away.
     */
    public synchronized void start(File target, Map<String, String> tags, Listener listener) throws IOException
    {
        if (this.process != null)
            throw new IOException("A recording is already running.");

        Input input = getInput(this.source);
        String name = input.name;
        String file = input.count > 1 ? "[file]" : "0:a:0", meter = input.count > 1 ? "[meter]" : "0:a:0";
        File folder = target.getAbsoluteFile().getParentFile();

        Files.createDirectories(folder.toPath());

        File part = new File(folder, target.getName() + ".part");
        File log = File.createTempFile("cassette-record", ".log");

        List<String> command = new ArrayList<String>(Arrays.asList(Ffmpeg.getFfmpeg(), "-hide_banner", "-loglevel", "error", "-y"));

        command.addAll(input.arguments);

        if (input.count > 1)
            command.addAll(Arrays.asList("-filter_complex", MIX));

        command.addAll(Arrays.asList("-map", file, "-ac", String.valueOf(CHANNELS), "-ar", String.valueOf(SAMPLE_RATE), "-c:a", "flac", "-sample_fmt", "s16"));

        if (tags != null)
        {
            for (Map.Entry<String, String> tag : tags.entrySet())
            {
                command.add("-metadata");
                command.add(tag.getKey() + "=" + tag.getValue());
            }
        }

        // second output: the same sound as plain samples for the level meters and the clock
        command.addAll(Arrays.asList("-f", "flac", part.getPath(),
                "-map", meter, "-ac", String.valueOf(CHANNELS), "-ar", String.valueOf(SAMPLE_RATE), "-f", "s16le", "-"));

        final Process process;

        try
        {
            process = new ProcessBuilder(command).redirectError(log).start();
        }
        catch (IOException e)
        {
            log.delete();
            throw e;
        }

        this.process = process;
        this.listener = listener;
        this.target = target;
        this.part = part;
        this.log = log;
        this.sourceName = name;
        this.frames = 0;
        this.stopping = false;
        this.delivered = false;
        this.resultFile = null;
        this.resultError = null;

        this.reader = new Thread(new Runnable()
        {
            @Override
            public void run()
            {
                read(process);
            }
        }, "cassette-recorder");
        this.reader.setDaemon(true);
        this.reader.start();
    }

    private void read(Process process)
    {
        byte[] buffer = new byte[SAMPLE_RATE / 25 * CHANNELS * 2];
        int filled = 0;

        try (InputStream is = process.getInputStream())
        {
            int count;

            while ((count = is.read(buffer, filled, buffer.length - filled)) > 0)
            {
                filled += count;

                int whole = filled - filled % (CHANNELS * 2);

                if (whole > 0)
                {
                    LevelMeter.feed(buffer, whole, CHANNELS);
                    this.frames += whole / (CHANNELS * 2);
                    System.arraycopy(buffer, whole, buffer, 0, filled - whole);
                    filled -= whole;
                }
            }
        }
        catch (IOException e)
        {
            // the pipe broke: the take ends here, what was written is kept
        }

        int exit = -1;

        try
        {
            if (!process.waitFor(10, TimeUnit.SECONDS))
            {
                process.destroyForcibly();
                process.waitFor(5, TimeUnit.SECONDS);
            }

            exit = process.isAlive() ? -1 : process.exitValue();
        }
        catch (InterruptedException e)
        {
            process.destroyForcibly();
            Thread.currentThread().interrupt();
        }

        LevelMeter.reset();

        double seconds = getSeconds();
        File file = null;
        String error = null;

        try
        {
            if (seconds >= MIN_SECONDS && this.part.length() > 0)
            {
                Files.move(this.part.toPath(), this.target.toPath(), StandardCopyOption.REPLACE_EXISTING);
                file = this.target;
            }
            else
            {
                Files.deleteIfExists(this.part.toPath());

                if (!this.stopping || exit != 0)
                    error = "Nothing was recorded. " + lastLine(this.log);
            }
        }
        catch (IOException e)
        {
            error = "The recording could not be stored: " + e.getMessage();
        }

        this.log.delete();

        synchronized (this)
        {
            this.resultFile = file;
            this.resultSeconds = seconds;
            this.resultError = error;
        }

        SwingUtilities.invokeLater(new Runnable()
        {
            @Override
            public void run()
            {
                deliver();
            }
        });
    }

    static private String lastLine(File log)
    {
        try
        {
            List<String> lines = Files.readAllLines(log.toPath(), StandardCharsets.UTF_8);

            for (int i = lines.size() - 1; i >= 0; i --)
                if (!lines.get(i).trim().isEmpty())
                    return lines.get(i).trim();
        }
        catch (IOException e)
        {
            // no reason to give then
        }

        return "";
    }

    /** Hands the result to the listener, once. */
    private void deliver()
    {
        Listener listener;
        File file;
        double seconds;
        String error;

        synchronized (this)
        {
            if (this.delivered)
                return;

            this.delivered = true;
            this.process = null;
            this.reader = null;
            this.stopping = false;

            listener = this.listener;
            file = this.resultFile;
            seconds = this.resultSeconds;
            error = this.resultError;
        }

        if (listener != null)
            listener.onRecordingEnded(file, seconds, error);
    }

    /** Ends the take. Returns at once, the listener is called when the file is complete. */
    public void stop()
    {
        final Process process;

        synchronized (this)
        {
            process = this.process;

            if (process == null || this.stopping)
                return;

            this.stopping = true;
        }

        try
        {
            // "q" lets ffmpeg finish the file properly
            OutputStream os = process.getOutputStream();

            os.write('q');
            os.flush();
            os.close();
        }
        catch (IOException e)
        {
            process.destroy();
        }

        Thread watchdog = new Thread(new Runnable()
        {
            @Override
            public void run()
            {
                try
                {
                    if (!process.waitFor(5, TimeUnit.SECONDS))
                        process.destroy();
                }
                catch (InterruptedException e)
                {
                    process.destroy();
                }
            }
        }, "cassette-recorder-stop");

        watchdog.setDaemon(true);
        watchdog.start();
    }

    /**
     * Ends the take and waits for the file, for the moment the program closes. The listener has been called
     * when this returns. Call on the event thread.
     */
    public void stopAndWait()
    {
        Thread reader;

        synchronized (this)
        {
            reader = this.reader;
        }

        if (reader == null)
            return;

        stop();

        try
        {
            reader.join(20000);
        }
        catch (InterruptedException e)
        {
            Thread.currentThread().interrupt();
        }

        if (!reader.isAlive())
            deliver();
    }
}
