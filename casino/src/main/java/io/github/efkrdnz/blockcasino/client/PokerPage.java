package io.github.efkrdnz.blockcasino.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import io.github.efkrdnz.blockbank.client.Money;
import io.github.efkrdnz.blockcasino.game.Cards;
import io.github.efkrdnz.blockcasino.game.HandRank;
import io.github.efkrdnz.blockphone.client.api.PhoneAppearance;
import io.github.efkrdnz.blockphone.client.screen.ModernUi;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.PlayerSkinDrawer;
import net.minecraft.client.network.PlayerListEntry;
import net.minecraft.client.util.DefaultSkinHelper;
import net.minecraft.client.util.SkinTextures;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Util;
import net.minecraft.util.math.MathHelper;

/**
 * Texas Hold'em with friends. The villager deals from a deck on the felt: two cards to each
 * player, then the flop, turn and river in the middle. The server runs the hand (PokerRoom);
 * this page plays out each state it sends and offers the moves when it is your turn.
 */
public class PokerPage extends CasinoPage {
    private static final int CX = CasinoScreen.CANVAS_W / 2;
    private static final int SEATS = 6;
    private static final int TABLE_TOP = 88;
    private static final int RX = 198;
    private static final int RY = 126;
    private static final int BOARD_X = CX - 74;
    private static final int BOARD_Y = 98;
    private static final int BOARD_STEP = 25;
    private static final int DECK_X = BOARD_X + 5 * BOARD_STEP + 10;
    private static final int DECK_Y = 98;
    private static final float POT_X = CX;
    private static final float POT_Y = 138;
    private static final float SEAT_RX = 168;
    private static final float SEAT_RY = 84;
    private static final float HOLE_SCALE = 0.7f;
    private static final int CONTROLS_Y = 198;
    private static final int PRINT = 0x90E9DCA6;
    private static final long DEAL_MS = 300;
    private static final long BOARD_MS = 450;
    private static final long FLY_MS = 260;
    private static final long FLIP_MS = 260;
    private static final long REACH_MS = 150;
    private static final long FLICK_MS = 170;
    private static final long TURN_TIME_MS = 25_000;
    /** How long the pot takes to slide to the winners. */
    private static final long SWEEP_MS = 600;

    private static long buyIn = 100;

    private static final class Shown {
        int card;
        final long at;
        final float x;
        final float y;
        final float scale;
        int flipTo = Cards.HIDDEN;
        long flipAt = -1;
        boolean landed;
        boolean turned;
        float fromX = Float.NaN;
        float fromY;

        Shown(int card, long at, float x, float y, float scale) {
            this.card = card;
            this.at = at;
            this.x = x;
            this.y = y;
            this.scale = scale;
        }

        float centerX() {
            return x + CardArt.CARD_W * scale / 2;
        }

        float centerY() {
            return y + CardArt.CARD_H * scale / 2;
        }
    }

    private final Dealer dealer = new Dealer(CX, 138, 122);
    private boolean holding;
    @SuppressWarnings("unchecked")
    private final List<Shown>[] holeCards = new List[SEATS];
    private final List<Shown> boardCards = new ArrayList<>();
    private JsonObject state;
    private int version = -1;
    private int shownRound = -1;
    private boolean first = true;
    private long nextFree;
    private long resultAt = -1;
    private boolean reacted;
    private boolean busy;
    private long raiseTo;
    private long raiseMin;
    private long raiseMax;
    private int raiseFor = -1;

    public PokerPage(CasinoScreen screen) {
        super(screen);
        for (int i = 0; i < SEATS; i++) {
            holeCards[i] = new ArrayList<>();
        }
        sync();
    }

    @Override
    public Text title() {
        return Text.translatable("casino.blockcasino.poker");
    }

    // ---- where things are ----

    private static float angle(int seat) {
        return (15 + 30 * seat) * MathHelper.RADIANS_PER_DEGREE;
    }

    private static float seatX(int seat) {
        return CX + SEAT_RX * MathHelper.cos(angle(seat));
    }

    private static float seatY(int seat) {
        return TABLE_TOP + SEAT_RY * MathHelper.sin(angle(seat));
    }

    private static float holeX(int seat, int card) {
        return seatX(seat) - 13 + card * 10;
    }

    private static float holeY(int seat) {
        return seatY(seat) - 17;
    }

    /** Partway from a seat towards the middle of the table. */
    private static float towardX(int seat, float t) {
        return MathHelper.lerp(t, seatX(seat), POT_X);
    }

    private static float towardY(int seat, float t) {
        return MathHelper.lerp(t, seatY(seat), POT_Y - 18);
    }

    // ---- the state ----

    private JsonObject seat(int i) {
        if (state == null) {
            return null;
        }
        JsonElement seat = state.getAsJsonArray("seats").get(i);
        return seat.isJsonNull() ? null : seat.getAsJsonObject();
    }

