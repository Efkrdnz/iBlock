package io.github.efkrdnz.blockphone.client.maps;

import io.github.efkrdnz.blockphone.BlockPhone;
import io.github.efkrdnz.blockphone.client.handheld.MinimapView;
import io.github.efkrdnz.blockphone.client.screen.AppScreen;
import io.github.efkrdnz.blockphone.client.screen.PhoneSounds;
import io.github.efkrdnz.blockphone.client.screen.PhoneFrame;
import io.github.efkrdnz.blockphone.client.screen.ModernUi;
import io.github.efkrdnz.blockphone.client.screen.PhoneText;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

/**
 * The Maps app on the big phone: a top-down map, north up. Drag to look around, scroll to
 * zoom, the target button follows you again. Saved places show as pins; + saves where you
 * stand and the list button opens the saved places.
 */
public class MapScreen extends AppScreen {
    public static final int ACCENT = 0xFF3F8F4F;
    private static final Identifier TEXTURE_ID = BlockPhone.id("maps_screen");
    /** Blocks per map pixel, from zoomed out to zoomed in. */
    private static final double[] SCALES = {16, 8, 4, 2, 1, 0.5, 0.25};
    private static final int BAR = 12;
    private static final int TARGET = 0xFFFF4A4A;
    private static final int REDRAW_TICKS = 5;

    /** Remembered between openings. */
    private static int lastScale = 4;

    private int scaleIndex = lastScale;
    private double centerX;
    private double centerZ;
    private boolean follow = true;
    private boolean dirty = true;
    private boolean landscape;
    private Places.Place pressedPin;
    private boolean dragging;

    private void layoutMap() {
        int available = landscape ? Math.min(width, height) : height;
        frame = PhoneFrame.centered(width, available);
        if (landscape) frame = frame.sideways(width, height);
        pressedPin = null;
        dragging = false;
        dirty = true;
    }

    @Override
    protected int titleRightInset() {
        return 64;
    }

    private boolean rotateHovered(double x, double y) {
        return x >= frame.screenRight() - 64 && x < listX() - 2
                && y >= frame.contentTop() && y < appTop();
    }

    private int pinX(Places.Place place) {
        return MathHelper.clamp((int) screenX(place.x() + 0.5), mapLeft() + 4, mapLeft() + mapW() - 5);
    }

    private int pinY(Places.Place place) {
        return MathHelper.clamp((int) screenY(place.z() + 0.5), mapTop() + 10, mapTop() + mapH() - 2);
    }

    private boolean hitPin(Places.Place place, double x, double y) {
        return x >= pinX(place) - 4 && x < pinX(place) + 5 && y >= pinY(place) - 10 && y < pinY(place) + 1;
    }
    
    private int ticks;
    private int copiedUntil;
    private NativeImageBackedTexture texture;
    private int textureW;
    private int textureH;

    /** A spot someone shared (a coordinate link), shown with its own pin; null for none. */
    private int @org.jetbrains.annotations.Nullable [] target;

    public MapScreen(Screen parent) {
        super(Text.translatable("app.blockphone.maps"), parent, ACCENT);
    }

    /**
     * Maps, centred on {@code x z} with a pin there, as when a coordinate is tapped in a message.
     * {@code y} is the height if it was given, or {@link Integer#MIN_VALUE}.
     */
    public static MapScreen showing(Screen parent, int x, int y, int z) {
        MapScreen map = new MapScreen(parent);
        map.target = new int[] {x, y, z};
        map.follow = false;
        map.centerX = x + 0.5;
        map.centerZ = z + 0.5;
        return map;
    }

    /** Shows {@code place} in the middle of the map (from the places list). */
    public void showPlace(Places.Place place) {
        follow = false;
        centerX = place.x() + 0.5;
        centerZ = place.z() + 0.5;
        dirty = true;
    }

    private int mapLeft() {
        return frame.screenLeft();
    }

    private int mapTop() {
        return appTop();
    }

