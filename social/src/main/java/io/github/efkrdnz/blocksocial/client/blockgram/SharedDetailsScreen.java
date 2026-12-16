package io.github.efkrdnz.blocksocial.client.blockgram;

import com.google.gson.JsonObject;
import io.github.efkrdnz.blockphone.client.photo.PhotoMetadata;
import io.github.efkrdnz.blocksocial.client.ui.SocialScreen;
import java.util.List;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;

/** The photo details a poster chose to share with their post. */
public class SharedDetailsScreen extends SocialScreen {
    private final List<PhotoMetadata.Entry> entries;

    public SharedDetailsScreen(Screen parent, JsonObject post) {
        super(Text.translatable("blockgram.blocksocial.details"), parent, FeedScreen.ACCENT);
        JsonObject details = post.getAsJsonObject("details");
        this.entries = PhotoMetadata.describe(details != null ? details : new JsonObject());
    }

    @Override
    protected int renderScrolled(DrawContext ctx, int left, int top, int width, int mouseX, int mouseY) {
        int x = left + 4;
        int inner = width - 10;
        int y = top + 3;
        for (PhotoMetadata.Entry entry : entries) {
            if (visible(y, 9)) {
                ctx.drawText(textRenderer, entry.field().label(), x, y, mutedInk(), false);
            }
            y += 10;
            y += drawWrapped(ctx, entry.value(), x, y, inner, ink()) + 4;
        }
        return y - top;
    }
}
