package iamd.cassetteplayer.model;

import java.awt.event.MouseEvent;
import java.util.ArrayList;

import iamd.cassetteplayer.Cassette;

public class CassetteLibraryDataModel
{
    public interface Listener
    {
        public void onCasseteListUpdated();

        public void onCasseteClicked(MouseEvent event, Cassette cassette);
    }
    
    final private ArrayList<Listener> listeners = new ArrayList<Listener>();

    public void addListener(Listener listener)
    {
        this.listeners.add(listener);
    }
    
    /** Fork: for a window that is closed again. Not to be called from within a notification. */
    public void removeListener(Listener listener)
    {
        this.listeners.remove(listener);
    }

    final private ArrayList<Cassette> cassettes = new ArrayList<Cassette>();

    private int currentCassetteIndex = -1;
    
    public Cassette[] getCassettes()
    {
        return this.cassettes.toArray(new Cassette[0]);
    }

    public void addCassette(Cassette cassette)
    {
        this.cassettes.add(cassette);
        
        for (Listener listener : this.listeners)
            listener.onCasseteListUpdated();
    }

    public void removeCassette(Cassette cassetteToRemove)
    {
        int indexOfCassetteToRemove = this.cassettes.indexOf(cassetteToRemove);
        
        this.cassettes.remove(indexOfCassetteToRemove);
        
        // Fork: the cassette in the deck stays the one in the deck. Only when the last of the shelf was removed
        // the index was reset; otherwise the next cassette silently took the place of the removed one.
        if (indexOfCassetteToRemove == this.currentCassetteIndex)
            this.currentCassetteIndex = -1;
        else if (indexOfCassetteToRemove >= 0 && indexOfCassetteToRemove < this.currentCassetteIndex)
            this.currentCassetteIndex --;

        for (Listener listener : this.listeners)
            listener.onCasseteListUpdated();
    }

    public Cassette getCurrentCassette()
    {
        if (this.cassettes.isEmpty() || this.currentCassetteIndex == -1)
            return null;
        
        return this.cassettes.get(this.currentCassetteIndex);
    }

    public void setCurrentCassetteIndex(MouseEvent event, int index)
    {
        this.currentCassetteIndex = index;
        
        for (Listener listener : this.listeners)
            listener.onCasseteClicked(event, this.getCurrentCassette());
    }
}
