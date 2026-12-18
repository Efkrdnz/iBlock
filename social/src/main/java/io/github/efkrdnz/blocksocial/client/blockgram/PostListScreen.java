package io.github.efkrdnz.blocksocial.client.blockgram;

import io.github.efkrdnz.blockphone.client.api.PhoneAppearance;
import io.github.efkrdnz.blockphone.client.screen.ModernUi;
import io.github.efkrdnz.blockphone.client.screen.PhoneText;
import io.github.efkrdnz.blocksocial.client.ui.SocialStyle;
import com.google.gson.JsonObject;
import io.github.efkrdnz.blockphone.client.photo.PhotoDrawing;
import io.github.efkrdnz.blockphone.client.photo.PhotoTexture;
import io.github.efkrdnz.blocksocial.client.net.SocialClient;
import io.github.efkrdnz.blocksocial.client.net.SocialImages;
import io.github.efkrdnz.blocksocial.client.profile.ProfileScreen;
import io.github.efkrdnz.blocksocial.client.ui.PlayerFaces;
import io.github.efkrdnz.blocksocial.client.ui.LinkText;
import java.util.List;
import io.github.efkrdnz.blockphone.client.gallery.VideoViewerScreen;
import io.github.efkrdnz.blockphone.client.handheld.HandheldPhone;
import io.github.efkrdnz.blockphone.client.screen.PhoneScreen;
import io.github.efkrdnz.blocksocial.client.net.VideoClips;
import io.github.efkrdnz.blocksocial.client.net.SocialException;
import io.github.efkrdnz.blocksocial.client.ui.SocialIcons;
import io.github.efkrdnz.blocksocial.client.ui.SocialScreen;
import io.github.efkrdnz.blocksocial.client.ui.SocialTime;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

/** A screen that shows Blockgram post cards: the feed, or a single post opened from a profile. */
public abstract class PostListScreen extends SocialScreen {
    public static final int ACCENT = 0xFFB0508A;
    protected static final int PAD = 3;
    private static final int HEART_RED = 0xFFE0405A;

    private String waitingVideo;

    private void playVideo(JsonObject post) {
        if (waitingVideo != null || !displayedOnPhone()) return;
        waitingVideo = post.get("video").getAsString();
        var connection = client.getNetworkHandler();
        VideoClips.downloadPost(post).whenCompleteAsync((file, error) -> {
            waitingVideo = null;
            if (!displayedOnPhone() || connection != client.getNetworkHandler()) {
                if (file != null) VideoViewerScreen.discardMessageFile(file);
                return;
            }
            if (error != null) {
                status = SocialException.describe(error);
                return;
            }
            Screen viewer = VideoViewerScreen.message(this, file);
            if (client.currentScreen == null && viewer instanceof PhoneScreen phone) {
                HandheldPhone.showScreen(phone);
            } else {
                client.setScreen(viewer);
            }
        }, client);
    }

    protected PostListScreen(Text title, Screen parent) {
        super(title, parent, ACCENT);
    }

    /** Called after a post shown here was deleted. */
    abstract void onDeleted(long id);

