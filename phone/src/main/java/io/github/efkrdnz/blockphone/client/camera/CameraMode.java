package io.github.efkrdnz.blockphone.client.camera;

import io.github.efkrdnz.blockphone.BlockPhone;
import io.github.efkrdnz.blockphone.client.api.PhoneLens;
import io.github.efkrdnz.blockphone.client.flashlight.Flashlight;
import io.github.efkrdnz.blockphone.client.gallery.GalleryScreen;
import io.github.efkrdnz.blockphone.client.handheld.HandheldPhone;
import io.github.efkrdnz.blockphone.client.photo.PhotoFilter;
import io.github.efkrdnz.blockphone.client.photo.PhotoMetadata;
import io.github.efkrdnz.blockphone.client.photo.PhotoStorage;
import io.github.efkrdnz.blockphone.client.screen.PhoneHomeScreen;
import io.github.efkrdnz.blockphone.client.video.FFmpeg;
import io.github.efkrdnz.blockphone.client.video.VideoRecorder;
import io.github.efkrdnz.blockphone.client.video.VideoSettings;
import io.github.efkrdnz.blockphone.client.video.VideoStorage;
import java.nio.file.Path;
import java.util.List;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.util.InputUtil;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Util;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

/**
 * The Camera app, as on a real phone: its viewfinder is on the phone's screen (in hand, or on
 * the big phone with buttons for every setting), and the game goes on as normal around it, so
 * the other hand stays free. Pictures come from {@link PhoneLens}; photos and videos are taken
 * each frame in {@link #onFrame}, on the render thread.
 *
 * <p>The app is open while its hand view or its screen keeps calling {@link #keepOpen}.
 */
public final class CameraMode {
    public static final String KEY_CATEGORY = "key.categories.blockphone";
    static final float MIN_ZOOM = 1.0F;
    static final float MAX_ZOOM = PhoneLens.MAX_ZOOM;
    private static final float ZOOM_STEP = 1.25F;
    /** The app stays open this many client ticks after the last {@link #keepOpen}. */
    private static final int OPEN_TICKS = 3;
    private static long ticks;

    static KeyBinding selfieKey;
    static KeyBinding filterKey;
    static KeyBinding galleryKey;
    static KeyBinding modeKey;
    static KeyBinding micKey;
    static KeyBinding flashKey;
    static KeyBinding rotateKey;

    private static long openUntil = -1L;
    private static boolean wasOpen;
    private static float zoom = MIN_ZOOM;
    private static PhotoFilter filter = PhotoFilter.NONE;
    private static boolean selfie;
    private static boolean captureNextFrame;
    /** A photo waiting for its flash to light the scene; -1 when none. */
    private static long flashPhotoSince = -1L;
    /** Frames drawn since the flash's light arrived. */
    private static int litFrames;
    /** Longest a photo waits for its flash, in case the light never comes (no room for it, say). */
    private static final long FLASH_WAIT_MS = 450L;
    static long flashStartedAt = -1L;
    static long savedMessageUntil = -1L;
    @Nullable
    static Path lastPhoto;

    /** Filming videos rather than taking photos. */
    private static boolean videoMode;
    private static boolean toggleRecording;
    @Nullable
    static VideoRecorder recorder;
    /** True while a finished video is being put together. */
    static boolean savingVideo;
    /** A message over the bottom of the viewfinder, until a time. */
    @Nullable
    static Text notice;
    static long noticeUntil = -1L;

    private CameraMode() {
    }

