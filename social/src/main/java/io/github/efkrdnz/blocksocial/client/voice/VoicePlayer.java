package io.github.efkrdnz.blocksocial.client.voice;

import io.github.efkrdnz.blocksocial.BlockSocial;
import io.github.efkrdnz.blocksocial.voice.VoiceFormat;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.FloatControl;
import javax.sound.sampled.SourceDataLine;
import net.minecraft.client.MinecraftClient;
import net.minecraft.sound.SoundCategory;
import org.jetbrains.annotations.Nullable;

/**
 * Plays one voice message at a time, at the game's master and voice volume. It keeps playing
 * when the phone is put away.
 */
public final class VoicePlayer {
    private static final AudioFormat FORMAT = new AudioFormat(VoiceFormat.RATE, 16, 1, true, false);

    @Nullable
    private static Playing current;
    /** Set when sound could not be played (no sound device), until {@link #takeFailure}. */
    private static volatile boolean failed;

    private static final class Playing implements Runnable {
        final String id;
        final short[] pcm;
        volatile boolean stopped;
        volatile int position;
        @Nullable
        SourceDataLine line;

        Playing(String id, short[] pcm) {
            this.id = id;
            this.pcm = pcm;
        }

        @Override
        public void run() {
            try {
                SourceDataLine out = AudioSystem.getSourceDataLine(FORMAT);
                line = out;
                out.open(FORMAT, VoiceFormat.RATE / 5 * 2);
                out.start();
                byte[] buffer = new byte[VoiceFormat.RATE / 25 * 2];
                int at = 0;
                while (!stopped && at < pcm.length) {
                    volume(out);
                    int n = Math.min(buffer.length / 2, pcm.length - at);
                    for (int i = 0; i < n; i++) {
                        short s = pcm[at + i];
                        buffer[i * 2] = (byte) s;
                        buffer[i * 2 + 1] = (byte) (s >> 8);
                    }
                    out.write(buffer, 0, n * 2);
                    at += n;
                    position = (int) Math.min(pcm.length, out.getLongFramePosition());
                }
                if (!stopped) {
                    out.drain();
                }
                out.stop();
                out.close();
            } catch (Exception e) {
                BlockSocial.LOGGER.warn("Could not play a voice message", e);
                failed = true;
            } finally {
                stopped = true;
                position = pcm.length;
            }
        }
    }

    private VoicePlayer() {
    }

    /** Plays {@code pcm} (voice message {@code id}), stopping whatever was playing. */
    public static void play(String id, short[] pcm) {
        stop();
        Playing playing = new Playing(id, pcm);
        current = playing;
        Thread thread = new Thread(playing, "BlockSocial voice player");
        thread.setDaemon(true);
        thread.start();
    }

    public static void stop() {
        if (current != null) {
            current.stopped = true;
            current = null;
        }
    }

    /** True once after a voice message could not be played. */
    public static boolean takeFailure() {
        boolean was = failed;
        failed = false;
        return was;
    }

    public static boolean isPlaying(String id) {
        Playing playing = current;
        return playing != null && playing.id.equals(id) && !playing.stopped;
    }

    /** How far voice message {@code id} has played, 0 to 1, or -1 if it is not playing. */
    public static float progress(String id) {
        Playing playing = current;
        if (playing == null || !playing.id.equals(id) || playing.stopped) {
            return -1;
        }
        SourceDataLine line = playing.line;
        long frame = line != null ? Math.min(playing.pcm.length, line.getLongFramePosition()) : playing.position;
        return frame / (float) Math.max(1, playing.pcm.length);
    }

    /** Follows the game's master and voice volume sliders. */
    static void volume(SourceDataLine out) {
        if (!out.isControlSupported(FloatControl.Type.MASTER_GAIN)) {
            return;
        }
        var options = MinecraftClient.getInstance().options;
        float volume = options.getSoundVolume(SoundCategory.MASTER) * options.getSoundVolume(SoundCategory.VOICE);
        FloatControl gain = (FloatControl) out.getControl(FloatControl.Type.MASTER_GAIN);
        float db = (float) (20 * Math.log10(Math.max(0.0001, volume)));
        gain.setValue(Math.max(gain.getMinimum(), Math.min(gain.getMaximum(), db)));
    }
}
