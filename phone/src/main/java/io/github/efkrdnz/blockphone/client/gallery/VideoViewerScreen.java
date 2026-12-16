package io.github.efkrdnz.blockphone.client.gallery;

import com.google.gson.JsonObject;
import io.github.efkrdnz.blockphone.BlockPhone;
import io.github.efkrdnz.blockphone.client.camera.SkyMedia;
import io.github.efkrdnz.blockphone.client.handheld.HandheldPhone;
import io.github.efkrdnz.blockphone.client.photo.PhotoDates;
import io.github.efkrdnz.blockphone.client.photo.PhotoDrawing;
import io.github.efkrdnz.blockphone.client.photo.PhotoStorage;
import io.github.efkrdnz.blockphone.client.photo.PhotoTexture;
import io.github.efkrdnz.blockphone.client.photo.PhotoTextures;
import io.github.efkrdnz.blockphone.client.screen.PhoneScreen;
import io.github.efkrdnz.blockphone.client.screen.ModernUi;
import io.github.efkrdnz.blockphone.client.screen.PhoneSounds;
import io.github.efkrdnz.blockphone.client.screen.PixelButton;
import io.github.efkrdnz.blockphone.client.video.FFmpeg;
import io.github.efkrdnz.blockphone.client.video.VideoPlayback;
import io.github.efkrdnz.blockphone.client.video.VideoStorage;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;
import net.minecraft.util.Util;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

/**
 * Plays the camera's videos, one at a time: click the picture or press Space to pause,
 * click the bar under it to jump, F for full screen, arrow keys for the next video.
 * Post opens Instagram or TikTok in the Browser with the video ready to upload.
 */
public class VideoViewerScreen extends PhoneScreen {
    private static final int TOOLBAR = 16;
    private static final int INFO = 24;
    private static final int SEEK = 9;
    private static final int DECODE_SIZE = 720;
    private static final long CONFIRM_MS = 3000L;

    private final List<Path> posters;
    private int index;
    @Nullable
    private PhotoTexture poster;
    private int loadGeneration;
    private int playGeneration;
    @Nullable
    private CompletableFuture<VideoPlayback.Prepared> prepared;
    @Nullable
    private VideoPlayback playback;
    @Nullable
    private Text problem;
    private boolean fullScreen;
    private long deleteArmedUntil = -1L;

    private SkyViewer sky;
    private Text skyDate = Text.empty();
    private PixelButton previous;
    private PixelButton play;
    private PixelButton delete;
    private PixelButton infoButton;
    private PixelButton next;
    private final PostChooser post = new PostChooser(this, true, () -> VideoStorage.videoFor(current()));

    /** Allocate a single-use attachment outside the gallery. Write its contents in place. */
    public static Path createMessageFile() throws IOException {
        return MessageVideoScreen.createFile();
    }

    /** Cancel a failed or abandoned download before the player takes ownership. */
    public static void discardMessageFile(Path file) {
        MessageVideoScreen.discard(file);
    }

    /** Takes ownership of a completed attachment and opens the read-only player. */
    public static Screen message(Screen parent, Path file) {
        return new MessageVideoScreen(parent, file);
    }

    public VideoViewerScreen(GalleryScreen parent, List<Path> posters, int index) {
        super(Text.translatable("app.blockphone.gallery"), parent);
        this.posters = new ArrayList<>(posters);
        this.index = index;
    }

    @Override
    protected void init() {
        super.init();
        if (frame.modern()) {
            sky = new SkyViewer(frame, textRenderer, posters, post, true);
            previous = sky.previous;
            next = sky.next;
            infoButton = sky.info;
            delete = sky.trash;
            play = sky.first;
        } else {
            sky = null;
            int top = frame.screenBottom() - TOOLBAR + 1;
            int w = frame.screenWidth() - 4;
            int small = 16;
            int left = frame.screenLeft() + 2;
            int wide = (w - 3 * small - 4 * 2) / 2;
            previous = new PixelButton(left, top, small, TOOLBAR - 3);
            play = new PixelButton(left + small + 2, top, small, TOOLBAR - 3);
            delete = new PixelButton(left + 2 * small + 4, top, wide, TOOLBAR - 3);
            infoButton = new PixelButton(left + 2 * small + 6 + wide, top, wide, TOOLBAR - 3);
            next = new PixelButton(left + w - small, top, small, TOOLBAR - 3);
            post.layout(textRenderer, frame.screenLeft() + 2, frame.screenRight() - 2, top - 2);
        }
        if (poster == null && playback == null) {
            show(index);
        }
    }

