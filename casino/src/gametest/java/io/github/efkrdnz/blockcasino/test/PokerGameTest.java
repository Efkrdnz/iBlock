package io.github.efkrdnz.blockcasino.test;

import com.google.gson.JsonObject;
import com.mojang.authlib.GameProfile;
import io.github.efkrdnz.blockbank.server.BankData;
import io.github.efkrdnz.blockbank.server.BankServer;
import io.github.efkrdnz.blockcasino.game.Cards;
import io.github.efkrdnz.blockcasino.game.Deck;
import io.github.efkrdnz.blockcasino.game.HandRank;
import io.github.efkrdnz.blockcasino.game.Holdem;
import io.github.efkrdnz.blockcasino.game.Holdem.Move;
import io.github.efkrdnz.blockcasino.server.CasinoServer;
import io.github.efkrdnz.blockcasino.server.PokerRoom;
import io.github.efkrdnz.blockcasino.server.Rooms;
import java.util.List;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;

/** Poker: hand ranks, the betting rules, side pots and the table with friends. */
public class PokerGameTest implements FabricGameTest {
    private static int c(int rank, int suit) {
        return Cards.of(rank, suit);
    }

    private static final int S = Cards.SPADES;
    private static final int H = Cards.HEARTS;
    private static final int D = Cards.DIAMONDS;
    private static final int C = Cards.CLUBS;

    private static long value(int... cards) {
        List<Integer> list = new java.util.ArrayList<>();
        for (int card : cards) {
            list.add(card);
        }
        return HandRank.best(list);
    }

