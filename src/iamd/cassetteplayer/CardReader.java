package iamd.cassetteplayer;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;

/**
 * Fork: keeps the program that watches the card reader (see CardBridge) running and passes on what it says.
 * It is only started once somebody uses cards, and starts anew when it ended: after a restart of the service
 * for card readers, or when that was not ready yet.
 */
final public class CardReader
{
    static final private int FIRST_PAUSE = 2000, LONGEST_PAUSE = 60000;

    final private Consumer<String> listener;
    final private List<String> command;
    final private int longestPause;
    private volatile Process process = null;
    private volatile boolean closed = false;
    private Thread thread = null;

    /** The listener is called from a thread of its own. The command: see getCommand. */
    public CardReader(Consumer<String> listener, List<String> command)
    {
        this(listener, command, LONGEST_PAUSE);
    }

    /** For tests: with another pause. */
    public CardReader(Consumer<String> listener, List<String> command, int longestPause)
    {
        this.listener = listener;
        this.command = command;
        this.longestPause = longestPause;
    }

    /** What starts the program that looks for cards on these readers, and on no others. */
    static public List<String> getCommand(List<String> allowed)
    {
        List<String> command = new ArrayList<String>(Arrays.asList(new File(System.getProperty("java.home"), "bin" + File.separator + "java").getPath(),
                "-Xmx32m", "-XX:+UseSerialGC", "-XX:TieredStopAtLevel=1", "-Djava.awt.headless=true",
                "-cp", System.getProperty("java.class.path"), CardBridge.class.getName()));

        command.addAll(allowed);

        return command;
    }

    /** Starts watching. Called again, it does nothing. */
    public synchronized void start()
    {
        if (this.thread != null || this.closed)
            return;

        this.thread = new Thread(this::run, "cassette-cards");
        this.thread.setDaemon(true);
        this.thread.start();

        Runtime.getRuntime().addShutdownHook(new Thread(this::close));
    }

    private void run()
    {
        int pause = FIRST_PAUSE;

        while (!this.closed)
        {
            long started = System.currentTimeMillis();
            boolean unavailable = false;

            try
            {
                Process bridge = new ProcessBuilder(this.command).redirectError(ProcessBuilder.Redirect.DISCARD).start();

                this.process = bridge;

                if (this.closed)
                    bridge.destroy();

                try (BufferedReader in = new BufferedReader(new InputStreamReader(bridge.getInputStream(), StandardCharsets.UTF_8)))
                {
                    for (String line = in.readLine(); line != null && !this.closed; line = in.readLine())
                    {
                        this.listener.accept(line.trim());
                        unavailable = line.trim().equals("unavailable");
                    }
                }
                finally
                {
                    bridge.destroy();
                }
            }
            catch (IOException e)
            {
                // tried again below
            }

            if (this.closed)
                return;

            if (!unavailable)
                this.listener.accept("reader");

            // it ran for a while: a single mishap. It ends again and again: ask less and less often.
            // No service for readers: it may be installed or started later
            pause = unavailable ? this.longestPause : System.currentTimeMillis() - started > 30000 ? FIRST_PAUSE : Math.min(this.longestPause, pause * 2);

            try
            {
                Thread.sleep(pause);
            }
            catch (InterruptedException e)
            {
                return;
            }
        }
    }

    /** For tests: the program that is running now, or null. */
    public ProcessHandle getProcess()
    {
        Process bridge = this.process;

        return bridge == null ? null : bridge.toHandle();
    }

    public void close()
    {
        this.closed = true;

        Process bridge = this.process;

        if (bridge != null)
            bridge.destroy();
    }
}
