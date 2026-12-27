/*
 * Part of IamdUI by Ismael Aguilera, https://github.com/iams83/IamdUI, licensed under the Apache License,
 * Version 2.0. This is the file as it was first published there (13 April 2026), which is what the compiled
 * class of Cassette Retro Player 0.1.2 was made from.
 *
 * Changed in the fork of Cassette Retro Player, 2026: "Cancel" keeps the colour, and the dialog cannot open
 * a second time when the focus comes back. Both follow the correction the author made in IamdUI on 27 December 2026,
 * written for the older AttributeEditor this program ships with. The changes are marked with "Fork:".
 */
package iamd.ui;

import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.awt.Graphics;
import java.awt.Window;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.io.Serializable;
import javax.swing.JColorChooser;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.border.EtchedBorder;
import javax.swing.colorchooser.AbstractColorChooserPanel;


@SuppressWarnings("serial")
public class ColorEditor extends AttributeEditor<ColorEditor.ColorField, Color>
{
    static class ColorField extends JPanel
    {
        private Color selectedColor;
        
        private ColorEditor colorEditor;

        // Fork: true while the dialog is on the screen
        private boolean dialogOpen = false;

        public ColorField(Container parent)
        {
            this.setBorder(new EtchedBorder());
            
            this.addFocusListener(new FocusAdapter()
            {
                class ColorChooserDialogDisposeOnClose extends ComponentAdapter implements Serializable
                {
                    @Override
                    public void componentHidden(ComponentEvent e)
                    {
                        Window w = (Window)e.getComponent();
                        w.dispose();
                    }
                }

                @Override
                public void focusGained(FocusEvent e)
                {
                    // Fork: the focus coming back to this field when the dialog closes must not open the
                    // dialog again. The field is hidden by then (the editor shows the value again as soon
                    // as the field loses the focus to the dialog), so a hidden field opens nothing.
                    if (e.isTemporary() || dialogOpen || !isShowing())
                        return;

                    dialogOpen = true;

                    try
                    {
                        final JColorChooser pane = new JColorChooser(selectedColor != null? selectedColor : Color.white);

                        pane.setChooserPanels(new AbstractColorChooserPanel[] { pane.getChooserPanels()[0] });
                        
                        // Fork: only "OK" takes the colour. It used to be taken also after "Cancel" and after
                        // closing the dialog with its window button.
                        final boolean[] accepted = { false };
                        ActionListener okListener = new ActionListener()
                        {
                            @Override
                            public void actionPerformed(ActionEvent ev)
                            {
                                accepted[0] = true;
                            }
                        };

                        Component dialogParent = parent != null ? parent : SwingUtilities.getWindowAncestor(ColorField.this);

                        JDialog dialog = JColorChooser.createDialog(dialogParent, "Choose color...", true, pane, okListener, null);
                        
                        dialog.addComponentListener(new ColorChooserDialogDisposeOnClose());
                        
                        dialog.setVisible(true);
                        
                        Color newColor = pane.getColor();

                        if (accepted[0] && newColor != null)
                        {
                            selectedColor = newColor;
                            
                            repaint();
                            
                            colorEditor.initializeValue(newColor);
                        }
                    }
                    catch (IllegalArgumentException | SecurityException e1)
                    {
                        ErrorMessage.showErrorMessage(e1);
                    }
                    finally
                    {
                        dialogOpen = false;
                    }
                }
            });
            
            this.setPreferredSize(new JTextField("#XXXXXXX").getPreferredSize());
        }

        @Override
        public void paint(Graphics g)
        {
            try
            {
                g.setColor(this.selectedColor);
                g.fillRect(0, 0, this.getWidth(), this.getHeight());
            }
            catch (IllegalArgumentException | SecurityException e1)
            {
                ErrorMessage.showErrorMessage(e1);
            }
        }

        public void registerColorEditor(ColorEditor colorEditor)
        {
            this.colorEditor = colorEditor;
        }
    }

    public ColorEditor(Container parent)
    {
        super(new ColorField(parent), false, false);
        
        this.getComponent().registerColorEditor(this);
    }

    @Override
    protected void setValue(Color value)
    {
        this.getComponent().selectedColor = value;
        
        this.getComponent().repaint();
    }

    @Override
    protected Color getValue()
    {
        return this.getComponent().selectedColor;
    }

    @Override
    final protected boolean validateCurrentValue()
    {
        return validateCurrentValue(this.getComponent().selectedColor);
    }

    protected boolean validateCurrentValue(Color color)
    {
        return true;
    }

    @Override
    protected void valueTypeToComponent(JLabel label, Color color)
    {
        this.setDefaultColor(color);
        
        label.setText(String.format("#%02X%02X%02X", color.getRed(), color.getGreen(), color.getBlue()));
        
        int grey = (int) Math.round(0.3 * color.getRed() + .59 * color.getGreen() + .11 * color.getBlue());
        
        label.setForeground(grey < 128 ? Color.white : Color.black);
        label.setBackground(color);
    }
}
