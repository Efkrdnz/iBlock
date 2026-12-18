package io.github.efkrdnz.blocksocial.client.call;

import io.github.efkrdnz.blockphone.client.api.PhoneLens;
import io.github.efkrdnz.blockphone.client.api.RemoteLens;
import io.github.efkrdnz.blocksocial.BlockSocial;
import io.github.efkrdnz.blocksocial.net.SocialPayloads;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.Iterator;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.MemoryCacheImageOutputStream;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.entity.Entity;
import net.minecraft.util.Identifier;
import net.minecraft.util.Util;
import org.jetbrains.annotations.Nullable;

/**
 * The pictures of a video call, FaceTime style: your phone's camera (the front one, unless
 * flipped) goes to the other person as small JPEG frames, about 8 a second, through the
 * server; theirs comes back and is shown big, with yours small in a corner. Either side can
 * turn its camera off or on during any call.
 */
public final class VideoCall {
    /** Size of the frames sent: upright, as a phone is held. */
    public static final int WIDTH = 144;
    public static final int HEIGHT = 256;
    private static final long FRAME_MS = 125L;
    /** Their video counts as off when no frame came for this long. */
    private static final long REMOTE_TIMEOUT_MS = 1500L;
    private static final float QUALITY = 0.55F;
    private static final Identifier TEXTURE = BlockSocial.id("call_video");

