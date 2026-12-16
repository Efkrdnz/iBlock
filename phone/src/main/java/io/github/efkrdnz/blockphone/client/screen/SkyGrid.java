package io.github.efkrdnz.blockphone.client.screen;

import io.github.efkrdnz.blockphone.client.api.PhoneApp;
import io.github.efkrdnz.blockphone.client.api.PhoneNav;
import io.github.efkrdnz.blockphone.client.app.HomeLayout;
import io.github.efkrdnz.blockphone.client.settings.PhoneSettings;
import io.github.efkrdnz.blockphone.client.wallpaper.Wallpapers;
import io.github.efkrdnz.blockphone.client.settings.PhoneSettings.IconSize;
import java.util.List;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.util.Util;

/** Shared Sky launcher geometry. The dock is the tail of the visible list and has no page offset. */
public final class SkyGrid {
    private static final int COLS = 4;
    private final boolean mini;
    private int left, top, width, bottom, rows, cellHeight, baseIconSize, dockY, dockSize;
    private int count, dockCount, page, pages;
    private int previousPage;
    private long changed;

    public SkyGrid(boolean mini) {
        this.mini = mini;
    }

    public void layout(List<PhoneApp> apps, int x, int y, int w, int h, int selected) {
        left = x;
        top = y + (mini ? 3 : 6);
        width = w;
        bottom = y + h;
        count = HomeLayout.gridCount(apps);
        dockCount = apps.size() - count;
        dockSize = Math.min(mini ? 16 : 29, (w - 12) / COLS - 3);
        dockY = bottom - dockSize - (mini ? 9 : 14);
        int room = dockY - top - (mini ? 20 : 13);
        rows = Math.clamp(room / (mini ? 21 : 34), 1, 4);
        cellHeight = Math.min(mini ? 25 : 48, room / rows);
        baseIconSize = Math.max(1, Math.min(Math.min(mini ? 16 : 29, w / COLS - 6), cellHeight - (mini ? 5 : 14)));
        pages = Math.max(1, (count + capacity() - 1) / capacity());
        page = Math.min(page, pages - 1);
        reveal(selected);
    }

    /** Only the artwork changes. Leave clearance for the label and selection outline. */
    public int iconSize(IconSize size) {
        int limit = Math.min(width / COLS - 4, cellHeight - (mini ? 4 : 12));
        return size.pixels(baseIconSize, Math.max(baseIconSize, limit));
    }

    public int dockIconSize(IconSize size) {
        int limit = Math.min(dockSize + 4, (width - 8) / COLS - 2);
        return size.pixels(dockSize, Math.max(dockSize, limit));
    }

    public int capacity() {
        return rows * COLS;
    }

    public int page() {
        return page;
    }

    public void reveal(int selected) {
        if (selected >= 0 && selected < count && selected / capacity() != page) {
            previousPage = page;
            page = selected / capacity();
            changed = Util.getMeasuringTimeMs();
        }
    }

    public int onPage(int requested, int selected) {
        if (requested < 0 || requested >= pages || requested == page) {
            return -1;
        }
        return Math.min(count - 1, requested * capacity() + (selected >= count ? 0 : selected % capacity()));
    }

    public int neighbor(int index, PhoneNav nav, boolean moving) {
        int first = page * capacity();
        int last = Math.min(count, first + capacity()) - 1;
        if (index >= count) {
            return switch (nav) {
                case LEFT -> Math.max(count, index - 1);
                case RIGHT -> Math.min(count + dockCount - 1, index + 1);
                case UP -> count == 0 ? index : Math.min(last, last / COLS * COLS + index - count);
                case DOWN -> page + 1 < pages ? first + capacity() + Math.min(index - count, count - first - capacity() - 1) : index;
                default -> index;
            };
        }
        return switch (nav) {
            case LEFT -> Math.max(0, index - 1);
            case RIGHT -> Math.min(count - 1, index + 1);
            case UP -> index < COLS ? index : index - COLS;
            case DOWN -> {
                if (index / COLS < last / COLS || (moving && last < count - 1)) {
                    yield Math.min(index + COLS, moving ? count - 1 : last);
                }
                yield moving || dockCount == 0 ? index : count + Math.min(index % COLS, dockCount - 1);
            }
            default -> index;
        };
    }

    public int at(double x, double y, boolean drop) {
        // The renderer receives integer GUI pixels. Use the same pixel for fractional mouse taps.
        x = Math.floor(x);
        y = Math.floor(y);
        if (x < left || x >= left + width) {
            return -1;
        }
        if (!drop && dockCount > 0 && y >= dockY && y < dockY + dockSize + 8
                && x >= left + 4 && x < left + width - 4) {
            return count + (int) ((x - left - 4) * dockCount / (width - 8));
        }
        if (y < top || y >= top + rows * cellHeight) {
            return -1;
        }
        int index = page * capacity() + (int) (y - top) / cellHeight * COLS + (int) ((x - left) * COLS / width);
        return drop ? Math.min(count - 1, index) : index < count ? index : -1;
    }

