package io.github.efkrdnz.blockphone.client.gallery;

import io.github.efkrdnz.blockphone.client.camera.SkyMedia;
import io.github.efkrdnz.blockphone.client.photo.PhotoDrawing;
import io.github.efkrdnz.blockphone.client.photo.PhotoStorage;
import io.github.efkrdnz.blockphone.client.photo.PhotoTexture;
import io.github.efkrdnz.blockphone.client.photo.PhotoTextures;
import io.github.efkrdnz.blockphone.client.screen.AppScreen;
import io.github.efkrdnz.blockphone.client.screen.ModernIcons;
import io.github.efkrdnz.blockphone.client.screen.ModernUi;
import io.github.efkrdnz.blockphone.client.screen.PhoneSounds;
import io.github.efkrdnz.blockphone.client.screen.PhoneText;
import io.github.efkrdnz.blockphone.client.video.VideoStorage;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.EnumMap;
import io.github.efkrdnz.blockphone.client.screen.PixelButton;
import java.util.function.Consumer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;
import org.jetbrains.annotations.Nullable;

/** Grid of thumbnails, with tabs for camera photos, videos and F2 screenshots. */
public class GalleryScreen extends AppScreen {
    public static final int ACCENT = 0xFFC0504D;
    private static final int COLUMNS = 3;
    private static final int GAP = 2;
    private static final int PADDING = 3;
    private static final int TAB_HEIGHT = 13;

    /** Remembered between openings so the gallery reopens on the same tab. */
    private static Tab lastTab = Tab.PHOTOS;

    private Tab tab;
    /** The tabs shown: all of them, or those a picker allows. */
    private final List<Tab> tabs;
    /** Set in picker mode: called with the chosen picture (or video) instead of opening the viewer. */
    @Nullable
    private final Consumer<Path> onPick;
    /** Set in picker mode: called if the picker is closed without choosing. */
    @Nullable
    private Runnable onCancel;
    private List<Path> files = List.of();
    private double scroll;
    private boolean collections;
    private final EnumMap<Tab, List<Path>> albums = new EnumMap<>(Tab.class);

    public enum Tab {
        PHOTOS("gallery.blockphone.tab.photos", "gallery.blockphone.empty.photos"),
        VIDEOS("gallery.blockphone.tab.videos", "gallery.blockphone.empty.videos"),
        SCREENSHOTS("gallery.blockphone.tab.screenshots", "gallery.blockphone.empty.screenshots");

        final String key;
        final String emptyKey;

        Tab(String key, String emptyKey) {
            this.key = key;
            this.emptyKey = emptyKey;
        }

        List<Path> files() {
            return switch (this) {
                case PHOTOS -> PhotoStorage.list(PhotoStorage.photosDir());
                case VIDEOS -> VideoStorage.listPosters();
                case SCREENSHOTS -> PhotoStorage.list(PhotoStorage.screenshotsDir());
            };
        }
    }

    public static GalleryScreen collections(Screen parent) {
        GalleryScreen screen = new GalleryScreen(parent, Tab.PHOTOS);
        screen.collections = true;
        return screen;
    }

    public GalleryScreen(Screen parent) {
        this(parent, null);
    }

    /** The gallery, on {@code start} (or the tab it was last left on). */
    public GalleryScreen(Screen parent, @Nullable Tab start) {
        this(parent, Text.translatable("app.blockphone.gallery"), null, List.of(Tab.values()), start != null ? start : lastTab);
    }

    private GalleryScreen(Screen parent, Text title, @Nullable Consumer<Path> onPick, List<Tab> tabs, Tab start) {
        super(title, parent, ACCENT);
        this.tabs = tabs;
        this.tab = tabs.contains(start) ? start : tabs.get(0);
        this.onPick = onPick;
    }

    /**
     * The gallery as a picture picker, for other apps (such as posting a photo). Tapping
     * a picture calls {@code onPick}; the caller decides which screen comes next.
     */
    public static GalleryScreen picker(Screen parent, Text title, Consumer<Path> onPick) {
        return new GalleryScreen(parent, title, onPick, List.of(Tab.PHOTOS, Tab.SCREENSHOTS), Tab.PHOTOS);
    }

