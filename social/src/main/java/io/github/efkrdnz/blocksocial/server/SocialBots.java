package io.github.efkrdnz.blocksocial.server;

import com.google.gson.JsonObject;
import io.github.efkrdnz.blocksocial.BlockSocial;
import io.github.efkrdnz.blocksocial.net.SocialPayloads;
import io.github.efkrdnz.blocksocial.server.SocialData.Message;
import io.github.efkrdnz.blocksocial.server.SocialData.Post;
import io.github.efkrdnz.blocksocial.server.SocialServer.Refused;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import org.jetbrains.annotations.Nullable;

/**
 * Lets other mods put people who are not players on everyone's phone: they are in the list of
 * players, have a profile, post and comment on Blockgram, text, and make and take calls, all
 * through the same server code as a player. BlockNPC uses it.
 *
 * <p>Server thread only. Actions that can fail return the short reason the phone also uses (such
 * as {@code call_busy}; texts are under {@code social.blocksocial.error.}), or null when they worked.
 */
public final class SocialBots {
    /** Someone who is not a player. What they do about things happening to them is up to the mod. */
    public interface Bot {
        /** Their id on the phone; keep it the same for the same person. */
        UUID id();

        String name();

        /** The entity whose selfie is their picture on a video call, or -1 if there is none now. */
        default int entityId(MinecraftServer server) {
            return -1;
        }

        /** {@code from} wrote to them; {@code text} is empty for a voice message, photo or video. */
        default void onMessage(ServerPlayerEntity from, String text) {
        }

        /** A player posted on Blockgram. */
        default void onPost(ServerPlayerEntity author, Post post) {
        }

        /** A player commented on one of their posts. */
        default void onComment(ServerPlayerEntity from, Post post, String text) {
        }

        /** {@code from} calls them: {@link SocialBots#answer} or {@link SocialBots#hangUp}, now or later. */
        default void onCall(ServerPlayerEntity from, boolean video) {
        }

        /** A call with {@code player} was answered, by either side. */
        default void onCallAnswered(ServerPlayerEntity player) {
        }

        /** {@code player} typed something to them during a call. */
        default void onCallText(ServerPlayerEntity player, String text) {
        }

        /** A call ended; {@code reason} is as in {@code call.blocksocial.ended.}, such as "missed" or "hangup". */
        default void onCallEnded(UUID player, String reason) {
        }
    }

    private static final Map<UUID, Bot> bots = new LinkedHashMap<>();

    private SocialBots() {
    }

    /** Puts {@code bot} on the phones of this server. */
    public static void add(MinecraftServer server, Bot bot) {
        bots.put(bot.id(), bot);
        SocialData data = SocialData.get(server);
        if (!bot.name().equals(data.names.get(bot.id()))) {
            data.names.put(bot.id(), bot.name());
            data.markDirty();
        }
    }

    /** Takes them off: they count as offline from now on, and what they posted stays. */
    public static void remove(MinecraftServer server, UUID id) {
        CallServer.hangUp(server, id);
        bots.remove(id);
    }

    /** Forgets everyone, when the server stops. */
    public static void clear() {
        bots.clear();
    }

    @Nullable
    static Bot get(UUID id) {
        return bots.get(id);
    }

    static boolean online(MinecraftServer server, UUID id) {
        return bots.containsKey(id) || server.getPlayerManager().getPlayer(id) != null;
    }

    // ---- what they can do ----

    @Nullable
    public static String message(MinecraftServer server, Bot bot, UUID to, String text) {
        SocialData data = SocialData.get(server);
        String clean = TextRules.clean(text, TextRules.MESSAGE);
        if (clean.isEmpty()) {
            return "empty";
        }
        if (!data.names.containsKey(to)) {
            return "unknown_player";
        }
        SocialServer.deliver(server, bot.id(), bot.name(), data, to,
                new Message(data.nextId(), bot.id(), to, System.currentTimeMillis(), clean));
        return null;
    }

    /** They saw the messages {@code peer} sent them. */
    public static void read(MinecraftServer server, Bot bot, UUID peer) {
        SocialData.get(server).markRead(bot.id(), peer);
    }

    @Nullable
    public static String comment(MinecraftServer server, Bot bot, long post, String text) {
        SocialData data = SocialData.get(server);
        Post found = data.findPost(post);
        if (found == null) {
            return "not_found";
        }
        return refusal(() -> SocialServer.addComment(server, data, found, bot.id(), bot.name(), text));
    }

