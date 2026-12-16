package io.github.efkrdnz.blockphone.client.screen;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;

/**
 * An app screen with a scrolling list or grid: subclasses draw the content in
 * {@link #renderScrolled} and register clickable regions with {@link #hit} while drawing.
 * Optional icon buttons go in the title bar. Addon apps can build on this too.
 */
public abstract class ScrollingAppScreen extends AppScreen {
    public static final int TEXT = 0xFFFFFFFF;
    public static final int MUTED = 0xFF9090A0;
    public static final int CARD = 0xFF1E1E28;

    protected double scroll;
    protected int contentHeight;
    private final List<Hit> hits = new ArrayList<>();
    private final List<TitleButton> titleButtons = new ArrayList<>();
    private boolean drawingScrolled;

    private record TitleButton(String[] icon, TitleGlyph glyph, Runnable action) {
    }

    /** {@code scrolled} regions only count where the scrolling area is visible. */
    private record Hit(int x, int y, int w, int h, boolean scrolled, Runnable action) {
    }

    protected ScrollingAppScreen(Text title, Screen parent, int accent) {
        super(title, parent, accent);
    }

    /**
     * Adds a 7×7 icon button to the title bar; the first one added is rightmost. The icon is
     * rows of text where 'o' is a lit pixel.
     */
    protected void addTitleButton(String[] icon, Runnable action) {
        titleButtons.add(new TitleButton(icon, TitleGlyph.match(icon), action));
    }

    /** Takes every title bar button away, to add a different set. */
    protected void clearTitleButtons() {
        titleButtons.clear();
    }

    @Override
    protected int titleRightInset() {
        return titleButtons.size() * 12;
    }

    protected int scrollTop() {
        return appTop();
    }

    protected int scrollBottom() {
        return frame.screenBottom();
    }

    protected double maxScroll() {
        return Math.max(0, contentHeight - (scrollBottom() - scrollTop()));
    }

    /** Registers a clickable region for this frame. */
    protected void hit(int x, int y, int w, int h, Runnable action) {
        hits.add(new Hit(x, y, w, h, drawingScrolled, action));
    }

    protected boolean hovered(int x, int y, int w, int h, int mouseX, int mouseY) {
        boolean inside = mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;
        return inside && (!drawingScrolled || (mouseY >= scrollTop() && mouseY < scrollBottom()));
    }

    @Override
    protected final void renderApp(DrawContext ctx, int mouseX, int mouseY, float delta) {
        hits.clear();
        int buttonX = frame.screenRight() - 12;
        for (TitleButton button : titleButtons) {
            int y = frame.contentTop() + 3;
            boolean hover = mouseX >= buttonX - 2 && mouseX < buttonX + 9 && mouseY >= y - 2 && mouseY < y + 9;
            if (frame.modern() && hover) {
                ModernUi.round(ctx, buttonX - 2, y - 2, 11, 11, 4, ModernUi.colors().tint());
            }
            if (frame.modern() && button.glyph() != null) {
                button.glyph().draw(ctx, buttonX, y, ModernUi.colors().blue());
            } else {
                drawPattern(ctx, button.icon(), buttonX, y, frame.modern() ? ModernUi.colors().blue() : hover ? 0xFFFFFFFF : 0xFFE0E0E8);
            }
            hit(buttonX - 2, y - 3, 11, 13, button.action());
            buttonX -= 12;
        }
        ctx.enableScissor(frame.screenLeft(), scrollTop(), frame.screenRight(), scrollBottom());
        drawingScrolled = true;
        contentHeight = renderScrolled(ctx, frame.screenLeft(), scrollTop() - (int) scroll, frame.screenWidth(), mouseX, mouseY);
        drawingScrolled = false;
        // Every scissor pushed must be popped, or the clip outlives the frame.
        ctx.disableScissor();
        scroll = Math.min(scroll, maxScroll());
        drawScrollbar(ctx);
        renderFixed(ctx, mouseX, mouseY);
    }

    /** Draws the scrolling content from ({@code left}, {@code top}) and returns its height. */
    protected abstract int renderScrolled(DrawContext ctx, int left, int top, int width, int mouseX, int mouseY);

    /** Draws parts that do not scroll, such as a bar at the bottom. */
    protected void renderFixed(DrawContext ctx, int mouseX, int mouseY) {
    }

    protected boolean visible(int y, int height) {
        return y + height > scrollTop() && y < scrollBottom();
    }

    /** Draws wrapped, centred, muted text and returns the height used. */
    protected int drawCentered(DrawContext ctx, Text text, int y) {
        int height = 0;
        for (OrderedText line : textRenderer.wrapLines(text, frame.screenWidth() - 16)) {
            int x = frame.screenLeft() + (frame.screenWidth() - textRenderer.getWidth(line)) / 2;
            ctx.drawText(textRenderer, line, x, y + height, frame.modern() && lightContent() ? ModernUi.colors().muted() : MUTED, false);
            height += 10;
        }
        return height;
    }

