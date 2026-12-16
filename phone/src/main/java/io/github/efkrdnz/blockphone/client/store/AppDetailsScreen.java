package io.github.efkrdnz.blockphone.client.store;

import io.github.efkrdnz.blockphone.client.screen.ModernUi;
import com.mojang.blaze3d.systems.RenderSystem;
import io.github.efkrdnz.blockphone.client.api.PhoneApp;
import io.github.efkrdnz.blockphone.client.app.HomeLayout;
import io.github.efkrdnz.blockphone.client.screen.PhoneHomeScreen;
import io.github.efkrdnz.blockphone.client.screen.ScrollingAppScreen;
import java.io.InputStream;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.metadata.ModMetadata;
import net.fabricmc.loader.api.metadata.Person;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

/** One app in the App Store: who made it, what it does, screenshots, and Open / Get / Remove. */
public class AppDetailsScreen extends ScrollingAppScreen {
    private final PhoneApp app;
    private final Map<Identifier, int[]> sizes = new HashMap<>();
    private List<Identifier> screenshots = List.of();

    public AppDetailsScreen(Screen parent, PhoneApp app) {
        super(app.name(), parent, StoreScreen.ACCENT);
        this.app = app;
    }

    @Override
    protected boolean lightContent() {
        return true;
    }

    @Override
    protected void init() {
        super.init();
        screenshots = app.screenshots();
    }

    @Override
    protected int renderScrolled(DrawContext ctx, int left, int top, int width, int mouseX, int mouseY) {
        int y = top + 6;
        io.github.efkrdnz.blockphone.client.screen.ModernIcons.draw(ctx, app, left + 6, y, 32);
        int textX = left + 44;
        int textW = width - 48;
        ctx.drawText(textRenderer, textRenderer.trimToWidth(app.name(), textW).getString(), textX, y + 2, frame.modern() ? ModernUi.colors().ink() : TEXT, false);
        var metadata = FabricLoader.getInstance().getModContainer(app.modId()).map(c -> c.getMetadata());
        String authors = metadata.map(m -> m.getAuthors().stream().map(Person::getName).collect(Collectors.joining(", "))).orElse("");
        ctx.drawText(textRenderer, textRenderer.trimToWidth(StoreScreen.modName(app), textW), textX, y + 12, frame.modern() ? ModernUi.colors().muted() : MUTED, false);
        if (!authors.isEmpty()) {
            ctx.drawText(textRenderer, textRenderer.trimToWidth(Text.translatable("store.blockphone.by", authors), textW).getString(), textX, y + 22, frame.modern() ? ModernUi.colors().muted() : MUTED, false);
        }
        y += 38;

        // Buttons: Open, and Get or Remove.
        boolean onHome = HomeLayout.contains(app);
        int buttonW = (width - 12) / 2;
        if (HomeLayout.canLaunch(app)) {
            y = button(ctx, Text.translatable("store.blockphone.open"), left + 4, y, buttonW, StoreScreen.ACCENT, mouseX, mouseY,
                    () -> {
                        if (HomeLayout.canLaunch(app)) {
                            client.setScreen(io.github.efkrdnz.blockphone.client.handheld.HandheldPhone.launch(app, new PhoneHomeScreen()));
                        }
                    });
        } else {
            y += 16;
        }
        if (app.removable() || !onHome) {
            button(ctx, Text.translatable(onHome ? "store.blockphone.remove" : "store.blockphone.get"), left + 8 + buttonW, y - 16,
                    buttonW, onHome ? 0xFF44444F : StoreScreen.ACCENT, mouseX, mouseY,
                    () -> {
                        if (onHome) {
                            HomeLayout.remove(app);
                        } else {
                            HomeLayout.add(app);
                        }
                    });
        }
        y += 4;

        Text description = app.description();
        if (description.getString().isEmpty()) {
            description = metadata.map(ModMetadata::getDescription).filter(d -> !d.isEmpty()).map(Text::literal)
                    .orElse(Text.translatable("store.blockphone.no_description"));
        }
        y += drawWrapped(ctx, description, left + 4, y, width - 8, frame.modern() ? ModernUi.colors().ink() : TEXT) + 6;

        if (!screenshots.isEmpty()) {
            y += drawHeading(ctx, Text.translatable("store.blockphone.screenshots"), left + 4, y);
            for (Identifier shot : screenshots) {
                int[] size = sizes.computeIfAbsent(shot, AppDetailsScreen::readSize);
                if (size == null) {
                    continue;
                }
                int w = width - 8;
                int h = Math.max(1, size[1] * w / size[0]);
                if (visible(y, h)) {
                    RenderSystem.enableBlend();
                    ctx.drawTexture(shot, left + 4, y, w, h, 0, 0, size[0], size[1], size[0], size[1]);
                    RenderSystem.disableBlend();
                }
                y += h + 4;
            }
        }

        String version = metadata.map(m -> m.getVersion().getFriendlyString()).orElse("?");
        y += drawHeading(ctx, Text.translatable("store.blockphone.information"), left + 4, y);
        y += drawWrapped(ctx, Text.translatable("store.blockphone.version", version), left + 4, y, width - 8, frame.modern() ? ModernUi.colors().muted() : MUTED);
        y += drawWrapped(ctx, Text.translatable("store.blockphone.app_id", app.id().toString()), left + 4, y, width - 8, frame.modern() ? ModernUi.colors().muted() : MUTED);
        return y - top + 6;
    }

    private int button(DrawContext ctx, Text label, int x, int y, int w, int color, int mouseX, int mouseY, Runnable action) {
        boolean hover = hovered(x, y, w, 13, mouseX, mouseY);
        if (frame.modern()) ModernUi.round(ctx, x, y, w, 13, 6, hover ? brighten(color) : color);
        else ctx.fill(x, y, x + w, y + 13, hover ? brighten(color) : color);
        ctx.drawText(textRenderer, label, x + (w - textRenderer.getWidth(label)) / 2, y + 3, TEXT, false);
        hit(x, y, w, 13, action);
        return y + 16;
    }

    private static int brighten(int argb) {
        int r = Math.min(255, ((argb >> 16) & 0xFF) + 30);
        int g = Math.min(255, ((argb >> 8) & 0xFF) + 30);
        int b = Math.min(255, (argb & 0xFF) + 30);
        return (argb & 0xFF000000) | (r << 16) | (g << 8) | b;
    }

    private static int[] readSize(Identifier id) {
        var resource = net.minecraft.client.MinecraftClient.getInstance().getResourceManager().getResource(id);
        if (resource.isEmpty()) {
            return null;
        }
        try (InputStream in = resource.get().getInputStream(); NativeImage image = NativeImage.read(in)) {
            return new int[] {image.getWidth(), image.getHeight()};
        } catch (Exception e) {
            return null;
        }
    }
}
