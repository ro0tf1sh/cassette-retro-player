package iamd.cassetteplayer.ui;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Window;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.List;
import java.util.stream.Collectors;

import javax.swing.BorderFactory;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;

import iamd.cassetteplayer.CardDeck;
import iamd.cassetteplayer.Cassette;
import iamd.cassetteplayer.Texts;
import iamd.cassetteplayer.model.CassetteLibraryDataModel;
import iamd.cassetteplayer.model.TrackSearch;

/** Fork: the windows that say which NFC card plays which cassette. */
final public class CardDialogs
{
    private CardDialogs() { }

    static private boolean open = false;

    /** What a window for a cassette says, by what the reader has reported. */
    static public String getMessage(CardDeck cards, String line, boolean hasCard)
    {
        if (!cards.isAvailable())
            return Texts.t("This computer has no service for card readers. On Linux it is the package pcscd.");
        if (!cards.getFoundReaders().isEmpty())
            return Texts.t("Found a device that could be your card reader. The player leaves it alone until you say that it is yours.");
        if (cards.getReaderName() == null)
            return Texts.t("No card reader found. Plug it in, this window notices it by itself.");
        if (line.equals("unreadable"))
            return Texts.t("This card could not be read. Lay it on again, flat and in the middle.");
        if (line.equals("changing"))
            return Texts.t("This is a phone or a card whose number changes each time. Please take another card.");

        return (hasCard ? Texts.t("This cassette already has a card. Another one can be added.") + "<br>" : "") + Texts.t("Lay the card on the reader now.");
    }

