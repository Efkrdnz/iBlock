package io.github.efkrdnz.blockphone.client.screen;

import com.mojang.blaze3d.systems.RenderSystem;
import io.github.efkrdnz.blockphone.client.spotify.SpotifyApp;
import io.github.efkrdnz.blockphone.client.api.PhoneApp;
import io.github.efkrdnz.blockphone.client.api.PhoneAppearance;
import io.github.efkrdnz.blockphone.client.api.PhoneApps;
import io.github.efkrdnz.blockphone.client.api.PhoneNav;
import io.github.efkrdnz.blockphone.client.app.HomeLayout;
import io.github.efkrdnz.blockphone.client.handheld.HandheldPhone;
import java.util.List;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.Util;
import org.lwjgl.glfw.GLFW;

/**
 * Grid of app icons, three per row, with pages when they do not fit. Drag an icon to move
 * it; the App Store adds and removes apps.
 */
public class PhoneHomeScreen extends PhoneScreen {
    private static final int COLUMNS = HomeLayout.COLUMNS;
    private static final int ICON = 32;
    private static final int CELL_HEIGHT = ICON + 16;
    private static final int GRID_TOP_PADDING = 8;
    private static final int PAGE_DOTS_HEIGHT = 10;
    private static final int DOT_SLIDE_MS = 120;

    private List<PhoneApp> apps = List.of();
    private final SkyGrid sky = new SkyGrid(false);
    private final GamesFolder folder = new GamesFolder();
    private boolean modern;
    private int selected;
    private int page;
    private int dotFrom;
    private long dotStarted = -DOT_SLIDE_MS;
    /** The icon pressed, and where, until the button is released. */
    private int pressed = -1;
    private double pressX;
    private double pressY;
    private boolean dragging;

    public PhoneHomeScreen() {
        super(Text.translatable("screen.blockphone.home"), null);
    }

    @Override
    protected void init() {
        super.init();
        showApps(HomeLayout.forLauncher(PhoneApps.home()));
    }

    private void showApps(List<PhoneApp> current) {
        cancelPress();
        modern = PhoneAppearance.modern();
        apps = current;
        selected = HomeLayout.selectedIndex(apps);
        if (modern) {
            sky.layout(apps, frame.screenLeft(), frame.contentTop(), frame.screenWidth(),
                    frame.screenBottom() - frame.contentTop(), selected);
            return;
        }
        page = Math.max(0, selected) / appsPerPage();
        dotStarted = -DOT_SLIDE_MS;
    }

    @Override
    public void tick() {
        super.tick();
        // Addons can lock or unlock apps while the screen is open.
        List<PhoneApp> current = HomeLayout.forLauncher(PhoneApps.home());
        if (modern != PhoneAppearance.modern() || !current.equals(apps)) {
            showApps(current);
        }
    }

    private void cancelPress() {
        pressed = -1;
        dragging = false;
    }

    private void select(int index) {
        selected = HomeLayout.select(apps, index);
        if (modern) {
            sky.reveal(selected);
            return;
        }
        int next = Math.max(0, selected) / appsPerPage();
        if (next != page) {
            long now = Util.getMeasuringTimeMs();
            dotFrom = activeDot(now);
            dotStarted = now;
            page = next;
        }
    }

    private boolean changePage(int target) {
        if (modern) {
            int next = sky.onPage(target, selected);
            if (next < 0) {
                return false;
            }
            select(next);
            return true;
        }
        if (target < 0 || target >= pageCount() || target == page) {
            return false;
        }
        select(target * appsPerPage() + selected % appsPerPage());
        return true;
    }

    private int rowsPerPage() {
        int gridHeight = frame.screenBottom() - frame.contentTop() - GRID_TOP_PADDING - PAGE_DOTS_HEIGHT;
        return Math.max(1, gridHeight / CELL_HEIGHT);
    }

    private int appsPerPage() {
        return rowsPerPage() * COLUMNS;
    }

    private int pageCount() {
        return Math.max(1, (apps.size() + appsPerPage() - 1) / appsPerPage());
    }

    private int cellWidth() {
        return frame.screenWidth() / COLUMNS;
    }

    private int cellX(int slot) {
        return frame.screenLeft() + (slot % COLUMNS) * cellWidth();
    }

    private int cellY(int slot) {
        return frame.contentTop() + GRID_TOP_PADDING + (slot / COLUMNS) * CELL_HEIGHT;
    }

    /** Icons and their labels share a tap target. */
    private int appAt(double mouseX, double mouseY) {
        if (modern) {
            return sky.at(mouseX, mouseY, false);
        }
        int index = gridIndex(mouseX, mouseY);
        if (index < 0 || index >= apps.size()) {
            return -1;
        }
        int slot = index % appsPerPage();
        int y = cellY(slot);
        int x = cellX(slot) + (cellWidth() - ICON) / 2;
        boolean icon = mouseX >= x && mouseX < x + ICON && mouseY < y + ICON;
        boolean label = mouseY >= y + ICON && mouseY < y + ICON + 13;
        return icon || label ? index : -1;
    }

