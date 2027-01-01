package iamd.cassetteplayer.audio;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;

/**
 * Fork: finds the place of a frame in an MP3 of constant bit rate without reading what comes before it.
 *
 * Going on in the middle of a long track used to read everything before that place, which takes long if the
 * file lies on a network drive. The frames of a constant bit rate stand in a fixed grid, so the place can be
 * calculated. It is only used if frames really stand there: with another bit rate anywhere before, the grid
 * would be off. If in doubt the answer is NOT_FOUND and the caller counts through the file.
 */
final class MP3Position
{
    static final long NOT_FOUND = -1;

    /** So many frames in a row must stand at the calculated place. */
    static final private int PROOF = 4;
    static final private int WINDOW = 1 << 16;

    /** kbit/s of layer III by the index in the header: MPEG 1, then MPEG 2 and 2.5. */
    static final private int[][] BIT_RATES = {
        { 0, 32, 40, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320 },
        { 0, 8, 16, 24, 32, 40, 48, 56, 64, 80, 96, 112, 128, 144, 160 } };
    static final private int[] SAMPLE_RATES = { 44100, 48000, 32000 };

    private MP3Position() { }

    /** A frame header of layer III. */
    static final private class Header
    {
        final int bitRate, padding, kind;
        /** Bytes between the header and the music; behind them the first frame may name the length of the track. */
        final int sideInfo;
        /** Bytes per frame on average, without rounding. */
        final double size;

        private Header(int bits)
        {
            int version = bits >> 19 & 3;       // 3: MPEG 1, 2: MPEG 2, 0: MPEG 2.5
            int sampleRate = SAMPLE_RATES[bits >> 10 & 3] >> (version == 3 ? 0 : version == 2 ? 1 : 2);

            this.bitRate = BIT_RATES[version == 3 ? 0 : 1][bits >> 12 & 15];
            this.padding = bits >> 9 & 1;
            this.sideInfo = (bits >> 6 & 3) == 3 ? version == 3 ? 17 : 9 : version == 3 ? 32 : 17;
            this.kind = bits & 0xfffe0c00;      // sync, version, layer, sample rate: the same in the whole file
            this.size = (version == 3 ? 144000. : 72000.) * this.bitRate / sampleRate;
        }

        int length()
        {
            return (int) this.size + this.padding;
        }

        static Header read(byte[] bytes, int at)
        {
            if (at < 0 || at + 4 > bytes.length)
                return null;

            int bits = (bytes[at] & 255) << 24 | (bytes[at + 1] & 255) << 16 | (bytes[at + 2] & 255) << 8 | bytes[at + 3] & 255;

            boolean valid = bits >>> 21 == 0x7ff && (bits >> 19 & 3) != 1 && (bits >> 17 & 3) == 1
                    && (bits >> 12 & 15) != 0 && (bits >> 12 & 15) != 15 && (bits >> 10 & 3) != 3;

            return valid ? new Header(bits) : null;
        }
    }

    /** The place of the first byte of a frame (the first one is 0), or NOT_FOUND. */
    static long find(File file, int frame) throws IOException
    {
        try (RandomAccessFile in = new RandomAccessFile(file, "r"))
        {
            long start = skipTags(in);
            byte[] bytes = read(in, start, WINDOW);
            int first = 0;

            while (first < bytes.length && !isRow(bytes, first, null))
                first ++;

            if (first >= bytes.length)
                return NOT_FOUND;

            // The first frame may hold no music but the length of the track, and have a bit rate of its own
            int second = first + Header.read(bytes, first).length();
            Header header = Header.read(bytes, second);

            if (frame < 2)
                return start + (frame == 0 ? first : second);

            // Most encoders fill up single frames by a byte to keep the bit rate, some never do
            long filled = start + second + (long) ((frame - 1) * header.size);
            long bare = start + second + (frame - 1L) * (int) header.size;
            long place = check(in, filled, 2, header);

            if (Math.abs(filled - bare) <= 2)
                return place;

            long other = check(in, bare, 0, header);

            // Frames at both places prove neither
            return place != NOT_FOUND && other != NOT_FOUND ? NOT_FOUND : Math.max(place, other);
        }
    }

    /**
     * Whether a file ends with the last of so many frames, as far as that can be told from its last frames alone.
     * The tags of files without a header of their own give the length only roughly.
     */
    static boolean endsAfter(File file, int frameCount) throws IOException
    {
        long place = frameCount > 2 * PROOF ? find(file, frameCount - PROOF) : NOT_FOUND;

        if (place == NOT_FOUND)
            return false;

        try (RandomAccessFile in = new RandomAccessFile(file, "r"))
        {
            byte[] bytes = read(in, place, 2 * PROOF * 1500);
            int at = 0;

            for (int i = 0; i < PROOF; i ++)
                at += Header.read(bytes, at).length();

            return Header.read(bytes, at) == null;
        }
    }

