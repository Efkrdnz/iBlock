package io.github.efkrdnz.blockcasino.game;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * One hand of no-limit Texas Hold'em between the players at a table. Chips only: the table
 * that runs it takes buy-ins and pays out. Blinds, then four betting rounds (pre-flop, flop,
 * turn, river), then a showdown with side pots when someone is all in.
 *
 * <p>Raises follow the usual no-limit rule: a raise is at least the size of the last full
 * raise (the big blind to begin with), unless it puts the player all in. An all-in for less
 * than a full raise doesn't give players who have already acted the right to raise again.
 */
public final class Holdem {
    public enum Street { PREFLOP, FLOP, TURN, RIVER, DONE }

    public enum Move { FOLD, CHECK, CALL, RAISE, ALL_IN }

    /** Refused moves, by the key the app translates. */
    public static final class Illegal extends RuntimeException {
        public Illegal(String key) {
            super(key, null, false, false);
        }
    }

    public static final class Seat {
        public final int index;
        public long stack;
        /** In front of the player on this street. */
        public long bet;
        /** All put in this hand. */
        public long put;
        public final int[] hole = new int[2];
        public boolean folded;
        public boolean allIn;
        boolean toAct;
        boolean mayRaise;
        /** What the player last did, for the table to show: "check", "call", "raise"... */
        public String last = "";
        /** Chips won at the end. */
        public long won;
        /** Their hand at the showdown, or -1 if they didn't get there. */
        public long value = -1;

        public Seat(int index, long stack) {
            this.index = index;
            this.stack = stack;
        }

        public boolean inHand() {
            return !folded;
        }
    }

    private final Seat[] seats;
    private final Deck deck;
    public final int button;
    public final int smallBlindSeat;
    public final int bigBlindSeat;
    public final long bigBlind;
    private final List<Integer> board = new ArrayList<>();
    private Street street = Street.PREFLOP;
    private long currentBet;
    private long minRaise;
    private int turn = -1;
    /** True when the hand ended with a showdown, false when everyone else folded. */
    private boolean showdown;

    /**
     * Deals a hand. {@code seats} holds the players dealt in (with chips), null for empty
     * places; {@code button} is the dealer's seat and must hold a player.
     */
    public Holdem(Seat[] seats, int button, long smallBlind, long bigBlind, Deck deck) {
        this.seats = seats;
        this.deck = deck;
        this.button = button;
        this.bigBlind = bigBlind;
        if (players().size() < 2) {
            throw new IllegalArgumentException("two players needed");
        }
        // Heads up the button posts the small blind.
        smallBlindSeat = players().size() == 2 ? button : next(button);
        bigBlindSeat = next(smallBlindSeat);
        post(seats[smallBlindSeat], smallBlind);
        post(seats[bigBlindSeat], bigBlind);
        seats[smallBlindSeat].last = "small_blind";
        seats[bigBlindSeat].last = "big_blind";
        currentBet = bigBlind;
        minRaise = bigBlind;
        // Two cards each, one at a time from the small blind round.
        for (int round = 0; round < 2; round++) {
            int seat = smallBlindSeat;
            for (int i = 0; i < players().size(); i++) {
                seats[seat].hole[round] = deck.draw();
                seat = next(seat);
            }
        }
        for (Seat seat : players()) {
            seat.toAct = !seat.allIn;
            seat.mayRaise = true;
        }
        turn = bigBlindSeat;
        advance();
    }

    private void post(Seat seat, long amount) {
        long paid = Math.min(amount, seat.stack);
        seat.stack -= paid;
        seat.bet += paid;
        seat.put += paid;
        seat.allIn = seat.stack == 0;
    }

    /** Every player dealt in, folded or not, in seat order. */
    public List<Seat> players() {
        List<Seat> list = new ArrayList<>();
        for (Seat seat : seats) {
            if (seat != null) {
                list.add(seat);
            }
        }
        return list;
    }

    public Seat seat(int index) {
        return seats[index];
    }

