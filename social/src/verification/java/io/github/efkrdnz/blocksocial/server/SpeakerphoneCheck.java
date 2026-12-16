package io.github.efkrdnz.blocksocial.server;

import io.github.efkrdnz.blocksocial.voice.SpeakerSound;
import io.github.efkrdnz.blocksocial.voice.VoiceFormat;
import java.util.UUID;

/** Checks the same server-side consent and spatial audio calculations used by live calls. */
public final class SpeakerphoneCheck {
    private SpeakerphoneCheck() {}

    public static void run() {
        UUID a = new UUID(0, 1);
        UUID b = new UUID(0, 2);
        UUID stranger = new UUID(0, 3);
        SpeakerSession session = new SpeakerSession(a, b);
        session.refresh(true, 0);
        session.control(a, "ready", 0, 0);
        require(!session.control(a, "request", 0, 0), "One compatible phone is insufficient");
        session.control(b, "ready", 0, 0);
        require(session.available() && session.route(b, 0, 0) == null, "Default is private");
        require(!session.control(stranger, "request", 0, 0), "A third player cannot request sharing");
        require(session.control(a, "request", 0, 0), "Phone A requests B's voice");
        long initial = session.first.ticket();
        require(!session.control(a, "allow", initial, 1), "No self-approval");
        require(!session.control(stranger, "allow", initial, 1), "No third-party approval");
        require(session.route(b, initial, 0) == null, "Pending requests are private");
        require(session.control(b, "deny", initial, 2), "Microphone B can decline");
        require(!session.control(a, "request", 0, 3), "Request cooldown");
        long now = SpeakerSession.COOLDOWN_MS;
        require(session.control(a, "request", 0, now), "New request");
        long ticket = session.first.ticket();
        require(!session.control(b, "allow", initial, now), "Old permission cannot be reused");
        require(session.control(b, "allow", ticket, now), "B authorizes only A's speaker");
        require(session.route(b, ticket, 0) == session.first, "B's voice is anchored to A");
        require(session.route(b, ticket, 0) == null, "Duplicate frame");
        require(session.route(a, ticket, 1) == null && session.route(stranger, ticket, 1) == null,
                "No reverse or external stream");
        require(session.control(b, "request", 0, now), "Independent reverse request");
        long reverse = session.second.ticket();
        require(session.control(a, "allow", reverse, now), "A separately authorizes B");
        require(session.control(b, "deny", ticket, now), "B revokes immediately");
        require(session.route(b, ticket, 1) == null && session.route(a, reverse, 1) == session.second,
                "Revoking one direction leaves the other intact");
        require(session.control(b, "off", 0, now) && session.route(a, reverse, 2) == null, "Owner switches off");
        now += SpeakerSession.COOLDOWN_MS;
        require(session.control(a, "request", 0, now), "Timeout request");
        now += SpeakerSession.REQUEST_MS;
        require(!session.control(b, "allow", session.first.ticket(), now), "Late grant rejected before next tick");
        require(session.refresh(true, now) && !session.first.pending(), "Timed out request cleared");
        require(session.control(a, "request", 0, now), "Request again");
        ticket = session.first.ticket();
        require(session.control(b, "allow", ticket, now), "New grant");
        require(session.control(b, "leave", 0, now), "Leave Sky");
        session.control(b, "ready", 0, now);
        require(session.route(b, ticket, 2) == null && !session.first.enabled(), "No grant after switching back");
        now += SpeakerSession.COOLDOWN_MS;
        session.control(a, "request", 0, now);
        ticket = session.first.ticket();
        session.control(b, "allow", ticket, now);
        require(session.refresh(false, now) && session.route(b, ticket, 3) == null, "Lost eligibility stops transmission");
        require(session.refresh(true, now) && !session.first.enabled(), "Restored eligibility still requires consent");

        byte[] data = VoiceFormat.encodeFrame(new short[VoiceFormat.FRAME], 0, VoiceFormat.FRAME);
        require(SpeakerSound.valid(data) && !SpeakerSound.valid(new byte[0]), "Only complete frames");
        data[2] = (byte) 255;
        require(!SpeakerSound.valid(data), "Invalid ADPCM step index");
        int radius = SpeakerSound.RANGE;
        require(SpeakerSound.inRange(radius * radius - 1) && !SpeakerSound.inRange(radius * radius), "Strict radius");
        var left = SpeakerSound.gains(2, 0, 0, 0, 1);
        var right = SpeakerSound.gains(2, 0, 0, 180, 1);
        var far = SpeakerSound.gains(2, 6, 0, 0, 1);
        require(left.left() > left.right() && right.left() < right.right(), "Turning reverses stereo position");
        require(far.left() > 0 && far.left() < left.left(), "Distance includes elevation");
        require(SpeakerSound.gains(0, 0, radius, 0, 1).left() == 0
                && SpeakerSound.gains(0, 0, 0, 0, 0).right() == 0, "Silent at boundary and at zero volume");
    }

    private static void require(boolean pass, String message) {
        if (!pass) throw new AssertionError(message);
    }
}
