package io.github.efkrdnz.blocktech.server;

import io.github.efkrdnz.blocktech.BlockTech;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import net.minecraft.datafixer.DataFixTypes;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtList;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.PersistentState;
import net.minecraft.world.World;

/**
 * Every camera and printer in the world, by owner, so a phone can list its owner's devices
 * even where the chunks aren't loaded. Saved as {@code data/blocktech.dat}. The blocks
 * themselves (their block entities) hold the rest: aim, paper, ink.
 */
public final class TechData extends PersistentState {
    private static final PersistentState.Type<TechData> TYPE = new PersistentState.Type<>(TechData::new, TechData::read,
            // Vanilla requires a data-fix type to load the file; this one has no fixes that touch our keys.
            DataFixTypes.SAVED_DATA_COMMAND_STORAGE);

    public enum Type {
        CAMERA("Camera"), PRINTER("Printer");

        final String defaultName;

        Type(String defaultName) {
            this.defaultName = defaultName;
        }

        public String key() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    public static final class Device {
        public final RegistryKey<World> dimension;
        public final BlockPos pos;
        public final Type type;
        public final UUID owner;
        public String name;

        Device(RegistryKey<World> dimension, BlockPos pos, Type type, UUID owner, String name) {
            this.dimension = dimension;
            this.pos = pos;
            this.type = type;
            this.owner = owner;
            this.name = name;
        }

        public String id() {
            return TechData.id(dimension, pos);
        }
    }

    private final Map<String, Device> devices = new LinkedHashMap<>();
    /** Last known name of every player, to say whose a device is. */
    public final Map<UUID, String> playerNames = new HashMap<>();
    /** MinePros strapped to pets: by the pet's UUID. */
    public final Map<UUID, PetCam> petCams = new java.util.LinkedHashMap<>();

    /** A MinePro on a pet: whose it is and what it's called. */
    public static final class PetCam {
        public final UUID owner;
        public String name;

        public PetCam(UUID owner, String name) {
            this.owner = owner;
            this.name = name;
        }
    }

    public static TechData get(MinecraftServer server) {
        return server.getOverworld().getPersistentStateManager().getOrCreate(TYPE, BlockTech.MOD_ID);
    }

    public static String id(RegistryKey<World> dimension, BlockPos pos) {
        return dimension.getValue() + "|" + pos.getX() + "|" + pos.getY() + "|" + pos.getZ();
    }

    public Device find(String id) {
        return devices.get(id);
    }

    public List<Device> ownedBy(UUID owner) {
        List<Device> list = new ArrayList<>();
        for (Device device : devices.values()) {
            if (device.owner.equals(owner)) {
                list.add(device);
            }
        }
        return list;
    }

    public List<Device> in(RegistryKey<World> dimension, Type type) {
        List<Device> list = new ArrayList<>();
        for (Device device : devices.values()) {
            if (device.type == type && device.dimension.equals(dimension)) {
                list.add(device);
            }
        }
        return list;
    }

    /** "Camera 3": the lowest number this owner hasn't used yet for this kind of device. */
    public String nextName(UUID owner, Type type) {
        for (int n = 1; ; n++) {
            String name = type.defaultName + " " + n;
            boolean used = devices.values().stream().anyMatch(d -> d.owner.equals(owner) && d.name.equals(name));
            if (!used) {
                return name;
            }
        }
    }

    public void add(ServerWorld world, BlockPos pos, Type type, UUID owner, String name) {
        Device device = new Device(world.getRegistryKey(), pos.toImmutable(), type, owner, name);
        devices.put(device.id(), device);
        markDirty();
    }

    public void remove(ServerWorld world, BlockPos pos) {
        if (devices.remove(id(world.getRegistryKey(), pos)) != null) {
            markDirty();
        }
    }

    public void rename(Device device, String name) {
        device.name = name;
        markDirty();
    }

    public String ownerName(UUID owner) {
        return playerNames.getOrDefault(owner, "?");
    }

    @Override
    public NbtCompound writeNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup lookup) {
        NbtList list = new NbtList();
        for (Device device : devices.values()) {
            NbtCompound entry = new NbtCompound();
            entry.putString("dim", device.dimension.getValue().toString());
            entry.putInt("x", device.pos.getX());
            entry.putInt("y", device.pos.getY());
            entry.putInt("z", device.pos.getZ());
            entry.putString("type", device.type.name());
            entry.putUuid("owner", device.owner);
            entry.putString("name", device.name);
            list.add(entry);
        }
        nbt.put("devices", list);
        NbtList names = new NbtList();
        playerNames.forEach((id, name) -> {
            NbtCompound entry = new NbtCompound();
            entry.putUuid("id", id);
            entry.putString("name", name);
            names.add(entry);
        });
        nbt.put("players", names);
        NbtList pets = new NbtList();
        petCams.forEach((pet, cam) -> {
            NbtCompound entry = new NbtCompound();
            entry.putUuid("pet", pet);
            entry.putUuid("owner", cam.owner);
            entry.putString("name", cam.name);
            pets.add(entry);
        });
        nbt.put("pet_cams", pets);
        return nbt;
    }

    private static TechData read(NbtCompound nbt, RegistryWrapper.WrapperLookup lookup) {
        TechData data = new TechData();
        for (NbtElement element : nbt.getList("devices", NbtElement.COMPOUND_TYPE)) {
            NbtCompound entry = (NbtCompound) element;
            try {
                RegistryKey<World> dim = RegistryKey.of(RegistryKeys.WORLD, Identifier.of(entry.getString("dim")));
                BlockPos pos = new BlockPos(entry.getInt("x"), entry.getInt("y"), entry.getInt("z"));
                Device device = new Device(dim, pos, Type.valueOf(entry.getString("type")), entry.getUuid("owner"),
                        entry.getString("name"));
                data.devices.put(device.id(), device);
            } catch (RuntimeException e) {
                BlockTech.LOGGER.warn("Skipping a broken device entry {}", entry);
            }
        }
        for (NbtElement element : nbt.getList("players", NbtElement.COMPOUND_TYPE)) {
            NbtCompound entry = (NbtCompound) element;
            data.playerNames.put(entry.getUuid("id"), entry.getString("name"));
        }
        for (NbtElement element : nbt.getList("pet_cams", NbtElement.COMPOUND_TYPE)) {
            NbtCompound entry = (NbtCompound) element;
            data.petCams.put(entry.getUuid("pet"), new PetCam(entry.getUuid("owner"), entry.getString("name")));
        }
        return data;
    }
}
