package io.github.efkrdnz.blocktech.client;

import java.util.concurrent.CompletionException;
import net.minecraft.text.Text;

/** A request the server refused or that never got an answer; the message is a short key. */
public class TechException extends RuntimeException {
    public TechException(String key) {
        super(key, null, false, false);
    }

    /** The short key a request failed with. */
    public static String key(Throwable error) {
        Throwable cause = error instanceof CompletionException && error.getCause() != null ? error.getCause() : error;
        return cause instanceof TechException ? cause.getMessage() : "server_error";
    }

    /** A sentence for the player, from whatever a request failed with. */
    public static Text describe(Throwable error) {
        return Text.translatable("tech.blocktech.error." + key(error));
    }
}