    private int mySeat() {
        for (int i = 0; i < SEATS; i++) {
            JsonObject seat = seat(i);
            if (seat != null && seat.get("you").getAsBoolean()) {
                return i;
            }
        }
        return -1;
    }

    private String phase() {
        return state == null ? "waiting" : state.get("phase").getAsString();
    }

    private long now() {
        return Util.getMeasuringTimeMs();
    }

    private boolean animating() {
        return now() < nextFree;
    }

    private boolean resultShown() {
        return phase().equals("result") && resultAt >= 0 && now() >= resultAt;
    }

    private static boolean dealt(JsonObject seat) {
        return seat != null && seat.get("dealt").getAsBoolean();
    }

    private static boolean folded(JsonObject seat) {
        return seat.has("folded") && seat.get("folded").getAsBoolean();
    }

    @Override
    public void tick() {
        dealer.tick();
    }

    private void sync() {
        if (CasinoClient.roomVersion() == version) {
            return;
        }
        version = CasinoClient.roomVersion();
        JsonObject next = CasinoClient.room();
        if (next == null || !next.get("game").getAsString().equals("poker")) {
            screen.show(new RoomsPage(screen));
            return;
        }
        apply(next);
    }

    /** Lines up what is new in this state: the deal, board cards, cards turned at the showdown. */
    private void apply(JsonObject next) {
        long now = now();
        boolean instant = first;
        first = false;
        state = next;
        String phase = next.get("phase").getAsString();
        if (phase.equals("waiting")) {
            clearCards();
            resultAt = -1;
            return;
        }
        int round = next.get("round").getAsInt();
        long t = instant ? now - 10_000 : Math.max(now + 120, nextFree);
        if (round != shownRound) {
            clearCards();
            shownRound = round;
            resultAt = -1;
            reacted = instant;
            // Two cards each, one at a time from the small blind.
            List<Integer> order = dealOrder();
            for (int pass = 0; pass < 2; pass++) {
                for (int i : order) {
                    int card = seat(i).getAsJsonArray("cards").get(pass).getAsInt();
                    holeCards[i].add(new Shown(card, t, holeX(i, pass), holeY(i), HOLE_SCALE));
                    t += DEAL_MS;
                }
            }
        }
        JsonArray board = next.getAsJsonArray("board");
        for (int i = boardCards.size(); i < board.size(); i++) {
            // A pause between the flop, the turn and the river.
            if (i == 3 || i == 4) {
                t += 250;
            }
            boardCards.add(new Shown(board.get(i).getAsInt(), t, BOARD_X + i * BOARD_STEP, BOARD_Y, 1));
            t += BOARD_MS;
        }
        // At the showdown the hands still in turn over.
        for (int i = 0; i < SEATS; i++) {
            JsonObject seat = seat(i);
            if (!dealt(seat) || holeCards[i].size() < 2) {
                continue;
            }
            JsonArray cards = seat.getAsJsonArray("cards");
            for (int k = 0; k < 2; k++) {
                Shown s = holeCards[i].get(k);
                int card = cards.get(k).getAsInt();
                if (s.card == Cards.HIDDEN && s.flipAt < 0 && card != Cards.HIDDEN) {
                    s.flipTo = card;
                    s.flipAt = t;
                    t += k == 1 ? FLIP_MS : 60;
                }
            }
        }
        if (instant) {
            for (Shown s : allCards()) {
                s.landed = true;
                s.turned = true;
            }
            t = now;
        }
        nextFree = t;
        if (phase.equals("result") && resultAt < 0) {
            resultAt = t + 300;
        }
    }

    /** The seats dealt in, from the small blind round. */
    private List<Integer> dealOrder() {
        List<Integer> seats = new ArrayList<>();
        for (int i = 0; i < SEATS; i++) {
            if (dealt(seat(i))) {
                seats.add(i);
            }
        }
        int button = state.get("button").getAsInt();
        int start = 0;
        if (seats.size() > 2) {
            for (int k = 0; k < seats.size(); k++) {
                if (seats.get(k) > button) {
                    start = k;
                    break;
                }
            }
        } else {
            start = Math.max(0, seats.indexOf(button));
        }
        List<Integer> order = new ArrayList<>();
        for (int k = 0; k < seats.size(); k++) {
            order.add(seats.get((start + k) % seats.size()));
        }
        return order;
    }

    private void clearCards() {
        for (List<Shown> list : holeCards) {
            list.clear();
        }
        boardCards.clear();
    }

    private List<Shown> allCards() {
        List<Shown> all = new ArrayList<>(boardCards);
        for (List<Shown> list : holeCards) {
            all.addAll(list);
        }
        return all;
    }

    // ---- asking the server ----

