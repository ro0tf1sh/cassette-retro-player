package iamd.cassetteplayer.audio;

/**
 * Fork: the tape sound of the player itself, for everyone who has no external tape machine. A model of a
 * cassette deck, written for this player from what is published about magnetic recording. It is no copy of
 * any device or program.
 *
 * What the music passes, in this order:
 *
 * 1. Recording. The treble is lifted before it reaches the tape, as a cassette recorder does (most with type
 *    I). The tape then magnetises: a smooth curve that flattens towards its limit, mixed with a hysteresis
 *    loop that remembers where the magnetisation came from (the model of Jiles and Atherton, solved per
 *    sample). The lift is taken back afterwards. So loud treble is squeezed long before loud bass is, which
 *    is what a cassette sounds like. This part runs at twice the sample rate, so that the harmonics it makes
 *    do not fold back as false tones.
 * 2. Playback. The head lifts the bass a little around 90 Hz and loses the lowest octave, the top of the
 *    treble ends early (type I earliest).
 * 3. Transport. The tape does not run evenly: a slow wow and a fast flutter, each with a regular and a random
 *    part. The right channel is read a hair off the left one, as from a head that does not stand perfectly
 *    upright.
 * 4. The tape itself. It hisses, and the hiss rises a little with the music (modulation noise). Now and then
 *    a short dropout takes a decibel or two away. A little of each channel leaks into the other.
 * 5. Noise reduction takes the hiss away where it is heard, in the treble.
 *
 * Everything the player plays passes through {@link #process}. Switched off, the samples stay untouched,
 * bit for bit. One stream at a time is processed, as the deck plays one tape at a time.
 */
final public class TapeStage
{
    public enum Tape
    {
        /** Type I, normal: warm, saturates early, soft treble, hisses most. */
        I(0.62, 10, 13500, -60, 0.0010, -44, 25, false),
        /** Type II, chrome: clearer, less saturation. */
        II(0.50, 6.5, 16000, -63, 0.0008, -48, 40, false),
        /** Type IV, metal: clearest, least saturation. */
        IV(0.38, 3.5, 19000, -65, 0.0006, -52, 60, false),
        /**
         * Only what warms the sound, as a valve stage does: the saturation of type I and the lift in the bass.
         * No hiss, no wow and flutter, no dropouts, no crosstalk, and the treble runs to the top.
         */
        TUBE(0.62, 10, 20000, -60, 0, -44, 25, true);

        /** How hard the tape is driven. */
        final public double drive;
        /** How much the recorder lifts the treble before the tape, in dB. More means treble saturates earlier. */
        final public double emphasisDb;
        /** Where the treble ends, in Hz. */
        final public double lowpassHz;
        /** Hiss without noise reduction and without music, in dB below full scale (RMS). */
        final public double hissDb;
        /** Slow regular wow: the largest deviation of the tape speed, as a part of 1. */
        final public double wow;
        /** Modulation noise: hiss that comes with the music, in dB below the music. */
        final public double modulationDb;
        /** A dropout happens about once in this many seconds. */
        final public double dropoutSeconds;
        /** True for a tape that only saturates: transport and coating are perfect, nothing wavers, hisses or drops out. */
        final public boolean clean;

        Tape(double drive, double emphasisDb, double lowpassHz, double hissDb, double wow, double modulationDb, double dropoutSeconds, boolean clean)
        {
            this.clean = clean;
            this.drive = drive;
            this.emphasisDb = emphasisDb;
            this.lowpassHz = lowpassHz;
            this.hissDb = hissDb;
            this.wow = wow;
            this.modulationDb = modulationDb;
            this.dropoutSeconds = dropoutSeconds;
        }
    }

    // ---- recording: the magnetisation of the tape (Jiles-Atherton, magnetisation in parts of saturation) ----

    /** Shape of the curve without hysteresis, coercivity of the loop, coupling between the domains, reversible part. */
    static final private double JA_A = 0.063, JA_K = 0.075, JA_ALPHA = 0.0016, JA_C = 0.17;
    /** The bias of the recorder straightens the tape: this much of the sound keeps the hysteresis loop. */
    static final private double LOOP = 0.22;
    /** A small offset makes the two half waves unequal: second harmonic, as from a real head. */
    static final private double OFFSET = 0.012;
    static final private double EMPHASIS_HZ = 3800;

    // ---- playback ----