    private int mapW() {
        return frame.screenWidth();
    }

    private int mapH() {
        return frame.screenBottom() - BAR - appTop();
    }

    private double scale() {
        return SCALES[scaleIndex];
    }

    @Override
    protected void init() {
        super.init();
        layoutMap();
        if (follow && client.player != null) {
            centerX = client.player.getX();
            centerZ = client.player.getZ();
        }
        dirty = true;
    }

    @Override
    public void tick() {
        if (++ticks % REDRAW_TICKS == 0) {
            dirty = true;
        }
    }

    /** Screen position of a world position on the map. */
    private double screenX(double x) {
        return mapLeft() + mapW() / 2.0 + (x - centerX) / scale();
    }

    private double screenY(double z) {
        return mapTop() + mapH() / 2.0 + (z - centerZ) / scale();
    }

    private boolean overMap(double mouseX, double mouseY) {
        return mouseX >= mapLeft() && mouseX < mapLeft() + mapW() && mouseY >= mapTop() && mouseY < mapTop() + mapH();
    }

    private void redraw(ClientWorld world) {
        int w = mapW();
        int h = mapH();
        if (texture == null || textureW != w || textureH != h) {
            if (texture != null) {
                client.getTextureManager().destroyTexture(TEXTURE_ID);
            }
            texture = new NativeImageBackedTexture(w, h, false);
            textureW = w;
            textureH = h;
            client.getTextureManager().registerTexture(TEXTURE_ID, texture);
        }
        NativeImage image = texture.getImage();
        double scale = scale();
        MapTerrain.beginFrame();
        for (int py = 0; py < h; py++) {
            int z = MathHelper.floor(centerZ + (py - h / 2.0 + 0.5) * scale);
            for (int px = 0; px < w; px++) {
                int x = MathHelper.floor(centerX + (px - w / 2.0 + 0.5) * scale);
                image.setColor(px, py, MapTerrain.color(world, x, z));
            }
        }
        texture.upload();
        dirty = false;
    }

