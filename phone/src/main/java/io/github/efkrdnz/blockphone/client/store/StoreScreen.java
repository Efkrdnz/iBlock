package io.github.efkrdnz.blockphone.client.store;

import io.github.efkrdnz.blockphone.client.screen.ModernUi;
import io.github.efkrdnz.blockphone.client.api.PhoneApp;
import io.github.efkrdnz.blockphone.client.app.HomeLayout;
import io.github.efkrdnz.blockphone.client.screen.PhoneHomeScreen;
import io.github.efkrdnz.blockphone.client.screen.ScrollingAppScreen;
import java.util.HashMap;
import java.util.Map;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;

/**
 * The App Store: every app the installed mods provide. Get puts an app on the home screen,
 * Remove takes it off (the mod stays installed). Tap an app for its details.
 */
public class StoreScreen extends ScrollingAppScreen {
    public static final int ACCENT = 0xFF2F80D0;
    private static final int ROW = 30;
    private final Map<String, String> modNames = new HashMap<>();
    private HomeLayout.Catalog catalog;

    public StoreScreen(Screen parent) {
        super(Text.translatable("app.blockphone.store"), parent, ACCENT);
    }

    @Override
    protected boolean lightContent() {
        return true;
    }

    @Override
    protected void init() {
        super.init();
        catalog = HomeLayout.catalog();
    }

    @Override
    public void tick() {
        super.tick();
        catalog = HomeLayout.catalog();
    }

    @Override
    protected int renderScrolled(DrawContext ctx, int left, int top, int width, int mouseX, int mouseY) {
        int y = top + 4;
        y += drawWrapped(ctx, Text.translatable("store.blockphone.intro"), left + 4, y, width - 8, frame.modern() ? ModernUi.colors().muted() : MUTED) + 4;
        if (!catalog.offHome().isEmpty()) {
            y += drawHeading(ctx, Text.translatable("store.blockphone.available"), left + 4, y);
            for (PhoneApp app : catalog.offHome()) {
                y = row(ctx, app, false, left, y, width, mouseX, mouseY);
            }
            y += 4;
        }
        y += drawHeading(ctx, Text.translatable("store.blockphone.installed"), left + 4, y);
        for (PhoneApp app : catalog.onHome()) {
            y = row(ctx, app, true, left, y, width, mouseX, mouseY);
        }
        return y - top + 4;
    }

    private int row(DrawContext ctx, PhoneApp app, boolean onHome, int left, int y, int width, int mouseX, int mouseY) {
        if (visible(y, ROW)) {
            int buttonW = 40;
            int buttonX = left + width - buttonW - 4;
            int buttonY = y + 8;
            boolean buttonHover = hovered(buttonX, buttonY, buttonW, 12, mouseX, mouseY);
            boolean rowHover = !buttonHover && hovered(left, y, width, ROW, mouseX, mouseY);
            if (frame.modern()) ModernUi.round(ctx, left + 2, y + 1, width - 4, ROW - 2, 7, rowHover ? ModernUi.colors().tint() : ModernUi.colors().card());
            else ctx.fill(left + 2, y + 1, left + width - 2, y + ROW - 1, rowHover ? 0xFF2A2A36 : CARD);
            io.github.efkrdnz.blockphone.client.screen.ModernIcons.draw(ctx, app, left + 5, y + 3, 24);
            int textW = buttonX - left - 34;
            ctx.drawText(textRenderer, textRenderer.trimToWidth(app.name(), textW).getString(), left + 32, y + 6, frame.modern() ? ModernUi.colors().ink() : TEXT, false);
            String mod = modNames.computeIfAbsent(app.modId(), StoreScreen::modName);
            ctx.drawText(textRenderer, textRenderer.trimToWidth(mod, textW), left + 32, y + 16, frame.modern() ? ModernUi.colors().muted() : MUTED, false);
            if (onHome && !app.removable()) {
                // Always on the home screen: no button.
            } else {
                int color = onHome ? (buttonHover ? 0xFF5A5A6A : 0xFF44444F) : (buttonHover ? 0xFF4F98E8 : ACCENT);
                if (frame.modern()) {
                    ModernUi.round(ctx, buttonX, buttonY, buttonW, 12, 6, onHome ? 0xFF596982 : ModernUi.ACTION);
                } else {
                    ctx.fill(buttonX, buttonY, buttonX + buttonW, buttonY + 12, color);
                }
                Text label = Text.translatable(onHome ? "store.blockphone.remove" : "store.blockphone.get");
                ctx.drawText(textRenderer, label, buttonX + (buttonW - textRenderer.getWidth(label)) / 2, buttonY + 2, TEXT, false);
                hit(buttonX, buttonY, buttonW, 12, () -> {
                    if (onHome) {
                        HomeLayout.remove(app);
                    } else {
                        HomeLayout.add(app);
                    }
                    catalog = HomeLayout.catalog();
                });
            }
            hit(left, y, width, ROW, () -> client.setScreen(new AppDetailsScreen(this, app)));
        }
        return y + ROW;
    }

    /** Name of the mod an app comes from. */
    static String modName(PhoneApp app) {
        return modName(app.modId());
    }

    private static String modName(String id) {
        return FabricLoader.getInstance().getModContainer(id)
                .map(ModContainer::getMetadata).map(m -> m.getName()).orElse(id);
    }
}