    static final private double BUMP_HZ = 90, BUMP_DB = 1.6, BUMP_Q = 0.7, RUMBLE_HZ = 28;

    // ---- transport: speed deviations as parts of 1 ----

    static final private double WOW_HZ = 0.55, FLUTTER_HZ = 6.5, FLUTTER = 0.0004;
    /** Random parts (RMS): the wow wanders, the flutter is rough. */
    static final private double WOW_RANDOM = 0.00028, WOW_RANDOM_HZ = 1.2, FLUTTER_RANDOM = 0.00022, FLUTTER_RANDOM_HZ = 24;
    /** The right channel is read up to this many samples of 48 kHz later or earlier than the left one, slowly changing. */
    static final private double AZIMUTH = 0.06, AZIMUTH_HZ = 0.3;

    // ---- the tape itself ----

    /** Noise reduction takes this much of the hiss away above DOLBY_HZ, in dB. */
    static final public double DOLBY_DB = 10;
    static final private double DOLBY_HZ = 1500;
    /** One channel is heard in the other this much, in dB. */
    static final private double CROSSTALK_DB = -42;
    static final private double DROPOUT_MIN_DB = 0.8, DROPOUT_MAX_DB = 3.0, DROPOUT_MIN_SECONDS = 0.025, DROPOUT_MAX_SECONDS = 0.09;

    /** Switching on or off fades over this time instead of clicking. */
    static final private double FADE_SECONDS = 0.03;

    static final private int RING = 4096, MASK = RING - 1, MAX_CHANNELS = 2, TAPS = 47, HALF_TAPS = 24, CENTRE = 11, BASE_DELAY = 40;
    static final private long SEED = 0x2545F4914F6CDD1DL;

    static private volatile boolean on = false;
    static private volatile Tape tape = Tape.I;
    static private volatile boolean dolby = true;

    private TapeStage() { }

    /** What the keys of the deck say. Takes effect within the sound that is playing. */
    static public void configure(boolean on, Tape tape, boolean dolby)
    {
        TapeStage.tape = tape == null ? Tape.I : tape;
        TapeStage.dolby = dolby;
        TapeStage.on = on;
    }

    static public boolean isOn()    { return on; }
    static public Tape getTape()    { return tape; }
    static public boolean isDolby() { return dolby; }

    // ---- filters ----

    /** A filter of second order: five numbers, and two of memory per channel (transposed direct form II). */
    static private double filter(double[] k, double[] state, double x)
    {
        double y = k[0] * x + state[0];

        state[0] = k[1] * x - k[3] * y + state[1];
        state[1] = k[2] * x - k[4] * y;

        return y;
    }

    static private void set(double[] k, double b0, double b1, double b2, double a0, double a1, double a2)
    {
        k[0] = b0 / a0;
        k[1] = b1 / a0;
        k[2] = b2 / a0;
        k[3] = a1 / a0;
        k[4] = a2 / a0;
    }

    static private void peaking(double[] k, double hz, double db, double q, double sampleRate)
    {
        double a = Math.pow(10, db / 40), w = 2 * Math.PI * hz / sampleRate, alpha = Math.sin(w) / (2 * q), c = Math.cos(w);

        set(k, 1 + alpha * a, -2 * c, 1 - alpha * a, 1 + alpha / a, -2 * c, 1 - alpha / a);
    }

    static private void lowpass(double[] k, double hz, double sampleRate)
    {
        double w = 2 * Math.PI * Math.min(hz, 0.45 * sampleRate) / sampleRate, alpha = Math.sin(w) / Math.sqrt(2), c = Math.cos(w);

        set(k, (1 - c) / 2, 1 - c, (1 - c) / 2, 1 + alpha, -2 * c, 1 - alpha);
    }

    static private void highpass(double[] k, double hz, double sampleRate)
    {
        double w = 2 * Math.PI * hz / sampleRate, alpha = Math.sin(w) / Math.sqrt(2), c = Math.cos(w);

        set(k, (1 + c) / 2, -(1 + c), (1 + c) / 2, 1 + alpha, -2 * c, 1 - alpha);
    }

