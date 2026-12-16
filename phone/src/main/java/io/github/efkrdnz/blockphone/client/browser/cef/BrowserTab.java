package io.github.efkrdnz.blockphone.client.browser.cef;

import com.cinemamod.mcef.MCEF;
import com.cinemamod.mcef.MCEFBrowser;
import com.mojang.blaze3d.systems.RenderSystem;
import io.github.efkrdnz.blockphone.client.browser.BrowserData;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.BufferBuilder;
import net.minecraft.client.render.BufferRenderer;
import net.minecraft.client.render.GameRenderer;
import net.minecraft.client.render.Tessellator;
import net.minecraft.client.render.VertexFormat;
import net.minecraft.client.render.VertexFormats;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;

/**
 * One browser tab: a Chromium page from MCEF, drawn off screen into a texture, or the start page
 * when it has none. Each tab is held upright (tall, like a phone: right for Instagram, TikTok
 * and most sites) or sideways (wide, for videos), and sized to match.
 */
public final class BrowserTab {
    /** Pages narrower than this many CSS pixels are zoomed out to fit, like a phone does. */
    private static final int MIN_CSS_WIDTH = 360;
    /** Upright, pages are zoomed to at most a big phone's width, so sites use their phone layout. */
    private static final int MAX_CSS_WIDTH_TALL = 430;
    /** Sideways, wider pages are zoomed in, so text stays a phone's size on a big monitor. */
    private static final int MAX_CSS_WIDTH_WIDE = 1000;
    /** A computer site is laid out at least this wide, zoomed out to fit if need be. */
    private static final int DESKTOP_MIN_CSS_WIDTH = 1024;
    private static final int DESKTOP_MAX_CSS_WIDTH = 1366;
    /**
     * Sharp pages are drawn with about this many pixels per CSS pixel, like a phone's screen.
     * Sites see it as the screen's pixel ratio and pick images and video quality to match.
     */
    private static final double SHARP_PIXEL_RATIO = 2.5;
    /** Sharp pages are drawn at most this many times the screen's resolution... */
    private static final double MAX_RENDER_SCALE = 3;
    /** ...and with at most this many pixels, so big screens do not cost too much. */
    private static final double MAX_PIXELS = 4_200_000;

    @Nullable
    MCEFBrowser browser;
    String url = "";
    String title = "";
    boolean loading;
    boolean canGoBack;
    boolean canGoForward;
    @Nullable
    String error;
    /** The page's size in the pixels it is drawn with (its texture's size). */
    int width = 1;
    int height = 1;
    /** The size it is shown at on the screen, in screen pixels. */
    int screenWidth = 1;
    int screenHeight = 1;
    /** Pixels drawn per screen pixel: above 1 when the page is drawn sharp and scaled down. */
    double renderScale = 1;
    double zoom = Double.NaN;
    /** Held upright (tall) rather than sideways (wide). */
    boolean tall = true;
    /** Showing the start page rather than the page. */
    boolean start = true;
    /**
     * Asking sites for their computer version: no phone User-Agent, and laid out at least
     * as wide as a laptop screen. Instagram and TikTok only take video uploads there.
     * Read on Chromium's threads.
     */
    volatile boolean desktop;

    BrowserTab() {
    }

    BrowserTab(String address, boolean tall) {
        this.url = address;
        this.tall = tall;
        this.start = false;
    }

    public String url() {
        return url;
    }

    public String title() {
        return title.isEmpty() ? BrowserData.shortUrl(url) : title;
    }

    public boolean tall() {
        return tall;
    }

    public boolean desktop() {
        return desktop;
    }

    /** Switches between the phone and computer versions of sites, and reloads. */
    void setDesktop(boolean value) {
        desktop = value;
        zoom = Double.NaN;
        resize(screenWidth, screenHeight); // A computer site is laid out wider, so drawn differently.
        if (browser != null && !start) {
            error = null;
            browser.reload();
        }
    }

    public boolean onStart() {
        return start;
    }

    public boolean loaded() {
        return browser != null;
    }

    void load(String address) {
        if (!MCEF.isInitialized() || address.isEmpty()) {
            return;
        }
        error = null;
        url = address;
        title = "";
        start = false;
        if (browser == null) {
            create(address);
        } else {
            browser.loadURL(address);
        }
    }

    private void create(String address) {
        PhoneBrowser.addHandlers();
        browser = MCEF.createBrowser(address, false, Math.max(1, width), Math.max(1, height));
        zoom = Double.NaN;
        canGoBack = canGoForward = false;
        loading = true;
    }

    /** The page was closed (leaving the world, say): bring it back. */
    void restore() {
        if (browser == null && MCEF.isInitialized() && !url.isEmpty() && !start) {
            create(url);
        }
    }