    private Path current() {
        return posters.get(index);
    }

    private void show(int newIndex) {
        stopPlayback();
        post.close();
        index = newIndex;
        if (sky != null) {
            List<Text> description = describe();
            skyDate = description.getFirst();
            sky.subtitle(Text.literal("  ").append(description.getLast()));
        }
        deleteArmedUntil = -1L;
        problem = null;
        PhotoTextures.release(poster);
        poster = null;
        prepared = null;
        int generation = ++loadGeneration;
        PhotoTextures.load(current(), PhotoTextures.FULL_SIZE, loaded -> {
            if (generation != loadGeneration || client == null || (client.currentScreen != this && !HandheldPhone.isMirroring(this))) {
                PhotoTextures.release(loaded);
            } else {
                poster = loaded;
            }
        });
        playFrom(0);
    }

    /** Starts the video at {@code seconds}, once FFmpeg is ready. */
    private void playFrom(double seconds) {
        stopPlayback();
        int generation = ++playGeneration;
        Path video = VideoStorage.videoFor(current());
        if (prepared == null || prepared.isCompletedExceptionally()) {
            prepared = FFmpeg.ensure().thenApplyAsync(program -> {
                try {
                    return VideoPlayback.prepare(video);
                } catch (IOException e) {
                    throw new CompletionException(e);
                }
            }, Util.getIoWorkerExecutor());
        }
        prepared.whenCompleteAsync((source, error) -> {
            if (generation != playGeneration || client == null || (client.currentScreen != this && !HandheldPhone.isMirroring(this))) {
                return;
            }
            if (error != null) {
                problem = Text.translatable(FFmpeg.program() == null ? "gallery.blockphone.no_ffmpeg" : "gallery.blockphone.play_failed");
                return;
            }
            try {
                problem = null;
                playback = source.play(DECODE_SIZE, DECODE_SIZE, seconds);
            } catch (IOException e) {
                BlockPhone.LOGGER.warn("Could not play {}", video, e);
                problem = Text.translatable("gallery.blockphone.play_failed");
            }
        }, MinecraftClient.getInstance());
    }

    private void stopPlayback() {
        playGeneration++;
        if (playback != null) {
            playback.close();
            playback = null;
        }
    }

    private double duration() {
        if (playback != null && playback.duration() > 0) {
            return playback.duration();
        }
        return VideoStorage.duration(current());
    }

    private int videoTop() {
        return sky == null ? frame.contentTop() : sky.top();
    }

    private int videoBottom() {
        if (sky != null) return sky.bottom() - SEEK - 2;
        return frame.screenBottom() - TOOLBAR - INFO - SEEK;
    }

    @Override
    public void renderBackground(DrawContext ctx, int mouseX, int mouseY, float delta) {
        if (fullScreen) {
            ctx.fill(0, 0, width, height, 0xFF000000);
            drawPicture(ctx, 0, 0, width, height);
            Text hint = Text.translatable("gallery.blockphone.fullscreen_hint");
            ctx.drawText(textRenderer, hint, (width - textRenderer.getWidth(hint)) / 2, height - 12, 0x80FFFFFF, false);
            return;
        }
        super.renderBackground(ctx, mouseX, mouseY, delta);
    }

    /** The playing video, or its picture until it starts. */
    private void drawPicture(DrawContext ctx, int x, int y, int w, int h) {
        if (playback != null) {
            playback.update();
            if (playback.ended()) {
                // Back to the start, paused, ready to play again.
                stopPlayback();
            }
        }
        if (playback != null && playback.started()) {
            PhotoDrawing.drawContained(ctx, playback.texture(), x, y, w, h);
        } else if (poster != null) {
            PhotoDrawing.drawContained(ctx, poster, x, y, w, h);
        }
    }

    @Override
    protected void renderScreenBackground(DrawContext ctx) {
        ctx.fill(frame.screenLeft(), frame.screenTop(), frame.screenRight(), frame.screenBottom(), sky == null ? 0xFF000000 : ModernUi.colors().bg());
    }

