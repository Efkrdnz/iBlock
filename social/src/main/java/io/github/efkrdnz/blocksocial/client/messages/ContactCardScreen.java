package io.github.efkrdnz.blocksocial.client.messages;

import io.github.efkrdnz.blockphone.client.api.PhoneAppearance;
import io.github.efkrdnz.blockphone.client.screen.ModernUi;
import io.github.efkrdnz.blockphone.client.screen.PhoneText;
import io.github.efkrdnz.blockphone.client.screen.PixelButton;
import io.github.efkrdnz.blocksocial.client.api.MessageContacts;
import io.github.efkrdnz.blocksocial.client.api.PhoneCalls;
import io.github.efkrdnz.blocksocial.client.call.CallScreen;
import io.github.efkrdnz.blocksocial.client.net.SocialClient;
import io.github.efkrdnz.blocksocial.client.ui.SocialIcons;
import io.github.efkrdnz.blocksocial.client.ui.SocialScreen;
import java.util.UUID;
import java.util.function.Predicate;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;
import org.jetbrains.annotations.Nullable;

/** Every action targets the selected entry, even if the address book refreshes underneath it. */
final class ContactCardScreen extends SocialScreen {
    private final ContactsScreen.Entry entry;
    private final MessageContacts.Contact person;
    @Nullable
    private final UUID playerId;
    private boolean online;

    ContactCardScreen(ContactsScreen list, ContactsScreen.Entry entry) {
        super(Text.literal(entry.person().name()), list, ContactsScreen.ACCENT);
        this.entry = entry;
        person = entry.person();
        playerId = entry.source() == null ? UUID.fromString(person.key()) : null;
        online = person.online();
    }

    @Override
    public void tick() {
        super.tick();
        // The tab list already receives joins and leaves, so an open card needs no player requests.
        var network = client.getNetworkHandler();
        if (playerId != null && network != null) {
            updatePresence(id -> network.getPlayerListEntry(id) != null);
        }
    }

    void updatePresence(Predicate<UUID> connected) {
        if (playerId != null) {
            online = connected.test(playerId);
        }
    }

    boolean online() {
        return online;
    }

    @Override
    protected boolean needsServer() {
        return entry.source() == null;
    }

    Screen conversation() {
        return entry.source() == null ? new ChatScreen(this, person.key(), person.name()) : entry.source().open(this, person);
    }

    @Nullable
    String callPeer() {
        return entry.source() == null ? person.key() : entry.source().callPeer(person);
    }

    @Nullable
    private Text unavailable(@Nullable String peer) {
        if (peer == null || (entry.source() != null && PhoneCalls.callee(peer) == null)) {
            return Text.translatable("contacts.blocksocial.unsupported");
        }
        if (PhoneCalls.inCallWith(peer)) {
            return null;
        }
        if (!PhoneCalls.canCall()) {
            return Text.translatable("social.blocksocial.error.in_call");
        }
        if (entry.source() == null) {
            if (!SocialClient.callsAllowed()) {
                return Text.translatable("social.blocksocial.error.calls_off");
            }
            if (!online()) {
                return Text.translatable("social.blocksocial.error.call_offline");
            }
        }
        return null;
    }

    private void call(boolean video) {
        String peer = callPeer();
        if (peer == null || unavailable(peer) != null) {
            return;
        }
        if (!PhoneCalls.inCallWith(peer)) {
            PhoneCalls.call(peer, person.name(), video);
        }
        if (PhoneCalls.inCallWith(peer)) {
            client.setScreen(new CallScreen(this));
        }
    }

    @Override
    protected int renderScrolled(DrawContext ctx, int left, int top, int width, int mouseX, int mouseY) {
        int cx = left + width / 2;
        int x = left + 5;
        int w = width - 10;
        int y = top + 5;
        if (PhoneAppearance.modern()) {
            ModernUi.round(ctx, x, y, w, 62, 9, ModernUi.colors().card());
        } else {
            ctx.fill(x, y, x + w, y + 62, CARD);
        }
        entry.face(ctx, cx - 14, y + 5, 28, surface());
        ChatScreen.drawStatusDot(ctx, cx + 10, y + 28, online());
        PhoneText.drawCenteredFitted(ctx, textRenderer, Text.literal(person.name()), cx, y + 38, w - 8, ink(), false);
        Text subtitle = playerId == null ? entry.subtitle()
                : Text.translatable(online() ? "profile.blocksocial.online" : "profile.blocksocial.offline");
        PhoneText.drawCenteredFitted(ctx, textRenderer, subtitle, cx, y + 49, w - 8, mutedInk(), false);
        y += 67;
        Text why = unavailable(callPeer());
        action(ctx, x, y, w, "call.blocksocial.title", SocialIcons.PHONE, why == null, () -> call(false), mouseX, mouseY);
        action(ctx, x, y + 22, w, "contacts.blocksocial.video", SocialIcons.VIDEO, why == null, () -> call(true), mouseX, mouseY);
        action(ctx, x, y + 44, w, "profile.blocksocial.message", SocialIcons.BUBBLE, true,
                () -> client.setScreen(conversation()), mouseX, mouseY);
        y += 68;
        if (why != null) {
            y += drawWrapped(ctx, why, x + 2, y, w - 4, mutedInk());
        }
        return y - top + 5;
    }

    private void action(DrawContext ctx, int x, int y, int w, String key, String[] icon, boolean enabled,
                        Runnable action, int mouseX, int mouseY) {
        PixelButton button = new PixelButton(x, y, w, 18);
        button.draw(ctx, textRenderer, Text.empty(), enabled ? primary(ContactsScreen.ACCENT) : secondary(),
                enabled ? mouseX : -1, enabled ? mouseY : -1);
        int color = enabled ? TEXT : mutedInk();
        SocialIcons.draw(ctx, icon, x + 7, y + 5, color, color);
        PhoneText.drawCenteredFitted(ctx, textRenderer, Text.translatable(key), x + w / 2 + 5, y + 5, w - 28, color, false);
        if (enabled) {
            hit(x, y, w, 18, action);
        }
    }
}
