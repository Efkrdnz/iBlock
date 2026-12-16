package io.github.efkrdnz.blockphone.client.screen;

import io.github.efkrdnz.blockphone.client.handheld.HandCursor;
import io.github.efkrdnz.blockphone.client.handheld.HandheldPhone;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;

/** A fixed-size game on the lifted phone. The child keeps its own clock and controls. */
public final class LandscapeGameScreen extends PhoneScreen {
    private final Screen game;
    private final int gameWidth, gameHeight;
    private final boolean fromHand;
    private float scale, left, top;

    public LandscapeGameScreen(PhoneScreen parent, Screen game, int gameWidth, int gameHeight) {
        super(game.getTitle(), parent);
        this.game = game;
        this.gameWidth = gameWidth;
        this.gameHeight = gameHeight;
        fromHand = HandCursor.dispatching()
                || (net.minecraft.client.MinecraftClient.getInstance().currentScreen instanceof LandscapeGameScreen previous
                && previous.parent == parent && previous.fromHand);
    }

    public boolean returnsToHand(Screen next) {
        return fromHand && next == parent && HandheldPhone.isMirroring(next);
    }

    @Override
    protected void init() {
        super.init();
        frame = PhoneFrame.landscape(width, height);
        int w = frame.screenWidth(), h = frame.screenBottom() - frame.screenTop();
        scale = Math.min((w - 6f) / gameWidth, (h - 6f) / gameHeight);
        left = frame.screenLeft() + (w - gameWidth * scale) / 2;
        top = frame.screenTop() + (h - gameHeight * scale) / 2;
        game.init(client, gameWidth, gameHeight);
    }

    @Override public boolean canMirrorOnClose() { return false; }
    @Override public void tick() { game.tick(); }
    @Override public void removed() { game.removed(); }
    @Override public void close() { game.close(); }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        return game.keyPressed(key, scan, mods);
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        if (button == 0 && overBack(x, y)) {
            PhoneSounds.click();
            close();
            return true;
        }
        double gx = (x - left) / scale, gy = (y - top) / scale;
        if (gx < 0 || gy < 0 || gx >= gameWidth || gy >= gameHeight) return false;
        return game.mouseClicked(gx, gy, button);
    }

    private boolean overBack(double x, double y) {
        return x >= frame.screenLeft() && x < left - 1
                && y >= frame.screenTop() + 3 && y < frame.screenTop() + 27;
    }

    @Override
    public void renderBackground(DrawContext ctx, int mx, int my, float delta) {
        if (!isLifted()) frame.drawBody(ctx, false);
        ctx.enableScissor(frame.screenLeft(), frame.screenTop(), frame.screenRight(), frame.screenBottom());
        try {
            ctx.fill(frame.screenLeft(), frame.screenTop(), frame.screenRight(), frame.screenBottom(), 0xFF04100A);
            renderContent(ctx, mx, my, delta);
            int center = (int) (frame.screenLeft() + left) / 2;
            ModernIcons.Symbol.BACK.draw(ctx, center - 6, frame.screenTop() + 9, 12,
                    overBack(mx, my) ? 0xFFFFFFFF : 0xFF6CFF8E);
            frame.drawCorners(ctx);
        } finally {
            ctx.disableScissor();
        }
    }

    @Override
    protected void renderContent(DrawContext ctx, int mx, int my, float delta) {
        var matrices = ctx.getMatrices();
        matrices.push();
        try {
            matrices.translate(left, top, 0);
            matrices.scale(scale, scale, 1);
            game.render(ctx, (int) Math.floor((mx - left) / scale), (int) Math.floor((my - top) / scale), delta);
        } finally {
            matrices.pop();
        }
    }
}
