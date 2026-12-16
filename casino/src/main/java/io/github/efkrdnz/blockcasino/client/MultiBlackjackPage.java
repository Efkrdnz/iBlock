package io.github.efkrdnz.blockcasino.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import io.github.efkrdnz.blockbank.client.Money;
import io.github.efkrdnz.blockcasino.game.Cards;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Util;
import net.minecraft.util.math.MathHelper;

/**
 * Blackjack with friends: five seats round the C of the table and one villager dealing to all
 * of them. The server runs the round (see BlackjackRoom); this page plays out each state it
 * sends: the cards fly to each seat in turn, the dealer reaches for every one, and results show
 * once the dealer's cards are down. Split hands sit side by side at the seat, smaller.
 */
public class MultiBlackjackPage extends CasinoPage {
    private static final int CX = CasinoScreen.CANVAS_W / 2;
    private static final int SEATS = 5;
    private static final int TABLE_TOP = 88;
    private static final int RX = 198;
    private static final int RY = 126;
    private static final int DEALER_Y = 92;
    private static final int DEALER_X = CX - 26;
    private static final int SPREAD = 16;
    private static final int SHOE_X = CX + 92;
    private static final int SHOE_Y = TABLE_TOP + 2;
    /** The seats sit on this ellipse inside the rail, from the dealer's left (screen right). */
    private static final float SEAT_RX = 160;
    private static final float SEAT_RY = 80;
    private static final float CARD_SCALE = 0.8f;
    private static final int SEAT_SPREAD = 9;
    private static final int CONTROLS_Y = 198;
    private static final int PRINT = 0x90E9DCA6;
    private static final long DEAL_MS = 380;
    private static final long DEALER_DRAW_MS = 650;
    private static final long FLY_MS = 280;
    private static final long FLIP_MS = 420;
    private static final long TURN_MS = 260;
    private static final long REACH_MS = 170;
    private static final long FLICK_MS = 180;
    private static final long TURN_TIME_MS = 25_000;
    private static final float SPLIT_SCALE = 0.62f;

    private static long lastBet = 10;

    /** A card on the table: where it goes, when it is dealt, and maybe when it is turned over. */
    private static final class Shown {
        int card;
        final long at;
        float x;
        float y;
        float scale;
        int flipTo = Cards.HIDDEN;
        long flipAt = -1;
        boolean landed;
        boolean turned;
        float fromX = Float.NaN;
        float fromY;
        /** Where it was last drawn once down, so it can slide when a split moves it. */
        float px = Float.NaN;
        float py;
        float ps;

        Shown(int card, long at, float x, float y, float scale) {
            this.card = card;
            this.at = at;
            this.x = x;
            this.y = y;
            this.scale = scale;
        }

