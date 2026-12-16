package io.github.efkrdnz.blockphone.client.video;

import com.google.gson.JsonObject;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import io.github.efkrdnz.blockphone.BlockPhone;
import io.github.efkrdnz.blockphone.client.photo.PhotoFilter;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.IntBuffer;
import java.nio.channels.Channels;
import java.nio.channels.WritableByteChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.Framebuffer;
import net.minecraft.client.gl.SimpleFramebuffer;
import net.minecraft.util.Util;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL21;
import org.lwjgl.opengl.GL30;

/**
 * Films the world into an MP4: each frame is cropped and scaled on the GPU, read back
 * without stalling (through pixel buffers, a frame late), and piped to FFmpeg on a
 * background thread. The microphone and the game's own sounds ({@link GameAudioRecorder})
 * are recorded alongside, and everything is put together
 * when filming stops.
 *
 * <p>Frames are taken at a steady {@value #FPS} per second of real time: when the game
 * draws faster, frames are skipped, and when it draws slower, frames are repeated, so
 * the video plays at the speed it was filmed.
 */
public final class VideoRecorder {
    public static final int FPS = 30;
    /** The longest video the phone's Camera app takes. Other callers may choose their own limit. */
    public static final long MAX_MS = 3 * 60_000L;
    /** Pass as {@code maxMs} for a recording that runs until it is stopped. */
    public static final long NO_LIMIT = 0;
    private static final int PIXEL_BUFFERS = 3;
    private static final int SPARE_FRAMES = 6;

    /** The shape of the video. */
    public enum Shape {
        VERTICAL(9, 16, 720, 1280),
        WIDE(16, 9, 1280, 720);

        public final int ratioW;
        public final int ratioH;
        final int maxW;
        final int maxH;

        Shape(int ratioW, int ratioH, int maxW, int maxH) {
            this.ratioW = ratioW;
            this.ratioH = ratioH;
            this.maxW = maxW;
            this.maxH = maxH;
        }
    }

    private record Frame(ByteBuffer pixels, int copies) {
    }

    private final Shape shape;
    private final PhotoFilter filter;
    private final int outW;
    private final int outH;
    private final int frameBytes;
    private final Path work;
    private final Path videoOnly;
    private final Path audio;
    private final Path gameAudio;
    private final JsonObject metadata;
    private final Process ffmpeg;
    private final WritableByteChannel pipe;
    @Nullable
    private final MicRecorder mic;
    @Nullable
    private final GameAudioRecorder game;
    private final long startedAt;
    private final long maxMs;

    // Render thread.
    private final SimpleFramebuffer scaled;
    private final int[] pbos = new int[PIXEL_BUFFERS];
    private final int[] pboCopies = new int[PIXEL_BUFFERS];
    private int pboNext;
    private long framesTaken;
    private int carried;
    private boolean stopping;

    // Encoder thread.
    private final BlockingQueue<Frame> queue = new ArrayBlockingQueue<>(SPARE_FRAMES);
    private final BlockingQueue<ByteBuffer> spare = new ArrayBlockingQueue<>(SPARE_FRAMES);
    private final Thread encoder;
    private volatile long framesWritten;
    private volatile boolean failed;
    private static final Frame END = new Frame(ByteBuffer.allocate(0), 0);

