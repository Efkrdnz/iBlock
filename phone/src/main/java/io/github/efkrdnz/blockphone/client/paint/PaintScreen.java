package io.github.efkrdnz.blockphone.client.paint;

import com.google.gson.JsonObject;
import io.github.efkrdnz.blockphone.BlockPhone;
import io.github.efkrdnz.blockphone.client.photo.PhotoFilter;
import io.github.efkrdnz.blockphone.client.photo.PhotoStorage;
import io.github.efkrdnz.blockphone.client.photo.PhotoTextures;
import io.github.efkrdnz.blockphone.client.screen.PhoneScreen;
import io.github.efkrdnz.blockphone.client.screen.PhoneSounds;
import io.github.efkrdnz.blockphone.client.screen.PixelButton;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.text.Text;
import net.minecraft.util.Util;
import net.minecraft.util.math.MathHelper;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

/**
 * Paint: draw on a blank canvas or on a photo from the gallery. Left mouse paints with the
 * tool, right mouse rubs out, the wheel zooms in on the picture and the middle mouse moves it.
 * Big shows the picture over the whole game window. Saving adds a new picture to the gallery
 * and leaves the photo it started from as it was.
 */
public class PaintScreen extends PhoneScreen {
    private static final int BAR = 14;
    private static final int TOOL = 14;
    private static final int SWATCH_ROW = 9;
    private static final int BACKGROUND = 0xFF15151C;
    private static final int BAR_COLOR = 0xFF26262F;
    private static final int ACCENT = 0xFFE07830;
    private static final int[] SIZES = {1, 2, 3, 5, 8, 13, 21};
    private static final float MAX_ZOOM = 16;
    private static final long CONFIRM_MS = 3000L;
    /** Pixels of a photo or blank canvas a brush of size 1 is, for every this many pixels of its long side. */
    private static final double BRUSH_UNIT_PER = 480;
    /** The 16 dye colours, white to pink. */
    static final int[] PALETTE = {
        0xFFF9FFFE, 0xFF9D9D97, 0xFF474F52, 0xFF1D1D21, 0xFF835432, 0xFFB02E26, 0xFFF9801D, 0xFFFED83D,
        0xFF80C71F, 0xFF5E7C16, 0xFF169C9C, 0xFF3AB3DA, 0xFF3C44AA, 0xFF8932B8, 0xFFC74EBD, 0xFFF38BAA,
    };

    enum Tool { PEN, ERASER, FILL, PICKER }

    private record Hit(PixelButton box, Runnable action) {
    }

    @Nullable
    private PaintCanvas canvas;
    @Nullable
    private final Path photo;
    @Nullable
    private Text problem;
    private Tool tool = Tool.PEN;
    private int color = 0xFF1D1D21;
    private int sizeIndex = 1;
    /** Showing the picture over the whole window rather than on the phone. */
    private boolean big;
    private float zoom = 1;
    /** How far the picture is moved from the middle, in screen pixels. */
    private double panX;
    private double panY;
    private boolean painting;
    private boolean erasingStroke;
    private boolean panning;
    private double lastX;
    private double lastY;
    private boolean saving;
    @Nullable
    private Text message;
    private long messageUntil;
    private long leaveArmedUntil = -1L;
    private final List<Hit> hits = new ArrayList<>();
    // Layout, worked out each frame.
    private int areaLeft;
    private int areaTop;
    private int areaRight;
    private int areaBottom;
    private int canvasTop;
    private int canvasBottom;

    private PaintScreen(Screen parent, @Nullable PaintCanvas canvas, @Nullable Path photo) {
        super(Text.translatable("app.blockphone.paint"), parent);
        this.canvas = canvas;
        this.photo = photo;
    }

    /** A blank white canvas of this size. */
    public static PaintScreen blank(Screen parent, int width, int height) {
        return new PaintScreen(parent, PaintCanvas.blank(width, height), null);
    }