        int visible(long now) {
            return flipAt >= 0 && now >= flipAt + TURN_MS / 2 ? flipTo : card;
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
    /** Each seat's hands, more than one after a split. */
    @SuppressWarnings("unchecked")
    private final List<List<Shown>>[] seatHands = new List[SEATS];
    private final List<Shown> dealerCards = new ArrayList<>();
    private JsonObject state;
    private int version = -1;
    private int shownRound = -1;
    private boolean first = true;
    private long nextFree;
    private long resultAt = -1;
    private boolean reacted;
    private boolean busy;
    private long bet = lastBet;
    private long lastFrame;

    public MultiBlackjackPage(CasinoScreen screen) {
        super(screen);
        for (int i = 0; i < SEATS; i++) {
            seatHands[i] = new ArrayList<>();
        }
        sync();
    }

    @Override
    public Text title() {
        return Text.translatable("casino.blockcasino.blackjack");
    }

    // ---- the seats ----

    /** Degrees round the seat ellipse, clockwise from the right. */
    private static float seatAngle(int seat) {
        return (25 + 32.5f * seat) * MathHelper.RADIANS_PER_DEGREE;
    }

    private static float seatX(int seat) {
        return CX + SEAT_RX * MathHelper.cos(seatAngle(seat));
    }

    private static float seatY(int seat) {
        return TABLE_TOP + SEAT_RY * MathHelper.sin(seatAngle(seat));
    }

    private static float cardX(int seat, int index) {
        return seatX(seat) - 13 + index * SEAT_SPREAD;
    }

    /** A card in one of several hands at a seat: the hands side by side, each fanned a little. */
    private static float splitX(int seat, int hand, int hands, int index) {
        return seatX(seat) + (hand - (hands - 1) / 2f) * 26 - 9 + index * 5;
    }

    private static float splitY(int seat) {
        return seatY(seat) - 8;
    }

    /** Puts every card of a seat where it belongs now; cards already down slide there. */
    private void layout(int seat) {
        List<List<Shown>> hands = seatHands[seat];
        for (int h = 0; h < hands.size(); h++) {
            List<Shown> list = hands.get(h);
            for (int j = 0; j < list.size(); j++) {
                Shown s = list.get(j);
                if (hands.size() == 1) {
                    s.x = cardX(seat, j);
                    s.y = cardY(seat);
                    s.scale = CARD_SCALE;
                } else {
                    s.x = splitX(seat, h, hands.size(), j);
                    s.y = splitY(seat);
                    s.scale = SPLIT_SCALE;
                }
            }
        }
    }

    private List<Shown> seatCards(int seat) {
        List<Shown> all = new ArrayList<>();
        seatHands[seat].forEach(all::addAll);
        return all;
    }

    private static float cardY(int seat) {
        return seatY(seat) - 12;
    }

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
        return state == null ? "betting" : state.get("phase").getAsString();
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

    @Override
    public long heldBalance() {
        int me = mySeat();
        if (!phase().equals("result") || resultShown() || me < 0 || !state.has("balance")) {
            return -1;
        }
        JsonObject seat = seat(me);
        long payout = seat.has("payout") ? seat.get("payout").getAsLong() : 0;
        return state.get("balance").getAsLong() - payout;
    }

    @Override
    public void tick() {
        dealer.tick();
    }

    // ---- following the server ----

    private void sync() {
        if (CasinoClient.roomVersion() == version) {
            return;
        }
        version = CasinoClient.roomVersion();
        JsonObject next = CasinoClient.room();
        if (next == null || !next.get("game").getAsString().equals("blackjack")) {
            screen.show(new RoomsPage(screen));
            return;
        }
        apply(next);
    }

    /** Lines up whatever is new in this state to be dealt, one card after another. */
    private void apply(JsonObject next) {
        long now = now();
        boolean instant = first;
        first = false;
        String phase = next.get("phase").getAsString();
        int round = next.get("round").getAsInt();
        JsonArray seats = next.getAsJsonArray("seats");
        List<Integer> dealer = ints(next.getAsJsonArray("dealer"));
        state = next;
        if (phase.equals("betting")) {
            clearCards();
            resultAt = -1;
            return;
        }
        long t = instant ? now - 10_000 : Math.max(now + 120, nextFree);
        if (round != shownRound) {
            // A new deal: a card to each seat in the round, then the dealer, twice.
            clearCards();
            shownRound = round;
            resultAt = -1;
            reacted = instant;
            for (int pass = 0; pass < 2; pass++) {
                for (int i = 0; i < SEATS; i++) {
                    List<List<Integer>> hands = seatCards(seats, i);
                    if (hands.isEmpty()) {
                        continue;
                    }
                    if (seatHands[i].isEmpty()) {
                        seatHands[i].add(new ArrayList<>());
                    }
                    List<Integer> cards = hands.get(0);
                    if (cards.size() > pass) {
                        seatHands[i].get(0).add(new Shown(cards.get(pass), t, cardX(i, pass), cardY(i), CARD_SCALE));
                        t += DEAL_MS;
                    }
                }
                if (dealer.size() > pass) {
                    dealerCards.add(new Shown(pass == 0 ? dealer.get(0) : Cards.HIDDEN, t, DEALER_X + pass * SPREAD, DEALER_Y, 1));
                    t += DEAL_MS;
                }
            }
        }
        for (int i = 0; i < SEATS; i++) {
            List<List<Integer>> hands = seatCards(seats, i);
            if (hands.isEmpty()) {
                // The player left: their cards go.
                seatHands[i].clear();
                continue;
            }
            // Cards already down are matched by value, so a split card slides to its new hand.
            List<Shown> pool = seatCards(i);
            List<List<Shown>> rebuilt = new ArrayList<>();
            for (List<Integer> cards : hands) {
                List<Shown> list = new ArrayList<>();
                for (int card : cards) {
                    Shown found = null;
                    for (Shown s : pool) {
                        if (s.card == card) {
                            found = s;
                            break;
                        }
                    }
                    if (found != null) {
                        pool.remove(found);
                    } else {
                        found = new Shown(card, t, 0, 0, CARD_SCALE);
                        t += DEAL_MS;
                    }
                    list.add(found);
                }
                rebuilt.add(list);
            }
            seatHands[i].clear();
            seatHands[i].addAll(rebuilt);
            layout(i);
        }
        if (dealerCards.size() >= 2) {
            Shown hole = dealerCards.get(1);
            if (hole.card == Cards.HIDDEN && hole.flipAt < 0 && dealer.get(1) != Cards.HIDDEN) {
                hole.flipTo = dealer.get(1);
                hole.flipAt = t;
                t += FLIP_MS;
            }
        }
        for (int i = dealerCards.size(); i < dealer.size(); i++) {
            dealerCards.add(new Shown(dealer.get(i), t, DEALER_X + i * SPREAD, DEALER_Y, 1));
            t += DEALER_DRAW_MS;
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
            resultAt = t + 150;
        }
    }

    /** The cards of each of a seat's hands; empty when nobody is dealt in there. */
    private static List<List<Integer>> seatCards(JsonArray seats, int i) {
        JsonElement seat = seats.get(i);
        List<List<Integer>> hands = new ArrayList<>();
        if (!seat.isJsonNull()) {
            for (JsonElement h : seat.getAsJsonObject().getAsJsonArray("hands")) {
                hands.add(ints(h.getAsJsonObject().getAsJsonArray("cards")));
            }
        }
        return hands;
    }

    private void clearCards() {
        for (List<List<Shown>> hands : seatHands) {
            hands.clear();
        }
        dealerCards.clear();
    }

    private List<Shown> allCards() {
        List<Shown> all = new ArrayList<>(dealerCards);
        for (int i = 0; i < SEATS; i++) {
            all.addAll(seatCards(i));
        }
        return all;
    }

    private static List<Integer> ints(JsonArray array) {
        List<Integer> list = new ArrayList<>();
        array.forEach(e -> list.add(e.getAsInt()));
        return list;
    }

    // ---- asking the server ----

    private void placeBet() {
        if (bet < screen.minBet) {
            screen.flash(Text.translatable("casino.blockcasino.pick_bet"));
            return;
        }
        if (bet > screen.balance()) {
            screen.flash(Text.translatable("casino.blockcasino.error.insufficient"));
            return;
        }
        JsonObject args = new JsonObject();
        args.addProperty("bet", bet);
        lastBet = bet;
        act("bet", args);
        screen.play(SoundEvents.BLOCK_STONE_BUTTON_CLICK_ON, 1.4f, 0.7f);
    }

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

    private void move(String action) {
        if (animating()) {
            return;
        }
        screen.play(SoundEvents.UI_BUTTON_CLICK.value(), 1.2f, 0.6f);
        act(action, new JsonObject());
    }

    private void insure(boolean take) {
        if (animating()) {
            return;
        }
        screen.play(SoundEvents.UI_BUTTON_CLICK.value(), 1.2f, 0.6f);
        JsonObject args = new JsonObject();
        args.addProperty("take", take);
        act("insure", args);
    }

    /** Back gets up from the table; a hand in play stands, and is still paid. */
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
        float slide = lastFrame == 0 ? 1 : 1 - (float) Math.exp(-(now - lastFrame) / 70.0);
        lastFrame = now;
        animateDealer(now);
        dealer.drawBody(ctx, delta);
        var m = ctx.getMatrices();
        m.push();
        m.translate(0, 0, 150);
        drawTable(ctx);
        BlackjackPage.drawShoe(ctx, font, SHOE_X, SHOE_Y);
        drawHeader(ctx, mouseX, mouseY);
        for (int i = 0; i < SEATS; i++) {
            drawSeat(ctx, i, now);
        }
        drawDealerTotal(ctx, now);
        drawControls(ctx, mouseX, mouseY);
        m.pop();
        dealer.drawArms(ctx);
        m.push();
        m.translate(0, 0, 300);
        if (holding) {
            float[] h = dealer.hand();
            CardArt.card(ctx, font, h[0] - CardArt.CARD_W / 2f, h[1] - CardArt.CARD_H / 2f, Cards.HIDDEN, 1);
        }
        drawCards(ctx, dealerCards, now, slide);
        for (int i = 0; i < SEATS; i++) {
            drawCards(ctx, seatCards(i), now, slide);
            drawActiveHand(ctx, i);
        }
        if (resultShown()) {
            react();
            for (int i = 0; i < SEATS; i++) {
                drawOutcome(ctx, i);
            }
        }
        m.pop();
    }

