package io.github.efkrdnz.spytech.client;

import io.github.efkrdnz.blockphone.client.screen.LandscapeGameScreen;
import io.github.efkrdnz.blockphone.client.screen.PhoneFonts;
import io.github.efkrdnz.blockphone.client.api.PhoneAppearance;
import io.github.efkrdnz.blockphone.client.screen.ModernUi;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import io.github.efkrdnz.spytech.firewall.FirewallGame;
import io.github.efkrdnz.spytech.firewall.FirewallGame.Filter;
import io.github.efkrdnz.spytech.firewall.FirewallGame.Sweep;
import io.github.efkrdnz.spytech.firewall.FirewallGame.Trace;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.random.Random;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

/**
 * Fighting back, at a terminal. Your phone drops into a green-on-black firewall console and
 * you defend it in one of three drills: filter packets against the ACL, cut the intruder's
 * route across the network, or close ports before their scanner sweeps over them.
 *
 * <p>Everything you do is kept with its time and sent to the server at the end; the server
 * replays it with the same rules ({@link FirewallGame}) and has the last word.
 */
public class FirewallScreen extends Screen implements FirewallFight {
    private static final int W = 300;
    private static final int H = 208;
    /** Width of one character cell: the console is monospaced. */
    private static final int CELL = 6;
    private static final int RESULT_MS = 1_900;

    private static final int BG = 0xFF04100A;
    private static final int GREEN = 0xFF6CFF8E;
    private static final int GREEN_DIM = 0xFF2F9150;
    private static final int GREEN_DARK = 0xFF14432A;
    private static final int AMBER = 0xFFFFB547;
    private static final int RED = 0xFFFF5A4E;
    private static final int BRIGHT = 0xFFE4FFE9;

    private final String game;
    private final long seed;
    private final String who;
    /** "intrusion", "overheat", or null for a drill. */
    @Nullable
    private final String threat;
    private final int lockout;
    @Nullable
    private final Screen parent;
    private long openedAt;
    private final Random fx = Random.create();

    @Nullable
    private Boolean result;
    private int endedAt;
    private long resultAt;
    private boolean sent;
    @Nullable
    private Boolean serverSaid;
    @Nullable
    private String resultLine;
    private int introLine = -1;

    private long glitchUntil;
    private long flashUntil;
    private int flashColor;
    /** The console's own log, newest last: shown by the games that have room for it. */
    private final List<LogLine> log = new ArrayList<>();

    private record LogLine(String text, int color, long at) {
    }

    // Packet filter.
    @Nullable
    private Filter filter;
    private Filter.Play filterPlay;
    private final List<int[]> verdicts = new ArrayList<>();
    private long pressedAt;
    private boolean pressedDrop;

    // Trace cut.
    @Nullable
    private Trace trace;
    private Trace.Play tracePlay;
    private final List<int[]> rules = new ArrayList<>();
    private int seenSteps;
    private int lastIntruder;
    private long hopAt;
    private final boolean[] heardCompile = new boolean[Trace.NODES];

    // Port scan.
    @Nullable
    private Sweep sweep;
    private Sweep.Play sweepPlay;
    private final List<int[]> closes = new ArrayList<>();
    private boolean[] announced = new boolean[0];
    private boolean[] reported = new boolean[0];
    private int lastSweepTick;

    private FirewallScreen(@Nullable Screen parent, String game, long seed, String who, @Nullable String threat, int lockout) {
        super(Text.translatable("spytech.firewall.title"));
        this.parent = parent;
        this.game = game;
        this.seed = seed;
        this.who = who;
        this.threat = threat;
        this.lockout = lockout;
        switch (game) {
            case FirewallGame.FILTER -> {
                filter = new Filter(seed);
                filterPlay = new Filter.Play();
            }
            case FirewallGame.TRACE -> {
                trace = new Trace(seed);
                tracePlay = trace.newPlay();
                lastIntruder = trace.start;
            }
            default -> {
                sweep = new Sweep(seed);
                sweepPlay = sweep.newPlay();
                announced = new boolean[sweep.opens.size()];
                reported = new boolean[sweep.opens.size()];
            }
        }
    }

    /** A real fight, as the server dealt it. */
    public static FirewallScreen live(JsonObject json) {
        return new FirewallScreen(null, json.get("game").getAsString(), json.get("seed").getAsLong(),
                json.get("who").getAsString(), json.get("threat").getAsString(),
                json.has("lockout") ? json.get("lockout").getAsInt() : 60);
    }

    static Screen phonePractice(GhostNetScreen parent) {
        return new LandscapeGameScreen(parent, practice(parent, null), W, H);
    }