    /** Lifts (or, with negative dB, lowers) everything above hz. The same call with -db undoes it exactly. */
    static private void highShelf(double[] k, double hz, double db, double sampleRate)
    {
        double a = Math.pow(10, db / 40), w = 2 * Math.PI * Math.min(hz, 0.45 * sampleRate) / sampleRate, c = Math.cos(w);
        double beta = 2 * Math.sqrt(a) * Math.sin(w) / Math.sqrt(2);

        set(k, a * ((a + 1) + (a - 1) * c + beta), -2 * a * ((a - 1) + (a + 1) * c), a * ((a + 1) + (a - 1) * c - beta),
                (a + 1) - (a - 1) * c + beta, 2 * ((a - 1) - (a + 1) * c), (a + 1) - (a - 1) * c - beta);
    }

    // ---- state of the one stream, guarded by the class lock ----

    static private int rate = 0;
    static private Tape tuned = null;
    static private boolean tunedDolby = false;
    static private double mix = 0;

    /**
     * Low-pass that lets half of the doubled sample rate pass: used on the way up and on the way down. Every
     * second of its 47 numbers is zero except the one in the middle, so only these 24 (EVEN) and the middle one
     * (MIDDLE) have to be multiplied. The lines keep the last 24 samples twice, so that they can be read in a row.
     */
    static final private double[] EVEN = new double[HALF_TAPS];
    static final private double MIDDLE;
    static private final double[][] up = new double[MAX_CHANNELS][2 * HALF_TAPS], downFirst = new double[MAX_CHANNELS][2 * HALF_TAPS], downSecond = new double[MAX_CHANNELS][2 * HALF_TAPS];
    static private int line = 0;

    static private final double[] emphasis = new double[5], deemphasis = new double[5], bump = new double[5], rumble = new double[5], treble = new double[5], dolbyShelf = new double[5];
    static private final double[][] emphasisState = new double[MAX_CHANNELS][2], deemphasisState = new double[MAX_CHANNELS][2], bumpState = new double[MAX_CHANNELS][2],
            rumbleState = new double[MAX_CHANNELS][2], trebleState = new double[MAX_CHANNELS][2], dolbyState = new double[MAX_CHANNELS][2];

    /** Magnetisation of the tape and the field of the sample before, per channel. */
    static private final double[] magnet = new double[MAX_CHANNELS], fieldBefore = new double[MAX_CHANNELS];
    static private double field, makeup, restCurve;

    static private final double[][] ring = new double[MAX_CHANNELS][RING];
    static private int head = 0;
    static private double place, wowPhase, flutterPhase, wowStep, flutterStep, wowDepth, flutterDepth, leak;
    static private double wowNoise, wowNoiseK, wowNoiseGain, flutterNoise, flutterNoiseK, flutterNoiseGain;
    static private double azimuth, azimuthK, azimuthGain;

    static private final double[][] pink = new double[MAX_CHANNELS][3];
    static private final double[] hissBefore = new double[MAX_CHANNELS], envelope = new double[MAX_CHANNELS], wet = new double[MAX_CHANNELS], dry = new double[MAX_CHANNELS];
    static private double hissGain, modulation, envelopeK, crosstalk;

    static private long dropoutIn, dropoutLength, dropoutAt;
    static private final double[] dropoutDepth = new double[MAX_CHANNELS];

    static private long random = SEED;

    static
    {
        // a windowed sinc with its cut at a quarter of the doubled rate
        double[] all = new double[TAPS];
        int middle = (TAPS - 1) / 2;
        double sum = 0;

        for (int i = 0; i < TAPS; i ++)
        {
            int x = i - middle;
            double sinc = x == 0 ? 0.5 : x % 2 == 0 ? 0 : Math.sin(Math.PI * x / 2) / (Math.PI * x);
            double window = 0.42 - 0.5 * Math.cos(2 * Math.PI * i / (TAPS - 1)) + 0.08 * Math.cos(4 * Math.PI * i / (TAPS - 1));

            all[i] = sinc * window;
            sum += all[i];
        }

        for (int j = 0; j < HALF_TAPS; j ++)
            EVEN[j] = all[2 * j] / sum;

        MIDDLE = all[middle] / sum;
    }

    static private double noise()
    {
        random ^= random << 13;
        random ^= random >>> 7;
        random ^= random << 17;

        return (random >> 11) * (1.0 / (1L << 52));
    }

