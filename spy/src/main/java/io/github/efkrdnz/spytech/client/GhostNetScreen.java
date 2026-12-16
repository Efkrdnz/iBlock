package io.github.efkrdnz.spytech.client;

import io.github.efkrdnz.blockphone.client.screen.ModernIcons;
import io.github.efkrdnz.blockphone.client.screen.ModernUi;
import io.github.efkrdnz.blockphone.client.screen.PhoneText;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import io.github.efkrdnz.blockphone.client.screen.PhoneSounds;
import io.github.efkrdnz.blockphone.client.screen.PixelButton;
import io.github.efkrdnz.blockphone.client.screen.ScrollingAppScreen;
import io.github.efkrdnz.spytech.item.SpyItems;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;
import org.jetbrains.annotations.Nullable;

/**
 * The GhostNet app: the phones you bugged (see through their eyes, ring them, track them),
 * the cameras and MinePros you hijacked, and your own phone's security: a scan for bugs and
 * a log of every attack on it.
 */
public class GhostNetScreen extends ScrollingAppScreen {
    public static final int ACCENT = 0xFF2E7D5B;
    private static final String[] REFRESH = {
            ".ooo.",
            "o...o",
            "o..oo",
            "o....",
            ".ooo.",
    };
    private static final long SCAN_MS = 3_000;

    private record Bug(UUID id, String name, boolean online, int distance) {
    }

    private record LogLine(long time, String kind, String who, String what) {
    }

    private final List<Bug> bugs = new ArrayList<>();
    private final List<SpyTarget> hijacked = new ArrayList<>();
    private final List<LogLine> log = new ArrayList<>();
    private boolean loaded;
    @Nullable
    private Text status;
    private long scanStartedAt;
    @Nullable
    private Text scanResult;

    /** Only your own phone's security: the Security app of a phone that isn't jailbroken. */
    private final boolean securityOnly;

    public GhostNetScreen(Screen parent) {
        this(parent, false);
    }

    public static GhostNetScreen security(Screen parent) {
        return new GhostNetScreen(parent, true);
    }

    private GhostNetScreen(Screen parent, boolean securityOnly) {
        super(Text.translatable(securityOnly ? "app.spytech.security" : "app.spytech.ghostnet"), parent, ACCENT);
        this.securityOnly = securityOnly;
        addTitleButton(REFRESH, this::load);
    }

    @Override
    protected void init() {
        super.init();
        load();
        SpyClient.seen();
    }

    private void load() {
        if (!SpyClient.available()) {
            status = Text.translatable("spytech.error.unavailable");
            return;
        }
        if (securityOnly) {
            loaded = true;
        } else {
            loadHacker();
        }
        SpyClient.request("log", new JsonObject()).whenComplete((json, error) -> client.execute(() -> {
            if (error == null) {
                log.clear();
                for (JsonElement e : json.getAsJsonArray("log")) {
                    JsonObject l = e.getAsJsonObject();
                    log.add(new LogLine(l.get("time").getAsLong(), l.get("kind").getAsString(),
                            l.get("who").getAsString(), l.get("what").getAsString()));
                }
            }
        }));
    }

    /** What a jailbroken phone also shows: bugged phones and hijacked devices. */
    private void loadHacker() {
        SpyClient.request("bugs", new JsonObject()).whenComplete((json, error) -> client.execute(() -> {
            if (error != null) {
                status = SpyException.describe(error);
                return;
            }
            bugs.clear();
            for (JsonElement e : json.getAsJsonArray("bugs")) {
                JsonObject b = e.getAsJsonObject();
                bugs.add(new Bug(UUID.fromString(b.get("id").getAsString()), b.get("name").getAsString(),
                        b.get("online").getAsBoolean(), b.has("distance") ? b.get("distance").getAsInt() : -1));
            }
            loaded = true;
            status = null;
        }));
        SpyClient.request("access", new JsonObject()).whenComplete((json, error) -> client.execute(() -> {
            if (error == null) {
                hijacked.clear();
                for (JsonElement e : json.getAsJsonArray("devices")) {
                    hijacked.add(SpyTarget.of(e.getAsJsonObject()));
                }
            }
        }));
    }

