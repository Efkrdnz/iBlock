package io.github.efkrdnz.blocksocial.client.messages;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import io.github.efkrdnz.blockphone.client.screen.PhoneBadge;
import io.github.efkrdnz.blockphone.client.screen.ModernUi;
import io.github.efkrdnz.blockphone.client.screen.PhoneText;
import io.github.efkrdnz.blocksocial.client.ui.PlayerFaces;
import io.github.efkrdnz.blocksocial.client.ui.SocialStyle;
import io.github.efkrdnz.blocksocial.client.ui.SkySocialGlyphs;
import io.github.efkrdnz.blocksocial.client.api.MessageContacts;
import io.github.efkrdnz.blocksocial.client.net.SocialClient;
import io.github.efkrdnz.blocksocial.client.net.SocialException;
import io.github.efkrdnz.blocksocial.client.ui.SocialIcons;
import io.github.efkrdnz.blocksocial.client.ui.SocialScreen;
import io.github.efkrdnz.blocksocial.client.ui.SocialTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.BiConsumer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import org.jetbrains.annotations.Nullable;

/**
 * Direct messages: one row per conversation, newest first. Players of this world, and contacts
 * other mods add through {@link MessageContacts} (MaidLink's maids).
 */
public class MessagesScreen extends SocialScreen {
    public static final int ACCENT = 0xFF3E9A5C;
    private static final int ROW = 24;
    private static final int SKY_ROW = 34;

    /** One row of the list, whoever it's with. */
    record Row(@Nullable String playerId, String name, @Nullable Text tag, int tagColor, String preview, boolean mine, long time, int unread,
               boolean online, Runnable open) {
    }

    private final List<JsonObject> conversations = new ArrayList<>();
    private boolean loaded;
    private final BiConsumer<String, JsonObject> listener = (type, json) -> {
        if (type.equals("message")) {
            load();
        }
    };

    public MessagesScreen(Screen parent) {
        super(Text.translatable("app.blocksocial.messages"), parent, ACCENT);
        addTitleButton(SocialIcons.PLUS, () -> client.setScreen(new PlayerPickerScreen(this)));
    }

    @Override
    protected void init() {
        super.init();
        SocialClient.addListener(listener);
        for (MessageContacts.Source source : MessageContacts.sources()) {
            source.refresh(() -> {
            });
        }
        load();
    }

    @Override
    public void removed() {
        SocialClient.removeListener(listener);
    }

    private void load() {
        if (!SocialClient.available()) {
            return;
        }
        if (conversations.isEmpty()) {
            status = Text.translatable("social.blocksocial.loading");
        }
        SocialClient.request("conversations", new JsonObject()).whenComplete((json, error) -> {
            if (error != null) {
                status = SocialException.describe(error);
                return;
            }
            SocialClient.updateUnread(json);
            conversations.clear();
            for (JsonElement entry : json.getAsJsonArray("conversations")) {
                conversations.add(entry.getAsJsonObject());
            }
            loaded = true;
            status = null;
        });
    }

    private List<Row> rows() {
        List<Row> rows = new ArrayList<>();
        for (JsonObject conversation : conversations) {
            String peer = conversation.get("peer").getAsString();
            String name = conversation.get("name").getAsString();
            JsonObject last = conversation.getAsJsonObject("last");
            rows.add(new Row(peer, name, null, 0, io.github.efkrdnz.blocksocial.client.voice.VoiceText.preview(last),
                    last.get("from").getAsString().equals(SocialClient.selfId()), last.get("time").getAsLong(),
                    conversation.get("unread").getAsInt(), conversation.get("online").getAsBoolean(),
                    () -> client.setScreen(new ChatScreen(this, peer, name))));
        }
        for (MessageContacts.Source source : MessageContacts.sources()) {
            for (MessageContacts.Contact contact : source.conversations()) {
                rows.add(new Row(null, contact.name(), contact.tag(), contact.tagColor(), contact.preview(), contact.previewMine(),
                        contact.time(), contact.unread(), contact.online(),
                        () -> client.setScreen(source.open(this, contact))));
            }
        }
        rows.sort(Comparator.comparingLong(Row::time).reversed());
        return rows;
    }

    protected boolean modernInbox() {
        return false;
    }

    @Override
    protected int scrollTop() {
        return modernInbox() ? frame.contentTop() + 25 : super.scrollTop();
    }

