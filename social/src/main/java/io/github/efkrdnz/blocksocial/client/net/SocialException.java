package io.github.efkrdnz.blocksocial.client.net;

import java.util.concurrent.CompletionException;
import net.minecraft.client.resource.language.I18n;
import net.minecraft.text.Text;

/** A request that failed; {@link #key()} is the server's short reason, such as "slow_down". */
public final class SocialException extends RuntimeException {
    private final String key;

    public SocialException(String key) {
        super(key, null, false, false);
        this.key = key;
    }

    public String key() {
        return key;
    }

    /** A message for the player, for any error a request future failed with. */
    public static Text describe(Throwable error) {
        Throwable cause = error instanceof CompletionException && error.getCause() != null ? error.getCause() : error;
        String key = cause instanceof SocialException social ? social.key : "client_error";
        String translation = "social.blocksocial.error." + key;
        return I18n.hasTranslation(translation) ? Text.translatable(translation)
                : Text.translatable("social.blocksocial.error.generic", key);
    }
}
