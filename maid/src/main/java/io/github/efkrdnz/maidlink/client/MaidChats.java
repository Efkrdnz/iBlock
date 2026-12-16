package io.github.efkrdnz.maidlink.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.efkrdnz.blockphone.client.api.PhoneNotifications;
import io.github.efkrdnz.maidlink.MaidLink;
import io.github.efkrdnz.maidlink.client.messages.MaidVoice;
import io.github.efkrdnz.maidlink.ai.AiClient;
import io.github.efkrdnz.maidlink.ai.AiException;
import io.github.efkrdnz.maidlink.ai.AiProvider;
import io.github.efkrdnz.maidlink.ai.AiSettings;
import io.github.efkrdnz.maidlink.ai.MaidBrain;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.text.Text;
import org.jetbrains.annotations.Nullable;

/**
 * Every conversation with every maid, kept on this computer in {@code config/maidlink/chats}.
 * Sending a message asks the server what the maid knows right now, asks the AI for her reply,
 * and shows it (and, if she's nearby, over her head).
 */
public final class MaidChats {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    /** Most lines kept per maid. */
    private static final int KEEP = 200;
    private static final Map<String, Conversation> conversations = new HashMap<>();
    /** The maid whose chat or call is on screen, so her replies aren't counted as unread. */
    @Nullable
    public static String viewing;

    private MaidChats() {
    }

    /**
     * One line of a conversation. {@code hidden} lines go to the AI but aren't shown (such as
     * "you picked up a call"); {@code note} lines are shown but not sent (such as "Video call 2:31").
     */
    public record Line(boolean me, String text, long at, boolean hidden, boolean note) {
    }

    public static final class Conversation {
        public final String maidId;
        public String name;
        public final List<Line> lines = new ArrayList<>();
        /** Waiting for her reply. */
        public boolean waiting;
        /** Why the last reply didn't come, as a translation key; null when it did. */
        @Nullable
        public Text error;
        public int unread;
        /** The last thing she said, for subtitles on a call. */
        public String lastReply = "";
        public long lastReplyAt;

        Conversation(String maidId, String name) {
            this.maidId = maidId;
            this.name = name;
        }

        public List<Line> visible() {
            return lines.stream().filter(l -> !l.hidden()).toList();
        }
    }

    public static Conversation get(String maidId, String name) {
        Conversation c = conversations.computeIfAbsent(maidId, id -> load(id, name));
        if (!name.isEmpty()) {
            c.name = name;
        }
        return c;
    }

    public static int unread() {
        int total = 0;
        for (Conversation c : conversations.values()) {
            total += c.unread;
        }
        return total;
    }

    /** Shows the user's message and asks for her reply. */
    public static void send(Conversation c, String text, boolean video) {
        add(c, new Line(true, text, System.currentTimeMillis(), false, false));
        ask(c, video);
    }

    /** Asks for her reply to a line the user doesn't see written out, such as picking up a call. */
    public static void prompt(Conversation c, String hiddenText, boolean video) {
        add(c, new Line(true, hiddenText, System.currentTimeMillis(), true, false));
        ask(c, video);
    }

    /** A line shown in the chat that the AI never sees. */
    public static void note(Conversation c, String text) {
        add(c, new Line(false, text, System.currentTimeMillis(), false, true));
    }

    private static void ask(Conversation c, boolean video) {
        c.waiting = true;
        c.error = null;
        AiSettings settings = AiSettings.get();
        if (!settings.ready()) {
            fail(c, Text.translatable("maidlink.error.ai.no_key"));
            return;
        }
        MinecraftClient client = MinecraftClient.getInstance();
        JsonObject args = new JsonObject();
        args.addProperty("maid", c.maidId);
        args.addProperty("lang", client.getLanguageManager().getLanguage());
        MaidNet.request("context", args).whenComplete((snapshot, error) -> {
            if (error != null) {
                fail(c, Text.translatable("maidlink.error." + MaidNet.Refused.key(error)));
                return;
            }
            String owner = client.player == null ? "" : client.player.getGameProfile().getName();
            String persona = snapshot.has("persona") ? snapshot.get("persona").getAsString() : "";
            MaidBrain.Channel channel = !video ? MaidBrain.Channel.TEXT
                    : io.github.efkrdnz.blocksocial.client.call.VideoCall.isVideoCall()
                    ? (MaidVoice.available() ? MaidBrain.Channel.VIDEO_SPOKEN : MaidBrain.Channel.VIDEO_TYPED)
                    : (MaidVoice.available() ? MaidBrain.Channel.CALL_SPOKEN : MaidBrain.Channel.CALL_TYPED);
            String system = MaidBrain.system(c.name, owner, persona, channel);
            String status = MaidBrain.status(snapshot, System.currentTimeMillis());
            List<AiClient.Turn> turns = turns(c, status);
            withModel(settings).thenCompose(ai -> ai.chat(system, turns)).whenComplete((reply, aiError) -> client.execute(() -> {
                if (aiError != null) {
                    AiException e = AiException.of(aiError);
                    MaidLink.LOGGER.warn("MaidLink AI request failed: {}", e.getMessage());
                    fail(c, Text.translatable("maidlink.error.ai." + e.code));
                    return;
                }
                replied(c, MaidBrain.parse(reply), snapshot);
            }));
        });
    }

