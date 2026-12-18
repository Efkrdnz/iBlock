package io.github.efkrdnz.blocksocial.client.profile;

import io.github.efkrdnz.blockphone.client.api.PhoneAppearance;
import io.github.efkrdnz.blockphone.client.screen.ModernUi;
import io.github.efkrdnz.blocksocial.client.ui.SocialStyle;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import io.github.efkrdnz.blocksocial.client.ui.SocialIcons;
import io.github.efkrdnz.blockphone.client.photo.PhotoDrawing;
import io.github.efkrdnz.blockphone.client.photo.PhotoTexture;
import io.github.efkrdnz.blockphone.client.screen.PhoneText;
import io.github.efkrdnz.blockphone.client.screen.PixelButton;
import io.github.efkrdnz.blocksocial.client.blockgram.PostListScreen;
import io.github.efkrdnz.blocksocial.client.blockgram.PostScreen;
import io.github.efkrdnz.blocksocial.client.messages.ChatScreen;
import io.github.efkrdnz.blocksocial.client.net.SocialClient;
import io.github.efkrdnz.blocksocial.client.net.SocialException;
import io.github.efkrdnz.blocksocial.client.net.SocialImages;
import io.github.efkrdnz.blocksocial.client.ui.PlayerFaces;
import io.github.efkrdnz.blocksocial.client.ui.SocialScreen;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import org.jetbrains.annotations.Nullable;

/** A player's Blockgram profile: face, bio, counts, follow and message buttons, and their posts. */
public class ProfileScreen extends SocialScreen {
    private static final int COLUMNS = 3;
    private static final int GAP = 2;
    private static final int FACE = 24;

    private final String playerId;
    private final String playerName;
    @Nullable
    private JsonObject profile;
    private final List<JsonObject> posts = new ArrayList<>();
    private boolean more;
    private boolean busy;
    private int generation;

    public ProfileScreen(Screen parent, String playerId, String playerName) {
        super(Text.literal(playerName), parent, PostListScreen.ACCENT);
        this.playerId = playerId;
        this.playerName = playerName;
    }

    @Override
    protected void init() {
        super.init();
        // Also runs when coming back from a post, the bio editor or a chat, so counts stay fresh.
        load(null);
    }

    private void load(@Nullable Long before) {
        if (!SocialClient.available()) {
            return;
        }
        int request = ++generation;
        if (profile == null) {
            status = Text.translatable("social.blocksocial.loading");
        }
        JsonObject args = new JsonObject();
        args.addProperty("id", playerId);
        if (before != null) {
            args.addProperty("before", before);
        }
        SocialClient.request("profile", args).whenComplete((json, error) -> {
            if (request != generation) {
                return;
            }
            if (error != null) {
                status = SocialException.describe(error);
                return;
            }
            profile = json;
            if (before == null) {
                posts.clear();
            }
            for (JsonElement post : json.getAsJsonArray("posts")) {
                posts.add(post.getAsJsonObject());
            }
            more = json.get("more").getAsBoolean();
            status = null;
        });
    }

