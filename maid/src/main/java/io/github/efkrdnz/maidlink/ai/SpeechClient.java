package io.github.efkrdnz.maidlink.ai;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jetbrains.annotations.Nullable;

/**
 * A maid's ears and voice on a call: what you say into the microphone, written out (speech to
 * text), and her replies, spoken (text to speech). Gemini and OpenAI (and servers that copy
 * OpenAI's audio API) both do both; Claude doesn't do audio. Sound in and out is 16 kHz, 16-bit
 * mono, as BlockSocial's voice messages.
 */
public final class SpeechClient {
    public static final int RATE = 16_000;
    /** Voices that suit a maid: light, warm and young-sounding. Each maid gets one by her id. */
    public static final List<String> GEMINI_VOICES = List.of("Leda", "Aoede", "Callirrhoe", "Despina", "Laomedeia",
            "Autonoe", "Zephyr", "Kore");
    public static final List<String> OPENAI_VOICES = List.of("nova", "shimmer", "coral", "sage");
    /** How she speaks, for models that take directions. */
    public static final String STYLE = "You are the voice of a devoted young maid talking to her master on the phone. "
            + "Speak warmly and sweetly, politely and a little playfully, at a natural pace, like a cheerful anime maid.";
    private static final String TRANSCRIBE = "Write down exactly what is said in this recording, in the language it "
            + "is spoken in. Reply with only those words: no quotes, notes or descriptions. If nothing is said, "
            + "reply with nothing at all.";

    /** Models picked from the provider's list, per provider and key. */
    private static final Map<String, String> PICKED = new ConcurrentHashMap<>();
    private record Endpoint(String base, String model) {}
    private static final java.util.Set<Endpoint> INTERACTIONS_ONLY = ConcurrentHashMap.newKeySet();
    // Exact IDs only. The chat model list filters out services without generateContent.
    private static final List<String> TRANSCRIBERS = List.of("gemini-transcribe-1", "gemini-3.5-transcribe");
    private static final List<String> LISTEN_ORDER = List.of("gemini-transcribe-1", "gemini-3.5-transcribe",
            "gemini-3.1-flash-lite", "gemini-3.5-flash-lite", "gemini-3.5-flash", "gemini-3.8-flash",
            "gemini-2.5-flash", "gemini-2.5-flash-lite");
    private static final Map<String, List<String>> LISTENERS = new ConcurrentHashMap<>();
    private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger("maidlink");

    private final AiProvider provider;
    private final String key;
    private final String base;
    private final String listenModel;
    private final String speakModel;
    private final String voice;

    public SpeechClient(AiProvider provider, String key, String base, String listenModel, String speakModel, String voice) {
        if (provider == AiProvider.ANTHROPIC) {
            throw new IllegalArgumentException("Claude has no speech API");
        }
        this.provider = provider;
        this.key = key == null ? "" : key.strip();
        String b = base == null || base.isBlank() ? provider.defaultBase : base.strip();
        this.base = b.endsWith("/") ? b.substring(0, b.length() - 1) : b;
        this.listenModel = listenModel == null ? "" : listenModel.strip();
        this.speakModel = speakModel == null ? "" : speakModel.strip();
        this.voice = voice == null ? "" : voice.strip();
    }

    /**
     * The speech service the settings choose, or null for none (voice off, or no Gemini or
     * OpenAI key). "Auto" uses the chat provider if it can, else whichever has a key.
     */
    @Nullable
    public static SpeechClient of(AiSettings settings) {
        AiProvider p = settings.speechProvider();
        if (p == null) {
            return null;
        }
        return new SpeechClient(p, settings.key(p), settings.base(p), settings.listenModel(p), settings.speakModel(p),
                settings.voice);
    }

    public AiProvider provider() {
        return provider;
    }

    /** The voice for a maid: the one chosen in the settings, else one of the list, by her id. */
    public String voiceFor(String maidId) {
        if (!voice.isEmpty()) {
            return voice;
        }
        List<String> voices = provider == AiProvider.GEMINI ? GEMINI_VOICES : OPENAI_VOICES;
        return voices.get(Math.floorMod(maidId.hashCode(), voices.size()));
    }

