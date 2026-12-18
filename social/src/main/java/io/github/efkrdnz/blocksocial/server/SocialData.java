package io.github.efkrdnz.blocksocial.server;

import io.github.efkrdnz.blocksocial.BlockSocial;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;
import net.minecraft.datafixer.DataFixTypes;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtHelper;
import net.minecraft.nbt.NbtList;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.PersistentState;

/**
 * Everything BlockSocial keeps about a world: posts, comments, likes and direct messages.
 * Saved in the world folder as {@code data/blocksocial.dat}; photos sit next to it in
 * {@code blocksocial/images/}. Nothing leaves the Minecraft server.
 */
public final class SocialData extends PersistentState {
    /** Direct messages kept per conversation; older ones are dropped. */
    public static final int MAX_MESSAGES_PER_CONVERSATION = 500;

    private static final Type<SocialData> TYPE = new Type<>(SocialData::new, SocialData::read,
            // Vanilla requires a data-fix type to load the file; this one has no fixes that touch our keys.
            DataFixTypes.SAVED_DATA_COMMAND_STORAGE);

    public final List<Post> posts = new ArrayList<>();
    /** Messages of each conversation, oldest first. */
    public final Map<ConversationKey, List<Message>> conversations = new HashMap<>();
    /** For each player, the id of the newest message they have read from each peer. */
    public final Map<UUID, Map<UUID, Long>> lastRead = new HashMap<>();
    /** The last known name of every player who has joined. */
    public final Map<UUID, String> names = new HashMap<>();
    /** Who each player follows. */
    public final Map<UUID, Set<UUID>> following = new HashMap<>();
    /** Profile texts. */
    public final Map<UUID, String> bios = new HashMap<>();
    private long nextId = 1;

    public static SocialData get(MinecraftServer server) {
        return server.getOverworld().getPersistentStateManager().getOrCreate(TYPE, BlockSocial.MOD_ID);
    }

    public long nextId() {
        markDirty();
        return nextId++;
    }

    public Post findPost(long id) {
        for (Post post : posts) {
            if (post.id == id) {
                return post;
            }
        }
        return null;
    }

    public List<Message> conversation(UUID a, UUID b, boolean create) {
        ConversationKey key = ConversationKey.of(a, b);
        return create ? conversations.computeIfAbsent(key, k -> new ArrayList<>()) : conversations.getOrDefault(key, List.of());
    }

    public long lastRead(UUID reader, UUID peer) {
        return lastRead.getOrDefault(reader, Map.of()).getOrDefault(peer, 0L);
    }

    public void markRead(UUID reader, UUID peer) {
        List<Message> messages = conversation(reader, peer, false);
        if (!messages.isEmpty()) {
            long newest = messages.get(messages.size() - 1).id;
            if (lastRead(reader, peer) < newest) {
                lastRead.computeIfAbsent(reader, k -> new HashMap<>()).put(peer, newest);
                markDirty();
            }
        }
    }

    public int unread(UUID reader, UUID peer) {
        long read = lastRead(reader, peer);
        int count = 0;
        List<Message> messages = conversation(reader, peer, false);
        for (int i = messages.size() - 1; i >= 0 && messages.get(i).id > read; i--) {
            if (!messages.get(i).from.equals(reader)) {
                count++;
            }
        }
        return count;
    }

    public int totalUnread(UUID reader) {
        int total = 0;
        for (ConversationKey key : conversations.keySet()) {
            UUID peer = key.other(reader);
            if (peer != null) {
                total += unread(reader, peer);
            }
        }
        return total;
    }

    public Set<UUID> following(UUID player) {
        return following.getOrDefault(player, Set.of());
    }

    public boolean follows(UUID follower, UUID target) {
        return following(follower).contains(target);
    }

    /** Returns whether anything changed. */
    public boolean setFollowing(UUID follower, UUID target, boolean follow) {
        boolean changed = follow ? following.computeIfAbsent(follower, k -> new LinkedHashSet<>()).add(target)
                : following.containsKey(follower) && following.get(follower).remove(target);
        if (changed) {
            markDirty();
        }
        return changed;
    }

    public List<UUID> followers(UUID target) {
        List<UUID> out = new ArrayList<>();
        following.forEach((follower, targets) -> {
            if (targets.contains(target)) {
                out.add(follower);
            }
        });
        return out;
    }

    public int postCount(UUID author) {
        int count = 0;
        for (Post post : posts) {
            if (post.author.equals(author)) {
                count++;
            }
        }
        return count;
    }

    public String name(UUID id) {
        return names.getOrDefault(id, "?");
    }

    // ---- saving ----

