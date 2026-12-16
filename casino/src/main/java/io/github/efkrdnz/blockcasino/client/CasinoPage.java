package io.github.efkrdnz.blockcasino.client;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import io.github.efkrdnz.blockphone.client.screen.PixelButton;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.Text;

/**
 * One page of the Casino: the lobby or a table. Pages draw on a fixed canvas of
 * {@link CasinoScreen#CANVAS_W} by {@link CasinoScreen#CANVAS_H} that the screen scales to fit
 * the window, so their layout is the same at any size. Mouse positions come in canvas units.
 */
public abstract class CasinoPage {
    protected final CasinoScreen screen;
    protected final MinecraftClient client = MinecraftClient.getInstance();
    protected final TextRenderer font = io.github.efkrdnz.blockphone.client.screen.PhoneFonts.ui(client.textRenderer);

    protected CasinoPage(CasinoScreen screen) {
        this.screen = screen;
    }

    public abstract Text title();

    /** Fills the whole page area, before the canvas is scaled: the room around the table. */
    public void renderBackground(DrawContext ctx, int x, int y, int width, int height) {
        ctx.fillGradient(x, y, x + width, y + height, 0xFF2A0F16, 0xFF12070A);
    }

    /** Draws the page on the canvas. Register clickable areas with {@link CasinoScreen#hit}. */
    public abstract void render(DrawContext ctx, int mouseX, int mouseY, float delta);

    public void tick() {
    }

    /** Clicks the registered areas didn't take, such as right-clicks. */
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        return false;
    }

    /** The mouse button let go, for dragging. */
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        return false;
    }

    public boolean mouseScrolled(double mouseX, double mouseY, double amount) {
        return false;
    }

    /** Back (Esc or the arrow): return true if the page handled it, false to go to the lobby. */
    public boolean back() {
        return false;
    }

    /**
     * The balance to show while the page plays something out, so winnings appear when the cards
     * or the ball say so rather than when the server paid them; -1 shows the bank's balance.
     */
    public long heldBalance() {
        return -1;
    }

    public void removed() {
    }

    protected boolean hovered(int x, int y, int w, int h, double mouseX, double mouseY) {
        return mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;
    }

    /** A button that takes clicks while enabled; greyed out otherwise. */
    protected void button(DrawContext ctx, int x, int y, int w, Text label, int color, boolean enabled,
                          int mouseX, int mouseY, Runnable action) {
        PixelButton button = new PixelButton(x, y, w, 15);
        button.draw(ctx, font, label, enabled ? color : 0xFF3A3236, enabled ? mouseX : -1, mouseY);
        if (enabled) {
            screen.hit(x, y, w, 15, action);
        }
    }

    protected void centered(DrawContext ctx, Text text, int cx, int y, int color) {
        ctx.drawText(font, text, cx - font.getWidth(text) / 2, y, color, true);
    }
}