    // ---- Listening -----------------------------------------------------------------------

    /** What was said in {@code pcm} (16 kHz), or "" if nothing. */
    public CompletableFuture<String> transcribe(short[] pcm) {
        byte[] wav = wav(pcm);
        if (provider == AiProvider.GEMINI) {
            return transcribeGemini(wav).exceptionally(error -> {
                // MaidVoice logs the exception. Provider bodies can echo credentials or input.
                AiException failure = AiException.of(error);
                throw new AiException(failure.code, missingAudio(failure)
                        ? "Audio input modality is not enabled for this model" : "Gemini speech input failed");
            });
        }
        return model(false).thenCompose(model -> AiClient.send(openAiTranscribe(model, wav)).thenApply(json -> json.has("text")
                        ? json.get("text").getAsString().strip() : ""));
    }

    private static boolean missingAudio(AiException failure) {
        return failure.code.equals("bad_model") && failure.detail.strip()
                .matches("(?i)Audio input modality is not enabled for this model[.]?");
    }

    private CompletableFuture<String> transcribeGemini(byte[] wav) {
        if (!listenModel.isEmpty() && !listenModel.equalsIgnoreCase("auto")) {
            return listenGemini(listenModel.replaceFirst("^models/", ""), wav, false);
        }
        String cache = base + "|" + key.hashCode();
        return listeners(cache).thenCompose(models -> listenGemini(models.getFirst(), wav, true)
                .exceptionallyCompose(error -> {
                    AiException failure = AiException.of(error);
                    if (models.size() < 2 || !missingAudio(failure)) {
                        return CompletableFuture.failedFuture(failure);
                    }
                    // One alternate, never recursive. Remember it only after a valid response.
                    List<String> remaining = List.copyOf(models.subList(1, models.size()));
                    return listenGemini(remaining.getFirst(), wav, true).thenApply(text -> {
                        LISTENERS.replace(cache, models, remaining);
                        return text;
                    });
                }));
    }

    private static List<String> rankedListeners(List<String> names) {
        return LISTEN_ORDER.stream().filter(id -> names.contains(id) || names.contains("models/" + id)).toList();
    }

    private CompletableFuture<List<String>> listeners(String cache) {
        if (key.isEmpty()) return CompletableFuture.failedFuture(new AiException("no_key", ""));
        List<String> known = LISTENERS.get(cache);
        if (known != null) return CompletableFuture.completedFuture(known);
        HttpRequest list = HttpRequest.newBuilder(URI.create(base + "/models?pageSize=1000"))
                .header("x-goog-api-key", key).timeout(Duration.ofSeconds(30)).GET().build();
        return AiClient.send(list).thenApply(json -> {
            if (!json.has("models") || !json.get("models").isJsonArray()) {
                throw new AiException("bad_response", "Invalid Gemini model list");
            }
            List<String> names = new java.util.ArrayList<>();
            for (JsonElement item : json.getAsJsonArray("models")) {
                if (item.isJsonObject() && item.getAsJsonObject().has("name")) {
                    names.add(item.getAsJsonObject().get("name").getAsString());
                }
            }
            List<String> ranked = rankedListeners(names);
            if (ranked.isEmpty()) throw new AiException("no_model", "No supported Gemini audio input model listed");
            LISTENERS.put(cache, ranked);
            return ranked;
        });
    }

    private void logAttempt(String model, String endpoint) {
        // Never log a URL, header, recording, transcript or arbitrary config string.
        String id = model.matches("gemini-[a-zA-Z0-9._-]{1,80}") && !model.contains(key) ? model : "[custom]";
        LOG.info("MaidLink Gemini speech input model={} endpoint={}", id, endpoint);
    }

