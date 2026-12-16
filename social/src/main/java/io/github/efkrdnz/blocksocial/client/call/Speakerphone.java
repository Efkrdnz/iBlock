package io.github.efkrdnz.blocksocial.client.call;

import com.google.gson.JsonObject;
import io.github.efkrdnz.blockphone.client.api.PhoneAppearance;
import io.github.efkrdnz.blockphone.client.api.PhoneNotifications;
import io.github.efkrdnz.blocksocial.BlockSocial;
import io.github.efkrdnz.blocksocial.client.net.SocialClient;
import io.github.efkrdnz.blocksocial.net.SocialPayloads;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.text.Text;

/** Two independent permissions: my phone playing their voice, and theirs playing mine. */
public final class Speakerphone {
    private static long call;
    private static boolean available;
    private static boolean enabled;
    private static boolean pending;
    private static boolean requested;
    private static long ticket;
    private static long accepted;
    private static volatile Grant grant;

    // The microphone sees just this immutable grant, never UI or network state.
    private record Grant(long ticket, long fromNanos) {}

    private Speakerphone() {}

    public static boolean available() { return available; }
    public static boolean enabled() { return enabled; }
    public static boolean pending() { return pending; }
    public static boolean requested() { return requested; }
    public static boolean sharing() { return grant != null; }

    public static void toggle() {
        if (available) send(enabled || pending ? "off" : "request", 0);
    }

    public static void answer(boolean allow) {
        if (!available || (!requested && !(sharing() && !allow))) return;
        accepted = allow ? ticket : 0;
        if (!allow) grant = null; // Stop at the microphone before the round trip.
        send(allow ? "allow" : "deny", ticket);
    }

    private static void send(String action, long request) {
        JsonObject args = new JsonObject();
        args.addProperty("id", call);
        args.addProperty("action", action);
        args.addProperty("ticket", request);
        SocialClient.request("call_speaker", args);
    }

    static void tick(long id) {
        boolean ready = id > 0 && PhoneAppearance.modern() && SocialClient.available()
                && ClientPlayNetworking.canSend(SocialPayloads.SpeakerVoice.ID);
        if (!ready && call != 0) {
            if (call == id) send("leave", 0);
            reset();
        } else if (ready && call != id) {
            reset();
            call = id;
            send("ready", 0);
        }
    }

    static void reset() {
        grant = null;
        call = ticket = accepted = 0;
        available = enabled = pending = requested = false;
    }

    static void update(long id, JsonObject event) {
        if (call == 0 || id != call || !PhoneAppearance.modern()) return;
        boolean wasSharing = sharing();
        boolean wasEnabled = enabled;
        long previous = ticket;
        available = event.get("available").getAsBoolean();
        enabled = available && event.get("enabled").getAsBoolean();
        pending = available && event.get("pending").getAsBoolean();
        requested = available && event.get("requested").getAsBoolean();
        ticket = available ? event.get("ticket").getAsLong() : 0;
        if (ticket != accepted) accepted = 0;
        if (accepted == 0 || !event.get("sharing").getAsBoolean()) {
            grant = null;
        } else if (!wasSharing) {
            // Let the input device's 100 ms buffer of pre-consent samples pass privately.
            grant = new Grant(ticket, System.nanoTime() + 150_000_000L);
        }
        if (requested && previous != ticket) notify("request", Calls.name());
        if (sharing() && !wasSharing) notify("sharing");
        if (event.has("declined")) notify("declined");
        else if ((wasEnabled && !enabled) || (wasSharing && !sharing())) notify("off");
    }

    private static void notify(String key, Object... args) {
        PhoneNotifications.post(BlockSocial.id("messages"), Text.translatable("call.blocksocial.speaker." + key, args), null);
    }

    /** Called before capture. Queued samples cannot become public retroactively. */
    public static long captureTicket() {
        Grant current = grant;
        return current != null && System.nanoTime() - current.fromNanos() >= 0 ? current.ticket() : 0;
    }

    /** Called on the client thread. Exactly one copy leaves the microphone. */
    public static void sendFrame(SocialPayloads.CallAudio frame, long captured) {
        if (captured != 0 && captured == captureTicket() && PhoneAppearance.modern()
                && ClientPlayNetworking.canSend(SocialPayloads.SpeakerVoice.ID)) {
            ClientPlayNetworking.send(new SocialPayloads.SpeakerVoice(call, captured, frame.seq(), frame.data()));
        } else {
            ClientPlayNetworking.send(frame);
        }
    }
}
