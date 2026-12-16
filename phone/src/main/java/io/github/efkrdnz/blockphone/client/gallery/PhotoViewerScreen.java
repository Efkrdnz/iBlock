package io.github.efkrdnz.blockphone.client.gallery;

import com.google.gson.JsonObject;
import io.github.efkrdnz.blockphone.BlockPhone;
import io.github.efkrdnz.blockphone.client.paint.PaintScreen;
import io.github.efkrdnz.blockphone.client.photo.PhotoDrawing;
import io.github.efkrdnz.blockphone.client.photo.PhotoDates;
import io.github.efkrdnz.blockphone.client.photo.PhotoMetadata;
import io.github.efkrdnz.blockphone.client.photo.PhotoStorage;
import io.github.efkrdnz.blockphone.client.photo.PhotoTexture;
import io.github.efkrdnz.blockphone.client.photo.PhotoTextures;
import io.github.efkrdnz.blockphone.client.screen.PhoneScreen;
import io.github.efkrdnz.blockphone.client.screen.ModernUi;
import io.github.efkrdnz.blockphone.client.screen.PhoneSounds;
import io.github.efkrdnz.blockphone.client.screen.PixelButton;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.Text;
import net.minecraft.util.Util;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

/**
 * One photo at a time, with previous/next, delete and details. Click the photo or
 * press F to see it full screen, I for details; arrow keys move between photos. Post
 * opens Instagram in the Browser with the photo ready to upload.
 */
public class PhotoViewerScreen extends PhoneScreen {
    private static final int TOOLBAR = 16;
    private static final int INFO = 32;
    private static final long CONFIRM_MS = 3000L;

    private final List<Path> files;
    private int index;
    @Nullable
    private PhotoTexture image;
    private int loadGeneration;
    private boolean fullScreen;
    /** Time until which a second click on Delete deletes; -1 when not armed. */
    private long deleteArmedUntil = -1L;
    private List<Text> info = List.of();

    private SkyViewer sky;
    private Text skyDate = Text.empty();
    private PixelButton previous;
    private PixelButton delete;
    private PixelButton infoButton;
    private PixelButton next;
    private final PostChooser post = new PostChooser(this, false, this::current);
    /** Paints on a copy of the photo; on the Post button's row, left of it. */
    private PixelButton edit;
    private PixelButton share;
    /** Shown over the details when posting cannot start. */
    @Nullable
    private Text problem;

    public PhotoViewerScreen(GalleryScreen parent, List<Path> files, int index) {
        super(Text.translatable("app.blockphone.gallery"), parent);
        this.files = new ArrayList<>(files);
        this.index = index;
    }

    @Override
    protected void init() {
        super.init();
        if (frame.modern()) {
            sky = new SkyViewer(frame, textRenderer, files, post, false);
            previous = sky.previous;
            next = sky.next;
            infoButton = sky.info;
            delete = sky.trash;
            share = sky.first;
            edit = sky.edit;
        } else {
            sky = null;
            int top = frame.screenBottom() - TOOLBAR + 1;
            int w = frame.screenWidth() - 4;
            int small = 18;
            int left = frame.screenLeft() + 2;
            int wide = (w - 2 * small - 3 * 2) / 2;
            previous = new PixelButton(left, top, small, TOOLBAR - 3);
            delete = new PixelButton(left + small + 2, top, wide, TOOLBAR - 3);
            infoButton = new PixelButton(left + small + 2 + wide + 2, top, wide, TOOLBAR - 3);
            next = new PixelButton(left + w - small, top, small, TOOLBAR - 3);
            post.layout(textRenderer, frame.screenLeft() + 2, frame.screenRight() - 2, top - 2);
            int editW = textRenderer.getWidth(Text.translatable("gallery.blockphone.edit")) + 8;
            edit = new PixelButton(post.postLeft() - 2 - editW, top - 14, editW, 12);
        }
        if (image == null) {
            show(index);
        }
    }

    private void show(int newIndex) {
        index = newIndex;
        deleteArmedUntil = -1L;
        post.close();
        problem = null;
        PhotoTextures.release(image);
        image = null;
        Path path = files.get(index);
        info = describe(path);
        if (sky != null) {
            skyDate = info.isEmpty() ? Text.literal(PhotoDates.format(Instant.ofEpochMilli(PhotoStorage.lastModified(path))
                    .atOffset(OffsetDateTime.now().getOffset()))) : info.getFirst();
        }
        int generation = ++loadGeneration;
        PhotoTextures.load(path, PhotoTextures.FULL_SIZE, loaded -> {
            if (generation != loadGeneration || client == null || (client.currentScreen != this && !io.github.efkrdnz.blockphone.client.handheld.HandheldPhone.isMirroring(this))) {
                PhotoTextures.release(loaded);
            } else {
                image = loaded;
            }
        });
    }