    /** The AI client, choosing a model from the provider's list first if none is set. */
    private static CompletableFuture<AiClient> withModel(AiSettings settings) {
        AiProvider p = settings.provider;
        AiClient ai = AiClient.of(settings);
        if (!ai.model().isEmpty()) {
            return CompletableFuture.completedFuture(ai);
        }
        return ai.models().thenApply(models -> {
            String model = AiClient.pick(p, models);
            if (model.isEmpty()) {
                throw new AiException("no_model", "");
            }
            MinecraftClient.getInstance().execute(() -> {
                settings.setModel(p, model);
                settings.save();
            });
            return new AiClient(p, settings.key(p), model, settings.base(p));
        });
    }

    /** The conversation for the AI: recent lines, the last one carrying the status note. */
    private static List<AiClient.Turn> turns(Conversation c, String status) {
        List<Line> said = c.lines.stream().filter(l -> !l.note()).toList();
        said = said.subList(Math.max(0, said.size() - MaidBrain.HISTORY), said.size());
        List<AiClient.Turn> out = new ArrayList<>();
        for (int i = 0; i < said.size(); i++) {
            Line line = said.get(i);
            String text = line.text();
            if (i == said.size() - 1 && line.me()) {
                text = MaidBrain.userTurn(text, status);
            }
            out.add(new AiClient.Turn(line.me(), text));
        }
        return out;
    }

    private static void replied(Conversation c, MaidBrain.Reply reply, JsonObject snapshot) {
        c.waiting = false;
        c.error = null;
        String text = reply.text().isEmpty() ? "…" : reply.text();
        add(c, new Line(false, text, System.currentTimeMillis(), false, false));
        c.lastReply = text;
        c.lastReplyAt = System.currentTimeMillis();
        boolean onCall = io.github.efkrdnz.maidlink.client.messages.MaidPhoneCalls.onCallWith(c.maidId);
        if (!onCall) {
            MaidSounds.message(); // On a call you hear her, or see her subtitles.
        }
        if (!c.maidId.equals(viewing)) {
            c.unread++;
            PhoneNotifications.post(MaidLinkClient.notificationApp(), Text.literal(c.name), Text.literal(text));
        }
        boolean live = snapshot.has("live") && snapshot.get("live").getAsBoolean();
        // On a video call the subtitles already show it; a bubble would sit right over the lens.
        if (live && AiSettings.get().bubbles && !onCall) {
            JsonObject args = new JsonObject();
            args.addProperty("maid", c.maidId);
            args.addProperty("text", text);
            MaidNet.request("say", args);
        }
        for (String action : reply.actions()) {
            JsonObject args = new JsonObject();
            args.addProperty("maid", c.maidId);
            args.addProperty("action", action);
            MaidNet.request("act", args);
        }
    }

    private static void fail(Conversation c, Text why) {
        MinecraftClient.getInstance().execute(() -> {
            c.waiting = false;
            c.error = why;
        });
    }

    private static void add(Conversation c, Line line) {
        c.lines.add(line);
        while (c.lines.size() > KEEP) {
            c.lines.removeFirst();
        }
        save(c);
    }

    /** Forgets a conversation, here and on disk. */
    public static void clear(Conversation c) {
        c.lines.clear();
        c.unread = 0;
        c.error = null;
        c.lastReply = "";
        save(c);
    }

    public static void markRead(Conversation c) {
        c.unread = 0;
    }

    // ---- Disk ----------------------------------------------------------------------------

    private static Path file(String maidId) {
        return FabricLoader.getInstance().getConfigDir().resolve("maidlink").resolve("chats")
                .resolve(maidId.replaceAll("[^0-9a-fA-F-]", "") + ".json");
    }

    private static Conversation load(String maidId, String name) {
        Conversation c = new Conversation(maidId, name);
        Path file = file(maidId);
        if (!Files.isRegularFile(file)) {
            return c;
        }
        try {
            JsonObject json = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8)).getAsJsonObject();
            if (c.name.isEmpty() && json.has("name")) {
                c.name = json.get("name").getAsString();
            }
            for (JsonElement e : json.getAsJsonArray("lines")) {
                JsonObject o = e.getAsJsonObject();
                c.lines.add(new Line(o.get("me").getAsBoolean(), o.get("text").getAsString(), o.get("at").getAsLong(),
                        o.has("hidden") && o.get("hidden").getAsBoolean(), o.has("note") && o.get("note").getAsBoolean()));
            }
        } catch (IOException | RuntimeException e) {
            MaidLink.LOGGER.warn("Couldn't read the chat with {}", maidId, e);
        }
        return c;
    }

    private static void save(Conversation c) {
        JsonObject json = new JsonObject();
        json.addProperty("name", c.name);
        JsonArray lines = new JsonArray();
        for (Line line : c.lines) {
            JsonObject o = new JsonObject();
            o.addProperty("me", line.me());
            o.addProperty("text", line.text());
            o.addProperty("at", line.at());
            if (line.hidden()) {
                o.addProperty("hidden", true);
            }
            if (line.note()) {
                o.addProperty("note", true);
            }
            lines.add(o);
        }
        json.add("lines", lines);
        Path file = file(c.maidId);
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, GSON.toJson(json), StandardCharsets.UTF_8);
        } catch (IOException e) {
            MaidLink.LOGGER.warn("Couldn't save the chat with {}", c.name, e);
        }
    }

    /** Runs {@code action} with each conversation (for tests and the demo). */
    public static void forEach(Consumer<Conversation> action) {
        conversations.values().forEach(action);
    }
}
