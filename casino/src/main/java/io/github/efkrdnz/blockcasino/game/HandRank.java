package io.github.efkrdnz.blockcasino.game;

import java.util.Arrays;
import java.util.List;

/**
 * Poker hands: the best five of up to seven cards, as one number that compares the way hands
 * do (higher wins, equal splits), and what to call it.
 */
public final class HandRank {
    public enum Category {
        HIGH_CARD, PAIR, TWO_PAIR, THREE_OF_A_KIND, STRAIGHT, FLUSH, FULL_HOUSE, FOUR_OF_A_KIND, STRAIGHT_FLUSH
    }

    private HandRank() {
    }

    /** The value of the best five-card hand in {@code cards} (five to seven of them). */
    public static long best(List<Integer> cards) {
        int n = cards.size();
        long best = -1;
        int[] five = new int[5];
        // Every way to leave out n - 5 cards.
        for (int a = 0; a < n; a++) {
            for (int b = a + 1; b < n; b++) {
                for (int c = b + 1; c < n; c++) {
                    for (int d = c + 1; d < n; d++) {
                        for (int e = d + 1; e < n; e++) {
                            five[0] = cards.get(a);
                            five[1] = cards.get(b);
                            five[2] = cards.get(c);
                            five[3] = cards.get(d);
                            five[4] = cards.get(e);
                            best = Math.max(best, five(five));
                        }
                    }
                }
            }
        }
        return best;
    }

    public static Category category(long value) {
        return Category.values()[(int) (value >> 20)];
    }

    /** Ace high: 2 to 14. */
    private static int high(int card) {
        int rank = Cards.rank(card);
        return rank == 1 ? 14 : rank;
    }

    /** Five cards: the category, then the ranks that decide ties, four bits each. */
    static long five(int[] cards) {
        int[] ranks = new int[5];
        boolean flush = true;
        for (int i = 0; i < 5; i++) {
            ranks[i] = high(cards[i]);
            flush &= Cards.suit(cards[i]) == Cards.suit(cards[0]);
        }
        Arrays.sort(ranks);
        int[] counts = new int[15];
        for (int rank : ranks) {
            counts[rank]++;
        }
        // Distinct ranks, the most of a kind first, then the highest.
        int[] order = new int[5];
        int distinct = 0;
        for (int want = 4; want >= 1; want--) {
            for (int rank = 14; rank >= 2; rank--) {
                if (counts[rank] == want) {
                    order[distinct++] = rank;
                }
            }
        }
        int straightHigh = 0;
        if (distinct == 5) {
            if (ranks[4] - ranks[0] == 4) {
                straightHigh = ranks[4];
            } else if (ranks[4] == 14 && ranks[3] == 5) {
                // A-2-3-4-5: the ace plays low.
                straightHigh = 5;
            }
        }
        Category category;
        if (straightHigh > 0 && flush) {
            category = Category.STRAIGHT_FLUSH;
        } else if (counts[order[0]] == 4) {
            category = Category.FOUR_OF_A_KIND;
        } else if (counts[order[0]] == 3 && counts[order[1]] == 2) {
            category = Category.FULL_HOUSE;
        } else if (flush) {
            category = Category.FLUSH;
        } else if (straightHigh > 0) {
            category = Category.STRAIGHT;
        } else if (counts[order[0]] == 3) {
            category = Category.THREE_OF_A_KIND;
        } else if (counts[order[0]] == 2 && counts[order[1]] == 2) {
            category = Category.TWO_PAIR;
        } else if (counts[order[0]] == 2) {
            category = Category.PAIR;
        } else {
            category = Category.HIGH_CARD;
        }
        long value = category.ordinal();
        if (straightHigh > 0) {
            return value << 20 | (long) straightHigh << 16;
        }
        for (int i = 0; i < 5; i++) {
            value = value << 4 | (i < distinct ? order[i] : 0);
        }
        return value;
    }

    /** The rank that names the hand: the pair's, the trips', the straight's top card... 2 to 14. */
    public static int lead(long value) {
        return (int) (value >> 16) & 0xF;
    }

    /** The second rank that names it: the lower pair, or the full house's pair. */
    public static int second(long value) {
        return (int) (value >> 12) & 0xF;
    }
}
