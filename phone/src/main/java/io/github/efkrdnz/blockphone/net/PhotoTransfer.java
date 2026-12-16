package io.github.efkrdnz.blockphone.net;

import java.nio.ByteBuffer;
import java.util.UUID;

/** A server-owned invitation. Only the two participants and a byte offset are retained. */
public final class PhotoTransfer {
    public static final int CHUNK = 30_000;
    public static final int LIMIT = 4 * 1024 * 1024;
    public static final int RANGE = 16;
    private final UUID sender;
    private final UUID recipient;
    private final int size;
    private long deadline;
    private boolean accepted;
    private int offset;
    private boolean committed;

    public PhotoTransfer(UUID sender, UUID recipient, int size, long now) {
        if (sender.equals(recipient) || size < 33 || size > LIMIT) {
            throw new IllegalArgumentException("Invalid photo offer");
        }
        this.sender = sender;
        this.recipient = recipient;
        this.size = size;
        deadline = now + 30_000;
    }

    public static boolean closeEnough(boolean sameWorld, double distanceSquared) {
        return sameWorld && distanceSquared <= RANGE * RANGE;
    }

    public static boolean validHeader(byte[] bytes) {
        if (bytes.length < 33) return false;
        ByteBuffer b = ByteBuffer.wrap(bytes);
        if (b.getLong() != 0x89504E470D0A1A0AL || b.getInt() != 13 || b.getInt() != 0x49484452) return false;
        int w = b.getInt(), h = b.getInt();
        return w > 0 && h > 0 && w <= 4096 && h <= 4096 && w * h <= 8_388_608;
    }

    public boolean expired(long now) {
        return now >= deadline;
    }

    public boolean accept(UUID actor, long now) {
        if (accepted || expired(now) || !recipient.equals(actor)) return false;
        accepted = true;
        deadline = now + 45_000;
        return true;
    }

    public boolean append(UUID actor, int at, byte[] data, long now) {
        if (!sender.equals(actor) || !accepted || expired(now) || offset != at || offset >= size
                || data.length != Math.min(CHUNK, size - offset) || (offset == 0 && !validHeader(data))) return false;
        offset += data.length;
        return true;
    }

    public boolean canConfirm(UUID actor, long now) {
        return recipient.equals(actor) && accepted && offset == size && !expired(now);
    }

    /** Only the receiver, after decoding the final byte, can request the point of no return. */
    public boolean commit(UUID actor, long now) {
        if (committed || !canConfirm(actor, now)) return false;
        committed = true;
        return true;
    }

    public boolean committed() {
        return committed;
    }

    public boolean accepted() {
        return accepted;
    }
}