    @Override
    protected int renderScrolled(DrawContext ctx, int left, int top, int width, int mouseX, int mouseY) {
        if (profile == null) {
            return 0;
        }
        int x = left + 4;
        int inner = width - 8;
        int y = top + 4;
        boolean self = profile.get("self").getAsBoolean();

        // Face, name, and the small "follows you" / online lines beside it.
        boolean modern = PhoneAppearance.modern();
        if (modern) {
            ModernUi.round(ctx, x - 2, y - 2, inner + 4, FACE + 7, 7, ModernUi.colors().card());
        }
        PlayerFaces.draw(ctx, playerId, x + 1, y + 1, FACE, ModernUi.colors().card());
        int tx = x + FACE + 6;
        ctx.drawText(textRenderer, Text.literal(profile.get("name").getAsString()).formatted(Formatting.BOLD), tx, y + 2, ink(), false);
        boolean online = profile.get("online").getAsBoolean();
        ctx.fill(tx, y + 14, tx + 3, y + 17, online ? 0xFF50D070 : 0xFF606070);
        ctx.drawText(textRenderer, Text.translatable(online ? "profile.blocksocial.online" : "profile.blocksocial.offline"),
                tx + 5, y + 12, mutedInk(), false);
        if (profile.get("followsYou").getAsBoolean()) {
            ctx.drawText(textRenderer, Text.translatable("profile.blocksocial.follows_you"), tx, y + 21, accentInk(0xFFD890C0), false);
        }
        y += FACE + 8;

        String bio = profile.get("bio").getAsString();
        if (!bio.isEmpty()) {
            y += drawWrapped(ctx, Text.literal(bio), x, y, inner, modern ? ModernUi.colors().ink() : 0xFFD8D8E0) + 4;
        } else if (self) {
            y += drawWrapped(ctx, Text.translatable("profile.blocksocial.no_bio_self"), x, y, inner, mutedInk()) + 4;
        }

        // Posts, followers, following.
        int third = inner / 3;
        drawCount(ctx, profile.get("postCount").getAsInt(), "profile.blocksocial.posts", x, y, third);
        drawCount(ctx, profile.get("followers").getAsInt(), "profile.blocksocial.followers", x + third, y, third);
        drawCount(ctx, profile.get("following").getAsInt(), "profile.blocksocial.following", x + 2 * third, y, inner - 2 * third);
        hit(x + third, y, third, 20, () -> client.setScreen(new FollowListScreen(this, playerId, playerName, true)));
        hit(x + 2 * third, y, inner - 2 * third, 20, () -> client.setScreen(new FollowListScreen(this, playerId, playerName, false)));
        y += 24;

        // Buttons.
        if (self) {
            PixelButton edit = new PixelButton(x, y, inner, 13);
            edit.draw(ctx, textRenderer, Text.translatable("profile.blocksocial.edit_bio"), secondary(), mouseX, mouseY);
            hit(edit.x(), edit.y(), edit.width(), edit.height(), () -> client.setScreen(new EditBioScreen(this, bio)));
        } else {
            boolean following = profile.get("isFollowing").getAsBoolean();
            int half = (inner - 3) / 2;
            PixelButton follow = new PixelButton(x, y, half, 13);
            follow.draw(ctx, textRenderer, Text.translatable(following ? "profile.blocksocial.unfollow" : "profile.blocksocial.follow"),
                    following ? secondary() : primary(PostListScreen.ACCENT), mouseX, mouseY);
            hit(follow.x(), follow.y(), follow.width(), follow.height(), () -> follow(!following));
            PixelButton message = new PixelButton(x + half + 3, y, inner - half - 3, 13);
            message.draw(ctx, textRenderer, Text.translatable("profile.blocksocial.message"), secondary(), mouseX, mouseY);
            hit(message.x(), message.y(), message.width(), message.height(),
                    () -> client.setScreen(new ChatScreen(this, playerId, profile.get("name").getAsString())));
        }
        y += 18;
        ctx.fill(left, y, left + width, y + 1, modern ? ModernUi.colors().line() : 0x20FFFFFF);
        y += 3;

        // Grid of posts.
        if (posts.isEmpty()) {
            y += 8;
            Text none = Text.translatable(self ? "profile.blocksocial.no_posts_self" : "profile.blocksocial.no_posts");
            y += drawWrapped(ctx, none, x, y, inner, mutedInk());
            return y - top + 8;
        }
        int cell = (width - 6 - (COLUMNS - 1) * GAP) / COLUMNS;
        for (int i = 0; i < posts.size(); i++) {
            JsonObject post = posts.get(i);
            int cx = left + 3 + (i % COLUMNS) * (cell + GAP);
            int cy = y + (i / COLUMNS) * (cell + GAP);
            if (visible(cy, cell)) {
                ctx.fill(cx, cy, cx + cell, cy + cell, modern ? ModernUi.colors().line() : 0xFF0B0B10);
                PhotoTexture photo = SocialImages.get(post.get("image").getAsString());
                if (photo != null) {
                    PhotoDrawing.drawCovered(ctx, photo, cx, cy, cell, cell);
                }
                if (post.has("video")) {
                    ctx.fill(cx + 2, cy + 2, cx + 14, cy + 13, 0xBB111111);
                    SocialIcons.draw(ctx, SocialIcons.VIDEO, cx + 4, cy + 4, 0xFFFFFFFF, 0);
                }
                if (mouseX >= cx && mouseX < cx + cell && mouseY >= cy && mouseY < cy + cell) {
                    ctx.fill(cx, cy, cx + cell, cy + cell, 0x30FFFFFF);
                }
                if (modern) {
                    SocialStyle.corners(ctx, cx, cy, cell, cell, 4, ModernUi.colors().bg());
                }
            }
            long id = post.get("id").getAsLong();
            hit(cx, cy, cell, cell, () -> client.setScreen(new PostScreen(this, id, () -> load(null))));
        }
        y += ((posts.size() + COLUMNS - 1) / COLUMNS) * (cell + GAP) + 2;
        if (more) {
            PixelButton button = new PixelButton(x, y, inner, 12);
            button.draw(ctx, textRenderer, Text.translatable("blockgram.blocksocial.more"), secondary(), mouseX, mouseY);
            long last = posts.get(posts.size() - 1).get("id").getAsLong();
            hit(button.x(), button.y(), button.width(), button.height(), () -> load(last));
            y += 16;
        }
        return y - top;
    }

    private void drawCount(DrawContext ctx, int count, String key, int x, int y, int w) {
        if (PhoneAppearance.modern()) {
            ModernUi.round(ctx, x, y - 2, w - 1, 22, 5, ModernUi.colors().card());
        }
        String number = String.valueOf(count);
        Text label = Text.translatable(key);
        ctx.drawText(textRenderer, Text.literal(number).formatted(Formatting.BOLD),
                x + (w - textRenderer.getWidth(Text.literal(number).formatted(Formatting.BOLD))) / 2, y, ink(), false);
        // Labels such as "followers" are wider than a third of the phone: shrink them to fit.
        PhoneText.drawCenteredFitted(ctx, textRenderer, label, x + w / 2, y + 10, w - 3, mutedInk(), false);
    }

    private void follow(boolean follow) {
        if (busy || profile == null) {
            return;
        }
        busy = true;
        JsonObject args = new JsonObject();
        args.addProperty("id", playerId);
        args.addProperty("follow", follow);
        SocialClient.request("follow", args).whenComplete((json, error) -> {
            busy = false;
            if (error != null) {
                status = SocialException.describe(error);
                return;
            }
            profile.addProperty("isFollowing", json.get("isFollowing").getAsBoolean());
            profile.addProperty("followers", json.get("followers").getAsInt());
        });
    }
}
