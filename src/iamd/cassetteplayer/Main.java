package iamd.cassetteplayer;

import java.awt.Dimension;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.awt.event.MouseEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;

import javax.swing.JFrame;
import javax.swing.JMenuItem;
import javax.swing.JPopupMenu;
import javax.swing.JToggleButton;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.UIManager;
import javax.swing.UnsupportedLookAndFeelException;
import javax.swing.event.ChangeEvent;
import javax.swing.event.ChangeListener;

import org.jaudiotagger.audio.exceptions.CannotReadException;
import org.jaudiotagger.audio.exceptions.InvalidAudioFrameException;
import org.jaudiotagger.audio.exceptions.ReadOnlyFileException;
import org.jaudiotagger.tag.TagException;

import iamd.cassetteplayer.model.CassetteLibraryDataModel;
import iamd.cassetteplayer.model.CassettePlayerDataModel;
import iamd.cassetteplayer.model.CassettePlayerDataModel.Status;
import iamd.cassetteplayer.serialize.CassetteLibrarySerialization;
import iamd.cassetteplayer.ui.CassetteEditorWidget;
import iamd.cassetteplayer.ui.CassettePlayerButtonWidget;
import iamd.cassetteplayer.ui.CassettePlayerWidget;
import iamd.cassetteplayer.ui.CustomJToggleButton;
import iamd.cassetteplayer.ui.MainWindow;
import iamd.cassetteplayer.ui.MainWindow.CardPanels;
import iamd.ui.ErrorMessage;
import javazoom.jl.decoder.JavaLayerException;
import net.iharder.dnd.FileDrop;

public class Main
{
    private static final String[] AUDIO_FORMAT_EXT = new String[] { "mp3", "aac", "ogg" };

