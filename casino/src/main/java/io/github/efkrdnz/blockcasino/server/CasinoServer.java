package io.github.efkrdnz.blockcasino.server;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.efkrdnz.blockbank.server.BankData;
import io.github.efkrdnz.blockbank.server.BankServer;
import io.github.efkrdnz.blockcasino.BlockCasino;
import io.github.efkrdnz.blockcasino.game.Blackjack;
import io.github.efkrdnz.blockcasino.game.Hands;
import io.github.efkrdnz.blockcasino.game.Roulette;
import io.github.efkrdnz.blockcasino.game.Shoe;
import io.github.efkrdnz.blockcasino.net.CasinoPayloads;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.function.IntSupplier;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;

/**
 * The house. Deals the cards, spins the wheel and moves the money, all on the server: the client
 * only says what the player wants to do and never sees a card before it is dealt. Bets are taken
 * from the player's BlockBank account and winnings paid into it, through {@link BankServer#change},
 * so they show in the Bank app's statement.
 *
 * <p>A blackjack hand lives in memory. If the player leaves in the middle of one, or the server
 * stops, the hand is played out as if they stood and anything won is paid, so no bet is lost to
 * a disconnect.
 */
public final class CasinoServer {
    public static final long MIN_BET = 1;
    public static final long MAX_BET = 1_000;
    /** Most chips on the roulette table in one spin, and their largest total. */
    public static final int MAX_ROULETTE_BETS = 50;
    public static final long MAX_ROULETTE_TOTAL = 1_000;
    /** The statement's kind for casino lines; the bank shows the "party" text for it. */
    public static final String KIND = "casino";

    private static final Map<String, Long> COOLDOWNS = Map.ofEntries(
            Map.entry("bj_deal", 400L),
            Map.entry("bj_hit", 100L),
            Map.entry("bj_stand", 100L),
            Map.entry("bj_double", 100L),
            Map.entry("bj_split", 100L),
            Map.entry("bj_insure", 100L),
            Map.entry("roulette_spin", 1_500L),
            Map.entry("room_create", 1_000L),
            Map.entry("room_join", 500L),
            Map.entry("room_invite", 500L),
            Map.entry("room_act", 60L));
    private static final Random RANDOM = new SecureRandom();

    /** The wheel. Tests swap it for one that lands where they want. */
    public static IntSupplier wheel = () -> RANDOM.nextInt(Roulette.POCKETS);

    private static final Map<UUID, Table> tables = new HashMap<>();
    private static final Map<UUID, Map<String, Long>> lastAction = new HashMap<>();

    /** A player's own blackjack table: their shoe and the hand in play, if any. */
    private static final class Table {
        Shoe shoe = new Shoe();
        Blackjack hand;
    }

    private CasinoServer() {
    }

