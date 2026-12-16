package io.github.efkrdnz.blockphone.client.camera;

import io.github.efkrdnz.blockphone.client.api.PhoneAppearance;
import io.github.efkrdnz.blockphone.client.flashlight.Flashlight;
import io.github.efkrdnz.blockphone.client.photo.PhotoDrawing;
import io.github.efkrdnz.blockphone.client.photo.PhotoTexture;
import io.github.efkrdnz.blockphone.client.photo.PhotoTextures;
import io.github.efkrdnz.blockphone.client.screen.ModernUi;
import io.github.efkrdnz.blockphone.client.video.FFmpeg;
import io.github.efkrdnz.blockphone.client.video.VideoRecorder;
import io.github.efkrdnz.blockphone.client.video.VideoSettings;
import io.github.efkrdnz.blockphone.client.video.VideoStorage;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.Text;
import net.minecraft.util.Util;
import org.jetbrains.annotations.Nullable;

/** Pieces of the Camera app's viewfinder, shared by the phone in hand and the big phone. */
final class CameraDrawing {
    static final int WHITE = 0xFFFFFFFF;
    static final int BAR = 0x99000000;
    static final int ACCENT = 0xFFFFD84A;
    static final int RED = 0xFFE03A3A;
    static final int GREY = 0xFFA0A0A0;

    private CameraDrawing() {
    }

    /** A message to show over the viewfinder, with its colour; null when there is none. */
    record Message(Text text, int color) {
    }

    static @Nullable Message message() {
        long now = Util.getMeasuringTimeMs();
        if (CameraMode.savedMessageUntil > now) {
            return new Message(Text.translatable("message.blockphone.photo_saved"), ACCENT);
        }
        if (CameraMode.notice != null && CameraMode.noticeUntil > now) {
            return new Message(CameraMode.notice, ACCENT);
        }
        if (CameraMode.savingVideo) {
            return new Message(Text.translatable("camera.blockphone.saving_video"), WHITE);
        }
        if (CameraMode.isVideoMode()) {
            return switch (FFmpeg.state()) {
                case UNKNOWN, CHECKING -> new Message(Text.translatable("camera.blockphone.ffmpeg.checking"), WHITE);
                case DOWNLOADING -> new Message(Text.translatable("camera.blockphone.ffmpeg.downloading",
                        Math.round(FFmpeg.progress() * 100)), WHITE);
                case FAILED -> new Message(Text.translatable("camera.blockphone.ffmpeg.failed", String.valueOf(FFmpeg.problem())), 0xFFFF8080);
                case READY -> null;
            };
        }
        return null;
    }

    /** "PHOTO", "SELFIE", "VIDEO 9:16"... */
    static Text modeLabel() {
        if (CameraMode.isVideoMode()) {
            VideoRecorder.Shape shape = VideoSettings.shape();
            return Text.translatable(CameraMode.isSelfie() ? "camera.blockphone.video_selfie" : "camera.blockphone.video",
                    shape.ratioW + ":" + shape.ratioH);
        }
        return Text.translatable(CameraMode.isSelfie() ? "camera.blockphone.selfie" : "camera.blockphone.photo");
    }

    /** How long the video has run, while filming. */
    static @Nullable Text recordingTime() {
        VideoRecorder recorder = CameraMode.recorder;
        if (recorder == null) {
            return null;
        }
        return Text.literal(VideoStorage.formatTime(recorder.elapsedMs() / 1000.0 - 0.49) + " / "
                + VideoStorage.formatTime(VideoRecorder.MAX_MS / 1000.0));
    }

    static Text zoomLabel() {
        return Text.literal(String.format("%.1fx", CameraMode.zoom()));
    }

    /** Yellow when the flash will go off (or is lighting the video), grey when off. */
    static int flashColor() {
        boolean fires = CameraMode.isRecording() ? Flashlight.shining() : CameraMode.flashFires();
        return fires ? 0xFFFFE060 : VideoSettings.flash() == VideoSettings.Flash.OFF ? GREY : WHITE;
    }

    /** A little lightning bolt, 5 by 8. */
    static void flashIcon(DrawContext ctx, int x, int y, int color) {
        ctx.fill(x + 2, y, x + 4, y + 3, color);
        ctx.fill(x, y + 3, x + 5, y + 4, color);
        ctx.fill(x + 1, y + 4, x + 3, y + 8, color);
        if (VideoSettings.flash() == VideoSettings.Flash.OFF) {
            for (int i = 0; i < 7; i++) {
                ctx.fill(x + i - 1, y + i, x + i, y + i + 1, RED);
            }
        }
    }

    static void circle(DrawContext ctx, int cx, int cy, int r, int color) {
        for (int dy = -r; dy < r; dy++) {
            double y = dy + 0.5;
            int half = (int) Math.round(Math.sqrt(r * r - y * y));
            ctx.fill(cx - half, cy + dy, cx + half, cy + dy + 1, color);
        }
    }

    /** The shutter: white for photos, red for video, a red square while filming. */
    static void shutter(DrawContext ctx, int cx, int cy, int r, boolean pressed) {
        circle(ctx, cx, cy, r, pressed ? 0xFFD0D0D0 : WHITE);
        circle(ctx, cx, cy, r - 1, 0xFF202020);
        if (CameraMode.isRecording()) {
            int s = Math.max(2, r / 2);
            ctx.fill(cx - s, cy - s, cx + s, cy + s, RED);
        } else {
            circle(ctx, cx, cy, r - 2, CameraMode.isVideoMode() ? RED : WHITE);
        }
    }

    /** The last photo or video taken, as a small square; false when there is none yet. */
    static boolean lastShot(DrawContext ctx, int x, int y, int size) {
        if (CameraMode.lastPhoto == null) {
            return false;
        }
        PhotoTexture thumb = PhotoTextures.thumbnail(CameraMode.lastPhoto);
        if (thumb == null) {
            return false;
        }
        if (PhoneAppearance.modern()) {
            ModernUi.round(ctx, x - 1, y - 1, size + 2, size + 2, 4, 0xEDFFFFFF);
            PhotoDrawing.drawRounded(ctx, thumb, x, y, size, 3);
        } else {
            ctx.fill(x - 1, y - 1, x + size + 1, y + size + 1, WHITE);
            PhotoDrawing.drawCovered(ctx, thumb, x, y, size, size);
        }
        return true;
    }

    /** White that fades over a quarter second after a photo; 0 once gone. */
    static int shutterFlash() {
        if (CameraMode.flashStartedAt < 0) {
            return 0;
        }
        long elapsed = Util.getMeasuringTimeMs() - CameraMode.flashStartedAt;
        if (elapsed >= 250L) {
            return 0;
        }
        int alpha = (int) (220 * (1.0F - elapsed / 250.0F));
        return (alpha << 24) | 0xFFFFFF;
    }

    /** The red dot by the mode: steady, or blinking while filming. */
    static boolean recordDot() {
        return CameraMode.recorder == null || (Util.getMeasuringTimeMs() / 500) % 2 == 0;
    }
}
