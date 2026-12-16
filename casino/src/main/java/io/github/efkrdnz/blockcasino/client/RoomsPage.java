package io.github.efkrdnz.blockcasino.client;

import io.github.efkrdnz.blockphone.client.api.PhoneAppearance;
import io.github.efkrdnz.blockphone.client.screen.ModernUi;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Util;
import net.minecraft.util.math.RotationAxis;
import io.github.efkrdnz.blockcasino.game.Cards;

/**
 * Tables with friends: start one (open to everyone on the server, or only to friends you
 * invite), or sit down at one you can see. Invitations are marked in gold.
 */
public class RoomsPage extends CasinoPage {
    private static final int LIST_X = 168;
    private static final int LIST_W = CasinoScreen.CANVAS_W - LIST_X - 12;
    private static final int LIST_Y = 40;
    private static final int ROW_H = 22;
    private static final int ROWS = 7;
    private static final int REFRESH_TICKS = 60;
    private static final int PANEL_W = LIST_X - 28;
    private static final int PANEL_H = 162;
    private static final int FELT = 0xFF1C6A3B;
    private static final int PRINT = 0xC8E9DCA6;

    /** Whether new tables are open to everyone; kept between visits. */
    private static boolean open = true;

    private final List<JsonObject> rooms = new ArrayList<>();
    private JsonObject mine;
    private boolean loaded;
    private boolean busy;
    private int ticks;
    private int scroll;

    public RoomsPage(CasinoScreen screen) {
        super(screen);
        refresh();
    }

    @Override
    public Text title() {
        return Text.translatable("casino.blockcasino.rooms");
    }

    /** Opens the page for the room the player is at. */
    static void openTable(CasinoScreen screen, JsonObject state) {
        CasinoClient.setRoom(state);
        screen.show(switch (state.get("game").getAsString()) {
            case "blackjack" -> new MultiBlackjackPage(screen);
            case "poker" -> new PokerPage(screen);
            default -> RoulettePage.room(screen);
        });
    }

    private void refresh() {
        CasinoClient.request("rooms", new JsonObject()).whenComplete((json, error) -> client.execute(() -> {
            if (error != null) {
                screen.flash(CasinoException.describe(error));
                return;
            }
            loaded = true;
            rooms.clear();
            for (var entry : json.getAsJsonArray("rooms")) {
                rooms.add(entry.getAsJsonObject());
            }
            // Invitations first, then open tables.
            rooms.sort((a, b) -> Boolean.compare(b.get("invited").getAsBoolean(), a.get("invited").getAsBoolean()));
            mine = json.has("room") ? json.getAsJsonObject("room") : null;
            CasinoClient.setRoom(mine);
        }));
    }

    @Override
    public void tick() {
        if (++ticks % REFRESH_TICKS == 0 && !busy) {
            refresh();
        }
    }

    private void create(String game) {
        JsonObject args = new JsonObject();
        args.addProperty("game", game);
        args.addProperty("open", open);
        send("room_create", args);
    }

    private void join(int id) {
        JsonObject args = new JsonObject();
        args.addProperty("id", id);
        send("room_join", args);
    }

    private void send(String action, JsonObject args) {
        if (busy) {
            return;
        }
        busy = true;
        screen.play(SoundEvents.UI_BUTTON_CLICK.value(), 1);
        CasinoClient.request(action, args).whenComplete((json, error) -> client.execute(() -> {
            busy = false;
            if (error != null) {
                screen.flash(CasinoException.describe(error));
                refresh();
                return;
            }
            openTable(screen, json);
        }));
    }

    // ---- drawing ----

