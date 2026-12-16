package io.github.efkrdnz.blockphone.client.flashlight;

import io.github.efkrdnz.blockphone.client.api.HandheldView;
import io.github.efkrdnz.blockphone.client.api.PhoneNav;
import io.github.efkrdnz.blockphone.client.handheld.HandCursor;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.Text;

/** The flashlight in hand: Enter switches it on and off. */
public class FlashlightHandheldView implements HandheldView {
    @Override
    public void render(DrawContext ctx, int width, int height) {
        TextRenderer font = MinecraftClient.getInstance().textRenderer;
        boolean on = Flashlight.isOn();
        ctx.fill(0, 0, width, height, on ? 0xFFFFF4C8 : 0xFF15151C);
        int size = 44;
        int sx = (width - size) / 2;
        int sy = height / 2 - size / 2 - 8;
        FlashlightScreen.drawSwitch(ctx, sx, sy, on, HandCursor.over(sx, sy, size, size));
        Text state = Text.translatable(on ? "flashlight.blockphone.on" : "flashlight.blockphone.off");
        ctx.drawText(font, state, (width - font.getWidth(state)) / 2, height / 2 + size / 2 - 2, on ? 0xFF6A5A10 : 0xFFA0A0B0, false);
        Text hint = Text.translatable("flashlight.blockphone.hand_hint");
        ctx.drawText(font, hint, (width - font.getWidth(hint)) / 2, height - 12, on ? 0xFF8A7A40 : 0xFF707080, false);
    }

    @Override
    public boolean onPointerClick(double x, double y, int width, int height) {
        int left = (width - 44) / 2;
        int top = height / 2 - 30;
        return x >= left && y >= top && x < left + 44 && y < top + 44 && onNavigate(PhoneNav.SELECT);
    }

    @Override
    public boolean onNavigate(PhoneNav nav) {
        if (nav == PhoneNav.SELECT) {
            Flashlight.toggle();
            return true;
        }
        return false;
    }
}
