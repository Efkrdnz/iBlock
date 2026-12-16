package io.github.efkrdnz.blockphone.client.handheld;

import com.google.gson.Gson;
import io.github.efkrdnz.blockphone.client.api.HandheldView;
import io.github.efkrdnz.blockphone.client.api.PhoneNav;
import io.github.efkrdnz.blockphone.client.screen.SkyGrid;
import io.github.efkrdnz.blockphone.client.settings.PhoneSettings;
import io.github.efkrdnz.blockphone.client.settings.PhoneSettings.IconSize;
import java.util.Collections;
import net.minecraft.client.gui.DrawContext;

/** No GL context or game world required. Run with :phone:checkHandPointer. */
public final class HandPointerTest {
    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    public static void main(String[] args) {
        HandPointer p = new HandPointer();
        p.move(-30, -49);
        check(p.x() == 15 && p.y() == 26, "Classic top-left icon");
        verifyApproach(p);
        p.move(60, 111);
        check(p.x() == 75 && p.y() == 137, "Sky right dock icon");
        verifyApproach(p);
        p.orient(true);
        check(p.width() == 150 && p.height() == 90 && p.x() == 137 && p.y() == 15, "Landscape rotation");
        check(p.modelX() == 75 && p.modelY() == 137, "Same point on glass after rotation");
        p.move(-27, 10);
        check(p.modelX() == 65 && p.modelY() == 110, "Sideways free movement");
        verifyApproach(p);
        p.orient(false);
        check(p.x() == 65 && p.y() == 110, "Return to portrait");
        for (boolean side : new boolean[]{false, true}) {
            p.orient(side);
            p.move(-1e4, 1e4);
            check(p.x() == 0.5 && p.y() == p.height() - 0.5, "Lower left");
            p.move(1e4, -1e4);
            check(p.x() == p.width() - 0.5 && p.y() == 0.5, "Upper right");
            p.move(Double.NaN, 0);
            check(Double.isFinite(p.x()), "Invalid delta");
            for (int sx : new int[]{-1, 1}) for (int sy : new int[]{-1, 1}) {
                p.move(sx * 1e4, sy * 1e4);
                p.constrainToGlass();
                double r = HandPointer.SKY_RADIUS;
                double cx = sx < 0 ? r : p.width() - r;
                double cy = sy < 0 ? r : p.height() - r;
                check(Math.abs(Math.hypot(p.x() - cx, p.y() - cy) - (r - 0.5)) < 1e-5, "Glass corner");
                verifyApproach(p);
            }
        }
        // The same projection drives mirror hover, tap and wheel. Exercise both frame sizes.
        for (int size : new int[]{90, 120, 126, 150, 162, 214, 224, 304}) {
            int extent = size <= 162 && size != 150 ? 90 : 150;
            for (int i = 0; i < extent; i++) {
                int gui = HandPointer.project(i + 0.5, extent, 47, size);
                check(gui >= 47 && gui < 47 + size, "Mirror bound");
                check((int) ((gui - 47 + 0.5) * extent / size) == i, "Mirror round trip");
            }
        }
        check(p.steps(0.25) == 0 && p.steps(0.75) == 1, "Trackpad accumulation");
        check(p.steps(-0.75) == 0 && p.steps(1) == 1, "Wheel reversal");
        p.take(0);
        p.take(1);
        p.clearWheel();
        check(p.release(1) && p.release(0) && !p.release(0), "Eat matching releases after modifier up");
        p.take(0);
        p.steps(0.5);
        p.cancel();
        check(!p.release(0) && p.steps(0.5) == 0, "Focus reset");
        checkLauncher();
        checkIconSizes();
        checkDarkMode();
        HandheldView legacy = new HandheldView() {
            @Override
            public void render(DrawContext ctx, int width, int height) {
            }

            @Override
            public boolean onNavigate(PhoneNav nav) {
                return nav == PhoneNav.SELECT;
            }
        };
        check(legacy.onPointerClick(11, 14, 90, 140), "Existing hand views use Enter");
        check(!legacy.onPointerScroll(11, 14, 90, 140, 0, 1), "Existing hand views use wheel fallback");
        System.out.println("Hand pointer checks passed");
    }

