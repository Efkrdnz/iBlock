package io.github.efkrdnz.spytech.server;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.efkrdnz.blocktech.server.TechData;
import io.github.efkrdnz.spytech.SpyTech;
import io.github.efkrdnz.spytech.item.SpyItems;
import io.github.efkrdnz.spytech.net.SpyPayloads;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.entity.Entity;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import org.jetbrains.annotations.Nullable;

/**
 * Answers GhostNet. Every request is checked here: what you can see, what you may hack, and
 * that you really bugged the phone you're using.
 */
public final class SpyServer {
    private static final Map<String, Long> COOLDOWNS = Map.of(
            "scan", 200L,
            "hack", 400L,
            "ring", 5_000L,
            "locate", 900L,
            "strike", 1_000L,
            "firewall", 500L);
    private static final Map<UUID, Map<String, Long>> lastAction = new HashMap<>();
    private static final Map<UUID, Long> lastPhoneScan = new HashMap<>();

    private SpyServer() {
    }

    public static void register() {
        ServerPlayNetworking.registerGlobalReceiver(SpyPayloads.Request.ID,
                (payload, context) -> handle(context.player(), payload));
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> lastAction.remove(handler.getPlayer().getUuid()));
    }

    private static void handle(ServerPlayerEntity player, SpyPayloads.Request request) {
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
            SpyTech.LOGGER.warn("Bad GhostNet request '{}' from {}", request.action(), player.getGameProfile().getName(), e);
            ok = false;
            result = new JsonObject();
            result.addProperty("error", "bad_request");
        }
        ServerPlayNetworking.send(player, new SpyPayloads.Response(request.requestId(), ok, result.toString()));
    }

    /** Does what a request from this player's phone asks, or throws {@link Refused}. Public for tests. */
    public static JsonObject dispatch(ServerPlayerEntity player, String action, JsonObject args) {
        cooldown(player, action);
        MinecraftServer server = player.getServer();
        // Everything but your own phone's defences needs a jailbroken phone.
        if (!action.equals("phone_scan") && !action.equals("log") && !Jailbreak.has(player)) {
            throw new Refused("no_jailbreak");
        }
        return switch (action) {
            case "scan" -> scan(player, string(args, "via"));
            case "hack" -> {
                Hacks.Job job = Hacks.start(player, args.get("kind").getAsString(), args.get("id").getAsString(),
                        args.get("action").getAsString(), string(args, "via"));
                JsonObject out = new JsonObject();
                out.addProperty("ticks", job.ticks());
                out.addProperty("firewall", job.firewall());
                yield out;
            }
            case "cancel" -> {
                Hacks.cancel(server, player.getUuid());
                yield new JsonObject();
            }
            case "bugs" -> bugs(player);
            case "access" -> accessList(player);
            case "eyes", "locate" -> {
                ServerPlayerEntity victim = bugged(player, args);
                JsonObject out = new JsonObject();
                out.addProperty("name", victim.getGameProfile().getName());
                out.addProperty("entity", victim.getId());
                out.addProperty("dim", victim.getWorld().getRegistryKey().getValue().toString());
                out.addProperty("x", victim.getX());
                out.addProperty("y", victim.getY());
                out.addProperty("z", victim.getZ());
                yield out;
            }
            case "ring" -> {
                Hacks.startRing(bugged(player, args));
                yield new JsonObject();
            }
            case "unbug" -> {
                UUID victim = UUID.fromString(args.get("id").getAsString());
                if (!SpyData.get(server).removeBug(player.getUuid(), victim)) {
                    throw new Refused("not_bugged");
                }
                yield new JsonObject();
            }
            case "phone_scan" -> phoneScan(player);
            case "satellite" -> Strikes.status(player);
            case "strike" -> {
                Strikes.Strike strike = Strikes.call(player, args.get("x").getAsInt(), args.get("z").getAsInt(),
                        args.get("radius").getAsInt());
                JsonObject out = new JsonObject();
                out.addProperty("ticks", strike.ticksLeft());
                out.addProperty("radius", strike.radius);
                yield out;
            }
            case "log" -> log(player);
            case "firewall" -> Firewall.start(player);
            case "firewall_answer" -> Firewall.answer(player, args);
            default -> throw new Refused("unknown_action");
        };
    }

    @Nullable
    private static String string(JsonObject args, String key) {
        return args.has(key) && !args.get(key).isJsonNull() ? args.get(key).getAsString() : null;
    }

    /** Everything that can be hacked within reach of the hacker, or of a camera they control. */
    private static JsonObject scan(ServerPlayerEntity player, @Nullable String via) {
        Targets.Origin origin = Targets.origin(player, via);
        if (origin == null) {
            throw new Refused("no_access");
        }
        MinecraftServer server = player.getServer();
        SpyConfig config = SpyConfig.get();
        double range = config.range;
        ServerWorld world = origin.world();
        JsonArray list = new JsonArray();
        if (config.hackPlayers) {
            for (ServerPlayerEntity other : world.getPlayers()) {
                if (other != player && !other.isSpectator()) {
                    add(list, player, origin, Targets.find(server, Targets.PLAYER, other.getUuidAsString()), range);
                }
            }
        }
        TechData tech = TechData.get(server);
        for (TechData.Type type : List.of(TechData.Type.CAMERA, TechData.Type.PRINTER)) {
            String kind = type == TechData.Type.CAMERA ? Targets.CAMERA : Targets.PRINTER;
            for (TechData.Device device : tech.in(world.getRegistryKey(), type)) {
                if (device.id().equals(via) || device.pos.getSquaredDistance(origin.point()) > (range + 1) * (range + 1)) {
                    continue;
                }
                add(list, player, origin, Targets.find(server, kind, device.id()), range);
            }
        }
        if (config.hackDoors) {
            for (BlockPos door : Doors.near(world, origin.point(), range)) {
                add(list, player, origin, Targets.find(server, Targets.DOOR, Doors.id(world, door)), range);
            }
        }
        Box area = new Box(origin.point(), origin.point()).expand(range);
        for (Entity entity : world.getOtherEntities(null, area, e -> tech.petCams.containsKey(e.getUuid()))) {
            add(list, player, origin, Targets.find(server, Targets.MINEPRO, "pet|" + entity.getUuid()), range);
        }
        JsonObject out = new JsonObject();
        out.add("targets", list);
        out.addProperty("range", range);
        out.addProperty("chip", SpyItems.carries(player, SpyItems.GHOSTNET_CHIP));
        Hacks.Job job = Hacks.job(player.getUuid());
        if (job != null) {
            out.addProperty("job", job.target());
        }
        return out;
    }

    private static void add(JsonArray list, ServerPlayerEntity player, Targets.Origin origin, @Nullable Targets.Target target, double range) {
        if (target == null || !Targets.inRange(origin, target, range)) {
            return;
        }
        JsonObject json = Targets.describe(player, target);
        json.addProperty("sight", Targets.inSight(origin, target));
        list.add(json);
    }

    /** The phones this player has bugged, and whether each is online. */
    private static JsonObject bugs(ServerPlayerEntity player) {
        MinecraftServer server = player.getServer();
        TechData tech = TechData.get(server);
        JsonArray list = new JsonArray();
        for (UUID victim : SpyData.get(server).bugs.getOrDefault(player.getUuid(), java.util.Set.of())) {
            ServerPlayerEntity online = SpyServer.player(server, victim);
            JsonObject entry = new JsonObject();
            entry.addProperty("id", victim.toString());
            entry.addProperty("name", online != null ? online.getGameProfile().getName() : tech.ownerName(victim));
            entry.addProperty("online", online != null);
            if (online != null) {
                entry.addProperty("dim", online.getWorld().getRegistryKey().getValue().toString());
                entry.addProperty("distance", online.getWorld() == player.getWorld() ? (int) online.distanceTo(player) : -1);
            }
            list.add(entry);
        }
        JsonObject out = new JsonObject();
        out.add("bugs", list);
        return out;
    }

    /** Cameras this player hijacked and MinePros they tapped, while access lasts. */
    private static JsonObject accessList(ServerPlayerEntity player) {
        JsonArray list = new JsonArray();
        Hacks.accessOf(player.getUuid()).forEach((id, seconds) -> {
            Targets.Target target = id.startsWith("pet|")
                    ? Targets.find(player.getServer(), Targets.MINEPRO, id)
                    : Targets.find(player.getServer(), Targets.CAMERA, id);
            if (target != null) {
                list.add(Targets.describe(player, target));
            }
        });
        JsonObject out = new JsonObject();
        out.add("devices", list);
        return out;
    }

    /** The bugged player this request names: online, and really bugged by this player. */
    private static ServerPlayerEntity bugged(ServerPlayerEntity player, JsonObject args) {
        UUID victim = UUID.fromString(args.get("id").getAsString());
        if (!SpyData.get(player.getServer()).bugged(player.getUuid(), victim)) {
            throw new Refused("not_bugged");
        }
        ServerPlayerEntity online = SpyServer.player(player.getServer(), victim);
        if (online == null) {
            throw new Refused("offline");
        }
        return online;
    }

    /**
     * The phone's virus scan: removes every bug in this player's phone. With a Firewall Chip it
     * also says whose bugs they were. Whoever planted one is told it was found.
     */
    private static JsonObject phoneScan(ServerPlayerEntity player) {
        long now = System.currentTimeMillis();
        Long last = lastPhoneScan.get(player.getUuid());
        long wait = (long) (SpyConfig.get().scanCooldownSeconds * 1000);
        if (last != null && now - last < wait) {
            throw new Refused("scan_wait");
        }
        lastPhoneScan.put(player.getUuid(), now);
        MinecraftServer server = player.getServer();
        SpyData data = SpyData.get(server);
        TechData tech = TechData.get(server);
        boolean firewall = SpyItems.carries(player, SpyItems.FIREWALL_CHIP);
        JsonArray by = new JsonArray();
        for (UUID hacker : data.buggedBy(player.getUuid())) {
            data.removeBug(hacker, player.getUuid());
            String name = tech.ownerName(hacker);
            by.add(firewall ? name : "");
            data.log(player.getUuid(), new SpyData.LogEntry(now, "bug_removed", firewall ? name : "", ""));
            JsonObject lost = new JsonObject();
            lost.addProperty("name", player.getGameProfile().getName());
            Hacks.send(SpyServer.player(server, hacker), "bug_lost", lost);
        }
        JsonObject out = new JsonObject();
        out.addProperty("removed", by.size());
        out.add("by", by);
        return out;
    }

    private static JsonObject log(ServerPlayerEntity player) {
        JsonArray list = new JsonArray();
        for (SpyData.LogEntry entry : SpyData.get(player.getServer()).log(player.getUuid())) {
            JsonObject json = new JsonObject();
            json.addProperty("time", entry.time());
            json.addProperty("kind", entry.kind());
            json.addProperty("who", entry.who());
            json.addProperty("what", entry.what());
            list.add(json);
        }
        JsonObject out = new JsonObject();
        out.add("log", list);
        out.addProperty("firewall", SpyItems.carries(player, SpyItems.FIREWALL_CHIP));
        return out;
    }

    /** Players the tests made up: they aren't in the server's player list. */
    private static final Map<UUID, ServerPlayerEntity> testPlayers = new HashMap<>();

    /** The online player with this id, or null. */
    @Nullable
    public static ServerPlayerEntity player(MinecraftServer server, UUID id) {
        ServerPlayerEntity player = server.getPlayerManager().getPlayer(id);
        return player != null ? player : testPlayers.get(id);
    }

    /** For tests: treats this made-up player as online. */
    public static void addTestPlayer(ServerPlayerEntity player) {
        testPlayers.put(player.getUuid(), player);
    }

    public static void removeTestPlayer(ServerPlayerEntity player) {
        testPlayers.remove(player.getUuid());
    }

    /** Forgets when a player last did things, so the next request isn't refused as too quick. For tests. */
    public static void forgetCooldowns(UUID player) {
        lastAction.remove(player);
        lastPhoneScan.remove(player);
    }

    private static void cooldown(ServerPlayerEntity player, String action) {
        Long wait = COOLDOWNS.get(action);
        if (wait == null) {
            return;
        }
        long now = System.currentTimeMillis();
        Map<String, Long> times = lastAction.computeIfAbsent(player.getUuid(), k -> new HashMap<>());
        Long last = times.get(action);
        if (last != null && now - last < wait) {
            throw new Refused("slow_down");
        }
        times.put(action, now);
    }

    /** A request the server says no to; the message is a short key the app translates. */
    public static final class Refused extends RuntimeException {
        public Refused(String key) {
            super(key, null, false, false);
        }
    }
}