    public static void register() {
        ServerPlayNetworking.registerGlobalReceiver(CasinoPayloads.Request.ID,
                (payload, context) -> handle(context.player(), payload));
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> left(server, handler.getPlayer().getUuid()));
        ServerTickEvents.END_SERVER_TICK.register(Rooms::tick);
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            Rooms.stop(server);
            for (UUID id : new ArrayList<>(tables.keySet())) {
                finishHand(server, id);
            }
            tables.clear();
            lastAction.clear();
        });
    }

    // ---- requests ----

    private static void handle(ServerPlayerEntity player, CasinoPayloads.Request request) {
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
            BlockCasino.LOGGER.warn("Bad BlockCasino request '{}' from {}", request.action(), player.getGameProfile().getName(), e);
            ok = false;
            result = new JsonObject();
            result.addProperty("error", "bad_request");
        }
        ServerPlayNetworking.send(player, new CasinoPayloads.Response(request.requestId(), ok, result.toString()));
    }

    /**
     * Does what a request from this player's phone asks and returns the answer, or throws
     * {@link Refused}. Public so tests can play without a network connection.
     */
    public static JsonObject dispatch(ServerPlayerEntity player, String action, JsonObject args) {
        cooldown(player, action);
        return switch (action) {
            case "hello" -> hello(player);
            case "bj_deal" -> blackjackDeal(player, args);
            case "bj_hit" -> blackjackMove(player, "hit", args);
            case "bj_stand" -> blackjackMove(player, "stand", args);
            case "bj_double" -> blackjackMove(player, "double", args);
            case "bj_split" -> blackjackMove(player, "split", args);
            case "bj_insure" -> blackjackMove(player, "insure", args);
            case "roulette_spin" -> rouletteSpin(player, args);
            case "rooms", "room_create", "room_join", "room_leave", "room_invite", "players", "room_act" ->
                    Rooms.dispatch(player, action, args);
            default -> throw new Refused("unknown_action");
        };
    }

    private static JsonObject hello(ServerPlayerEntity player) {
        JsonObject out = new JsonObject();
        out.addProperty("balance", balance(player));
        out.addProperty("min_bet", MIN_BET);
        out.addProperty("max_bet", MAX_BET);
        out.addProperty("max_roulette_total", MAX_ROULETTE_TOTAL);
        Table table = tables.get(player.getUuid());
        if (table != null && table.hand != null && !table.hand.over()) {
            // Back to a hand left open (the app was closed in the middle of it).
            out.add("hand", handJson(table.hand));
        }
        JsonObject room = Rooms.stateOf(player.getServer(), player.getUuid());
        if (room != null) {
            // Back to the table with friends.
            out.add("room", room);
        }
        return out;
    }

    // ---- blackjack ----

    private static JsonObject blackjackDeal(ServerPlayerEntity player, JsonObject args) {
        Table table = tables.computeIfAbsent(player.getUuid(), id -> new Table());
        if (table.hand != null && !table.hand.over()) {
            throw new Refused("in_hand");
        }
        long bet = amount(args, "bet", MAX_BET);
        if (!take(player, bet, "Blackjack")) {
            throw new Refused("insufficient");
        }
        table.hand = Blackjack.deal(table.shoe, bet);
        return afterMove(player, table);
    }

    private static JsonObject blackjackMove(ServerPlayerEntity player, String move, JsonObject args) {
        Table table = tables.get(player.getUuid());
        if (table == null || table.hand == null || table.hand.over()) {
            throw new Refused("no_hand");
        }
        Blackjack hand = table.hand;
        if (move.equals("insure")) {
            if (!hand.awaitingInsurance()) {
                throw new Refused("not_now");
            }
            boolean take = args.has("take") && args.get("take").getAsBoolean();
            if (take && !take(player, hand.hands().insuranceCost(), "Blackjack (insurance)")) {
                throw new Refused("insufficient");
            }
            hand.insure(take);
            return afterMove(player, table);
        }
        if (hand.awaitingInsurance()) {
            throw new Refused("insurance_first");
        }
        switch (move) {
            case "hit" -> hand.hit(table.shoe);
            case "stand" -> hand.stand(table.shoe);
            case "double" -> {
                if (!hand.canDouble()) {
                    throw new Refused("cant_double");
                }
                if (!take(player, hand.currentBet(), "Blackjack (double)")) {
                    throw new Refused("insufficient");
                }
                hand.doubleDown(table.shoe);
            }
            case "split" -> {
                if (!hand.canSplit()) {
                    throw new Refused("cant_split");
                }
                if (!take(player, hand.currentBet(), "Blackjack (split)")) {
                    throw new Refused("insufficient");
                }
                hand.split(table.shoe);
            }
            default -> throw new Refused("bad_request");
        }
        return afterMove(player, table);
    }

    /** Answers with the hand, and pays out if it just ended. "staked" is the balance before any winnings. */
    private static JsonObject afterMove(ServerPlayerEntity player, Table table) {
        JsonObject out = new JsonObject();
        out.addProperty("staked", balance(player));
        if (table.hand.over()) {
            pay(player.getServer(), player.getUuid(), table.hand);
        }
        out.add("hand", handJson(table.hand));
        out.addProperty("balance", balance(player));
        return out;
    }

    private static void pay(MinecraftServer server, UUID player, Blackjack hand) {
        long payout = hand.payout();
        if (payout > 0) {
            String what = payout == hand.stake() ? "Blackjack (push)" : "Blackjack win";
            BankServer.change(server, player, payout, KIND, what, "");
        }
    }

    /**
     * A player left the server: a hand still in play is finished as if they stood, and paid.
     * Public so tests can leave without a network connection.
     */
    public static void left(MinecraftServer server, UUID player) {
        Rooms.left(server, player);
        finishHand(server, player);
        tables.remove(player);
        lastAction.remove(player);
    }

    /** Plays out a hand left in the middle (the player stands) and pays what it won. */
    private static void finishHand(MinecraftServer server, UUID player) {
        Table table = tables.get(player);
        if (table == null || table.hand == null || table.hand.over()) {
            return;
        }
        table.hand.standAll(table.shoe);
        pay(server, player, table.hand);
    }

    static JsonObject handJson(Blackjack hand) {
        JsonObject json = new JsonObject();
        Hands hands = hand.hands();
        json.addProperty("bet", hand.bet());
        json.addProperty("doubled", hands.first().doubled());
        json.add("player", cards(hand.playerCards()));
        List<Integer> dealer = hand.visibleDealerCards();
        json.add("dealer", cards(dealer));
        json.addProperty("player_total", Blackjack.total(hand.playerCards()));
        json.addProperty("player_soft", Blackjack.soft(hand.playerCards()));
        json.addProperty("dealer_total", Blackjack.total(dealer));
        json.addProperty("over", hand.over());
        json.addProperty("can_double", hand.canDouble());
        json.addProperty("can_split", hand.canSplit());
        json.add("hands", handsJson(hands, hand.over()));
        json.addProperty("active", hands.active());
        insuranceJson(json, hands);
        json.addProperty("stake", hand.stake());
        if (hand.over()) {
            json.addProperty("outcome", hand.outcome().name().toLowerCase(java.util.Locale.ROOT));
            json.addProperty("payout", hand.payout());
        }
        return json;
    }

    /** Each of a player's hands: cards, total, bet, and the outcome once known. */
    static JsonArray handsJson(Hands hands, boolean settled) {
        JsonArray list = new JsonArray();
        for (Hands.Hand h : hands.hands()) {
            JsonObject o = new JsonObject();
            o.add("cards", cards(h.cards()));
            o.addProperty("total", Blackjack.total(h.cards()));
            o.addProperty("soft", Blackjack.soft(h.cards()));
            o.addProperty("bet", h.bet());
            o.addProperty("doubled", h.doubled());
            o.addProperty("done", h.done());
            if (settled && h.outcome() != null) {
                o.addProperty("outcome", h.outcome().name().toLowerCase(java.util.Locale.ROOT));
                o.addProperty("payout", h.payout());
            } else if (h.bust()) {
                o.addProperty("outcome", "bust");
            }
            list.add(o);
        }
        return list;
    }

    /** "insurance": none, offered, taken or declined; with its cost, and what it paid at the end. */
    static void insuranceJson(JsonObject json, Hands hands) {
        json.addProperty("insurance", hands.insurance().name().toLowerCase(java.util.Locale.ROOT));
        json.addProperty("insurance_cost", hands.insuranceCost());
        json.addProperty("insurance_payout", hands.insurancePayout());
    }

    private static JsonArray cards(List<Integer> cards) {
        JsonArray array = new JsonArray();
        cards.forEach(array::add);
        return array;
    }

    /** Puts a ready-made shoe on a player's table, so a test knows the cards. */
    public static void stackShoe(UUID player, Shoe shoe) {
        tables.computeIfAbsent(player, id -> new Table()).shoe = shoe;
    }

    // ---- roulette ----

    private static JsonObject rouletteSpin(ServerPlayerEntity player, JsonObject args) {
        List<Roulette.Bet> bets = new ArrayList<>();
        long total = 0;
        JsonArray list = args.getAsJsonArray("bets");
        if (list == null || list.isEmpty()) {
            throw new Refused("no_bets");
        }
        if (list.size() > MAX_ROULETTE_BETS) {
            throw new Refused("too_many_bets");
        }
        for (JsonElement element : list) {
            Roulette.Bet parsed = parseBet(element.getAsJsonObject());
            bets.add(parsed);
            total += parsed.amount();
        }
        if (total > MAX_ROULETTE_TOTAL) {
            throw new Refused("bet_too_high");
        }
        if (!take(player, total, "Roulette")) {
            throw new Refused("insufficient");
        }
        JsonObject out = new JsonObject();
        out.addProperty("staked", balance(player));
        int number = Math.floorMod(wheel.getAsInt(), Roulette.POCKETS);
        long returned = 0;
        for (Roulette.Bet bet : bets) {
            returned += bet.returns(number);
        }
        if (returned > 0) {
            BankServer.change(player.getServer(), player.getUuid(), returned, KIND, "Roulette win", "");
        }
        out.addProperty("number", number);
        out.addProperty("bet", total);
        out.addProperty("returned", returned);
        out.addProperty("balance", balance(player));
        return out;
    }

    /** A roulette bet as the app sends it: {"kind": "RED", "n": 0, "amount": 5}. */
    static Roulette.Bet parseBet(JsonObject bet) {
        Roulette.Kind kind;
        try {
            kind = Roulette.Kind.valueOf(bet.get("kind").getAsString());
        } catch (RuntimeException e) {
            throw new Refused("bad_bet");
        }
        int n = bet.has("n") ? bet.get("n").getAsInt() : 0;
        Roulette.Bet parsed = new Roulette.Bet(kind, n, amount(bet, "amount", MAX_ROULETTE_TOTAL));
        if (!parsed.valid()) {
            throw new Refused("bad_bet");
        }
        return parsed;
    }

    // ---- money ----

    private static long balance(ServerPlayerEntity player) {
        return BankData.get(player.getServer()).balance(player.getUuid());
    }

    private static boolean take(ServerPlayerEntity player, long amount, String what) {
        return take(player.getServer(), player.getUuid(), amount, what);
    }

    /** Takes a bet from a player's account; false, taking nothing, if it doesn't hold that much. */
    static boolean take(MinecraftServer server, UUID player, long amount, String what) {
        return BankServer.change(server, player, -amount, KIND, what, "");
    }

    /** Pays winnings (or a returned bet) into a player's account, even if they are offline. */
    static void give(MinecraftServer server, UUID player, long amount, String what) {
        if (amount > 0) {
            BankServer.change(server, player, amount, KIND, what, "");
        }
    }

    static long amount(JsonObject args, String key, long max) {
        long amount;
        try {
            amount = args.get(key).getAsLong();
        } catch (RuntimeException e) {
            throw new Refused("bad_amount");
        }
        if (amount < MIN_BET) {
            throw new Refused("bad_amount");
        }
        if (amount > max) {
            throw new Refused("bet_too_high");
        }
        return amount;
    }

    /** Forgets when a player last did things, so the next request isn't refused as too quick. For tests. */
    public static void forgetCooldowns(UUID player) {
        lastAction.remove(player);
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

    /** A request the house says no to; the message is a short key the app translates. */
    public static final class Refused extends RuntimeException {
        public Refused(String key) {
            super(key, null, false, false);
        }
    }
}
