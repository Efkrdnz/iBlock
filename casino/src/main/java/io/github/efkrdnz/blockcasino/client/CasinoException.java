package io.github.efkrdnz.blockcasino.client;

import io.github.efkrdnz.blockbank.client.BankException;
import java.util.concurrent.CompletionException;
import net.minecraft.client.resource.language.I18n;
import net.minecraft.text.Text;

/** A casino request that failed; the message is the server's short reason, such as "insufficient". */
public final class CasinoException extends RuntimeException {
    public CasinoException(String key) {
        super(key, null, false, false);
    }

    /** A message for the player, for any error a request future failed with. */
    public static Text describe(Throwable error) {
        Throwable cause = error instanceof CompletionException && error.getCause() != null ? error.getCause() : error;
        if (cause instanceof BankException) {
            return BankException.describe(cause);
        }
        String key = cause instanceof CasinoException ? cause.getMessage() : "client_error";
        String translation = "casino.blockcasino.error." + key;
        return I18n.hasTranslation(translation) ? Text.translatable(translation)
                : Text.translatable("casino.blockcasino.error.generic", key);
    }
}
