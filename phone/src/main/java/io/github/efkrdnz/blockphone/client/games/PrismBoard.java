package io.github.efkrdnz.blockphone.client.games;

import java.util.random.RandomGenerator;

/** The low bit is the top left square. A line clear removes the union of both axes. */
final class PrismBoard {
    static final int SIZE = 8;
    private static final long COLUMN = 0x0101010101010101L;
    private static final Piece[] SHAPES = {
            shape("X"), shape("XX"), shape("XXX"), shape("XXXX"), shape("XXXXX"),
            shape("XX", "XX"), shape("XXX", "XXX"), shape("XXX", "XXX", "XXX"),
            shape("X.", "XX"), shape("X..", "X..", "XXX"), shape(".X.", "XXX"),
            shape("XX.", ".XX"), shape(".XX", "XX."), shape("X.", "X.", "XX"),
            shape(".X", ".X", "XX"), shape("X.", ".X")
    };

    record Piece(int width, int height, long mask) {
        Piece rotate() {
            long rotated = 0;
            for (int y = 0; y < height; y++) {
                for (int x = 0; x < width; x++) {
                    if ((mask & bit(x, y)) != 0) rotated |= bit(height - 1 - y, x);
                }
            }
            return new Piece(height, width, rotated);
        }
    }

    static Piece shape(String... rows) {
        long mask = 0;
        for (int y = 0; y < rows.length; y++) {
            for (int x = 0; x < rows[y].length(); x++) {
                if (rows[y].charAt(x) == 'X') mask |= bit(x, y);
            }
        }
        return new Piece(rows[0].length(), rows.length, mask);
    }

    static long bit(int x, int y) {
        return 1L << (y * SIZE + x);
    }

    private final RandomGenerator random;
    private final Piece[] tray = new Piece[3];
    private final int[] colors = new int[64];
    private long occupied;
    private int score;
    private int combo;

    PrismBoard(RandomGenerator random) {
        this.random = random;
        deal();
    }

    private void deal() {
        for (int slot = 0; slot < tray.length; slot++) {
            Piece piece = SHAPES[random.nextInt(SHAPES.length)];
            for (int turns = random.nextInt(4); turns > 0; turns--) piece = piece.rotate();
            tray[slot] = piece;
        }
    }

    Piece piece(int slot) { return tray[slot]; }
    int score() { return score; }
    int combo() { return combo; }
    int color(int x, int y) { return colors[y * SIZE + x]; }

    long target(int slot, int x, int y) {
        Piece piece = tray[slot];
        if (piece == null || x < 0 || y < 0 || x > SIZE - piece.width || y > SIZE - piece.height) return 0;
        return piece.mask << (y * SIZE + x);
    }

    boolean fits(long target) {
        return target != 0 && (target & occupied) == 0;
    }

    boolean playable(int slot) {
        if (tray[slot] == null) return false;
        for (int y = 0; y < SIZE; y++) {
            for (int x = 0; x < SIZE; x++) {
                if (fits(target(slot, x, y))) return true;
            }
        }
        return false;
    }

    boolean over() {
        return !playable(0) && !playable(1) && !playable(2);
    }

    record Clear(long cells, int lines) {}

    Clear preview(long target) {
        long filled = occupied | target;
        long cells = 0;
        int lines = 0;
        for (int i = 0; i < SIZE; i++) {
            long row = 255L << (i * SIZE);
            long column = COLUMN << i;
            if ((filled & row) == row) {
                cells |= row;
                lines++;
            }
            if ((filled & column) == column) {
                cells |= column;
                lines++;
            }
        }
        return new Clear(cells, lines);
    }

    Clear place(int slot, int x, int y, int color) {
        long target = target(slot, x, y);
        if (!fits(target)) return null;
        Clear clear = preview(target);
        occupied = (occupied | target) & ~clear.cells;
        for (int i = 0; i < colors.length; i++) {
            long bit = 1L << i;
            if ((clear.cells & bit) != 0) colors[i] = 0;
            else if ((target & bit) != 0) colors[i] = color;
        }
        combo = clear.lines == 0 ? 0 : combo + 1;
        score += Long.bitCount(target) + 10 * clear.lines * clear.lines * combo;
        tray[slot] = null;
        if (tray[0] == null && tray[1] == null && tray[2] == null) deal();
        return clear;
    }
}