    /**
     * A picker for photos and/or videos. A chosen video is passed as its MP4 file.
     * {@code onCancel} runs if the picker is closed without choosing.
     */
    public static GalleryScreen mediaPicker(Screen parent, Text title, boolean photos, boolean videos,
                                            Consumer<Path> onPick, Runnable onCancel) {
        return mediaPicker(parent, title, photos, videos, videos ? Tab.VIDEOS : Tab.PHOTOS, onPick, onCancel);
    }

    /** {@link #mediaPicker(Screen, Text, boolean, boolean, Consumer, Runnable)}, opening on {@code start}. */
    public static GalleryScreen mediaPicker(Screen parent, Text title, boolean photos, boolean videos, Tab start,
                                            Consumer<Path> onPick, Runnable onCancel) {
        List<Tab> tabs = new ArrayList<>();
        if (photos) {
            tabs.add(Tab.PHOTOS);
        }
        if (videos) {
            tabs.add(Tab.VIDEOS);
        }
        if (photos) {
            tabs.add(Tab.SCREENSHOTS);
        }
        if (tabs.isEmpty()) {
            tabs.addAll(List.of(Tab.values()));
        }
        GalleryScreen screen = new GalleryScreen(parent, title, onPick, List.copyOf(tabs), start);
        screen.onCancel = onCancel;
        return screen;
    }

    @Override
    public void close() {
        Runnable cancel = onCancel;
        onCancel = null;
        if (cancel != null) {
            cancel.run();
        }
        super.close();
    }

    @Override
    protected void init() {
        super.init();
        reload();
        if (collections) loadAlbums();
    }

    @Override
    protected boolean lightContent() {
        return true;
    }

    void reload() {
        files = tab.files();
        scroll = Math.min(scroll, maxScroll());
    }

    private boolean hasDock() {
        return frame.modern() && tabs.size() > 1;
    }

    private int tabsTop() {
        return frame.modern() ? frame.screenBottom() - 24 : appTop();
    }

    private int gridTop() {
        return frame.modern() ? frame.contentTop() + 22 : tabsTop() + TAB_HEIGHT + PADDING;
    }

    private int gridBottom() {
        return hasDock() ? tabsTop() - 2 : frame.screenBottom();
    }

    private int gap() {
        return frame.modern() ? 1 : GAP;
    }

    private int cellSize() {
        return frame.modern() ? (frame.screenWidth() - 2) / 3
                : (frame.screenWidth() - 2 * PADDING - (COLUMNS - 1) * GAP) / COLUMNS;
    }

    private int rowCount() {
        return (files.size() + COLUMNS - 1) / COLUMNS;
    }

    private double maxScroll() {
        if (frame == null) {
            return 0;
        }
        int content = rowCount() * (cellSize() + gap()) + PADDING;
        return Math.max(0, content - (gridBottom() - gridTop()));
    }

    private int cellX(int index) {
        return frame.screenLeft() + (frame.modern() ? (frame.screenWidth() - 3 * cellSize() - 2) / 2 : PADDING) + (index % COLUMNS) * (cellSize() + gap());
    }

    private int cellY(int index) {
        return gridTop() + (index / COLUMNS) * (cellSize() + gap()) - (int) scroll;
    }

    private int fileAt(double mouseX, double mouseY) {
        if (mouseY < gridTop() || mouseY >= gridBottom()) {
            return -1;
        }
        int size = cellSize();
        int first = (int) scroll / (size + gap()) * COLUMNS;
        for (int i = first; i < files.size() && cellY(i) < gridBottom(); i++) {
            int x = cellX(i);
            int y = cellY(i);
            if (mouseX >= x && mouseX < x + size && mouseY >= y && mouseY < y + size) {
                return i;
            }
        }
        return -1;
    }

