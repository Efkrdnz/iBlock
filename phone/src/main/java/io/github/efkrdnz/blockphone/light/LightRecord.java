package io.github.efkrdnz.blockphone.light;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.datafixer.DataFixTypes;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtList;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.PersistentState;

/**
 * Every light block the phone has put in one world, saved with the world. Normally the lights
 * are all taken away again (when the flashlight goes off, the player leaves or the server
 * stops), but if the server crashes or is killed they would stay; this list lets the next start
 * find and remove them.
 */
final class LightRecord extends PersistentState {
    private static final Type<LightRecord> TYPE = new Type<>(LightRecord::new, LightRecord::read,
            // Vanilla requires a data-fix type to load the file; this one has no fixes that touch our keys.
            DataFixTypes.SAVED_DATA_COMMAND_STORAGE);

    /** Position to light level. */
    final Map<BlockPos, Integer> lights = new HashMap<>();

    static LightRecord of(ServerWorld world) {
        return world.getPersistentStateManager().getOrCreate(TYPE, "blockphone_lights");
    }

    void put(BlockPos pos, int level) {
        Integer old = lights.put(pos.toImmutable(), level);
        if (old == null || old != level) {
            markDirty();
        }
    }

    void remove(BlockPos pos) {
        if (lights.remove(pos) != null) {
            markDirty();
        }
    }

    private static LightRecord read(NbtCompound nbt, RegistryWrapper.WrapperLookup lookup) {
        LightRecord record = new LightRecord();
        NbtList list = nbt.getList("lights", NbtElement.COMPOUND_TYPE);
        for (int i = 0; i < list.size(); i++) {
            NbtCompound entry = list.getCompound(i);
            record.lights.put(new BlockPos(entry.getInt("x"), entry.getInt("y"), entry.getInt("z")), entry.getInt("level"));
        }
        return record;
    }

    @Override
    public NbtCompound writeNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup lookup) {
        NbtList list = new NbtList();
        lights.forEach((pos, level) -> {
            NbtCompound entry = new NbtCompound();
            entry.putInt("x", pos.getX());
            entry.putInt("y", pos.getY());
            entry.putInt("z", pos.getZ());
            entry.putInt("level", level);
            list.add(entry);
        });
        nbt.put("lights", list);
        return nbt;
    }
}
