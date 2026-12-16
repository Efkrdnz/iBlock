package io.github.efkrdnz.blockcasino.game;

/**
 * Playing cards as small numbers, 0 to 51: {@code suit * 13 + rank - 1}, with rank 1 for the
 * ace up to 13 for the king, and suits spades, hearts, diamonds, clubs. {@link #HIDDEN} is a
 * card dealt face down, as the server sends it to the client.
 */
public final class Cards {
    public static final int HIDDEN = -1;
    public static final int SPADES = 0;
    public static final int HEARTS = 1;
    public static final int DIAMONDS = 2;
    public static final int CLUBS = 3;
    private static final String[] RANKS = {"A", "2", "3", "4", "5", "6", "7", "8", "9", "10", "J", "Q", "K"};

    private Cards() {
    }

    public static int of(int rank, int suit) {
        return suit * 13 + rank - 1;
    }

    /** 1 (ace) to 13 (king). */
    public static int rank(int card) {
        return card % 13 + 1;
    }

    public static int suit(int card) {
        return card / 13;
    }

    public static boolean red(int card) {
        int suit = suit(card);
        return suit == HEARTS || suit == DIAMONDS;
    }

    public static String rankName(int card) {
        return RANKS[rank(card) - 1];
    }

    /** Blackjack value: aces 1 (made 11 by {@link Blackjack#total}), faces 10. */
    public static int points(int card) {
        return Math.min(10, rank(card));
    }
}
