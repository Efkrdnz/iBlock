package io.github.efkrdnz.blocksocial.server;

import com.google.gson.JsonObject;
import io.github.efkrdnz.blockphone.item.PhoneItems;
import io.github.efkrdnz.blockphone.sound.Ringtones;
import io.github.efkrdnz.blocksocial.net.SocialPayloads;
import io.github.efkrdnz.blocksocial.server.SocialServer.Refused;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.gamerule.v1.GameRuleFactory;
import net.fabricmc.fabric.api.gamerule.v1.GameRuleRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.sound.SoundCategory;
import net.minecraft.world.GameRules;
import org.jetbrains.annotations.Nullable;

/**
 * Voice calls between two players. The server only connects them: it rings the other phone,
 * passes each one's sound to the other while the call is on, and ends calls nobody answers.
 * Nothing of a call is kept.
 */
public final class CallServer {
    public static final GameRules.Key<GameRules.BooleanRule> CALLS = GameRuleRegistry.register(
            "blocksocialCalls", GameRules.Category.CHAT, GameRuleFactory.createBooleanRule(true));
    /** How long a phone rings before the call counts as missed. */
    static final int RING_TICKS = 30 * 20;
    /** Pieces of sound one player may send a second: 25 are needed, the rest is slack. */
    private static final int MAX_AUDIO_PER_SECOND = 40;
    /** Video frames one player may send a second: about 8 are sent. */
    private static final int MAX_VIDEO_PER_SECOND = 15;

    private static final class Call {
        final long id;
        final UUID caller;
        final UUID callee;
        final SpeakerRelay speaker;
        boolean active;
        /** Started as a video call (either side can turn its camera on or off later). */
        final boolean video;
        int ringTicks;
        /** The tune the callee's phone plays, for the players around them; null when silent. */
        @Nullable
        Ringtones.Ringtone ringtone;

        Call(long id, UUID caller, UUID callee, boolean video) {
            this.id = id;
            this.caller = caller;
            this.callee = callee;
            this.speaker = new SpeakerRelay(id, caller, callee);
            this.video = video;
        }

        UUID other(UUID player) {
            return player.equals(caller) ? callee : caller;
        }
    }

    private static final Map<UUID, Call> calls = new HashMap<>();
    private static final Map<UUID, int[]> audioCount = new HashMap<>();
    private static final Map<UUID, int[]> videoCount = new HashMap<>();
    private static long nextId = 1;
    private static long second;

    private CallServer() {
    }

