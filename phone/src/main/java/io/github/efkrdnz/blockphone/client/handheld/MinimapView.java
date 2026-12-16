package io.github.efkrdnz.blockphone.client.handheld;

import io.github.efkrdnz.blockphone.BlockPhone;
import io.github.efkrdnz.blockphone.client.api.HandheldView;
import io.github.efkrdnz.blockphone.client.api.PhoneNav;
import io.github.efkrdnz.blockphone.client.maps.Places;
import io.github.efkrdnz.blockphone.client.screen.PhoneText;
import net.minecraft.block.BlockState;
import net.minecraft.block.MapColor;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.world.Heightmap;

/**
 * The Maps app in hand: a live top-down map around the player, north up, drawn in
 * vanilla map colours. Up and Down zoom; it keeps updating while the phone is lowered,
 * so it works as a minimap.
 */
public class MinimapView implements HandheldView {
    private static final Identifier TEXTURE_ID = BlockPhone.id("handheld_minimap");
    private boolean landscape;
    private int imageWidth = HandheldScreenTexture.WIDTH;
    private int imageHeight = HandheldScreenTexture.HEIGHT;
    private static final int UPDATE_TICKS = 4;
    private static final int[] ZOOMS = {1, 2, 3};

    private NativeImageBackedTexture texture;
    private int zoomIndex = 1;
    private int ticks;
    private int centerX;
    private int centerZ;

    @Override
    public void tick() {
        if (ticks++ % UPDATE_TICKS == 0) {
            update();
        }
    }

    @Override
    public boolean onNavigate(PhoneNav nav) {
        switch (nav) {
            case UP -> zoomIndex = Math.min(ZOOMS.length - 1, zoomIndex + 1);
            case DOWN -> zoomIndex = Math.max(0, zoomIndex - 1);
            default -> {
                return false;
            }
        }
        return true;
    }

    @Override
    public boolean landscape() {
        return landscape;
    }

    @Override
    public boolean onPointerClick(double x, double y, int width, int height) {
        if (x < 0 || x >= 36 || y < 0 || y >= 12) return false;
        landscape = !landscape;
        int oldWidth = imageWidth;
        imageWidth = imageHeight;
        imageHeight = oldWidth;
        onClose();
        update();
        return true;
    }

    @Override
    public boolean onPointerScroll(double x, double y, int width, int height, double horizontal, double vertical) {
        if (vertical != 0) onNavigate(vertical > 0 ? PhoneNav.UP : PhoneNav.DOWN);
        return true;
    }

    /** Re-reads the terrain around the player into the map image, one block per pixel. */
    private void update() {
        MinecraftClient client = MinecraftClient.getInstance();
        ClientPlayerEntity player = client.player;
        ClientWorld world = client.world;
        if (player == null || world == null) {
            return;
        }
        if (texture == null) {
            texture = new NativeImageBackedTexture(imageWidth, imageHeight, false);
            client.getTextureManager().registerTexture(TEXTURE_ID, texture);
        }
        NativeImage image = texture.getImage();
        centerX = player.getBlockX();
        centerZ = player.getBlockZ();
        int left = centerX - imageWidth / 2;
        int top = centerZ - imageHeight / 2;
        boolean ceiling = world.getDimension().hasCeiling();
        int startY = player.getBlockY() + 2;
        BlockPos.Mutable pos = new BlockPos.Mutable();

        int[] northHeights = new int[imageWidth];
        for (int px = 0; px < imageWidth; px++) {
            northHeights[px] = surfaceY(world, pos, left + px, top - 1, ceiling, startY);
        }
        for (int py = 0; py < imageHeight; py++) {
            int z = top + py;
            for (int px = 0; px < imageWidth; px++) {
                int x = left + px;
                if (!world.getChunkManager().isChunkLoaded(x >> 4, z >> 4)) {
                    image.setColor(px, py, 0xFF101014);
                    northHeights[px] = Integer.MIN_VALUE;
                    continue;
                }
                int y = surfaceY(world, pos, x, z, ceiling, startY);
                BlockState state = world.getBlockState(pos.set(x, y, z));
                MapColor color = state.getMapColor(world, pos);
                MapColor.Brightness brightness = MapColor.Brightness.NORMAL;
                int north = northHeights[px];
                if (north != Integer.MIN_VALUE) {
                    brightness = y > north ? MapColor.Brightness.HIGH : y < north ? MapColor.Brightness.LOW : MapColor.Brightness.NORMAL;
                }
                northHeights[px] = y;
                int abgr = color == MapColor.CLEAR ? 0xFF101014 : color.getRenderColor(brightness);
                image.setColor(px, py, abgr | 0xFF000000);
            }
        }
        texture.upload();
    }

    /** Y of the top block in a column; below the ceiling in the Nether. */
    private static int surfaceY(ClientWorld world, BlockPos.Mutable pos, int x, int z, boolean ceiling, int startY) {
        if (!ceiling) {
            return world.getTopY(Heightmap.Type.WORLD_SURFACE, x, z) - 1;
        }
        for (int y = startY; y > startY - 48 && y > world.getBottomY(); y--) {
            if (!world.getBlockState(pos.set(x, y, z)).isAir()) {
                return y;
            }
        }
        return startY;
    }

