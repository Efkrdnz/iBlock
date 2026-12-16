package io.github.efkrdnz.blockphone.client.handheld;

import com.google.gson.JsonObject;
import io.github.efkrdnz.blockphone.client.api.HandheldView;
import io.github.efkrdnz.blockphone.client.api.PhoneNav;
import io.github.efkrdnz.blockphone.client.api.PhoneAppearance;
import io.github.efkrdnz.blockphone.client.screen.ModernUi;
import io.github.efkrdnz.blockphone.client.gallery.GalleryScreen;
import io.github.efkrdnz.blockphone.client.gallery.PhotoViewerScreen;
import io.github.efkrdnz.blockphone.client.photo.PhotoDates;
import io.github.efkrdnz.blockphone.client.photo.PhotoDrawing;
import io.github.efkrdnz.blockphone.client.photo.PhotoStorage;
import io.github.efkrdnz.blockphone.client.photo.PhotoTexture;
import io.github.efkrdnz.blockphone.client.photo.PhotoTextures;
import io.github.efkrdnz.blockphone.client.screen.PhoneHomeScreen;
import io.github.efkrdnz.blockphone.client.screen.PhoneText;
import java.nio.file.Path;
import java.time.OffsetDateTime;
import java.util.List;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;

/** The Gallery in hand: flick through photos with Left and Right; Enter opens one full screen. */
public class GalleryHandheldView implements HandheldView {
    private final List<Path> photos = PhotoStorage.list(PhotoStorage.photosDir());
    private int index;
    private int dated = -1;
    private Text caption = Text.empty();

    @Override
    public boolean onPointerClick(double x, double y, int width, int height) {
        if (PhoneAppearance.modern()) {
            if (y >= height - 19) {
                HandheldPhone.showScreen(GalleryScreen.collections(new PhoneHomeScreen()));
                return true;
            }
            int side = width / 3;
            if (y < 16 || x < 0 || x >= side * 3 || y >= 16 + rows(width, height) * side) return false;
            int selected = page(width, height) + (int) (y - 16) / side * 3 + (int) x / side;
            if (selected >= photos.size()) return false;
            index = selected;
        }
        if (photos.isEmpty()) return false;
        // The pointer opens the current image in place. Enter retains its full-size viewer.
        HandheldPhone.showScreen(viewer());
        return true;
    }

    private PhotoViewerScreen viewer() {
        return new PhotoViewerScreen(new GalleryScreen(new PhoneHomeScreen(), PhoneAppearance.modern() ? GalleryScreen.Tab.PHOTOS : null), photos, index);
    }

    @Override
    public boolean onNavigate(PhoneNav nav) {
        if (photos.isEmpty()) {
            return false;
        }
        switch (nav) {
            case LEFT, UP -> index = Math.floorMod(index - 1, photos.size());
            case RIGHT, DOWN -> index = Math.floorMod(index + 1, photos.size());
            case SELECT -> MinecraftClient.getInstance().setScreen(viewer());
            default -> {
                return false;
            }
        }
        return true;
    }

    @Override
    public void render(DrawContext ctx, int width, int height) {
        TextRenderer font = MinecraftClient.getInstance().textRenderer;
        boolean sky = PhoneAppearance.modern();
        if (sky) {
            var p = ModernUi.colors();
            ctx.fill(0, 0, width, height, p.bg());
            ctx.drawText(font, "Library", 4, 4, p.ink(), false);
            String count = Integer.toString(photos.size());
            ctx.drawText(font, count, width - 4 - font.getWidth(count), 4, p.muted(), false);
            int side = width / 3, start = page(width, height);
            for (int i = 0; i < rows(width, height) * 3 && start + i < photos.size(); i++) {
                int x = i % 3 * side, y = 16 + i / 3 * side;
                PhotoTexture thumb = PhotoTextures.thumbnail(photos.get(start + i));
                if (thumb != null) PhotoDrawing.drawCovered(ctx, thumb, x, y, side - 1, side - 1);
                if (index == start + i || HandCursor.over(x, y, side, side))
                    ctx.drawBorder(x, y, side, side, p.blue());
            }
            if (photos.isEmpty()) PhoneText.drawCenteredFitted(ctx, font, Text.literal("No Photos"),
                    width / 2, height / 2, width - 8, p.muted(), false);
            ModernUi.round(ctx, 4, height - 19, width - 8, 16, 8,
                    HandCursor.over(4, height - 19, width - 8, 16) ? p.hover() : p.card());
            PhoneText.drawCenteredFitted(ctx, font, Text.literal("Collections"), width / 2, height - 15, width - 10, p.blue(), false);
            return;
        }
        int ink = 0xFFFFFFFF;
        int muted = 0xFF9090A0;
        ctx.fill(0, 0, width, 12, GalleryScreen.ACCENT);
        ctx.drawText(font, Text.translatable("app.blockphone.gallery"), 3, 2, ink, true);
        if (photos.isEmpty()) {
            int y = 40;
            for (OrderedText line : font.wrapLines(Text.translatable("gallery.blockphone.empty.photos"), width - 8)) {
                ctx.drawText(font, line, (width - font.getWidth(line)) / 2, y, 0xFFA0A0B0, false);
                y += 10;
            }
            return;
        }
        Path photo = photos.get(index);
        PhotoTexture thumb = PhotoTextures.thumbnail(photo);
        int top = 14;
        int bottom = height - 24;
        if (thumb != null) {
            PhotoDrawing.drawContained(ctx, thumb, 0, top, width, bottom - top);
            if (HandCursor.over(0, top, width, bottom - top)) ctx.fill(0, top, width, bottom, 0x18FFFFFF);
        }
        String counter = (index + 1) + "/" + photos.size();
        ctx.drawText(font, counter, width - font.getWidth(counter) - 2, 2, ink, true);

        // The preview redraws every tick. Read the sidecar only when the selected file changes.
        if (dated != index) {
            caption = Text.literal(PhotoStorage.readMetadata(photo).map(GalleryHandheldView::date)
                    .orElseGet(() -> photo.getFileName().toString()));
            dated = index;
        }
        PhoneText.drawCenteredFitted(ctx, font, caption, width / 2, height - 21, width - 4, ink, false);
        PhoneText.drawCenteredFitted(ctx, font, Text.translatable("hand.blockphone.gallery_hint"), width / 2, height - 10,
                width - 4, muted, false);
    }

    private static int rows(int width, int height) {
        return Math.max(1, (height - 35) / (width / 3));
    }

    private int page(int width, int height) {
        int size = rows(width, height) * 3;
        return index / size * size;
    }

    private static String date(JsonObject json) {
        try {
            return PhotoDates.format(OffsetDateTime.parse(json.get("taken").getAsString()));
        } catch (Exception e) {
            return "";
        }
    }
}
