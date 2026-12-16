package io.github.efkrdnz.blockcasino.client;

import io.github.efkrdnz.blockphone.client.screen.PhoneFonts;
import io.github.efkrdnz.blockphone.client.api.PhoneAppearance;
import io.github.efkrdnz.blockphone.client.screen.ModernIcons;
import io.github.efkrdnz.blockphone.client.screen.ModernUi;
import io.github.efkrdnz.blockphone.client.screen.PhoneText;
import com.google.gson.JsonObject;
import io.github.efkrdnz.blockbank.client.BankClient;
import io.github.efkrdnz.blockbank.client.Money;
import io.github.efkrdnz.blockphone.client.screen.PhoneFrame;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Util;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.RotationAxis;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

/**
 * The Casino app, full screen and sideways like the Browser: opening it turns the phone on its
 * side and zooms in until its screen fills yours. A bar at the top has the way back, the page's
 * name and your bank balance; below it the lobby or a table, drawn on a fixed canvas scaled to
 * fit the window.
 */
public class CasinoScreen extends Screen {
    public static final int CANVAS_W = 428;
    public static final int CANVAS_H = 224;
    public static final int BAR = 16;
    public static final int GOLD = 0xFFF0C75E;
    private static final int BAR_COLOR = 0xFF1A0B10;
    private static final long OPEN_MS = 520;
    private static final long CLOSE_MS = 420;
    private static final float TURN_PART = 0.45F;
    private static final long FLASH_MS = 3_000;
    private static final ItemStack EMERALD = new ItemStack(Items.EMERALD);
    private static final String[] ARROW = {
            "...o...",
            "..o....",
            ".o.....",
            "ooooooo",
            ".o.....",
            "..o....",
            "...o...",
    };

    private record Hit(int x, int y, int w, int h, Runnable action) {
    }

    @Nullable
    private final Screen parent;
    private final List<Hit> hits = new ArrayList<>();
    private CasinoPage page;
    private long openedAt = -1;
    private long closingAt = -1;
    private Text flash;
    private long flashAt;
    /** Table limits, from the server. */
    long minBet = 1;
    long maxBet = 1_000;
    long maxRouletteTotal = 1_000;
    private boolean helloSent;

