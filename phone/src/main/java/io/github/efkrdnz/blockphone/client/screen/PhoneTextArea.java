package io.github.efkrdnz.blockphone.client.screen;

import io.github.efkrdnz.blockphone.client.api.PhoneAppearance;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.widget.EditBoxWidget;
import net.minecraft.text.Text;

/**
 * A multi-line text box for phone screens: vanilla's editing (cursor, selection, copy and
 * paste), drawn flat to match the phone, with a slim scrollbar inside its bounds. Screens
 * that extend {@link ScrollingAppScreen} should pass mouse scrolling on to it.
 */
public class PhoneTextArea extends EditBoxWidget {
    public PhoneTextArea(TextRenderer font, int x, int y, int width, int height, Text placeholder) {
        super(font, x, y, width, height, placeholder, placeholder);
    }

    /** Adds text at the end, on a new line if needed, and scrolls to it. */
    public void appendLine(String line) {
        String text = getText();
        setText(text.isEmpty() || text.endsWith("\n") ? text + line : text + "\n" + line);
        setScrollY(getMaxScrollY());
    }

    @Override
    protected void drawBox(DrawContext ctx) {
        if (PhoneAppearance.modern()) {
            // Vanilla draws the editable text and caret in white.
            ModernUi.round(ctx, getX(), getY(), getWidth(), getHeight(), 6, 0xFF17263D);
            ModernUi.stroke(ctx, getX(), getY(), getWidth(), getHeight(), 6, isFocused() ? ModernUi.colors().blue() : 0xFF3A5376);
            return;
        }
        ctx.fill(getX(), getY(), getX() + getWidth(), getY() + getHeight(), 0xFF1A1A22);
    }

    @Override
    protected void renderOverlay(DrawContext ctx) {
        int max = getMaxScrollY();
        if (max <= 0) {
            return;
        }
        int h = getHeight();
        int thumb = Math.max(10, h * h / (getContentsHeight() + 8));
        int y = getY() + (int) ((h - thumb) * (getScrollY() / max));
        ctx.fill(getX() + getWidth() - 2, y, getX() + getWidth() - 1, y + thumb, 0x80FFFFFF);
    }
}
