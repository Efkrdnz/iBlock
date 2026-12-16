package io.github.efkrdnz.blockphone.client.maps;

import io.github.efkrdnz.blockphone.client.screen.AppScreen;
import io.github.efkrdnz.blockphone.client.screen.PhoneSounds;
import io.github.efkrdnz.blockphone.client.screen.PixelButton;
import java.util.List;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.text.Text;

/**
 * Saved places in this dimension, nearest first, with distance and compass direction.
 * Tap one to see it on the map; the bin deletes it.
 */
public class PlacesScreen extends AppScreen {
    private static final int ROW = 22;
    private final MapScreen map;
    private double scroll;
    private PixelButton add;

    public PlacesScreen(MapScreen map) {
        super(Text.translatable("maps.blockphone.places"), map, MapScreen.ACCENT);
        this.map = map;
    }

    @Override
    protected void init() {
        super.init();
        add = new PixelButton(frame.screenLeft() + 4, appTop() + 3, frame.screenWidth() - 8, 13);
    }

    private List<Places.Place> sorted() {
        ClientPlayerEntity player = client.player;
        if (player == null) {
            return List.of();
        }
        return Places.here().stream()
                .sorted((a, b) -> Double.compare(distance(player, a), distance(player, b)))
                .toList();
    }

    private static double distance(ClientPlayerEntity player, Places.Place place) {
        double dx = place.x() + 0.5 - player.getX();
        double dz = place.z() + 0.5 - player.getZ();
        return Math.sqrt(dx * dx + dz * dz);
    }

    private int listTop() {
        return appTop() + 19;
    }

    @Override
    protected void renderApp(DrawContext ctx, int mouseX, int mouseY, float delta) {
        add.draw(ctx, textRenderer, Text.translatable("maps.blockphone.save_here"), MapScreen.ACCENT, mouseX, mouseY);
        ClientPlayerEntity player = client.player;
        List<Places.Place> places = sorted();
        int left = frame.screenLeft();
        int right = frame.screenRight();
        int top = listTop();
        int bottom = frame.screenBottom();
        if (places.isEmpty() || player == null) {
            int y = top + 16;
            for (var line : textRenderer.wrapLines(Text.translatable("maps.blockphone.no_places"), frame.screenWidth() - 16)) {
                ctx.drawText(textRenderer, line, left + (frame.screenWidth() - textRenderer.getWidth(line)) / 2, y, 0xFF9090A0, false);
                y += 10;
            }
            return;
        }
        scroll = Math.max(0, Math.min(scroll, Math.max(0, places.size() * ROW - (bottom - top))));
        ctx.enableScissor(left, top, right, bottom);
        int y = top - (int) scroll;
        for (Places.Place place : places) {
            if (y + ROW > top && y < bottom) {
                boolean hover = mouseX >= left && mouseX < right && mouseY >= y && mouseY < y + ROW && mouseY >= top;
                if (hover) {
                    ctx.fill(left, y, right, y + ROW, 0x18FFFFFF);
                }
                MapIcons.pin(ctx, left + 7, y + 13, place.color());
                ctx.drawText(textRenderer, textRenderer.trimToWidth(place.name(), right - left - 30), left + 14, y + 3, 0xFFFFFFFF, false);
                String where = Math.round(distance(player, place)) + "m "
                        + Places.compass(player.getX(), player.getZ(), place.x() + 0.5, place.z() + 0.5)
                        + "  " + place.x() + " " + place.y() + " " + place.z();
                ctx.drawText(textRenderer, textRenderer.trimToWidth(where, right - left - 30), left + 14, y + 12, 0xFF9090A0, false);
                MapIcons.draw(ctx, MapIcons.TRASH, right - 11, y + 7, trashHovered(right, y, mouseX, mouseY) ? 0xFFE06060 : 0xFF9090A0);
            }
            ctx.fill(left + 4, y + ROW - 1, right - 4, y + ROW, 0x18FFFFFF);
            y += ROW;
        }
        ctx.disableScissor();
    }

    private static boolean trashHovered(int right, int rowY, double mouseX, double mouseY) {
        return mouseX >= right - 14 && mouseX < right - 1 && mouseY >= rowY + 4 && mouseY < rowY + 17;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0) {
            if (add.contains(mouseX, mouseY)) {
                PhoneSounds.click();
                client.setScreen(new SavePlaceScreen(this));
                return true;
            }
            int top = listTop();
            if (mouseY >= top && mouseY < frame.screenBottom() && mouseX >= frame.screenLeft() && mouseX < frame.screenRight()) {
                int index = (int) ((mouseY - top + scroll) / ROW);
                List<Places.Place> places = sorted();
                if (index >= 0 && index < places.size()) {
                    PhoneSounds.click();
                    Places.Place place = places.get(index);
                    int rowY = top - (int) scroll + index * ROW;
                    if (trashHovered(frame.screenRight(), rowY, mouseX, mouseY)) {
                        Places.remove(place);
                    } else {
                        map.showPlace(place);
                        client.setScreen(map);
                    }
                    return true;
                }
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        scroll = Math.max(0, scroll - verticalAmount * ROW);
        return true;
    }
}
