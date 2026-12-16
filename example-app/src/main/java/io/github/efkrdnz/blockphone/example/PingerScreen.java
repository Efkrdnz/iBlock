package io.github.efkrdnz.blockphone.example;

import io.github.efkrdnz.blockphone.client.screen.PixelButton;
import io.github.efkrdnz.blockphone.client.screen.ScrollingAppScreen;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;

/** The app on the big phone: a count and a button that sends a notification. */
public class PingerScreen extends ScrollingAppScreen {
    static final int ACCENT = 0xFFD0602F;

    public PingerScreen(Screen home) {
        super(Text.translatable("app.blockphone_example.pinger"), home, ACCENT);
        PingerState.unseen = 0;
    }

    @Override
    protected int renderScrolled(DrawContext ctx, int left, int top, int width, int mouseX, int mouseY) {
        int y = top + 10;
        Text count = Text.translatable("pinger.blockphone_example.count", PingerState.pings);
        ctx.drawText(textRenderer, count, left + (width - textRenderer.getWidth(count)) / 2, y, TEXT, false);
        y += 16;
        PixelButton button = new PixelButton(left + 8, y, width - 16, 14);
        button.draw(ctx, textRenderer, Text.translatable("pinger.blockphone_example.ping"), ACCENT, mouseX, mouseY);
        hit(button.x(), button.y(), button.width(), button.height(), PingerState::ping);
        y += 22;
        y += drawWrapped(ctx, Text.translatable("pinger.blockphone_example.help"), left + 6, y, width - 12, MUTED);
        return y - top + 6;
    }
}
