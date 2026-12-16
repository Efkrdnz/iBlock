package io.github.efkrdnz.spytech.client;

import com.google.gson.JsonObject;
import io.github.efkrdnz.blockphone.client.api.PhoneAim;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.particle.DustParticleEffect;
import net.minecraft.text.Text;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.math.random.Random;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

/**
 * How a hack looks. While one runs, you lower your phone and point it at the target (and
 * players nearby see your arm do it), green code rains down the edges of your view, the
 * phone's screen turns into a terminal, and a stream of green specks runs from the phone to
 * the target. When it ends, the rain flares up: green if it worked, red if it didn't.
 */
public final class HackFx {
    /** Characters for the rain: half-width katakana, digits and a few symbols. */
    private static final String GLYPHS = "ｱｲｳｴｵｶｷｸｹｺｻｼｽｾｿﾀﾁﾂﾃﾄﾅﾆﾇﾈﾉﾊﾋﾌﾍﾎﾏﾐﾑﾒﾓﾔﾕﾖﾗﾘﾙﾚﾛﾜﾝ0123456789:=*+<>";
    private static final int COLUMN = 7;
    private static final int ROW = 9;
    private static final int TAIL = 14;
    private static final long FADE_IN_MS = 700;
    private static final long FLARE_MS = 900;
    private static final Vector3f GREEN = new Vector3f(0.25F, 1.0F, 0.45F);
    private static final Vector3f AMBER = new Vector3f(1.0F, 0.75F, 0.2F);
    private static final Vector3f RED = new Vector3f(1.0F, 0.3F, 0.3F);
    /** How long a nearby hacker keeps pointing after the last word from the server. */
    private static final long OTHERS_MS = 1500;

    private record Aim(Vec3d point, long until) {
    }

    private static final Int2ObjectOpenHashMap<Aim> others = new Int2ObjectOpenHashMap<>();
    private static long startedAt;
    private static long endedAt;
    private static boolean endedOk;
    /** How strong the rain was when the hack ended, for its fade. */
    private static float levelAtEnd;

    private HackFx() {
    }

    static void register() {
        PhoneAim.register(new PhoneAim.Aimer() {
            @Nullable
            @Override
            public Vec3d aim(PlayerEntity player) {
                return aimOf(player);
            }

            @Override
            public boolean paintScreen(DrawContext ctx, int w, int h) {
                if (!running()) {
                    return false;
                }
                paintTerminal(ctx, w, h);
                return true;
            }
        });
        ClientTickEvents.END_CLIENT_TICK.register(HackFx::tick);
    }

    // ---- Who points where ----------------------------------------------------------------

    /** Whether your hack is running, aimed at something in view (not through a camera). */
    private static boolean running() {
        return HackMode.jobId() != null && !HackMode.jobVia();
    }

