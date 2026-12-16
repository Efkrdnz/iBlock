package io.github.efkrdnz.blockphone.client.flashlight;

import io.github.efkrdnz.blockphone.client.screen.AppScreen;
import io.github.efkrdnz.blockphone.client.screen.PhoneSounds;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

/** One big switch. The light stays on after the app is closed, until it is switched off. */
public class FlashlightScreen extends AppScreen {
    public static final int ACCENT = 0xFF2E2E3C;
    private static final int SIZE = 44;

    public FlashlightScreen(Screen parent) {
        super(Text.translatable("app.blockphone.flashlight"), parent, ACCENT);
    }

    private int buttonX() {
        return frame.screenLeft() + (frame.screenWidth() - SIZE) / 2;
    }

    private int buttonY() {
        return appTop() + (frame.screenBottom() - appTop()) / 2 - SIZE / 2 - 10;
    }

    @Override
    protected void renderApp(DrawContext ctx, int mouseX, int mouseY, float delta) {
        boolean on = Flashlight.isOn();
        int left = frame.screenLeft();
        int w = frame.screenWidth();
        int top = appTop();
        if (on) {
            // A warm glow behind the switch.
            for (int r = 0; r < 6; r++) {
                int inset = r * 6;
                ctx.fill(left + inset, top + inset, frame.screenRight() - inset, frame.screenBottom() - inset, 0x10FFE680);
            }
        }
        int x = buttonX();
        int y = buttonY();
        boolean hover = mouseX >= x && mouseX < x + SIZE && mouseY >= y && mouseY < y + SIZE;
        drawSwitch(ctx, x, y, on, hover);

        Text state = Text.translatable(on ? "flashlight.blockphone.on" : "flashlight.blockphone.off");
        ctx.drawText(textRenderer, state, left + (w - textRenderer.getWidth(state)) / 2, y + SIZE + 6,
                on ? 0xFFFFE680 : 0xFFA0A0B0, false);

        Text hint = Text.translatable(Flashlight.available() ? "flashlight.blockphone.hint" : "flashlight.blockphone.no_server");
        int ty = y + SIZE + 20;
        for (OrderedText line : textRenderer.wrapLines(hint, w - 12)) {
            ctx.drawText(textRenderer, line, left + (w - textRenderer.getWidth(line)) / 2, ty,
                    Flashlight.available() ? 0xFF8A8A9A : 0xFFFF9090, false);
            ty += 9;
        }
    }

    /** A round button with a pixel-art torch in it, lit when on. */
    static void drawSwitch(DrawContext ctx, int x, int y, boolean on, boolean hover) {
        int ring = on ? 0xFFFFE680 : hover ? 0xFF7A7A8A : 0xFF55556A;
        int face = on ? 0xFFFFF4C8 : 0xFF2A2A36;
        disc(ctx, x, y, SIZE, ring);
        disc(ctx, x + 3, y + 3, SIZE - 6, face);
        // The torch: head, body and switch, scaled up 2x.
        int cx = x + SIZE / 2;
        int head = on ? 0xFFFFD030 : 0xFF8A8A9A;
        int body = on ? 0xFF3A3A48 : 0xFF6A6A78;
        ctx.fill(cx - 7, y + 10, cx + 7, y + 14, head);
        ctx.fill(cx - 5, y + 14, cx + 5, y + 16, body);
        ctx.fill(cx - 3, y + 16, cx + 3, y + 34, body);
        ctx.fill(cx - 1, y + 21, cx + 1, y + 25, on ? 0xFF40D060 : 0xFFE04848);
        if (on) {
            ctx.fill(cx - 5, y + 6, cx + 5, y + 8, 0xFFFFE680);
            ctx.fill(cx - 10, y + 4, cx - 8, y + 6, 0xFFFFE680);
            ctx.fill(cx + 8, y + 4, cx + 10, y + 6, 0xFFFFE680);
        }
    }

    /** A filled pixel circle. */
    private static void disc(DrawContext ctx, int x, int y, int size, int color) {
        float r = size / 2F;
        for (int row = 0; row < size; row++) {
            float dy = row + 0.5F - r;
            int half = (int) Math.floor(Math.sqrt(Math.max(0, r * r - dy * dy)));
            ctx.fill(x + (int) r - half, y + row, x + (int) r + half, y + row + 1, color);
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        int x = buttonX();
        int y = buttonY();
        if (button == 0 && mouseX >= x && mouseX < x + SIZE && mouseY >= y && mouseY < y + SIZE) {
            PhoneSounds.click();
            Flashlight.toggle();
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_SPACE || keyCode == GLFW.GLFW_KEY_ENTER) {
            Flashlight.toggle();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }
}
