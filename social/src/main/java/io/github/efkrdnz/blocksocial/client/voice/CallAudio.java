package io.github.efkrdnz.blocksocial.client.voice;

import io.github.efkrdnz.blocksocial.BlockSocial;
import io.github.efkrdnz.blocksocial.client.call.Speakerphone;
import io.github.efkrdnz.blocksocial.net.SocialPayloads;
import io.github.efkrdnz.blocksocial.voice.VoiceFormat;
import java.util.concurrent.ConcurrentLinkedDeque;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.DataLine;
import javax.sound.sampled.SourceDataLine;
import javax.sound.sampled.TargetDataLine;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.MinecraftClient;

/**
 * The sound of a call: the microphone goes out in 40 ms pieces, and the other person's
 * pieces are played as they come, with a little waiting room (about a tenth of a second) so
 * that pieces arriving unevenly still play smoothly. Pieces that pile up are dropped, so the
 * call never lags far behind.
 */
public final class CallAudio {
    private static final int MIC_RATE = 48_000;
    private static final int FACTOR = MIC_RATE / VoiceFormat.RATE;
    private static final AudioFormat MIC_FORMAT = new AudioFormat(MIC_RATE, 16, 1, true, false);
    private static final AudioFormat OUT_FORMAT = new AudioFormat(VoiceFormat.RATE, 16, 1, true, false);
    /** Pieces waiting before playing starts, and the most that may wait. */
    private static final int START_PIECES = 2;
    private static final int MAX_PIECES = 6;

    private volatile boolean running = true;
    private volatile boolean muted;
    private volatile float micLevel;
    private volatile float peerLevel;
    private volatile boolean noMic;
    private volatile boolean noSpeaker;
    private final ConcurrentLinkedDeque<short[]> incoming = new ConcurrentLinkedDeque<>();
    private int lastSeq = -1;
    private int sent;
    private int received;

    /** @param listen whether to open the microphone: not when nobody is there to hear it */
    public CallAudio(boolean listen) {
        if (listen) {
            Thread mic = new Thread(this::microphone, "BlockSocial call microphone");
            mic.setDaemon(true);
            mic.start();
        }
        Thread speaker = new Thread(this::speaker, "BlockSocial call speaker");
        speaker.setDaemon(true);
        speaker.start();
    }

    public void stop() {
        running = false;
        incoming.clear();
    }

    public void setMuted(boolean muted) {
        this.muted = muted;
    }

    public boolean muted() {
        return muted;
    }

    /** 0 to 1: how loud you are right now (0 while muted). */
    public float micLevel() {
        return muted ? 0 : micLevel;
    }

    /** 0 to 1: how loud the other person is right now. */
    public float peerLevel() {
        return peerLevel;
    }

    public boolean noMicrophone() {
        return noMic;
    }

    public boolean noSpeaker() {
        return noSpeaker;
    }

    /** Pieces sent and received so far. */
    public int sent() {
        return sent;
    }

    public int received() {
        return received;
    }

    /** A piece of the other person's sound arrived (client thread). */
    public void receive(SocialPayloads.CallAudio payload) {
        if (!running || payload.seq() <= lastSeq) {
            return; // Late: a newer piece already played.
        }
        lastSeq = payload.seq();
        short[] pcm = VoiceFormat.decodeFrame(payload.data());
        if (pcm == null) {
            return;
        }
        received++;
        incoming.add(pcm);
        while (incoming.size() > MAX_PIECES) {
            incoming.poll();
        }
    }

