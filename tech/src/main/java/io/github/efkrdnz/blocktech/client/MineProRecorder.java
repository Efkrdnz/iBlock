package io.github.efkrdnz.blocktech.client;

import com.google.gson.JsonObject;
import com.mojang.blaze3d.systems.RenderSystem;
import io.github.efkrdnz.blocktech.BlockTech;
import io.github.efkrdnz.blocktech.block.TechBlocks;
import io.github.efkrdnz.blockphone.client.api.PhoneNotifications;
import io.github.efkrdnz.blockphone.client.photo.PhotoFilter;
import io.github.efkrdnz.blockphone.client.photo.PhotoMetadata;
import io.github.efkrdnz.blockphone.client.video.FFmpeg;
import io.github.efkrdnz.blockphone.client.video.VideoRecorder;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Util;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4fStack;

/**
 * Filming with a MinePro. Two kinds of footage:
 * <ul>
 *   <li>{@link Mode#SELF}: the MinePro on your head. Like a screen recorder, it films exactly
 *   what is on your screen: the world, the hotbar, and the phone and any other screen you open.
 *   The red REC light is drawn after the frame is taken, so it isn't in the video.</li>
 *   <li>{@link Mode#FEED}: what a pet's MinePro or a security camera sees, while you watch it.
 *   Only the picture is filmed, not the phone frame around it.</li>
 * </ul>
 * Videos go to the phone's Gallery with the game's sound (and the microphone, as set in the
 * Camera app). There is no length limit: filming goes on until it is stopped.
 */
public final class MineProRecorder {
    public enum Mode { NONE, SELF, FEED }

    private static boolean phoneFeed;

    static void endPhoneFeed() {
        if (phoneFeed && (mode == Mode.FEED || waitingFor == Mode.FEED)) stop();
    }

    private static Mode mode = Mode.NONE;
    @Nullable
    private static VideoRecorder recorder;
    /** What to start once FFmpeg is ready, if the player asked before it was. */
    private static Mode waitingFor = Mode.NONE;
    private static int saving;
    private static long startedAt;
    private static String source = "";

    private MineProRecorder() {
    }

    public static Mode mode() {
        return mode;
    }

    public static boolean recording() {
        return recorder != null;
    }

    public static boolean recording(Mode which) {
        return recorder != null && mode == which;
    }

    public static boolean preparing() {
        return waitingFor != Mode.NONE;
    }

    public static boolean saving() {
        return saving > 0;
    }

    /** Time since this recording started. */
    public static long elapsedMs() {
        return recorder == null ? 0 : Util.getMeasuringTimeMs() - startedAt;
    }

    public static boolean wearing(MinecraftClient client) {
        return client.player != null && client.player.getEquippedStack(EquipmentSlot.HEAD).isOf(TechBlocks.MINE_PRO);
    }

    /** Starts or stops filming yourself. */
    public static void toggleSelf() {
        if (recording()) {
            stop();
        } else {
            start(Mode.SELF, "self");
        }
    }

    /** Starts or stops filming the feed being watched; {@code what} names it in the video's details. */
    public static void toggleFeed(String what) {
        if (recording()) {
            stop();
        } else {
            start(Mode.FEED, what);
        }
    }

