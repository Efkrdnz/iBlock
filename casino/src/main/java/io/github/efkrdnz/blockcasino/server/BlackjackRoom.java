package io.github.efkrdnz.blockcasino.server;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import io.github.efkrdnz.blockcasino.game.Blackjack;
import io.github.efkrdnz.blockcasino.game.Cards;
import io.github.efkrdnz.blockcasino.game.Hands;
import io.github.efkrdnz.blockcasino.game.Shoe;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;

/**
 * Blackjack for up to five friends against one dealer, with the same rules as the solo table.
 * A round goes: betting (it starts once everyone has bet, or when the clock runs out after the
 * first bet), each player's turn from the dealer's left, the dealer's hand, then the result.
 * When the dealer shows an ace, everyone in gets a few seconds to take insurance before the
 * dealer peeks. Splits and doubles are taken from the player's account when they make them.
 * A player who doesn't act in time stands (or, on insurance, declines). Bets are taken when placed and paid when the round
 * ends, to the player's account even if they have left the table.
 */
public final class BlackjackRoom extends Room {
    public static final int SEATS = 5;
    public static final long BET_MS = 15_000;
    public static final long TURN_MS = 25_000;
    public static final long RESULT_MS = 5_000;
    public static final long INSURANCE_MS = 10_000;
    /** Time the app takes to deal one card, and to draw one for the dealer, so timers wait for it. */
    static final long DEAL_MS = 380;
    static final long DEALER_DRAW_MS = 650;

    enum Phase { BETTING, INSURANCE, PLAYING, RESULT }

    /** A player's place at the table and their hands this round. */
    static final class Seat {
        final UUID player;
        final String name;
        long bet;
        /** Null until dealt in. */
        Hands hands;
        long payout;

        Seat(UUID player, String name) {
            this.player = player;
            this.name = name;
        }

        boolean inHand() {
            return hands != null;
        }

        boolean done() {
            return hands.finished();
        }
    }

    Shoe shoe = new Shoe();
    final Seat[] seats = new Seat[SEATS];
    /** Hands of players who left mid-round: played out and paid with everyone else's. */
    private final List<Seat> departed = new ArrayList<>();
    final List<Integer> dealer = new ArrayList<>();
    Phase phase = Phase.BETTING;
    int turn = -1;
    long deadline;
    int round;

    BlackjackRoom(int id, boolean open) {
        super(id, "blackjack", open);
    }

    @Override
    int capacity() {
        return SEATS;
    }

    @Override
    void joined(UUID player, String name) {
        for (int i = 0; i < SEATS; i++) {
            if (seats[i] == null) {
                seats[i] = new Seat(player, name);
                return;
            }
        }
    }

    private int seatOf(UUID player) {
        for (int i = 0; i < SEATS; i++) {
            if (seats[i] != null && seats[i].player.equals(player)) {
                return i;
            }
        }
        return -1;
    }

    @Override
    void left(MinecraftServer server, UUID player) {
        int index = seatOf(player);
        if (index < 0) {
            return;
        }
        Seat seat = seats[index];
        seats[index] = null;
        if (phase == Phase.BETTING) {
            CasinoServer.give(server, player, seat.bet, "Blackjack (bet returned)");
            return;
        }
        if ((phase == Phase.PLAYING || phase == Phase.INSURANCE) && seat.inHand()) {
            if (seat.hands.insurance() == Hands.Insurance.OFFERED) {
                seat.hands.insure(false);
            }
            if (phase == Phase.PLAYING) {
                seat.hands.standAll(shoe);
            }
            departed.add(seat);
            long now = Rooms.clock.getAsLong();
            if (phase == Phase.INSURANCE) {
                if (everyoneInsured()) {
                    peek(server, now);
                }
            } else if (turn == index) {
                nextTurn(server, now);
            }
        }
    }

