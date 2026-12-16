package io.github.efkrdnz.blocksocial.client.blockgram;

import com.google.gson.JsonObject;
import io.github.efkrdnz.blocksocial.client.net.SocialClient;
import io.github.efkrdnz.blocksocial.client.net.SocialException;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;
import org.jetbrains.annotations.Nullable;

/** One post on its own, opened from a profile's grid. */
public class PostScreen extends PostListScreen {
    @Nullable
    private JsonObject post;
    private final Runnable onDelete;

    public PostScreen(Screen parent, long postId, Runnable onDelete) {
        super(Text.translatable("blockgram.blocksocial.post_title"), parent);
        this.onDelete = onDelete;
        if (SocialClient.available()) {
            status = Text.translatable("social.blocksocial.loading");
            JsonObject args = new JsonObject();
            args.addProperty("post", postId);
            SocialClient.request("get_post", args).whenComplete((json, error) -> {
                if (error != null) {
                    status = SocialException.describe(error);
                    return;
                }
                post = json.getAsJsonObject("post");
                status = null;
            });
        }
    }

    @Override
    void onDeleted(long id) {
        onDelete.run();
        close();
    }

    @Override
    protected int renderScrolled(DrawContext ctx, int left, int top, int width, int mouseX, int mouseY) {
        return post == null ? 0 : drawPost(ctx, post, left, top, width, mouseX, mouseY);
    }
}
