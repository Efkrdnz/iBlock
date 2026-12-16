package io.github.efkrdnz.blockbank.client;

import java.util.concurrent.CompletionException;
import net.minecraft.client.resource.language.I18n;
import net.minecraft.text.Text;

/** A bank request that failed; {@link #key()} is the server's short reason, such as "insufficient". */
public final class BankException extends RuntimeException {
    private final String key;

    public BankException(String key) {
        super(key, null, false, false);
        this.key = key;
    }

    public String key() {
        return key;
    }

    /** A message for the player, for any error a request future failed with. */
    public static Text describe(Throwable error) {
        Throwable cause = error instanceof CompletionException && error.getCause() != null ? error.getCause() : error;
        String key = cause instanceof BankException bank ? bank.key : "client_error";
        String translation = "bank.blockbank.error." + key;
        return I18n.hasTranslation(translation) ? Text.translatable(translation)
                : Text.translatable("bank.blockbank.error.generic", key);
    }
}
