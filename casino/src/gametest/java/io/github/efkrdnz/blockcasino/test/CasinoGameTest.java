package io.github.efkrdnz.blockcasino.test;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.mojang.authlib.GameProfile;
import io.github.efkrdnz.blockbank.server.BankData;
import io.github.efkrdnz.blockbank.server.BankServer;
import io.github.efkrdnz.blockcasino.game.Blackjack;
import io.github.efkrdnz.blockcasino.game.Cards;
import io.github.efkrdnz.blockcasino.game.Roulette;
import io.github.efkrdnz.blockcasino.game.Roulette.Bet;
import io.github.efkrdnz.blockcasino.game.Roulette.Kind;
import io.github.efkrdnz.blockcasino.game.Shoe;
import io.github.efkrdnz.blockcasino.server.BlackjackRoom;
import io.github.efkrdnz.blockcasino.server.CasinoServer;
import io.github.efkrdnz.blockcasino.server.Rooms;
import io.github.efkrdnz.blockcasino.server.RouletteRoom;
import java.util.List;
import java.util.UUID;
import java.util.function.IntSupplier;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;

/** Runs on a real server: ./gradlew :casino:runGametest */
public class CasinoGameTest implements FabricGameTest {
    private static final int S = Cards.SPADES;
    private static final int H = Cards.HEARTS;
    private static final int D = Cards.DIAMONDS;
    private static final int C = Cards.CLUBS;

    private static FakePlayer player(TestContext ctx, String name, long balance) {
        FakePlayer player = FakePlayer.get(ctx.getWorld(), new GameProfile(UUID.randomUUID(), name));
        BankServer.change(ctx.getWorld().getServer(), player.getUuid(), balance, "admin", "", "");
        return player;
    }

    private static long balance(TestContext ctx, ServerPlayerEntity player) {
        return BankData.get(ctx.getWorld().getServer()).balance(player.getUuid());
    }

    private static JsonObject act(ServerPlayerEntity player, String action, JsonObject args) {
        CasinoServer.forgetCooldowns(player.getUuid());
        return CasinoServer.dispatch(player, action, args);
    }

    private static JsonObject deal(ServerPlayerEntity player, long bet, int... cards) {
        CasinoServer.stackShoe(player.getUuid(), Shoe.stacked(cards));
        JsonObject args = new JsonObject();
        args.addProperty("bet", bet);
        return act(player, "bj_deal", args);
    }

    private static String refusal(ServerPlayerEntity player, String action, JsonObject args) {
        try {
            act(player, action, args);
            return null;
        } catch (CasinoServer.Refused e) {
            return e.getMessage();
        }
    }

    private static String outcome(JsonObject answer) {
        JsonObject hand = answer.getAsJsonObject("hand");
        return hand.has("outcome") ? hand.get("outcome").getAsString() : null;
    }

