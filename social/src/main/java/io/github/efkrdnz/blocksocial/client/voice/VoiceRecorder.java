package io.github.efkrdnz.blocksocial.client.voice;

import io.github.efkrdnz.blocksocial.BlockSocial;
import io.github.efkrdnz.blocksocial.voice.VoiceFormat;
import java.util.Arrays;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.DataLine;
import javax.sound.sampled.TargetDataLine;
import org.jetbrains.annotations.Nullable;

/**
 * Records a voice message from the computer's default microphone: 48 kHz (which every
 * microphone offers), brought down to the 16 kHz voice messages use. With
 * {@code -Dblockphone.video.fakeMic=true} it records a made-up voice instead, for testing.
 */
public final class VoiceRecorder {
    private static final int MIC_RATE = 48_000;
    private static final int FACTOR = MIC_RATE / VoiceFormat.RATE;
    private static final AudioFormat FORMAT = new AudioFormat(MIC_RATE, 16, 1, true, false);
    private static final int MAX_SAMPLES = VoiceFormat.RATE * VoiceFormat.MAX_SECONDS;

    @Nullable
    private final TargetDataLine line;
    private final short[] samples = new short[MAX_SAMPLES];
    private volatile int count;
    private volatile boolean running = true;
    private volatile float level;
    private final Thread thread;

    private VoiceRecorder(@Nullable TargetDataLine line) {
        this.line = line;
        thread = new Thread(this::run, "BlockSocial voice recorder");
        thread.setDaemon(true);
        thread.start();
    }

    /** Starts recording, or returns null if there is no microphone. */
    @Nullable
    public static VoiceRecorder start() {
        try {
            if (Boolean.getBoolean("blockphone.video.fakeMic")) {
                return new VoiceRecorder(null);
            }
            DataLine.Info info = new DataLine.Info(TargetDataLine.class, FORMAT);
            if (!AudioSystem.isLineSupported(info)) {
                return null;
            }
            TargetDataLine line = (TargetDataLine) AudioSystem.getLine(info);
            line.open(FORMAT, MIC_RATE / 10 * 2);
            line.start();
            return new VoiceRecorder(line);
        } catch (Exception e) {
            BlockSocial.LOGGER.warn("Could not open the microphone for a voice message", e);
            return null;
        }
    }

    private void run() {
        byte[] buffer = new byte[MIC_RATE / 50 * 2 / (FACTOR * 2) * (FACTOR * 2)]; // About 20 ms, whole groups.
        long started = System.nanoTime();
        long fakeFrames = 0;
        try {
            while (running && count < MAX_SAMPLES) {
                int n;
                if (line != null) {
                    n = line.read(buffer, 0, buffer.length);
                } else {
                    long due = (System.nanoTime() - started) * MIC_RATE / 1_000_000_000L;
                    if (fakeFrames + buffer.length / 2 > due) {
                        Thread.sleep(5);
                        continue;
                    }
                    fakeVoice(buffer, fakeFrames);
                    fakeFrames += buffer.length / 2;
                    n = buffer.length;
                }
                int peak = 0;
                // Average each three samples into one: a simple low pass, then 16 kHz.
                for (int i = 0; i + FACTOR * 2 - 1 < n && count < MAX_SAMPLES; i += FACTOR * 2) {
                    int sum = 0;
                    for (int k = 0; k < FACTOR; k++) {
                        sum += (short) ((buffer[i + k * 2] & 0xFF) | (buffer[i + k * 2 + 1] << 8));
                    }
                    short s = (short) (sum / FACTOR);
                    peak = Math.max(peak, Math.abs(s));
                    samples[count] = s;
                    count = count + 1;
                }
                level = Math.min(1F, peak / 20000F);
            }
        } catch (Exception e) {
            BlockSocial.LOGGER.warn("Voice recording stopped", e);
        } finally {
            if (line != null) {
                line.stop();
                line.close();
            }
        }
    }

    /** A made-up voice: a buzzy tone rising and falling in pitch, in syllables. */
    static void fakeVoice(byte[] buffer, long from) {
        for (int i = 0; i < buffer.length / 2; i++) {
            double t = (from + i) / (double) MIC_RATE;
            double syllable = Math.max(0, Math.sin(Math.PI * t * 4));
            double pitch = 140 + 40 * Math.sin(t * 2.1);
            double phase = 2 * Math.PI * pitch * t;
            double v = (Math.sin(phase) + 0.5 * Math.sin(2 * phase) + 0.25 * Math.sin(3 * phase)) * syllable * 7000;
            short s = (short) v;
            buffer[i * 2] = (byte) s;
            buffer[i * 2 + 1] = (byte) (s >> 8);
        }
    }

    /** 0 to 1: how loud the last moment was. */
    public float level() {
        return level;
    }

    public int millis() {
        return VoiceFormat.millis(count);
    }

    /** True when the longest voice message has been recorded. */
    public boolean full() {
        return count >= MAX_SAMPLES;
    }

    /** Stops and returns what was recorded. */
    public short[] stop() {
        running = false;
        try {
            thread.join(500);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        return Arrays.copyOf(samples, count);
    }

    /** Stops and throws the recording away. */
    public void cancel() {
        running = false;
    }
}
