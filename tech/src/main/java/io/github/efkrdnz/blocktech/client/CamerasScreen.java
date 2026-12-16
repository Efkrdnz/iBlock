package io.github.efkrdnz.blocktech.client;

import io.github.efkrdnz.blockphone.client.screen.ModernIcons;
import io.github.efkrdnz.blockphone.client.screen.ModernUi;
import io.github.efkrdnz.blockphone.client.screen.PhoneText;
import io.github.efkrdnz.blockphone.client.screen.PixelButton;
import io.github.efkrdnz.blockphone.client.screen.ScrollingAppScreen;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;

/** The Cameras app: your security cameras. Tap one to watch it live; the gear opens its settings. */
public class CamerasScreen extends ScrollingAppScreen {
    public static final int ACCENT = 0xFF2B5C9E;
    private static final int ROW = 30;
    static final String[] REFRESH = {
            "..ooo.o",
            ".o...oo",
            "o...ooo",
            "o......",
            "o.....o",
            ".o...o.",
            "..ooo..",
    };
    private static final String[] GEAR = {
            "..o.o..",
            ".ooooo.",
            "oo...oo",
            ".o...o.",
            "oo...oo",
            ".ooooo.",
            "..o.o..",
    };
    private static final String[] PLAY = {
            "o....",
            "ooo..",
            "ooooo",
            "ooo..",
            "o....",
    };

    private Text status;

    public CamerasScreen(Screen parent) {
        super(Text.translatable("app.blocktech.cameras"), parent, ACCENT);
        addTitleButton(REFRESH, this::load);
    }

    @Override
    protected void init() {
        super.init();
        TechClient.seenAlerts();
        load();
    }

    private void load() {
        if (!TechClient.available()) {
            return;
        }
        if (!TechClient.loaded()) {
            status = Text.translatable("tech.blocktech.loading");
        }
        TechClient.refresh().whenComplete((json, error) -> status = error == null ? null : TechException.describe(error));
    }

    @Override
    protected boolean lightContent() {
        return true;
    }

    @Override
    protected int titleLeftInset() {
        return frame.modern() ? 14 : 0;
    }

    @Override
    protected void renderFixed(DrawContext ctx, int mouseX, int mouseY) {
        if (frame.modern()) ModernIcons.title(ctx, TechClient.CAMERAS_APP, titleX(), titleY());
    }

    @Override
    protected int renderScrolled(DrawContext ctx, int left, int top, int width, int mouseX, int mouseY) {
        if (!TechClient.available()) {
            return drawCentered(ctx, Text.translatable("tech.blocktech.unavailable"), top + 30) + 30;
        }
        int y = top + 4;
        List<TechDevice> cameras = TechClient.cameras();
        for (int i = 0; i < cameras.size(); i++) {
            TechDevice camera = cameras.get(i);
            if (visible(y, ROW)) {
                drawRow(ctx, camera, left, y, width, mouseX, mouseY);
            }
            int index = i;
            int gearX = left + width - 20;
            hit(gearX, y, 16, ROW - 2, () -> client.setScreen(new CameraSettingsScreen(this, camera)));
            hit(left + 4, y, width - 28, ROW - 2,
                    () -> io.github.efkrdnz.blockphone.client.handheld.HandheldPhone.openViewer(new PhoneCameraScreen(this, new ArrayList<>(cameras), index)));
            y += ROW;
        }
        if (status != null) {
            y += drawCentered(ctx, status, y + 6) + 10;
        } else if (cameras.isEmpty() && TechClient.loaded()) {
            y += drawWrapped(ctx, Text.translatable("tech.blocktech.no_cameras"), left + 6, y + 6, width - 12, frame.modern() ? ModernUi.colors().muted() : MUTED) + 12;
        }
        return y - top + 4;
    }

    private void drawRow(DrawContext ctx, TechDevice camera, int left, int y, int width, int mouseX, int mouseY) {
        boolean hover = hovered(left + 4, y, width - 8, ROW - 2, mouseX, mouseY);
        if (frame.modern()) {
            int gx = left + width - 20;
            ModernUi.round(ctx, left + 4, y, width - 8, ROW - 2, 6, hover ? ModernUi.colors().tint() : ModernUi.colors().card());
            ModernUi.round(ctx, left + 8, y + 4, 22, 20, 5, camera.online() ? 0xFF204A78 : 0xFF67768C);
            drawPattern(ctx, PLAY, left + 17, y + 11, 0xFFFFFFFF);
            ModernUi.round(ctx, left + 25, y + 5, 4, 4, 2, camera.online() ? 0xFF65F5D5 : 0xFFFF839D);
            ctx.drawText(textRenderer, PhoneText.fit(textRenderer, camera.name(), width - 56), left + 33, y + 5, ModernUi.colors().ink(), false);
            Text state = Text.translatable(camera.online() ? "tech.blocktech.mount_short." + mount(camera) : "tech.blocktech.offline");
            ctx.drawText(textRenderer, PhoneText.fit(textRenderer, state.getString(), width - 56), left + 33, y + 16,
                    camera.online() ? ModernUi.colors().muted() : ModernUi.dark() ? 0xFFFFA0B1 : 0xFFAA3348, false);
            boolean gearHover = hovered(gx, y, 16, ROW - 2, mouseX, mouseY);
            ModernUi.round(ctx, gx, y + 6, 14, 15, 5, gearHover ? ModernUi.colors().blue() : ModernUi.colors().tint());
            drawPattern(ctx, GEAR, gx + 4, y + 10, gearHover ? ModernUi.colors().card() : ModernUi.colors().blue());
            return;
        }
        ctx.fill(left + 4, y, left + width - 4, y + ROW - 2, hover ? 0xFF2A2A38 : CARD);
        // A tiny screen with a play sign, green when the camera is on.
        int tx = left + 8;
        int ty = y + 4;
        ctx.fill(tx, ty, tx + 26, ty + 20, 0xFF0C0C10);
        ctx.fill(tx + 1, ty + 1, tx + 25, ty + 19, camera.online() ? 0xFF1E3A5A : 0xFF2A2A2A);
        drawPattern(ctx, PLAY, tx + 11, ty + 7, camera.online() ? 0xFFFFFFFF : 0xFF707070);
        int textX = tx + 31;
        ctx.drawText(textRenderer, fit(camera.name(), width - 60), textX, y + 5, TEXT, false);
        Text line = Text.translatable(camera.online() ? "tech.blocktech.mount_short." + mount(camera) : "tech.blocktech.offline");
        ctx.drawText(textRenderer, line, textX, y + 16, camera.online() ? MUTED : 0xFFD06060, false);
        drawPattern(ctx, GEAR, left + width - 16, y + 10,
                hovered(left + width - 20, y, 16, ROW - 2, mouseX, mouseY) ? 0xFFFFFFFF : MUTED);
    }

    static String mount(TechDevice camera) {
        return switch (camera.facing()) {
            case UP -> "floor";
            case DOWN -> "ceiling";
            default -> "wall";
        };
    }

    private String fit(String text, int width) {
        return textRenderer.getWidth(text) <= width ? text : textRenderer.trimToWidth(text, width - 6) + "...";
    }
}