    /** The next seat round the table holding a player dealt in. */
    private int next(int from) {
        for (int i = 1; i <= seats.length; i++) {
            int index = (from + i) % seats.length;
            if (seats[index] != null) {
                return index;
            }
        }
        return from;
    }

    public List<Integer> board() {
        return Collections.unmodifiableList(board);
    }

    public Street street() {
        return street;
    }

    public boolean over() {
        return street == Street.DONE;
    }

    public boolean showdown() {
        return showdown;
    }

    /** Whose turn it is; -1 when nobody's (the hand is over). */
    public int turn() {
        return turn;
    }

    public long currentBet() {
        return currentBet;
    }

    public long pot() {
        long pot = 0;
        for (Seat seat : players()) {
            pot += seat.put;
        }
        return pot;
    }

    /** What the player to act needs to put in to call. */
    public long toCall(int index) {
        Seat seat = seats[index];
        return Math.min(currentBet - seat.bet, seat.stack);
    }

    /** The smallest total bet a raise can make this street, or 0 if this player can't raise. */
    public long minRaiseTo(int index) {
        Seat seat = seats[index];
        if (!seat.mayRaise || seat.stack <= currentBet - seat.bet) {
            return 0;
        }
        return Math.min(currentBet + minRaise, seat.bet + seat.stack);
    }

    /** The largest: everything they have. */
    public long maxRaiseTo(int index) {
        Seat seat = seats[index];
        return seat.bet + seat.stack;
    }

    /**
     * The player whose turn it is moves. {@code amount} is the total bet to raise to (on this
     * street); ignored for the other moves.
     */
    public void act(int index, Move move, long amount) {
        if (over() || index != turn) {
            throw new Illegal("not_your_turn");
        }
        Seat seat = seats[index];
        switch (move) {
            case FOLD -> {
                seat.folded = true;
                seat.last = "fold";
            }
            case CHECK -> {
                if (seat.bet != currentBet) {
                    throw new Illegal("cant_check");
                }
                seat.last = "check";
            }
            case CALL -> {
                long call = toCall(index);
                if (call <= 0) {
                    throw new Illegal("cant_call");
                }
                pay(seat, call);
                seat.last = seat.allIn ? "all_in" : "call";
            }
            case RAISE, ALL_IN -> {
                long to = move == Move.ALL_IN ? seat.bet + seat.stack : amount;
                if (move == Move.ALL_IN && to <= currentBet) {
                    // All in for no more than a call: it is a call.
                    pay(seat, seat.stack);
                    seat.last = "all_in";
                    break;
                }
                long min = minRaiseTo(index);
                if (min == 0 || to < min || to > seat.bet + seat.stack) {
                    throw new Illegal("bad_raise");
                }
                long increase = to - currentBet;
                boolean full = increase >= minRaise;
                boolean opening = currentBet == 0;
                pay(seat, to - seat.bet);
                currentBet = to;
                if (full) {
                    minRaise = increase;
                }
                for (Seat other : players()) {
                    if (other != seat && !other.folded && !other.allIn) {
                        other.toAct = true;
                        if (full) {
                            other.mayRaise = true;
                        }
                    }
                }
                seat.last = seat.allIn ? "all_in" : opening ? "bet" : "raise";
            }
        }
        seat.toAct = false;
        seat.mayRaise = false;
        advance();
    }

    private void pay(Seat seat, long amount) {
        seat.stack -= amount;
        seat.bet += amount;
        seat.put += amount;
        seat.allIn = seat.stack == 0;
    }

    /** The clock ran out: check if that's free, otherwise fold. */
    public void timeout() {
        if (over() || turn < 0) {
            return;
        }
        act(turn, seats[turn].bet == currentBet ? Move.CHECK : Move.FOLD, 0);
    }

    /** A player got up from the table in the middle of the hand: their cards go in. */
    public void leave(int index) {
        Seat seat = seats[index];
        if (seat == null || seat.folded || over()) {
            return;
        }
        if (index == turn) {
            act(index, Move.FOLD, 0);
            return;
        }
        seat.folded = true;
        seat.toAct = false;
        seat.last = "fold";
        if (remaining().size() == 1) {
            advance();
        }
    }

