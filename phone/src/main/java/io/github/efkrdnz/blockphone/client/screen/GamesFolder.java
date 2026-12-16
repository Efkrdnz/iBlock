package io.github.efkrdnz.blockphone.client.screen;

import io.github.efkrdnz.blockphone.client.api.PhoneApp;
import io.github.efkrdnz.blockphone.client.api.PhoneNav;
import io.github.efkrdnz.blockphone.client.app.HomeLayout;
import java.util.List;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import org.jetbrains.annotations.Nullable;

/** A modal layer on either launcher. Selection belongs to the folder, not the home grid. */
public final class GamesFolder {
    private static final int PAGE = 6;
    private int selected = -1;
    private List<PhoneApp> items = List.of();

    /** Show a live preview of up to four installed games, including addon artwork. */
    public static void preview(DrawContext ctx, int x, int y, int size) {
        List<PhoneApp> games = HomeLayout.games();
        ModernUi.round(ctx, x, y, size, size, size / 4, 0xD896A7C8);
        ModernUi.finishLayer(ctx);
        int pad = Math.max(1, size / 10);
        int tile = size / 2 - pad - 1;
        for (int i = 0; i < Math.min(games.size(), 4); i++) {
            PhoneHomeScreen.drawIcon(ctx, games.get(i).icon(), x + pad + (i % 2) * (size / 2 + 1),
                    y + pad + (i / 2) * (size / 2 + 1), tile);
        }
    }

    public boolean active() {
        if (selected < 0) return false;
        List<PhoneApp> current = HomeLayout.games();
        if (current != items) {
            if (current.isEmpty()) {
                close();
                return false;
            }
            PhoneApp previous = items.isEmpty() ? null : items.get(selected);
            selected = previous == null ? 0 : Math.max(0, current.indexOf(previous));
            items = current;
        }
        return true;
    }

    public void open() {
        selected = 0;
        items = List.of();
        active();
    }

    public void close() {
        selected = -1;
        items = List.of();
    }

    public void move(PhoneNav nav) {
        if (active()) selected = HomeLayout.neighbor(selected, items.size(), nav);
    }

    public void page(int step) {
        if (!active()) return;
        int target = selected / PAGE + Integer.signum(step);
        if (target >= 0 && target * PAGE < items.size()) selected = target * PAGE;
    }

    @Nullable
    public PhoneApp take() {
        if (!active()) return null;
        PhoneApp app = items.get(selected);
        close();
        return HomeLayout.canLaunch(app) ? app : null;
    }

    private record Grid(int x, int y, int cell) {
        static Grid fit(int w, int h) {
            int cell = Math.min(52, Math.min((w - 12) / 3, (h - 44) / 2));
            return new Grid((w - 3 * cell) / 2, (h - 2 * cell) / 2, cell);
        }

        int at(double px, double py) {
            if (px < x || py < y || px >= x + 3 * cell || py >= y + 2 * cell) return -1;
            return (int) (px - x) / cell + 3 * ((int) (py - y) / cell);
        }
    }

    @Nullable
    public PhoneApp click(double x, double y, int w, int h) {
        if (!active()) return null;
        Grid grid = Grid.fit(w, h);
        int slot = grid.at(x, y);
        if (slot >= 0) {
            int index = selected / PAGE * PAGE + slot;
            if (index >= items.size()) return null;
            selected = index;
            return take();
        }
        int bottom = grid.y + 2 * grid.cell;
        if (items.size() > PAGE && y >= bottom && y < bottom + 16 && Math.abs(x - w / 2) > grid.cell / 2) {
            page(x < w / 2 ? -1 : 1);
        } else {
            close();
        }
        return null;
    }

    public void draw(DrawContext ctx, TextRenderer font, int left, int top, int w, int h, int mx, int my) {
        if (!active()) return;
        Grid g = Grid.fit(w, h);
        int first = selected / PAGE * PAGE;
        int hover = g.at(mx - left, my - top);
        int focus = hover >= 0 && first + hover < items.size() ? first + hover : selected;
        int center = left + w / 2;
        int y = top + g.y;
        int bottom = y + 2 * g.cell;
        int size = Math.min(32, g.cell - 8);
        ctx.draw();
        // Classic icon labels draw their shadows above the grid's base depth.
        ctx.getMatrices().push();
        ctx.getMatrices().translate(0, 0, 60);
        ctx.fill(left, top, left + w, top + h, 0xB5081123);
        ModernUi.round(ctx, left + g.x - 4, y - 22, 3 * g.cell + 8, 2 * g.cell + 40, 10, 0xFA394864);
        PhoneText.drawCenteredFitted(ctx, font, HomeLayout.FOLDER.name(), center, y - 17, w - 6, -1, true);
        for (int i = first; i < Math.min(items.size(), first + PAGE); i++) {
            int x = left + g.x + i % 3 * g.cell;
            int row = y + (i - first) / 3 * g.cell;
            if (i == focus) ModernUi.round(ctx, x, row, g.cell, g.cell, 6, 0x66FFFFFF);
            ModernUi.finishLayer(ctx);
            int pad = (g.cell - size) / 2;
            ModernIcons.draw(ctx, items.get(i), x + pad, row + pad, size);
        }
        if (first > 0) ctx.drawText(font, "<", center - g.cell - 3, bottom + 3, -1, false);
        if (first + PAGE < items.size()) ctx.drawText(font, ">", center + g.cell, bottom + 3, -1, false);
        PhoneText.drawCenteredFitted(ctx, font, items.get(focus).name(), center, bottom + 3,
                items.size() > PAGE ? 2 * g.cell - 8 : 3 * g.cell, -1, false);
        ctx.getMatrices().pop();
    }
}