    @Override
    public void render(DrawContext ctx, int width, int height) {
        MinecraftClient client = MinecraftClient.getInstance();
        ClientPlayerEntity player = client.player;
        if (texture == null || player == null) {
            ctx.drawText(client.textRenderer, Text.translatable("gallery.blockphone.loading"), 4, 4, 0xFF808090, false);
            return;
        }
        int zoom = ZOOMS[zoomIndex];
        int regionW = (width + zoom - 1) / zoom;
        int regionH = (height + zoom - 1) / zoom;
        // Centre of the image is the player's block when the image was last updated.
        int u = (imageWidth - regionW) / 2;
        int v = (imageHeight - regionH) / 2;
        ctx.drawTexture(TEXTURE_ID, 0, 0, width, height, u, v, regionW, regionH, imageWidth, imageHeight);

        int cx = width / 2;
        int cy = height / 2;
        // Other players, as white dots.
        if (client.world != null) {
            for (AbstractClientPlayerEntity other : client.world.getPlayers()) {
                if (other == player) {
                    continue;
                }
                int dx = (int) Math.floor((other.getX() - (centerX + 0.5)) * zoom);
                int dz = (int) Math.floor((other.getZ() - (centerZ + 0.5)) * zoom);
                int ox = cx + dx;
                int oy = cy + dz;
                if (ox > 1 && ox < width - 2 && oy > 1 && oy < height - 14) {
                    ctx.fill(ox - 2, oy - 2, ox + 2, oy + 2, 0xFF000000);
                    ctx.fill(ox - 1, oy - 1, ox + 1, oy + 1, 0xFFFFFFFF);
                }
            }
        }
        // Saved places, as small dots of their colour.
        for (Places.Place place : Places.here()) {
            int px = cx + (int) Math.floor((place.x() - centerX) * zoom);
            int pz = cy + (int) Math.floor((place.z() - centerZ) * zoom);
            if (px > 1 && px < width - 2 && pz > 1 && pz < height - 13) {
                ctx.fill(px - 2, pz - 2, px + 3, pz + 3, 0xFF000000);
                ctx.fill(px - 1, pz - 1, px + 2, pz + 2, place.color());
            }
        }
        drawArrow(ctx, cx, cy, player.getYaw());

        ctx.fill(0, 0, 36, 12, HandCursor.over(0, 0, 36, 12) ? 0xFF12669B : 0xFF17523D);
        PhoneText.drawCenteredFitted(ctx, client.textRenderer, Text.literal("Rotate"), 18, 2, 34, 0xFFFFFFFF, false);

        // North marker.
        ctx.fill(cx - 4, 1, cx + 5, 11, 0xA0000000);
        ctx.drawText(client.textRenderer, "N", cx - 2, 2, 0xFFE04040, false);

        // Zoom level, top right.
        String zoomText = zoom + "x";
        ctx.drawText(client.textRenderer, zoomText, width - client.textRenderer.getWidth(zoomText) - 2, 2, 0xFFFFFFFF, true);

        // Coordinates along the bottom.
        ctx.fill(0, height - 11, width, height, 0xC0000000);
        Text coords = Text.literal(player.getBlockX() + " " + player.getBlockY() + " " + player.getBlockZ());
        PhoneText.drawCenteredFitted(ctx, client.textRenderer, coords, width / 2, height - 9, width - 4, 0xFFFFFFFF, false);
    }

    /**
     * The player marker: a chevron pointing where the player looks, rasterised to whole
     * pixels with a dark outline so it reads on any terrain.
     */
    public static void drawArrow(DrawContext ctx, int cx, int cy, float yaw) {
        // Snap to 16 directions so the pixel shape does not shimmer.
        double angle = Math.toRadians(Math.round((yaw + 180.0F) / 22.5F) * 22.5F);
        double cos = Math.cos(angle);
        double sin = Math.sin(angle);
        boolean[][] inside = new boolean[11][11];
        for (int y = 0; y < 11; y++) {
            for (int x = 0; x < 11; x++) {
                // Rotate the pixel centre back into the arrow's own frame (tip pointing up).
                double px = x - 5;
                double py = y - 5;
                double ax = px * cos + py * sin;
                double ay = -px * sin + py * cos;
                inside[y][x] = inTriangle(ax, ay, 0, -4.5, -3.6, 3.6, 0, 1.6) || inTriangle(ax, ay, 0, -4.5, 0, 1.6, 3.6, 3.6);
            }
        }
        for (int y = 0; y < 11; y++) {
            for (int x = 0; x < 11; x++) {
                boolean edge = !inside[y][x] && (at(inside, x - 1, y) || at(inside, x + 1, y) || at(inside, x, y - 1) || at(inside, x, y + 1));
                if (inside[y][x] || edge) {
                    int sx = cx - 5 + x;
                    int sy = cy - 5 + y;
                    ctx.fill(sx, sy, sx + 1, sy + 1, inside[y][x] ? 0xFFFFFFFF : 0xFF000000);
                }
            }
        }
    }

    private static boolean at(boolean[][] grid, int x, int y) {
        return y >= 0 && y < grid.length && x >= 0 && x < grid[y].length && grid[y][x];
    }

    private static boolean inTriangle(double px, double py, double ax, double ay, double bx, double by, double cx, double cy) {
        double d1 = (px - bx) * (ay - by) - (ax - bx) * (py - by);
        double d2 = (px - cx) * (by - cy) - (bx - cx) * (py - cy);
        double d3 = (px - ax) * (cy - ay) - (cx - ax) * (py - ay);
        boolean neg = d1 < 0 || d2 < 0 || d3 < 0;
        boolean pos = d1 > 0 || d2 > 0 || d3 > 0;
        return !(neg && pos);
    }

    @Override
    public void onClose() {
        if (texture != null) {
            MinecraftClient.getInstance().getTextureManager().destroyTexture(TEXTURE_ID);
            texture = null;
        }
    }
}
