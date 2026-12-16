package io.github.efkrdnz.spytech.server;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import io.github.efkrdnz.blocktech.block.PrinterBlockEntity;
import io.github.efkrdnz.blocktech.server.Printing;
import io.github.efkrdnz.spytech.item.SpyItems;
import io.github.efkrdnz.spytech.net.SpyPayloads;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import org.jetbrains.annotations.Nullable;

/**
 * Hacks in progress and what they leave behind. A hack takes a few seconds and holds only
 * while the hacker keeps a GhostNet Chip, stays in range and keeps the target in sight. Bugs
 * are kept with the world ({@link SpyData}); hijacked cameras, tapped MinePros and jams wear
 * off after a few minutes and are forgotten when the server stops.
 */
public final class Hacks {
    /** Hacks being run, by hacker. One at a time each. */
    private static final Map<UUID, Job> jobs = new HashMap<>();
    /** Cameras and MinePros a player may use for now: hacker → target id → until (ms). */
    private static final Map<UUID, Map<String, Long>> access = new HashMap<>();
    /** Jammed cameras: device id → until (ms). */
    private static final Map<String, Long> jams = new HashMap<>();
    /** Phones ringing: player → ticks left. */
    private static final Map<UUID, Integer> ringing = new HashMap<>();
    private static boolean jamsChanged;

    /** A hack that is running. */
    public record Job(UUID hacker, String kind, String target, String action, @Nullable String via,
                      int started, int ticks, boolean firewall) {
        /** The same hack, started {@code ticks} later: how a held hack stands still. */
        Job later(int ticks) {
            return new Job(hacker, kind, target, action, via, started + ticks, this.ticks, firewall);
        }
    }

    private Hacks() {
    }