    private static void checkLauncher() {
        // A 90px display has fractional boundaries between its four columns. Render uses
        // integer GUI coordinates and native mouse input uses doubles, even on the same pixel.
        for (int width : new int[]{90, 126, 150, 162}) {
            int height = width == 90 ? 140 : 220;
            SkyGrid grid = new SkyGrid(width == 90);
            grid.layout(Collections.nCopies(24, null), 0, 0, width, height, 0);
            for (int x = 0; x < width; x++) {
                for (int y = 0; y < height; y++) {
                    int hover = grid.at(x, y, false);
                    check(hover == grid.at(x + 0.99, y + 0.99, false), "Fractional icon edge");
                    check(grid.pageAt(x, y) == grid.pageAt(x + 0.99, y + 0.99), "Fractional page edge");
                }
            }
        }
    }

    private static void checkDarkMode() {
        Gson gson = new Gson();
        PhoneSettings.Data data = gson.fromJson(
                "{\"operatingSystem\":\"blockphone:sky\",\"skyIconSize\":\"small\",\"doNotDisturb\":true}",
                PhoneSettings.Data.class);
        check(!data.skyDarkMode, "Existing Sky profiles start in light mode");
        data.skyDarkMode = true;
        data = gson.fromJson(gson.toJson(data), PhoneSettings.Data.class);
        check(data.skyDarkMode && data.operatingSystem.equals("blockphone:sky"), "Persisted dark mode");
        data.operatingSystem = "blockphone:iblock";
        data = gson.fromJson(gson.toJson(data), PhoneSettings.Data.class);
        check(data.skyDarkMode, "Classic keeps the saved Sky preference");
        data.operatingSystem = "blockphone:sky";
        data.skyDarkMode = false;
        data = gson.fromJson(gson.toJson(data), PhoneSettings.Data.class);
        check(!data.skyDarkMode && data.iconSize() == IconSize.SMALL && data.doNotDisturb,
                "Persisted light mode without changing other preferences");
    }

    private static void checkIconSizes() {
        Gson gson = new Gson();
        PhoneSettings.Data data = gson.fromJson("{\"home\":[\"example:legacy\"],\"doNotDisturb\":true}", PhoneSettings.Data.class);
        check(data.iconSize() == IconSize.NORMAL, "Older settings use original Sky icon sizes");
        check(gson.fromJson("{\"skyIconSize\":\"future\"}", PhoneSettings.Data.class).iconSize()
                == IconSize.NORMAL, "Unknown size fallback");
        for (IconSize choice : IconSize.values()) {
            data.skyIconSize = choice;
            data = gson.fromJson(gson.toJson(data), PhoneSettings.Data.class);
            check(data.iconSize() == choice, "Persisted size");
            check(data.home.getFirst().equals("example:legacy") && data.doNotDisturb, "Retained phone data");
        }
        // In hand, a typical 720p window and the largest supported display.
        int[][] layouts = {{90, 140, 16, 16}, {126, 198, 21, 25}, {162, 288, 29, 29}};
        for (int[] layout : layouts) {
            int w = layout[0], h = layout[1];
            SkyGrid grid = new SkyGrid(w == 90);
            grid.layout(Collections.nCopies(24, null), 0, 0, w, h, 0);
            int hit = grid.at(1, 8, false);
            int capacity = grid.capacity();
            check(grid.iconSize(IconSize.NORMAL) == layout[2] && grid.dockIconSize(IconSize.NORMAL) == layout[3],
                    "Original dimensions");
            check(grid.iconSize(IconSize.SMALL) < layout[2] && grid.dockIconSize(IconSize.SMALL) < layout[3],
                    "Small leaves more space");
            check(grid.iconSize(IconSize.LARGE) > layout[2] && grid.dockIconSize(IconSize.LARGE) > layout[3],
                    "Large is visibly larger");
            check(grid.iconSize(IconSize.LARGE) + 4 <= w / 4 && grid.dockIconSize(IconSize.LARGE) + 2 <= (w - 8) / 4,
                    "Adjacent icons remain separate");
            check(hit >= 0 && hit == grid.at(1, 8, false) && capacity == grid.capacity(), "Same tap areas and pages");
        }
    }

    private static void verifyApproach(HandPointer p) {
        double x = p.x(), y = p.y();
        float modelX = p.modelX(), modelY = p.modelY();
        for (boolean held : new boolean[]{true, false}) {
            float last = held ? 0 : 1;
            for (int tick = 0; tick < 4; tick++) {
                p.tick(held);
                for (int step = 0; step <= 8; step++) {
                    float amount = p.approach(step / 8F);
                    check(held ? amount >= last : amount <= last, "Smooth direction");
                    check(p.x() == x && p.y() == y && p.modelX() == modelX && p.modelY() == modelY,
                            "Pointer and target remain together");
                    last = amount;
                }
            }
            check(last == (held ? 1F : 0F), "Approach endpoint");
        }
    }
}