    /** As at the solo table: to the shoe before each card, a flick to where it goes, onto the hole card to turn it. */
    private void animateDealer(long now) {
        long latest = Long.MIN_VALUE;
        float tx = 0;
        float ty = 0;
        boolean pick = false;
        for (Shown s : allCards()) {
            if (!s.landed && now >= s.at - REACH_MS && now < s.at && s.at - REACH_MS > latest) {
                latest = s.at - REACH_MS;
                tx = SHOE_X + 13;
                ty = SHOE_Y + 4;
                pick = true;
            }
            if (now >= s.at && now < s.at + FLICK_MS && s.at > latest) {
                latest = s.at;
                tx = s.centerX();
                ty = s.centerY();
                pick = false;
            }
            if (s.flipAt >= 0 && now >= s.flipAt - 150 && now < s.flipAt + TURN_MS && s.flipAt - 150 > latest) {
                latest = s.flipAt - 150;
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
                // Waits on the player whose turn it is.
                dealer.lookAt((seatX(turn) - CX) / 120f, 0.7f);
            } else {
                dealer.lookAt(0, phase().equals("betting") ? 0.3f : 0.05f);
            }
        } else {
            dealer.reach(tx, ty);
            dealer.restOtherHand(TABLE_TOP);
            dealer.lookAt((tx - CX) / 120f, pick ? 0.35f : 0.45f + (ty - DEALER_Y) / 120f);
        }
    }

