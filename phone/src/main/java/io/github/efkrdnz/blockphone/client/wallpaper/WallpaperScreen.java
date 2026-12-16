package io.github.efkrdnz.blockphone.client.wallpaper;

import io.github.efkrdnz.blockphone.client.photo.PhotoStorage;
import io.github.efkrdnz.blockphone.client.screen.ScrollingAppScreen;
import io.github.efkrdnz.blockphone.client.settings.SettingsScreen;
import java.nio.file.Path;
import java.util.List;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

/** Picks the wallpaper: pictures from mods and resource packs, colours, or your own photos. */
public class WallpaperScreen extends ScrollingAppScreen {
    private static final int MAX_PHOTOS = 30;

    private List<Identifier> images = List.of();
    private List<Path> photos = List.of();
    private List<Path> screenshots = List.of();

    public WallpaperScreen(Screen parent) {
        super(Text.translatable("settings.blockphone.wallpaper"), parent, SettingsScreen.ACCENT);
    }

    @Override
    protected void init() {
        super.init();
        images = Wallpapers.images();
        photos = PhotoStorage.list(PhotoStorage.photosDir()).stream().limit(MAX_PHOTOS).toList();
        screenshots = PhotoStorage.list(PhotoStorage.screenshotsDir()).stream().limit(MAX_PHOTOS).toList();
    }

    @Override
    protected int renderScrolled(DrawContext ctx, int left, int top, int width, int mouseX, int mouseY) {
        int y = top + 2;
        y += drawHeading(ctx, Text.translatable("wallpaper.blockphone.pictures"), left + 4, y);
        y = grid(ctx, images.stream().map(Wallpaper::image).toList(), 3, left, y, width, mouseX, mouseY);
        y += drawHeading(ctx, Text.translatable("wallpaper.blockphone.colours"), left + 4, y);
        List<Wallpaper> colours = java.util.Arrays.stream(Wallpapers.COLORS).map(c -> Wallpaper.gradient(c[0], c[1])).toList();
        y = grid(ctx, colours, 4, left, y, width, mouseX, mouseY);
        y += drawHeading(ctx, Text.translatable("wallpaper.blockphone.photos"), left + 4, y);
        if (photos.isEmpty()) {
            y += drawCentered(ctx, Text.translatable("wallpaper.blockphone.no_photos"), y) + 4;
        } else {
            y = grid(ctx, photos.stream().map(Wallpaper::photo).toList(), 3, left, y, width, mouseX, mouseY);
        }
        if (!screenshots.isEmpty()) {
            y += drawHeading(ctx, Text.translatable("wallpaper.blockphone.screenshots"), left + 4, y);
            y = grid(ctx, screenshots.stream().map(Wallpaper::photo).toList(), 3, left, y, width, mouseX, mouseY);
        }
        return y - top + 4;
    }

    /** Phone-shaped thumbnails, {@code columns} per row; returns the y below the grid. */
    private int grid(DrawContext ctx, List<Wallpaper> wallpapers, int columns, int left, int y, int width,
                     int mouseX, int mouseY) {
        int gap = 4;
        int cellW = (width - 8 - gap * (columns - 1)) / columns;
        int cellH = cellW * 5 / 3;
        Wallpaper current = Wallpapers.current();
        for (int i = 0; i < wallpapers.size(); i++) {
            Wallpaper wallpaper = wallpapers.get(i);
            int x = left + 4 + (i % columns) * (cellW + gap);
            int cy = y + (i / columns) * (cellH + gap);
            if (!visible(cy - 1, cellH + 2)) {
                continue;
            }
            boolean selected = wallpaper.equals(current);
            boolean hover = hovered(x, cy, cellW, cellH, mouseX, mouseY);
            ctx.fill(x - 1, cy - 1, x + cellW + 1, cy + cellH + 1, selected ? 0xFFFFFFFF : hover ? 0xFF9090A0 : 0xFF0B0B10);
            if (frame.modern() && wallpaper.equals(Wallpaper.DEFAULT)) {
                io.github.efkrdnz.blockphone.client.screen.ModernIcons.defaultWallpaper(ctx, x, cy, cellW, cellH);
            } else {
                Wallpapers.draw(ctx, wallpaper, x, cy, cellW, cellH, false);
            }
            if (selected) {
                // A tick in the corner.
                ctx.fill(x + cellW - 8, cy + 1, x + cellW - 1, cy + 8, 0xFF3F8F4F);
                drawPattern(ctx, new String[] {".....", "....o", "o..o.", ".oo..", "....."}, x + cellW - 7, cy + 2, 0xFFFFFFFF);
            }
            if (wallpaper.kind() == Wallpaper.Kind.IMAGE && hover) {
                Identifier id = Identifier.tryParse(wallpaper.value());
                if (id != null) {
                    Text name = Wallpapers.imageName(id);
                    ctx.fill(x, cy + cellH - 10, x + cellW, cy + cellH, 0xC0000000);
                    ctx.drawText(textRenderer, textRenderer.trimToWidth(name, cellW - 2).getString(), x + 1, cy + cellH - 9, TEXT, false);
                }
            }
            hit(x, cy, cellW, cellH, () -> Wallpapers.set(wallpaper));
        }
        int rows = (wallpapers.size() + columns - 1) / columns;
        return y + rows * (cellH + gap) + 2;
    }
}