    static private void clear()
    {
        for (int c = 0; c < MAX_CHANNELS; c ++)
        {
            java.util.Arrays.fill(ring[c], 0);
            java.util.Arrays.fill(up[c], 0);
            java.util.Arrays.fill(downFirst[c], 0);
            java.util.Arrays.fill(downSecond[c], 0);
            java.util.Arrays.fill(pink[c], 0);

            for (double[][] states : new double[][][] { emphasisState, deemphasisState, bumpState, rumbleState, trebleState, dolbyState })
                states[c][0] = states[c][1] = 0;

            magnet[c] = fieldBefore[c] = hissBefore[c] = envelope[c] = dropoutDepth[c] = 0;
        }

        head = line = 0;
        place = BASE_DELAY;
        wowPhase = flutterPhase = wowNoise = flutterNoise = azimuth = 0;
        dropoutLength = dropoutAt = 0;
        dropoutIn = -1;
    }

    /** Starts the stage anew: empty tape path, the same hiss, wow and dropouts every time (for the test bench). */
    static public synchronized void reset()
    {
        rate = 0;
        tuned = null;
        mix = on ? 1 : 0;
        random = SEED;
        clear();
    }

    // ---- recording ----

    /** The curve of Langevin: how far a magnetic material follows a field, between -1 and 1. */
    static private double langevin(double x)
    {
        curve(x);

        return curveValue;
    }

    static private double curveValue, curveSlope;

    /** The curve of Langevin, coth(x) - 1/x, and its slope, 1/x^2 - 1/sinh(x)^2, from one exponential. */
    static private void curve(double x)
    {
        double size = Math.abs(x);

        if (size < 0.02)
        {
            // near zero both are differences of huge numbers: their series instead
            double square = x * x;

            curveValue = x * (1.0 / 3 - square / 45);
            curveSlope = 1.0 / 3 - square / 15;
        }
        else if (size > 30)
        {
            curveValue = Math.signum(x) - 1 / x;
            curveSlope = 1 / (x * x);
        }
        else
        {
            double e = Math.exp(2 * x), d = e - 1;

            curveValue = (e + 1) / d - 1 / x;
            curveSlope = 1 / (x * x) - 4 * e / (d * d);
        }
    }

    /** How the magnetisation m changes when the field at h moves by dh (Jiles and Atherton). */
    static private double slope(double m, double h, double dh)
    {
        double q = (h + JA_ALPHA * m) / JA_A;
        curve(q);

        double without = curveValue, withoutSlope = curveSlope / JA_A;
        double direction = dh >= 0 ? 1 : -1;
        double distance = without - m;
        double pinned = 0;

        // the domain walls only move towards the curve without hysteresis, never away from it
        if (distance * direction > 0)
        {
            double denominator = (1 - JA_C) * direction * JA_K - JA_ALPHA * distance;

            if (Math.abs(denominator) > 1e-12)
                pinned = (1 - JA_C) * distance / denominator;
        }

        return (pinned + JA_C * withoutSlope) / (1 - JA_C * JA_ALPHA * withoutSlope) * dh;
    }

    /** One sample (at the doubled rate) onto the tape and back: what the tape keeps of it. Without gain correction. */
    static private double magnetise(int c, double x)
    {
        double h = (x + OFFSET) * field;
        double before = fieldBefore[c], dh = h - before, m = magnet[c];

        // the step of the field, taken with the slope in its middle (Runge-Kutta of second order); at the
        // doubled sample rate the steps are small enough for it
        m += slope(m + slope(m, before, dh) / 2, before + dh / 2, dh);

        // a tape cannot be magnetised beyond saturation; what is no number any more starts anew
        if (!(m > -1 && m < 1))
            m = Double.isNaN(m) ? 0 : Math.signum(m) * 0.999;

        magnet[c] = m;
        fieldBefore[c] = h;

        return (1 - LOOP) * (langevin(h / JA_A) - restCurve) + LOOP * m;
    }

    // ---- tuning ----