    @Override
    void act(MinecraftServer server, UUID player, String action, JsonObject args) {
        int index = seatOf(player);
        if (index < 0) {
            throw new CasinoServer.Refused("no_room");
        }
        Seat seat = seats[index];
        long now = Rooms.clock.getAsLong();
        switch (action) {
            case "bet" -> {
                if (phase != Phase.BETTING) {
                    throw new CasinoServer.Refused("not_now");
                }
                if (seat.bet > 0) {
                    throw new CasinoServer.Refused("in_hand");
                }
                long amount = CasinoServer.amount(args, "bet", CasinoServer.MAX_BET);
                if (!CasinoServer.take(server, player, amount, "Blackjack")) {
                    throw new CasinoServer.Refused("insufficient");
                }
                seat.bet = amount;
                if (deadline == 0) {
                    deadline = now + BET_MS;
                }
                if (everyoneBet()) {
                    deal(server, now);
                }
            }
            case "insure" -> {
                if (phase != Phase.INSURANCE || !seat.inHand()
                        || seat.hands.insurance() != Hands.Insurance.OFFERED) {
                    throw new CasinoServer.Refused("not_now");
                }
                boolean take = args.has("take") && args.get("take").getAsBoolean();
                if (take && !CasinoServer.take(server, player, seat.hands.insuranceCost(), "Blackjack (insurance)")) {
                    throw new CasinoServer.Refused("insufficient");
                }
                seat.hands.insure(take);
                if (everyoneInsured()) {
                    peek(server, now);
                }
            }
            case "hit", "stand", "double", "split" -> {
                if (phase != Phase.PLAYING || turn != index) {
                    throw new CasinoServer.Refused("not_your_turn");
                }
                move(server, seat, action, now);
            }
            default -> throw new CasinoServer.Refused("bad_request");
        }
    }

    private boolean everyoneBet() {
        for (Seat seat : seats) {
            if (seat != null && seat.bet == 0) {
                return false;
            }
        }
        return true;
    }

    private boolean everyoneInsured() {
        for (Seat seat : hands()) {
            if (seat.hands.insurance() == Hands.Insurance.OFFERED) {
                return false;
            }
        }
        return true;
    }

    private void move(MinecraftServer server, Seat seat, String action, long now) {
        Hands hands = seat.hands;
        int before = hands.hands().size();
        switch (action) {
            case "hit" -> hands.hit(shoe);
            case "stand" -> hands.stand(shoe);
            case "double" -> {
                if (!hands.canDouble()) {
                    throw new CasinoServer.Refused("cant_double");
                }
                if (!CasinoServer.take(server, seat.player, hands.currentBet(), "Blackjack (double)")) {
                    throw new CasinoServer.Refused("insufficient");
                }
                hands.doubleDown(shoe);
            }
            case "split" -> {
                if (!hands.canSplit()) {
                    throw new CasinoServer.Refused("cant_split");
                }
                if (!CasinoServer.take(server, seat.player, hands.currentBet(), "Blackjack (split)")) {
                    throw new CasinoServer.Refused("insufficient");
                }
                hands.split(shoe);
            }
            default -> throw new CasinoServer.Refused("bad_request");
        }
        if (seat.done()) {
            nextTurn(server, now);
        } else {
            // A split deals two cards (one to each hand as it comes up), the rest one.
            deadline = now + TURN_MS + (hands.hands().size() > before ? 2 : 1) * DEAL_MS;
        }
    }

    /** Deals everyone who bet: a card each round the table, the dealer's second face down. */
    private void deal(MinecraftServer server, long now) {
        round++;
        dealer.clear();
        int dealt = 0;
        for (int pass = 0; pass < 2; pass++) {
            for (Seat seat : seats) {
                if (seat != null && seat.bet > 0) {
                    if (seat.hands == null) {
                        seat.hands = new Hands(seat.bet);
                    }
                    seat.hands.deal(shoe.draw());
                    dealt++;
                }
            }
            dealer.add(shoe.draw());
            dealt++;
        }
        long landed = now + dealt * DEAL_MS;
        boolean offer = false;
        for (Seat seat : hands()) {
            if (Blackjack.offersInsurance(dealer.get(0), seat.hands)) {
                seat.hands.offerInsurance();
                offer = true;
            }
        }
        if (offer) {
            phase = Phase.INSURANCE;
            deadline = landed + INSURANCE_MS;
            return;
        }
        peek(server, landed);
    }

    /** The dealer checks the hole card: with blackjack the round is over, otherwise play starts. */
    private void peek(MinecraftServer server, long now) {
        phase = Phase.PLAYING;
        turn = -1;
        if (Blackjack.isBlackjack(dealer)) {
            finishRound(server, now);
            return;
        }
        nextTurn(server, now);
    }

    /** Passes the turn to the next player still in; when there is none, the dealer plays. */
    private void nextTurn(MinecraftServer server, long now) {
        for (int i = turn + 1; i < SEATS; i++) {
            Seat seat = seats[i];
            if (seat != null && seat.inHand() && !seat.done() && !seat.hands.natural()) {
                turn = i;
                deadline = now + TURN_MS;
                return;
            }
        }
        turn = -1;
        finishRound(server, now);
    }

    private List<Seat> hands() {
        List<Seat> hands = new ArrayList<>(departed);
        for (Seat seat : seats) {
            if (seat != null && seat.inHand()) {
                hands.add(seat);
            }
        }
        return hands;
    }