    /** Date, and for camera photos where it was taken and how. */
    private static List<Text> describe(Path path) {
        Optional<JsonObject> meta = PhotoStorage.readMetadata(path);
        if (meta.isEmpty()) {
            return List.of(Text.literal(PhotoDates.format(
                    Instant.ofEpochMilli(PhotoStorage.lastModified(path)).atOffset(OffsetDateTime.now().getOffset()))));
        }
        List<Text> lines = new ArrayList<>();
        for (PhotoMetadata.Entry entry : PhotoMetadata.describe(meta.get())) {
            switch (entry.field()) {
                case TAKEN, CAMERA -> lines.add(entry.value());
                case BIOME -> lines.add(entry.value());
                default -> {
                }
            }
        }
        return lines;
    }

    private int imageTop() {
        return sky == null ? frame.contentTop() : sky.top();
    }

    private int imageBottom() {
        if (sky != null) return sky.bottom();
        return frame.screenBottom() - TOOLBAR - INFO;
    }

    @Override
    public void renderBackground(DrawContext ctx, int mouseX, int mouseY, float delta) {
        if (fullScreen) {
            ctx.fill(0, 0, width, height, 0xFF000000);
            if (image != null) {
                PhotoDrawing.drawContained(ctx, image, 0, 0, width, height);
            }
            Text hint = Text.translatable("gallery.blockphone.fullscreen_hint");
            ctx.drawText(textRenderer, hint, (width - textRenderer.getWidth(hint)) / 2, height - 12, 0x80FFFFFF, false);
            return;
        }
        super.renderBackground(ctx, mouseX, mouseY, delta);
    }

    @Override
    protected void renderScreenBackground(DrawContext ctx) {
        ctx.fill(frame.screenLeft(), frame.screenTop(), frame.screenRight(), frame.screenBottom(), sky == null ? 0xFF000000 : ModernUi.colors().bg());
    }

