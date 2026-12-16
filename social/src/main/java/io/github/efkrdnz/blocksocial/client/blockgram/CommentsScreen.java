package io.github.efkrdnz.blocksocial.client.blockgram;

import io.github.efkrdnz.blockphone.client.api.PhoneAppearance;
import io.github.efkrdnz.blockphone.client.screen.ModernUi;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import io.github.efkrdnz.blocksocial.client.net.SocialClient;
import io.github.efkrdnz.blocksocial.client.profile.ProfileScreen;
import io.github.efkrdnz.blocksocial.client.net.SocialException;
import io.github.efkrdnz.blocksocial.client.ui.InputBar;
import io.github.efkrdnz.blocksocial.client.ui.SocialScreen;
import io.github.efkrdnz.blocksocial.client.ui.SocialTime;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import org.lwjgl.glfw.GLFW;

/** A post's comments, oldest first, with a field to add one. */
public class CommentsScreen extends SocialScreen {
    private final JsonObject post;
    private final List<JsonObject> comments = new ArrayList<>();
    private InputBar input;
    private String draft = "";
    private boolean sending;

    public CommentsScreen(Screen parent, JsonObject post) {
        super(Text.translatable("blockgram.blocksocial.comments"), parent, FeedScreen.ACCENT);
        this.post = post;
        load();
    }

    private void load() {
        if (!SocialClient.available()) {
            return;
        }
        status = Text.translatable("social.blocksocial.loading");
        JsonObject args = new JsonObject();
        args.addProperty("post", post.get("id").getAsLong());
        SocialClient.request("comments", args).whenComplete((json, error) -> {
            if (error != null) {
                status = SocialException.describe(error);
                return;
            }
            comments.clear();
            for (JsonElement comment : json.getAsJsonArray("comments")) {
                comments.add(comment.getAsJsonObject());
            }
            post.addProperty("comments", comments.size());
            status = comments.isEmpty() ? Text.translatable("blockgram.blocksocial.no_comments") : null;
            scrollToBottom();
        });
    }

    @Override
    protected void init() {
        super.init();
        input = new InputBar(textRenderer, frame.screenLeft(), frame.screenRight(), frame.screenBottom(), 200,
                Text.translatable("blockgram.blocksocial.add_comment"));
        input.field.setText(draft);
        input.field.setChangedListener(text -> draft = text);
        addDrawableChild(input.field);
        setInitialFocus(input.field);
    }

    @Override
    protected int scrollBottom() {
        return frame.screenBottom() - InputBar.HEIGHT;
    }

    @Override
    protected int renderScrolled(DrawContext ctx, int left, int top, int width, int mouseX, int mouseY) {
        int x = left + 4;
        int inner = width - 8;
        int y = top + 3;
        String caption = post.get("caption").getAsString();
        if (!caption.isEmpty()) {
            if (visible(y, 9)) {
                ctx.drawText(textRenderer, Text.literal(post.get("name").getAsString()).formatted(Formatting.BOLD), x, y, ink(), false);
            }
            y += 10;
            y += drawLinked(ctx, caption, x, y, inner, PhoneAppearance.modern() ? ModernUi.colors().ink() : 0xFFD8D8E0) + 3;
            ctx.fill(left, y, left + width, y + 1, PhoneAppearance.modern() ? ModernUi.colors().line() : 0x20FFFFFF);
            y += 4;
        }
        for (JsonObject comment : comments) {
            Text age = SocialTime.ago(comment.get("time").getAsLong());
            Text name = Text.literal(comment.get("name").getAsString()).formatted(Formatting.BOLD);
            if (visible(y, 9)) {
                ctx.drawText(textRenderer, name, x, y, ink(), false);
                ctx.drawText(textRenderer, age, x + inner - textRenderer.getWidth(age), y, mutedInk(), false);
            }
            String author = comment.get("author").getAsString();
            String authorName = comment.get("name").getAsString();
            hit(x, y - 1, textRenderer.getWidth(name) + 2, 10, () -> client.setScreen(new ProfileScreen(this, author, authorName)));
            y += 10;
            y += drawLinked(ctx, comment.get("text").getAsString(), x, y, inner, PhoneAppearance.modern() ? ModernUi.colors().ink() : 0xFFD8D8E0) + 4;
        }
        return y - top;
    }

    @Override
    protected void renderFixed(DrawContext ctx, int mouseX, int mouseY) {
        if (!SocialClient.available()) {
            return;
        }
        input.draw(ctx, textRenderer, frame.screenLeft(), frame.screenRight(), frame.screenBottom(), FeedScreen.ACCENT,
                mouseX, mouseY, sending);
        if (!sending) {
            hit(input.send.x(), input.send.y(), input.send.width(), input.send.height(), this::send);
        }
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if ((keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) && input.field.isFocused()) {
            send();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    private void send() {
        String submitted = draft;
        String text = submitted.trim();
        if (sending || text.isEmpty()) {
            return;
        }
        sending = true;
        status = null;
        JsonObject args = new JsonObject();
        args.addProperty("post", post.get("id").getAsLong());
        args.addProperty("text", text);
        SocialClient.request("comment", args).whenComplete((json, error) -> {
            sending = false;
            if (error != null) {
                status = SocialException.describe(error);
                return;
            }
            comments.add(json.getAsJsonObject("comment"));
            post.addProperty("comments", comments.size());
            status = null;
            if (draft.equals(submitted)) {
                input.field.setText("");
            }
            scrollToBottom();
        });
    }
}
