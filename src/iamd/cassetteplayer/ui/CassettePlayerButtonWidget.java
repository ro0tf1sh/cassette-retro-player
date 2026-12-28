package iamd.cassetteplayer.ui;

import iamd.cassetteplayer.Texts;
import java.awt.Dimension;
import java.awt.GridLayout;
import java.awt.Image;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Map;
import java.util.TreeMap;

import javax.imageio.ImageIO;
import javax.sound.sampled.AudioSystem;
import javax.swing.ButtonGroup;
import javax.swing.ImageIcon;
import javax.swing.JButton;
import javax.swing.JPanel;
import javax.swing.JToggleButton;

import iamd.cassetteplayer.Main;
import iamd.cassetteplayer.model.CassettePlayerDataModel;
import iamd.cassetteplayer.model.CassettePlayerDataModel.Status;

@SuppressWarnings("serial")
public class CassettePlayerButtonWidget extends JPanel
{
    public interface Listener
    {
        public void onButtonClicked(Status requestedStatus);

        public void onReverseClicked();

        public void onEjectClicked();

        public void onPauseClicked();
    }
    
    final private ArrayList<Listener> listeners = new ArrayList<Listener>();

    public void addListener(Listener listener)
    {
        this.listeners.add(listener);
    }

    final private JToggleButton invisibleStopButton = new CustomJToggleButton();

    final private TreeMap<Status,JToggleButton> toggleButtons = new TreeMap<>();
    
    final private JToggleButton pauseButton;
    private CustomJButton flipButton;
    
    final private CustomJButton ejectButton;
    
    // Fork: the click of the keys is one of the noises of the mechanism. It is as quiet as the others (it used
    // to be far louder), the SND key of the deck switches it off with them, and its line to the sound card is
    // only open while it sounds.
    private iamd.cassetteplayer.audio.NoiseClip click = null;
    {
        // -Dcassette.silent=true: no click, for test benches
        if (!Boolean.getBoolean("cassette.silent"))
        {
            try (javax.sound.sampled.AudioInputStream stream = AudioSystem.getAudioInputStream(
                    new java.io.BufferedInputStream(Main.class.getResourceAsStream("buttons/button14.wav"))))
            {
                javax.sound.sampled.AudioFormat format = stream.getFormat();
                byte[] pcm = stream.readAllBytes();
                double factor = iamd.cassetteplayer.audio.MechanicSounds.getVolumeFactor();

                if (format.getEncoding() == javax.sound.sampled.AudioFormat.Encoding.PCM_SIGNED && format.getSampleSizeInBits() == 16 && !format.isBigEndian())
                {
                    for (int i = 0; i + 1 < pcm.length; i += 2)
                    {
                        int value = (int) Math.round((short) ((pcm[i] & 0xff) | (pcm[i + 1] << 8)) * factor);

                        pcm[i] = (byte) value;
                        pcm[i + 1] = (byte) (value >> 8);
                    }
                }

                this.click = new iamd.cassetteplayer.audio.NoiseClip("key click", format, pcm);
            }
            catch (Exception exc)
            {
                exc.printStackTrace(System.out);
            }
        }
    }

    final private CassettePlayerDataModel playerDataModel;

