package io.github.efkrdnz.blockphone.client.maps;

import net.minecraft.client.gui.DrawContext;

/** Small pixel icons for the Maps app, drawn from text patterns ('o' = colour). */
final class MapIcons {
    static final String[] PLUS = {"...o...", "...o...", "...o...", "ooooooo", "...o...", "...o...", "...o..."};
    static final String[] LIST = {"o.ooooo", ".......", "o.ooooo", ".......", "o.ooooo", ".......", "o.ooooo"};
    static final String[] CENTER = {"...o...", "..ooo..", ".o...o.", "oo.o.oo", ".o...o.", "..ooo..", "...o..."};
    static final String[] TRASH = {"..ooo..", "ooooooo", ".o.o.o.", ".o.o.o.", ".o.o.o.", ".o.o.o.", "..ooo.."};

    private MapIcons() {
    }

    static void draw(DrawContext ctx, String[] icon, int x, int y, int color) {
        for (int row = 0; row < icon.length; row++) {
            for (int col = 0; col < icon[row].length(); col++) {
                if (icon[row].charAt(col) == 'o') {
                    ctx.fill(x + col, y + row, x + col + 1, y + row + 1, color);
                }
            }
        }
    }

    /** A place marker: a pin of the place's colour with a dark outline, its point at (x, y). */
    static void pin(DrawContext ctx, int x, int y, int color) {
        ctx.fill(x - 3, y - 8, x + 4, y - 3, 0xFF000000);
        ctx.fill(x - 2, y - 9, x + 3, y - 2, 0xFF000000);
        ctx.fill(x - 1, y - 2, x + 2, y, 0xFF000000);
        ctx.fill(x - 2, y - 8, x + 3, y - 3, color);
        ctx.fill(x - 1, y - 3, x + 2, y - 1, color);
        ctx.fill(x, y - 1, x + 1, y, color);
        ctx.fill(x - 1, y - 7, x, y - 6, 0x80FFFFFF);
    }
}