    @Override
    protected int titleLeftInset() {
        return frame.modern() ? 14 : 0;
    }

    @Override
    protected void renderFixed(DrawContext ctx, int mouseX, int mouseY) {
        if (frame.modern()) ModernIcons.title(ctx, securityOnly ? SpyClient.SECURITY_APP : SpyClient.APP, titleX(), titleY());
    }

    @Override
    protected void renderScreenBackground(DrawContext ctx) {
        if (frame.modern()) {
            ctx.fillGradient(frame.screenLeft(), frame.screenTop(), frame.screenRight(), frame.screenBottom(),
                    securityOnly ? 0xFF132E54 : 0xFF103737, 0xFF091422);
        } else {
            super.renderScreenBackground(ctx);
        }
    }

    @Override
    protected int drawHeading(DrawContext ctx, Text text, int x, int y) {
        if (!frame.modern()) return super.drawHeading(ctx, text, x, y);
        int tint = securityOnly ? 0xFF97CDFF : 0xFF87E9D2;
        ModernUi.round(ctx, x, y + 4, 3, 7, 1, tint);
        ctx.drawText(textRenderer, PhoneText.fit(textRenderer, text.getString(), frame.screenWidth() - 14),
                x + 6, y + 3, tint, false);
        return 14;
    }

    private void card(DrawContext ctx, int left, int top, int width, int h, boolean hover) {
        if (frame.modern()) {
            int bg = securityOnly ? 0xFF1A3B65 : hover ? 0xFF21515C : 0xFF14303D;
            ModernUi.round(ctx, left + 4, top, width - 8, h, 6, bg);
            ModernUi.stroke(ctx, left + 4, top, width - 8, h, 6, securityOnly ? 0xFF375988 : 0xFF276071);
        } else {
            ctx.fill(left + 4, top, left + width - 4, top + h, hover ? 0xFF1C2A22 : CARD);
        }
    }