    /** Paints on a copy of a photo, which is loaded first. */
    public static PaintScreen photo(Screen parent, Path file) {
        PaintScreen screen = new PaintScreen(parent, null, file);
        CompletableFuture.supplyAsync(() -> {
            try (InputStream in = Files.newInputStream(file);
                 NativeImage read = NativeImage.read(NativeImage.Format.RGBA, in)) {
                return PhotoStorage.scaleDown(read, PhotoStorage.MAX_PHOTO_SIZE);
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        }, Util.getIoWorkerExecutor()).whenCompleteAsync((image, error) -> {
            if (error != null) {
                BlockPhone.LOGGER.warn("Could not open {} to paint", file, error);
                screen.problem = Text.translatable("paint.blockphone.open_failed");
            } else if (screen.client == null || screen.client.currentScreen != screen) {
                image.close();
            } else {
                screen.canvas = PaintCanvas.of(image);
            }
        }, MinecraftClient.getInstance());
        return screen;
    }

    // ---- layout ----

    private void layout() {
        if (big) {
            areaLeft = 0;
            areaTop = 0;
            areaRight = width;
            areaBottom = height;
        } else {
            areaLeft = frame.screenLeft();
            areaTop = frame.contentTop();
            areaRight = frame.screenRight();
            areaBottom = frame.screenBottom();
        }
        canvasTop = areaTop + BAR;
        canvasBottom = areaBottom - TOOL - 2 - paletteRows() * SWATCH_ROW - 2;
    }

    /** One row of colours if there is room for them, two otherwise. */
    private int paletteRows() {
        return (areaRight - areaLeft - 4) / PALETTE.length >= 12 ? 1 : 2;
    }

    private double fitScale() {
        if (canvas == null) {
            return 1;
        }
        return Math.min((areaRight - areaLeft - 4) / (double) canvas.width, (canvasBottom - canvasTop - 4) / (double) canvas.height);
    }

    private double scale() {
        return fitScale() * zoom;
    }

    /** Top left of the picture on screen. */
    private double pictureX() {
        return (areaLeft + areaRight) / 2.0 + panX - canvas.width * scale() / 2;
    }

    private double pictureY() {
        return (canvasTop + canvasBottom) / 2.0 + panY - canvas.height * scale() / 2;
    }

    private boolean inCanvasArea(double x, double y) {
        return x >= areaLeft && x < areaRight && y >= canvasTop && y < canvasBottom;
    }

    /** The radius of the brush in picture pixels. */
    private double radius() {
        double unit = canvas == null ? 1 : Math.max(1, Math.round(Math.max(canvas.width, canvas.height) / BRUSH_UNIT_PER));
        return SIZES[sizeIndex] * unit / 2.0;
    }

    // ---- drawing ----

    @Override
    public void renderBackground(DrawContext ctx, int mouseX, int mouseY, float delta) {
        if (big) {
            ctx.fill(0, 0, width, height, BACKGROUND);
            layout();
            renderPaint(ctx, mouseX, mouseY);
        } else {
            super.renderBackground(ctx, mouseX, mouseY, delta);
        }
    }

    @Override
    protected void renderScreenBackground(DrawContext ctx) {
        ctx.fill(frame.screenLeft(), frame.screenTop(), frame.screenRight(), frame.screenBottom(), BACKGROUND);
    }

    @Override
    protected void renderContent(DrawContext ctx, int mouseX, int mouseY, float delta) {
        layout();
        renderPaint(ctx, mouseX, mouseY);
    }

    private void renderPaint(DrawContext ctx, int mouseX, int mouseY) {
        hits.clear();
        ctx.fill(areaLeft, canvasTop, areaRight, canvasBottom, 0xFF0E0E14);
        if (canvas != null) {
            double s = scale();
            canvas.upload(s < 1);
            int x = (int) Math.round(pictureX());
            int y = (int) Math.round(pictureY());
            int w = (int) Math.round(canvas.width * s);
            int h = (int) Math.round(canvas.height * s);
            ctx.enableScissor(areaLeft, canvasTop, areaRight, canvasBottom);
            ctx.fill(x - 1, y - 1, x + w + 1, y + h + 1, 0xFF000000);
            ctx.drawTexture(canvas.textureId(), x, y, w, h, 0, 0, canvas.width, canvas.height, canvas.width, canvas.height);
            if (inCanvasArea(mouseX, mouseY) && !panning && (tool == Tool.PEN || tool == Tool.ERASER)) {
                // The brush's size, as a square outline under the mouse.
                int r = Math.max(1, (int) Math.round(radius() * s));
                outline(ctx, mouseX - r, mouseY - r, mouseX + r, mouseY + r, 0xC0FFFFFF);
            }
            ctx.disableScissor();
        } else {
            Text text = problem != null ? problem : Text.translatable("gallery.blockphone.loading");
            ctx.drawText(textRenderer, text, (areaLeft + areaRight - textRenderer.getWidth(text)) / 2,
                    (canvasTop + canvasBottom) / 2 - 4, problem != null ? 0xFFFF9090 : 0xFF808090, false);
        }
        renderTopBar(ctx, mouseX, mouseY);
        renderTools(ctx, mouseX, mouseY);
        renderPalette(ctx, mouseX, mouseY);
        if (message != null && Util.getMeasuringTimeMs() < messageUntil) {
            int w = Math.min(areaRight - areaLeft - 8, textRenderer.getWidth(message) + 8);
            var lines = textRenderer.wrapLines(message, w - 6);
            int x = (areaLeft + areaRight - w) / 2;
            int h = 3 + lines.size() * 9;
            int y = canvasBottom - 4 - h;
            ctx.fill(x, y, x + w, y + h, 0xE0101016);
            for (int i = 0; i < lines.size(); i++) {
                ctx.drawText(textRenderer, lines.get(i), x + 4, y + 2 + i * 9, 0xFFFFFFFF, false);
            }
        }
    }

    private void renderTopBar(DrawContext ctx, int mouseX, int mouseY) {
        ctx.fill(areaLeft, areaTop, areaRight, areaTop + BAR, BAR_COLOR);
        int x = areaLeft + 2;
        x = button(ctx, x, Text.translatable("paint.blockphone.undo"), canvas != null && canvas.canUndo() ? 0xFF3A3A48 : 0xFF2A2A34,
                mouseX, mouseY, this::undo);
        x = button(ctx, x, Text.translatable(big ? "paint.blockphone.small" : "paint.blockphone.big"), 0xFF3A3A48,
                mouseX, mouseY, this::toggleBig);
        Text save = Text.translatable(saving ? "paint.blockphone.saving" : "paint.blockphone.save");
        int sw = textRenderer.getWidth(save) + 8;
        PixelButton saveBox = new PixelButton(areaRight - 2 - sw, areaTop + 1, sw, BAR - 2);
        saveBox.draw(ctx, textRenderer, save, ACCENT, mouseX, mouseY);
        hits.add(new Hit(saveBox, this::save));
        if (big && areaRight - areaLeft > 200) {
            Text title = photo != null ? Text.translatable("paint.blockphone.editing", photo.getFileName().toString())
                    : Text.translatable("app.blockphone.paint");
            ctx.drawText(textRenderer, title, x + 4, areaTop + 3, 0xFFA0A0B0, false);
        }
    }

    private int button(DrawContext ctx, int x, Text label, int color, int mouseX, int mouseY, Runnable action) {
        int w = textRenderer.getWidth(label) + 8;
        PixelButton box = new PixelButton(x, areaTop + 1, w, BAR - 2);
        box.draw(ctx, textRenderer, label, color, mouseX, mouseY);
        hits.add(new Hit(box, action));
        return x + w + 2;
    }

    private void renderTools(DrawContext ctx, int mouseX, int mouseY) {
        int top = canvasBottom + 1;
        ctx.fill(areaLeft, canvasBottom, areaRight, areaBottom, BAR_COLOR);
        int x = areaLeft + 2;
        for (Tool t : Tool.values()) {
            PixelButton box = new PixelButton(x, top, TOOL, TOOL - 1);
            boolean on = tool == t;
            ctx.fill(box.x(), box.y(), box.x() + box.width(), box.y() + box.height(), on ? ACCENT : box.contains(mouseX, mouseY) ? 0xFF4A4A58 : 0xFF3A3A48);
            drawToolIcon(ctx, t, box.x() + 3, box.y() + 2);
            hits.add(new Hit(box, () -> tool = t));
            x += TOOL + 1;
        }
        x += 3;
        // Brush size: minus, a dot of the size, plus.
        PixelButton minus = new PixelButton(x, top, 9, TOOL - 1);
        minus.draw(ctx, textRenderer, Text.literal("-"), 0xFF3A3A48, mouseX, mouseY);
        hits.add(new Hit(minus, () -> sizeIndex = Math.max(0, sizeIndex - 1)));
        x += 10;
        int dot = Math.min(9, 1 + sizeIndex * 4 / 3);
        ctx.fill(x + 5 - dot / 2 - 1, top + 6 - dot / 2 - 1, x + 5 - dot / 2 + dot + 1, top + 6 - dot / 2 + dot + 1, 0xFF0B0B10);
        ctx.fill(x + 5 - dot / 2, top + 6 - dot / 2, x + 5 - dot / 2 + dot, top + 6 - dot / 2 + dot, 0xFFFFFFFF);
        x += 11;
        PixelButton plus = new PixelButton(x, top, 9, TOOL - 1);
        plus.draw(ctx, textRenderer, Text.literal("+"), 0xFF3A3A48, mouseX, mouseY);
        hits.add(new Hit(plus, () -> sizeIndex = Math.min(SIZES.length - 1, sizeIndex + 1)));
        // The colour in use, on the right.
        int cx = areaRight - 2 - 14;
        ctx.fill(cx, top, cx + 14, top + TOOL - 1, 0xFF0B0B10);
        ctx.fill(cx + 1, top + 1, cx + 13, top + TOOL - 2, color);
    }

    private void renderPalette(DrawContext ctx, int mouseX, int mouseY) {
        int rows = paletteRows();
        int perRow = PALETTE.length / rows;
        int top = canvasBottom + TOOL + 2;
        float w = (areaRight - areaLeft - 4) / (float) perRow;
        for (int i = 0; i < PALETTE.length; i++) {
            int row = i / perRow;
            int col = i % perRow;
            int x0 = areaLeft + 2 + Math.round(col * w);
            int x1 = areaLeft + 2 + Math.round((col + 1) * w) - 1;
            int y0 = top + row * SWATCH_ROW;
            PixelButton box = new PixelButton(x0, y0, x1 - x0, SWATCH_ROW - 1);
            boolean chosen = color == PALETTE[i];
            ctx.fill(x0, y0, x1, y0 + SWATCH_ROW - 1, chosen ? 0xFFFFFFFF : 0xFF0B0B10);
            ctx.fill(x0 + 1, y0 + 1, x1 - 1, y0 + SWATCH_ROW - 2, PALETTE[i]);
            int c = PALETTE[i];
            hits.add(new Hit(box, () -> {
                color = c;
                if (tool == Tool.ERASER || tool == Tool.PICKER) {
                    tool = Tool.PEN;
                }
            }));
        }
    }

    /** Small pixel icons for the tools, 8 by 9. */
    private static void drawToolIcon(DrawContext ctx, Tool tool, int x, int y) {
        int w = 0xFFFFFFFF;
        switch (tool) {
            case PEN -> {
                for (int i = 0; i < 6; i++) {
                    ctx.fill(x + 6 - i, y + i, x + 8 - i, y + i + 2, i < 1 ? 0xFFF38BAA : w);
                }
                ctx.fill(x, y + 7, x + 2, y + 9, 0xFF1D1D21);
            }
            case ERASER -> {
                ctx.fill(x + 1, y + 2, x + 7, y + 8, 0xFFF38BAA);
                ctx.fill(x + 1, y + 6, x + 7, y + 8, w);
            }
            case FILL -> {
                ctx.fill(x + 1, y + 3, x + 6, y + 9, w);
                ctx.fill(x + 2, y + 4, x + 5, y + 8, 0xFF3A3A48);
                ctx.fill(x + 2, y + 1, x + 5, y + 3, w);
                ctx.fill(x + 6, y + 5, x + 8, y + 9, 0xFF3AB3DA);
            }
            case PICKER -> {
                ctx.fill(x + 5, y, x + 8, y + 3, w);
                for (int i = 0; i < 5; i++) {
                    ctx.fill(x + 4 - i, y + 3 + i, x + 6 - i, y + 4 + i, w);
                }
            }
        }
    }

    private static void outline(DrawContext ctx, double x0, double y0, double x1, double y1, int color) {
        int a = (int) x0;
        int b = (int) y0;
        int c = (int) x1;
        int d = (int) y1;
        ctx.fill(a, b, c, b + 1, color);
        ctx.fill(a, d - 1, c, d, color);
        ctx.fill(a, b, a + 1, d, color);
        ctx.fill(c - 1, b, c, d, color);
    }

    // ---- input ----

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (!big && button == 0 && frame.isOverHomeButton(mouseX, mouseY)) {
            return super.mouseClicked(mouseX, mouseY, button);
        }
        if (button == 0) {
            for (Hit hit : List.copyOf(hits)) {
                if (hit.box().contains(mouseX, mouseY)) {
                    PhoneSounds.click();
                    hit.action().run();
                    return true;
                }
            }
        }
        if (canvas == null || !inCanvasArea(mouseX, mouseY)) {
            return super.mouseClicked(mouseX, mouseY, button);
        }
        if (button == GLFW.GLFW_MOUSE_BUTTON_MIDDLE) {
            panning = true;
            lastX = mouseX;
            lastY = mouseY;
            return true;
        }
        double px = (mouseX - pictureX()) / scale();
        double py = (mouseY - pictureY()) / scale();
        if (button == 1 || (button == 0 && tool == Tool.ERASER) || (button == 0 && tool == Tool.PEN)) {
            canvas.checkpoint();
            painting = true;
            erasingStroke = button == 1 || tool == Tool.ERASER;
            canvas.dab(px, py, radius(), PaintCanvas.fromArgb(color), erasingStroke);
            lastX = px;
            lastY = py;
            return true;
        }
        if (button == 0 && tool == Tool.FILL) {
            canvas.checkpoint();
            canvas.fill((int) Math.floor(px), (int) Math.floor(py), PaintCanvas.fromArgb(color), canvas.editingPhoto() ? 24 : 8);
            return true;
        }
        if (button == 0 && tool == Tool.PICKER) {
            int ix = (int) Math.floor(px);
            int iy = (int) Math.floor(py);
            if (ix >= 0 && iy >= 0 && ix < canvas.width && iy < canvas.height) {
                color = PaintCanvas.toArgb(canvas.get(ix, iy)) | 0xFF000000;
                tool = Tool.PEN;
            }
            return true;
        }
        return true;
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double deltaX, double deltaY) {
        if (panning) {
            panX += mouseX - lastX;
            panY += mouseY - lastY;
            lastX = mouseX;
            lastY = mouseY;
            clampPan();
            return true;
        }
        if (painting && canvas != null) {
            double px = (mouseX - pictureX()) / scale();
            double py = (mouseY - pictureY()) / scale();
            canvas.line(lastX, lastY, px, py, radius(), PaintCanvas.fromArgb(color), erasingStroke);
            lastX = px;
            lastY = py;
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, deltaX, deltaY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        painting = false;
        panning = false;
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        if (canvas == null || !inCanvasArea(mouseX, mouseY) || verticalAmount == 0) {
            return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
        }
        // Zoom about the mouse, so the spot under it stays put.
        double px = (mouseX - pictureX()) / scale();
        double py = (mouseY - pictureY()) / scale();
        zoom = MathHelper.clamp(zoom * (verticalAmount > 0 ? 1.25F : 0.8F), 1, MAX_ZOOM);
        panX += mouseX - (pictureX() + px * scale());
        panY += mouseY - (pictureY() + py * scale());
        if (zoom == 1) {
            panX = 0;
            panY = 0;
        }
        clampPan();
        return true;
    }

    /** Keeps at least part of the picture in view. */
    private void clampPan() {
        if (canvas == null) {
            return;
        }
        double maxX = Math.max(0, (canvas.width * scale() - (areaRight - areaLeft)) / 2 + 20);
        double maxY = Math.max(0, (canvas.height * scale() - (canvasBottom - canvasTop)) / 2 + 20);
        panX = MathHelper.clamp(panX, -maxX, maxX);
        panY = MathHelper.clamp(panY, -maxY, maxY);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        boolean control = (modifiers & (GLFW.GLFW_MOD_CONTROL | GLFW.GLFW_MOD_SUPER)) != 0;
        if (control && keyCode == GLFW.GLFW_KEY_Z) {
            undo();
            return true;
        }
        if (control && keyCode == GLFW.GLFW_KEY_S) {
            save();
            return true;
        }
        switch (keyCode) {
            case GLFW.GLFW_KEY_F -> toggleBig();
            case GLFW.GLFW_KEY_B, GLFW.GLFW_KEY_P -> tool = Tool.PEN;
            case GLFW.GLFW_KEY_E -> tool = Tool.ERASER;
            case GLFW.GLFW_KEY_G -> tool = Tool.FILL;
            case GLFW.GLFW_KEY_I -> tool = Tool.PICKER;
            case GLFW.GLFW_KEY_LEFT_BRACKET -> sizeIndex = Math.max(0, sizeIndex - 1);
            case GLFW.GLFW_KEY_RIGHT_BRACKET -> sizeIndex = Math.min(SIZES.length - 1, sizeIndex + 1);
            default -> {
                return super.keyPressed(keyCode, scanCode, modifiers);
            }
        }
        return true;
    }

    // ---- actions ----

    private void undo() {
        if (canvas != null) {
            canvas.undo();
        }
    }

    private void toggleBig() {
        big = !big;
        zoom = 1;
        panX = 0;
        panY = 0;
    }

    private void say(Text text) {
        message = text;
        messageUntil = Util.getMeasuringTimeMs() + 2500L;
    }

    /** Adds the picture to the gallery as a new photo. */
    private void save() {
        if (canvas == null || saving) {
            return;
        }
        saving = true;
        JsonObject metadata = photo != null ? PhotoStorage.readMetadata(photo).map(JsonObject::deepCopy).orElseGet(JsonObject::new)
                : new JsonObject();
        metadata.addProperty("painted", true);
        if (photo != null) {
            metadata.addProperty("paintedFrom", photo.getFileName().toString());
        }
        PaintCanvas saved = canvas;
        saved.modified = false;
        PhotoStorage.save(saved.snapshot(), PhotoFilter.NONE, metadata).whenCompleteAsync((path, error) -> {
            saving = false;
            if (error != null) {
                BlockPhone.LOGGER.error("Could not save painting", error);
                saved.modified = true;
                say(Text.translatable("paint.blockphone.save_failed"));
            } else {
                PhotoTextures.invalidate(path);
                say(Text.translatable("paint.blockphone.saved"));
            }
        }, MinecraftClient.getInstance());
    }

    @Override
    public void close() {
        if (canvas != null && canvas.modified && leaveArmedUntil < Util.getMeasuringTimeMs()) {
            // Not saved: a second press within a few seconds leaves anyway.
            leaveArmedUntil = Util.getMeasuringTimeMs() + CONFIRM_MS;
            say(Text.translatable("paint.blockphone.unsaved"));
            return;
        }
        super.close();
    }

    @Override
    public void removed() {
        if (canvas != null) {
            canvas.close();
            canvas = null;
        }
    }
}
