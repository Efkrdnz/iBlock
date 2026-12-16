package io.github.efkrdnz.blocksocial.client.voice;

import com.google.gson.JsonObject;
import net.minecraft.text.Text;

/** How voice messages are written where there is only room for text. */
public final class VoiceText {
    private VoiceText() {
    }

    public static boolean isVoice(JsonObject message) {
        return message.has("voiceMs") && message.get("voiceMs").getAsInt() > 0;
    }

    /** "0:07", "1:00". */
    public static String time(int millis) {
        int s = Math.max(0, Math.round(millis / 1000F));
        return s / 60 + ":" + String.format("%02d", s % 60);
    }

    /** Whether the message is a photo. */
    public static boolean isPhoto(JsonObject message) {
        return message.has("imageW") && message.get("imageW").getAsInt() > 0;
    }

    /** The message's text, "Voice message (0:07)", or "Photo" (with its caption). */
    public static String preview(JsonObject message) {
        if (message.has("videoBytes")) {
            return Text.translatable(message.has("video") ? "messages.blocksocial.video" : "messages.blocksocial.video.gone").getString();
        }
        if (isVoice(message)) {
            return Text.translatable("messages.blocksocial.voice.preview", time(message.get("voiceMs").getAsInt())).getString();
        }
        if (isPhoto(message)) {
            String caption = message.get("text").getAsString();
            return Text.translatable("messages.blocksocial.photo.preview").getString() + (caption.isEmpty() ? "" : ": " + caption);
        }
        return message.get("text").getAsString();
    }
}
