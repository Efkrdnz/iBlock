package io.github.efkrdnz.blocksocial.server;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.efkrdnz.blocksocial.BlockSocial;
import io.github.efkrdnz.blocksocial.net.SocialPayloads;
import io.github.efkrdnz.blocksocial.net.MessageVideo;
import io.github.efkrdnz.blocksocial.server.SocialData.Comment;
import io.github.efkrdnz.blocksocial.server.SocialData.Message;
import io.github.efkrdnz.blocksocial.server.SocialData.Post;
import io.github.efkrdnz.blocksocial.voice.VoiceFormat;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.gamerule.v1.GameRuleFactory;
import net.fabricmc.fabric.api.gamerule.v1.GameRuleRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.world.GameRules;

/**
 * Answers the phones of the players on this Minecraft server (or of the player in single
 * player). Every request is checked here: who may delete what, how long texts may be, and
 * how often a player may post.
 */
public final class SocialServer {
    public static final int PROTOCOL = 1;
    private static final int FEED_PAGE = 10;
    private static final int THREAD_PAGE = 50;
    private static final int PROFILE_PAGE = 30;
    private static final int MAX_UPLOAD_BYTES = ImageStore.MAX_BYTES + MessageVideo.MAX_BYTES;
    private static final int MAX_UPLOAD_CHUNKS = (MAX_UPLOAD_BYTES + SocialPayloads.UPLOAD_CHUNK - 1) / SocialPayloads.UPLOAD_CHUNK;

    /** Least time between two actions of one kind by one player, in milliseconds. */
    private static final Map<String, Long> COOLDOWNS = Map.ofEntries(
            Map.entry("post", 15_000L),
            Map.entry("comment", 2_000L),
            Map.entry("send", 500L),
            Map.entry("send_voice", 1_000L),
            Map.entry("send_photo", 2_000L),
            Map.entry("send_video", 3_000L),
            Map.entry("post_video", 1_000L),
            Map.entry("dm_video", 1_000L),
            Map.entry("dm_image", 50L),
            Map.entry("voice", 50L),
            Map.entry("call", 2_000L),
            Map.entry("call_say", 500L),
            Map.entry("like", 150L),
            Map.entry("follow", 300L),
            Map.entry("set_bio", 2_000L),
            Map.entry("image", 50L),
            Map.entry("web_create", 10_000L),
            Map.entry("web_save_page", 1_000L),
            Map.entry("web_lock", 1_000L),
            Map.entry("web_settings", 1_000L),
            Map.entry("web_image", 2_000L),
            Map.entry("web_delete_page", 500L));

    /** Voice messages kept with their sound in one conversation; older ones keep only their length. */
    static final int MAX_VOICE_PER_CONVERSATION = 50;
    /** Photos kept with their picture in one conversation; older ones show as no longer available. */
    static final int MAX_PHOTOS_PER_CONVERSATION = 30;
    static final int MAX_VIDEOS_PER_CONVERSATION = 8;
    public static final GameRules.Key<GameRules.BooleanRule> VOICE = GameRuleRegistry.register(
            "blocksocialVoice", GameRules.Category.CHAT, GameRuleFactory.createBooleanRule(true));

    private static final Map<UUID, Map<String, Long>> lastAction = new HashMap<>();
    private static final Map<UUID, Upload> uploads = new HashMap<>();

    private SocialServer() {
    }