    // ---- blackjack ----

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void blackjackPaysThreeToTwo(TestContext ctx) {
        FakePlayer player = player(ctx, "Natural", 100);
        // Player A, K; dealer 9 showing, 7 under.
        JsonObject answer = deal(player, 10, Cards.of(1, S), Cards.of(9, H), Cards.of(13, C), Cards.of(7, D));
        ctx.assertEquals("blackjack", outcome(answer), "ace and king is blackjack");
        ctx.assertEquals(115L, balance(ctx, player), "a 10 bet on blackjack wins 15");
        ctx.assertEquals(90L, answer.get("staked").getAsLong(), "the balance before winnings is sent for the animation");
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void dealerBlackjackEndsTheHand(TestContext ctx) {
        FakePlayer player = player(ctx, "Unlucky", 100);
        // A king showing: the dealer peeks at once and finds the ace.
        JsonObject answer = deal(player, 10, Cards.of(10, S), Cards.of(13, H), Cards.of(9, C), Cards.of(1, D));
        ctx.assertEquals("dealer_blackjack", outcome(answer), "the dealer peeks and has blackjack");
        ctx.assertEquals(90L, balance(ctx, player), "the bet is lost");
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void standAndWin(TestContext ctx) {
        FakePlayer player = player(ctx, "Stander", 100);
        // Player 10+9 = 19; dealer 10 + 7 = 17 stands.
        JsonObject answer = deal(player, 10, Cards.of(10, S), Cards.of(10, H), Cards.of(9, C), Cards.of(7, D));
        ctx.assertTrue(outcome(answer) == null, "the hand goes on");
        ctx.assertEquals(90L, balance(ctx, player), "the bet is taken when dealt");
        JsonArray dealer = answer.getAsJsonObject("hand").getAsJsonArray("dealer");
        ctx.assertEquals(Cards.HIDDEN, dealer.get(1).getAsInt(), "the hole card is not sent while the player plays");
        answer = act(player, "bj_stand", new JsonObject());
        ctx.assertEquals("win", outcome(answer), "19 beats 17");
        ctx.assertEquals(110L, balance(ctx, player), "a win pays even money");
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void hitAndBust(TestContext ctx) {
        FakePlayer player = player(ctx, "Greedy", 50);
        deal(player, 20, Cards.of(10, S), Cards.of(9, H), Cards.of(6, C), Cards.of(8, D), Cards.of(13, H));
        JsonObject answer = act(player, "bj_hit", new JsonObject());
        ctx.assertEquals("bust", outcome(answer), "16 plus a king is 26");
        ctx.assertEquals(30L, balance(ctx, player), "the bet is lost");
        ctx.assertEquals(2, answer.getAsJsonObject("hand").getAsJsonArray("dealer").size(), "the dealer doesn't draw when the player busts");
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void doubleDownPaysDouble(TestContext ctx) {
        FakePlayer player = player(ctx, "Doubler", 100);
        // Player 5+6 = 11, doubles and gets a 10; dealer 10+7.
        deal(player, 20, Cards.of(5, S), Cards.of(10, H), Cards.of(6, C), Cards.of(7, D), Cards.of(10, C));
        JsonObject answer = act(player, "bj_double", new JsonObject());
        ctx.assertEquals("win", outcome(answer), "21 beats 17");
        ctx.assertEquals(140L, balance(ctx, player), "40 at stake wins 40");
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void dealerDrawsToSeventeenAndBusts(TestContext ctx) {
        FakePlayer player = player(ctx, "Patient", 100);
        // Player 10+2 = 12 stands; dealer 10+6 = 16 draws a 9.
        deal(player, 10, Cards.of(10, S), Cards.of(10, H), Cards.of(2, C), Cards.of(6, D), Cards.of(9, C));
        JsonObject answer = act(player, "bj_stand", new JsonObject());
        ctx.assertEquals("dealer_bust", outcome(answer), "16 plus 9 is a bust");
        ctx.assertEquals(110L, balance(ctx, player), "a dealer bust pays even money");
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void pushReturnsTheBet(TestContext ctx) {
        FakePlayer player = player(ctx, "Even", 100);
        deal(player, 10, Cards.of(10, S), Cards.of(10, H), Cards.of(8, C), Cards.of(8, D));
        JsonObject answer = act(player, "bj_stand", new JsonObject());
        ctx.assertEquals("push", outcome(answer), "18 against 18");
        ctx.assertEquals(100L, balance(ctx, player), "the bet comes back");
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void betsAreChecked(TestContext ctx) {
        FakePlayer player = player(ctx, "Careful", 15);
        JsonObject big = new JsonObject();
        big.addProperty("bet", 20);
        ctx.assertEquals("insufficient", refusal(player, "bj_deal", big), "can't bet more than the account holds");
        JsonObject huge = new JsonObject();
        huge.addProperty("bet", CasinoServer.MAX_BET + 1);
        ctx.assertEquals("bet_too_high", refusal(player, "bj_deal", huge), "the table has a limit");
        JsonObject zero = new JsonObject();
        zero.addProperty("bet", 0);
        ctx.assertEquals("bad_amount", refusal(player, "bj_deal", zero), "no empty bets");
        ctx.assertEquals("no_hand", refusal(player, "bj_hit", new JsonObject()), "no hitting without a hand");
        deal(player, 10, Cards.of(10, S), Cards.of(10, H), Cards.of(5, C), Cards.of(8, D));
        JsonObject again = new JsonObject();
        again.addProperty("bet", 1);
        ctx.assertEquals("in_hand", refusal(player, "bj_deal", again), "one hand at a time");
        ctx.assertEquals("insufficient", refusal(player, "bj_double", new JsonObject()), "doubling needs the money too");
        ctx.assertEquals(5L, balance(ctx, player), "refusals take nothing");
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void leavingFinishesTheHand(TestContext ctx) {
        FakePlayer player = player(ctx, "Leaver", 100);
        deal(player, 10, Cards.of(10, S), Cards.of(10, H), Cards.of(10, C), Cards.of(7, D));
        CasinoServer.left(ctx.getWorld().getServer(), player.getUuid());
        ctx.assertEquals(110L, balance(ctx, player), "20 stands against 17 and is paid on leaving");
        ctx.assertEquals("no_hand", refusal(player, "bj_stand", new JsonObject()), "the hand is gone");
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void reopeningFindsTheHand(TestContext ctx) {
        FakePlayer player = player(ctx, "Returner", 100);
        deal(player, 10, Cards.of(10, S), Cards.of(10, H), Cards.of(5, C), Cards.of(7, D));
        JsonObject hello = act(player, "hello", new JsonObject());
        ctx.assertTrue(hello.has("hand"), "the open hand is sent back");
        ctx.assertEquals(Cards.HIDDEN, hello.getAsJsonObject("hand").getAsJsonArray("dealer").get(1).getAsInt(), "still face down");
        CasinoServer.left(ctx.getWorld().getServer(), player.getUuid());
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void blackjackTotals(TestContext ctx) {
        ctx.assertEquals(21, Blackjack.total(List.of(Cards.of(1, S), Cards.of(13, H))), "A K");
        ctx.assertEquals(12, Blackjack.total(List.of(Cards.of(1, S), Cards.of(1, H))), "A A");
        ctx.assertEquals(21, Blackjack.total(List.of(Cards.of(1, S), Cards.of(1, H), Cards.of(9, C))), "A A 9");
        ctx.assertEquals(13, Blackjack.total(List.of(Cards.of(1, S), Cards.of(5, H), Cards.of(7, C))), "A 5 7");
        ctx.assertTrue(Blackjack.soft(List.of(Cards.of(1, S), Cards.of(6, H))), "A 6 is soft 17");
        ctx.assertTrue(!Blackjack.soft(List.of(Cards.of(1, S), Cards.of(6, H), Cards.of(10, C))), "A 6 10 is hard 17");
        // The dealer stands on soft 17: A 6 draws nothing.
        Blackjack hand = Blackjack.deal(Shoe.stacked(Cards.of(10, S), Cards.of(1, H), Cards.of(8, C), Cards.of(6, D), Cards.of(5, C)), 10);
        hand.insure(false);
        hand.stand(Shoe.stacked(Cards.of(5, C)));
        ctx.assertEquals(2, hand.dealerCards().size(), "the dealer stands on soft 17");
        ctx.assertEquals(Blackjack.Outcome.WIN, hand.outcome(), "18 beats 17");
        ctx.complete();
    }

    private static JsonObject hand(JsonObject answer, int index) {
        return answer.getAsJsonObject("hand").getAsJsonArray("hands").get(index).getAsJsonObject();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void splitPlaysTwoHands(TestContext ctx) {
        FakePlayer player = player(ctx, "Splitter", 100);
        // Player 8, 8 against a 10 showing (7 under). The first hand gets a 3 and doubles into a
        // 10; the second gets a 10.
        JsonObject answer = deal(player, 10, Cards.of(8, S), Cards.of(10, H), Cards.of(8, C), Cards.of(7, D),
                Cards.of(3, C), Cards.of(10, C), Cards.of(10, S));
        ctx.assertTrue(answer.getAsJsonObject("hand").get("can_split").getAsBoolean(), "two eights can be split");
        answer = act(player, "bj_split", new JsonObject());
        ctx.assertEquals(80L, balance(ctx, player), "the second hand takes another bet");
        ctx.assertEquals(2, answer.getAsJsonObject("hand").getAsJsonArray("hands").size(), "two hands now");
        ctx.assertEquals(11, hand(answer, 0).get("total").getAsInt(), "the first hand got its second card");
        ctx.assertEquals(1, hand(answer, 1).getAsJsonArray("cards").size(), "the second waits for its turn");
        answer = act(player, "bj_double", new JsonObject());
        ctx.assertEquals(1, answer.getAsJsonObject("hand").get("active").getAsInt(), "then the second hand plays");
        ctx.assertEquals(18, hand(answer, 1).get("total").getAsInt(), "and gets its second card");
        answer = act(player, "bj_stand", new JsonObject());
        ctx.assertEquals("win", hand(answer, 0).get("outcome").getAsString(), "21 beats 17");
        ctx.assertEquals("win", hand(answer, 1).get("outcome").getAsString(), "18 beats 17");
        ctx.assertEquals(130L, balance(ctx, player), "20 on the doubled hand and 10 on the other");
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void splitAcesGetOneCardEach(TestContext ctx) {
        FakePlayer player = player(ctx, "Aces", 100);
        // Aces against a 10 showing (7 under): one gets a king, the other a 5.
        deal(player, 10, Cards.of(1, S), Cards.of(10, H), Cards.of(1, C), Cards.of(7, D),
                Cards.of(13, C), Cards.of(5, S));
        JsonObject answer = act(player, "bj_split", new JsonObject());
        ctx.assertTrue(answer.getAsJsonObject("hand").get("over").getAsBoolean(), "split aces get one card each and stand");
        ctx.assertEquals("win", hand(answer, 0).get("outcome").getAsString(), "a 21 after a split is not blackjack");
        ctx.assertEquals("lose", hand(answer, 1).get("outcome").getAsString(), "16 loses to 17");
        ctx.assertEquals(100L, balance(ctx, player), "even money on one, the other lost");
        ctx.assertEquals("cant_split", refusalAfterDeal(player, Cards.of(10, S), Cards.of(5, H), Cards.of(9, C), Cards.of(7, D)),
                "a 10 and a 9 can't be split");
        ctx.complete();
    }

    private static String refusalAfterDeal(ServerPlayerEntity player, int... cards) {
        deal(player, 1, cards);
        String refused = refusal(player, "bj_split", new JsonObject());
        act(player, "bj_stand", new JsonObject());
        return refused;
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void insurancePaysOnDealerBlackjack(TestContext ctx) {
        FakePlayer player = player(ctx, "Insured", 100);
        // Player 10, 9; the dealer shows an ace with a king under.
        JsonObject answer = deal(player, 10, Cards.of(10, S), Cards.of(1, H), Cards.of(9, C), Cards.of(13, D));
        ctx.assertEquals("offered", answer.getAsJsonObject("hand").get("insurance").getAsString(), "an ace showing offers insurance");
        ctx.assertTrue(outcome(answer) == null, "the dealer hasn't peeked yet");
        ctx.assertEquals("insurance_first", refusal(player, "bj_hit", new JsonObject()), "insurance is answered first");
        JsonObject take = new JsonObject();
        take.addProperty("take", true);
        answer = act(player, "bj_insure", take);
        ctx.assertEquals("dealer_blackjack", outcome(answer), "then the dealer peeks");
        ctx.assertEquals(15L, answer.getAsJsonObject("hand").get("insurance_payout").getAsLong(), "5 on insurance pays 10, plus the 5 back");
        ctx.assertEquals(100L, balance(ctx, player), "insurance covers the lost hand");
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void insuranceIsLostWithoutBlackjack(TestContext ctx) {
        FakePlayer player = player(ctx, "Cautious", 100);
        // Player 10, 9; the dealer shows an ace with a 7 under (18).
        deal(player, 10, Cards.of(10, S), Cards.of(1, H), Cards.of(9, C), Cards.of(7, D));
        JsonObject take = new JsonObject();
        take.addProperty("take", true);
        JsonObject answer = act(player, "bj_insure", take);
        ctx.assertTrue(outcome(answer) == null, "no blackjack: the hand goes on");
        ctx.assertEquals(85L, balance(ctx, player), "the bet and the insurance are taken");
        answer = act(player, "bj_stand", new JsonObject());
        ctx.assertEquals("win", outcome(answer), "19 beats 18");
        ctx.assertEquals(105L, balance(ctx, player), "the hand wins 10, the insurance lost 5");
        // Declined, and the dealer has it: just the bet is lost.
        deal(player, 10, Cards.of(10, S), Cards.of(1, H), Cards.of(9, C), Cards.of(12, D));
        answer = act(player, "bj_insure", new JsonObject());
        ctx.assertEquals("dealer_blackjack", outcome(answer), "the dealer peeks after the answer");
        ctx.assertEquals(95L, balance(ctx, player), "only the bet is lost");
        ctx.complete();
    }

    // ---- roulette ----

    private static JsonObject spin(ServerPlayerEntity player, int number, Object... bets) {
        IntSupplier before = CasinoServer.wheel;
        CasinoServer.wheel = () -> number;
        try {
            JsonArray list = new JsonArray();
            for (int i = 0; i < bets.length; i += 3) {
                JsonObject bet = new JsonObject();
                bet.addProperty("kind", ((Kind) bets[i]).name());
                bet.addProperty("n", (Integer) bets[i + 1]);
                bet.addProperty("amount", (Integer) bets[i + 2]);
                list.add(bet);
            }
            JsonObject args = new JsonObject();
            args.add("bets", list);
            return act(player, "roulette_spin", args);
        } finally {
            CasinoServer.wheel = before;
        }
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void rouletteInsideBetsPay(TestContext ctx) {
        FakePlayer player = player(ctx, "Inside", 100);
        // On 17: the splits 17-20 and 14-17, the street 16-17-18, the corner 13-14-16-17 and the
        // six line 13 to 18 win; the trio 0-1-2 and the first four lose.
        JsonObject answer = spin(player, 17, Kind.SPLIT, 1720, 1, Kind.SPLIT, 1417, 1, Kind.STREET, 16, 1,
                Kind.CORNER, 13, 1, Kind.LINE, 13, 1, Kind.TRIO, 1, 1, Kind.FIRST_FOUR, 0, 1);
        // 18 + 18 + 12 + 9 + 6 back on 7.
        ctx.assertEquals(63L, answer.get("returned").getAsLong(), "split 17, street 11, corner 8, six line 5 to 1");
        ctx.assertEquals(156L, balance(ctx, player), "7 bet, 63 back");
        // On 0: the zero's own inside bets.
        answer = spin(player, 0, Kind.TRIO, 1, 1, Kind.FIRST_FOUR, 0, 1, Kind.SPLIT, 2, 1, Kind.STREET, 1, 1);
        ctx.assertEquals(39L, answer.get("returned").getAsLong(), "trio 11, first four 8, split 0-2 17 to 1; the street loses");
        // Places that aren't on the board.
        CasinoServer.forgetCooldowns(player.getUuid());
        String refused = null;
        try {
            spin(player, 5, Kind.SPLIT, 1819, 1);
        } catch (CasinoServer.Refused e) {
            refused = e.getMessage();
        }
        ctx.assertEquals("bad_bet", refused, "18 and 19 don't touch");
        refused = null;
        try {
            spin(player, 5, Kind.CORNER, 3, 1);
        } catch (CasinoServer.Refused e) {
            refused = e.getMessage();
        }
        ctx.assertEquals("bad_bet", refused, "no corner starts in the top row");
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void roulettePays(TestContext ctx) {
        FakePlayer player = player(ctx, "Spinner", 100);
        // 17 is black and odd, in the second dozen and the second column.
        JsonObject answer = spin(player, 17, Kind.STRAIGHT, 17, 2, Kind.RED, 0, 10, Kind.ODD, 0, 5,
                Kind.DOZEN, 2, 3, Kind.COLUMN, 2, 4);
        ctx.assertEquals(17, answer.get("number").getAsInt(), "the wheel says 17");
        // 2*36 + 0 + 5*2 + 3*3 + 4*3 = 72 + 10 + 9 + 12 = 103 back on 24 bet.
        ctx.assertEquals(103L, answer.get("returned").getAsLong(), "each winning bet pays its odds");
        ctx.assertEquals(179L, balance(ctx, player), "100 - 24 + 103");
        ctx.assertEquals(76L, answer.get("staked").getAsLong(), "balance before winnings");
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void zeroLosesOutsideBets(TestContext ctx) {
        FakePlayer player = player(ctx, "Zero", 100);
        JsonObject answer = spin(player, 0, Kind.RED, 0, 10, Kind.BLACK, 0, 10, Kind.EVEN, 0, 10, Kind.LOW, 0, 10);
        ctx.assertEquals(0L, answer.get("returned").getAsLong(), "zero is neither red nor black, even nor low");
        ctx.assertEquals(60L, balance(ctx, player), "all four bets lost");
        answer = spin(player, 0, Kind.STRAIGHT, 0, 1);
        ctx.assertEquals(36L, answer.get("returned").getAsLong(), "a bet on zero pays 35 to 1");
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void rouletteBetsAreChecked(TestContext ctx) {
        FakePlayer player = player(ctx, "Checker", 2_000);
        ctx.assertEquals("bad_bet", refusalSpin(player, Kind.STRAIGHT, 37, 1), "there is no 37");
        ctx.assertEquals("bad_bet", refusalSpin(player, Kind.DOZEN, 4, 1), "three dozens only");
        ctx.assertEquals("bad_bet", refusalSpin(player, Kind.RED, 5, 1), "red takes no number");
        ctx.assertEquals("bet_too_high", refusalSpin(player, Kind.RED, 0, 600, Kind.BLACK, 0, 600), "the table limit is for the whole spin");
        ctx.assertEquals("bad_amount", refusalSpin(player, Kind.RED, 0, -5), "no negative bets");
        ctx.assertEquals("no_bets", refusalSpin(player), "something must be on the table");
        ctx.assertEquals(2_000L, balance(ctx, player), "refusals take nothing");
        FakePlayer poor = player(ctx, "Poor", 3);
        ctx.assertEquals("insufficient", refusalSpin(poor, Kind.RED, 0, 4), "can't bet more than the account holds");
        ctx.complete();
    }

    private static String refusalSpin(ServerPlayerEntity player, Object... bets) {
        try {
            spin(player, 1, bets);
            return null;
        } catch (CasinoServer.Refused e) {
            return e.getMessage();
        }
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void rouletteTable(TestContext ctx) {
        int reds = 0;
        for (int n = 1; n <= 36; n++) {
            reds += Roulette.red(n) ? 1 : 0;
            ctx.assertTrue(new Bet(Kind.COLUMN, (n - 1) % 3 + 1, 1).wins(n), "column of " + n);
            ctx.assertTrue(new Bet(Kind.DOZEN, (n - 1) / 12 + 1, 1).wins(n), "dozen of " + n);
            ctx.assertTrue(new Bet(Kind.RED, 0, 1).wins(n) != new Bet(Kind.BLACK, 0, 1).wins(n), n + " is red or black");
        }
        ctx.assertEquals(18, reds, "half the numbers are red");
        ctx.assertEquals(37L, java.util.Arrays.stream(Roulette.WHEEL).distinct().count(), "every number is on the wheel once");
        ctx.assertEquals(3L, new Bet(Kind.COLUMN, 3, 1).returns(36), "36 is in the third column, 2 to 1");
        ctx.complete();
    }

    // ---- rooms ----

    /** A clock the test moves by hand; put back with {@link #realTime}. */
    private static long[] fakeTime() {
        long[] now = {1_000_000};
        Rooms.clock = () -> now[0];
        return now;
    }

    private static void realTime() {
        Rooms.clock = System::currentTimeMillis;
    }

    private static JsonObject room(ServerPlayerEntity player, String action, Object... args) {
        JsonObject json = new JsonObject();
        for (int i = 0; i < args.length; i += 2) {
            Object value = args[i + 1];
            if (value instanceof Number number) {
                json.addProperty((String) args[i], number);
            } else if (value instanceof Boolean bool) {
                json.addProperty((String) args[i], bool);
            } else {
                json.addProperty((String) args[i], String.valueOf(value));
            }
        }
        return act(player, action, json);
    }

    private static String roomRefusal(ServerPlayerEntity player, String action, Object... args) {
        try {
            room(player, action, args);
            return null;
        } catch (CasinoServer.Refused e) {
            return e.getMessage();
        }
    }

    private static JsonObject seat(ServerPlayerEntity player, int index) {
        return Rooms.stateOf(player.getUuid()).getAsJsonArray("seats").get(index).getAsJsonObject();
    }

    private static String phase(ServerPlayerEntity player) {
        return Rooms.stateOf(player.getUuid()).get("phase").getAsString();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void blackjackRoomPlaysARound(TestContext ctx) {
        long[] now = fakeTime();
        try {
            FakePlayer ann = player(ctx, "Ann", 100);
            FakePlayer bob = player(ctx, "Bob", 100);
            int id = room(ann, "room_create", "game", "blackjack", "open", true).get("id").getAsInt();
            boolean listed = false;
            for (var entry : room(bob, "rooms").getAsJsonArray("rooms")) {
                listed |= entry.getAsJsonObject().get("id").getAsInt() == id;
            }
            ctx.assertTrue(listed, "an open room is listed for everyone");
            room(bob, "room_join", "id", id);
            // Ann 10+9, Bob 5+6 (doubles into a 10), dealer 10 + 7.
            Rooms.stackShoe(ann.getUuid(), Shoe.stacked(Cards.of(10, S), Cards.of(5, S), Cards.of(10, H),
                    Cards.of(9, C), Cards.of(6, C), Cards.of(7, D), Cards.of(10, C)));
            room(ann, "room_act", "action", "bet", "bet", 10);
            ctx.assertEquals("betting", phase(ann), "the round waits for Bob");
            ctx.assertEquals(90L, balance(ctx, ann), "the bet is taken when placed");
            room(bob, "room_act", "action", "bet", "bet", 20);
            ctx.assertEquals("playing", phase(ann), "everyone has bet, so the cards come out");
            JsonObject state = Rooms.stateOf(bob.getUuid());
            ctx.assertEquals(Cards.HIDDEN, state.getAsJsonArray("dealer").get(1).getAsInt(), "the hole card stays hidden");
            ctx.assertEquals(0, state.get("turn").getAsInt(), "the first seat plays first");
            ctx.assertEquals("not_your_turn", roomRefusal(bob, "room_act", "action", "hit"), "Bob waits for Ann");
            room(ann, "room_act", "action", "stand");
            ctx.assertEquals(1, Rooms.stateOf(bob.getUuid()).get("turn").getAsInt(), "then it is Bob's turn");
            room(bob, "room_act", "action", "double");
            ctx.assertEquals("result", phase(ann), "the dealer plays once everyone is done");
            ctx.assertEquals("win", handOutcome(ann, 0, 0), "19 beats 17");
            ctx.assertEquals("win", handOutcome(ann, 1, 0), "21 beats 17");
            ctx.assertEquals(110L, balance(ctx, ann), "Ann wins even money");
            ctx.assertEquals(140L, balance(ctx, bob), "Bob wins on his doubled bet");
            ctx.assertEquals(7, Rooms.stateOf(ann.getUuid()).getAsJsonArray("dealer").get(1).getAsInt() % 13 + 1,
                    "the hole card shows at the end");
            now[0] += 60_000;
            Rooms.tickNow(ctx.getWorld().getServer());
            ctx.assertEquals("betting", phase(ann), "a new round starts after the result");
            ctx.assertEquals(0, seat(bob, 1).getAsJsonArray("hands").size(), "the table is cleared");
            room(ann, "room_leave");
            room(bob, "room_leave");
        } finally {
            realTime();
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void blackjackRoomTimersAndLeaving(TestContext ctx) {
        long[] now = fakeTime();
        try {
            FakePlayer ann = player(ctx, "Slow", 100);
            FakePlayer bob = player(ctx, "Quitter", 100);
            FakePlayer cat = player(ctx, "Late", 100);
            int id = room(ann, "room_create", "game", "blackjack").get("id").getAsInt();
            room(bob, "room_join", "id", id);
            room(cat, "room_join", "id", id);
            // Ann 10+8, Bob 10+7, dealer 10 + 9; Cat doesn't bet.
            Rooms.stackShoe(ann.getUuid(), Shoe.stacked(Cards.of(10, S), Cards.of(10, H), Cards.of(10, C),
                    Cards.of(8, S), Cards.of(7, H), Cards.of(9, D)));
            room(ann, "room_act", "action", "bet", "bet", 10);
            room(bob, "room_act", "action", "bet", "bet", 10);
            ctx.assertEquals("betting", phase(ann), "Cat hasn't bet yet");
            now[0] += BlackjackRoom.BET_MS + 1;
            Rooms.tickNow(ctx.getWorld().getServer());
            ctx.assertEquals("playing", phase(ann), "the clock deals without Cat");
            ctx.assertEquals(0, seat(ann, 2).getAsJsonArray("hands").size(), "Cat sits this one out");
            now[0] += 60_000;
            Rooms.tickNow(ctx.getWorld().getServer());
            ctx.assertEquals(1, Rooms.stateOf(ann.getUuid()).get("turn").getAsInt(), "Ann ran out of time and stands");
            room(bob, "room_leave");
            ctx.assertEquals("result", phase(ann), "Bob left mid-hand: he stands and the round ends");
            ctx.assertEquals(90L, balance(ctx, ann), "18 loses to 19");
            ctx.assertEquals(90L, balance(ctx, bob), "Bob's 17 loses too, though he left");
            now[0] += 60_000;
            Rooms.tickNow(ctx.getWorld().getServer());
            room(cat, "room_act", "action", "bet", "bet", 25);
            room(cat, "room_leave");
            ctx.assertEquals(100L, balance(ctx, cat), "a bet not yet played is given back on leaving");
            room(ann, "room_leave");
            ctx.assertTrue(Rooms.stateOf(ann.getUuid()) == null, "Ann is out");
            ctx.assertEquals("no_room", roomRefusal(cat, "room_join", "id", id), "the empty room closed");
        } finally {
            realTime();
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void privateRoomsNeedAnInvite(TestContext ctx) {
        FakePlayer host = player(ctx, "Host", 10);
        FakePlayer friend = player(ctx, "Friend", 10);
        BankData.get(ctx.getWorld().getServer()).names.put(friend.getUuid(), "Friend");
        int id = room(host, "room_create", "game", "roulette", "open", false).get("id").getAsInt();
        for (var entry : room(friend, "rooms").getAsJsonArray("rooms")) {
            ctx.assertTrue(entry.getAsJsonObject().get("id").getAsInt() != id, "a private room isn't listed");
        }
        ctx.assertEquals("not_invited", roomRefusal(friend, "room_join", "id", id), "nor can anyone walk in");
        ctx.assertEquals("unknown_player", roomRefusal(host, "room_invite", "to", UUID.randomUUID()), "only known players");
        room(host, "room_invite", "to", friend.getUuid());
        boolean invited = false;
        for (var entry : room(friend, "rooms").getAsJsonArray("rooms")) {
            JsonObject summary = entry.getAsJsonObject();
            invited |= summary.get("id").getAsInt() == id && summary.get("invited").getAsBoolean();
        }
        ctx.assertTrue(invited, "the invited player sees it");
        room(friend, "room_join", "id", id);
        ctx.assertEquals(2, Rooms.stateOf(host.getUuid()).getAsJsonArray("members").size(), "and can sit down");
        room(host, "room_leave");
        ctx.assertTrue(Rooms.stateOf(friend.getUuid()).get("you_host").getAsBoolean(), "the host leaving hands the room on");
        room(friend, "room_leave");
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void rouletteRoomSpinsForEveryone(TestContext ctx) {
        long[] now = fakeTime();
        IntSupplier old = CasinoServer.wheel;
        CasinoServer.wheel = () -> 17;
        try {
            FakePlayer ann = player(ctx, "Black", 100);
            FakePlayer bob = player(ctx, "Odd", 100);
            int id = room(ann, "room_create", "game", "roulette").get("id").getAsInt();
            room(bob, "room_join", "id", id);
            room(ann, "room_act", "action", "bet", "kind", "BLACK", "amount", 10);
            room(ann, "room_act", "action", "bet", "kind", "STRAIGHT", "n", 17, "amount", 5);
            room(ann, "room_act", "action", "bet", "kind", "BLACK", "amount", 5);
            ctx.assertEquals(2, Rooms.stateOf(bob.getUuid()).getAsJsonArray("players").get(0).getAsJsonObject()
                    .getAsJsonArray("bets").size(), "chips on the same spot stack, and everyone sees them");
            room(bob, "room_act", "action", "bet", "kind", "BLACK", "amount", 20);
            ctx.assertEquals(80L, balance(ctx, bob), "chips are paid for as they go down");
            room(bob, "room_act", "action", "unbet", "kind", "BLACK");
            ctx.assertEquals(100L, balance(ctx, bob), "and given back when taken off");
            room(bob, "room_act", "action", "bet", "kind", "ODD", "amount", 50);
            ctx.assertEquals("bet_too_high", roomRefusal(bob, "room_act", "action", "bet", "kind", "EVEN",
                    "amount", CasinoServer.MAX_ROULETTE_TOTAL), "the limit counts all of a player's chips");
            ctx.assertEquals("host_only", roomRefusal(bob, "room_act", "action", "spin"), "only the host spins early");
            room(ann, "room_act", "action", "spin");
            JsonObject state = Rooms.stateOf(bob.getUuid());
            ctx.assertEquals("spinning", state.get("phase").getAsString(), "the wheel spins");
            ctx.assertEquals(17, state.get("number").getAsInt(), "and lands on 17");
            ctx.assertEquals("not_now", roomRefusal(bob, "room_act", "action", "bet", "kind", "RED", "amount", 1),
                    "no more bets while it spins");
            // Ann: 15 on black returns 30, 5 on 17 returns 180.
            ctx.assertEquals(290L, balance(ctx, ann), "black and the straight-up both win");
            ctx.assertEquals(150L, balance(ctx, bob), "odd wins even money");
            now[0] += RouletteRoom.SPIN_MS + 1;
            Rooms.tickNow(ctx.getWorld().getServer());
            state = Rooms.stateOf(ann.getUuid());
            ctx.assertEquals("betting", state.get("phase").getAsString(), "betting opens again");
            ctx.assertEquals(17, state.getAsJsonArray("history").get(0).getAsInt(), "17 goes in the history");
            ctx.assertEquals(0, state.getAsJsonArray("players").get(0).getAsJsonObject().getAsJsonArray("bets").size(),
                    "the board is cleared");
            room(ann, "room_act", "action", "bet", "kind", "HIGH", "amount", 40);
            now[0] += RouletteRoom.BET_MS + 1;
            Rooms.tickNow(ctx.getWorld().getServer());
            ctx.assertEquals("spinning", phase(ann), "the clock from the first chip spins the wheel by itself");
            ctx.assertEquals(250L, balance(ctx, ann), "17 is not high");
            room(ann, "room_leave");
            room(bob, "room_leave");
        } finally {
            CasinoServer.wheel = old;
            realTime();
        }
        ctx.complete();
    }

    private static String handOutcome(ServerPlayerEntity player, int seat, int hand) {
        return seat(player, seat).getAsJsonArray("hands").get(hand).getAsJsonObject().get("outcome").getAsString();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void blackjackRoomSplitsAndInsurance(TestContext ctx) {
        long[] now = fakeTime();
        try {
            FakePlayer ann = player(ctx, "Pairs", 100);
            FakePlayer bob = player(ctx, "Careful", 100);
            int id = room(ann, "room_create", "game", "blackjack").get("id").getAsInt();
            room(bob, "room_join", "id", id);
            // Ann 8, 8; Bob 10, 9; the dealer shows an ace with a 6 under (soft 17).
            // Then: Ann's first hand a 10, her second a 3 and, doubled, a 9.
            Rooms.stackShoe(ann.getUuid(), Shoe.stacked(Cards.of(8, S), Cards.of(10, H), Cards.of(1, C),
                    Cards.of(8, C), Cards.of(9, D), Cards.of(6, D), Cards.of(10, S), Cards.of(3, H), Cards.of(9, C)));
            room(ann, "room_act", "action", "bet", "bet", 10);
            room(bob, "room_act", "action", "bet", "bet", 20);
            ctx.assertEquals("insurance", phase(ann), "an ace showing: insurance first");
            ctx.assertEquals("not_your_turn", roomRefusal(ann, "room_act", "action", "split"), "no play before the insurance");
            room(ann, "room_act", "action", "insure", "take", false);
            ctx.assertEquals("insurance", phase(ann), "Bob hasn't answered");
            room(bob, "room_act", "action", "insure", "take", true);
            ctx.assertEquals("playing", phase(ann), "no dealer blackjack, so play starts");
            ctx.assertEquals(70L, balance(ctx, bob), "Bob's insurance is half his bet");
            room(ann, "room_act", "action", "split");
            ctx.assertEquals(80L, balance(ctx, ann), "the split takes another 10");
            room(ann, "room_act", "action", "stand");
            ctx.assertEquals(0, Rooms.stateOf(ann.getUuid()).get("turn").getAsInt(), "still Ann: her second hand");
            room(ann, "room_act", "action", "double");
            ctx.assertEquals(1, Rooms.stateOf(ann.getUuid()).get("turn").getAsInt(), "then Bob");
            room(bob, "room_act", "action", "stand");
            ctx.assertEquals("result", phase(ann), "the dealer stands on soft 17");
            ctx.assertEquals("win", handOutcome(ann, 0, 0), "18 beats 17");
            ctx.assertEquals("win", handOutcome(ann, 0, 1), "20 beats 17");
            ctx.assertEquals(130L, balance(ctx, ann), "Ann wins on both hands, one doubled");
            ctx.assertEquals(110L, balance(ctx, bob), "Bob wins 20 and loses his 10 insurance");
            room(ann, "room_leave");
            room(bob, "room_leave");
        } finally {
            realTime();
        }
        ctx.complete();
    }
}
