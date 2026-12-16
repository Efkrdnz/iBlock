package io.github.efkrdnz.blockphone.example;

import io.github.efkrdnz.blockphone.client.api.HandheldView;
import io.github.efkrdnz.blockphone.client.api.PhoneNav;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.Text;

/** The app on the phone in hand: Enter pings. Drawn at 1:1 pixels into a small texture. */
public class PingerHandheldView implements HandheldView {
    public PingerHandheldView() {
        PingerState.unseen = 0;
    }

    @Override
    public void render(DrawContext ctx, int width, int height) {
        var font = MinecraftClient.getInstance().textRenderer;
        ctx.fill(0, 0, width, height, 0xFF2A1A14);
        Text count = Text.literal(String.valueOf(PingerState.pings));
        ctx.drawText(font, count, (width - font.getWidth(count)) / 2, height / 2 - 14, 0xFFFFFFFF, true);
        Text hint = Text.translatable("pinger.blockphone_example.hand_hint");
        ctx.drawText(font, hint, (width - font.getWidth(hint)) / 2, height / 2 + 4, 0xFFD0A080, false);
    }

    @Override
    public boolean onNavigate(PhoneNav nav) {
        if (nav == PhoneNav.SELECT) {
            PingerState.ping();
            PingerState.unseen = 0;
            return true;
        }
        return false; // BACK closes the app.
    }
}
