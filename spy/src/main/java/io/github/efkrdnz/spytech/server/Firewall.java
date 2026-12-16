package io.github.efkrdnz.spytech.server;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import io.github.efkrdnz.spytech.firewall.FirewallGame;
import io.github.efkrdnz.spytech.firewall.stash.ArcadeGames;
import io.github.efkrdnz.spytech.item.SpyItems;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.math.random.Random;
import org.jetbrains.annotations.Nullable;

/**
 * Fighting back. Someone carrying a Firewall Chip whose phone is being hacked, or is
 * overheating, can take on the attack in a short mini-game. While they play, the hack (or the
 * countdown) is held. Win, and the hacker is thrown out and can't get back in for a while, or
 * the phone cools down. Lose, and the hack goes through at once, or the phone blows.
 *
 * <p>The phone only sends what the player did; the game is replayed here to decide.
 */
public final class Firewall {
    public static final String INTRUSION = "intrusion";
    public static final String OVERHEAT = "overheat";

    /** A fight in progress, by the defender. */
    public record Duel(UUID victim, String threat, UUID hacker, String game, long seed, int startedTick) {
    }

    private static final Map<UUID, Duel> duels = new HashMap<>();
    /** Phones that just threw a hacker out: player → until (ms). */
    private static final Map<UUID, Long> lockouts = new HashMap<>();
    private static final Random random = Random.create();

    private Firewall() {
    }

