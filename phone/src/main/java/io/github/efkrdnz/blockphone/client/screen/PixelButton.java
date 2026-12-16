package io.github.efkrdnz.blockphone.client.screen;

import io.github.efkrdnz.blockphone.client.api.PhoneAppearance;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

/** A flat pixel-art button: bounds, drawing and hit testing. Screens handle the clicks. */
public record PixelButton(int x, int y, int width, int height) {
    private static final int OUTLINE = 0xFF0B0B10;

    public boolean contains(double mouseX, double mouseY) {
        return mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height;
    }

    public void draw(DrawContext ctx, TextRenderer font, Text label, int color, double mouseX, double mouseY) {
        boolean hovered = contains(mouseX, mouseY);
        boolean pressed = hovered && pointerDown();
        if (PhoneAppearance.modern()) {
            boolean pale = color == ModernUi.colors().card() || color == ModernUi.colors().bg() || color == ModernUi.colors().tint();
            int inset = pressed && height >= 12 ? 1 : 0;
            int radius = Math.min(6, Math.min(width, height) / 2);
            ModernUi.round(ctx, x + inset, y + inset, width - 2 * inset, height - inset, radius,
                    pale && hovered ? ModernUi.colors().hover() : hovered && !pressed ? brighten(color) : color);
            if (pale) {
                ModernUi.stroke(ctx, x + inset, y + inset, width - 2 * inset, height - inset, radius, ModernUi.colors().line());
            }
            PhoneText.drawCenteredFitted(ctx, font, label, x + width / 2, y + (height - 8) / 2 + inset,
                    Math.max(1, width - (width < 12 ? 2 : 6)), pale ? ModernUi.colors().ink() : 0xFFFFFFFF, false);
            return;
        }
        ctx.fill(x, y, x + width, y + height, hovered ? 0xFFAAAAC0 : OUTLINE);
        ctx.fill(x + 1, y + 1, x + width - 1, y + height - 1, hovered && !pressed ? brighten(color) : color);
        ctx.fill(x + 1, y + 1, x + width - 1, y + 2, pressed ? 0x60000000 : 0x30FFFFFF);
        ctx.fill(x + 1, y + height - 2, x + width - 1, y + height - 1, pressed ? 0x30FFFFFF : 0x40000000);
        int textY = y + (height - 8) / 2 + (pressed && height >= 13 ? 1 : 0);
        // Leave room for the border, even on the small +/- buttons in Paint.
        int room = Math.max(1, width - (width < 12 ? 2 : 4));
        PhoneText.drawCenteredFitted(ctx, font, label, x + width / 2, textY, room, 0xFFFFFFFF, true);
    }

    /** Only used for the bevel. The screen still owns all click handling. */
    static boolean pointerDown() {
        long window = MinecraftClient.getInstance().getWindow().getHandle();
        return GLFW.glfwGetMouseButton(window, GLFW.GLFW_MOUSE_BUTTON_LEFT) == GLFW.GLFW_PRESS;
    }

    private static int brighten(int argb) {
        int r = Math.min(255, ((argb >> 16) & 0xFF) + 30);
        int g = Math.min(255, ((argb >> 8) & 0xFF) + 30);
        int b = Math.min(255, (argb & 0xFF) + 30);
        return (argb & 0xFF000000) | (r << 16) | (g << 8) | b;
    }
}
