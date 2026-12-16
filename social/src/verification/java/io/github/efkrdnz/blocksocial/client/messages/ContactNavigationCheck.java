package io.github.efkrdnz.blocksocial.client.messages;

import com.google.gson.JsonObject;
import io.github.efkrdnz.blocksocial.client.api.MessageContacts;
import io.github.efkrdnz.blocksocial.client.call.CallScreen;
import io.github.efkrdnz.blocksocial.client.ui.LinkText;
import io.github.efkrdnz.blocksocial.client.ui.SharedLocation;
import io.github.efkrdnz.blocksocial.server.MessageAttachmentCheck;
import io.github.efkrdnz.blocksocial.server.SpeakerphoneCheck;
import io.github.efkrdnz.blocksocial.server.TextRules;
import java.util.List;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.util.Identifier;

/** Headless checks for distinct recipients with identical display names. */
public final class ContactNavigationCheck {
    public static void main(String[] args) {
        MessageAttachmentCheck.run();
        SpeakerphoneCheck.run();
        SharedLocation pin = new SharedLocation(-1234, -95, 88, Identifier.of("example", "nether/deep"));
        String delivered = TextRules.clean(pin.message(), TextRules.MESSAGE);
        require(pin.equals(SharedLocation.parse(delivered)), "Server text filtering preserves dimension and block position");
        require(LinkText.find(delivered).size() == 1 && LinkText.isCoords(LinkText.find(delivered).getFirst().url()),
                "A position outside the vanilla height range is still a single dimension-aware map link");
        require(SharedLocation.parse("X: 0 Y: 70 Z: 9") == null && LinkText.find("X: 0 Y: 70 Z: 9").size() == 1,
                "Ordinary coordinate links retain their previous behavior");
        ContactsScreen list = new ContactsScreen(null);
        String firstId = "00000000-0000-0000-0000-00000000000a";
        String secondId = "00000000-0000-0000-0000-00000000000b";
        JsonObject previous = new JsonObject();
        previous.addProperty("from", firstId);
        previous.addProperty("time", 1_000);
        JsonObject next = previous.deepCopy();
        next.addProperty("time", 120_999);
        require(ChatScreen.grouped(previous, next), "Only the last bubble of a short burst has a tail");
        next.addProperty("from", secondId);
        require(!ChatScreen.grouped(previous, next), "A different sender always starts a group");
        next.addProperty("from", firstId);
        next.addProperty("time", 121_000);
        require(!ChatScreen.grouped(previous, next), "A two-minute pause starts another group");
        ContactsScreen.Entry first = ContactsScreen.Entry.player(firstId, "Alex", true);
        ContactsScreen.Entry second = ContactsScreen.Entry.player(secondId, "Alex", false);
        require(first.matches("LeX") && !first.matches("sam"), "Case-insensitive filtering");
        for (var entry : List.of(first, second)) {
            ContactCardScreen card = new ContactCardScreen(list, entry);
            ChatScreen chat = (ChatScreen) card.conversation();
            require(new AttachmentScreen(chat).parent() == chat, "Cancel sharing returns to the same conversation");
            require(chat.peer().equals(entry.person().key()), "Message recipient");
            require(chat.peer().equals(card.callPeer()), "Voice and video recipient");
            require(chat.parent() == card && card.parent() == list, "Chat -> card -> existing address book");
            require(new CallScreen(card).parent() == card, "Call -> card");
        }

        ContactCardScreen offline = new ContactCardScreen(list, second);
        require(!offline.online(), "Initially offline");
        offline.updatePresence(id -> firstId.equals(id.toString()));
        require(!offline.online(), "A different Alex joining does not enable calls");
        offline.updatePresence(id -> secondId.equals(id.toString()));
        require(offline.online(), "The selected Alex joining enables calls");
        offline.updatePresence(id -> false);
        require(!offline.online(), "Leaving disables calls again");

        var source = new ExampleSource();
        var local = new ContactsScreen.Entry(first.person(), source);
        var card = new ContactCardScreen(list, local);
        require(("example:" + firstId).equals(card.callPeer()), "Never dial the raw key of an add-on contact");
        require(card.conversation() == card && source.contact == first.person(), "Add-on receives its own contact and back target");
        require(new ContactCardScreen(list, new ContactsScreen.Entry(second.person(), source)).callPeer() == null,
                "Text-only add-on cannot fall through to player dialing");
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    private static final class ExampleSource implements MessageContacts.Source {
        private MessageContacts.Contact contact;

        public List<MessageContacts.Contact> people() { return List.of(); }
        public List<MessageContacts.Contact> conversations() { return List.of(); }
        public int unread() { return 0; }

        public String callPeer(MessageContacts.Contact person) {
            return person.online() ? "example:" + person.key() : null;
        }

        public Screen open(Screen parent, MessageContacts.Contact person) {
            contact = person;
            return parent;
        }
    }
}
