package io.github.efkrdnz.blockcasino.server;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import io.github.efkrdnz.blockcasino.game.Roulette;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;

/**
 * One roulette wheel for up to eight friends. Everyone puts chips on the same board, each in
 * their own colour; the wheel spins when the clock started by the first chip runs out, or when
 * the host spins it. Chips are paid for as they go down and given back if taken off.
 */
public final class RouletteRoom extends Room {
    public static final int PLAYERS = 8;
    public static final long BET_MS = 20_000;
    public static final long SPIN_MS = 7_000;
    static final int HISTORY = 12;

    enum Phase { BETTING, SPINNING }

    /** Each player's bets, merged by spot: kind and number to amount. */
    final Map<UUID, LinkedHashMap<String, Roulette.Bet>> bets = new LinkedHashMap<>();
    final Map<UUID, Integer> colours = new HashMap<>();
    final Map<UUID, Long> returned = new HashMap<>();
    final List<Integer> history = new ArrayList<>();
    Phase phase = Phase.BETTING;
    long deadline;
    int number = -1;
    int round;

    RouletteRoom(int id, boolean open) {
        super(id, "roulette", open);
    }

    @Override
    int capacity() {
        return PLAYERS;
    }

    @Override
    void joined(UUID player, String name) {
        for (int c = 0; c < PLAYERS; c++) {
            if (!colours.containsValue(c)) {
                colours.put(player, c);
                break;
            }
        }
        bets.put(player, new LinkedHashMap<>());
    }

    @Override
    void left(MinecraftServer server, UUID player) {
        Map<String, Roulette.Bet> mine = bets.remove(player);
        colours.remove(player);
        returned.remove(player);
        if (phase == Phase.BETTING && mine != null) {
            CasinoServer.give(server, player, total(mine), "Roulette (bets returned)");
        }
        if (phase == Phase.BETTING && noBets()) {
            deadline = 0;
        }
    }

    private static String key(Roulette.Bet bet) {
        return bet.kind().name() + ":" + bet.n();
    }

    private static long total(Map<String, Roulette.Bet> mine) {
        long total = 0;
        for (Roulette.Bet bet : mine.values()) {
            total += bet.amount();
        }
        return total;
    }

    private boolean noBets() {
        for (Map<String, Roulette.Bet> mine : bets.values()) {
            if (!mine.isEmpty()) {
                return false;
            }
        }
        return true;
    }

    @Override
    void act(MinecraftServer server, UUID player, String action, JsonObject args) {
        LinkedHashMap<String, Roulette.Bet> mine = bets.get(player);
        if (mine == null) {
            throw new CasinoServer.Refused("no_room");
        }
        long now = Rooms.clock.getAsLong();
        if (phase != Phase.BETTING) {
            throw new CasinoServer.Refused("not_now");
        }
        switch (action) {
            case "bet" -> place(server, player, mine, List.of(CasinoServer.parseBet(args)));
            case "bets" -> {
                JsonArray list = args.getAsJsonArray("bets");
                if (list == null || list.isEmpty()) {
                    throw new CasinoServer.Refused("no_bets");
                }
                if (list.size() > CasinoServer.MAX_ROULETTE_BETS) {
                    throw new CasinoServer.Refused("too_many_bets");
                }
                List<Roulette.Bet> parsed = new ArrayList<>();
                for (JsonElement element : list) {
                    parsed.add(CasinoServer.parseBet(element.getAsJsonObject()));
                }
                place(server, player, mine, parsed);
            }
            case "unbet" -> {
                Roulette.Bet gone = mine.remove(key(CasinoServer.parseBet(withAmount(args))));
                if (gone == null) {
                    throw new CasinoServer.Refused("no_bets");
                }
                CasinoServer.give(server, player, gone.amount(), "Roulette (bet returned)");
            }
            case "clear" -> {
                CasinoServer.give(server, player, total(mine), "Roulette (bets returned)");
                mine.clear();
            }
            case "spin" -> {
                if (!player.equals(host)) {
                    throw new CasinoServer.Refused("host_only");
                }
                if (noBets()) {
                    throw new CasinoServer.Refused("no_bets");
                }
                spin(server, now);
                return;
            }
            default -> throw new CasinoServer.Refused("bad_request");
        }
        if (noBets()) {
            deadline = 0;
        } else if (deadline == 0) {
            deadline = now + BET_MS;
        }
    }

