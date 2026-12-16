package io.github.efkrdnz.maidlink.client;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.List;
import org.jetbrains.annotations.Nullable;

/** The player's maids as the server last listed them, shared by the app and the Messages app. */
public final class MaidDirectory {
    private static List<MaidEntry> maids = List.of();
    private static long fetchedAt;
    private static boolean fetching;

    private MaidDirectory() {
    }

    public static List<MaidEntry> all() {
        return maids;
    }

    @Nullable
    public static MaidEntry find(String id) {
        for (MaidEntry maid : maids) {
            if (maid.id().equals(id)) {
                return maid;
            }
        }
        return null;
    }

    /** Asks the server again, at most every two seconds. */
    public static void refresh(Runnable changed) {
        long now = System.currentTimeMillis();
        if (fetching || !MaidNet.available() || now - fetchedAt < 2000) {
            return;
        }
        fetching = true;
        MaidNet.request("maids", new JsonObject()).whenComplete((json, error) -> {
            fetching = false;
            fetchedAt = System.currentTimeMillis();
            if (error == null) {
                update(json);
                changed.run();
            }
        });
    }

    /** Takes a "maids" answer, from here or from the app's own list. */
    public static void update(JsonObject json) {
        List<MaidEntry> list = new ArrayList<>();
        for (JsonElement element : json.getAsJsonArray("maids")) {
            MaidEntry entry = MaidEntry.of(element.getAsJsonObject());
            list.add(entry);
            MaidChats.get(entry.id(), entry.name());
        }
        maids = List.copyOf(list);
    }

    static void reset() {
        maids = List.of();
        fetchedAt = 0;
    }
}
