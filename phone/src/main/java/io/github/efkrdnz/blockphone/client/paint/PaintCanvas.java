package io.github.efkrdnz.blockphone.client.paint;

import io.github.efkrdnz.blockphone.BlockPhone;
import java.util.ArrayDeque;
import java.util.Deque;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.util.Identifier;
import org.jetbrains.annotations.Nullable;

/**
 * The picture being painted: its pixels (in the {@link NativeImage}'s own order, alpha blue
 * green red), the texture that shows them, and the undo history. For a photo, the photo as it
 * was is kept too, so the eraser brings it back.
 */
final class PaintCanvas implements AutoCloseable {
    /** Memory the undo history may use; bigger pictures keep fewer steps. */
    private static final long UNDO_BYTES = 48L * 1024 * 1024;
    private static int counter;

    final int width;
    final int height;
    private final int[] pixels;
    @Nullable
    private final int[] original;
    private final NativeImage image;
    private final NativeImageBackedTexture texture;
    private final Identifier textureId;
    private final Deque<int[]> undo = new ArrayDeque<>();
    private final int maxUndo;
    // The part changed since the texture was last updated.
    private int dirtyX0 = Integer.MAX_VALUE;
    private int dirtyY0 = Integer.MAX_VALUE;
    private int dirtyX1 = -1;
    private int dirtyY1 = -1;
    /** Changed since it was last saved. */
    boolean modified;

    /** A blank white canvas. */
    static PaintCanvas blank(int width, int height) {
        NativeImage image = new NativeImage(width, height, false);
        image.fillRect(0, 0, width, height, 0xFFFFFFFF);
        return new PaintCanvas(image, false);
    }

    /** A canvas holding a photo; the canvas owns {@code image} from now on. */
    static PaintCanvas of(NativeImage image) {
        return new PaintCanvas(image, true);
    }