    @Override
    protected int titleRightInset() {
        return modernInbox() ? frame.screenWidth() : super.titleRightInset();
    }

    @Override
    protected void renderHeader(DrawContext ctx, int mouseX, int mouseY) {
        if (!modernInbox()) {
            super.renderHeader(ctx, mouseX, mouseY);
            return;
        }
        int x = frame.screenLeft(), y = frame.contentTop(), right = frame.screenRight();
        var colors = ModernUi.colors();
        ctx.fill(x, y, right, frame.screenBottom(), ModernUi.dark() ? colors.bg() : colors.card());
        Text heading = title;
        float scale = Math.min(1.55F, (frame.screenWidth() - 36F) / Math.max(1, textRenderer.getWidth(heading)));
        ctx.getMatrices().push();
        ctx.getMatrices().translate(x + 7, y + 6, 0);
        ctx.getMatrices().scale(scale, scale, 1);
        ctx.drawText(textRenderer, heading, 0, 0, colors.ink(), false);
        ctx.getMatrices().pop();
        if (mouseX >= right - 25 && mouseX < right - 3 && mouseY >= y && mouseY < scrollTop()) {
            ModernUi.round(ctx, right - 24, y + 2, 20, 20, 10, colors.hover());
        }
        SkySocialGlyphs.COMPOSE.draw(ctx, right - 21, y + 5, 14, colors.blue());
        hit(right - 25, y, 22, 24, () -> client.setScreen(new PlayerPickerScreen(this)));
        ctx.fill(x + 7, scrollTop() - 1, right, scrollTop(), colors.line());
    }

    @Override
    protected int renderScrolled(DrawContext ctx, int left, int top, int width, int mouseX, int mouseY) {
        boolean modern = modernInbox();
        int h = modern ? SKY_ROW : ROW;
        int y = top;
        List<Row> rows = rows();
        for (Row row : rows) {
            if (visible(y, h)) {
                if (modern) {
                    drawConversation(ctx, row, left, y, width, mouseX, mouseY);
                } else {
                    drawRow(ctx, row, left, y, width, mouseX, mouseY);
                }
                hit(left, y, width, h, row.open());
            }
            y += h;
        }
        if (rows.isEmpty() && loaded && status == null) {
            drawCentered(ctx, Text.translatable("messages.blocksocial.empty"), y + 12);
            y += 40;
        }
        return y - top;
    }

    private void drawConversation(DrawContext ctx, Row row, int x, int y, int w, int mouseX, int mouseY) {
        boolean hover = mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + SKY_ROW && mouseY >= scrollTop();
        var colors = ModernUi.colors();
        int bg = hover ? colors.tint() : ModernUi.dark() ? colors.bg() : colors.card();
        if (hover) ctx.fill(x, y, x + w, y + SKY_ROW, bg);
        if (row.unread() > 0) ModernUi.round(ctx, x + 2, y + 14, 5, 5, 3, 0xFF087DFC);
        int avatar = x + 9;
        if (row.playerId() != null) {
            PlayerFaces.draw(ctx, row.playerId(), avatar, y + 6, 22, bg);
        } else {
            ModernUi.round(ctx, avatar, y + 6, 22, 22, 11, ModernUi.dark() ? 0xFF47506E : 0xFF798BAB);
            String letter = row.name().isBlank() ? "?" : row.name().substring(0, row.name().offsetByCodePoints(0, 1));
            ctx.drawText(textRenderer, letter, avatar + 11 - textRenderer.getWidth(letter) / 2, y + 13, TEXT, false);
        }
        if (row.online()) {
            ModernUi.round(ctx, avatar + 15, y + 20, 8, 8, 4, bg);
            ModernUi.round(ctx, avatar + 16, y + 21, 6, 6, 3, SocialStyle.successInk());
        }
        int tx = x + 36, right = x + w - 5;
        SkySocialGlyphs.NEXT.draw(ctx, right - 6, y + 5, 7, colors.muted());
        Text age = SocialTime.ago(row.time());
        int ageX = right - 9 - Math.round(textRenderer.getWidth(age) * 0.8F);
        ctx.getMatrices().push();
        ctx.getMatrices().translate(ageX, y + 5, 0);
        ctx.getMatrices().scale(0.8F, 0.8F, 1);
        ctx.drawText(textRenderer, age, 0, 0, colors.muted(), false);
        ctx.getMatrices().pop();
        int tag = row.tag() == null ? 0 : Math.round(textRenderer.getWidth(row.tag()) * 0.75F) + 7;
        int room = ageX - tx - 4 - tag;
        Text name = Text.literal(row.name());
        if (textRenderer.getWidth(name) > room) name = Text.literal(PhoneText.fit(textRenderer, row.name(), room));
        ctx.drawText(textRenderer, name, tx, y + 4, colors.ink(), false);
        if (row.tag() != null) drawTag(ctx, row.tag(), row.tagColor(), tx + textRenderer.getWidth(name) + 3, y + 3);
        String preview = row.preview().replace('\n', ' ');
        ctx.getMatrices().push();
        ctx.getMatrices().translate(tx, y + 15, 0);
        ctx.getMatrices().scale(0.85F, 0.85F, 1);
        int available = (int) ((right - tx) / 0.85F);
        String first = textRenderer.trimToWidth(preview, available);
        if (first.length() < preview.length() && preview.charAt(first.length()) != ' ') {
            int space = first.lastIndexOf(' ');
            if (space > first.length() / 2) first = first.substring(0, space);
        }
        ctx.drawText(textRenderer, first, 0, 0, colors.muted(), false);
        if (first.length() < preview.length()) {
            String rest = preview.substring(first.length()).stripLeading();
            ctx.drawText(textRenderer, PhoneText.fit(textRenderer, rest, available), 0, 10, colors.muted(), false);
        }
        ctx.getMatrices().pop();
        ctx.fill(tx, y + SKY_ROW - 1, x + w, y + SKY_ROW, colors.line());
    }

