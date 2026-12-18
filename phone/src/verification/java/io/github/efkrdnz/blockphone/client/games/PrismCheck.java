package io.github.efkrdnz.blockphone.client.games;

import java.util.Random;

public final class PrismCheck {
    private static void check(boolean condition) {
        if (!condition) throw new AssertionError("Prism Pop rule failed");
    }

    private static PrismBoard fixedDeal(int shape) {
        return new PrismBoard(new Random() {
            @Override
            public int nextInt(int bound) {
                return bound == 4 ? 0 : shape;
            }
        });
    }

    public static void main(String[] args) {
        var corner = PrismBoard.shape("X.", "XX");
        check(corner.rotate().equals(PrismBoard.shape("XX", "X.")));
        check(corner.rotate().rotate().rotate().rotate().equals(corner));

        PrismBoard singles = fixedDeal(0);
        check(singles.place(0, -1, 0, 1) == null);
        check(singles.place(0, 0, 8, 1) == null);
        for (int i = 0; i < 7; i++) {
            singles.place(i * 2 % 3, i, 7, 1);
            singles.place((i * 2 + 1) % 3, 7, i, 2);
        }
        check(singles.score() == 14 && singles.piece(0) == null);
        check(singles.place(2, 7, 0, 1) == null && singles.score() == 14);
        var preview = singles.preview(singles.target(2, 7, 7));
        check(preview.lines() == 2 && Long.bitCount(preview.cells()) == 15);
        check(singles.color(7, 0) == 2 && singles.color(0, 7) == 1);
        check(singles.place(2, 7, 7, 1).equals(preview));
        check(singles.score() == 55 && singles.combo() == 1);
        check(singles.color(7, 0) == 0 && singles.color(0, 7) == 0);
        singles.place(2, 7, 7, 1);
        check(singles.combo() == 0 && singles.score() == 56);

        PrismBoard bars = fixedDeal(3);
        check(bars.place(0, 5, 0, 1) == null);
        bars.place(0, 0, 0, 1);
        bars.place(1, 0, 1, 1);
        bars.place(2, 4, 0, 1);
        bars.place(0, 4, 1, 1);
        check(bars.combo() == 2 && bars.score() == 46);

        PrismBoard squares = fixedDeal(7);
        squares.place(0, 0, 0, 1);
        squares.place(1, 3, 0, 1);
        squares.place(2, 0, 3, 1);
        check(!squares.over());
        squares.place(1, 3, 3, 1);
        check(squares.over() && squares.score() == 36);
        for (int seed = 0; seed < 100; seed++) checkRound(seed);
        System.out.println("Prism Pop rules passed");
    }

    /** Play to exhaustion and independently count full lines on the visible board. */
    private static void checkRound(int seed) {
        var game = new PrismBoard(new Random(seed));
        for (int turn = 0; turn < 1000; turn++) {
            int slot = 0;
            while (slot < 3 && !game.playable(slot)) slot++;
            if (slot == 3) {
                check(game.over() && turn > 0);
                return;
            }
            check(!game.over());
            int position = 0;
            while (position < 64 && !game.fits(game.target(slot, position % 8, position / 8))) position++;
            check(position < 64);
            int x = position % 8, y = position / 8;
            long target = game.target(slot, x, y);
            int[] rows = new int[8], columns = new int[8];
            boolean[][] filled = new boolean[8][8];
            for (int r = 0; r < 8; r++) {
                for (int c = 0; c < 8; c++) {
                    filled[r][c] = game.color(c, r) != 0 || (target & PrismBoard.bit(c, r)) != 0;
                    if (filled[r][c]) {
                        rows[r]++;
                        columns[c]++;
                    }
                }
            }
            game.place(slot, x, y, slot + 1);
            for (int r = 0; r < 8; r++) {
                for (int c = 0; c < 8; c++) {
                    boolean remains = filled[r][c] && rows[r] < 8 && columns[c] < 8;
                    check(remains == (game.color(c, r) != 0));
                }
            }
        }
        throw new AssertionError("Round failed to finish for seed " + seed);
    }
}
