package io.github.efkrdnz.blockphone.client.handheld;

import com.mojang.blaze3d.systems.RenderSystem;
import io.github.efkrdnz.blockphone.client.api.PhoneApp;
import io.github.efkrdnz.blockphone.client.api.PhoneAppearance;
import io.github.efkrdnz.blockphone.client.api.PhoneNav;
import io.github.efkrdnz.blockphone.client.app.HomeLayout;
import io.github.efkrdnz.blockphone.client.screen.PhoneBadge;
import io.github.efkrdnz.blockphone.client.screen.PhoneText;
import io.github.efkrdnz.blockphone.client.screen.ModernIcons;
import io.github.efkrdnz.blockphone.client.screen.SkyGrid;
import io.github.efkrdnz.blockphone.client.wallpaper.Wallpapers;
import io.github.efkrdnz.blockphone.client.screen.GamesFolder;
import io.github.efkrdnz.blockphone.client.spotify.SpotifyApp;
import java.util.List;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import org.jetbrains.annotations.Nullable;

/**
 * The home screen of the phone in hand: a 3-wide icon grid with a selection box. A picked-up
 * app moves with the arrows, saved to the home layout as it goes.
 */
final class HandheldHome {
    private static final int COLUMNS = HomeLayout.COLUMNS;
    private static final int CELL_W = 30;
    private static final int CELL_H = 26;
    private static final int GRID_TOP = 5;
    private static final int NAME_BAR = 12;

    /** First visible row, so the selection stays on screen. */
    private int scrollRow;
    final GamesFolder folder = new GamesFolder();
    /** Stop moving if the picked-up app becomes unavailable. */
    @Nullable
    private Identifier movingId;
    private int ticks;
    private final SkyGrid sky = new SkyGrid(true);

    boolean isMoving() {
        return movingId != null;
    }

    /** Picks up the selected app; false if there is none. */
    boolean startMoving() {
        List<PhoneApp> apps = HandheldPhone.apps();
        int selected = HomeLayout.selectedIndex(apps);
        PhoneApp app = selected < 0 || selected >= HomeLayout.gridCount(apps) ? null : apps.get(selected);
        movingId = app == null ? null : app.id();
        return isMoving();
    }

    void stopMoving() {
        movingId = null;
    }

    @Nullable
    PhoneApp selectedApp() {
        List<PhoneApp> apps = HandheldPhone.apps();
        return apps.isEmpty() ? null : apps.get(HomeLayout.selectedIndex(apps));
    }

    boolean move(PhoneNav nav) {
        List<PhoneApp> apps = HandheldPhone.apps();
        int selected = HomeLayout.selectedIndex(apps);
        if (selected < 0) {
            stopMoving();
            return false;
        }
        int next;
        if (PhoneAppearance.modern()) {
            sky.layout(apps, 0, 0, HandheldScreenTexture.WIDTH, HandheldScreenTexture.HEIGHT - HandheldStatusBar.HEIGHT, selected);
            next = sky.neighbor(selected, nav, isMoving());
        } else {
            next = HomeLayout.neighbor(selected, apps.size(), nav);
        }
        if (next == selected) {
            return false;
        }
        if (isMoving()) {
            PhoneApp app = apps.get(selected);
            if (!app.id().equals(movingId)) {
                stopMoving();
                return false;
            }
            HomeLayout.move(app, next);
        } else {
            HomeLayout.select(apps, next);
        }
        return true;
    }

    private int visibleRows(int height) {
        return Math.max(1, (height - GRID_TOP - NAME_BAR) / CELL_H);
    }

    private int classicAt(double x, double y, int width, int height) {
        x -= (width - COLUMNS * CELL_W) / 2;
        y -= GRID_TOP;
        if (x < 0 || x >= COLUMNS * CELL_W || y < 0 || y >= visibleRows(height) * CELL_H) return -1;
        return (scrollRow + (int) y / CELL_H) * COLUMNS + (int) x / CELL_W;
    }