    private VideoRecorder(Shape shape, PhotoFilter filter, int sourceW, int sourceH, JsonObject metadata, long maxMs) throws IOException {
        this.shape = shape;
        this.maxMs = maxMs;
        this.filter = filter;
        this.metadata = metadata;
        // As big as the window gives, up to 720p, in the chosen shape, with even sides.
        int cropW = Math.min(sourceW, sourceH * shape.ratioW / shape.ratioH);
        int w = Math.min(cropW, shape.maxW);
        int h = w * shape.ratioH / shape.ratioW;
        this.outW = Math.max(2, w & ~1);
        this.outH = Math.max(2, h & ~1);
        this.frameBytes = outW * outH * 4;

        this.work = VideoStorage.videosDir().resolve(".recording");
        Files.createDirectories(work);
        this.videoOnly = work.resolve("video.mp4");
        this.audio = work.resolve("audio.pcm");
        Files.deleteIfExists(videoOnly);
        Files.deleteIfExists(audio);
        this.gameAudio = work.resolve("game.pcm");
        Files.deleteIfExists(gameAudio);

        Path program = FFmpeg.program();
        if (program == null) {
            throw new IOException("FFmpeg is not ready");
        }
        List<String> command = new ArrayList<>(List.of(program.toString(), "-hide_banner", "-loglevel", "warning", "-y",
                "-f", "rawvideo", "-pix_fmt", "rgba", "-s", outW + "x" + outH, "-r", String.valueOf(FPS), "-i", "-",
                "-vf", "vflip", "-an"));
        command.addAll(FFmpeg.encoderArgs(FFmpeg.encoder()));
        command.addAll(List.of("-movflags", "+faststart", videoOnly.toString()));
        this.ffmpeg = new ProcessBuilder(command)
                .redirectErrorStream(true)
                .redirectOutput(work.resolve("ffmpeg.log").toFile())
                .start();
        this.pipe = Channels.newChannel(ffmpeg.getOutputStream());

        for (int i = 0; i < SPARE_FRAMES; i++) {
            spare.add(ByteBuffer.allocateDirect(frameBytes).order(ByteOrder.LITTLE_ENDIAN));
        }
        this.scaled = new SimpleFramebuffer(outW, outH, false, false);
        // Making a framebuffer leaves it (or none) bound: put the game's back.
        restoreTarget();
        for (int i = 0; i < PIXEL_BUFFERS; i++) {
            pbos[i] = GL15.glGenBuffers();
            GlStateManager._glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, pbos[i]);
            GL15.glBufferData(GL21.GL_PIXEL_PACK_BUFFER, frameBytes, GL15.GL_STREAM_READ);
            pboCopies[i] = -1;
        }
        GlStateManager._glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, 0);

        this.encoder = new Thread(this::encode, "BlockPhone video encoder");
        encoder.setDaemon(true);
        encoder.start();
        this.mic = VideoSettings.sound().mic() ? MicRecorder.start(audio) : null;
        this.game = VideoSettings.sound().game() ? GameAudioRecorder.start(gameAudio) : null;
        this.startedAt = Util.getMeasuringTimeMs();
    }

    /** Starts filming the given framebuffer's size. Render thread; FFmpeg must be ready. */
    public static VideoRecorder start(Shape shape, PhotoFilter filter, Framebuffer source, JsonObject metadata) throws IOException {
        return start(shape, filter, source, metadata, MAX_MS);
    }

    /**
     * Starts filming with a chosen length limit in milliseconds, after which {@link #full()}
     * turns true; {@link #NO_LIMIT} films until stopped.
     */
    public static VideoRecorder start(Shape shape, PhotoFilter filter, Framebuffer source, JsonObject metadata,
                                      long maxMs) throws IOException {
        RenderSystem.assertOnRenderThread();
        return new VideoRecorder(shape, filter, source.textureWidth, source.textureHeight, metadata, maxMs);
    }

    public Shape shape() {
        return shape;
    }

    public long elapsedMs() {
        return Util.getMeasuringTimeMs() - startedAt;
    }

    public boolean hasMic() {
        return mic != null;
    }

    public float micLevel() {
        return mic == null ? 0 : mic.level();
    }

    public boolean hasGameSound() {
        return game != null;
    }

    public float gameLevel() {
        return game == null ? 0 : game.level();
    }

    public boolean failed() {
        return failed;
    }

    /**
     * Called each frame with the world drawn in {@code source} (before the viewfinder):
     * takes as many frames as are due.
     */
    public void frame(Framebuffer source) {
        if (stopping || failed) {
            return;
        }
        long due = elapsedMs() * FPS / 1000 + 1;
        if (due <= framesTaken) {
            return; // Drawing faster than 30 per second: skip this one.
        }
        int copies = (int) (due - framesTaken);
        framesTaken = due;
        collect(false);

        int previous = GlStateManager.getBoundFramebuffer();
        // The middle of the window, in the video's shape.
        int sw = source.textureWidth;
        int sh = source.textureHeight;
        int cropW = Math.min(sw, sh * shape.ratioW / shape.ratioH);
        int cropH = Math.min(sh, sw * shape.ratioH / shape.ratioW);
        int x0 = (sw - cropW) / 2;
        int y0 = (sh - cropH) / 2;
        GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, source.fbo);
        GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, scaled.fbo);
        GlStateManager._glBlitFrameBuffer(x0, y0, x0 + cropW, y0 + cropH, 0, 0, outW, outH,
                GL11.GL_COLOR_BUFFER_BIT, GL11.GL_LINEAR);
        GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, scaled.fbo);
        int slot = pboNext;
        pboNext = (pboNext + 1) % PIXEL_BUFFERS;
        GlStateManager._glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, pbos[slot]);
        GlStateManager._pixelStore(GL11.GL_PACK_ALIGNMENT, 4);
        GL11.glReadPixels(0, 0, outW, outH, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, 0L);
        GlStateManager._glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, 0);
        pboCopies[slot] = copies;
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, previous);

        if (game != null) {
            game.snapshot();
        }
        if (maxMs > 0 && elapsedMs() >= maxMs) {
            stopping = true;
        }
    }

    /** True once the recording reached its length limit; the caller then calls {@link #stop}. */
    public boolean full() {
        return stopping && !failed;
    }

    /**
     * Hands frames read back earlier to the encoder: those two frames old, or all of them
     * when finishing.
     */
    private void collect(boolean all) {
        for (int k = 0; k < PIXEL_BUFFERS; k++) {
            int slot = (pboNext + k) % PIXEL_BUFFERS;
            if (pboCopies[slot] < 0) {
                continue;
            }
            // The oldest buffer is the one about to be reused: fetch it now. When finishing,
            // fetch every one, oldest first.
            if (!all && k != 0) {
                break;
            }
            int copies = pboCopies[slot] + carried;
            pboCopies[slot] = -1;
            ByteBuffer target = spare.poll();
            if (target == null) {
                carried = copies; // The encoder is behind: repeat the next frame instead.
                continue;
            }
            carried = 0;
            GlStateManager._glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, pbos[slot]);
            ByteBuffer mapped = GL30.glMapBufferRange(GL21.GL_PIXEL_PACK_BUFFER, 0, frameBytes, GL30.GL_MAP_READ_BIT);
            if (mapped != null) {
                target.clear();
                target.put(mapped);
                target.flip();
                GL15.glUnmapBuffer(GL21.GL_PIXEL_PACK_BUFFER);
                queue.offer(new Frame(target, copies));
            } else {
                spare.offer(target);
            }
            GlStateManager._glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, 0);
        }
    }

    private void encode() {
        try {
            while (true) {
                Frame frame = queue.take();
                if (frame == END) {
                    break;
                }
                if (filter != PhotoFilter.NONE) {
                    IntBuffer pixels = frame.pixels().asIntBuffer();
                    for (int i = 0; i < pixels.limit(); i++) {
                        pixels.put(i, filter.apply(pixels.get(i)));
                    }
                }
                for (int i = 0; i < frame.copies(); i++) {
                    ByteBuffer view = frame.pixels().duplicate();
                    while (view.hasRemaining()) {
                        pipe.write(view);
                    }
                    framesWritten++;
                }
                spare.offer(frame.pixels());
            }
        } catch (Exception e) {
            if (!stopping) {
                BlockPhone.LOGGER.error("Video encoding failed", e);
                failed = true;
            }
            // Keep emptying the queue so the render thread never waits.
            Frame left;
            while ((left = queue.poll()) != null) {
                if (left != END) {
                    spare.offer(left.pixels());
                }
            }
        }
    }

    /**
     * Stops filming. Render thread. The returned future finishes on a background thread
     * with the saved video, once FFmpeg has put the picture and sound together.
     */
    public CompletableFuture<Path> stop() {
        RenderSystem.assertOnRenderThread();
        stopping = true;
        collect(true);
        for (int pbo : pbos) {
            GL15.glDeleteBuffers(pbo);
        }
        scaled.delete();
        restoreTarget();
        queue.offer(END);
        if (mic != null) {
            mic.stop();
        }
        if (game != null) {
            game.stop();
        }
        return CompletableFuture.supplyAsync(this::finish, Util.getIoWorkerExecutor());
    }

    private Path finish() {
        try {
            encoder.join(30_000);
            pipe.close();
            if (!ffmpeg.waitFor(2, TimeUnit.MINUTES)) {
                ffmpeg.destroyForcibly();
                throw new IOException("FFmpeg took too long to finish the video");
            }
            if (ffmpeg.exitValue() != 0 || !Files.isRegularFile(videoOnly) || framesWritten == 0) {
                throw new IOException("FFmpeg could not make the video: " + lastLine(work.resolve("ffmpeg.log")));
            }
            Path out = VideoStorage.newVideoFile();
            double seconds = framesWritten / (double) FPS;
            boolean hasMic = mic != null && Files.isRegularFile(audio) && Files.size(audio) > 0;
            boolean hasGame = game != null && Files.isRegularFile(gameAudio) && Files.size(gameAudio) > 0;
            boolean sound = hasMic || hasGame;
            if (sound) {
                List<String> args = new ArrayList<>(List.of("-y", "-i", videoOnly.toString()));
                if (hasGame) {
                    args.addAll(List.of("-f", "s16le", "-ar", String.valueOf(GameAudioRecorder.RATE), "-ac", "2",
                            "-i", gameAudio.toString()));
                }
                if (hasMic) {
                    args.addAll(List.of("-f", "s16le", "-ar", String.valueOf(MicRecorder.RATE), "-ac", "1",
                            "-i", audio.toString()));
                }
                // Game and voice together at their own levels, kept from clipping; padded with
                // silence so the sound is never shorter than the picture.
                String mix = hasGame && hasMic
                        ? "[1:a]aformat=channel_layouts=stereo[g];[2:a]aformat=channel_layouts=stereo[m];"
                                + "[g][m]amix=inputs=2:duration=longest:normalize=0,alimiter=limit=0.95,apad[a]"
                        : "[1:a]aformat=channel_layouts=stereo,apad[a]";
                args.addAll(List.of("-filter_complex", mix, "-map", "0:v", "-map", "[a]",
                        "-c:v", "copy", "-c:a", "aac", "-b:a", "160k", "-shortest", "-movflags", "+faststart", out.toString()));
                run(args);
            } else {
                Files.move(videoOnly, out, StandardCopyOption.REPLACE_EXISTING);
            }
            // The picture shown in the gallery: a frame from a moment in.
            Path poster = VideoStorage.posterFor(out);
            String at = String.format(Locale.ROOT, "%.2f", Math.min(1.0, seconds / 2));
            run(List.of("-y", "-ss", at, "-i", out.toString(), "-frames:v", "1", "-update", "1", poster.toString()));
            if (!Files.isRegularFile(poster)) {
                run(List.of("-y", "-i", out.toString(), "-frames:v", "1", "-update", "1", poster.toString()));
            }
            JsonObject video = new JsonObject();
            video.addProperty("duration", Math.round(seconds * 100) / 100.0);
            video.addProperty("width", outW);
            video.addProperty("height", outH);
            video.addProperty("fps", FPS);
            video.addProperty("sound", sound);
            video.addProperty("gameSound", hasGame);
            video.addProperty("microphone", hasMic);
            metadata.add("video", video);
            VideoStorage.writeMetadata(poster, metadata);
            return out;
        } catch (Exception e) {
            throw new RuntimeException(e.getMessage(), e);
        } finally {
            try {
                FFmpeg.deleteTree(work);
            } catch (IOException e) {
                BlockPhone.LOGGER.warn("Could not clean up {}", work, e);
            }
        }
    }

    /** Throws away a recording without saving it (when leaving a world, say). */
    public void cancel() {
        stopping = true;
        for (int pbo : pbos) {
            GL15.glDeleteBuffers(pbo);
        }
        scaled.delete();
        restoreTarget();
        queue.clear();
        queue.offer(END);
        if (mic != null) {
            mic.stop();
        }
        if (game != null) {
            game.stop();
        }
        Util.getIoWorkerExecutor().execute(() -> {
            try {
                pipe.close();
            } catch (IOException ignored) {
                // Already closed.
            }
            ffmpeg.destroy();
            try {
                ffmpeg.waitFor(10, TimeUnit.SECONDS);
                FFmpeg.deleteTree(work);
            } catch (Exception e) {
                BlockPhone.LOGGER.warn("Could not clean up {}", work, e);
            }
        });
    }

    private static void restoreTarget() {
        MinecraftClient.getInstance().getFramebuffer().beginWrite(true);
    }

    private void run(List<String> args) throws IOException, InterruptedException {
        List<String> command = new ArrayList<>();
        command.add(String.valueOf(FFmpeg.program()));
        command.addAll(List.of("-hide_banner", "-loglevel", "error"));
        command.addAll(args);
        Process process = new ProcessBuilder(command).redirectErrorStream(true).start();
        String output;
        try (InputStream in = process.getInputStream()) {
            output = new String(in.readAllBytes());
        }
        // Generous: putting sound under a long recording takes a while.
        if (!process.waitFor(15, TimeUnit.MINUTES)) {
            process.destroyForcibly();
            throw new IOException("FFmpeg took too long");
        }
        if (process.exitValue() != 0) {
            throw new IOException("FFmpeg failed: " + output.strip());
        }
    }

    private static String lastLine(Path log) {
        try {
            List<String> lines = Files.readAllLines(log);
            return lines.isEmpty() ? "no output" : lines.get(lines.size() - 1);
        } catch (IOException e) {
            return "no log";
        }
    }
}
