package io.github.efkrdnz.blocksocial.client.api;

import io.github.efkrdnz.blocksocial.client.call.Calls;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.Text;
import org.jetbrains.annotations.Nullable;

/**
 * Lets other mods take calls made from the phone, for contacts that are not players. The call
 * goes through the same call screen, bar and keys as a call with a player; the mod plays the
 * other end. MaidLink uses it for maids.
 *
 * <p>A contact's id is the mod's own (such as {@code maidlink:<uuid>}); a mod puts it in
 * Messages with {@link MessageContacts} and calls it with {@link #call}.
 */
public final class PhoneCalls {
    private static final List<Callee> callees = new ArrayList<>();

    private PhoneCalls() {
    }

    /** The other end of calls to some of the phone's contacts. */
    public interface Callee {
        /** Whether this takes calls to {@code peer}. */
        boolean handles(String peer);

        /**
         * The phone starts ringing on their end. Call {@link #answered} when they pick up, or
         * {@link #ended} if they don't.
         */
        void dial(String peer, boolean video);

        /** You hung up, or the call ended on your side. */
        void hungUp(String peer);

        /** Their picture, a square, for the call screen and the bars. */
        void drawFace(DrawContext ctx, String peer, int x, int y, int size);

        /**
         * Draws their video, filling the rectangle, as a player's comes in on a video call: on
         * the call screen, the little window and the phone in hand alike. False when there is
         * none (their face shows instead).
         */
        default boolean drawVideo(String peer, DrawContext ctx, int x, int y, int w, int h) {
            return false;
        }

        /** True if they can't hear you: the call screen then has a line to type in. */
        default boolean typing(String peer) {
            return false;
        }

        /**
         * True if they hear your microphone (their own way: nothing is sent to the server). The
         * call screen then has a mute button, as on a call with a player; see {@link PhoneCalls#muted()}.
         */
        default boolean hears(String peer) {
            return false;
        }

        /** 0 to 1: how loud they are right now, for the rings round their face. */
        default float level(String peer) {
            return 0;
        }

        /** You typed {@code text} during the call. */
        default void say(String peer, String text) {
        }

        /** What they last said, shown as subtitles; null for none. */
        @Nullable
        default String subtitle(String peer) {
            return null;
        }

        /** True while they're answering what you said. */
        default boolean thinking(String peer) {
            return false;
        }

        /** A line to show instead of their video, such as why there is none; null for none. */
        @Nullable
        default Text noVideo(String peer) {
            return null;
        }
    }

    public static void register(Callee callee) {
        callees.add(callee);
    }

    /** The callee for {@code peer}, or null if it is a player. */
    @Nullable
    public static Callee callee(String peer) {
        for (Callee callee : callees) {
            if (callee.handles(peer)) {
                return callee;
            }
        }
        return null;
    }

    /** Whether a call can be started now (not already in one). */
    public static boolean canCall() {
        return !Calls.busy();
    }

    /** Calls {@code peer}, a contact of a registered {@link Callee}. */
    public static void call(String peer, String name, boolean video) {
        Calls.call(peer, name, video);
    }

    /** They picked up. */
    public static void answered(String peer) {
        Calls.remoteAnswered(peer);
    }

    /** They hung up, or never answered. */
    public static void ended(String peer, Text reason) {
        Calls.remoteEnded(peer, reason);
    }

    /** Whether a call with {@code peer} is on (dialling, ringing or talking). */
    public static boolean inCallWith(String peer) {
        return Calls.busy() && Calls.peer().equals(peer);
    }

    /** Whether you muted yourself on the call with a contact who {@link Callee#hears hears} you. */
    public static boolean muted() {
        return Calls.virtualMuted();
    }

    /** Whether the call with {@code peer} has been answered. */
    public static boolean talkingWith(String peer) {
        return Calls.state() == Calls.State.ACTIVE && Calls.peer().equals(peer);
    }

    /** When the call with {@code peer} was answered (measuring time, ms), or -1. */
    public static long duration(String peer) {
        return talkingWith(peer) ? Calls.duration() : -1;
    }
}