    /** A drill, from the GhostNet app. Nothing rides on it. */
    public static FirewallScreen practice(@Nullable Screen parent, @Nullable String game) {
        Random random = Random.create();
        String pick = game != null ? game : FirewallGame.GAMES.get(random.nextInt(FirewallGame.GAMES.size()));
        return new FirewallScreen(parent, pick, random.nextLong(), "", null, 0);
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
            sound(SoundEvents.BLOCK_BEACON_ACTIVATE, 2f, 0.4f);
        }
    }

    @Override
    public boolean shouldPause() {
        return false;
    }

    private int ms() {
        return (int) (System.currentTimeMillis() - openedAt);
    }

    private int clock() {
        return result != null ? endedAt : ms();
    }

    private int limit() {
        return FirewallGame.limit(game, seed);
    }

    private int left() {
        return (width - W) / 2;
    }

    private int top() {
        return (height - H) / 2;
    }

    /** The screen inside the bezel. */
    private int sx() {
        return left() + 5;
    }

    private int sy() {
        return top() + 16;
    }

    private int sw() {
        return W - 10;
    }

    private int sh() {
        return H - 21;
    }

    /** Where the game draws: below the status line, above the footer. */
    private int cx() {
        return sx() + 7;
    }

    private int cy() {
        return sy() + 19;
    }

    private int cw() {
        return sw() - 14;
    }

    private int ch() {
        return sh() - 19 - 16;
    }

    private boolean playing() {
        return result == null && ms() >= FirewallGame.INTRO_MS;
    }

    // ---- Input --------------------------------------------------------------------------------

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (result != null && !live() && (keyCode == GLFW.GLFW_KEY_SPACE || keyCode == GLFW.GLFW_KEY_ENTER)
                && System.currentTimeMillis() - resultAt > 400) {
            client.setScreen(parent instanceof GhostNetScreen ghost ? phonePractice(ghost) : practice(parent, null));
            return true;
        }
        if (filter != null) {
            if (keyCode == GLFW.GLFW_KEY_A || keyCode == GLFW.GLFW_KEY_LEFT) {
                verdict(false);
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_D || keyCode == GLFW.GLFW_KEY_RIGHT) {
                verdict(true);
                return true;
            }
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button != 0) {
            return super.mouseClicked(mouseX, mouseY, button);
        }
        if (filter != null) {
            if (overButton(mouseX, mouseY, false)) {
                verdict(false);
            } else if (overButton(mouseX, mouseY, true)) {
                verdict(true);
            }
        } else if (trace != null) {
            int n = nodeAt(mouseX, mouseY);
            if (n >= 0) {
                placeRule(n);
            }
        } else if (sweep != null) {
            int p = portAt(mouseX, mouseY);
            if (p >= 0) {
                closePort(p);
            }
        }
        return true;
    }

    @Override
    public void close() {
        if (live() && result == null) {
            // Pulling the plug on your own defence is losing.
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

    private String key() {
        return threat == null ? "practice" : threat;
    }

    private void stamp(boolean won) {
        resultLine = (won && "intrusion".equals(threat))
                ? Text.translatable("spytech.firewall.won_line.intrusion", lockout).getString()
                : Text.translatable((won ? "spytech.firewall.won_line." : "spytech.firewall.lost_line.") + key()).getString();
        if (won) {
            sound(SoundEvents.BLOCK_NOTE_BLOCK_BIT.value(), 1.0f, 0.8f);
            sound(SoundEvents.BLOCK_NOTE_BLOCK_BIT.value(), 1.5f, 0.6f);
            sound(SoundEvents.BLOCK_NOTE_BLOCK_CHIME.value(), 2.0f, 0.7f);
        } else {
            sound(SoundEvents.BLOCK_NOTE_BLOCK_DIDGERIDOO.value(), 0.6f, 1f);
            sound(SoundEvents.BLOCK_NOTE_BLOCK_BASS.value(), 0.5f, 1f);
            glitch(600);
        }
    }

    private void send() {
        sent = true;
        JsonObject answer = new JsonObject();
        String name = filter != null ? "verdicts" : trace != null ? "rules" : "closes";
        List<int[]> moves = filter != null ? verdicts : trace != null ? rules : closes;
        JsonArray list = new JsonArray();
        for (int[] move : moves) {
            JsonArray pair = new JsonArray();
            pair.add(move[0]);
            pair.add(move[1]);
            list.add(pair);
        }
        answer.add(name, list);
        boolean intrusion = "intrusion".equals(threat);
        SpyClient.request("firewall_answer", answer).whenComplete((json, error) -> client.execute(() -> {
            boolean won = error == null && json.get("won").getAsBoolean();
            serverSaid = won;
            if (won && intrusion) {
                SpyClient.markBlocked();
            }
            if (result != null && won != result) {
                result = won;
                resultAt = System.currentTimeMillis();
                stamp(won);
            }
        }));
    }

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
            resultLine = Text.translatable("spytech.firewall.gone").getString();
        }
    }

    @Override
    public void tick() {
        // Keep the result and restart controls visible before returning to the originating app.
        if (!live() && parent instanceof GhostNetScreen && result != null
                && System.currentTimeMillis() - resultAt > 5_000) {
            close();
            return;
        }
        if (live() && result != null && System.currentTimeMillis() - resultAt > RESULT_MS
                && (serverSaid != null || System.currentTimeMillis() - resultAt > 5_000)) {
            client.setScreen(parent);
        }
    }

    private void update(int ms) {
        if (result != null || ms < FirewallGame.INTRO_MS) {
            return;
        }
        if (filter != null) {
            int before = filterPlay.index;
            int mistakes = filterPlay.mistakes;
            filter.expire(filterPlay, ms);
            for (int i = before; i < filterPlay.index; i++) {
                // Nobody decided in time: it went straight through.
                logPacket(i);
            }
            if (filterPlay.mistakes > mistakes) {
                hurt();
            }
            if (filterPlay.over()) {
                finish(filterPlay.won);
            }
        } else if (trace != null) {
            trace.advance(tracePlay, ms);
            for (int n = 0; n < Trace.NODES; n++) {
                if (!heardCompile[n] && (tracePlay.blocked[n] || tracePlay.burned[n])) {
                    heardCompile[n] = true;
                    if (tracePlay.blocked[n]) {
                        sound(SoundEvents.BLOCK_IRON_TRAPDOOR_CLOSE, 1.6f, 0.6f);
                    } else {
                        sound(SoundEvents.BLOCK_FIRE_EXTINGUISH, 1.8f, 0.4f);
                    }
                }
            }
            if (tracePlay.steps != seenSteps) {
                seenSteps = tracePlay.steps;
                hopAt = System.currentTimeMillis();
                sound(SoundEvents.BLOCK_NOTE_BLOCK_BASEDRUM.value(), 0.7f, 0.7f);
                sound(SoundEvents.BLOCK_NOTE_BLOCK_BIT.value(), 0.6f, 0.25f);
            }
            if (tracePlay.over()) {
                finish(tracePlay.won);
            }
            if (tracePlay.intruder != lastIntruder && System.currentTimeMillis() - hopAt > 220) {
                lastIntruder = tracePlay.intruder;
            }
        } else if (sweep != null) {
            for (int i = 0; i < sweep.opens.size(); i++) {
                Sweep.Open open = sweep.opens.get(i);
                if (!announced[i] && ms >= open.at()) {
                    announced[i] = true;
                    log(Text.translatable("spytech.firewall.sweep.up", sweep.number[open.port()]).getString(), AMBER);
                    sound(SoundEvents.BLOCK_NOTE_BLOCK_PLING.value(), 1.7f, 0.5f);
                }
                if (!reported[i] && sweep.exploited(sweepPlay, i, ms)) {
                    reported[i] = true;
                    log(Text.translatable("spytech.firewall.sweep.exploited", sweep.number[open.port()]).getString(), RED);
                    hurt();
                }
            }
            int pass = (int) (sweep.sweepAt(ms) / 90);
            if (pass != lastSweepTick) {
                lastSweepTick = pass;
                sound(SoundEvents.BLOCK_NOTE_BLOCK_HAT.value(), 2f, 0.15f);
            }
            if (sweep.breaches(sweepPlay, ms) >= Sweep.LIVES) {
                finish(false);
            } else if (ms >= Sweep.LIMIT_MS) {
                finish(true);
            }
        }
    }

    // ---- Drawing ------------------------------------------------------------------------------

    @Override
    public void renderBackground(DrawContext ctx, int mouseX, int mouseY, float delta) {
        ctx.fillGradient(0, 0, width, height, 0xA0000000, 0xC0000804);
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
        drawBezel(ctx, ms);

        long now = System.currentTimeMillis();
        boolean glitching = now < glitchUntil;
        ctx.getMatrices().push();
        if (glitching && fx.nextInt(3) > 0) {
            ctx.getMatrices().translate(fx.nextInt(7) - 3, 0, 0);
        }
        drawStatus(ctx, ms);
        if (ms < FirewallGame.INTRO_MS) {
            drawBoot(ctx, ms);
        } else if (filter != null) {
            drawFilter(ctx, clock(), mouseX, mouseY);
        } else if (trace != null) {
            drawTrace(ctx, clock(), mouseX, mouseY);
        } else if (sweep != null) {
            drawSweep(ctx, clock(), mouseX, mouseY);
        }
        drawFooter(ctx, ms, mouseX, mouseY);
        ctx.getMatrices().pop();

        if (result != null) {
            drawResult(ctx);
        }
        drawGlass(ctx, glitching);
    }

    private void drawBezel(DrawContext ctx, int ms) {
        int x = left();
        int y = top();
        boolean sky = PhoneAppearance.modern();
        if (sky) {
            ModernUi.round(ctx, x - 1, y - 1, W + 2, H + 2, 8, 0xFF10253F);
            ModernUi.stroke(ctx, x - 1, y - 1, W + 2, H + 2, 8, 0xFF5388B9);
        } else {
            ctx.fill(x - 1, y - 1, x + W + 1, y + H + 1, 0xFF000000);
            ctx.fill(x, y, x + W, y + H, 0xFF14181C);
            ctx.fill(x, y, x + W, y + 1, 0xFF2E353C);
            ctx.fill(x, y + H - 1, x + W, y + H, 0xFF0A0C0E);
        }
        // The title strip.
        String title = "fw@phone:~$ ./defend --" + game;
        mono(ctx, title, x + 6, y + 4, sky ? 0xFF89E5FD : 0xFF8FA39A);
        String right;
        int color;
        if (threat == null) {
            right = Text.translatable("spytech.firewall.drill").getString();
            color = 0xFF8FA39A;
        } else {
            right = Text.translatable(threat.equals("overheat") ? "spytech.firewall.tag_overheat" : "spytech.firewall.tag_intrusion",
                    who.isEmpty() ? "???" : who).getString();
            color = (ms / 450) % 2 == 0 ? RED : 0xFF9A3A34;
        }
        mono(ctx, right, x + W - 6 - right.length() * CELL, y + 4, color);
        // The glass.
        int sx = sx();
        int sy = sy();
        ctx.fill(sx - 1, sy - 1, sx + sw() + 1, sy + sh() + 1, 0xFF000000);
        ctx.fill(sx, sy, sx + sw(), sy + sh(), sky ? 0xFF061426 : BG);
        ctx.fillGradient(sx, sy, sx + sw(), sy + 30, 0x1830FF70, 0x0030FF70);
    }

    /** Scanlines and a dark edge over everything on the glass: an old CRT. */
    private void drawGlass(DrawContext ctx, boolean glitching) {
        ctx.draw();
        ctx.getMatrices().push();
        ctx.getMatrices().translate(0, 0, 300);
        int sx = sx();
        int sy = sy();
        if (PhoneAppearance.modern()) {
            ModernUi.stroke(ctx, sx - 1, sy - 1, sw() + 2, sh() + 2, 3, 0xFF2A496E);
        } else {
            for (int y = sy; y < sy + sh(); y += 2) {
                ctx.fill(sx, y, sx + sw(), y + 1, 0x22000000);
            }
        }
        ctx.fill(sx, sy, sx + 2, sy + sh(), 0x30000000);
        ctx.fill(sx + sw() - 2, sy, sx + sw(), sy + sh(), 0x30000000);
        long now = System.currentTimeMillis();
        if (glitching) {
            for (int i = 0; i < 5; i++) {
                int y = sy + fx.nextInt(sh() - 4);
                int h = 1 + fx.nextInt(4);
                int x0 = sx + fx.nextInt(sw() / 2);
                ctx.fill(x0, y, x0 + 20 + fx.nextInt(sw() / 2), y + h, fx.nextBoolean() ? 0x60FF3A30 : 0x5030FF70);
            }
        }
        if (now < flashUntil) {
            ctx.fill(sx, sy, sx + sw(), sy + sh(), Hud.alpha(flashColor, (flashUntil - now) / 250f * 0.35f));
        }
        ctx.getMatrices().pop();
    }

    /** Time left, and how much damage you can still take. */
    private void drawStatus(DrawContext ctx, int ms) {
        int x = sx() + 7;
        int y = sy() + 5;
        int clock = clock();
        int left = Math.max(0, limit() - Math.max(clock, FirewallGame.INTRO_MS));
        if (trace != null) {
            // The trace has no clock: it's over when they reach you.
            int hops = trace.distances(trace.core, tracePlay.blocked)[tracePlay.intruder];
            String text = hops < 0 ? Text.translatable("spytech.firewall.trace.cut").getString()
                    : Text.translatable("spytech.firewall.trace.hops", hops).getString();
            mono(ctx, text, x, y, hops < 0 ? GREEN : hops <= 2 ? ((ms / 200) % 2 == 0 ? RED : AMBER) : GREEN);
        } else {
            String t = String.format("T-%04.1f", left / 1000f);
            boolean low = left < 3_000 && result == null && ms > FirewallGame.INTRO_MS;
            mono(ctx, t, x, y, low ? ((ms / 200) % 2 == 0 ? RED : AMBER) : GREEN);
            int bx = x + 8 * CELL;
            int segments = 24;
            float f = left / (float) (limit() - FirewallGame.INTRO_MS);
            for (int i = 0; i < segments; i++) {
                boolean on = i < Math.ceil(f * segments);
                ctx.fill(bx + i * 4, y + 1, bx + i * 4 + 3, y + 7, on ? (low ? RED : GREEN_DIM) : GREEN_DARK);
            }
        }
        // Integrity, or rules left, on the right.
        int rx = sx() + sw() - 7;
        int boxes;
        int full;
        String label;
        if (filter != null) {
            boxes = Filter.LIVES;
            full = Filter.LIVES - filterPlay.mistakes;
            label = Text.translatable("spytech.firewall.integrity").getString();
        } else if (trace != null) {
            boxes = Trace.RULES;
            full = tracePlay.rulesLeft;
            label = Text.translatable("spytech.firewall.rules").getString();
        } else {
            boxes = Sweep.LIVES;
            full = Sweep.LIVES - (sweep == null ? 0 : sweep.breaches(sweepPlay, clock));
            label = Text.translatable("spytech.firewall.integrity").getString();
        }
        for (int i = 0; i < boxes; i++) {
            int bx = rx - (boxes - i) * 8;
            boolean on = i < full;
            ctx.fill(bx, y, bx + 6, y + 8, on ? (trace != null ? AMBER : GREEN) : 0xFF3A1412);
            if (!on) {
                ctx.fill(bx + 1, y + 1, bx + 5, y + 7, 0xFF1A0808);
            }
        }
        mono(ctx, label, rx - boxes * 8 - 4 - label.length() * CELL, y, GREEN_DIM);
        ctx.fill(sx() + 4, sy() + 15, sx() + sw() - 4, sy() + 16, GREEN_DARK);
    }

    /** The console booting: the briefing types itself out. */
    private void drawBoot(DrawContext ctx, int ms) {
        List<String> lines = new ArrayList<>();
        lines.add("> fw --engage --link held");
        lines.add(threat == null ? "  " + Text.translatable("spytech.firewall.boot.drill").getString()
                : threat.equals("overheat") ? "  " + Text.translatable("spytech.firewall.boot.overheat").getString()
                : "  " + Text.translatable("spytech.firewall.boot.intrusion", who.isEmpty() ? "???" : who).getString());
        for (int i = 1; i <= 3; i++) {
            lines.add((i == 1 ? "> " : "  ") + Text.translatable("spytech.firewall.boot." + game + "." + i).getString());
        }
        int t = 0;
        int y = cy() + 4;
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i);
            int start = t;
            int shown = MathHelper.clamp((ms - start) / 11, 0, line.length());
            if (ms >= start) {
                if (i > introLine) {
                    introLine = i;
                    sound(SoundEvents.BLOCK_NOTE_BLOCK_HAT.value(), 1.9f, 0.3f);
                }
                int color = i == 1 && threat != null ? RED : i == 0 ? GREEN : i >= 3 ? BRIGHT : GREEN_DIM;
                mono(ctx, line.substring(0, shown), cx(), y, color);
                if (shown < line.length() || i == lines.size() - 1) {
                    cursor(ctx, cx() + shown * CELL, y, ms);
                }
            }
            t += line.length() * 11 + 90;
            y += 12;
        }
        if (ms > FirewallGame.INTRO_MS - 300) {
            mono(ctx, "  " + Text.translatable("spytech.firewall.boot.go").getString(), cx(), y + 6, (ms / 80) % 2 == 0 ? GREEN : BRIGHT);
        }
    }

    private void cursor(DrawContext ctx, int x, int y, int ms) {
        if ((ms / 300) % 2 == 0) {
            ctx.fill(x + 1, y - 1, x + CELL, y + 8, GREEN);
        }
    }

    private void drawFooter(DrawContext ctx, int ms, int mouseX, int mouseY) {
        int y = sy() + sh() - 12;
        ctx.fill(sx() + 4, y - 4, sx() + sw() - 4, y - 3, GREEN_DARK);
        if (filter != null && ms >= FirewallGame.INTRO_MS) {
            button(ctx, mouseX, mouseY, false);
            button(ctx, mouseX, mouseY, true);
            String hint = Text.translatable("spytech.firewall.hint.filter").getString();
            mono(ctx, hint, sx() + sw() - 7 - hint.length() * CELL, y, GREEN_DIM);
            return;
        }
        String hint = Text.translatable("spytech.firewall.hint." + game).getString();
        mono(ctx, "$ " + hint, cx(), y, GREEN_DIM);
    }

    private void drawResult(DrawContext ctx) {
        long since = System.currentTimeMillis() - resultAt;
        boolean won = Boolean.TRUE.equals(result);
        ctx.getMatrices().push();
        ctx.getMatrices().translate(0, 0, 200);
        ctx.fill(sx(), sy(), sx() + sw(), sy() + sh(), Hud.alpha(0xE0020604, MathHelper.clamp(since / 150f, 0, 1)));
        String big = Text.translatable((won ? "spytech.firewall.won." : "spytech.firewall.lost.") + key()).getString();
        int color = won ? GREEN : RED;
        // The big line types out, then a box closes round it.
        int shown = MathHelper.clamp((int) (since / 35), 0, big.length());
        int bw = big.length() * CELL * 2 + 24;
        int bx = sx() + (sw() - bw) / 2;
        int by = sy() + sh() / 2 - 26;
        if (shown >= big.length()) {
            int c = won ? GREEN_DIM : 0xFF8A2A24;
            ctx.fill(bx, by, bx + bw, by + 1, c);
            ctx.fill(bx, by + 35, bx + bw, by + 36, c);
            ctx.fill(bx, by, bx + 1, by + 36, c);
            ctx.fill(bx + bw - 1, by, bx + bw, by + 36, c);
        }
        ctx.getMatrices().push();
        ctx.getMatrices().translate(bx + 12, by + 10, 0);
        ctx.getMatrices().scale(2, 2, 1);
        int jitter = !won && since < 500 && fx.nextInt(3) == 0 ? fx.nextInt(3) - 1 : 0;
        mono(ctx, big.substring(0, shown), jitter, 0, color);
        ctx.getMatrices().pop();
        if (resultLine != null && since > big.length() * 35L + 100) {
            mono(ctx, resultLine, sx() + (sw() - resultLine.length() * CELL) / 2, by + 46, won ? GREEN_DIM : AMBER);
        }
        ctx.getMatrices().pop();
    }

    // ---- Packet filter ------------------------------------------------------------------------

    private void verdict(boolean drop) {
        if (!playing() || filter == null) {
            return;
        }
        int ms = ms();
        pressedAt = System.currentTimeMillis();
        pressedDrop = drop;
        // Anything whose time ran out has already gone through.
        int before = filterPlay.index;
        if (filter.expire(filterPlay, ms) > 0) {
            for (int i = before; i < filterPlay.index; i++) {
                logPacket(i);
            }
            hurt();
        }
        Boolean right = filter.decide(filterPlay, ms, drop);
        if (right == null) {
            return;
        }
        verdicts.add(new int[]{ms, drop ? 1 : 0});
        logPacket(filterPlay.index - 1);
        if (right) {
            sound(drop ? SoundEvents.BLOCK_PISTON_CONTRACT : SoundEvents.BLOCK_NOTE_BLOCK_HAT.value(), drop ? 1.8f : 1.6f, 0.4f);
            if (drop) {
                sound(SoundEvents.BLOCK_NOTE_BLOCK_BIT.value(), 1.4f, 0.4f);
            }
        } else {
            hurt();
        }
        if (filterPlay.over()) {
            finish(filterPlay.won);
        }
    }

    private void logPacket(int i) {
        Filter.Packet p = filter.packets.get(i);
        boolean drop = filterPlay.verdict[i] == 1;
        boolean right = filterPlay.right[i];
        String what = drop ? "DROP " : "PASS ";
        String text = (right ? " " : "!") + what + p.src();
        log(text, right ? (drop ? AMBER : GREEN_DIM) : RED);
        if (!right) {
            log(Text.translatable(drop ? "spytech.firewall.filter.dropped_good" : "spytech.firewall.filter.passed_bad").getString(), RED);
        }
    }

    private String ruleText(String rule) {
        return switch (rule) {
            case Filter.SRC -> "DROP src " + filter.badNet + ".*.*";
            case Filter.PORT -> "DROP dport " + filter.badPort;
            default -> "DROP data ~ \"" + filter.badData + "\"";
        };
    }

    private void drawFilter(DrawContext ctx, int ms, int mouseX, int mouseY) {
        int x = cx();
        int y = cy();
        mono(ctx, "ACL", x, y, AMBER);
        for (int i = 0; i < filter.rules.size(); i++) {
            mono(ctx, (i + 1) + " " + ruleText(filter.rules.get(i)), x + 5 * CELL, y + i * 10, AMBER);
        }
        dashed(ctx, x, y + 22, cw(), GREEN_DARK);

        // The packet at the gate.
        int px = x;
        int py = y + 29;
        int pw = 22 * CELL;
        boolean waiting = filterPlay.over() || ms < filterPlay.at;
        String head = Text.translatable("spytech.firewall.filter.inspect", Math.min(filterPlay.index + 1, Filter.PACKETS), Filter.PACKETS).getString();
        mono(ctx, head, px, py, GREEN_DIM);
        int boxY = py + 11;
        box(ctx, px, boxY, pw, 38, GREEN_DARK);
        if (!waiting) {
            Filter.Packet p = filter.packets.get(filterPlay.index);
            int age = ms - filterPlay.at;
            String[] fields = {"SRC   " + p.src(), "DPORT " + p.port(), "DATA  " + p.data()};
            int chars = age / 7;
            for (int i = 0; i < fields.length; i++) {
                String f = fields[i];
                int n = MathHelper.clamp(chars - i * 8, 0, f.length());
                mono(ctx, f.substring(0, Math.min(6, n)), px + 4, boxY + 4 + i * 11, GREEN_DIM);
                if (n > 6) {
                    mono(ctx, f.substring(6, n), px + 4 + 6 * CELL, boxY + 4 + i * 11, BRIGHT);
                }
            }
            // How long it waits.
            float f = 1 - MathHelper.clamp(age / (float) Filter.window(filterPlay.index), 0, 1);
            int barW = Math.round(f * pw);
            int color = f > 0.5f ? GREEN_DIM : f > 0.25f ? AMBER : RED;
            ctx.fill(px, boxY + 41, px + pw, boxY + 44, GREEN_DARK);
            ctx.fill(px, boxY + 41, px + barW, boxY + 44, color);
            drawPayload(ctx, p, px, boxY + 52, age);
        } else {
            mono(ctx, "...", px + 4, boxY + 15, GREEN_DARK);
            ctx.fill(px, boxY + 41, px + pw, boxY + 44, GREEN_DARK);
        }

        // The log, newest at the top.
        int lx = x + pw + 10;
        mono(ctx, Text.translatable("spytech.firewall.log").getString(), lx, py, GREEN_DIM);
        drawLog(ctx, lx, py + 11, 10);
    }

    /** A hex dump of the packet: its data, then the noise of the rest of the frame. */
    private void drawPayload(DrawContext ctx, Filter.Packet p, int x, int y, int age) {
        mono(ctx, "PAYLOAD", x, y, GREEN_DARK);
        byte[] data = p.data().getBytes(java.nio.charset.StandardCharsets.US_ASCII);
        int noise = p.src().hashCode() * 31 + p.port();
        int shown = MathHelper.clamp((age - 160) / 18, 0, 24);
        for (int row = 0; row < 4; row++) {
            StringBuilder line = new StringBuilder(String.format("%04x", row * 6));
            for (int i = 0; i < 6; i++) {
                int at = row * 6 + i;
                if (at >= shown) {
                    break;
                }
                int b = at < data.length ? data[at] & 0xFF : (noise = noise * 1103515245 + 12345) >>> 24;
                line.append(' ').append(String.format("%02x", b));
            }
            if (row * 6 < shown) {
                mono(ctx, line.substring(0, 4), x, y + 11 + row * 10, GREEN_DARK);
                mono(ctx, line.substring(4), x + 4 * CELL, y + 11 + row * 10, GREEN_DIM);
            }
        }
    }

    private boolean overButton(double mx, double my, boolean drop) {
        int[] r = buttonRect(drop);
        return mx >= r[0] && my >= r[1] && mx < r[0] + r[2] && my < r[1] + r[3];
    }

    private int[] buttonRect(boolean drop) {
        int w = 12 * CELL;
        int x = cx() + (drop ? w + 8 : 0);
        int y = sy() + sh() - 15;
        return new int[]{x, y, w, 13};
    }

    private void button(DrawContext ctx, int mouseX, int mouseY, boolean drop) {
        int[] r = buttonRect(drop);
        boolean hover = result == null && overButton(mouseX, mouseY, drop);
        boolean pressed = pressedDrop == drop && System.currentTimeMillis() - pressedAt < 120;
        int color = drop ? AMBER : GREEN;
        ctx.fill(r[0], r[1], r[0] + r[2], r[1] + r[3], pressed ? color : hover ? (drop ? 0xFF3A2A10 : 0xFF143A22) : BG);
        box(ctx, r[0], r[1], r[2], r[3], hover || pressed ? color : (drop ? 0xFF7A5A20 : GREEN_DIM));
        String label = drop ? "[D] DROP" : "[A] ALLOW";
        mono(ctx, label, r[0] + (r[2] - label.length() * CELL) / 2, r[1] + 3, pressed ? BG : color);
    }

    // ---- Trace cut ----------------------------------------------------------------------------

    private int nodeX(int n) {
        int col = n / Trace.ROWS;
        return cx() + 16 + col * (cw() - 32) / (Trace.COLS - 1) + trace.jitterX[n];
    }

    private int nodeY(int n) {
        int row = n % Trace.ROWS;
        if (n == trace.start || n == trace.core) {
            return cy() + 8 + (ch() - 24) / 2;
        }
        return cy() + 8 + row * (ch() - 24) / (Trace.ROWS - 1) + trace.jitterY[n];
    }

    private int nodeAt(double mx, double my) {
        int best = -1;
        double bestD = 9;
        for (int n = 0; n < Trace.NODES; n++) {
            if (!trace.exists[n]) {
                continue;
            }
            double d = Math.hypot(mx - nodeX(n), my - nodeY(n));
            if (d < bestD) {
                bestD = d;
                best = n;
            }
        }
        return best;
    }

    private void placeRule(int n) {
        if (!playing() || trace == null) {
            return;
        }
        int ms = ms();
        if (trace.rule(tracePlay, ms, n)) {
            rules.add(new int[]{ms, n});
            sound(SoundEvents.BLOCK_NOTE_BLOCK_BIT.value(), 1.9f, 0.5f);
            sound(SoundEvents.BLOCK_LEVER_CLICK, 1.4f, 0.4f);
        } else {
            sound(SoundEvents.BLOCK_NOTE_BLOCK_BASS.value(), 0.8f, 0.4f);
        }
    }

    private void drawTrace(DrawContext ctx, int ms, int mouseX, int mouseY) {
        long now = System.currentTimeMillis();
        List<Integer> route = tracePlay.over() ? List.of() : trace.route(tracePlay);
        // Links.
        for (int a = 0; a < Trace.NODES; a++) {
            for (int b = a + 1; b < Trace.NODES; b++) {
                if (trace.link[a][b] && trace.exists[a] && trace.exists[b]) {
                    boolean hot = tracePlay.compromised[a] && tracePlay.compromised[b];
                    boolean dead = tracePlay.blocked[a] || tracePlay.blocked[b];
                    line(ctx, nodeX(a), nodeY(a), nodeX(b), nodeY(b), hot ? 0xFF7A2420 : dead ? 0xFF0E2618 : GREEN_DARK, 0);
                }
            }
        }
        // The route they mean to take, marching.
        int prev = tracePlay.intruder;
        for (int n : route) {
            line(ctx, nodeX(prev), nodeY(prev), nodeX(n), nodeY(n), RED, (int) (now / 60));
            prev = n;
        }
        int hover = result == null && ms >= FirewallGame.INTRO_MS ? nodeAt(mouseX, mouseY) : -1;
        for (int n = 0; n < Trace.NODES; n++) {
            if (!trace.exists[n]) {
                continue;
            }
            int x = nodeX(n);
            int y = nodeY(n);
            int s = n == trace.core || n == trace.start ? 6 : 4;
            int border = GREEN_DIM;
            int fill = BG;
            if (n == trace.core) {
                border = BRIGHT;
                fill = (route.size() <= 2 && !tracePlay.over() && (now / 150) % 2 == 0) ? 0xFF7A2420 : GREEN_DIM;
            } else if (tracePlay.blocked[n]) {
                border = AMBER;
                fill = 0xFF4A3008;
            } else if (tracePlay.burned[n]) {
                border = 0xFF555555;
            } else if (tracePlay.ruleAt[n] >= 0) {
                border = AMBER;
            } else if (tracePlay.compromised[n]) {
                border = RED;
                fill = 0xFF3A0C0A;
            } else if (n == hover && trace.blockable(n) && tracePlay.rulesLeft > 0) {
                border = BRIGHT;
                fill = GREEN_DARK;
            }
            ctx.fill(x - s - 1, y - s - 1, x + s + 2, y + s + 2, border);
            ctx.fill(x - s, y - s, x + s + 1, y + s + 1, fill);
            if (tracePlay.ruleAt[n] >= 0 && !tracePlay.blocked[n] && !tracePlay.burned[n]) {
                // Compiling: fills up from the bottom.
                float f = 1 - MathHelper.clamp((tracePlay.ruleAt[n] - ms) / (float) Trace.COMPILE_MS, 0, 1);
                int h = Math.round(f * (2 * s + 1));
                ctx.fill(x - s, y + s + 1 - h, x + s + 1, y + s + 1, AMBER);
            }
            if (tracePlay.blocked[n]) {
                // A little brick wall.
                ctx.fill(x - s, y - 1, x + s + 1, y, 0xFF1A1004);
                ctx.fill(x, y - s, x + 1, y - 1, 0xFF1A1004);
                ctx.fill(x - 2, y, x - 1, y + s + 1, 0xFF1A1004);
                ctx.fill(x + 2, y, x + 3, y + s + 1, 0xFF1A1004);
            }
            if (tracePlay.burned[n]) {
                for (int i = -s; i <= s; i++) {
                    ctx.fill(x + i, y + i, x + i + 1, y + i + 1, 0xFF777777);
                    ctx.fill(x + i, y - i, x + i + 1, y - i + 1, 0xFF777777);
                }
            }
        }
        // The intruder: a red blip sliding along to where it went.
        float slide = MathHelper.clamp((now - hopAt) / 220f, 0, 1);
        int from = lastIntruder;
        int to = tracePlay.intruder;
        float ix = MathHelper.lerp(slide, nodeX(from), nodeX(to));
        float iy = MathHelper.lerp(slide, nodeY(from), nodeY(to));
        int ring = (int) ((now / 90) % 6);
        ctx.fill((int) ix - 3, (int) iy - 3, (int) ix + 4, (int) iy + 4, (now / 200) % 2 == 0 ? RED : 0xFFFF9A8A);
        ctx.fill((int) ix - 3 - ring, (int) iy, (int) ix - 2 - ring, (int) iy + 1, Hud.alpha(RED, 1 - ring / 6f));
        ctx.fill((int) ix + 3 + ring, (int) iy, (int) ix + 4 + ring, (int) iy + 1, Hud.alpha(RED, 1 - ring / 6f));
        // Labels.
        mono(ctx, "SRC", nodeX(trace.start) - 9, nodeY(trace.start) + 10, RED);
        mono(ctx, "YOU", nodeX(trace.core) - 9, nodeY(trace.core) + 10, BRIGHT);
        if (hover >= 0) {
            String addr = "10.0." + (hover / Trace.ROWS) + "." + trace.address[hover];
            int hx = MathHelper.clamp(nodeX(hover) - addr.length() * CELL / 2, cx(), cx() + cw() - addr.length() * CELL);
            mono(ctx, addr, hx, nodeY(hover) - 16, BRIGHT);
        }
    }

    // ---- Port scan ----------------------------------------------------------------------------

    private int radarX() {
        return cx() + 60;
    }

    private int radarY() {
        return cy() + ch() / 2;
    }

    private int radarR() {
        return Math.min(ch() / 2 - 4, 56);
    }

    private int portX(int p) {
        return radarX() + Math.round((float) Math.sin(Math.toRadians(sweep.angle[p])) * sweep.radius[p] * radarR());
    }

    private int portY(int p) {
        return radarY() - Math.round((float) Math.cos(Math.toRadians(sweep.angle[p])) * sweep.radius[p] * radarR());
    }

    private int portAt(double mx, double my) {
        int best = -1;
        double bestD = 10;
        for (int p = 0; p < Sweep.PORTS; p++) {
            double d = Math.hypot(mx - portX(p), my - portY(p));
            if (d < bestD) {
                bestD = d;
                best = p;
            }
        }
        return best;
    }

    private void closePort(int p) {
        if (!playing() || sweep == null) {
            return;
        }
        int ms = ms();
        int closed = sweep.close(sweepPlay, ms, p);
        closes.add(new int[]{ms, p});
        if (closed >= 0) {
            log(Text.translatable("spytech.firewall.sweep.closed", sweep.number[p]).getString(), GREEN_DIM);
            sound(SoundEvents.BLOCK_IRON_DOOR_CLOSE, 1.7f, 0.5f);
            sound(SoundEvents.BLOCK_NOTE_BLOCK_BIT.value(), 1.6f, 0.4f);
        } else {
            sound(SoundEvents.BLOCK_NOTE_BLOCK_HAT.value(), 0.7f, 0.4f);
        }
    }

    private boolean openNow(int p, int ms) {
        for (int i = 0; i < sweep.opens.size(); i++) {
            if (sweep.opens.get(i).port() == p && sweep.open(sweepPlay, i, ms)) {
                return true;
            }
        }
        return false;
    }

    private boolean hitRecently(int p, int ms) {
        for (int i = 0; i < sweep.opens.size(); i++) {
            Sweep.Open o = sweep.opens.get(i);
            if (o.port() == p && sweep.exploited(sweepPlay, i, ms) && ms - sweep.crossing(p, o.at()) < 1_400) {
                return true;
            }
        }
        return false;
    }

    private void drawSweep(DrawContext ctx, int ms, int mouseX, int mouseY) {
        int ox = radarX();
        int oy = radarY();
        int r = radarR();
        // Rings and crosshair.
        for (int ring = 1; ring <= 3; ring++) {
            int rr = r * ring / 3;
            for (int deg = 0; deg < 360; deg += ring == 3 ? 3 : 6) {
                double a = Math.toRadians(deg);
                ctx.fill(ox + (int) Math.round(Math.sin(a) * rr), oy - (int) Math.round(Math.cos(a) * rr),
                        ox + (int) Math.round(Math.sin(a) * rr) + 1, oy - (int) Math.round(Math.cos(a) * rr) + 1, GREEN_DARK);
            }
        }
        for (int i = -r; i <= r; i += 3) {
            ctx.fill(ox + i, oy, ox + i + 1, oy + 1, GREEN_DARK);
            ctx.fill(ox, oy + i, ox + 1, oy + i + 1, GREEN_DARK);
        }
        // The sweep, with a fading trail.
        float sweepAngle = ms < FirewallGame.INTRO_MS ? sweep.phase : sweep.sweepAt(ms);
        for (int i = 14; i >= 0; i--) {
            double a = Math.toRadians(sweepAngle - i * 2.2);
            int color = i == 0 ? GREEN : Hud.alpha(GREEN_DIM, (1 - i / 15f) * 0.55f);
            line(ctx, ox, oy, ox + (int) Math.round(Math.sin(a) * r), oy - (int) Math.round(Math.cos(a) * r), color, 0);
        }
        // Ports.
        int hover = result == null ? portAt(mouseX, mouseY) : -1;
        for (int p = 0; p < Sweep.PORTS; p++) {
            int x = portX(p);
            int y = portY(p);
            boolean open = openNow(p, ms);
            boolean hit = hitRecently(p, ms);
            float behind = ((sweepAngle - sweep.angle[p]) % 360 + 360) % 360;
            boolean lit = behind < 25;
            String label = ":" + sweep.number[p];
            if (hit) {
                for (int i = -3; i <= 3; i++) {
                    ctx.fill(x + i, y + i, x + i + 1, y + i + 1, RED);
                    ctx.fill(x + i, y - i, x + i + 1, y - i + 1, RED);
                }
                mono(ctx, label, x + 6, y - 3, RED);
            } else if (open) {
                boolean blink = (ms / 120) % 2 == 0;
                int s = p == hover ? 4 : 3;
                ctx.fill(x - s - 1, y - s - 1, x + s + 2, y + s + 2, blink ? AMBER : 0xFF8A5A10);
                ctx.fill(x - s + 1, y - s + 1, x + s, y + s, BG);
                mono(ctx, label, x + 7, y - 3, AMBER);
                mono(ctx, "OPEN", x + 7, y + 6, blink ? AMBER : 0xFF8A5A10);
            } else {
                int c = lit ? GREEN : p == hover ? GREEN_DIM : GREEN_DARK;
                ctx.fill(x - 2, y - 2, x + 3, y + 3, c);
                ctx.fill(x - 1, y - 1, x + 2, y + 2, BG);
                mono(ctx, label, x + 5, y - 3, lit ? GREEN_DIM : GREEN_DARK);
            }
        }
        // The console log, to the right.
        int lx = cx() + 174;
        mono(ctx, Text.translatable("spytech.firewall.log").getString(), lx, cy(), GREEN_DIM);
        drawLog(ctx, lx, cy() + 12, 9);
    }

    // ---- Pieces -------------------------------------------------------------------------------

    private void log(String text, int color) {
        log.add(new LogLine(text, color, System.currentTimeMillis()));
        if (log.size() > 30) {
            log.removeFirst();
        }
    }

    /** The newest {@code rows} log lines, newest at the top, the newest one typing out. */
    private void drawLog(DrawContext ctx, int x, int y, int rows) {
        long now = System.currentTimeMillis();
        for (int i = 0; i < rows && i < log.size(); i++) {
            LogLine line = log.get(log.size() - 1 - i);
            String text = line.text();
            if (i == 0) {
                text = text.substring(0, (int) MathHelper.clamp((now - line.at()) / 8, 0, text.length()));
            }
            int color = i == 0 ? line.color() : Hud.alpha(line.color(), Math.max(0.35f, 1 - i * 0.1f));
            mono(ctx, text, x, y + i * 10, color);
        }
    }

    private void hurt() {
        glitch(350);
        flash(RED, 250);
        sound(SoundEvents.BLOCK_NOTE_BLOCK_DIDGERIDOO.value(), 0.8f, 0.8f);
        sound(SoundEvents.ENTITY_ITEM_BREAK, 0.6f, 0.4f);
    }

    private void glitch(int ms) {
        glitchUntil = System.currentTimeMillis() + ms;
    }

    private void flash(int color, int ms) {
        flashColor = color;
        flashUntil = System.currentTimeMillis() + ms;
    }

    /** Text in fixed-width cells, like a terminal. */
    private void mono(DrawContext ctx, String text, int x, int y, int color) {
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == ' ') {
                continue;
            }
            String s = String.valueOf(c);
            int w = textRenderer.getWidth(s);
            ctx.drawText(textRenderer, s, x + i * CELL + (CELL - w) / 2 + 1, y, color, false);
        }
    }

    private static void box(DrawContext ctx, int x, int y, int w, int h, int color) {
        ctx.fill(x, y, x + w, y + 1, color);
        ctx.fill(x, y + h - 1, x + w, y + h, color);
        ctx.fill(x, y, x + 1, y + h, color);
        ctx.fill(x + w - 1, y, x + w, y + h, color);
    }

    private static void dashed(DrawContext ctx, int x, int y, int w, int color) {
        for (int i = 0; i < w; i += 4) {
            ctx.fill(x + i, y, x + i + 2, y + 1, color);
        }
    }

    /** A one-pixel line; with {@code march} above 0, dashed and moving along. */
    private static void line(DrawContext ctx, int x0, int y0, int x1, int y1, int color, int march) {
        int steps = Math.max(Math.abs(x1 - x0), Math.abs(y1 - y0));
        for (int i = 0; i <= steps; i++) {
            if (march > 0 && Math.floorMod(i - march, 6) >= 3) {
                continue;
            }
            int x = x0 + Math.round((x1 - x0) * (i / (float) Math.max(1, steps)));
            int y = y0 + Math.round((y1 - y0) * (i / (float) Math.max(1, steps)));
            ctx.fill(x, y, x + 1, y + 1, color);
        }
    }

    private void sound(SoundEvent event, float pitch, float volume) {
        if (client != null) {
            client.getSoundManager().play(PositionedSoundInstance.master(event, pitch, volume));
        }
    }

    // ---- For the demo ---------------------------------------------------------------------------

    public String game() {
        return game;
    }

    /** Where a player would have the mouse now, in GUI coordinates, or null. */
    @Nullable
    public int[] demoAim() {
        int ms = ms();
        if (sweep != null) {
            for (int i = 0; i < sweep.opens.size(); i++) {
                if (sweep.open(sweepPlay, i, ms)) {
                    int p = sweep.opens.get(i).port();
                    return new int[]{portX(p), portY(p)};
                }
            }
        } else if (trace != null) {
            for (int n : trace.solve()) {
                if (tracePlay.ruleAt[n] < 0) {
                    return new int[]{nodeX(n), nodeY(n)};
                }
            }
        } else if (filter != null && !filterPlay.over()) {
            int[] r = buttonRect(filter.packets.get(filterPlay.index).bad());
            return new int[]{r[0] + r[2] / 2, r[1] + r[3] / 2};
        }
        return null;
    }

    /** Plays one move the way a sharp player would. */
    public void demoMove() {
        int ms = ms();
        if (!playing()) {
            return;
        }
        if (filter != null && !filterPlay.over() && ms - filterPlay.at > 650) {
            verdict(filter.packets.get(filterPlay.index).bad());
        } else if (trace != null && ms > FirewallGame.INTRO_MS + 150) {
            for (int n : trace.solve()) {
                if (tracePlay.ruleAt[n] < 0) {
                    placeRule(n);
                    return;
                }
            }
        } else if (sweep != null) {
            for (int i = 0; i < sweep.opens.size(); i++) {
                Sweep.Open o = sweep.opens.get(i);
                if (sweep.open(sweepPlay, i, ms) && ms - o.at() > 350) {
                    closePort(o.port());
                    return;
                }
            }
        }
    }

    /** Plays the wrong call on every packet, for the screenshot of a lost fight. */
    public void demoBlunder() {
        if (playing() && filter != null && !filterPlay.over() && ms() - filterPlay.at > 400) {
            verdict(!filter.packets.get(filterPlay.index).bad());
        }
    }
}
