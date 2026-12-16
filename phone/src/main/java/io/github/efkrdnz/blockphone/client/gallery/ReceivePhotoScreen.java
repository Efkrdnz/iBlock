package io.github.efkrdnz.blockphone.client.gallery;

import io.github.efkrdnz.blockphone.client.screen.ModernUi;
import io.github.efkrdnz.blockphone.client.screen.PixelButton;
import io.github.efkrdnz.blockphone.client.screen.ScrollingAppScreen;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.util.Util;
import static io.github.efkrdnz.blockphone.client.gallery.NearbyClient.label;

final class ReceivePhotoScreen extends ScrollingAppScreen {
    private final String token;
    private final String name;
    private final int size;
    private long ready;

    ReceivePhotoScreen(Screen parent, String token, String name, int size) {
        super(label("nearby"), parent, ModernUi.colors().blue());
        this.token = token;
        this.name = name;
        this.size = size;
    }

    @Override public boolean canMirrorOnClose() { return false; }

    @Override protected boolean lightContent() { return true; }

    @Override protected void init() {
        super.init();
        ready = Util.getMeasuringTimeMs() + 700;
    }

    @Override public void tick() {
        if (!NearbyClient.pending(token) && client.currentScreen == this) client.setScreen(parent);
    }

    @Override
    protected int renderScrolled(DrawContext ctx, int left, int top, int width, int mx, int my) {
        int y = top + 10;
        y += drawWrapped(ctx, label("incoming", name), left + 8, y, width - 16, frame.modern() ? ModernUi.colors().ink() : TEXT);
        y += drawWrapped(ctx, label("amount", (size + 1023) / 1024), left + 8, y + 4, width - 16,
                frame.modern() ? ModernUi.colors().muted() : MUTED) + 14;
        for (int i = 0; i < 2; i++) {
            boolean yes = i == 0;
            boolean enabled = !yes || Util.getMeasuringTimeMs() >= ready;
            PixelButton b = new PixelButton(left + 6, y, width - 12, 18);
            b.draw(ctx, textRenderer, label(yes ? "accept" : "reject"),
                    yes && enabled ? ModernUi.ACTION : 0xFF4C586B, mx, my);
            if (enabled) hit(b.x(), b.y(), b.width(), b.height(), () -> {
                NearbyClient.decide(token, yes);
                client.setScreen(parent);
            });
            y += 22;
        }
        return y + 4 - top;
    }

    @Override public void removed() {
        NearbyClient.decide(token, false);
        super.removed();
    }
}
