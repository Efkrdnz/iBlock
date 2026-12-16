package io.github.efkrdnz.blockphone.client.gallery;

import io.github.efkrdnz.blockphone.BlockPhone;
import io.github.efkrdnz.blockphone.client.camera.SkyMedia;
import io.github.efkrdnz.blockphone.client.handheld.HandheldPhone;
import io.github.efkrdnz.blockphone.client.photo.PhotoDrawing;
import io.github.efkrdnz.blockphone.client.screen.PhoneScreen;
import io.github.efkrdnz.blockphone.client.screen.PhoneSounds;
import io.github.efkrdnz.blockphone.client.screen.PixelButton;
import io.github.efkrdnz.blockphone.client.video.FFmpeg;
import io.github.efkrdnz.blockphone.client.video.VideoPlayback;
import io.github.efkrdnz.blockphone.client.video.VideoStorage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;
import net.minecraft.util.Util;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

/** A single message attachment. Never enumerate gallery files or create a poster or sidecar. */
final class MessageVideoScreen extends PhoneScreen {
    private static final Map<Path, Attachment> PENDING = new ConcurrentHashMap<>();
    private static final int CONTROLS = 28;

    // The path alone is not ownership. Do not remove another file that took its place.
    private record Attachment(Path path, BasicFileAttributes original) {
        boolean matches() throws IOException {
            BasicFileAttributes now = Files.readAttributes(path, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
            return now.isRegularFile() && (original.fileKey() != null
                    ? original.fileKey().equals(now.fileKey()) : original.creationTime().equals(now.creationTime()));
        }

        void release(int retry) {
            try {
                if (matches()) Files.deleteIfExists(path);
            } catch (java.nio.file.NoSuchFileException ignored) {
                // Already gone.
            } catch (IOException e) {
                // Windows can keep the file open briefly after a decoder is stopped.
                if (retry < 6) {
                    CompletableFuture.delayedExecutor(250L << retry, TimeUnit.MILLISECONDS)
                            .execute(() -> release(retry + 1));
                } else {
                    BlockPhone.LOGGER.warn("Could not release temporary video attachment", e);
                }
            }
        }
    }