    @Override
    public void renderBackground(DrawContext ctx, int x, int y, int width, int height) {
        Parlor.wall(ctx, x, y, width, height);
    }

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        Parlor.neon(ctx, font, Text.translatable("casino.blockcasino.rooms.title"), CasinoScreen.CANVAS_W / 2, 8, 1.5f);
        drawNew(ctx, mouseX, mouseY);
        drawList(ctx, mouseX, mouseY);
    }

    /** A small table of its own: a wooden rail round the felt, each game a box printed on it. */
    private void drawNew(DrawContext ctx, int mouseX, int mouseY) {
        int x = 12;
        int y = LIST_Y;
        int w = PANEL_W;
        int h = PANEL_H;
        // The rail, lit along its top edge, and the felt inside.
        if (PhoneAppearance.modern()) {
            ModernUi.round(ctx, x - 4, y - 4, w + 8, h + 8, 10, 0xFF163851);
            ModernUi.stroke(ctx, x - 4, y - 4, w + 8, h + 8, 10, 0xFF51779B);
        } else {
            Shapes.rounded(ctx, x - 4, y - 4, x + w + 4, y + h + 4, 0xFF2A140A);
            Shapes.rounded(ctx, x - 3, y - 3, x + w + 3, y + h + 3, 0xFF4A2814);
            ctx.fill(x - 1, y - 3, x + w + 1, y - 2, 0xFF7A4A24);
            Shapes.rounded(ctx, x, y, x + w, y + h, FELT);
            ctx.fillGradient(x, y, x + w, y + 10, 0x30000000, 0x00000000);
        }
        Text title = Text.translatable("casino.blockcasino.rooms.new");
        int tw = font.getWidth(title);
        ctx.drawText(font, title, x + w / 2 - tw / 2, y + 7, PRINT, false);
        diamond(ctx, x + w / 2f - tw / 2f - 7, y + 10.5f);
        diamond(ctx, x + w / 2f + tw / 2f + 6, y + 10.5f);

        boolean idle = !busy && CasinoClient.available();
        int boxW = (w - 18) / 2;
        gameBox(ctx, x + 6, y + 22, w - 12, 34, "poker", Text.translatable("casino.blockcasino.rooms.poker_sub", 6), idle, mouseX, mouseY);
        gameBox(ctx, x + 6, y + 62, boxW, 58, "blackjack", Text.translatable("casino.blockcasino.rooms.seats_n", 5), idle, mouseX, mouseY);
        gameBox(ctx, x + 12 + boxW, y + 62, boxW, 58, "roulette", Text.translatable("casino.blockcasino.rooms.seats_n", 8), idle, mouseX, mouseY);

        drawSwitch(ctx, x + 6, y + 128, w - 12, mouseX, mouseY);
        Text note = Text.translatable(open ? "casino.blockcasino.rooms.open_hint" : "casino.blockcasino.rooms.private_hint");
        var m = ctx.getMatrices();
        m.push();
        m.translate(x + w / 2f, y + 151, 0);
        m.scale(0.75f, 0.75f, 1);
        ctx.drawText(font, note, -font.getWidth(note) / 2, 0, PRINT, false);
        m.pop();
    }

    private void diamond(DrawContext ctx, float cx, float cy) {
        Shapes.quad(ctx, cx, cy - 2.5f, cx - 2.5f, cy, cx, cy + 2.5f, cx + 2.5f, cy, PRINT);
    }

    /**
     * A game's box on the felt: a picture of it, its name and a line under it. Click to start
     * that table. A wide box puts the picture on the left; a tall one puts it on top.
     */
    private void gameBox(DrawContext ctx, int x, int y, int w, int h, String game, Text sub, boolean idle, int mouseX, int mouseY) {
        boolean over = idle && hovered(x, y, w, h, mouseX, mouseY);
        if (over) {
            y -= 1;
        }
        if (PhoneAppearance.modern()) {
            ModernUi.round(ctx, x, y, w, h, 7, over ? 0xFF295F79 : 0xFF1C4661);
            ModernUi.stroke(ctx, x, y, w, h, 7, over ? 0xFF70F5DC : 0xFF4679A1);
        } else {
            ctx.fill(x, y, x + w, y + h, over ? 0x30FFFFFF : 0x22000000);
            int edge = over ? CasinoScreen.GOLD : PRINT;
            ctx.fill(x, y, x + w, y + 1, edge);
            ctx.fill(x, y + h - 1, x + w, y + h, edge);
            ctx.fill(x, y, x + 1, y + h, edge);
            ctx.fill(x + w - 1, y, x + w, y + h, edge);
        }
        boolean wide = w > 2 * h;
        float cx = wide ? x + 22 : x + w / 2f;
        float cy = wide ? y + h / 2f : y + 20;
        var m = ctx.getMatrices();
        switch (game) {
            case "roulette" -> {
                float spin = over ? (Util.getMeasuringTimeMs() % 36_000L) / 40f : 12;
                RouletteWheel.draw(ctx, font, cx, cy, 15, spin, -spin * 1.6f, 0.86f, -1);
            }
            case "poker" -> {
                // Pocket aces and a stack of chips.
                fan(ctx, cx - 6, cy, Cards.of(1, Cards.HEARTS), Cards.of(1, Cards.CLUBS), 0.75f);
                CardArt.stack(ctx, font, cx + 12, cy + 7, 5.5f, 125);
            }
            default -> fan(ctx, cx, cy, Cards.of(1, Cards.SPADES), Cards.of(13, Cards.HEARTS), 0.8f);
        }
        Text name = Text.translatable("casino.blockcasino." + game);
        int nameColor = over ? CasinoScreen.GOLD : 0xFFFFFFFF;
        if (wide) {
            ctx.drawText(font, name, x + 46, y + h / 2 - 9, nameColor, true);
            m.push();
            m.translate(x + 46, y + h / 2f + 3, 0);
            m.scale(0.75f, 0.75f, 1);
            ctx.drawText(font, sub, 0, 0, PRINT, false);
            m.pop();
        } else {
            ctx.drawText(font, name, (int) cx - font.getWidth(name) / 2, y + h - 24, nameColor, true);
            m.push();
            m.translate(cx, y + h - 12, 0);
            m.scale(0.75f, 0.75f, 1);
            ctx.drawText(font, sub, -font.getWidth(sub) / 2, 0, PRINT, false);
            m.pop();
        }
        if (idle) {
            screen.hit(x, y, w, h, () -> create(game));
        }
    }

    /** Two cards fanned out a little. */
    private void fan(DrawContext ctx, float cx, float cy, int left, int right, float scale) {
        var m = ctx.getMatrices();
        int[] cards = {left, right};
        float[] angles = {-10, 8};
        for (int i = 0; i < 2; i++) {
            m.push();
            m.translate(cx - 5 * scale + i * 9 * scale, cy, 0);
            m.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(angles[i]));
            m.scale(scale, scale, 1);
            CardArt.card(ctx, font, -CardArt.CARD_W / 2f, -CardArt.CARD_H / 2f, cards[i], 1);
            m.pop();
        }
    }

    private static final String[] PADLOCK = {
            " ooo ",
            "o   o",
            "o   o",
            "ooooo",
            "oo oo",
            "ooooo",
    };

    /** Open or invite only, as one switch with two sides. */
    private void drawSwitch(DrawContext ctx, int x, int y, int w, int mouseX, int mouseY) {
        int h = 16;
        int half = w / 2;
        boolean sky = PhoneAppearance.modern();
        if (sky) {
            ModernUi.round(ctx, x, y, w, h, 6, 0xFF101E39);
        } else {
            ctx.fill(x, y, x + w, y + h, PRINT);
            ctx.fill(x + 1, y + 1, x + w - 1, y + h - 1, 0xFF0F3E22);
        }
        for (int side = 0; side < 2; side++) {
            boolean value = side == 0;
            boolean chosen = open == value;
            int sx = x + 1 + side * (half - 1);
            int sw = side == 0 ? half - 1 : w - half - 1;
            boolean over = !chosen && hovered(sx, y, sw, h, mouseX, mouseY);
            if (sky) {
                int selected = ModernUi.dark() ? 0xFF0C696A : 0xFF7FDED6;
                if (chosen || over) ModernUi.round(ctx, sx, y + 1, sw, h - 2, 5, chosen ? selected : 0xFF234966);
            } else if (chosen) {
                ctx.fill(sx, y + 1, sx + sw, y + h - 1, 0xFFE9DCA6);
            } else if (over) {
                ctx.fill(sx, y + 1, sx + sw, y + h - 1, 0x20FFFFFF);
            }
            int color = chosen ? (sky && ModernUi.dark() ? ModernUi.colors().ink() : 0xFF14301E) : over ? 0xFFFFFFFF : PRINT;
            Text label = Text.translatable(value ? "casino.blockcasino.rooms.open" : "casino.blockcasino.rooms.private");
            int lw = font.getWidth(label) + (value ? 0 : 8);
            int lx = sx + sw / 2 - lw / 2;
            if (!value) {
                Shapes.pattern(ctx, PADLOCK, lx, y + 5, 1, color);
                lx += 8;
            }
            ctx.drawText(font, label, lx, y + 4, color, false);
            screen.hit(sx, y, sw, h, () -> {
                if (open != value) {
                    open = value;
                    screen.play(SoundEvents.BLOCK_WOODEN_BUTTON_CLICK_ON, 1.3f, 0.5f);
                }
            });
        }
    }

    private void drawList(DrawContext ctx, int mouseX, int mouseY) {
        int x = LIST_X;
        int y = LIST_Y;
        if (mine != null) {
            // The table the player already sits at.
            Shapes.rounded(ctx, x - 1, y - 1, x + LIST_W + 1, y + ROW_H + 1, CasinoScreen.GOLD);
            Shapes.rounded(ctx, x, y, x + LIST_W, y + ROW_H, 0xF0281408);
            Text line = Text.translatable("casino.blockcasino.rooms.yours", tableName(mine.get("host").getAsString(), mine.get("game").getAsString()));
            ctx.drawText(font, line, x + 8, y + 7, 0xFFFFFFFF, true);
            button(ctx, x + LIST_W - 66, y + 4, 60, Text.translatable("casino.blockcasino.rooms.back"), 0xFF1F8A4C, !busy,
                    mouseX, mouseY, () -> openTable(screen, mine));
            y += ROW_H + 6;
        }
        ctx.drawText(font, Text.translatable("casino.blockcasino.rooms.tables"), x, y, 0xFFC8BCA8, false);
        y += 12;
        List<JsonObject> shown = new ArrayList<>();
        for (JsonObject room : rooms) {
            if (!room.get("member").getAsBoolean()) {
                shown.add(room);
            }
        }
        if (shown.isEmpty()) {
            Text empty = Text.translatable(loaded ? "casino.blockcasino.rooms.none" : "casino.blockcasino.loading");
            int line = y + 16;
            for (var part : font.wrapLines(empty, LIST_W - 20)) {
                ctx.drawText(font, part, x + 10, line, 0xFF9A8E7C, false);
                line += 10;
            }
            return;
        }
        int rows = Math.min(ROWS - (mine != null ? 1 : 0), shown.size());
        scroll = Math.max(0, Math.min(scroll, shown.size() - rows));
        for (int i = 0; i < rows; i++) {
            row(ctx, shown.get(i + scroll), x, y, mouseX, mouseY);
            y += ROW_H + 2;
        }
        if (shown.size() > rows) {
            String more = (scroll + 1) + "-" + (scroll + rows) + " / " + shown.size();
            ctx.drawText(font, more, x + LIST_W - font.getWidth(more), LIST_Y - 12, 0xFF9A8E7C, false);
        }
    }

    private void row(DrawContext ctx, JsonObject room, int x, int y, int mouseX, int mouseY) {
        boolean invited = room.get("invited").getAsBoolean();
        String game = room.get("game").getAsString();
        Shapes.rounded(ctx, x - 1, y - 1, x + LIST_W + 1, y + ROW_H + 1, invited ? CasinoScreen.GOLD : 0xFF5A3A1A);
        Shapes.rounded(ctx, x, y, x + LIST_W, y + ROW_H, 0xE0140A0C);
        // A chip in the game's colour.
        CardArt.chip(ctx, font, x + 11, y + ROW_H / 2f, 7, switch (game) {
            case "blackjack" -> 25;
            case "poker" -> 500;
            default -> 100;
        }, false);
        ctx.drawText(font, tableName(room.get("host").getAsString(), game), x + 22, y + 3, 0xFFFFFFFF, true);
        int players = room.get("players").getAsInt();
        int max = room.get("max").getAsInt();
        Text info = invited
                ? Text.translatable("casino.blockcasino.rooms.invited", players, max)
                : Text.translatable(room.get("open").getAsBoolean() ? "casino.blockcasino.rooms.seats" : "casino.blockcasino.rooms.seats_private", players, max);
        ctx.drawText(font, info, x + 22, y + 12, invited ? CasinoScreen.GOLD : 0xFF9A8E7C, false);
        boolean full = players >= max;
        int id = room.get("id").getAsInt();
        button(ctx, x + LIST_W - 50, y + 4, 44, Text.translatable(full ? "casino.blockcasino.rooms.full" : "casino.blockcasino.rooms.join"),
                0xFF1F8A4C, !busy && !full, mouseX, mouseY, () -> join(id));
    }

    static Text tableName(String host, String game) {
        return Text.translatable("casino.blockcasino.rooms.table_of", host, Text.translatable("casino.blockcasino." + game));
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double amount) {
        scroll -= (int) Math.signum(amount);
        return true;
    }
}