    @Override
    protected void renderContent(DrawContext ctx, int mouseX, int mouseY, float delta) {
        int top = videoTop();
        int bottom = videoBottom();
        int left = frame.screenLeft();
        int w = frame.screenWidth();
        if (!fullScreen) {
            drawPicture(ctx, left, top, w, bottom - top);
        }
        if (poster == null && (playback == null || !playback.started()) && problem == null) {
            Text loading = Text.translatable("gallery.blockphone.loading");
            ctx.drawText(textRenderer, loading, left + (w - textRenderer.getWidth(loading)) / 2, (top + bottom) / 2 - 4, 0xFF808090, false);
        }
        boolean playing = playback != null && !playback.paused();
        if (!playing && problem == null) {
            // A big play mark in the middle while stopped or paused.
            int cx = left + w / 2;
            int cy = (top + bottom) / 2;
            if (frame.modern()) {
                SkyMedia.playMark(ctx, cx, cy);
            } else {
                ctx.fill(cx - 12, cy - 12, cx + 12, cy + 12, 0x90000000);
                for (int i = 0; i < 9; i++) {
                    ctx.fill(cx - 4 + i, cy - 9 + i, cx - 3 + i, cy + 9 - i, 0xFFFFFFFF);
                }
            }
        }
        if (problem != null) {
            int y = (top + bottom) / 2 - 10;
            if (frame.modern()) {
                SkyMedia.pill(ctx, left + 1, y - 3, w - 2, 27, 0xC0000000);
            } else {
                ctx.fill(left, y - 3, left + w, y + 24, 0xC0000000);
            }
            for (OrderedText line : textRenderer.wrapLines(problem, w - 8)) {
                ctx.drawText(textRenderer, line, left + (w - textRenderer.getWidth(line)) / 2, y, 0xFFFF9090, false);
                y += 9;
            }
        }

        // Counter over the top of the video.
        Text counter = Text.literal((index + 1) + " / " + posters.size());
        if (sky == null) {
            int cw = textRenderer.getWidth(counter);
            ctx.fill(frame.screenRight() - cw - 6, top + 2, frame.screenRight() - 2, top + 12, 0x80000000);
            ctx.drawText(textRenderer, counter, frame.screenRight() - cw - 4, top + 3, 0xFFFFFFFF, false);
        }

        // The seek bar, with the time on each side.
        double length = duration();
        double at = playback != null ? playback.position() : 0;
        String now = VideoStorage.formatTime(at);
        String total = VideoStorage.formatTime(length);
        int barY = bottom + 4;
        int barLeft = left + 3 + textRenderer.getWidth(now) + 3;
        int barRight = left + w - 3 - textRenderer.getWidth(total) - 3;
        ctx.drawText(textRenderer, now, left + 3, bottom + 1, sky == null ? 0xFFC0C0C8 : ModernUi.colors().muted(), false);
        ctx.drawText(textRenderer, total, barRight + 3, bottom + 1, sky == null ? 0xFFC0C0C8 : ModernUi.colors().muted(), false);
        if (frame.modern()) {
            SkyMedia.pill(ctx, barLeft, barY, barRight - barLeft, 2, ModernUi.colors().line());
            if (length > 0) {
                int progress = (int) Math.round((barRight - barLeft) * Math.clamp(at / length, 0.0, 1.0));
                SkyMedia.pill(ctx, barLeft, barY, progress, 2, ModernUi.colors().blue());
                SkyMedia.DISC.draw(ctx, barLeft + progress - 2, barY - 1, 4, ModernUi.colors().blue());
            }
        } else {
            ctx.fill(barLeft, barY, barRight, barY + 2, 0xFF404048);
            if (length > 0) {
                int filled = barLeft + (int) Math.round((barRight - barLeft) * Math.min(1, at / length));
                ctx.fill(barLeft, barY, filled, barY + 2, GalleryScreen.ACCENT);
                ctx.fill(filled - 1, barY - 1, filled + 2, barY + 3, 0xFFFFFFFF);
            }
        }

        if (sky != null) {
            sky.draw(ctx, textRenderer, mouseX, mouseY, index, skyDate, deleteArmedUntil > Util.getMeasuringTimeMs(),
                    playing, null);
            return;
        }
        int y = bottom + SEEK + 2;
        if (!post.isOpen()) {
            for (Text line : describe()) {
                int room = post.room(left + 3, y, w - 6);
                String trimmed = textRenderer.trimToWidth(line.getString(), room);
                ctx.drawText(textRenderer, trimmed, left + 3, y, y == bottom + SEEK + 2 ? 0xFFFFFFFF : 0xFFA0A0B0, false);
                y += 9;
            }
        }
        post.render(ctx, textRenderer, left, w, mouseX, mouseY);

        boolean armed = deleteArmedUntil > Util.getMeasuringTimeMs();
        previous.draw(ctx, textRenderer, Text.literal("<"), 0xFF3A3A48, mouseX, mouseY);
        play.draw(ctx, textRenderer, Text.literal(playing ? "II" : ">"), 0xFF3A3A48, mouseX, mouseY);
        delete.draw(ctx, textRenderer, Text.translatable(armed ? "gallery.blockphone.delete_confirm" : "gallery.blockphone.delete"),
                armed ? 0xFFC03030 : 0xFF3A3A48, mouseX, mouseY);
        infoButton.draw(ctx, textRenderer, Text.translatable("gallery.blockphone.info"), 0xFF3A3A48, mouseX, mouseY);
        next.draw(ctx, textRenderer, Text.literal(">"), 0xFF3A3A48, mouseX, mouseY);
    }