    static void register() {
        ServerTickEvents.END_SERVER_TICK.register(CallServer::tick);
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            calls.clear();
            audioCount.clear();
            videoCount.clear();
        });
        ServerPlayNetworking.registerGlobalReceiver(SocialPayloads.CallAudio.ID,
                (payload, context) -> audio(context.player(), payload, null));
        ServerPlayNetworking.registerGlobalReceiver(SocialPayloads.SpeakerVoice.ID,
                (payload, context) -> audio(context.player(), new SocialPayloads.CallAudio(payload.seq(), payload.data()), payload));
        ServerPlayNetworking.registerGlobalReceiver(SocialPayloads.CallVideo.ID,
                (payload, context) -> video(context.player(), payload));
    }

    static boolean inCall(UUID player) {
        return calls.containsKey(player);
    }

    static boolean allowed(ServerPlayerEntity player) {
        return player.getServerWorld().getGameRules().getBoolean(CALLS);
    }

    static JsonObject handle(ServerPlayerEntity player, String action, JsonObject args, SocialData data) {
        return switch (action) {
            case "call" -> call(player, data, args);
            case "call_ringing" -> ringing(player, args);
            case "call_answer" -> answer(player, args);
            case "call_speaker" -> {
                Call call = require(player, args);
                if (!call.active) throw new Refused("call_gone");
                call.speaker.control(player, args);
                yield new JsonObject();
            }
            case "call_say" -> {
                Call call = require(player, args);
                String text = TextRules.clean(SocialServer.string(args, "text"), TextRules.MESSAGE);
                SocialBots.Bot bot = SocialBots.get(call.other(player.getUuid()));
                if (!call.active || bot == null) throw new Refused("call_gone");
                if (text.isEmpty()) throw new Refused("empty");
                SocialBots.safely(() -> bot.onCallText(player, text));
                yield new JsonObject();
            }
            case "call_end" -> {
                Call call = require(player, args);
                String reason = call.active ? "hangup" : player.getUuid().equals(call.caller) ? "cancelled" : "declined";
                end(player.getServer(), call, reason, player.getUuid());
                yield new JsonObject();
            }
            default -> throw new Refused("unknown_action");
        };
    }

    private static JsonObject call(ServerPlayerEntity player, SocialData data, JsonObject args) {
        UUID to = SocialServer.uuid(args, "to");
        if (to.equals(player.getUuid())) {
            throw new Refused("self");
        }
        if (!data.names.containsKey(to)) {
            throw new Refused("unknown_player");
        }
        if (!allowed(player)) {
            throw new Refused("calls_off");
        }
        if (calls.containsKey(player.getUuid())) {
            throw new Refused("in_call");
        }
        boolean video = args.has("video") && args.get("video").getAsBoolean();
        SocialBots.Bot bot = SocialBots.get(to);
        if (bot != null) {
            if (calls.containsKey(to)) {
                throw new Refused("call_busy");
            }
            JsonObject out = placed(start(player.getUuid(), to, video));
            describe(player.getServer(), out, bot);
            SocialBots.safely(() -> bot.onCall(player, video));
            return out;
        }
        ServerPlayerEntity callee = player.getServer().getPlayerManager().getPlayer(to);
        return placed(ring(player.getServer(), player.getUuid(), player.getGameProfile().getName(), callee, video));
    }

    /** Rings {@code callee}'s phone for {@code caller}, a player or a {@link SocialBots.Bot}. */
    static Call ring(MinecraftServer server, UUID caller, String name, @Nullable ServerPlayerEntity callee, boolean video) {
        if (callee != null && !allowed(callee)) {
            throw new Refused("calls_off");
        }
        if (calls.containsKey(caller)) {
            throw new Refused("in_call");
        }
        if (callee == null || !ServerPlayNetworking.canSend(callee, SocialPayloads.CallAudio.ID)) {
            throw new Refused("call_offline");
        }
        if (!callee.getInventory().contains(stack -> stack.isOf(PhoneItems.PHONE))) {
            throw new Refused("call_no_phone");
        }
        if (calls.containsKey(callee.getUuid())) {
            throw new Refused("call_busy");
        }
        Call call = start(caller, callee.getUuid(), video);
        JsonObject event = new JsonObject();
        event.addProperty("id", call.id);
        event.addProperty("from", caller.toString());
        event.addProperty("name", name);
        event.addProperty("video", video);
        describe(server, event, SocialBots.get(caller));
        SocialServer.sendEvent(callee, "call_incoming", event);
        return call;
    }

    private static Call start(UUID caller, UUID callee, boolean video) {
        Call call = new Call(nextId++, caller, callee, video);
        calls.put(caller, call);
        calls.put(callee, call);
        return call;
    }

    /** Tells the phone the other end is not a player, and which entity to show on video. */
    private static void describe(MinecraftServer server, JsonObject json, @Nullable SocialBots.Bot bot) {
        if (bot != null) {
            json.addProperty("bot", bot.entityId(server));
        }
    }

    private static JsonObject placed(Call call) {
        JsonObject out = new JsonObject();
        out.addProperty("id", call.id);
        out.addProperty("ringSeconds", RING_TICKS / 20);
        return out;
    }

    /** The callee's phone says it is ringing, and with which tune (none when silent). */
    private static JsonObject ringing(ServerPlayerEntity player, JsonObject args) {
        Call call = require(player, args);
        if (!call.active && player.getUuid().equals(call.callee)) {
            call.ringtone = Ringtones.get(SocialServer.string(args, "ringtone"));
            call.ringTicks = 0;
            tell(player.getServer(), call.caller, "call_ringing", call, null);
        }
        return new JsonObject();
    }

    private static JsonObject answer(ServerPlayerEntity player, JsonObject args) {
        Call call = require(player, args);
        if (!player.getUuid().equals(call.callee)) {
            throw new Refused("bad_request");
        }
        if (!call.active) {
            call.active = true;
            tell(player.getServer(), call.caller, "call_active", call, null);
            SocialBots.Bot bot = SocialBots.get(call.caller);
            if (bot != null) {
                SocialBots.safely(() -> bot.onCallAnswered(player));
            }
        }
        JsonObject out = new JsonObject();
        out.addProperty("id", call.id);
        return out;
    }

    // ---- calls with someone who is not a player (see SocialBots) ----

    /** {@code bot} picks up. */
    static void answer(MinecraftServer server, UUID bot) {
        Call call = calls.get(bot);
        ServerPlayerEntity player = call == null ? null : server.getPlayerManager().getPlayer(call.caller);
        if (player == null || call.active) {
            return;
        }
        call.active = true;
        tell(server, call.caller, "call_active", call, null);
        SocialBots.safely(() -> SocialBots.get(bot).onCallAnswered(player));
    }

    static void hangUp(MinecraftServer server, UUID bot) {
        Call call = calls.get(bot);
        if (call != null) {
            end(server, call, call.active ? "hangup" : bot.equals(call.caller) ? "cancelled" : "declined", bot);
        }
    }

    @Nullable
    static UUID talkingTo(UUID bot) {
        Call call = calls.get(bot);
        return call != null && call.active ? call.other(bot) : null;
    }

    static boolean say(MinecraftServer server, UUID bot, String text) {
        Call call = calls.get(bot);
        ServerPlayerEntity player = call == null || !call.active ? null : server.getPlayerManager().getPlayer(call.other(bot));
        if (player == null || text.isEmpty()) {
            return false;
        }
        JsonObject event = new JsonObject();
        event.addProperty("id", call.id);
        event.addProperty("text", text);
        SocialServer.sendEvent(player, "call_say", event);
        return true;
    }

    /** Their entity may load, unload or change worlds during the call: keep the phone's picture on it. */
    private static void follow(MinecraftServer server, Call call) {
        SocialBots.Bot bot = SocialBots.get(call.caller);
        if (bot == null) {
            bot = SocialBots.get(call.callee);
        }
        if (bot != null) {
            ServerPlayerEntity player = server.getPlayerManager().getPlayer(call.other(bot.id()));
            if (player != null) {
                JsonObject event = new JsonObject();
                event.addProperty("id", call.id);
                describe(server, event, bot);
                SocialServer.sendEvent(player, "call_bot", event);
            }
        }
    }

    private static Call require(ServerPlayerEntity player, JsonObject args) {
        Call call = calls.get(player.getUuid());
        if (call == null || !args.has("id") || args.get("id").getAsLong() != call.id) {
            throw new Refused("call_gone");
        }
        return call;
    }

    /** Ends {@code call}, telling whoever did not end it ({@code by} null: tell both). */
    private static void end(MinecraftServer server, Call call, String reason, @Nullable UUID by) {
        call.speaker.stop(server);
        calls.remove(call.caller, call);
        calls.remove(call.callee, call);
        for (UUID player : Set.of(call.caller, call.callee)) {
            if (!player.equals(by)) {
                tell(server, player, "call_end", call, reason);
            }
            SocialBots.Bot bot = SocialBots.get(player);
            if (bot != null) {
                SocialBots.safely(() -> bot.onCallEnded(call.other(player), reason));
            }
        }
    }

    private static void tell(MinecraftServer server, UUID to, String type, Call call, @Nullable String reason) {
        ServerPlayerEntity player = server.getPlayerManager().getPlayer(to);
        if (player != null) {
            JsonObject event = new JsonObject();
            event.addProperty("id", call.id);
            if (reason != null) {
                event.addProperty("reason", reason);
            }
            SocialServer.sendEvent(player, type, event);
        }
    }

    static void left(ServerPlayerEntity player) {
        Call call = calls.get(player.getUuid());
        if (call != null) {
            end(player.getServer(), call, "left", player.getUuid());
        }
        audioCount.remove(player.getUuid());
        videoCount.remove(player.getUuid());
    }

    private static void tick(MinecraftServer server) {
        long now = System.currentTimeMillis() / 1000;
        if (now != second) {
            second = now;
            audioCount.clear();
            videoCount.clear();
        }
        if (calls.isEmpty()) {
            return;
        }
        for (Call call : new LinkedHashSet<>(calls.values())) {
            if (call.active) {
                call.speaker.tick(server);
                if (server.getTicks() % 20 == 0) {
                    follow(server, call);
                }
                continue;
            }
            if (++call.ringTicks > RING_TICKS) {
                end(server, call, "missed", null);
                continue;
            }
            // The players around a ringing phone hear it too (its owner hears it on their phone).
            ServerPlayerEntity callee = server.getPlayerManager().getPlayer(call.callee);
            if (callee != null && call.ringtone != null) {
                Ringtones.notesAt(call.ringtone, call.ringTicks, note -> callee.getServerWorld().playSound(callee,
                        callee.getX(), callee.getY() + 1, callee.getZ(), note.sound().value(), SoundCategory.PLAYERS, 0.8F, note.pitch()));
            }
        }
    }

    /** Passes a piece of sound to the other person on the call. */
    private static void audio(ServerPlayerEntity player, SocialPayloads.CallAudio payload,
                              @Nullable SocialPayloads.SpeakerVoice shared) {
        Call call = calls.get(player.getUuid());
        if (call == null || !call.active || (shared != null && shared.call() != call.id)) {
            return;
        }
        int[] count = audioCount.computeIfAbsent(player.getUuid(), k -> new int[1]);
        if (++count[0] > MAX_AUDIO_PER_SECOND) {
            return;
        }
        ServerPlayerEntity other = player.getServer().getPlayerManager().getPlayer(call.other(player.getUuid()));
        if (other != null) {
            ServerPlayNetworking.send(other, payload);
            if (shared != null) call.speaker.play(player, other, shared);
        }
    }

    /** Passes a frame of video to the other person on the call. */
    private static void video(ServerPlayerEntity player, SocialPayloads.CallVideo payload) {
        Call call = calls.get(player.getUuid());
        if (call == null || !call.active) {
            return;
        }
        int[] count = videoCount.computeIfAbsent(player.getUuid(), k -> new int[1]);
        if (++count[0] > MAX_VIDEO_PER_SECOND) {
            return;
        }
        ServerPlayerEntity other = player.getServer().getPlayerManager().getPlayer(call.other(player.getUuid()));
        if (other != null && ServerPlayNetworking.canSend(other, SocialPayloads.CallVideo.ID)) {
            ServerPlayNetworking.send(other, payload);
        }
    }
}