    @Override
    protected int renderScrolled(DrawContext ctx, int left, int top, int width, int mouseX, int mouseY) {
        int y = top + 4;
        boolean chip = client.player != null && SpyItems.carries(client.player, SpyItems.GHOSTNET_CHIP);
        boolean firewall = client.player != null && SpyItems.carries(client.player, SpyItems.FIREWALL_CHIP);

        if (securityOnly) {
            // Only the Firewall Chip matters to a phone that isn't jailbroken.
            card(ctx, left, y, width, 22, false);
            Hud.icon(ctx, "shield", left + 9, y + 6, firewall ? Hud.WARN : Hud.DIM);
            ctx.drawText(textRenderer, Text.translatable(firewall ? "spytech.app.firewall_on" : "spytech.app.firewall_off"),
                    left + 23, y + 7, firewall ? TEXT : MUTED, false);
            y += 26;
        } else {
            // Status: what you carry.
            card(ctx, left, y, width, 40, false);
            Hud.icon(ctx, "chip", left + 9, y + 6, chip ? Hud.OWNED : Hud.DIM);
            ctx.drawText(textRenderer, Text.translatable(chip ? "spytech.app.chip_ok" : "spytech.app.chip_missing"),
                    left + 23, y + 7, chip ? TEXT : MUTED, false);
            Hud.icon(ctx, "shield", left + 9, y + 23, firewall ? Hud.WARN : Hud.DIM);
            ctx.drawText(textRenderer, Text.translatable(firewall ? "spytech.app.firewall_on" : "spytech.app.firewall_off"),
                    left + 23, y + 24, firewall ? TEXT : MUTED, false);
            y += 44;
            if (chip) {
                y += drawWrapped(ctx, Text.translatable("spytech.app.hack_key", HackMode.keyName()), left + 5, y, width - 10, MUTED) + 6;
            }

            // Bugged phones.
            y += drawHeading(ctx, Text.translatable("spytech.app.bugs"), left + 4, y);
            if (status != null) {
                y += drawWrapped(ctx, status, left + 5, y + 2, width - 10, 0xFFD06060) + 8;
            } else if (loaded && bugs.isEmpty()) {
                y += drawWrapped(ctx, Text.translatable("spytech.app.no_bugs", HackMode.keyName()), left + 5, y + 2, width - 10, MUTED) + 8;
            }
            for (Bug bug : new ArrayList<>(bugs)) {
                y = drawBug(ctx, bug, left, y, width, mouseX, mouseY);
            }

            // Hijacked devices.
            if (!hijacked.isEmpty()) {
                y += 4;
                y += drawHeading(ctx, Text.translatable("spytech.app.hijacked"), left + 4, y);
                for (SpyTarget device : new ArrayList<>(hijacked)) {
                    int rowH = 26;
                    if (visible(y, rowH)) {
                        boolean hover = hovered(left + 4, y, width - 8, rowH - 2, mouseX, mouseY);
                        card(ctx, left, y, width, rowH - 2, hover);
                        Hud.icon(ctx, HackOverlay.icon(device), left + 7, y + 3, Hud.OWNED);
                        String left2 = HackOverlay.clock(device.access());
                        String label = frame.modern() ? PhoneText.fit(textRenderer, device.name(), width - 31 - textRenderer.getWidth(left2))
                                : device.name();
                        ctx.drawText(textRenderer, label, left + 20, y + 4, TEXT, false);
                        ctx.drawText(textRenderer, Text.translatable("spytech.app.hijacked_line",
                                Text.translatable("spytech.kind." + device.kind()), device.owner()), left + 20, y + 14, MUTED, false);
                        ctx.drawText(textRenderer, left2, left + width - 9 - textRenderer.getWidth(left2), y + 4, Hud.OWNED, false);
                    }
                    hit(left + 4, y, width - 8, rowH - 2, () -> HackMode.watch(device, this));
                    y += rowH;
                }
            }

            // Satellite.
            y += 4;
            y += drawHeading(ctx, Text.translatable("spytech.app.satellite"), left + 4, y);
            boolean uplink = client.player != null && SpyItems.carries(client.player, SpyItems.SATELLITE_UPLINK);
            if (uplink) {
                PixelButton open = new PixelButton(left + 8, y, width - 16, 14);
                open.draw(ctx, textRenderer, Text.translatable("spytech.app.open_map"), 0xFF7A3030,
                        hovered(open.x(), open.y(), open.width(), open.height(), mouseX, mouseY) ? mouseX : -1, mouseY);
                hit(open.x(), open.y(), open.width(), open.height(), () -> {
                    PhoneSounds.click();
                    client.setScreen(new SatelliteScreen(this));
                });
                y += 18;
            } else {
                Hud.icon(ctx, "satellite", left + 6, y + 1, Hud.DIM);
                y += Math.max(12, drawWrapped(ctx, Text.translatable("spytech.app.no_uplink"), left + 19, y + 2, width - 24, MUTED)) + 6;
            }

        }

        // Your phone's security.
        y += 4;
        y += drawHeading(ctx, Text.translatable("spytech.app.security"), left + 4, y);
        long now = System.currentTimeMillis();
        boolean scanning = scanStartedAt > 0 && now - scanStartedAt < SCAN_MS;
        PixelButton scan = new PixelButton(left + 8, y, width - 16, 14);
        Text scanLabel = scanning
                ? Text.translatable("spytech.app.scanning", (int) ((now - scanStartedAt) * 100 / SCAN_MS))
                : Text.translatable("spytech.app.scan");
        scan.draw(ctx, textRenderer, scanLabel, scanning ? 0xFF2A5A40 : ACCENT,
                hovered(scan.x(), scan.y(), scan.width(), scan.height(), mouseX, mouseY) ? mouseX : -1, mouseY);
        if (scanning) {
            ctx.fill(scan.x(), scan.y() + scan.height() - 2, scan.x() + (int) (scan.width() * (now - scanStartedAt) / (double) SCAN_MS),
                    scan.y() + scan.height(), Hud.OWNED);
        }
        hit(scan.x(), scan.y(), scan.width(), scan.height(), this::startScan);
        y += 18;
        if (firewall) {
            PixelButton practice = new PixelButton(left + 8, y, width - 16, 14);
            practice.draw(ctx, textRenderer, Text.translatable("spytech.app.practice"), 0xFF8A5A1E,
                    hovered(practice.x(), practice.y(), practice.width(), practice.height(), mouseX, mouseY) ? mouseX : -1, mouseY);
            hit(practice.x(), practice.y(), practice.width(), practice.height(), () -> {
                PhoneSounds.click();
                client.setScreen(FirewallScreen.phonePractice(this));
            });
            y += 18;
        }
        if (scanStartedAt > 0 && !scanning && scanResult == null) {
            finishScan();
        }
        if (scanResult != null) {
            y += drawWrapped(ctx, scanResult, left + 5, y, width - 10, TEXT) + 4;
        }
        y += 2;
        if (log.isEmpty()) {
            y += drawWrapped(ctx, Text.translatable("spytech.app.log_empty"), left + 5, y, width - 10, MUTED) + 6;
        }
        for (LogLine line : log) {
            boolean cleaned = line.kind().equals("bug_removed") || line.kind().equals("blocked");
            if (line.kind().equals("phone_blown")) {
                Hud.icon(ctx, "phone", left + 6, y, Hud.DANGER);
                y += drawWrapped(ctx, describe(line), left + 19, y, width - 24, TEXT);
                ctx.drawText(textRenderer, ago(now - line.time()), left + 19, y, MUTED, false);
                y += 14;
                continue;
            }
            Hud.icon(ctx, cleaned ? "check" : "warn", left + 6, y, cleaned ? Hud.OWNED : Hud.WARN);
            y += drawWrapped(ctx, describe(line), left + 19, y, width - 24, TEXT);
            ctx.drawText(textRenderer, ago(now - line.time()), left + 19, y, MUTED, false);
            y += 14;
        }
        return y - top + 4;
    }