    private void drawTable(DrawContext ctx) {
        Parlor.table(ctx, CX, TABLE_TOP, RX, RY);
        printed(ctx, Text.translatable("casino.blockcasino.felt.pays"), TABLE_TOP + 35, 0.7f);
        printed(ctx, Text.translatable("casino.blockcasino.felt.dealer"), TABLE_TOP + 42, 0.55f);
        printed(ctx, Text.translatable("casino.blockcasino.felt.insurance"), TABLE_TOP + 48, 0.55f);
    }

    private void printed(DrawContext ctx, Text text, int y, float scale) {
        var m = ctx.getMatrices();
        m.push();
        m.translate(CX, y, 0);
        m.scale(scale, scale, 1);
        ctx.drawText(font, text, -font.getWidth(text) / 2, 0, PRINT, false);
        m.pop();
    }

    /** Whose table it is and who sits at it, and the way to invite more. */
    private void drawHeader(DrawContext ctx, int mouseX, int mouseY) {
        Text name = RoomsPage.tableName(state.get("host").getAsString(), "blackjack");
        ctx.drawText(font, name, 6, 4, CasinoScreen.GOLD, true);
        int players = state.getAsJsonArray("members").size();
        Text count = Text.translatable("casino.blockcasino.rooms.seats", players, SEATS);
        ctx.drawText(font, count, 6, 14, 0xFFC8BCA8, false);
        if (players < SEATS) {
            button(ctx, CasinoScreen.CANVAS_W - 62, 4, 56, Text.translatable("casino.blockcasino.invite"), 0xFF3A5A8A, true,
                    mouseX, mouseY, () -> screen.show(new InvitePage(screen, this)));
        }
    }