    @Override
    protected void renderApp(DrawContext ctx, int mouseX, int mouseY, float delta) {
        if (frame.modern()) {
            drawLibrary(ctx, mouseX, mouseY);
            if (collections) return;
        } else {
            drawTabs(ctx, mouseX, mouseY);
        }

        if (files.isEmpty()) {
            Text empty = Text.translatable(tab.emptyKey);
            int y = gridTop() + 30;
            if (frame.modern()) {
                int cx = frame.screenLeft() + frame.screenWidth() / 2;
                ModernUi.round(ctx, cx - 21, y - 12, 37, 29, 6, 0xFFD2DFF7);
                ModernUi.round(ctx, cx - 16, y - 7, 37, 29, 6, ModernUi.ACTION);
                ModernUi.round(ctx, cx + 6, y - 2, 7, 7, 4, 0xFFFFD262);
                ModernIcons.Symbol.MOUNTAINS.draw(ctx, cx - 12, y - 7, 29, 0xFFFFFFFF);
                y += 33;
            }
            for (OrderedText line : textRenderer.wrapLines(empty, frame.screenWidth() - 16)) {
                int x = frame.screenLeft() + (frame.screenWidth() - textRenderer.getWidth(line)) / 2;
                ctx.drawText(textRenderer, line, x, y, frame.modern() ? ModernUi.colors().muted() : 0xFFA0A0B0, false);
                y += 10;
            }
            return;
        }

        ctx.enableScissor(frame.screenLeft(), gridTop(), frame.screenRight(), gridBottom());
        int size = cellSize();
        int hovered = fileAt(mouseX, mouseY);
        int first = (int) scroll / (size + gap()) * COLUMNS;
        for (int i = first; i < files.size() && cellY(i) < gridBottom(); i++) {
            int x = cellX(i);
            int y = cellY(i);
            if (y + size < gridTop() || y > gridBottom()) {
                continue; // Off screen: do not load its thumbnail yet.
            }
            PhotoTexture thumb = PhotoTextures.thumbnail(files.get(i));
            if (frame.modern()) {
                if (thumb != null) {
                    PhotoDrawing.drawCovered(ctx, thumb, x, y, size, size);
                } else {
                    ModernUi.round(ctx, x, y, size, size, 0, ModernUi.colors().line());
                }
                if (i == hovered) {
                    ModernUi.round(ctx, x, y, size, size, 0, 0x30FFFFFF);
                    ModernUi.stroke(ctx, x, y, size, size, 0, ModernUi.colors().blue());
                }
            } else if (thumb != null) {
                PhotoDrawing.drawCovered(ctx, thumb, x, y, size, size);
            } else {
                ctx.fill(x, y, x + size, y + size, 0xFF2A2A34);
            }
            if (tab == Tab.VIDEOS) {
                drawVideoBadge(ctx, files.get(i), x, y, size);
            }
            if (!frame.modern() && i == hovered) {
                ctx.fill(x, y, x + size, y + size, 0x40FFFFFF);
                ctx.drawBorder(x, y, size, size, 0xFFFFFFFF);
            }
        }
        ctx.disableScissor();

        // Scroll bar.
        double max = maxScroll();
        if (max > 0) {
            int trackTop = gridTop();
            int trackHeight = gridBottom() - gridTop();
            int thumbHeight = Math.max(10, (int) (trackHeight * trackHeight / (trackHeight + max)));
            int thumbY = trackTop + (int) ((trackHeight - thumbHeight) * (scroll / max));
            if (frame.modern()) {
                SkyMedia.pill(ctx, frame.screenRight() - 2, thumbY, 2, thumbHeight, 0x99697691);
            } else {
                ctx.fill(frame.screenRight() - 2, thumbY, frame.screenRight(), thumbY + thumbHeight, 0x90FFFFFF);
            }
        }
    }