    /** Draws one post card and returns its height. */
    protected int drawPost(DrawContext ctx, JsonObject post, int left, int top, int width, int mouseX, int mouseY) {
        int x = left + PAD;
        int inner = width - 2 * PAD;
        int y = top + PAD;

        int w = Math.max(1, post.get("w").getAsInt());
        int h = Math.max(1, post.get("h").getAsInt());
        int photoHeight = Math.max(inner / 2, Math.min(inner * 5 / 4, inner * h / w));
        String caption = post.get("caption").getAsString();
        List<LinkText.Line> lines = caption.isEmpty() ? List.of() : LinkText.wrap(textRenderer, caption, inner);
        boolean modern = PhoneAppearance.modern();
        if (modern) {
            int captionHeight = caption.isEmpty() ? 0 : lines.size() * 9 + 1;
            int cardHeight = PAD * 2 + 12 + photoHeight + 3 + 11 + captionHeight;
            if (!visible(top, cardHeight + 1)) {
                return cardHeight + 1;
            }
            ModernUi.round(ctx, left + 1, top + 1, width - 2, cardHeight - 1, 6, ModernUi.colors().card());
        }

        // Header: face, author (opens their profile) and age.
        String author = post.get("author").getAsString();
        String name = post.get("name").getAsString();
        if (visible(y, 9)) {
            PlayerFaces.draw(ctx, author, x, y, 8, ModernUi.colors().card());
        }
        Text age = SocialTime.ago(post.get("time").getAsLong());
        Text authorLabel = Text.literal(name).formatted(Formatting.BOLD);
        int ageX = x + inner - textRenderer.getWidth(age);
        if (modern) {
            String shown = PhoneText.fit(textRenderer, name, ageX - x - 14);
            ctx.drawText(textRenderer, shown, x + 11, y, ModernUi.colors().ink(), false);
        } else {
            ctx.drawText(textRenderer, authorLabel, x + 11, y, TEXT, false);
        }
        ctx.drawText(textRenderer, age, ageX, y, mutedInk(), false);
        hit(x, y - 1, modern ? ageX - x : 12 + textRenderer.getWidth(authorLabel), 10,
                () -> client.setScreen(new ProfileScreen(this, author, name)));
        y += 12;

        // Photo, at its own shape within limits.
        if (visible(y, photoHeight)) {
            ctx.fill(x, y, x + inner, y + photoHeight, modern ? ModernUi.colors().tint() : 0xFF0B0B10);
            String imageId = post.get("image").getAsString();
            PhotoTexture photo = SocialImages.get(imageId);
            if (photo != null) {
                PhotoDrawing.drawCovered(ctx, photo, x, y, inner, photoHeight);
            } else {
                Text label = Text.translatable(SocialImages.isFailed(imageId) ? "blockgram.blocksocial.photo_failed" : "social.blocksocial.loading");
                ctx.drawText(textRenderer, label, x + (inner - textRenderer.getWidth(label)) / 2, y + photoHeight / 2 - 4, mutedInk(), false);
            }
            if (post.has("video")) {
                boolean loading = post.get("video").getAsString().equals(waitingVideo);
                Text label = Text.translatable(loading ? "social.blocksocial.loading" : "messages.blocksocial.video.play");
                int mid = y + photoHeight / 2;
                int half = textRenderer.getWidth(label) / 2 + 5;
                ctx.fill(x + inner / 2 - half, mid - 7, x + inner / 2 + half, mid + 7, 0xCC111111);
                ctx.drawCenteredTextWithShadow(textRenderer, label, x + inner / 2, mid - 4, 0xFFFFFFFF);
            }
            if (modern) {
                SocialStyle.corners(ctx, x, y, inner, photoHeight, 4, ModernUi.colors().card());
            }
        }
        hit(x, y, inner, photoHeight, () -> {
            if (post.has("video")) {
                playVideo(post);
                return;
            }
            // A tap on the photo likes it, as on other photo apps; it never un-likes.
            if (!post.get("liked").getAsBoolean()) {
                toggleLike(post);
            }
        });
        y += photoHeight + 3;

        // Actions: like, comments, shared details, delete.
        boolean liked = post.get("liked").getAsBoolean();
        SocialIcons.draw(ctx, liked ? SocialIcons.HEART : SocialIcons.HEART_EMPTY, x, y + 1, modern ? (liked ? HEART_RED : ModernUi.colors().ink()) : (liked ? 0xFF000000 : 0xFFE8E8F0), HEART_RED);
        String likes = String.valueOf(post.get("likes").getAsInt());
        ctx.drawText(textRenderer, likes, x + 9, y + 1, ink(), false);
        hit(x - 1, y - 1, 10 + textRenderer.getWidth(likes) + 2, 10, () -> toggleLike(post));

        int cx = x + 16 + textRenderer.getWidth(likes);
        SocialIcons.draw(ctx, SocialIcons.BUBBLE, cx, y + 1, accentInk(0xFFE8E8F0), 0);
        String comments = String.valueOf(post.get("comments").getAsInt());
        ctx.drawText(textRenderer, comments, cx + 9, y + 1, ink(), false);
        hit(cx - 1, y - 1, 10 + textRenderer.getWidth(comments) + 2, 10,
                () -> client.setScreen(new CommentsScreen(this, post)));

        int rx = x + inner - 7;
        if (post.get("canDelete").getAsBoolean()) {
            SocialIcons.draw(ctx, SocialIcons.TRASH, rx, y + 1, modern ? ModernUi.colors().muted() : 0xFFB0B0C0, 0);
            hit(rx - 2, y - 1, 11, 10, () -> client.setScreen(new DeletePostScreen(this, post)));
            rx -= 11;
        }
        JsonObject details = post.getAsJsonObject("details");
        if (details != null && details.size() > 0) {
            SocialIcons.draw(ctx, SocialIcons.INFO, rx, y + 1, modern ? ModernUi.colors().muted() : 0xFFB0B0C0, 0);
            hit(rx - 2, y - 1, 11, 10, () -> client.setScreen(new SharedDetailsScreen(this, post)));
        }
        y += 11;

        // Caption.
        if (!caption.isEmpty()) {
            y += drawLinked(ctx, caption, x, y, lines, modern ? ModernUi.colors().ink() : 0xFFD8D8E0) + 1;
        }
        y += PAD;
        if (!modern) {
            ctx.fill(left, y, left + width, y + 1, 0x20FFFFFF);
        }
        return y + 1 - top;
    }

    protected void toggleLike(JsonObject post) {
        boolean liked = !post.get("liked").getAsBoolean();
        int before = post.get("likes").getAsInt();
        // Show it at once; the server's answer corrects it if needed.
        post.addProperty("liked", liked);
        post.addProperty("likes", Math.max(0, before + (liked ? 1 : -1)));
        JsonObject args = new JsonObject();
        args.addProperty("post", post.get("id").getAsLong());
        args.addProperty("liked", liked);
        SocialClient.request("like", args).whenComplete((json, error) -> {
            if (error != null) {
                post.addProperty("liked", !liked);
                post.addProperty("likes", before);
                return;
            }
            post.addProperty("liked", json.get("liked").getAsBoolean());
            post.addProperty("likes", json.get("likes").getAsInt());
        });
    }
}
