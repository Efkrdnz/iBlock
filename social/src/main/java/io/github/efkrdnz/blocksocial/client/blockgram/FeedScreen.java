package io.github.efkrdnz.blocksocial.client.blockgram;

import io.github.efkrdnz.blockphone.client.api.PhoneAppearance;
import io.github.efkrdnz.blocksocial.client.ui.SocialStyle;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import io.github.efkrdnz.blockphone.client.gallery.GalleryScreen;
import io.github.efkrdnz.blockphone.client.screen.PixelButton;
import io.github.efkrdnz.blocksocial.client.net.SocialClient;
import io.github.efkrdnz.blocksocial.client.net.SocialException;
import io.github.efkrdnz.blocksocial.client.profile.ProfileScreen;
import io.github.efkrdnz.blocksocial.client.ui.SocialIcons;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;

/**
 * The world's Blockgram feed, newest first, in two tabs: everyone's posts, or only those of
 * people you follow (and your own).
 */
public class FeedScreen extends PostListScreen {
    /** Kept for other screens; the same as {@link PostListScreen#ACCENT}. */
    public static final int ACCENT = PostListScreen.ACCENT;
    private static final int TABS = 13;

    /** Remembered between openings. */
    private static boolean lastFollowing;

    private final List<JsonObject> posts = new ArrayList<>();
    private boolean following = lastFollowing;
    private boolean more;
    private boolean loading;
    /** Counts requests, so a slow answer for the other tab is ignored. */
    private int generation;
    /** A new post by someone else arrived while the feed was open. */
    private boolean newPosts;
    private final BiConsumer<String, JsonObject> listener = (type, json) -> {
        if (type.equals("post")) {
            flagNewPosts();
        }
    };

    public FeedScreen(Screen parent) {
        super(Text.translatable("app.blocksocial.blockgram"), parent);
        addTitleButton(SocialIcons.PLUS, this::compose);
        addTitleButton(SocialIcons.PERSON, () -> {
            if (!SocialClient.selfId().isEmpty()) {
                client.setScreen(new ProfileScreen(this, SocialClient.selfId(), client.getSession().getUsername()));
            }
        });
    }

    @Override
    protected void init() {
        super.init();
        if (posts.isEmpty() && !loading) {
            reload();
        }
        SocialClient.addListener(listener);
    }

    @Override
    public void removed() {
        SocialClient.removeListener(listener);
    }

    @Override
    protected int scrollTop() {
        return appTop() + TABS;
    }

    private void reload() {
        posts.clear();
        more = false;
        newPosts = false;
        scroll = 0;
        load(null);
    }

    private void load(Long before) {
        if (!SocialClient.available() || (before != null && loading)) {
            return;
        }
        loading = true;
        int request = ++generation;
        status = Text.translatable("social.blocksocial.loading");
        JsonObject args = new JsonObject();
        args.addProperty("scope", following ? "following" : "all");
        if (before != null) {
            args.addProperty("before", before);
        }
        SocialClient.request("feed", args).whenComplete((json, error) -> {
            if (request != generation) {
                return;
            }
            loading = false;
            if (error != null) {
                status = SocialException.describe(error);
                return;
            }
            for (JsonElement post : json.getAsJsonArray("posts")) {
                posts.add(post.getAsJsonObject());
            }
            more = json.get("more").getAsBoolean();
            status = posts.isEmpty()
                    ? Text.translatable(following ? "blockgram.blocksocial.empty_following" : "blockgram.blocksocial.empty")
                    : null;
        });
    }

    private void compose() {
        if (client == null || !SocialClient.available()) {
            return;
        }
        client.setScreen(GalleryScreen.mediaPicker(this, Text.translatable("blockgram.blocksocial.pick"),
                true, SocialClient.videoPosts(), GalleryScreen.Tab.PHOTOS,
                photo -> client.setScreen(new ComposeScreen(this, photo)), () -> {}));
    }

    /** Inserting the banner above the current post should not move it under the reader. */
    void flagNewPosts() {
        if (!newPosts && scroll > 0) {
            scroll += 12 + PAD;
        }
        newPosts = true;
    }

    /** Called by the compose screen after posting. */
    void onPosted(JsonObject post) {
        posts.add(0, post);
        status = null;
        scroll = 0;
    }

    @Override
    void onDeleted(long id) {
        posts.removeIf(p -> p.get("id").getAsLong() == id);
        if (posts.isEmpty()) {
            status = Text.translatable("blockgram.blocksocial.empty");
        }
    }

    @Override
    protected void renderFixed(DrawContext ctx, int mouseX, int mouseY) {
        if (!SocialClient.available()) {
            return;
        }
        int top = appTop();
        int half = frame.screenWidth() / 2;
        drawTab(ctx, Text.translatable("blockgram.blocksocial.tab.all"), frame.screenLeft(), top, half, !following, mouseX, mouseY);
        drawTab(ctx, Text.translatable("blockgram.blocksocial.tab.following"), frame.screenLeft() + half, top,
                frame.screenWidth() - half, following, mouseX, mouseY);
        hit(frame.screenLeft(), top, half, TABS, () -> switchTab(false));
        hit(frame.screenLeft() + half, top, frame.screenWidth() - half, TABS, () -> switchTab(true));
    }

    private void drawTab(DrawContext ctx, Text label, int x, int y, int w, boolean selected, int mouseX, int mouseY) {
        boolean hover = mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + TABS;
        if (PhoneAppearance.modern()) {
            SocialStyle.segment(ctx, textRenderer, label, x, y, w, selected, hover);
            return;
        }
        ctx.fill(x, y, x + w, y + TABS, selected ? 0xFF262632 : hover ? 0xFF1E1E28 : 0xFF181820);
        if (selected) {
            ctx.fill(x, y + TABS - 2, x + w, y + TABS, ACCENT);
        }
        ctx.drawText(textRenderer, label, x + (w - textRenderer.getWidth(label)) / 2, y + 3, selected ? TEXT : MUTED, false);
    }

    private void switchTab(boolean toFollowing) {
        if (following != toFollowing) {
            following = toFollowing;
            lastFollowing = toFollowing;
            reload();
        }
    }

    @Override
    protected int renderScrolled(DrawContext ctx, int left, int top, int width, int mouseX, int mouseY) {
        int y = top;
        if (newPosts) {
            PixelButton refresh = new PixelButton(left + PAD, y + PAD, width - 2 * PAD, 12);
            refresh.draw(ctx, textRenderer, Text.translatable("blockgram.blocksocial.new_posts"), primary(ACCENT), mouseX, mouseY);
            hit(refresh.x(), refresh.y(), refresh.width(), refresh.height(), this::reload);
            y += 12 + PAD;
        }
        for (JsonObject post : List.copyOf(posts)) {
            y += drawPost(ctx, post, left, y, width, mouseX, mouseY);
        }
        if (more && !loading && !posts.isEmpty()) {
            PixelButton button = new PixelButton(left + PAD, y + PAD, width - 2 * PAD, 12);
            button.draw(ctx, textRenderer, Text.translatable("blockgram.blocksocial.more"), secondary(), mouseX, mouseY);
            long last = posts.get(posts.size() - 1).get("id").getAsLong();
            hit(button.x(), button.y(), button.width(), button.height(), () -> load(last));
            y += 12 + 2 * PAD;
        }
        return y - top;
    }
}
