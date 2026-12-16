package io.github.efkrdnz.blocksocial.client.blockgram;

import com.google.gson.JsonObject;
import io.github.efkrdnz.blockphone.client.screen.PixelButton;
import io.github.efkrdnz.blocksocial.client.net.SocialClient;
import io.github.efkrdnz.blocksocial.client.net.SocialException;
import io.github.efkrdnz.blocksocial.client.ui.SocialScreen;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.Text;

/** Asks before a post is deleted for everyone. */
public class DeletePostScreen extends SocialScreen {
    private final PostListScreen feed;
    private final JsonObject post;
    private boolean deleting;

    public DeletePostScreen(PostListScreen feed, JsonObject post) {
        super(Text.translatable("blockgram.blocksocial.delete"), feed, FeedScreen.ACCENT);
        this.feed = feed;
        this.post = post;
    }

    @Override
    protected int renderScrolled(DrawContext ctx, int left, int top, int width, int mouseX, int mouseY) {
        int y = top + 20;
        y += drawWrapped(ctx, Text.translatable("blockgram.blocksocial.delete.confirm"), left + 6, y, width - 12, ink()) + 12;
        PixelButton delete = new PixelButton(left + 6, y, width - 12, 14);
        delete.draw(ctx, textRenderer, Text.translatable(deleting ? "social.blocksocial.loading" : "blockgram.blocksocial.delete"),
                0xFFC03A3A, mouseX, mouseY);
        hit(delete.x(), delete.y(), delete.width(), delete.height(), this::delete);
        y += 18;
        PixelButton cancel = new PixelButton(left + 6, y, width - 12, 14);
        cancel.draw(ctx, textRenderer, Text.translatable("gui.cancel"), secondary(), mouseX, mouseY);
        hit(cancel.x(), cancel.y(), cancel.width(), cancel.height(), this::close);
        return y + 18 - top;
    }

    private void delete() {
        if (deleting) {
            return;
        }
        deleting = true;
        long id = post.get("id").getAsLong();
        JsonObject args = new JsonObject();
        args.addProperty("post", id);
        SocialClient.request("delete_post", args).whenComplete((json, error) -> {
            deleting = false;
            if (error != null) {
                status = SocialException.describe(error);
                return;
            }
            feed.onDeleted(id);
            close();
        });
    }
}
