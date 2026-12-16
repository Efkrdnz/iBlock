package io.github.efkrdnz.blockphone.example;

import io.github.efkrdnz.blockphone.client.screen.AppScreen;
import io.github.efkrdnz.blockphone.client.screen.PhoneText;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;
import net.minecraft.util.Util;
import org.lwjgl.glfw.GLFW;

/** Hit the green zone. Each hit speeds up the marker and a miss resets the streak. */
final class TimingScreen extends AppScreen {
    private int streak;

    TimingScreen(Screen home) {
        super(Text.translatable("app.blockphone_example.timing"), home, 0xFF256A85);
    }

    private double position() {
        int period = Math.max(650, 2200 - streak * 100);
        return Math.abs(2.0 * (Util.getMeasuringTimeMs() % period) / period - 1);
    }

    private void hit() {
        streak = Math.abs(position() - 0.5) <= 0.12 ? streak + 1 : 0;
    }

    @Override
    protected void renderApp(DrawContext ctx, int mouseX, int mouseY, float delta) {
        int left = frame.screenLeft() + 6;
        int w = frame.screenWidth() - 12;
        int y = (appTop() + frame.screenBottom()) / 2;
        ctx.fill(left, y - 4, left + w, y + 4, 0xFF495877);
        ctx.fill(left + (int) (w * .38), y - 4, left + (int) (w * .62), y + 4, 0xFF4ED996);
        int marker = left + (int) (position() * w);
        ctx.fill(marker - 1, y - 8, marker + 1, y + 8, -1);
        PhoneText.drawCenteredFitted(ctx, textRenderer, Text.literal(Integer.toString(streak)),
                left + w / 2, y - 22, w, -1, false);
        PhoneText.drawCenteredFitted(ctx, textRenderer, Text.translatable("timing.blockphone_example.hint"),
                left + w / 2, y + 14, w, -1, false);
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        if (button == 0 && x >= frame.screenLeft() && x < frame.screenRight() && y >= appTop() && y < frame.screenBottom()) {
            hit();
            return true;
        }
        return super.mouseClicked(x, y, button);
    }

    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers) {
        if (key == GLFW.GLFW_KEY_SPACE || key == GLFW.GLFW_KEY_ENTER) {
            hit();
            return true;
        }
        return super.keyPressed(key, scanCode, modifiers);
    }
}