    private List<Seat> remaining() {
        List<Seat> list = new ArrayList<>();
        for (Seat seat : players()) {
            if (!seat.folded) {
                list.add(seat);
            }
        }
        return list;
    }

    /** Moves the turn on; ends the street, or the hand, when nobody is left to act. */
    private void advance() {
        if (remaining().size() == 1) {
            award(remaining().get(0));
            return;
        }
        int from = turn;
        for (int i = 1; i <= seats.length; i++) {
            Seat seat = seats[(from + i) % seats.length];
            if (seat != null && !seat.folded && !seat.allIn && seat.toAct) {
                turn = seat.index;
                return;
            }
        }
        endStreet();
    }

    private void endStreet() {
        for (Seat seat : players()) {
            seat.bet = 0;
        }
        currentBet = 0;
        minRaise = bigBlind;
        int canBet = 0;
        for (Seat seat : remaining()) {
            if (!seat.allIn) {
                canBet++;
            }
        }
        if (canBet <= 1) {
            // No more betting: the rest of the board comes out.
            while (board.size() < 5) {
                board.add(deck.draw());
            }
            settle();
            return;
        }
        switch (street) {
            case PREFLOP -> {
                street = Street.FLOP;
                board.add(deck.draw());
                board.add(deck.draw());
                board.add(deck.draw());
            }
            case FLOP -> {
                street = Street.TURN;
                board.add(deck.draw());
            }
            case TURN -> {
                street = Street.RIVER;
                board.add(deck.draw());
            }
            default -> {
                settle();
                return;
            }
        }
        for (Seat seat : remaining()) {
            seat.toAct = !seat.allIn;
            seat.mayRaise = true;
            seat.last = seat.allIn ? "all_in" : "";
        }
        // The first player still in to the left of the button speaks first.
        turn = button;
        advance();
    }

    /** Everyone else folded: the last player takes it all, cards unseen. */
    private void award(Seat winner) {
        winner.won = pot();
        winner.stack += winner.won;
        finish();
    }

    /** The showdown: each pot, main and side, to the best hand among those who paid into it. */
    private void settle() {
        showdown = true;
        List<Seat> live = remaining();
        for (Seat seat : live) {
            List<Integer> cards = new ArrayList<>(board);
            cards.add(seat.hole[0]);
            cards.add(seat.hole[1]);
            seat.value = HandRank.best(cards);
        }
        List<Long> levels = new ArrayList<>();
        for (Seat seat : players()) {
            if (seat.put > 0 && !levels.contains(seat.put)) {
                levels.add(seat.put);
            }
        }
        Collections.sort(levels);
        long below = 0;
        for (long level : levels) {
            long pot = 0;
            for (Seat seat : players()) {
                pot += Math.max(0, Math.min(seat.put, level) - below);
            }
            List<Seat> eligible = new ArrayList<>();
            for (Seat seat : live) {
                if (seat.put >= level) {
                    eligible.add(seat);
                }
            }
            if (eligible.isEmpty()) {
                // Only folded players went this high: it goes with the next pot down's winners.
                eligible = live;
            }
            long best = -1;
            for (Seat seat : eligible) {
                best = Math.max(best, seat.value);
            }
            List<Seat> winners = new ArrayList<>();
            // From the left of the button, who gets an odd chip.
            for (int i = 1; i <= seats.length; i++) {
                Seat seat = seats[(button + i) % seats.length];
                if (seat != null && eligible.contains(seat) && seat.value == best) {
                    winners.add(seat);
                }
            }
            long share = pot / winners.size();
            long odd = pot % winners.size();
            for (int i = 0; i < winners.size(); i++) {
                long amount = share + (i < odd ? 1 : 0);
                winners.get(i).won += amount;
                winners.get(i).stack += amount;
            }
            below = level;
        }
        finish();
    }

    private void finish() {
        street = Street.DONE;
        turn = -1;
        for (Seat seat : players()) {
            seat.bet = 0;
        }
    }
}
