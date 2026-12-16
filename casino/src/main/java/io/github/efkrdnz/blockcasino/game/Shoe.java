package io.github.efkrdnz.blockcasino.game;

import java.security.SecureRandom;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.List;
import java.util.Random;

/**
 * The dealer's shoe: six shuffled decks. It is shuffled again once three quarters have been
 * dealt, as casinos do with a cut card. Only the server has one; clients never see what is next.
 */
public final class Shoe {
    public static final int DECKS = 6;
    private static final int CUT = DECKS * 52 / 4;
    private static final Random RANDOM = new SecureRandom();

    private final Deque<Integer> cards = new ArrayDeque<>();
    /** Cards dealt first, in order, before the shuffled ones: for tests. */
    private final Deque<Integer> stacked = new ArrayDeque<>();

    public Shoe() {
        shuffle();
    }

    /** A shoe that deals these cards first, then shuffled ones. For tests. */
    public static Shoe stacked(int... first) {
        Shoe shoe = new Shoe();
        for (int card : first) {
            shoe.stacked.add(card);
        }
        return shoe;
    }

    public int draw() {
        if (!stacked.isEmpty()) {
            return stacked.poll();
        }
        if (cards.size() <= CUT) {
            shuffle();
        }
        return cards.poll();
    }

    private void shuffle() {
        List<Integer> all = new ArrayList<>(DECKS * 52);
        for (int deck = 0; deck < DECKS; deck++) {
            for (int card = 0; card < 52; card++) {
                all.add(card);
            }
        }
        Collections.shuffle(all, RANDOM);
        cards.clear();
        cards.addAll(all);
    }
}
