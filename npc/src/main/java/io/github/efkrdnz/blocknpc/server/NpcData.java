package io.github.efkrdnz.blocknpc.server;

import io.github.efkrdnz.blocknpc.BlockNpc;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.datafixer.DataFixTypes;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtList;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.PersistentState;

/** The NPCs of a world, saved in {@code data/blocknpc.dat}. */
public final class NpcData extends PersistentState {
    private static final Type<NpcData> TYPE = new Type<>(NpcData::new, NpcData::read,
            // Vanilla requires a data-fix type to load the file; this one has no fixes that touch our keys.
            DataFixTypes.SAVED_DATA_COMMAND_STORAGE);

    public final Map<UUID, Npc> npcs = new LinkedHashMap<>();

    public static NpcData get(MinecraftServer server) {
        return server.getOverworld().getPersistentStateManager().getOrCreate(TYPE, BlockNpc.MOD_ID);
    }

    @Override
    public NbtCompound writeNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup lookup) {
        NbtList list = new NbtList();
        npcs.values().forEach(npc -> list.add(npc.write()));
        nbt.put("npcs", list);
        return nbt;
    }

    private static NpcData read(NbtCompound nbt, RegistryWrapper.WrapperLookup lookup) {
        NpcData data = new NpcData();
        for (NbtElement e : nbt.getList("npcs", NbtElement.COMPOUND_TYPE)) {
            Npc npc = Npc.read((NbtCompound) e);
            data.npcs.put(npc.id(), npc);
        }
        return data;
    }
}