    /** Draws wrapped text and returns the height used. */
    protected int drawWrapped(DrawContext ctx, Text text, int x, int y, int width, int color) {
        int height = 0;
        for (OrderedText line : textRenderer.wrapLines(text, width)) {
            if (visible(y + height, 9)) {
                ctx.drawText(textRenderer, line, x, y + height, color, false);
            }
            height += 9;
        }
        return height;
    }

    /** Draws a small section heading and returns its height. */
    protected int drawHeading(DrawContext ctx, Text text, int x, int y) {
        ctx.drawText(textRenderer, text, x, y + 3, frame.modern() && lightContent() ? ModernUi.colors().muted() : MUTED, false);
        return 14;
    }

    /** Draws an icon made of text rows, 'o' being a lit pixel. */
    public static void drawPattern(DrawContext ctx, String[] icon, int x, int y, int color) {
        for (int row = 0; row < icon.length; row++) {
            for (int col = 0; col < icon[row].length(); col++) {
                if (icon[row].charAt(col) == 'o') {
                    ctx.fill(x + col, y + row, x + col + 1, y + row + 1, color);
                }
            }
        }
    }

    /** Recognise the built-in button patterns once. Addons retain their custom artwork. */
    private enum TitleGlyph {
        PLUS, PIN, BOOK, TRASH, REPEAT, SEARCH, LIBRARY, DEVICE, GEAR, REFRESH;

        private static final int STRIDE = 32, SIDE = 4 * STRIDE;
        private static RenderLayer layer;

        static TitleGlyph match(String[] pattern) {
            if (pattern.length != 7 && pattern.length != 5) return null;
            return switch (String.join("/", pattern).replace(' ', '.')) {
                case "...o.../...o.../...o.../ooooooo/...o.../...o.../...o..." -> PLUS;
                case ".ooooo./..ooo../..ooo../.ooooo./...o.../...o.../...o..." -> PIN;
                case "ooo.ooo/o.ooo.o/o..o..o/o..o..o/o..o..o/ooooooo/...o..." -> BOOK;
                case "..ooo../ooooooo/.o.o.o./.o.o.o./.o.o.o./.o.o.o./..ooo.." -> TRASH;
                case "....o../oooooo./o...o../o.....o/..o...o/.oooooo/..o...." -> REPEAT;
                case ".ooo.../o...o../o...o../o...o../.oooo../.....o./......o" -> SEARCH;
                case "o.o.o../o.o.o../o.o..o./o.o..o./o.o...o/o.o...o/o.o...o" -> LIBRARY;
                case "ooooooo/o.....o/o.....o/o.....o/ooooooo/...o.../.ooooo." -> DEVICE;
                case "...o.../.ooooo./.o...o./oo.o.oo/.o...o./.ooooo./...o...",
                     "..o.o../.ooooo./oo...oo/.o...o./oo...oo/.ooooo./..o.o..",
                     ".o.o.o./ooooooo/.oo.oo./oo...oo/.oo.oo./ooooooo/.o.o.o." -> GEAR;
                case "..ooo.o/.o...oo/o...ooo/o....../o.....o/.o...o./..ooo..",
                     ".ooo./o...o/o..oo/o..../.ooo." -> REFRESH;
                default -> null;
            };
        }

        void draw(DrawContext ctx, int x, int y, int color) {
            if (layer == null) layer = atlas();
            float u = (ordinal() % 4 * STRIDE + 2F) / SIDE;
            float v = (ordinal() / 4 * STRIDE + 2F) / SIDE;
            float size = 28F / SIDE;
            var m = ctx.getMatrices().peek().getPositionMatrix();
            var vc = ctx.getVertexConsumers().getBuffer(layer);
            int light = LightmapTextureManager.MAX_LIGHT_COORDINATE;
            vc.vertex(m, x, y, 0).color(color).texture(u, v).light(light);
            vc.vertex(m, x, y + 7, 0).color(color).texture(u, v + size).light(light);
            vc.vertex(m, x + 7, y + 7, 0).color(color).texture(u + size, v + size).light(light);
            vc.vertex(m, x + 7, y, 0).color(color).texture(u + size, v).light(light);
        }

