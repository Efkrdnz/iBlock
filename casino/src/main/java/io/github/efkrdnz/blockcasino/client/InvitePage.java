package io.github.efkrdnz.blockcasino.client;

import io.github.efkrdnz.blockphone.client.api.PhoneAppearance;
import io.github.efkrdnz.blockphone.client.screen.ModernUi;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;

/** Players on the server now, to invite to your table; back returns to the table. */
public class InvitePage extends CasinoPage {
    private static final int X = 64;
    private static final int W = CasinoScreen.CANVAS_W - 2 * X;
    private static final int Y = 40;
    private static final int ROW_H = 20;
    private static final int ROWS = 8;

    private final CasinoPage table;
    private final List<JsonObject> players = new ArrayList<>();
    private boolean loaded;
    private boolean busy;
    private int scroll;

    public InvitePage(CasinoScreen screen, CasinoPage table) {
        super(screen);
        this.table = table;
        load();
    }

    @Override
    public Text title() {
        return Text.translatable("casino.blockcasino.invite");
    }

    private void load() {
        CasinoClient.request("players", new JsonObject()).whenComplete((json, error) -> client.execute(() -> {
            if (error != null) {
                screen.flash(CasinoException.describe(error));
                return;
            }
            loaded = true;
            players.clear();
            for (var entry : json.getAsJsonArray("players")) {
                players.add(entry.getAsJsonObject());
            }
            players.sort((a, b) -> a.get("name").getAsString().compareToIgnoreCase(b.get("name").getAsString()));
        }));
    }

    private void invite(JsonObject player) {
        if (busy) {
            return;
        }
        busy = true;
        screen.play(SoundEvents.UI_BUTTON_CLICK.value(), 1);
        JsonObject args = new JsonObject();
        args.addProperty("to", player.get("id").getAsString());
        CasinoClient.request("room_invite", args).whenComplete((json, error) -> client.execute(() -> {
            busy = false;
            if (error != null) {
                screen.flash(CasinoException.describe(error));
                return;
            }
            player.addProperty("invited", true);
            screen.flash(Text.translatable("casino.blockcasino.invite.sent", json.get("name").getAsString()));
        }));
    }

    @Override
    public boolean back() {
        screen.show(table);
        return true;
    }

    @Override
    public void renderBackground(DrawContext ctx, int x, int y, int width, int height) {
        Parlor.wall(ctx, x, y, width, height);
    }

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        if (CasinoClient.room() == null) {
            // The table closed meanwhile.
            screen.show(new RoomsPage(screen));
            return;
        }
        Parlor.neon(ctx, font, Text.translatable("casino.blockcasino.invite.title_page"), CasinoScreen.CANVAS_W / 2, 8, 1.5f);
        int y = Y;
        if (players.isEmpty()) {
            Text empty = Text.translatable(loaded ? "casino.blockcasino.invite.nobody" : "casino.blockcasino.loading");
            centered(ctx, empty, CasinoScreen.CANVAS_W / 2, y + 30, 0xFF9A8E7C);
            return;
        }
        int rows = Math.min(ROWS, players.size());
        scroll = Math.max(0, Math.min(scroll, players.size() - rows));
        for (int i = 0; i < rows; i++) {
            JsonObject player = players.get(i + scroll);
            Shapes.rounded(ctx, X, y, X + W, y + ROW_H, 0xE0140A0C);
            if (PhoneAppearance.modern()) {
                int tint = player.get("here").getAsBoolean() ? 0xFF70F5DC : 0xFF8BB3E8;
                ModernUi.round(ctx, X + 3, y + 6, 2, ROW_H - 12, 1, tint);
            }
            ctx.drawText(font, player.get("name").getAsString(), X + 8, y + 6, 0xFFFFFFFF, true);
            if (player.get("here").getAsBoolean()) {
                Text here = Text.translatable("casino.blockcasino.invite.here");
                ctx.drawText(font, here, X + W - 8 - font.getWidth(here), y + 6, 0xFF7CE0A0, false);
            } else {
                boolean invited = player.get("invited").getAsBoolean();
                button(ctx, X + W - 64, y + 3, 58, Text.translatable(invited ? "casino.blockcasino.invite.again" : "casino.blockcasino.invite.send"),
                        invited ? 0xFF5A4A42 : 0xFF1F8A4C, !busy, mouseX, mouseY, () -> invite(player));
            }
            y += ROW_H + 2;
        }
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double amount) {
        scroll -= (int) Math.signum(amount);
        return true;
    }
}