    private void drawSeat(DrawContext ctx, int i, long now) {
        float sx = seatX(i);
        float sy = seatY(i);
        JsonObject seat = seat(i);
        boolean turn = phase().equals("playing") && state.get("turn").getAsInt() == i;
        boolean dealt = !seatHands[i].isEmpty();
        if (seat == null || !dealt) {
            Shapes.ring(ctx, sx, sy, 12, 13, seat == null ? 0x40E9DCA6 : PRINT);
        }
        if (seat == null) {
            return;
        }
        boolean you = seat.get("you").getAsBoolean();
        if (turn) {
            Shapes.ellipseRing(ctx, sx + 1, sy, 30, 22, 1.5f, 0, 360, CasinoScreen.GOLD);
        }
        // The chips: the bet (every hand's), or what it won once the result shows.
        long amount = handsStake(seat);
        long insurance = seat.has("insurance") && seat.get("insurance").getAsString().equals("taken")
                ? seat.get("insurance_cost").getAsLong() : 0;
        if (amount == 0) {
            amount = seat.get("bet").getAsLong();
        }
        if (resultShown()) {
            amount = seat.has("payout") ? seat.get("payout").getAsLong() : 0;
            insurance = 0;
        }
        if (amount > 0) {
            if (!dealt) {
                CardArt.stack(ctx, font, sx, sy + 3, 8, amount);
            } else {
                CardArt.stack(ctx, font, sx - 23 - (seatHands[i].size() > 1 ? 13 * (seatHands[i].size() - 1) : 0), sy + 8, 6.5f, amount);
            }
        }
        if (insurance > 0) {
            CardArt.stack(ctx, font, sx + 25 + (seatHands[i].size() > 1 ? 13 * (seatHands[i].size() - 1) : 0), sy + 9, 5, insurance);
        }
        // The name, under the cards.
        String name = seat.get("name").getAsString();
        var m = ctx.getMatrices();
        m.push();
        m.translate(sx, sy + 15, 0);
        m.scale(0.75f, 0.75f, 1);
        int color = you ? CasinoScreen.GOLD : turn ? 0xFFFFFFFF : 0xFFE0D6C8;
        ctx.drawText(font, name, -font.getWidth(name) / 2, 0, color, true);
        m.pop();
        if (turn) {
            // The time left to decide.
            float left = MathHelper.clamp(CasinoClient.roomTimeLeft() / (float) TURN_TIME_MS, 0, 1);
            int w = 30;
            ctx.fill((int) sx - w / 2, (int) sy + 23, (int) sx + w / 2, (int) sy + 25, 0x80000000);
            ctx.fill((int) sx - w / 2, (int) sy + 23, (int) (sx - w / 2f + w * left), (int) sy + 25,
                    left < 0.25f ? 0xFFF08A7E : CasinoScreen.GOLD);
        }
        if (!resultShown()) {
            // The total, or each hand's after a split.
            StringBuilder text = new StringBuilder();
            for (List<Shown> hand : seatHands[i]) {
                List<Integer> landed = landed(hand, now);
                if (!landed.isEmpty()) {
                    text.append(text.isEmpty() ? "" : " · ").append(BlackjackPage.total(landed));
                }
            }
            if (!text.isEmpty()) {
                int w = font.getWidth(text.toString()) + 8;
                int right = seatHands[i].size() > 1 ? (int) sx + w / 2 : (int) sx + 12;
                BlackjackPage.pill(ctx, font, right, (int) sy - 25, text.toString());
            }
        }
    }

    /** The bet on all of a seat's hands, doubles included; 0 before the deal. */
    private static long handsStake(JsonObject seat) {
        long sum = 0;
        for (JsonElement h : seat.getAsJsonArray("hands")) {
            JsonObject o = h.getAsJsonObject();
            sum += o.get("bet").getAsLong() * (o.get("doubled").getAsBoolean() ? 2 : 1);
        }
        return sum;
    }

    /** A gold line under the hand being played, when the seat has split. */
    private void drawActiveHand(DrawContext ctx, int i) {
        JsonObject seat = seat(i);
        List<List<Shown>> hands = seatHands[i];
        if (seat == null || hands.size() < 2 || !phase().equals("playing") || state.get("turn").getAsInt() != i || animating()) {
            return;
        }
        int active = seat.get("active").getAsInt();
        if (active >= hands.size()) {
            return;
        }
        List<Shown> hand = hands.get(active);
        float left = splitX(i, active, hands.size(), 0);
        float right = splitX(i, active, hands.size(), hand.size() - 1) + CardArt.CARD_W * SPLIT_SCALE;
        int y = (int) (splitY(i) + CardArt.CARD_H * SPLIT_SCALE + 2);
        ctx.fill((int) left, y, (int) right, y + 1, CasinoScreen.GOLD);
    }

