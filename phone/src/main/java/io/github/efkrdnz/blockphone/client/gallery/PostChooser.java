package io.github.efkrdnz.blockphone.client.gallery;

import io.github.efkrdnz.blockphone.client.browser.BrowserApp;
import io.github.efkrdnz.blockphone.client.browser.ShareTarget;
import io.github.efkrdnz.blockphone.client.screen.PhoneSounds;
import io.github.efkrdnz.blockphone.client.screen.ModernUi;
import io.github.efkrdnz.blockphone.client.api.PhoneAppearance;
import io.github.efkrdnz.blockphone.client.screen.PixelButton;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;
import org.jetbrains.annotations.Nullable;

/**
 * The Post button of the photo and video viewers. Tapped, it swaps the details under the
 * picture for one button per site; tapping a site opens it in the Browser with the file
 * ready for its upload button.
 */
final class PostChooser {
    private static final int HEIGHT = 12;

    private final Screen viewer;
    private final List<ShareTarget> sites;
    private final Supplier<Path> file;
    private final List<PixelButton> siteButtons = new ArrayList<>();
    private PixelButton post = new PixelButton(0, 0, 0, 0);
    private boolean open;

    PostChooser(Screen viewer, boolean video, Supplier<Path> file) {
        this.viewer = viewer;
        this.sites = ShareTarget.forKind(video);
        this.file = file;
    }

    /**
     * Lays out a row from {@code left} to {@code right} ending at {@code bottom}, the Post
     * button on the right. The sites take the row when open, with a line about them above.
     */
    void layout(TextRenderer font, int left, int right, int bottom) {
        int top = bottom - HEIGHT;
        int postW = font.getWidth(Text.translatable("gallery.blockphone.post")) + 8;
        post = new PixelButton(right - postW, top, postW, HEIGHT);
        siteButtons.clear();
        int siteW = (post.x() - 2 - left - (sites.size() - 1) * 2) / sites.size();
        for (int i = 0; i < sites.size(); i++) {
            siteButtons.add(new PixelButton(left + i * (siteW + 2), top, siteW, HEIGHT));
        }
    }

    /** Whether the sites are showing, in place of the details. */
    boolean isOpen() {
        return open;
    }

    void close() {
        open = false;
    }

    /** Left edge of the Post button, for buttons placed beside it. */
    int postLeft() {
        return post.x();
    }

    /**
     * How wide a line of details starting at {@code x}, {@code y} may be, so that it does
     * not run under the Post button.
     */
    int room(int x, int y, int full) {
        return y + 7 > post.y() ? post.x() - x - 3 : full;
    }

    void render(DrawContext ctx, TextRenderer font, int left, int width, int mouseX, int mouseY) {
        if (open) {
            for (int i = 0; i < sites.size(); i++) {
                PixelButton b = siteButtons.get(i);
                String label = font.trimToWidth(sites.get(i).shortLabel(), b.width() - 4);
                b.draw(ctx, font, Text.literal(label), sites.get(i).color(), mouseX, mouseY);
            }
            String where = font.trimToWidth(Text.translatable("gallery.blockphone.post_where").getString(), width - 6);
            ctx.drawText(font, where, left + 3, post.y() - 10, PhoneAppearance.modern() ? ModernUi.colors().muted() : 0xFFA0A0B0, false);
        }
        post.draw(ctx, font, Text.translatable(open ? "gallery.blockphone.post_cancel" : "gallery.blockphone.post"),
                open ? 0xFF3A3A48 : PhoneAppearance.modern() ? ModernUi.ACTION : GalleryScreen.ACCENT, mouseX, mouseY);
    }

    /**
     * Handles a click on the Post button or a site.
     *
     * @return null if the click was not on them, otherwise a problem to show (or none)
     */
    @Nullable
    Result click(double mouseX, double mouseY) {
        if (post.contains(mouseX, mouseY)) {
            PhoneSounds.click();
            open = !open;
            return Result.HANDLED;
        }
        if (!open) {
            return null;
        }
        for (int i = 0; i < sites.size(); i++) {
            if (siteButtons.get(i).contains(mouseX, mouseY)) {
                PhoneSounds.click();
                open = false;
                Screen browser = BrowserApp.share(viewer, file.get(), sites.get(i));
                if (browser == null) {
                    return Result.NO_BROWSER;
                }
                MinecraftClient.getInstance().setScreen(browser);
                return Result.HANDLED;
            }
        }
        return null;
    }

    enum Result {
        HANDLED,
        /** The Browser needs MCEF, which is not installed. */
        NO_BROWSER
    }
}