    static private void tune(int sampleRate, Tape t, boolean nr)
    {
        if (sampleRate != rate)
            clear();

        long keep = random;

        rate = sampleRate;
        tuned = t;
        tunedDolby = nr;

        int doubled = 2 * sampleRate;

        highShelf(emphasis, EMPHASIS_HZ, t.emphasisDb, doubled);
        highShelf(deemphasis, EMPHASIS_HZ, -t.emphasisDb, doubled);
        peaking(bump, BUMP_HZ, BUMP_DB, BUMP_Q, sampleRate);
        highpass(rumble, RUMBLE_HZ, sampleRate);
        lowpass(treble, t.lowpassHz, sampleRate);
        highShelf(dolbyShelf, DOLBY_HZ, nr ? -DOLBY_DB : 0, sampleRate);

        // a quiet sound sees the slope of the curve at rest: 1 / (3 a). The drive says where on the curve full scale lies.
        field = t.drive * 3 * JA_A;
        restCurve = langevin(OFFSET * field / JA_A);

        // The loop lets quiet sound through a little weaker than loud sound. Measured once with a tone of
        // 1 kHz at -20 dB, so that music of ordinary loudness comes out as loud as it went in.
        double[] magnetWas = magnet.clone(), fieldWas = fieldBefore.clone();
        double sine = 0, cosine = 0;
        int length = doubled / 10;

        magnet[0] = fieldBefore[0] = 0;
        makeup = 1;

        for (int i = 0; i < 2 * length; i ++)
        {
            double angle = 2 * Math.PI * 1000 * i / doubled;
            double y = magnetise(0, 0.1 * Math.sin(angle));

            if (i >= length)
            {
                sine += y * Math.sin(angle);
                cosine += y * Math.cos(angle);
            }
        }

        double measured = 2 * Math.sqrt(sine * sine + cosine * cosine) / length;

        makeup = measured > 1e-9 ? 0.1 / measured : 1;
        System.arraycopy(magnetWas, 0, magnet, 0, MAX_CHANNELS);
        System.arraycopy(fieldWas, 0, fieldBefore, 0, MAX_CHANNELS);

        // transport: a speed that swings by s * sin(2 pi f t) moves the place on the tape by s / (2 pi f)
        wowStep = 2 * Math.PI * WOW_HZ / sampleRate;
        flutterStep = 2 * Math.PI * FLUTTER_HZ / sampleRate;
        wowDepth = t.wow;
        flutterDepth = t.clean ? 0 : FLUTTER;
        leak = 1 - 1.0 / (4.0 * sampleRate);

        // white noise in [-1, 1] through a low-pass of first order keeps k / (2 - k) of its power 1/3
        wowNoiseK = 1 - Math.exp(-2 * Math.PI * WOW_RANDOM_HZ / sampleRate);
        wowNoiseGain = WOW_RANDOM * t.wow / Tape.I.wow / Math.sqrt(wowNoiseK / (2 - wowNoiseK) / 3);
        flutterNoiseK = 1 - Math.exp(-2 * Math.PI * FLUTTER_RANDOM_HZ / sampleRate);
        flutterNoiseGain = FLUTTER_RANDOM / Math.sqrt(flutterNoiseK / (2 - flutterNoiseK) / 3);
        azimuthK = 1 - Math.exp(-2 * Math.PI * AZIMUTH_HZ / sampleRate);
        azimuthGain = AZIMUTH * sampleRate / 48000.0 / Math.sqrt(azimuthK / (2 - azimuthK) / 3) / 2.5;

        // hiss: measured once with the generator itself, then set to the level of the tape
        double[][] pinkWas = { pink[0].clone(), pink[1].clone() };
        double[] hissWas = hissBefore.clone();
        double[][] dolbyWas = { dolbyState[0].clone(), dolbyState[1].clone() };
        double power = 0;

        hissGain = 1;
        java.util.Arrays.fill(pink[0], 0);
        dolbyState[0][0] = dolbyState[0][1] = hissBefore[0] = 0;
        highShelf(dolbyShelf, DOLBY_HZ, 0, sampleRate);
        random = SEED ^ 0x5DEECE66DL;

        for (int i = 0; i < sampleRate; i ++)
        {
            double y = hiss(0, 1);

            if (i >= sampleRate / 10)
                power += y * y;
        }

        hissGain = Math.pow(10, t.hissDb / 20) / Math.sqrt(power / (sampleRate - sampleRate / 10));
        highShelf(dolbyShelf, DOLBY_HZ, nr ? -DOLBY_DB : 0, sampleRate);

        for (int c = 0; c < MAX_CHANNELS; c ++)
        {
            System.arraycopy(pinkWas[c], 0, pink[c], 0, 3);
            System.arraycopy(dolbyWas[c], 0, dolbyState[c], 0, 2);
        }

        System.arraycopy(hissWas, 0, hissBefore, 0, MAX_CHANNELS);
        random = keep;

        // hiss that comes with the music: so many dB below it, as a factor on the hiss without music
        modulation = Math.pow(10, (t.modulationDb - t.hissDb) / 20);
        envelopeK = 1 - Math.exp(-1 / (0.02 * sampleRate));
        crosstalk = Math.pow(10, CROSSTALK_DB / 20);

        if (t.clean)
            wowNoiseGain = flutterNoiseGain = azimuthGain = hissGain = crosstalk = 0;
    }

