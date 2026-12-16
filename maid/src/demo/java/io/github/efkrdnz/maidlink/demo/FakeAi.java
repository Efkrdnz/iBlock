package io.github.efkrdnz.maidlink.demo;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

/**
 * Development only: a pretend OpenAI-compatible server on this computer. It answers from the
 * status note the mod sends, so the screenshots show what a real model is told, without a key.
 */
final class FakeAi {
    private FakeAi() {
    }

    static int start() throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/chat/completions", exchange -> {
            JsonObject body = JsonParser.parseString(new String(exchange.getRequestBody().readAllBytes(),
                    StandardCharsets.UTF_8)).getAsJsonObject();
            JsonArray messages = body.getAsJsonArray("messages");
            String last = messages.get(messages.size() - 1).getAsJsonObject().get("content").getAsString();
            try {
                Thread.sleep(700);
            } catch (InterruptedException ignored) {
            }
            JsonObject message = new JsonObject();
            message.addProperty("role", "assistant");
            message.addProperty("content", answer(last));
            JsonObject choice = new JsonObject();
            choice.add("message", message);
            JsonArray choices = new JsonArray();
            choices.add(choice);
            JsonObject out = new JsonObject();
            out.add("choices", choices);
            byte[] bytes = out.toString().getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("content-type", "application/json");
            exchange.sendResponseHeaders(200, bytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(bytes);
            }
        });
        // Speech: what you "said" is always the same question, and her voice is a hum in syllables.
        server.createContext("/v1/models", exchange -> send(exchange, "application/json",
                "{\"data\":[{\"id\":\"maid-demo\"},{\"id\":\"maid-demo-transcribe\"},{\"id\":\"maid-demo-tts\"}]}"
                        .getBytes(StandardCharsets.UTF_8)));
        server.createContext("/v1/audio/transcriptions", exchange -> {
            exchange.getRequestBody().readAllBytes();
            pause(500);
            send(exchange, "application/json", "{\"text\":\"Mia, are you hungry? There's bread in the chest.\"}"
                    .getBytes(StandardCharsets.UTF_8));
        });
        server.createContext("/v1/audio/speech", exchange -> {
            exchange.getRequestBody().readAllBytes();
            pause(600);
            int n = 24_000 * 4;
            byte[] pcm = new byte[n * 2];
            for (int i = 0; i < n; i++) {
                double syllable = Math.max(0, Math.sin(i * Math.PI / 4800.0));
                short v = (short) (9000 * syllable * Math.sin(i * 2 * Math.PI * (260 + 40 * Math.sin(i / 9000.0)) / 24_000));
                pcm[i * 2] = (byte) v;
                pcm[i * 2 + 1] = (byte) (v >> 8);
            }
            send(exchange, "application/octet-stream", pcm);
        });
        server.start();
        return server.getAddress().getPort();
    }

    private static void pause(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException ignored) {
        }
    }

    private static void send(com.sun.net.httpserver.HttpExchange exchange, String type, byte[] bytes) throws IOException {
        exchange.getResponseHeaders().add("content-type", type);
        exchange.sendResponseHeaders(200, bytes.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
        }
    }

    /** Takes the text after a label on one line of the status note. */
    private static String line(String status, String label) {
        for (String l : status.split("\n")) {
            if (l.startsWith(label)) {
                String v = l.substring(label.length()).strip();
                return v.endsWith(".") ? v.substring(0, v.length() - 1) : v;
            }
        }
        return "";
    }

    private static String answer(String turn) {
        // A real model words things its own way; this one just tidies the status note's counts.
        turn = turn.replaceAll(" \\(nearest \\d+ blocks?\\)", "").replaceAll(" ×1(?!\\d)", "");
        int split = turn.lastIndexOf("\n\n");
        String status = split < 0 ? "" : turn.substring(0, split);
        String said = (split < 0 ? turn : turn.substring(split + 2)).toLowerCase(Locale.ROOT);
        if (said.contains("video call")) {
            String where = line(status, "Where:");
            String biome = where.split(", ").length > 4 ? where.split(", ")[3].split("\\.")[0] : "out here";
            return "Master! You called! I'm in the " + biome.toLowerCase(Locale.ROOT) + " with my "
                    + line(status, "In your hands:").replaceAll(" \\(.*\\)", "").toLowerCase(Locale.ROOT) + ". What do you need?";
        }
        if (said.contains("hungry")) {
            return "A little, Master! I'll fetch some bread from the chest. Thank you for thinking of me!";
        }
        if (said.contains("bag") || said.contains("carry")) {
            String bag = line(status, "Backpack");
            bag = bag.substring(bag.indexOf(':') + 1).strip();
            return "Let me check... I have " + bag + ". Shall I bring you some bread?";
        }
        if (said.contains("danger") || said.contains("around")) {
            String monsters = line(status, "Monsters within 16 blocks:");
            return (monsters.equals("none") ? "No monsters around" : "Careful: " + monsters) + ". Just a "
                    + line(status, "Other creatures within 16 blocks:").toLowerCase(Locale.ROOT) + " grazing nearby. All peaceful!";
        }
        if (said.contains("sit") || said.contains("wait") || said.contains("stay")) {
            return "[sit] Of course, Master. I'll sit right here and wait for you.";
        }
        if (said.contains("wheat") || said.contains("crop") || said.contains("farm")) {
            String blocks = line(status, "Blocks around you:");
            int crops = blocks.indexOf("crops:");
            return crops < 0 ? "I don't see any crops right here." :
                    "Yes, it's right next to me: " + blocks.substring(crops + 7) + ". I'll harvest the ripe ones soon.";
        }
        return "Yes, Master!";
    }
}