    private void drawDealerTotal(DrawContext ctx, long now) {
        List<Integer> theirs = landed(dealerCards, now);
        if (!theirs.isEmpty()) {
            BlackjackPage.pill(ctx, font, DEALER_X - 8, DEALER_Y + 10, BlackjackPage.total(theirs));
        }
    }

    private static List<Integer> landed(List<Shown> cards, long now) {
        List<Integer> out = new ArrayList<>();
        for (Shown s : cards) {
            if (s.landed) {
                int card = s.visible(now);
                if (card != Cards.HIDDEN) {
                    out.add(card);
                }
            }
        }
        return out;
    }

    private void drawCards(DrawContext ctx, List<Shown> cards, long now, float slide) {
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
            float x;
            float y;
            float scale;
            if (t < 1) {
                x = MathHelper.lerp(t, s.fromX, s.x);
                y = MathHelper.lerp(t, s.fromY, s.y);
                scale = MathHelper.lerp(t, 1, s.scale);
            } else {
                if (Float.isNaN(s.px)) {
                    s.px = s.x;
                    s.py = s.y;
                    s.ps = s.scale;
                }
                s.px = MathHelper.lerp(slide, s.px, s.x);
                s.py = MathHelper.lerp(slide, s.py, s.y);
                s.ps = MathHelper.lerp(slide, s.ps, s.scale);
                x = s.px;
                y = s.py;
                scale = s.ps;
            }
            if (!s.landed && t >= 1) {
                s.landed = true;
                screen.play(SoundEvents.ITEM_BOOK_PAGE_TURN, 1.3f + (i % 3) * 0.08f, 0.9f);
            }
            int card = s.card;
            float squeeze = 1;
            if (s.flipAt >= 0 && now >= s.flipAt) {
                float f = Math.min(1, (now - s.flipAt) / (float) TURN_MS);
                squeeze = Math.abs(1 - 2 * f);
                card = f >= 0.5f ? s.flipTo : s.card;
                if (f >= 0.5f && !s.turned) {
                    s.turned = true;
                    screen.play(SoundEvents.ITEM_BOOK_PAGE_TURN, 1.0f, 0.9f);
                }
            }
            m.push();
            m.translate(x, y, 0);
            m.scale(scale, scale, 1);
            CardArt.card(ctx, font, 0, 0, card, squeeze);
            m.pop();
        }
    }

    /** What each hand came to, over its cards. */
    private void drawOutcome(DrawContext ctx, int i) {
        JsonObject seat = seat(i);
        String outcome = seat == null ? null : seatOutcome(seat);
        if (outcome == null || seatHands[i].isEmpty()) {
            return;
        }
        long net = seatNet(seat);
        boolean you = seat.get("you").getAsBoolean();
        // "You win" only over your own hand.
        Text title = Text.translatable("casino.blockcasino.result." + (outcome.equals("win") && !you ? "win_other" : outcome));
        String amount = net > 0 ? "+" + Money.number(net) : net < 0 ? "-" + Money.number(-net) : "±0";
        int color = net > 0 ? 0xFF7CE0A0 : net < 0 ? 0xFFF08A7E : 0xFFE0D6C8;
        float sx = seatX(i) + 1;
        float sy = seatY(i) - 34;
        int w = (int) Math.max(font.getWidth(title) * 0.75f, font.getWidth(amount)) + 10;
        Shapes.rounded(ctx, (int) sx - w / 2 - 1, (int) sy - 1, (int) sx + w / 2 + 1, (int) sy + 21,
                net > 0 ? CasinoScreen.GOLD : you ? 0xFFB8A890 : 0xFF6A5A4A);
        Shapes.rounded(ctx, (int) sx - w / 2, (int) sy, (int) sx + w / 2, (int) sy + 20, 0xE8140A0C);
        var m = ctx.getMatrices();
        m.push();
        m.translate(sx, sy + 3, 0);
        m.scale(0.75f, 0.75f, 1);
        ctx.drawText(font, title, -font.getWidth(title) / 2, 0, net > 0 ? CasinoScreen.GOLD : 0xFFFFFFFF, true);
        m.pop();
        ctx.drawText(font, amount, (int) sx - font.getWidth(amount) / 2, (int) sy + 11, color, true);
    }