    void click(double x, double y, int width, int height) {
        List<PhoneApp> apps = HandheldPhone.apps();
        if (folder.active()) {
            HandheldPhone.openApp(MinecraftClient.getInstance(), folder.click(x, y, width, height));
            return;
        }
        int selected = HomeLayout.selectedIndex(apps);
        if (selected < 0) return;
        int index;
        if (PhoneAppearance.modern()) {
            sky.layout(apps, 0, 0, width, height, selected);
            int pageIndex = sky.onPage(sky.pageAt(x, y), selected);
            if (pageIndex >= 0) {
                HomeLayout.select(apps, pageIndex);
                HandheldPhone.click(MinecraftClient.getInstance(), 1.6F);
                return;
            }
            index = sky.at(x, y, false);
        } else {
            index = classicAt(x, y, width, height);
        }
        if (index < 0 || index >= apps.size()) return;
        stopMoving();
        HomeLayout.select(apps, index);
        MinecraftClient client = MinecraftClient.getInstance();
        HandheldPhone.click(client, 1.6F);
        HandheldPhone.openApp(client, apps.get(index));
    }

    void scroll(int steps, int width, int height) {
        if (steps == 0 || isMoving()) return;
        if (folder.active()) {
            folder.page(-steps);
            return;
        }
        List<PhoneApp> apps = HandheldPhone.apps();
        int selected = HomeLayout.selectedIndex(apps);
        if (selected < 0) return;
        if (PhoneAppearance.modern()) {
            sky.layout(apps, 0, 0, width, height, selected);
            int last = Math.max(0, (HomeLayout.gridCount(apps) - 1) / sky.capacity());
            int next = sky.onPage(Math.clamp(sky.page() - steps, 0, last), selected);
            if (next >= 0) HomeLayout.select(apps, next);
        } else {
            int visible = visibleRows(height);
            int rows = (apps.size() + COLUMNS - 1) / COLUMNS;
            scrollRow = Math.clamp(scrollRow - steps, 0, Math.max(0, rows - visible));
            int row = Math.clamp(selected / COLUMNS, scrollRow, scrollRow + visible - 1);
            HomeLayout.select(apps, row * COLUMNS + selected % COLUMNS);
        }
    }

    void render(DrawContext ctx, int width, int height) {
        MinecraftClient client = MinecraftClient.getInstance();
        TextRenderer font = client.textRenderer;
        List<PhoneApp> apps = HandheldPhone.apps();
        int selected = HomeLayout.selectedIndex(apps);
        PhoneApp app = selected < 0 ? null : apps.get(selected);
        if (isMoving() && (app == null || !app.id().equals(movingId) || selected >= HomeLayout.gridCount(apps))) {
            stopMoving();
        }
        boolean moving = isMoving();
        boolean pointer = HandCursor.active();
        int mx = pointer ? (int) HandCursor.POSITION.x() : -1;
        int my = pointer ? (int) HandCursor.POSITION.y() - HandheldStatusBar.HEIGHT : -1;
        boolean modal = folder.active();
        drawLauncher(ctx, width, height, font, apps, selected, app, moving, modal ? -1 : mx, modal ? -1 : my);
        folder.draw(ctx, font, 0, 0, width, height, mx, my);
    }