    private CompletableFuture<String> listenGemini(String model, byte[] wav, boolean auto) {
        Endpoint endpoint = new Endpoint(base, model);
        if (TRANSCRIBERS.contains(model) || (auto && model.equals("gemini-3.1-flash-lite")) || INTERACTIONS_ONLY.contains(endpoint)) {
            return interaction(model, wav);
        }
        logAttempt(model, "generateContent");
        // Aliases can move between models. Learn the endpoint from a specific rejection,
        // without resending audio on quota, transport, auth or ordinary model failures.
        return AiClient.send(geminiTranscribe(model, wav)).thenApply(SpeechClient::geminiText)
                .exceptionallyCompose(error -> {
                    AiException failure = AiException.of(error);
                    if (failure.code.equals("bad_model") && failure.detail.strip()
                            .matches("(?i)This model only supports (?:the )?Interactions API[.]?")) {
                        INTERACTIONS_ONLY.add(endpoint);
                        return interaction(model, wav);
                    }
                    return CompletableFuture.failedFuture(failure);
                });
    }

    private CompletableFuture<String> interaction(String model, byte[] wav) {
        logAttempt(model, "interactions");
        JsonObject body = new JsonObject();
        body.addProperty("model", model);
        body.addProperty("store", false);
        JsonArray input = new JsonArray();
        // Dedicated Transcribe accepts audio alone and defaults to verbatim output.
        if (!TRANSCRIBERS.contains(model)) {
            JsonObject instruction = new JsonObject();
            instruction.addProperty("type", "text");
            instruction.addProperty("text", TRANSCRIBE);
            input.add(instruction);
        }
        JsonObject audio = new JsonObject();
        audio.addProperty("type", "audio");
        audio.addProperty("mime_type", "audio/wav");
        audio.addProperty("data", Base64.getEncoder().encodeToString(wav));
        input.add(audio);
        body.add("input", input);
        HttpRequest request = HttpRequest.newBuilder(URI.create(base + "/interactions"))
                .header("content-type", "application/json")
                .header("x-goog-api-key", key)
                .header("Api-Revision", "2026-05-20")
                .timeout(Duration.ofSeconds(60))
                .POST(HttpRequest.BodyPublishers.ofString(body.toString(), StandardCharsets.UTF_8))
                .build();
        return AiClient.send(request).thenApply(SpeechClient::interactionText);
    }

    private static String interactionText(JsonObject json) {
        try {
            if (!"completed".equals(json.get("status").getAsString())) {
                throw new AiException("bad_response", "Transcription did not complete");
            }
            StringBuilder out = new StringBuilder();
            for (JsonElement element : json.getAsJsonArray("steps")) {
                JsonObject step = element.getAsJsonObject();
                if (!"model_output".equals(step.get("type").getAsString())) continue;
                for (JsonElement item : step.getAsJsonArray("content")) {
                    JsonObject part = item.getAsJsonObject();
                    if ("text".equals(part.get("type").getAsString())) {
                        out.append(part.get("text").getAsString());
                    }
                }
            }
            return out.toString().strip();
        } catch (AiException e) {
            throw e;
        } catch (RuntimeException malformed) {
            throw new AiException("bad_response", "Invalid transcription response");
        }
    }

    private HttpRequest geminiTranscribe(String model, byte[] wav) {
        JsonObject body = new JsonObject();
        JsonArray parts = new JsonArray();
        JsonObject text = new JsonObject();
        text.addProperty("text", TRANSCRIBE);
        parts.add(text);
        JsonObject audio = new JsonObject();
        JsonObject inline = new JsonObject();
        inline.addProperty("mimeType", "audio/wav");
        inline.addProperty("data", Base64.getEncoder().encodeToString(wav));
        audio.add("inlineData", inline);
        parts.add(audio);
        JsonObject content = new JsonObject();
        content.addProperty("role", "user");
        content.add("parts", parts);
        JsonArray contents = new JsonArray();
        contents.add(content);
        body.add("contents", contents);
        JsonObject config = new JsonObject();
        config.addProperty("temperature", 0);
        body.add("generationConfig", config);
        return gemini(model, body);
    }

    private static String geminiText(JsonObject json) {
        StringBuilder out = new StringBuilder();
        try {
            for (JsonElement part : json.getAsJsonArray("candidates").get(0).getAsJsonObject()
                    .getAsJsonObject("content").getAsJsonArray("parts")) {
                JsonObject p = part.getAsJsonObject();
                if (p.has("text") && !(p.has("thought") && p.get("thought").getAsBoolean())) {
                    out.append(p.get("text").getAsString());
                }
            }
        } catch (RuntimeException e) {
            return ""; // No candidates: nothing was heard.
        }
        return out.toString().strip();
    }

