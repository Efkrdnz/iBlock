package io.github.efkrdnz.blocksocial.voice;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * Voice messages: 16 kHz mono speech, squeezed with IMA ADPCM to 4 bits a sample (8 KB a
 * second, so a minute is under half a megabyte) in plain Java, with nothing to download.
 *
 * <p>The file is {@code "BPV1"}, the sample rate and the number of samples (little-endian
 * ints), then blocks of up to {@link #BLOCK} samples: the first sample as a short, the step
 * index as a byte, a spare byte, and the other samples as 4-bit codes, two to a byte. Each
 * block starts afresh, so a damaged one does not spoil the rest.
 */
public final class VoiceFormat {
    public static final int RATE = 16_000;
    public static final int BLOCK = 1024;
    public static final int MAX_SECONDS = 60;
    public static final int MIN_MS = 400;
    /** Bars in the little waveform shown on a voice message. */
    public static final int WAVE_BARS = 32;
    private static final int HEADER = 12;
    private static final int[] MAGIC = {'B', 'P', 'V', '1'};

    private static final int[] INDEX_TABLE = {-1, -1, -1, -1, 2, 4, 6, 8, -1, -1, -1, -1, 2, 4, 6, 8};
    private static final int[] STEP_TABLE = {
            7, 8, 9, 10, 11, 12, 13, 14, 16, 17, 19, 21, 23, 25, 28, 31, 34, 37, 41, 45, 50, 55, 60, 66, 73, 80, 88, 97,
            107, 118, 130, 143, 157, 173, 190, 209, 230, 253, 279, 307, 337, 371, 408, 449, 494, 544, 598, 658, 724, 796,
            876, 963, 1060, 1166, 1282, 1411, 1552, 1707, 1878, 2066, 2272, 2499, 2749, 3024, 3327, 3660, 4026, 4428,
            4871, 5358, 5894, 6484, 7132, 7845, 8630, 9493, 10442, 11487, 12635, 13899, 15289, 16818, 18500, 20350,
            22385, 24623, 27086, 29794, 32767};

    private VoiceFormat() {
    }

    /** The largest a valid voice file can be. */
    public static int maxBytes() {
        return size(RATE * MAX_SECONDS);
    }

    /** The size of a file of {@code samples} samples. */
    private static int size(int samples) {
        int size = HEADER;
        for (int left = samples; left > 0; left -= BLOCK) {
            int n = Math.min(BLOCK, left);
            size += 4 + n / 2; // (n - 1) codes, two to a byte, rounded up.
        }
        return size;
    }

    public static byte[] encode(short[] pcm, int samples) {
        ByteBuffer out = ByteBuffer.allocate(size(samples)).order(ByteOrder.LITTLE_ENDIAN);
        for (int m : MAGIC) {
            out.put((byte) m);
        }
        out.putInt(RATE);
        out.putInt(samples);
        for (int start = 0; start < samples; start += BLOCK) {
            encodeBlock(out, pcm, start, Math.min(BLOCK, samples - start));
        }
        return out.array();
    }

    /** The samples of a voice file, or null if it is not one. */
    public static short[] decode(byte[] file) {
        int samples = samples(file);
        if (samples < 0) {
            return null;
        }
        ByteBuffer in = ByteBuffer.wrap(file).order(ByteOrder.LITTLE_ENDIAN);
        in.position(HEADER);
        short[] pcm = new short[samples];
        for (int start = 0; start < samples; start += BLOCK) {
            decodeBlock(in, pcm, start, Math.min(BLOCK, samples - start));
        }
        return pcm;
    }

    /** The number of samples in a voice file, or -1 if it is not a whole, valid one. */
    public static int samples(byte[] file) {
        if (file == null || file.length < HEADER) {
            return -1;
        }
        for (int i = 0; i < MAGIC.length; i++) {
            if (file[i] != MAGIC[i]) {
                return -1;
            }
        }
        ByteBuffer in = ByteBuffer.wrap(file).order(ByteOrder.LITTLE_ENDIAN);
        int rate = in.getInt(4);
        int samples = in.getInt(8);
        if (rate != RATE || samples <= 0 || samples > RATE * MAX_SECONDS || file.length != size(samples)) {
            return -1;
        }
        return samples;
    }

    /** Length in milliseconds of a valid file's samples. */
    public static int millis(int samples) {
        return (int) (samples * 1000L / RATE);
    }

    /** The waveform: one letter a (quiet) to p (loud) for each of {@link #WAVE_BARS} parts. */
    public static String wave(short[] pcm, int samples) {
        StringBuilder out = new StringBuilder(WAVE_BARS);
        double[] levels = new double[WAVE_BARS];
        double loudest = 1;
        for (int bar = 0; bar < WAVE_BARS; bar++) {
            int from = (int) ((long) samples * bar / WAVE_BARS);
            int to = Math.max(from + 1, (int) ((long) samples * (bar + 1) / WAVE_BARS));
            double sum = 0;
            for (int i = from; i < to && i < samples; i++) {
                sum += (double) pcm[i] * pcm[i];
            }
            levels[bar] = Math.sqrt(sum / (to - from));
            loudest = Math.max(loudest, levels[bar]);
        }
        for (double level : levels) {
            out.append((char) ('a' + Math.min(15, (int) Math.round(15 * Math.sqrt(level / loudest)))));
        }
        return out.toString();
    }

    public static boolean isWave(String wave) {
        return wave != null && wave.length() == WAVE_BARS && wave.chars().allMatch(c -> c >= 'a' && c <= 'p');
    }

    /** Samples in one piece of a call's sound: 40 ms. */
    public static final int FRAME = 640;

    /** One piece of a call's sound, on its own: {@code 4 + n / 2} bytes ({@code n} even). */
    public static byte[] encodeFrame(short[] pcm, int start, int n) {
        ByteBuffer out = ByteBuffer.allocate(4 + n / 2).order(ByteOrder.LITTLE_ENDIAN);
        encodeBlock(out, pcm, start, n);
        return out.array();
    }

    /** The samples of a piece made by {@link #encodeFrame}, or null if it is not one. */
    public static short[] decodeFrame(byte[] data) {
        if (data == null || data.length < 5 || data.length > 4 + FRAME) {
            return null;
        }
        int n = (data.length - 4) * 2;
        short[] pcm = new short[n];
        decodeBlock(ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN), pcm, 0, n);
        return pcm;
    }

    private static void encodeBlock(ByteBuffer out, short[] pcm, int start, int n) {
        int predicted = pcm[start];
        int index = 0;
        // Start each block with a step that suits how loud it is.
        int firstDiff = n > 1 ? Math.abs(pcm[start + 1] - pcm[start]) : 0;
        while (index < 88 && STEP_TABLE[index] < firstDiff / 2) {
            index++;
        }
        out.putShort((short) predicted);
        out.put((byte) index);
        out.put((byte) 0);
        int pending = -1;
        for (int i = 1; i < n; i++) {
            int step = STEP_TABLE[index];
            int diff = pcm[start + i] - predicted;
            int code = 0;
            if (diff < 0) {
                code = 8;
                diff = -diff;
            }
            int delta = step >> 3;
            if (diff >= step) {
                code |= 4;
                diff -= step;
                delta += step;
            }
            step >>= 1;
            if (diff >= step) {
                code |= 2;
                diff -= step;
                delta += step;
            }
            step >>= 1;
            if (diff >= step) {
                code |= 1;
                delta += step;
            }
            predicted = clamp((code & 8) != 0 ? predicted - delta : predicted + delta);
            index = Math.max(0, Math.min(88, index + INDEX_TABLE[code]));
            if (pending < 0) {
                pending = code;
            } else {
                out.put((byte) (pending | code << 4));
                pending = -1;
            }
        }
        if (pending >= 0) {
            out.put((byte) pending);
        }
    }

    private static void decodeBlock(ByteBuffer in, short[] pcm, int start, int n) {
        int predicted = in.getShort();
        int index = Math.max(0, Math.min(88, in.get()));
        in.get();
        pcm[start] = (short) predicted;
        int bits = 0;
        for (int i = 1; i < n; i++) {
            int code;
            if ((i & 1) == 1) {
                bits = in.get() & 0xFF;
                code = bits & 0x0F;
            } else {
                code = bits >> 4;
            }
            int step = STEP_TABLE[index];
            int delta = step >> 3;
            if ((code & 4) != 0) {
                delta += step;
            }
            if ((code & 2) != 0) {
                delta += step >> 1;
            }
            if ((code & 1) != 0) {
                delta += step >> 2;
            }
            predicted = clamp((code & 8) != 0 ? predicted - delta : predicted + delta);
            index = Math.max(0, Math.min(88, index + INDEX_TABLE[code]));
            pcm[start + i] = (short) predicted;
        }
    }

    private static int clamp(int sample) {
        return Math.max(Short.MIN_VALUE, Math.min(Short.MAX_VALUE, sample));
    }
}