    private static String illegal(Runnable move) {
        try {
            move.run();
            return null;
        } catch (Holdem.Illegal e) {
            return e.getMessage();
        }
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void handsRankInOrder(TestContext ctx) {
        long royal = value(c(10, S), c(11, S), c(12, S), c(13, S), c(1, S));
        long quads = value(c(9, S), c(9, H), c(9, D), c(9, C), c(2, S));
        long house = value(c(3, S), c(3, H), c(3, D), c(2, C), c(2, S));
        long flush = value(c(2, H), c(5, H), c(9, H), c(11, H), c(13, H));
        long straight = value(c(5, S), c(6, H), c(7, D), c(8, C), c(9, S));
        long wheel = value(c(1, S), c(2, H), c(3, D), c(4, C), c(5, S));
        long trips = value(c(7, S), c(7, H), c(7, D), c(13, C), c(2, S));
        long twoPair = value(c(13, S), c(13, H), c(4, D), c(4, C), c(9, S));
        long pair = value(c(1, S), c(1, H), c(4, D), c(8, C), c(9, S));
        long high = value(c(1, S), c(12, H), c(4, D), c(8, C), c(9, S));
        long[] order = {royal, quads, house, flush, straight, wheel, trips, twoPair, pair, high};
        for (int i = 1; i < order.length; i++) {
            ctx.assertTrue(order[i - 1] > order[i], "hand " + (i - 1) + " beats hand " + i);
        }
        ctx.assertTrue(HandRank.category(royal) == HandRank.Category.STRAIGHT_FLUSH, "a royal flush is a straight flush");
        ctx.assertEquals(5, HandRank.lead(wheel), "the wheel is a five-high straight");
        ctx.assertTrue(value(c(1, S), c(1, H), c(13, D), c(8, C), c(9, S)) > value(c(1, D), c(1, C), c(12, D), c(8, H), c(9, H)),
                "the kicker decides");
        ctx.assertEquals(value(c(1, S), c(1, H), c(13, D), c(8, C), c(9, S)), value(c(1, D), c(1, C), c(13, H), c(8, H), c(9, H)),
                "suits don't rank");
        // Seven cards: the flush is better than the straight in them.
        long seven = value(c(4, H), c(5, H), c(6, S), c(7, H), c(8, D), c(12, H), c(2, H));
        ctx.assertTrue(HandRank.category(seven) == HandRank.Category.FLUSH, "the best five of seven");
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void headsUpBlindsAndRaises(TestContext ctx) {
        Holdem.Seat[] seats = new Holdem.Seat[6];
        seats[0] = new Holdem.Seat(0, 100);
        seats[3] = new Holdem.Seat(3, 100);
        // Button A K of spades, the other 7 2; the board gives the button a pair of aces.
        Deck deck = Deck.stacked(c(1, S), c(7, H), c(13, S), c(2, C), c(1, D), c(9, C), c(4, H), c(11, S), c(3, D));
        Holdem hand = new Holdem(seats, 0, 1, 2, deck);
        ctx.assertEquals(0, hand.smallBlindSeat, "heads up, the button posts the small blind");
        ctx.assertEquals(0, hand.turn(), "and speaks first before the flop");
        ctx.assertEquals(1L, hand.toCall(0), "a small blind of 1 calls 1 more");
        hand.act(0, Move.CALL, 0);
        ctx.assertEquals(3, hand.turn(), "the big blind has the option");
        hand.act(3, Move.CHECK, 0);
        ctx.assertTrue(hand.street() == Holdem.Street.FLOP, "the flop");
        ctx.assertEquals(3, hand.board().size(), "three cards");
        ctx.assertEquals(3, hand.turn(), "after the flop the big blind speaks first");
        ctx.assertEquals("bad_raise", illegal(() -> hand.act(3, Move.RAISE, 1)), "a bet is at least the big blind");
        hand.act(3, Move.RAISE, 2);
        ctx.assertEquals("bad_raise", illegal(() -> hand.act(0, Move.RAISE, 3)), "a raise is at least the last raise");
        ctx.assertEquals("cant_check", illegal(() -> hand.act(0, Move.CHECK, 0)), "no checking a bet");
        hand.act(0, Move.RAISE, 4);
        hand.act(3, Move.CALL, 0);
        for (int i = 0; i < 4; i++) {
            hand.act(hand.turn(), Move.CHECK, 0);
        }
        ctx.assertTrue(hand.over() && hand.showdown(), "to the showdown");
        ctx.assertEquals(106L, seats[0].stack, "aces win the 12 in the pot");
        ctx.assertEquals(94L, seats[3].stack, "the other loses 6");
        ctx.assertTrue(HandRank.category(seats[0].value) == HandRank.Category.PAIR, "a pair");
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void sidePots(TestContext ctx) {
        Holdem.Seat[] seats = new Holdem.Seat[6];
        seats[0] = new Holdem.Seat(0, 100);
        seats[1] = new Holdem.Seat(1, 50);
        seats[2] = new Holdem.Seat(2, 100);
        // Dealt from the small blind (seat 1): aces to seat 1, kings to 2, queens to 0.
        Deck deck = Deck.stacked(c(1, H), c(13, H), c(12, H), c(1, C), c(13, C), c(12, C),
                c(2, S), c(7, D), c(9, C), c(11, D), c(4, S));
        Holdem hand = new Holdem(seats, 0, 1, 2, deck);
        ctx.assertEquals(0, hand.turn(), "three handed, the button speaks first before the flop");
        hand.act(0, Move.ALL_IN, 0);
        hand.act(1, Move.ALL_IN, 0);
        hand.act(2, Move.CALL, 0);
        ctx.assertTrue(hand.over(), "everyone is all in: the board runs out");
        ctx.assertEquals(5, hand.board().size(), "all five cards");
        ctx.assertEquals(150L, seats[1].stack, "aces win the main pot, three times 50");
        ctx.assertEquals(100L, seats[2].stack, "kings win the side pot between the two bigger stacks");
        ctx.assertEquals(0L, seats[0].stack, "queens lose both");
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void shortAllInDoesNotReopen(TestContext ctx) {
        Holdem.Seat[] seats = new Holdem.Seat[6];
        seats[0] = new Holdem.Seat(0, 100);
        seats[1] = new Holdem.Seat(1, 100);
        seats[2] = new Holdem.Seat(2, 7);
        Holdem hand = new Holdem(seats, 0, 1, 2, new Deck());
        hand.act(0, Move.RAISE, 6);
        hand.act(1, Move.CALL, 0);
        hand.act(2, Move.ALL_IN, 0);
        ctx.assertEquals(7L, hand.currentBet(), "the big blind goes all in for 7, a raise of only 1");
        ctx.assertEquals(0L, hand.minRaiseTo(0), "so the first raiser may only call or fold");
        ctx.assertEquals("bad_raise", illegal(() -> hand.act(0, Move.RAISE, 20)), "not raise again");
        hand.act(0, Move.CALL, 0);
        hand.act(1, Move.CALL, 0);
        ctx.assertTrue(hand.street() == Holdem.Street.FLOP, "on to the flop");
        ctx.assertEquals(21L, hand.pot(), "7 from each");
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void foldedToTheBigBlind(TestContext ctx) {
        Holdem.Seat[] seats = new Holdem.Seat[6];
        seats[0] = new Holdem.Seat(0, 100);
        seats[1] = new Holdem.Seat(1, 100);
        seats[2] = new Holdem.Seat(2, 100);
        Holdem hand = new Holdem(seats, 0, 1, 2, new Deck());
        hand.act(0, Move.FOLD, 0);
        hand.act(1, Move.FOLD, 0);
        ctx.assertTrue(hand.over() && !hand.showdown(), "over without a showdown");
        ctx.assertEquals(101L, seats[2].stack, "the big blind takes the small blind");
        ctx.assertEquals(99L, seats[1].stack, "who loses it");
        ctx.complete();
    }

    // ---- the table ----

    private static FakePlayer player(TestContext ctx, String name, long balance) {
        FakePlayer player = FakePlayer.get(ctx.getWorld(), new GameProfile(UUID.randomUUID(), name));
        BankServer.change(ctx.getWorld().getServer(), player.getUuid(), balance, "admin", "", "");
        return player;
    }

    private static long balance(TestContext ctx, ServerPlayerEntity player) {
        return BankData.get(ctx.getWorld().getServer()).balance(player.getUuid());
    }

    private static JsonObject room(ServerPlayerEntity player, String action, Object... args) {
        JsonObject json = new JsonObject();
        for (int i = 0; i < args.length; i += 2) {
            if (args[i + 1] instanceof Number number) {
                json.addProperty((String) args[i], number);
            } else {
                json.addProperty((String) args[i], String.valueOf(args[i + 1]));
            }
        }
        CasinoServer.forgetCooldowns(player.getUuid());
        return CasinoServer.dispatch(player, action, json);
    }

    private static String refusal(ServerPlayerEntity player, String action, Object... args) {
        try {
            room(player, action, args);
            return null;
        } catch (CasinoServer.Refused e) {
            return e.getMessage();
        }
    }

    private static JsonObject seat(ServerPlayerEntity viewer, int index) {
        return Rooms.stateOf(viewer.getUuid()).getAsJsonArray("seats").get(index).getAsJsonObject();
    }

    private static String phase(ServerPlayerEntity player) {
        return Rooms.stateOf(player.getUuid()).get("phase").getAsString();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void pokerTable(TestContext ctx) {
        long[] now = {5_000_000};
        Rooms.clock = () -> now[0];
        var server = ctx.getWorld().getServer();
        try {
            FakePlayer ann = player(ctx, "Ann", 500);
            FakePlayer bob = player(ctx, "Bob", 500);
            int id = room(ann, "room_create", "game", "poker").get("id").getAsInt();
            room(bob, "room_join", "id", id);
            ctx.assertEquals("buy_in_too_low", refusal(ann, "room_act", "action", "buyin", "amount", 10), "a buy-in is at least 20 big blinds");
            ctx.assertEquals("bet_too_high", refusal(ann, "room_act", "action", "buyin", "amount", 500), "and at most 100");
            room(ann, "room_act", "action", "buyin", "amount", 100);
            room(bob, "room_act", "action", "buyin", "amount", 100);
            ctx.assertEquals(400L, balance(ctx, ann), "chips are bought from the bank");
            now[0] += PokerRoom.NEXT_MS + 1;
            Rooms.tickNow(server);
            ctx.assertEquals("playing", phase(ann), "two players with chips: a hand starts");
            ctx.assertEquals(Cards.HIDDEN, seat(bob, 0).getAsJsonArray("cards").get(0).getAsInt(), "Bob can't see Ann's cards");
            ctx.assertTrue(seat(ann, 0).getAsJsonArray("cards").get(0).getAsInt() != Cards.HIDDEN, "Ann can");
            ctx.assertEquals("not_your_turn", refusal(bob, "room_act", "action", "fold"), "Ann, on the button, speaks first");
            room(ann, "room_act", "action", "fold");
            ctx.assertEquals("result", phase(ann), "Ann folds: Bob wins");
            ctx.assertEquals(101L, seat(ann, 1).get("chips").getAsLong(), "Bob takes the small blind");
            now[0] += 60_000;
            Rooms.tickNow(server);
            now[0] += PokerRoom.NEXT_MS + 1;
            Rooms.tickNow(server);
            ctx.assertEquals(2, Rooms.stateOf(ann.getUuid()).get("round").getAsInt(), "the next hand");
            ctx.assertEquals(1, Rooms.stateOf(ann.getUuid()).get("button").getAsInt(), "the button moves to Bob");
            now[0] += PokerRoom.TURN_MS + 10_000;
            Rooms.tickNow(server);
            ctx.assertEquals("fold", seat(ann, 1).get("last").getAsString(), "Bob ran out of time facing a bet: he folds");
            ctx.assertEquals(100L, seat(ann, 0).get("chips").getAsLong(), "Ann wins the blind back");
            now[0] += 60_000;
            Rooms.tickNow(server);
            now[0] += PokerRoom.NEXT_MS + 1;
            Rooms.tickNow(server);
            ctx.assertEquals("playing", phase(ann), "a third hand: Ann's button, Bob in the big blind");
            room(bob, "room_leave");
            ctx.assertEquals("result", phase(ann), "Bob got up mid-hand: he folds");
            ctx.assertEquals(498L, balance(ctx, bob), "and takes his stack, less the big blind he posted");
            room(ann, "room_leave");
            ctx.assertEquals(502L, balance(ctx, ann), "Ann cashes out 102");
        } finally {
            Rooms.clock = System::currentTimeMillis;
        }
        ctx.complete();
    }
}
