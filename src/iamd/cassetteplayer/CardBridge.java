package iamd.cassetteplayer;

import java.io.File;
import java.io.PrintStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

import javax.smartcardio.Card;
import javax.smartcardio.CardException;
import javax.smartcardio.CardTerminal;
import javax.smartcardio.CommandAPDU;
import javax.smartcardio.ResponseAPDU;
import javax.smartcardio.TerminalFactory;

/**
 * Fork: looks for NFC cards on a card reader (PC/SC, the interface every usual USB reader has) and writes
 * what it sees, line by line:
 *
 *   reader NAME    a reader that may be used is there          reader        none is there
 *   found NAMES    none of those, but these (with tabs between) that nobody has allowed yet
 *   card UID       this card was laid on                       unreadable    a card that gives no number
 *   lying UID      this card lay there already when the program or the reader started
 *   changing       a phone or the like, whose number is another one each time
 *   unavailable    this computer has no service for card readers; the program ends
 *
 * Only the number every card carries is read. Nothing is written to a card. Only readers whose names are given
 * as arguments are ever spoken to: what else answers as a card reader may be the key to somebody's accounts.
 *
 * It runs as a program of its own (see CardReader): the card library of Java never recovers once the service
 * of the system was restarted, a new process does.
 */
final public class CardBridge
{
    /** Java only says what is there; asked anew each time, so that a reader can be plugged in at any time. */
    public interface Terminals
    {
        public List<CardTerminal> list() throws CardException;
    }

    static final private int LOOK_MILLISECONDS = 200, LOOK_WITHOUT_READER_MILLISECONDS = 1500;
    /** How often a card that does not answer is asked again. Laid on slowly, the first attempts often fail. */
    static final private int ATTEMPTS = 8;
    /** Surely no reader but a key to somebody's accounts: these are not even offered. */
    static final private String[] NOT_READERS = { "yubi", "nitrokey", "solokey", "token", "security key", "fido", "gnuk", "ledger", "trezor", " sam " };

    final private Terminals terminals;
    final private Consumer<String> out;
    final private Set<String> allowed;
    /** Readers that were there when it was looked last: only on those a card can be laid on. */
    private Set<String> known = new HashSet<String>();
    /** Readers with a card on them, and how often it was asked in vain. ATTEMPTS: done with this card. */
    final private Map<String, Integer> present = new HashMap<String, Integer>();
    /** Readers that started with a card on them, until that is taken away. */
    final private Set<String> lying = new HashSet<String>();
    private String reported = null;

    public CardBridge(Terminals terminals, Consumer<String> out, java.util.Collection<String> allowed)
    {
        this.terminals = terminals;
        this.out = out;
        this.allowed = new HashSet<String>(allowed);
    }

    /** The name without the two numbers PC/SC puts behind it. They change with the socket it is plugged into. */
    static public String getName(CardTerminal terminal)
    {
        return terminal.getName().replaceFirst("( [0-9A-Fa-f]{2}){1,2}$", "").replaceAll("\\s+", " ").trim();
    }

    static public boolean isCardReader(String name)
    {
        String lower = " " + name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", " ") + " ";

        for (String word : NOT_READERS)
        {
            if (lower.contains(word))
                return false;
        }

        return true;
    }

    /** Looks once. True if there is a reader. */
    public boolean look() throws CardException
    {
        List<CardTerminal> readers = new ArrayList<CardTerminal>();
        List<String> found = new ArrayList<String>();

        for (CardTerminal terminal : this.terminals.list())
        {
            if (!isCardReader(terminal.getName()))
                continue;

            if (this.allowed.contains(getName(terminal)))
                readers.add(terminal);
            else if (!found.contains(getName(terminal)))
                found.add(getName(terminal));
        }

        String line = !readers.isEmpty() ? "reader " + getName(readers.get(0)) : found.isEmpty() ? "reader" : "found " + String.join("\t", found);

        if (!line.equals(this.reported))
            this.out.accept(this.reported = line);

        Set<String> names = new HashSet<String>();

        for (CardTerminal reader : readers)
        {
            names.add(reader.getName());

            if (!reader.isCardPresent())
                this.present.remove(reader.getName());
            else if (this.present.getOrDefault(reader.getName(), 0) < ATTEMPTS)
                this.read(reader, !this.known.contains(reader.getName()) || this.lying.contains(reader.getName()));

            if (!this.present.containsKey(reader.getName()))
                this.lying.remove(reader.getName());
        }

        this.present.keySet().retainAll(names);
        this.lying.retainAll(names);
        this.known = names;

        return !readers.isEmpty();
    }

