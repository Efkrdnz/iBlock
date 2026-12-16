package io.github.efkrdnz.spytech.client;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import io.github.efkrdnz.blocktech.client.CameraFeedScreen;
import io.github.efkrdnz.blocktech.client.TechDevice;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

/**
 * A camera you hijacked: watch and turn it like your own until access runs out. GhostNet keeps
 * scanning from the camera's lens, so you can hack what it sees with 1 to 4, including the
 * next camera (you hop to it once it's yours) and the phones of people walking past.
 */
public class HijackFeedScreen extends CameraFeedScreen {
    @Nullable
    private final Screen back;
    private final long accessUntil;
    private final List<SpyTarget> targets = new ArrayList<>();
    @Nullable
    private String selected;
    private boolean scanning;
    private long lastScan;

    public HijackFeedScreen(@Nullable Screen parent, TechDevice camera, int accessSeconds) {
        super(parent, new ArrayList<>(List.of(camera)), 0);
        this.back = parent;
        this.accessUntil = System.currentTimeMillis() + accessSeconds * 1000L;
    }

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        super.render(ctx, mouseX, mouseY, delta);
        long now = System.currentTimeMillis();
        if (now > accessUntil) {
            HackMode.toast("lock", Hud.WARN, Text.translatable("spytech.toast.expired"), Text.literal(camera().name()));
            close();
            return;
        }
        if (now - lastScan > 500 && !scanning) {
            scan();
        }
        int[] v = viewport();
        if (signal()) {
            ctx.enableScissor(v[0], v[1] + 14, v[0] + v[2], v[1] + v[3]);
            selected = HackOverlay.drawTargets(ctx, textRenderer, targets, v[0], v[1] + 14, v[2], v[3] - 14, delta, true, v[1] + v[3] - 44);
            ctx.disableScissor();
        } else {
            selected = null;
        }
        int left = (int) Math.ceil((accessUntil - now) / 1000.0);
        Text tag = Text.translatable("spytech.hijack.tag", HackOverlay.clock(left));
        // Bottom left, above the clock.
        int tw = textRenderer.getWidth(tag);
        int ty = v[1] + v[3] - 40;
        Hud.panel(ctx, v[0] + 8, ty, tw + 30, 18);
        Hud.icon(ctx, "camera", v[0] + 14, ty + 4, left < 30 ? Hud.WARN : Hud.OWNED);
        ctx.drawText(textRenderer, tag, v[0] + 28, ty + 5, left < 30 ? Hud.WARN : Hud.TEXT, false);
        HackMode.drawToast(ctx, textRenderer, width / 2, v[1] + v[3] - 72);
    }

    private void scan() {
        scanning = true;
        lastScan = System.currentTimeMillis();
        JsonObject args = new JsonObject();
        args.addProperty("via", camera().id());
        SpyClient.request("scan", args).whenComplete((json, error) -> client.execute(() -> {
            scanning = false;
            if (error != null) {
                return;
            }
            targets.clear();
            for (JsonElement entry : json.getAsJsonArray("targets")) {
                targets.add(SpyTarget.of(entry.getAsJsonObject()));
            }
        }));
    }

    /** Moves on to a camera hijacked from this one. */
    void hop(SpyTarget camera) {
        client.setScreen(new HijackFeedScreen(back, camera.device(), camera.access()));
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode >= GLFW.GLFW_KEY_1 && keyCode <= GLFW.GLFW_KEY_4) {
            SpyTarget target = null;
            for (SpyTarget t : targets) {
                if (t.id().equals(selected)) {
                    target = t;
                }
            }
            if (target != null) {
                List<HackMode.Action> actions = HackMode.actions(target);
                int i = keyCode - GLFW.GLFW_KEY_1;
                if (i < actions.size()) {
                    HackMode.Action action = actions.get(i);
                    if (action.key().equals("watch") && target.camera()) {
                        hop(target);
                    } else {
                        HackMode.act(target, action, camera().id());
                    }
                }
            }
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }
}
