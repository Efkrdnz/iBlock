package io.github.efkrdnz.blockphone.client.screen;

import com.mojang.blaze3d.systems.RenderSystem;
import io.github.efkrdnz.blockphone.client.api.PhoneApp;
import io.github.efkrdnz.blockphone.client.api.PhoneAppearance;
import io.github.efkrdnz.blockphone.client.api.PhoneApps;
import io.github.efkrdnz.blockphone.client.wallpaper.Wallpaper;
import io.github.efkrdnz.blockphone.client.wallpaper.Wallpapers;
import io.github.efkrdnz.blockphone.client.app.HomeLayout;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.util.Identifier;
import net.minecraft.util.Util;

/** The modern launcher's vector artwork, rasterized once into one shared texture. */
public final class ModernIcons {
    private static final int WIDTH = 512, HEIGHT = 640, CELL = 64;
    private static final Map<Identifier, Integer> CELLS = new HashMap<>();
    private static Identifier atlas;

    /** Monochrome controls live in the free space to the right of the wallpaper. */
    public enum Symbol {
        BACK, FORWARD, CHECK, SEARCH, MOUNTAINS, FLASH, FLIP, QUIET, TORCH;

        private static final int TILE = 48;
        private int u() { return 264 + ordinal() % 5 * TILE; }
        private int v() { return 200 + ordinal() / 5 * TILE; }