    /** Takes the size of another tab, for a tab opened from it. */
    void copySize(BrowserTab other) {
        screenWidth = other.screenWidth;
        screenHeight = other.screenHeight;
        renderScale = other.renderScale;
        width = other.width;
        height = other.height;
    }

    /** Sizes the page to be shown {@code pixelWidth} by {@code pixelHeight} screen pixels. */
    void resize(int pixelWidth, int pixelHeight) {
        screenWidth = Math.max(1, pixelWidth);
        screenHeight = Math.max(1, pixelHeight);
        renderScale = renderScale(screenWidth, screenHeight);
        int w = Math.max(1, (int) Math.round(screenWidth * renderScale));
        int h = Math.max(1, (int) Math.round(screenHeight * renderScale));
        width = w;
        height = h;
        if (browser == null) {
            return;
        }
        browser.resize(width, height);
        applyZoom();
    }

    /** How many CSS pixels wide the page is laid out when shown {@code screenW} pixels wide. */
    private int cssWidth(int screenW) {
        return desktop ? Math.max(DESKTOP_MIN_CSS_WIDTH, Math.min(DESKTOP_MAX_CSS_WIDTH, screenW))
                : Math.max(MIN_CSS_WIDTH, Math.min(tall ? MAX_CSS_WIDTH_TALL : MAX_CSS_WIDTH_WIDE, screenW));
    }

    /**
     * Drawn at the screen's resolution, a phone-shaped page has only one or two pixels per CSS
     * pixel, and video sites such as Instagram pick a low quality for it. Sharp pages are drawn
     * bigger, up to a phone's pixel ratio, and scaled down to fit.
     */
    private double renderScale(int screenW, int screenH) {
        if (!BrowserData.sharp()) {
            return 1;
        }
        double ratio = screenW / (double) cssWidth(screenW);
        double scale = Math.min(MAX_RENDER_SCALE, SHARP_PIXEL_RATIO / ratio);
        scale = Math.min(scale, Math.sqrt(MAX_PIXELS / ((double) screenW * screenH)));
        return Math.max(1, scale);
    }

    void applyZoom() {
        if (browser == null) {
            return;
        }
        // Chromium zoom levels are powers of 1.2.
        // The page's pixel ratio is its pixels per CSS pixel; zoom is how Chromium sets it here.
        int css = cssWidth(screenWidth);
        double level = Math.log(width / (double) css) / Math.log(1.2);
        if (level != zoom) {
            zoom = level;
            browser.setZoomLevel(level);
        }
    }

    void reloadOrStop() {
        if (browser == null) {
            restore();
        } else if (loading) {
            browser.stopLoad();
        } else {
            error = null;
            browser.reload();
        }
    }

    void script(String js) {
        if (browser != null) {
            browser.executeJavaScript(js, "", 0);
        }
    }

    /** Pauses every video and sound on the page, as phones do with tabs you leave. */
    void pauseMedia() {
        script("document.querySelectorAll('video,audio').forEach(m=>m.pause())");
    }

    void close() {
        if (browser != null) {
            browser.close();
            browser = null;
            loading = false;
        }
    }

    /** The GL texture Chromium draws into, or 0 before it has drawn. */
    int textureId() {
        return browser == null ? 0 : browser.getRenderer().getTextureID();
    }

    /**
     * Draws the page into a rectangle, showing its top left part ({@code u} by {@code v} of it)
     * so a smaller rectangle of another shape is not stretched.
     */
    boolean draw(DrawContext ctx, int x, int y, int w, int h, float u, float v) {
        int texture = textureId();
        if (texture == 0) {
            return false;
        }
        ctx.draw();
        RenderSystem.setShader(GameRenderer::getPositionTexProgram);
        RenderSystem.setShaderTexture(0, texture);
        RenderSystem.setShaderColor(1, 1, 1, 1);
        RenderSystem.disableBlend();
        Matrix4f matrix = ctx.getMatrices().peek().getPositionMatrix();
        BufferBuilder buffer = Tessellator.getInstance().begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_TEXTURE);
        buffer.vertex(matrix, x, y, 0).texture(0, 0);
        buffer.vertex(matrix, x, y + h, 0).texture(0, v);
        buffer.vertex(matrix, x + w, y + h, 0).texture(u, v);
        buffer.vertex(matrix, x + w, y, 0).texture(u, 0);
        BufferRenderer.drawWithGlobalProgram(buffer.end());
        RenderSystem.enableBlend();
        return true;
    }

    /** Draws the top of the page filling a rectangle of any shape, as a preview. */
    boolean drawPreview(DrawContext ctx, int x, int y, int w, int h) {
        float page = width / (float) height;
        float box = w / (float) h;
        return page > box ? draw(ctx, x, y, w, h, box / page, 1) : draw(ctx, x, y, w, h, 1, page / box);
    }
}