    private static void start(Mode wanted, String what) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (wanted == Mode.SELF && !wearing(client)) {
            message(Text.translatable("tech.blocktech.minepro.wear_first"));
            return;
        }
        phoneFeed = wanted == Mode.FEED && PhoneCameraScreen.current() != null;
        if (FFmpeg.state() != FFmpeg.State.READY) {
            // The first time, the phone fetches its video encoder; start as soon as it is there.
            waitingFor = wanted;
            source = what;
            message(Text.translatable("tech.blocktech.minepro.preparing"));
            FFmpeg.ensure().whenCompleteAsync((program, error) -> {
                Mode pending = waitingFor;
                waitingFor = Mode.NONE;
                if (error != null) {
                    message(Text.translatable("tech.blocktech.minepro.failed"));
                } else if (pending != Mode.NONE && recorder == null) {
                    begin(pending, source);
                }
            }, client);
            return;
        }
        begin(wanted, what);
    }

    private static void begin(Mode wanted, String what) {
        MinecraftClient client = MinecraftClient.getInstance();
        RenderSystem.assertOnRenderThread();
        try {
            JsonObject metadata = PhotoMetadata.capture(client, PhotoFilter.NONE, false, 1f);
            metadata.addProperty("camera", "MinePro");
            metadata.addProperty("source", what);
            var input = phoneFeed ? PhoneCameraScreen.picture() : client.getFramebuffer();
            if (input == null) return;
            recorder = VideoRecorder.start(VideoRecorder.Shape.WIDE, PhotoFilter.NONE, input, metadata,
                    VideoRecorder.NO_LIMIT);
            mode = wanted;
            source = what;
            startedAt = Util.getMeasuringTimeMs();
            client.getSoundManager().play(PositionedSoundInstance.master(SoundEvents.BLOCK_NOTE_BLOCK_BELL.value(), 1.6F, 0.7F));
        } catch (Exception e) {
            BlockTech.LOGGER.error("Could not start MinePro recording", e);
            recorder = null;
            mode = Mode.NONE;
            message(Text.translatable("tech.blocktech.minepro.failed"));
        }
    }

    public static void stop() {
        waitingFor = Mode.NONE;
        VideoRecorder stopping = recorder;
        if (stopping == null) {
            return;
        }
        recorder = null;
        mode = Mode.NONE;
        MinecraftClient.getInstance().getSoundManager()
                .play(PositionedSoundInstance.master(SoundEvents.BLOCK_NOTE_BLOCK_BELL.value(), 1.2F, 0.7F));
        save(stopping);
    }

    private static void save(VideoRecorder stopping) {
        MinecraftClient client = MinecraftClient.getInstance();
        saving++;
        CompletableFuture<Path> done = stopping.stop();
        done.whenCompleteAsync((video, error) -> {
            saving--;
            if (error != null) {
                BlockTech.LOGGER.error("Could not save MinePro video", error);
                message(Text.translatable("tech.blocktech.minepro.failed"));
            } else {
                PhoneNotifications.post(TechClient.MINEPRO_APP, Text.translatable("tech.blocktech.minepro.saved_title"),
                        Text.translatable("tech.blocktech.minepro.saved"));
            }
        }, client);
    }

    /** Leaving a world: throw away what was being filmed. */
    static void cancel() {
        waitingFor = Mode.NONE;
        if (recorder != null) {
            recorder.cancel();
            recorder = null;
            mode = Mode.NONE;
        }
    }

    static void tick(MinecraftClient client) {
        if (recorder == null) {
            return;
        }
        if (client.player == null) {
            cancel();
        } else if (mode == Mode.SELF && !wearing(client)) {
            stop(); // took the MinePro off
        } else if (mode == Mode.FEED && (phoneFeed ? PhoneCameraScreen.picture() == null : !CameraFeed.active())) {
            stop(); // stopped watching
        }
    }

    /** After the world is drawn, before the hotbar and screens: feed footage is taken here. */
    public static void afterWorld() {
        if (recorder != null && mode == Mode.FEED) {
            take();
        }
    }

    /** After the whole frame is drawn: your own footage is taken here, then the REC light drawn. */
    public static void afterFrame() {
        if (recorder != null && mode == Mode.SELF) {
            take();
        }
        if (recorder != null || waitingFor != Mode.NONE) {
            drawLight();
        }
    }

    private static void take() {
        MinecraftClient client = MinecraftClient.getInstance();
        VideoRecorder current = recorder;
        var input = phoneFeed ? PhoneCameraScreen.picture() : client.getFramebuffer();
        if (input == null) {
            stop();
            return;
        }
        current.frame(input);
        if (current.failed()) {
            current.cancel();
            recorder = null;
            mode = Mode.NONE;
            message(Text.translatable("tech.blocktech.minepro.failed"));
        }
    }

    /** A blinking REC light and the time, top right. Not part of the footage. */
    private static void drawLight() {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.options.hudHidden && !(client.currentScreen instanceof FeedHost)) {
            return;
        }
        Matrix4fStack stack = RenderSystem.getModelViewStack();
        stack.pushMatrix();
        stack.translation(0, 0, -11000);
        RenderSystem.applyModelViewMatrix();
        DrawContext ctx = new DrawContext(client, client.getBufferBuilders().getEntityVertexConsumers());
        int w = client.getWindow().getScaledWidth();
        String text = recorder == null ? Text.translatable("tech.blocktech.minepro.getting_ready").getString()
                : "REC " + clock(elapsedMs());
        int tw = client.textRenderer.getWidth(text);
        int x = w - tw - 18;
        ctx.fill(x - 4, 4, w - 4, 17, 0xA0000000);
        boolean blink = (Util.getMeasuringTimeMs() / 500) % 2 == 0;
        if (recorder == null || blink) {
            ctx.fill(x, 7, x + 7, 14, recorder == null ? 0xFFE0A030 : 0xFFE03030);
        }
        ctx.drawText(client.textRenderer, text, x + 10, 7, 0xFFFFFFFF, false);
        ctx.draw();
        stack.popMatrix();
        RenderSystem.applyModelViewMatrix();
    }

    public static String clock(long ms) {
        long seconds = ms / 1000;
        return seconds >= 3600
                ? String.format("%d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60)
                : String.format("%d:%02d", seconds / 60, seconds % 60);
    }

    private static void message(Text text) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player != null) {
            client.player.sendMessage(text, true);
        }
    }
}
