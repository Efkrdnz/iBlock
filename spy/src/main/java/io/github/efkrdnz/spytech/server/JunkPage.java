package io.github.efkrdnz.spytech.server;

import io.github.efkrdnz.blocktech.net.TechPayloads;
import net.minecraft.block.MapColor;
import net.minecraft.util.math.random.Random;

/** The page a hacked printer prints: green static with HACKED written across it. */
final class JunkPage {
    private static final String[] LETTERS = {
            // H, A, C, K, E, D, 5 × 7 each
            "X...X|X...X|X...X|XXXXX|X...X|X...X|X...X",
            ".XXX.|X...X|X...X|XXXXX|X...X|X...X|X...X",
            ".XXXX|X....|X....|X....|X....|X....|.XXXX",
            "X...X|X..X.|X.X..|XX...|X.X..|X..X.|X...X",
            "XXXXX|X....|X....|XXXX.|X....|X....|XXXXX",
            "XXXX.|X...X|X...X|X...X|X...X|X...X|XXXX.",
    };

    private JunkPage() {
    }

    static byte[] make(Random random) {
        byte[] colors = new byte[TechPayloads.TILE_BYTES];
        byte[] noise = {
                color(MapColor.BLACK, 1), color(MapColor.BLACK, 2), color(MapColor.GREEN, 0),
                color(MapColor.DARK_GREEN, 0), color(MapColor.BLACK, 0),
        };
        for (int i = 0; i < colors.length; i++) {
            colors[i] = noise[random.nextInt(noise.length)];
        }
        // Scan lines.
        for (int y = 0; y < 128; y += 4) {
            for (int x = 0; x < 128; x++) {
                colors[y * 128 + x] = color(MapColor.BLACK, 0);
            }
        }
        // The word, 3 pixels a dot, on a black band.
        int scale = 3;
        int width = LETTERS.length * 6 * scale - scale;
        int left = (128 - width) / 2;
        int top = (128 - 7 * scale) / 2;
        for (int y = top - 6; y < top + 7 * scale + 6; y++) {
            for (int x = 0; x < 128; x++) {
                colors[y * 128 + x] = color(MapColor.BLACK, 2);
            }
        }
        byte ink = color(MapColor.EMERALD_GREEN, 2);
        for (int l = 0; l < LETTERS.length; l++) {
            String[] rows = LETTERS[l].split("\\|");
            for (int r = 0; r < 7; r++) {
                for (int c = 0; c < 5; c++) {
                    if (rows[r].charAt(c) != 'X') {
                        continue;
                    }
                    for (int dy = 0; dy < scale; dy++) {
                        for (int dx = 0; dx < scale; dx++) {
                            int x = left + (l * 6 + c) * scale + dx;
                            int y = top + r * scale + dy;
                            colors[y * 128 + x] = ink;
                        }
                    }
                }
            }
        }
        return colors;
    }

    private static byte color(MapColor color, int shade) {
        return (byte) (color.id * 4 + shade);
    }
}