    /** A play mark and the length, along the bottom of a video's thumbnail. */
    private void drawVideoBadge(DrawContext ctx, Path poster, int x, int y, int size) {
        String time = VideoStorage.formatTime(VideoStorage.duration(poster));
        if (frame.modern()) {
            int width = Math.min(size - 4, textRenderer.getWidth(time) + 13);
            int bx = x + size - width - 2;
            int by = y + size - 12;
            SkyMedia.pill(ctx, bx, by, width, 10, 0xBE0B1020);
            SkyMedia.PLAY.draw(ctx, bx + 1, by + 1, 8, 0xFFFFFFFF);
            PhoneText.drawCenteredFitted(ctx, textRenderer, Text.literal(time), bx + 9 + (width - 11) / 2,
                    by + 1, width - 11, 0xFFFFFFFF, false);
            return;
        }
        int by = y + size - 9;
        ctx.fill(x, by, x + size, y + size, 0x90000000);
        // A small pixel play triangle.
        for (int i = 0; i < 3; i++) {
            ctx.fill(x + 2 + i, by + 1 + i, x + 3 + i, by + 8 - i, 0xFFFFFFFF);
        }
        ctx.drawText(textRenderer, time, x + size - textRenderer.getWidth(time) - 1, by + 1, 0xFFFFFFFF, false);
    }

    private void loadAlbums() {
        for (Tab t : tabs) albums.put(t, t.files());
    }

    private PixelButton album(int i) {
        int h = Math.min(45, (gridBottom() - gridTop()) / tabs.size());
        return new PixelButton(frame.screenLeft() + 4, gridTop() + i * h, frame.screenWidth() - 8, h - 3);
    }

    private PixelButton dock(int i) {
        int w = (frame.screenWidth() - 10) / 2;
        return new PixelButton(frame.screenLeft() + 5 + i * w, tabsTop() + 1, w, 18);
    }

    private void drawLibrary(DrawContext ctx, int mx, int my) {
        var palette = ModernUi.colors();
        int left = frame.screenLeft(), top = frame.contentTop(), width = frame.screenWidth();
        ctx.fill(left, top, left + width, gridTop(), palette.bg());
        ModernIcons.Symbol.BACK.draw(ctx, left + 3, top + 4, 13, palette.blue());
        String heading = collections ? "Collections" : onPick != null ? title.getString()
                : tab == Tab.PHOTOS ? "Library" : Text.translatable(tab.key).getString();
        String count = Integer.toString(collections ? tabs.size() : files.size());
        int badge = textRenderer.getWidth(count) + 10;
        SkyMedia.pill(ctx, left + width - badge - 5, top + 4, badge, 13, palette.card());
        ctx.drawText(textRenderer, count, left + width - badge, top + 7, palette.muted(), false);
        ctx.drawText(textRenderer, PhoneText.fit(textRenderer, heading, width - badge - 26),
                left + 18, top + 7, palette.ink(), false);
        if (!hasDock()) return;
        SkyMedia.pill(ctx, left + 3, tabsTop() - 1, width - 6, 22, palette.card());
        for (int i = 0; i < 2; i++) {
            PixelButton b = dock(i);
            boolean active = (collections || tab != tabs.get(0)) == (i == 1);
            if (active || b.contains(mx, my)) SkyMedia.pill(ctx, b.x(), b.y(), b.width(), b.height(),
                    active ? palette.tint() : palette.hover());
            PhoneText.drawCenteredFitted(ctx, textRenderer, Text.literal(i == 0 ? "Library" : "Collections"),
                    b.x() + b.width() / 2, b.y() + 5, b.width() - 2, active ? palette.blue() : palette.ink(), false);
        }
        if (!collections) return;
        for (int i = 0; i < tabs.size(); i++) {
            PixelButton b = album(i);
            Tab t = tabs.get(i);
            List<Path> items = albums.get(t);
            ModernUi.round(ctx, b.x(), b.y(), b.width(), b.height(), 7,
                    b.contains(mx, my) ? palette.hover() : palette.card());
            int side = b.height() - 6;
            PhotoTexture cover = items.isEmpty() ? null : PhotoTextures.thumbnail(items.get(0));
            if (cover != null) PhotoDrawing.drawRounded(ctx, cover, b.x() + 3, b.y() + 3, side, 5);
            else ModernIcons.Symbol.MOUNTAINS.draw(ctx, b.x() + 3, b.y() + 3, side, palette.line());
            int x = b.x() + side + 7, cy = b.y() + b.height() / 2;
            ctx.drawText(textRenderer, PhoneText.fit(textRenderer, Text.translatable(t.key).getString(),
                    b.width() - side - 23), x, cy - 9, palette.ink(), false);
            ctx.drawText(textRenderer, Integer.toString(items.size()), x, cy + 2, palette.muted(), false);
            ModernIcons.Symbol.FORWARD.draw(ctx, b.x() + b.width() - 15, cy - 6, 12, palette.muted());
        }
    }