    public static void register() {
        ServerPlayNetworking.registerGlobalReceiver(SocialPayloads.Request.ID,
                (payload, context) -> handle(context.player(), payload));
        ServerPlayNetworking.registerGlobalReceiver(SocialPayloads.UploadChunk.ID,
                (payload, context) -> receiveChunk(context.player(), payload));
        CallServer.register();
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            ServerPlayerEntity player = handler.getPlayer();
            SocialData data = SocialData.get(server);
            String name = player.getGameProfile().getName();
            if (!name.equals(data.names.get(player.getUuid()))) {
                data.names.put(player.getUuid(), name);
                data.markDirty();
            }
        });
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            uploads.remove(handler.getPlayer().getUuid());
            lastAction.remove(handler.getPlayer().getUuid());
            WebServer.forget(handler.getPlayer());
            CallServer.left(handler.getPlayer());
        });
    }

    // ---- requests ----

    private static void handle(ServerPlayerEntity player, SocialPayloads.Request request) {
        JsonObject result;
        boolean ok = true;
        try {
            JsonObject args = request.json().isEmpty() ? new JsonObject() : JsonParser.parseString(request.json()).getAsJsonObject();
            result = dispatch(player, request.action(), args);
        } catch (Refused e) {
            ok = false;
            result = new JsonObject();
            result.addProperty("error", e.getMessage());
        } catch (RuntimeException e) {
            BlockSocial.LOGGER.warn("Bad BlockSocial request '{}' from {}", request.action(), player.getGameProfile().getName(), e);
            ok = false;
            result = new JsonObject();
            result.addProperty("error", "bad_request");
        }
        ServerPlayNetworking.send(player, new SocialPayloads.Response(request.requestId(), ok, result.toString()));
    }

    private static JsonObject dispatch(ServerPlayerEntity player, String action, JsonObject args) {
        MinecraftServer server = player.getServer();
        SocialData data = SocialData.get(server);
        cooldown(player, action);
        return switch (action) {
            case "hello" -> hello(player, data);
            case "feed" -> feed(player, data, args);
            case "post" -> post(player, data, args);
            case "like" -> like(player, data, args);
            case "comments" -> comments(player, data, args);
            case "comment" -> comment(player, data, args);
            case "delete_post" -> deletePost(player, data, args);
            case "image" -> image(player, args);
            case "players" -> players(player, data);
            case "profile" -> profile(player, data, args);
            case "follow" -> follow(player, data, args);
            case "follow_list" -> followList(player, data, args);
            case "set_bio" -> setBio(player, data, args);
            case "get_post" -> {
                JsonObject out = new JsonObject();
                out.add("post", postJson(player, data, requirePost(data, args)));
                yield out;
            }
            case "conversations" -> conversations(player, data);
            case "thread" -> thread(player, data, args);
            case "send" -> send(player, data, args);
            case "send_voice" -> sendVoice(player, data, args);
            case "send_photo" -> sendPhoto(player, data, args);
            case "send_video" -> sendVideo(player, data, args);
            case "post_video" -> streamVideo(player, requirePost(data, args).video);
            case "dm_video" -> dmVideo(player, data, args);
            case "dm_image" -> dmImage(player, data, args);
            case "voice" -> voice(player, data, args);
            case "read" -> {
                data.markRead(player.getUuid(), uuid(args, "peer"));
                yield unreadOnly(player, data);
            }
            default -> {
                if (action.startsWith("call_") || action.equals("call")) {
                    yield CallServer.handle(player, action, args, data);
                }
                if (action.startsWith("web_")) {
                    yield WebServer.handle(player, action, args, data);
                }
                throw new Refused("unknown_action");
            }
        };
    }

    private static JsonObject hello(ServerPlayerEntity player, SocialData data) {
        JsonObject out = unreadOnly(player, data);
        out.addProperty("protocol", PROTOCOL);
        out.addProperty("self", player.getUuidAsString());
        out.addProperty("voice", voiceAllowed(player));
        out.addProperty("voiceSeconds", VoiceFormat.MAX_SECONDS);
        out.addProperty("calls", CallServer.allowed(player));
        out.addProperty("videoMessages", true);
        out.addProperty("videoPosts", true);
        return out;
    }

    private static JsonObject unreadOnly(ServerPlayerEntity player, SocialData data) {
        JsonObject out = new JsonObject();
        out.addProperty("unread", data.totalUnread(player.getUuid()));
        return out;
    }

    private static JsonObject feed(ServerPlayerEntity player, SocialData data, JsonObject args) {
        long before = args.has("before") ? args.get("before").getAsLong() : Long.MAX_VALUE;
        // "following": posts by people you follow, and your own.
        boolean followingOnly = string(args, "scope").equals("following");
        java.util.Set<UUID> follows = data.following(player.getUuid());
        JsonArray list = new JsonArray();
        boolean more = false;
        for (int i = data.posts.size() - 1; i >= 0; i--) {
            Post post = data.posts.get(i);
            if (post.id >= before) {
                continue;
            }
            if (followingOnly && !post.author.equals(player.getUuid()) && !follows.contains(post.author)) {
                continue;
            }
            if (list.size() == FEED_PAGE) {
                more = true;
                break;
            }
            list.add(postJson(player, data, post));
        }
        JsonObject out = new JsonObject();
        out.add("posts", list);
        out.addProperty("more", more);
        return out;
    }

    private static JsonObject post(ServerPlayerEntity player, SocialData data, JsonObject args) {
        byte[] upload = takeUpload(player, args.get("upload").getAsInt());
        byte[] png = upload;
        byte[] video = null;
        if (args.has("posterBytes")) {
            int split = args.get("posterBytes").getAsInt();
            if (split <= 0 || split > ImageStore.MAX_BYTES || split >= upload.length
                    || upload.length - split > MessageVideo.MAX_BYTES) {
                throw new Refused("bad_video");
            }
            video = Arrays.copyOfRange(upload, split, upload.length);
            if (!MessageVideo.valid(video)) {
                throw new Refused("bad_video");
            }
            png = Arrays.copyOf(upload, split);
        }
        Post post = addPost(player.getServer(), data, player.getUuid(), player.getGameProfile().getName(), png,
                string(args, "caption"), args.get("details"), video);
        SocialBots.posted(player, post);
        JsonObject out = new JsonObject();
        out.add("post", postJson(player, data, post));
        return out;
    }

    static Post addPost(MinecraftServer server, SocialData data, UUID author, String name, byte[] png, String caption,
                        JsonElement details) {
        return addPost(server, data, author, name, png, caption, details, null);
    }

    private static Post addPost(MinecraftServer server, SocialData data, UUID author, String name, byte[] png,
                                String caption, JsonElement details, byte[] video) {
        int[] size = ImageStore.inspect(png);
        if (size == null) {
            throw new Refused("bad_image");
        }
        Post post = new Post();
        post.caption = TextRules.clean(caption, TextRules.CAPTION);
        post.details = TextRules.cleanDetails(details).toString();
        try {
            post.imageId = ImageStore.save(server, png);
            if (video != null) {
                post.video = VideoStore.save(server, video);
                post.videoBytes = video.length;
            }
        } catch (IOException e) {
            if (post.imageId != null) {
                ImageStore.delete(server, post.imageId);
            }
            BlockSocial.LOGGER.error("Could not save a Blockgram post", e);
            throw new Refused("server_error");
        }
        post.id = data.nextId();
        post.author = author;
        post.time = System.currentTimeMillis();
        post.width = size[0];
        post.height = size[1];
        data.posts.add(post);
        data.markDirty();

        JsonObject event = new JsonObject();
        event.addProperty("post", post.id);
        event.addProperty("name", name);
        broadcast(server, author, "post", event);
        return post;
    }

    private static JsonObject like(ServerPlayerEntity player, SocialData data, JsonObject args) {
        Post post = requirePost(data, args);
        setLiked(player.getServer(), data, post, player.getUuid(), player.getGameProfile().getName(),
                args.get("liked").getAsBoolean());
        JsonObject out = new JsonObject();
        out.addProperty("likes", post.likes.size());
        out.addProperty("liked", post.likes.contains(player.getUuid()));
        return out;
    }

    static void setLiked(MinecraftServer server, SocialData data, Post post, UUID who, String name, boolean liked) {
        if (liked ? post.likes.add(who) : post.likes.remove(who)) {
            data.markDirty();
            if (liked) {
                JsonObject event = new JsonObject();
                event.addProperty("post", post.id);
                event.addProperty("name", name);
                notify(server, who, post.author, "like", event);
            }
        }
    }

    private static JsonObject comments(ServerPlayerEntity player, SocialData data, JsonObject args) {
        Post post = requirePost(data, args);
        JsonArray list = new JsonArray();
        for (Comment comment : post.comments) {
            list.add(commentJson(data, comment));
        }
        JsonObject out = new JsonObject();
        out.add("comments", list);
        return out;
    }

    private static JsonObject comment(ServerPlayerEntity player, SocialData data, JsonObject args) {
        Post post = requirePost(data, args);
        Comment comment = addComment(player.getServer(), data, post, player.getUuid(), player.getGameProfile().getName(),
                string(args, "text"));
        SocialBots.commented(player, post, comment.text());
        JsonObject out = new JsonObject();
        out.add("comment", commentJson(data, comment));
        return out;
    }

    static Comment addComment(MinecraftServer server, SocialData data, Post post, UUID who, String name, String rawText) {
        String text = TextRules.clean(rawText, TextRules.COMMENT);
        if (text.isEmpty()) {
            throw new Refused("empty");
        }
        if (post.comments.size() >= 200) {
            throw new Refused("too_many_comments");
        }
        Comment comment = new Comment(data.nextId(), who, System.currentTimeMillis(), text);
        post.comments.add(comment);
        data.markDirty();
        JsonObject event = new JsonObject();
        event.addProperty("post", post.id);
        event.addProperty("name", name);
        event.addProperty("text", text);
        notify(server, who, post.author, "comment", event);
        return comment;
    }

    private static JsonObject deletePost(ServerPlayerEntity player, SocialData data, JsonObject args) {
        Post post = requirePost(data, args);
        if (!canDelete(player, post)) {
            throw new Refused("not_allowed");
        }
        data.posts.remove(post);
        data.markDirty();
        ImageStore.delete(player.getServer(), post.imageId);
        VideoStore.delete(player.getServer(), post.video);
        return new JsonObject();
    }

    /** Streams the photo in chunks and answers with its size. */
    private static JsonObject image(ServerPlayerEntity player, JsonObject args) {
        String id = string(args, "id");
        // Photos sent in private messages only go to their two people, through dm_image.
        if (SocialData.get(player.getServer()).isPrivateImage(id)) {
            throw new Refused("not_found");
        }
        byte[] png = ImageStore.read(player.getServer(), id);
        if (png == null) {
            throw new Refused("not_found");
        }
        int total = Math.max(1, (png.length + SocialPayloads.DOWNLOAD_CHUNK - 1) / SocialPayloads.DOWNLOAD_CHUNK);
        // The phone gathers chunks by image id, so it does not matter that they come before the response.
        for (int i = 0; i < total; i++) {
            int from = i * SocialPayloads.DOWNLOAD_CHUNK;
            byte[] part = Arrays.copyOfRange(png, from, Math.min(png.length, from + SocialPayloads.DOWNLOAD_CHUNK));
            ServerPlayNetworking.send(player, new SocialPayloads.ImageChunk(id, i, total, part));
        }
        JsonObject out = new JsonObject();
        out.addProperty("bytes", png.length);
        out.addProperty("chunks", total);
        return out;
    }

    private static JsonObject players(ServerPlayerEntity player, SocialData data) {
        JsonArray list = new JsonArray();
        data.names.forEach((id, name) -> {
            if (id.equals(player.getUuid())) {
                return;
            }
            JsonObject entry = new JsonObject();
            entry.addProperty("id", id.toString());
            entry.addProperty("name", name);
            entry.addProperty("online", SocialBots.online(player.getServer(), id));
            list.add(entry);
        });
        JsonObject out = new JsonObject();
        out.add("players", list);
        return out;
    }

    private static JsonObject profile(ServerPlayerEntity player, SocialData data, JsonObject args) {
        UUID id = uuid(args, "id");
        if (!data.names.containsKey(id)) {
            throw new Refused("unknown_player");
        }
        long before = args.has("before") ? args.get("before").getAsLong() : Long.MAX_VALUE;
        JsonArray posts = new JsonArray();
        boolean more = false;
        for (int i = data.posts.size() - 1; i >= 0; i--) {
            Post post = data.posts.get(i);
            if (!post.author.equals(id) || post.id >= before) {
                continue;
            }
            if (posts.size() == PROFILE_PAGE) {
                more = true;
                break;
            }
            JsonObject entry = new JsonObject();
            entry.addProperty("id", post.id);
            entry.addProperty("image", post.imageId);
            if (post.video != null) entry.addProperty("video", true);
            posts.add(entry);
        }
        JsonObject out = new JsonObject();
        out.addProperty("id", id.toString());
        out.addProperty("name", data.name(id));
        out.addProperty("online", SocialBots.online(player.getServer(), id));
        out.addProperty("bio", data.bios.getOrDefault(id, ""));
        out.addProperty("self", id.equals(player.getUuid()));
        out.addProperty("postCount", data.postCount(id));
        out.addProperty("followers", data.followers(id).size());
        out.addProperty("following", data.following(id).size());
        out.addProperty("isFollowing", data.follows(player.getUuid(), id));
        out.addProperty("followsYou", data.follows(id, player.getUuid()));
        out.add("posts", posts);
        out.addProperty("more", more);
        return out;
    }

    private static JsonObject follow(ServerPlayerEntity player, SocialData data, JsonObject args) {
        UUID target = uuid(args, "id");
        if (target.equals(player.getUuid())) {
            throw new Refused("follow_self");
        }
        if (!data.names.containsKey(target)) {
            throw new Refused("unknown_player");
        }
        boolean follow = args.get("follow").getAsBoolean();
        if (data.setFollowing(player.getUuid(), target, follow) && follow) {
            JsonObject event = new JsonObject();
            event.addProperty("id", player.getUuidAsString());
            event.addProperty("name", player.getGameProfile().getName());
            notify(player.getServer(), player.getUuid(), target, "follow", event);
        }
        JsonObject out = new JsonObject();
        out.addProperty("isFollowing", data.follows(player.getUuid(), target));
        out.addProperty("followers", data.followers(target).size());
        return out;
    }

    private static JsonObject followList(ServerPlayerEntity player, SocialData data, JsonObject args) {
        UUID id = uuid(args, "id");
        boolean followers = string(args, "kind").equals("followers");
        java.util.Collection<UUID> ids = followers ? data.followers(id) : data.following(id);
        JsonArray list = new JsonArray();
        for (UUID other : ids) {
            JsonObject entry = new JsonObject();
            entry.addProperty("id", other.toString());
            entry.addProperty("name", data.name(other));
            entry.addProperty("online", SocialBots.online(player.getServer(), other));
            list.add(entry);
        }
        JsonObject out = new JsonObject();
        out.add("players", list);
        return out;
    }

    private static JsonObject setBio(ServerPlayerEntity player, SocialData data, JsonObject args) {
        String bio = TextRules.clean(string(args, "bio"), TextRules.BIO);
        if (bio.isEmpty()) {
            data.bios.remove(player.getUuid());
        } else {
            data.bios.put(player.getUuid(), bio);
        }
        data.markDirty();
        JsonObject out = new JsonObject();
        out.addProperty("bio", bio);
        return out;
    }

    private static JsonObject conversations(ServerPlayerEntity player, SocialData data) {
        UUID self = player.getUuid();
        List<JsonObject> entries = new ArrayList<>();
        data.conversations.forEach((key, messages) -> {
            UUID peer = key.other(self);
            if (peer == null || messages.isEmpty()) {
                return;
            }
            Message last = messages.get(messages.size() - 1);
            JsonObject entry = new JsonObject();
            entry.addProperty("peer", peer.toString());
            entry.addProperty("name", data.name(peer));
            entry.addProperty("online", SocialBots.online(player.getServer(), peer));
            entry.add("last", messageJson(last));
            entry.addProperty("unread", data.unread(self, peer));
            entries.add(entry);
        });
        entries.sort((a, b) -> Long.compare(b.getAsJsonObject("last").get("id").getAsLong(),
                a.getAsJsonObject("last").get("id").getAsLong()));
        JsonArray list = new JsonArray();
        entries.forEach(list::add);
        JsonObject out = new JsonObject();
        out.add("conversations", list);
        out.addProperty("unread", data.totalUnread(self));
        return out;
    }

    private static JsonObject thread(ServerPlayerEntity player, SocialData data, JsonObject args) {
        UUID peer = uuid(args, "peer");
        long before = args.has("before") ? args.get("before").getAsLong() : Long.MAX_VALUE;
        List<Message> messages = data.conversation(player.getUuid(), peer, false);
        int end = messages.size();
        while (end > 0 && messages.get(end - 1).id() >= before) {
            end--;
        }
        int start = Math.max(0, end - THREAD_PAGE);
        JsonArray list = new JsonArray();
        for (Message message : messages.subList(start, end)) {
            list.add(messageJson(message));
        }
        data.markRead(player.getUuid(), peer);
        JsonObject out = new JsonObject();
        out.add("messages", list);
        out.addProperty("more", start > 0);
        out.addProperty("name", data.name(peer));
        out.addProperty("online", SocialBots.online(player.getServer(), peer));
        out.addProperty("unread", data.totalUnread(player.getUuid()));
        return out;
    }

    private static JsonObject send(ServerPlayerEntity player, SocialData data, JsonObject args) {
        UUID to = uuid(args, "to");
        if (to.equals(player.getUuid())) {
            throw new Refused("self");
        }
        if (!data.names.containsKey(to)) {
            throw new Refused("unknown_player");
        }
        String text = TextRules.clean(string(args, "text"), TextRules.MESSAGE);
        if (text.isEmpty()) {
            throw new Refused("empty");
        }
        return deliver(player, data, to, new Message(data.nextId(), player.getUuid(), to, System.currentTimeMillis(), text));
    }

    private static boolean voiceAllowed(ServerPlayerEntity player) {
        return player.getServerWorld().getGameRules().getBoolean(VOICE);
    }

    /** A voice message: its sound comes as an upload, checked here before it is kept. */
    private static JsonObject sendVoice(ServerPlayerEntity player, SocialData data, JsonObject args) {
        UUID to = uuid(args, "to");
        if (to.equals(player.getUuid())) {
            throw new Refused("self");
        }
        if (!data.names.containsKey(to)) {
            throw new Refused("unknown_player");
        }
        byte[] sound = takeUpload(player, args.get("upload").getAsInt());
        if (!voiceAllowed(player)) {
            throw new Refused("voice_off");
        }
        int samples = VoiceFormat.samples(sound);
        if (samples < 0) {
            throw new Refused("bad_voice");
        }
        int millis = VoiceFormat.millis(samples);
        if (millis < VoiceFormat.MIN_MS) {
            throw new Refused("voice_short");
        }
        String wave = string(args, "wave");
        if (!VoiceFormat.isWave(wave)) {
            wave = "a".repeat(VoiceFormat.WAVE_BARS);
        }
        String id;
        try {
            id = VoiceStore.save(player.getServer(), sound);
        } catch (IOException e) {
            BlockSocial.LOGGER.warn("Could not save a voice message", e);
            throw new Refused("server_error");
        }
        return deliver(player, data, to, new Message(data.nextId(), player.getUuid(), to, System.currentTimeMillis(), "", id, millis, wave));
    }

    private static JsonObject sendPhoto(ServerPlayerEntity player, SocialData data, JsonObject args) {
        UUID to = uuid(args, "to");
        if (to.equals(player.getUuid())) {
            throw new Refused("self");
        }
        if (!data.names.containsKey(to)) {
            throw new Refused("unknown_player");
        }
        byte[] png = takeUpload(player, args.get("upload").getAsInt());
        int[] size = ImageStore.inspect(png);
        if (size == null) {
            throw new Refused("bad_image");
        }
        String text = TextRules.clean(string(args, "text"), TextRules.MESSAGE);
        String id;
        try {
            id = ImageStore.save(player.getServer(), png);
        } catch (IOException e) {
            BlockSocial.LOGGER.warn("Could not save a photo message", e);
            throw new Refused("server_error");
        }
        return deliver(player, data, to, new Message(data.nextId(), player.getUuid(), to, System.currentTimeMillis(), text,
                null, 0, "", id, size[0], size[1]));
    }

    private static JsonObject sendVideo(ServerPlayerEntity player, SocialData data, JsonObject args) {
        UUID to = uuid(args, "to");
        if (to.equals(player.getUuid())) {
            throw new Refused("self");
        }
        if (!data.names.containsKey(to)) {
            throw new Refused("unknown_player");
        }
        byte[] video = takeUpload(player, args.get("upload").getAsInt());
        if (!MessageVideo.valid(video)) {
            throw new Refused("bad_video");
        }
        String id;
        try {
            id = VideoStore.save(player.getServer(), video);
        } catch (IOException e) {
            BlockSocial.LOGGER.warn("Could not save a video message", e);
            throw new Refused("server_error");
        }
        return deliver(player, data, to, new Message(data.nextId(), player.getUuid(), to, System.currentTimeMillis(),
                "[Video]", null, 0, "", null, 0, 0, id, video.length));
    }

    private static JsonObject dmVideo(ServerPlayerEntity player, SocialData data, JsonObject args) {
        UUID peer = uuid(args, "peer");
        String id = string(args, "id");
        boolean theirs = VideoStore.inConversation(data.conversation(player.getUuid(), peer, false), id);
        return streamVideo(player, theirs ? id : null);
    }

    private static JsonObject streamVideo(ServerPlayerEntity player, String id) {
        byte[] video = id == null ? null : VideoStore.read(player.getServer(), id);
        if (video == null) {
            throw new Refused("not_found");
        }
        int total = (video.length + SocialPayloads.DOWNLOAD_CHUNK - 1) / SocialPayloads.DOWNLOAD_CHUNK;
        for (int i = 0; i < total; i++) {
            int from = i * SocialPayloads.DOWNLOAD_CHUNK;
            byte[] part = Arrays.copyOfRange(video, from, Math.min(video.length, from + SocialPayloads.DOWNLOAD_CHUNK));
            ServerPlayNetworking.send(player, new SocialPayloads.ImageChunk(MessageVideo.PREFIX + id, i, total, part));
        }
        JsonObject out = new JsonObject();
        out.addProperty("bytes", video.length);
        return out;
    }

    /** Streams a photo from a private conversation, to its two people only. */
    private static JsonObject dmImage(ServerPlayerEntity player, SocialData data, JsonObject args) {
        UUID peer = uuid(args, "peer");
        String id = string(args, "id");
        boolean theirs = data.conversation(player.getUuid(), peer, false).stream().anyMatch(m -> id.equals(m.image()));
        byte[] png = theirs ? ImageStore.read(player.getServer(), id) : null;
        if (png == null) {
            throw new Refused("not_found");
        }
        int total = Math.max(1, (png.length + SocialPayloads.DOWNLOAD_CHUNK - 1) / SocialPayloads.DOWNLOAD_CHUNK);
        for (int i = 0; i < total; i++) {
            int from = i * SocialPayloads.DOWNLOAD_CHUNK;
            byte[] part = Arrays.copyOfRange(png, from, Math.min(png.length, from + SocialPayloads.DOWNLOAD_CHUNK));
            ServerPlayNetworking.send(player, new SocialPayloads.ImageChunk(id, i, total, part));
        }
        JsonObject out = new JsonObject();
        out.addProperty("bytes", png.length);
        out.addProperty("chunks", total);
        return out;
    }

    /** Adds a message to its conversation, trims old ones and tells the recipient. */
    private static JsonObject deliver(ServerPlayerEntity player, SocialData data, UUID to, Message message) {
        JsonObject out = deliver(player.getServer(), player.getUuid(), player.getGameProfile().getName(), data, to, message);
        SocialBots.messaged(player, to, message.isVideo() ? "" : message.text());
        return out;
    }

    static JsonObject deliver(MinecraftServer server, UUID from, String name, SocialData data, UUID to, Message message) {
        List<Message> messages = data.conversation(from, to, true);
        messages.add(message);
        if (messages.size() > SocialData.MAX_MESSAGES_PER_CONVERSATION) {
            List<Message> old = messages.subList(0, messages.size() - SocialData.MAX_MESSAGES_PER_CONVERSATION);
            old.forEach(m -> {
                VoiceStore.delete(server, m.voice());
                VideoStore.delete(server, m.video());
                if (m.image() != null) {
                    ImageStore.delete(server, m.image());
                }
            });
            old.clear();
        }
        if (message.isVoice()) {
            // Keep the sound of the newest voice messages only; older ones keep their length.
            int kept = 0;
            for (int i = messages.size() - 1; i >= 0; i--) {
                Message m = messages.get(i);
                if (m.voice() != null && ++kept > MAX_VOICE_PER_CONVERSATION) {
                    VoiceStore.delete(server, m.voice());
                    messages.set(i, m.withoutSound());
                }
            }
        }
        if (message.isPhoto()) {
            int kept = 0;
            for (int i = messages.size() - 1; i >= 0; i--) {
                Message m = messages.get(i);
                if (m.image() != null && ++kept > MAX_PHOTOS_PER_CONVERSATION) {
                    ImageStore.delete(server, m.image());
                    messages.set(i, m.withoutPhoto());
                }
            }
        }
        if (message.isVideo()) {
            int kept = 0;
            for (int i = messages.size() - 1; i >= 0; i--) {
                Message m = messages.get(i);
                if (m.video() != null && ++kept > MAX_VIDEOS_PER_CONVERSATION) {
                    VideoStore.delete(server, m.video());
                    messages.set(i, m.withoutVideo());
                }
            }
        }
        data.markRead(from, to);
        data.markDirty();

        ServerPlayerEntity recipient = server.getPlayerManager().getPlayer(to);
        if (recipient != null) {
            JsonObject event = new JsonObject();
            event.add("message", messageJson(message));
            event.addProperty("name", name);
            event.addProperty("unread", data.totalUnread(to));
            sendEvent(recipient, "message", event);
        }
        JsonObject out = new JsonObject();
        out.add("message", messageJson(message));
        return out;
    }

    /** Streams a voice message's sound, to the two people of its conversation only. */
    private static JsonObject voice(ServerPlayerEntity player, SocialData data, JsonObject args) {
        UUID peer = uuid(args, "peer");
        String id = string(args, "id");
        boolean theirs = data.conversation(player.getUuid(), peer, false).stream().anyMatch(m -> id.equals(m.voice()));
        byte[] sound = theirs ? VoiceStore.read(player.getServer(), id) : null;
        if (sound == null) {
            throw new Refused("not_found");
        }
        int total = Math.max(1, (sound.length + SocialPayloads.DOWNLOAD_CHUNK - 1) / SocialPayloads.DOWNLOAD_CHUNK);
        for (int i = 0; i < total; i++) {
            int from = i * SocialPayloads.DOWNLOAD_CHUNK;
            byte[] part = Arrays.copyOfRange(sound, from, Math.min(sound.length, from + SocialPayloads.DOWNLOAD_CHUNK));
            ServerPlayNetworking.send(player, new SocialPayloads.ImageChunk(id, i, total, part));
        }
        JsonObject out = new JsonObject();
        out.addProperty("bytes", sound.length);
        return out;
    }

    // ---- uploads ----

    private static void receiveChunk(ServerPlayerEntity player, SocialPayloads.UploadChunk chunk) {
        UUID id = player.getUuid();
        if (chunk.index() == 0) {
            if (chunk.total() < 1 || chunk.total() > MAX_UPLOAD_CHUNKS) {
                uploads.remove(id);
                return;
            }
            uploads.put(id, new Upload(chunk.uploadId(), chunk.total()));
        }
        Upload upload = uploads.get(id);
        if (upload == null || upload.id != chunk.uploadId() || upload.total != chunk.total()
                || chunk.index() != upload.received || upload.complete()) {
            uploads.remove(id);
            return;
        }
        upload.data.writeBytes(chunk.data());
        upload.received++;
        if (upload.data.size() > MAX_UPLOAD_BYTES) {
            uploads.remove(id);
        }
    }

    private static final class Upload {
        final int id;
        final int total;
        final ByteArrayOutputStream data = new ByteArrayOutputStream();
        int received;

        Upload(int id, int total) {
            this.id = id;
            this.total = total;
        }

        boolean complete() {
            return received == total;
        }

        byte[] bytes() {
            return data.toByteArray();
        }
    }

    // ---- helpers ----

    /** The finished upload {@code id} of this player, which is then forgotten. */
    static byte[] takeUpload(ServerPlayerEntity player, int id) {
        Upload upload = uploads.get(player.getUuid());
        if (upload == null || upload.id != id || !upload.complete()) {
            throw new Refused("upload_missing");
        }
        uploads.remove(player.getUuid());
        return upload.bytes();
    }

    private static void cooldown(ServerPlayerEntity player, String action) {
        Long wait = COOLDOWNS.get(action);
        if (wait == null) {
            return;
        }
        long now = System.currentTimeMillis();
        Map<String, Long> times = lastAction.computeIfAbsent(player.getUuid(), k -> new HashMap<>());
        Long last = times.get(action);
        if (last != null && now - last < wait) {
            throw new Refused("slow_down");
        }
        times.put(action, now);
    }

    private static boolean canDelete(ServerPlayerEntity player, Post post) {
        return post.author.equals(player.getUuid()) || player.hasPermissionLevel(2);
    }

    private static Post requirePost(SocialData data, JsonObject args) {
        Post post = data.findPost(args.get("post").getAsLong());
        if (post == null) {
            throw new Refused("not_found");
        }
        return post;
    }

    static String string(JsonObject args, String key) {
        return Fields.string(args, key);
    }

    /** Pure request parsing also used without initializing Fabric game rules. */
    static final class Fields {
        static String string(JsonObject args, String key) {
            return args.has(key) && args.get(key).isJsonPrimitive() ? args.get(key).getAsString() : "";
        }
    }

    static UUID uuid(JsonObject args, String key) {
        try {
            return UUID.fromString(string(args, key));
        } catch (IllegalArgumentException e) {
            throw new Refused("bad_request");
        }
    }

    private static JsonObject postJson(ServerPlayerEntity viewer, SocialData data, Post post) {
        JsonObject json = new JsonObject();
        json.addProperty("id", post.id);
        json.addProperty("author", post.author.toString());
        json.addProperty("name", data.name(post.author));
        json.addProperty("time", post.time);
        json.addProperty("image", post.imageId);
        if (post.video != null) {
            json.addProperty("video", post.video);
            json.addProperty("videoBytes", post.videoBytes);
        }
        json.addProperty("w", post.width);
        json.addProperty("h", post.height);
        json.addProperty("caption", post.caption);
        json.add("details", JsonParser.parseString(post.details.isEmpty() ? "{}" : post.details));
        json.addProperty("likes", post.likes.size());
        json.addProperty("liked", post.likes.contains(viewer.getUuid()));
        json.addProperty("comments", post.comments.size());
        json.addProperty("canDelete", canDelete(viewer, post));
        return json;
    }

    private static JsonObject commentJson(SocialData data, Comment comment) {
        JsonObject json = new JsonObject();
        json.addProperty("id", comment.id());
        json.addProperty("author", comment.author().toString());
        json.addProperty("name", data.name(comment.author()));
        json.addProperty("time", comment.time());
        json.addProperty("text", comment.text());
        return json;
    }

    private static JsonObject messageJson(Message message) {
        JsonObject json = new JsonObject();
        json.addProperty("id", message.id());
        json.addProperty("from", message.from().toString());
        json.addProperty("to", message.to().toString());
        json.addProperty("time", message.time());
        json.addProperty("text", message.text());
        if (message.isVoice()) {
            if (message.voice() != null) {
                json.addProperty("voice", message.voice());
            }
            json.addProperty("voiceMs", message.voiceMs());
            json.addProperty("wave", message.wave());
        }
        if (message.isPhoto()) {
            if (message.image() != null) {
                json.addProperty("image", message.image());
            }
            json.addProperty("imageW", message.imageW());
            json.addProperty("imageH", message.imageH());
        }
        if (message.isVideo()) {
            if (message.video() != null) {
                json.addProperty("video", message.video());
            }
            json.addProperty("videoBytes", message.videoBytes());
        }
        return json;
    }

    private static void notify(MinecraftServer server, UUID actor, UUID target, String type, JsonObject event) {
        if (target.equals(actor)) {
            return;
        }
        ServerPlayerEntity player = server.getPlayerManager().getPlayer(target);
        if (player != null) {
            sendEvent(player, type, event);
        }
    }

    private static void broadcast(MinecraftServer server, UUID actor, String type, JsonObject event) {
        for (ServerPlayerEntity player : server.getPlayerManager().getPlayerList()) {
            if (!player.getUuid().equals(actor)) {
                sendEvent(player, type, event);
            }
        }
    }

    static void sendEvent(ServerPlayerEntity player, String type, JsonObject event) {
        if (ServerPlayNetworking.canSend(player, SocialPayloads.Event.ID)) {
            ServerPlayNetworking.send(player, new SocialPayloads.Event(type, event.toString()));
        }
    }

    /** A request the server turned down; the message is a short key the phone translates. */
    static final class Refused extends RuntimeException {
        Refused(String key) {
            super(key, null, false, false);
        }
    }
}
