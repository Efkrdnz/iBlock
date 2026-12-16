package io.github.efkrdnz.blockcasino.game;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * One round of blackjack against the house. The rules: six decks, the dealer stands on all 17s
 * and peeks for blackjack, blackjack pays 3 to 2, double down on any first two cards (one more
 * card, then stand), splits up to four hands and insurance on a dealer ace (see {@link Hands}).
 * When the dealer shows an ace, the peek waits until the player has answered the insurance.
 *
 * <p>Money is not handled here: {@link #stake()} is what the player has bet and
 * {@link #payout()} what they get back when the round is over (stakes included).
 */
public final class Blackjack {
    public enum Outcome {
        /** A natural 21 with the first two cards: pays 3 to 2. */
        BLACKJACK,
        WIN,
        DEALER_BUST,
        PUSH,
        LOSE,
        BUST,
        DEALER_BLACKJACK
    }

    private final Hands hands;
    private final List<Integer> dealer = new ArrayList<>();
    private boolean over;

    private Blackjack(long bet) {
        this.hands = new Hands(bet);
    }

    /**
     * Deals a new round: player, dealer, player, dealer (face down). It may be over at once,
     * or wait for the player to answer the insurance.
     */
    public static Blackjack deal(Shoe shoe, long bet) {
        Blackjack round = new Blackjack(bet);
        round.hands.deal(shoe.draw());
        round.dealer.add(shoe.draw());
        round.hands.deal(shoe.draw());
        round.dealer.add(shoe.draw());
        if (offersInsurance(round.dealer.get(0), round.hands)) {
            round.hands.offerInsurance();
        } else {
            round.peek();
        }
        return round;
    }

    /** Insurance is offered on a dealer ace, to a player without blackjack whose bet can be halved. */
    public static boolean offersInsurance(int upCard, Hands hands) {
        return Cards.rank(upCard) == 1 && !hands.natural() && hands.insuranceCost() > 0;
    }

    /** The dealer looks at the hole card: a blackjack on either side ends the round. */
    private void peek() {
        if (isBlackjack(dealer) || hands.natural()) {
            finish();
        }
    }

    public boolean awaitingInsurance() {
        return hands.insurance() == Hands.Insurance.OFFERED;
    }

    /** The player takes insurance or not; the caller takes its cost. Then the dealer peeks. */
    public void insure(boolean take) {
        if (!awaitingInsurance()) {
            throw new IllegalStateException("no insurance offered");
        }
        hands.insure(take);
        peek();
    }

    public void hit(Shoe shoe) {
        requirePlaying();
        hands.hit(shoe);
        afterMove(shoe);
    }

    public void stand(Shoe shoe) {
        requirePlaying();
        hands.stand(shoe);
        afterMove(shoe);
    }

    /** Doubles the current hand's bet, takes exactly one more card and stands. The caller takes the extra bet. */
    public void doubleDown(Shoe shoe) {
        if (!canDouble()) {
            throw new IllegalStateException("can't double");
        }
        hands.doubleDown(shoe);
        afterMove(shoe);
    }

    /** Splits the current hand. The caller takes the new hand's bet ({@link #currentBet()}). */
    public void split(Shoe shoe) {
        if (!canSplit()) {
            throw new IllegalStateException("can't split");
        }
        hands.split(shoe);
        afterMove(shoe);
    }

    /** The player walks away: insurance declined, every hand left stands. */
    public void standAll(Shoe shoe) {
        if (over) {
            return;
        }
        if (awaitingInsurance()) {
            insure(false);
            if (over) {
                return;
            }
        }
        hands.standAll(shoe);
        afterMove(shoe);
    }

    public boolean canDouble() {
        return !over && !awaitingInsurance() && hands.canDouble();
    }

    public boolean canSplit() {
        return !over && !awaitingInsurance() && hands.canSplit();
    }

    private void afterMove(Shoe shoe) {
        if (!hands.finished()) {
            return;
        }
        if (!hands.allBust()) {
            while (total(dealer) < 17) {
                dealer.add(shoe.draw());
            }
        }
        finish();
    }

    private void finish() {
        hands.settle(dealer);
        over = true;
    }

    private void requirePlaying() {
        if (over || awaitingInsurance()) {
            throw new IllegalStateException("not playing");
        }
    }

    public boolean over() {
        return over;
    }

    public Hands hands() {
        return hands;
    }

    /** The first hand's outcome: the round's when there was no split. Null while playing. */
    public Outcome outcome() {
        return over ? hands.first().outcome() : null;
    }

    /** The original bet. */
    public long bet() {
        return hands.first().bet();
    }

    /** The bet a split or double of the current hand takes. */
    public long currentBet() {
        return hands.currentBet();
    }

    /** Everything the player has put in: every hand's stake and the insurance. */
    public long stake() {
        return hands.stake();
    }

    /** What goes back to the player once the round is over, stakes included; 0 if they lost it all. */
    public long payout() {
        return over ? hands.payout() : 0;
    }

    public List<Integer> playerCards() {
        return hands.first().cards();
    }

    public List<Integer> dealerCards() {
        return Collections.unmodifiableList(dealer);
    }

    /** The dealer's cards as the player may see them: the hole card stays hidden while they play. */
    public List<Integer> visibleDealerCards() {
        if (over()) {
            return dealerCards();
        }
        return List.of(dealer.get(0), Cards.HIDDEN);
    }

    /** Best total of a hand, counting one ace as 11 when that doesn't go over 21. */
    public static int total(List<Integer> cards) {
        int sum = 0;
        boolean ace = false;
        for (int card : cards) {
            if (card == Cards.HIDDEN) {
                continue;
            }
            sum += Cards.points(card);
            ace |= Cards.rank(card) == 1;
        }
        return ace && sum + 10 <= 21 ? sum + 10 : sum;
    }

    /** Whether the total counts an ace as 11 ("soft 17"). */
    public static boolean soft(List<Integer> cards) {
        int sum = 0;
        boolean ace = false;
        for (int card : cards) {
            if (card == Cards.HIDDEN) {
                continue;
            }
            sum += Cards.points(card);
            ace |= Cards.rank(card) == 1;
        }
        return ace && sum + 10 <= 21;
    }

    public static boolean isBlackjack(List<Integer> cards) {
        return cards.size() == 2 && total(cards) == 21;
    }
}
