package io.github.efkrdnz.maidlink.client.messages;

import io.github.efkrdnz.blocksocial.client.api.PhoneCalls;
import io.github.efkrdnz.blocksocial.client.call.CallScreen;
import io.github.efkrdnz.blocksocial.client.call.Calls;
import io.github.efkrdnz.blocksocial.client.call.VideoCall;
import io.github.efkrdnz.blockphone.client.api.RemoteLens;
import io.github.efkrdnz.maidlink.client.MaidChats;
import io.github.efkrdnz.maidlink.client.MaidDirectory;
import io.github.efkrdnz.maidlink.client.MaidEntry;
import io.github.efkrdnz.maidlink.client.MaidListScreen;
import io.github.efkrdnz.maidlink.client.MaidSounds;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.entity.Entity;
import net.minecraft.entity.passive.TameableEntity;
import net.minecraft.text.Text;
import org.jetbrains.annotations.Nullable;

/**
 * Maids on the phone's calls: calling one from Messages is a call like any other, with the
 * same screen, bar and keys. She picks up after a couple of rings. On a video call she holds
 * her phone out like a player does, and its front camera is her picture. With a Gemini or
 * OpenAI key she hears your microphone and answers out loud ({@link MaidVoice}); you can always
 * type to her too, and her answers show as subtitles.
 */
public final class MaidPhoneCalls implements PhoneCalls.Callee {
    /** Call ids of maids: this, then her UUID. */
    public static final String PREFIX = "maidlink:";
    /** How long she lets it ring. */
    private static final long RING_MS = 2400;
    /** How long a subtitle stays up. */
    private static final long SUBTITLE_MS = 9000;

    private static final MaidPhoneCalls INSTANCE = new MaidPhoneCalls();

    /** The maid being called, and when it started ringing; null when no maid call is on. */
    @Nullable
    private String ringing;
    private long ringingSince;
    @Nullable
    private String talking;
    private long talkingSince;

    private MaidPhoneCalls() {
    }

    public static void register() {
        PhoneCalls.register(INSTANCE);
        ClientTickEvents.END_CLIENT_TICK.register(client -> INSTANCE.tick());
    }

    public static String peer(MaidEntry maid) {
        return PREFIX + maid.id();
    }

    /** Calls her, or shows the call with her that's already on. */
    public static void call(Screen parent, MaidEntry maid, boolean video) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (!PhoneCalls.inCallWith(peer(maid))) {
            if (!PhoneCalls.canCall()) {
                // On another call: show that one.
                client.setScreen(new CallScreen(parent));
                return;
            }
            PhoneCalls.call(peer(maid), maid.name(), video);
        }
        client.setScreen(new CallScreen(parent));
    }

    /** Whether you're on a call with her that she has answered. */
    public static boolean onCallWith(String maidId) {
        return PhoneCalls.talkingWith(PREFIX + maidId);
    }

    private static String maidId(String peer) {
        return peer.substring(PREFIX.length());
    }

    private static MaidEntry maid(String peer) {
        MaidEntry maid = MaidDirectory.find(maidId(peer));
        return maid != null ? maid : MaidEntry.away(maidId(peer), Calls.name());
    }

    private static MaidChats.Conversation chat(String peer) {
        return MaidChats.get(maidId(peer), maid(peer).name());
    }

    @Override
    public boolean handles(String peer) {
        return peer.startsWith(PREFIX);
    }

    @Override
    public void dial(String peer, boolean video) {
        ringing = peer;
        ringingSince = System.currentTimeMillis();
        talking = null;
    }

    private void tick() {
        if (ringing != null && System.currentTimeMillis() - ringingSince >= RING_MS) {
            String peer = ringing;
            ringing = null;
            if (!PhoneCalls.inCallWith(peer)) {
                return;
            }
            talking = peer;
            talkingSince = System.currentTimeMillis();
            PhoneCalls.answered(peer);
            MaidVoice.start(peer, talkingSince);
            MaidChats.prompt(chat(peer), "(You picked up your master's "
                    + (VideoCall.isVideoCall() ? "video" : "phone")
                    + " call. Greet them in a sentence, in character.)", true);
        }
        if (talking != null && !PhoneCalls.inCallWith(talking)) {
            talking = null; // Ended some other way, such as leaving the world.
            MaidVoice.stop();
        }
        if (talking != null && PhoneCalls.talkingWith(talking)) {
            MaidVoice.tick(chat(talking));
            // Her phone's front camera is on while you talk, if she is close enough to be seen.
            Entity entity = maid(talking).onClient();
            if (entity != null) {
                // Sitting maids are drawn lower than their eyes say.
                RemoteLens.request(entity, entity instanceof TameableEntity tame && tame.isInSittingPose() ? 0.45 : 0);
            }
        }
    }

    @Override
    public void hungUp(String peer) {
        if (peer.equals(talking)) {
            long seconds = Math.max(0, (System.currentTimeMillis() - talkingSince) / 1000);
            MaidChats.note(chat(peer), Text.translatable("maidlink.call.ended",
                    String.format("%d:%02d", seconds / 60, seconds % 60)).getString());
        }
        ringing = null;
        talking = null;
        MaidVoice.stop();
    }

    @Override
    public void drawFace(DrawContext ctx, String peer, int x, int y, int size) {
        MaidEntry maid = maid(peer);
        MaidListScreen.drawAvatar(ctx, maid, maid.onClient(), x, y, size, x + size / 2, y);
    }

    @Override
    public boolean typing(String peer) {
        return true;
    }

    @Override
    public boolean hears(String peer) {
        return MaidVoice.hears(peer);
    }

    @Override
    public float level(String peer) {
        return MaidVoice.level(peer);
    }

    @Override
    public void say(String peer, String text) {
        MaidSounds.sent();
        MaidChats.send(chat(peer), text, true);
    }

    @Override
    public boolean thinking(String peer) {
        return chat(peer).waiting || MaidVoice.transcribing(peer) || MaidVoice.preparing(peer);
    }

    @Nullable
    @Override
    public String subtitle(String peer) {
        MaidChats.Conversation chat = chat(peer);
        if (chat.error != null) {
            return chat.error.getString();
        }
        if (MaidVoice.listening(peer)) {
            return Text.translatable("maidlink.voice.hearing").getString(); // You're talking: she hears you.
        }
        long now = System.currentTimeMillis();
        boolean recent = now - chat.lastReplyAt <= SUBTITLE_MS || MaidVoice.speaking(peer);
        if (chat.lastReply.isEmpty() || !recent || chat.lastReplyAt < talkingSince || MaidVoice.preparing(peer)) {
            // Her last answer stays up while it's fresh; after that, show that she hears you.
            if (MaidVoice.waitingForYou(peer)) {
                return Text.translatable("maidlink.voice.listening").getString();
            }
            Text problem = MaidVoice.problem(peer);
            return problem != null ? problem.getString() : null;
        }
        return chat.lastReply;
    }

    @Nullable
    @Override
    public Text noVideo(String peer) {
        MaidEntry maid = maid(peer);
        return Text.translatable(maid.live() ? "maidlink.call.no_video" : "maidlink.call.no_video_far");
    }

    /** Her front camera, as a player's: a phone held at arm's length, looking back at her. */
    @Override
    public boolean drawVideo(String peer, DrawContext ctx, int x, int y, int w, int h) {
        Entity entity = maid(peer).onClient();
        return entity != null && RemoteLens.draw(ctx, entity, x, y, w, h);
    }
}
