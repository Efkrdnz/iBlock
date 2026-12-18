package io.github.efkrdnz.maidlink.client.messages;

import io.github.efkrdnz.maidlink.MaidLink;
import java.util.concurrent.ConcurrentLinkedQueue;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.DataLine;
import javax.sound.sampled.TargetDataLine;
import org.jetbrains.annotations.Nullable;

/**
 * The microphone for a whole call with a maid: opened once, read without a break, and handed
 * over in 20 ms pieces of 16 kHz sound. (Opening it again for each thing you say fails on some
 * computers while the last one is still closing.) With {@code -Dblockphone.video.fakeMic=true}
 * it makes up speech instead: a second and a half of humming, then three seconds of quiet.
 */
final class MaidMic {
    static final int RATE = 16_000;
    /** 20 ms. */
    static final int FRAME = RATE / 50;
    private final String device;
    /** At most this much waits to be read (about 2 seconds): more is dropped. */
    private static final int MAX_WAITING = 100;

    private final ConcurrentLinkedQueue<short[]> frames = new ConcurrentLinkedQueue<>();
    private final Thread thread;
    private volatile boolean running = true;
    /** Set if no microphone could be opened. */
    private volatile boolean failed;
    private volatile boolean opened;
    private volatile TargetDataLine activeLine;

    MaidMic(String device) {
        this.device = device;
        thread = new Thread(this::run, "MaidLink microphone");
        thread.setDaemon(true);
        thread.start();
    }

    boolean failed() {
        return failed;
    }

    boolean opened() {
        return opened;
    }

    /** The next 20 ms of sound, or null if none has come in yet. */
    @Nullable
    short[] next() {
        return frames.poll();
    }

    /** Throws away what has come in. */
    void skip() {
        frames.clear();
    }

    void close() {
        running = false;
        TargetDataLine line = activeLine;
        if (line != null) line.close(); // Unblock any pending read when the call ends.
    }

    private void run() {
        if (Boolean.getBoolean("blockphone.video.fakeMic")) {
            fake();
            return;
        }
        TargetDataLine line = null;
        int rate = 0;
        var selected = device.isEmpty() ? null : MaidInputs.resolve(MaidInputs.available(), device);
        // Retry a busy device briefly before falling back, retaining the user's preference.
        for (int attempt = 0; attempt < 5 && line == null && running; attempt++) {
            if (attempt == 2) selected = null;
            for (int r : MaidInputs.RATES) {
                TargetDataLine candidate = null;
                try {
                    AudioFormat format = new AudioFormat(r, 16, 1, true, false);
                    DataLine.Info info = MaidInputs.line(r);
                    candidate = (TargetDataLine) (selected == null ? AudioSystem.getLine(info)
                            : AudioSystem.getMixer(selected).getLine(info));
                    candidate.open(format, r / 10 * 2);
                    if (!running) return;
                    candidate.start();
                    line = candidate;
                    rate = r;
                    break;
                } catch (Exception e) {
                    if (attempt == 4) {
                        MaidLink.LOGGER.warn("Could not open the microphone at {} Hz", r, e);
                    }
                } finally {
                    if (candidate != null && line == null) candidate.close();
                }
            }
            if (line == null) {
                sleep(400);
            }
        }
        if (line == null) {
            failed = true;
            return;
        }
        if (!device.isEmpty() && selected == null) {
            MaidLink.LOGGER.warn("MaidLink: selected input unavailable, using System Default for this call");
        }
        MaidLink.LOGGER.info("MaidLink: listening on the microphone at {} Hz", rate);
        activeLine = line;
        opened = true;
        int per = rate / 50; // Mic samples in 20 ms.
        byte[] buffer = new byte[per * 2];
        try {
            while (running) {
                int read = 0;
                while (read < buffer.length && running) {
                    int count = line.read(buffer, read, buffer.length - read);
                    if (count <= 0) throw new IllegalStateException("Input disconnected");
                    read += count;
                }
                short[] frame = new short[FRAME];
                for (int i = 0; i < FRAME; i++) {
                    // Average the mic samples that fall in each 16 kHz sample.
                    int from = (int) ((long) i * per / FRAME);
                    int to = Math.max(from + 1, (int) ((long) (i + 1) * per / FRAME));
                    int sum = 0;
                    for (int k = from; k < to; k++) {
                        sum += (short) ((buffer[k * 2] & 0xFF) | (buffer[k * 2 + 1] << 8));
                    }
                    frame[i] = (short) (sum / (to - from));
                }
                push(frame);
            }
        } catch (Exception e) {
            if (running) {
                MaidLink.LOGGER.warn("The microphone stopped", e);
                failed = true;
            }
        } finally {
            activeLine = null;
            line.close();
        }
    }

    private void push(short[] frame) {
        frames.add(frame);
        while (frames.size() > MAX_WAITING) {
            frames.poll();
        }
    }

    private void fake() {
        opened = true;
        long started = System.nanoTime();
        long made = 0;
        while (running) {
            long due = (System.nanoTime() - started) / 20_000_000L;
            if (made >= due) {
                sleep(5);
                continue;
            }
            short[] frame = new short[FRAME];
            double second = (made % 225) / 50.0; // A 4.5 second cycle.
            if (second >= 0.5 && second < 2.0) {
                for (int i = 0; i < FRAME; i++) {
                    double t = (made * FRAME + i) / (double) RATE;
                    double syllable = 0.35 + 0.65 * Math.abs(Math.sin(Math.PI * t * 4));
                    frame[i] = (short) (5000 * syllable * Math.sin(2 * Math.PI * (150 + 30 * Math.sin(t * 3)) * t));
                }
            } else {
                for (int i = 0; i < FRAME; i++) {
                    frame[i] = (short) ((Math.random() - 0.5) * 120); // Room hiss.
                }
            }
            push(frame);
            made++;
        }
    }

    private static void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /** How loud a piece of sound is: its RMS, 0 to 1. */
    static float loudness(short[] frame) {
        double sum = 0;
        for (short s : frame) {
            sum += (double) s * s;
        }
        return (float) (Math.sqrt(sum / frame.length) / 32768.0);
    }
}