    @Nullable
    public static String like(MinecraftServer server, Bot bot, long post) {
        SocialData data = SocialData.get(server);
        Post found = data.findPost(post);
        if (found == null) {
            return "not_found";
        }
        SocialServer.setLiked(server, data, found, bot.id(), bot.name(), true);
        return null;
    }

    /** Posts a PNG photo, with the details to share with it (see the phone's PhotoMetadata). */
    @Nullable
    public static String post(MinecraftServer server, Bot bot, byte[] png, String caption, JsonObject details) {
        return refusal(() -> SocialServer.addPost(server, SocialData.get(server), bot.id(), bot.name(), png, caption, details));
    }

    /** The newest post by {@code author}, or null. */
    @Nullable
    public static Post latestPost(MinecraftServer server, UUID author) {
        List<Post> posts = SocialData.get(server).posts;
        for (int i = posts.size() - 1; i >= 0; i--) {
            if (posts.get(i).author.equals(author)) {
                return posts.get(i);
            }
        }
        return null;
    }

    /** Whether a name on the phone is already someone's, other than {@code id}. */
    public static boolean nameTaken(MinecraftServer server, String name, UUID id) {
        return SocialData.get(server).names.entrySet().stream()
                .anyMatch(e -> !e.getKey().equals(id) && e.getValue().equalsIgnoreCase(name));
    }

    /** Takes a photo {@code player}'s game sent with {@code SocialClient.upload}; null if it did not arrive whole. */
    public static byte @Nullable [] takeUpload(ServerPlayerEntity player, int upload) {
        try {
            return SocialServer.takeUpload(player, upload);
        } catch (Refused e) {
            return null;
        }
    }

    // ---- calls ----

    /** Calls {@code player}: their phone rings as for any call. */
    @Nullable
    public static String call(ServerPlayerEntity player, Bot bot, boolean video) {
        return refusal(() -> CallServer.ring(player.getServer(), bot.id(), bot.name(), player, video));
    }

    /** Picks up the call they are being rung for. */
    public static void answer(MinecraftServer server, Bot bot) {
        CallServer.answer(server, bot.id());
    }

    /** Hangs up, declines or stops calling. */
    public static void hangUp(MinecraftServer server, Bot bot) {
        CallServer.hangUp(server, bot.id());
    }

    /** Who they are on an answered call with, or null. */
    @Nullable
    public static UUID talkingTo(Bot bot) {
        return CallServer.talkingTo(bot.id());
    }

    public static boolean inCall(Bot bot) {
        return CallServer.inCall(bot.id());
    }

    /** Says something on the call: the other end reads it as a subtitle. False when not on one. */
    public static boolean say(MinecraftServer server, Bot bot, String text) {
        return CallServer.say(server, bot.id(), TextRules.clean(text, TextRules.MESSAGE));
    }

    /** Sends a piece of their voice on the call (see {@code VoiceFormat#encodeFrame}), numbered in order. */
    public static void voice(MinecraftServer server, Bot bot, int seq, byte[] frame) {
        UUID to = talkingTo(bot);
        ServerPlayerEntity player = to == null ? null : server.getPlayerManager().getPlayer(to);
        if (player != null) {
            ServerPlayNetworking.send(player, new SocialPayloads.CallAudio(seq, frame));
        }
    }

    // ---- told by the server ----

    static void messaged(ServerPlayerEntity from, UUID to, String text) {
        Bot bot = bots.get(to);
        if (bot != null) {
            safely(() -> bot.onMessage(from, text));
        }
    }

    static void posted(ServerPlayerEntity author, Post post) {
        for (Bot bot : new ArrayList<>(bots.values())) {
            safely(() -> bot.onPost(author, post));
        }
    }

    static void commented(ServerPlayerEntity from, Post post, String text) {
        Bot bot = bots.get(post.author);
        if (bot != null) {
            safely(() -> bot.onComment(from, post, text));
        }
    }

    /** A mod's mistake must not break the player's request. */
    static void safely(Runnable action) {
        try {
            action.run();
        } catch (RuntimeException e) {
            BlockSocial.LOGGER.error("A bot failed", e);
        }
    }

    @Nullable
    private static String refusal(Runnable action) {
        try {
            action.run();
            return null;
        } catch (Refused e) {
            return e.getMessage();
        }
    }
}