    /** What the seat won or lost this round, insurance included. */
    private static long seatNet(JsonObject seat) {
        long payout = seat.has("payout") ? seat.get("payout").getAsLong() : 0;
        return payout - (seat.has("stake") ? seat.get("stake").getAsLong() : 0);
    }

    /** The seat's result: its hand's when it had one, otherwise by what it won; null before the end. */
    private static String seatOutcome(JsonObject seat) {
        JsonArray hands = seat.getAsJsonArray("hands");
        if (hands.isEmpty() || !hands.get(0).getAsJsonObject().has("payout")) {
            return null;
        }
        if (hands.size() == 1) {
            return hands.get(0).getAsJsonObject().get("outcome").getAsString();
        }
        long net = seatNet(seat);
        return net > 0 ? "win" : net < 0 ? "lose" : "push";
    }

    private void react() {
        if (reacted) {
            return;
        }
        reacted = true;
        int me = mySeat();
        JsonObject seat = me < 0 ? null : seat(me);
        String outcome = seat == null ? null : seatOutcome(seat);
        if (outcome == null) {
            return;
        }
        switch (outcome) {
            case "blackjack", "win", "dealer_bust" -> {
                dealer.shakeHead();
                screen.play(SoundEvents.ENTITY_VILLAGER_NO, 1, 0.8f);
                screen.play(SoundEvents.ENTITY_PLAYER_LEVELUP, 1.4f, 0.5f);
            }
            case "push" -> screen.play(SoundEvents.ENTITY_VILLAGER_AMBIENT, 1, 0.8f);
            default -> screen.play(SoundEvents.ENTITY_VILLAGER_YES, 1, 0.8f);
        }
    }

    // ---- controls ----