        private void paint(Graphics2D sheet) {
            Graphics2D p = (Graphics2D) sheet.create(u(), v(), TILE, TILE);
            p.setColor(Color.WHITE);
            p.setStroke(new BasicStroke(7, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            switch (this) {
                case BACK, FORWARD -> {
                    int a = this == BACK ? 32 : 16;
                    p.drawPolyline(new int[]{a, 48 - a, a}, new int[]{8, 24, 40}, 3);
                }
                case CHECK -> p.drawPolyline(new int[]{6, 18, 42}, new int[]{24, 36, 11}, 3);
                case SEARCH -> {
                    p.setStroke(new BasicStroke(5, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                    p.drawOval(5, 5, 28, 28);
                    p.drawLine(30, 30, 43, 43);
                }
                case MOUNTAINS -> polygon(p, 0xFFFFFF, 2, 38, 18, 15, 29, 29, 36, 22, 46, 38);
                case FLASH -> polygon(p, 0xFFFFFF, 26, 2, 9, 27, 21, 27, 18, 46, 39, 20, 26, 20, 32, 2);
                case FLIP -> {
                    p.setStroke(new BasicStroke(4, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                    for (int i = 0; i < 2; i++) {
                        p.drawArc(6, 9, 36, 30, 27, 123);
                        p.drawPolyline(new int[]{30, 40, 40}, new int[]{17, 17, 7}, 3);
                        p.rotate(Math.PI, 24, 24);
                    }
                }
                case QUIET -> {
                    var moon = new java.awt.geom.Area(new java.awt.geom.Ellipse2D.Float(4, 4, 40, 40));
                    moon.subtract(new java.awt.geom.Area(new java.awt.geom.Ellipse2D.Float(16, -3, 34, 34)));
                    p.fill(moon);
                }
                case TORCH -> {
                    p.fillRoundRect(9, 4, 30, 10, 5, 5);
                    polygon(p, 0xFFFFFF, 10, 17, 38, 17, 31, 26, 31, 44, 17, 44, 17, 26);
                }
            }
            p.dispose();
        }

        public void draw(DrawContext ctx, int x, int y, int size, int color) {
            ModernUi.finishLayer(ctx);
            float[] old = RenderSystem.getShaderColor();
            float r = old[0], g = old[1], b = old[2], a = old[3];
            RenderSystem.enableBlend();
            RenderSystem.setShaderColor(r * ((color >> 16) & 255) / 255F, g * ((color >> 8) & 255) / 255F,
                    b * (color & 255) / 255F, a * (color >>> 24) / 255F);
            try {
                ctx.drawTexture(atlas(), x, y, size, size, u(), v(), TILE, TILE, WIDTH, HEIGHT);
            } finally {
                RenderSystem.setShaderColor(r, g, b, a);
                RenderSystem.disableBlend();
            }
        }
    }

    private ModernIcons() {
    }

    /** Place the registered artwork beside a title with a fourteen-pixel left inset. */
    public static void title(DrawContext ctx, Identifier id, int titleX, int titleY) {
        PhoneApp app = PhoneApps.get(id);
        if (app != null) draw(ctx, app, titleX - 14, titleY - 2, 11);
    }

    public static void draw(DrawContext ctx, PhoneApp app, int x, int y, int size) {
        if (app == HomeLayout.FOLDER) {
            GamesFolder.preview(ctx, x, y, size);
            return;
        }
        if (!PhoneAppearance.modern()) {
            PhoneHomeScreen.drawIcon(ctx, app.icon(), x, y, size);
            return;
        }
        // Textures are immediate in this GUI version. Keep the queued dock and shadow behind them.
        ModernUi.finishLayer(ctx);
        Identifier custom = app.variantIcon();
        if (custom != null) {
            PhoneHomeScreen.drawIcon(ctx, custom, x, y, size);
            return;
        }
        Identifier texture = atlas();
        Integer cell = CELLS.get(app.id());
        if (cell == null) {
            ModernUi.round(ctx, x, y, size, size, size / 4, 0xFFF1F5FF);
            ModernUi.finishLayer(ctx);
            int inset = Math.max(1, size / 8);
            PhoneHomeScreen.drawIcon(ctx, app.icon(), x + inset, y + inset, size - 2 * inset);
            return;
        }
        RenderSystem.enableBlend();
        ctx.drawTexture(texture, x, y, size, size, cell % 8 * CELL, cell / 8 * CELL, CELL, CELL, WIDTH, HEIGHT);
        RenderSystem.disableBlend();
    }

    public static void wallpaper(DrawContext ctx, int x, int y, int w, int h) {
        if (!Wallpaper.DEFAULT.equals(Wallpapers.current())) {
            Wallpapers.draw(ctx, x, y, w, h);
            if (Wallpapers.current().kind() != Wallpaper.Kind.GRADIENT) {
                // A photograph can contain both black and white detail. Fade behind the indicators only.
                ctx.fillGradient(x, y, x + w, y + h / 5, 0xAA061024, 0x00061024);
            }
            return;
        }
        defaultWallpaper(ctx, x, y, w, h);
    }

    public static void defaultWallpaper(DrawContext ctx, int x, int y, int w, int h) {
        // A slow drift of the glassy curves. Only the sampled region moves.
        double phase = Util.getMeasuringTimeMs() * 0.00025;
        int dx = (int) Math.round(8 + 8 * Math.sin(phase));
        int dy = (int) Math.round(16 + 16 * Math.cos(phase));
        ctx.drawTexture(atlas(), x, y, w, h, dx, 192 + dy, 240, 416, WIDTH, HEIGHT);
    }

    /** Also contains the neutral white texel and the idle screen used by the handset model. */
    public static Identifier atlas() {
        if (atlas != null) {
            return atlas;
        }
        // Double-density art, retaining the original normalized UV coordinates on the model.
        BufferedImage sheet = new BufferedImage(WIDTH * 2, HEIGHT * 2, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = sheet.createGraphics();
        g.scale(2, 2);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        paintWallpaper(g);
        for (Symbol symbol : Symbol.values()) symbol.paint(g);
        // A filtered 16x16 cursor in the empty space below the small glyphs.
        g.setColor(new Color(0x14203B));
        g.fillOval(264, 304, 8, 8);
        g.setColor(Color.WHITE);
        g.fill(new java.awt.geom.Ellipse2D.Float(265.5F, 305.5F, 5F, 5F));
        g.fillRect(500, 628, 12, 12);
        tile(g, "blockphone:camera", 0xEBF3FF, 0x9AB2D0, p -> {
            fill(p, 0x233652); p.fillRoundRect(9, 19, 46, 31, 10, 10); p.fillRoundRect(23, 13, 18, 12, 6, 6);
            disk(p, 32, 34, 13, 0x99DCFF); disk(p, 32, 34, 10, 0x13203D);
            disk(p, 32, 34, 6, 0x3A70BE); disk(p, 35, 31, 3, 0xDEFCFF); disk(p, 49, 25, 2, 0xFFBB54);
        });
        tile(g, "blockphone:gallery", 0xFFFFFF, 0xF8F9FC, p -> {
            int[] petals = {0xFFB800, 0xFF7623, 0xFF2D4C, 0xE32294, 0x8358E7, 0x247AFF, 0x1AB9CA, 0x87C926};
            for (int rgb : petals) {
                p.setPaint(new GradientPaint(32, 5, new Color(rgb | 0xEE000000, true),
                        32, 31, new Color(rgb | 0xB8000000, true)));
                p.fillRoundRect(24, 5, 16, 26, 16, 16);
                p.rotate(Math.PI / 4, 32, 32);
            }
        });
        tile(g, "blockphone:notes", 0xFFFFFF, 0xF5F6F9, p -> {
            p.setPaint(new GradientPaint(0, 1, new Color(0xFFDC51), 0, 18, new Color(0xFFC21F)));
            p.fillRect(0, 0, 64, 18);
            p.setColor(new Color(0xD0D3D9));
            p.setStroke(new BasicStroke(1.15F));
            for (int y = 31; y < 55; y += 11) p.drawLine(0, y, 64, y);
            p.setStroke(new BasicStroke(0.9F));
            for (int x = 2; x < 64; x += 4) p.drawLine(x, 21, x + 2, 21);
        });
        tile(g, "blockphone:maps", 0xA7ED74, 0x25B598, p -> {
            line(p, 0xFFFFFF, 7, 0,33, 64,50); line(p, 0xFFFFFF, 7, 20,64, 41,0);
            polygon(p, 0xEC3556, 20,28, 44,28, 32,49); disk(p, 32, 25, 13, 0xEC3556); disk(p, 32, 25, 6, 0xFFFFFF);
        });
        tile(g, "blockphone:browser", 0xFFFFFF, 0xE7EFF9, p -> {
            p.setPaint(new GradientPaint(32, 4, new Color(0x36D6FF), 32, 60, new Color(0x0752DB)));
            p.fillOval(4, 4, 56, 56);
            p.setColor(Color.WHITE);
            p.setStroke(new BasicStroke(0.9F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            var original = p.getTransform();
            for (int i = 0; i < 64; i++) {
                p.drawLine(32, 6, 32, i % 2 == 0 ? 10 : 8);
                p.rotate(Math.PI / 32, 32, 32);
            }
            p.setTransform(original);
            p.rotate(Math.PI / 4, 32, 32);
            polygon(p, 0xFF334B, 32,5, 37,32, 27,32);
            polygon(p, 0xCE1D39, 32,5, 37,32, 32,32);
            polygon(p, 0xFFFFFF, 27,32, 37,32, 32,59);
            polygon(p, 0xD8E7F2, 32,32, 37,32, 32,59);
        });
        tile(g, "blockphone:flashlight", 0x758EAE, 0x273654, p -> {
            p.rotate(Math.PI / 5, 32, 32);
            polygon(p, 0xFFF6A2, 16,10, 48,10, 43,18, 21,18);
            polygon(p, 0xFFFFFF, 19,21, 45,21, 39,32, 25,32);
            p.fillRoundRect(25,28,14,26,6,6); disk(p,32,36,3,0x415473);
        });
        tile(g, "blockphone:paint", 0xFF85A6, 0xA33BDA, p -> {
            line(p, 0xFFDF86, 10, 31,32, 48,14); line(p, 0x37476A, 11, 27,37, 33,31);
            Path2D b = new Path2D.Double(); b.moveTo(27,35); b.curveTo(12,31,18,47,9,49);
            b.curveTo(29,55,39,43,27,35); fill(p,0xFFFFFF); p.fill(b);
        });
        tile(g, "blockphone:games", 0x9972FF, 0x5631BF, p -> {
            p.fillRoundRect(8,18,48,29,17,17);
            line(p,0x593BC0,4,16,32,28,32); line(p,0x593BC0,4,22,26,22,38);
            disk(p,40,35,3,0xF06188); disk(p,46,28,3,0x20BFA7);
        });
        tile(g, "blockphone:spotify", 0x224F57, 0x071727, p -> {
            for (int i=0;i<5;i++) {
                int h = new int[]{5,13,20,10,6}[i];
                line(p,0x53EFB6,6,14+i*9,32-h,14+i*9,32+h);
            }
        });
        tile(g, "blockphone:settings", 0xECEEF2, 0x969BA5, ModernIcons::settings);
        tile(g, "blockphone:store", 0x2BBAFF, 0x0758EF, p -> {
            p.setPaint(new GradientPaint(32, 0, new Color(0x28C3FF), 32, 64, new Color(0x0960F5)));
            p.fillRect(0, 0, 64, 64);
            line(p, 0xFFFFFF, 6, 11, 41, 53, 41);
            line(p, 0xFFFFFF, 6, 35, 14, 15, 49);
            line(p, 0xFFFFFF, 6, 28, 14, 48, 49);
        });
        tile(g, "blocksocial:messages", 0x65F563, 0x0EBB3C, p -> {
            Path2D tail = new Path2D.Double();
            tail.moveTo(18, 41);
            tail.curveTo(18, 46, 16, 49, 12, 52);
            tail.curveTo(19, 52, 24, 50, 28, 46);
            tail.closePath();
            p.fill(tail);
            p.fillOval(8, 12, 48, 36);
        });
        tile(g, "blocksocial:contacts", 0xFFB866, 0xDD4B56, p -> {
            p.fillRoundRect(12, 11, 36, 42, 9, 9);
            line(p, 0xFFEE9A, 4, 52, 17, 52, 25);
            line(p, 0xA2F4E4, 4, 52, 31, 52, 39);
            disk(p, 30, 25, 7, 0xD55750);
            p.fillRoundRect(19, 34, 22, 10, 9, 9);
        });
        tile(g, "blocksocial:blockgram", 0xFF9057, 0xC62687, p -> {
            p.rotate(-0.18,32,32); p.drawRoundRect(14,13,36,38,6,6);
            polygon(p,0xFFFFFF,17,42,26,28,33,36,39,31,48,42);
            disk(p,39,23,4,0xFFEEA8);
        });
        tile(g, "blocksocial:blockweb", 0x7689FF, 0x7534D0, p -> {
            p.drawRoundRect(10,14,44,36,7,7); p.drawLine(11,23,53,23);
            p.drawPolyline(new int[]{25,19,25}, new int[]{30,36,42},3);
            p.drawPolyline(new int[]{39,45,39}, new int[]{30,36,42},3);
        });
        tile(g, "blockbank:bank", 0x2BCAA0, 0x106153, p -> {
            polygon(p,0xFFF5CB,8,24,32,10,56,24); line(p,0xFFFFFF,5,13,49,51,49);
            for(int x=18;x<50;x+=14) line(p,0xFFFFFF,6,x,30,x,42);
        });
        tile(g, "blockcasino:casino", 0xEE5862, 0x8B183E, p -> {
            p.rotate(0.2,32,32); p.fillRoundRect(13,13,38,38,8,8);
            for(int j=0;j<2;j++)for(int i=0;i<2;i++)disk(p,23+18*i,23+18*j,4,0xA62349);
            disk(p,32,32,4,0xA62349);
        });
        tile(g, "blocktech:cameras", 0x70B9EF, 0x35548B, p -> {
            p.rotate(0.35,32,29); p.fillRoundRect(11,16,40,21,6,6); disk(p,43,26,6,0x2F4F82);
            p.rotate(-0.35,32,29); line(p,0xFFFFFF,5,25,34,25,47); line(p,0xFFFFFF,5,13,47,29,47);
        });
        tile(g, "blocktech:print", 0xD190F9, 0x7734AD, p -> {
            p.fillRect(20,11,24,10); p.fillRoundRect(9,22,46,20,8,8); disk(p,46,28,3,0x7950AF);
            fill(p,0x7854A4); p.fillRect(16,34,32,10); fill(p,0xFFFFFF); p.fillRect(19,37,26,16);
            line(p,0x7854A4,3,25,44,39,44);
        });
        tile(g, "blocktech:minepro", 0x326E87, 0x0C2B40, p -> {
            p.drawRoundRect(9,16,46,32,7,7); disk(p,40,32,10,0x46E5F7); disk(p,40,32,6,0x124762);
            disk(p,19,26,4,0xFF5466); line(p,0xFFFFFF,3,16,38,22,38);
        });
        tile(g, "spytech:security", 0x44AEF5, 0x19399C, p -> {
            polygon(p,0xFFFFFF,32,9,50,16,48,39,32,55,16,39,14,16);
            line(p,0x2761C0,5,23,31,30,38); line(p,0x2761C0,5,30,38,42,25);
        });
        tile(g, "spytech:ghostnet", 0x2E4D57, 0x0D172A, p -> {
            fill(p,0x62F0C9); p.fillRoundRect(14,11,36,37,29,29);
            polygon(p,0x62F0C9,14,30,50,30,50,52,41,45,32,53,23,45,14,52);
            disk(p,25,29,4,0x142E41); disk(p,39,29,4,0x142E41);
        });
        tile(g, "maidlink:maidlink", 0xFFA5C3, 0xC9418D, p -> {
            p.fillRoundRect(12,23,40,27,15,15);
            for(int j=0;j<5;j++)disk(p,16+j*8,19+Math.abs(j-2)*3,7,0xFFFFFF);
            disk(p,24,35,3,0x95376A); disk(p,40,35,3,0x95376A);
            polygon(p,0xFFDF85,22,45,32,49,42,45,42,55,32,51,22,55);
        });
        g.dispose();
        NativeImage image = new NativeImage(sheet.getWidth(), sheet.getHeight(), false);
        for (int y=0; y<sheet.getHeight(); y++) {
            for (int x=0; x<sheet.getWidth(); x++) {
                int c = sheet.getRGB(x, y);
                // Extend RGB one texel beneath transparent tile edges for straight-alpha filtering.
                if (c == 0 && y < 384 && x > 0 && x + 1 < sheet.getWidth() && y > 0) {
                    for (int dy = -1; dy <= 1 && c == 0; dy++) {
                        for (int dx = -1; dx <= 1 && c == 0; dx++) c = sheet.getRGB(x + dx, y + dy) & 0xFFFFFF;
                    }
                }
                image.setColor(x, y, (c & 0xFF00FF00) | ((c & 255) << 16) | ((c >>> 16) & 255));
            }
        }
        NativeImageBackedTexture texture = new NativeImageBackedTexture(image) {
            @Override
            public void setFilter(boolean bilinear, boolean mipmap) {
                // The handset entity pass also uses this atlas and would otherwise reset it to nearest.
                super.setFilter(true, false);
            }
        };
        atlas = MinecraftClient.getInstance().getTextureManager().registerDynamicTexture("iblock_modern", texture);
        texture.setFilter(true, false);
        return atlas;
    }

    private static void settings(Graphics2D g) {
        // Recessed bezel and toothed outer ring.
        disk(g, 32, 33, 27, 0xECEEF3);
        disk(g, 32, 32, 27, 0x858992);
        disk(g, 32, 32, 26, 0x474A52);
        disk(g, 32, 32, 22, 0x191C22);
        teeth(g, 28, 21, 5, 0xB9BEC7);
        disk(g, 32, 32, 21, 0x101218);

        // Offset the shadow below the three-spoke wheel.
        g.translate(0, 1);
        teeth(g, 20, 15, 5, 0x080A10);
        disk(g, 32, 32, 17, 0x080A10);
        g.translate(0, -1);
        teeth(g, 20, 15, 5, 0xE0E3E8);
        g.setPaint(new GradientPaint(32, 14, Color.WHITE, 32, 50, new Color(0xA6ACB7)));
        g.fillOval(15, 15, 34, 34);
        disk(g, 32, 32, 13, 0x343740);
        disk(g, 32, 33, 12, 0x565B65);
        for (int i = 0; i < 3; i++) {
            line(g, 0xD7DBE2, 4, 32, 32, 32, 18);
            g.rotate(2 * Math.PI / 3, 32, 32);
        }
        disk(g, 32, 32, 7, 0xEAECF0);
        disk(g, 32, 32, 4, 0x393C45);
    }

    private static void teeth(Graphics2D g, int count, int radius, int length, int color) {
        g.setColor(new Color(color));
        for (int i = 0; i < count; i++) {
            g.fillRoundRect(31, 32 + radius, 2, length, 1, 1);
            g.rotate(2 * Math.PI / count, 32, 32);
        }
    }

    private static void tile(Graphics2D sheet, String key, int light, int dark, java.util.function.Consumer<Graphics2D> paint) {
        int i = CELLS.size();
        CELLS.put(Identifier.of(key), i);
        Graphics2D g = (Graphics2D) sheet.create(i%8*CELL, i/8*CELL, CELL, CELL);
        g.setPaint(new GradientPaint(7,0,new Color(light),54,64,new Color(dark)));
        g.fillRoundRect(1,1,62,62,29,29);
        g.setClip(new java.awt.geom.RoundRectangle2D.Float(1,1,62,62,29,29));
        g.setColor(Color.WHITE);
        g.setStroke(new BasicStroke(4, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        paint.accept(g);
        g.dispose();
    }

    private static void paintWallpaper(Graphics2D sheet) {
        Graphics2D g = (Graphics2D) sheet.create(0,192,256,448);
        g.setPaint(new GradientPaint(0,0,new Color(0x092363),256,390,new Color(0x3977FC)));
        g.fillRect(0,0,256,448);
        wave(g, 0x5D9BFF, 0x142886, 100, 82, 75, 203, 12, 286, -94);
        wave(g, 0x40ECD7, 0x1233A4, 226, 72, 123, 180, 282, 308, 38);
        wave(g, 0x32A7FF, 0x1B1766, 315, 62, 153, 188, 339, 303, 146);
        wave(g, 0xB777FF, 0x242586, 348, 94, 191, 220, 370, 292, 228);
        wave(g, 0x5348D9, 0x131A50, 410, 68, 212, 194, 434, 298, 290);
        g.dispose();
    }

    private static void wave(Graphics2D g, int highlight, int shadow, int y, int a, int b, int c, int d, int x2, int y2) {
        Path2D curve = new Path2D.Double();
        curve.moveTo(0,y); curve.curveTo(a,b,c,d,x2,y2); curve.lineTo(300,460); curve.lineTo(0,460); curve.closePath();
        g.setPaint(new GradientPaint(16,y-50,new Color(highlight),152,y+80,new Color(shadow)));
        g.fill(curve);
        g.setColor(new Color(0x62FFFFFF,true)); g.setStroke(new BasicStroke(1.5F)); g.draw(curve);
    }

    private static void fill(Graphics2D g, int color) {
        g.setColor(new Color(color));
    }

    private static void disk(Graphics2D g, int x, int y, int radius, int color) {
        fill(g, color);
        g.fillOval(x-radius,y-radius,2*radius,2*radius);
    }

    private static void line(Graphics2D g, int color, int width, int x, int y, int x2, int y2) {
        fill(g, color);
        g.setStroke(new BasicStroke(width, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.drawLine(x,y,x2,y2);
    }

    private static void polygon(Graphics2D g, int color, int... points) {
        Path2D path = new Path2D.Double();
        path.moveTo(points[0], points[1]);
        for (int i=2; i<points.length; i+=2) path.lineTo(points[i], points[i+1]);
        path.closePath();
        fill(g, color);
        g.fill(path);
    }
}
