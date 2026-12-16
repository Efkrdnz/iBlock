package io.github.efkrdnz.spytech.server;

import io.github.efkrdnz.spytech.SpyTech;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtList;
import net.minecraft.nbt.NbtString;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.PersistentState;

/** What lasts with the world: the bugs in players' phones, and each phone's security log. */
public final class SpyData extends PersistentState {
    public static final int LOG_SIZE = 20;
    private static final PersistentState.Type<SpyData> TYPE = new PersistentState.Type<>(SpyData::new, SpyData::read, null);

    /** Bugs by who planted them: hacker → the players whose phones they bugged. */
    public final Map<UUID, Set<UUID>> bugs = new HashMap<>();
    /** Each player's security log, newest first. */
    public final Map<UUID, List<LogEntry>> logs = new HashMap<>();
    /** Players whose phone was jailbroken with a GhostNet Chip: only they can run GhostNet. */
    public final Set<UUID> jailbroken = new LinkedHashSet<>();

    /** One line of a phone's security log. {@code who} is empty when the hacker stayed hidden. */
    public record LogEntry(long time, String kind, String who, String what) {
        NbtCompound write() {
            NbtCompound nbt = new NbtCompound();
            nbt.putLong("time", time);
            nbt.putString("kind", kind);
            nbt.putString("who", who);
            nbt.putString("what", what);
            return nbt;
        }

        static LogEntry read(NbtCompound nbt) {
            return new LogEntry(nbt.getLong("time"), nbt.getString("kind"), nbt.getString("who"), nbt.getString("what"));
        }
    }

    public static SpyData get(MinecraftServer server) {
        return server.getOverworld().getPersistentStateManager().getOrCreate(TYPE, SpyTech.MOD_ID);
    }

    public boolean bugged(UUID hacker, UUID victim) {
        Set<UUID> set = bugs.get(hacker);
        return set != null && set.contains(victim);
    }

    public void addBug(UUID hacker, UUID victim) {
        bugs.computeIfAbsent(hacker, k -> new LinkedHashSet<>()).add(victim);
        markDirty();
    }

    public boolean removeBug(UUID hacker, UUID victim) {
        Set<UUID> set = bugs.get(hacker);
        boolean removed = set != null && set.remove(victim);
        if (set != null && set.isEmpty()) {
            bugs.remove(hacker);
        }
        if (removed) {
            markDirty();
        }
        return removed;
    }

    /** Who has bugged this player's phone. */
    public List<UUID> buggedBy(UUID victim) {
        List<UUID> list = new ArrayList<>();
        bugs.forEach((hacker, victims) -> {
            if (victims.contains(victim)) {
                list.add(hacker);
            }
        });
        return list;
    }

    public void log(UUID player, LogEntry entry) {
        List<LogEntry> log = logs.computeIfAbsent(player, k -> new ArrayList<>());
        log.addFirst(entry);
        while (log.size() > LOG_SIZE) {
            log.removeLast();
        }
        markDirty();
    }

    public List<LogEntry> log(UUID player) {
        return logs.getOrDefault(player, List.of());
    }

    @Override
    public NbtCompound writeNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup lookup) {
        NbtCompound bugsNbt = new NbtCompound();
        bugs.forEach((hacker, victims) -> {
            NbtList list = new NbtList();
            victims.forEach(victim -> list.add(NbtString.of(victim.toString())));
            bugsNbt.put(hacker.toString(), list);
        });
        nbt.put("bugs", bugsNbt);
        NbtCompound logsNbt = new NbtCompound();
        logs.forEach((player, entries) -> {
            NbtList list = new NbtList();
            entries.forEach(entry -> list.add(entry.write()));
            logsNbt.put(player.toString(), list);
        });
        nbt.put("logs", logsNbt);
        NbtList jailbrokenNbt = new NbtList();
        jailbroken.forEach(player -> jailbrokenNbt.add(NbtString.of(player.toString())));
        nbt.put("jailbroken", jailbrokenNbt);
        return nbt;
    }

    private static SpyData read(NbtCompound nbt, RegistryWrapper.WrapperLookup lookup) {
        SpyData data = new SpyData();
        NbtCompound bugsNbt = nbt.getCompound("bugs");
        for (String hacker : bugsNbt.getKeys()) {
            Set<UUID> victims = new LinkedHashSet<>();
            for (NbtElement victim : bugsNbt.getList(hacker, NbtElement.STRING_TYPE)) {
                victims.add(UUID.fromString(victim.asString()));
            }
            data.bugs.put(UUID.fromString(hacker), victims);
        }
        NbtCompound logsNbt = nbt.getCompound("logs");
        for (String player : logsNbt.getKeys()) {
            List<LogEntry> entries = new ArrayList<>();
            for (NbtElement entry : logsNbt.getList(player, NbtElement.COMPOUND_TYPE)) {
                entries.add(LogEntry.read((NbtCompound) entry));
            }
            data.logs.put(UUID.fromString(player), entries);
        }
        for (NbtElement player : nbt.getList("jailbroken", NbtElement.STRING_TYPE)) {
            data.jailbroken.add(UUID.fromString(player.asString()));
        }
        return data;
    }
}
