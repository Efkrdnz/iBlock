package io.github.efkrdnz.blockphone.client.screen;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;

/** A phone screen with a coloured title bar under the status bar, for app screens. */
public abstract class AppScreen extends PhoneScreen {
    public static final int TITLE_BAR = 14;

    private final int accentColor;
    private int displayedTitleWidth;

    protected AppScreen(Text title, Screen parent, int accentColor) {
        super(title, parent);
        this.accentColor = accentColor;
    }

    @Override
    protected void renderScreenBackground(DrawContext ctx) {
        ctx.fill(frame.screenLeft(), frame.screenTop(), frame.screenRight(), frame.screenBottom(),
                frame.modern() && lightContent() ? ModernUi.colors().bg() : 0xFF15151C);
    }

    @Override
    protected final void renderContent(DrawContext ctx, int mouseX, int mouseY, float delta) {
        int top = frame.contentTop();
        boolean sky = frame.modern();
        int textColor = sky ? ModernUi.colors().ink() : 0xFFFFFFFF;
        ctx.fill(frame.screenLeft(), top, frame.screenRight(), top + TITLE_BAR, sky ? ModernUi.colors().card() : accentColor);
        ctx.fill(frame.screenLeft(), top + TITLE_BAR - 1, frame.screenRight(), top + TITLE_BAR, sky ? ModernUi.colors().line() : 0x40000000);
        int left = titleX();
        int room = frame.screenRight() - left - 4 - titleRightInset();
        displayedTitleWidth = textRenderer.getWidth(title);
        if (displayedTitleWidth > room) {
            String shown = PhoneText.fit(textRenderer, title.getString(), room);
            displayedTitleWidth = textRenderer.getWidth(shown);
            ctx.drawText(textRenderer, shown, left, titleY(), textColor, !sky);
        } else {
            ctx.drawText(textRenderer, title, left, titleY(), textColor, !sky);
        }
        renderApp(ctx, mouseX, mouseY, delta);
    }

    /** Apps with a light palette opt in, so older add-ons retain legible white labels. */
    protected boolean lightContent() {
        return false;
    }

    protected int titleLeftInset() {
        return 0;
    }

    protected final int titleX() {
        return frame.screenLeft() + (frame.modern() ? 5 : 4) + titleLeftInset();
    }

    protected final int titleY() {
        return frame.contentTop() + 3;
    }

    /** Extra space for title bar actions, in addition to the four-pixel margin. */
    protected int titleRightInset() {
        return 0;
    }

    /** Width of the title drawn this frame, for adjacent icons or clickable text. */
    protected final int displayedTitleWidth() {
        return displayedTitleWidth;
    }

    /** Top of the app's own area, below the title bar. */
    protected int appTop() {
        return frame.contentTop() + TITLE_BAR;
    }

    protected abstract void renderApp(DrawContext ctx, int mouseX, int mouseY, float delta);
}