    public static void register() {
        ServerTickEvents.END_SERVER_TICK.register(Firewall::tick);
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> duels.remove(handler.getPlayer().getUuid()));
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> reset());
    }

    /** Starts a fight against whatever is attacking this player's phone. */
    public static JsonObject start(ServerPlayerEntity player) {
        MinecraftServer server = player.getServer();
        SpyConfig config = SpyConfig.get();
        if (!config.firewallGames) {
            throw new SpyServer.Refused("firewall_off");
        }
        if (!SpyItems.carries(player, SpyItems.FIREWALL_CHIP)) {
            throw new SpyServer.Refused("no_firewall");
        }
        if (duels.containsKey(player.getUuid())) {
            throw new SpyServer.Refused("already_fighting");
        }
        String id = player.getUuidAsString();
        String threat;
        UUID hacker;
        UUID armer = Sabotage.armedBy(id);
        Hacks.Job job = Hacks.jobOn(id);
        if (armer != null) {
            threat = OVERHEAT;
            hacker = armer;
        } else if (job != null) {
            threat = INTRUSION;
            hacker = job.hacker();
        } else {
            throw new SpyServer.Refused("nothing_to_fight");
        }
        List<String> pool = new ArrayList<>(FirewallGame.GAMES);
        if (config.firewallArcade) {
            pool.addAll(ArcadeGames.GAMES);
        }
        String game = pool.get(random.nextInt(pool.size()));
        long seed = random.nextLong();
        duels.put(player.getUuid(), new Duel(player.getUuid(), threat, hacker, game, seed, server.getTicks()));
        if (threat.equals(INTRUSION)) {
            JsonObject hold = new JsonObject();
            hold.addProperty("held", true);
            Hacks.send(SpyServer.player(server, hacker), "hack_hold", hold);
        }
        ServerPlayerEntity attacker = SpyServer.player(server, hacker);
        JsonObject out = new JsonObject();
        out.addProperty("game", game);
        out.addProperty("seed", seed);
        out.addProperty("threat", threat);
        out.addProperty("who", attacker == null ? "" : attacker.getGameProfile().getName());
        out.addProperty("lockout", (int) Math.round(config.firewallLockoutSeconds));
        return out;
    }

    /** What the player did in the game they were dealt: replayed here, and the fight decided. */
    public static JsonObject answer(ServerPlayerEntity player, JsonObject args) {
        Duel duel = duels.remove(player.getUuid());
        if (duel == null) {
            throw new SpyServer.Refused("not_fighting");
        }
        MinecraftServer server = player.getServer();
        // The phone's clock starts a little after ours; allow for that and for lag, no more.
        int elapsed = (server.getTicks() - duel.startedTick()) * 50;
        boolean won = elapsed <= limit(duel) + 3_000 && wins(duel, args);
        resolve(server, duel, won);
        JsonObject out = new JsonObject();
        out.addProperty("won", won);
        return out;
    }

    private static int limit(Duel duel) {
        return ArcadeGames.GAMES.contains(duel.game()) ? ArcadeGames.limit(duel.game(), duel.seed())
                : FirewallGame.limit(duel.game(), duel.seed());
    }

    static boolean wins(Duel duel, JsonObject args) {
        try {
            return switch (duel.game()) {
                case FirewallGame.FILTER -> new FirewallGame.Filter(duel.seed()).wins(pairs(args.getAsJsonArray("verdicts"), 40));
                case FirewallGame.TRACE -> new FirewallGame.Trace(duel.seed()).wins(pairs(args.getAsJsonArray("rules"), 20));
                case FirewallGame.SWEEP -> new FirewallGame.Sweep(duel.seed()).wins(pairs(args.getAsJsonArray("closes"), 80));
                // Stashed arcade games, only dealt when firewallArcade is on.
                case ArcadeGames.BRICK -> new ArcadeGames.Brick(duel.seed()).wins(ints(args.getAsJsonArray("drops"), 16));
                case ArcadeGames.SQUASH -> {
                    JsonArray list = args.getAsJsonArray("swings");
                    if (list.size() > 80) {
                        yield false;
                    }
                    int[][] swings = new int[list.size()][];
                    for (int i = 0; i < list.size(); i++) {
                        swings[i] = ints(list.get(i).getAsJsonArray(), 2);
                    }
                    yield new ArcadeGames.Squash(duel.seed()).wins(swings);
                }
                case ArcadeGames.HONEYPOT -> new ArcadeGames.Honeypot(duel.seed())
                        .wins(ints(args.getAsJsonArray("turns"), ArcadeGames.Honeypot.COLS * ArcadeGames.Honeypot.ROWS),
                                args.get("ms").getAsInt());
                default -> false;
            };
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** A list of [time, value] pairs, at most {@code max} of them. */
    private static int[][] pairs(JsonArray array, int max) {
        if (array.size() > max) {
            throw new IllegalArgumentException("too many");
        }
        int[][] out = new int[array.size()][];
        for (int i = 0; i < out.length; i++) {
            out[i] = ints(array.get(i).getAsJsonArray(), 2);
        }
        return out;
    }

    private static int[] ints(JsonArray array, int max) {
        if (array.size() > max) {
            throw new IllegalArgumentException("too many");
        }
        int[] out = new int[array.size()];
        int i = 0;
        for (JsonElement e : array) {
            out[i++] = e.getAsInt();
        }
        return out;
    }

    private static void resolve(MinecraftServer server, Duel duel, boolean won) {
        String id = duel.victim().toString();
        if (duel.threat().equals(OVERHEAT)) {
            if (won) {
                Sabotage.defuse(server, id);
            } else {
                Sabotage.rush(id);
            }
            return;
        }
        Hacks.Job job = Hacks.jobOn(id);
        if (job == null || !job.hacker().equals(duel.hacker())) {
            return;
        }
        if (won) {
            Hacks.block(server, job);
            lockouts.put(duel.victim(), System.currentTimeMillis() + (long) (SpyConfig.get().firewallLockoutSeconds * 1000));
            ServerPlayerEntity hacker = SpyServer.player(server, duel.hacker());
            SpyData.get(server).log(duel.victim(), new SpyData.LogEntry(System.currentTimeMillis(), "blocked",
                    hacker == null ? "" : hacker.getGameProfile().getName(), ""));
        } else {
            Hacks.rush(server, job);
        }
    }

    /** Whether this hacker's hack is held because its target is fighting back. */
    static boolean holds(UUID hacker) {
        for (Duel duel : duels.values()) {
            if (duel.threat().equals(INTRUSION) && duel.hacker().equals(hacker)) {
                return true;
            }
        }
        return false;
    }

    /** Whether this phone's countdown is held because its owner is fighting back. */
    static boolean holdsFuse(String id) {
        for (Duel duel : duels.values()) {
            if (duel.threat().equals(OVERHEAT) && duel.victim().toString().equals(id)) {
                return true;
            }
        }
        return false;
    }

    /** Whether this player's firewall is still up after throwing a hacker out. */
    public static boolean lockedOut(UUID player) {
        Long until = lockouts.get(player);
        return until != null && until > System.currentTimeMillis();
    }

    @Nullable
    public static Duel duel(UUID player) {
        return duels.get(player);
    }

    private static void tick(MinecraftServer server) {
        if (!lockouts.isEmpty() && server.getTicks() % 100 == 0) {
            long now = System.currentTimeMillis();
            lockouts.values().removeIf(until -> until <= now);
        }
        if (duels.isEmpty()) {
            return;
        }
        for (Duel duel : new ArrayList<>(duels.values())) {
            String id = duel.victim().toString();
            boolean gone = duel.threat().equals(OVERHEAT) ? Sabotage.armedBy(id) == null : Hacks.jobOn(id) == null;
            int elapsed = (server.getTicks() - duel.startedTick()) * 50;
            if (gone) {
                // The hacker walked off or lost sight: nothing left to fight.
                duels.remove(duel.victim());
                JsonObject end = new JsonObject();
                end.addProperty("won", true);
                end.addProperty("reason", "gone");
                Hacks.send(SpyServer.player(server, duel.victim()), "duel_end", end);
            } else if (elapsed > limit(duel) + 6_000) {
                // The phone never answered.
                duels.remove(duel.victim());
                resolve(server, duel, false);
                JsonObject end = new JsonObject();
                end.addProperty("won", false);
                end.addProperty("reason", "time");
                Hacks.send(SpyServer.player(server, duel.victim()), "duel_end", end);
            }
        }
    }

    /** For tests: forgets every fight and lockout. */
    public static void reset() {
        duels.clear();
        lockouts.clear();
    }
}