    private void read(CardTerminal reader, boolean before)
    {
        if (before)
            this.lying.add(reader.getName());

        int attempts = this.present.getOrDefault(reader.getName(), 0) + 1;
        String uid = null;

        try
        {
            Card card = reader.connect("*");

            try
            {
                // "give me the number of the card", answered by the reader itself (PC/SC part 3)
                ResponseAPDU answer = card.getBasicChannel().transmit(new CommandAPDU(new byte[] { (byte) 0xff, (byte) 0xca, 0, 0, 0 }));

                if (answer.getSW() == 0x9000 && answer.getData().length >= 4)
                {
                    StringBuilder hex = new StringBuilder();

                    for (byte b : answer.getData())
                        hex.append(String.format("%02X", b));

                    uid = hex.toString();
                }
            }
            finally
            {
                card.disconnect(false);
            }
        }
        catch (CardException | IllegalStateException e)
        {
            // taken away again or not quite on the reader yet
        }

        if (uid != null)
        {
            attempts = ATTEMPTS;
            // four bytes that begin with 08 are drawn anew each time (ISO 14443-3): phones and passports
            this.out.accept(uid.length() == 8 && uid.startsWith("08") ? "changing" : (before ? "lying " : "card ") + uid);
        }
        else if (attempts >= ATTEMPTS)
        {
            this.out.accept("unreadable");
        }

        this.present.put(reader.getName(), attempts);
    }

    /** Where Linux keeps the library, if Java does not find it by itself. */
    static private void findLibrary()
    {
        if (System.getProperty("sun.security.smartcardio.library") != null || !System.getProperty("os.name", "").startsWith("Linux"))
            return;

        String arch = System.getProperty("os.arch", "").replace("amd64", "x86_64");

        for (String folder : new String[] { "/usr/lib/" + arch + "-linux-gnu", "/lib/" + arch + "-linux-gnu", "/usr/lib/arm-linux-gnueabihf", "/usr/lib64", "/usr/lib" })
        {
            File library = new File(folder, "libpcsclite.so.1");

            if (library.isFile())
            {
                System.setProperty("sun.security.smartcardio.library", library.getPath());
                return;
            }
        }
    }

    static public void main(String[] args) throws Exception
    {
        final PrintStream lines = System.out;

        // The player holds the other end of our input. When it is gone, however it went, so are we.
        Thread end = new Thread(() ->
        {
            try
            {
                while (System.in.read() >= 0) { }
            }
            catch (java.io.IOException e)
            {
                // the same: the player is gone
            }

            Runtime.getRuntime().halt(0);
        });

        end.setDaemon(true);
        end.start();

        findLibrary();

        TerminalFactory factory;

        try
        {
            factory = TerminalFactory.getInstance("PC/SC", null);
        }
        catch (java.security.NoSuchAlgorithmException | LinkageError e)
        {
            lines.println("unavailable");
            lines.flush();
            return;
        }

        CardBridge bridge = new CardBridge(() -> list(factory), line ->
        {
            lines.println(line);
            lines.flush();
        }, java.util.Arrays.asList(args));

        // an error that is none of a single card ends the program, and the player starts it anew
        while (true)
            Thread.sleep(bridge.look() ? LOOK_MILLISECONDS : LOOK_WITHOUT_READER_MILLISECONDS);
    }

    /** No reader at all is an error for some systems and an empty list for others. */
    static private List<CardTerminal> list(TerminalFactory factory) throws CardException
    {
        try
        {
            return factory.terminals().list();
        }
        catch (CardException e)
        {
            if (e.getCause() != null && String.valueOf(e.getCause().getMessage()).contains("NO_READERS"))
                return new ArrayList<CardTerminal>();

            throw e;
        }
    }
}
