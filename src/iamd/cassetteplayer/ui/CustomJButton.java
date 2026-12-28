package iamd.cassetteplayer.ui;

import java.awt.Graphics;
import java.awt.event.MouseEvent;
import java.awt.event.MouseListener;
import java.awt.image.BufferedImage;

import javax.swing.Icon;
import javax.swing.ImageIcon;
import javax.swing.JButton;

@SuppressWarnings("serial")
public class CustomJButton extends JButton
{
    public CustomJButton(ImageIcon imageIcon)
    {
        super(imageIcon);
        
        initialize();
    }

    public CustomJButton()
    {
        initialize();
    }
    
    boolean mousePressed = false;

    // Fork: drawn as a key of the transport row once it knows its symbol (see TransportKey)
    private TransportKey.Symbol symbol = null;
    private String keyName = null;
    private java.awt.Color light = null;

    public void setKey(TransportKey.Symbol symbol, String keyName, java.awt.Color light)
    {
        this.symbol = symbol;
        this.keyName = keyName;
        this.light = light;
    }

    private void initialize()
    {
        this.addMouseListener(new MouseListener()
        {
            @Override
            public void mouseReleased(MouseEvent e)
            {
                mousePressed = false;
            }
            
            @Override
            public void mousePressed(MouseEvent e)
            {
                mousePressed = true;
            }
            
            @Override
            public void mouseExited(MouseEvent e)
            {
                mousePressed = false;
            }
            
            @Override
            public void mouseEntered(MouseEvent e)
            {
            }
            
            @Override
            public void mouseClicked(MouseEvent e)
            {
            }
        });
    }

    @Override
    public void paint(Graphics g)
    {
        if (this.symbol != null)
        {
            TransportKey.paint(this, g, this.isSelected() || mousePressed, this.symbol, this.keyName, this.light);

            return;
        }

        g.clearRect(0, 0, getWidth(), getHeight());
        
        BufferedImage buttonImage = this.isSelected() || mousePressed ? CustomJToggleButton.BUTTON_PRESSED_IMAGE : CustomJToggleButton.BUTTON_IMAGE;
        
        CustomJToggleButton.paintButton(this, g, buttonImage);
        
        Icon icon = getIcon();
        
        icon.paintIcon(this, g, (getWidth() - icon.getIconWidth()) / 2, (getHeight() - icon.getIconHeight()) / 2);
    }

}
