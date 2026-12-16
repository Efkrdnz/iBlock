package io.github.efkrdnz.blockphone.example;

import io.github.efkrdnz.blockphone.client.screen.PixelButton;
import io.github.efkrdnz.blockphone.client.screen.ScrollingAppScreen;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;

/** The app's page in the phone's Settings. */
public class PingerSettingsScreen extends ScrollingAppScreen {
    public PingerSettingsScreen(Screen settings) {
        super(Text.translatable("app.blockphone_example.pinger"), settings, PingerScreen.ACCENT);
    }

    @Override
    protected int renderScrolled(DrawContext ctx, int left, int top, int width, int mouseX, int mouseY) {
        int y = top + 6;
        y += drawWrapped(ctx, Text.translatable("pinger.blockphone_example.loud.help"), left + 6, y, width - 12, MUTED) + 6;
        PixelButton button = new PixelButton(left + 8, y, width - 16, 14);
        Text label = Text.translatable(PingerState.loud ? "pinger.blockphone_example.loud.on" : "pinger.blockphone_example.loud.off");
        button.draw(ctx, textRenderer, label, PingerScreen.ACCENT, mouseX, mouseY);
        hit(button.x(), button.y(), button.width(), button.height(), () -> PingerState.loud = !PingerState.loud);
        return y + 20 - top;
    }
}
