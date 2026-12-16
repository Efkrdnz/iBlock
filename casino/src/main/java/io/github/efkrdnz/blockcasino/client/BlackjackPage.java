package io.github.efkrdnz.blockcasino.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import io.github.efkrdnz.blockbank.client.Money;
import io.github.efkrdnz.blockcasino.game.Blackjack;
import io.github.efkrdnz.blockcasino.game.Cards;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Util;
import net.minecraft.util.math.MathHelper;

/**
 * Blackjack against the house. A villager deals at a C-shaped table: you pick a bet with the
 * chips and deal, then hit, stand, double or split, and take insurance when the dealer shows
 * an ace. The server deals every card; this page only plays
 * out what it sends, one card at a time, and holds back the balance until the hand is shown.
 */
public class BlackjackPage extends CasinoPage {
    private static final int CX = CasinoScreen.CANVAS_W / 2;
    private static final int TABLE_TOP = 88;
    private static final int RX = 198;
    private static final int RY = 126;
    private static final int DEALER_Y = 92;
    private static final int PLAYER_Y = 156;
    private static final int CARDS_X = CX - 26;
    private static final int SPREAD = 16;
    /** Split hands sit side by side around here, clear of the betting circle. */
    private static final int SPLIT_CENTER = CX + 26;
    private static final int SHOE_X = CX + 128;
    private static final int SHOE_Y = TABLE_TOP + 2;
    private static final int BET_X = CX - 98;
    private static final int BET_Y = 174;
    private static final int CONTROLS_Y = 198;
    private static final int PRINT = 0x90E9DCA6;
    private static final long DEAL_MS = 380;
    private static final long DEALER_DRAW_MS = 650;
    private static final long FLY_MS = 280;
    private static final long FLIP_MS = 420;
    private static final long TURN_MS = 260;
    /** How long before a card is dealt the hand goes to the shoe for it, and how long the flick lasts. */
    private static final long REACH_MS = 170;
    private static final long FLICK_MS = 180;

    /** The bet of the last hand, offered again for the next one. */
    private static long lastBet = 10;

    /** A card on the table as it is being shown: dealt at {@code at}, maybe turned over at {@code flipAt}. */
    private static final class Shown {
        int card;
        final long at;
        int flipTo = Cards.HIDDEN;
        long flipAt = -1;
        boolean landed;
        boolean turned;
        /** Where it left the dealer's hand; set when it does. */
        float fromX = Float.NaN;
        float fromY;
        /** Where it was last drawn once on the table, so it can slide when the hands move. */
        float px = Float.NaN;
        float py;

        Shown(int card, long at) {
            this.card = card;
            this.at = at;
        }

        int visible(long now) {
            return flipAt >= 0 && now >= flipAt + TURN_MS / 2 ? flipTo : card;
        }
    }

    /** Sized so the hands rest on the table's edge, with the cap near the top. */
    private final Dealer dealer = new Dealer(CX, 138, 122);
    /** Whether the dealer has a card in its hand, on its way from the shoe. */
    private boolean holding;
    /** The player's hands, more than one after a split. */
    private final List<List<Shown>> playerHands = new ArrayList<>();
    private final List<Shown> dealerCards = new ArrayList<>();
    private long bet = lastBet;
    private JsonObject hand;
    private long staked = -1;
    private long nextFree;
    private long resultAt = -1;
    private boolean reacted;
    private boolean busy;
    private long lastFrame;

    public BlackjackPage(CasinoScreen screen) {
        super(screen);
    }

    @Override
    public Text title() {
        return Text.translatable("casino.blockcasino.blackjack");
    }

    /** Shows a hand left open earlier straight away, without dealing it again. */
    void resume(JsonObject hand) {
        apply(hand, true, true);
    }

    // ---- state ----

    private long now() {
        return Util.getMeasuringTimeMs();
    }

    private boolean playing() {
        return hand != null && !hand.get("over").getAsBoolean();
    }