    @Nullable
    private static Vec3d aimOf(PlayerEntity player) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (player == client.player) {
            if (!running()) {
                return null;
            }
            SpyTarget target = HackMode.jobTarget();
            if (target == null) {
                return null;
            }
            Vec3d[] bounds = target.bounds(1);
            return bounds[0].add(bounds[1]).multiply(0.5);
        }
        Aim aim = others.get(player.getId());
        return aim != null && aim.until() > System.currentTimeMillis() ? aim.point() : null;
    }

    static void othersAim(JsonObject json) {
        others.put(json.get("e").getAsInt(), new Aim(new Vec3d(json.get("x").getAsDouble(), json.get("y").getAsDouble(),
                json.get("z").getAsDouble()), System.currentTimeMillis() + OTHERS_MS));
    }

    static void othersStop(int entityId) {
        others.remove(entityId);
    }

    static void started() {
        startedAt = System.currentTimeMillis();
    }

    static void ended(boolean ok) {
        levelAtEnd = rainLevel(System.currentTimeMillis());
        endedAt = System.currentTimeMillis();
        endedOk = ok;
    }

    // ---- The data stream -----------------------------------------------------------------

    private static void tick(MinecraftClient client) {
        if (client.world == null || client.isPaused()) {
            if (client.world == null) {
                others.clear();
            }
            return;
        }
        long now = System.currentTimeMillis();
        others.int2ObjectEntrySet().removeIf(e -> e.getValue().until() < now);
        Random random = client.world.getRandom();
        for (PlayerEntity player : client.world.getPlayers()) {
            if (PhoneAim.amount(player, 1) < 0.8F) {
                continue;
            }
            Vec3d point = aimOf(player);
            if (point == null) {
                continue;
            }
            // Seen in first person, the phone is low in the view; seen from outside, it's in the outstretched hand.
            boolean you = player == client.player && client.options.getPerspective().isFirstPerson();
            // From the phone: in front of and a little below the eyes, on the side of the hand.
            Vec3d eye = player.getEyePos();
            Vec3d look = Vec3d.fromPolar(0, player.getYaw());
            Vec3d right = new Vec3d(-look.z, 0, look.x);
            Vec3d from = eye.add(point.subtract(eye).normalize().multiply(you ? 0.9 : 0.7))
                    .add(right.multiply(you ? 0.25 : 0.37)).add(0, you ? -0.35 : -0.2, 0);
            Vec3d path = point.subtract(from);
            boolean mine = player == client.player;
            Vector3f color = mine && HackMode.jobHeld() ? RED : mine && HackMode.jobFirewall() ? AMBER : GREEN;
            for (int i = 0; i < 3; i++) {
                double t = random.nextDouble();
                // A little wobble, thinner near the phone.
                double spread = 0.06 * t;
                Vec3d at = from.add(path.multiply(t)).add(random.nextGaussian() * spread, random.nextGaussian() * spread,
                        random.nextGaussian() * spread);
                client.world.addParticle(new DustParticleEffect(color, 0.45F + random.nextFloat() * 0.3F),
                        at.x, at.y, at.z, 0, 0, 0);
            }
        }
    }

    // ---- The rain ------------------------------------------------------------------------

    /** How strong the rain is now, 0 to 1 (more than 1 in the flare as a hack ends). */
    private static float rainLevel(long now) {
        if (running()) {
            return MathHelper.clamp((now - startedAt) / (float) FADE_IN_MS, 0, 1);
        }
        long since = now - endedAt;
        if (endedAt == 0 || since > FLARE_MS) {
            return 0;
        }
        float t = since / (float) FLARE_MS;
        return Math.max(levelAtEnd, 0.6F) * (1 - t) * (1 + 0.8F * (1 - t));
    }

    /** Draws the green rain down the sides of the view; the middle stays clear to aim. */
    static void drawRain(DrawContext ctx, TextRenderer font, int w, int h) {
        long now = System.currentTimeMillis();
        float level = rainLevel(now);
        if (level <= 0) {
            return;
        }
        boolean flare = !running();
        int base = flare ? (endedOk ? 0x40FF70 : 0xFF4040) : HackMode.jobHeld() ? 0xFF4040
                : HackMode.jobFirewall() ? 0xF0B040 : 0x30FF60;
        int columns = w / COLUMN + 1;
        for (int c = 0; c < columns; c++) {
            int x = c * COLUMN;
            // Strong at the edges, nothing in the middle third.
            float edge = Math.abs((x + COLUMN / 2f) - w / 2f) / (w / 2f);
            float side = MathHelper.clamp((edge - 0.3F) / 0.55F, 0, 1);
            if (flare) {
                side = Math.max(side, 0.35F); // The flare washes over all of it.
            }
            float columnAlpha = side * Math.min(1, level);
            if (columnAlpha <= 0.02F) {
                continue;
            }
            int seed = c * 7919;
            float speed = 9 + (Math.floorMod(seed, 13)); // rows a second
            float length = h / (float) ROW + TAIL;
            float head = ((now / 1000f) * speed + Math.floorMod(seed * 31, 97)) % (length + 6);
            for (int k = 0; k < TAIL; k++) {
                int row = (int) head - k;
                int y = row * ROW;
                if (y < -ROW || y > h) {
                    continue;
                }
                float fade = 1 - k / (float) TAIL;
                float a = columnAlpha * fade * fade * (flare ? Math.min(1, level) : 0.85F);
                if (a < 0.03F) {
                    continue;
                }
                // Each glyph flickers to another now and then.
                int pick = Math.floorMod(seed + row * 131 + (int) (now / (120 + (k * 37 % 200))) * 17, GLYPHS.length());
                int rgb = k == 0 ? 0xE8FFE8 : base;
                int color = ((int) (a * 255) << 24) | rgb;
                ctx.drawText(font, Text.literal(String.valueOf(GLYPHS.charAt(pick))), x, y, color, false);
            }
        }
    }

    // ---- The phone's screen --------------------------------------------------------------

    /** A terminal on the phone in your hand while the hack runs. */
    private static void paintTerminal(DrawContext ctx, int w, int h) {
        MinecraftClient client = MinecraftClient.getInstance();
        TextRenderer font = client.textRenderer;
        long now = System.currentTimeMillis();
        boolean held = HackMode.jobHeld();
        int green = held ? 0xFFFF5050 : HackMode.jobFirewall() ? 0xFFF0B040 : 0xFF40FF70;
        int dim = (green & 0x00FFFFFF) | 0x70000000;
        ctx.fill(0, 0, w, h, 0xFF020A04);
        ctx.getMatrices().push();
        ctx.getMatrices().scale(0.5F, 0.5F, 1);
        int cols = w * 2 / 6;
        int lines = h * 2 / 10;
        // Scrolling hex and commands behind.
        int scroll = (int) (now / 90);
        for (int i = 0; i < lines; i++) {
            int n = scroll + i;
            StringBuilder line = new StringBuilder();
            if (n % 5 == 0) {
                line.append("> ").append(switch (Math.floorMod(n / 5, 6)) {
                    case 0 -> "inject --port 443";
                    case 1 -> "handshake ok";
                    case 2 -> "brute ssid...";
                    case 3 -> "spoof mac";
                    case 4 -> "payload 0x" + Integer.toHexString(n * 2654435 & 0xFFFF);
                    default -> "escalate";
                });
            } else {
                for (int k = 0; k < cols / 3; k++) {
                    line.append(String.format("%02X ", (n * 73 + k * 151 + n * k * 7) & 0xFF));
                }
            }
            ctx.drawText(font, line.toString(), 4, 4 + i * 10, n % 5 == 0 ? green : dim, false);
        }
        ctx.getMatrices().pop();

        // The target and how far along, on a band across the middle.
        SpyTarget target = HackMode.jobTarget();
        float progress = Math.max(0, HackMode.progress());
        int top = h / 2 - 22;
        ctx.fill(0, top, w, top + 44, 0xE0020A04);
        ctx.fill(0, top, w, top + 1, green);
        ctx.fill(0, top + 43, w, top + 44, green);
        String title = held ? "BLOCKED" : HackMode.jobAction().toUpperCase(java.util.Locale.ROOT);
        ctx.drawText(font, title, (w - font.getWidth(title)) / 2, top + 4, green, false);
        if (target != null) {
            String name = font.trimToWidth(target.name(), w - 6);
            ctx.drawText(font, name, (w - font.getWidth(name)) / 2, top + 15, 0xFFD8FFE0, false);
        }
        int bar = w - 16;
        ctx.fill(8, top + 28, 8 + bar, top + 34, 0xFF0C2A14);
        ctx.fill(8, top + 28, 8 + (int) (bar * progress), top + 34, green);
        String pct = (int) (progress * 100) + "%";
        ctx.drawText(font, pct, (w - font.getWidth(pct)) / 2, top + 35 - 9 - 0, 0xFFFFFFFF, true);
    }
}
