package io.github.efkrdnz.blockphone.client.games;

import io.github.efkrdnz.blockphone.client.screen.PhoneScreen;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.Util;
import org.lwjgl.glfw.GLFW;

final class PebbleGame extends PhoneScreen {
    private static final Identifier VIEW = Identifier.of("blockphone", "pebble_view");
    private static final int BAR = 13, TOOLBOX = 40;
    // Keep builds when switching apps for the duration of the client session.
    private static final PebbleWorld WORLD = new PebbleWorld();
    private NativeImageBackedTexture texture;
    private int left, top, w, h;
    private int selected = 1;
    private boolean building, dirty = true, dragging;
    private double pressX, pressY;
    private int pressed = -1;
    private long previous, warningUntil;

    PebbleGame(Screen parent) {
        super(Text.translatable("games.blockphone.pebble"), parent);
    }

    @Override
    protected void init() {
        super.init();
        left = frame.screenLeft();
        top = frame.contentTop() + BAR;
        w = frame.screenWidth();
        h = Math.max(1, frame.screenBottom() - top - TOOLBOX);
        releaseTexture();
        previous = Util.getMeasuringTimeMs();
    }

    private void releaseTexture() {
        if (texture != null) {
            client.getTextureManager().destroyTexture(VIEW);
            texture = null;
        }
    }

    @Override
    public void removed() {
        pressed = -1;
        releaseTexture();
    }

    private int axis(int positive, int negative) {
        long window = client.getWindow().getHandle();
        return GLFW.glfwGetKey(window, positive) - GLFW.glfwGetKey(window, negative);
    }

    private void update(long now) {
        double dt = Math.clamp((now - previous) / 1000., 0, .08);
        previous = now;
        if (client.currentScreen != this || !client.isWindowFocused()) return;
        int turn = axis(GLFW.GLFW_KEY_RIGHT, GLFW.GLFW_KEY_LEFT);
        int tilt = axis(GLFW.GLFW_KEY_UP, GLFW.GLFW_KEY_DOWN);
        int f = axis(GLFW.GLFW_KEY_W, GLFW.GLFW_KEY_S);
        int r = axis(GLFW.GLFW_KEY_D, GLFW.GLFW_KEY_A);
        int up = axis(GLFW.GLFW_KEY_SPACE, GLFW.GLFW_KEY_LEFT_SHIFT);
        if (turn != 0 || tilt != 0 || f != 0 || r != 0 || up != 0) {
            WORLD.look(turn * dt * 2, tilt * dt * 2);
            double step = dt * 5 / Math.max(1, Math.sqrt(f*f + r*r + up*up));
            WORLD.move(f * step, r * step, up * step);
            dirty = true;
        }
    }

    private void renderWorld(DrawContext ctx) {
        if (texture == null) {
            texture = new NativeImageBackedTexture(w, h, false);
            client.getTextureManager().registerTexture(VIEW, texture);
            dirty = true;
        }
        if (dirty) {
            NativeImage image = texture.getImage();
            for (int row = 0; row < h; row++) {
                for (int col = 0; col < w; col++) {
                    int rgb = WORLD.pixel(u(col + .5), v(row + .5));
                    image.setColor(col, row, 0xff000000 | Integer.reverseBytes(rgb) >>> 8);
                }
            }
            texture.upload();
            dirty = false;
        }
        ctx.drawTexture(VIEW, left, top, 0, 0, w, h, w, h);
    }

    private double u(double x) { return (x - w * .5) / (w * .75); }
    private double v(double y) { return (h * .5 - y) / (w * .75); }

    @Override
    protected void renderScreenBackground(DrawContext ctx) {
        ctx.fill(left, frame.screenTop(), left + w, frame.screenBottom(), 0xff172438);
    }