    private static boolean camera;
    private static boolean selfie = true;
    private static boolean videoCall;
    /** The other end is not a player: your picture isn't sent, and theirs comes from the mod taking the call. */
    private static boolean virtual;
    private static long lastSent;
    private static volatile boolean encoding;
    private static int sendSeq;
    private static int lastReceivedSeq = -1;
    private static long remoteAt = -1L;
    @Nullable
    private static NativeImageBackedTexture remote;
    private static final ExecutorService CODEC = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "BlockSocial video call");
        thread.setDaemon(true);
        return thread;
    });

    private VideoCall() {
    }

    static void init() {
        ClientPlayNetworking.registerGlobalReceiver(SocialPayloads.CallVideo.ID, (payload, context) -> receive(payload));
        ClientTickEvents.END_CLIENT_TICK.register(client -> tick());
        PhoneLens.addFrameListener(VideoCall::onFrame);
    }

    /** A call starts (dialling or ringing): a video call turns the camera on. */
    static void begin(boolean video, boolean notPlayer) {
        virtual = notPlayer;
        videoCall = video;
        camera = video;
        selfie = true;
        sendSeq = 0;
        lastReceivedSeq = -1;
        remoteAt = -1L;
    }

    static void end() {
        videoCall = false;
        camera = false;
        remoteAt = -1L;
        MinecraftClient client = MinecraftClient.getInstance();
        if (remote != null) {
            client.getTextureManager().destroyTexture(TEXTURE);
            remote = null;
        }
    }

    /** Whether the call started as a video call. */
    public static boolean isVideoCall() {
        return videoCall;
    }

    /** Whether your camera is on. */
    public static boolean cameraOn() {
        return camera;
    }

    public static boolean selfie() {
        return selfie;
    }

    public static void toggleCamera() {
        camera = !camera;
    }

    public static void flip() {
        selfie = !selfie;
    }

    /** Whether their video is coming in. */
    public static boolean remoteOn() {
        return remote != null && remoteAt >= 0 && Util.getMeasuringTimeMs() - remoteAt < REMOTE_TIMEOUT_MS;
    }

    /** Whether the call shows video at all: yours or theirs. */
    public static boolean showsVideo() {
        return Calls.busy() && (camera || remoteOn() || Calls.botOnVideo() != null);
    }

    private static void tick() {
        if (Calls.busy() && camera) {
            // Your own picture shows as soon as the call starts; it is sent once it is answered.
            PhoneLens.request(PhoneLens.PRIORITY_CALL, selfie, 1.0F, false);
        }
        Entity bot = Calls.botOnVideo();
        if (bot != null) {
            RemoteLens.request(bot, 0);
        }
    }

    /** Render thread, each frame the camera has a new picture: sends one every {@code FRAME_MS}. */
    private static void onFrame() {
        if (Calls.state() != Calls.State.ACTIVE || !camera || encoding || virtual || Calls.withBot()) {
            return;
        }
        long now = Util.getMeasuringTimeMs();
        if (now - lastSent < FRAME_MS) {
            return;
        }
        NativeImage frame = PhoneLens.snapshot(WIDTH, HEIGHT);
        if (frame == null) {
            return;
        }
        lastSent = now;
        int[] rgb = new int[WIDTH * HEIGHT];
        for (int y = 0; y < HEIGHT; y++) {
            for (int x = 0; x < WIDTH; x++) {
                int abgr = frame.getColor(x, y);
                rgb[y * WIDTH + x] = (abgr & 0xFF) << 16 | (abgr & 0xFF00) | (abgr >> 16 & 0xFF);
            }
        }
        frame.close();
        encoding = true;
        int seq = sendSeq++;
        CODEC.execute(() -> {
            try {
                byte[] jpeg = encode(rgb, QUALITY);
                if (jpeg.length > SocialPayloads.CallVideo.MAX_BYTES) {
                    jpeg = encode(rgb, 0.3F);
                }
                if (jpeg.length <= SocialPayloads.CallVideo.MAX_BYTES) {
                    byte[] data = jpeg;
                    MinecraftClient.getInstance().execute(() -> {
                        if (Calls.state() == Calls.State.ACTIVE && camera && ClientPlayNetworking.canSend(SocialPayloads.CallVideo.ID)) {
                            ClientPlayNetworking.send(new SocialPayloads.CallVideo(seq, data));
                        }
                    });
                }
            } catch (Exception e) {
                BlockSocial.LOGGER.warn("Could not send a video call frame", e);
            } finally {
                encoding = false;
            }
        });
    }

    private static byte[] encode(int[] rgb, float quality) throws Exception {
        BufferedImage image = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB);
        image.setRGB(0, 0, WIDTH, HEIGHT, rgb, 0, WIDTH);
        Iterator<ImageWriter> writers = ImageIO.getImageWritersByFormatName("jpeg");
        ImageWriter writer = writers.next();
        ByteArrayOutputStream out = new ByteArrayOutputStream(16384);
        try (MemoryCacheImageOutputStream stream = new MemoryCacheImageOutputStream(out)) {
            writer.setOutput(stream);
            ImageWriteParam param = writer.getDefaultWriteParam();
            param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            param.setCompressionQuality(quality);
            writer.write(null, new IIOImage(image, null, null), param);
        } finally {
            writer.dispose();
        }
        return out.toByteArray();
    }

    private static void receive(SocialPayloads.CallVideo payload) {
        if (Calls.state() != Calls.State.ACTIVE) {
            return;
        }
        CODEC.execute(() -> {
            try {
                BufferedImage image = ImageIO.read(new ByteArrayInputStream(payload.jpeg()));
                if (image == null || image.getWidth() > 512 || image.getHeight() > 512) {
                    return;
                }
                int w = image.getWidth();
                int h = image.getHeight();
                int[] rgb = image.getRGB(0, 0, w, h, null, 0, w);
                MinecraftClient.getInstance().execute(() -> show(payload.seq(), w, h, rgb));
            } catch (Exception e) {
                BlockSocial.LOGGER.debug("Bad video call frame", e);
            }
        });
    }

    private static void show(int seq, int w, int h, int[] rgb) {
        if (Calls.state() != Calls.State.ACTIVE || (seq <= lastReceivedSeq && seq > lastReceivedSeq - 1000)) {
            return; // Late, or the call is over.
        }
        lastReceivedSeq = seq;
        MinecraftClient client = MinecraftClient.getInstance();
        if (remote == null || remote.getImage() == null || remote.getImage().getWidth() != w || remote.getImage().getHeight() != h) {
            if (remote != null) {
                client.getTextureManager().destroyTexture(TEXTURE);
            }
            remote = new NativeImageBackedTexture(w, h, false);
            remote.setFilter(true, false);
            client.getTextureManager().registerTexture(TEXTURE, remote);
        }
        NativeImage image = remote.getImage();
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int c = rgb[y * w + x];
                image.setColor(x, y, 0xFF000000 | (c & 0xFF) << 16 | (c & 0xFF00) | (c >> 16 & 0xFF));
            }
        }
        remote.upload();
        remoteAt = Util.getMeasuringTimeMs();
    }

    /** Their video filling a rectangle (cut to fit); false when none is coming in. */
    public static boolean drawRemote(DrawContext ctx, int x, int y, int w, int h) {
        if (virtual) {
            return Calls.state() == Calls.State.ACTIVE && Calls.callee() != null
                    && Calls.callee().drawVideo(Calls.peer(), ctx, x, y, w, h);
        }
        Entity bot = Calls.botOnVideo();
        if (bot != null) {
            return RemoteLens.draw(ctx, bot, x, y, w, h);
        }
        if (!remoteOn() || remote == null || remote.getImage() == null) {
            return false;
        }
        NativeImage image = remote.getImage();
        PhoneLens.drawTexture(ctx, remote.getGlId(), image.getWidth(), image.getHeight(), x, y, w, h, true, false);
        return true;
    }

    /** Your own camera filling a rectangle; false when it is off. */
    public static boolean drawSelf(DrawContext ctx, int x, int y, int w, int h) {
        if (!camera || PhoneLens.view() == null) {
            return false;
        }
        PhoneLens.draw(ctx, x, y, w, h, true);
        return true;
    }
}
