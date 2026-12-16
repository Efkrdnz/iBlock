package io.github.efkrdnz.blockphone.client.screen;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

/** Stand-in for an app that is not built yet: icon, "Coming soon" and a short description. */
public class PlaceholderAppScreen extends AppScreen {
    private final Identifier icon;
    private final Text description;

    public PlaceholderAppScreen(Text title, Identifier icon, Text description, Screen parent, int accentColor) {
        super(title, parent, accentColor);
        this.icon = icon;
        this.description = description;
    }

    @Override
    protected void renderApp(DrawContext ctx, int mouseX, int mouseY, float delta) {
        int centerX = frame.screenLeft() + frame.screenWidth() / 2;
        int y = appTop() + 14;
        PhoneHomeScreen.drawIcon(ctx, icon, centerX - 24, y, 48);
        y += 58;

        Text soon = Text.translatable("screen.blockphone.coming_soon");
        ctx.drawText(textRenderer, soon, centerX - textRenderer.getWidth(soon) / 2, y, 0xFFFFFFFF, true);
        y += 16;

        for (OrderedText line : textRenderer.wrapLines(description, frame.screenWidth() - 12)) {
            ctx.drawText(textRenderer, line, centerX - textRenderer.getWidth(line) / 2, y, 0xFFA0A0B0, false);
            y += 10;
        }
    }
}
