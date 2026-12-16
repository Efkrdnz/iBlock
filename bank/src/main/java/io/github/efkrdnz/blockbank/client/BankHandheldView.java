package io.github.efkrdnz.blockbank.client;

import io.github.efkrdnz.blockphone.client.api.PhoneAppearance;
import io.github.efkrdnz.blockphone.client.screen.ModernUi;
import com.google.gson.JsonObject;
import io.github.efkrdnz.blockphone.client.api.HandheldView;
import io.github.efkrdnz.blockphone.client.api.PhoneNav;
import java.util.List;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;

/** The Bank on the phone in hand: the balance and the latest transactions. Up and Down scroll. */
public class BankHandheldView implements HandheldView {
    private int first;

    public BankHandheldView() {
        if (BankClient.available()) {
            BankClient.refresh();
        }
    }

    @Override
    public void render(DrawContext ctx, int width, int height) {
        TextRenderer font = MinecraftClient.getInstance().textRenderer;
        boolean sky = PhoneAppearance.modern();
        ctx.fill(0, 0, width, height, sky ? ModernUi.colors().bg() : 0xFF15151C);
        if (sky) BankScreen.balanceCard(ctx, 1, 1, width - 2, 29);
        else ctx.fill(0, 0, width, 30, 0xFF17583D);
        if (!BankClient.available()) {
            ctx.drawText(font, Text.translatable("app.blockbank.bank"), 4, 4, 0xFFFFFFFF, true);
            ctx.drawText(font, Text.translatable("bank.blockbank.hand_unavailable"), 4, 36, sky ? ModernUi.colors().muted() : 0xFF9090A0, false);
            return;
        }
        ctx.drawText(font, Text.translatable("bank.blockbank.balance"), 4, 3, 0xFFB8E8CC, false);
        String amount = BankClient.known() ? Money.number(BankClient.balance()) : "...";
        ctx.drawText(font, amount, 4, 15, 0xFFFFFFFF, true);
        ctx.fill(width - 12, 16, width - 6, 22, 0xFF3BD67A);
        ctx.fill(width - 11, 17, width - 7, 21, 0xFF8BF0B4);
        List<JsonObject> history = BankClient.history();
        first = Math.max(0, Math.min(first, history.size() - 1));
        int y = 32;
        for (int i = first; i < history.size() && y + Statement.ROW <= height; i++) {
            Statement.draw(ctx, font, history.get(i), 0, y, width, 0xFFFFFFFF, 0xFF9090A0);
            y += Statement.ROW;
        }
        if (history.isEmpty()) {
            ctx.drawText(font, Text.translatable("bank.blockbank.hand_empty"), 4, 36, sky ? ModernUi.colors().muted() : 0xFF9090A0, false);
        }
    }

    @Override
    public boolean onNavigate(PhoneNav nav) {
        switch (nav) {
            case UP -> first = Math.max(0, first - 1);
            case DOWN -> first = Math.min(Math.max(0, BankClient.history().size() - 1), first + 1);
            case SELECT -> {
                if (BankClient.available()) {
                    BankClient.refresh();
                }
            }
            default -> {
                return false;
            }
        }
        return true;
    }

    @Override
    public Screen openFullScreen(Screen home) {
        return new BankScreen(home);
    }
}
