package io.github.efkrdnz.blocktech.client;

import io.github.efkrdnz.blocktech.net.TechPayloads;
import net.minecraft.block.MapColor;
import net.minecraft.client.texture.NativeImage;

/**
 * Turns a photo into map colours: crops it to the poster's shape, shrinks it to 128 pixels per
 * map and dithers it (Floyd–Steinberg) to the 200-odd colours a map can show.
 */
public final class MapDither {
    private static int[] paletteBytes;
    private static int[][] paletteRgb;

    private MapDither() {
    }

    private static void buildPalette() {
        if (paletteBytes != null) {
            return;
        }
        java.util.List<Integer> bytes = new java.util.ArrayList<>();
        for (int id = 1; id < 64; id++) {
            if (MapColor.get(id).id != id || MapColor.get(id).color == 0) {
                continue;
            }
            for (int shade = 0; shade < 4; shade++) {
                bytes.add(id * 4 + shade);
            }
        }
        paletteBytes = new int[bytes.size()];
        paletteRgb = new int[bytes.size()][];
        for (int i = 0; i < bytes.size(); i++) {
            paletteBytes[i] = bytes.get(i);
            int abgr = MapColor.getRenderColor(bytes.get(i));
            paletteRgb[i] = new int[]{abgr & 0xFF, abgr >> 8 & 0xFF, abgr >> 16 & 0xFF};
        }
    }

    /** The ABGR colour a map shows for this byte, for previews. */
    public static int abgr(byte color) {
        return MapColor.getRenderColor(color & 0xFF);
    }

    /**
     * Map tiles for a photo, in reading order. {@code source} is ABGR, as NativeImage stores it.
     * Each tile is {@link TechPayloads#TILE_BYTES} colour bytes, row by row.
     */
    public static byte[][] convert(NativeImage source, int cols, int rows) {
        buildPalette();
        int outW = cols * 128;
        int outH = rows * 128;
        // Crop the middle of the photo to the poster's shape.
        double aspect = (double) outW / outH;
        double cropW = source.getWidth();
        double cropH = source.getHeight();
        if (cropW / cropH > aspect) {
            cropW = cropH * aspect;
        } else {
            cropH = cropW / aspect;
        }
        double cropX = (source.getWidth() - cropW) / 2;
        double cropY = (source.getHeight() - cropH) / 2;
        float[][] r = new float[outH][outW];
        float[][] g = new float[outH][outW];
        float[][] b = new float[outH][outW];
        double step = cropW / outW;
        for (int y = 0; y < outH; y++) {
            for (int x = 0; x < outW; x++) {
                // Average the source pixels this output pixel covers.
                int x0 = (int) (cropX + x * step);
                int y0 = (int) (cropY + y * step);
                int x1 = Math.max(x0 + 1, (int) (cropX + (x + 1) * step));
                int y1 = Math.max(y0 + 1, (int) (cropY + (y + 1) * step));
                x1 = Math.min(x1, source.getWidth());
                y1 = Math.min(y1, source.getHeight());
                long sr = 0;
                long sg = 0;
                long sb = 0;
                int n = 0;
                for (int sy = y0; sy < y1; sy++) {
                    for (int sx = x0; sx < x1; sx++) {
                        int c = source.getColor(sx, sy);
                        sr += c & 0xFF;
                        sg += c >> 8 & 0xFF;
                        sb += c >> 16 & 0xFF;
                        n++;
                    }
                }
                n = Math.max(1, n);
                r[y][x] = (float) sr / n;
                g[y][x] = (float) sg / n;
                b[y][x] = (float) sb / n;
            }
        }
        byte[][] tiles = new byte[cols * rows][TechPayloads.TILE_BYTES];
        for (int y = 0; y < outH; y++) {
            for (int x = 0; x < outW; x++) {
                float cr = clamp(r[y][x]);
                float cg = clamp(g[y][x]);
                float cb = clamp(b[y][x]);
                int best = nearest(cr, cg, cb);
                int[] rgb = paletteRgb[best];
                float er = cr - rgb[0];
                float eg = cg - rgb[1];
                float eb = cb - rgb[2];
                spread(r, g, b, x + 1, y, er, eg, eb, 7 / 16f);
                spread(r, g, b, x - 1, y + 1, er, eg, eb, 3 / 16f);
                spread(r, g, b, x, y + 1, er, eg, eb, 5 / 16f);
                spread(r, g, b, x + 1, y + 1, er, eg, eb, 1 / 16f);
                int tile = (y / 128) * cols + x / 128;
                tiles[tile][(y % 128) * 128 + x % 128] = (byte) paletteBytes[best];
            }
        }
        return tiles;
    }

    private static float clamp(float v) {
        return v < 0 ? 0 : Math.min(v, 255);
    }

    private static void spread(float[][] r, float[][] g, float[][] b, int x, int y, float er, float eg, float eb, float f) {
        if (y >= r.length || x < 0 || x >= r[0].length) {
            return;
        }
        r[y][x] += er * f;
        g[y][x] += eg * f;
        b[y][x] += eb * f;
    }

    private static int nearest(float r, float g, float b) {
        int best = 0;
        float bestDistance = Float.MAX_VALUE;
        for (int i = 0; i < paletteRgb.length; i++) {
            int[] c = paletteRgb[i];
            // Weighted towards green, as eyes are.
            float dr = r - c[0];
            float dg = g - c[1];
            float db = b - c[2];
            float d = 2 * dr * dr + 4 * dg * dg + 3 * db * db;
            if (d < bestDistance) {
                bestDistance = d;
                best = i;
            }
        }
        return best;
    }

    /** A picture of the tiles as they will look on maps, for the preview. */
    public static NativeImage preview(byte[][] tiles, int cols, int rows) {
        NativeImage image = new NativeImage(cols * 128, rows * 128, false);
        for (int t = 0; t < tiles.length; t++) {
            int ox = t % cols * 128;
            int oy = t / cols * 128;
            for (int i = 0; i < TechPayloads.TILE_BYTES; i++) {
                image.setColor(ox + i % 128, oy + i / 128, 0xFF000000 | abgr(tiles[t][i]));
            }
        }
        return image;
    }
}