    /** One sample of hiss for a channel: more of the low than white noise has, and a lift in the treble. */
    static private double hiss(int c, double level)
    {
        double white = noise();
        double[] p = pink[c];

        // three low-passes of first order added up: about 3 dB less per octave
        p[0] = 0.99765 * p[0] + white * 0.0990460;
        p[1] = 0.96300 * p[1] + white * 0.2965164;
        p[2] = 0.57000 * p[2] + white * 1.0526913;

        double y = (p[0] + p[1] + p[2] + white * 0.1848) * 0.35 + (white - 0.5 * hissBefore[c]);

        hissBefore[c] = white;

        return filter(dolbyShelf, dolbyState[c], y) * hissGain * level;
    }

    /** True if there is something to do for this block, and the stage is tuned for it. */
    static private boolean prepare(int channels, int sampleRate)
    {
        if (!on && mix <= 0)
            return false;

        if (channels < 1 || channels > MAX_CHANNELS || sampleRate < 8000)
            return false;

        Tape t = tape;
        boolean nr = dolby;

        if (sampleRate != rate || t != tuned || nr != tunedDolby)
            tune(sampleRate, t, nr);

        return true;
    }

    /** Once per frame: where the tape is read (in samples behind where it is written), and the dropouts. */
    static private void transport()
    {
        wowNoise += wowNoiseK * (noise() - wowNoise);
        flutterNoise += flutterNoiseK * (noise() - flutterNoise);
        azimuth += azimuthK * (noise() - azimuth);

        double speed = wowDepth * Math.sin(wowPhase) + flutterDepth * Math.sin(flutterPhase) + wowNoiseGain * wowNoise + flutterNoiseGain * flutterNoise;

        wowPhase += wowStep;
        flutterPhase += flutterStep;

        if (wowPhase > 2 * Math.PI)
            wowPhase -= 2 * Math.PI;

        if (flutterPhase > 2 * Math.PI)
            flutterPhase -= 2 * Math.PI;

        // a tape that runs too fast is read further ahead; the leak brings the place back to its middle
        place = BASE_DELAY + (place - BASE_DELAY) * leak - speed;
        place = Math.max(4, Math.min(RING - 8, place));

        if (dropoutIn < 0)
            dropoutIn = nextDropout();

        if (dropoutAt >= dropoutLength && -- dropoutIn <= 0)
        {
            dropoutLength = (long) ((DROPOUT_MIN_SECONDS + (DROPOUT_MAX_SECONDS - DROPOUT_MIN_SECONDS) * Math.abs(noise())) * rate);
            dropoutAt = 0;

            double db = tuned.clean ? 0 : DROPOUT_MIN_DB + (DROPOUT_MAX_DB - DROPOUT_MIN_DB) * Math.abs(noise());

            // a flaw in the coating rarely lies evenly under both tracks
            for (int c = 0; c < MAX_CHANNELS; c ++)
                dropoutDepth[c] = (1 - Math.pow(10, -db / 20)) * (0.35 + 0.65 * Math.abs(noise()));

            dropoutIn = nextDropout();
        }
        else if (dropoutAt < dropoutLength)
            dropoutAt ++;
    }

    /** Samples until the next dropout: at random, on average as often as the tape says. */
    static private long nextDropout()
    {
        return (long) (-Math.log(Math.max(1e-9, Math.abs(noise()))) * tuned.dropoutSeconds * rate) + rate / 2;
    }