    @Override
    protected void renderApp(DrawContext ctx, int mouseX, int mouseY, float delta) {
        ClientPlayerEntity player = client.player;
        ClientWorld world = client.world;
        if (player == null || world == null) {
            return;
        }
        if (follow) {
            Vec3d pos = player.getLerpedPos(delta);
            if (Math.abs(pos.x - centerX) >= scale() || Math.abs(pos.z - centerZ) >= scale()) {
                dirty = true;
            }
            centerX = pos.x;
            centerZ = pos.z;
        }
        if (dirty) {
            redraw(world);
        }
        int left = mapLeft();
        int top = mapTop();
        int w = mapW();
        int h = mapH();
        ctx.drawTexture(TEXTURE_ID, left, top, 0, 0, w, h, w, h);

        ctx.enableScissor(left, top, left + w, top + h);
        // Other players.
        for (AbstractClientPlayerEntity other : world.getPlayers()) {
            if (other != player) {
                int ox = (int) screenX(other.getX());
                int oy = (int) screenY(other.getZ());
                ctx.fill(ox - 2, oy - 2, ox + 2, oy + 2, 0xFF000000);
                ctx.fill(ox - 1, oy - 1, ox + 1, oy + 1, 0xFFFFFFFF);
            }
        }
        // Saved places: pins, kept at the edge when off the map. Hovering one shows its name.
        Places.Place hovered = null;
        for (Places.Place place : Places.here()) {
            int px = pinX(place);
            int py = pinY(place);
            MapIcons.pin(ctx, px, py, place.color());
            if (hitPin(place, mouseX, mouseY)) {
                hovered = place;
            }
        }
        // The shared spot: a red pin, kept at the edge when off the map.
        if (target != null) {
            int tx = MathHelper.clamp((int) screenX(target[0] + 0.5), left + 4, left + w - 5);
            int ty = MathHelper.clamp((int) screenY(target[2] + 0.5), top + 10, top + h - 2);
            ctx.fill(tx - 1, ty - 1, tx + 2, ty + 2, 0x80000000);
            MapIcons.pin(ctx, tx, ty, TARGET);
        }
        Vec3d pos = player.getLerpedPos(delta);
        MinimapView.drawArrow(ctx, (int) screenX(pos.x), (int) screenY(pos.z), player.getYaw(delta));
        if (hovered != null) {
            Text name = Text.literal(hovered.name());
            int tw = textRenderer.getWidth(name);
            int tx = MathHelper.clamp(mouseX - tw / 2, left + 1, left + w - tw - 3);
            int ty = Math.max(top + 1, mouseY - 22);
            ctx.fill(tx - 2, ty - 2, tx + tw + 2, ty + 9, 0xD0000000);
            ctx.drawText(textRenderer, name, tx, ty, hovered.color(), false);
        }
        ctx.disableScissor();

        // North and zoom.
        int cx = left + w / 2;
        ctx.fill(cx - 4, top + 1, cx + 5, top + 11, 0xA0000000);
        ctx.drawText(textRenderer, "N", cx - 2, top + 2, 0xFFE04040, false);
        String zoom = scale() >= 1 ? "1:" + (int) scale() : (int) (1 / scale()) + "x";
        ctx.drawText(textRenderer, zoom, left + w - textRenderer.getWidth(zoom) - 3, top + 2, 0xFFFFFFFF, true);

        // Bottom bar: your position, or the block under the cursor; and the follow button.
        int barTop = frame.screenBottom() - BAR;
        ctx.fill(left, barTop, left + w, frame.screenBottom(), 0xFF101018);
        Text coords;
        if (overMap(mouseX, mouseY) && !dragging) {
            int bx = MathHelper.floor(centerX + (mouseX - left - w / 2.0) * scale());
            int bz = MathHelper.floor(centerZ + (mouseY - top - h / 2.0) * scale());
            coords = Text.translatable("maps.blockphone.cursor", bx, bz);
        } else if (target != null) {
            // The shared spot, and how far and which way it is from you.
            int distance = (int) Math.round(Math.hypot(target[0] + 0.5 - player.getX(), target[2] + 0.5 - player.getZ()));
            String spot = target[1] == Integer.MIN_VALUE ? target[0] + " " + target[2] : target[0] + " " + target[1] + " " + target[2];
            coords = Text.translatable("maps.blockphone.target", spot, distance,
                    Places.compass(player.getX(), player.getZ(), target[0] + 0.5, target[2] + 0.5)).withColor(TARGET);
        } else {
            coords = Text.literal(player.getBlockX() + " " + player.getBlockY() + " " + player.getBlockZ());
        }
        if (ticks < copiedUntil) {
            coords = Text.translatable("maps.blockphone.copied").withColor(0xFF50D070);
        }
        PhoneText.drawCenteredFitted(ctx, textRenderer, coords, left + (w - 12) / 2, barTop + 2, w - 16, 0xFFFFFFFF, false);
        MapIcons.draw(ctx, MapIcons.CENTER, left + w - 10, barTop + 2, follow ? 0xFF50D070 : centerHovered(mouseX, mouseY) ? 0xFFFFFFFF : 0xFFB0B0C0);

        // Title bar buttons: saved places, and save this spot.
        int iconY = frame.contentTop() + 3;
        int activeIcon = frame.modern() ? ModernUi.colors().blue() : 0xFFFFFFFF;
        int icon = frame.modern() ? ModernUi.colors().ink() : 0xFFE0E8E0;
        int buttonX = frame.screenRight() - 64;
        ctx.fill(buttonX, iconY - 2, listX() - 3, iconY + 9,
                rotateHovered(mouseX, mouseY) ? 0xFF12669B : 0xFF17523D);
        PhoneText.drawCenteredFitted(ctx, textRenderer, Text.literal("Rotate"), buttonX + 19,
                iconY, 36, 0xFFFFFFFF, false);
        MapIcons.draw(ctx, MapIcons.PLUS, plusX(), iconY, titleHovered(plusX(), mouseX, mouseY) ? activeIcon : icon);
        MapIcons.draw(ctx, MapIcons.LIST, listX(), iconY, titleHovered(listX(), mouseX, mouseY) ? activeIcon : icon);
    }