    /** Whether the player is being asked about insurance. */
    private boolean insuranceOffered() {
        return playing() && hand.has("insurance") && hand.get("insurance").getAsString().equals("offered");
    }

    private boolean animating() {
        return now() < nextFree;
    }

    /** Whether the player can choose a bet and deal: no hand, or the last one is over and shown. */
    private boolean betting() {
        return hand == null || (!playing() && resultAt >= 0 && now() >= resultAt);
    }

    @Override
    public long heldBalance() {
        return hand != null && !playing() && now() < resultAt ? staked : -1;
    }

    @Override
    public void tick() {
        dealer.tick();
    }

    // ---- server ----

    private void deal() {
        if (busy) {
            return;
        }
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
        send("bj_deal", args, true);
    }

    private void move(String action) {
        move(action, new JsonObject());
    }

    private void move(String action, JsonObject args) {
        if (busy || !playing() || animating()) {
            return;
        }
        screen.play(SoundEvents.UI_BUTTON_CLICK.value(), 1.2f, 0.6f);
        send(action, args, false);
    }

    private void insure(boolean take) {
        JsonObject args = new JsonObject();
        args.addProperty("take", take);
        move("bj_insure", args);
    }

    private void send(String action, JsonObject args, boolean fresh) {
        busy = true;
        CasinoClient.request(action, args).whenComplete((json, error) -> client.execute(() -> {
            busy = false;
            if (error != null) {
                screen.flash(CasinoException.describe(error));
                return;
            }
            if (fresh) {
                lastBet = bet;
            }
            staked = json.get("staked").getAsLong();
            apply(json.getAsJsonObject("hand"), fresh, false);
        }));
    }

