package io.github.efkrdnz.maidlink.test;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpServer;
import io.github.efkrdnz.maidlink.ai.AiClient;
import io.github.efkrdnz.maidlink.ai.AiException;
import io.github.efkrdnz.maidlink.ai.AiProvider;
import io.github.efkrdnz.maidlink.ai.SpeechClient;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;

/** Also runnable without Minecraft. Only synthetic samples and local HTTP are used. */
public final class GeminiListenCheck {
    private static final String MODALITY = "Audio input modality is not enabled for this model";
    private static final String ENDPOINT = "This model only supports Interactions API.";
    private static final String RESPONSE = """
            {"status":"completed","steps":[{"type":"thought","content":[{"type":"text","text":"ignore"}]},
            {"type":"model_output","content":[{"type":"text","text":"Merhaba","annotations":[{"type":"word_info","text":"ignore"}]},
            {"type":"text","text":" dünya!"}]}]}
            """;
    private static final String LIST = """
            {"models":[{"name":"models/gemini-zz-flash-latest"},{"name":"models/gemini-3.8-flash-tts"},
            {"name":"models/gemini-3.1-flash-lite"},{"name":"models/gemini-3.5-transcribe"},
            {"name":"models/gemini-transcribe-1","supportedGenerationMethods":["interactions"]}]}
            """;
    private static final String LEGACY = """
            {"candidates":[{"content":{"parts":[{"text":"Hello"}]}}]}
            """;
    private static final short[] PCM = new short[16640]; // 1040 ms at 16 kHz
    private record Request(String path, String body, boolean auth) {
        JsonObject json() { return JsonParser.parseString(body).getAsJsonObject(); }
    }
    private static void check(boolean ok, String name) {
        if (!ok) throw new AssertionError(name);
    }
    private static String error(String message) {
        return "{\"error\":{\"message\":\"" + message + "\"}}";
    }
    private static void scenario(String model, int status, String rejection, String code) throws Exception {
        var requests = new CopyOnWriteArrayList<Request>();
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        String base = "http://127.0.0.1:" + server.getAddress().getPort() + "/v1beta";
        server.createContext("/", exchange -> {
            String path = exchange.getRequestURI().getPath();
            String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            requests.add(new Request(path, body, "mock".equals(exchange.getRequestHeaders().getFirst("x-goog-api-key"))));
            boolean list = path.equals("/v1beta/models");
            boolean reject = !list && (requests.size() == (model.isEmpty() ? 2 : 1) || code.equals("exhausted"));
            String reply = list ? LIST : reject ? error(rejection) : RESPONSE;
            if (path.endsWith("/chat:generateContent")) reply = LEGACY;
            if (path.endsWith("/tts:generateContent")) {
                reply = LEGACY.replace("\"text\":\"Hello\"", "\"inlineData\":{\"data\":\"AQACAAMA\"}");
            }
            byte[] bytes = reply.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(reject ? status : 200, bytes.length);
            try (var stream = exchange.getResponseBody()) { stream.write(bytes); }
        });
        server.start();
        try {
            var client = new SpeechClient(AiProvider.GEMINI, "mock", base, model, "tts", "");
            try {
                String heard = client.transcribe(PCM).get(5, TimeUnit.SECONDS);
                check(code.isEmpty() && heard.equals("Merhaba dünya!"), "transcript");
            } catch (java.util.concurrent.ExecutionException e) {
                check(AiException.of(e).code.equals(code.equals("exhausted") ? "bad_model" : code), "failure code");
                check(!AiException.of(e).getMessage().contains("mock"), "provider detail leaked");
                check(requests.size() == (model.isEmpty() ? 2 : 1) + (code.equals("exhausted") ? 1 : 0), "retry bound");
                return;
            }
            if (!model.isEmpty()) {
                check(requests.size() == 2 && requests.getFirst().path.endsWith(":generateContent")
                        && requests.getLast().path.equals("/v1beta/interactions"), "endpoint fallback");
                check(requests.getLast().json().getAsJsonArray("input").size() == 2, "general prompt");
                return;
            }
            check(requests.size() == 3 && requests.getFirst().path.equals("/v1beta/models"), "discovery");
            for (int i = 1; i <= 2; i++) {
                Request req = requests.get(i);
                check(req.path.equals("/v1beta/interactions") && req.auth, "dedicated endpoint");
                JsonObject json = req.json();
                check(json.get("model").getAsString().equals(i == 1 ? "gemini-transcribe-1" : "gemini-3.5-transcribe"), "ranking");
                var input = json.getAsJsonArray("input");
                check(input.size() == 1 && !json.get("store").getAsBoolean(), "audio only");
                var audio = input.get(0).getAsJsonObject();
                check(audio.get("type").getAsString().equals("audio") && audio.get("mime_type").getAsString().equals("audio/wav")
                        && java.util.Arrays.equals(Base64.getDecoder().decode(audio.get("data").getAsString()), SpeechClient.wav(PCM)), "unchanged WAV");
            }
            var next = new SpeechClient(AiProvider.GEMINI, "mock", base, "auto", "", "");
            next.transcribe(PCM).get(5, TimeUnit.SECONDS);
            check(requests.size() == 4 && requests.getLast().json().get("model").getAsString().equals("gemini-3.5-transcribe"), "remember success");
            var chat = new AiClient(AiProvider.GEMINI, "mock", "chat", base);
            check(chat.chat("test", List.of(new AiClient.Turn(true, "Hi"))).get(5, TimeUnit.SECONDS).equals("Hello"), "chat");
            check(client.speak("Hi", "Leda").get(5, TimeUnit.SECONDS).length > 0, "tts");
            check(requests.getLast().json().getAsJsonObject("generationConfig").has("speechConfig"), "voice config");
        } finally {
            server.stop(0);
        }
    }

    public static void main(String[] args) throws Exception {
        for (int i = 0; i < PCM.length; i++) PCM[i] = (short) (i % 32767);
        check(SpeechClient.pick(AiProvider.GEMINI, false, List.of("gemini-zz-flash", "gemini-3.1-flash-lite"))
                .equals("gemini-3.1-flash-lite"), "audio model");
        check(SpeechClient.pick(AiProvider.GEMINI, false, List.of("gemini-zz-flash", "gemini-3.8-flash-tts")).isEmpty(), "unknowns");
        scenario("", 400, MODALITY, "");
        scenario("", 400, MODALITY, "exhausted");
        scenario("models/gemini-3.8-flash", 400, MODALITY, "bad_model");
        scenario("models/gemini-3.8-flash", 400, ENDPOINT, "");
        scenario("", 400, "Unknown model mock", "bad_model");
        scenario("gemini-private-mock", 400, "Unknown model mock", "bad_model");
        scenario("", 401, MODALITY, "bad_key");
        scenario("", 429, MODALITY, "rate_limited");
        scenario("", 503, MODALITY, "overloaded");
        System.out.println("GeminiListenCheck PASS");
    }
}