    private void drawLauncher(DrawContext ctx, int width, int height, TextRenderer font, List<PhoneApp> apps,
                              int selected, PhoneApp app, boolean moving, int px, int py) {
        ticks++;

        if (PhoneAppearance.modern()) {
            ModernIcons.wallpaper(ctx, 0, -HandheldStatusBar.HEIGHT, width, height + HandheldStatusBar.HEIGHT);
            sky.layout(apps, 0, 0, width, height, selected);
            int target = sky.at(px, py, false);
            sky.draw(ctx, font, apps, target >= 0 && !moving ? target : selected, -1, false, moving, px, py);
            return;
        }

        Wallpapers.draw(ctx, 0, 0, width, height);

        int rowsVisible = visibleRows(height);
        int rows = (apps.size() + COLUMNS - 1) / COLUMNS;
        scrollRow = Math.min(scrollRow, Math.max(0, rows - rowsVisible));
        int row = selected / COLUMNS;
        if (row < scrollRow) {
            scrollRow = row;
        } else if (row >= scrollRow + rowsVisible) {
            scrollRow = row - rowsVisible + 1;
        }

        int hover = classicAt(px, py, width, height);
        if (hover >= 0 && hover < apps.size() && !moving) {
            selected = hover;
            app = apps.get(hover);
        }
        int left = (width - COLUMNS * CELL_W) / 2;
        RenderSystem.enableBlend();
        for (int i = scrollRow * COLUMNS; i < apps.size() && i < (scrollRow + rowsVisible) * COLUMNS; i++) {
            int cx = left + (i % COLUMNS) * CELL_W + (CELL_W - 16) / 2;
            int cy = GRID_TOP + (i / COLUMNS - scrollRow) * CELL_H + 3;
            if (i == selected && moving) {
                // Picked up: lifted a pixel, with a blinking yellow frame.
                cy -= 1;
                int frame = (ticks / 4) % 2 == 0 ? 0xFFFFD040 : 0xFFFFF0A0;
                ctx.fill(cx - 3, cy - 3, cx + 19, cy + 19, frame);
                ctx.fill(cx - 2, cy - 2, cx + 18, cy + 18, 0xFF3A3020);
            } else if (i == selected) {
                ctx.fill(cx - 3, cy - 3, cx + 19, cy + 19, 0xFFFFFFFF);
                ctx.fill(cx - 2, cy - 2, cx + 18, cy + 18, 0xFF2A2A40);
            }
            if (apps.get(i) == HomeLayout.FOLDER) {
                GamesFolder.preview(ctx, cx, cy, 16);
                RenderSystem.enableBlend();
            } else {
                Identifier icon = apps.get(i).icon();
                if (!SpotifyApp.drawIconIfSpotify(ctx, icon, cx, cy, 16)) {
                    ctx.drawTexture(icon, cx, cy, 0, 0, 16, 16, 16, 16);
                }
            }
            if (hover == i) ctx.fill(cx, cy, cx + 16, cy + 16, 0x36FFFFFF);
        }
        RenderSystem.disableBlend();
        for (int i = scrollRow * COLUMNS; i < apps.size() && i < (scrollRow + rowsVisible) * COLUMNS; i++) {
            int cx = left + (i % COLUMNS) * CELL_W + (CELL_W - 16) / 2;
            int cy = GRID_TOP + (i / COLUMNS - scrollRow) * CELL_H + 3;
            PhoneBadge.draw(ctx, font, apps.get(i).badge(), cx + 20, cy - 5);
        }

        if (scrollRow > 0) {
            int ax = width / 2;
            ctx.fill(ax, 0, ax + 1, 1, 0xC0FFFFFF);
            ctx.fill(ax - 1, 1, ax + 2, 2, 0xC0FFFFFF);
            ctx.fill(ax - 2, 2, ax + 3, 3, 0xC0FFFFFF);
        }
        if (scrollRow + rowsVisible < rows) {
            int ax = width / 2;
            int ay = height - NAME_BAR - 4;
            ctx.fill(ax - 2, ay, ax + 3, ay + 1, 0xC0FFFFFF);
            ctx.fill(ax - 1, ay + 1, ax + 2, ay + 2, 0xC0FFFFFF);
            ctx.fill(ax, ay + 2, ax + 1, ay + 3, 0xC0FFFFFF);
        }

        // Name of the selected app.
        ctx.fill(0, height - NAME_BAR, width, height, 0xC0000000);
        Text label = app == null ? Text.empty()
                : moving ? Text.translatable("hand.blockphone.moving", app.name()) : app.name();
        PhoneText.drawCenteredFitted(ctx, font, label, width / 2, height - NAME_BAR + 2, width - 4, 0xFFFFFFFF, false);
    }
}