    static public void main(String[] args) throws IOException
    {
        try
        {
            UIManager.setLookAndFeel("com.sun.java.swing.plaf.windows.WindowsLookAndFeel");
        }
        catch (ClassNotFoundException | InstantiationException
                | IllegalAccessException | UnsupportedLookAndFeelException e1)
        {
            e1.printStackTrace();
        }

        CassetteLibraryDataModel libraryDataModel = new CassetteLibraryDataModel();

        CassettePlayerDataModel playerDataModel = new CassettePlayerDataModel();
        
        MainWindow main = new MainWindow(libraryDataModel, playerDataModel);

        new FileDrop(main.libraryWidget, new FileDrop.Listener()
        {
            @Override
            public void filesDropped(File[] audioFiles)
            {
                try
                {
                    playerDataModel.setStatus(CassettePlayerDataModel.Status.STOP);
                    
                    Cassette currentCassette = libraryDataModel.getCurrentCassette();
                    
                    if (currentCassette != null)
                    {
                        main.playerButtonWidget.playClick();
                        currentCassette.stop();
                    }

                    ArrayList<File> audioFileList = new ArrayList<File>();
                    
                    for (File file : audioFiles)
                        this.processDroppedFile(audioFileList, file);
                    
                    Cassette cassette = new Cassette(playerDataModel, audioFileList.toArray(new File[0]));
                    
                    libraryDataModel.addCassette(cassette);
                }
                catch (IOException | InterruptedException | JavaLayerException | CannotReadException | TagException | ReadOnlyFileException | InvalidAudioFrameException e1)
                {
                    ErrorMessage.showErrorMessage(e1);
                }
            }
            
            final private Collection<String> AUDIO_FORMAT_EXT_LIST = Arrays.asList(AUDIO_FORMAT_EXT);

            private void processDroppedFile(ArrayList<File> audioFileList, File file)
            {
                if (file.isDirectory())
                {
                    for (File subFile : file.listFiles())
                        processDroppedFile(audioFileList, subFile);
                }
                else
                {
                    String fileName = file.toString();
                    
                    int indexOfExt = fileName.lastIndexOf('.');
                    
                    if (indexOfExt != -1)
                    {
                        String ext = fileName.substring(indexOfExt + 1).toLowerCase();
                        
                        if (this.AUDIO_FORMAT_EXT_LIST.contains(ext))
                            audioFileList.add(file);
                    }
                }
            }
        });

        libraryDataModel.addListener(new CassetteLibraryDataModel.Listener()
        {
            @Override
            public void onCasseteListUpdated()
            {
                // Do nothing
            }

            @Override
            public void onCasseteSelected(MouseEvent e, Cassette cassette)
            {
                if (e.isPopupTrigger())
                {
                    JPopupMenu menu = new JPopupMenu();
                    
                    JMenuItem editMenuItem = new JMenuItem("Edit...");
                    JMenuItem deleteMenuItem = new JMenuItem("Delete...");
                    
                    menu.add(editMenuItem);
                    
                    editMenuItem.addActionListener(new ActionListener()
                    {
                        @Override
                        public void actionPerformed(ActionEvent e)
                        {
                            main.editorWidget.setCassette(cassette);
                            
                            main.selectPanel(CardPanels.EDITOR);
                        }
                    });
                    
                    menu.add(deleteMenuItem);
                    
                    deleteMenuItem.addActionListener(new ActionListener()
                    {
                        @Override
                        public void actionPerformed(ActionEvent e)
                        {
                            libraryDataModel.removeCassette(cassette);
                        }
                    });
                    
                    menu.show(e.getComponent(), e.getX(), e.getY());
                }
                else
                {
                    main.playerWidget.setCassete(cassette);
                    
                    main.selectPanel(CardPanels.PLAYER);
                }
            }
        });
        
        Timer rewinder = new Timer(30, new ActionListener()
        {
            @Override
            public void actionPerformed(ActionEvent e)
            {
                try
                {
                    Cassette currentCassette = libraryDataModel.getCurrentCassette();
                    
                    if (currentCassette == null)
                        return;
                    
                    if (playerDataModel.getStatus() == CassettePlayerDataModel.Status.FFWD)
                    {
                        for (int i = 0; i < 20; i ++)
                        {
                            if (!currentCassette.ffwd())
                            {
                                if (i != 0)
                                    main.playerButtonWidget.playClick();
                                break;
                            }
                        }
                    }
                    else if (playerDataModel.getStatus() == CassettePlayerDataModel.Status.RWND)
                    {
                        for (int i = 0; i < 20; i ++)
                        {
                            if (!currentCassette.rwnd())
                            {
                                if (i != 0)
                                    main.playerButtonWidget.playClick();
                                break;
                            }
                        }
                    }
                }
                catch (JavaLayerException | IOException | InterruptedException e1)
                {
                    ErrorMessage.showErrorMessage(e1);
                }
            }
        });
        
        main.playerWidget.addListener(new CassettePlayerWidget.Listener()
        {
            @Override
            public void autoStop()
            {
                main.playerButtonWidget.playClick();
                
                playerDataModel.setStatus(Status.STOP);
                
                main.playerButtonWidget.popAllButtons();
            }
        });
        
        main.playerWidget.masterGainWidget.slider.addChangeListener(new ChangeListener()
        {
            @Override
            public void stateChanged(ChangeEvent e)
            {
                if (!playerDataModel.setMasterGain(main.playerWidget.masterGainWidget.slider.getValue()))
                {
                    main.playerWidget.masterGainWidget.slider.setValue(100);

                    main.masterVolumeError.setVisible(true);

                }
            }
        });
        
        main.playerButtonWidget.addListener(new CassettePlayerButtonWidget.Listener()
        {
            @Override
            public void onButtonClicked(Status status)
            {
                try
                {
                    if (!main.playerButtonWidget.isPaused())
                    {
                        Cassette currentCassette = libraryDataModel.getCurrentCassette();
                        
                        currentCassette.debug();
                        
                        playerDataModel.setStatus(status);
                        
                        if (status == CassettePlayerDataModel.Status.PLAY)
                            currentCassette.play();
                        else
                            currentCassette.stop();
                        
                        if (status == CassettePlayerDataModel.Status.RWND || status == CassettePlayerDataModel.Status.FFWD)
                            rewinder.start();
                        else
                            rewinder.stop();
                    }

                    if (status == CassettePlayerDataModel.Status.STOP)
                    {
                        SwingUtilities.invokeLater(new Runnable()
                        {
                            @Override
                            public void run()
                            {
                                main.playerButtonWidget.popAllButtons();
                            }
                        });
                    }
                }
                catch (IOException | JavaLayerException | InterruptedException e1)
                {
                    ErrorMessage.showErrorMessage(e1);
                }
            }

            @Override
            public void onPauseClicked()
            {
                try
                {
                    Cassette currentCassette = libraryDataModel.getCurrentCassette();
                    
                    if (playerDataModel.getStatus() == Status.STOP)
                    {
                        JToggleButton button = main.playerButtonWidget.getPressedButton();
                        
                        main.playerButtonWidget.popAllButtons();
                        
                        if (button != null)
                            button.doClick();
                    }
                    else
                    {
                        playerDataModel.setStatus(Status.STOP);
                        
                        currentCassette.stop();
                        
                        rewinder.stop();
                    }
                }
                catch (IOException | InterruptedException e1)
                {
                    ErrorMessage.showErrorMessage(e1);
                }
            }
            
            @Override
            public void onEjectClicked()
            {
                try
                {
                    Cassette currentCassette = libraryDataModel.getCurrentCassette();
                    
                    playerDataModel.setStatus(Status.STOP);
                    
                    currentCassette.stop();
                    
                    rewinder.stop();
                    
                    SwingUtilities.invokeLater(new Runnable()
                    {
                        @Override
                        public void run()
                        {
                            main.playerButtonWidget.popAllButtons();
                        }
                    });
                    
                    main.playerWidget.setCassete(null);
                    
                    main.selectPanel(CardPanels.LIBRARY);
                }
                catch (IOException | InterruptedException e1)
                {
                    ErrorMessage.showErrorMessage(e1);
                }
            }

            @Override
            public void onReverseClicked()
            {
                try
                {
                    Cassette currentCassette = libraryDataModel.getCurrentCassette();
                    
                    playerDataModel.setStatus(Status.STOP);
                    
                    currentCassette.stop();
                    
                    rewinder.stop();

                    SwingUtilities.invokeLater(new Runnable()
                    {
                        @Override
                        public void run()
                        {
                            main.playerButtonWidget.popAllButtons();
                        }
                    });
                    
                    currentCassette.reverse();
                    
                    main.playerWidget.setCassete(currentCassette);
                }
                catch (IOException | InterruptedException e1)
                {
                    ErrorMessage.showErrorMessage(e1);
                }
            }

        });
        
        main.editorWidget.addListener(new CassetteEditorWidget.Listener()
        {
            @Override
            public void onLeave()
            {
                main.selectPanel(CardPanels.LIBRARY);
            }
        });
        
        CassetteLibrarySerialization.open(playerDataModel, libraryDataModel);
        
        main.selectPanel(CardPanels.LIBRARY);
        
        JFrame frame = new JFrame("Cassette Retro Player");
        frame.setIconImage(CassettePainter.CASSETTE_IMAGE);
        frame.setSize(new Dimension(600, 600));
        frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        frame.setLocationByPlatform(true);
        frame.add(main);
        frame.setVisible(true);
        
        frame.addWindowListener(new WindowAdapter()
        {
            @Override
            public void windowClosing(WindowEvent e)
            {
                CassetteLibrarySerialization.save(libraryDataModel);
            }
        });
        
        frame.setMinimumSize(new Dimension(
                7 * CustomJToggleButton.BUTTON_IMAGE.getWidth(),
                7 * CustomJToggleButton.BUTTON_IMAGE.getHeight()));
    }
}
