package io.github.efkrdnz.blocknpc.server;

import io.github.efkrdnz.blocksocial.server.SocialBots;
import io.github.efkrdnz.blocksocial.voice.VoiceFormat;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;

/**
 * An NPC's voice on calls: cheerful babble, a little sound for each letter of what it says (which
 * shows as a subtitle), at a pitch of its own.
 */
final class NpcVoice {
    private static final double TICK_MS = 50;
    private static final double FRAME_MS = VoiceFormat.FRAME * 1000.0 / VoiceFormat.RATE;
    private static final int MAX_FRAMES = 130;
    /** Pieces sent ahead, so that the phone never runs dry between ticks. */
    private static final double LEAD = 2.5;

    private final double pitch;
    private final Deque<byte[]> frames = new ArrayDeque<>();
    private double due;
    private int seq;

    NpcVoice(UUID id) {
        pitch = 130 + Math.floorMod(id.hashCode(), 120);
    }

    void speak(String text) {
        boolean quiet = frames.isEmpty();
        double phase = 0;
        for (char c : NpcWords.plain(text).strip().toCharArray()) {
            if (frames.size() >= MAX_FRAMES) {
                break;
            }
            if (c == ' ') {
                frames.add(VoiceFormat.encodeFrame(new short[VoiceFormat.FRAME], 0, VoiceFormat.FRAME));
                continue;
            }
            double[] formants = switch (c) {
                case 'a' -> new double[]{800, 1200};
                case 'e' -> new double[]{500, 1800};
                case 'i', 'y' -> new double[]{320, 2300};
                case 'o' -> new double[]{480, 850};
                case 'u', 'w' -> new double[]{330, 750};
                default -> new double[]{400, 1000 + c % 10 * 150};
            };
            boolean vowel = "aeiou".indexOf(c) >= 0;
            double f0 = pitch * (1 + (c % 7 - 3) * 0.035);
            short[] pcm = new short[VoiceFormat.FRAME];
            for (int i = 0; i < pcm.length; i++) {
                phase += 2 * Math.PI * f0 / VoiceFormat.RATE;
                double sample = 0;
                for (int k = 1; k * f0 < 3200; k++) {
                    double hz = k * f0;
                    double loud = Math.exp(-Math.pow((hz - formants[0]) / 180, 2)) + 0.6 * Math.exp(-Math.pow((hz - formants[1]) / 260, 2)) + 0.04;
                    sample += loud * Math.sin(k * phase);
                }
                double edge = Math.min(1, Math.min(i, pcm.length - 1 - i) / 90.0);
                pcm[i] = (short) Math.max(-32000, Math.min(32000, sample * edge * (vowel ? 4200 : 2000)));
            }
            frames.add(VoiceFormat.encodeFrame(pcm, 0, pcm.length));
        }
        if (quiet) {
            due = LEAD;
        }
    }

    void stop() {
        frames.clear();
        seq = 0;
    }

    void tick(MinecraftServer server, Npc npc) {
        if (frames.isEmpty()) {
            return;
        }
        due += TICK_MS / FRAME_MS;
        while (due >= 1 && !frames.isEmpty()) {
            due--;
            SocialBots.voice(server, npc, seq++, frames.poll());
        }
    }
}
