package io.github.efkrdnz.blockcasino.client;

import io.github.efkrdnz.blockphone.client.api.PhoneAppearance;
import io.github.efkrdnz.blockphone.client.screen.ModernIcons;
import io.github.efkrdnz.blockphone.client.screen.ModernUi;
import io.github.efkrdnz.blockphone.client.screen.PhoneText;
import io.github.efkrdnz.blockbank.client.BankClient;
import io.github.efkrdnz.blockbank.client.Money;
import io.github.efkrdnz.blockcasino.game.Cards;
import io.github.efkrdnz.blockphone.client.api.HandheldView;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;
import net.minecraft.util.Util;

/** The Casino on the phone in hand: sideways, your balance, and a nudge to open the big phone to play. */
public class CasinoHandheldView implements HandheldView {
    @Override
    public boolean landscape() {
        return true;
    }

    @Override
    public void render(DrawContext ctx, int width, int height) {
        TextRenderer font = MinecraftClient.getInstance().textRenderer;
        boolean sky = PhoneAppearance.modern();
        if (sky) {
            ctx.fillGradient(0, 0, width, height, 0xFF194364, 0xFF151930);
            ModernUi.round(ctx, 1, 0, width - 2, 14, 5, 0xFF10182D);
            ModernIcons.title(ctx, CasinoClient.APP, 18, 3);
            ctx.drawText(font, Text.translatable("app.blockcasino.casino"), 18, 3, 0xFFDAECFF, false);
        } else {
            ctx.fillGradient(0, 0, width, height, 0xFF1C6A3B, 0xFF0F3E22);
            ctx.fill(0, 0, width, 14, 0xFF1A0B10);
            ctx.drawText(font, Text.translatable("app.blockcasino.casino"), 4, 3, CasinoScreen.GOLD, true);
        }
        String amount = BankClient.known() ? Money.number(BankClient.balance()) : "...";
        ctx.drawText(font, amount, width - 4 - font.getWidth(amount), 3, 0xFFFFFFFF, true);
        float wobble = (float) Math.sin(Util.getMeasuringTimeMs() / 400.0) * 1.5f;
        CardArt.card(ctx, font, width / 2f - 24, 22 + wobble, Cards.of(1, Cards.SPADES), 1);
        CardArt.card(ctx, font, width / 2f + 2, 22 - wobble, Cards.of(13, Cards.HEARTS), 1);
        Text hint = Text.translatable("casino.blockcasino.hand_hint");
        if (sky) {
            ModernUi.round(ctx, 4, height - 16, width - 8, 14, 6, 0xFF273D62);
            PhoneText.drawCenteredFitted(ctx, font, hint, width / 2, height - 12, width - 16, 0xFFCAEDFF, false);
        } else {
            ctx.drawText(font, hint, (width - font.getWidth(hint)) / 2, height - 12, 0xFFE9DCA6, false);
        }
    }

    @Override
    public Screen openFullScreen(Screen home) {
        return new CasinoScreen(home);
    }
}
