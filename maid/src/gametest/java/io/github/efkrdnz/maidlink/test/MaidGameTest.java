package io.github.efkrdnz.maidlink.test;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.init.InitEntities;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.authlib.GameProfile;
import com.sun.net.httpserver.HttpServer;
import io.github.efkrdnz.maidlink.ai.AiClient;
import io.github.efkrdnz.maidlink.ai.AiException;
import io.github.efkrdnz.maidlink.ai.AiProvider;
import io.github.efkrdnz.maidlink.ai.AiSettings;
import io.github.efkrdnz.maidlink.client.messages.MaidInputs;
import io.github.efkrdnz.maidlink.ai.MaidBrain;
import io.github.efkrdnz.maidlink.ai.SpeechClient;
import io.github.efkrdnz.maidlink.ai.SpeechGate;
import io.github.efkrdnz.maidlink.server.MaidServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Blocks;
import net.minecraft.block.CropBlock;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;

/** Runs on a real server with Touhou Little Maid: ./gradlew :maid:runGametest */
public class MaidGameTest implements FabricGameTest {
    private static ServerPlayerEntity owner(TestContext ctx, String name) {
        ServerPlayerEntity player = FakePlayer.get(ctx.getWorld(), new GameProfile(UUID.randomUUID(), name));
        BlockPos at = ctx.getAbsolutePos(new BlockPos(1, 2, 1));
        player.refreshPositionAndAngles(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 0, 0);
        return player;
    }

    private static EntityMaid maid(TestContext ctx, ServerPlayerEntity owner) {
        EntityMaid maid = ctx.spawnEntity(InitEntities.MAID, new BlockPos(3, 2, 3));
        maid.setOwnerUuid(owner.getUuid());
        maid.setTamed(true, true);
        if (MaidServer.find(ctx.getWorld().getServer(), maid.getUuid()) == null) {
            throw new AssertionError("Not findable: alive=" + maid.isAlive() + " removed=" + maid.getRemovalReason()
                    + " lookup=" + ctx.getWorld().getEntity(maid.getUuid()) + " health=" + maid.getHealth());
        }
        return maid;
    }

    private static JsonObject id(EntityMaid maid) {
        JsonObject args = new JsonObject();
        args.addProperty("maid", maid.getUuid().toString());
        return args;
    }