    private PaintCanvas(NativeImage image, boolean keepOriginal) {
        this.image = image;
        this.width = image.getWidth();
        this.height = image.getHeight();
        this.pixels = new int[width * height];
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                pixels[y * width + x] = image.getColor(x, y) | 0xFF000000;
            }
        }
        this.original = keepOriginal ? pixels.clone() : null;
        this.maxUndo = (int) Math.max(3, Math.min(30, UNDO_BYTES / (4L * width * height)));
        this.texture = new NativeImageBackedTexture(image);
        this.textureId = MinecraftClient.getInstance().getTextureManager()
                .registerDynamicTexture(BlockPhone.MOD_ID + "_paint_" + counter++, texture);
        markDirty(0, 0, width - 1, height - 1);
    }

    Identifier textureId() {
        return textureId;
    }

    boolean editingPhoto() {
        return original != null;
    }

    /** Colour with alpha, blue, green and red from the top bits down. */
    int get(int x, int y) {
        return pixels[y * width + x];
    }

    /** Remembers the picture as it is, before a change, for {@link #undo}. */
    void checkpoint() {
        undo.push(pixels.clone());
        while (undo.size() > maxUndo) {
            undo.removeLast();
        }
    }

    boolean canUndo() {
        return !undo.isEmpty();
    }

    void undo() {
        if (undo.isEmpty()) {
            return;
        }
        System.arraycopy(undo.pop(), 0, pixels, 0, pixels.length);
        modified = true;
        markDirty(0, 0, width - 1, height - 1);
    }

    /** What the eraser paints at a pixel: the photo as it was, or white. */
    private int background(int index) {
        return original != null ? original[index] : 0xFFFFFFFF;
    }

    /**
     * Paints a round dab of {@code radius} pixels (0 is a single pixel) at {@code cx}, {@code cy}:
     * {@code color}, or the background when {@code erase}.
     */
    void dab(double cx, double cy, double radius, int color, boolean erase) {
        int x0 = (int) Math.floor(cx - radius);
        int x1 = (int) Math.floor(cx + radius);
        int y0 = (int) Math.floor(cy - radius);
        int y1 = (int) Math.floor(cy + radius);
        double r2 = radius <= 0.5 ? 0.25 : radius * radius;
        boolean touched = false;
        for (int y = Math.max(0, y0); y <= Math.min(height - 1, y1); y++) {
            for (int x = Math.max(0, x0); x <= Math.min(width - 1, x1); x++) {
                double dx = x + 0.5 - cx;
                double dy = y + 0.5 - cy;
                if (radius > 0.5 && dx * dx + dy * dy > r2) {
                    continue;
                }
                int index = y * width + x;
                pixels[index] = erase ? background(index) : color;
                touched = true;
            }
        }
        if (touched) {
            modified = true;
            markDirty(Math.max(0, x0), Math.max(0, y0), Math.min(width - 1, x1), Math.min(height - 1, y1));
        }
    }

    /** A line of dabs from one point to another, close enough together to look solid. */
    void line(double ax, double ay, double bx, double by, double radius, int color, boolean erase) {
        double length = Math.hypot(bx - ax, by - ay);
        double step = Math.max(0.5, radius / 2);
        int steps = Math.max(1, (int) Math.ceil(length / step));
        for (int i = 1; i <= steps; i++) {
            double t = i / (double) steps;
            dab(ax + (bx - ax) * t, ay + (by - ay) * t, radius, color, erase);
        }
    }

    /**
     * Fills the area around a pixel that has nearly its colour (each channel within
     * {@code tolerance}), as a paint bucket does.
     */
    void fill(int sx, int sy, int color, int tolerance) {
        if (sx < 0 || sy < 0 || sx >= width || sy >= height) {
            return;
        }
        int target = pixels[sy * width + sx];
        if (target == color) {
            return;
        }
        boolean[] seen = new boolean[pixels.length];
        int[] stack = new int[Math.min(pixels.length, 1 << 20)];
        int top = 0;
        stack[top++] = sy * width + sx;
        seen[sy * width + sx] = true;
        int minX = sx;
        int maxX = sx;
        int minY = sy;
        int maxY = sy;
        while (top > 0) {
            int index = stack[--top];
            pixels[index] = color;
            int x = index % width;
            int y = index / width;
            minX = Math.min(minX, x);
            maxX = Math.max(maxX, x);
            minY = Math.min(minY, y);
            maxY = Math.max(maxY, y);
            for (int n = 0; n < 4; n++) {
                int nx = x + (n == 0 ? 1 : n == 1 ? -1 : 0);
                int ny = y + (n == 2 ? 1 : n == 3 ? -1 : 0);
                if (nx < 0 || ny < 0 || nx >= width || ny >= height) {
                    continue;
                }
                int next = ny * width + nx;
                if (!seen[next] && close(pixels[next], target, tolerance)) {
                    seen[next] = true;
                    if (top == stack.length) {
                        stack = java.util.Arrays.copyOf(stack, Math.min(pixels.length, stack.length * 2));
                    }
                    stack[top++] = next;
                }
            }
        }
        modified = true;
        markDirty(minX, minY, maxX, maxY);
    }

    private static boolean close(int a, int b, int tolerance) {
        for (int shift = 0; shift < 24; shift += 8) {
            if (Math.abs(((a >> shift) & 0xFF) - ((b >> shift) & 0xFF)) > tolerance) {
                return false;
            }
        }
        return true;
    }

    private void markDirty(int x0, int y0, int x1, int y1) {
        dirtyX0 = Math.min(dirtyX0, x0);
        dirtyY0 = Math.min(dirtyY0, y0);
        dirtyX1 = Math.max(dirtyX1, x1);
        dirtyY1 = Math.max(dirtyY1, y1);
    }

    /** Sends the changed part to the texture; {@code smooth} when shown smaller than it is. */
    void upload(boolean smooth) {
        if (dirtyX1 < 0) {
            return;
        }
        int w = dirtyX1 - dirtyX0 + 1;
        int h = dirtyY1 - dirtyY0 + 1;
        for (int y = dirtyY0; y <= dirtyY1; y++) {
            int row = y * width;
            for (int x = dirtyX0; x <= dirtyX1; x++) {
                image.setColor(x, y, pixels[row + x]);
            }
        }
        texture.bindTexture();
        image.upload(0, dirtyX0, dirtyY0, dirtyX0, dirtyY0, w, h, smooth, false, false, false);
        dirtyX0 = dirtyY0 = Integer.MAX_VALUE;
        dirtyX1 = dirtyY1 = -1;
    }

    /** A copy of the picture as an image, for saving; the caller closes it. */
    NativeImage snapshot() {
        NativeImage copy = new NativeImage(width, height, false);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                copy.setColor(x, y, pixels[y * width + x]);
            }
        }
        return copy;
    }

    @Override
    public void close() {
        MinecraftClient.getInstance().getTextureManager().destroyTexture(textureId);
    }

    /** Converts a colour from the usual alpha red green blue order to the canvas's order. */
    static int fromArgb(int argb) {
        return (argb & 0xFF00FF00) | ((argb >> 16) & 0xFF) | ((argb & 0xFF) << 16);
    }

    /** Converts a canvas colour back to alpha red green blue, for drawing it on screen. */
    static int toArgb(int abgr) {
        return fromArgb(abgr); // The same swap of red and blue.
    }
}
