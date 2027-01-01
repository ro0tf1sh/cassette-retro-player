package iamd.cassetteplayer;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.net.StandardProtocolFamily;
import java.net.UnixDomainSocketAddress;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.channels.OverlappingFileLockException;
import java.nio.channels.ServerSocketChannel;
import java.nio.channels.SocketChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.function.Consumer;

/**
 * Fork: one player per home folder. Two of them would overwrite each other's library of cassettes. Whoever starts
 * the player while it runs, maybe minimized, gets the window of the one that runs.
 *
 * A locked file tells that one runs; the system gives it free however the player ends. The second one hands its
 * wish over through a socket next to it.
 */
final public class SingleStart
{
    /** NO_ANSWER: another one runs but does not listen. */
    public enum Result { FIRST, HANDED_OVER, NO_ANSWER }

    /** The one that runs may have begun only just now. */
    static final private int PATIENCE_MILLIS = 8000;
    static final private int LONGEST_WISH = 1 << 16, LONGEST_PATH = 100;

    final private Path lockFile, socket;
    /** The ones that hold their lock, as long as the program runs: a lock nobody refers to any more is given free by Java. */
    static final private java.util.Set<SingleStart> RUNNING = java.util.concurrent.ConcurrentHashMap.newKeySet();
    private FileLock lock = null;

    public SingleStart(File home)
    {
        this.lockFile = new File(home, ".cassettelibrary.lock").toPath();
        this.socket = getSocket(home);
    }

    /** Next to the library. The system takes no more than about 100 bytes for the path: then in the folder for such things. */
    static private Path getSocket(File home)
    {
        Path socket = new File(home, ".cassettelibrary.socket").toPath().toAbsolutePath();
        String runtime = System.getenv("XDG_RUNTIME_DIR");

        if (socket.toString().getBytes(StandardCharsets.UTF_8).length <= LONGEST_PATH || runtime == null || !new File(runtime).isDirectory())
            return socket;

        return new File(runtime, "cassettelibrary-" + java.util.UUID.nameUUIDFromBytes(socket.toString().getBytes(StandardCharsets.UTF_8)) + ".socket").toPath();
    }

    /** @param wish what the one that runs shall do, if there is one */
    public Result begin(String wish)
    {
        FileChannel channel = null;

        try
        {
            channel = FileChannel.open(this.lockFile, StandardOpenOption.CREATE, StandardOpenOption.WRITE);
            this.lock = channel.tryLock();

            if (this.lock != null)
            {
                RUNNING.add(this);
                return Result.FIRST;
            }
        }
        catch (OverlappingFileLockException e)
        {
            // held by this very program
        }
        catch (IOException | UnsupportedOperationException e)
        {
            // a file system that cannot lock: better no protection than no player
            System.err.println("Cannot tell whether the player runs already: " + e);

            return Result.FIRST;
        }

        try
        {
            channel.close();
        }
        catch (IOException e)
        {
            // nothing was written
        }

        long end = System.nanoTime() + PATIENCE_MILLIS * 1000000L;

        do
        {
            try (SocketChannel out = SocketChannel.open(UnixDomainSocketAddress.of(this.socket)))
            {
                ByteBuffer bytes = ByteBuffer.wrap(wish.getBytes(StandardCharsets.UTF_8));

                while (bytes.hasRemaining())
                    out.write(bytes);

                return Result.HANDED_OVER;
            }
            catch (IOException | RuntimeException e)
            {
                try
                {
                    Thread.sleep(200);
                }
                catch (InterruptedException interrupted)
                {
                    return Result.NO_ANSWER;
                }
            }
        }
        while (System.nanoTime() < end);

        return Result.NO_ANSWER;
    }

    /** Hears the wishes of others that were started. They arrive on a thread of their own. */
    public void listen(final Consumer<String> listener)
    {
        if (this.lock == null)
            return;

        final ServerSocketChannel server;

        try
        {
            // left behind by a player that was ended hard: nobody else can be listening there, the lock is ours
            Files.deleteIfExists(this.socket);
            server = ServerSocketChannel.open(StandardProtocolFamily.UNIX);
            server.bind(UnixDomainSocketAddress.of(this.socket));
            this.socket.toFile().deleteOnExit();

            try
            {
                Files.setPosixFilePermissions(this.socket, java.nio.file.attribute.PosixFilePermissions.fromString("rw-------"));
            }
            catch (UnsupportedOperationException e)
            {
                // Windows: the home folder is private anyway
            }
        }
        catch (IOException | RuntimeException e)
        {
            System.err.println("A second start cannot show this window: " + e);

            return;
        }

        Thread thread = new Thread(() ->
        {
            while (true)
            {
                try (SocketChannel in = server.accept())
                {
                    ByteArrayOutputStream wish = new ByteArrayOutputStream();
                    ByteBuffer buffer = ByteBuffer.allocate(4096);

                    while (wish.size() < LONGEST_WISH && in.read(buffer) >= 0)
                    {
                        wish.write(buffer.array(), 0, buffer.position());
                        buffer.clear();
                    }

                    listener.accept(new String(wish.toByteArray(), StandardCharsets.UTF_8));
                }
                catch (java.nio.channels.ClosedChannelException e)
                {
                    return;
                }
                catch (IOException | RuntimeException e)
                {
                    System.err.println("A second start was not understood: " + e);

                    // never in a hot loop
                    try
                    {
                        Thread.sleep(200);
                    }
                    catch (InterruptedException interrupted)
                    {
                        return;
                    }
                }
            }
        }, "second start");

        thread.setDaemon(true);
        thread.start();
    }
}
