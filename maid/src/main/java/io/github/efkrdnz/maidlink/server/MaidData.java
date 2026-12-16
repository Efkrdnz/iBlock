package io.github.efkrdnz.maidlink.server;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.datafixer.DataFixTypes;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtList;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.PersistentState;
import org.jetbrains.annotations.Nullable;

/**
 * The last thing each maid's phone heard from her: her owner, her name and her last snapshot.
 * When her chunk isn't loaded she can still be texted, from what she knew when last seen.
 * Saved as {@code data/maidlink.dat}.
 */
public final class MaidData extends PersistentState {
    private static final PersistentState.Type<MaidData> TYPE = new PersistentState.Type<>(MaidData::new, MaidData::read,
            // Vanilla requires a data-fix type to load the file; this one has no fixes that touch our keys.
            DataFixTypes.SAVED_DATA_COMMAND_STORAGE);

    /** One maid as last seen. */
    public static final class Seen {
        public final UUID maid;
        public final UUID owner;
        public String name;
        public JsonObject snapshot;
        public long seenAt;

        Seen(UUID maid, UUID owner, String name, JsonObject snapshot, long seenAt) {
            this.maid = maid;
            this.owner = owner;
            this.name = name;
            this.snapshot = snapshot;
            this.seenAt = seenAt;
        }
    }

    private final Map<UUID, Seen> maids = new LinkedHashMap<>();

    public static MaidData get(MinecraftServer server) {
        return server.getOverworld().getPersistentStateManager().getOrCreate(TYPE, "maidlink");
    }

    public void saw(UUID maid, UUID owner, String name, JsonObject snapshot) {
        Seen seen = maids.get(maid);
        long now = System.currentTimeMillis();
        if (seen == null || !seen.owner.equals(owner)) {
            maids.put(maid, new Seen(maid, owner, name, snapshot, now));
        } else {
            seen.name = name;
            seen.snapshot = snapshot;
            seen.seenAt = now;
        }
        markDirty();
    }

    @Nullable
    public Seen get(UUID maid) {
        return maids.get(maid);
    }

    public List<Seen> ownedBy(UUID owner) {
        List<Seen> out = new ArrayList<>();
        for (Seen seen : maids.values()) {
            if (seen.owner.equals(owner)) {
                out.add(seen);
            }
        }
        return out;
    }

    /** A maid that died or changed hands: forget her. */
    public void forget(UUID maid) {
        if (maids.remove(maid) != null) {
            markDirty();
        }
    }

    @Override
    public NbtCompound writeNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup lookup) {
        NbtList list = new NbtList();
        for (Seen seen : maids.values()) {
            NbtCompound tag = new NbtCompound();
            tag.putUuid("maid", seen.maid);
            tag.putUuid("owner", seen.owner);
            tag.putString("name", seen.name);
            tag.putString("snapshot", seen.snapshot.toString());
            tag.putLong("seenAt", seen.seenAt);
            list.add(tag);
        }
        nbt.put("maids", list);
        return nbt;
    }

    private static MaidData read(NbtCompound nbt, RegistryWrapper.WrapperLookup lookup) {
        MaidData data = new MaidData();
        for (NbtElement element : nbt.getList("maids", NbtElement.COMPOUND_TYPE)) {
            NbtCompound tag = (NbtCompound) element;
            try {
                JsonObject snapshot = JsonParser.parseString(tag.getString("snapshot")).getAsJsonObject();
                UUID maid = tag.getUuid("maid");
                data.maids.put(maid, new Seen(maid, tag.getUuid("owner"), tag.getString("name"), snapshot, tag.getLong("seenAt")));
            } catch (RuntimeException e) {
                // A damaged entry: drop it.
            }
        }
        return data;
    }
}