    private int gridIndex(double mouseX, double mouseY) {
        if (mouseX < frame.screenLeft() || mouseX >= frame.screenRight()
                || mouseY < cellY(0) || mouseY >= cellY(appsPerPage())) {
            return -1;
        }
        int col = Math.min(COLUMNS - 1, (int) (mouseX - frame.screenLeft()) / cellWidth());
        int row = (int) (mouseY - cellY(0)) / CELL_HEIGHT;
        return page * appsPerPage() + row * COLUMNS + col;
    }

    /** Index in {@link #apps} a dragged icon would be dropped at, from the cell under the mouse. */
    private int dropIndex(double mouseX, double mouseY) {
        if (modern) {
            return sky.at(mouseX, mouseY, true);
        }
        return Math.min(apps.size() - 1, gridIndex(mouseX, mouseY));
    }

    private int dotSpacing() {
        return Math.clamp(frame.screenWidth() / pageCount(), 5, 10);
    }

    private int dotsLeft() {
        return frame.screenLeft() + (frame.screenWidth() - pageCount() * dotSpacing()) / 2;
    }

    /** Animate only the active dot. Input and the grid switch pages immediately. */
    private int activeDot(long now) {
        int target = page * dotSpacing();
        float t = Math.min(1F, (now - dotStarted) / (float) DOT_SLIDE_MS);
        return Math.round(dotFrom + (target - dotFrom) * t * (2 - t));
    }

    private int pageAt(double x, double y) {
        if (modern) {
            return sky.pageAt(x, y);
        }
        if (pageCount() <= 1 || x < dotsLeft() || y < frame.screenBottom() - PAGE_DOTS_HEIGHT
                || y >= frame.screenBottom()) {
            return -1;
        }
        int target = (int) (x - dotsLeft()) / dotSpacing();
        return target < pageCount() ? target : -1;
    }

    @Override
    protected void renderScreenBackground(DrawContext ctx) {
        if (modern) {
            ModernIcons.wallpaper(ctx, frame.screenLeft(), frame.screenTop(), frame.screenWidth(), frame.screenBottom() - frame.screenTop());
        } else {
            super.renderScreenBackground(ctx);
        }
    }

    @Override
    protected void renderContent(DrawContext ctx, int mouseX, int mouseY, float delta) {
        boolean modal = folder.active();
        drawLauncher(ctx, modal ? -1 : mouseX, modal ? -1 : mouseY);
        folder.draw(ctx, textRenderer, frame.screenLeft(), frame.contentTop(), frame.screenWidth(),
                frame.screenBottom() - frame.contentTop(), mouseX, mouseY);
    }

    private void drawLauncher(DrawContext ctx, int mouseX, int mouseY) {
        if (modern) {
            sky.draw(ctx, textRenderer, apps, selected, pressed, dragging, false, mouseX, mouseY);
            return;
        }
        int hovered = dragging ? -1 : appAt(mouseX, mouseY);
        int drop = dragging ? dropIndex(mouseX, mouseY) : -1;
        int first = page * appsPerPage();
        // Use the native icon resolution on narrow screens. Keep the full-size hit target.
        int size = cellWidth() < ICON ? 16 : ICON;
        for (int slot = 0; slot < appsPerPage() && first + slot < apps.size(); slot++) {
            PhoneApp app = apps.get(first + slot);
            int iconX = cellX(slot) + (cellWidth() - size) / 2;
            int iconY = cellY(slot) + (ICON - size) / 2;

            if (!dragging && first + slot == selected) {
                ctx.drawBorder(iconX - 2, iconY - 2, size + 4, size + 4, 0xDEFFFFFF);
            }
            if (!dragging && first + slot == pressed) {
                ctx.fill(iconX - 2, iconY - 2, iconX + size + 2, iconY + size + 2, 0x90FFFFFF);
                iconY++;
            } else if (first + slot == hovered) {
                ctx.fill(iconX - 2, iconY - 2, iconX + size + 2, iconY + size + 2, 0x55FFFFFF);
            }
            if (first + slot == drop) {
                ctx.fill(iconX - 2, iconY - 2, iconX + size + 2, iconY + size + 2, 0x80FFFFFF);
            }
            if (dragging && first + slot == pressed) {
                // The dragged icon follows the mouse; leave a faint outline in its place.
                ctx.fill(iconX, iconY, iconX + size, iconY + size, 0x30FFFFFF);
                continue;
            }
            ModernIcons.draw(ctx, app, iconX, iconY, size);
            PhoneBadge.draw(ctx, textRenderer, app.badge(), Math.min(frame.screenRight(), iconX + size + 3), iconY - 3);

            PhoneText.drawCenteredFitted(ctx, textRenderer, app.name(), cellX(slot) + cellWidth() / 2,
                    iconY + size + 3, cellWidth() - 2, 0xFFFFFFFF, true);
        }

        if (dragging && pressed >= 0 && pressed < apps.size()) {
            ctx.getMatrices().push();
            ctx.getMatrices().translate(0, 0, 50);
            ModernIcons.draw(ctx, apps.get(pressed), mouseX - size / 2, mouseY - size / 2, size);
            ctx.getMatrices().pop();
        }

        if (pageCount() > 1) {
            int dotX = dotsLeft() + (dotSpacing() - 4) / 2;
            int dotY = frame.screenBottom() - 7;
            int overPage = pageAt(mouseX, mouseY);
            for (int i = 0; i < pageCount(); i++) {
                int x = dotX + i * dotSpacing();
                ctx.fill(x, dotY, x + 4, dotY + 4, i == overPage ? 0xCDFFFFFF : 0x80FFFFFF);
            }
            int activeX = dotX + activeDot(Util.getMeasuringTimeMs());
            ctx.fill(activeX, dotY, activeX + 4, dotY + 4, 0xFFFFFFFF);
        }
    }