    /** When it was filmed, and whether it has sound. */
    private List<Text> describe() {
        Path path = current();
        String date = PhotoDates.format(Instant.ofEpochMilli(PhotoStorage.lastModified(VideoStorage.videoFor(path)))
                .atOffset(OffsetDateTime.now().getOffset()));
        boolean sound = PhotoStorage.readMetadata(path)
                .map(m -> m.get("video") instanceof JsonObject v && v.has("sound") && v.get("sound").getAsBoolean())
                .orElse(false);
        return List.of(Text.literal(date), Text.translatable("gallery.blockphone.video_info",
                Text.translatable("gallery.blockphone.kind.video"),
                Text.translatable(sound ? "gallery.blockphone.with_sound" : "gallery.blockphone.no_sound")));
    }

    private void togglePlay() {
        if (playback == null) {
            playFrom(0);
        } else {
            playback.setPaused(!playback.paused());
        }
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
            int selected = sky.picked(index, mouseX, mouseY);
            if (selected >= 0) {
                if (selected != index) show(selected);
                return true;
            }
            if (!delete.contains(mouseX, mouseY)) deleteArmedUntil = -1L;
        }
        PostChooser.Result posted = post.click(mouseX, mouseY);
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
        if (play.contains(mouseX, mouseY)) {
            PhoneSounds.click();
            togglePlay();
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
        int left = frame.screenLeft();
        int bottom = videoBottom();
        if (mouseX >= left && mouseX < frame.screenRight() && mouseY >= bottom && mouseY < bottom + SEEK) {
            // Jump to where the bar was clicked.
            String now = VideoStorage.formatTime(playback != null ? playback.position() : 0);
            int barLeft = left + 3 + textRenderer.getWidth(now) + 3;
            int barRight = left + frame.screenWidth() - 3 - textRenderer.getWidth(VideoStorage.formatTime(duration())) - 3;
            double t = (mouseX - barLeft) / Math.max(1.0, barRight - barLeft);
            if (t >= 0 && t <= 1 && duration() > 0) {
                playFrom(t * duration());
            }
            return true;
        }
        if (mouseX >= left && mouseX < frame.screenRight() && mouseY >= videoTop() && mouseY < bottom) {
            togglePlay();
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    private void openDetails() {
        if (client != null) {
            client.setScreen(new PhotoDetailsScreen(this, current()));
        }
    }

    private void step(int direction) {
        if (posters.size() > 1) {
            show(Math.floorMod(index + direction, posters.size()));
        }
    }

    private void onDelete() {
        long now = Util.getMeasuringTimeMs();
        if (deleteArmedUntil < now) {
            deleteArmedUntil = now + CONFIRM_MS;
            return;
        }
        stopPlayback();
        Path path = current();
        try {
            VideoStorage.delete(path);
        } catch (IOException e) {
            BlockPhone.LOGGER.error("Could not delete {}", path, e);
            return;
        }
        PhotoTextures.invalidate(path);
        posters.remove(index);
        if (posters.isEmpty()) {
            close();
        } else {
            show(Math.min(index, posters.size() - 1));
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
            case GLFW.GLFW_KEY_SPACE -> {
                togglePlay();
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
        stopPlayback();
        PhotoTextures.release(poster);
        poster = null;
    }
}
