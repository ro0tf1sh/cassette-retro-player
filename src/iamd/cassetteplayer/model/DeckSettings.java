package iamd.cassetteplayer.model;

import java.util.prefs.Preferences;

/** Fork: the switches of the deck. They are remembered between sessions. */
public class DeckSettings
{
    public enum AutoReverse
    {
        /** Stop at the end of the side. */
        OFF,
        /** Play the other side once, then stop. */
        ONCE,
        /** Turn at every end until someone presses stop. */
        LOOP
    }

    public enum TapeType
    {
        /** The sound of the tape machine as its own settings file says. The player changes nothing. */
        CONF,
        /** Type I, normal (ferric). */
        I,
        /** Type II, chrome. */
        II,
        /** Type IV, metal. */
        IV,
        /** Only the warmth of a tape, as from a valve stage: saturation and bass, nothing that wavers or hisses. */
        TUBE
    }

    final private Preferences preferences = Preferences.userNodeForPackage(DeckSettings.class);

    private AutoReverse autoReverse = read(AutoReverse.class, "autoReverse", AutoReverse.OFF);
    private TapeType tapeType = read(TapeType.class, "tapeType", TapeType.CONF);
    private boolean sounds = preferences.getBoolean("mechanicSounds", true);
    private boolean dolby = preferences.getBoolean("dolby", true);
    private boolean levelling = preferences.getBoolean("levelling", true);
    private boolean memoryStop = preferences.getBoolean("memoryStop", false);
    /** The sleep key. Not remembered: it is for this side only and switches itself off. */
    private volatile boolean sleep = false;
    private boolean tapeStage = preferences.getBoolean("tapeStage", true);
    // "recordMicrophone" is what versions up to 0.66.1 stored, when a take had only two sources
    private iamd.cassetteplayer.audio.Recorder.Source recordSource = read(iamd.cassetteplayer.audio.Recorder.Source.class, "recordSource",
            preferences.getBoolean("recordMicrophone", false) ? iamd.cassetteplayer.audio.Recorder.Source.MICROPHONE : iamd.cassetteplayer.audio.Recorder.Source.COMPUTER);

    private <E extends Enum<E>> E read(Class<E> type, String key, E fallback)
    {
        try
        {
            return Enum.valueOf(type, this.preferences.get(key, fallback.name()));
        }
        catch (IllegalArgumentException e)
        {
            return fallback;
        }
    }

    public AutoReverse getAutoReverse() { return this.autoReverse; }
    public TapeType getTapeType()       { return this.tapeType; }
    public boolean isSounds()           { return this.sounds; }
    public boolean isDolby()            { return this.dolby; }
    /** The same loudness from track to track. */
    public boolean isLevelling()        { return this.levelling; }
    /** Rewinding stops where the counter reads 000. */
    public boolean isMemoryStop()       { return this.memoryStop; }
    public boolean isSleep()            { return this.sleep; }
    public void setSleep(boolean sleep) { this.sleep = sleep; }
    /** The tape sound of the player itself, used where there is no external tape machine. */
    public boolean isTapeStage()        { return this.tapeStage; }
    /** What a take records: what the computer plays, the microphone, or both. */
    public iamd.cassetteplayer.audio.Recorder.Source getRecordSource() { return this.recordSource; }

    public void setLevelling(boolean levelling)
    {
        this.levelling = levelling;
        this.preferences.putBoolean("levelling", levelling);
    }

    public void setTapeStage(boolean tapeStage)
    {
        this.tapeStage = tapeStage;
        this.preferences.putBoolean("tapeStage", tapeStage);
    }

    public void setMemoryStop(boolean memoryStop)
    {
        this.memoryStop = memoryStop;
        this.preferences.putBoolean("memoryStop", memoryStop);
    }

    public void setRecordSource(iamd.cassetteplayer.audio.Recorder.Source recordSource)
    {
        this.recordSource = recordSource;
        this.preferences.put("recordSource", recordSource.name());
    }

    public void setAutoReverse(AutoReverse autoReverse)
    {
        this.autoReverse = autoReverse;
        this.preferences.put("autoReverse", autoReverse.name());
    }

    public void setTapeType(TapeType tapeType)
    {
        this.tapeType = tapeType;
        this.preferences.put("tapeType", tapeType.name());
    }

    public void setSounds(boolean sounds)
    {
        this.sounds = sounds;
        this.preferences.putBoolean("mechanicSounds", sounds);
    }

    public void setDolby(boolean dolby)
    {
        this.dolby = dolby;
        this.preferences.putBoolean("dolby", dolby);
    }
}
