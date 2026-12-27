/*
 * Part of the fork of Cassette Retro Player. Licensed under the Apache License, Version 2.0.
 */
package iamd.cassetteplayer.ui;

import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.Transferable;
import java.awt.dnd.DnDConstants;
import java.awt.dnd.DropTarget;
import java.awt.dnd.DropTargetAdapter;
import java.awt.dnd.DropTargetDragEvent;
import java.awt.dnd.DropTargetDropEvent;
import java.awt.dnd.DropTargetEvent;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.border.Border;

import net.iharder.dnd.FileDrop;

/**
 * Takes files dragged onto a component.
 *
 * It reads the list of addresses the file manager sends as plain text and takes it apart itself. The Java runtime
 * offers the same list ready made, but refuses the whole drop when one address holds a character that is not
 * escaped, and some file managers leave square brackets in file names as they are.
 */
public final class FileDropZone
{
    private static final Border HIGHLIGHT = BorderFactory.createMatteBorder(2, 2, 2, 2, new Color(0f, 0f, 1f, 0.25f));

    private FileDropZone() {}

    /** Makes the component and everything inside it take dropped files. */
    public static void install(final Component component, final FileDrop.Listener listener)
    {
        final Border[] before = new Border[1];
        final boolean[] lit = new boolean[1];
        DropTargetAdapter adapter = new DropTargetAdapter()
        {
            @Override
            public void dragEnter(DropTargetDragEvent event)
            {
                if (!carriesFiles(event.getCurrentDataFlavors()))
                {
                    event.rejectDrag();
                    return;
                }
                event.acceptDrag(DnDConstants.ACTION_COPY);
                if (component instanceof JComponent && !lit[0])
                {
                    before[0] = ((JComponent) component).getBorder();
                    ((JComponent) component).setBorder(HIGHLIGHT);
                    lit[0] = true;
                }
            }

            @Override
            public void dragExit(DropTargetEvent event)
            {
                restore();
            }

            @Override
            public void drop(DropTargetDropEvent event)
            {
                List<File> files = new ArrayList<File>();
                try
                {
                    event.acceptDrop(DnDConstants.ACTION_COPY);
                    files = read(event.getTransferable());
                    event.dropComplete(!files.isEmpty());
                }
                catch (RuntimeException e)
                {
                    event.dropComplete(false);
                }
                finally
                {
                    restore();
                }
                if (!files.isEmpty())
                    listener.filesDropped(files.toArray(new File[0]));
            }

            private void restore()
            {
                if (lit[0])
                {
                    ((JComponent) component).setBorder(before[0]);
                    lit[0] = false;
                }
            }
        };
        attach(component, adapter);
    }

    private static void attach(Component component, DropTargetAdapter adapter)
    {
        new DropTarget(component, DnDConstants.ACTION_COPY, adapter, true);
        if (component instanceof Container)
            for (Component child : ((Container) component).getComponents())
                attach(child, adapter);
    }

    private static boolean carriesFiles(DataFlavor[] flavors)
    {
        for (DataFlavor flavor : flavors)
            if (flavor.isFlavorJavaFileListType() || isUriList(flavor))
                return true;
        return false;
    }

    private static boolean isUriList(DataFlavor flavor)
    {
        return "text".equals(flavor.getPrimaryType()) && "uri-list".equals(flavor.getSubType())
                && flavor.getRepresentationClass() == String.class;
    }

    /** The files of a drop: from the list of addresses when there is one, else from what the runtime makes of it. */
    static List<File> read(Transferable transferable)
    {
        for (DataFlavor flavor : transferable.getTransferDataFlavors())
        {
            if (!isUriList(flavor))
                continue;
            try
            {
                List<File> files = parseUriList((String) transferable.getTransferData(flavor));
                if (!files.isEmpty())
                    return files;
            }
            catch (Exception e)
            {
                // the next way may still work
            }
        }
        List<File> files = new ArrayList<File>();
        if (transferable.isDataFlavorSupported(DataFlavor.javaFileListFlavor))
        {
            try
            {
                for (Object entry : (List<?>) transferable.getTransferData(DataFlavor.javaFileListFlavor))
                    if (entry instanceof File)
                        files.add((File) entry);
            }
            catch (Exception e)
            {
                // nothing usable in this drop
            }
        }
        return files;
    }

    /**
     * Takes a list of addresses (one per line, as in text/uri-list) apart into files. Only local files count.
     * Characters that should have been escaped and were not are taken as they are.
     */
    public static List<File> parseUriList(String text)
    {
        List<File> files = new ArrayList<File>();
        if (text == null)
            return files;
        for (String line : text.split("[\r\n\u0000]+"))
        {
            line = line.trim();
            if (line.isEmpty() || line.startsWith("#"))
                continue;
            String path;
            if (line.regionMatches(true, 0, "file:", 0, 5))
            {
                path = line.substring(5);
                if (path.startsWith("//"))
                {
                    // file://host/path: only this machine counts
                    int slash = path.indexOf('/', 2);
                    if (slash < 0)
                        continue;
                    String host = path.substring(2, slash);
                    if (!host.isEmpty() && !host.equalsIgnoreCase("localhost"))
                        continue;
                    path = path.substring(slash);
                }
                path = unescape(path);
            }
            else if (line.startsWith("/"))
                path = line;
            else
                continue;
            if (path.startsWith("/"))
                files.add(new File(path));
        }
        return files;
    }

    /** Turns %41 and the like back into the bytes they stand for and reads the result as UTF-8. */
    private static String unescape(String text)
    {
        if (text.indexOf('%') < 0)
            return text;
        ByteArrayOutputStream bytes = new ByteArrayOutputStream(text.length());
        int index = 0;
        while (index < text.length())
        {
            char c = text.charAt(index);
            if (c == '%' && index + 2 < text.length() && hex(text.charAt(index + 1)) >= 0 && hex(text.charAt(index + 2)) >= 0)
            {
                bytes.write(hex(text.charAt(index + 1)) * 16 + hex(text.charAt(index + 2)));
                index += 3;
            }
            else
            {
                int end = Character.isHighSurrogate(c) && index + 1 < text.length() ? index + 2 : index + 1;
                byte[] plain = text.substring(index, end).getBytes(StandardCharsets.UTF_8);
                bytes.write(plain, 0, plain.length);
                index = end;
            }
        }
        return new String(bytes.toByteArray(), StandardCharsets.UTF_8);
    }

    private static int hex(char c)
    {
        return Character.digit(c, 16);
    }
}
