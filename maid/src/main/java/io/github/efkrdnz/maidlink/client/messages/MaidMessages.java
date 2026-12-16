package io.github.efkrdnz.maidlink.client.messages;

import io.github.efkrdnz.blocksocial.client.api.MessageContacts;
import io.github.efkrdnz.maidlink.client.MaidChats;
import io.github.efkrdnz.maidlink.client.MaidDirectory;
import io.github.efkrdnz.maidlink.client.MaidEntry;
import io.github.efkrdnz.maidlink.client.MaidLinkClient;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

/**
 * Puts your maids in BlockSocial's Messages app, next to the players. Only loaded when
 * BlockSocial is installed.
 */
public final class MaidMessages implements MessageContacts.Source {
    public static final Identifier MESSAGES_APP = Identifier.of("blocksocial", "messages");
    private static final Text TAG = Text.translatable("maidlink.messages.tag");

    private MaidMessages() {
    }

    public static void register() {
        MessageContacts.register(new MaidMessages());
    }

    @Override
    public void refresh(Runnable changed) {
        MaidDirectory.refresh(changed);
    }

    @Override
    public List<MessageContacts.Contact> conversations() {
        List<MessageContacts.Contact> out = new ArrayList<>();
        // Only maids on this server: chats are saved on the computer, for every world.
        for (MaidEntry maid : MaidDirectory.all()) {
            MaidChats.Conversation chat = MaidChats.get(maid.id(), maid.name());
            List<MaidChats.Line> lines = chat.visible();
            if (lines.isEmpty() && !chat.waiting) {
                continue;
            }
            MaidChats.Line last = lines.isEmpty() ? null : lines.getLast();
            String preview = chat.waiting ? Text.translatable("maidlink.messages.typing").getString()
                    : last == null ? "" : last.text();
            out.add(new MessageContacts.Contact(maid.id(), maid.name(), TAG, MaidLinkClient.ACCENT, preview,
                    !chat.waiting && last != null && last.me() && !last.note(),
                    last == null ? System.currentTimeMillis() : last.at(), chat.unread, maid.live()));
        }
        return out;
    }

    @Override
    public List<MessageContacts.Contact> people() {
        List<MessageContacts.Contact> out = new ArrayList<>();
        for (MaidEntry maid : MaidDirectory.all()) {
            out.add(new MessageContacts.Contact(maid.id(), maid.name(), TAG, MaidLinkClient.ACCENT, "", false, 0, 0,
                    maid.live()));
        }
        return out;
    }

    @Override
    public String callPeer(MessageContacts.Contact contact) {
        return MaidPhoneCalls.PREFIX + contact.key();
    }

    @Override
    public Screen open(Screen parent, MessageContacts.Contact contact) {
        MaidEntry maid = MaidDirectory.find(contact.key());
        return new MaidMessageScreen(parent, maid != null ? maid : MaidEntry.away(contact.key(), contact.name()));
    }

    public static Screen screen(Screen parent, MaidEntry maid) {
        return new MaidMessageScreen(parent, maid);
    }

    @Override
    public int unread() {
        return MaidChats.unread();
    }
}
