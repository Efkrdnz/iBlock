package io.github.efkrdnz.blocksocial.server;

import io.github.efkrdnz.blocksocial.BlockSocial;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.datafixer.DataFixTypes;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtList;
import net.minecraft.nbt.NbtString;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.PersistentState;

/** BlockWeb's sites, saved in the world as {@code data/blocksocial_web.dat}. */
public final class WebData extends PersistentState {
    private static final Type<WebData> TYPE = new Type<>(WebData::new, WebData::read, DataFixTypes.SAVED_DATA_COMMAND_STORAGE);

    /** By address (without ".block"). */
    public final Map<String, Site> sites = new LinkedHashMap<>();

    public static final class Site {
        public String address;
        public UUID owner;
        public boolean unlisted;
        final Map<String, Lock> locks = new LinkedHashMap<>();

        boolean ownedBy(UUID actor) {
            return owner != null && owner.equals(actor);
        }
        public String title;
        public int color;
        public long created;
        public long updated;
        public int views;
        /** Page name to markup, "home" first. */
        public final Map<String, String> pages = new LinkedHashMap<>();
        /** Images uploaded for the site, deleted with it. */
        public final List<String> images = new ArrayList<>();
    }

    static final class Lock {
        final String salt;
        final String verifier;

        Lock(String salt, String verifier) {
            this.salt = salt;
            this.verifier = verifier;
        }

        boolean valid() {
            return salt.matches("[0-9a-f]{32}") && verifier.matches("[0-9a-f]{64}");
        }
    }

    // Transient, one outstanding challenge per player. Lock identity binds it to this page and revision.
    record Challenge(Lock lock, String nonce, long issued) {}
    final Map<UUID, Challenge> challenges = new LinkedHashMap<>();

    public static WebData get(MinecraftServer server) {
        return server.getOverworld().getPersistentStateManager().getOrCreate(TYPE, BlockSocial.MOD_ID + "_web");
    }

    public long sitesOf(UUID owner) {
        return sites.values().stream().filter(s -> s.ownedBy(owner)).count();
    }

    @Override
    public NbtCompound writeNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup registries) {
        NbtList list = new NbtList();
        for (Site site : sites.values()) {
            NbtCompound tag = new NbtCompound();
            tag.putString("address", site.address);
            if (site.owner != null) tag.putUuid("owner", site.owner);
            tag.putBoolean("unlisted", site.unlisted);
            tag.putString("title", site.title);
            tag.putInt("color", site.color);
            tag.putLong("created", site.created);
            tag.putLong("updated", site.updated);
            tag.putInt("views", site.views);
            NbtList pages = new NbtList();
            site.pages.forEach((name, markup) -> {
                NbtCompound page = new NbtCompound();
                page.putString("name", name);
                page.putString("markup", markup);
                Lock lock = site.locks.get(name);
                if (lock != null) {
                    NbtCompound key = new NbtCompound();
                    key.putString("salt", lock.salt);
                    key.putString("verifier", lock.verifier);
                    page.put("lockV1", key);
                }
                pages.add(page);
            });
            tag.put("pages", pages);
            NbtList images = new NbtList();
            site.images.forEach(id -> images.add(NbtString.of(id)));
            tag.put("images", images);
            list.add(tag);
        }
        nbt.put("sites", list);
        return nbt;
    }

    static WebData read(NbtCompound nbt, RegistryWrapper.WrapperLookup registries) {
        WebData data = new WebData();
        for (NbtElement element : nbt.getList("sites", NbtElement.COMPOUND_TYPE)) {
            NbtCompound tag = (NbtCompound) element;
            Site site = new Site();
            site.address = tag.getString("address");
            site.owner = tag.containsUuid("owner") ? tag.getUuid("owner") : null;
            if (site.owner == null) {
                BlockSocial.LOGGER.warn("BlockWeb site {} has no valid owner UUID and is read-only", site.address);
            }
            site.unlisted = tag.getBoolean("unlisted");
            site.title = tag.getString("title");
            site.color = tag.getInt("color");
            site.created = tag.getLong("created");
            site.updated = tag.getLong("updated");
            site.views = tag.getInt("views");
            for (NbtElement p : tag.getList("pages", NbtElement.COMPOUND_TYPE)) {
                NbtCompound page = (NbtCompound) p;
                String name = page.getString("name");
                site.pages.put(name, page.getString("markup"));
                if (page.contains("lockV1")) {
                    NbtCompound key = page.getCompound("lockV1");
                    site.locks.put(name, new Lock(key.getString("salt"), key.getString("verifier")));
                }
            }
            for (NbtElement i : tag.getList("images", NbtElement.STRING_TYPE)) {
                site.images.add(i.asString());
            }
            if (!site.address.isEmpty() && site.pages.containsKey("home")) {
                data.sites.put(site.address, site);
            }
        }
        return data;
    }
}
