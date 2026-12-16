package io.github.efkrdnz.blocksocial.client.web;

import io.github.efkrdnz.blockphone.client.api.PhoneAppearance;
import io.github.efkrdnz.blockphone.client.screen.ModernUi;
import io.github.efkrdnz.blocksocial.client.ui.SocialScreen;
import java.util.function.IntConsumer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;

/** BlockWeb screens with shared pieces, such as the row of site colours to pick from. */
abstract class WebScreen extends SocialScreen {
    protected boolean unlisted;

    protected void visibility(DrawContext ctx, int x, int y, int mouseX, int mouseY) {
        var button = new io.github.efkrdnz.blockphone.client.screen.PixelButton(x, y, frame.screenWidth() - 8, 13);
        button.draw(ctx, textRenderer, Text.literal(unlisted ? "Unlisted (link only)" : "Public directory"),
                secondary(), mouseX, mouseY);
        hit(x, y, button.width(), 13, () -> unlisted = !unlisted);
    }

    static final int SWATCH = 11;

    protected WebScreen(Text title, Screen parent) {
        super(title, parent, WebHomeScreen.ACCENT);
    }

    /** The site colours in a row, the selected one framed in white. */
    protected void drawSwatches(DrawContext ctx, int x, int y, int selected, IntConsumer onPick) {
        for (int i = 0; i < WebMarkup.COLORS.length; i++) {
            int sx = x + i * (SWATCH + 2);
            if (PhoneAppearance.modern()) {
                ModernUi.round(ctx, sx + 1, y + 1, SWATCH - 2, SWATCH - 2, 4, WebMarkup.COLORS[i]);
                if (i == selected) {
                    ModernUi.stroke(ctx, sx - 1, y - 1, SWATCH + 2, SWATCH + 2, 6, ModernUi.colors().ink());
                }
            } else {
                ctx.fill(sx, y, sx + SWATCH, y + SWATCH, i == selected ? 0xFFFFFFFF : 0xFF0B0B10);
                ctx.fill(sx + 1, y + 1, sx + SWATCH - 1, y + SWATCH - 1, WebMarkup.COLORS[i]);
            }
            int index = i;
            hit(sx, y, SWATCH, SWATCH, () -> onPick.accept(index));
        }
    }

    @Override
    protected int renderScrolled(DrawContext ctx, int left, int top, int width, int mouseX, int mouseY) {
        return 0;
    }

    @Override
    protected boolean statusInList() {
        return false;
    }
}