    private void act(String action, JsonObject args) {
        if (busy) {
            return;
        }
        busy = true;
        args.addProperty("action", action);
        CasinoClient.request("room_act", args).whenComplete((json, error) -> client.execute(() -> {
            busy = false;
            if (error != null) {
                screen.flash(CasinoException.describe(error));
                return;
            }
            CasinoClient.setRoom(json);
        }));
    }

    private void move(String action, long to) {
        if (animating()) {
            return;
        }
        JsonObject args = new JsonObject();
        if (action.equals("raise")) {
            args.addProperty("to", to);
        }
        boolean chips = !action.equals("fold") && !action.equals("check");
        screen.play(chips ? SoundEvents.BLOCK_STONE_BUTTON_CLICK_ON : SoundEvents.UI_BUTTON_CLICK.value(), chips ? 1.5f : 1.2f, 0.6f);
        act(action, args);
    }

    private void buy() {
        if (buyIn > screen.balance()) {
            screen.flash(Text.translatable("casino.blockcasino.error.insufficient"));
            return;
        }
        JsonObject args = new JsonObject();
        args.addProperty("amount", buyIn);
        screen.play(SoundEvents.BLOCK_STONE_BUTTON_CLICK_ON, 1.3f, 0.7f);
        act("buyin", args);
    }

    /** Getting up cashes out the chips; cards in a hand being played are folded. */
    @Override
    public boolean back() {
        screen.play(SoundEvents.UI_BUTTON_CLICK.value(), 1);
        CasinoClient.request("room_leave", new JsonObject());
        CasinoClient.setRoom(null);
        screen.show(new RoomsPage(screen));
        return true;
    }

    // ---- drawing ----

