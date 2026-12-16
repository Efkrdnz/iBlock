package io.github.efkrdnz.maidlink.ai;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.net.ProxySelector;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

/**
 * Talks to an AI model over plain HTTPS: Anthropic's Messages API, Google's Gemini API, or
 * OpenAI's Chat Completions API (and the many servers that copy it). One request per reply,
 * no streaming: maids text in short lines. Runs off the game thread; the futures complete on
 * an HTTP thread.
 */
public final class AiClient {
    /** The Messages API version this client is written for. */
    static final String ANTHROPIC_VERSION = "2026-10-21";
    /** Lets a Claude reply that a safety check stops be finished by another model instead. */
    static final String ANTHROPIC_FALLBACK_BETA = "server-side-fallback-2026-07-01";

    static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(15))
            .proxy(ProxySelector.getDefault())
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();

    /** One line of the conversation. */
    public record Turn(boolean fromUser, String text) {
    }

    private final AiProvider provider;
    private final String key;
    private final String model;
    private final String base;

    public AiClient(AiProvider provider, String key, String model, String base) {
        this.provider = provider;
        this.key = key == null ? "" : key.strip();
        this.model = model == null ? "" : model.strip();
        String b = base == null || base.isBlank() ? provider.defaultBase : base.strip();
        this.base = b.endsWith("/") ? b.substring(0, b.length() - 1) : b;
    }

    public static AiClient of(AiSettings settings) {
        AiProvider p = settings.provider;
        return new AiClient(p, settings.key(p), settings.model(p), settings.base(p));
    }

    public AiProvider provider() {
        return provider;
    }

    public String model() {
        return model;
    }

    /** Asks for the next reply. {@code turns} should end with the user's message. */
    public CompletableFuture<String> chat(String system, List<Turn> turns) {
        if (key.isEmpty() && !provider.keyOptional()) {
            return CompletableFuture.failedFuture(new AiException("no_key", ""));
        }
        if (model.isEmpty()) {
            return CompletableFuture.failedFuture(new AiException("no_model", ""));
        }
        List<Turn> conversation = tidy(turns);
        HttpRequest request = switch (provider) {
            case ANTHROPIC -> anthropic(system, conversation);
            case GEMINI -> gemini(system, conversation);
            case OPENAI -> openAi(system, conversation);
        };
        return send(request).thenApply(this::readReply);
    }

    /** The models this key can use, newest-looking first where the API says nothing about order. */
    public CompletableFuture<List<String>> models() {
        if (key.isEmpty() && !provider.keyOptional()) {
            return CompletableFuture.failedFuture(new AiException("no_key", ""));
        }
        HttpRequest.Builder request = switch (provider) {
            case ANTHROPIC -> HttpRequest.newBuilder(URI.create(base + "/models?limit=100"))
                    .header("x-api-key", key)
                    .header("anthropic-version", ANTHROPIC_VERSION);
            case GEMINI -> HttpRequest.newBuilder(URI.create(base + "/models?pageSize=1000"))
                    .header("x-goog-api-key", key);
            case OPENAI -> withBearer(HttpRequest.newBuilder(URI.create(base + "/models")));
        };
        return send(request.GET().timeout(Duration.ofSeconds(30)).build()).thenApply(this::readModels);
    }

    /** A sensible model from a provider's list, for when the player hasn't chosen one. */
    public static String pick(AiProvider provider, List<String> models) {
        if (models.isEmpty()) {
            return "";
        }
        String[] prefer = switch (provider) {
            case ANTHROPIC -> new String[]{"claude-opus-5-5", "opus", "sonnet"};
            // Fast models suit chat; skip ones made for images, speech or embeddings.
            case GEMINI -> new String[]{"flash", "pro"};
            case OPENAI -> new String[]{"gpt-5-mini", "mini", "gpt"};
        };
        List<String> usable = models.stream().filter(AiClient::chatModel).toList();
        if (usable.isEmpty()) {
            usable = models;
        }
        for (String want : prefer) {
            for (String model : usable) {
                if (model.contains(want) && !model.contains("lite") && !model.contains("preview")) {
                    return model;
                }
            }
        }
        return usable.getFirst();
    }

    private static boolean chatModel(String id) {
        String m = id.toLowerCase(Locale.ROOT);
        for (String no : new String[]{"embed", "tts", "image", "audio", "whisper", "dall-e", "moderation",
                "transcribe", "realtime", "search", "vision", "aqa", "veo", "imagen", "live", "computer"}) {
            if (m.contains(no)) {
                return false;
            }
        }
        return true;
    }

    // ---- Anthropic ---------------------------------------------------------------------

    private HttpRequest anthropic(String system, List<Turn> turns) {
        JsonObject body = new JsonObject();
        body.addProperty("model", model);
        body.addProperty("max_tokens", 16_000);
        body.addProperty("system", system);
        JsonArray messages = new JsonArray();
        for (Turn turn : turns) {
            JsonObject m = new JsonObject();
            m.addProperty("role", turn.fromUser() ? "user" : "assistant");
            m.addProperty("content", turn.text());
            messages.add(m);
        }
        body.add("messages", messages);
        boolean effort = supportsEffort(model);
        if (effort) {
            // Chat is light work: low effort keeps replies quick and cheap.
            JsonObject output = new JsonObject();
            output.addProperty("effort", "low");
            body.add("output_config", output);
        }
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(base + "/messages"))
                .header("content-type", "application/json")
                .header("x-api-key", key)
                .header("anthropic-version", ANTHROPIC_VERSION);
        if (supportsFallbacks(model)) {
            body.addProperty("fallbacks", "default");
            request.header("anthropic-beta", ANTHROPIC_FALLBACK_BETA);
        }
        return request.timeout(Duration.ofSeconds(120))
                .POST(HttpRequest.BodyPublishers.ofString(body.toString(), StandardCharsets.UTF_8))
                .build();
    }

    /** Models that take an effort level: Claude 4.6 and later, except the older Haikus. */
    static boolean supportsEffort(String model) {
        String m = model.toLowerCase(Locale.ROOT);
        return m.matches("claude-(opus|sonnet|fable|mythos)-[4-9].*") && !m.matches("claude-(opus|sonnet)-4-[0-5].*")
                || m.matches("claude-haiku-[5-9].*");
    }

    /** Models whose refusals another model can finish, server-side. */
    static boolean supportsFallbacks(String model) {
        return List.of("claude-fable-5-2", "claude-fable-5-1", "claude-opus-5-5", "claude-opus-5", "claude-sonnet-5-5")
                .contains(model.toLowerCase(Locale.ROOT));
    }

    // ---- Gemini ------------------------------------------------------------------------

    private HttpRequest gemini(String system, List<Turn> turns) {
        JsonObject body = new JsonObject();
        JsonObject instruction = new JsonObject();
        instruction.add("parts", parts(system));
        body.add("systemInstruction", instruction);
        JsonArray contents = new JsonArray();
        for (Turn turn : turns) {
            JsonObject c = new JsonObject();
            c.addProperty("role", turn.fromUser() ? "user" : "model");
            c.add("parts", parts(turn.text()));
            contents.add(c);
        }
        body.add("contents", contents);
        String name = model.startsWith("models/") ? model.substring("models/".length()) : model;
        return HttpRequest.newBuilder(URI.create(base + "/models/" + URLEncoder.encode(name, StandardCharsets.UTF_8)
                        .replace("%2F", "/") + ":generateContent"))
                .header("content-type", "application/json")
                .header("x-goog-api-key", key)
                .timeout(Duration.ofSeconds(120))
                .POST(HttpRequest.BodyPublishers.ofString(body.toString(), StandardCharsets.UTF_8))
                .build();
    }

    private static JsonArray parts(String text) {
        JsonArray parts = new JsonArray();
        JsonObject part = new JsonObject();
        part.addProperty("text", text);
        parts.add(part);
        return parts;
    }

    // ---- OpenAI and compatible ---------------------------------------------------------

    private HttpRequest openAi(String system, List<Turn> turns) {
        JsonObject body = new JsonObject();
        body.addProperty("model", model);
        JsonArray messages = new JsonArray();
        JsonObject sys = new JsonObject();
        sys.addProperty("role", "system");
        sys.addProperty("content", system);
        messages.add(sys);
        for (Turn turn : turns) {
            JsonObject m = new JsonObject();
            m.addProperty("role", turn.fromUser() ? "user" : "assistant");
            m.addProperty("content", turn.text());
            messages.add(m);
        }
        body.add("messages", messages);
        return withBearer(HttpRequest.newBuilder(URI.create(base + "/chat/completions")))
                .header("content-type", "application/json")
                .timeout(Duration.ofSeconds(120))
                .POST(HttpRequest.BodyPublishers.ofString(body.toString(), StandardCharsets.UTF_8))
                .build();
    }

    private HttpRequest.Builder withBearer(HttpRequest.Builder request) {
        return key.isEmpty() ? request : request.header("authorization", "Bearer " + key);
    }

    // ---- Answers -----------------------------------------------------------------------

    static CompletableFuture<JsonObject> send(HttpRequest request) {
        return HTTP.sendAsync(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8))
                .handle((response, error) -> {
                    if (error != null) {
                        Throwable cause = error instanceof CompletionException && error.getCause() != null ? error.getCause() : error;
                        throw new AiException(cause instanceof HttpTimeoutException ? "timeout" : "network",
                                String.valueOf(cause.getMessage()));
                    }
                    JsonObject json;
                    try {
                        JsonElement parsed = JsonParser.parseString(response.body());
                        json = parsed.isJsonObject() ? parsed.getAsJsonObject() : new JsonObject();
                    } catch (RuntimeException e) {
                        json = new JsonObject();
                    }
                    int status = response.statusCode();
                    if (status >= 200 && status < 300) {
                        return json;
                    }
                    String message = errorMessage(json, response.body());
                    throw new AiException(switch (status) {
                        case 400, 404, 422 -> message.toLowerCase(Locale.ROOT).contains("model") ? "bad_model" : "bad_request";
                        case 401, 403 -> "bad_key";
                        case 402 -> "no_credit";
                        case 429 -> "rate_limited";
                        case 529, 503 -> "overloaded";
                        default -> "server";
                    }, message);
                });
    }

    static String errorMessage(JsonObject json, String body) {
        try {
            JsonElement error = json.get("error");
            if (error != null && error.isJsonObject() && error.getAsJsonObject().has("message")) {
                return error.getAsJsonObject().get("message").getAsString();
            }
            if (error != null && error.isJsonPrimitive()) {
                return error.getAsString();
            }
        } catch (RuntimeException ignored) {
            // Fall through to the raw body.
        }
        return body.length() > 300 ? body.substring(0, 300) : body;
    }

    private String readReply(JsonObject json) {
        try {
            String text = switch (provider) {
                case ANTHROPIC -> {
                    String stop = json.has("stop_reason") && !json.get("stop_reason").isJsonNull()
                            ? json.get("stop_reason").getAsString() : "";
                    if (stop.equals("refusal")) {
                        throw new AiException("refused", "");
                    }
                    StringBuilder out = new StringBuilder();
                    for (JsonElement block : json.getAsJsonArray("content")) {
                        JsonObject b = block.getAsJsonObject();
                        if (b.has("type") && b.get("type").getAsString().equals("text")) {
                            out.append(b.get("text").getAsString());
                        }
                    }
                    yield out.toString();
                }
                case GEMINI -> {
                    JsonArray candidates = json.getAsJsonArray("candidates");
                    if (candidates == null || candidates.isEmpty()) {
                        throw new AiException("refused", json.has("promptFeedback") ? json.get("promptFeedback").toString() : "");
                    }
                    JsonObject content = candidates.get(0).getAsJsonObject().getAsJsonObject("content");
                    StringBuilder out = new StringBuilder();
                    if (content != null && content.has("parts")) {
                        for (JsonElement part : content.getAsJsonArray("parts")) {
                            JsonObject p = part.getAsJsonObject();
                            boolean thought = p.has("thought") && p.get("thought").getAsBoolean();
                            if (!thought && p.has("text")) {
                                out.append(p.get("text").getAsString());
                            }
                        }
                    }
                    yield out.toString();
                }
                case OPENAI -> {
                    JsonObject message = json.getAsJsonArray("choices").get(0).getAsJsonObject().getAsJsonObject("message");
                    if (message.has("refusal") && !message.get("refusal").isJsonNull()) {
                        throw new AiException("refused", message.get("refusal").getAsString());
                    }
                    yield message.has("content") && !message.get("content").isJsonNull() ? message.get("content").getAsString() : "";
                }
            };
            text = text.strip();
            if (text.isEmpty()) {
                throw new AiException("empty", "");
            }
            return text;
        } catch (AiException e) {
            throw e;
        } catch (RuntimeException e) {
            throw new AiException("bad_response", String.valueOf(e.getMessage()));
        }
    }

    private List<String> readModels(JsonObject json) {
        List<String> out = new ArrayList<>();
        try {
            if (provider == AiProvider.GEMINI) {
                for (JsonElement element : json.getAsJsonArray("models")) {
                    JsonObject m = element.getAsJsonObject();
                    boolean chat = !m.has("supportedGenerationMethods");
                    if (m.has("supportedGenerationMethods")) {
                        for (JsonElement method : m.getAsJsonArray("supportedGenerationMethods")) {
                            chat |= method.getAsString().equals("generateContent");
                        }
                    }
                    String name = m.get("name").getAsString();
                    if (chat) {
                        out.add(name.startsWith("models/") ? name.substring(7) : name);
                    }
                }
                // Gemini lists oldest first; newer versions are more useful at the top.
                out.sort(Comparator.reverseOrder());
            } else {
                for (JsonElement element : json.getAsJsonArray("data")) {
                    out.add(element.getAsJsonObject().get("id").getAsString());
                }
                if (provider == AiProvider.OPENAI) {
                    out.sort(Comparator.reverseOrder());
                }
            }
        } catch (RuntimeException e) {
            throw new AiException("bad_response", String.valueOf(e.getMessage()));
        }
        return out;
    }

    /**
     * Every API wants turns to alternate and to start with the user. Merges repeated turns
     * from the same side and drops anything before the first user line.
     */
    static List<Turn> tidy(List<Turn> turns) {
        List<Turn> out = new ArrayList<>();
        for (Turn turn : turns) {
            if (turn.text() == null || turn.text().isBlank()) {
                continue;
            }
            if (out.isEmpty() && !turn.fromUser()) {
                continue;
            }
            if (!out.isEmpty() && out.getLast().fromUser() == turn.fromUser()) {
                Turn last = out.removeLast();
                out.add(new Turn(turn.fromUser(), last.text() + "\n" + turn.text()));
            } else {
                out.add(turn);
            }
        }
        return out;
    }
}