    private int drawBug(DrawContext ctx, Bug bug, int left, int y, int width, int mouseX, int mouseY) {
        int cardH = 65;
        if (visible(y, cardH)) {
            card(ctx, left, y, width, cardH - 2, false);
            Hud.icon(ctx, "phone", left + 7, y + 3, bug.online() ? Hud.OWNED : Hud.DIM);
            Text where = !bug.online() ? Text.translatable("spytech.app.offline")
                    : bug.distance() >= 0 ? Text.translatable("spytech.app.distance", bug.distance())
                    : Text.translatable("spytech.app.elsewhere");
            String label = frame.modern() ? PhoneText.fit(textRenderer, bug.name(), width - 31 - textRenderer.getWidth(where))
                    : bug.name();
            ctx.drawText(textRenderer, label, left + 20, y + 4, TEXT, false);
            ctx.drawText(textRenderer, where, left + width - 8 - textRenderer.getWidth(where), y + 4, MUTED, false);
        }
        SpyTarget target = asTarget(bug);
        int bw = (width - 20) / 2;
        String[] keys = {"eyes", "ring", Tracking.tracking(bug.id()) ? "untrack" : "track", "unbug"};
        for (int i = 0; i < 4; i++) {
            int bx = left + 8 + (i % 2) * (bw + 4);
            int by = y + 16 + (i / 2) * 15;
            PixelButton button = new PixelButton(bx, by, bw, 13);
            boolean usable = bug.online() || keys[i].equals("unbug") || keys[i].equals("untrack");
            if (visible(by, 13)) {
                int color = keys[i].equals("unbug") ? 0xFF7A3030 : usable ? 0xFF245A3C : 0xFF3A3A44;
                button.draw(ctx, textRenderer, Text.translatable("spytech.action." + keys[i]), color,
                        hovered(bx, by, bw, 13, mouseX, mouseY) ? mouseX : -1, mouseY);
            }
            String key = keys[i];
            hit(bx, by, bw, 13, () -> {
                PhoneSounds.click();
                switch (key) {
                    case "untrack" -> Tracking.stop(bug.id());
                    case "unbug" -> {
                        HackMode.act(target, new HackMode.Action("unbug", false), null);
                        bugs.remove(bug);
                    }
                    default -> {
                        if (usable) {
                            HackMode.act(target, new HackMode.Action(key, false), null);
                        }
                    }
                }
            });
        }
        // Self-destruct, on its own row: it needs you to see them, like any hack.
        int sy = y + 46;
        PixelButton boom = new PixelButton(left + 8, sy, width - 16, 13);
        if (visible(sy, 13)) {
            boom.draw(ctx, textRenderer, Text.translatable("spytech.action.overload"), bug.online() ? 0xFF8A2A24 : 0xFF3A3A44,
                    hovered(boom.x(), boom.y(), boom.width(), boom.height(), mouseX, mouseY) ? mouseX : -1, mouseY);
        }
        hit(boom.x(), boom.y(), boom.width(), boom.height(), () -> {
            if (bug.online()) {
                PhoneSounds.click();
                HackMode.act(target, new HackMode.Action("overload", true), null);
            }
        });
        return y + cardH;
    }