    public static void init() {
        selfieKey = key("selfie", GLFW.GLFW_KEY_R);
        filterKey = key("filter", GLFW.GLFW_KEY_V);
        galleryKey = key("gallery", GLFW.GLFW_KEY_G);
        modeKey = key("mode", GLFW.GLFW_KEY_B);
        micKey = key("mic", GLFW.GLFW_KEY_M);
        flashKey = key("flash", GLFW.GLFW_KEY_H);
        rotateKey = key("rotate", GLFW.GLFW_KEY_O);

        ClientTickEvents.END_CLIENT_TICK.register(CameraMode::tick);
        PhoneLens.addFrameListener(CameraMode::onFrame);
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> client.execute(() -> {
            openUntil = -1L;
            close(client);
        }));
    }

    private static KeyBinding key(String name, int defaultKey) {
        return KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.blockphone.camera." + name, InputUtil.Type.KEYSYM, defaultKey, KEY_CATEGORY));
    }

    /** Whether the Camera app is open, in hand or on the big phone. */
    public static boolean isActive() {
        return ticks <= openUntil;
    }

    /** Keeps the app open (and its camera on) a little longer; called each tick while it shows. */
    static void keepOpen() {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player == null) {
            return;
        }
        if (!isActive() && !wasOpen) {
            opened();
        }
        openUntil = ticks + OPEN_TICKS;
        wasOpen = true;
        requestLens();
    }

    private static void requestLens() {
        if (videoMode) {
            PhoneLens.requestVideo(selfie, zoom, isWide());
        } else {
            PhoneLens.request(PhoneLens.PRIORITY_CAMERA, selfie, zoom, isWide());
        }
        if (recorder != null) {
            PhoneLens.requestEveryFrame();
        }
    }

    private static void opened() {
        captureNextFrame = false;
        toggleRecording = false;
        flashPhotoSince = -1L;
        for (KeyBinding key : List.of(selfieKey, filterKey, galleryKey, modeKey, micKey, flashKey, rotateKey)) {
            drain(key);
        }
        if (videoMode) {
            FFmpeg.ensure();
        }
        showLast();
    }

    /** The app has closed: anything being filmed is saved. */
    private static void close(MinecraftClient client) {
        wasOpen = false;
        captureNextFrame = false;
        flashPhotoSince = -1L;
        toggleRecording = false;
        stopRecording(client);
    }

    static float zoom() {
        return zoom;
    }

    static PhotoFilter filter() {
        return filter;
    }

    static boolean isSelfie() {
        return selfie;
    }

    static boolean isVideoMode() {
        return videoMode;
    }

    static boolean isRecording() {
        return recorder != null;
    }

    /** Whether the camera is held sideways (16:9) rather than upright (9:16). */
    public static boolean isWide() {
        return VideoSettings.shape() == VideoRecorder.Shape.WIDE;
    }

    static void notice(Text text, long ms) {
        notice = text;
        noticeUntil = Util.getMeasuringTimeMs() + ms;
    }

    private static void showLast() {
        List<Path> files = videoMode ? VideoStorage.listPosters() : PhotoStorage.list(PhotoStorage.photosDir());
        lastPhoto = files.isEmpty() ? null : files.get(0);
    }

    // ---- settings, from keys, arrows and buttons ----

    static void zoomIn() {
        zoom = Math.min(MAX_ZOOM, zoom * ZOOM_STEP);
    }

    static void zoomOut() {
        zoom = Math.max(MIN_ZOOM, zoom / ZOOM_STEP);
    }

    /** Zooms by {@code factor} (above 1 in, below 1 out), as while a zoom key is held. */
    static void zoomBy(float factor) {
        zoom = Math.max(MIN_ZOOM, Math.min(MAX_ZOOM, zoom * factor));
    }

    static void setZoom(float value) {
        zoom = Math.max(MIN_ZOOM, Math.min(MAX_ZOOM, value));
    }

    static void toggleSelfie() {
        selfie = !selfie;
        zoom = MIN_ZOOM;
    }

    static void nextFilter() {
        filter = filter.next();
    }

    static void setFilter(PhotoFilter value) {
        filter = value;
    }

    static void setVideoMode(boolean value) {
        if (recorder != null || videoMode == value) {
            return;
        }
        videoMode = value;
        // A mode change and shutter press can arrive between two keepOpen ticks.
        if (isActive()) {
            requestLens();
        }
        if (videoMode) {
            FFmpeg.ensure();
        }
        showLast();
    }

    /** Upright or sideways; not while filming. */
    static void rotate() {
        if (recorder != null) {
            return;
        }
        VideoSettings.setShape(isWide() ? VideoRecorder.Shape.VERTICAL : VideoRecorder.Shape.WIDE);
    }

    static void nextFlash() {
        VideoSettings.setFlash(VideoSettings.flash().next());
        notice(Text.translatable(Flashlight.available() || VideoSettings.flash() == VideoSettings.Flash.OFF
                ? "camera.blockphone.flash." + VideoSettings.flash().key : "camera.blockphone.flash.no_server"), 1500L);
        if (recorder != null) {
            Flashlight.setVideoLight(flashFires());
        }
    }

    static void nextSound() {
        if (recorder == null) {
            VideoSettings.setSound(VideoSettings.sound().next());
            notice(Text.translatable("camera.blockphone.sound." + VideoSettings.sound().key), 1500L);
        }
    }

    /**
     * Left-click while the camera is up on the phone in hand (held in the main hand): the
     * shutter, instead of hitting or breaking. True when the click was used.
     */
    public static boolean leftClickInHand(MinecraftClient client) {
        if (client.currentScreen != null || client.player == null || !isActive()
                || !(HandheldPhone.view() instanceof CameraHandheldView view)
                || HandheldPhone.activeHand(client.player) != net.minecraft.util.Hand.MAIN_HAND
                || !HandheldPhone.isHolding(client.player)) {
            return false;
        }
        view.pressShutter();
        return true;
    }

    /** Whether left-click is the shutter now, so holding it must not break blocks. */
    public static boolean leftClickIsShutter(MinecraftClient client) {
        return client.currentScreen == null && client.player != null && isActive()
                && HandheldPhone.view() instanceof CameraHandheldView
                && HandheldPhone.isHolding(client.player)
                && HandheldPhone.activeHand(client.player) == net.minecraft.util.Hand.MAIN_HAND;
    }

    static void openGallery(MinecraftClient client) {
        client.setScreen(new GalleryScreen(new PhoneHomeScreen(), videoMode ? GalleryScreen.Tab.VIDEOS : null));
    }

    /** The shutter: takes a photo, or starts or stops filming. */
    static void shutter() {
        MinecraftClient client = MinecraftClient.getInstance();
        if (!isActive()) {
            return;
        }
        if (videoMode) {
            toggleRecording = true;
        } else if (!captureNextFrame && flashPhotoSince < 0) {
            client.getSoundManager().play(PositionedSoundInstance.master(SoundEvents.UI_CARTOGRAPHY_TABLE_TAKE_RESULT, 1.4F, 0.8F));
            if (flashFires() && Flashlight.available()) {
                // Light first, then the photo once the light is there, as phones pre-flash.
                Flashlight.flash(8);
                flashPhotoSince = Util.getMeasuringTimeMs();
                litFrames = 0;
            } else {
                captureNextFrame = true;
            }
        }
    }

    /** Whether the flash goes off now: always when on, in the dark when automatic. */
    static boolean flashFires() {
        return switch (VideoSettings.flash()) {
            case ON -> true;
            case OFF -> false;
            case AUTO -> Flashlight.isDark();
        };
    }

    private static void tick(MinecraftClient client) {
        ticks++;
        boolean open = isActive();
        if (wasOpen && !open) {
            close(client);
        }
        // Filming goes on while the phone is held or the app is on screen, whatever the other
        // hand does; it stops when the phone is put away.
        if (!open || client.player == null) {
            for (KeyBinding key : List.of(selfieKey, filterKey, galleryKey, modeKey, micKey, flashKey, rotateKey)) {
                drain(key);
            }
            return;
        }
        // The app's keys work while its viewfinder is on the phone in hand.
        boolean inHand = client.currentScreen == null && HandheldPhone.view() instanceof CameraHandheldView;
        while (selfieKey.wasPressed()) {
            if (inHand) {
                toggleSelfie();
            }
        }
        while (filterKey.wasPressed()) {
            if (inHand) {
                nextFilter();
            }
        }
        while (modeKey.wasPressed()) {
            if (inHand) {
                setVideoMode(!videoMode);
            }
        }
        while (rotateKey.wasPressed()) {
            if (inHand) {
                rotate();
            }
        }
        while (flashKey.wasPressed()) {
            if (inHand) {
                nextFlash();
            }
        }
        while (micKey.wasPressed()) {
            if (inHand) {
                nextSound();
            }
        }
        if (galleryKey.wasPressed()) {
            drain(galleryKey);
            if (inHand) {
                openGallery(client);
            }
        }
    }

    /** Each frame the camera's picture is new: photos and video frames are taken here. */
    private static void onFrame() {
        if (!isActive() || PhoneLens.owner() != PhoneLens.PRIORITY_CAMERA) {
            return;
        }
        MinecraftClient client = MinecraftClient.getInstance();
        if (flashPhotoSince >= 0) {
            // The flash's light has arrived once the block light at the player's head is bright;
            // a few more frames let the world be redrawn with it.
            if (Flashlight.blockLightAtHead() >= 14) {
                litFrames++;
            }
            if (litFrames >= 3 || Util.getMeasuringTimeMs() - flashPhotoSince > FLASH_WAIT_MS) {
                flashPhotoSince = -1L;
                captureNextFrame = true;
            }
        }
        if (captureNextFrame) {
            captureNextFrame = false;
            capture(client);
        }
        if (toggleRecording) {
            toggleRecording = false;
            if (recorder != null) {
                stopRecording(client);
            } else {
                startRecording(client);
            }
        }
        if (recorder != null && PhoneLens.view() != null) {
            recorder.frame(PhoneLens.view());
            if (recorder.failed()) {
                recorder.cancel();
                recorder = null;
                Flashlight.setVideoLight(false);
                notice(Text.translatable("message.blockphone.video_failed"), 4000L);
            } else if (recorder.full()) {
                stopRecording(client);
            }
        }
    }

    private static void startRecording(MinecraftClient client) {
        if (savingVideo) {
            notice(Text.translatable("camera.blockphone.still_saving"), 2000L);
            return;
        }
        if (FFmpeg.state() != FFmpeg.State.READY) {
            // The first time, FFmpeg is fetched; recording can start once it is there.
            FFmpeg.ensure();
            return;
        }
        if (PhoneLens.view() == null) {
            return;
        }
        try {
            recorder = VideoRecorder.start(VideoSettings.shape(), filter, PhoneLens.view(),
                    PhotoMetadata.capture(client, filter, selfie, zoom));
            client.getSoundManager().play(PositionedSoundInstance.master(SoundEvents.BLOCK_NOTE_BLOCK_BELL.value(), 1.6F, 0.7F));
            // The flash, for a video, is a light kept on while filming.
            Flashlight.setVideoLight(flashFires());
            if (VideoSettings.sound().mic() && !recorder.hasMic()) {
                notice(Text.translatable("camera.blockphone.no_mic"), 3000L);
            } else if (VideoSettings.sound().game() && !recorder.hasGameSound()) {
                notice(Text.translatable("camera.blockphone.no_game_sound"), 3000L);
            }
        } catch (Exception e) {
            BlockPhone.LOGGER.error("Could not start recording", e);
            notice(Text.translatable("message.blockphone.video_failed"), 4000L);
        }
    }

    private static void stopRecording(MinecraftClient client) {
        VideoRecorder stopping = recorder;
        if (stopping == null) {
            return;
        }
        recorder = null;
        Flashlight.setVideoLight(false);
        savingVideo = true;
        client.getSoundManager().play(PositionedSoundInstance.master(SoundEvents.BLOCK_NOTE_BLOCK_BELL.value(), 1.2F, 0.7F));
        stopping.stop().whenCompleteAsync((video, error) -> {
            savingVideo = false;
            if (error != null) {
                BlockPhone.LOGGER.error("Could not save video", error);
                Text message = Text.translatable("message.blockphone.video_failed");
                if (isActive()) {
                    notice(message, 4000L);
                } else if (client.player != null) {
                    client.player.sendMessage(message, true);
                }
                return;
            }
            if (videoMode) {
                lastPhoto = VideoStorage.posterFor(video);
            }
            if (isActive()) {
                notice(Text.translatable("message.blockphone.video_saved"), 2000L);
            } else if (client.player != null) {
                client.player.sendMessage(Text.translatable("message.blockphone.video_saved"), true);
            }
        }, client);
    }

    private static void capture(MinecraftClient client) {
        NativeImage frame = PhoneLens.photo();
        if (frame == null) {
            return;
        }
        flashStartedAt = Util.getMeasuringTimeMs();
        PhotoStorage.save(frame, filter, PhotoMetadata.capture(client, filter, selfie, zoom)).whenCompleteAsync((path, error) -> {
            if (error != null) {
                BlockPhone.LOGGER.error("Could not save photo", error);
                if (client.player != null) {
                    client.player.sendMessage(Text.translatable("message.blockphone.photo_failed"), true);
                }
                return;
            }
            lastPhoto = path;
            savedMessageUntil = Util.getMeasuringTimeMs() + 2000L;
        }, client);
    }

    private static void drain(KeyBinding key) {
        while (key.wasPressed()) {
            // Discard queued presses.
        }
    }
}