    /** The dealer plays (if anyone is still standing against it) and everyone is paid. */
    private void finishRound(MinecraftServer server, long now) {
        List<Seat> hands = hands();
        boolean dealerNatural = Blackjack.isBlackjack(dealer);
        boolean anyoneStanding = false;
        for (Seat seat : hands) {
            anyoneStanding |= !seat.hands.allBust() && !seat.hands.natural();
        }
        int before = dealer.size();
        if (anyoneStanding && !dealerNatural) {
            while (Blackjack.total(dealer) < 17) {
                dealer.add(shoe.draw());
            }
        }
        for (Seat seat : hands) {
            seat.hands.standAll(shoe);
            seat.hands.settle(dealer);
            seat.payout = seat.hands.payout();
            String what = seat.payout == seat.hands.stake() ? "Blackjack (push)" : "Blackjack win";
            CasinoServer.give(server, seat.player, seat.payout, what);
        }
        departed.clear();
        phase = Phase.RESULT;
        // The hole card turns over, then each card the dealer drew, then the result shows.
        deadline = now + RESULT_MS + (dealer.size() - before + 1) * DEALER_DRAW_MS;
    }

    private void newRound() {
        phase = Phase.BETTING;
        deadline = 0;
        turn = -1;
        dealer.clear();
        for (Seat seat : seats) {
            if (seat != null) {
                seat.bet = 0;
                seat.hands = null;
                seat.payout = 0;
            }
        }
    }

    @Override
    boolean tick(MinecraftServer server, long now) {
        if (deadline == 0 || now < deadline) {
            return false;
        }
        switch (phase) {
            case BETTING -> {
                boolean anyBet = false;
                for (Seat seat : seats) {
                    anyBet |= seat != null && seat.bet > 0;
                }
                if (anyBet) {
                    deal(server, now);
                } else {
                    deadline = 0;
                }
            }
            case INSURANCE -> {
                // Out of time: no insurance.
                for (Seat seat : hands()) {
                    if (seat.hands.insurance() == Hands.Insurance.OFFERED) {
                        seat.hands.insure(false);
                    }
                }
                peek(server, now);
            }
            case PLAYING -> {
                // Out of time: the player stands on every hand left.
                if (turn >= 0 && seats[turn] != null) {
                    seats[turn].hands.standAll(shoe);
                }
                nextTurn(server, now);
            }
            case RESULT -> newRound();
        }
        return true;
    }

    @Override
    void shutdown(MinecraftServer server) {
        if (phase == Phase.BETTING) {
            for (Seat seat : seats) {
                if (seat != null) {
                    CasinoServer.give(server, seat.player, seat.bet, "Blackjack (bet returned)");
                    seat.bet = 0;
                }
            }
        } else if (phase == Phase.PLAYING || phase == Phase.INSURANCE) {
            finishRound(server, Rooms.clock.getAsLong());
        }
    }

    @Override
    JsonObject gameState(UUID viewer, long now) {
        JsonObject json = new JsonObject();
        json.addProperty("phase", phase.name().toLowerCase(Locale.ROOT));
        json.addProperty("round", round);
        json.addProperty("turn", turn);
        json.addProperty("deadline_in", left(deadline, now));
        boolean reveal = phase == Phase.RESULT;
        JsonArray dealerCards = new JsonArray();
        List<Integer> visible = new ArrayList<>();
        for (int i = 0; i < dealer.size(); i++) {
            int card = i == 1 && !reveal ? Cards.HIDDEN : dealer.get(i);
            dealerCards.add(card);
            visible.add(card);
        }
        json.add("dealer", dealerCards);
        json.addProperty("dealer_total", Blackjack.total(visible));
        JsonArray list = new JsonArray();
        for (int i = 0; i < SEATS; i++) {
            Seat seat = seats[i];
            if (seat == null) {
                list.add(com.google.gson.JsonNull.INSTANCE);
                continue;
            }
            JsonObject s = new JsonObject();
            s.addProperty("name", seat.name);
            s.addProperty("you", seat.player.equals(viewer));
            s.addProperty("bet", seat.bet);
            boolean myTurn = phase == Phase.PLAYING && turn == i;
            if (seat.inHand()) {
                Hands hands = seat.hands;
                s.add("hands", CasinoServer.handsJson(hands, reveal));
                s.addProperty("active", hands.active());
                s.addProperty("done", hands.finished() || hands.natural());
                CasinoServer.insuranceJson(s, hands);
                s.addProperty("stake", hands.stake());
                if (reveal) {
                    s.addProperty("payout", seat.payout);
                }
                s.addProperty("can_double", myTurn && hands.canDouble());
                s.addProperty("can_split", myTurn && hands.canSplit());
            } else {
                s.add("hands", new JsonArray());
            }
            list.add(s);
        }
        json.add("seats", list);
        return json;
    }

}