    public CasinoScreen(@Nullable Screen parent) {
        super(Text.translatable("app.blockcasino.casino"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        textRenderer = PhoneFonts.ui(client.textRenderer);
        if (openedAt < 0) {
            openedAt = Util.getMeasuringTimeMs();
            play(SoundEvents.UI_BUTTON_CLICK.value(), 1);
        }
        if (page == null) {
            page = new LobbyPage(this);
        }
        if (!helloSent && CasinoClient.available()) {
            helloSent = true;
            if (!BankClient.known() && BankClient.available()) {
                BankClient.refresh();
            }
            CasinoClient.request("hello", new JsonObject()).whenComplete((json, error) -> client.execute(() -> {
                if (error != null) {
                    flash(CasinoException.describe(error));
                    return;
                }
                minBet = json.get("min_bet").getAsLong();
                maxBet = json.get("max_bet").getAsLong();
                maxRouletteTotal = json.get("max_roulette_total").getAsLong();
                if (json.has("room")) {
                    // Sitting at a table with friends: back to it.
                    RoomsPage.openTable(this, json.getAsJsonObject("room"));
                } else if (json.has("hand")) {
                    // A hand was left open: back to the table.
                    BlackjackPage table = new BlackjackPage(this);
                    table.resume(json.getAsJsonObject("hand"));
                    show(table);
                }
            }));
        }
    }

    // ---- pages ----

    public void show(CasinoPage next) {
        if (page != null) {
            page.removed();
        }
        page = next;
        hits.clear();
    }

    public CasinoPage page() {
        return page;
    }

    /** A short message over the page, such as why a bet was refused. */
    public void flash(Text message) {
        flash = message;
        flashAt = Util.getMeasuringTimeMs();
    }

    /** Registers a clickable area on the canvas for this frame. */
    public void hit(int x, int y, int w, int h, Runnable action) {
        hits.add(new Hit(x, y, w, h, action));
    }

    public void play(SoundEvent sound, float pitch) {
        client.getSoundManager().play(PositionedSoundInstance.master(sound, pitch));
    }

    public void play(SoundEvent sound, float pitch, float volume) {
        client.getSoundManager().play(PositionedSoundInstance.master(sound, pitch, volume));
    }

    /** The balance shown in the bar, and what the tables let you bet: the page's held one while it plays out. */
    public long balance() {
        long held = page == null ? -1 : page.heldBalance();
        return held >= 0 ? held : BankClient.balance();
    }

    public boolean balanceKnown() {
        return BankClient.known();
    }

    // ---- opening and closing ----

    private float progress() {
        long now = Util.getMeasuringTimeMs();
        if (closingAt >= 0) {
            return 1 - MathHelper.clamp((now - closingAt) / (float) CLOSE_MS, 0, 1);
        }
        return MathHelper.clamp((now - openedAt) / (float) OPEN_MS, 0, 1);
    }

    @Override
    public void close() {
        if (closingAt >= 0 || client == null) {
            return;
        }
        play(SoundEvents.UI_BUTTON_CLICK.value(), 1);
        closingAt = Util.getMeasuringTimeMs();
    }

    private void back() {
        if (page.back()) {
            return;
        }
        if (page instanceof LobbyPage) {
            close();
        } else {
            play(SoundEvents.UI_BUTTON_CLICK.value(), 1);
            show(new LobbyPage(this));
        }
    }

    @Override
    public void removed() {
        if (page != null) {
            page.removed();
        }
    }

    @Override
    public boolean shouldPause() {
        return false;
    }

    private static float ease(float t) {
        t = MathHelper.clamp(t, 0, 1);
        return t * t * (3 - 2 * t);
    }

    // ---- canvas ----

    private float scale() {
        float k = Math.min(width / (float) CANVAS_W, (height - BAR) / (float) CANVAS_H);
        // Whole and half steps keep pixel art even.
        return k >= 1 ? Math.max(1, (float) Math.floor(k * 2) / 2) : k;
    }

    private float canvasX() {
        return (width - CANVAS_W * scale()) / 2;
    }

    private float canvasY() {
        return BAR + (height - BAR - CANVAS_H * scale()) / 2;
    }

    private double toCanvasX(double mouseX) {
        return (mouseX - canvasX()) / scale();
    }

    private double toCanvasY(double mouseY) {
        return (mouseY - canvasY()) / scale();
    }

    @Override
    public void tick() {
        if (page != null) {
            page.tick();
        }
    }

    // ---- drawing ----

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        try (var ignored = PhoneFonts.scope()) {
            renderInterface(ctx, mouseX, mouseY, delta);
        }
    }

    private void renderInterface(DrawContext ctx, int mouseX, int mouseY, float delta) {
        hits.clear();
        float p = progress();
        if (closingAt >= 0 && p <= 0) {
            client.setScreen(parent);
            return;
        }
        if (p < 1) {
            renderBackground(ctx, mouseX, mouseY, delta);
            renderTurning(ctx, p);
            return;
        }
        page.renderBackground(ctx, 0, BAR, width, height - BAR);
        var m = ctx.getMatrices();
        m.push();
        m.translate(canvasX(), canvasY(), 0);
        m.scale(scale(), scale(), 1);
        int cx = (int) Math.floor(pointer != null ? pointer[0] : toCanvasX(mouseX));
        int cy = (int) Math.floor(pointer != null ? pointer[1] : toCanvasY(mouseY));
        page.render(ctx, cx, cy, delta);
        m.pop();
        renderBar(ctx, mouseX, mouseY);
        renderFlash(ctx);
    }

    /** The phone turning on its side and growing until its screen is yours. */
    private void renderTurning(DrawContext ctx, float p) {
        PhoneFrame frame = PhoneFrame.centered(width, height);
        float turn = ease(p / TURN_PART);
        float zoom = ease((p - TURN_PART) / (1 - TURN_PART));
        float sw = frame.screenWidth();
        float sh = frame.screenBottom() - frame.screenTop();
        float scx = frame.screenLeft() + sw / 2;
        float scy = frame.screenTop() + sh / 2;
        float target = Math.max(width / sh, height / sw);
        float scale = MathHelper.lerp(zoom, 1, target);
        float cx = MathHelper.lerp(zoom, scx, width / 2f);
        float cy = MathHelper.lerp(zoom, scy, height / 2f);
        var matrices = ctx.getMatrices();
        matrices.push();
        matrices.translate(cx, cy, 0);
        matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(-90 * turn));
        matrices.scale(scale, scale, 1);
        matrices.translate(-scx, -scy, 0);
        frame.drawBody(ctx, false);
        if (PhoneAppearance.modern()) {
            ctx.fillGradient(frame.screenLeft(), frame.screenTop(), frame.screenRight(), frame.screenBottom(), 0xFF263361, 0xFF0E1732);
        } else {
            ctx.fillGradient(frame.screenLeft(), frame.screenTop(), frame.screenRight(), frame.screenBottom(), 0xFF2A0F16, 0xFF12070A);
        }
        matrices.pop();
    }

