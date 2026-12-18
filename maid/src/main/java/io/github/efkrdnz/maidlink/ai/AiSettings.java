package io.github.efkrdnz.maidlink.ai;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.efkrdnz.maidlink.MaidLink;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumMap;
import java.util.Map;
import net.fabricmc.loader.api.FabricLoader;

/**
 * The player's AI settings: which provider, and a key, a model and (for OpenAI-compatible
 * servers) an address for each. Kept on this computer only, in {@code config/maidlink.json};
 * nothing here is ever sent to the game server.
 */
public final class AiSettings {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    public AiProvider provider = AiProvider.ANTHROPIC;
    private final Map<AiProvider, String> keys = new EnumMap<>(AiProvider.class);
    private final Map<AiProvider, String> models = new EnumMap<>(AiProvider.class);
    private final Map<AiProvider, String> bases = new EnumMap<>(AiProvider.class);
    /** Show the maid's replies over her head in the world, for everyone near her. */
    public boolean bubbles = true;
    /**
     * Who hears you and speaks for her on calls: "auto" (the chat's provider if it can, else
     * Gemini or OpenAI, whichever has a key), "gemini", "openai" or "off" (type only).
     */
    public String speech = "auto";
    /** Her voice; empty gives each maid one of her own. */
    public String voice = "";
    /** Local input for maid calls. Empty uses the system default. */
    public String microphone = "";
    private final Map<AiProvider, String> listenModels = new EnumMap<>(AiProvider.class);
    private final Map<AiProvider, String> speakModels = new EnumMap<>(AiProvider.class);

    private static AiSettings current;

    public static AiSettings get() {
        if (current == null) {
            current = load(file());
        }
        return current;
    }

    public static Path file() {
        return FabricLoader.getInstance().getConfigDir().resolve("maidlink.json");
    }

    public String key(AiProvider p) {
        return keys.getOrDefault(p, "");
    }

    public void setKey(AiProvider p, String key) {
        keys.put(p, key.strip());
    }

    public String model(AiProvider p) {
        String model = models.getOrDefault(p, "");
        return model.isBlank() ? p.defaultModel : model;
    }

    public void setModel(AiProvider p, String model) {
        models.put(p, model.strip());
    }

    /** The API's address, without a trailing slash. */
    public String base(AiProvider p) {
        String base = bases.getOrDefault(p, "");
        base = base.isBlank() ? p.defaultBase : base.strip();
        return base.endsWith("/") ? base.substring(0, base.length() - 1) : base;
    }

    public void setBase(AiProvider p, String base) {
        bases.put(p, base.strip());
    }

    /** The model that writes down what you say; empty picks one. */
    public String listenModel(AiProvider p) {
        return listenModels.getOrDefault(p, "");
    }

    /** The model that speaks her replies; empty picks one. */
    public String speakModel(AiProvider p) {
        return speakModels.getOrDefault(p, "");
    }

    /** Whether {@code p} can be asked anything: a key, or for OpenAI-compatible a server of your own. */
    private boolean usable(AiProvider p) {
        return !key(p).isBlank() || p.keyOptional() && !base(p).equals(p.defaultBase);
    }

    /** Who hears you and speaks for her, or null if nobody can (or voice is off). */
    @org.jetbrains.annotations.Nullable
    public AiProvider speechProvider() {
        switch (speech) {
            case "off" -> {
                return null;
            }
            case "gemini" -> {
                return usable(AiProvider.GEMINI) ? AiProvider.GEMINI : null;
            }
            case "openai" -> {
                return usable(AiProvider.OPENAI) ? AiProvider.OPENAI : null;
            }
            default -> {
                if (provider != AiProvider.ANTHROPIC && usable(provider)) {
                    return provider;
                }
                return usable(AiProvider.GEMINI) ? AiProvider.GEMINI : usable(AiProvider.OPENAI) ? AiProvider.OPENAI : null;
            }
        }
    }

    /** Whether the chosen provider has what it needs to be asked something. */
    public boolean ready() {
        return provider.keyOptional() ? !base(provider).isBlank() : !key(provider).isBlank();
    }

    public static AiSettings load(Path file) {
        AiSettings settings = new AiSettings();
        if (!Files.isRegularFile(file)) {
            return settings;
        }
        try {
            JsonObject json = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8)).getAsJsonObject();
            if (json.has("provider")) {
                settings.provider = AiProvider.of(json.get("provider").getAsString());
            }
            if (json.has("bubbles")) {
                settings.bubbles = json.get("bubbles").getAsBoolean();
            }
            if (json.has("speech")) {
                settings.speech = json.get("speech").getAsString();
            }
            if (json.has("microphone") && json.get("microphone").isJsonPrimitive()) {
                settings.microphone = json.get("microphone").getAsString();
            }
            if (json.has("voice")) {
                settings.voice = json.get("voice").getAsString().strip();
            }
            for (AiProvider p : AiProvider.values()) {
                if (json.has(p.key()) && json.get(p.key()).isJsonObject()) {
                    JsonObject o = json.getAsJsonObject(p.key());
                    if (o.has("key")) {
                        settings.setKey(p, o.get("key").getAsString());
                    }
                    if (o.has("model")) {
                        settings.setModel(p, o.get("model").getAsString());
                    }
                    if (o.has("base")) {
                        settings.setBase(p, o.get("base").getAsString());
                    }
                    if (o.has("listenModel")) {
                        settings.listenModels.put(p, o.get("listenModel").getAsString().strip());
                    }
                    if (o.has("speakModel")) {
                        settings.speakModels.put(p, o.get("speakModel").getAsString().strip());
                    }
                }
            }
        } catch (IOException | RuntimeException e) {
            MaidLink.LOGGER.warn("Couldn't read {}; using defaults", file, e);
        }
        return settings;
    }

    public void save() {
        save(file());
    }

    public void save(Path file) {
        JsonObject json = new JsonObject();
        json.addProperty("provider", provider.key());
        json.addProperty("bubbles", bubbles);
        json.addProperty("speech", speech);
        json.addProperty("voice", voice);
        json.addProperty("microphone", microphone);
        for (AiProvider p : AiProvider.values()) {
            JsonObject o = new JsonObject();
            o.addProperty("key", key(p));
            o.addProperty("model", models.getOrDefault(p, ""));
            o.addProperty("base", bases.getOrDefault(p, ""));
            if (p != AiProvider.ANTHROPIC) {
                o.addProperty("listenModel", listenModel(p));
                o.addProperty("speakModel", speakModel(p));
            }
            json.add(p.key(), o);
        }
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, GSON.toJson(json), StandardCharsets.UTF_8);
        } catch (IOException e) {
            MaidLink.LOGGER.warn("Couldn't save {}", file, e);
        }
    }
}
