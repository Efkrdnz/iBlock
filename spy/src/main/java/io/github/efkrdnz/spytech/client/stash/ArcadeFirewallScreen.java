package io.github.efkrdnz.spytech.client.stash;

import io.github.efkrdnz.blockphone.client.screen.PhoneFonts;
import io.github.efkrdnz.blockphone.client.api.PhoneAppearance;
import io.github.efkrdnz.blockphone.client.screen.ModernUi;
import io.github.efkrdnz.spytech.client.FirewallFight;
import io.github.efkrdnz.spytech.client.Hud;
import io.github.efkrdnz.spytech.client.SpyClient;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.mojang.blaze3d.systems.RenderSystem;
import io.github.efkrdnz.spytech.SpyTech;
import io.github.efkrdnz.spytech.firewall.stash.ArcadeGames;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.RotationAxis;
import net.minecraft.util.math.random.Random;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

/**
 * STASHED with {@link ArcadeGames}: the screen for the first, arcade-style firewall games.
 *
 * <p>Fighting back: one of the firewall's mini-games, against a real hacker or just for
 * practice. The game area is pixel art at twice the GUI scale (112 by 60 art pixels); the
 * text around it is ordinary GUI text.
 *
 * <p>The moves are kept as they happen and sent to the server at the end, which replays them
 * with the same rules ({@link ArcadeGames}) and has the last word.
 */
public class ArcadeFirewallScreen extends Screen implements FirewallFight {
    private static final Identifier SHEET = SpyTech.id("textures/gui/firewall.png");
    private static final int PW = 248;
    private static final int PH = 188;
    /** The game area, in art pixels; drawn at twice the size. */
    private static final int AW = 112;
    private static final int AH = 60;
    private static final int RESULT_MS = 1_700;

    private final String game;
    private final long seed;
    private final String who;
    /** "intrusion", "overheat", or null for practice. */
    @Nullable
    private final String threat;
    private final int lockout;
    @Nullable
    private final Screen parent;
    private long openedAt;
    private final Random fx = Random.create();

    // How it ended: null while playing.
    @Nullable
    private Boolean result;
    private int endedAt;
    private long resultAt;
    private boolean sent;
    @Nullable
    private Boolean serverSaid;
    @Nullable
    private Text resultLine;
    private int lastTick = -1;
    private boolean saidGo;

    // Juice.
    private long shakeUntil;
    private float shakeAmount;
    private long flashUntil;
    private int flashColor;
    private final List<Floater> floaters = new ArrayList<>();
    private final List<Ember> embers = new ArrayList<>();
    private boolean cursorHidden;
    private long swingAt;

    private record Floater(float x, float y, Text text, int color, long at) {
    }

    private static final class Ember {
        float x;
        float y;
        final float vx;
        final float vy;
        final long at;
        final int life;
        final int color;

        Ember(float x, float y, float vx, float vy, long at, int life, int color) {
            this.x = x;
            this.y = y;
            this.vx = vx;
            this.vy = vy;
            this.at = at;
            this.life = life;
            this.color = color;
        }
    }

    // Brick it up.
    @Nullable
    private ArcadeGames.Brick brick;
    private final ArcadeGames.Brick.Play brickPlay = new ArcadeGames.Brick.Play();
    private final List<Integer> drops = new ArrayList<>();
    private final List<Drop> fallen = new ArrayList<>();
    private final int[] filledAt = new int[ArcadeGames.Brick.HOLES];
    private int lastMissAt = -10_000;

    private static final class Drop {
        final int at;
        final float x;
        final int hole;
        final boolean fits;
        boolean landed;

        Drop(int at, float x, int hole, boolean fits) {
            this.at = at;
            this.x = x;
            this.hole = hole;
            this.fits = fits;
        }
    }

    // Squash.
    @Nullable
    private ArcadeGames.Squash squash;
    private final ArcadeGames.Squash.Play squashPlay = new ArcadeGames.Squash.Play();
    private final List<int[]> swings = new ArrayList<>();
    private final int[] squashedAt = new int[ArcadeGames.Squash.POPS];

    // Honeypot.
    @Nullable
    private ArcadeGames.Honeypot honeypot;
    private final int[] turns = new int[ArcadeGames.Honeypot.COLS * ArcadeGames.Honeypot.ROWS];
    private final long[] turnedAt = new long[turns.length];
    private int caughtAt = -1;

    private ArcadeFirewallScreen(@Nullable Screen parent, String game, long seed, String who, @Nullable String threat, int lockout) {
        super(Text.translatable("spytech.firewall.title"));
        this.parent = parent;
        this.game = game;
        this.seed = seed;
        this.who = who;
        this.threat = threat;
        this.lockout = lockout;
        switch (game) {
            case ArcadeGames.BRICK -> brick = new ArcadeGames.Brick(seed);
            case ArcadeGames.SQUASH -> squash = new ArcadeGames.Squash(seed);
            default -> honeypot = new ArcadeGames.Honeypot(seed);
        }
        java.util.Arrays.fill(filledAt, Integer.MAX_VALUE);
        java.util.Arrays.fill(squashedAt, -1);
    }

    /** A real fight, as the server dealt it. */
    public static ArcadeFirewallScreen live(JsonObject json) {
        return new ArcadeFirewallScreen(null, json.get("game").getAsString(), json.get("seed").getAsLong(),
                json.get("who").getAsString(), json.get("threat").getAsString(),
                json.has("lockout") ? json.get("lockout").getAsInt() : 60);
    }

    /** A game for practice, from the GhostNet app. Nothing rides on it. */
    public static ArcadeFirewallScreen practice(@Nullable Screen parent, @Nullable String game) {
        Random random = Random.create();
        String pick = game != null ? game : ArcadeGames.GAMES.get(random.nextInt(ArcadeGames.GAMES.size()));
        return new ArcadeFirewallScreen(parent, pick, random.nextLong(), "", null, 0);
    }

    @Override
    public boolean live() {
        return threat != null;
    }

    @Override
    protected void init() {
        textRenderer = PhoneFonts.ui(client.textRenderer);
        if (openedAt == 0) {
            openedAt = System.currentTimeMillis();
            sound(SoundEvents.BLOCK_NOTE_BLOCK_PLING.value(), 1.3f, 0.7f);
            sound(SoundEvents.ITEM_FIRECHARGE_USE, 1.4f, 0.35f);
        }
    }

    @Override
    public boolean shouldPause() {
        return false;
    }

    private int ms() {
        return (int) (System.currentTimeMillis() - openedAt);
    }

    /** The game clock: stops when the game ends. */
    private int clock() {
        return result != null ? endedAt : ms();
    }

    private int limit() {
        return ArcadeGames.limit(game, seed);
    }

    private int left() {
        return (width - PW) / 2;
    }

    private int top() {
        return (height - PH) / 2;
    }

    private int areaX() {
        return left() + 12;
    }

    private int areaY() {
        return top() + 36;
    }

    private boolean playing() {
        return result == null && ms() >= ArcadeGames.INTRO_MS;
    }