    /** "unbet" names a spot without an amount; parseBet wants one. */
    private static JsonObject withAmount(JsonObject args) {
        JsonObject copy = args.deepCopy();
        copy.addProperty("amount", CasinoServer.MIN_BET);
        return copy;
    }

    private void place(MinecraftServer server, UUID player, LinkedHashMap<String, Roulette.Bet> mine, List<Roulette.Bet> add) {
        Map<String, Roulette.Bet> after = new LinkedHashMap<>(mine);
        long adding = 0;
        for (Roulette.Bet bet : add) {
            Roulette.Bet old = after.get(key(bet));
            long amount = bet.amount() + (old == null ? 0 : old.amount());
            after.put(key(bet), new Roulette.Bet(bet.kind(), bet.n(), amount));
            adding += bet.amount();
        }
        if (after.size() > CasinoServer.MAX_ROULETTE_BETS) {
            throw new CasinoServer.Refused("too_many_bets");
        }
        if (total(after) > CasinoServer.MAX_ROULETTE_TOTAL) {
            throw new CasinoServer.Refused("bet_too_high");
        }
        if (!CasinoServer.take(server, player, adding, "Roulette")) {
            throw new CasinoServer.Refused("insufficient");
        }
        mine.clear();
        mine.putAll(after);
    }

    /** The ball drops now; everyone is paid at once, and the apps show it as the wheel slows. */
    private void spin(MinecraftServer server, long now) {
        round++;
        number = Math.floorMod(CasinoServer.wheel.getAsInt(), Roulette.POCKETS);
        returned.clear();
        for (Map.Entry<UUID, LinkedHashMap<String, Roulette.Bet>> entry : bets.entrySet()) {
            if (entry.getValue().isEmpty()) {
                continue;
            }
            long back = 0;
            for (Roulette.Bet bet : entry.getValue().values()) {
                back += bet.returns(number);
            }
            returned.put(entry.getKey(), back);
            CasinoServer.give(server, entry.getKey(), back, "Roulette win");
        }
        history.add(0, number);
        if (history.size() > HISTORY) {
            history.remove(HISTORY);
        }
        phase = Phase.SPINNING;
        deadline = now + SPIN_MS;
    }

    @Override
    boolean tick(MinecraftServer server, long now) {
        if (deadline == 0 || now < deadline) {
            return false;
        }
        if (phase == Phase.BETTING) {
            spin(server, now);
        } else {
            phase = Phase.BETTING;
            deadline = 0;
            returned.clear();
            for (Map<String, Roulette.Bet> mine : bets.values()) {
                mine.clear();
            }
        }
        return true;
    }

    @Override
    void shutdown(MinecraftServer server) {
        if (phase == Phase.BETTING) {
            for (Map.Entry<UUID, LinkedHashMap<String, Roulette.Bet>> entry : bets.entrySet()) {
                CasinoServer.give(server, entry.getKey(), total(entry.getValue()), "Roulette (bets returned)");
                entry.getValue().clear();
            }
        }
    }

    @Override
    JsonObject gameState(UUID viewer, long now) {
        JsonObject json = new JsonObject();
        json.addProperty("phase", phase.name().toLowerCase(java.util.Locale.ROOT));
        json.addProperty("round", round);
        json.addProperty("deadline_in", left(deadline, now));
        json.addProperty("number", phase == Phase.SPINNING ? number : -1);
        JsonArray past = new JsonArray();
        // While the wheel spins the newest number is still a secret on screen.
        for (int i = phase == Phase.SPINNING ? 1 : 0; i < history.size(); i++) {
            past.add(history.get(i));
        }
        json.add("history", past);
        JsonArray players = new JsonArray();
        for (UUID member : members) {
            JsonObject p = new JsonObject();
            p.addProperty("name", names.getOrDefault(member, "?"));
            p.addProperty("you", member.equals(viewer));
            p.addProperty("colour", colours.getOrDefault(member, 0));
            Map<String, Roulette.Bet> mine = bets.getOrDefault(member, new LinkedHashMap<>());
            JsonArray list = new JsonArray();
            for (Roulette.Bet bet : mine.values()) {
                JsonObject b = new JsonObject();
                b.addProperty("kind", bet.kind().name());
                b.addProperty("n", bet.n());
                b.addProperty("amount", bet.amount());
                list.add(b);
            }
            p.add("bets", list);
            p.addProperty("total", total(mine));
            if (phase == Phase.SPINNING && returned.containsKey(member)) {
                p.addProperty("returned", returned.get(member));
            }
            players.add(p);
        }
        json.add("players", players);
        return json;
    }
}