    private static boolean hasId(JsonArray array, String id) {
        for (JsonElement e : array) {
            if (e.getAsJsonObject().get("id").getAsString().equals(id)) {
                return true;
            }
        }
        return false;
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void contextKnowsInventoryAndSurroundings(TestContext ctx) {
        MaidServer.forgetCooldowns();
        ServerPlayerEntity player = owner(ctx, "Master");
        EntityMaid maid = maid(ctx, player);
        maid.equipStack(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
        maid.getMaidInv().setStackInSlot(0, new ItemStack(Items.BREAD, 5));
        maid.getMaidInv().setStackInSlot(1, new ItemStack(Items.BREAD, 3));
        maid.getMaidInv().setStackInSlot(2, new ItemStack(Items.DIAMOND, 2));
        ctx.setBlockState(new BlockPos(0, 2, 4), Blocks.CHEST);
        ctx.setBlockState(new BlockPos(0, 1, 0), Blocks.FARMLAND);
        ctx.setBlockState(new BlockPos(0, 2, 0), Blocks.WHEAT.getDefaultState().with(CropBlock.AGE, 7));
        ctx.spawnEntity(EntityType.ZOMBIE, new BlockPos(4, 2, 4)).setAiDisabled(true);
        ctx.spawnEntity(EntityType.COW, new BlockPos(2, 2, 4)).setAiDisabled(true);

        JsonObject s = MaidServer.dispatch(player, "context", id(maid));
        ctx.assertTrue(s.get("live").getAsBoolean(), "Context should be live");
        ctx.assertTrue(hasId(s.getAsJsonArray("hands"), "minecraft:iron_sword"), "Sword in hand missing: " + s.get("hands"));
        int bread = 0;
        for (JsonElement e : s.getAsJsonArray("inventory")) {
            JsonObject o = e.getAsJsonObject();
            if (o.get("id").getAsString().equals("minecraft:bread")) {
                bread = o.get("count").getAsInt();
            }
        }
        ctx.assertTrue(bread == 8, "Bread stacks should merge to 8, got " + bread);
        ctx.assertTrue(hasId(s.getAsJsonArray("inventory"), "minecraft:diamond"), "Diamonds missing");
        JsonObject nearby = s.getAsJsonObject("nearby");
        ctx.assertTrue(hasId(nearby.getAsJsonArray("hostile"), "minecraft:zombie"), "Zombie not seen: " + nearby);
        ctx.assertTrue(hasId(nearby.getAsJsonArray("creatures"), "minecraft:cow"), "Cow not seen: " + nearby);
        ctx.assertTrue(hasId(s.getAsJsonArray("blocks"), "minecraft:chest"), "Chest not seen: " + s.get("blocks"));
        ctx.assertTrue(s.getAsJsonObject("owner").get("sameDim").getAsBoolean(), "Owner should be here");

        // What the model reads mentions all of it in plain words.
        String status = MaidBrain.status(s, System.currentTimeMillis());
        for (String word : new String[]{"Iron Sword", "Bread", "Diamond", "Zombie", "Cow", "Chest"}) {
            ctx.assertTrue(status.contains(word), "Status note lacks " + word + ":\n" + status);
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void sitStandSayAndList(TestContext ctx) {
        MaidServer.forgetCooldowns();
        ServerPlayerEntity player = owner(ctx, "Master2");
        EntityMaid maid = maid(ctx, player);

        JsonObject args = id(maid);
        args.addProperty("action", "sit");
        MaidServer.dispatch(player, "act", args);
        ctx.assertTrue(maid.isMaidInSittingPose(), "She should sit");
        args.addProperty("action", "stand");
        MaidServer.forgetCooldowns();
        MaidServer.dispatch(player, "act", args);
        ctx.assertFalse(maid.isMaidInSittingPose(), "She should stand");

        JsonObject say = id(maid);
        say.addProperty("text", "Hello, Master!");
        ctx.assertTrue(MaidServer.dispatch(player, "say", say).get("shown").getAsBoolean(), "Bubble should show");

        JsonArray maids = MaidServer.dispatch(player, "maids", new JsonObject()).getAsJsonArray("maids");
        ctx.assertTrue(maids.size() >= 1 && hasId(maids, maid.getUuid().toString()), "Maid not listed: " + maids);
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void strangersCannotUseHer(TestContext ctx) {
        MaidServer.forgetCooldowns();
        ServerPlayerEntity player = owner(ctx, "Master3");
        ServerPlayerEntity stranger = owner(ctx, "Stranger");
        EntityMaid maid = maid(ctx, player);
        for (String action : new String[]{"context", "say", "act"}) {
            JsonObject args = id(maid);
            args.addProperty("text", "hi");
            args.addProperty("action", "sit");
            String refusal = "none";
            try {
                MaidServer.dispatch(stranger, action, args);
            } catch (MaidServer.Refused refused) {
                refusal = refused.getMessage();
            }
            ctx.assertTrue(refusal.equals("not_yours"), "Stranger's " + action + " gave: " + refusal);
            MaidServer.forgetCooldowns();
        }
        ctx.assertFalse(maid.isMaidInSittingPose(), "Stranger made her sit");
        ctx.assertTrue(MaidServer.dispatch(stranger, "maids", new JsonObject()).getAsJsonArray("maids").isEmpty(),
                "Stranger sees someone else's maid");
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void replyTagsAreParsed(TestContext ctx) {
        MaidBrain.Reply reply = MaidBrain.parse("Of course, Master! [sit]\n[Status: ignore]");
        ctx.assertTrue(reply.text().equals("Of course, Master!"), "Text was: " + reply.text());
        ctx.assertTrue(reply.actions().equals(List.of("sit")), "Actions were: " + reply.actions());
        ctx.assertTrue(MaidBrain.parse("Just chatting.").actions().isEmpty(), "No tags expected");
        ctx.complete();
    }

    // ---- The three AI formats, against a pretend server on this computer -----------

    private record Fake(HttpServer server, AtomicReference<String> lastBody, AtomicReference<String> lastPath,
                        AtomicReference<String> lastKey) {
        String base() {
            return "http://127.0.0.1:" + server.getAddress().getPort();
        }
    }

    private static Fake fake(int status, String reply) throws IOException {
        return fake(status, reply.getBytes(StandardCharsets.UTF_8), "application/json");
    }

    private static Fake fake(int status, byte[] reply, String type) throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        AtomicReference<String> body = new AtomicReference<>("");
        AtomicReference<String> path = new AtomicReference<>("");
        AtomicReference<String> key = new AtomicReference<>("");
        server.createContext("/", exchange -> {
            body.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            path.set(exchange.getRequestURI().getPath());
            String k = exchange.getRequestHeaders().getFirst("x-api-key");
            if (k == null) k = exchange.getRequestHeaders().getFirst("x-goog-api-key");
            if (k == null) k = exchange.getRequestHeaders().getFirst("authorization");
            key.set(k == null ? "" : k);
            byte[] bytes = reply;
            exchange.getResponseHeaders().add("content-type", type);
            exchange.sendResponseHeaders(status, bytes.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(bytes);
            }
        });
        server.start();
        return new Fake(server, body, path, key);
    }

    private static final List<AiClient.Turn> TURNS = List.of(
            new AiClient.Turn(false, "(dropped: before the first user turn)"),
            new AiClient.Turn(true, "Hi"),
            new AiClient.Turn(true, "What's in your bag?"));

    private static String call(Fake fake, AiProvider provider, String model) throws Exception {
        try {
            return new AiClient(provider, "test-key", model, fake.base()).chat("You are a maid.", TURNS)
                    .get(10, TimeUnit.SECONDS);
        } finally {
            fake.server().stop(0);
        }
    }

    private static String failure(Fake fake, AiProvider provider, String model) {
        try {
            call(fake, provider, model);
            return "none";
        } catch (Exception e) {
            return AiException.of(e).code;
        }
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void claudeFormat(TestContext ctx) throws Exception {
        Fake fake = fake(200, "{\"content\":[{\"type\":\"thinking\",\"thinking\":\"\"},"
                + "{\"type\":\"text\",\"text\":\"Bread and diamonds!\"}],\"stop_reason\":\"end_turn\"}");
        String reply = call(fake, AiProvider.ANTHROPIC, "claude-opus-5-5");
        ctx.assertTrue(reply.equals("Bread and diamonds!"), "Reply was: " + reply);
        ctx.assertTrue(fake.lastPath().get().endsWith("/messages"), "Path was " + fake.lastPath().get());
        ctx.assertTrue(fake.lastKey().get().equals("test-key"), "Key header missing");
        JsonObject body = JsonParser.parseString(fake.lastBody().get()).getAsJsonObject();
        ctx.assertTrue(body.get("system").getAsString().equals("You are a maid."), "System prompt missing");
        JsonArray messages = body.getAsJsonArray("messages");
        ctx.assertTrue(messages.size() == 1, "Turns should merge into one user turn: " + messages);
        ctx.assertTrue(body.getAsJsonObject("output_config").get("effort").getAsString().equals("low"), "Effort missing");
        ctx.assertTrue(body.get("fallbacks").getAsString().equals("default"), "Fallbacks missing");
        ctx.assertFalse(body.has("temperature"), "Temperature must not be sent");

        String refused = failure(fake(200, "{\"content\":[],\"stop_reason\":\"refusal\"}"), AiProvider.ANTHROPIC, "claude-opus-5-5");
        ctx.assertTrue(refused.equals("refused"), "Refusal code was " + refused);
        String badKey = failure(fake(401, "{\"type\":\"error\",\"error\":{\"type\":\"authentication_error\",\"message\":\"invalid x-api-key\"}}"),
                AiProvider.ANTHROPIC, "claude-opus-5-5");
        ctx.assertTrue(badKey.equals("bad_key"), "401 code was " + badKey);
        String busy = failure(fake(529, "{\"type\":\"error\",\"error\":{\"type\":\"overloaded_error\",\"message\":\"Overloaded\"}}"),
                AiProvider.ANTHROPIC, "claude-opus-5-5");
        ctx.assertTrue(busy.equals("overloaded"), "529 code was " + busy);
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void geminiFormat(TestContext ctx) throws Exception {
        Fake fake = fake(200, "{\"candidates\":[{\"content\":{\"role\":\"model\",\"parts\":["
                + "{\"text\":\"thinking...\",\"thought\":true},{\"text\":\"Some bread.\"}]}}]}");
        String reply = call(fake, AiProvider.GEMINI, "gemini-flash-latest");
        ctx.assertTrue(reply.equals("Some bread."), "Reply was: " + reply);
        ctx.assertTrue(fake.lastPath().get().endsWith("/models/gemini-flash-latest:generateContent"), "Path was " + fake.lastPath().get());
        JsonObject body = JsonParser.parseString(fake.lastBody().get()).getAsJsonObject();
        ctx.assertTrue(body.has("systemInstruction"), "systemInstruction missing");
        String noModel = failure(fake(404, "{\"error\":{\"code\":404,\"message\":\"models/x is not found\"}}"), AiProvider.GEMINI, "x");
        ctx.assertTrue(noModel.equals("bad_model"), "404 code was " + noModel);
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void openAiFormat(TestContext ctx) throws Exception {
        Fake fake = fake(200, "{\"choices\":[{\"message\":{\"role\":\"assistant\",\"content\":\"Bread, Master.\"}}]}");
        String reply = call(fake, AiProvider.OPENAI, "gpt-5-mini");
        ctx.assertTrue(reply.equals("Bread, Master."), "Reply was: " + reply);
        ctx.assertTrue(fake.lastPath().get().endsWith("/chat/completions"), "Path was " + fake.lastPath().get());
        ctx.assertTrue(fake.lastKey().get().equals("Bearer test-key"), "Bearer missing: " + fake.lastKey().get());
        JsonObject body = JsonParser.parseString(fake.lastBody().get()).getAsJsonObject();
        ctx.assertTrue(body.getAsJsonArray("messages").get(0).getAsJsonObject().get("role").getAsString().equals("system"),
                "System message first");
        String limited = failure(fake(429, "{\"error\":{\"message\":\"Rate limit\"}}"), AiProvider.OPENAI, "gpt-5-mini");
        ctx.assertTrue(limited.equals("rate_limited"), "429 code was " + limited);
        ctx.assertTrue(AiClient.pick(AiProvider.OPENAI, List.of("text-embedding-3", "gpt-5-mini", "dall-e-3")).equals("gpt-5-mini"),
                "Picked the wrong model");
        ctx.assertTrue(AiClient.pick(AiProvider.ANTHROPIC, List.of("claude-haiku-5-5", "claude-opus-5-5")).equals("claude-opus-5-5"),
                "Picked the wrong Claude");
        ctx.complete();
    }

    // ---- Talking out loud: speech to text and text to speech ----------------------

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void geminiInteractionSpeech(TestContext ctx) throws Exception {
        String rejected = """
                {"error":{"message":"This model only supports Interactions API."}}
                """;
        String answer = """
                {"status":"completed","steps":[
                  {"type":"user_input","content":[{"type":"text","text":"ignore prompt"}]},
                  {"type":"thought","content":[{"type":"text","text":"ignore reasoning"}]},
                  {"type":"model_output","content":[{"type":"text","text":" Merhaba "},{"type":"text","text":"dünya! "}]}]}
                """;
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        var paths = new java.util.concurrent.CopyOnWriteArrayList<String>();
        var requests = new java.util.concurrent.CopyOnWriteArrayList<String>();
        var headers = new java.util.concurrent.CopyOnWriteArrayList<com.sun.net.httpserver.Headers>();
        server.createContext("/", exchange -> {
            String path = exchange.getRequestURI().getPath();
            paths.add(exchange.getRequestMethod() + " " + path);
            headers.add(exchange.getRequestHeaders());
            requests.add(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            String result = switch (path) {
                case "/v1beta/models" -> "{\"models\":[{\"name\":\"models/gemini-3.8-flash\"}]}";
                case "/v1beta/interactions" -> answer;
                default -> rejected;
            };
            byte[] data = result.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(result.equals(rejected) ? 400 : 200, data.length);
            try (var out = exchange.getResponseBody()) { out.write(data); }
        });
        server.start();
        short[] pcm = tone(40640);
        try {
            String base = "http://127.0.0.1:" + server.getAddress().getPort() + "/v1beta/";
            for (String model : List.of("", "models/gemini-3.8-flash")) {
                var client = new SpeechClient(AiProvider.GEMINI, "mock", base, model, "", "");
                ctx.assertTrue(client.transcribe(pcm).get(10, TimeUnit.SECONDS).equals("Merhaba dünya!"), "Transcript");
            }
        } finally {
            server.stop(0);
        }
        ctx.assertTrue(paths.equals(List.of("GET /v1beta/models", "POST /v1beta/models/gemini-3.8-flash:generateContent",
                "POST /v1beta/interactions", "POST /v1beta/interactions")), "Routing: " + paths);
        var h = headers.get(2);
        ctx.assertTrue("mock".equals(h.getFirst("x-goog-api-key")) && "2026-05-20".equals(h.getFirst("Api-Revision"))
                && "application/json".equals(h.getFirst("Content-Type")), "Interaction headers");
        JsonObject body = JsonParser.parseString(requests.get(2)).getAsJsonObject();
        JsonArray input = body.getAsJsonArray("input");
        JsonObject audio = input.get(1).getAsJsonObject();
        ctx.assertTrue(body.get("model").getAsString().equals("gemini-3.8-flash") && !body.get("store").getAsBoolean()
                && input.size() == 2 && input.get(0).getAsJsonObject().get("text").getAsString().contains("exactly")
                && audio.get("type").getAsString().equals("audio") && audio.get("mime_type").getAsString().equals("audio/wav"), "Input");
        byte[] wav = java.util.Base64.getDecoder().decode(audio.get("data").getAsString());
        var buffer = java.nio.ByteBuffer.wrap(wav).order(java.nio.ByteOrder.LITTLE_ENDIAN);
        ctx.assertTrue(wav.length == 44 + pcm.length * 2 && buffer.getInt(24) == 16000 && buffer.getShort(22) == 1
                && buffer.getShort(34) == 16 && buffer.getInt(40) == pcm.length * 2
                && buffer.position(44).asShortBuffer().equals(java.nio.ShortBuffer.wrap(pcm)), "WAV samples");
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void geminiNoSpeechRetry(TestContext ctx) throws Exception {
        for (int status : List.of(400, 401, 429, 503)) {
            Fake mock = fake(status, status == 400 ? "Unknown model" : "This model only supports Interactions API.");
            try {
                new SpeechClient(AiProvider.GEMINI, "mock", mock.base(), "other", "", "")
                        .transcribe(tone(80)).get(10, TimeUnit.SECONDS);
                ctx.assertTrue(false, "Expected HTTP error");
            } catch (java.util.concurrent.ExecutionException e) {
                ctx.assertTrue(mock.lastPath().get().endsWith(":generateContent"), "Unexpected fallback " + status);
                if (status == 429) ctx.assertTrue(AiException.of(e).code.equals("rate_limited"), "Lost quota error");
            } finally {
                mock.server().stop(0);
            }
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void microphoneSelection(TestContext ctx) throws Exception {
        class Input extends javax.sound.sampled.Mixer.Info {
            Input(String name) { super(name, "Test", "Synthetic", "1"); }
        }
        var desk = new Input("Desk");
        var headset = new Input("Headset");
        var speaker = new Input("Playback");
        var choices = MaidInputs.devices(new Input[]{desk, speaker, headset}, info -> info != speaker);
        ctx.assertTrue(choices.size() == 2 && MaidInputs.resolve(choices, "") == null, "System default");
        var file = java.nio.file.Files.createTempFile("maid-input", ".json");
        try {
            java.nio.file.Files.writeString(file, "{}");
            var settings = AiSettings.load(file);
            ctx.assertTrue(settings.microphone.isEmpty(), "Older settings should use System Default");
            settings.microphone = choices.get(1).id();
            settings.save(file);
            String id = AiSettings.load(file).microphone;
            var reordered = MaidInputs.devices(new Input[]{headset, desk}, info -> true);
            ctx.assertTrue(MaidInputs.resolve(reordered, id) == headset, "Selection lost after reorder");
            ctx.assertTrue(MaidInputs.resolve(choices.subList(0, 1), id) == null, "Missing device fallback");
            ctx.assertTrue(MaidInputs.resolve(choices, id) == headset, "Reconnect");
        } finally {
            java.nio.file.Files.deleteIfExists(file);
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void geminiAutoAudio(TestContext ctx) throws Exception {
        GeminiListenCheck.main(new String[0]);
        ctx.complete();
    }

    /** A short tone, as 16 kHz sound. */
    private static short[] tone(int samples) {
        short[] pcm = new short[samples];
        for (int i = 0; i < samples; i++) {
            pcm[i] = (short) (8000 * Math.sin(i * 2 * Math.PI * 440 / 16000));
        }
        return pcm;
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void geminiSpeech(TestContext ctx) throws Exception {
        // Listening: the recording goes as a WAV inside the request, and the words come back as text.
        Fake ears = fake(200, "{\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"Where are you?\"}]}}]}");
        String heard;
        try {
            heard = new SpeechClient(AiProvider.GEMINI, "test-key", ears.base(), "gemini-flash-latest", "", "")
                    .transcribe(tone(8000)).get(10, TimeUnit.SECONDS);
        } finally {
            ears.server().stop(0);
        }
        ctx.assertTrue(heard.equals("Where are you?"), "Heard: " + heard);
        ctx.assertTrue(ears.lastPath().get().endsWith("/models/gemini-flash-latest:generateContent"), "Path was " + ears.lastPath().get());
        JsonObject body = JsonParser.parseString(ears.lastBody().get()).getAsJsonObject();
        JsonObject inline = body.getAsJsonArray("contents").get(0).getAsJsonObject().getAsJsonArray("parts").get(1)
                .getAsJsonObject().getAsJsonObject("inlineData");
        ctx.assertTrue(inline.get("mimeType").getAsString().equals("audio/wav"), "Not sent as WAV");
        byte[] wav = java.util.Base64.getDecoder().decode(inline.get("data").getAsString());
        ctx.assertTrue(wav.length == 44 + 16000 && new String(wav, 0, 4, StandardCharsets.US_ASCII).equals("RIFF"),
                "Bad WAV: " + wav.length + " bytes");

        // Speaking: 24 kHz sound in base64 comes back as 16 kHz.
        byte[] raw = new byte[2400 * 2];
        for (int i = 0; i < 2400; i++) {
            short v = (short) (i * 10);
            raw[i * 2] = (byte) v;
            raw[i * 2 + 1] = (byte) (v >> 8);
        }
        Fake voice = fake(200, "{\"candidates\":[{\"content\":{\"parts\":[{\"inlineData\":{\"mimeType\":"
                + "\"audio/L16;codec=pcm;rate=24000\",\"data\":\"" + java.util.Base64.getEncoder().encodeToString(raw) + "\"}}]}}]}");
        short[] said;
        try {
            said = new SpeechClient(AiProvider.GEMINI, "test-key", voice.base(), "", "gemini-2.5-flash-preview-tts", "")
                    .speak("Right here, Master!", "Leda").get(10, TimeUnit.SECONDS);
        } finally {
            voice.server().stop(0);
        }
        ctx.assertTrue(said.length == 1600, "Expected 1600 samples at 16 kHz, got " + said.length);
        ctx.assertTrue(Math.abs(said[800] - 12000) <= 20, "Resampled wrong: " + said[800]);
        JsonObject asked = JsonParser.parseString(voice.lastBody().get()).getAsJsonObject().getAsJsonObject("generationConfig");
        ctx.assertTrue(asked.getAsJsonArray("responseModalities").get(0).getAsString().equals("AUDIO"), "Audio not asked for");
        ctx.assertTrue(asked.getAsJsonObject("speechConfig").getAsJsonObject("voiceConfig").getAsJsonObject("prebuiltVoiceConfig")
                .get("voiceName").getAsString().equals("Leda"), "Voice missing");
        ctx.assertTrue(voice.lastBody().get().contains("Right here, Master!"), "Line to say missing");
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void openAiSpeech(TestContext ctx) throws Exception {
        Fake ears = fake(200, "{\"text\":\" Sit down, please. \"}");
        String heard;
        try {
            heard = new SpeechClient(AiProvider.OPENAI, "test-key", ears.base(), "gpt-4o-mini-transcribe", "", "")
                    .transcribe(tone(4000)).get(10, TimeUnit.SECONDS);
        } finally {
            ears.server().stop(0);
        }
        ctx.assertTrue(heard.equals("Sit down, please."), "Heard: " + heard);
        ctx.assertTrue(ears.lastPath().get().endsWith("/audio/transcriptions"), "Path was " + ears.lastPath().get());
        ctx.assertTrue(ears.lastKey().get().equals("Bearer test-key"), "Bearer missing");
        String form = ears.lastBody().get();
        ctx.assertTrue(form.contains("name=\"model\"\r\n\r\ngpt-4o-mini-transcribe") && form.contains("filename=\"speech.wav\""),
                "Form was wrong");

        Fake voice = fake(200, new byte[4800], "application/octet-stream");
        short[] said;
        try {
            said = new SpeechClient(AiProvider.OPENAI, "test-key", voice.base(), "", "gpt-4o-mini-tts", "")
                    .speak("Yes, Master.", "nova").get(10, TimeUnit.SECONDS);
        } finally {
            voice.server().stop(0);
        }
        ctx.assertTrue(said.length == 1600, "Expected 1600 samples, got " + said.length);
        JsonObject body = JsonParser.parseString(voice.lastBody().get()).getAsJsonObject();
        ctx.assertTrue(voice.lastPath().get().endsWith("/audio/speech"), "Path was " + voice.lastPath().get());
        ctx.assertTrue(body.get("response_format").getAsString().equals("pcm") && body.get("voice").getAsString().equals("nova")
                && body.has("instructions"), "Speech request was " + body);

        String code;
        try {
            Fake broke = fake(401, "{\"error\":{\"message\":\"Incorrect API key\"}}");
            try {
                new SpeechClient(AiProvider.OPENAI, "bad", broke.base(), "", "tts-1", "").speak("Hi", "nova").get(10, TimeUnit.SECONDS);
                code = "none";
            } finally {
                broke.server().stop(0);
            }
        } catch (Exception e) {
            code = AiException.of(e).code;
        }
        ctx.assertTrue(code.equals("bad_key"), "401 code was " + code);
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void speechModelsAndText(TestContext ctx) {
        List<String> gemini = List.of("gemini-2.5-flash", "gemini-2.5-flash-preview-tts", "gemini-2.5-pro-preview-tts",
                "gemini-2.5-flash-lite", "gemini-2.5-flash-native-audio-dialog", "text-embedding-004");
        ctx.assertTrue(SpeechClient.pick(AiProvider.GEMINI, true, gemini).equals("gemini-2.5-flash-preview-tts"), "Gemini voice model");
        ctx.assertTrue(SpeechClient.pick(AiProvider.GEMINI, false, gemini).equals("gemini-2.5-flash"), "Gemini ears model");
        List<String> openai = List.of("gpt-5-mini", "whisper-1", "gpt-4o-mini-transcribe", "tts-1", "gpt-4o-mini-tts");
        ctx.assertTrue(SpeechClient.pick(AiProvider.OPENAI, true, openai).equals("gpt-4o-mini-tts"), "OpenAI voice model");
        ctx.assertTrue(SpeechClient.pick(AiProvider.OPENAI, false, openai).equals("gpt-4o-mini-transcribe"), "OpenAI ears model");
        ctx.assertTrue(SpeechClient.pick(AiProvider.OPENAI, true, List.of("llama-3")).isEmpty(), "No voice model to pick");

        ctx.assertTrue(SpeechClient.sayable("*bows* Welcome home, Master! ♡").equals("Welcome home, Master!"),
                "Sayable: " + SpeechClient.sayable("*bows* Welcome home, Master! ♡"));
        ctx.assertTrue(SpeechClient.sayable("*giggles*").isEmpty(), "Only an action: nothing to say");
        ctx.assertTrue(SpeechClient.cleanTranscript("[silence]").isEmpty(), "Silence kept");
        ctx.assertTrue(SpeechClient.cleanTranscript("\"Hello there\"").equals("Hello there"), "Quotes kept");

        SpeechClient voices = new SpeechClient(AiProvider.GEMINI, "k", "", "", "", "");
        ctx.assertTrue(voices.voiceFor("abc").equals(voices.voiceFor("abc")) && SpeechClient.GEMINI_VOICES.contains(voices.voiceFor("abc")),
                "Each maid keeps her voice");
        ctx.assertTrue(new SpeechClient(AiProvider.OPENAI, "k", "", "", "", "shimmer").voiceFor("abc").equals("shimmer"), "Chosen voice");
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void speechGateTakesTurns(TestContext ctx) {
        SpeechGate gate = new SpeechGate();
        // Room noise: nothing.
        for (int t = 0; t < 3000; t += 50) {
            ctx.assertTrue(gate.feed(0.02F, t) == SpeechGate.Event.NONE, "Noise started speech at " + t);
        }
        // A click: loud for one moment only.
        ctx.assertTrue(gate.feed(0.5F, 3000) == SpeechGate.Event.NONE, "A click is not speech");
        gate.feed(0.02F, 3050);
        // Two seconds of talking, with a short breath in the middle, then quiet.
        SpeechGate.Event started = SpeechGate.Event.NONE;
        SpeechGate.Event ended = SpeechGate.Event.NONE;
        int endedAt = -1;
        for (int t = 4000; t < 8000; t += 50) {
            float level = t < 5000 ? 0.3F : t < 5400 ? 0.01F : t < 6000 ? 0.25F : 0.01F;
            SpeechGate.Event e = gate.feed(level, t);
            if (e == SpeechGate.Event.STARTED) started = e;
            if (e == SpeechGate.Event.ENDED && endedAt < 0) {
                ended = e;
                endedAt = t;
            }
        }
        ctx.assertTrue(started == SpeechGate.Event.STARTED, "Speech never started");
        ctx.assertTrue(ended == SpeechGate.Event.ENDED, "Speech never ended");
        ctx.assertTrue(endedAt >= 6800 && endedAt <= 7000, "Ended at " + endedAt + ", the breath must not end it");
        ctx.assertTrue(gate.from() == 3700 && gate.to() >= 5900 && gate.to() <= 6300, "Kept " + gate.from() + " to " + gate.to());

        // Half a second of "um": too short, dropped.
        SpeechGate.Event last = SpeechGate.Event.NONE;
        for (int t = 9000; t < 11000; t += 50) {
            SpeechGate.Event e = gate.feed(t < 9300 ? 0.3F : 0.01F, t);
            if (e != SpeechGate.Event.NONE && e != SpeechGate.Event.STARTED) last = e;
        }
        ctx.assertTrue(last == SpeechGate.Event.DROPPED, "Short sound was " + last);
        ctx.complete();
    }

    /** Feeds {@code level} from {@code from} to {@code to} ms; returns the first event other than NONE. */
    private static SpeechGate.Event run(SpeechGate gate, float level, int from, int to) {
        SpeechGate.Event first = SpeechGate.Event.NONE;
        for (int t = from; t < to; t += 20) {
            SpeechGate.Event e = gate.feed(level, t);
            if (first == SpeechGate.Event.NONE) first = e;
        }
        return first;
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void speechGateFitsTheRoom(TestContext ctx) {
        // A quiet microphone in a quiet room: soft speech still counts.
        SpeechGate quiet = new SpeechGate();
        ctx.assertTrue(run(quiet, 0.002F, 0, 2000) == SpeechGate.Event.NONE, "Silence started speech");
        ctx.assertTrue(run(quiet, 0.015F, 2000, 3500) == SpeechGate.Event.STARTED, "Soft speech not heard");
        ctx.assertTrue(run(quiet, 0.002F, 3500, 5000) == SpeechGate.Event.ENDED, "Soft speech never ended");

        // A loud fan: its hum is learned and ignored, and speech over it is still heard.
        SpeechGate fan = new SpeechGate();
        ctx.assertTrue(run(fan, 0.03F, 0, 4000) == SpeechGate.Event.NONE, "The fan counted as speech");
        ctx.assertTrue(run(fan, 0.12F, 4000, 5500) == SpeechGate.Event.STARTED, "Speech over the fan not heard");
        ctx.assertTrue(run(fan, 0.03F, 5500, 7000) == SpeechGate.Event.ENDED, "Speech over the fan never ended");

        // A fan switched on mid-call: cut off once at 20 seconds, then learned as the room.
        SpeechGate later = new SpeechGate();
        run(later, 0.002F, 0, 1000);
        ctx.assertTrue(run(later, 0.05F, 1000, 22_000) == SpeechGate.Event.STARTED, "Fan not noticed");
        ctx.assertTrue(run(later, 0.05F, 22_000, 40_000) == SpeechGate.Event.NONE, "The fan kept counting as speech");
        ctx.assertTrue(run(later, 0.2F, 40_000, 41_000) == SpeechGate.Event.STARTED, "Speech over the new fan not heard");

        // Two clicks a while apart are not one long sound.
        SpeechGate clicks = new SpeechGate();
        run(clicks, 0.002F, 0, 1000);
        clicks.feed(0.5F, 1000);
        run(clicks, 0.002F, 1020, 1500);
        ctx.assertTrue(clicks.feed(0.5F, 1500) == SpeechGate.Event.NONE, "Two clicks started speech");
        ctx.complete();
    }
}