    /** One sample of one channel through the tape. x and the result are between -1 and 1 (the result may exceed it a little). */
    static private double through(int c, double x)
    {
        // recording, at twice the sample rate: each sample becomes two, the first one lies between the one before and this one
        double[] rise = up[c];
        int at = line + HALF_TAPS;
        double between = 0;

        rise[line] = rise[at] = x;

        for (int j = 0; j < HALF_TAPS; j ++)
            between += EVEN[j] * rise[at - j];

        double first = record(c, 2 * between);
        double second = record(c, 2 * MIDDLE * rise[at - CENTRE]);

        // and back to the sample rate
        double[] firsts = downFirst[c], seconds = downSecond[c];
        double recorded = 0;

        firsts[line] = firsts[at] = first;
        seconds[line] = seconds[at] = second;

        for (int j = 0; j < HALF_TAPS; j ++)
            recorded += EVEN[j] * seconds[at - j];

        recorded += MIDDLE * firsts[at - CENTRE];

        // playback head
        double s = filter(bump, bumpState[c], recorded);

        s = filter(rumble, rumbleState[c], s);
        s = filter(treble, trebleState[c], s);

        // transport: the tape is read a little earlier or later, between the samples, with a curve through four of them
        double[] r = ring[c];

        r[head] = s;

        double where = head - place - (c == 1 ? azimuthGain * azimuth : 0);
        int whole = (int) Math.floor(where);
        double f = where - whole;
        double p0 = r[(whole - 1) & MASK], p1 = r[whole & MASK], p2 = r[(whole + 1) & MASK], p3 = r[(whole + 2) & MASK];
        double played = p1 + 0.5 * f * (p2 - p0 + f * (2 * p0 - 5 * p1 + 4 * p2 - p3 + f * (3 * (p1 - p2) + p3 - p0)));

        // the tape itself: a dropout fades in and out, the hiss rises with the music
        if (dropoutAt < dropoutLength)
            played *= 1 - dropoutDepth[c] * 0.5 * (1 - Math.cos(2 * Math.PI * dropoutAt / dropoutLength));

        envelope[c] += envelopeK * (Math.abs(played) - envelope[c]);

        return played + hiss(c, 1 + modulation * envelope[c]);
    }

    /** One sample at the doubled rate: treble up, onto the tape, treble down again. */
    static private double record(int c, double s)
    {
        s = filter(emphasis, emphasisState[c], s);
        s = magnetise(c, s) * makeup;

        return filter(deemphasis, deemphasisState[c], s);
    }

    static private void advance(double fade)
    {
        head = (head + 1) & MASK;
        line = (line + 1) % HALF_TAPS;

        if (on)
            mix = Math.min(1, mix + fade);
        else
            mix = Math.max(0, mix - fade);
    }

    /** One frame: dry holds what came in, the result replaces it. */
    static private void frame(int channels, double fade)
    {
        transport();

        for (int c = 0; c < channels; c ++)
            wet[c] = through(c, dry[c]);

        if (channels == 2)
        {
            double left = wet[0], right = wet[1];

            wet[0] = left + crosstalk * right;
            wet[1] = right + crosstalk * left;
        }

        for (int c = 0; c < channels; c ++)
            dry[c] = mix >= 1 ? wet[c] : dry[c] + mix * (wet[c] - dry[c]);

        advance(fade);
    }

    static private int clamp(double value)
    {
        return (int) Math.max(-32768, Math.min(32767, Math.round(value * 32768)));
    }

    /** Interleaved samples, as the MP3 decoder hands them out. */
    static public synchronized void process(short[] pcm, int length, int channels, int sampleRate)
    {
        if (!prepare(channels, sampleRate))
            return;

        double fade = 1 / (FADE_SECONDS * sampleRate);

        for (int i = 0; i + channels <= length; i += channels)
        {
            for (int c = 0; c < channels; c ++)
                dry[c] = pcm[i + c] / 32768.0;

            frame(channels, fade);

            for (int c = 0; c < channels; c ++)
                pcm[i + c] = (short) clamp(dry[c]);
        }
    }

    /** Interleaved samples of 16 bits, low byte first, as ffmpeg hands them out. */
    static public synchronized void process(byte[] pcm, int length, int channels, int sampleRate)
    {
        if (!prepare(channels, sampleRate))
            return;

        double fade = 1 / (FADE_SECONDS * sampleRate);
        int size = 2 * channels;

        for (int i = 0; i + size <= length; i += size)
        {
            for (int c = 0; c < channels; c ++)
                dry[c] = ((pcm[i + 2 * c] & 0xff) | (pcm[i + 2 * c + 1] << 8)) / 32768.0;

            frame(channels, fade);

            for (int c = 0; c < channels; c ++)
            {
                int sample = clamp(dry[c]);

                pcm[i + 2 * c] = (byte) sample;
                pcm[i + 2 * c + 1] = (byte) (sample >> 8);
            }
        }
    }
}
