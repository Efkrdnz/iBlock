package io.github.efkrdnz.maidlink.ai;

import java.util.concurrent.CompletionException;

/**
 * Why an AI request failed. {@code code} is short and stable, for the app's message
 * (no_key, bad_key, bad_model, no_credit, rate_limited, overloaded, refused, timeout,
 * network, ...); {@code detail} is what the provider said, for the curious.
 */
public class AiException extends RuntimeException {
    public final String code;
    public final String detail;

    public AiException(String code, String detail) {
        super(code + (detail == null || detail.isEmpty() ? "" : ": " + detail), null, false, false);
        this.code = code;
        this.detail = detail == null ? "" : detail;
    }

    /** The AiException inside a failed future's error, or a generic one. */
    public static AiException of(Throwable error) {
        Throwable cause = error;
        while ((cause instanceof CompletionException || cause instanceof java.util.concurrent.ExecutionException)
                && cause.getCause() != null) {
            cause = cause.getCause();
        }
        return cause instanceof AiException ai ? ai : new AiException("network", String.valueOf(cause.getMessage()));
    }
}
