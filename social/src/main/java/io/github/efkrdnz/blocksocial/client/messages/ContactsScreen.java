package io.github.efkrdnz.blocksocial.client.messages;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import io.github.efkrdnz.blockphone.client.api.PhoneAppearance;
import io.github.efkrdnz.blockphone.client.screen.ModernUi;
import io.github.efkrdnz.blockphone.client.screen.PhoneText;
import io.github.efkrdnz.blocksocial.client.api.MessageContacts;
import io.github.efkrdnz.blocksocial.client.net.SocialClient;
import io.github.efkrdnz.blocksocial.client.net.SocialException;
import io.github.efkrdnz.blocksocial.client.ui.PlayerFaces;
import io.github.efkrdnz.blocksocial.client.ui.SocialIcons;
import io.github.efkrdnz.blocksocial.client.ui.SocialScreen;
import io.github.efkrdnz.blocksocial.client.ui.SocialStyle;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;
import org.jetbrains.annotations.Nullable;

/** The address book keeps the search and scroll position when a contact card is closed. */
public final class ContactsScreen extends SocialScreen {
    static final int ACCENT = 0xFF3674AF;
    private static final int ROW = 24;
    private final List<Entry> players = new ArrayList<>();
    private final List<Entry> matches = new ArrayList<>();
    private TextFieldWidget search;
    private String query = "";
    private int generation;

    /** Source and key identify an entry. Names and player UUIDs can be shared across add-ons. */
    record Entry(MessageContacts.Contact person, @Nullable MessageContacts.Source source) {
        static Entry player(String id, String name, boolean online) {
            return new Entry(new MessageContacts.Contact(id, name, null, 0, "", false, 0, 0, online), null);
        }

        Text subtitle() {
            return person.tag() != null ? person.tag()
                    : Text.translatable(person.online() ? "profile.blocksocial.online" : "profile.blocksocial.offline");
        }

        boolean matches(String text) {
            String name = person.name();
            for (int i = 0; i <= name.length() - text.length(); i++) {
                if (name.regionMatches(true, i, text, 0, text.length())) {
                    return true;
                }
            }
            return false;
        }

        void face(DrawContext ctx, int x, int y, int size, int bg) {
            if (source == null) {
                PlayerFaces.draw(ctx, person.key(), x, y, size, bg);
            } else {
                int color = accentInk(person.tagColor() == 0 ? TEXT : person.tagColor());
                if (PhoneAppearance.modern()) {
                    ModernUi.round(ctx, x, y, size, size, size / 2, ModernUi.colors().tint());
                }
                SocialIcons.draw(ctx, SocialIcons.PERSON, x + (size - 7) / 2, y + (size - 7) / 2, color, color);
            }
        }
    }

    public ContactsScreen(Screen home) {
        super(Text.translatable("app.blocksocial.contacts"), home, ACCENT);
    }

    @Override
    protected boolean needsServer() {
        return false; // Add-on contacts can still be reachable locally.
    }

    @Override
    protected void init() {
        super.init();
        Text label = Text.translatable("contacts.blocksocial.search");
        search = SocialStyle.field(textRenderer, frame.screenLeft() + 4, appTop() + 3,
                frame.screenWidth() - 23, 13, label);
        search.setMaxLength(64);
        search.setPlaceholder(label);
        search.setText(query);
        search.setChangedListener(text -> {
            query = text;
            scroll = 0;
            filter();
        });
        addDrawableChild(search);
        setInitialFocus(search);
        int request = ++generation;
        for (MessageContacts.Source source : MessageContacts.sources()) {
            source.refresh(this::filter);
        }
        if (!SocialClient.available()) {
            players.clear();
            status = Text.translatable("social.blocksocial.unavailable");
            filter();
            return;
        }
        filter();
        status = players.isEmpty() ? Text.translatable("social.blocksocial.loading") : null;
        SocialClient.request("players", new JsonObject()).whenComplete((json, error) -> {
            if (request != generation) {
                return;
            }
            if (error != null) {
                status = SocialException.describe(error);
                return;
            }
            players.clear();
            for (JsonElement entry : json.getAsJsonArray("players")) {
                JsonObject p = entry.getAsJsonObject();
                players.add(Entry.player(p.get("id").getAsString(), p.get("name").getAsString(), p.get("online").getAsBoolean()));
            }
            status = null;
            filter();
        });
    }