    private net.minecraft.client.network.ClientPlayerEntity player() {
        return client.player;
    }

    private int plusX() {
        return frame.screenRight() - 11;
    }

    private int listX() {
        return frame.screenRight() - 23;
    }

    private boolean titleHovered(int x, double mouseX, double mouseY) {
        int y = frame.contentTop();
        return mouseX >= x - 2 && mouseX < x + 9 && mouseY >= y && mouseY < y + TITLE_BAR;
    }

    private boolean barHovered(double mouseX, double mouseY) {
        int y = frame.screenBottom() - BAR;
        return mouseX >= frame.screenLeft() && mouseX < frame.screenRight() - 12 && mouseY >= y && mouseY < y + BAR;
    }

    private boolean centerHovered(double mouseX, double mouseY) {
        int x = frame.screenRight() - 12;
        int y = frame.screenBottom() - BAR;
        return mouseX >= x && mouseX < x + 12 && mouseY >= y && mouseY < y + BAR;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0) {
            if (rotateHovered(mouseX, mouseY)) {
                PhoneSounds.click();
                landscape = !landscape;
                layoutMap();
                return true;
            }
            if (titleHovered(plusX(), mouseX, mouseY)) {
                PhoneSounds.click();
                // With a shared spot on the map, + saves that spot.
                client.setScreen(target != null
                        ? new SavePlaceScreen(this, target[0], target[1] == Integer.MIN_VALUE ? player().getBlockY() : target[1], target[2])
                        : new SavePlaceScreen(this));
                return true;
            }
            if (titleHovered(listX(), mouseX, mouseY)) {
                PhoneSounds.click();
                client.setScreen(new PlacesScreen(this));
                return true;
            }
            if (barHovered(mouseX, mouseY) && client.player != null) {
                // Tapping the bar copies the spot, to paste in a message, where it becomes a map link.
                PhoneSounds.click();
                client.keyboard.setClipboard(target != null
                        ? target[0] + " " + (target[1] == Integer.MIN_VALUE ? client.player.getBlockY() : target[1]) + " " + target[2]
                        : client.player.getBlockX() + " " + client.player.getBlockY() + " " + client.player.getBlockZ());
                copiedUntil = ticks + 30;
                return true;
            }
            if (centerHovered(mouseX, mouseY)) {
                PhoneSounds.click();
                follow = true;
                dirty = true;
                return true;
            }
            if (overMap(mouseX, mouseY)) {
                pressedPin = null;
                for (Places.Place place : Places.here()) {
                    if (hitPin(place, mouseX, mouseY)) pressedPin = place;
                }
                dragging = true;
                return true;
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double deltaX, double deltaY) {
        if (dragging && button == 0) {
            follow = false;
            pressedPin = null;
            centerX -= deltaX * scale();
            centerZ -= deltaY * scale();
            dirty = true;
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, deltaX, deltaY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (button == 0) {
            dragging = false;
            if (pressedPin != null && hitPin(pressedPin, mouseX, mouseY)) {
                showPlace(pressedPin);
                pressedPin = null;
                PhoneSounds.click();
                return true;
            }
            pressedPin = null;
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        int next = MathHelper.clamp(scaleIndex + (verticalAmount > 0 ? 1 : verticalAmount < 0 ? -1 : 0), 0, SCALES.length - 1);
        if (next != scaleIndex) {
            scaleIndex = next;
            lastScale = next;
            dirty = true;
        }
        return true;
    }

    @Override
    public void removed() {
        if (texture != null) {
            client.getTextureManager().destroyTexture(TEXTURE_ID);
            texture = null;
        }
    }
}
