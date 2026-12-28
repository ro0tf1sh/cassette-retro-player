package iamd.cassetteplayer.audio;

/**
 * Fork: the fade of the sleep key. One factor on the music on its way out, set by the deck and reached
 * in small steps, so that a jump of the factor is never heard as a click.
 */
final public class SleepFade
{
    /** The factor moves from silence to full level in this time at the fastest. */
    static final private double RAMP_SECONDS = 0.25;

    static private volatile float target = 1f;
    static private float current = 1f;

    private SleepFade() { }

    /** @param factor 0 (silent) to 1 (untouched) */
    static public void set(float factor)
    {
        target = Float.isNaN(factor) ? 1f : Math.max(0f, Math.min(1f, factor));
    }

    static public float get()
    {
        return target;
    }

    static public synchronized void apply(short[] pcm, int length, int channels, int sampleRate)
    {
        float goal = target;

        if (goal == 1f && current == 1f)
            return;

        float step = step(sampleRate);

        channels = Math.max(1, channels);

        for (int i = 0; i + channels <= length; i += channels)
        {
            current = next(current, goal, step);

            for (int c = 0; c < channels; c ++)
                pcm[i + c] = (short) Math.round(pcm[i + c] * current);
        }
    }

    /** 16 bit little endian, as the deck plays it. */
    static public synchronized void apply(byte[] pcm, int length, int channels, int sampleRate)
    {
        float goal = target;

        if (goal == 1f && current == 1f)
            return;

        float step = step(sampleRate);
        int size = 2 * Math.max(1, channels);

        for (int i = 0; i + size <= length; i += size)
        {
            current = next(current, goal, step);

            for (int j = i; j < i + size; j += 2)
            {
                int value = Math.round(((pcm[j] & 0xff) | (pcm[j + 1] << 8)) * current);

                pcm[j] = (byte) value;
                pcm[j + 1] = (byte) (value >> 8);
            }
        }
    }

    static private float step(int sampleRate)
    {
        return (float) (1 / (RAMP_SECONDS * Math.max(8000, sampleRate)));
    }

    static private float next(float now, float goal, float step)
    {
        return now < goal ? Math.min(goal, now + step) : Math.max(goal, now - step);
    }
}
