package io.github.efkrdnz.blocksocial.client.blockgram;

import io.github.efkrdnz.blockphone.client.api.PhoneAppearance;
import io.github.efkrdnz.blockphone.client.screen.ModernUi;
import io.github.efkrdnz.blocksocial.client.ui.SocialStyle;
import com.google.gson.JsonObject;
import io.github.efkrdnz.blockphone.client.photo.PhotoDrawing;
import io.github.efkrdnz.blockphone.client.photo.PhotoMetadata;
import io.github.efkrdnz.blockphone.client.photo.PhotoStorage;
import io.github.efkrdnz.blockphone.client.photo.PhotoTexture;
import io.github.efkrdnz.blockphone.client.photo.PhotoTextures;
import io.github.efkrdnz.blockphone.client.screen.PixelButton;
import io.github.efkrdnz.blocksocial.BlockSocial;
import io.github.efkrdnz.blocksocial.client.net.SocialClient;
import io.github.efkrdnz.blocksocial.client.net.SocialException;
import io.github.efkrdnz.blocksocial.client.ui.SocialIcons;
import io.github.efkrdnz.blocksocial.client.ui.SocialScreen;
import io.github.efkrdnz.blockphone.client.video.VideoStorage;
import io.github.efkrdnz.blocksocial.client.net.VideoClips;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.text.Text;
import net.minecraft.util.Util;
import org.lwjgl.glfw.GLFW;

/**
 * Posting a photo: a caption, and a checklist of the photo's details to share. Details that
 * are private by default (coordinates, seed) start unticked.
 */
public class ComposeScreen extends SocialScreen {
    /** Longest side of the uploaded photo. */
    private static final int UPLOAD_SIDE = 640;
    private static final int UPLOAD_SIDE_SMALL = 400;
    private static final int MAX_UPLOAD_BYTES = 1_400_000;
    private static final int PREVIEW = 54;

    private final FeedScreen feed;
    private final Path photo;
    private final Path video;
    private final JsonObject metadata;
    private final List<PhotoMetadata.Entry> entries;
    private final Set<PhotoMetadata.Field> shared = EnumSet.noneOf(PhotoMetadata.Field.class);
    private PhotoTexture preview;
    private TextFieldWidget caption;
    private String captionText = "";
    private boolean posting;
    private PixelButton postButton;

    public ComposeScreen(FeedScreen feed, Path photo) {
        super(Text.translatable("blockgram.blocksocial.new_post"), feed, FeedScreen.ACCENT);
        this.feed = feed;
        this.video = photo.getFileName().toString().endsWith(".mp4") ? photo : null;
        this.photo = video == null ? photo : VideoStorage.posterFor(video);
        this.metadata = video == null ? PhotoStorage.readMetadata(photo).orElseGet(JsonObject::new) : new JsonObject();
        this.entries = PhotoMetadata.describe(metadata);
        for (PhotoMetadata.Entry entry : entries) {
            if (!entry.field().privateByDefault()) {
                shared.add(entry.field());
            }
        }
        PhotoTextures.load(this.photo, 256, texture -> preview = texture);
    }

    @Override
    protected void init() {
        super.init();
        caption = SocialStyle.field(textRenderer, frame.screenLeft() + 4, appTop() + PREVIEW + 6,
                frame.screenWidth() - 8, 12, Text.translatable("blockgram.blocksocial.caption"));
        caption.setMaxLength(200);
        caption.setPlaceholder(Text.translatable("blockgram.blocksocial.caption"));
        caption.setText(captionText);
        caption.setEditable(!posting);
        caption.setChangedListener(text -> captionText = text);
        addDrawableChild(caption);
        setInitialFocus(caption);
        postButton = new PixelButton(frame.screenLeft() + 4, frame.screenBottom() - 16, frame.screenWidth() - 8, 13);
    }

    @Override
    protected int scrollTop() {
        return appTop() + PREVIEW + 32;
    }

    @Override
    protected int scrollBottom() {
        return frame.screenBottom() - 19;
    }