    // ---- Input --------------------------------------------------------------------------------

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_SPACE || keyCode == GLFW.GLFW_KEY_ENTER) {
            if (result != null && !live() && System.currentTimeMillis() - resultAt > 400) {
                client.setScreen(practice(parent, null));
                return true;
            }
            if (brick != null) {
                dropBrick();
            }
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button != 0) {
            return super.mouseClicked(mouseX, mouseY, button);
        }
        float ax = (float) (mouseX - areaX()) / 2;
        float ay = (float) (mouseY - areaY()) / 2;
        boolean inside = ax >= 0 && ay >= 0 && ax < AW && ay < AH;
        if (brick != null && inside) {
            dropBrick();
        } else if (squash != null && inside) {
            whack(ax, ay);
        } else if (honeypot != null && inside) {
            turnTile(ax, ay);
        }
        return true;
    }

    @Override
    public void close() {
        if (live() && result == null) {
            // Walking away from the fight is losing it.
            finish(false);
            return;
        }
        if (live() && System.currentTimeMillis() - resultAt < 500) {
            return;
        }
        client.setScreen(parent);
    }

    @Override
    public void removed() {
        showCursor();
        if (live() && !sent) {
            if (result == null) {
                result = false;
                endedAt = ms();
            }
            send();
        }
    }

    // ---- The end ------------------------------------------------------------------------------

    private void finish(boolean won) {
        if (result != null) {
            return;
        }
        result = won;
        endedAt = ms();
        resultAt = System.currentTimeMillis();
        stamp(won);
        if (live()) {
            send();
        }
    }

    private void stamp(boolean won) {
        String key = threat == null ? "practice" : threat;
        resultLine = won
                ? (threat == null ? Text.translatable("spytech.firewall.again")
                : threat.equals("intrusion") ? Text.translatable("spytech.firewall.won_line.intrusion", lockout)
                : Text.translatable("spytech.firewall.won_line." + key))
                : Text.translatable(threat == null ? "spytech.firewall.again" : "spytech.firewall.lost_line." + key);
        if (won) {
            sound(SoundEvents.ENTITY_PLAYER_LEVELUP, 1.5f, 0.7f);
            sound(SoundEvents.BLOCK_NOTE_BLOCK_CHIME.value(), 1.6f, 0.8f);
        } else {
            sound(SoundEvents.BLOCK_GLASS_BREAK, 0.7f, 0.8f);
            sound(SoundEvents.BLOCK_NOTE_BLOCK_BASS.value(), 0.5f, 1f);
            shake(4, 300);
        }
    }

    private void send() {
        sent = true;
        JsonObject answer = new JsonObject();
        if (brick != null) {
            JsonArray list = new JsonArray();
            drops.forEach(list::add);
            answer.add("drops", list);
        } else if (squash != null) {
            JsonArray list = new JsonArray();
            for (int[] swing : swings) {
                JsonArray pair = new JsonArray();
                pair.add(swing[0]);
                pair.add(swing[1]);
                list.add(pair);
            }
            answer.add("swings", list);
        } else {
            JsonArray list = new JsonArray();
            for (int t : turns) {
                list.add(t);
            }
            answer.add("turns", list);
            answer.addProperty("ms", caughtAt >= 0 ? caughtAt : endedAt);
        }
        boolean intrusion = "intrusion".equals(threat);
        SpyClient.request("firewall_answer", answer).whenComplete((json, error) -> client.execute(() -> {
            boolean won = error == null && json.get("won").getAsBoolean();
            serverSaid = won;
            if (won && intrusion) {
                SpyClient.markBlocked();
            }
            if (result != null && won != result) {
                // The server's replay disagrees: it decides.
                result = won;
                resultAt = System.currentTimeMillis();
                stamp(won);
            }
        }));
    }

    /** The server ended the fight on its own: the hacker gave up, or the phone never answered. */
    @Override
    public void serverEnded(boolean won, String reason) {
        serverSaid = won;
        sent = true;
        if (result == null) {
            result = won;
            endedAt = ms();
            resultAt = System.currentTimeMillis();
            stamp(won);
        }
        if (reason.equals("gone")) {
            resultLine = Text.translatable("spytech.firewall.gone");
        }
    }

    @Override
    public void tick() {
        if (live() && result != null && System.currentTimeMillis() - resultAt > RESULT_MS
                && (serverSaid != null || System.currentTimeMillis() - resultAt > 5_000)) {
            client.setScreen(parent);
        }
    }

    // ---- Drawing ------------------------------------------------------------------------------

    @Override
    public void renderBackground(DrawContext ctx, int mouseX, int mouseY, float delta) {
        ctx.fillGradient(0, 0, width, height, 0x90000000, 0xB0100808);
    }

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        try (var ignored = PhoneFonts.scope()) {
            renderInterface(ctx, mouseX, mouseY, delta);
        }
    }

    private void renderInterface(DrawContext ctx, int mouseX, int mouseY, float delta) {
        super.render(ctx, mouseX, mouseY, delta);
        int ms = ms();
        update(ms);
        int left = left();
        int top = top();
        Hud.panel(ctx, left, top, PW, PH);
        drawHeader(ctx, left, top, ms);
        drawFuse(ctx, left + 26, left + PW - 12, top + 26, ms);

        int ax = areaX();
        int ay = areaY();
        boolean danger = result == null && limit() - ms < 2_000 && ms > ArcadeGames.INTRO_MS;
        int frame = danger ? Hud.alpha(0xFFF0484A, 0.5f + 0.5f * (float) Math.sin(ms / 70.0)) : 0xFF0A0D11;
        if (PhoneAppearance.modern()) {
            ModernUi.round(ctx, ax - 3, ay - 3, AW * 2 + 6, AH * 2 + 6, 6, 0xFF10253F);
            ModernUi.stroke(ctx, ax - 3, ay - 3, AW * 2 + 6, AH * 2 + 6, 6, frame);
        } else {
            ctx.fill(ax - 2, ay - 2, ax + AW * 2 + 2, ay + AH * 2 + 2, frame);
            ctx.fill(ax - 1, ay - 1, ax + AW * 2 + 1, ay + AH * 2 + 1, 0xFF0A0D11);
        }

        ctx.getMatrices().push();
        float shake = System.currentTimeMillis() < shakeUntil ? shakeAmount : 0;
        ctx.getMatrices().translate(ax + (shake > 0 ? (fx.nextFloat() - 0.5f) * shake * 2 : 0),
                ay + (shake > 0 ? (fx.nextFloat() - 0.5f) * shake * 2 : 0), 0);
        ctx.getMatrices().scale(2, 2, 1);
        if (brick != null) {
            drawBrick(ctx, brick, clock());
        } else if (squash != null) {
            drawSquash(ctx, squash, clock(), (mouseX - ax) / 2f, (mouseY - ay) / 2f);
        } else if (honeypot != null) {
            drawHoneypot(ctx, honeypot, clock(), (mouseX - ax) / 2f, (mouseY - ay) / 2f);
        }
        drawEmbers(ctx);
        long now = System.currentTimeMillis();
        if (now < flashUntil) {
            float a = (flashUntil - now) / 200f;
            ctx.fill(0, 0, AW, AH, Hud.alpha(flashColor, MathHelper.clamp(a, 0, 1) * 0.45f));
        }
        ctx.getMatrices().pop();

        if (result == null || System.currentTimeMillis() - resultAt < 120) {
            drawFloaters(ctx, ax, ay);
        }
        if (squash != null) {
            drawMallet(ctx, mouseX, mouseY, ax, ay);
        } else {
            showCursor();
        }
        drawFooter(ctx, left, top, ms);
        if (ms < ArcadeGames.INTRO_MS) {
            drawIntro(ctx, ax, ay, ms);
        }
        if (result != null) {
            drawStamp(ctx, ax, ay);
        }
    }

    private void drawHeader(DrawContext ctx, int left, int top, int ms) {
        blit(ctx, 96, 0, 8, 10, left + 11, top + 8);
        ctx.drawText(textRenderer, Text.translatable("spytech.firewall.game." + game), left + 23, top + 9, Hud.TEXT, false);
        Text right = threat == null ? Text.translatable("spytech.firewall.practice")
                : who.isEmpty() ? Text.translatable("spytech.firewall.vs_unknown")
                : Text.translatable("spytech.firewall.vs", who);
        ctx.drawText(textRenderer, right, left + PW - 12 - textRenderer.getWidth(right), top + 9,
                threat == null ? Hud.MUTED : Hud.WARN, false);
    }

    /** The timer: a burning fuse that runs down to the lock. */
    private void drawFuse(DrawContext ctx, int x0, int x1, int y, int ms) {
        int clock = clock();
        float f = clock < ArcadeGames.INTRO_MS ? 1
                : 1 - MathHelper.clamp((clock - ArcadeGames.INTRO_MS) / (float) (limit() - ArcadeGames.INTRO_MS), 0, 1);
        int burn = x0 + Math.round(f * (x1 - x0));
        Hud.icon(ctx, "lock", x0 - 15, y - 4, f < 0.25f ? Hud.DANGER : Hud.MUTED);
        for (int x = x0; x < burn; x++) {
            int c = ((x - x0) / 2) % 2 == 0 ? 0xFFE2C48C : 0xFFB89660;
            ctx.fill(x, y, x + 1, y + 2, c);
            ctx.fill(x, y + 2, x + 1, y + 3, 0x50000000);
        }
        for (int x = burn; x < x1; x += 3) {
            ctx.fill(x, y + 1, x + 2, y + 2, 0xFF3E3834);
        }
        if (result == null && ms >= ArcadeGames.INTRO_MS) {
            int frame = (int) ((System.currentTimeMillis() / 70) % 3);
            blit(ctx, 32 + frame * 8, 48, 7, 7, burn - 3, y - 2);
            if (fx.nextInt(3) == 0) {
                ctx.fill(burn + fx.nextInt(7) - 3, y - 3 - fx.nextInt(3), burn + fx.nextInt(7) - 2, y - 2 - fx.nextInt(3), 0xFFFFD27A);
            }
        }
    }

    private void drawFooter(DrawContext ctx, int left, int top, int ms) {
        int y = top + PH - 20;
        ctx.drawText(textRenderer, Text.translatable("spytech.firewall.hint." + game), left + 12, y + 2, Hud.MUTED, false);
        int right = left + PW - 12;
        if (brick != null) {
            for (int i = ArcadeGames.Brick.BRICKS - 1; i >= 0; i--) {
                boolean spent = i >= brickPlay.bricksLeft();
                ctx.getMatrices().push();
                ctx.getMatrices().translate(right - (ArcadeGames.Brick.BRICKS - i) * 14, y + 1, 0);
                ctx.getMatrices().scale(2, 2, 1);
                blit(ctx, spent ? 72 : 64, 48, 6, 4, 0, 0);
                ctx.getMatrices().pop();
            }
        } else if (squash != null) {
            int score = Math.max(0, squashPlay.score);
            for (int i = ArcadeGames.Squash.NEED - 1; i >= 0; i--) {
                boolean got = i < score;
                int x = right - (ArcadeGames.Squash.NEED - i) * 10;
                blit(ctx, got ? 64 : 72, 56, 7, 6, x, y + 2);
            }
        } else if (honeypot != null) {
            int moves = 0;
            for (int t : turns) {
                moves += t;
            }
            Text label = Text.translatable("spytech.firewall.turns", moves);
            ctx.drawText(textRenderer, label, right - textRenderer.getWidth(label), y + 2, Hud.DIM, false);
        }
    }

    /** The game's name, big, then GO. */
    private void drawIntro(DrawContext ctx, int ax, int ay, int ms) {
        float fade = ms > ArcadeGames.INTRO_MS - 150 ? (ArcadeGames.INTRO_MS - ms) / 150f : 1;
        ctx.fill(ax, ay, ax + AW * 2, ay + AH * 2, Hud.alpha(0xD0080A0E, fade));
        int cx = ax + AW;
        int cy = ay + AH;
        boolean go = ms > 820;
        if (go && !saidGo) {
            saidGo = true;
            sound(SoundEvents.BLOCK_NOTE_BLOCK_BIT.value(), 2f, 0.8f);
        }
        Text big = go ? Text.translatable("spytech.firewall.go") : Text.translatable("spytech.firewall.shout." + game);
        float pop = go ? MathHelper.clamp((ms - 820) / 140f, 0, 1) : MathHelper.clamp(ms / 160f, 0, 1);
        float scale = 2 + 1.4f * (1 - pop) * (1 - pop);
        bigText(ctx, big, cx, cy - (go ? 6 : 12), scale, go ? Hud.OWNED : 0xFFFFC46A, Hud.alpha(0xFF000000, fade), fade, -3);
        if (!go) {
            Text sub = Text.translatable("spytech.firewall.intro." + game);
            float a = MathHelper.clamp((ms - 200) / 200f, 0, 1);
            ctx.drawCenteredTextWithShadow(textRenderer, sub, cx, cy + 10, Hud.alpha(Hud.TEXT, a));
        }
    }

    private void drawStamp(DrawContext ctx, int ax, int ay) {
        long since = System.currentTimeMillis() - resultAt;
        float in = MathHelper.clamp(since / 160f, 0, 1);
        ctx.fill(ax, ay, ax + AW * 2, ay + AH * 2, Hud.alpha(0xB0080A0E, in));
        boolean won = Boolean.TRUE.equals(result);
        String key = threat == null ? "practice" : threat;
        Text big = Text.translatable((won ? "spytech.firewall.won." : "spytech.firewall.lost.") + key);
        float pop = MathHelper.clamp(since / 180f, 0, 1);
        float scale = 2.2f + 1.8f * (1 - pop) * (1 - pop) * (1 - pop);
        bigText(ctx, big, ax + AW, ay + AH - 10, scale, won ? Hud.OWNED : Hud.DANGER, 0xFF000000, in, won ? -5 : 4);
        if (resultLine != null && since > 220) {
            float a = MathHelper.clamp((since - 220) / 200f, 0, 1);
            ctx.drawCenteredTextWithShadow(textRenderer, resultLine, ax + AW, ay + AH + 14, Hud.alpha(Hud.TEXT, a));
        }
    }

    /** Text drawn big and tilted, with a thick outline: a rubber stamp. */
    private void bigText(DrawContext ctx, Text text, int cx, int cy, float scale, int color, int outline, float alpha, float degrees) {
        if (alpha <= 0.02f) {
            return;
        }
        ctx.getMatrices().push();
        ctx.getMatrices().translate(cx, cy, 0);
        ctx.getMatrices().multiply(RotationAxis.POSITIVE_Z.rotationDegrees(degrees));
        ctx.getMatrices().scale(scale, scale, 1);
        int w = textRenderer.getWidth(text);
        int x = -w / 2;
        int y = -4;
        int o = Hud.alpha(outline, alpha);
        for (int dx = -1; dx <= 1; dx++) {
            for (int dy = -1; dy <= 1; dy++) {
                if (dx != 0 || dy != 0) {
                    ctx.drawText(textRenderer, text, x + dx, y + dy, o, false);
                }
            }
        }
        ctx.drawText(textRenderer, text, x, y + 1, Hud.alpha(darker(color), alpha), false);
        ctx.drawText(textRenderer, text, x, y, Hud.alpha(color, alpha), false);
        ctx.getMatrices().pop();
    }

    private static int darker(int argb) {
        int r = ((argb >> 16) & 255) * 6 / 10;
        int g = ((argb >> 8) & 255) * 6 / 10;
        int b = (argb & 255) * 6 / 10;
        return (argb & 0xFF000000) | (r << 16) | (g << 8) | b;
    }

    // ---- Brick it up --------------------------------------------------------------------------

    private static final int WALL_Y = 36;
    private static final int BRICK_Y = 14;
    private static final int FALL_MS = 200;

    private int holeX(ArcadeGames.Brick b, int i) {
        return Math.round((b.hole[i] - ArcadeGames.Brick.WIDTH[i] / 2) * AW);
    }

    private static int holeW(int i) {
        return Math.round(ArcadeGames.Brick.WIDTH[i] * AW);
    }

    private void dropBrick() {
        if (!playing() || brick == null) {
            return;
        }
        int ms = ms();
        int hole = brickPlay.filled;
        float x = brick.brickAt(hole, ms - brickPlay.swingFrom);
        Boolean fits = brick.drop(brickPlay, ms);
        if (fits == null) {
            return;
        }
        drops.add(ms);
        fallen.add(new Drop(ms, x, hole, fits));
        sound(SoundEvents.BLOCK_CHAIN_PLACE, 1.6f, 0.5f);
        if (fits) {
            filledAt[hole] = ms + FALL_MS;
        }
    }

    private void update(int ms) {
        if (result != null || ms < ArcadeGames.INTRO_MS) {
            return;
        }
        if (brick != null && brickPlay.over() && !fallen.isEmpty()) {
            if (ms > fallen.getLast().at + FALL_MS + 250 || ms > limit()) {
                finish(brickPlay.won);
            }
            return;
        }
        if (ms > limit()) {
            finish(false);
            return;
        }
        int secondsLeft = (limit() - ms) / 500;
        if (limit() - ms < 2_000 && secondsLeft != lastTick) {
            lastTick = secondsLeft;
            sound(SoundEvents.BLOCK_NOTE_BLOCK_HAT.value(), 1.8f, 0.6f);
        }
        if (squash != null) {
            if (squashPlay.score >= ArcadeGames.Squash.NEED) {
                finish(true);
            } else if (squashPlay.score + bugsLeft(squash, ms) < ArcadeGames.Squash.NEED) {
                finish(false);
            }
        }
    }

    private void drawBrick(DrawContext ctx, ArcadeGames.Brick b, int ms) {
        // Night sky with a slow drift of data.
        ctx.fill(0, 0, AW, AH, 0xFF0F141B);
        for (int y = 2; y < WALL_Y - 10; y += 6) {
            for (int x = 0; x < AW; x += 8) {
                int drift = (int) ((ms / 90 + y * 3) % 8);
                ctx.fill((x + drift + y) % AW, y, (x + drift + y) % AW + 1, y + 1, 0xFF1A2430);
            }
        }
        // The wall.
        for (int row = 0; row < 3; row++) {
            int y = WALL_Y + row * 8;
            for (int x = row % 2 == 0 ? 0 : -8; x < AW; x += 16) {
                blitClip(ctx, 0, 0, 16, 8, x, y, 0, 0, AW, AH);
            }
        }
        // Holes: dark, with eyes peering out of the one you're on.
        for (int i = 0; i < ArcadeGames.Brick.HOLES; i++) {
            int hx = holeX(b, i);
            int hw = holeW(i);
            if (ms >= filledAt[i]) {
                for (int x = hx; x < hx + hw; x += 16) {
                    blitClip(ctx, 16, 0, 16, 8, x, WALL_Y, hx, WALL_Y, hx + hw, WALL_Y + 8);
                }
                ctx.fill(hx + hw - 1, WALL_Y, hx + hw, WALL_Y + 8, 0xFF3A2622);
                continue;
            }
            ctx.fill(hx, WALL_Y, hx + hw, WALL_Y + 8, 0xFF07090C);
            ctx.fill(hx, WALL_Y, hx + hw, WALL_Y + 1, 0xFF000000);
            ctx.fill(hx, WALL_Y, hx + 1, WALL_Y + 8, 0xFF000000);
            boolean current = i == brickPlay.filled && result == null;
            if (current) {
                float pulse = 0.25f + 0.2f * (float) Math.sin(ms / 140.0);
                ctx.fill(hx + 1, WALL_Y + 1, hx + hw, WALL_Y + 8, Hud.alpha(0xFFFF2A18, pulse));
            }
            boolean blink = (ms + i * 700) % 2_600 < 140;
            int look = 0;
            int laugh = ms - lastMissAt < 500 && current ? (ms / 60) % 2 : 0;
            if (current && result == null && brickPlay.swingFrom <= ms) {
                float bx = b.brickAt(i, ms - brickPlay.swingFrom);
                look = bx < b.hole[i] - 0.02f ? -1 : bx > b.hole[i] + 0.02f ? 1 : 0;
            }
            tint(ctx, current ? 1 : 0.35f);
            blit(ctx, 32, blink ? 8 : 0, 12, 5, hx + hw / 2 - 6 + look, WALL_Y + 2 - laugh);
            tint(ctx, 1);
        }
        // Fire along the top, except over the holes.
        for (int fx0 = -2; fx0 < AW; fx0 += 6) {
            int cx = fx0 + 4;
            int frame = (int) ((ms / 90 + Math.floorMod(fx0 * 7, 4)) % 4);
            int height = 12;
            boolean skip = false;
            for (int i = 0; i < ArcadeGames.Brick.HOLES; i++) {
                int hx = holeX(b, i);
                if (cx >= hx - 1 && cx <= hx + holeW(i)) {
                    if (ms < filledAt[i]) {
                        skip = true;
                    } else {
                        height = Math.min(12, Math.round(12 * MathHelper.clamp((ms - filledAt[i]) / 260f, 0, 1)));
                    }
                }
            }
            if (skip || height <= 0) {
                continue;
            }
            blitClip(ctx, frame * 8, 16, 8, 12, fx0, WALL_Y - 12, 0, WALL_Y - height, AW, WALL_Y);
            if (fx.nextInt(90) == 0) {
                ember(cx, WALL_Y - 10);
            }
        }
        // The rail and the brick swinging on it.
        ctx.fill(2, 3, AW - 2, 5, 0xFF2C343E);
        ctx.fill(2, 3, AW - 2, 4, 0xFF46525E);
        for (int x = 6; x < AW - 4; x += 16) {
            ctx.fill(x, 3, x + 1, 4, 0xFF7A8794);
        }
        boolean swinging = result == null && brickPlay.filled < ArcadeGames.Brick.HOLES && !brickPlay.over();
        int hole = Math.min(brickPlay.filled, ArcadeGames.Brick.HOLES - 1);
        if (swinging) {
            int since = ms - brickPlay.swingFrom;
            float drop = 0;
            float x;
            if (since < 0) {
                // The next brick is on its way down the rail.
                float p = 1 + since / (float) ArcadeGames.Brick.DROP_MS;
                if (p < 0.45f) {
                    Drop last = fallen.isEmpty() ? null : fallen.getLast();
                    int lx = last == null ? AW / 2 : Math.round(last.x * AW);
                    ctx.fill(lx, 5, lx + 1, 7 - Math.round(p * 6), 0xFF8A96A2);
                    blit(ctx, 48, 0, 14, 7, lx - 7, 7 - Math.round(p * 10));
                    x = -1;
                } else {
                    drop = (1 - (p - 0.45f) / 0.55f) * -14;
                    x = b.brickAt(hole, 0);
                }
            } else {
                x = b.brickAt(hole, since);
            }
            if (x >= 0) {
                int w = holeW(hole);
                int cx = Math.round(x * AW);
                int y = BRICK_Y + Math.round(drop);
                if (drop == 0 && ms >= ArcadeGames.INTRO_MS) {
                    for (int gy = y + 10; gy < WALL_Y - 2; gy += 3) {
                        ctx.fill(cx, gy, cx + 1, gy + 1, 0x30FFFFFF);
                    }
                }
                ctx.fill(cx, 5, cx + 1, y - 6, 0xFF8A96A2);
                drawPlug(ctx, cx - w / 2, y, w);
                blit(ctx, 48, 0, 14, 7, cx - 7, y - 7);
            }
        }
        // Bricks in the air, landing, or tumbling off.
        for (Drop d : fallen) {
            int w = holeW(d.hole);
            int cx = Math.round(d.x * AW);
            int t = ms - d.at;
            if (d.fits && ms >= filledAt[d.hole]) {
                if (!d.landed) {
                    d.landed = true;
                    land(d, cx, w);
                }
                continue;
            }
            int target = d.fits ? WALL_Y : WALL_Y - 8;
            if (t < FALL_MS) {
                float p = t / (float) FALL_MS;
                drawPlug(ctx, cx - w / 2, BRICK_Y + Math.round((target - BRICK_Y) * p * p), w);
                continue;
            }
            if (!d.landed) {
                d.landed = true;
                land(d, cx, w);
            }
            if (!d.fits) {
                float q = MathHelper.clamp((t - FALL_MS) / 420f, 0, 1);
                if (q >= 1) {
                    continue;
                }
                int dir = d.x < b.hole[d.hole] ? -1 : 1;
                ctx.getMatrices().push();
                ctx.getMatrices().translate(cx + dir * q * 18, target + 4 + q * q * 30, 0);
                ctx.getMatrices().multiply(RotationAxis.POSITIVE_Z.rotationDegrees(dir * q * 110));
                tint(ctx, 1 - q * q);
                drawPlug(ctx, -w / 2, -4, w);
                tint(ctx, 1);
                ctx.getMatrices().pop();
            }
        }
    }

    private void land(Drop d, int cx, int w) {
        if (d.fits) {
            sound(SoundEvents.BLOCK_STONE_PLACE, 0.8f, 1f);
            sound(SoundEvents.ITEM_FIRECHARGE_USE, 1.2f, 0.4f);
            shake(2.5f, 140);
            for (int i = 0; i < 14; i++) {
                ember(cx - w / 2f + fx.nextFloat() * w, WALL_Y - 2);
            }
            floater(cx * 2, WALL_Y * 2 + 2, Text.translatable("spytech.firewall.sealed"), Hud.OWNED);
        } else {
            lastMissAt = d.at + FALL_MS;
            sound(SoundEvents.BLOCK_STONE_HIT, 0.6f, 1f);
            sound(SoundEvents.BLOCK_NOTE_BLOCK_BASS.value(), 0.6f, 0.7f);
            shake(3, 180);
            flash(0xFFF0484A, 200);
            floater(cx * 2, (WALL_Y - 8) * 2 - 24, Text.translatable("spytech.firewall.missed"), Hud.DANGER);
        }
        // Dust either side.
        for (int i = 0; i < 6; i++) {
            float side = i % 2 == 0 ? -1 : 1;
            embers.add(new Ember(cx + side * w / 2f, (d.fits ? WALL_Y : WALL_Y - 8) + 6, side * (0.01f + fx.nextFloat() * 0.02f),
                    -0.005f - fx.nextFloat() * 0.01f, System.currentTimeMillis(), 350, 0xFFCFC6B8));
        }
    }

    /** A block of bricks {@code w} wide and one row tall. */
    private void drawPlug(DrawContext ctx, int x, int y, int w) {
        for (int bx = x; bx < x + w; bx += 16) {
            blitClip(ctx, 16, 0, 16, 8, bx, y, x, y, x + w, y + 8);
        }
        ctx.fill(x + w - 1, y, x + w, y + 8, 0xFF3A2622);
    }

    // ---- Squash -------------------------------------------------------------------------------

    private static int portX(int port) {
        return 20 + (port % 3) * 36;
    }

    private static int portY(int port) {
        return 15 + (port / 3) * 19;
    }

    private int bugsLeft(ArcadeGames.Squash s, int ms) {
        int left = 0;
        for (int i = 0; i < s.pops.size(); i++) {
            ArcadeGames.Squash.Pop pop = s.pops.get(i);
            if (pop.bug() && !squashPlay.hit[i] && pop.at() + pop.ms() >= ms) {
                left++;
            }
        }
        return left;
    }

    private void whack(float ax, float ay) {
        swingAt = System.currentTimeMillis();
        if (!playing() || squash == null) {
            return;
        }
        int port = -1;
        for (int p = 0; p < ArcadeGames.Squash.PORTS; p++) {
            if (Math.abs(ax - portX(p)) <= 15 && ay >= portY(p) - 14 && ay <= portY(p) + 4) {
                port = p;
            }
        }
        if (port < 0) {
            return;
        }
        int ms = ms();
        swings.add(new int[]{ms, port});
        int hit = squash.swing(squashPlay, ms, port);
        int gx = portX(port) * 2;
        int gy = (portY(port) - 10) * 2;
        if (hit < 0) {
            sound(SoundEvents.BLOCK_NOTE_BLOCK_HAT.value(), 0.6f, 0.6f);
            sound(SoundEvents.BLOCK_WOOD_HIT, 1.2f, 0.6f);
            return;
        }
        squashedAt[hit] = ms;
        if (squash.pops.get(hit).bug()) {
            sound(SoundEvents.ENTITY_SLIME_SQUISH_SMALL, 0.9f + fx.nextFloat() * 0.3f, 1f);
            sound(SoundEvents.BLOCK_NOTE_BLOCK_PLING.value(), 1.2f + 0.1f * Math.max(0, squashPlay.score), 0.5f);
            shake(1.5f, 90);
            floater(gx, gy, Text.literal("+1"), Hud.OWNED);
        } else {
            sound(SoundEvents.BLOCK_NOTE_BLOCK_BASS.value(), 0.5f, 1f);
            sound(SoundEvents.ENTITY_ITEM_BREAK, 0.8f, 0.6f);
            shake(3.5f, 220);
            flash(0xFFF0484A, 200);
            floater(gx, gy, Text.translatable("spytech.firewall.your_file"), Hud.DANGER);
        }
    }

    private void drawSquash(DrawContext ctx, ArcadeGames.Squash s, int ms, float mx, float my) {
        // A steel panel with nine ports.
        ctx.fill(0, 0, AW, AH, 0xFF1C232B);
        for (int y = 0; y < AH; y += 2) {
            ctx.fill(0, y, AW, y + 1, 0xFF202831);
        }
        int[][] bolts = {{3, 3}, {AW - 5, 3}, {3, AH - 5}, {AW - 5, AH - 5}};
        for (int[] bolt : bolts) {
            ctx.fill(bolt[0], bolt[1], bolt[0] + 2, bolt[1] + 2, 0xFF3A4450);
            ctx.fill(bolt[0], bolt[1], bolt[0] + 1, bolt[1] + 1, 0xFF6A7682);
        }
        for (int port = 0; port < ArcadeGames.Squash.PORTS; port++) {
            int cx = portX(port);
            int cy = portY(port);
            boolean hover = Math.abs(mx - cx) <= 15 && my >= cy - 14 && my <= cy + 4 && result == null;
            // The back half of a round port: its rim, and the dark inside.
            drawPort(ctx, cx, cy, hover, true);
            // Whatever is popping out of it.
            for (int i = 0; i < s.pops.size(); i++) {
                ArcadeGames.Squash.Pop pop = s.pops.get(i);
                if (pop.port() != port) {
                    continue;
                }
                if (squashedAt[i] >= 0) {
                    int since = ms - squashedAt[i];
                    if (since < 650) {
                        tint(ctx, 1 - since / 650f);
                        if (pop.bug()) {
                            blit(ctx, 32, 32, 18, 10, cx - 9, cy - 6);
                        } else {
                            blit(ctx, 72, 32, 12, 14, cx - 6, cy - 11 + since / 60);
                        }
                        tint(ctx, 1);
                    }
                    continue;
                }
                if (ms < pop.at() || ms > pop.at() + pop.ms()) {
                    continue;
                }
                int t = ms - pop.at();
                int out = Math.min(t, pop.ms() - t);
                int rise = out < 90 ? Math.round(12 * (1 - out / 90f)) : 0;
                int bob = (t / 160) % 2;
                if (pop.bug()) {
                    int frame = (t / 110) % 2;
                    blitClip(ctx, frame * 16, 32, 16, 12, cx - 8, cy - 9 + rise - bob, 0, 0, AW, cy + 2);
                } else {
                    blitClip(ctx, 56, 32, 12, 14, cx - 6, cy - 11 + rise - bob, 0, 0, AW, cy + 2);
                }
            }
            // The front half, over the bottom of whatever is in the hole.
            drawPort(ctx, cx, cy, hover, false);
        }
    }

    /**
     * A round port in the panel, as an ellipse: a steel ring around a dark hole. Drawn in two
     * halves so things can pop out of it: the back first, the front lip after.
     */
    private static void drawPort(DrawContext ctx, int cx, int cy, boolean hover, boolean back) {
        float a = 14.5f;
        float b = 5.5f;
        for (int dy = -5; dy <= 5; dy++) {
            if (back ? dy > 0 : dy <= 0) {
                continue;
            }
            float outer = a * (float) Math.sqrt(Math.max(0, 1 - (dy / b) * (dy / b)));
            float inner = (a - 2.5f) * (float) Math.sqrt(Math.max(0, 1 - (dy / (b - 1.5f)) * (dy / (b - 1.5f))));
            int ow = Math.round(outer);
            int iw = Math.abs(dy) < b - 1.5f ? Math.round(inner) : 0;
            // Steel: light along the bottom lip, darker at the back.
            int ring = dy < -2 ? 0xFF2E3742 : dy < 0 ? 0xFF3C4752 : dy < 3 ? (hover ? 0xFF8A98A6 : 0xFF6A7784) : (hover ? 0xFF5E6B78 : 0xFF46525E);
            ctx.fill(cx - ow, cy + dy, cx + ow + 1, cy + dy + 1, ring);
            if (iw > 0) {
                int hole = dy < -1 ? 0xFF11161C : 0xFF05070A;
                ctx.fill(cx - iw, cy + dy, cx + iw + 1, cy + dy + 1, hole);
            }
        }
        if (!back) {
            ctx.fill(cx - 11, cy + 6, cx + 12, cy + 7, 0x50000000);
        }
    }

    /** The mallet follows the mouse over the ports, and swings when you click. */
    private void drawMallet(DrawContext ctx, int mouseX, int mouseY, int ax, int ay) {
        boolean inside = mouseX >= ax && mouseY >= ay && mouseX < ax + AW * 2 && mouseY < ay + AH * 2 && result == null;
        if (!inside) {
            showCursor();
            return;
        }
        hideCursor();
        long since = System.currentTimeMillis() - swingAt;
        float swing = since < 120 ? (float) Math.sin(since / 120.0 * Math.PI) : 0;
        ctx.getMatrices().push();
        ctx.getMatrices().translate(mouseX, mouseY, 200);
        ctx.getMatrices().scale(2, 2, 1);
        ctx.getMatrices().translate(7, 9, 0);
        ctx.getMatrices().multiply(RotationAxis.POSITIVE_Z.rotationDegrees(-swing * 50));
        ctx.getMatrices().translate(-7, -9, 0);
        blit(ctx, 0, 48, 16, 16, -5, -4);
        ctx.getMatrices().pop();
    }

    private void hideCursor() {
        if (!cursorHidden && client != null) {
            GLFW.glfwSetInputMode(client.getWindow().getHandle(), GLFW.GLFW_CURSOR, GLFW.GLFW_CURSOR_HIDDEN);
            cursorHidden = true;
        }
    }

    private void showCursor() {
        if (cursorHidden && client != null) {
            GLFW.glfwSetInputMode(client.getWindow().getHandle(), GLFW.GLFW_CURSOR, GLFW.GLFW_CURSOR_NORMAL);
            cursorHidden = false;
        }
    }

    // ---- Honeypot -----------------------------------------------------------------------------

    private static final int TILE = 13;
    private static final int GRID_X = (AW - ArcadeGames.Honeypot.COLS * TILE) / 2;
    private static final int GRID_Y = 11;

    private void turnTile(float ax, float ay) {
        if (!playing() || honeypot == null) {
            return;
        }
        int col = (int) Math.floor((ax - GRID_X) / TILE);
        int row = (int) Math.floor((ay - GRID_Y) / TILE);
        if (col < 0 || row < 0 || col >= ArcadeGames.Honeypot.COLS || row >= ArcadeGames.Honeypot.ROWS) {
            return;
        }
        int i = col + row * ArcadeGames.Honeypot.COLS;
        turns[i] = (turns[i] + 1) % 4;
        turnedAt[i] = System.currentTimeMillis();
        sound(SoundEvents.BLOCK_LEVER_CLICK, 1.5f + fx.nextFloat() * 0.2f, 0.5f);
        int[] tiles = honeypot.after(turns);
        if (honeypot.connected(tiles)) {
            caughtAt = ms();
            sound(SoundEvents.BLOCK_HONEY_BLOCK_PLACE, 1f, 1f);
            sound(SoundEvents.BLOCK_IRON_TRAPDOOR_CLOSE, 1.4f, 0.8f);
            shake(2, 150);
            finish(true);
        }
    }

    private void drawHoneypot(DrawContext ctx, ArcadeGames.Honeypot h, int ms, float mx, float my) {
        ctx.fill(0, 0, AW, AH, 0xFF12171E);
        for (int x = 0; x < AW; x += 4) {
            for (int y = (x / 4) % 2 * 2; y < AH; y += 4) {
                ctx.fill(x, y, x + 1, y + 1, 0xFF19202A);
            }
        }
        int[] tiles = h.after(turns);
        boolean[] lit = h.powered(tiles);
        boolean caught = caughtAt >= 0;
        // The hacker's plug, and the cable into the grid.
        int inY = GRID_Y + h.in * TILE + 6;
        ctx.fill(23, inY - 1, GRID_X, inY + 2, 0xFF8A1E14);
        ctx.fill(23, inY, GRID_X, inY + 1, pulse(0, inY, ms));
        int shiver = (ms / 70) % 2;
        blit(ctx, 0, 64, 20, 14, 4 + (caught ? 0 : shiver), inY - 7);
        // The honeypot, and its cable.
        int outY = GRID_Y + h.out * TILE + 6;
        int end = GRID_X + ArcadeGames.Honeypot.COLS * TILE;
        boolean endLit = lit[(ArcadeGames.Honeypot.COLS - 1) + h.out * ArcadeGames.Honeypot.COLS]
                && (tiles[(ArcadeGames.Honeypot.COLS - 1) + h.out * ArcadeGames.Honeypot.COLS] & ArcadeGames.Honeypot.E) != 0;
        ctx.fill(end - 1, outY - 1, end + 7, outY + 2, endLit ? 0xFF8A1E14 : 0xFF2E3640);
        ctx.fill(end - 1, outY, end + 7, outY + 1, endLit ? pulse(end, outY, ms) : 0xFF6A7682);
        int wobble = caught && ms - caughtAt < 400 ? Math.round((float) Math.sin((ms - caughtAt) / 30.0) * 2) : 0;
        blit(ctx, caught ? 48 : 32, 64, 16, 20, end + 5 + wobble, outY - 12);
        // The tiles.
        long now = System.currentTimeMillis();
        for (int i = 0; i < tiles.length; i++) {
            int col = i % ArcadeGames.Honeypot.COLS;
            int row = i / ArcadeGames.Honeypot.COLS;
            int tx = GRID_X + col * TILE;
            int ty = GRID_Y + row * TILE;
            boolean hover = result == null && mx >= tx && mx < tx + TILE && my >= ty && my < ty + TILE;
            ctx.fill(tx, ty, tx + 12, ty + 12, hover ? 0xFF28313C : 0xFF1E252E);
            ctx.fill(tx, ty, tx + 12, ty + 1, 0xFF34404C);
            ctx.fill(tx, ty, tx + 1, ty + 12, 0xFF2C3540);
            ctx.fill(tx, ty + 11, tx + 12, ty + 12, 0xFF10151A);
            ctx.fill(tx + 11, ty, tx + 12, ty + 12, 0xFF10151A);
            float p = MathHelper.clamp((now - turnedAt[i]) / 110f, 0, 1);
            float angle = -90 * (1 - p) * (1 - p);
            ctx.getMatrices().push();
            ctx.getMatrices().translate(tx + 6.5f, ty + 6.5f, 0);
            ctx.getMatrices().multiply(RotationAxis.POSITIVE_Z.rotationDegrees(angle));
            ctx.getMatrices().translate(-6.5f, -6.5f, 0);
            drawCable(ctx, tiles[i], lit[i], tx, ty, ms);
            ctx.getMatrices().pop();
            if (hover) {
                ctx.fill(tx, ty, tx + 12, ty + 1, 0x60FFFFFF);
                ctx.fill(tx, ty + 11, tx + 12, ty + 12, 0x60FFFFFF);
                ctx.fill(tx, ty, tx + 1, ty + 12, 0x60FFFFFF);
                ctx.fill(tx + 11, ty, tx + 12, ty + 12, 0x60FFFFFF);
            }
        }
    }

    /** One tile's cable, drawn at the origin of the current matrix. */
    private void drawCable(DrawContext ctx, int sides, boolean lit, int tx, int ty, int ms) {
        int edge = lit ? 0xFF8A1E14 : 0xFF2E3640;
        int core = lit ? 0xFFFF6A4D : 0xFF6A7682;
        // A little socket in the middle, and arms out to each side the cable leaves by.
        ctx.fill(4, 4, 9, 9, edge);
        if ((sides & ArcadeGames.Honeypot.N) != 0) {
            ctx.fill(5, 0, 8, 6, edge);
        }
        if ((sides & ArcadeGames.Honeypot.S) != 0) {
            ctx.fill(5, 6, 8, 12, edge);
        }
        if ((sides & ArcadeGames.Honeypot.E) != 0) {
            ctx.fill(6, 5, 12, 8, edge);
        }
        if ((sides & ArcadeGames.Honeypot.W) != 0) {
            ctx.fill(0, 5, 6, 8, edge);
        }
        for (int i = 0; i <= 6; i++) {
            if ((sides & ArcadeGames.Honeypot.N) != 0) {
                ctx.fill(6, i, 7, i + 1, lit ? pulse(tx + 6, ty + i, ms) : core);
            }
            if ((sides & ArcadeGames.Honeypot.S) != 0) {
                ctx.fill(6, 6 + i, 7, 7 + i, lit ? pulse(tx + 6, ty + 6 + i, ms) : core);
            }
            if ((sides & ArcadeGames.Honeypot.W) != 0) {
                ctx.fill(i, 6, i + 1, 7, lit ? pulse(tx + i, ty + 6, ms) : core);
            }
            if ((sides & ArcadeGames.Honeypot.E) != 0) {
                ctx.fill(6 + i, 6, 7 + i, 7, lit ? pulse(tx + 6 + i, ty + 6, ms) : core);
            }
        }
        ctx.fill(5, 5, 8, 8, lit ? 0xFFFFB070 : 0xFF4E5A66);
        ctx.fill(6, 6, 7, 7, lit ? 0xFFFFF0C0 : 0xFF8A96A2);
    }

    /** The hacker's signal: red, with bright pulses running along it. */
    private static int pulse(int x, int y, int ms) {
        return Math.floorMod(x + y - ms / 45, 7) == 0 ? 0xFFFFE0A0 : 0xFFFF6A4D;
    }

    // ---- Effects ------------------------------------------------------------------------------

    private void shake(float amount, int ms) {
        shakeAmount = amount;
        shakeUntil = System.currentTimeMillis() + ms;
    }

    private void flash(int color, int ms) {
        flashColor = color;
        flashUntil = System.currentTimeMillis() + ms;
    }

    private void floater(float guiX, float guiY, Text text, int color) {
        floaters.add(new Floater(guiX, guiY, text, color, System.currentTimeMillis()));
    }

    private void ember(float x, float y) {
        int color = fx.nextBoolean() ? 0xFFFFC46A : 0xFFFF7A3A;
        embers.add(new Ember(x, y, (fx.nextFloat() - 0.5f) * 0.012f, -0.02f - fx.nextFloat() * 0.02f,
                System.currentTimeMillis(), 400 + fx.nextInt(400), color));
    }

    private void drawEmbers(DrawContext ctx) {
        long now = System.currentTimeMillis();
        Iterator<Ember> it = embers.iterator();
        while (it.hasNext()) {
            Ember e = it.next();
            long age = now - e.at;
            if (age > e.life) {
                it.remove();
                continue;
            }
            float x = e.x + e.vx * age;
            float y = e.y + e.vy * age;
            int ix = Math.round(x);
            int iy = Math.round(y);
            if (ix >= 0 && iy >= 0 && ix < AW && iy < AH) {
                ctx.fill(ix, iy, ix + 1, iy + 1, Hud.alpha(e.color, 1 - age / (float) e.life));
            }
        }
    }

    private void drawFloaters(DrawContext ctx, int ax, int ay) {
        long now = System.currentTimeMillis();
        Iterator<Floater> it = floaters.iterator();
        while (it.hasNext()) {
            Floater f = it.next();
            long age = now - f.at();
            if (age > 750) {
                it.remove();
                continue;
            }
            float a = age < 500 ? 1 : 1 - (age - 500) / 250f;
            int rise = (int) Math.min(18, age / 30);
            ctx.getMatrices().push();
            ctx.getMatrices().translate(0, 0, 150);
            ctx.drawCenteredTextWithShadow(textRenderer, f.text(), ax + (int) f.x(), ay + (int) f.y() - rise, Hud.alpha(f.color(), a));
            ctx.getMatrices().pop();
        }
    }

    // ---- Sprites ------------------------------------------------------------------------------

    /** Fades the sprites drawn after it. Flushes first, so what came before keeps its own alpha. */
    private static void tint(DrawContext ctx, float alpha) {
        ctx.draw();
        RenderSystem.setShaderColor(1, 1, 1, MathHelper.clamp(alpha, 0, 1));
    }

    /** Draws a piece of the sprite sheet. Flushes fills first so the layers stay in order. */
    private static void blit(DrawContext ctx, int u, int v, int w, int h, int x, int y) {
        float[] color = RenderSystem.getShaderColor().clone();
        ctx.draw();
        RenderSystem.enableBlend();
        RenderSystem.setShaderColor(color[0], color[1], color[2], color[3]);
        ctx.drawTexture(SHEET, x, y, u, v, w, h, 128, 128);
    }

    /** Draws a piece of the sprite sheet, cut to a rectangle. */
    private static void blitClip(DrawContext ctx, int u, int v, int w, int h, int x, int y, int cx0, int cy0, int cx1, int cy1) {
        int x0 = Math.max(x, cx0);
        int y0 = Math.max(y, cy0);
        int x1 = Math.min(x + w, cx1);
        int y1 = Math.min(y + h, cy1);
        if (x1 <= x0 || y1 <= y0) {
            return;
        }
        blit(ctx, u + (x0 - x), v + (y0 - y), x1 - x0, y1 - y0, x0, y0);
    }

    private void sound(SoundEvent event, float pitch, float volume) {
        if (client != null) {
            client.getSoundManager().play(PositionedSoundInstance.master(event, pitch, volume));
        }
    }

    // ---- For the demo ---------------------------------------------------------------------------

    /** Moves the game clock to {@code ms} after it opened. */
    public void jumpTo(int ms) {
        openedAt = System.currentTimeMillis() - ms;
    }

    /** Plays the game perfectly for one move, as a player would. */
    public void demoMove() {
        int ms = ms();
        if (brick != null) {
            // Wait for the brick to swing over the hole, then drop it.
            int hole = brickPlay.filled;
            if (hole < ArcadeGames.Brick.HOLES && ms >= brickPlay.swingFrom
                    && Math.abs(brick.brickAt(hole, ms - brickPlay.swingFrom) - brick.hole[hole])
                    < ArcadeGames.Brick.WIDTH[hole] * 0.4f) {
                dropBrick();
            }
        } else if (squash != null) {
            for (int i = 0; i < squash.pops.size(); i++) {
                ArcadeGames.Squash.Pop pop = squash.pops.get(i);
                if (pop.bug() && !squashPlay.hit[i] && pop.up(ms) && ms - pop.at() > 150) {
                    whack(portX(pop.port()), portY(pop.port()) - 5);
                    return;
                }
            }
        }
    }

    @Nullable
    private int[] demoPlan;

    /** Where a player would have the mouse now: over the next bug, or the next tile to turn. GUI coordinates. */
    @Nullable
    public int[] demoAim() {
        int ms = ms();
        if (squash != null) {
            for (int i = 0; i < squash.pops.size(); i++) {
                ArcadeGames.Squash.Pop pop = squash.pops.get(i);
                if (pop.bug() && !squashPlay.hit[i] && ms <= pop.at() + pop.ms() && ms >= pop.at() - 250) {
                    return new int[]{areaX() + portX(pop.port()) * 2 + 4, areaY() + (portY(pop.port()) - 5) * 2};
                }
            }
            return null;
        }
        int i = demoNextTile();
        if (i >= 0) {
            return new int[]{areaX() + (GRID_X + (i % ArcadeGames.Honeypot.COLS) * TILE + 6) * 2,
                    areaY() + (GRID_Y + (i / ArcadeGames.Honeypot.COLS) * TILE + 6) * 2};
        }
        return null;
    }

    private int demoNextTile() {
        if (honeypot == null || result != null) {
            return -1;
        }
        if (demoPlan == null) {
            demoPlan = honeypot.solve();
        }
        for (int i = 0; i < turns.length; i++) {
            if (turns[i] != demoPlan[i]) {
                return i;
            }
        }
        return -1;
    }

    /** Turns the next Honeypot tile on the way to the solution. */
    public void demoTurnNext() {
        int i = demoNextTile();
        if (i >= 0) {
            turnTile(GRID_X + (i % ArcadeGames.Honeypot.COLS) * TILE + 6, GRID_Y + (i / ArcadeGames.Honeypot.COLS) * TILE + 6);
        }
    }

    public String game() {
        return game;
    }

    public long seed() {
        return seed;
    }
}
