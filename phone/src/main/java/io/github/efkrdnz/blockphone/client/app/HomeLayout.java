package io.github.efkrdnz.blockphone.client.app;

import io.github.efkrdnz.blockphone.client.api.PhoneApp;
import io.github.efkrdnz.blockphone.client.api.PhoneAppearance;
import io.github.efkrdnz.blockphone.client.api.PhoneApps;
import io.github.efkrdnz.blockphone.client.api.PhoneNav;
import io.github.efkrdnz.blockphone.client.settings.PhoneSettings;
import io.github.efkrdnz.blockphone.BlockPhone;
import io.github.efkrdnz.blockphone.client.games.ArcadeApps;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import net.minecraft.util.Identifier;

/**
 * Which apps are on the home screen and in what order, saved in the phone settings. Apps
 * from a newly installed mod are added at the end once; apps the player removed stay off,
 * and apps of a mod that is gone are skipped (and come back if the mod does).
 */
public final class HomeLayout {
    public static final int COLUMNS = 3;
    // Session-only focus, shared by the phone in hand and the full-size grid.
    private static Identifier selectedId;
    private static int selectedSlot;

    /** Store membership includes individual installed games. Only the launcher groups them. */
    public record Catalog(List<PhoneApp> onHome, List<PhoneApp> offHome) {
    }

    private static List<String> lastOrder;
    private static List<PhoneApp> lastAvailable;
    private static Catalog catalog;
    private static List<PhoneApp> tiles;
    private static List<PhoneApp> games;

    /** Launcher-only tile. Its old id preserves the player's folder position across upgrades. */
    public static final PhoneApp FOLDER = new PhoneApp() {
        public Identifier id() { return Identifier.of("blockphone", "games"); }
        public Text name() { return Text.translatable("app.blockphone.games"); }
        public Identifier icon() { return Identifier.of("blockphone", "textures/gui/app/games.png"); }
        public Screen open(Screen home) { return home; }
    };
    private static final List<String> DOCK = List.of(
            "blocksocial:messages", "blockphone:browser", "blockphone:camera", "blockphone:settings",
            "blockphone:gallery", "blockphone:maps", "blockphone:store");
    private static List<PhoneApp> dockSource;
    private static List<PhoneApp> launcher;
    private static int gridCount;

    private HomeLayout() {
    }

    /** Keep the same app through moves and unlocks. If it disappears, pick its nearest slot. */
    public static int selectedIndex(List<PhoneApp> apps) {
        if (apps.isEmpty()) {
            return -1;
        }
        for (int i = 0; i < apps.size(); i++) {
            if (apps.get(i).id().equals(selectedId)) {
                selectedSlot = i;
                return i;
            }
        }
        return select(apps, selectedSlot);
    }

    public static int select(List<PhoneApp> apps, int index) {
        if (apps.isEmpty()) {
            return -1;
        }
        selectedSlot = Math.clamp(index, 0, apps.size() - 1);
        selectedId = apps.get(selectedSlot).id();
        return selectedSlot;
    }

    /** An app may also have been opened directly from the Store. */
    public static void focus(PhoneApp app) {
        selectedId = app.isGame() ? FOLDER.id() : app.id();
    }

    /** Both grids use the same arrows, including a partially filled last row. */
    public static int neighbor(int index, int count, PhoneNav direction) {
        return switch (direction) {
            case LEFT -> Math.max(0, index - 1);
            case RIGHT -> Math.min(count - 1, index + 1);
            case UP -> index < COLUMNS ? index : index - COLUMNS;
            case DOWN -> index / COLUMNS == (count - 1) / COLUMNS ? index : Math.min(count - 1, index + COLUMNS);
            default -> index;
        };
    }

    public static List<PhoneApp> apps() {
        sync();
        return tiles;
    }

    public static List<PhoneApp> games() {
        sync();
        return games;
    }

    public static boolean canLaunch(PhoneApp app) {
        return app != FOLDER && (!app.isGame() || games().contains(app));
    }

    /** Sky pins up to four available home apps. Neither the saved order nor the Store is changed. */
    public static List<PhoneApp> forLauncher(List<PhoneApp> home) {
        if (!PhoneAppearance.modern()) {
            return home;
        }
        if (!home.equals(dockSource)) {
            List<PhoneApp> pins = new ArrayList<>(4);
            for (String id : DOCK) {
                for (PhoneApp app : home) {
                    if (id.equals(app.id().toString())) {
                        pins.add(app);
                        break;
                    }
                }
                if (pins.size() == 4) {
                    break;
                }
            }
            List<PhoneApp> ordered = new ArrayList<>(home);
            ordered.removeAll(pins);
            gridCount = ordered.size();
            ordered.addAll(pins);
            launcher = List.copyOf(ordered);
            dockSource = home;
        }
        return launcher;
    }