    @Override
    protected void renderContent(DrawContext ctx, int mouseX, int mouseY, float delta) {
        int top = imageTop();
        int bottom = imageBottom();
        if (image != null) {
            PhotoDrawing.drawContained(ctx, image, frame.screenLeft(), top, frame.screenWidth(), bottom - top);
        } else {
            Text loading = Text.translatable("gallery.blockphone.loading");
            ctx.drawText(textRenderer, loading, frame.screenLeft() + (frame.screenWidth() - textRenderer.getWidth(loading)) / 2,
                    (top + bottom) / 2 - 4, 0xFF808090, false);
        }

        // Counter, e.g. "3 / 12", over the top of the photo.
        Text counter = Text.literal((index + 1) + " / " + files.size());
        if (sky == null) {
            int cw = textRenderer.getWidth(counter);
            ctx.fill(frame.screenRight() - cw - 6, top + 2, frame.screenRight() - 2, top + 12, 0x80000000);
            ctx.drawText(textRenderer, counter, frame.screenRight() - cw - 4, top + 3, 0xFFFFFFFF, false);
        }

        if (sky != null) {
            sky.draw(ctx, textRenderer, mouseX, mouseY, index, skyDate, deleteArmedUntil > Util.getMeasuringTimeMs(),
                    false, problem);
            return;
        }
        int y = bottom + 3;
        if (problem != null) {
            for (var line : textRenderer.wrapLines(problem, frame.screenWidth() - 6)) {
                ctx.drawText(textRenderer, line, frame.screenLeft() + 3, y, 0xFFFF9090, false);
                y += 9;
            }
        } else if (!post.isOpen()) {
            for (Text line : info) {
                int room = Math.min(post.room(frame.screenLeft() + 3, y, frame.screenWidth() - 6),
                        y + 7 > edit.y() ? edit.x() - frame.screenLeft() - 6 : frame.screenWidth() - 6);
                String trimmed = textRenderer.trimToWidth(line.getString(), room);
                ctx.drawText(textRenderer, trimmed, frame.screenLeft() + 3, y, y == bottom + 3 ? 0xFFFFFFFF : 0xFFA0A0B0, false);
                y += 9;
                if (y > frame.screenBottom() - TOOLBAR - 6) {
                    break;
                }
            }
        }
        if (problem == null) {
            post.render(ctx, textRenderer, frame.screenLeft(), frame.screenWidth(), mouseX, mouseY);
            if (!post.isOpen()) {
                edit.draw(ctx, textRenderer, Text.translatable("gallery.blockphone.edit"), 0xFFD06A28, mouseX, mouseY);
            }
        }

        boolean armed = deleteArmedUntil > Util.getMeasuringTimeMs();
        previous.draw(ctx, textRenderer, Text.literal("<"), 0xFF3A3A48, mouseX, mouseY);
        delete.draw(ctx, textRenderer, Text.translatable(armed ? "gallery.blockphone.delete_confirm" : "gallery.blockphone.delete"),
                armed ? 0xFFC03030 : 0xFF3A3A48, mouseX, mouseY);
        infoButton.draw(ctx, textRenderer, Text.translatable("gallery.blockphone.info"), 0xFF3A3A48, mouseX, mouseY);
        next.draw(ctx, textRenderer, Text.literal(">"), 0xFF3A3A48, mouseX, mouseY);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button != 0) {
            return super.mouseClicked(mouseX, mouseY, button);
        }
        if (fullScreen) {
            fullScreen = false;
            return true;
        }
        if (sky != null) {
            if (sky.back.contains(mouseX, mouseY)) {
                if (post.isOpen()) post.close();
                else close();
                return true;
            }
            if (problem != null) {
                problem = null;
                return true;
            }
            int selected = sky.picked(index, mouseX, mouseY);
            if (selected >= 0) {
                if (selected != index) show(selected);
                return true;
            }
            if (!delete.contains(mouseX, mouseY)) deleteArmedUntil = -1L;
        }
        if (frame.modern() && problem == null && !post.isOpen() && share.contains(mouseX, mouseY)) {
            PhoneSounds.click();
            client.setScreen(new ShareSheet(this, current()));
            return true;
        }
        if (problem == null && !post.isOpen() && edit.contains(mouseX, mouseY)) {
            PhoneSounds.click();
            if (client != null) {
                client.setScreen(PaintScreen.photo(this, current()));
            }
            return true;
        }
        PostChooser.Result posted = problem == null ? post.click(mouseX, mouseY) : null;
        if (posted != null) {
            if (posted == PostChooser.Result.NO_BROWSER) {
                problem = Text.translatable("gallery.blockphone.post_no_browser");
            }
            return true;
        }
        if (sky != null && post.isOpen()) {
            post.close();
            return true;
        }
        if (previous.contains(mouseX, mouseY)) {
            PhoneSounds.click();
            step(-1);
            return true;
        }
        if (next.contains(mouseX, mouseY)) {
            PhoneSounds.click();
            step(1);
            return true;
        }
        if (infoButton.contains(mouseX, mouseY)) {
            PhoneSounds.click();
            openDetails();
            return true;
        }
        if (delete.contains(mouseX, mouseY)) {
            PhoneSounds.click();
            onDelete();
            return true;
        }
        if (mouseX >= frame.screenLeft() && mouseX < frame.screenRight() && mouseY >= imageTop() && mouseY < imageBottom()) {
            fullScreen = true;
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    private Path current() {
        return files.get(index);
    }

    private void openDetails() {
        if (client != null) {
            client.setScreen(new PhotoDetailsScreen(this, files.get(index)));
        }
    }

    private void step(int direction) {
        if (files.size() > 1) {
            show(Math.floorMod(index + direction, files.size()));
        }
    }

    private void onDelete() {
        long now = Util.getMeasuringTimeMs();
        if (deleteArmedUntil < now) {
            deleteArmedUntil = now + CONFIRM_MS;
            return;
        }
        Path path = files.get(index);
        try {
            PhotoStorage.delete(path);
        } catch (IOException e) {
            BlockPhone.LOGGER.error("Could not delete {}", path, e);
            return;
        }
        PhotoTextures.invalidate(path);
        files.remove(index);
        if (files.isEmpty()) {
            close();
        } else {
            show(Math.min(index, files.size() - 1));
        }
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (fullScreen && (keyCode == GLFW.GLFW_KEY_ESCAPE || keyCode == GLFW.GLFW_KEY_F)) {
            fullScreen = false;
            return true;
        }
        switch (keyCode) {
            case GLFW.GLFW_KEY_LEFT -> {
                step(-1);
                return true;
            }
            case GLFW.GLFW_KEY_RIGHT -> {
                step(1);
                return true;
            }
            case GLFW.GLFW_KEY_F -> {
                fullScreen = true;
                return true;
            }
            case GLFW.GLFW_KEY_I -> {
                openDetails();
                return true;
            }
            default -> {
                return super.keyPressed(keyCode, scanCode, modifiers);
            }
        }
    }

    @Override
    public void removed() {
        loadGeneration++;
        PhotoTextures.release(image);
        image = null;
    }
}