    public CassettePlayerButtonWidget(CassettePlayerDataModel playerDataModel) throws IOException
    {
        this.playerDataModel = playerDataModel;
        
        this.setLayout(new GridLayout(1, 7));

        // Fork: seven keys of equal width leave a few pixels over at both ends; they are dark like the keys
        this.setOpaque(true);
        this.setBackground(new java.awt.Color(0x1c1d20));
        
        this.setPreferredSize(new Dimension(7 * CustomJToggleButton.BUTTON_IMAGE.getWidth(), 
                CustomJToggleButton.BUTTON_IMAGE.getHeight()));
        
        ButtonGroup buttonGroup = new ButtonGroup();
        
        buttonGroup.add(this.invisibleStopButton);
        
        BufferedImage ejectIcon = ImageIO.read(Main.class.getResourceAsStream("buttons/eject.png"));
        ejectButton = new CustomJButton(new ImageIcon(ejectIcon.getScaledInstance(32, 32, Image.SCALE_SMOOTH)));
        ejectButton.setKey(TransportKey.Symbol.EJECT, "EJECT", null);
        ejectButton.setToolTipText(Texts.t("EJECT - Go to library"));
        ejectButton.setFocusable(false);
        this.add(ejectButton);

        for (CassettePlayerDataModel.Status status : CassettePlayerDataModel.Status.values())
        {
        	if (status == Status.MENU)
        		continue;
        	
            BufferedImage icon = ImageIO.read(Main.class.getResourceAsStream("buttons/" + status.name().toLowerCase() + ".png"));
            CustomJToggleButton button = new CustomJToggleButton(new ImageIcon(icon.getScaledInstance(32, 32, Image.SCALE_SMOOTH)));
            button.setKey(TransportKey.Symbol.valueOf(status.name()), status.name(), status == Status.STOP ? null : TransportKey.GREEN);
            button.setToolTipText(status.name());
            button.setFocusable(false);
            this.toggleButtons.put(status, button);
            this.add(button);
            buttonGroup.add(button);
            
            button.addActionListener(new ActionListener()
            {
                @Override
                public void actionPerformed(ActionEvent e)
                {
                    if (status != playerDataModel.getStatus())
                        playClick();
                    
                    for (Listener listener : listeners)
                        listener.onButtonClicked(status);
                }
            });
        }

        BufferedImage pauseIcon = ImageIO.read(Main.class.getResourceAsStream("buttons/pause.png"));
        CustomJToggleButton pause = new CustomJToggleButton(new ImageIcon(pauseIcon.getScaledInstance(32, 32, Image.SCALE_SMOOTH)));
        pause.setKey(TransportKey.Symbol.PAUSE, "PAUSE", TransportKey.AMBER);
        this.pauseButton = pause;
        pauseButton.setToolTipText("PAUSE");
        pauseButton.setFocusable(false);
        this.add(pauseButton);
        
        pauseButton.addActionListener(new ActionListener()
        {
            @Override
            public void actionPerformed(ActionEvent e)
            {
                playClick();

                for (Listener listener : listeners)
                    listener.onPauseClicked();
            }
        });
        
        BufferedImage reverseIcon = ImageIO.read(Main.class.getResourceAsStream("buttons/reverse.png"));
        final CustomJButton reverseButton = this.flipButton = new CustomJButton(new ImageIcon(reverseIcon.getScaledInstance(32, 32, Image.SCALE_SMOOTH)));
        reverseButton.setKey(TransportKey.Symbol.FLIP, "FLIP", null);
        reverseButton.setToolTipText("REVERSE");
        reverseButton.setFocusable(false);
        this.add(reverseButton);
        buttonGroup.add(reverseButton);

        ejectButton.addActionListener(new ActionListener()
        {
            @Override
            public void actionPerformed(ActionEvent e)
            {
                playClick();

                for (Listener listener : listeners)
                    listener.onEjectClicked();
            }
        });
        
        reverseButton.addActionListener(new ActionListener()
        {
            @Override
            public void actionPerformed(ActionEvent e)
            {
                playClick();

                for (Listener listener : listeners)
                    listener.onReverseClicked();
            }
        });
    }

    public JToggleButton getPressedButton()
    {
        for (Map.Entry<Status,JToggleButton> entry : this.toggleButtons.entrySet())
        {
            if (entry.getValue().isSelected())
                return entry.getValue();
        }
        
        return null;
    }

    private boolean clickEnabled = true;
    private int clickCount = 0;

    /** Fork: the SND key of the deck. */
    public void setClickEnabled(boolean clickEnabled)
    {
        this.clickEnabled = clickEnabled;
    }

    /** For tests: how often a key has clicked (counted also when there is no sound card). */
    public int getClickCount()
    {
        return this.clickCount;
    }

    public void playClick()
    {
        if (!this.clickEnabled)
            return;

        this.clickCount ++;

        if (this.click != null)
            this.click.play(playerDataModel.getMasterGain());
    }
    
    public void popAllButtons()
    {
        this.invisibleStopButton.doClick();
    }

    public boolean isPaused()
    {
        return this.pauseButton.isSelected();
    }

	public void togglePause()
	{
		this.pauseButton.doClick();
	}
	
	public void doClick(Status status)
	{
		toggleButtons.get(status).doClick();
	}

	public boolean isButtonPressed(Status status)
	{
		return toggleButtons.get(status).isSelected();
	}

	/** Fork: the key that turns the cassette over. */
	public void flip()
	{
		flipButton.doClick();
	}

	public void eject()
	{
		ejectButton.doClick();
	}
}
