package io.github.efkrdnz.blockcasino.client;

import io.github.efkrdnz.blockphone.client.api.PhoneAppearance;
import io.github.efkrdnz.blockphone.client.screen.ModernUi;
import io.github.efkrdnz.blockbank.client.Money;
import io.github.efkrdnz.blockcasino.game.Cards;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Util;
import net.minecraft.util.math.RotationAxis;

/** The Casino's front room: a tile for each game. */
public class LobbyPage extends CasinoPage {
    private static final int TILE_W = 168;
    private static final int TILE_H = 112;
    private static final int TILE_Y = 42;

    public LobbyPage(CasinoScreen screen) {
        super(screen);
    }

    @Override
    public Text title() {
        return Text.translatable("app.blockcasino.casino");
    }

    @Override
    public void renderBackground(DrawContext ctx, int x, int y, int width, int height) {
        Parlor.wall(ctx, x, y, width, height);
    }

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        int cx = CasinoScreen.CANVAS_W / 2;
        Parlor.neon(ctx, font, Text.translatable("casino.blockcasino.lobby.title"), cx, 12, 2);
        if (!CasinoClient.available()) {
            centered(ctx, Text.translatable("casino.blockcasino.unavailable"), cx, 100, 0xFFE0D6C8);
            return;
        }
        int left = cx - TILE_W - 8;
        int right = cx + 8;
        tile(ctx, left, mouseX, mouseY, 0xFF1C6A3C, 0xFF124A29,
                Text.translatable("casino.blockcasino.blackjack"), Text.translatable("casino.blockcasino.lobby.blackjack"));
        blackjackArt(ctx, left + TILE_W / 2, TILE_Y + 42);
        screen.hit(left, TILE_Y, TILE_W, TILE_H, () -> open(new BlackjackPage(screen)));

        tile(ctx, right, mouseX, mouseY, 0xFF4A2716, 0xFF2C160B,
                Text.translatable("casino.blockcasino.roulette"), Text.translatable("casino.blockcasino.lobby.roulette"));
        float spin = (Util.getMeasuringTimeMs() % 36_000L) / 100f;
        RouletteWheel.draw(ctx, font, right + TILE_W / 2f, TILE_Y + 41, 34, spin, -spin * 1.7f, 0.86f, -1);
        screen.hit(right, TILE_Y, TILE_W, TILE_H, () -> open(new RoulettePage(screen)));

        friends(ctx, cx, TILE_Y + TILE_H + 10, mouseX, mouseY);
        Text limits = Text.translatable("casino.blockcasino.lobby.limits", Money.number(screen.minBet), Money.number(screen.maxBet));
        centered(ctx, limits, cx, TILE_Y + TILE_H + 38, 0xFFB8A890);
    }

    /** The way to the tables with friends, with the number of invitations waiting. */
    private void friends(DrawContext ctx, int cx, int y, int mouseX, int mouseY) {
        int w = 2 * TILE_W + 16;
        int x = cx - w / 2;
        boolean over = hovered(x, y, w, 20, mouseX, mouseY);
        if (PhoneAppearance.modern()) {
            ModernUi.round(ctx, x, y, w, 20, 8, over ? 0xFF3A577C : 0xFF24385E);
            ModernUi.stroke(ctx, x, y, w, 20, 8, over ? 0xFFA9EBFF : 0xFF4E658D);
        } else {
            Shapes.rounded(ctx, x - 1, y - 1, x + w + 1, y + 21, over ? CasinoScreen.GOLD : 0xFF7A5A2A);
            ctx.fillGradient(x, y, x + w, y + 20, 0xFF3A2A5A, 0xFF22183A);
        }
        Text label = Text.translatable("casino.blockcasino.lobby.friends");
        ctx.drawText(font, label, cx - font.getWidth(label) / 2, y + 6, over ? CasinoScreen.GOLD : 0xFFFFFFFF, true);
        int invites = CasinoClient.invites().size();
        if (invites > 0) {
            String count = Integer.toString(invites);
            float bx = cx + font.getWidth(label) / 2f + 10;
            Shapes.disc(ctx, bx, y + 10, 6, 0xFFD83A3A);
            ctx.drawText(font, count, (int) bx - font.getWidth(count) / 2 + 1, y + 6, 0xFFFFFFFF, false);
        }
        screen.hit(x, y, w, 20, () -> open(new RoomsPage(screen)));
    }

    private void open(CasinoPage page) {
        screen.play(SoundEvents.UI_BUTTON_CLICK.value(), 1);
        screen.show(page);
    }

    private void tile(DrawContext ctx, int x, int mouseX, int mouseY, int top, int bottom, Text name, Text line) {
        boolean over = hovered(x, TILE_Y, TILE_W, TILE_H, mouseX, mouseY);
        int y = TILE_Y;
        if (PhoneAppearance.modern()) {
            boolean cards = x < CasinoScreen.CANVAS_W / 2;
            int accent = cards ? 0xFF56E5DA : 0xFFE1A4FF;
            ModernUi.round(ctx, x, y + 3, TILE_W, TILE_H, 10, 0x5407122B);
            ModernUi.round(ctx, x, y, TILE_W, TILE_H, 10, cards ? 0xFF144B62 : 0xFF463470);
            Shapes.disc(ctx, x + TILE_W / 2f, y + 41, 38, 0x19E2FFFF);
            ModernUi.round(ctx, x + 3, y + TILE_H - 31, TILE_W - 6, 28, 7, 0x75101936);
            ModernUi.stroke(ctx, x, y, TILE_W, TILE_H, 10, over ? 0xFFFFFFFF : accent);
        } else {
            Shapes.rounded(ctx, x - 1, y - 1, x + TILE_W + 1, y + TILE_H + 1, over ? CasinoScreen.GOLD : 0xFF7A5A2A);
            ctx.fillGradient(x, y, x + TILE_W, y + TILE_H, top, bottom);
            ctx.fill(x, y + TILE_H - 30, x + TILE_W, y + TILE_H, 0x80000000);
        }
        ctx.drawText(font, name, x + 8, y + TILE_H - 26, over ? CasinoScreen.GOLD : 0xFFFFFFFF, true);
        ctx.drawText(font, line, x + 8, y + TILE_H - 14, 0xFFC8BCA8, false);
    }

    private void blackjackArt(DrawContext ctx, int cx, int cy) {
        var m = ctx.getMatrices();
        int[] cards = {Cards.of(1, Cards.SPADES), Cards.of(13, Cards.HEARTS)};
        float[] angles = {-12, 10};
        for (int i = 0; i < 2; i++) {
            m.push();
            m.translate(cx - 12 + i * 14, cy + 4, 0);
            m.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(angles[i]));
            m.scale(1.5f, 1.5f, 1);
            CardArt.card(ctx, font, -CardArt.CARD_W / 2f, -CardArt.CARD_H / 2f, cards[i], 1);
            m.pop();
        }
        CardArt.stack(ctx, font, cx + 44, cy + 18, 8, 130);
    }
}
