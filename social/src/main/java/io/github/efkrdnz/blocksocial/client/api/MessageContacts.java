package io.github.efkrdnz.blocksocial.client.api;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;
import org.jetbrains.annotations.Nullable;

/**
 * Lets other mods put their own contacts in the Messages app, next to the players: their
 * conversations show in the list, they can be picked for a new message, and tapping one opens
 * the mod's own chat screen. MaidLink uses it for maids.
 */
public final class MessageContacts {
    private static final List<Source> sources = new ArrayList<>();

    private MessageContacts() {
    }

    /**
     * One contact. {@code key} is the source's own id for it. {@code tag} is a short label after
     * the name, such as "Maid". {@code previewMine} marks the last message as the player's.
     */
    public record Contact(String key, String name, @Nullable Text tag, int tagColor, String preview,
                          boolean previewMine, long time, int unread, boolean online) {
    }

    public interface Source {
        /** Called when the Messages app opens; call {@code changed} on the client thread if the lists change. */
        default void refresh(Runnable changed) {
        }

        /** Contacts with a conversation, for the list. */
        List<Contact> conversations();

        /** Everyone the player could write to, for "New message". */
        List<Contact> people();

        /** The chat screen for this contact. */
        Screen open(Screen parent, Contact contact);

        /** Optional call address handled by a registered {@link PhoneCalls.Callee}. */
        @Nullable
        default String callPeer(Contact contact) {
            return null;
        }

        /** Unread messages, for the app's badge. */
        int unread();
    }

    public static void register(Source source) {
        sources.add(source);
    }

    public static List<Source> sources() {
        return List.copyOf(sources);
    }

    public static int unread() {
        int total = 0;
        for (Source source : sources) {
            total += source.unread();
        }
        return total;
    }
}