    private void openAlbum(Tab t) {
        collections = false;
        tab = t;
        if (onPick == null) lastTab = t;
        scroll = 0;
        reload();
    }

    private boolean libraryClick(double x, double y) {
        if (x >= frame.screenLeft() && x < frame.screenLeft() + 18 && y >= frame.contentTop() && y < gridTop()) {
            if (collections) openAlbum(tabs.get(0));
            else if (tab == tabs.get(0)) close();
            else {
                loadAlbums();
                collections = true;
            }
            return true;
        }
        if (hasDock() && dock(0).contains(x, y)) {
            openAlbum(tabs.get(0));
            return true;
        }
        if (hasDock() && dock(1).contains(x, y)) {
            loadAlbums();
            collections = true;
            return true;
        }
        if (collections) {
            for (int i = 0; i < tabs.size(); i++) {
                if (album(i).contains(x, y)) {
                    openAlbum(tabs.get(i));
                    return true;
                }
            }
        }
        return false;
    }

    private int tabWidth() {
        return frame.screenWidth() / tabs.size();
    }

    private void drawTabs(DrawContext ctx, int mouseX, int mouseY) {
        int top = tabsTop();
        int half = tabWidth();
        for (int i = 0; i < tabs.size(); i++) {
            Tab t = tabs.get(i);
            int x = frame.screenLeft() + i * half;
            boolean selected = t == tab;
            boolean hovered = mouseX >= x && mouseX < x + half && mouseY >= top && mouseY < top + TAB_HEIGHT;
            ctx.fill(x, top, x + half, top + TAB_HEIGHT, selected ? 0xFF22222C : hovered ? 0xFF1E1E26 : 0xFF18181F);
            if (selected) {
                ctx.fill(x, top + TAB_HEIGHT - 2, x + half, top + TAB_HEIGHT, ACCENT);
            }
            PhoneText.drawCenteredFitted(ctx, textRenderer, Text.translatable(t.key), x + half / 2, top + 3,
                    half - 4, selected ? 0xFFFFFFFF : 0xFF9090A0, false);
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0) {
            if (frame.modern() && libraryClick(mouseX, mouseY)) {
                PhoneSounds.click();
                return true;
            }
            if (collections) return super.mouseClicked(mouseX, mouseY, button);
            int top = tabsTop();
            if (!frame.modern() && mouseY >= top && mouseY < top + TAB_HEIGHT && mouseX >= frame.screenLeft() && mouseX < frame.screenRight()) {
                int column = (int) ((mouseX - frame.screenLeft()) / tabWidth());
                Tab clicked = tabs.get(Math.min(tabs.size() - 1, Math.max(0, column)));
                if (clicked != tab) {
                    PhoneSounds.click();
                    tab = clicked;
                    if (onPick == null) {
                        lastTab = clicked;
                    }
                    scroll = 0;
                    reload();
                }
                return true;
            }
            int index = fileAt(mouseX, mouseY);
            if (index >= 0 && client != null) {
                PhoneSounds.click();
                Path file = files.get(index);
                if (onPick != null) {
                    onCancel = null;
                    onPick.accept(tab == Tab.VIDEOS ? VideoStorage.videoFor(file) : file);
                } else if (tab == Tab.VIDEOS) {
                    client.setScreen(new VideoViewerScreen(this, files, index));
                } else {
                    client.setScreen(new PhotoViewerScreen(this, files, index));
                }
                return true;
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        if (collections) return true;
        scroll = Math.max(0, Math.min(maxScroll(), scroll - verticalAmount * (cellSize() + gap()) / 2.0));
        return true;
    }
}