    private void renderBar(DrawContext ctx, int mouseX, int mouseY) {
        boolean overBack = mouseX < BAR + 4 && mouseY < BAR;
        String amount = balanceKnown() ? Money.number(balance()) : "...";
        int amountX = width - 6 - textRenderer.getWidth(amount);
        if (PhoneAppearance.modern()) {
            ctx.fill(0, 0, width, BAR, 0xFF10182D);
            ModernUi.round(ctx, 2, 1, BAR, BAR - 2, 5, overBack ? 0xFF4577A8 : 0xFF233A5A);
            Shapes.pattern(ctx, ARROW, 6, 4, 1, 0xFFFFFFFF);
            ModernIcons.title(ctx, CasinoClient.APP, BAR + 20, 4);
            ctx.drawText(textRenderer, PhoneText.fit(textRenderer, page.title().getString(), amountX - BAR - 44),
                    BAR + 20, 4, 0xFFDAECFF, false);
            ModernUi.round(ctx, amountX - 17, 1, width - amountX + 15, BAR - 2, 6, 0xFF13555D);
        } else {
            ctx.fill(0, 0, width, BAR, BAR_COLOR);
            ctx.fill(0, BAR - 1, width, BAR, 0xFF5A3A1A);
            if (overBack) {
                ctx.fill(0, 0, BAR + 4, BAR - 1, 0x30FFFFFF);
            }
            Shapes.pattern(ctx, ARROW, 6, 4, 1, 0xFFFFFFFF);
            ctx.drawText(textRenderer, page.title(), BAR + 10, 4, GOLD, true);
        }
        ctx.drawText(textRenderer, amount, amountX, 4, 0xFFFFFFFF, true);
        ctx.getMatrices().push();
        ctx.getMatrices().translate(amountX - 15, 1.5f, 0);
        ctx.getMatrices().scale(0.8f, 0.8f, 1);
        ctx.drawItem(EMERALD, 0, 0);
        ctx.getMatrices().pop();
    }

    private void renderFlash(DrawContext ctx) {
        if (flash == null) {
            return;
        }
        long age = Util.getMeasuringTimeMs() - flashAt;
        if (age > FLASH_MS) {
            flash = null;
            return;
        }
        int alpha = (int) (255 * MathHelper.clamp((FLASH_MS - age) / 400f, 0, 1));
        int w = textRenderer.getWidth(flash) + 12;
        int x = (width - w) / 2;
        int y = BAR + 6;
        var m = ctx.getMatrices();
        m.push();
        m.translate(0, 0, 400);
        if (PhoneAppearance.modern()) {
            ModernUi.round(ctx, x, y, w, 14, 6, (Math.min(alpha, 0xE0) << 24) | 0x451A39);
            ModernUi.stroke(ctx, x, y, w, 14, 6, (alpha << 24) | 0xF96894);
        } else {
            ctx.fill(x, y, x + w, y + 14, (Math.min(alpha, 0xE0) << 24) | 0x140A0C);
            ctx.fill(x, y + 13, x + w, y + 14, (alpha << 24) | 0xC0392B);
        }
        if (alpha > 8) {
            ctx.drawText(textRenderer, flash, x + 6, y + 3, (alpha << 24) | 0xFFFFFF, false);
        }
        m.pop();
    }

    // ---- input ----

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (progress() < 1 || closingAt >= 0) {
            return true;
        }
        if (mouseY < BAR) {
            if (button == 0 && mouseX < BAR + 4) {
                back();
            }
            return true;
        }
        double x = toCanvasX(mouseX);
        double y = toCanvasY(mouseY);
        if (button == 0) {
            for (int i = hits.size() - 1; i >= 0; i--) {
                Hit hit = hits.get(i);
                if (x >= hit.x && x < hit.x + hit.w && y >= hit.y && y < hit.y + hit.h) {
                    hit.action.run();
                    return true;
                }
            }
        }
        return page.mouseClicked(x, y, button);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (progress() < 1 || closingAt >= 0) {
            return true;
        }
        return page.mouseReleased(toCanvasX(mouseX), toCanvasY(mouseY), button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        if (progress() < 1 || closingAt >= 0) {
            return true;
        }
        return page.mouseScrolled(toCanvasX(mouseX), toCanvasY(mouseY), verticalAmount);
    }

    /** Where the scripted demo has the mouse, in place of the real one; null for the real one. */
    private double[] pointer;

    /** Moves the mouse to a point of the canvas. For the scripted demo. */
    void pointCanvas(double x, double y) {
        pointer = new double[] {x, y};
    }

    /** Lets go of the mouse button at a point of the canvas. For the scripted demo. */
    void releaseCanvas(double x, double y, int button) {
        pointer = new double[] {x, y};
        mouseReleased(canvasX() + x * scale(), canvasY() + y * scale(), button);
    }

    /** Clicks a point of the canvas, as the mouse would. For the scripted demo. */
    void clickCanvas(double x, double y, int button) {
        pointer = new double[] {x, y};
        mouseClicked(canvasX() + x * scale(), canvasY() + y * scale(), button);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            if (closingAt < 0) {
                back();
            }
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }
}