    /** Draws a 16x16 icon texture scaled to {@code size} pixels. */
    public static void drawIcon(DrawContext ctx, Identifier icon, int x, int y, int size) {
        RenderSystem.enableBlend();
        if (!SpotifyApp.drawIconIfSpotify(ctx, icon, x, y, size)) {
            ctx.drawTexture(icon, x, y, size, size, 0, 0, 16, 16, 16, 16);
        }
        RenderSystem.disableBlend();
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0) {
            if (folder.active()) {
                openGame(folder.click(mouseX - frame.screenLeft(), mouseY - frame.contentTop(),
                        frame.screenWidth(), frame.screenBottom() - frame.contentTop()));
                return true;
            }
            int target = pageAt(mouseX, mouseY);
            if (target >= 0) {
                if (changePage(target)) {
                    PhoneSounds.click();
                }
                return true;
            }
            int index = appAt(mouseX, mouseY);
            if (index >= 0) {
                // Opened on release, unless the icon is dragged somewhere else first.
                pressed = index;
                pressX = mouseX;
                pressY = mouseY;
                dragging = false;
                return true;
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double deltaX, double deltaY) {
        if (button == 0 && pressed >= 0) {
            if (!dragging && Math.abs(mouseX - pressX) + Math.abs(mouseY - pressY) > 4) {
                if (modern && pressed >= HomeLayout.gridCount(apps)) {
                    cancelPress();
                    return true;
                }
                dragging = true;
            }
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, deltaX, deltaY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (button == 0 && pressed >= 0) {
            int index = pressed;
            boolean wasDragging = dragging;
            cancelPress();
            if (index >= apps.size()) {
                return true;
            }
            if (wasDragging) {
                int target = dropIndex(mouseX, mouseY);
                if (target >= 0 && target != index) {
                    PhoneSounds.click();
                    HomeLayout.move(apps.get(index), target);
                    showApps(HomeLayout.forLauncher(PhoneApps.home()));
                    select(target);
                }
            } else if (appAt(mouseX, mouseY) == index && client != null) {
                select(index);
                openSelected();
            }
            return true;
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        double amount = horizontalAmount != 0 ? horizontalAmount : verticalAmount;
        if (folder.active()) {
            folder.page(-(int) Math.signum(amount));
            return true;
        }
        return changePage((modern ? sky.page() : page) - (int) Math.signum(amount));
    }

    private void openGame(PhoneApp game) {
        PhoneSounds.click();
        if (game != null) client.setScreen(HandheldPhone.launch(game, this));
    }

    private void openSelected() {
        if (selected >= 0 && apps.get(selected).available()) {
            PhoneSounds.click();
            if (apps.get(selected) == HomeLayout.FOLDER) folder.open();
            else client.setScreen(HandheldPhone.launch(apps.get(selected), this));
        }
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_ESCAPE || HandheldPhone.key(PhoneNav.BACK).matchesKey(keyCode, scanCode)) {
            if (folder.active()) {
                folder.close();
            } else if (pressed >= 0) {
                cancelPress();
            } else {
                close();
            }
            return true;
        }
        if (folder.active()) {
            if (keyCode == GLFW.GLFW_KEY_PAGE_UP) folder.page(-1);
            if (keyCode == GLFW.GLFW_KEY_PAGE_DOWN) folder.page(1);
            for (PhoneNav nav : PhoneNav.values()) {
                if (HandheldPhone.key(nav).matchesKey(keyCode, scanCode)) {
                    if (nav == PhoneNav.SELECT) openGame(folder.take());
                    else folder.move(nav);
                    break;
                }
            }
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_PAGE_UP || keyCode == GLFW.GLFW_KEY_PAGE_DOWN) {
            if (changePage((modern ? sky.page() : page) + (keyCode == GLFW.GLFW_KEY_PAGE_UP ? -1 : 1))) {
                PhoneSounds.click();
            }
            return true;
        }
        if (pressed < 0 && selected >= 0) {
            for (PhoneNav nav : PhoneNav.values()) {
                if (HandheldPhone.key(nav).matchesKey(keyCode, scanCode)) {
                    if (nav == PhoneNav.SELECT) {
                        openSelected();
                    } else {
                        int next = modern ? sky.neighbor(selected, nav, false) : HomeLayout.neighbor(selected, apps.size(), nav);
                        if (next != selected) {
                            select(next);
                            PhoneSounds.click();
                        }
                    }
                    return true;
                }
            }
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }
}
