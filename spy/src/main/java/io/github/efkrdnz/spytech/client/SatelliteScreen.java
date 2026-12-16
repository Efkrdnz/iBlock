package io.github.efkrdnz.spytech.client;

import io.github.efkrdnz.blockphone.client.screen.PhoneFonts;
import io.github.efkrdnz.blockphone.client.api.PhoneAppearance;
import io.github.efkrdnz.blockphone.client.screen.ModernUi;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import io.github.efkrdnz.blockphone.client.screen.PhoneSounds;
import io.github.efkrdnz.spytech.SpyTech;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.block.MapColor;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.block.BlockState;
import net.minecraft.fluid.FluidState;
import net.minecraft.registry.tag.FluidTags;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.RotationAxis;
import net.minecraft.world.Heightmap;
import net.minecraft.world.chunk.WorldChunk;
import org.jetbrains.annotations.Nullable;

/**
 * GhostNet's satellite view: a map of the land around you, drawn like a Minecraft map. Click
 * to aim, choose how big the blast is, and fire. The red circle shows what will be gone.
 */
public class SatelliteScreen extends Screen {
    private static final Identifier MAP = SpyTech.id("satellite_map");
    private static final int PANEL_W = 132;
    private static final int UNLOADED_A = 0xFF2A2724;
    private static final int UNLOADED_B = 0xFF25221F;

    @Nullable
    private final Screen parent;

    // The map image: one pixel per block, centred where you stood when you opened it.
    @Nullable
    private NativeImageBackedTexture texture;
    private int size;
    private int originX;
    private int originZ;

    // The view.
    private double centerX;
    private double centerZ;
    private double zoom = 2;
    private int mapX;
    private int mapY;
    private int mapS;
    private int panelX;

    // From the server.
    @Nullable
    private JsonObject status;
    private long waitUntil;
    @Nullable
    private Text error;
    private boolean firing;
    private record Bugged(String name, double x, double z) {
    }
    private final List<Bugged> bugged = new ArrayList<>();

    // What you picked.
    private boolean aimed;
    private int aimX;
    private int aimZ;
    private int radius = 6;

    // Mouse.
    private double pressX;
    private double pressY;
    private boolean pressedOnMap;
    private boolean dragging;
    private final Map<String, Runnable> buttons = new HashMap<>();