    private void drawRow(DrawContext ctx, Row row, int left, int y, int width, int mouseX, int mouseY) {
        boolean hover = mouseX >= left && mouseX < left + width && mouseY >= y && mouseY < y + ROW
                && mouseY >= scrollTop() && mouseY < scrollBottom();
        if (hover) {
            ctx.fill(left, y, left + width, y + ROW, 0x18FFFFFF);
        }
        int x = left + 4;
        ChatScreen.drawStatusDot(ctx, x, y + 5, row.online());
        Text name = Text.literal(row.name()).formatted(row.unread() > 0 ? Formatting.BOLD : Formatting.RESET);
        ctx.drawText(textRenderer, name, x + 6, y + 3, ink(), false);
        if (row.tag() != null) {
            drawTag(ctx, row.tag(), row.tagColor(), x + 6 + textRenderer.getWidth(name) + 3, y + 2);
        }
        Text age = SocialTime.ago(row.time());
        ctx.drawText(textRenderer, age, left + width - 4 - textRenderer.getWidth(age), y + 3, mutedInk(), false);

        String preview = (row.mine() ? "» " : "") + row.preview();
        int previewWidth = width - 8 - (row.unread() > 0 ? 14 : 0);
        String fitted = textRenderer.trimToWidth(preview, previewWidth);
        if (fitted.length() < preview.length()) {
            fitted = textRenderer.trimToWidth(preview, previewWidth - textRenderer.getWidth("...")) + "...";
        }
        ctx.drawText(textRenderer, fitted, x, y + 13, row.unread() > 0 ? accentInk(0xFFE0E0E8) : mutedInk(), false);
        PhoneBadge.draw(ctx, textRenderer, row.unread(), left + width - 3, y + 12);
        ctx.fill(left + 4, y + ROW - 1, left + width - 4, y + ROW, 0x18FFFFFF);
    }

    /** A small coloured label, such as "Maid", after a name. */
    static void drawTag(DrawContext ctx, Text tag, int color, int x, int y) {
        var font = net.minecraft.client.MinecraftClient.getInstance().textRenderer;
        int w = Math.round(font.getWidth(tag) * 0.75f) + 4;
        ctx.fill(x, y, x + w, y + 9, color);
        ctx.getMatrices().push();
        ctx.getMatrices().translate(x + 2, y + 2, 0);
        ctx.getMatrices().scale(0.75f, 0.75f, 1);
        ctx.drawText(font, tag, 0, 0, 0xFFFFFFFF, false);
        ctx.getMatrices().pop();
    }
}
