package io.github.efkrdnz.blockphone.client.gallery;

import io.github.efkrdnz.blockphone.client.api.PhoneApp;
import io.github.efkrdnz.blockphone.client.api.PhoneApps;
import io.github.efkrdnz.blockphone.client.screen.ModernIcons;
import io.github.efkrdnz.blockphone.client.screen.ModernUi;
import io.github.efkrdnz.blockphone.client.screen.PhoneText;
import io.github.efkrdnz.blockphone.client.screen.ScrollingAppScreen;
import io.github.efkrdnz.blockphone.net.PhotoTransfer;
import java.lang.ref.WeakReference;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.BiFunction;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.Util;
import static io.github.efkrdnz.blockphone.client.gallery.NearbyClient.label;

/** Sky's private sharing options. The Browser Post action stays available in the viewer. */
public final class ShareSheet extends ScrollingAppScreen {
    private static BiFunction<Screen, Path, Screen> messagePicker;
    private static WeakReference<ShareSheet> pending = new WeakReference<>(null);
    private final Path file;
    private final List<Person> people = new ArrayList<>();
    private String query;
    private boolean browsing;
    private boolean waiting;
    private boolean finalizing;
    private Text status;
    private long nextQuery;

    private record Person(String id, String name) {}

    public static void messages(BiFunction<Screen, Path, Screen> picker) {
        messagePicker = picker;
    }

    public ShareSheet(Screen parent, Path file) {
        super(label("title"), parent, ModernUi.colors().blue());
        this.file = file;
    }

    @Override protected boolean lightContent() { return true; }

    private void nearby() {
        if (Util.getMeasuringTimeMs() < nextQuery) return;
        browsing = true;
        people.clear();
        scroll = 0;
        if (!NearbyClient.online()) {
            status = label("unavailable");
            return;
        }
        nextQuery = Util.getMeasuringTimeMs() + 1200;
        query = UUID.randomUUID().toString();
        pending = new WeakReference<>(this);
        status = label("looking");
        NearbyClient.list(query);
    }

    static void deliverList(String token, String list) {
        ShareSheet sheet = pending.get();
        if (sheet != null) sheet.players(token, list);
    }

    void players(String token, String list) {
        if (!token.equals(query) || !browsing || waiting) return;
        query = null;
        people.clear();
        for (String row : list.split("\n")) {
            if (row.length() > 37 && row.charAt(36) == ':') people.add(new Person(row.substring(0, 36), row.substring(37)));
        }
        status = people.isEmpty() ? label("empty", PhotoTransfer.RANGE) : null;
    }

    void progress(Text message) {
        status = message;
    }

    void finishing() {
        finalizing = true;
        status = Text.translatable("gallery.blockphone.loading");
    }

    void result(Text message) {
        finalizing = false;
        waiting = false;
        status = message;
    }

    @Override
    protected int renderScrolled(DrawContext ctx, int left, int top, int width, int mx, int my) {
        int x = left + 5, w = width - 10, y = top + 6;
        ModernUi.round(ctx, left + width / 2 - 11, y, 22, 2, 1, 0xFFB9C6D8);
        y += 8;
        if (!browsing) {
            PhoneApp app = PhoneApps.get(Identifier.of("blocksocial", "messages"));
            if (messagePicker != null && app != null && app.available()) {
                row(ctx, x, y, w, app.name(), mx, my, () -> client.setScreen(messagePicker.apply(this, file)));
                ModernIcons.draw(ctx, app, x + 5, y + 5, 18);
                y += 32;
            }
            row(ctx, x, y, w, label("nearby"), mx, my, this::nearby);
            ModernUi.round(ctx, x + 5, y + 5, 18, 18, 9, ModernUi.ACTION);
            for (int i = 2; i <= 6; i += 2) {
                ModernUi.stroke(ctx, x + 14 - i, y + 14 - i, i * 2, i * 2, i, 0xFFFFFFFF);
            }
            y += 34;
            y += drawWrapped(ctx, label("hint", PhotoTransfer.RANGE), x + 2, y, w - 4, ModernUi.colors().muted());
        } else {
            if (status != null) y += drawWrapped(ctx, status, x + 2, y, w - 4, ModernUi.colors().muted()) + 5;
            if (!waiting) {
                for (Person person : people) {
                    row(ctx, x, y, w, Text.literal(person.name()), mx, my, () -> {
                        if (waiting) return;
                        waiting = true;
                        status = label("waiting", person.name());
                        people.clear();
                        scroll = 0;
                        NearbyClient.offer(this, file, person.id(), person.name());
                    });
                    ModernUi.round(ctx, x + 5, y + 5, 18, 18, 9, ModernUi.ACTION);
                    ctx.drawText(textRenderer, person.name().substring(0, 1), x + 11, y + 10, 0xFFFFFFFF, false);
                    y += 31;
                }
                action(ctx, x, y, w, label("refresh"), mx, my, this::nearby);
                y += 20;
            }
        }
        if (!finalizing) action(ctx, x, y + 5, w, label(waiting ? "cancel" : "back"), mx, my, this::close);
        return y + 28 - top;
    }

    private void row(DrawContext ctx, int x, int y, int w, Text text, int mx, int my, Runnable action) {
        if (!visible(y, 28)) return;
        ModernUi.round(ctx, x, y, w, 28, 8, hovered(x, y, w, 28, mx, my) ? ModernUi.colors().tint() : ModernUi.colors().card());
        ctx.drawText(textRenderer, PhoneText.fit(textRenderer, text.getString(), w - 39), x + 28, y + 10, ModernUi.colors().ink(), false);
        ModernIcons.Symbol.FORWARD.draw(ctx, x + w - 12, y + 9, 10, ModernUi.colors().blue());
        hit(x, y, w, 28, action);
    }

    private void action(DrawContext ctx, int x, int y, int w, Text text, int mx, int my, Runnable action) {
        ModernUi.round(ctx, x, y, w, 18, 8, hovered(x, y, w, 18, mx, my) ? ModernUi.colors().tint() : ModernUi.colors().card());
        PhoneText.drawCenteredFitted(ctx, textRenderer, text, x + w / 2, y + 5, w - 6, ModernUi.colors().blue(), false);
        hit(x, y, w, 18, action);
    }

    @Override public void close() {
        if (finalizing) return;
        if (waiting) NearbyClient.cancel(this);
        if (browsing) {
            browsing = false;
            query = null;
            scroll = 0;
            return;
        }
        super.close();
    }

    @Override public void removed() {
        if (waiting) NearbyClient.cancel(this);
        super.removed();
    }
}