    private HttpRequest openAiTranscribe(String model, byte[] wav) {
        String boundary = "maidlink" + Long.toHexString(System.nanoTime());
        ByteArrayOutputStream body = new ByteArrayOutputStream(wav.length + 512);
        writeField(body, boundary, "model", model);
        writeField(body, boundary, "response_format", "json");
        String head = "--" + boundary + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\"speech.wav\"\r\n"
                + "Content-Type: audio/wav\r\n\r\n";
        body.writeBytes(head.getBytes(StandardCharsets.UTF_8));
        body.writeBytes(wav);
        body.writeBytes(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
        return bearer(HttpRequest.newBuilder(URI.create(base + "/audio/transcriptions")))
                .header("content-type", "multipart/form-data; boundary=" + boundary)
                .timeout(Duration.ofSeconds(60))
                .POST(HttpRequest.BodyPublishers.ofByteArray(body.toByteArray()))
                .build();
    }

    private static void writeField(ByteArrayOutputStream body, String boundary, String name, String value) {
        body.writeBytes(("--" + boundary + "\r\nContent-Disposition: form-data; name=\"" + name + "\"\r\n\r\n"
                + value + "\r\n").getBytes(StandardCharsets.UTF_8));
    }

    // ---- Speaking ------------------------------------------------------------------------

    /** {@code text} spoken in {@code voice}, as 16 kHz sound. */
    public CompletableFuture<short[]> speak(String text, String voice) {
        return model(true).thenCompose(model -> provider == AiProvider.GEMINI
                ? AiClient.send(geminiSpeak(model, text, voice)).thenApply(SpeechClient::geminiAudio)
                : sendForAudio(openAiSpeak(model, text, voice)).thenApply(pcm -> resample(pcm, 24_000)));
    }

    private HttpRequest geminiSpeak(String model, String text, String voice) {
        JsonObject body = new JsonObject();
        JsonArray parts = new JsonArray();
        JsonObject part = new JsonObject();
        // The speech models take directions in plain words ahead of the line to say.
        part.addProperty("text", STYLE + " Say this:\n" + text);
        parts.add(part);
        JsonObject content = new JsonObject();
        content.addProperty("role", "user");
        content.add("parts", parts);
        JsonArray contents = new JsonArray();
        contents.add(content);
        body.add("contents", contents);
        JsonObject config = new JsonObject();
        JsonArray modalities = new JsonArray();
        modalities.add("AUDIO");
        config.add("responseModalities", modalities);
        JsonObject prebuilt = new JsonObject();
        prebuilt.addProperty("voiceName", voice);
        JsonObject voiceConfig = new JsonObject();
        voiceConfig.add("prebuiltVoiceConfig", prebuilt);
        JsonObject speech = new JsonObject();
        speech.add("voiceConfig", voiceConfig);
        config.add("speechConfig", speech);
        body.add("generationConfig", config);
        return gemini(model, body);
    }

    private static final Pattern RATE_PARAM = Pattern.compile("rate=(\\d+)");

    /** Gemini sends raw 16-bit sound (usually 24 kHz) in base64, with its rate in the type. */
    private static short[] geminiAudio(JsonObject json) {
        try {
            for (JsonElement part : json.getAsJsonArray("candidates").get(0).getAsJsonObject()
                    .getAsJsonObject("content").getAsJsonArray("parts")) {
                JsonObject p = part.getAsJsonObject();
                JsonObject inline = p.has("inlineData") ? p.getAsJsonObject("inlineData")
                        : p.has("inline_data") ? p.getAsJsonObject("inline_data") : null;
                if (inline == null || !inline.has("data")) {
                    continue;
                }
                String type = inline.has("mimeType") ? inline.get("mimeType").getAsString()
                        : inline.has("mime_type") ? inline.get("mime_type").getAsString() : "";
                Matcher rate = RATE_PARAM.matcher(type);
                byte[] bytes = Base64.getDecoder().decode(inline.get("data").getAsString());
                return resample(bytes, rate.find() ? Integer.parseInt(rate.group(1)) : 24_000);
            }
        } catch (RuntimeException e) {
            throw new AiException("bad_response", String.valueOf(e.getMessage()));
        }
        throw new AiException("bad_response", "No audio in the reply");
    }

    private HttpRequest openAiSpeak(String model, String text, String voice) {
        JsonObject body = new JsonObject();
        body.addProperty("model", model);
        body.addProperty("voice", voice);
        body.addProperty("input", text);
        // Raw 24 kHz 16-bit sound: nothing to decode.
        body.addProperty("response_format", "pcm");
        if (model.contains("gpt")) {
            body.addProperty("instructions", STYLE);
        }
        return bearer(HttpRequest.newBuilder(URI.create(base + "/audio/speech")))
                .header("content-type", "application/json")
                .timeout(Duration.ofSeconds(60))
                .POST(HttpRequest.BodyPublishers.ofString(body.toString(), StandardCharsets.UTF_8))
                .build();
    }

    private static CompletableFuture<byte[]> sendForAudio(HttpRequest request) {
        return AiClient.HTTP.sendAsync(request, HttpResponse.BodyHandlers.ofByteArray()).handle((response, error) -> {
            if (error != null) {
                Throwable cause = error instanceof CompletionException && error.getCause() != null ? error.getCause() : error;
                throw new AiException(cause instanceof HttpTimeoutException ? "timeout" : "network",
                        String.valueOf(cause.getMessage()));
            }
            int status = response.statusCode();
            if (status >= 200 && status < 300) {
                return response.body();
            }
            String body = new String(response.body(), StandardCharsets.UTF_8);
            JsonObject json;
            try {
                JsonElement parsed = JsonParser.parseString(body);
                json = parsed.isJsonObject() ? parsed.getAsJsonObject() : new JsonObject();
            } catch (RuntimeException e) {
                json = new JsonObject();
            }
            String message = AiClient.errorMessage(json, body);
            throw new AiException(switch (status) {
                case 400, 404, 422 -> message.toLowerCase(Locale.ROOT).contains("model") ? "bad_model" : "bad_request";
                case 401, 403 -> "bad_key";
                case 402 -> "no_credit";
                case 429 -> "rate_limited";
                case 503, 529 -> "overloaded";
                default -> "server";
            }, message);
        });
    }

    // ---- Models --------------------------------------------------------------------------

    /** The model for listening or speaking: the one set, else one picked from the list. */
    private CompletableFuture<String> model(boolean speaking) {
        String set = speaking ? speakModel : listenModel;
        if (!set.isEmpty()) {
            return CompletableFuture.completedFuture(set);
        }
        String cacheKey = provider + "|" + base + "|" + key.hashCode() + "|" + speaking;
        String known = PICKED.get(cacheKey);
        if (known != null) {
            return CompletableFuture.completedFuture(known);
        }
        return new AiClient(provider, key, "", base).models().thenApply(models -> {
            String picked = pick(provider, speaking, models);
            if (picked.isEmpty()) {
                throw new AiException("no_model", speaking ? "No text-to-speech model" : "No speech-to-text model");
            }
            PICKED.put(cacheKey, picked);
            return picked;
        });
    }

    /** A speech model from a provider's list: "tts" ones for speaking, others for listening. */
    public static String pick(AiProvider provider, boolean speaking, List<String> models) {
        String[] prefer;
        if (provider == AiProvider.GEMINI) {
            if (!speaking) return rankedListeners(models).stream().findFirst().orElse("");
            prefer = new String[]{"flash-preview-tts", "flash-tts", "tts"};
        } else {
            prefer = speaking ? new String[]{"gpt-4o-mini-tts", "mini-tts", "tts"}
                    : new String[]{"gpt-4o-mini-transcribe", "transcribe", "whisper"};
        }
        for (String want : prefer) {
            String best = "";
            for (String model : models) {
                String m = model.toLowerCase(Locale.ROOT);
                if (!m.contains(want)) {
                    continue;
                }
                String id = model.startsWith("models/") ? model.substring("models/".length()) : model;
                // Several fit: the newest-looking name (highest version) wins.
                if (best.isEmpty() || id.compareTo(best) > 0) {
                    best = id;
                }
            }
            if (!best.isEmpty()) {
                return best;
            }
        }
        return "";
    }

    /** Takes away what speech-to-text models sometimes write for silence. */
    public static String cleanTranscript(String text) {
        String said = text == null ? "" : text.strip();
        if (said.startsWith("\"") && said.endsWith("\"") && said.length() > 1) {
            said = said.substring(1, said.length() - 1).strip();
        }
        String lower = said.toLowerCase(java.util.Locale.ROOT).replaceAll("[^\\p{L}\\p{N} ]", "").strip();
        if (lower.isEmpty() || lower.equals("silence") || lower.equals("no speech") || lower.equals("nothing")
                || lower.equals("inaudible") || lower.equals("music")) {
            return "";
        }
        return said;
    }

    /** The words of a reply, without what can't be said aloud: *actions*, emoji and such. */
    public static String sayable(String text) {
        String out = text.replaceAll("\\*[^*]{0,80}\\*", " ")
                .replaceAll("[\\p{So}\\p{Cn}\\x{1F000}-\\x{1FAFF}\\x{2600}-\\x{27BF}\\x{FE0F}]", " ")
                .replaceAll("[~♪♡♥☆★]+", " ")
                .replaceAll("\\s+", " ")
                .strip();
        return out.replaceAll("[\\p{P}\\s]", "").isEmpty() ? "" : out;
    }

    // ---- Plumbing ------------------------------------------------------------------------

    private HttpRequest gemini(String model, JsonObject body) {
        String name = model.startsWith("models/") ? model.substring("models/".length()) : model;
        return HttpRequest.newBuilder(URI.create(base + "/models/" + URLEncoder.encode(name, StandardCharsets.UTF_8)
                        .replace("%2F", "/") + ":generateContent"))
                .header("content-type", "application/json")
                .header("x-goog-api-key", key)
                .timeout(Duration.ofSeconds(60))
                .POST(HttpRequest.BodyPublishers.ofString(body.toString(), StandardCharsets.UTF_8))
                .build();
    }

    private HttpRequest.Builder bearer(HttpRequest.Builder request) {
        return key.isEmpty() ? request : request.header("authorization", "Bearer " + key);
    }

    /** A WAV file of 16 kHz 16-bit mono sound. */
    public static byte[] wav(short[] pcm) {
        ByteBuffer out = ByteBuffer.allocate(44 + pcm.length * 2).order(ByteOrder.LITTLE_ENDIAN);
        out.put("RIFF".getBytes(StandardCharsets.US_ASCII)).putInt(36 + pcm.length * 2)
                .put("WAVE".getBytes(StandardCharsets.US_ASCII))
                .put("fmt ".getBytes(StandardCharsets.US_ASCII)).putInt(16).putShort((short) 1).putShort((short) 1)
                .putInt(RATE).putInt(RATE * 2).putShort((short) 2).putShort((short) 16)
                .put("data".getBytes(StandardCharsets.US_ASCII)).putInt(pcm.length * 2);
        for (short s : pcm) {
            out.putShort(s);
        }
        return out.array();
    }

    /** Raw little-endian 16-bit mono sound at {@code rate}, brought to 16 kHz. */
    public static short[] resample(byte[] bytes, int rate) {
        int n = bytes.length / 2;
        short[] in = new short[n];
        ByteBuffer.wrap(bytes, 0, n * 2).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(in);
        if (rate == RATE || n == 0) {
            return in;
        }
        int outLength = (int) ((long) n * RATE / rate);
        short[] out = new short[outLength];
        double step = rate / (double) RATE;
        for (int i = 0; i < outLength; i++) {
            double at = i * step;
            int a = (int) at;
            int b = Math.min(n - 1, a + 1);
            double f = at - a;
            out[i] = (short) Math.round(in[a] * (1 - f) + in[b] * f);
        }
        return out;
    }
}
