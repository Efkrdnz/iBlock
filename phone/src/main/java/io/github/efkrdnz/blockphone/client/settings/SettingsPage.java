package io.github.efkrdnz.blockphone.client.settings;

import io.github.efkrdnz.blockphone.client.screen.ModernIcons;
import io.github.efkrdnz.blockphone.client.screen.ModernUi;
import io.github.efkrdnz.blockphone.client.screen.ScrollingAppScreen;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;

/** Navigation and list details shared by the phone's own settings pages. */
abstract class SettingsPage extends ScrollingAppScreen {
    SettingsPage(Text title, Screen parent) {
        super(title, parent, SettingsScreen.ACCENT);
    }

    @Override
    protected boolean lightContent() {
        return true;
    }

    @Override
    protected int titleLeftInset() {
        return frame.modern() && parent instanceof SettingsScreen ? 11 : 0;
    }

    @Override
    protected void renderFixed(DrawContext ctx, int mouseX, int mouseY) {
        if (titleLeftInset() > 0) {
            int x = frame.screenLeft();
            int y = frame.contentTop();
            if (hovered(x, y, 14, TITLE_BAR, mouseX, mouseY)) {
                ModernUi.round(ctx, x + 2, y + 1, 12, 11, 5, ModernUi.colors().tint());
            }
            chevron(ctx, x + 6, y + 3, -1, ModernUi.colors().blue());
            hit(x, y, 14, TITLE_BAR, this::close);
        }
    }

    static void chevron(DrawContext ctx, int x, int y, int direction, int color) {
        var symbol = direction < 0 ? ModernIcons.Symbol.BACK : ModernIcons.Symbol.FORWARD;
        symbol.draw(ctx, x - (direction < 0 ? 2 : 5), y - 1, 9, color);
    }

    static void check(DrawContext ctx, int x, int y, int color) {
        if (color == ModernUi.colors().blue()) {
            ModernIcons.Symbol.CHECK.draw(ctx, x - 1, y - 1, 10, color);
            return;
        }
        for (int i = 0; i < 8; i++) {
            int dy = 5 - Math.abs(i - 2);
            ctx.fill(x + i, y + dy, x + i + 1, y + dy + 2, color);
        }
    }

    /** Consecutive rows share a card. Only the outer corners are rounded. */
    static void groupRow(DrawContext ctx, int x, int y, int w, int h, boolean first, boolean last, boolean hover) {
        int fill = hover ? ModernUi.colors().tint() : ModernUi.colors().card();
        ModernUi.round(ctx, x, y, w, h, 7, fill);
        if (!first) {
            ctx.fill(x, y, x + w, y + 7, fill);
            ctx.fill(x + 6, y, x + w - 5, y + 1, ModernUi.colors().line());
        }
        if (!last) {
            ctx.fill(x, y + h - 7, x + w, y + h, fill);
        }
    }

    static void drawSwitch(DrawContext ctx, int x, int y, boolean on) {
        ModernUi.round(ctx, x, y, 21, 12, 6, on ? 0xFF119769 : 0xFFA6B4C7);
        ModernUi.round(ctx, x + (on ? 10 : 1), y + 1, 10, 10, 5, 0xFFFFFFFF);
    }
}
