package io.github.efkrdnz.spytech.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.RenderTickCounter;
import net.minecraft.entity.Entity;
import net.minecraft.text.Text;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.RotationAxis;
import net.minecraft.util.math.Vec3d;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector2f;

/**
 * What GhostNet draws over the game: in hack mode, a marker on everything in reach and a card
 * for the one you look at; a warning when someone is hacking your phone; markers for phones
 * you track; and short toasts after a hack.
 */
public final class HackOverlay {
    private HackOverlay() {
    }

    static void register() {
        HudRenderCallback.EVENT.register(HackOverlay::render);
    }

    private static void render(DrawContext ctx, RenderTickCounter counter) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player == null || client.world == null) {
            return;
        }
        int w = ctx.getScaledWindowWidth();
        int h = ctx.getScaledWindowHeight();
        float delta = counter.getTickDelta(false);
        // Feeds and menus draw their own; F1 hides everything but the warning.
        boolean clear = client.currentScreen == null && !client.options.hudHidden;
        if (clear && HackMode.on()) {
            Hud.vignette(ctx, Hud.VIGNETTE_DARK, w, h, 0xB0FFFFFF);
        }
        if (clear) {
            HackFx.drawRain(ctx, client.textRenderer, w, h);
        }
        // While fighting back, the game says it all.
        if (!(client.currentScreen instanceof FirewallFight)) {
            drawIntrusion(ctx, client, w, h);
            drawOverheat(ctx, client, w, h);
        }
        drawStrike(ctx, client, w, h);
        if (!clear) {
            return;
        }
        drawTracking(ctx, client, w, h);
        if (HackMode.on()) {
            // Cards stay clear of the bar and toasts above the hotbar.
            HackMode.select(drawTargets(ctx, client.textRenderer, HackMode.targets(), 0, 0, w, h, delta, true, h - 78));
            drawModeBar(ctx, client.textRenderer, w, h);
        }
        // In the mode bar's place, above the hotbar.
        HackMode.drawToast(ctx, client.textRenderer, w / 2, h - 72);
    }

    // ---- Hack mode ---------------------------------------------------------------------------

    /** A small bar above the hotbar: that hack mode is on, and its keys. */
    private static void drawModeBar(DrawContext ctx, TextRenderer font, int w, int h) {
        if (HackMode.toastShowing()) {
            return;
        }
        Text name = Text.translatable("app.spytech.ghostnet");
        Text act = Text.translatable("spytech.hud.act");
        Text close = Text.translatable("spytech.hud.close");
        int width = 8 + 10 + 4 + font.getWidth(name) + 12
                + Hud.keyHintWidth(font, "1-4", act) + 10 + Hud.keyHintWidth(font, HackMode.keyName(), close) + 8;
        int x = w / 2 - width / 2;
        int y = h - 66;
        Hud.panel(ctx, x, y, width, 20);
        Hud.icon(ctx, "ghost", x + 8, y + 5, Hud.TEXT);
        ctx.drawText(font, name, x + 22, y + 6, Hud.TEXT, false);
        int kx = x + 22 + font.getWidth(name) + 12;
        ctx.fill(kx - 6, y + 5, kx - 5, y + 15, 0x30FFFFFF);
        kx += Hud.keyHint(ctx, font, "1-4", act, kx, y + 4, Hud.MUTED) + 10;
        Hud.keyHint(ctx, font, HackMode.keyName(), close, kx, y + 4, Hud.MUTED);
    }

    /** Where a target's marker goes, on screen: above a head, or on the device itself. */
    @Nullable
    private static Vector2f anchor(SpyTarget target, float delta) {
        if (target.player() || target.minePro()) {
            Entity entity = target.loadedEntity();
            if (entity == null) {
                return null;
            }
            return Projection.project(entity.getLerpedPos(delta).add(0, entity.getHeight() + 0.45, 0));
        }
        return Projection.project(Vec3d.ofCenter(target.pos()));
    }

    static String icon(SpyTarget target) {
        return switch (target.kind()) {
            case "player" -> "phone";
            case "camera" -> "camera";
            case "printer" -> "printer";
            case "minepro" -> "paw";
            case "door" -> "door";
            default -> "ghost";
        };
    }

    private static int color(SpyTarget target) {
        if (target.mine()) {
            return Hud.DIM;
        }
        if (target.bugged() || target.access() > 0) {
            return Hud.OWNED;
        }
        return target.jammed() > 0 || target.locked() > 0 ? Hud.WARN : Hud.TEXT;
    }

    /**
     * Puts a marker on every target inside this rectangle and a card on the one nearest its
     * middle. Returns that target's id, or null when none is near the middle.
     */
    @Nullable
    public static String drawTargets(DrawContext ctx, TextRenderer font, List<SpyTarget> targets,
                                     int cx, int cy, int cw, int ch, float delta, boolean showCard, int cardBottom) {
        int mx = cx + cw / 2;
        int my = cy + ch / 2;
        float best = Math.min(cw, ch) * 0.22f;
        List<SpyTarget> shown = new ArrayList<>();
        List<Vector2f> points = new ArrayList<>();
        SpyTarget selected = null;
        Vector2f selectedAt = null;
        for (SpyTarget target : targets) {
            Vector2f p = anchor(target, delta);
            if (p == null || p.x < cx + 8 || p.x > cx + cw - 8 || p.y < cy + 8 || p.y > cy + ch - 8) {
                continue;
            }
            shown.add(target);
            points.add(p);
            float d = (float) Math.hypot(p.x - mx, p.y - my);
            if (d < best) {
                best = d;
                selected = target;
                selectedAt = p;
            }
        }
        String job = HackMode.jobId();
        for (int i = 0; i < shown.size(); i++) {
            SpyTarget target = shown.get(i);
            if (target == selected) {
                continue;
            }
            Vector2f p = points.get(i);
            Hud.marker(ctx, icon(target), (int) p.x, (int) p.y, color(target), false, target.sight() ? 0.9f : 0.4f);
            if (target.id().equals(job)) {
                Hud.ring(ctx, (int) p.x, (int) p.y, HackMode.progress(), ringColor());
            }
        }
        if (selected != null) {
            int x = (int) selectedAt.x;
            int y = (int) selectedAt.y;
            Hud.marker(ctx, icon(selected), x, y, color(selected), true, 1);
            if (selected.id().equals(job)) {
                Hud.ring(ctx, x, y, HackMode.progress(), ringColor());
            }
            if (showCard) {
                drawCard(ctx, font, selected, x, y, cx + cw, cardBottom);
            }
        }
        return selected == null ? null : selected.id();
    }

    /** The hack's ring: amber through a firewall, flickering red while the target fights back. */
    private static int ringColor() {
        if (HackMode.jobHeld()) {
            return System.currentTimeMillis() / 120 % 2 == 0 ? Hud.DANGER : Hud.WARN;
        }
        return HackMode.jobFirewall() ? Hud.WARN : Hud.OWNED;
    }

    /** The card next to the picked target: who or what it is, and what the number keys do. */
    private static void drawCard(DrawContext ctx, TextRenderer font, SpyTarget target, int mx, int my, int right, int bottom) {
        boolean hacking = target.id().equals(HackMode.jobId());
        List<HackMode.Action> actions = HackMode.actions(target);
        Text title = Text.literal(target.name());
        Text sub = hacking && HackMode.jobHeld() ? Text.translatable("spytech.hud.fighting")
                : hacking ? Text.translatable(HackMode.jobFirewall() ? "spytech.hud.connecting_firewall" : "spytech.hud.connecting",
                Math.round(HackMode.progress() * 100))
                : subtitle(target);
        int subColor = hacking && HackMode.jobHeld() ? (System.currentTimeMillis() / 250 % 2 == 0 ? Hud.DANGER : Hud.WARN)
                : hacking ? (HackMode.jobFirewall() ? Hud.WARN : Hud.OWNED) : Hud.MUTED;
        int w = Math.max(font.getWidth(title), font.getWidth(sub));
        for (HackMode.Action action : actions) {
            w = Math.max(w, Hud.keyHintWidth(font, "4", action.label()));
        }
        Text note = target.mine() ? Text.translatable("spytech.hud.yours")
                : !target.sight() ? Text.translatable("spytech.hud.no_sight") : null;
        if (note != null) {
            w = Math.max(w, font.getWidth(note));
        }
        w += 16;
        int rows = (target.mine() ? 0 : actions.size()) + (note != null ? 1 : 0);
        int h = 30 + (rows > 0 ? 5 + rows * 14 : 0);
        int x = mx + 14 + w > right - 4 ? mx - 14 - w : mx + 14;
        int y = Math.max(4, Math.min(my - 12, bottom - h));
        Hud.panel(ctx, x, y, w, h);
        ctx.drawText(font, title, x + 8, y + 7, Hud.TEXT, false);
        ctx.drawText(font, sub, x + 8, y + 18, subColor, false);
        if (rows == 0) {
            return;
        }
        ctx.fill(x + 8, y + 31, x + w - 8, y + 32, 0x26FFFFFF);
        int ry = y + 36;
        if (!target.mine()) {
            for (int i = 0; i < actions.size(); i++) {
                boolean usable = target.sight() || !actions.get(i).hack();
                boolean danger = actions.get(i).key().equals("overload");
                Hud.keyHint(ctx, font, String.valueOf(i + 1), actions.get(i).label(), x + 8, ry,
                        !usable ? Hud.DIM : danger ? Hud.DANGER : Hud.TEXT);
                ry += 14;
            }
        }
        if (note != null) {
            ctx.drawText(font, note, x + 8, ry + 2, target.mine() ? Hud.DIM : Hud.WARN, false);
        }
    }

    private static Text subtitle(SpyTarget target) {
        Text kind = Text.translatable("spytech.kind." + target.kind());
        int distance = (int) Math.round(Projection.camera().distanceTo(Vec3d.ofCenter(target.pos())));
        Text state;
        if (target.player()) {
            state = target.bugged() ? Text.translatable("spytech.hud.bugged") : null;
        } else if (target.door()) {
            state = target.locked() > 0
                    ? Text.translatable("spytech.hud.locked", clock(target.locked()))
                    : Text.translatable(target.open() ? "spytech.hud.open" : "spytech.hud.shut");
        } else if (target.mine()) {
            state = null;
        } else if (target.access() > 0) {
            state = Text.translatable("spytech.hud.yours_for", clock(target.access()));
        } else if (target.jammed() > 0) {
            state = Text.translatable("spytech.hud.jammed", clock(target.jammed()));
        } else {
            state = target.owner().isEmpty() ? null : Text.translatable("spytech.hud.owner", target.owner());
        }
        return state == null
                ? Text.translatable("spytech.hud.sub", kind, distance)
                : Text.translatable("spytech.hud.sub_state", kind, state, distance);
    }

    public static String clock(int seconds) {
        return seconds / 60 + ":" + String.format("%02d", seconds % 60);
    }

    // ---- Someone is hacking you ----------------------------------------------------------------

    private static void drawIntrusion(DrawContext ctx, MinecraftClient client, int w, int h) {
        TextRenderer font = client.textRenderer;
        SpyClient.Intrusion intrusion = SpyClient.intrusion();
        long now = System.currentTimeMillis();
        if (intrusion == null) {
            long since = now - SpyClient.intrusionEndedAt();
            if (since < 2_500 && client.currentScreen == null) {
                float alpha = since > 2_000 ? (2_500 - since) / 500f : 1;
                boolean blocked = SpyClient.blocked();
                Hud.toast(ctx, font, w / 2, 12, "shield", blocked ? Hud.WARN : Hud.OWNED,
                        Text.translatable(blocked ? "spytech.intrusion.blocked" : "spytech.intrusion.closed"), null, alpha);
            }
            return;
        }
        // A slow red glow at the edges of the screen.
        float pulse = 0.35f + 0.25f * (float) Math.sin(now / 320.0);
        Hud.vignette(ctx, Hud.VIGNETTE_GLOW, w, h, Hud.alpha(0xFFE0302C, pulse));

        Text title = Text.translatable("spytech.intrusion.title");
        Text source = intrusion.who().isEmpty() ? Text.translatable("spytech.intrusion.unknown")
                : Text.translatable(intrusion.firewall() ? "spytech.intrusion.source_firewall" : "spytech.intrusion.source",
                intrusion.who());
        boolean fight = SpyClient.canFightBack();
        Text hint = Text.translatable(fight ? "spytech.intrusion.fight" : "spytech.intrusion.hint");
        int hintW = fight ? Hud.keyHintWidth(font, HackMode.keyName(), hint) : font.getWidth(hint);
        int pw = Math.max(font.getWidth(title), Math.max(font.getWidth(source), hintW)) + 24 + 16;
        int x = w / 2 - pw / 2;
        int y = 12;
        Hud.panel(ctx, x, y, pw, fight ? 52 : 48);
        // The phone icon shakes a little.
        int shake = (now / 60) % 4 == 0 ? 1 : 0;
        Hud.icon(ctx, "phone", x + 9 + shake, y + 8, Hud.DANGER);
        ctx.drawText(font, title, x + 24, y + 7, Hud.TEXT, false);
        ctx.drawText(font, source, x + 24, y + 18, intrusion.firewall() ? Hud.WARN : Hud.MUTED, false);
        float p = MathHelper.clamp((now - intrusion.startedAt()) / (intrusion.ticks() * 50f), 0, 1);
        Hud.bar(ctx, x + 24, y + 30, pw - 32, p, Hud.DANGER);
        if (fight) {
            boolean on = (now / 400) % 2 == 0;
            Hud.keyHint(ctx, font, HackMode.keyName(), hint, x + 24, y + 36, on ? Hud.WARN : Hud.TEXT);
        } else {
            ctx.drawText(font, hint, x + 24, y + 36, Hud.DIM, false);
        }
    }

    // ---- Your phone is about to blow --------------------------------------------------------------

    /** Someone set your phone to self-destruct: throw it away before the count runs out. */
    private static void drawOverheat(DrawContext ctx, MinecraftClient client, int w, int h) {
        TextRenderer font = client.textRenderer;
        long now = System.currentTimeMillis();
        SpyClient.Overheat heat = SpyClient.overheat();
        if (heat == null) {
            long since = now - SpyClient.overheatEndedAt();
            if (since < 2_500 && client.currentScreen == null && SpyClient.overheatSaved()) {
                float alpha = since > 2_000 ? (2_500 - since) / 500f : 1;
                boolean cooled = SpyClient.overheatDefused();
                Hud.toast(ctx, font, w / 2, 12, cooled ? "shield" : "check", cooled ? Hud.WARN : Hud.OWNED,
                        Text.translatable(cooled ? "spytech.overheat.defused" : "spytech.overheat.saved"), null, alpha);
            }
            return;
        }
        long left = Math.max(0, heat.endsAt() - now);
        float pulse = 0.5f + 0.3f * (float) Math.sin(now / 90.0);
        Hud.vignette(ctx, Hud.VIGNETTE_GLOW, w, h, Hud.alpha(0xFFF08030, pulse));
        Text title = Text.translatable("spytech.overheat.title");
        Text detail = SpyClient.canFightBack()
                ? Text.translatable("spytech.overheat.detail_fight", client.options.dropKey.getBoundKeyLocalizedText(), HackMode.keyName())
                : Text.translatable("spytech.overheat.detail", client.options.dropKey.getBoundKeyLocalizedText());
        String seconds = String.valueOf((int) Math.ceil(left / 1000.0));
        int pw = Math.max(font.getWidth(title) + 8 + font.getWidth(seconds), font.getWidth(detail)) + 24 + 16;
        int x = w / 2 - pw / 2;
        int y = SpyClient.intrusion() != null ? 66 : 12;
        Hud.panel(ctx, x, y, pw, 40);
        int shake = (now / 40) % 3 == 0 ? 1 : (now / 40) % 3 == 1 ? -1 : 0;
        Hud.icon(ctx, "phone", x + 9 + shake, y + 8, Hud.DANGER);
        ctx.drawText(font, title, x + 24, y + 7, Hud.TEXT, false);
        ctx.drawText(font, seconds, x + pw - 9 - font.getWidth(seconds), y + 7, Hud.DANGER, false);
        ctx.drawText(font, detail, x + 24, y + 18, Hud.WARN, false);
        float total = Math.max(1, heat.endsAt() - heat.startedAt());
        Hud.bar(ctx, x + 24, y + 31, pw - 32, 1 - MathHelper.clamp(left / total, 0, 1), Hud.DANGER);
    }

    // ---- A satellite strike is coming ------------------------------------------------------------

    /**
     * When a strike is about to land near you: a card with how long is left and whether you're
     * inside the blast, and a red glow at the edges while you are.
     */
    private static void drawStrike(DrawContext ctx, MinecraftClient client, int w, int h) {
        TextRenderer font = client.textRenderer;
        long now = System.currentTimeMillis();
        SpyClient.IncomingStrike nearest = null;
        double nearestEdge = Double.MAX_VALUE;
        for (SpyClient.IncomingStrike strike : SpyClient.strikes()) {
            if (now > strike.landsAt()) {
                continue;
            }
            double dx = client.player.getX() - (strike.x() + 0.5);
            double dz = client.player.getZ() - (strike.z() + 0.5);
            double edge = Math.sqrt(dx * dx + dz * dz) - (strike.radius() + 1);
            // Whoever fired only gets a card if they're standing in it.
            if ((!strike.mine() || edge <= 0) && edge < nearestEdge) {
                nearest = strike;
                nearestEdge = edge;
            }
        }
        if (nearest == null) {
            return;
        }
        boolean inside = nearestEdge <= 0;
        if (inside) {
            float pulse = 0.45f + 0.3f * (float) Math.sin(now / 110.0);
            Hud.vignette(ctx, Hud.VIGNETTE_GLOW, w, h, Hud.alpha(0xFFE0302C, pulse));
        }
        long left = nearest.landsAt() - now;
        Text title = Text.translatable("spytech.strike.title");
        Text detail = inside
                ? Text.translatable("spytech.strike.inside", (int) Math.ceil(-nearestEdge) + 1)
                : Text.translatable("spytech.strike.near", (int) Math.ceil(nearestEdge));
        String seconds = String.valueOf((int) Math.ceil(left / 1000.0));
        int pw = Math.max(font.getWidth(title) + 8 + font.getWidth(seconds), font.getWidth(detail)) + 24 + 16;
        int x = w / 2 - pw / 2;
        int y = SpyClient.intrusion() != null ? 66 : 12;
        Hud.panel(ctx, x, y, pw, 40);
        Hud.icon(ctx, "satellite", x + 9, y + 8, Hud.DANGER);
        ctx.drawText(font, title, x + 24, y + 7, Hud.TEXT, false);
        ctx.drawText(font, seconds, x + pw - 9 - font.getWidth(seconds), y + 7, Hud.DANGER, false);
        ctx.drawText(font, detail, x + 24, y + 18, inside ? Hud.DANGER : Hud.MUTED, false);
        float total = Math.max(1, nearest.landsAt() - nearest.startedAt());
        Hud.bar(ctx, x + 24, y + 31, pw - 32, 1 - MathHelper.clamp(left / total, 0, 1), Hud.DANGER);
    }

    // ---- Phones you track ----------------------------------------------------------------------

    private static void drawTracking(DrawContext ctx, MinecraftClient client, int w, int h) {
        Map<UUID, Tracking.Tracked> tracked = Tracking.tracked();
        if (tracked.isEmpty()) {
            return;
        }
        TextRenderer font = client.textRenderer;
        for (Tracking.Tracked t : tracked.values()) {
            if (t.pos == null || t.dimension != client.world.getRegistryKey()) {
                continue;
            }
            Vector2f p = Projection.project(t.pos.add(0, 2.3, 0));
            int distance = (int) client.player.getEyePos().distanceTo(t.pos);
            Text label = Text.translatable("spytech.hud.tracked", t.name, distance);
            boolean onScreen = p != null && p.x > 16 && p.x < w - 16 && p.y > 16 && p.y < h - 30;
            if (onScreen) {
                Hud.icon(ctx, "pin", (int) p.x - 4, (int) p.y - 9, Hud.OWNED);
                ctx.drawCenteredTextWithShadow(font, label, (int) p.x, (int) p.y + 3, Hud.TEXT);
                continue;
            }
            // Off screen: a chevron on the edge, pointing the way to turn.
            double dx;
            double dy;
            if (p != null) {
                dx = p.x - w / 2f;
                dy = p.y - h / 2f;
            } else {
                Vec3d to = t.pos.subtract(client.player.getPos());
                double rad = Math.toRadians(MathHelper.wrapDegrees(
                        (float) Math.toDegrees(Math.atan2(to.z, to.x)) - 90 - client.player.getYaw()));
                dx = Math.sin(rad) >= 0 ? 1 : -1;
                dy = 0;
            }
            double scale = Math.min((w / 2.0 - 24) / Math.max(1e-6, Math.abs(dx)), (h / 2.0 - 40) / Math.max(1e-6, Math.abs(dy)));
            int x = (int) (w / 2 + dx * scale);
            int y = (int) (h / 2 + dy * scale);
            ctx.getMatrices().push();
            ctx.getMatrices().translate(x, y, 0);
            ctx.getMatrices().multiply(RotationAxis.POSITIVE_Z.rotation((float) Math.atan2(dy, dx) + (float) Math.PI / 2));
            Hud.icon(ctx, "chevron", -5, -5, Hud.OWNED);
            ctx.getMatrices().pop();
            int tw = font.getWidth(label);
            int lx = MathHelper.clamp(x - tw / 2, 4, w - tw - 4);
            int ly = y + (dy > 0 ? -16 : 9);
            ctx.drawTextWithShadow(font, label, lx, ly, Hud.TEXT);
        }
    }
}
