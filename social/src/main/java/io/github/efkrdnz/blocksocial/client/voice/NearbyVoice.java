package io.github.efkrdnz.blocksocial.client.voice;

import io.github.efkrdnz.blocksocial.BlockSocial;
import io.github.efkrdnz.blocksocial.client.call.Calls;
import io.github.efkrdnz.blocksocial.net.SocialPayloads;
import io.github.efkrdnz.blocksocial.voice.SpeakerSound;
import io.github.efkrdnz.blocksocial.voice.VoiceFormat;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.TimeUnit;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.SourceDataLine;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.sound.SoundCategory;
import net.minecraft.util.Util;

/** Output only. No call or microphone is opened on a nearby listener's client. */
public final class NearbyVoice {
    private static final int MAX_STREAMS = 3;
    private static final AudioFormat FORMAT = new AudioFormat(VoiceFormat.RATE, 16, 2, true, false);
    private static final Map<Integer, Stream> streams = new HashMap<>();
    private static volatile long retryAfter;

    private NearbyVoice() {}

    private static float volume(MinecraftClient client) {
        return client.options.getSoundVolume(SoundCategory.MASTER) * client.options.getSoundVolume(SoundCategory.VOICE);
    }

    private static boolean audible(MinecraftClient client, PlayerEntity phone) {
        return !Calls.busy() && client.player != null && client.player != phone && client.world != null
                && client.player.isAlive() && !client.player.isSpectator() && phone.isAlive()
                && client.world.getEntityById(phone.getId()) == phone
                && SpeakerSound.inRange(client.player.squaredDistanceTo(phone)) && volume(client) > 0;
    }

    public static void receive(MinecraftClient client, SocialPayloads.SpeakerAudio payload) {
        Stream stream = streams.get(payload.phone());
        if (payload.data().length == 0) {
            if (stream != null && stream.call == payload.call()) {
                stream.stop();
                streams.remove(payload.phone());
            }
            return;
        }
        if (!SpeakerSound.valid(payload.data()) || payload.seq() < 0 || client.world == null
                || !(client.world.getEntityById(payload.phone()) instanceof PlayerEntity phone)
                || !audible(client, phone) || Util.getMeasuringTimeMs() < retryAfter) return;
        if (stream != null && (stream.call != payload.call() || stream.phone != phone || !stream.running)) {
            stream.stop();
            streams.remove(payload.phone());
            stream = null;
        }
        if (stream == null) {
            if (streams.size() >= MAX_STREAMS) return;
            stream = new Stream(phone, payload.call());
            streams.put(payload.phone(), stream);
        }
        if (payload.seq() <= stream.lastSeq) return;
        stream.lastSeq = payload.seq();
        PlayerEntity listener = client.player;
        SpeakerSound.Stereo gains = SpeakerSound.gains(phone.getX() - listener.getX(),
                phone.getY() - listener.getY(), phone.getZ() - listener.getZ(),
                client.gameRenderer.getCamera().getYaw(), volume(client));
        stream.offer(new Frame(payload.data(), gains));
    }

    public static void tick(MinecraftClient client) {
        if (streams.isEmpty()) return;
        streams.values().removeIf(stream -> {
            if (stream.running && audible(client, stream.phone)) return false;
            stream.stop();
            return true;
        });
    }

    public static void reset() {
        streams.values().forEach(Stream::stop);
        streams.clear();
        retryAfter = 0;
    }

    private record Frame(byte[] data, SpeakerSound.Stereo gains) {}

    private static final class Stream {
        final PlayerEntity phone;
        final long call;
        final ArrayBlockingQueue<Frame> queue = new ArrayBlockingQueue<>(3);
        final Thread worker;
        volatile boolean running = true;
        int lastSeq = -1;

        Stream(PlayerEntity phone, long call) {
            this.phone = phone;
            this.call = call;
            worker = new Thread(this::play, "BlockSocial nearby voice");
            worker.setDaemon(true);
            worker.start();
        }

        void offer(Frame frame) {
            if (!queue.offer(frame)) {
                queue.poll();
                queue.offer(frame);
            }
        }

        void stop() {
            running = false;
            queue.clear();
            worker.interrupt();
        }

        void play() {
            try (SourceDataLine out = AudioSystem.getSourceDataLine(FORMAT)) {
                byte[] stereo = new byte[VoiceFormat.FRAME * 4];
                out.open(FORMAT, stereo.length * 2);
                out.start();
                try {
                    while (running) {
                        Frame frame = queue.poll(600, TimeUnit.MILLISECONDS);
                        if (frame == null || !running) break;
                        short[] samples = VoiceFormat.decodeFrame(frame.data());
                        if (samples == null) continue;
                        int i = 0;
                        for (short sample : samples) {
                            int left = Math.round(sample * frame.gains().left());
                            int right = Math.round(sample * frame.gains().right());
                            stereo[i++] = (byte) left;
                            stereo[i++] = (byte) (left >> 8);
                            stereo[i++] = (byte) right;
                            stereo[i++] = (byte) (right >> 8);
                        }
                        if (running) out.write(stereo, 0, i);
                    }
                } finally {
                    out.stop();
                    out.flush();
                }
            } catch (InterruptedException stopped) {
                Thread.currentThread().interrupt();
            } catch (Exception e) {
                if (running) {
                    retryAfter = Util.getMeasuringTimeMs() + 5_000;
                    BlockSocial.LOGGER.warn("Could not play nearby voice", e);
                }
            } finally {
                running = false;
            }
        }
    }
}
