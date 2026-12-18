package io.github.efkrdnz.blockphone.client.games;

import io.github.efkrdnz.blockphone.chess.ChessBot;
import net.minecraft.client.gui.DrawContext;

/** Twelve-pixel portraits, shared by the opponent picker and the clock. */
enum BotPortrait {
    PIP(0xFFFFCA56, // bunny
            "..##....##..",
            ".#++#..#++#.",
            ".#++#..#++#.",
            ".#++####++#.",
            "..########..",
            ".##########.",
            ".##@####@##.",
            ".##@####@##.",
            ".#++****++#.",
            "..***@@***..",
            "...******...",
            "....####...."),
    EMBER(0xFFFF784F, // fox
            "#..........#",
            "##........##",
            "#@##....##@#",
            "#@@######@@#",
            ".##########.",
            ".##########.",
            ".*@@####@@*.",
            ".***####***.",
            "..***##***..",
            "...**@@**...",
            "....****....",
            ".....**....."),
    SAGE(0xFF79E0B6, // owl
            ".#........#.",
            ".###....###.",
            ".##########.",
            ".#***##***#.",
            "#**********#",
            "#**@@**@@**#",
            "#**@@**@@**#",
            ".#***++***#.",
            ".####++####.",
            "..##****##..",
            "...##**##...",
            "....####...."),
    ONYX(0xFFBCA0FF, // crowned automaton
            ".....++.....",
            ".+...++...+.",
            ".++..++..++.",
            ".++++++++++.",
            "..########..",
            ".##########.",
            ".#@@@@@@@@#.",
            "##@**@@**@##",
            "##@@@@@@@@##",
            ".##########.",
            "..##@@@@##..",
            "...######...");

    final int color;
    private final String[] rows;

    BotPortrait(int color, String... rows) {
        this.color = color;
        this.rows = rows;
    }

    static BotPortrait of(ChessBot bot) {
        return switch (bot) {
            case PIP -> PIP;
            case EMBER -> EMBER;
            case SAGE -> SAGE;
            case ONYX -> ONYX;
        };
    }

    void draw(DrawContext ctx, int x, int y, float scale) {
        ctx.getMatrices().push();
        ctx.getMatrices().translate(x, y, 0);
        ctx.getMatrices().scale(scale, scale, 1);
        for (int r = 0; r < rows.length; r++) {
            String row = rows[r];
            for (int c = 0; c < row.length();) {
                int start = c;
                char pixel = row.charAt(c++);
                while (c < row.length() && row.charAt(c) == pixel) c++;
                if (pixel == '.') continue;
                int ink = switch (pixel) {
                    case '@' -> 0xFF0A101A;
                    case '*' -> 0xFFFFF6E3;
                    case '+' -> 0xFFFFAD82;
                    default -> color;
                };
                ctx.fill(start, r, c, r + 1, ink);
            }
        }
        ctx.getMatrices().pop();
    }
}