    @Override
    public void renderBackground(DrawContext ctx, int x, int y, int width, int height) {
        Parlor.wall(ctx, x, y, width, height);
    }

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        sync();
        if (state == null || screen.page() != this) {
            return;
        }
        long now = now();
        animateDealer(now);
        dealer.drawBody(ctx, delta);
        var m = ctx.getMatrices();
        m.push();
        m.translate(0, 0, 150);
        drawTable(ctx);
        drawHeader(ctx, mouseX, mouseY);
        drawPot(ctx, now);
        for (int i = 0; i < SEATS; i++) {
            drawSeat(ctx, i, now);
        }
        drawControls(ctx, mouseX, mouseY);
        m.pop();
        dealer.drawArms(ctx);
        m.push();
        m.translate(0, 0, 300);
        if (holding) {
            float[] h = dealer.hand();
            CardArt.card(ctx, font, h[0] - CardArt.CARD_W / 2f, h[1] - CardArt.CARD_H / 2f, Cards.HIDDEN, 1);
        }
        drawCards(ctx, boardCards, now, false);
        for (int i = 0; i < SEATS; i++) {
            JsonObject seat = seat(i);
            boolean out = seat == null || (dealt(seat) && folded(seat));
            if (out && !(seat != null && seat.get("you").getAsBoolean())) {
                continue;
            }
            drawCards(ctx, holeCards[i], now, out);
        }
        for (int i = 0; i < SEATS; i++) {
            drawAction(ctx, i);
        }
        if (resultShown()) {
            react();
            drawSweep(ctx, now);
            for (int i = 0; i < SEATS; i++) {
                drawOutcome(ctx, i);
            }
        }
        m.pop();
    }

    private void animateDealer(long now) {
        long latest = Long.MIN_VALUE;
        float tx = 0;
        float ty = 0;
        boolean pick = false;
        for (Shown s : allCards()) {
            if (!s.landed && now >= s.at - REACH_MS && now < s.at && s.at - REACH_MS > latest) {
                latest = s.at - REACH_MS;
                tx = DECK_X + 11;
                ty = DECK_Y + 8;
                pick = true;
            }
            if (now >= s.at && now < s.at + FLICK_MS && s.at > latest) {
                latest = s.at;
                tx = s.centerX();
                ty = s.centerY();
                pick = false;
            }
        }
        holding = pick && latest != Long.MIN_VALUE && now >= latest + REACH_MS / 2;
        if (latest == Long.MIN_VALUE) {
            dealer.rest(TABLE_TOP);
            int turn = state.get("turn").getAsInt();
            if (phase().equals("playing") && turn >= 0) {
                dealer.lookAt((seatX(turn) - CX) / 120f, 0.7f);
            } else {
                dealer.lookAt(0, 0.3f);
            }
        } else {
            dealer.reach(tx, ty);
            dealer.restOtherHand(TABLE_TOP);
            dealer.lookAt((tx - CX) / 120f, pick ? 0.35f : 0.45f + (ty - BOARD_Y) / 120f);
        }
    }

    private void drawTable(DrawContext ctx) {
        Parlor.table(ctx, CX, TABLE_TOP, RX, RY);
        // The five places for the board, printed on the felt.
        for (int i = 0; i < 5; i++) {
            int x = BOARD_X + i * BOARD_STEP;
            ctx.fill(x, BOARD_Y, x + CardArt.CARD_W, BOARD_Y + 1, PRINT);
            ctx.fill(x, BOARD_Y + CardArt.CARD_H - 1, x + CardArt.CARD_W, BOARD_Y + CardArt.CARD_H, PRINT);
            ctx.fill(x, BOARD_Y, x + 1, BOARD_Y + CardArt.CARD_H, PRINT);
            ctx.fill(x + CardArt.CARD_W - 1, BOARD_Y, x + CardArt.CARD_W, BOARD_Y + CardArt.CARD_H, PRINT);
        }
        // The deck the dealer deals from.
        for (int i = 3; i >= 0; i--) {
            CardArt.card(ctx, font, DECK_X + i * 0.6f, DECK_Y - i * 0.8f, Cards.HIDDEN, 1);
        }
    }

    private void drawHeader(DrawContext ctx, int mouseX, int mouseY) {
        Text name = RoomsPage.tableName(state.get("host").getAsString(), "poker");
        ctx.drawText(font, name, 6, 4, CasinoScreen.GOLD, true);
        Text blinds = Text.translatable("casino.blockcasino.poker.blinds",
                Money.number(state.get("small_blind").getAsLong()), Money.number(state.get("big_blind").getAsLong()));
        ctx.drawText(font, blinds, 6, 14, 0xFFC8BCA8, false);
        Text mine = myHand();
        if (mine != null) {
            ctx.drawText(font, mine, 6, 24, 0xFFFFFFFF, true);
        }
        int players = state.getAsJsonArray("members").size();
        if (players < SEATS) {
            button(ctx, CasinoScreen.CANVAS_W - 62, 4, 56, Text.translatable("casino.blockcasino.invite"), 0xFF3A5A8A, true,
                    mouseX, mouseY, () -> screen.show(new InvitePage(screen, this)));
        }
    }

    /** What your cards make with the board so far, as the cards on screen show it. */
    private Text myHand() {
        int me = mySeat();
        if (me < 0 || holeCards[me].size() < 2 || folded(seat(me))) {
            return null;
        }
        long now = now();
        List<Integer> cards = new ArrayList<>();
        for (Shown s : holeCards[me]) {
            if (!s.landed) {
                return null;
            }
            cards.add(s.card);
        }
        if (cards.contains(Cards.HIDDEN)) {
            return null;
        }
        for (Shown s : boardCards) {
            if (s.landed && now >= s.at) {
                cards.add(s.card);
            }
        }
        if (cards.size() < 5) {
            // Before the flop: a pair in the hand, or nothing to say yet.
            if (Cards.rank(cards.get(0)) == Cards.rank(cards.get(1))) {
                int rank = Cards.rank(cards.get(0)) == 1 ? 14 : Cards.rank(cards.get(0));
                return Text.translatable("casino.blockcasino.poker.hand.pair", rankName(rank, true));
            }
            return null;
        }
        long value = HandRank.best(cards);
        return handName(HandRank.category(value).name().toLowerCase(java.util.Locale.ROOT), HandRank.lead(value), HandRank.second(value));
    }

    static Text handName(String category, int lead, int second) {
        String key = "casino.blockcasino.poker.hand." + category;
        return switch (category) {
            case "high_card", "straight", "flush" -> Text.translatable(key, rankName(lead, false));
            case "pair", "three_of_a_kind", "four_of_a_kind" -> Text.translatable(key, rankName(lead, true));
            case "two_pair", "full_house" -> Text.translatable(key, rankName(lead, true), rankName(second, true));
            case "straight_flush" -> lead == 14
                    ? Text.translatable("casino.blockcasino.poker.hand.royal_flush")
                    : Text.translatable(key, rankName(lead, false));
            default -> Text.literal(category);
        };
    }

    private static Text rankName(int rank, boolean plural) {
        return Text.translatable("casino.blockcasino.poker." + (plural ? "ranks." : "rank.") + rank);
    }

    private void drawPot(DrawContext ctx, long now) {
        if (!state.has("pot")) {
            return;
        }
        long pot = state.get("pot").getAsLong();
        if (resultShown() && now - resultAt > SWEEP_MS / 3) {
            return;
        }
        // The pot without the bets still in front of the players this street.
        long bets = 0;
        for (int i = 0; i < SEATS; i++) {
            JsonObject seat = seat(i);
            if (dealt(seat) && seat.has("bet")) {
                bets += seat.get("bet").getAsLong();
            }
        }
        long middle = pot - bets;
        Text text = Text.translatable("casino.blockcasino.poker.pot", Money.number(pot));
        int w = font.getWidth(text);
        int x = (int) POT_X - w / 2 + 6;
        if (middle > 0) {
            CardArt.chip(ctx, font, x - 8, POT_Y + 4, 5.5f, biggestChip(middle), false);
        }
        ctx.drawText(font, text, x, (int) POT_Y, 0xFFFFFFFF, true);
    }

    private static long biggestChip(long amount) {
        long chip = CardArt.CHIPS[0];
        for (long value : CardArt.CHIPS) {
            if (value <= amount) {
                chip = value;
            }
        }
        return chip;
    }

    private void drawSeat(DrawContext ctx, int i, long now) {
        JsonObject seat = seat(i);
        float sx = seatX(i);
        float sy = seatY(i);
        if (seat == null) {
            Shapes.ring(ctx, sx, sy - 5, 10, 11, 0x40E9DCA6);
            return;
        }
        boolean you = seat.get("you").getAsBoolean();
        boolean turn = phase().equals("playing") && state.get("turn").getAsInt() == i;
        boolean out = dealt(seat) && folded(seat);
        long chips = seat.get("chips").getAsLong();
        // The plate: face, name and chips.
        int x1 = (int) sx - 25;
        int y1 = (int) sy + 6;
        int x2 = (int) sx + 25;
        int y2 = y1 + 19;
        if (turn) {
            Shapes.rounded(ctx, x1 - 2, y1 - 2, x2 + 2, y2 + 2, CasinoScreen.GOLD);
        }
        Shapes.rounded(ctx, x1, y1, x2, y2, you ? 0xF0281408 : 0xE0140A0C);
        drawFace(ctx, seat.get("name").getAsString(), x1 + 3, y1 + 3, 13);
        if (out || chips == 0 && !dealt(seat)) {
            ctx.fill(x1 + 3, y1 + 3, x1 + 16, y1 + 16, 0x90000000);
        }
        var m = ctx.getMatrices();
        String name = seat.get("name").getAsString();
        m.push();
        m.translate(x1 + 19, y1 + 3, 0);
        m.scale(0.75f, 0.75f, 1);
        ctx.drawText(font, trim(name, 38), 0, 0, you ? CasinoScreen.GOLD : out ? 0xFF8A8070 : 0xFFFFFFFF, false);
        String stack = chips == 0 && !dealt(seat) ? Text.translatable("casino.blockcasino.poker.no_chips").getString() : Money.number(chips);
        ctx.drawText(font, stack, 0, 11, seat.has("all_in") && seat.get("all_in").getAsBoolean() ? 0xFFF08A7E : 0xFF9AE0A8, false);
        m.pop();
        if (turn) {
            float left = MathHelper.clamp(CasinoClient.roomTimeLeft() / (float) TURN_TIME_MS, 0, 1);
            ctx.fill(x1 + 2, y2 - 2, x2 - 2, y2 - 1, 0x80000000);
            ctx.fill(x1 + 2, y2 - 2, (int) (x1 + 2 + (x2 - x1 - 4) * left), y2 - 1, left < 0.25f ? 0xFFF08A7E : CasinoScreen.GOLD);
        }
        // The dealer button.
        if (state.get("button").getAsInt() == i && !phase().equals("waiting")) {
            float bx = towardX(i, 0.2f) + (i < 3 ? -16 : 16);
            float by = towardY(i, 0.2f);
            Shapes.disc(ctx, bx, by + 1, 5, 0x66000000);
            Shapes.disc(ctx, bx, by, 5, 0xFFF4F1EA);
            ctx.drawText(font, "D", (int) bx - 2, (int) by - 3, 0xFF1A1A1A, false);
        }
        if (!dealt(seat)) {
            return;
        }
        // This street's bet, in front of the player.
        long bet = seat.get("bet").getAsLong();
        if (bet > 0 && !resultShown()) {
            float bx = towardX(i, 0.42f);
            float by = towardY(i, 0.42f);
            CardArt.stack(ctx, font, bx, by + 3, 5.5f, bet);
            String text = Money.number(bet);
            ctx.drawText(font, text, (int) bx + 7, (int) by - 1, 0xFFFFFFFF, true);
        }
    }

    /** What a player did last, on their cards. */
    private void drawAction(DrawContext ctx, int i) {
        JsonObject seat = seat(i);
        if (!dealt(seat)) {
            return;
        }
        float sx = seatX(i);
        float sy = seatY(i);
        boolean you = seat.get("you").getAsBoolean();
        boolean turn = phase().equals("playing") && state.get("turn").getAsInt() == i;
        var m = ctx.getMatrices();
        // What they did last, on their cards (folded players' plates are dimmed instead).
        String last = seat.get("last").getAsString();
        if (!last.isEmpty() && !last.equals("fold") && !you && phase().equals("playing") && !turn) {
            Text label = Text.translatable("casino.blockcasino.poker.did." + last);
            int w = (int) (font.getWidth(label) * 0.75f) + 6;
            int lx = (int) sx + 1 - w / 2;
            int ly = (int) sy - 6;
            Shapes.rounded(ctx, lx, ly, lx + w, ly + 9, 0xC0101014);
            m.push();
            m.translate(lx + 3, ly + 2, 0);
            m.scale(0.75f, 0.75f, 1);
            ctx.drawText(font, label, 0, 0, 0xFFFFFFFF, false);
            m.pop();
        }
    }

    private String trim(String name, int width) {
        if (font.getWidth(name) * 0.75f <= width) {
            return name;
        }
        while (name.length() > 1 && font.getWidth(name + "…") * 0.75f > width) {
            name = name.substring(0, name.length() - 1);
        }
        return name + "…";
    }

    /** The player's face from their skin; the default skin for players not online. */
    private void drawFace(DrawContext ctx, String name, int x, int y, int size) {
        SkinTextures skin = null;
        var handler = client.getNetworkHandler();
        if (handler != null) {
            PlayerListEntry entry = handler.getPlayerListEntry(name);
            if (entry != null) {
                skin = entry.getSkinTextures();
            }
        }
        if (skin == null) {
            skin = DefaultSkinHelper.getSkinTextures(UUID.nameUUIDFromBytes(("OfflinePlayer:" + name).getBytes()));
        }
        if (PhoneAppearance.modern()) ModernUi.finishLayer(ctx);
        PlayerSkinDrawer.draw(ctx, skin, x, y, size);
    }

    private void drawCards(DrawContext ctx, List<Shown> cards, long now, boolean dim) {
        var m = ctx.getMatrices();
        for (int i = 0; i < cards.size(); i++) {
            Shown s = cards.get(i);
            if (now < s.at) {
                continue;
            }
            if (Float.isNaN(s.fromX)) {
                float[] h = dealer.hand();
                s.fromX = h[0] - CardArt.CARD_W / 2f;
                s.fromY = h[1] - CardArt.CARD_H / 2f;
            }
            float t = BlackjackPage.ease(Math.min(1, (now - s.at) / (float) FLY_MS));
            float x = MathHelper.lerp(t, s.fromX, s.x);
            float y = MathHelper.lerp(t, s.fromY, s.y);
            float scale = MathHelper.lerp(t, 1, s.scale);
            if (!s.landed && t >= 1) {
                s.landed = true;
                screen.play(SoundEvents.ITEM_BOOK_PAGE_TURN, 1.3f + (i % 3) * 0.08f, 0.9f);
            }
            int card = s.card;
            float squeeze = 1;
            if (s.flipAt >= 0 && now >= s.flipAt) {
                float f = Math.min(1, (now - s.flipAt) / (float) FLIP_MS);
                squeeze = Math.abs(1 - 2 * f);
                card = f >= 0.5f ? s.flipTo : s.card;
                if (f >= 0.5f && !s.turned) {
                    s.turned = true;
                    s.card = s.flipTo;
                    s.flipAt = -1;
                    screen.play(SoundEvents.ITEM_BOOK_PAGE_TURN, 1.0f, 0.9f);
                }
            }
            m.push();
            m.translate(x, y, 0);
            m.scale(scale, scale, 1);
            CardArt.card(ctx, font, 0, 0, card, squeeze);
            if (dim) {
                ctx.fill(0, 0, CardArt.CARD_W, CardArt.CARD_H, 0x90000000);
            }
            m.pop();
        }
    }

    /** The pot slides over to whoever won it. */
    private void drawSweep(DrawContext ctx, long now) {
        float t = BlackjackPage.ease(MathHelper.clamp((now - resultAt) / (float) SWEEP_MS, 0, 1));
        if (t >= 1) {
            return;
        }
        for (int i = 0; i < SEATS; i++) {
            JsonObject seat = seat(i);
            if (!dealt(seat) || !seat.has("won") || seat.get("won").getAsLong() <= 0) {
                continue;
            }
            float x = MathHelper.lerp(t, POT_X - 14, seatX(i));
            float y = MathHelper.lerp(t, POT_Y + 4, seatY(i));
            CardArt.stack(ctx, font, x, y, 6.5f, seat.get("won").getAsLong());
        }
    }

    /** Who won what, and the hands at a showdown. */
    private void drawOutcome(DrawContext ctx, int i) {
        JsonObject seat = seat(i);
        if (!dealt(seat) || folded(seat)) {
            return;
        }
        long won = seat.has("won") ? seat.get("won").getAsLong() : 0;
        Text hand = seat.has("hand")
                ? handName(seat.get("hand").getAsString(), seat.get("hand_lead").getAsInt(), seat.get("hand_second").getAsInt())
                : null;
        if (won <= 0 && hand == null) {
            return;
        }
        float sx = seatX(i);
        float sy = seatY(i) - 30;
        Text title = won > 0 ? Text.translatable("casino.blockcasino.poker.wins", Money.number(won)) : null;
        int w = 0;
        if (title != null) {
            w = font.getWidth(title);
        }
        if (hand != null) {
            w = Math.max(w, (int) (font.getWidth(hand) * 0.75f));
        }
        w += 8;
        int h = (title != null ? 10 : 0) + (hand != null ? 8 : 0) + 4;
        int x1 = (int) sx - w / 2;
        int y1 = (int) sy - h + 10;
        Shapes.rounded(ctx, x1 - 1, y1 - 1, x1 + w + 1, y1 + h + 1, won > 0 ? CasinoScreen.GOLD : 0xFF6A5A4A);
        Shapes.rounded(ctx, x1, y1, x1 + w, y1 + h, 0xEE140A0C);
        int line = y1 + 2;
        if (title != null) {
            ctx.drawText(font, title, (int) sx - font.getWidth(title) / 2, line, CasinoScreen.GOLD, true);
            line += 10;
        }
        if (hand != null) {
            var m = ctx.getMatrices();
            m.push();
            m.translate(sx, line, 0);
            m.scale(0.75f, 0.75f, 1);
            ctx.drawText(font, hand, -font.getWidth(hand) / 2, 0, 0xFFE0D6C8, false);
            m.pop();
        }
    }

    private void react() {
        if (reacted) {
            return;
        }
        reacted = true;
        int me = mySeat();
        JsonObject seat = me < 0 ? null : seat(me);
        if (!dealt(seat)) {
            return;
        }
        if (seat.has("won") && seat.get("won").getAsLong() > 0) {
            screen.play(SoundEvents.ENTITY_PLAYER_LEVELUP, 1.4f, 0.5f);
            screen.play(SoundEvents.BLOCK_STONE_BUTTON_CLICK_ON, 1.2f, 0.8f);
        } else if (!folded(seat)) {
            screen.play(SoundEvents.BLOCK_NOTE_BLOCK_BASS.value(), 0.6f, 0.7f);
        }
    }

    // ---- controls ----

    private void drawControls(DrawContext ctx, int mouseX, int mouseY) {
        ctx.fill(0, CONTROLS_Y, CasinoScreen.CANVAS_W, CasinoScreen.CANVAS_H, 0xE0140A0C);
        ctx.fill(0, CONTROLS_Y, CasinoScreen.CANVAS_W, CONTROLS_Y + 1, 0xFF5A3A1A);
        int me = mySeat();
        JsonObject seat = me < 0 ? null : seat(me);
        if (seat == null) {
            return;
        }
        int y = CONTROLS_Y + 6;
        long seconds = (CasinoClient.roomTimeLeft() + 999) / 1000;
        boolean inHand = dealt(seat) && !phase().equals("waiting") && !resultShown() && phase().equals("playing");
        if (!inHand && seat.get("chips").getAsLong() == 0) {
            drawBuyIn(ctx, y, mouseX, mouseY);
            return;
        }
        if (phase().equals("playing") && state.get("turn").getAsInt() == me && seat.has("to_call")) {
            drawMoves(ctx, seat, y, seconds, mouseX, mouseY);
            return;
        }
        Text line;
        switch (phase()) {
            case "waiting" -> line = seconds > 0
                    ? Text.translatable("casino.blockcasino.poker.next_hand", seconds)
                    : Text.translatable("casino.blockcasino.poker.waiting_players");
            case "playing" -> {
                int turn = state.get("turn").getAsInt();
                JsonObject other = turn >= 0 ? seat(turn) : null;
                line = other != null
                        ? Text.translatable("casino.blockcasino.room.waiting_for", other.get("name").getAsString(), seconds)
                        : Text.translatable("casino.blockcasino.poker.dealing");
                if (dealt(seat) && folded(seat)) {
                    line = Text.translatable("casino.blockcasino.poker.folded", line);
                }
            }
            default -> line = resultShown()
                    ? Text.translatable("casino.blockcasino.poker.next_hand", Math.max(1, seconds))
                    : Text.translatable("casino.blockcasino.poker.showdown");
        }
        centered(ctx, line, CX, CONTROLS_Y + 10, 0xFFE0D6C8);
    }

    private void drawMoves(DrawContext ctx, JsonObject seat, int y, long seconds, int mouseX, int mouseY) {
        boolean ready = !busy && !animating();
        long toCall = seat.get("to_call").getAsLong();
        long min = seat.get("min_raise").getAsLong();
        long max = seat.get("max_raise").getAsLong();
        long stack = seat.get("chips").getAsLong();
        raiseMin = min;
        raiseMax = max;
        // A new street (or hand) starts the raise at the minimum again.
        int street = state.get("round").getAsInt() * 16 + state.getAsJsonArray("board").size();
        if (raiseFor != street) {
            raiseFor = street;
            raiseTo = min;
        }
        raiseTo = MathHelper.clamp(raiseTo, min, max);
        button(ctx, 6, y, 44, Text.translatable("casino.blockcasino.poker.fold"), 0xFF7A3030, ready, mouseX, mouseY, () -> move("fold", 0));
        if (toCall == 0) {
            button(ctx, 54, y, 70, Text.translatable("casino.blockcasino.poker.check"), 0xFF1F8A4C, ready, mouseX, mouseY, () -> move("check", 0));
        } else {
            Text call = toCall >= stack
                    ? Text.translatable("casino.blockcasino.poker.call_all_in", Money.number(toCall))
                    : Text.translatable("casino.blockcasino.poker.call", Money.number(toCall));
            button(ctx, 54, y, 70, call, 0xFF1F8A4C, ready, mouseX, mouseY, () -> move("call", 0));
        }
        boolean canRaise = ready && min > 0;
        long step = state.get("big_blind").getAsLong();
        button(ctx, 130, y, 14, Text.literal("-"), 0xFF5A4A42, canRaise && raiseTo > min, mouseX, mouseY,
                () -> raiseTo = Math.max(min, raiseTo - step));
        Text raise = Text.translatable(state.get("current_bet").getAsLong() == 0 ? "casino.blockcasino.poker.bet_to" : "casino.blockcasino.poker.raise_to",
                Money.number(raiseTo));
        button(ctx, 146, y, 80, raise, 0xFF8A6A1F, canRaise, mouseX, mouseY,
                () -> move(raiseTo >= max ? "allin" : "raise", raiseTo));
        button(ctx, 228, y, 14, Text.literal("+"), 0xFF5A4A42, canRaise && raiseTo < max, mouseX, mouseY,
                () -> raiseTo = Math.min(max, raiseTo + step));
        // Pot-sized raises: the call, then the pot with it.
        long pot = state.get("pot").getAsLong();
        long current = state.get("current_bet").getAsLong();
        long half = MathHelper.clamp(current + (pot + toCall) / 2, min, max);
        long full = MathHelper.clamp(current + pot + toCall, min, max);
        button(ctx, 248, y, 38, Text.translatable("casino.blockcasino.poker.half_pot"), 0xFF3A5A8A, canRaise, mouseX, mouseY,
                () -> move(half >= max ? "allin" : "raise", half));
        button(ctx, 290, y, 34, Text.translatable("casino.blockcasino.poker.pot_raise"), 0xFF3A5A8A, canRaise, mouseX, mouseY,
                () -> move(full >= max ? "allin" : "raise", full));
        button(ctx, 328, y, 52, Text.translatable("casino.blockcasino.poker.all_in"), 0xFFB03A3A, ready && (min > 0 || toCall > 0),
                mouseX, mouseY, () -> move(min > 0 ? "allin" : "call", 0));
        String clock = seconds + "s";
        ctx.drawText(font, clock, 388, y + 4, seconds <= 5 ? 0xFFF08A7E : 0xFFC8BCA8, false);
    }

    private void drawBuyIn(DrawContext ctx, int y, int mouseX, int mouseY) {
        long min = state.get("min_buy_in").getAsLong();
        long max = state.get("max_buy_in").getAsLong();
        buyIn = MathHelper.clamp(buyIn, min, max);
        long step = state.get("big_blind").getAsLong() * 5;
        Text label = Text.translatable("casino.blockcasino.poker.buy_in_label");
        ctx.drawText(font, label, 12, y + 4, 0xFFE0D6C8, false);
        int x = 16 + font.getWidth(label);
        button(ctx, x, y, 14, Text.literal("-"), 0xFF5A4A42, buyIn > min, mouseX, mouseY, () -> buyIn = Math.max(min, buyIn - step));
        Text amount = Text.literal(Money.number(buyIn));
        Shapes.rounded(ctx, x + 16, y, x + 62, y + 15, 0xFF0B0B10);
        ctx.drawText(font, amount, x + 39 - font.getWidth(amount) / 2, y + 4, CasinoScreen.GOLD, false);
        button(ctx, x + 64, y, 14, Text.literal("+"), 0xFF5A4A42, buyIn < max, mouseX, mouseY, () -> buyIn = Math.min(max, buyIn + step));
        button(ctx, x + 82, y, 34, Text.translatable("casino.blockcasino.poker.max"), 0xFF3A5A8A, true, mouseX, mouseY, () -> buyIn = max);
        Text range = Text.translatable("casino.blockcasino.poker.buy_in_range", Money.number(min), Money.number(max));
        ctx.drawText(font, range, x + 122, y + 4, 0xFF9A8E7C, false);
        button(ctx, 338, y, 82, Text.translatable("casino.blockcasino.poker.sit_down"), 0xFF1F8A4C, !busy, mouseX, mouseY, this::buy);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double amount) {
        // Over the raise button: up and down a big blind at a time.
        if (hovered(130, CONTROLS_Y + 6, 112, 15, mouseX, mouseY) && state != null && state.has("big_blind")) {
            raiseTo = MathHelper.clamp(raiseTo + (long) Math.signum(amount) * state.get("big_blind").getAsLong(), raiseMin, raiseMax);
            return true;
        }
        return false;
    }
}