    @Override
    protected void renderContent(DrawContext ctx, int mx, int my, float delta) {
        long now = Util.getMeasuringTimeMs();
        update(now);
        renderWorld(ctx);
        int bottom = top + h;
        int cx = left + w / 2, cy = top + h / 2;
        ctx.fill(cx - 3, cy - 1, cx + 4, cy + 2, 0x77332244);
        ctx.fill(cx - 1, cy - 3, cx + 2, cy + 4, 0x77332244);
        ctx.fill(cx - 3, cy, cx + 4, cy + 1, -1);
        ctx.fill(cx, cy - 3, cx + 1, cy + 4, -1);
        ctx.drawText(textRenderer, textRenderer.trimToWidth(title.getString(), w - 45),
                left + 3, top - 11, -1, false);
        ctx.fill(left + w - 39, top - 12, left + w - 1, top - 1, building ? 0xff287456 : 0xff904638);
        ctx.drawCenteredTextWithShadow(textRenderer, building ? "+ Place" : "- Break", left + w - 20, top - 10, -1);
        if (now < warningUntil) {
            ctx.drawCenteredTextWithShadow(textRenderer, "Aim closer", cx, cy + 8, 0xffffedac);
        }
        ctx.drawCenteredTextWithShadow(textRenderer, PebbleWorld.NAMES[selected], cx, bottom - 11, -1);
        for (int i = 1; i <= 7; i++) {
            int a = left + (i-1)*w/7, b = left + i*w/7;
            if (selected == i) ctx.fill(a, bottom+1, b, bottom+17, 0xffffefbc);
            ctx.fill(a+2, bottom+3, b-2, bottom+15, 0xff000000 | PebbleWorld.COLORS[i]);
            ctx.fill(a+2, bottom+3, b-2, bottom+6, 0x55ffffff);
            ctx.fill(b-5, bottom+6, b-2, bottom+15, 0x44251536);
        }
        hint(ctx, "WASD fly  Space/Shift", bottom + 19);
        hint(ctx, "Drag look  L/R edit", bottom + 29);
    }

    private void hint(DrawContext ctx, String text, int y) {
        float scale = Math.min(1f, (w - 4f) / textRenderer.getWidth(text));
        ctx.getMatrices().push();
        ctx.getMatrices().translate(left + w / 2f, y, 0);
        ctx.getMatrices().scale(scale, scale, 1);
        ctx.drawCenteredTextWithShadow(textRenderer, text, 0, 0, 0xffbed6e3);
        ctx.getMatrices().pop();
    }

    private void edit(double x, double y, boolean place) {
        if (WORLD.edit(u(x - left), v(y - top), place ? selected : 0)) {
            dirty = true;
            warningUntil = 0;
        } else {
            warningUntil = Util.getMeasuringTimeMs() + 850;
        }
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        if (x >= left && x < left + w && button <= 1) {
            if (y >= top && y < top + h) {
                pressed = button;
                pressX = x;
                pressY = y;
                dragging = false;
                return true;
            }
            if (y >= top + h && y < top + h + 18) {
                selected = 1 + (int)((x - left) * 7 / w);
                return true;
            }
            if (x >= left + w - 39 && y >= top - BAR && y < top) {
                building = !building;
                return true;
            }
        }
        return super.mouseClicked(x, y, button);
    }

    @Override
    public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        if (button != pressed) return super.mouseDragged(x, y, button, dx, dy);
        if (dragging || Math.hypot(x - pressX, y - pressY) > 2) {
            dragging = true;
            WORLD.look(dx * 3 / w, -dy * 3 / w);
            dirty = true;
        }
        return true;
    }

    @Override
    public boolean mouseReleased(double x, double y, int button) {
        if (button != pressed) return super.mouseReleased(x, y, button);
        pressed = -1;
        if (!dragging && x >= left && x < left+w && y >= top && y < top+h) {
            edit(x, y, button == 1 || building);
        }
        return true;
    }

    @Override
    public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        selected = 1 + Math.floorMod(selected - 1 - (int)Math.signum(vertical), 7);
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (key >= GLFW.GLFW_KEY_1 && key <= GLFW.GLFW_KEY_7) {
            selected = key - GLFW.GLFW_KEY_1 + 1;
            return true;
        }
        if (key == GLFW.GLFW_KEY_F || key == GLFW.GLFW_KEY_G) {
            edit(left + w * .5, top + h * .5, key == GLFW.GLFW_KEY_G);
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }
}
