package io.github.efkrdnz.maidlink.server;

import com.github.tartaricacid.touhoulittlemaid.entity.chatbubble.implement.TextChatBubbleData;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.init.InitEntities;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.efkrdnz.maidlink.MaidLink;
import io.github.efkrdnz.maidlink.net.MaidPayloads;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.entity.Entity;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import org.jetbrains.annotations.Nullable;

/** Answers the MaidLink app. Every request is about one of the asking player's own maids. */
public final class MaidServer {
    /** Longest line shown over a maid's head. */
    public static final int MAX_SAY = 200;
    private static final Map<UUID, Map<String, Long>> lastAction = new HashMap<>();

    private MaidServer() {
    }

    public static void register() {
        ServerPlayNetworking.registerGlobalReceiver(MaidPayloads.Request.ID,
                (payload, context) -> handle(context.player(), payload));
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> lastAction.remove(handler.getPlayer().getUuid()));
        ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
            if (entity instanceof EntityMaid maid && maid.getServer() != null) {
                MaidData.get(maid.getServer()).forget(maid.getUuid());
            }
        });
        // Every five seconds, note down the maids of everyone online, for texting them later
        // from far away.
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (server.getTicks() % 100 == 37) {
                remember(server);
            }
        });
    }

    private static void handle(ServerPlayerEntity player, MaidPayloads.Request request) {
        JsonObject result;
        boolean ok = true;
        try {
            JsonObject args = request.json().isEmpty() ? new JsonObject() : JsonParser.parseString(request.json()).getAsJsonObject();
            result = dispatch(player, request.action(), args);
        } catch (Refused e) {
            ok = false;
            result = new JsonObject();
            result.addProperty("error", e.getMessage());
        } catch (RuntimeException e) {
            MaidLink.LOGGER.warn("MaidLink request {} failed", request.action(), e);
            ok = false;
            result = new JsonObject();
            result.addProperty("error", "server_error");
        }
        ServerPlayNetworking.send(player, new MaidPayloads.Response(request.requestId(), ok, result.toString()));
    }

    /** Does what a request from this player's phone asks, or throws {@link Refused}. Public for tests. */
    public static JsonObject dispatch(ServerPlayerEntity player, String action, JsonObject args) {
        cooldown(player, action);
        String language = args.has("lang") ? args.get("lang").getAsString() : "en_us";
        return switch (action) {
            case "maids" -> maids(player);
            case "context" -> context(player, uuid(args), language);
            case "say" -> say(player, uuid(args), args.get("text").getAsString());
            case "act" -> act(player, uuid(args), args.get("action").getAsString());
            default -> throw new Refused("unknown_action");
        };
    }

    /** The player's maids: the ones nearby first, then the ones last seen somewhere else. */
    static JsonObject maids(ServerPlayerEntity player) {
        MinecraftServer server = player.getServer();
        MaidData data = MaidData.get(server);
        JsonArray list = new JsonArray();
        Set<UUID> listed = new HashSet<>();
        for (EntityMaid maid : loadedMaids(server, player.getUuid())) {
            JsonObject snapshot = MaidContext.snapshot(maid, player, "en_us");
            data.saw(maid.getUuid(), player.getUuid(), maid.getName().getString(), snapshot);
            list.add(summary(snapshot, maid));
            listed.add(maid.getUuid());
        }
        for (MaidData.Seen seen : data.ownedBy(player.getUuid())) {
            if (listed.add(seen.maid)) {
                JsonObject snapshot = seen.snapshot.deepCopy();
                snapshot.addProperty("live", false);
                snapshot.addProperty("seenAt", seen.seenAt);
                list.add(summary(snapshot, null));
            }
        }
        JsonObject out = new JsonObject();
        out.add("maids", list);
        return out;
    }

    /** What the list shows: who she is, where, and the entity to point the camera at. */
    private static JsonObject summary(JsonObject snapshot, @Nullable EntityMaid maid) {
        JsonObject out = new JsonObject();
        for (String key : new String[]{"id", "name", "model", "live", "seenAt", "dim", "x", "y", "z", "task",
                "sitting", "home", "health", "maxHealth"}) {
            if (snapshot.has(key)) {
                out.add(key, snapshot.get(key));
            }
        }
        out.addProperty("entity", maid == null ? -1 : maid.getId());
        if (snapshot.has("owner")) {
            JsonObject owner = snapshot.getAsJsonObject("owner");
            if (owner.has("distance")) {
                out.add("distance", owner.get("distance"));
            }
        }
        return out;
    }

    static JsonObject context(ServerPlayerEntity player, UUID id, String language) {
        EntityMaid maid = find(player.getServer(), id);
        if (maid != null) {
            requireOwner(player, maid);
            JsonObject snapshot = MaidContext.snapshot(maid, player, language);
            MaidData.get(player.getServer()).saw(maid.getUuid(), player.getUuid(), maid.getName().getString(), snapshot);
            return snapshot;
        }
        MaidData.Seen seen = MaidData.get(player.getServer()).get(id);
        if (seen == null || !seen.owner.equals(player.getUuid())) {
            throw new Refused("no_maid");
        }
        JsonObject snapshot = seen.snapshot.deepCopy();
        snapshot.addProperty("live", false);
        snapshot.addProperty("seenAt", seen.seenAt);
        return snapshot;
    }

    /** Shows what she said over her head, for everyone near her to see. */
    static JsonObject say(ServerPlayerEntity player, UUID id, String text) {
        EntityMaid maid = find(player.getServer(), id);
        JsonObject out = new JsonObject();
        if (maid == null) {
            // She's far away: the words only reach the phone.
            out.addProperty("shown", false);
            return out;
        }
        requireOwner(player, maid);
        String line = text.strip();
        if (line.length() > MAX_SAY) {
            line = line.substring(0, MAX_SAY - 1) + "…";
        }
        if (!line.isEmpty()) {
            maid.getChatBubbleManager().addChatBubble(TextChatBubbleData.type2(Text.literal(line)));
        }
        out.addProperty("shown", !line.isEmpty());
        return out;
    }

    /** Things she can be asked to do over the phone. */
    static JsonObject act(ServerPlayerEntity player, UUID id, String action) {
        EntityMaid maid = find(player.getServer(), id);
        if (maid == null) {
            throw new Refused("too_far");
        }
        requireOwner(player, maid);
        switch (action) {
            case "sit" -> {
                maid.getNavigation().stop();
                maid.setInSittingPose(true);
            }
            case "stand" -> maid.setInSittingPose(false);
            default -> throw new Refused("unknown_action");
        }
        JsonObject out = new JsonObject();
        out.addProperty("sitting", maid.isMaidInSittingPose());
        return out;
    }

    private static void remember(MinecraftServer server) {
        MaidData data = MaidData.get(server);
        for (ServerPlayerEntity player : server.getPlayerManager().getPlayerList()) {
            for (EntityMaid maid : loadedMaids(server, player.getUuid())) {
                data.saw(maid.getUuid(), player.getUuid(), maid.getName().getString(), MaidContext.snapshot(maid, player, "en_us"));
            }
        }
    }

    /** This player's maids in loaded chunks, in every dimension. */
    public static List<EntityMaid> loadedMaids(MinecraftServer server, UUID owner) {
        List<EntityMaid> out = new java.util.ArrayList<>();
        for (ServerWorld world : server.getWorlds()) {
            out.addAll(world.getEntitiesByType(InitEntities.MAID, maid -> owner.equals(maid.getOwnerUuid()) && maid.isAlive()));
        }
        return out;
    }

    @Nullable
    public static EntityMaid find(MinecraftServer server, UUID id) {
        for (ServerWorld world : server.getWorlds()) {
            Entity entity = world.getEntity(id);
            if (entity instanceof EntityMaid maid && maid.isAlive()) {
                return maid;
            }
        }
        return null;
    }

    private static void requireOwner(ServerPlayerEntity player, EntityMaid maid) {
        if (!player.getUuid().equals(maid.getOwnerUuid())) {
            throw new Refused("not_yours");
        }
    }

    private static UUID uuid(JsonObject args) {
        try {
            return UUID.fromString(args.get("maid").getAsString());
        } catch (RuntimeException e) {
            throw new Refused("no_maid");
        }
    }

    private static void cooldown(ServerPlayerEntity player, String action) {
        long now = System.currentTimeMillis();
        Map<String, Long> times = lastAction.computeIfAbsent(player.getUuid(), k -> new HashMap<>());
        Long last = times.get(action);
        if (last != null && now - last < 150) {
            throw new Refused("slow_down");
        }
        times.put(action, now);
    }

    /** For tests: lets the same player ask again at once. */
    public static void forgetCooldowns() {
        lastAction.clear();
    }

    public static final class Refused extends RuntimeException {
        public Refused(String key) {
            super(key, null, false, false);
        }
    }
}