    static Path createFile() throws IOException {
        Path path = Files.createTempFile("blockphone-message-", ".mp4").toAbsolutePath().normalize();
        try {
            BasicFileAttributes attrs = Files.readAttributes(path, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
            PENDING.put(path, new Attachment(path, attrs));
            return path;
        } catch (IOException e) {
            Files.deleteIfExists(path);
            throw e;
        }
    }

    static void discard(@Nullable Path file) {
        if (file == null) return;
        Attachment pending = PENDING.remove(file);
        if (pending != null) pending.release(0);
    }

    private final Attachment attachment;
    private PixelButton play;
    @Nullable private VideoPlayback.Prepared prepared;
    @Nullable private VideoPlayback playback;
    @Nullable private Text problem;
    private boolean opening;
    private boolean fullScreen;
    private volatile boolean released;

    MessageVideoScreen(Screen parent, Path file) {
        super(Text.translatable("gallery.blockphone.kind.video"), parent);
        attachment = PENDING.remove(file);
        if (attachment == null) throw new IllegalArgumentException("Unknown or already claimed video attachment");
    }

    @Override
    protected void init() {
        super.init();
        play = new PixelButton(frame.screenLeft() + 4, frame.screenBottom() - 16, frame.screenWidth() - 8, 14);
        if (!opening && prepared == null && problem == null) open();
    }

    private void open() {
        if (released || opening) return;
        opening = true;
        problem = null;
        FFmpeg.ensure().thenApplyAsync(program -> {
            try {
                if (released || !attachment.matches()) throw new IOException("Attachment is unavailable");
                return VideoPlayback.prepare(attachment.path());
            } catch (IOException error) {
                throw new CompletionException(error);
            }
        }, Util.getIoWorkerExecutor()).whenCompleteAsync((source, error) -> {
            opening = false;
            if (released || client == null || (client.currentScreen != this && !HandheldPhone.isMirroring(this))) return;
            if (error != null) {
                problem = Text.translatable(FFmpeg.program() == null ? "gallery.blockphone.no_ffmpeg" : "gallery.blockphone.play_failed");
                return;
            }
            prepared = source;
            playFrom(0);
        }, MinecraftClient.getInstance());
    }

    private void playFrom(double seconds) {
        if (released || prepared == null) return;
        stop();
        problem = null;
        try {
            if (!attachment.matches()) throw new IOException("Attachment is unavailable");
            playback = prepared.play(720, 720, seconds);
        } catch (IOException error) {
            problem = Text.translatable("gallery.blockphone.play_failed");
        }
    }

    private void stop() {
        if (playback != null) {
            playback.close();
            playback = null;
        }
    }

    private void toggle() {
        if (opening || released) return;
        if (playback != null) playback.setPaused(!playback.paused());
        else if (prepared != null) playFrom(0);
        else open();
    }

    private void picture(DrawContext ctx, int x, int y, int w, int h) {
        if (playback != null) {
            playback.update();
            if (playback.ended()) {
                if (!playback.started()) problem = Text.translatable("gallery.blockphone.play_failed");
                stop();
            }
        }
        if (playback != null && playback.started()) {
            PhotoDrawing.drawContained(ctx, playback.texture(), x, y, w, h);
        } else {
            boolean loading = opening || playback != null;
            if (frame.modern() && !loading && problem == null) {
                SkyMedia.playMark(ctx, x + w / 2, y + h / 2);
                return;
            }
            Text hint = problem != null ? problem : loading ? Text.translatable("gallery.blockphone.loading") : Text.literal(">");
            int lineY = y + h / 2 - 5;
            for (var line : textRenderer.wrapLines(hint, Math.max(1, w - 8))) {
                ctx.drawText(textRenderer, line, x + (w - textRenderer.getWidth(line)) / 2, lineY,
                        problem == null ? 0xFFCBDDF5 : 0xFFFF9FA6, false);
                lineY += 9;
            }
        }
    }

    @Override
    public void renderBackground(DrawContext ctx, int mouseX, int mouseY, float delta) {
        if (fullScreen) {
            ctx.fill(0, 0, width, height, 0xFF000000);
            picture(ctx, 0, 0, width, height);
        } else {
            super.renderBackground(ctx, mouseX, mouseY, delta);
        }
    }

    @Override
    protected void renderScreenBackground(DrawContext ctx) {
        ctx.fill(frame.screenLeft(), frame.screenTop(), frame.screenRight(), frame.screenBottom(), 0xFF070B14);
    }

    @Override
    protected void renderContent(DrawContext ctx, int mouseX, int mouseY, float delta) {
        int bottom = frame.screenBottom() - CONTROLS;
        picture(ctx, frame.screenLeft(), frame.contentTop(), frame.screenWidth(), bottom - frame.contentTop());
        int x = play.x();
        int w = play.width();
        double duration = prepared == null ? 0 : prepared.duration();
        double position = playback == null ? 0 : playback.position();
        if (frame.modern()) {
            SkyMedia.pill(ctx, x, bottom + 4, w, 2, 0xFF354457);
            String time = "";
            if (duration > 0) {
                int progress = (int) Math.round(w * Math.clamp(position / duration, 0.0, 1.0));
                SkyMedia.pill(ctx, x, bottom + 4, progress, 2, GalleryScreen.ACCENT);
                time = VideoStorage.formatTime(position) + " / " + VideoStorage.formatTime(duration);
            }
            play.draw(ctx, textRenderer, Text.empty(), 0xFF27394E, mouseX, mouseY);
            int start = x + (w - textRenderer.getWidth(time) - (time.isEmpty() ? 12 : 15)) / 2;
            var symbol = playback != null && !playback.paused() ? SkyMedia.PAUSE : SkyMedia.PLAY;
            symbol.draw(ctx, start, play.y() + (play.height() - 12) / 2, 12, 0xFFFFFFFF);
            ctx.drawText(textRenderer, time, start + 15, play.y() + (play.height() - 8) / 2, 0xFFFFFFFF, false);
            return;
        }
        ctx.fill(x, bottom + 4, x + w, bottom + 6, 0xFF354457);
        if (duration > 0) {
            int progress = (int) Math.round(w * Math.clamp(position / duration, 0.0, 1.0));
            ctx.fill(x, bottom + 4, x + progress, bottom + 6, GalleryScreen.ACCENT);
        }
        String action = playback != null && !playback.paused() ? "II" : ">";
        String label = duration > 0 ? action + "  " + VideoStorage.formatTime(position) + " / " + VideoStorage.formatTime(duration) : action;
        play.draw(ctx, textRenderer, Text.literal(label), 0xFF27394E, mouseX, mouseY);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button != 0) return super.mouseClicked(mouseX, mouseY, button);
        if (fullScreen) {
            fullScreen = false;
            return true;
        }
        int bottom = frame.screenBottom() - CONTROLS;
        if (play.contains(mouseX, mouseY)) {
            PhoneSounds.click();
            toggle();
            return true;
        }
        if (mouseX >= frame.screenLeft() && mouseX < frame.screenRight() && mouseY >= frame.contentTop()) {
            if (mouseY < bottom) {
                toggle();
                return true;
            }
            if (mouseY < bottom + 10 && prepared != null && prepared.duration() > 0) {
                playFrom(prepared.duration() * Math.clamp((mouseX - play.x()) / play.width(), 0.0, 1.0));
                return true;
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_F || (fullScreen && keyCode == GLFW.GLFW_KEY_ESCAPE)) {
            fullScreen = !fullScreen;
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_SPACE) {
            toggle();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean canMirrorOnClose() {
        return false;
    }

    @Override
    public void removed() {
        if (released) return;
        released = true;
        try {
            stop();
        } finally {
            attachment.release(0);
            super.removed();
        }
    }
}