    private void filter() {
        matches.clear();
        matches.addAll(players);
        for (MessageContacts.Source source : MessageContacts.sources()) {
            for (MessageContacts.Contact person : source.people()) {
                matches.add(new Entry(person, source));
            }
        }
        String text = query.strip();
        matches.removeIf(entry -> !entry.matches(text));
        matches.sort(Comparator.<Entry, Boolean>comparing(entry -> !entry.person().online())
                .thenComparing(entry -> entry.person().name(), String.CASE_INSENSITIVE_ORDER));
    }

    @Override
    protected int scrollTop() {
        return appTop() + 19;
    }

    @Override
    protected void renderFixed(DrawContext ctx, int mouseX, int mouseY) {
        int x = frame.screenRight() - 16;
        int y = appTop() + 3;
        boolean empty = query.isEmpty();
        boolean hover = mouseX >= x && mouseX < x + 13 && mouseY >= y && mouseY < y + 13;
        if (frame.modern()) {
            ModernUi.round(ctx, x, y, 13, 13, 6, hover ? ModernUi.ACTION : ModernUi.colors().tint());
        } else {
            ctx.fill(x, y, x + 13, y + 13, hover ? ACCENT : CARD);
        }
        int color = hover ? TEXT : accentInk(TEXT);
        if (empty) {
            ModernUi.stroke(ctx, x + 3, y + 3, 6, 6, 3, color);
            ctx.fill(x + 8, y + 8, x + 10, y + 10, color);
        } else {
            for (int i = 0; i < 7; i++) {
                ctx.fill(x + 3 + i, y + 3 + i, x + 4 + i, y + 4 + i, color);
                ctx.fill(x + 9 - i, y + 3 + i, x + 10 - i, y + 4 + i, color);
            }
        }
        hit(x, y, 13, 13, () -> {
            if (!empty) {
                search.setText("");
            }
            setFocused(search);
            search.setFocused(true);
        });
    }

    @Override
    protected int renderScrolled(DrawContext ctx, int left, int top, int width, int mouseX, int mouseY) {
        if (matches.isEmpty() && status == null) {
            drawCentered(ctx, Text.translatable(query.isBlank() ? "messages.blocksocial.no_players" : "contacts.blocksocial.none"), top + 12);
            return 40;
        }
        int x = left + 3;
        int w = width - 6;
        int y = top;
        for (Entry entry : matches) {
            if (visible(y, ROW)) {
                boolean hover = mouseX >= x && mouseX < x + w && mouseY >= Math.max(y, scrollTop()) && mouseY < y + ROW - 2;
                int bg = hover ? secondary() : surface();
                if (PhoneAppearance.modern()) {
                    ModernUi.round(ctx, x, y, w, ROW - 2, 7, bg);
                } else {
                    ctx.fill(x, y, x + w, y + ROW - 2, bg);
                }
                entry.face(ctx, x + 3, y + 3, 16, bg);
                ChatScreen.drawStatusDot(ctx, x + 16, y + 15, entry.person().online());
                ctx.drawText(textRenderer, PhoneText.fit(textRenderer, entry.person().name(), w - 34), x + 23, y + 2, ink(), false);
                ctx.drawText(textRenderer, PhoneText.fit(textRenderer, entry.subtitle().getString(), w - 34), x + 23, y + 12, mutedInk(), false);
                ctx.drawText(textRenderer, ">", x + w - 9, y + 7, accentInk(MUTED), false);
                hit(x, y, w, ROW - 2, () -> client.setScreen(new ContactCardScreen(this, entry)));
            }
            y += ROW;
        }
        return y - top;
    }
}
