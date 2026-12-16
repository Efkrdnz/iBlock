package io.github.efkrdnz.maidlink.ai;

import java.util.Locale;

/** Where the maids' words come from. */
public enum AiProvider {
    /** Anthropic's Messages API. */
    ANTHROPIC("Claude", "https://api.anthropic.com/v1", "claude-opus-5-5"),
    /** Google's Gemini API. */
    GEMINI("Gemini", "https://generativelanguage.googleapis.com/v1beta", ""),
    /**
     * OpenAI's Chat Completions API, and every server that speaks it: OpenRouter, Groq,
     * DeepSeek, Mistral, or Ollama and LM Studio on your own computer (no key needed there).
     */
    OPENAI("GPT / OpenAI-compatible", "https://api.openai.com/v1", "");

    public final String label;
    public final String defaultBase;
    /** The model to use when none is chosen; empty means pick one from the provider's list. */
    public final String defaultModel;

    AiProvider(String label, String defaultBase, String defaultModel) {
        this.label = label;
        this.defaultBase = defaultBase;
        this.defaultModel = defaultModel;
    }

    public String key() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static AiProvider of(String key) {
        for (AiProvider provider : values()) {
            if (provider.key().equalsIgnoreCase(key)) {
                return provider;
            }
        }
        return ANTHROPIC;
    }

    /** Whether it works without a key (a server on your own computer, say). */
    public boolean keyOptional() {
        return this == OPENAI;
    }
}
