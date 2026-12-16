package io.github.efkrdnz.blockcasino.client;

import io.github.efkrdnz.blockcasino.game.Cards;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;

/** Pixel-art playing cards and casino chips. */
public final class CardArt {
    public static final int CARD_W = 22;
    public static final int CARD_H = 30;
    public static final long[] CHIPS = {1, 5, 25, 100, 500};

    private static final int OUTLINE = 0xFF26242B;
    private static final int PAPER = 0xFFF6F2E8;
    /** Four colours, so clubs don't pass for spades nor diamonds for hearts. */
    private static final int SPADE_NAVY = 0xFF232A54;
    private static final int HEART_RED = 0xFFEF1A51;
    private static final int CLUB_TEAL = 0xFF074340;
    private static final int DIAMOND_ORANGE = 0xFFEF5925;
    private static final int BACK = 0xFFA8243A;
    private static final int BACK_LIGHT = 0xFFC9455A;

    private static final String[][] SUITS = {
            {"..o..", ".ooo.", "ooooo", "ooooo", "..o..", ".ooo."},
            {".o.o.", "ooooo", "ooooo", ".ooo.", "..o..", "....."},
            {"..o..", ".ooo.", "ooooo", ".ooo.", "..o..", "....."},
            // Clubs: three round leaves, the top one set apart from the two at the sides.
            {".ooo.", ".ooo.", "oo.oo", "ooooo", "..o..", ".ooo."},
    };

    private CardArt() {
    }

    /**
     * Draws a card with its top-left corner at (x, y). {@code squeeze} from 0 to 1 narrows it
     * around its middle, for turning it over; {@link Cards#HIDDEN} draws the back.
     */
    public static void card(DrawContext ctx, TextRenderer font, float x, float y, int card, float squeeze) {
        var m = ctx.getMatrices();
        m.push();
        m.translate(x + CARD_W / 2f, y + CARD_H / 2f, 0);
        m.scale(Math.max(0.02f, squeeze), 1, 1);
        m.translate(-CARD_W / 2f, -CARD_H / 2f, 0);
        // Soft shadow on the felt.
        Shapes.rounded(ctx, 1, 2, CARD_W + 1, CARD_H + 2, 0x55000000);
        Shapes.rounded(ctx, 0, 0, CARD_W, CARD_H, OUTLINE);
        if (card == Cards.HIDDEN) {
            back(ctx);
        } else {
            face(ctx, font, card);
        }
        m.pop();
    }

    private static void face(DrawContext ctx, TextRenderer font, int card) {
        Shapes.rounded(ctx, 1, 1, CARD_W - 1, CARD_H - 1, PAPER);
        int color = switch (Cards.suit(card)) {
            case Cards.HEARTS -> HEART_RED;
            case Cards.DIAMONDS -> DIAMOND_ORANGE;
            case Cards.CLUBS -> CLUB_TEAL;
            default -> SPADE_NAVY;
        };
        String rank = Cards.rankName(card);
        String[] suit = SUITS[Cards.suit(card)];
        ctx.drawText(font, rank, 3, 3, color, false);
        Shapes.pattern(ctx, suit, 3, 12, 1, color);
        // Big pip in the lower right half.
        Shapes.pattern(ctx, suit, 10, 12, 2, color);
    }

    private static void back(DrawContext ctx) {
        Shapes.rounded(ctx, 1, 1, CARD_W - 1, CARD_H - 1, PAPER);
        ctx.fill(2, 2, CARD_W - 2, CARD_H - 2, BACK);
        for (int y = 3; y < CARD_H - 3; y++) {
            for (int x = 3; x < CARD_W - 3; x++) {
                if ((x + y) % 4 == 0 || (x - y + 64) % 4 == 0) {
                    ctx.fill(x, y, x + 1, y + 1, BACK_LIGHT);
                }
            }
        }
    }

    public static int chipColor(long value) {
        if (value >= 500) {
            return 0xFF6B2C91;
        }
        if (value >= 100) {
            return 0xFF26262C;
        }
        if (value >= 25) {
            return 0xFF2E7D3A;
        }
        if (value >= 5) {
            return 0xFFC62832;
        }
        return 0xFFE9E6DE;
    }

    /** A chip seen from above, centred on (cx, cy), with its value written on it if {@code label}. */
    public static void chip(DrawContext ctx, TextRenderer font, float cx, float cy, float r, long value, boolean label) {
        int color = chipColor(value);
        int stripe = value < 5 ? 0xFF2F5FB3 : 0xFFF4F1EA;
        Shapes.disc(ctx, cx, cy + 1, r, 0x66000000);
        Shapes.disc(ctx, cx, cy, r, 0xFF141418);
        Shapes.disc(ctx, cx, cy, r - 1, color);
        for (int i = 0; i < 6; i++) {
            Shapes.arc(ctx, cx, cy, r * 0.62f, r - 1, i * 60 - 12, i * 60 + 12, stripe);
        }
        Shapes.disc(ctx, cx, cy, r * 0.58f, Shapes.mix(color, 0xFFFFFFFF, value < 5 ? 0 : 0.12f));
        if (label) {
            String text = shortValue(value);
            float scale = r >= 9 ? 0.75f : 0.5f;
            var m = ctx.getMatrices();
            m.push();
            m.translate(cx, cy, 0);
            m.scale(scale, scale, 1);
            ctx.drawText(font, text, -font.getWidth(text) / 2, -3, value < 5 ? 0xFF22222A : 0xFFFFFFFF, false);
            m.pop();
        }
    }

    /** A stack of chips making up {@code amount}, bottom at (cx, cy), biggest chips at the bottom. */
    public static void stack(DrawContext ctx, TextRenderer font, float cx, float cy, float r, long amount) {
        int drawn = 0;
        long left = amount;
        for (int i = CHIPS.length - 1; i >= 0 && drawn < 12; i--) {
            while (left >= CHIPS[i] && drawn < 12) {
                left -= CHIPS[i];
                boolean top = left == 0 || drawn == 11;
                chip(ctx, font, cx, cy - drawn * 2.5f, r, CHIPS[i], top);
                drawn++;
            }
        }
    }

    /** "5", "250", "1.5k". */
    public static String shortValue(long value) {
        if (value < 1000) {
            return Long.toString(value);
        }
        if (value % 1000 == 0) {
            return value / 1000 + "k";
        }
        return String.format(java.util.Locale.ROOT, "%.1fk", value / 1000.0);
    }
}
