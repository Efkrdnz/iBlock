package io.github.efkrdnz.blockphone.client.video;

import io.github.efkrdnz.blockphone.BlockPhone;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.DataLine;
import javax.sound.sampled.TargetDataLine;
import org.jetbrains.annotations.Nullable;

/**
 * Records the computer's default microphone to a raw PCM file (48 kHz, 16-bit, mono)
 * while a video is filmed. With {@code -Dblockphone.video.fakeMic=true} it writes a
 * tone instead, for testing on machines without a microphone.
 */
final class MicRecorder {
    static final int RATE = 48000;
    private static final AudioFormat FORMAT = new AudioFormat(RATE, 16, 1, true, false);

    private final Path file;
    @Nullable
    private TargetDataLine line;
    @Nullable
    private Thread thread;
    private volatile boolean running;
    private volatile long bytes;
    /** 0 to 1, how loud the last moment was, for the level meter. */
    private volatile float level;

    private MicRecorder(Path file) {
        this.file = file;
    }

    /** Starts recording, or returns null if there is no microphone to record from. */
    @Nullable
    static MicRecorder start(Path file) {
        MicRecorder recorder = new MicRecorder(file);
        try {
            if (Boolean.getBoolean("blockphone.video.fakeMic")) {
                recorder.begin(null);
                return recorder;
            }
            DataLine.Info info = new DataLine.Info(TargetDataLine.class, FORMAT);
            if (!AudioSystem.isLineSupported(info)) {
                BlockPhone.LOGGER.info("No microphone: recording video without sound");
                return null;
            }
            TargetDataLine line = (TargetDataLine) AudioSystem.getLine(info);
            line.open(FORMAT, RATE / 5 * 2);
            line.start();
            recorder.begin(line);
            return recorder;
        } catch (Exception e) {
            BlockPhone.LOGGER.warn("Could not open the microphone: recording video without sound", e);
            return null;
        }
    }

    private void begin(@Nullable TargetDataLine line) throws IOException {
        this.line = line;
        OutputStream out = Files.newOutputStream(file);
        running = true;
        thread = new Thread(() -> {
            byte[] buffer = new byte[RATE / 50 * 2]; // 20 ms
            long started = System.nanoTime();
            double phase = 0;
            try (out) {
                while (running) {
                    int n;
                    if (line != null) {
                        n = line.read(buffer, 0, buffer.length);
                    } else {
                        // Fake microphone: a 440 Hz beep that pulses, in real time.
                        long due = (System.nanoTime() - started) * RATE / 1_000_000_000L * 2;
                        if (bytes + buffer.length > due) {
                            Thread.sleep(5);
                            continue;
                        }
                        for (int i = 0; i < buffer.length; i += 2) {
                            boolean on = ((bytes + i) / 2 / (RATE / 4)) % 2 == 0;
                            short s = (short) (on ? Math.sin(phase) * 9000 : 0);
                            phase += 2 * Math.PI * 440 / RATE;
                            buffer[i] = (byte) s;
                            buffer[i + 1] = (byte) (s >> 8);
                        }
                        n = buffer.length;
                    }
                    if (n <= 0) {
                        continue;
                    }
                    out.write(buffer, 0, n);
                    bytes += n;
                    int peak = 0;
                    for (int i = 0; i + 1 < n; i += 2) {
                        peak = Math.max(peak, Math.abs((short) ((buffer[i] & 0xFF) | (buffer[i + 1] << 8))));
                    }
                    level = peak / 32768F;
                }
            } catch (Exception e) {
                BlockPhone.LOGGER.warn("Microphone recording stopped", e);
            }
        }, "BlockPhone microphone");
        thread.setDaemon(true);
        thread.start();
    }

    float level() {
        return level;
    }

    /** Seconds of sound recorded. */
    double seconds() {
        return bytes / 2.0 / RATE;
    }

    /** Stops and waits for the file to be complete. */
    void stop() {
        running = false;
        if (line != null) {
            line.stop();
            line.close();
        }
        if (thread != null) {
            try {
                thread.join(3000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
    }
}
