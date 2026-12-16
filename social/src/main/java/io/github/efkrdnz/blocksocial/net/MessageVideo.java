package io.github.efkrdnz.blocksocial.net;

import io.github.efkrdnz.blocksocial.server.ImageStore;
import java.nio.ByteBuffer;

/** Framing checks for short MP4 attachments. No media decoder runs on the game server. */
public final class MessageVideo {
    public static final int MAX_BYTES = ImageStore.MAX_BYTES;
    public static final String PREFIX = "video:";
    private static final int FTYP = 0x66747970;
    private static final int MOOV = 0x6d6f6f76;
    private static final int MDAT = 0x6d646174;
    private static final int TRAK = 0x7472616b;
    private static final int MDIA = 0x6d646961;
    private static final int HDLR = 0x68646c72;
    private static final int VIDE = 0x76696465;

    private MessageVideo() {
    }

    public static boolean valid(byte[] bytes) {
        if (bytes.length < 32 || bytes.length > MAX_BYTES) {
            return false;
        }
        ByteBuffer data = ByteBuffer.wrap(bytes);
        boolean media = false;
        boolean movie = false;
        int boxes = 0;
        for (int offset = 0; offset < data.limit();) {
            int end = end(data, offset, data.limit());
            if (end < 0 || ++boxes > 512) {
                return false;
            }
            int type = data.getInt(offset + 4);
            if (offset == 0 && (type != FTYP || end < 16)) {
                return false;
            }
            if (type == MDAT && end > offset + 8) {
                media = true;
            } else if (type == MOOV) {
                if (movie || !videoTrack(data, offset + 8, end, TRAK)) {
                    return false;
                }
                movie = true;
            }
            offset = end;
        }
        return media && movie;
    }

    // Only follow moov -> trak -> mdia -> hdlr, to a fixed depth.
    private static boolean videoTrack(ByteBuffer data, int start, int stop, int wanted) {
        int boxes = 0;
        for (int offset = start; offset < stop;) {
            int end = end(data, offset, stop);
            if (end < 0 || ++boxes > 512) {
                return false;
            }
            if (data.getInt(offset + 4) == wanted) {
                if (wanted == HDLR) {
                    return end - offset >= 20 && data.getInt(offset + 16) == VIDE;
                }
                if (videoTrack(data, offset + 8, end, wanted == TRAK ? MDIA : HDLR)) {
                    return true;
                }
            }
            offset = end;
        }
        return false;
    }

    private static int end(ByteBuffer data, int offset, int stop) {
        if (stop - offset < 8) {
            return -1;
        }
        int length = data.getInt(offset);
        return length >= 8 && length <= stop - offset ? offset + length : -1;
    }
}
