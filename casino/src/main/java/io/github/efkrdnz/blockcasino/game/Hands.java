package io.github.efkrdnz.blockcasino.game;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The player's side of a round of blackjack: one hand, or up to four after splitting, played
 * one at a time from the left, and the insurance bet. Used by the solo table and the table
 * with friends; the dealer's cards are kept by whoever deals.
 *
 * <p>Splits: any two cards of the same value (a jack and a king too), up to {@link #MAX_HANDS}
 * hands. Each split hand gets its second card when its turn comes. Split aces take one card
 * each and can't be split again or doubled; a 21 made after a split is not a blackjack.
 * Doubling after a split is allowed.
 *
 * <p>Insurance: when the dealer shows an ace, half the bet on the dealer having blackjack,
 * paying 2 to 1.
 */
public final class Hands {
    public static final int MAX_HANDS = 4;

    public enum Insurance { NONE, OFFERED, TAKEN, DECLINED }

    public static final class Hand {
        private final List<Integer> cards = new ArrayList<>();
        private final long bet;
        private boolean doubled;
        private boolean splitAces;
        private boolean fromSplit;
        private boolean done;
        private Blackjack.Outcome outcome;

        Hand(long bet) {
            this.bet = bet;
        }

        public List<Integer> cards() {
            return Collections.unmodifiableList(cards);
        }

        public long bet() {
            return bet;
        }

        public boolean doubled() {
            return doubled;
        }

        public boolean fromSplit() {
            return fromSplit;
        }

        public boolean done() {
            return done;
        }

        public boolean bust() {
            return Blackjack.total(cards) > 21;
        }

        /** A blackjack: 21 with the first two cards of a hand that wasn't split. */
        public boolean natural() {
            return !fromSplit && Blackjack.isBlackjack(cards);
        }

        /** Null until the round is settled (or the hand busts). */
        public Blackjack.Outcome outcome() {
            return outcome;
        }

        public long stake() {
            return doubled ? 2 * bet : bet;
        }

        /** What goes back for this hand once settled, stake included. */
        public long payout() {
            if (outcome == null) {
                return 0;
            }
            return switch (outcome) {
                case BLACKJACK -> bet + bet * 3 / 2;
                case WIN, DEALER_BUST -> 2 * stake();
                case PUSH -> stake();
                case LOSE, BUST, DEALER_BLACKJACK -> 0;
            };
        }
    }

    private final List<Hand> hands = new ArrayList<>();
    private int active;
    private Insurance insurance = Insurance.NONE;
    private boolean insuranceWon;

    public Hands(long bet) {
        hands.add(new Hand(bet));
    }

    /** A card dealt to the first hand at the start of the round. */
    public void deal(int card) {
        hands.get(0).cards.add(card);
    }

    public List<Hand> hands() {
        return Collections.unmodifiableList(hands);
    }

    public Hand first() {
        return hands.get(0);
    }

    /** The hand being played, or null once they all are. */
    public Hand current() {
        return finished() ? null : hands.get(active);
    }

    /** The index of the hand being played; the number of hands once they all are. */
    public int active() {
        return active;
    }

    public boolean finished() {
        return active >= hands.size();
    }

    public boolean natural() {
        return hands.size() == 1 && first().natural();
    }

    /** Whether every hand went over 21 (the dealer then doesn't draw for them). */
    public boolean allBust() {
        for (Hand hand : hands) {
            if (!hand.bust()) {
                return false;
            }
        }
        return true;
    }

    public boolean canDouble() {
        Hand hand = current();
        return hand != null && hand.cards.size() == 2 && !hand.splitAces && !hand.doubled;
    }

    public boolean canSplit() {
        Hand hand = current();
        return hand != null
                && hand.cards.size() == 2
                && !hand.splitAces
                && hands.size() < MAX_HANDS
                && Cards.points(hand.cards.get(0)) == Cards.points(hand.cards.get(1));
    }

    /** The bet a split or a double needs: the current hand's. */
    public long currentBet() {
        Hand hand = current();
        return hand == null ? 0 : hand.bet;
    }

    public void hit(Shoe shoe) {
        Hand hand = playing();
        hand.cards.add(shoe.draw());
        int total = Blackjack.total(hand.cards);
        if (total > 21) {
            hand.done = true;
            hand.outcome = Blackjack.Outcome.BUST;
        } else if (total == 21) {
            hand.done = true;
        }
        advance(shoe);
    }

    public void stand(Shoe shoe) {
        playing().done = true;
        advance(shoe);
    }

    /** One more card and the hand stands. The caller takes the extra bet. */
    public void doubleDown(Shoe shoe) {
        if (!canDouble()) {
            throw new IllegalStateException("can't double");
        }
        Hand hand = current();
        hand.doubled = true;
        hand.cards.add(shoe.draw());
        hand.done = true;
        if (hand.bust()) {
            hand.outcome = Blackjack.Outcome.BUST;
        }
        advance(shoe);
    }

    /**
     * Splits the current hand in two; the first gets its second card now, the other when its
     * turn comes. The caller takes the second hand's bet.
     */
    public void split(Shoe shoe) {
        if (!canSplit()) {
            throw new IllegalStateException("can't split");
        }
        Hand hand = current();
        Hand other = new Hand(hand.bet);
        other.cards.add(hand.cards.remove(1));
        boolean aces = Cards.rank(hand.cards.get(0)) == 1;
        hand.fromSplit = other.fromSplit = true;
        hand.splitAces = other.splitAces = aces;
        hands.add(active + 1, other);
        secondCard(hand, shoe);
        advance(shoe);
    }

    private void secondCard(Hand hand, Shoe shoe) {
        hand.cards.add(shoe.draw());
        if (hand.splitAces || Blackjack.total(hand.cards) == 21) {
            hand.done = true;
        }
    }

    /** Moves on past finished hands, giving a split hand its second card when it comes up. */
    private void advance(Shoe shoe) {
        while (active < hands.size()) {
            Hand hand = hands.get(active);
            if (hand.cards.size() == 1) {
                secondCard(hand, shoe);
            }
            if (!hand.done) {
                return;
            }
            active++;
        }
    }

    /** The player is out of time or gone: every hand left stands. */
    public void standAll(Shoe shoe) {
        while (!finished()) {
            current().done = true;
            advance(shoe);
        }
    }

    private Hand playing() {
        if (finished() || insurance == Insurance.OFFERED) {
            throw new IllegalStateException("not playing");
        }
        return current();
    }

    // ---- insurance ----

    public Insurance insurance() {
        return insurance;
    }

    /** Half the bet, what insurance costs. */
    public long insuranceCost() {
        return first().bet / 2;
    }

    public void offerInsurance() {
        insurance = Insurance.OFFERED;
    }

    /** The player answers; when they take it, the caller takes {@link #insuranceCost()}. */
    public void insure(boolean take) {
        if (insurance != Insurance.OFFERED) {
            throw new IllegalStateException("no insurance offered");
        }
        insurance = take ? Insurance.TAKEN : Insurance.DECLINED;
    }

    /** The stake on insurance: what it cost if taken, otherwise 0. */
    public long insuranceStake() {
        return insurance == Insurance.TAKEN ? insuranceCost() : 0;
    }

    /** What insurance paid back, stake included (3 times the stake when the dealer had blackjack). */
    public long insurancePayout() {
        return insuranceWon ? 3 * insuranceStake() : 0;
    }

    // ---- the end ----

    /** Settles every hand against the dealer's final cards. */
    public void settle(List<Integer> dealer) {
        boolean dealerNatural = Blackjack.isBlackjack(dealer);
        if (insurance == Insurance.OFFERED) {
            insurance = Insurance.DECLINED;
        }
        insuranceWon = dealerNatural && insurance == Insurance.TAKEN;
        active = hands.size();
        int theirs = Blackjack.total(dealer);
        for (Hand hand : hands) {
            hand.done = true;
            int mine = Blackjack.total(hand.cards);
            if (mine > 21) {
                hand.outcome = Blackjack.Outcome.BUST;
            } else if (dealerNatural) {
                hand.outcome = hand.natural() ? Blackjack.Outcome.PUSH : Blackjack.Outcome.DEALER_BLACKJACK;
            } else if (hand.natural()) {
                hand.outcome = Blackjack.Outcome.BLACKJACK;
            } else if (theirs > 21) {
                hand.outcome = Blackjack.Outcome.DEALER_BUST;
            } else if (mine > theirs) {
                hand.outcome = Blackjack.Outcome.WIN;
            } else if (mine == theirs) {
                hand.outcome = Blackjack.Outcome.PUSH;
            } else {
                hand.outcome = Blackjack.Outcome.LOSE;
            }
        }
    }

    /** Everything the player has put in: every hand's stake and the insurance. */
    public long stake() {
        long sum = insuranceStake();
        for (Hand hand : hands) {
            sum += hand.stake();
        }
        return sum;
    }

    /** Everything that comes back once settled. */
    public long payout() {
        long sum = insurancePayout();
        for (Hand hand : hands) {
            sum += hand.payout();
        }
        return sum;
    }
}