    @Override
    protected int renderScrolled(DrawContext ctx, int left, int top, int width, int mouseX, int mouseY) {
        int x = left + 4;
        int y = top;
        if (video != null) return 0;
        if (entries.isEmpty()) {
            return drawWrapped(ctx, Text.translatable("blockgram.blocksocial.no_details"), x, y, width - 8, mutedInk());
        }
        for (PhotoMetadata.Entry entry : entries) {
            PhotoMetadata.Field field = entry.field();
            boolean on = shared.contains(field);
            if (visible(y, 10)) {
                SocialIcons.checkbox(ctx, x, y + 1, on, FeedScreen.ACCENT);
                int tx = x + 10;
                if (field.privateByDefault()) {
                    SocialIcons.draw(ctx, SocialIcons.LOCK, tx, y + 2, PhoneAppearance.modern() ? ModernUi.colors().muted() : 0xFFD0B050, 0);
                    tx += 7;
                }
                ctx.drawText(textRenderer, field.label(), tx, y + 1, on ? ink() : mutedInk(), false);
            }
            hit(left, y, width, 10, () -> {
                if (posting) {
                    return;
                }
                if (!shared.remove(field)) {
                    shared.add(field);
                }
            });
            y += 10;
        }
        return y - top + 2;
    }

    @Override
    protected void renderFixed(DrawContext ctx, int mouseX, int mouseY) {
        int left = frame.screenLeft();
        int top = appTop() + 3;
        ctx.fill(left + 4, top, frame.screenRight() - 4, top + PREVIEW, PhoneAppearance.modern() ? ModernUi.colors().tint() : 0xFF0B0B10);
        if (preview != null) {
            PhotoDrawing.drawContained(ctx, preview, left + 4, top, frame.screenWidth() - 8, PREVIEW);
        }
        if (PhoneAppearance.modern()) {
            SocialStyle.corners(ctx, left + 4, top, frame.screenWidth() - 8, PREVIEW, 6, ModernUi.colors().bg());
        }
        ctx.drawText(textRenderer, Text.translatable(video == null ? "blockgram.blocksocial.share_details" : "messages.blocksocial.video.pick"), left + 4, scrollTop() - 11, mutedInk(), false);
        Text label = Text.translatable(posting ? "blockgram.blocksocial.posting" : "blockgram.blocksocial.post");
        postButton.draw(ctx, textRenderer, label, posting ? 0xFF505060 : primary(FeedScreen.ACCENT), mouseX, mouseY);
        hit(postButton.x(), postButton.y(), postButton.width(), postButton.height(), this::post);
        if (status != null) {
            // Errors show above the post button instead of in the list.
            ctx.drawText(textRenderer, status, left + 4, postButton.y() - 10, danger(), false);
        }
    }

    @Override
    protected boolean statusInList() {
        return false;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if ((keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) && caption.isFocused()) {
            post();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    private void post() {
        if (posting || !SocialClient.available()) {
            return;
        }
        posting = true;
        caption.setEditable(false);
        status = null;
        JsonObject details = PhotoMetadata.select(metadata, shared);
        String text = captionText;
        var connection = client.getNetworkHandler();
        JsonObject args = new JsonObject();
        CompletableFuture.supplyAsync(() -> {
            byte[] png = encode(photo);
            if (video == null) return png;
            // One upload per player. Keep the poster and clip together until the server validates both.
            byte[] clip = VideoClips.read(video);
            args.addProperty("posterBytes", png.length);
            return java.nio.ByteBuffer.allocate(png.length + clip.length).put(png).put(clip).array();
        }, Util.getIoWorkerExecutor())
                .thenComposeAsync(media -> {
                    if (connection == null || connection != client.getNetworkHandler() || video != null && !SocialClient.videoPosts()) {
                        throw new SocialException("unavailable");
                    }
                    args.addProperty("upload", SocialClient.upload(media));
                    args.addProperty("caption", text);
                    args.add("details", details);
                    return SocialClient.request("post", args);
                }, client)
                .whenCompleteAsync((json, error) -> {
                    posting = false;
                    caption.setEditable(true);
                    if (error != null) {
                        status = SocialException.describe(error);
                        return;
                    }
                    if (client.currentScreen == this) {
                        feed.onPosted(json.getAsJsonObject("post"));
                        client.setScreen(feed);
                    } else {
                        feed.flagNewPosts();
                    }
                }, client);
    }

    /** The photo as a PNG small enough to send; run it off the render thread. */
    public static byte[] encode(Path photo) {
        try (InputStream in = Files.newInputStream(photo); NativeImage image = NativeImage.read(in)) {
            for (int side : new int[]{UPLOAD_SIDE, UPLOAD_SIDE_SMALL}) {
                try (NativeImage scaled = PhotoStorage.scaleDown(image, side)) {
                    byte[] png = scaled.getBytes();
                    if (png.length <= MAX_UPLOAD_BYTES) {
                        return png;
                    }
                }
            }
        } catch (Exception e) {
            BlockSocial.LOGGER.warn("Could not prepare {} for posting", photo, e);
            throw new SocialException("bad_image");
        }
        throw new SocialException("too_large");
    }

    @Override
    public void removed() {
        PhotoTextures.release(preview);
        preview = null;
    }
}
