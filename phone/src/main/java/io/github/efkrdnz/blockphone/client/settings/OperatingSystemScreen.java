package io.github.efkrdnz.blockphone.client.settings;

import io.github.efkrdnz.blockphone.client.api.PhoneAppearance;
import io.github.efkrdnz.blockphone.client.screen.ModernUi;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;

/** The preview cards work from either interface. Selection applies immediately. */
public final class OperatingSystemScreen extends SettingsPage {
    public OperatingSystemScreen(Screen parent) {
        super(Text.translatable("settings.blockphone.os"), parent);
    }

    static Text name(boolean sky) {
        return Text.translatable(sky ? "settings.blockphone.os.sky" : "settings.blockphone.os.classic");
    }

    @Override
    protected int renderScrolled(DrawContext ctx, int left, int top, int width, int mouseX, int mouseY) {
        int y = top + 7;
        for (int i = 0; i < 2; i++) {
            boolean sky = i == 0;
            boolean active = sky == frame.modern();
            int x = left + 5;
            int w = width - 10;
            boolean over = hovered(x, y, w, 54, mouseX, mouseY);
            if (frame.modern()) {
                ModernUi.round(ctx, x, y, w, 54, 8, over || active ? ModernUi.colors().tint() : ModernUi.colors().card());
                ModernUi.stroke(ctx, x, y, w, 54, 8, active ? ModernUi.colors().blue() : ModernUi.colors().line());
            } else {
                ctx.fill(x, y, x + w, y + 54, active ? 0xFF5BD75B : 0xFF474757);
                ctx.fill(x + 1, y + 1, x + w - 1, y + 53, over ? 0xFF313142 : CARD);
            }
            preview(ctx, x + 7, y + 7, sky);
            int ink = frame.modern() ? ModernUi.colors().ink() : TEXT;
            int tint = frame.modern() ? ModernUi.colors().muted() : MUTED;
            ctx.drawText(textRenderer, name(sky), x + 36, y + 9, ink, false);
            ctx.drawText(textRenderer, Text.translatable(sky ? "settings.blockphone.os.pro" : "settings.blockphone.os.standard"),
                    x + 36, y + 21, tint, false);
            if (active) {
                int accent = frame.modern() ? ModernUi.colors().blue() : 0xFF5BD75B;
                check(ctx, x + 36, y + 36, accent);
                ctx.drawText(textRenderer, Text.translatable("settings.blockphone.os.active"), x + 47, y + 35, accent, false);
            }
            hit(x, y, w, 54, () -> {
                if (PhoneAppearance.modern() != sky) {
                    PhoneAppearance.setModern(sky);
                    scroll = 0;
                    clearAndInit();
                }
            });
            y += 60;
        }
        y += drawWrapped(ctx, Text.translatable("settings.blockphone.os.hint"), left + 8, y + 2, width - 16,
                frame.modern() ? ModernUi.colors().muted() : MUTED);
        return y - top + 9;
    }

    private void preview(DrawContext ctx, int x, int y, boolean sky) {
        ModernUi.round(ctx, x, y, 22, 40, sky ? 5 : 1, 0xFF152136);
        ModernUi.round(ctx, x + 2, y + (sky ? 2 : 5), 18, sky ? 35 : 29, sky ? 3 : 0, sky ? 0xFFBBDDFC : 0xFF405481);
        ModernUi.round(ctx, x + 8, y + 3, 6, sky ? 2 : 1, 1, sky ? 0xFF101827 : 0xFF6D7790);
        for (int i = 0; i < 6; i++) {
            int color = switch (i % 3) {
                case 0 -> 0xFF1374E4;
                case 1 -> 0xFF33BE90;
                default -> 0xFFFF9969;
            };
            ModernUi.round(ctx, x + 4 + i % 3 * 5, y + 8 + i / 3 * 6, 4, 4, sky ? 2 : 0, color);
        }
        if (sky) {
            ModernUi.round(ctx, x + 4, y + 28, 14, 5, 2, 0xE8FFFFFF);
            ctx.fill(x + 8, y + 35, x + 14, y + 36, ModernUi.colors().ink());
        } else {
            ctx.fill(x + 10, y + 36, x + 12, y + 38, 0xFFA4A4B2);
        }
    }
}