    private static SpyTarget asTarget(Bug bug) {
        JsonObject json = new JsonObject();
        json.addProperty("kind", "player");
        json.addProperty("id", bug.id().toString());
        json.addProperty("name", bug.name());
        json.addProperty("bugged", true);
        json.addProperty("x", 0);
        json.addProperty("y", 0);
        json.addProperty("z", 0);
        return SpyTarget.of(json);
    }

    private void startScan() {
        if (scanStartedAt > 0 && System.currentTimeMillis() - scanStartedAt < SCAN_MS) {
            return;
        }
        scanStartedAt = System.currentTimeMillis();
        scanResult = null;
    }

    /** The scan bar filled up: ask the server to clean the phone. */
    private void finishScan() {
        scanResult = Text.translatable("spytech.app.scan_wait");
        SpyClient.request("phone_scan", new JsonObject()).whenComplete((json, error) -> client.execute(() -> {
            if (error != null) {
                scanResult = SpyException.describe(error);
                return;
            }
            int removed = json.get("removed").getAsInt();
            if (removed == 0) {
                scanResult = Text.translatable("spytech.app.scan_clean");
            } else {
                List<String> names = new ArrayList<>();
                for (JsonElement by : json.getAsJsonArray("by")) {
                    if (!by.getAsString().isEmpty()) {
                        names.add(by.getAsString());
                    }
                }
                scanResult = names.isEmpty()
                        ? Text.translatable("spytech.app.scan_found", removed)
                        : Text.translatable("spytech.app.scan_found_by", removed, String.join(", ", names));
            }
            load();
        }));
    }

    private static Text describe(LogLine line) {
        Text who = line.who().isEmpty() ? Text.translatable("spytech.app.someone") : Text.literal(line.who());
        return switch (line.kind()) {
            case "intrusion" -> Text.translatable("spytech.log.intrusion", who);
            case "bug_removed" -> Text.translatable("spytech.log.bug_removed", who);
            case "blocked" -> Text.translatable("spytech.log.blocked", who);
            case "phone_blown" -> Text.translatable("spytech.log.phone_blown");
            default -> {
                String[] parts = line.what().split("\\|", 2);
                yield Text.translatable("spytech.log.device." + parts[0], parts.length > 1 ? parts[1] : "");
            }
        };
    }

    private static Text ago(long ms) {
        long minutes = ms / 60_000;
        if (minutes < 1) {
            return Text.translatable("spytech.app.just_now");
        }
        if (minutes < 60) {
            return Text.translatable("spytech.app.minutes_ago", minutes);
        }
        long hours = minutes / 60;
        return hours < 48 ? Text.translatable("spytech.app.hours_ago", hours) : Text.translatable("spytech.app.days_ago", hours / 24);
    }
}
