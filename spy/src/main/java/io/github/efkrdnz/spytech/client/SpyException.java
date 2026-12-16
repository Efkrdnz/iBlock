package io.github.efkrdnz.spytech.client;

import java.util.concurrent.CompletionException;
import net.minecraft.text.Text;

/** A GhostNet request the server refused or that never got an answer; the message is a short key. */
public class SpyException extends RuntimeException {
    public SpyException(String key) {
        super(key, null, false, false);
    }

    public static String key(Throwable error) {
        Throwable cause = error instanceof CompletionException && error.getCause() != null ? error.getCause() : error;
        return cause instanceof SpyException ? cause.getMessage() : "server_error";
    }

    public static Text describe(Throwable error) {
        return Text.translatable("spytech.error." + key(error));
    }
}