    /**
     * Lines up the new cards to be dealt one after another. Cards already on the table are
     * matched to the new hands by value, so after a split the second card slides across to
     * its own hand.
     */
    private void apply(JsonObject next, boolean fresh, boolean instant) {
        long now = now();
        long t = instant ? now - 10_000 : Math.max(now + 120, nextFree);
        List<List<Integer>> p = new ArrayList<>();
        for (var h : next.getAsJsonArray("hands")) {
            p.add(ints(h.getAsJsonObject().getAsJsonArray("cards")));
        }
        List<Integer> d = ints(next.getAsJsonArray("dealer"));
        if (fresh) {
            playerHands.clear();
            dealerCards.clear();
            resultAt = -1;
            reacted = instant;
            List<Integer> first = p.get(0);
            List<Shown> mine = new ArrayList<>();
            playerHands.add(mine);
            mine.add(new Shown(first.get(0), t));
            t += DEAL_MS;
            dealerCards.add(new Shown(d.get(0), t));
            t += DEAL_MS;
            mine.add(new Shown(first.get(1), t));
            t += DEAL_MS;
            dealerCards.add(new Shown(Cards.HIDDEN, t));
            t += DEAL_MS;
        }
        List<Shown> pool = new ArrayList<>();
        playerHands.forEach(pool::addAll);
        List<List<Shown>> rebuilt = new ArrayList<>();
        for (List<Integer> cards : p) {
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
                    found = new Shown(card, t);
                    t += DEAL_MS;
                }
                list.add(found);
            }
            rebuilt.add(list);
        }
        playerHands.clear();
        playerHands.addAll(rebuilt);
        Shown hole = dealerCards.get(1);
        if (hole.card == Cards.HIDDEN && hole.flipAt < 0 && d.get(1) != Cards.HIDDEN) {
            hole.flipTo = d.get(1);
            hole.flipAt = t;
            t += FLIP_MS;
        }
        for (int i = dealerCards.size(); i < d.size(); i++) {
            dealerCards.add(new Shown(d.get(i), t));
            t += DEALER_DRAW_MS;
        }
        if (instant) {
            for (List<Shown> list : playerHands) {
                for (Shown s : list) {
                    s.landed = true;
                }
            }
            for (Shown s : dealerCards) {
                s.landed = true;
                s.turned = true;
            }
            t = now;
        }
        nextFree = t;
        hand = next;
        if (!playing()) {
            resultAt = t + 150;
        }
    }

    // ---- layout ----

    /** Where the card in this slot of this hand goes. */
    private float cardX(int index, int slot) {
        int n = playerHands.size();
        if (n <= 1) {
            return CARDS_X + slot * SPREAD;
        }
        return handLeft(index) + slot * (n == 2 ? 12 : 10);
    }

    private float handLeft(int index) {
        int n = playerHands.size();
        if (n <= 1) {
            return CARDS_X;
        }
        int spacing = n == 2 ? 74 : n == 3 ? 62 : 52;
        return SPLIT_CENTER + (index - (n - 1) / 2f) * spacing - 16;
    }

    /** The middle of a hand's cards as they lie now. */
    private float handMiddle(int index) {
        int cards = Math.max(1, playerHands.get(index).size());
        return (handLeft(index) + cardX(index, cards - 1) + CardArt.CARD_W) / 2;
    }

    private JsonObject handJson(int index) {
        JsonArray list = hand.getAsJsonArray("hands");
        return index < list.size() ? list.get(index).getAsJsonObject() : null;
    }

    private static List<Integer> ints(JsonArray array) {
        List<Integer> list = new ArrayList<>();
        array.forEach(e -> list.add(e.getAsInt()));
        return list;
    }

    // ---- drawing ----

    @Override
    public void renderBackground(DrawContext ctx, int x, int y, int width, int height) {
        Parlor.wall(ctx, x, y, width, height);
    }

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        long now = now();
        float slide = lastFrame == 0 ? 1 : 1 - (float) Math.exp(-(now - lastFrame) / 70.0);
        lastFrame = now;
        animateDealer(now);
        dealer.drawBody(ctx, delta);
        var m = ctx.getMatrices();
        m.push();
        // In front of the villager, so the table hides its legs.
        m.translate(0, 0, 150);
        drawTable(ctx);
        drawShoe(ctx, font, SHOE_X, SHOE_Y);
        drawBet(ctx, now);
        drawTotals(ctx, now);
        drawControls(ctx, mouseX, mouseY);
        m.pop();
        // The arms lie on the felt; the cards go over them.
        dealer.drawArms(ctx);
        m.push();
        m.translate(0, 0, 300);
        if (holding) {
            float[] h = dealer.hand();
            CardArt.card(ctx, font, h[0] - CardArt.CARD_W / 2f, h[1] - CardArt.CARD_H / 2f, Cards.HIDDEN, 1);
        }
        for (int i = 0; i < dealerCards.size(); i++) {
            drawCard(ctx, dealerCards.get(i), CARDS_X + i * SPREAD, DEALER_Y, i, now, 1);
        }
        for (int h = 0; h < playerHands.size(); h++) {
            List<Shown> list = playerHands.get(h);
            for (int i = 0; i < list.size(); i++) {
                drawCard(ctx, list.get(i), cardX(h, i), PLAYER_Y, i, now, slide);
            }
        }
        drawHandMarks(ctx, now);
        if (hand != null && !playing() && now >= resultAt) {
            react();
            drawResult(ctx);
        }
        m.pop();
    }

    /**
     * Moves the dealer for this moment: to the shoe just before each card, a flick towards
     * where it goes as it is dealt, onto the hole card to turn it, otherwise hands down.
     * The head follows the same card.
     */
    private void animateDealer(long now) {
        long latest = Long.MIN_VALUE;
        float tx = 0;
        float ty = 0;
        boolean pick = false;
        boolean toPlayer = false;
        List<List<Shown>> rows = new ArrayList<>(playerHands);
        rows.add(dealerCards);
        for (int pass = 0; pass < rows.size(); pass++) {
            List<Shown> list = rows.get(pass);
            boolean dealerRow = pass == rows.size() - 1;
            int y = dealerRow ? DEALER_Y : PLAYER_Y;
            for (int i = 0; i < list.size(); i++) {
                Shown s = list.get(i);
                float cx = (dealerRow ? CARDS_X + i * SPREAD : cardX(pass, i)) + CardArt.CARD_W / 2f;
                float cy = y + CardArt.CARD_H / 2f;
                if (!s.landed && now >= s.at - REACH_MS && now < s.at && s.at - REACH_MS > latest) {
                    latest = s.at - REACH_MS;
                    tx = SHOE_X + 13;
                    ty = SHOE_Y + 4;
                    pick = true;
                    toPlayer = !dealerRow;
                }
                if (now >= s.at && now < s.at + FLICK_MS && s.at > latest) {
                    latest = s.at;
                    tx = cx;
                    ty = cy;
                    pick = false;
                    toPlayer = !dealerRow;
                }
                if (s.flipAt >= 0 && now >= s.flipAt - 150 && now < s.flipAt + TURN_MS && s.flipAt - 150 > latest) {
                    latest = s.flipAt - 150;
                    tx = cx;
                    ty = cy;
                    pick = false;
                    toPlayer = false;
                }
            }
        }
        holding = pick && latest != Long.MIN_VALUE && now >= latest + REACH_MS / 2;
        if (latest == Long.MIN_VALUE) {
            dealer.rest(TABLE_TOP);
            dealer.lookAt(0, playing() ? 0.05f : 0.3f);
        } else {
            dealer.reach(tx, ty);
            dealer.restOtherHand(TABLE_TOP);
            dealer.lookAt((tx - CX) / 120f, pick ? 0.35f : toPlayer ? 0.8f : 0.55f);
        }
    }

    private void drawTable(DrawContext ctx) {
        // The dealer's straight edge, then the round wooden rail and the felt inside it.
        Parlor.table(ctx, CX, TABLE_TOP, RX, RY);
        // Printing on the felt.
        Shapes.ellipseRing(ctx, CX, TABLE_TOP, 140, 68, 1, 18, 162, PRINT);
        printed(ctx, Text.translatable("casino.blockcasino.felt.pays"), TABLE_TOP + 36, 1);
        printed(ctx, Text.translatable("casino.blockcasino.felt.dealer"), TABLE_TOP + 46, 0.75f);
        printed(ctx, Text.translatable("casino.blockcasino.felt.insurance"), TABLE_TOP + 54, 0.75f);
        // The betting circle.
        Shapes.ring(ctx, BET_X, BET_Y, 13, 14, PRINT);
    }

    private void printed(DrawContext ctx, Text text, int y, float scale) {
        var m = ctx.getMatrices();
        m.push();
        m.translate(CX, y, 0);
        m.scale(scale, scale, 1);
        ctx.drawText(font, text, -font.getWidth(text) / 2, 0, PRINT, false);
        m.pop();
    }

    /** The shoe the cards come from, its top-left corner at x, y. */
    static void drawShoe(DrawContext ctx, TextRenderer font, int x, int y) {
        CardArt.card(ctx, font, x + 2, y - 3, Cards.HIDDEN, 1);
        Shapes.rounded(ctx, x - 2, y + 6, x + 28, y + 30, 0xFF141418);
        ctx.fill(x - 1, y + 7, x + 27, y + 9, 0xFF3A3A44);
        ctx.fill(x + 2, y + 12, x + 24, y + 26, 0xFF24242C);
    }

    private void drawBet(DrawContext ctx, long now) {
        long amount;
        long insurance = 0;
        if (hand == null) {
            amount = bet;
        } else if (playing() || now < resultAt) {
            amount = 0;
            for (var h : hand.getAsJsonArray("hands")) {
                JsonObject o = h.getAsJsonObject();
                amount += o.get("bet").getAsLong() * (o.get("doubled").getAsBoolean() ? 2 : 1);
            }
            if (hand.get("insurance").getAsString().equals("taken")) {
                insurance = hand.get("insurance_cost").getAsLong();
            }
        } else {
            insurance = hand.get("insurance_payout").getAsLong();
            amount = (hand.has("payout") ? hand.get("payout").getAsLong() : 0) - insurance;
        }
        if (amount > 0) {
            CardArt.stack(ctx, font, BET_X, BET_Y + 2, 9, amount);
        }
        if (insurance > 0) {
            // Insurance goes beside the bet, a smaller stack.
            CardArt.stack(ctx, font, BET_X + 24, BET_Y + 6, 7, insurance);
        }
    }

    /** One card, flying in from the dealer's hand, then sliding to its place if that moves. */
    private void drawCard(DrawContext ctx, Shown s, float tx, float y, int i, long now, float slide) {
        if (now < s.at) {
            return;
        }
        if (Float.isNaN(s.fromX)) {
            // It leaves from the dealer's hand, wherever that is now.
            float[] h = dealer.hand();
            s.fromX = h[0] - CardArt.CARD_W / 2f;
            s.fromY = h[1] - CardArt.CARD_H / 2f;
        }
        float t = ease(Math.min(1, (now - s.at) / (float) FLY_MS));
        float x;
        float cy;
        if (t < 1) {
            x = MathHelper.lerp(t, s.fromX, tx);
            cy = MathHelper.lerp(t, s.fromY, y);
        } else {
            if (Float.isNaN(s.px)) {
                s.px = tx;
                s.py = y;
            }
            s.px = MathHelper.lerp(slide, s.px, tx);
            s.py = MathHelper.lerp(slide, s.py, y);
            x = s.px;
            cy = s.py;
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
        CardArt.card(ctx, font, x, cy, card, squeeze);
    }

    /**
     * Under split hands, once the round is shown: what each one came to.
     */
    private void drawHandMarks(DrawContext ctx, long now) {
        if (hand == null || playerHands.size() < 2) {
            return;
        }
        int y = PLAYER_Y + CardArt.CARD_H + 2;
        if (!playing() && now >= resultAt) {
            for (int h = 0; h < playerHands.size(); h++) {
                JsonObject o = handJson(h);
                if (o == null || !o.has("outcome")) {
                    continue;
                }
                long net = o.get("payout").getAsLong() - o.get("bet").getAsLong() * (o.get("doubled").getAsBoolean() ? 2 : 1);
                String text = Text.translatable("casino.blockcasino.result." + o.get("outcome").getAsString()).getString();
                int w = font.getWidth(text) + 8;
                int x = Math.round(handMiddle(h)) - w / 2;
                int color = net > 0 ? CasinoScreen.GOLD : net < 0 ? 0xFFF08A7E : 0xFFE0D6C8;
                Shapes.rounded(ctx, x, y - 1, x + w, y + 10, 0xD8101014);
                ctx.drawText(font, text, x + 4, y + 1, color, false);
            }
        }
    }

    private void drawTotals(DrawContext ctx, long now) {
        for (int h = 0; h < playerHands.size(); h++) {
            List<Integer> mine = landed(playerHands.get(h), now);
            if (mine.isEmpty()) {
                continue;
            }
            if (playerHands.size() == 1) {
                pill(ctx, font, CARDS_X - 8, PLAYER_Y + 10, total(mine));
            } else if (playing() || now < resultAt) {
                // Under each hand when there are several; the one being played edged in gold.
                String text = total(mine);
                int w = font.getWidth(text) + 8;
                int right = Math.round(handMiddle(h)) + w / 2;
                int y = PLAYER_Y + CardArt.CARD_H + 2;
                boolean active = playing() && !insuranceOffered() && hand.get("active").getAsInt() == h;
                if (active) {
                    Shapes.rounded(ctx, right - w - 1, y - 1, right + 1, y + 12, CasinoScreen.GOLD);
                }
                pill(ctx, font, right, y, text);
            }
        }
        List<Integer> theirs = landed(dealerCards, now);
        if (!theirs.isEmpty()) {
            pill(ctx, font, CARDS_X - 8, DEALER_Y + 10, total(theirs));
        }
    }

    static String total(List<Integer> cards) {
        int total = Blackjack.total(cards);
        if (Blackjack.soft(cards) && total < 21) {
            return (total - 10) + "/" + total;
        }
        return Integer.toString(total);
    }

    /** Cards that have landed face up so far, for the totals. */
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

    /** A small dark label whose right edge is at x. */
    static void pill(DrawContext ctx, TextRenderer font, int right, int y, String text) {
        int w = font.getWidth(text) + 8;
        Shapes.rounded(ctx, right - w, y, right, y + 11, 0xC0101014);
        ctx.drawText(font, text, right - w + 4, y + 2, 0xFFFFFFFF, false);
    }

    private void react() {
        if (reacted) {
            return;
        }
        reacted = true;
        String outcome = resultKey();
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

    /** The round's result: the hand's own when there was one, otherwise by what was won. */
    private String resultKey() {
        if (hand.getAsJsonArray("hands").size() == 1) {
            return hand.get("outcome").getAsString();
        }
        long net = hand.get("payout").getAsLong() - hand.get("stake").getAsLong();
        return net > 0 ? "win" : net < 0 ? "lose" : "push";
    }

    private void drawResult(DrawContext ctx) {
        long net = hand.get("payout").getAsLong() - hand.get("stake").getAsLong();
        Text title = Text.translatable("casino.blockcasino.result." + resultKey());
        String amount = net > 0 ? "+" + Money.number(net) : net < 0 ? "-" + Money.number(-net) : "±0";
        int color = net > 0 ? 0xFF7CE0A0 : net < 0 ? 0xFFF08A7E : 0xFFE0D6C8;
        Text insurance = null;
        if (hand.get("insurance").getAsString().equals("taken")) {
            long paid = hand.get("insurance_payout").getAsLong();
            insurance = paid > 0
                    ? Text.translatable("casino.blockcasino.insurance.paid", Money.number(paid - hand.get("insurance_cost").getAsLong()))
                    : Text.translatable("casino.blockcasino.insurance.lost");
        }
        int w = Math.max(font.getWidth(title) * 2, font.getWidth(amount)) + 24;
        if (insurance != null) {
            w = Math.max(w, font.getWidth(insurance) + 16);
        }
        int h = insurance != null ? 43 : 32;
        int y = TABLE_TOP + (insurance != null ? 29 : 34);
        var m = ctx.getMatrices();
        m.push();
        m.translate(0, 0, 60);
        Shapes.rounded(ctx, CX - w / 2 - 1, y - 1, CX + w / 2 + 1, y + h + 1, net > 0 ? CasinoScreen.GOLD : 0xFF6A5A4A);
        Shapes.rounded(ctx, CX - w / 2, y, CX + w / 2, y + h, 0xE8140A0C);
        m.push();
        m.translate(CX, y + 4, 0);
        m.scale(2, 2, 1);
        ctx.drawText(font, title, -font.getWidth(title) / 2, 0, net > 0 ? CasinoScreen.GOLD : 0xFFFFFFFF, true);
        m.pop();
        ctx.drawText(font, amount, CX - font.getWidth(amount) / 2, y + 22, color, true);
        if (insurance != null) {
            ctx.drawText(font, insurance, CX - font.getWidth(insurance) / 2, y + 32, 0xFFB8AC98, false);
        }
        m.pop();
    }

    // ---- controls ----

    private void drawControls(DrawContext ctx, int mouseX, int mouseY) {
        ctx.fill(0, CONTROLS_Y, CasinoScreen.CANVAS_W, CasinoScreen.CANVAS_H, 0xE0140A0C);
        ctx.fill(0, CONTROLS_Y, CasinoScreen.CANVAS_W, CONTROLS_Y + 1, 0xFF5A3A1A);
        int y = CONTROLS_Y + 6;
        if (betting()) {
            for (int i = 0; i < CardArt.CHIPS.length; i++) {
                long value = CardArt.CHIPS[i];
                int x = 16 + i * 24;
                boolean over = hovered(x - 10, y - 2, 20, 20, mouseX, mouseY);
                CardArt.chip(ctx, font, x, y + 7 - (over ? 2 : 0), 9, value, true);
                screen.hit(x - 10, y - 2, 20, 20, () -> addChip(value));
            }
            Text label = Text.translatable("casino.blockcasino.bet", Money.number(bet));
            ctx.drawText(font, label, 136, y + 4, 0xFFFFFFFF, true);
            button(ctx, 290, y, 56, Text.translatable("casino.blockcasino.clear"), 0xFF5A4A42, bet > 0, mouseX, mouseY, () -> {
                bet = 0;
                screen.play(SoundEvents.UI_BUTTON_CLICK.value(), 1);
            });
            button(ctx, 352, y, 68, Text.translatable("casino.blockcasino.deal"), 0xFF1F8A4C, !busy && bet > 0, mouseX, mouseY, this::deal);
        } else if (insuranceOffered()) {
            boolean ready = !busy && !animating();
            long cost = hand.get("insurance_cost").getAsLong();
            drawInsurancePrompt(ctx, font, y, cost);
            button(ctx, CX + 32, y, 72, Text.translatable("casino.blockcasino.insurance.take"), 0xFF8A6A1F,
                    ready && cost <= screen.balance(), mouseX, mouseY, () -> insure(true));
            button(ctx, CX + 110, y, 72, Text.translatable("casino.blockcasino.insurance.decline"), 0xFF5A4A42,
                    ready, mouseX, mouseY, () -> insure(false));
        } else {
            boolean ready = playing() && !busy && !animating();
            JsonObject current = handJson(hand.get("active").getAsInt());
            long more = current == null ? Long.MAX_VALUE : current.get("bet").getAsLong();
            boolean afford = more <= screen.balance();
            boolean canDouble = ready && hand.get("can_double").getAsBoolean() && afford;
            boolean canSplit = ready && hand.get("can_split").getAsBoolean() && afford;
            button(ctx, CX - 140, y, 64, Text.translatable("casino.blockcasino.hit"), 0xFF1F8A4C, ready, mouseX, mouseY, () -> move("bj_hit"));
            button(ctx, CX - 68, y, 64, Text.translatable("casino.blockcasino.stand"), 0xFFB03A3A, ready, mouseX, mouseY, () -> move("bj_stand"));
            button(ctx, CX + 4, y, 64, Text.translatable("casino.blockcasino.double"), 0xFF8A6A1F, canDouble, mouseX, mouseY, () -> move("bj_double"));
            button(ctx, CX + 76, y, 64, Text.translatable("casino.blockcasino.split"), 0xFF2F5A8A, canSplit, mouseX, mouseY, () -> move("bj_split"));
        }
    }

    /** "Insurance? It costs 5." to the left of the two answers. */
    static void drawInsurancePrompt(DrawContext ctx, TextRenderer font, int y, long cost) {
        Text ask = Text.translatable("casino.blockcasino.insurance.ask");
        Text costs = Text.translatable("casino.blockcasino.insurance.cost", Money.number(cost));
        int right = CX + 22;
        ctx.drawText(font, ask, right - font.getWidth(ask), y - 1, CasinoScreen.GOLD, true);
        ctx.drawText(font, costs, right - font.getWidth(costs), y + 9, 0xFFB8AC98, false);
    }

    private void addChip(long value) {
        if (hand != null && !playing()) {
            // Changing the bet after a hand clears the last bet's chips from the table.
            hand = null;
            playerHands.clear();
            dealerCards.clear();
        }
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
        // Right-click a chip to take that much off the bet.
        if (button == 1 && betting()) {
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

    static float ease(float t) {
        return 1 - (1 - t) * (1 - t) * (1 - t);
    }
}