    private void drawControls(DrawContext ctx, int mouseX, int mouseY) {
        ctx.fill(0, CONTROLS_Y, CasinoScreen.CANVAS_W, CasinoScreen.CANVAS_H, 0xE0140A0C);
        ctx.fill(0, CONTROLS_Y, CasinoScreen.CANVAS_W, CONTROLS_Y + 1, 0xFF5A3A1A);
        int y = CONTROLS_Y + 6;
        int me = mySeat();
        JsonObject seat = me < 0 ? null : seat(me);
        long seconds = (CasinoClient.roomTimeLeft() + 999) / 1000;
        switch (phase()) {
            case "betting" -> {
                if (seat != null && seat.get("bet").getAsLong() == 0) {
                    for (int i = 0; i < CardArt.CHIPS.length; i++) {
                        long value = CardArt.CHIPS[i];
                        int x = 16 + i * 24;
                        boolean over = hovered(x - 10, y - 2, 20, 20, mouseX, mouseY);
                        CardArt.chip(ctx, font, x, y + 7 - (over ? 2 : 0), 9, value, true);
                        screen.hit(x - 10, y - 2, 20, 20, () -> addChip(value));
                    }
                    Text label = Text.translatable("casino.blockcasino.bet", Money.number(bet));
                    ctx.drawText(font, label, 136, y + 4, 0xFFFFFFFF, true);
                    if (seconds > 0) {
                        Text clock = Text.translatable("casino.blockcasino.room.deal_in", seconds);
                        ctx.drawText(font, clock, 210, y + 4, seconds <= 5 ? 0xFFF08A7E : 0xFFC8BCA8, false);
                    }
                    button(ctx, 290, y, 56, Text.translatable("casino.blockcasino.clear"), 0xFF5A4A42, bet > 0, mouseX, mouseY, () -> {
                        bet = 0;
                        screen.play(SoundEvents.UI_BUTTON_CLICK.value(), 1);
                    });
                    button(ctx, 352, y, 68, Text.translatable("casino.blockcasino.room.place_bet"), 0xFF1F8A4C, !busy && bet > 0,
                            mouseX, mouseY, this::placeBet);
                } else {
                    status(ctx, seconds > 0
                            ? Text.translatable("casino.blockcasino.room.waiting_bets", seconds)
                            : Text.translatable("casino.blockcasino.room.waiting_bets_open"));
                }
            }
            case "insurance" -> {
                if (seat != null && seat.has("insurance") && seat.get("insurance").getAsString().equals("offered")) {
                    boolean ready = !busy && !animating();
                    long cost = seat.get("insurance_cost").getAsLong();
                    BlackjackPage.drawInsurancePrompt(ctx, font, y, cost);
                    button(ctx, CX + 32, y, 72, Text.translatable("casino.blockcasino.insurance.take"), 0xFF8A6A1F,
                            ready && cost <= screen.balance(), mouseX, mouseY, () -> insure(true));
                    button(ctx, CX + 110, y, 72, Text.translatable("casino.blockcasino.insurance.decline"), 0xFF5A4A42,
                            ready, mouseX, mouseY, () -> insure(false));
                    String clock = seconds + "s";
                    ctx.drawText(font, clock, CX + 190, y + 4, seconds <= 3 ? 0xFFF08A7E : 0xFFC8BCA8, false);
                } else {
                    status(ctx, Text.translatable("casino.blockcasino.room.waiting_insurance", Math.max(0, seconds)));
                }
            }
            case "playing" -> {
                int turn = state.get("turn").getAsInt();
                if (turn == me && me >= 0) {
                    boolean ready = !busy && !animating();
                    JsonArray hands = seat.getAsJsonArray("hands");
                    int active = seat.get("active").getAsInt();
                    long more = active < hands.size() ? hands.get(active).getAsJsonObject().get("bet").getAsLong() : Long.MAX_VALUE;
                    boolean afford = more <= screen.balance();
                    boolean canDouble = ready && seat.get("can_double").getAsBoolean() && afford;
                    boolean canSplit = ready && seat.get("can_split").getAsBoolean() && afford;
                    button(ctx, CX - 140, y, 64, Text.translatable("casino.blockcasino.hit"), 0xFF1F8A4C, ready, mouseX, mouseY, () -> move("hit"));
                    button(ctx, CX - 68, y, 64, Text.translatable("casino.blockcasino.stand"), 0xFFB03A3A, ready, mouseX, mouseY, () -> move("stand"));
                    button(ctx, CX + 4, y, 64, Text.translatable("casino.blockcasino.double"), 0xFF8A6A1F, canDouble, mouseX, mouseY, () -> move("double"));
                    button(ctx, CX + 76, y, 64, Text.translatable("casino.blockcasino.split"), 0xFF2F5A8A, canSplit, mouseX, mouseY, () -> move("split"));
                    String clock = seconds + "s";
                    ctx.drawText(font, clock, CX + 150, y + 4, seconds <= 5 ? 0xFFF08A7E : 0xFFC8BCA8, false);
                } else if (turn >= 0 && seat(turn) != null) {
                    status(ctx, Text.translatable("casino.blockcasino.room.waiting_for", seat(turn).get("name").getAsString(), seconds));
                } else {
                    status(ctx, Text.translatable("casino.blockcasino.room.dealer_plays"));
                }
            }
            default -> status(ctx, resultShown()
                    ? Text.translatable("casino.blockcasino.room.next_round", Math.max(1, seconds))
                    : Text.translatable("casino.blockcasino.room.dealer_plays"));
        }
    }

    private void status(DrawContext ctx, Text text) {
        centered(ctx, text, CX, CONTROLS_Y + 10, 0xFFE0D6C8);
    }

    private void addChip(long value) {
        long next = bet + value;
        if (next > screen.maxBet) {
            screen.flash(Text.translatable("casino.blockcasino.error.bet_too_high"));
            return;
        }
        if (next > screen.balance()) {
            screen.flash(Text.translatable("casino.blockcasino.error.insufficient"));
            return;
        }
        bet = next;
        screen.play(SoundEvents.BLOCK_STONE_BUTTON_CLICK_ON, 1.6f, 0.6f);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 1 && phase().equals("betting")) {
            int y = CONTROLS_Y + 6;
            for (int i = 0; i < CardArt.CHIPS.length; i++) {
                int x = 16 + i * 24;
                if (hovered(x - 10, y - 2, 20, 20, mouseX, mouseY)) {
                    bet = Math.max(0, bet - CardArt.CHIPS[i]);
                    screen.play(SoundEvents.BLOCK_STONE_BUTTON_CLICK_OFF, 1.4f, 0.6f);
                    return true;
                }
            }
        }
        return false;
    }
}