    /**
     * The number of frames of a file, told from some places of it alone, or NOT_FOUND. Either the first
     * frame names it and the file is as long as that frame says, or the bit rate is constant: then the
     * frames stand where they have to at every place that is looked at, and only the last ones are counted.
     *
     * The very last frame is left out: whether the decoder hands it over depends on what follows it, and a track
     * that is a fortieth of a second short is better than one that never reaches its last frame.
     */
    static int count(File file) throws IOException
    {
        try (RandomAccessFile in = new RandomAccessFile(file, "r"))
        {
            long start = skipTags(in), length = in.length();
            byte[] bytes = read(in, start, WINDOW);
            int first = 0;

            while (first < bytes.length && !isRow(bytes, first, null))
                first ++;

            if (first >= bytes.length)
                return (int) NOT_FOUND;

            Header header = Header.read(bytes, first);
            int second = first + header.length(), name = first + 4 + header.sideInfo;

            // the number of frames and of bytes of the whole track are both there
            if (isNamed(bytes, name) && (number(bytes, name + 4) & 3) == 3)
            {
                int frames = number(bytes, name + 8);
                long rest = length - (start + first) - (number(bytes, name + 12) & 0xffffffffL);

                // Complete if it ends there, or a little later with tags. Otherwise (a download that broke off) the name proves nothing.
                if (frames > 0 && rest >= 0 && rest <= TRAILING_TAGS)
                    return frames;
            }

            // Without a name many places have to be looked at. Up to this size reading all of it is as quick, and exact.
            if (length < WORTH_SAMPLING)
                return (int) NOT_FOUND;

            header = Header.read(bytes, second);

            int near = 1 + (int) ((length - start - second) / header.size) - TAIL;

            if (near < 2)
                return (int) NOT_FOUND;

            // the same two grids as in find, both looked for in one block read from the end
            long filled = start + second + (long) ((near - 1) * header.size), bare = start + second + (near - 1L) * (int) header.size;
            long from = Math.max(0, Math.min(filled, bare) - 2);

            if (length - from > 4 * WINDOW)
                return (int) NOT_FOUND;

            byte[] end = read(in, from, 4 * WINDOW);
            int place = place(end, (int) (filled - from), 2, header);

            if (Math.abs(filled - bare) > 2)
            {
                int other = place(end, (int) (bare - from), 0, header);

                if (place >= 0 && other >= 0)
                    return (int) NOT_FOUND;

                place = Math.max(place, other);
            }

            if (place < 0)
                return (int) NOT_FOUND;

            // Silence at both ends looks like a constant bit rate, whatever comes between: the grid has to hold there too
            double size = place == (int) (filled - from) || Math.abs(place - (filled - from)) <= 2 ? header.size : (int) header.size;

            for (int i = 1; i <= SAMPLES; i ++)
            {
                long expected = start + second + (long) ((long) near * i / (SAMPLES + 1) * size);

                if (check(in, expected, 2, header) == NOT_FOUND)
                    return (int) NOT_FOUND;
            }

            int frames = near;

            for (Header next = Header.read(end, place); next != null && next.kind == header.kind && place + next.length() <= end.length; next = Header.read(end, place))
            {
                place += next.length();
                frames ++;
            }

            return frames - 1;
        }
    }

    /** Measured on a network drive: ten places of a file take as long as about 6 MB in one go. */
    static final private long WORTH_SAMPLING = 8L << 20;
    /** At so many places between the beginning and the end frames have to stand in the grid. */
    static final private int SAMPLES = 8;
    /** So many frames before the calculated end the counting begins. */
    static final private int TAIL = 40;

    static private boolean isNamed(byte[] bytes, int at)
    {
        if (at + 16 > bytes.length)
            return false;

        String name = new String(bytes, at, 4, java.nio.charset.StandardCharsets.ISO_8859_1);

        return name.equals("Xing") || name.equals("Info");
    }

    /** More than this many bytes behind the music are no tags: something else was appended. */
    static final private int TRAILING_TAGS = 1 << 16;

    static private int number(byte[] bytes, int at)
    {
        return (bytes[at] & 255) << 24 | (bytes[at + 1] & 255) << 16 | (bytes[at + 2] & 255) << 8 | bytes[at + 3] & 255;
    }

    /** The only place at most some bytes away from the expected one where frames of the same kind stand in a row. */
    static private long check(RandomAccessFile in, long expected, int tolerance, Header like) throws IOException
    {
        int place = place(read(in, expected - tolerance, 2 * tolerance + PROOF * 1500), tolerance, tolerance, like);

        return place < 0 ? NOT_FOUND : expected - tolerance + place;
    }

    /** The same in bytes that were read already. */
    static private int place(byte[] bytes, int expected, int tolerance, Header like)
    {
        int found = (int) NOT_FOUND;

        for (int at = expected - tolerance; at <= expected + tolerance; at ++)
        {
            if (!isRow(bytes, at, like))
                continue;

            if (found != NOT_FOUND)
                return (int) NOT_FOUND;

            found = at;
        }

        return found;
    }

    /** Whether frames stand in a row there; of the same kind and bit rate as another one, if that is given. */
    static private boolean isRow(byte[] bytes, int at, Header like)
    {
        Header first = Header.read(bytes, at);

        for (int i = 0; i < PROOF; i ++)
        {
            Header header = Header.read(bytes, at);

            if (header == null || header.kind != first.kind)
                return false;

            if (like != null && (header.kind != like.kind || header.bitRate != like.bitRate))
                return false;

            at += header.length();
        }

        return true;
    }

    /** The place behind the ID3 tags at the start of the file. */
    static private long skipTags(RandomAccessFile in) throws IOException
    {
        long at = 0;

        while (true)
        {
            byte[] tag = read(in, at, 10);

            if (tag.length < 10 || tag[0] != 'I' || tag[1] != 'D' || tag[2] != '3')
                return at;

            at += 10 + ((tag[6] & 127) << 21 | (tag[7] & 127) << 14 | (tag[8] & 127) << 7 | tag[9] & 127) + ((tag[5] & 16) != 0 ? 10 : 0);
        }
    }

    static private byte[] read(RandomAccessFile in, long at, int count) throws IOException
    {
        long left = in.length() - at;

        if (at < 0 || left <= 0)
            return new byte[0];

        byte[] bytes = new byte[(int) Math.min(left, count)];

        in.seek(at);
        in.readFully(bytes);

        return bytes;
    }
}