    public static void register() {
        ServerTickEvents.END_SERVER_TICK.register(Hacks::tick);
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            Job job = jobs.remove(handler.getPlayer().getUuid());
            if (job != null) {
                endIntrusion(server, job);
            }
        });
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> sendJams(handler.getPlayer()));
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            jobs.clear();
            access.clear();
            jams.clear();
            ringing.clear();
        });
    }

    /** What a hack needs: how long it takes, before any firewall. Null for an action that isn't a hack. */
    @Nullable
    static Double seconds(String kind, String action) {
        SpyConfig config = SpyConfig.get();
        return switch (kind + "/" + action) {
            case "player/bug" -> config.bugSeconds;
            case "camera/hijack", "minepro/tap" -> config.hijackSeconds;
            case "camera/jam" -> config.jamSeconds;
            case "printer/junk", "printer/storm" -> config.junkSeconds;
            case "player/overload", "camera/overload", "printer/overload", "minepro/overload" -> config.overloadSeconds;
            case "door/open", "door/close" -> config.doorSeconds;
            case "door/lock" -> config.lockSeconds;
            case "door/unlock" -> config.doorSeconds;
            default -> null;
        };
    }

    /** Starts a hack, replacing any the hacker was running. Returns how many ticks it takes. */
    public static Job start(ServerPlayerEntity hacker, String kind, String id, String action, @Nullable String via) {
        MinecraftServer server = hacker.getServer();
        SpyConfig config = SpyConfig.get();
        Double seconds = seconds(kind, action);
        if (seconds == null) {
            throw new SpyServer.Refused("bad_request");
        }
        if (!Jailbreak.has(hacker)) {
            throw new SpyServer.Refused("no_jailbreak");
        }
        if (!SpyItems.carries(hacker, SpyItems.GHOSTNET_CHIP)) {
            throw new SpyServer.Refused("no_chip");
        }
        if (kind.equals(Targets.PLAYER) && !config.hackPlayers) {
            throw new SpyServer.Refused("players_off");
        }
        if (action.equals("overload") && (!config.selfDestruct || (kind.equals(Targets.PLAYER) && !config.overloadPhones))) {
            throw new SpyServer.Refused("sabotage_off");
        }
        if (action.equals("overload") && Sabotage.armed(id)) {
            throw new SpyServer.Refused("already_armed");
        }
        if (kind.equals(Targets.DOOR) && !config.hackDoors) {
            throw new SpyServer.Refused("doors_off");
        }
        if (action.equals("storm") && Sabotage.storming(id)) {
            throw new SpyServer.Refused("already_storming");
        }
        Targets.Target target = Targets.find(server, kind, id);
        if (target == null) {
            throw new SpyServer.Refused("not_found");
        }
        if (target.owner().equals(hacker.getUuid())) {
            throw new SpyServer.Refused("yours");
        }
        if (kind.equals(Targets.PLAYER) && Firewall.lockedOut(target.owner())) {
            throw new SpyServer.Refused("firewall_lockout");
        }
        Targets.Origin origin = Targets.origin(hacker, via);
        if (origin == null) {
            throw new SpyServer.Refused("no_access");
        }
        if (!Targets.inRange(origin, target, config.range)) {
            throw new SpyServer.Refused("too_far");
        }
        if (!Targets.inSight(origin, target)) {
            throw new SpyServer.Refused("no_sight");
        }
        boolean bugged = kind.equals(Targets.PLAYER) && SpyData.get(server).bugged(hacker.getUuid(), target.owner());
        if (action.equals("bug") && bugged) {
            throw new SpyServer.Refused("already_bugged");
        }
        // Only a phone you're already inside can be overloaded.
        if (kind.equals(Targets.PLAYER) && action.equals("overload") && !bugged) {
            throw new SpyServer.Refused("not_bugged");
        }
        boolean firewall = Targets.firewalled(server, target);
        int ticks = config.ticks(seconds * (firewall ? config.firewallSlowdown : 1));
        Job old = jobs.remove(hacker.getUuid());
        if (old != null) {
            endIntrusion(server, old);
        }
        Job job = new Job(hacker.getUuid(), kind, id, action, via, server.getTicks(), ticks, firewall);
        jobs.put(hacker.getUuid(), job);

        JsonObject started = new JsonObject();
        started.addProperty("kind", kind);
        started.addProperty("id", id);
        started.addProperty("action", action);
        started.addProperty("ticks", ticks);
        started.addProperty("firewall", firewall);
        started.addProperty("via", via != null);
        send(hacker, "hack_start", started);
        showAim(hacker, job, target);
        if (kind.equals(Targets.PLAYER)) {
            // The phone notices something is wrong; with a firewall it also sees who.
            ServerPlayerEntity victim = SpyServer.player(server, target.owner());
            String who = firewall ? hacker.getGameProfile().getName() : "";
            JsonObject warning = new JsonObject();
            warning.addProperty("who", who);
            warning.addProperty("ticks", ticks);
            warning.addProperty("firewall", firewall);
            send(victim, "intrusion", warning);
            SpyData.get(server).log(target.owner(), new SpyData.LogEntry(System.currentTimeMillis(), "intrusion", who, ""));
        }
        return job;
    }

    @Nullable
    public static Job job(UUID hacker) {
        return jobs.get(hacker);
    }

    /** The hack running on this player's phone, if any. */
    @Nullable
    public static Job jobOn(String player) {
        for (Job job : jobs.values()) {
            if (job.kind().equals(Targets.PLAYER) && job.target().equals(player)) {
                return job;
            }
        }
        return null;
    }

    /** The target's firewall won: the hacker is thrown out. */
    static void block(MinecraftServer server, Job job) {
        if (jobs.remove(job.hacker()) != null) {
            fail(server, job, "firewall");
        }
    }

    /** The target's firewall lost: the hack goes through on the next tick. */
    static void rush(MinecraftServer server, Job job) {
        if (jobs.containsKey(job.hacker())) {
            jobs.put(job.hacker(), new Job(job.hacker(), job.kind(), job.target(), job.action(), job.via(),
                    server.getTicks() - job.ticks(), job.ticks(), job.firewall()));
        }
    }

    public static void cancel(MinecraftServer server, UUID hacker) {
        Job job = jobs.remove(hacker);
        if (job != null) {
            endIntrusion(server, job);
        }
    }

    private static void tick(MinecraftServer server) {
        int now = server.getTicks();
        if (!jobs.isEmpty()) {
            Iterator<Job> it = new ArrayList<>(jobs.values()).iterator();
            while (it.hasNext()) {
                Job job = it.next();
                String problem = check(server, job, (now - job.started()) % 4 == 0);
                if (problem != null) {
                    jobs.remove(job.hacker());
                    fail(server, job, problem);
                } else if (Firewall.holds(job.hacker())) {
                    jobs.put(job.hacker(), job.later(1));
                } else if (now - job.started() >= job.ticks()) {
                    jobs.remove(job.hacker());
                    hideAim(server, job);
                    finish(server, job);
                } else if ((now - job.started()) % AIM_EVERY == 0) {
                    ServerPlayerEntity hacker = SpyServer.player(server, job.hacker());
                    Targets.Target target = Targets.find(server, job.kind(), job.target());
                    if (hacker != null && target != null) {
                        showAim(hacker, job, target);
                    }
                }
            }
        }
        if (!ringing.isEmpty()) {
            ring(server);
        }
        if (now % 20 == 0) {
            long ms = System.currentTimeMillis();
            access.values().forEach(map -> map.values().removeIf(until -> until <= ms));
            access.values().removeIf(Map::isEmpty);
            if (jams.values().removeIf(until -> until <= ms)) {
                jamsChanged = true;
            }
            if (jamsChanged) {
                jamsChanged = false;
                server.getPlayerManager().getPlayerList().forEach(Hacks::sendJams);
            }
        }
    }

    /** Why this hack can't go on, or null while it can. Checks sight only when asked: it costs more. */
    @Nullable
    private static String check(MinecraftServer server, Job job, boolean sight) {
        ServerPlayerEntity hacker = SpyServer.player(server, job.hacker());
        if (hacker == null || !hacker.isAlive()) {
            return "lost";
        }
        if (!SpyItems.carries(hacker, SpyItems.GHOSTNET_CHIP)) {
            return "no_chip";
        }
        Targets.Target target = Targets.find(server, job.kind(), job.target());
        if (target == null) {
            return "lost";
        }
        Targets.Origin origin = Targets.origin(hacker, job.via());
        if (origin == null) {
            return "no_access";
        }
        // A little slack, so standing at the edge doesn't cut every hack.
        if (!Targets.inRange(origin, target, SpyConfig.get().range + 2)) {
            return "too_far";
        }
        if (sight && !Targets.inSight(origin, target)) {
            return "no_sight";
        }
        return null;
    }

    private static void fail(MinecraftServer server, Job job, String reason) {
        JsonObject failed = new JsonObject();
        failed.addProperty("id", job.target());
        failed.addProperty("reason", reason);
        send(SpyServer.player(server, job.hacker()), "hack_failed", failed);
        endIntrusion(server, job);
    }

    /** How often (ticks) players nearby are told where a hacker points their phone. */
    private static final int AIM_EVERY = 10;
    /** How far away a hacker can be seen pointing their phone. */
    private static final double AIM_SEEN = 64;

    /**
     * Tells players nearby that {@code hacker} is pointing their phone at the target, so they
     * see the arm and the data stream. Not when the hack goes through a hijacked camera.
     */
    private static void showAim(ServerPlayerEntity hacker, Job job, Targets.Target target) {
        if (job.via() != null || target.world() != hacker.getServerWorld()) {
            return;
        }
        JsonObject aim = new JsonObject();
        aim.addProperty("e", hacker.getId());
        aim.addProperty("x", target.point().x);
        aim.addProperty("y", target.point().y);
        aim.addProperty("z", target.point().z);
        for (ServerPlayerEntity other : hacker.getServerWorld().getPlayers()) {
            if (other != hacker && other.squaredDistanceTo(hacker) < AIM_SEEN * AIM_SEEN) {
                send(other, "aim", aim);
            }
        }
    }

    private static void hideAim(MinecraftServer server, Job job) {
        ServerPlayerEntity hacker = SpyServer.player(server, job.hacker());
        if (hacker == null || job.via() != null) {
            return;
        }
        JsonObject end = new JsonObject();
        end.addProperty("e", hacker.getId());
        for (ServerPlayerEntity other : hacker.getServerWorld().getPlayers()) {
            if (other != hacker && other.squaredDistanceTo(hacker) < AIM_SEEN * AIM_SEEN * 2) {
                send(other, "aim_end", end);
            }
        }
    }

    private static void endIntrusion(MinecraftServer server, Job job) {
        hideAim(server, job);
        if (job.kind().equals(Targets.PLAYER)) {
            send(SpyServer.player(server, UUID.fromString(job.target())), "intrusion_end", new JsonObject());
        }
    }

    private static void finish(MinecraftServer server, Job job) {
        ServerPlayerEntity hacker = SpyServer.player(server, job.hacker());
        Targets.Target target = Targets.find(server, job.kind(), job.target());
        if (hacker == null || target == null) {
            return;
        }
        SpyData data = SpyData.get(server);
        String hackerName = hacker.getGameProfile().getName();
        JsonObject done = new JsonObject();
        done.addProperty("id", job.target());
        done.addProperty("kind", job.kind());
        done.addProperty("action", job.action());
        switch (job.kind() + "/" + job.action()) {
            case "player/bug" -> data.addBug(job.hacker(), target.owner());
            case "camera/hijack", "minepro/tap" -> {
                grant(job.hacker(), job.target());
                logDevice(server, target, job.kind().equals(Targets.CAMERA) ? "hijacked" : "tapped");
            }
            case "camera/jam" -> {
                jam(job.target());
                logDevice(server, target, "jammed");
            }
            case "printer/junk" -> {
                if (!junk(target)) {
                    fail(server, job, "no_paper");
                    return;
                }
                logDevice(server, target, "junk");
            }
            case "printer/storm" -> {
                Sabotage.storm(target);
                logDevice(server, target, "storm");
            }
            case "player/overload", "camera/overload", "printer/overload", "minepro/overload" -> Sabotage.arm(server, target, job.hacker());
            case "door/open", "door/close" -> Doors.set(target, job.action().equals("open"));
            case "door/lock" -> Doors.lock(target, SpyConfig.get().lockMinutes);
            case "door/unlock" -> Doors.unlock(job.target());
            default -> {
                return;
            }
        }
        // The target as it is now (access granted), so the phone can open a feed straight away.
        done.add("target", Targets.describe(hacker, target));
        send(hacker, "hack_done", done);
        endIntrusion(server, job);
        if (hacker.getServerWorld() == target.world()) {
            target.world().playSound(null, hacker.getBlockPos(), SoundEvents.BLOCK_NOTE_BLOCK_BIT.value(),
                    SoundCategory.PLAYERS, 0.4f, 1.6f);
        }
        io.github.efkrdnz.spytech.SpyTech.LOGGER.debug("{} hacked {} {} ({})", hackerName, job.kind(), job.target(), job.action());
    }

    /** Tells a device's owner it was hacked, and writes it in their log. They don't learn who. */
    static void logDevice(MinecraftServer server, Targets.Target target, String what) {
        SpyData.get(server).log(target.owner(), new SpyData.LogEntry(System.currentTimeMillis(), target.kind(), "",
                what + "|" + target.name()));
        JsonObject body = new JsonObject();
        body.addProperty("kind", target.kind());
        body.addProperty("name", target.name());
        body.addProperty("what", what);
        send(SpyServer.player(server, target.owner()), "device_hacked", body);
    }

    public static void grant(UUID hacker, String target) {
        long until = System.currentTimeMillis() + (long) (SpyConfig.get().accessMinutes * 60_000);
        access.computeIfAbsent(hacker, k -> new HashMap<>()).put(target, until);
    }

    public static void jam(String camera) {
        jams.put(camera, System.currentTimeMillis() + (long) (SpyConfig.get().jamMinutes * 60_000));
        jamsChanged = true;
    }

    public static boolean hasAccess(UUID hacker, String target) {
        return accessSeconds(hacker, target) > 0;
    }

    /** Seconds left on a hijack or tap, or 0. */
    public static int accessSeconds(UUID hacker, String target) {
        Map<String, Long> map = access.get(hacker);
        Long until = map == null ? null : map.get(target);
        return until == null ? 0 : (int) Math.max(0, Math.ceil((until - System.currentTimeMillis()) / 1000.0));
    }

    /** What this player has hijacked or tapped and may still use: target id → seconds left. */
    public static Map<String, Integer> accessOf(UUID hacker) {
        Map<String, Integer> out = new HashMap<>();
        Map<String, Long> map = access.get(hacker);
        if (map != null) {
            map.keySet().forEach(id -> {
                int left = accessSeconds(hacker, id);
                if (left > 0) {
                    out.put(id, left);
                }
            });
        }
        return out;
    }

    public static boolean jammed(String camera) {
        return jamSeconds(camera) > 0;
    }

    public static int jamSeconds(String camera) {
        Long until = jams.get(camera);
        return until == null ? 0 : (int) Math.max(0, Math.ceil((until - System.currentTimeMillis()) / 1000.0));
    }

    private static void sendJams(ServerPlayerEntity player) {
        JsonArray ids = new JsonArray();
        long now = System.currentTimeMillis();
        jams.forEach((id, until) -> {
            if (until > now) {
                ids.add(id);
            }
        });
        JsonObject body = new JsonObject();
        body.add("ids", ids);
        send(player, "jams", body);
    }

    /** Makes a bugged phone ring out loud for three seconds, for everyone nearby to hear. */
    public static void startRing(ServerPlayerEntity victim) {
        ringing.put(victim.getUuid(), 60);
        send(victim, "ring", new JsonObject());
    }

    private static void ring(MinecraftServer server) {
        Iterator<Map.Entry<UUID, Integer>> it = ringing.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, Integer> entry = it.next();
            int left = entry.getValue();
            ServerPlayerEntity victim = SpyServer.player(server, entry.getKey());
            if (victim == null || left <= 0) {
                it.remove();
                continue;
            }
            entry.setValue(left - 1);
            int step = 60 - left;
            // Two quick tones, a pause, again: like a phone.
            if (step % 20 == 0 || step % 20 == 4) {
                victim.getServerWorld().playSound(null, victim.getX(), victim.getEyeY(), victim.getZ(),
                        SoundEvents.BLOCK_NOTE_BLOCK_BELL.value(), SoundCategory.PLAYERS, 1.2f, step % 20 == 0 ? 1.4f : 1.2f);
            }
        }
    }

    /** Prints one page of junk: static with HACKED across it. False when the printer is empty. */
    static boolean junk(Targets.Target target) {
        if (!(target.world().getBlockEntity(target.block()) instanceof PrinterBlockEntity printer) || !printer.use(1)) {
            return false;
        }
        ServerWorld world = target.world();
        List<net.minecraft.item.ItemStack> maps = Printing.makeMaps(world, new byte[][]{JunkPage.make(world.random)}, 1, 1);
        maps.forEach(map -> map.set(net.minecraft.component.DataComponentTypes.ITEM_NAME,
                net.minecraft.text.Text.translatable("item.spytech.junk_page")));
        Printing.eject(world, target.block(), Printing.facing(world, target.block()), maps);
        world.playSound(null, target.block(), SoundEvents.UI_CARTOGRAPHY_TABLE_TAKE_RESULT, SoundCategory.BLOCKS, 1f, 0.7f);
        return true;
    }

    static void send(@Nullable ServerPlayerEntity player, String type, JsonObject body) {
        if (player != null && ServerPlayNetworking.canSend(player, SpyPayloads.Event.ID)) {
            ServerPlayNetworking.send(player, new SpyPayloads.Event(type, body.toString()));
        }
    }

    /** For tests: forgets every hack, hijack and jam. */
    public static void reset() {
        jobs.clear();
        access.clear();
        jams.clear();
        ringing.clear();
        Sabotage.reset();
        Firewall.reset();
    }
}