    /** Waits for a card and gives it to this cassette. */
    static public void assign(final MainWindow main, final Cassette cassette)
    {
        if (open)
            return;

        final CardDeck cards = main.cards;
        final JDialog dialog = new JDialog(SwingUtilities.getWindowAncestor(main), Texts.t("NFC card"), JDialog.ModalityType.APPLICATION_MODAL);
        final JLabel text = new JLabel();
        final JButton release = new JButton(Texts.t("Take the card away from this cassette")), close = new JButton(Texts.t("Close"));
        final String[] card = { null };
        final JPanel readers = new JPanel(new java.awt.GridLayout(0, 1, 0, 4));
        final Runnable offer = () ->
        {
            readers.removeAll();

            for (String found : cards.getFoundReaders())
            {
                JButton use = new JButton(Texts.t("Use this reader: %s", found));

                use.addActionListener(e -> cards.allowReader(found));
                readers.add(use);
            }

            if (dialog.isVisible())
                dialog.pack();
        };

        show(text, getMessage(cards, "", !cassette.getCards().isEmpty()));
        release.setVisible(!cassette.getCards().isEmpty());
        release.addActionListener(e ->
        {
            cards.release(cassette);
            release.setVisible(false);
            show(text, getMessage(cards, "", false));
        });
        close.addActionListener(e -> dialog.dispose());

        JLabel name = new JLabel(Texts.t("Card for the cassette: %s", TrackSearch.getName(cassette)));
        JPanel panel = new JPanel(new BorderLayout(0, 14)), keys = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));

        name.setFont(name.getFont().deriveFont(16f));
        keys.add(release);
        keys.add(close);
        panel.setBorder(BorderFactory.createEmptyBorder(16, 18, 14, 18));
        panel.add(name, BorderLayout.NORTH);
        JPanel middle = new JPanel(new BorderLayout(0, 10));

        middle.add(text, BorderLayout.CENTER);
        middle.add(readers, BorderLayout.SOUTH);
        offer.run();
        panel.add(middle, BorderLayout.CENTER);
        panel.add(keys, BorderLayout.SOUTH);
        text.setPreferredSize(new Dimension(520, 70));
        dialog.setContentPane(panel);
        dialog.pack();
        dialog.setLocationRelativeTo(main);

        cards.setListener(line ->
        {
            if (line.startsWith("card "))
            {
                // one card is one answer: whatever lies on the reader while the question is open is not another
                if (card[0] == null)
                {
                    card[0] = line.substring(5);

                    if (give(dialog, cards, card[0], cassette))
                        show(text, Texts.t("Done. Lay this card on the reader and the cassette plays, side A and then side B."));

                    release.setVisible(!cassette.getCards().isEmpty());
                    card[0] = null;
                }
            }
            else if (card[0] == null)
            {
                show(text, getMessage(cards, line, !cassette.getCards().isEmpty()));
                offer.run();
            }
        });

        cards.startReader();
        open = true;

        try
        {
            dialog.setVisible(true);
        }
        finally
        {
            open = false;
            cards.setListener(null);
        }
    }

    static private void show(JLabel label, String text)
    {
        label.setText("<html>" + text + "</html>");
    }

    /** Gives the card to the cassette; asks if it plays another one already. False if that was called off. */
    static private boolean give(Window window, CardDeck cards, String card, Cassette cassette)
    {
        List<Cassette> others = cards.getCassettes(card);

        others.remove(cassette);

        int answer = 0;

        if (!others.isEmpty())
        {
            Object[] answers = { Texts.t("Play only the new one"), Texts.t("Play them one after the other"), Texts.t("Cancel") };

            answer = JOptionPane.showOptionDialog(window, Texts.t("This card already plays: %s", others.stream().map(TrackSearch::getName).collect(Collectors.joining(", "))) + "\n"
                    + Texts.t("What shall it do from now on?"), Texts.t("NFC card"), JOptionPane.DEFAULT_OPTION, JOptionPane.QUESTION_MESSAGE, null, answers, answers[0]);
        }

        if (answer != 0 && answer != 1)
            return false;

        cards.assign(card, cassette, answer == 1);

        return true;
    }

    /** A card nobody knows was laid on: asks for its cassette. */
    static public void askForCassette(final MainWindow main, CassetteLibraryDataModel libraryDataModel, final String card)
    {
        if (open || java.awt.GraphicsEnvironment.isHeadless())
            return;

        final Cassette[] cassettes = libraryDataModel.getCassettes();
        final JDialog dialog = new JDialog(SwingUtilities.getWindowAncestor(main), Texts.t("New card"), JDialog.ModalityType.APPLICATION_MODAL);
        final JTextField search = new JTextField();
        final DefaultListModel<Cassette> model = new DefaultListModel<Cassette>();
        final JList<Cassette> list = new JList<Cassette>(model);
        final JButton take = new JButton(Texts.t("Use this cassette")), cancel = new JButton(Texts.t("Cancel"));

        final Runnable fill = () ->
        {
            String[] words = TrackSearch.fold(search.getText()).trim().split("\\s+");

            model.clear();

            for (Cassette cassette : cassettes)
            {
                String name = TrackSearch.fold(CassetteLibraryWidget.nameOf(cassette));
                boolean all = true;

                for (String word : words)
                    all &= name.contains(word);

                if (all)
                    model.addElement(cassette);
            }

            if (!model.isEmpty() && !search.getText().trim().isEmpty())
                list.setSelectedIndex(0);
        };
        final Runnable choose = () ->
        {
            if (list.getSelectedValue() != null)
            {
                main.cards.assign(card, list.getSelectedValue(), false);
                dialog.dispose();
            }
        };

        search.getDocument().addDocumentListener(new DocumentListener()
        {
            @Override public void insertUpdate(DocumentEvent e)  { fill.run(); }
            @Override public void removeUpdate(DocumentEvent e)  { fill.run(); }
            @Override public void changedUpdate(DocumentEvent e) { fill.run(); }
        });
        search.addActionListener(e -> choose.run());
        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        list.setCellRenderer(new javax.swing.DefaultListCellRenderer()
        {
            @Override
            public java.awt.Component getListCellRendererComponent(JList<?> owner, Object value, int index, boolean selected, boolean focus)
            {
                return super.getListCellRendererComponent(owner, CassetteLibraryWidget.nameOf((Cassette) value), index, selected, focus);
            }
        });
        list.addListSelectionListener(e -> take.setEnabled(list.getSelectedValue() != null));
        list.addMouseListener(new MouseAdapter()
        {
            @Override
            public void mouseClicked(MouseEvent e)
            {
                if (e.getClickCount() == 2)
                    choose.run();
            }
        });
        take.setEnabled(false);
        take.addActionListener(e -> choose.run());
        cancel.addActionListener(e -> dialog.dispose());
        fill.run();

        JPanel panel = new JPanel(new BorderLayout(0, 10)), top = new JPanel(new BorderLayout(6, 8)), keys = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));

        top.add(new JLabel(Texts.t("This card belongs to no cassette yet. Which one shall it play?")), BorderLayout.NORTH);
        top.add(new JLabel(Texts.t("Search:")), BorderLayout.WEST);
        top.add(search, BorderLayout.CENTER);
        keys.add(take);
        keys.add(cancel);
        panel.setBorder(BorderFactory.createEmptyBorder(14, 16, 12, 16));
        panel.add(top, BorderLayout.NORTH);
        panel.add(new JScrollPane(list), BorderLayout.CENTER);
        panel.add(keys, BorderLayout.SOUTH);
        panel.setPreferredSize(new Dimension(520, 460));
        dialog.setContentPane(panel);
        dialog.pack();
        dialog.setLocationRelativeTo(main);

        // cards laid on while this is asked are not answers to it
        main.cards.setListener(line -> { });
        open = true;

        try
        {
            dialog.setVisible(true);
        }
        finally
        {
            open = false;
            main.cards.setListener(null);
        }
    }
}
