package io.github.efkrdnz.blocksocial.server;

import java.util.UUID;

/** One call. A phone may request playback, but only the opposite microphone can authorize it. */
final class SpeakerSession {
    static final long REQUEST_MS = 15_000;
    static final long COOLDOWN_MS = 2_000;

    static final class Phone {
        final UUID owner;
        private boolean ready;
        private long ticket;
        private long deadline;
        private long nextRequest = Long.MIN_VALUE;
        private boolean enabled;
        private int lastSeq = -1;

        Phone(UUID owner) {
            this.owner = owner;
        }

        boolean ready() { return ready; }
        boolean pending() { return ticket != 0 && !enabled; }
        boolean enabled() { return enabled; }
        long ticket() { return ticket; }

        private boolean clear() {
            boolean changed = ticket != 0;
            enabled = false;
            ticket = 0;
            return changed;
        }

        private boolean expire(long now) {
            return pending() && now >= deadline && clear();
        }
    }

    final Phone first;
    final Phone second;
    private boolean eligible;
    private long serial;

    SpeakerSession(UUID caller, UUID callee) {
        first = new Phone(caller);
        second = new Phone(callee);
    }

    boolean available() {
        return eligible && first.ready && second.ready;
    }

    boolean ready() {
        return first.ready && second.ready;
    }

    boolean refresh(boolean eligible, long now) {
        boolean before = available();
        this.eligible = eligible;
        if (!available()) {
            first.clear();
            second.clear();
            return before;
        }
        boolean firstExpired = first.expire(now);
        boolean secondExpired = second.expire(now);
        return !before || firstExpired || secondExpired;
    }

    Phone other(Phone phone) {
        return phone == first ? second : first;
    }

    private Phone phone(UUID actor) {
        if (first.owner.equals(actor)) return first;
        if (second.owner.equals(actor)) return second;
        return null;
    }

    boolean control(UUID actor, String action, long ticket, long now) {
        Phone own = phone(actor);
        if (own == null) return false;
        if ("ready".equals(action) || "leave".equals(action)) {
            boolean ready = "ready".equals(action);
            if (own.ready == ready) return false;
            own.ready = ready;
            if (!ready) {
                first.clear();
                second.clear();
            }
            return true;
        }
        if (!available()) return false;
        Phone peer = other(own);
        return switch (action) {
            case "request" -> {
                if (own.ticket != 0 || now < own.nextRequest) yield false;
                own.ticket = ++serial;
                own.deadline = now + REQUEST_MS;
                own.nextRequest = now + COOLDOWN_MS;
                yield true;
            }
            case "off" -> own.clear();
            case "allow" -> {
                if (!peer.pending() || peer.ticket != ticket || now >= peer.deadline) yield false;
                peer.enabled = true;
                yield true;
            }
            case "deny" -> ticket != 0 && ticket == peer.ticket && peer.clear();
            default -> false;
        };
    }

    /** Accept each shared frame once, always at the other player's phone. */
    Phone route(UUID speaker, long ticket, int seq) {
        Phone source = phone(speaker);
        if (source == null || !available()) return null;
        Phone phone = other(source);
        if (!phone.enabled || phone.ticket != ticket || seq <= phone.lastSeq) return null;
        phone.lastSeq = seq;
        return phone;
    }
}
