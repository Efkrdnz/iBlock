package io.github.efkrdnz.blockcasino.game;

import java.security.SecureRandom;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.List;
import java.util.Random;

/** One 52-card deck, shuffled for each poker hand with a secure random generator. */
public final class Deck {
    private static final Random RANDOM = new SecureRandom();
    private final Deque<Integer> cards = new ArrayDeque<>();

    public Deck() {
        List<Integer> all = new ArrayList<>(52);
        for (int card = 0; card < 52; card++) {
            all.add(card);
        }
        Collections.shuffle(all, RANDOM);
        cards.addAll(all);
    }

    /** A deck that deals these cards first, then the rest shuffled. For tests. */
    public static Deck stacked(int... first) {
        Deck deck = new Deck();
        for (int i = first.length - 1; i >= 0; i--) {
            deck.cards.remove(first[i]);
            deck.cards.addFirst(first[i]);
        }
        return deck;
    }

    public int draw() {
        return cards.poll();
    }
}
