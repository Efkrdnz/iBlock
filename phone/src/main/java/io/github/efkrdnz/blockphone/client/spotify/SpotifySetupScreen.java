package io.github.efkrdnz.blockphone.client.spotify;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;
import net.minecraft.util.Util;
import org.lwjgl.glfw.GLFW;

/**
 * Connecting the app to Spotify: Spotify only lets an app log people in with a Client ID from
 * its developer dashboard, so this walks the player through making one (it is free).
 */
public class SpotifySetupScreen extends SpotifyBaseScreen {
    private static final int BOTTOM = 34;
    private TextFieldWidget field;
    private String value = SpotifyAccount.clientId();
    private int copied;

    public SpotifySetupScreen(Screen parent) {
        super(Text.translatable("spotify.blockphone.setup"), parent);
    }

    @Override
    protected void init() {
        super.init();
        field = new TextFieldWidget(textRenderer, frame.screenLeft() + 4, frame.screenBottom() - BOTTOM + 12,
                frame.screenWidth() - 42, 12, Text.translatable("spotify.blockphone.client_id"));
        field.setMaxLength(64);
        field.setText(value);
        field.setPlaceholder(Text.translatable("spotify.blockphone.client_id_hint"));
        field.setChangedListener(text -> value = text);
        addDrawableChild(field);
        setInitialFocus(field);
    }

    @Override
    protected boolean miniPlayer() {
        return false;
    }

    @Override
    protected int scrollBottom() {
        return frame.screenBottom() - BOTTOM;
    }

    @Override
    public void tick() {
        copied = Math.max(0, copied - 1);
    }

    @Override
    protected int renderScrolled(DrawContext ctx, int left, int top, int width, int mouseX, int mouseY) {
        int y = top + 4;
        int textW = width - 12;
        y += drawWrapped(ctx, Text.translatable("spotify.blockphone.setup.why"), left + 6, y, textW, MUTED) + 6;
        y += step(ctx, 1, Text.translatable("spotify.blockphone.setup.step1"), left, y, width);
        pill(ctx, Text.translatable("spotify.blockphone.setup.open"), left + 16, y, width - 22, GREEN, 0xFF101014, mouseX, mouseY,
                () -> Util.getOperatingSystem().open(SpotifyAccount.DASHBOARD));
        y += 20;
        y += step(ctx, 2, Text.translatable("spotify.blockphone.setup.step2"), left, y, width);
        // The redirect address to paste into the dashboard.
        ctx.fill(left + 16, y, left + width - 6, y + 22, 0xFF0B0B10);
        line(ctx, SpotifyAccount.REDIRECT_URI.substring(0, 22), left + 19, y + 2, width - 28, GREEN);
        line(ctx, SpotifyAccount.REDIRECT_URI.substring(22), left + 19, y + 12, width - 28, GREEN);
        y += 25;
        pill(ctx, Text.translatable(copied > 0 ? "spotify.blockphone.copied" : "spotify.blockphone.setup.copy"),
                left + 16, y, width - 22, 0xFF3A3A48, TEXT, mouseX, mouseY, () -> {
                    client.keyboard.setClipboard(SpotifyAccount.REDIRECT_URI);
                    copied = 40;
                });
        y += 20;
        y += step(ctx, 3, Text.translatable("spotify.blockphone.setup.step3"), left, y, width);
        y += step(ctx, 4, Text.translatable("spotify.blockphone.setup.step4"), left, y, width);
        y += drawWrapped(ctx, Text.translatable("spotify.blockphone.setup.friends"), left + 6, y + 2, textW, MUTED) + 8;
        return y - top;
    }

    private int step(DrawContext ctx, int number, Text text, int left, int y, int width) {
        ctx.fill(left + 4, y, left + 13, y + 9, GREEN);
        ctx.drawText(textRenderer, String.valueOf(number), left + 6, y + 1, 0xFF101014, false);
        return drawWrapped(ctx, text, left + 16, y + 1, width - 22, TEXT) + 5;
    }

    @Override
    protected void renderFixed(DrawContext ctx, int mouseX, int mouseY) {
        int left = frame.screenLeft();
        int top = frame.screenBottom() - BOTTOM;
        ctx.fill(left, top, frame.screenRight(), frame.screenBottom(), 0xFF1C1C25);
        ctx.fill(left, top, frame.screenRight(), top + 1, 0xFF0B0B10);
        ctx.drawText(textRenderer, Text.translatable("spotify.blockphone.client_id"), left + 4, top + 3, MUTED, false);
        pill(ctx, Text.translatable("spotify.blockphone.save"), frame.screenRight() - 36, top + 11, 32, GREEN, 0xFF101014,
                mouseX, mouseY, this::save);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if ((keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) && field.isFocused()) {
            save();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    private void save() {
        String id = value.trim();
        if (!id.matches("[0-9a-fA-F]{32}")) {
            field.setEditableColor(0xFFFF8080);
            return;
        }
        SpotifyAccount.setClientId(id);
        close();
    }
}