    private void microphone() {
        TargetDataLine line = null;
        boolean fake = Boolean.getBoolean("blockphone.video.fakeMic");
        try {
            if (!fake) {
                DataLine.Info info = new DataLine.Info(TargetDataLine.class, MIC_FORMAT);
                if (!AudioSystem.isLineSupported(info)) {
                    noMic = true;
                    return;
                }
                line = (TargetDataLine) AudioSystem.getLine(info);
                line.open(MIC_FORMAT, MIC_RATE / 10 * 2);
                line.start();
            }
            byte[] buffer = new byte[VoiceFormat.FRAME * FACTOR * 2];
            short[] frame = new short[VoiceFormat.FRAME];
            long started = System.nanoTime();
            long fakeFrames = 0;
            int seq = 0;
            while (running) {
                long ticket = Speakerphone.captureTicket();
                boolean silent = muted;
                if (line != null) {
                    int read = 0;
                    while (read < buffer.length && running) {
                        read += line.read(buffer, read, buffer.length - read);
                    }
                } else {
                    long due = (System.nanoTime() - started) * MIC_RATE / 1_000_000_000L;
                    if (fakeFrames + buffer.length / 2 > due) {
                        Thread.sleep(5);
                        continue;
                    }
                    VoiceRecorder.fakeVoice(buffer, fakeFrames);
                    fakeFrames += buffer.length / 2;
                }
                int peak = 0;
                for (int i = 0; i < VoiceFormat.FRAME; i++) {
                    int sum = 0;
                    for (int k = 0; k < FACTOR; k++) {
                        int at = (i * FACTOR + k) * 2;
                        sum += (short) ((buffer[at] & 0xFF) | (buffer[at + 1] << 8));
                    }
                    frame[i] = (short) (sum / FACTOR);
                    peak = Math.max(peak, Math.abs(frame[i]));
                }
                micLevel = Math.min(1F, peak / 20000F);
                if (silent || muted) {
                    continue;
                }
                SocialPayloads.CallAudio piece = new SocialPayloads.CallAudio(seq++, VoiceFormat.encodeFrame(frame, 0, VoiceFormat.FRAME));
                MinecraftClient.getInstance().execute(() -> {
                    if (running && !muted && ClientPlayNetworking.canSend(SocialPayloads.CallAudio.ID)) {
                        Speakerphone.sendFrame(piece, ticket);
                        sent++;
                    }
                });
            }
        } catch (Exception e) {
            BlockSocial.LOGGER.warn("Call microphone stopped", e);
            noMic = true;
        } finally {
            if (line != null) {
                line.stop();
                line.close();
            }
        }
    }

    private void speaker() {
        SourceDataLine out = null;
        try {
            out = AudioSystem.getSourceDataLine(OUT_FORMAT);
            out.open(OUT_FORMAT, VoiceFormat.FRAME * 2 * 4);
            out.start();
        } catch (Exception e) {
            BlockSocial.LOGGER.warn("Could not play call sound", e);
            noSpeaker = true;
            out = null;
        }
        byte[] bytes = new byte[VoiceFormat.FRAME * 2];
        boolean playing = false;
        long lastLevel = System.nanoTime();
        try {
            while (running) {
                if (!playing && incoming.size() < START_PIECES) {
                    Thread.sleep(5);
                    if (System.nanoTime() - lastLevel > 200_000_000L) {
                        peerLevel = 0;
                    }
                    continue;
                }
                short[] pcm = incoming.poll();
                if (pcm == null) {
                    playing = false; // Ran dry: wait to fill up again.
                    continue;
                }
                playing = true;
                int peak = 0;
                for (int i = 0; i < pcm.length; i++) {
                    bytes[i * 2] = (byte) pcm[i];
                    bytes[i * 2 + 1] = (byte) (pcm[i] >> 8);
                    peak = Math.max(peak, Math.abs(pcm[i]));
                }
                peerLevel = Math.min(1F, peak / 20000F);
                lastLevel = System.nanoTime();
                if (out != null) {
                    VoicePlayer.volume(out);
                    out.write(bytes, 0, pcm.length * 2); // Blocks while the line is full: that paces playing.
                } else {
                    Thread.sleep(pcm.length * 1000L / VoiceFormat.RATE);
                }
            }
        } catch (Exception e) {
            BlockSocial.LOGGER.warn("Call sound stopped", e);
            noSpeaker = true;
        } finally {
            if (out != null) {
                out.stop();
                out.close();
            }
        }
    }
}