    public SatelliteScreen(@Nullable Screen parent) {
        super(Text.translatable("spytech.sat.title"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        textRenderer = PhoneFonts.ui(client.textRenderer);
        if (texture == null && client.world != null && client.player != null) {
            buildMap(client.world, client.player.getBlockPos());
            centerX = client.player.getX();
            centerZ = client.player.getZ();
            load();
        }
        layout();
    }

    private void layout() {
        mapS = Math.max(80, Math.min(height - 24, width - PANEL_W - 34));
        int total = mapS + 8 + 6 + PANEL_W;
        mapX = (width - total) / 2 + 4;
        mapY = (height - mapS) / 2;
        panelX = mapX + mapS + 4 + 6;
        if (texture != null && zoom == 2) {
            // Start with about 128 blocks across.
            zoom = MathHelper.clamp(mapS / 128.0, 0.5, 6);
        }
    }

    private void load() {
        SpyClient.request("satellite", new JsonObject()).whenComplete((json, failure) -> client.execute(() -> {
            if (failure != null) {
                error = SpyException.describe(failure);
                return;
            }
            status = json;
            waitUntil = System.currentTimeMillis() + json.get("wait").getAsInt() * 1000L;
            int min = json.get("min_radius").getAsInt();
            int max = json.get("max_radius").getAsInt();
            radius = MathHelper.clamp(radius, min, max);
            bugged.clear();
            for (JsonElement e : json.getAsJsonArray("bugged")) {
                JsonObject b = e.getAsJsonObject();
                bugged.add(new Bugged(b.get("name").getAsString(), b.get("x").getAsDouble(), b.get("z").getAsDouble()));
            }
        }));
    }

    // ---- The map image -------------------------------------------------------------------------

    /** Draws every loaded column around this point into the map image, the way a map item would. */
    private void buildMap(ClientWorld world, BlockPos at) {
        int reach = MathHelper.clamp(client.options.getClampedViewDistance() * 16 + 8, 64, 272);
        size = reach * 2;
        originX = at.getX() - reach;
        originZ = at.getZ() - reach;
        NativeImage image = new NativeImage(size, size, false);
        int[] previous = new int[size];
        BlockPos.Mutable pos = new BlockPos.Mutable();
        for (int j = -1; j < size; j++) {
            int z = originZ + j;
            for (int i = 0; i < size; i++) {
                int x = originX + i;
                WorldChunk chunk = world.getChunkManager().getWorldChunk(x >> 4, z >> 4, false);
                if (chunk == null) {
                    if (j >= 0) {
                        image.setColor(i, j, ((x >> 3) + (z >> 3) & 1) == 0 ? UNLOADED_A : UNLOADED_B);
                    }
                    previous[i] = Integer.MIN_VALUE;
                    continue;
                }
                int y = chunk.sampleHeightmap(Heightmap.Type.WORLD_SURFACE, x & 15, z & 15);
                BlockState state = chunk.getBlockState(pos.set(x, y, z));
                while (y > world.getBottomY() && state.getMapColor(world, pos) == MapColor.CLEAR) {
                    state = chunk.getBlockState(pos.set(x, --y, z));
                }
                int water = 0;
                FluidState fluid = state.getFluidState();
                while (!fluid.isEmpty() && fluid.isIn(FluidTags.WATER) && water < 12 && y - water > world.getBottomY()) {
                    water++;
                    fluid = chunk.getBlockState(pos.set(x, y - water, z)).getFluidState();
                }
                if (j >= 0) {
                    MapColor color = state.getMapColor(world, pos.set(x, y, z));
                    MapColor.Brightness brightness;
                    if (water > 0) {
                        double d = water * 0.1 + ((i + j) & 1) * 0.2;
                        brightness = d < 0.5 ? MapColor.Brightness.HIGH : d > 0.9 ? MapColor.Brightness.LOW : MapColor.Brightness.NORMAL;
                    } else if (previous[i] == Integer.MIN_VALUE) {
                        brightness = MapColor.Brightness.NORMAL;
                    } else {
                        double d = (y - previous[i]) * 0.8 + (((i + j) & 1) - 0.5) * 0.4;
                        brightness = d > 0.6 ? MapColor.Brightness.HIGH : d < -0.6 ? MapColor.Brightness.LOW : MapColor.Brightness.NORMAL;
                    }
                    int abgr = color == MapColor.CLEAR ? UNLOADED_A : color.getRenderColor(brightness);
                    image.setColor(i, j, abgr);
                }
                previous[i] = y;
            }
        }
        texture = new NativeImageBackedTexture(image);
        client.getTextureManager().registerTexture(MAP, texture);
    }

    @Override
    public void removed() {
        if (texture != null) {
            client.getTextureManager().destroyTexture(MAP);
            texture = null;
        }
    }

    // ---- Drawing -------------------------------------------------------------------------------

    private double sx(double worldX) {
        return mapX + mapS / 2.0 + (worldX - centerX) * zoom;
    }

    private double sy(double worldZ) {
        return mapY + mapS / 2.0 + (worldZ - centerZ) * zoom;
    }

    private double wx(double screenX) {
        return centerX + (screenX - mapX - mapS / 2.0) / zoom;
    }

    private double wz(double screenY) {
        return centerZ + (screenY - mapY - mapS / 2.0) / zoom;
    }

    private boolean onMap(double x, double y) {
        return x >= mapX && x < mapX + mapS && y >= mapY && y < mapY + mapS;
    }

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        try (var ignored = PhoneFonts.scope()) {
            renderInterface(ctx, mouseX, mouseY, delta);
        }
    }

    private void renderInterface(DrawContext ctx, int mouseX, int mouseY, float delta) {
        super.render(ctx, mouseX, mouseY, delta);
        buttons.clear();
        Hud.panel(ctx, mapX - 4, mapY - 4, mapS + 8, mapS + 8);
        drawMap(ctx, mouseX, mouseY);
        drawPanel(ctx, mouseX, mouseY);
    }

    private void drawMap(DrawContext ctx, int mouseX, int mouseY) {
        ctx.fill(mapX, mapY, mapX + mapS, mapY + mapS, UNLOADED_A);
        if (texture == null || client.player == null) {
            return;
        }
        ctx.enableScissor(mapX, mapY, mapX + mapS, mapY + mapS);
        int x0 = (int) Math.round(sx(originX));
        int y0 = (int) Math.round(sy(originZ));
        int drawn = (int) Math.round(size * zoom);
        ctx.drawTexture(MAP, x0, y0, drawn, drawn, 0, 0, size, size, size, size);

        long now = System.currentTimeMillis();
        // How far the uplink reaches.
        double range = status != null ? status.get("range").getAsDouble() : 0;
        if (range > 0) {
            circle(ctx, sx(client.player.getX()), sy(client.player.getZ()), range * zoom, 0x70FFFFFF, true);
        }
        // Strikes already on their way.
        if (status != null) {
            for (JsonElement e : status.getAsJsonArray("pending")) {
                JsonObject p = e.getAsJsonObject();
                float pulse = 0.5f + 0.5f * (float) Math.sin(now / 150.0);
                double px = sx(p.get("x").getAsInt() + 0.5);
                double py = sy(p.get("z").getAsInt() + 0.5);
                disc(ctx, px, py, p.get("radius").getAsInt() * zoom, Hud.alpha(0x60E0302C, pulse));
            }
        }
        // Phones you bugged.
        for (Bugged b : bugged) {
            int bx = (int) Math.round(sx(b.x()));
            int by = (int) Math.round(sy(b.z()));
            Hud.icon(ctx, "phone", bx - 5, by - 5, Hud.WARN);
            if (zoom >= 1) {
                ctx.drawText(textRenderer, b.name(), bx + 7, by - 4, Hud.TEXT, true);
            }
        }
        // Where you'd hit if you clicked.
        if (!dragging && onMap(mouseX, mouseY) && !aimed) {
            circle(ctx, sx(Math.floor(wx(mouseX)) + 0.5), sy(Math.floor(wz(mouseY)) + 0.5), radius * zoom, 0xB0FFFFFF, false);
        }
        // The target.
        if (aimed) {
            double ax = sx(aimX + 0.5);
            double ay = sy(aimZ + 0.5);
            disc(ctx, ax, ay, radius * zoom, 0x50E0302C);
            circle(ctx, ax, ay, radius * zoom, Hud.DANGER, false);
            Hud.icon(ctx, "target", (int) Math.round(ax) - 5, (int) Math.round(ay) - 5, Hud.TEXT);
        }
        // You, pointing where you face (north is up).
        ctx.getMatrices().push();
        ctx.getMatrices().translate((float) sx(client.player.getX()), (float) sy(client.player.getZ()), 0);
        ctx.getMatrices().multiply(RotationAxis.POSITIVE_Z.rotationDegrees(client.player.getYaw() + 180));
        Hud.icon(ctx, "you", -5, -5, Hud.TEXT);
        ctx.getMatrices().pop();
        ctx.disableScissor();

        // North, and a scale.
        ctx.drawText(textRenderer, "N", mapX + mapS / 2 - 2, mapY + 4, Hud.TEXT, true);
        int metres = zoom >= 3 ? 10 : zoom >= 1.2 ? 25 : zoom >= 0.6 ? 50 : 100;
        int len = (int) Math.round(metres * zoom);
        int lx = mapX + 6;
        int ly = mapY + mapS - 8;
        ctx.fill(lx, ly, lx + len, ly + 1, Hud.TEXT);
        ctx.fill(lx, ly - 2, lx + 1, ly + 1, Hud.TEXT);
        ctx.fill(lx + len - 1, ly - 2, lx + len, ly + 1, Hud.TEXT);
        ctx.drawText(textRenderer, Text.translatable("spytech.sat.metres", metres), lx, ly - 11, Hud.TEXT, true);
    }

    private void drawPanel(DrawContext ctx, int mouseX, int mouseY) {
        int x = panelX;
        int y = mapY - 4;
        int w = PANEL_W;
        int h = mapS + 8;
        Hud.panel(ctx, x, y, w, h);
        int left = x + 8;
        int inner = w - 16;
        int ty = y + 8;
        if (PhoneAppearance.modern()) {
            ModernUi.round(ctx, left - 4, ty - 4, inner + 8, 15, 5, 0xFF204768);
        }
        Hud.icon(ctx, "satellite", left, ty - 1, Hud.TEXT);
        ctx.drawText(textRenderer, title, left + 14, ty, Hud.TEXT, false);
        ty += 14;

        Text state;
        int stateColor;
        boolean ready = false;
        long now = System.currentTimeMillis();
        if (error != null) {
            state = error;
            stateColor = Hud.DANGER;
        } else if (status == null) {
            state = Text.translatable("spytech.sat.connecting");
            stateColor = Hud.DIM;
        } else if (!status.get("enabled").getAsBoolean()) {
            state = Text.translatable("spytech.error.strikes_off");
            stateColor = Hud.DANGER;
        } else if (!status.get("uplink").getAsBoolean()) {
            state = Text.translatable("spytech.error.no_uplink");
            stateColor = Hud.WARN;
        } else if (!status.get("signal").getAsBoolean()) {
            state = Text.translatable("spytech.error.no_signal");
            stateColor = Hud.DANGER;
        } else if (!status.getAsJsonArray("pending").isEmpty()) {
            state = Text.translatable("spytech.sat.on_the_way");
            stateColor = Hud.WARN;
        } else if (waitUntil > now) {
            state = Text.translatable("spytech.sat.recharging", HackOverlay.clock((int) Math.ceil((waitUntil - now) / 1000.0)));
            stateColor = Hud.WARN;
        } else {
            state = Text.translatable("spytech.sat.ready");
            stateColor = Hud.OWNED;
            ready = true;
        }
        for (var line : textRenderer.wrapLines(state, inner)) {
            ctx.drawText(textRenderer, line, left, ty, stateColor, false);
            ty += 10;
        }
        ty += 4;
        ctx.fill(left, ty, left + inner, ty + 1, 0x30FFFFFF);
        ty += 7;

        // Target and distance.
        ctx.drawText(textRenderer, Text.translatable("spytech.sat.target"), left, ty, Hud.MUTED, false);
        ty += 11;
        boolean inRange = false;
        if (aimed && client.player != null) {
            ctx.drawText(textRenderer, Text.translatable("spytech.sat.coords", aimX, aimZ), left, ty, Hud.TEXT, false);
            ty += 11;
            double dx = aimX + 0.5 - client.player.getX();
            double dz = aimZ + 0.5 - client.player.getZ();
            double distance = Math.sqrt(dx * dx + dz * dz);
            double range = status != null ? status.get("range").getAsDouble() : 0;
            inRange = distance <= range;
            ctx.drawText(textRenderer, inRange ? Text.translatable("spytech.sat.away", (int) Math.round(distance))
                    : Text.translatable("spytech.error.too_far"), left, ty, inRange ? Hud.MUTED : Hud.DANGER, false);
            ty += 11;
            if (distance <= radius + 1) {
                ctx.drawText(textRenderer, Text.translatable("spytech.sat.you_inside"), left, ty, Hud.DANGER, false);
                ty += 11;
            }
        } else {
            for (var line : textRenderer.wrapLines(Text.translatable("spytech.sat.click_to_aim"), inner)) {
                ctx.drawText(textRenderer, line, left, ty, Hud.DIM, false);
                ty += 10;
            }
        }
        ty += 6;

        // Blast size: − 6 m +
        ctx.drawText(textRenderer, Text.translatable("spytech.sat.size"), left, ty, Hud.MUTED, false);
        ty += 11;
        int min = status != null ? status.get("min_radius").getAsInt() : 3;
        int max = status != null ? status.get("max_radius").getAsInt() : 12;
        smallButton(ctx, "-", left, ty, radius > min, mouseX, mouseY, () -> radius = Math.max(min, radius - 1));
        Text size = Text.translatable("spytech.sat.metres", radius);
        int mid = left + 14 + (inner - 28) / 2;
        ctx.drawText(textRenderer, size, mid - textRenderer.getWidth(size) / 2, ty + 3, Hud.TEXT, false);
        smallButton(ctx, "+", left + inner - 14, ty, radius < max, mouseX, mouseY, () -> radius = Math.min(max, radius + 1));
        ty += 20;
        if (status != null && !status.get("breaks").getAsBoolean()) {
            for (var line : textRenderer.wrapLines(Text.translatable("spytech.sat.no_breaking"), inner)) {
                ctx.drawText(textRenderer, line, left, ty, Hud.DIM, false);
                ty += 10;
            }
        }

        // Fire, at the bottom.
        Text hint = Text.translatable("spytech.sat.hint");
        var hintLines = textRenderer.wrapLines(hint, inner);
        int by = y + h - 8 - 18;
        int hy = by - 4 - hintLines.size() * 10;
        for (var line : hintLines) {
            ctx.drawText(textRenderer, line, left + (inner - textRenderer.getWidth(line)) / 2, hy, Hud.DIM, false);
            hy += 10;
        }
        boolean canFire = ready && aimed && inRange && !firing;
        boolean hover = canFire && mouseX >= left && mouseX < left + inner && mouseY >= by && mouseY < by + 18;
        Hud.button(ctx, textRenderer, Text.translatable(firing ? "spytech.sat.firing" : "spytech.sat.fire"), left, by, inner, 18,
                canFire ? "button_fire" : "button_off", hover);
        if (canFire) {
            buttons.put(left + "," + by + "," + inner + ",18", this::fire);
        }
    }

    private void smallButton(DrawContext ctx, String label, int x, int y, boolean enabled, int mouseX, int mouseY, Runnable action) {
        boolean hover = enabled && mouseX >= x && mouseX < x + 14 && mouseY >= y && mouseY < y + 14;
        Hud.button(ctx, textRenderer, Text.literal(label), x, y, 14, 14, enabled ? "button" : "button_off", hover);
        if (enabled) {
            buttons.put(x + "," + y + ",14,14", action);
        }
    }

    /** A filled circle, one GUI pixel row at a time. */
    private static void disc(DrawContext ctx, double cx, double cy, double r, int color) {
        for (int y = (int) Math.floor(cy - r); y <= (int) Math.ceil(cy + r); y++) {
            double dy = y + 0.5 - cy;
            if (Math.abs(dy) > r) {
                continue;
            }
            double half = Math.sqrt(r * r - dy * dy);
            ctx.fill((int) Math.round(cx - half), y, (int) Math.round(cx + half), y + 1, color);
        }
    }

    /** A circle outline, solid or dashed. */
    private static void circle(DrawContext ctx, double cx, double cy, double r, int color, boolean dashed) {
        int n = Math.max(16, (int) (Math.PI * 2 * r * 1.4));
        int lastX = Integer.MIN_VALUE;
        int lastY = Integer.MIN_VALUE;
        for (int i = 0; i < n; i++) {
            if (dashed && (i * 12 / Math.max(12, n / 6)) % 2 == 1) {
                continue;
            }
            double a = Math.PI * 2 * i / n;
            int x = (int) Math.floor(cx + Math.cos(a) * r);
            int y = (int) Math.floor(cy + Math.sin(a) * r);
            if (x != lastX || y != lastY) {
                ctx.fill(x, y, x + 1, y + 1, color);
                lastX = x;
                lastY = y;
            }
        }
    }

    // ---- Input ---------------------------------------------------------------------------------

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0) {
            for (Map.Entry<String, Runnable> entry : buttons.entrySet()) {
                String[] r = entry.getKey().split(",");
                int bx = Integer.parseInt(r[0]);
                int by = Integer.parseInt(r[1]);
                if (mouseX >= bx && mouseX < bx + Integer.parseInt(r[2]) && mouseY >= by && mouseY < by + Integer.parseInt(r[3])) {
                    PhoneSounds.click();
                    entry.getValue().run();
                    return true;
                }
            }
        }
        if (onMap(mouseX, mouseY) && (button == 0 || button == 1)) {
            pressX = mouseX;
            pressY = mouseY;
            pressedOnMap = true;
            dragging = false;
            if (button == 1) {
                aimed = false;
            }
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double deltaX, double deltaY) {
        if (pressedOnMap) {
            if (!dragging && Math.hypot(mouseX - pressX, mouseY - pressY) > 3) {
                dragging = true;
            }
            if (dragging) {
                centerX -= deltaX / zoom;
                centerZ -= deltaY / zoom;
                clampView();
            }
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, deltaX, deltaY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (pressedOnMap) {
            pressedOnMap = false;
            if (!dragging && button == 0 && onMap(mouseX, mouseY)) {
                aim(MathHelper.floor(wx(mouseX)), MathHelper.floor(wz(mouseY)));
                PhoneSounds.click();
            }
            dragging = false;
            return true;
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontal, double vertical) {
        if (onMap(mouseX, mouseY) && vertical != 0) {
            // Zoom around the cursor.
            double beforeX = wx(mouseX);
            double beforeZ = wz(mouseY);
            zoom = MathHelper.clamp(zoom * (vertical > 0 ? 1.25 : 0.8), 0.4, 8);
            centerX += beforeX - wx(mouseX);
            centerZ += beforeZ - wz(mouseY);
            clampView();
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, horizontal, vertical);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        // - and + (or [ and ]) change the blast size.
        if (keyCode == org.lwjgl.glfw.GLFW.GLFW_KEY_MINUS || keyCode == org.lwjgl.glfw.GLFW.GLFW_KEY_LEFT_BRACKET) {
            int min = status != null ? status.get("min_radius").getAsInt() : 3;
            radius = Math.max(min, radius - 1);
            return true;
        }
        if (keyCode == org.lwjgl.glfw.GLFW.GLFW_KEY_EQUAL || keyCode == org.lwjgl.glfw.GLFW.GLFW_KEY_RIGHT_BRACKET) {
            int max = status != null ? status.get("max_radius").getAsInt() : 12;
            radius = Math.min(max, radius + 1);
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    private void clampView() {
        centerX = MathHelper.clamp(centerX, originX, originX + size);
        centerZ = MathHelper.clamp(centerZ, originZ, originZ + size);
    }

    /** Aims at this column. Public for the demo. */
    public void aim(int x, int z) {
        aimed = true;
        aimX = x;
        aimZ = z;
        error = null;
    }

    /** Public for the demo. */
    public void setRadius(int radius) {
        this.radius = radius;
    }

    /** Public for the demo. */
    public void fire() {
        if (firing || !aimed) {
            return;
        }
        firing = true;
        JsonObject args = new JsonObject();
        args.addProperty("x", aimX);
        args.addProperty("z", aimZ);
        args.addProperty("radius", radius);
        SpyClient.request("strike", args).whenComplete((json, failure) -> client.execute(() -> {
            firing = false;
            if (failure != null) {
                error = SpyException.describe(failure);
                load();
                return;
            }
            int seconds = (int) Math.ceil(json.get("ticks").getAsInt() / 20.0);
            HackMode.toast("satellite", Hud.DANGER, Text.translatable("spytech.toast.strike"),
                    Text.translatable("spytech.toast.strike_detail", seconds));
            client.setScreen(null);
        }));
    }

    @Override
    public void close() {
        client.setScreen(parent);
    }

    @Override
    public boolean shouldPause() {
        return false;
    }
}