        /** Ten white alpha masks on one texture, with two texels of padding on each side. */
        private static RenderLayer atlas() {
            var image = new BufferedImage(SIDE, SIDE, BufferedImage.TYPE_INT_ARGB);
            var sheet = image.createGraphics();
            for (TitleGlyph glyph : values()) {
                var g = (Graphics2D) sheet.create(glyph.ordinal() % 4 * STRIDE + 2, glyph.ordinal() / 4 * STRIDE + 2, 28, 28);
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
                g.setStroke(new BasicStroke(3.6F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g.setColor(Color.WHITE);
                glyph.paint(g);
                g.dispose();
            }
            sheet.dispose();
            var pixels = new NativeImage(SIDE, SIDE, false);
            for (int y = 0; y < SIDE; y++) {
                for (int x = 0; x < SIDE; x++) {
                    pixels.setColor(x, y, (image.getRGB(x, y) & 0xFF000000) | 0xFFFFFF);
                }
            }
            var texture = new NativeImageBackedTexture(pixels) {
                @Override public void setFilter(boolean bilinear, boolean mipmap) {
                    super.setFilter(true, false);
                }
            };
            return RenderLayer.getText(MinecraftClient.getInstance().getTextureManager()
                    .registerDynamicTexture("blockphone_title", texture));
        }

        private void paint(Graphics2D g) {
            switch (this) {
                case PLUS -> {
                    g.drawLine(3, 14, 25, 14);
                    g.drawLine(14, 3, 14, 25);
                }
                case SEARCH -> {
                    g.drawOval(3, 3, 16, 16);
                    g.drawLine(17, 17, 25, 25);
                }
                case LIBRARY -> {
                    g.drawLine(4, 4, 4, 24);
                    g.drawLine(12, 4, 12, 24);
                    g.drawLine(19, 4, 24, 24);
                }
                case DEVICE -> {
                    g.drawRoundRect(2, 4, 24, 15, 5, 5);
                    g.drawLine(14, 20, 14, 24);
                    g.drawLine(8, 24, 20, 24);
                }
                case REPEAT -> {
                    g.drawArc(3, 6, 12, 16, 90, 100);
                    g.drawPolyline(new int[]{9, 20, 17}, new int[]{6, 6, 3}, 3);
                    g.drawArc(13, 6, 12, 16, -90, 100);
                    g.drawPolyline(new int[]{19, 8, 11}, new int[]{22, 22, 25}, 3);
                }
                case REFRESH -> {
                    g.drawArc(3, 3, 22, 22, 33, 298);
                    g.drawPolyline(new int[]{17, 24, 24}, new int[]{9, 9, 2}, 3);
                }
                case PIN -> {
                    g.rotate(Math.PI / 5, 14, 14);
                    g.fillRoundRect(6, 3, 16, 4, 3, 3);
                    g.fillRect(9, 5, 10, 12);
                    g.drawLine(6, 16, 22, 16);
                    g.drawLine(14, 17, 14, 26);
                }
                case BOOK -> {
                    g.drawPolyline(new int[]{2, 2, 8, 14, 20, 26, 26, 20, 14, 8, 2},
                            new int[]{21, 4, 4, 7, 4, 4, 21, 21, 24, 21, 21}, 11);
                    g.drawLine(14, 7, 14, 24);
                }
                case TRASH -> {
                    g.drawLine(3, 7, 25, 7);
                    g.drawLine(11, 3, 17, 3);
                    g.drawPolyline(new int[]{6, 7, 21, 22}, new int[]{8, 25, 25, 8}, 4);
                    g.drawLine(14, 12, 14, 20);
                }
                case GEAR -> {
                    g.drawOval(6, 6, 16, 16);
                    g.fillOval(11, 11, 6, 6);
                    for (int i = 0; i < 8; i++) {
                        g.drawLine(14, 2, 14, 5);
                        g.rotate(Math.PI / 4, 14, 14);
                    }
                }
            }
        }
    }

    private void drawScrollbar(DrawContext ctx) {
        double max = maxScroll();
        if (max <= 0) {
            return;
        }
        int trackTop = scrollTop();
        int trackHeight = scrollBottom() - trackTop;
        int barHeight = Math.max(10, (int) (trackHeight * trackHeight / (double) contentHeight));
        int barTop = trackTop + (int) ((trackHeight - barHeight) * (scroll / max));
        int x = frame.screenRight() - 2;
        ctx.fill(x, barTop, x + 1, barTop + barHeight, frame.modern() && lightContent() ? 0x805976A7 : 0x80FFFFFF);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0) {
            for (Hit hit : List.copyOf(hits)) {
                boolean inside = mouseX >= hit.x && mouseX < hit.x + hit.w && mouseY >= hit.y && mouseY < hit.y + hit.h;
                boolean shown = !hit.scrolled || (mouseY >= scrollTop() && mouseY < scrollBottom());
                if (inside && shown) {
                    PhoneSounds.click();
                    hit.action.run();
                    return true;
                }
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        scroll = Math.max(0, Math.min(maxScroll(), scroll - verticalAmount * 18));
        return true;
    }
}