    private int spacing() {
        return Math.clamp((width - 8) / pages, 4, mini ? 8 : 11);
    }

    private int dotsLeft() {
        return left + (width - pages * spacing()) / 2;
    }

    public int pageAt(double x, double y) {
        if (pages < 2 || x < dotsLeft() || x >= dotsLeft() + pages * spacing()
                || y < dockY - (mini ? 8 : 12) || y >= dockY) {
            return -1;
        }
        return (int) (x - dotsLeft()) / spacing();
    }

    public void draw(DrawContext ctx, TextRenderer font, List<PhoneApp> apps, int selected,
                     int pressed, boolean dragging, boolean moving, int mouseX, int mouseY) {
        IconSize preference = PhoneSettings.iconSize();
        int iconSize = iconSize(preference);
        int over = at(mouseX, mouseY, dragging);
        float progress = Math.min(1F, (Util.getMeasuringTimeMs() - changed) / 140F);
        float remain = (1 - progress) * (1 - progress);
        int offset = Math.round(Math.signum(page - previousPage) * remain * (mini ? 3 : 6));
        int first = page * capacity();
        for (int i = first; i < Math.min(count, first + capacity()); i++) {
            int slot = i - first;
            int cx = left + (2 * (slot % COLS) + 1) * width / (2 * COLS) + offset;
            int y = top + slot / COLS * cellHeight + (cellHeight - iconSize - (mini ? 0 : 10)) / 2;
            if (dragging && i == pressed) {
                ModernUi.stroke(ctx, cx - iconSize/2, y, iconSize, iconSize, iconSize/4, 0x70FFFFFF);
                continue;
            }
            icon(ctx, font, apps.get(i), cx, y, iconSize, !dragging && i == selected, i == over, i == pressed, moving);
        }
        if (!mini) {
            int labelsY = top + (cellHeight - iconSize - 10) / 2 + iconSize + 1;
            SkyLabels.draw(ctx, font, apps, first, Math.min(count, first + capacity()),
                    dragging ? pressed : -1, left + offset, labelsY, width, cellHeight, top, bottom);
        }
        if (mini && selected >= 0) {
            PhoneText.drawCenteredFitted(ctx, font, apps.get(selected).name(), left + width/2, dockY - 18,
                    width - 6, Wallpapers.current().foreground(0.74F), false);
        }
        if (pages > 1) {
            int cy = dockY - (mini ? 5 : 7);
            int step = spacing();
            int x = dotsLeft() + step / 2;
            for (int i = 0; i < pages; i++) {
                ModernUi.round(ctx, x + i*step - 1, cy - 1, 3, 3, 1,
                        pageAt(mouseX, mouseY) == i ? 0xDDFFFFFF : 0x77FFFFFF);
            }
            int active = x + Math.round((page + (previousPage - page)*remain)*step);
            ModernUi.round(ctx, active - 2, cy - 1, 6, 3, 1, 0xFFFFFFFF);
        }
        if (dockCount > 0) {
            int radius = Math.max(4, dockSize / 2);
            int art = dockIconSize(preference);
            int artY = dockY + (dockSize + 8 - art) / 2;
            ModernUi.round(ctx, left + 3, dockY, width - 6, dockSize + 8, radius, 0x4EFFFFFF);
            ModernUi.stroke(ctx, left + 3, dockY, width - 6, dockSize + 8, radius, 0x6DFFFFFF);
            for (int i = 0; i < dockCount; i++) {
                int cx = left + 4 + (2*i + 1)*(width - 8)/(2*dockCount);
                int index = count + i;
                icon(ctx, font, apps.get(index), cx, artY, art,
                        !dragging && index == selected, index == over, index == pressed, false);
            }
        }
        if (dragging && pressed >= 0 && pressed < count) {
            ModernIcons.draw(ctx, apps.get(pressed), mouseX - iconSize/2, mouseY - iconSize/2, iconSize);
        }
    }

    private void icon(DrawContext ctx, TextRenderer font, PhoneApp app, int cx, int y, int size,
                      boolean selected, boolean hover, boolean pressed, boolean moving) {
        int x = cx - size / 2;
        int r = Math.max(3, size / 4);
        if (selected || hover) {
            ModernUi.stroke(ctx, x - 2, y - 2, size + 4, size + 4, r + 2,
                    moving && selected ? 0xFFFFDC68 : selected ? 0xFFFFFFFF : 0xA8FFFFFF);
        }
        int shift = pressed ? 1 : moving && selected ? -1 : 0;
        if (!mini) ModernUi.round(ctx, x, y + 1, size, size, r, 0x30092A67);
        ModernIcons.draw(ctx, app, x, y + shift, size);
        if (mini && hover) ModernUi.round(ctx, x, y + shift, size, size, r, 0x30FFFFFF);
        PhoneBadge.draw(ctx, font, app.badge(), Math.min(left + width, x + size + 3), y - 2);
    }
}