    @Override
    public NbtCompound writeNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup lookup) {
        nbt.putInt("version", 1);
        nbt.putLong("nextId", nextId);
        NbtList postList = new NbtList();
        for (Post post : posts) {
            postList.add(post.write());
        }
        nbt.put("posts", postList);

        NbtList conversationList = new NbtList();
        conversations.forEach((key, messages) -> {
            NbtCompound c = new NbtCompound();
            c.putUuid("a", key.a());
            c.putUuid("b", key.b());
            NbtList list = new NbtList();
            for (Message message : messages) {
                list.add(message.write());
            }
            c.put("messages", list);
            conversationList.add(c);
        });
        nbt.put("conversations", conversationList);

        NbtList readList = new NbtList();
        lastRead.forEach((reader, peers) -> peers.forEach((peer, id) -> {
            NbtCompound r = new NbtCompound();
            r.putUuid("reader", reader);
            r.putUuid("peer", peer);
            r.putLong("id", id);
            readList.add(r);
        }));
        nbt.put("lastRead", readList);

        NbtList nameList = new NbtList();
        names.forEach((id, name) -> {
            NbtCompound n = new NbtCompound();
            n.putUuid("id", id);
            n.putString("name", name);
            nameList.add(n);
        });
        nbt.put("names", nameList);

        NbtList followList = new NbtList();
        following.forEach((follower, targets) -> targets.forEach(target -> {
            NbtCompound f = new NbtCompound();
            f.putUuid("follower", follower);
            f.putUuid("target", target);
            followList.add(f);
        }));
        nbt.put("follows", followList);

        NbtList bioList = new NbtList();
        bios.forEach((id, bio) -> {
            NbtCompound b = new NbtCompound();
            b.putUuid("id", id);
            b.putString("bio", bio);
            bioList.add(b);
        });
        nbt.put("bios", bioList);
        return nbt;
    }

    private static SocialData read(NbtCompound nbt, RegistryWrapper.WrapperLookup lookup) {
        SocialData data = new SocialData();
        data.nextId = Math.max(1, nbt.getLong("nextId"));
        for (NbtElement e : nbt.getList("posts", NbtElement.COMPOUND_TYPE)) {
            data.posts.add(Post.read((NbtCompound) e));
        }
        for (NbtElement e : nbt.getList("conversations", NbtElement.COMPOUND_TYPE)) {
            NbtCompound c = (NbtCompound) e;
            List<Message> messages = new ArrayList<>();
            for (NbtElement m : c.getList("messages", NbtElement.COMPOUND_TYPE)) {
                messages.add(Message.read((NbtCompound) m));
            }
            data.conversations.put(ConversationKey.of(c.getUuid("a"), c.getUuid("b")), messages);
        }
        for (NbtElement e : nbt.getList("lastRead", NbtElement.COMPOUND_TYPE)) {
            NbtCompound r = (NbtCompound) e;
            data.lastRead.computeIfAbsent(r.getUuid("reader"), k -> new HashMap<>()).put(r.getUuid("peer"), r.getLong("id"));
        }
        for (NbtElement e : nbt.getList("names", NbtElement.COMPOUND_TYPE)) {
            NbtCompound n = (NbtCompound) e;
            data.names.put(n.getUuid("id"), n.getString("name"));
        }
        for (NbtElement e : nbt.getList("follows", NbtElement.COMPOUND_TYPE)) {
            NbtCompound f = (NbtCompound) e;
            data.following.computeIfAbsent(f.getUuid("follower"), k -> new LinkedHashSet<>()).add(f.getUuid("target"));
        }
        for (NbtElement e : nbt.getList("bios", NbtElement.COMPOUND_TYPE)) {
            NbtCompound b = (NbtCompound) e;
            data.bios.put(b.getUuid("id"), b.getString("bio"));
        }
        return data;
    }

    // ---- records ----

    /** The two players of a conversation, in a fixed order so either can look it up. */
    public record ConversationKey(UUID a, UUID b) {
        public static ConversationKey of(UUID x, UUID y) {
            return x.compareTo(y) <= 0 ? new ConversationKey(x, y) : new ConversationKey(y, x);
        }

        public UUID other(UUID self) {
            if (a.equals(self)) {
                return b;
            }
            return b.equals(self) ? a : null;
        }
    }

    public static final class Post {
        public long id;
        public UUID author;
        public long time;
        public String imageId;
        @Nullable public String video;
        public int videoBytes;
        public int width;
        public int height;
        public String caption;
        /** The photo details the author chose to share, as a JSON object. */
        public String details;
        public final Set<UUID> likes = new LinkedHashSet<>();
        public final List<Comment> comments = new ArrayList<>();

        NbtCompound write() {
            NbtCompound nbt = new NbtCompound();
            nbt.putLong("id", id);
            nbt.putUuid("author", author);
            nbt.putLong("time", time);
            nbt.putString("image", imageId);
            if (video != null) {
                nbt.putString("video", video);
                nbt.putInt("videoBytes", videoBytes);
            }
            nbt.putInt("w", width);
            nbt.putInt("h", height);
            nbt.putString("caption", caption);
            nbt.putString("details", details);
            NbtList likeList = new NbtList();
            for (UUID like : likes) {
                likeList.add(NbtHelper.fromUuid(like));
            }
            nbt.put("likes", likeList);
            NbtList commentList = new NbtList();
            for (Comment comment : comments) {
                NbtCompound c = new NbtCompound();
                c.putLong("id", comment.id());
                c.putUuid("author", comment.author());
                c.putLong("time", comment.time());
                c.putString("text", comment.text());
                commentList.add(c);
            }
            nbt.put("comments", commentList);
            return nbt;
        }

        static Post read(NbtCompound nbt) {
            Post post = new Post();
            post.id = nbt.getLong("id");
            post.author = nbt.getUuid("author");
            post.time = nbt.getLong("time");
            post.imageId = nbt.getString("image");
            if (nbt.contains("video")) {
                post.video = nbt.getString("video");
                post.videoBytes = nbt.getInt("videoBytes");
            }
            post.width = nbt.getInt("w");
            post.height = nbt.getInt("h");
            post.caption = nbt.getString("caption");
            post.details = nbt.getString("details");
            for (NbtElement e : nbt.getList("likes", NbtElement.INT_ARRAY_TYPE)) {
                post.likes.add(NbtHelper.toUuid(e));
            }
            for (NbtElement e : nbt.getList("comments", NbtElement.COMPOUND_TYPE)) {
                NbtCompound c = (NbtCompound) e;
                post.comments.add(new Comment(c.getLong("id"), c.getUuid("author"), c.getLong("time"), c.getString("text")));
            }
            return post;
        }
    }

    public record Comment(long id, UUID author, long time, String text) {
    }

    /**
     * A message: text, or a voice message ({@code voice} is the id of its sound, {@code voiceMs}
     * its length and {@code wave} its little waveform). A voice message whose sound was let go
     * to save space keeps its length but no id.
     */
    /** Whether this picture was sent in a private message (so only its conversation may see it). */
    public boolean isPrivateImage(String imageId) {
        for (List<Message> messages : conversations.values()) {
            for (Message m : messages) {
                if (imageId.equals(m.image())) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Private text, voice, photo or video. The attachment id becomes null after retention expires.
     */
    public record Message(long id, UUID from, UUID to, long time, String text, @Nullable String voice, int voiceMs, String wave,
                          @Nullable String image, int imageW, int imageH, @Nullable String video, int videoBytes) {
        public Message(long id, UUID from, UUID to, long time, String text) {
            this(id, from, to, time, text, null, 0, "");
        }

        public Message(long id, UUID from, UUID to, long time, String text, @Nullable String voice, int voiceMs, String wave) {
            this(id, from, to, time, text, voice, voiceMs, wave, null, 0, 0);
        }

        public Message(long id, UUID from, UUID to, long time, String text, @Nullable String voice, int voiceMs, String wave,
                       @Nullable String image, int imageW, int imageH) {
            this(id, from, to, time, text, voice, voiceMs, wave, image, imageW, imageH, null, 0);
        }

        public boolean isVideo() {
            return videoBytes > 0;
        }

        public Message withoutVideo() {
            return new Message(id, from, to, time, text, voice, voiceMs, wave, image, imageW, imageH, null, videoBytes);
        }

        public boolean isPhoto() {
            return imageW > 0;
        }

        /** The same message with its picture gone. */
        public Message withoutPhoto() {
            return new Message(id, from, to, time, text, voice, voiceMs, wave, null, imageW, imageH);
        }

        public boolean isVoice() {
            return voiceMs > 0;
        }

        /** The same message with its sound gone. */
        public Message withoutSound() {
            return new Message(id, from, to, time, text, null, voiceMs, wave, image, imageW, imageH);
        }

        NbtCompound write() {
            NbtCompound nbt = new NbtCompound();
            nbt.putLong("id", id);
            nbt.putUuid("from", from);
            nbt.putUuid("to", to);
            nbt.putLong("time", time);
            nbt.putString("text", text);
            if (isVoice()) {
                if (voice != null) {
                    nbt.putString("voice", voice);
                }
                nbt.putInt("voiceMs", voiceMs);
                nbt.putString("wave", wave);
            }
            if (isPhoto()) {
                if (image != null) {
                    nbt.putString("image", image);
                }
                nbt.putInt("imageW", imageW);
                nbt.putInt("imageH", imageH);
            }
            if (isVideo()) {
                if (video != null) {
                    nbt.putString("video", video);
                }
                nbt.putInt("videoBytes", videoBytes);
            }
            return nbt;
        }

        static Message read(NbtCompound nbt) {
            return new Message(nbt.getLong("id"), nbt.getUuid("from"), nbt.getUuid("to"), nbt.getLong("time"), nbt.getString("text"),
                    nbt.contains("voice") ? nbt.getString("voice") : null, nbt.getInt("voiceMs"), nbt.getString("wave"),
                    nbt.contains("image") ? nbt.getString("image") : null, nbt.getInt("imageW"), nbt.getInt("imageH"),
                    nbt.contains("video") ? nbt.getString("video") : null, nbt.getInt("videoBytes"));
        }
    }
}
