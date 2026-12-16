package io.github.efkrdnz.blocksocial.client.messages;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import io.github.efkrdnz.blockphone.client.api.PhoneAppearance;
import io.github.efkrdnz.blockphone.client.screen.ModernUi;
import io.github.efkrdnz.blocksocial.client.ui.PlayerFaces;
import io.github.efkrdnz.blocksocial.client.api.MessageContacts;
import io.github.efkrdnz.blocksocial.client.net.SocialClient;
import io.github.efkrdnz.blocksocial.client.net.SocialException;
import io.github.efkrdnz.blocksocial.client.ui.SocialScreen;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;
import org.jetbrains.annotations.Nullable;

/**
 * Everyone who has played on this world, online players first, to start a conversation, then
 * the contacts other mods add (MaidLink's maids).
 */
public class PlayerPickerScreen extends SocialScreen {
    private static final int ROW = 14;
    private final List<JsonObject> players = new ArrayList<>();
    /** Text to start the new message with, such as a shared link; empty for none. */
    private final String draft;
    @Nullable
    private final Path photo;
    private boolean loaded;

    public PlayerPickerScreen(Screen parent) {
        this(parent, "");
    }

    /** Picking who to send {@code draft} to, as when sharing a BlockWeb page. */
    public PlayerPickerScreen(Screen parent, String draft) {
        this(parent, draft, null);
    }

    /** Gallery sharing is limited to player chats. Add-on contacts may only accept text. */
    public static Screen photo(Screen parent, Path file) {
        return new PlayerPickerScreen(parent, "", java.util.Objects.requireNonNull(file));
    }

    private PlayerPickerScreen(Screen parent, String draft, @Nullable Path photo) {
        super(Text.translatable(draft.isEmpty() && photo == null ? "messages.blocksocial.new" : "messages.blocksocial.send_to"),
                parent, MessagesScreen.ACCENT);
        this.draft = draft;
        this.photo = photo;
        if (SocialClient.available()) {
            status = Text.translatable("social.blocksocial.loading");
            SocialClient.request("players", new JsonObject()).whenComplete((json, error) -> {
                if (error != null) {
                    status = SocialException.describe(error);
                    return;
                }
                for (JsonElement player : json.getAsJsonArray("players")) {
                    players.add(player.getAsJsonObject());
                }
                players.sort(Comparator.<JsonObject, Boolean>comparing(p -> !p.get("online").getAsBoolean())
                        .thenComparing(p -> p.get("name").getAsString(), String.CASE_INSENSITIVE_ORDER));
                loaded = true;
                status = null;
            });
        }
    }

    @Override
    protected void init() {
        super.init();
        if (photo != null) {
            return;
        }
        for (MessageContacts.Source source : MessageContacts.sources()) {
            source.refresh(() -> {
            });
        }
    }

    @Override
    protected int renderScrolled(DrawContext ctx, int left, int top, int width, int mouseX, int mouseY) {
        int y = top + 2;
        if (!players.isEmpty()) {
            y += header(ctx, Text.translatable("messages.blocksocial.players"), left, y);
        }
        for (JsonObject player : players) {
            String id = player.get("id").getAsString();
            String name = player.get("name").getAsString();
            boolean online = player.get("online").getAsBoolean();
            drawPerson(ctx, id, name, online, left, y, width, mouseX, mouseY);
            // Back to the conversation list afterwards, not to this picker.
            hit(left, y, width, ROW, () -> client.setScreen(photo == null
                    ? new ChatScreen(parent, id, name, draft)
                    : new ShareMediaScreen(this, new ChatScreen(parent, id, name), photo, false)));
            y += ROW;
        }
        boolean anyone = !players.isEmpty();
        for (MessageContacts.Source source : photo == null ? MessageContacts.sources() : List.<MessageContacts.Source>of()) {
            List<MessageContacts.Contact> people = source.people();
            if (people.isEmpty()) {
                continue;
            }
            anyone = true;
            y += 4;
            Text group = people.getFirst().tag();
            if (group != null) {
                y += header(ctx, group, left, y);
            }
            for (MessageContacts.Contact contact : people) {
                drawPerson(ctx, null, contact.name(), contact.online(), left, y, width, mouseX, mouseY);
                hit(left, y, width, ROW, () -> client.setScreen(source.open(parent, contact)));
                y += ROW;
            }
        }
        if (!anyone && loaded && status == null) {
            drawCentered(ctx, Text.translatable("messages.blocksocial.no_players"), y + 10);
            y += 40;
        }
        return y - top;
    }

    private int header(DrawContext ctx, Text text, int left, int y) {
        if (visible(y, 10)) {
            ctx.drawText(textRenderer, text, left + 4, y + 1, mutedInk(), false);
        }
        return 11;
    }

    private void drawPerson(DrawContext ctx, String id, String name, boolean online, int left, int y, int width, int mouseX,
                            int mouseY) {
        if (!visible(y, ROW)) {
            return;
        }
        boolean hover = mouseX >= left && mouseX < left + width && mouseY >= y && mouseY < y + ROW && mouseY >= scrollTop();
        if (PhoneAppearance.modern()) {
            int bg = hover ? ModernUi.colors().tint() : ModernUi.colors().card();
            ModernUi.round(ctx, left + 3, y, width - 6, ROW - 1, 4, bg);
            if (id != null) {
                PlayerFaces.draw(ctx, id, left + 5, y + 2, 9, bg);
            }
            ChatScreen.drawStatusDot(ctx, left + 13, y + 8, online);
            ctx.drawText(textRenderer, textRenderer.trimToWidth(name, width - 23), left + 18, y + 3, ink(), false);
            return;
        }
        if (hover) {
            ctx.fill(left, y, left + width, y + ROW, 0x18FFFFFF);
        }
        ChatScreen.drawStatusDot(ctx, left + 4, y + 4, online);
        ctx.drawText(textRenderer, name, left + 10, y + 3, online ? TEXT : MUTED, false);
    }
}