    public static int gridCount(List<PhoneApp> apps) {
        return apps == launcher ? gridCount : apps.size();
    }

    public static Catalog catalog() {
        sync();
        return catalog;
    }

    public static boolean contains(PhoneApp app) {
        return sync().contains(app.id().toString());
    }

    public static void add(PhoneApp app) {
        if (app.isGame() && !app.available()) return;
        List<String> home = sync();
        if (!home.contains(app.id().toString())) {
            home.add(app.id().toString());
            PhoneSettings.save();
        }
    }

    public static void remove(PhoneApp app) {
        if (app.removable() && sync().remove(app.id().toString())) {
            PhoneSettings.save();
        }
    }

    /** Moves {@code app} to {@code index} among the apps shown on the home screen. */
    public static void move(PhoneApp app, int index) {
        List<PhoneApp> ordered = forLauncher(PhoneApps.home());
        List<PhoneApp> shown = new ArrayList<>(ordered.subList(0, gridCount(ordered)));
        if (!shown.remove(app)) {
            return;
        }
        shown.add(Math.max(0, Math.min(index, shown.size())), app);
        List<String> home = PhoneSettings.get().home;
        // Reorder visible slots only. A locked or absent app retains its saved position.
        var visibleIds = new HashSet<String>();
        shown.forEach(a -> visibleIds.add(a.id().toString()));
        int next = 0;
        for (int i = 0; i < home.size(); i++) {
            if (visibleIds.contains(home.get(i))) {
                home.set(i, shown.get(next++).id().toString());
            }
        }
        PhoneSettings.save();
    }

    /** The saved home list, with apps never seen before added to it. */
    private static List<String> sync() {
        PhoneSettings.Data data = PhoneSettings.get();
        List<PhoneApp> available = PhoneApps.all().stream().filter(PhoneApp::available).toList();
        if (catalog != null && lastOrder.equals(data.home) && lastAvailable.equals(available)) {
            return data.home;
        }
        if (rebuild(data, available)) PhoneSettings.save();
        return data.home;
    }

    private static boolean rebuild(PhoneSettings.Data data, List<PhoneApp> available) {
        boolean changed = false;
        if (data.home == null) {
            data.home = new ArrayList<>();
            changed = true;
        }
        // BlockPhone's own apps first, then addons in the order they registered.
        List<PhoneApp> all = new ArrayList<>(available);
        all.sort(Comparator.comparing(app -> !app.id().getNamespace().equals(BlockPhone.MOD_ID)));
        String folder = FOLDER.id().toString();
        boolean removedFolder = data.known.contains(folder) && !data.home.contains(folder);
        for (PhoneApp app : all) {
            String id = app.id().toString();
            if (!data.known.contains(id)) {
                data.known.add(id);
                boolean bundled = app.isGame() && ArcadeApps.builtIn(app.id());
                if (bundled && !removedFolder && !data.home.contains(folder)) data.home.add(folder);
                if ((!app.isGame() || !app.removable() || (bundled && !removedFolder)) && !data.home.contains(id)) {
                    data.home.add(id);
                }
                changed = true;
            } else if (!app.removable() && !data.home.contains(id)) {
                data.home.add(id);
                changed = true;
            }
        }
        // A game installed later can bring an empty or previously removed folder back.
        if (!data.home.contains(folder) && available.stream().anyMatch(a -> a.isGame() && data.home.contains(a.id().toString()))) {
            data.home.add(folder);
            changed = true;
        }
        lastOrder = new ArrayList<>(data.home);
        lastAvailable = available;
        List<PhoneApp> onHome = data.home.stream().filter(Objects::nonNull).map(id -> PhoneApps.get(Identifier.tryParse(id)))
                .filter(Objects::nonNull).filter(available::contains).toList();
        catalog = new Catalog(onHome, available.stream().filter(app -> !onHome.contains(app)).toList());
        games = onHome.stream().filter(PhoneApp::isGame).toList();
        tiles = data.home.stream().filter(Objects::nonNull)
                .map(id -> folder.equals(id) ? FOLDER : PhoneApps.get(Identifier.tryParse(id)))
                .filter(app -> app == FOLDER ? !games.isEmpty() : app != null && onHome.contains(app) && !app.isGame())
                .distinct().toList();
        return changed;
    }
}
