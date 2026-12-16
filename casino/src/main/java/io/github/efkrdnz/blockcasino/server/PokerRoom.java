package io.github.efkrdnz.blockcasino.server;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import io.github.efkrdnz.blockcasino.game.Cards;
import io.github.efkrdnz.blockcasino.game.Deck;
import io.github.efkrdnz.blockcasino.game.HandRank;
import io.github.efkrdnz.blockcasino.game.Holdem;
import java.util.Locale;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;

/**
 * No-limit Texas Hold'em for two to six friends; the house only deals. Players buy chips from
 * their bank account when they sit down and get what is left back when they get up. A hand
 * starts whenever two or more players have chips; a player who doesn't act in time checks if
 * they can, or folds.
 */
public final class PokerRoom extends Room {
    public static final int SEATS = 6;
    public static final long SMALL_BLIND = 1;
    public static final long BIG_BLIND = 2;
    public static final long MIN_BUY_IN = 20 * BIG_BLIND;
    public static final long MAX_BUY_IN = 100 * BIG_BLIND;
    public static final long TURN_MS = 25_000;
    /** The pause before a hand, so players can see who is in. */
    public static final long NEXT_MS = 3_000;
    public static final long RESULT_MS = 6_000;
    /** Time the app takes to deal a hole card, and to put down a board card. */
    static final long DEAL_MS = 300;
    static final long BOARD_MS = 450;

    enum Phase { WAITING, PLAYING, RESULT }

    /** A seat at the table and the chips in front of it between hands. */
    static final class Chair {
        final UUID player;
        final String name;
        long chips;

        Chair(UUID player, String name) {
            this.player = player;
            this.name = name;
        }
    }

    final Chair[] chairs = new Chair[SEATS];
    Holdem hand;
    /** Deals the next hand from this deck, then shuffled ones again. For tests. */
    Deck nextDeck;
    Phase phase = Phase.WAITING;
    int button = -1;
    long deadline;
    int round;

    PokerRoom(int id, boolean open) {
        super(id, "poker", open);
    }

    @Override
    int capacity() {
        return SEATS;
    }

    @Override
    void joined(UUID player, String name) {
        for (int i = 0; i < SEATS; i++) {
            if (chairs[i] == null) {
                chairs[i] = new Chair(player, name);
                return;
            }
        }
    }

    private int chairOf(UUID player) {
        for (int i = 0; i < SEATS; i++) {
            if (chairs[i] != null && chairs[i].player.equals(player)) {
                return i;
            }
        }
        return -1;
    }

    /** The player's seat in the hand being played, or null if they weren't dealt in. */
    private Holdem.Seat dealt(int chair) {
        return hand == null ? null : hand.seat(chair);
    }

    /** Whether the player is in the hand being played (folded or not). */
    private boolean playing(int chair) {
        return dealt(chair) != null && !hand.over();
    }

    /** What they have in front of them now: their stack in the hand, or their chips. */
    private long stack(int chair) {
        return playing(chair) ? dealt(chair).stack : chairs[chair].chips;
    }

    @Override
    void left(MinecraftServer server, UUID player) {
        int index = chairOf(player);
        if (index < 0) {
            return;
        }
        long cashOut;
        if (playing(index)) {
            // Their cards go in; what they put in the pot stays there.
            Holdem.Seat seat = dealt(index);
            hand.leave(index);
            cashOut = seat.stack;
            seat.stack = 0;
            chairs[index].chips = 0;
            if (hand.over()) {
                endHand(server, Rooms.clock.getAsLong(), 0);
            }
        } else {
            cashOut = chairs[index].chips;
        }
        chairs[index] = null;
        CasinoServer.give(server, player, cashOut, "Poker (cashed out)");
        if (phase == Phase.WAITING && ready() < 2) {
            deadline = 0;
        }
    }

    @Override
    void act(MinecraftServer server, UUID player, String action, JsonObject args) {
        int index = chairOf(player);
        if (index < 0) {
            throw new CasinoServer.Refused("no_room");
        }
        long now = Rooms.clock.getAsLong();
        if (action.equals("buyin")) {
            buyIn(server, index, args, now);
            return;
        }
        if (phase != Phase.PLAYING || hand == null || hand.over()) {
            throw new CasinoServer.Refused("not_now");
        }
        Holdem.Move move = switch (action) {
            case "fold" -> Holdem.Move.FOLD;
            case "check" -> Holdem.Move.CHECK;
            case "call" -> Holdem.Move.CALL;
            case "raise" -> Holdem.Move.RAISE;
            case "allin" -> Holdem.Move.ALL_IN;
            default -> throw new CasinoServer.Refused("bad_request");
        };
        long to = 0;
        if (move == Holdem.Move.RAISE) {
            try {
                to = args.get("to").getAsLong();
            } catch (RuntimeException e) {
                throw new CasinoServer.Refused("bad_amount");
            }
        }
        int board = hand.board().size();
        try {
            hand.act(index, move, to);
        } catch (Holdem.Illegal e) {
            throw new CasinoServer.Refused(e.getMessage());
        }
        moved(server, now, hand.board().size() - board);
    }

    private void buyIn(MinecraftServer server, int index, JsonObject args, long now) {
        if (playing(index)) {
            throw new CasinoServer.Refused("in_hand");
        }
        Chair chair = chairs[index];
        long room = MAX_BUY_IN - chair.chips;
        if (room <= 0) {
            throw new CasinoServer.Refused("bet_too_high");
        }
        long amount = CasinoServer.amount(args, "amount", room);
        if (chair.chips + amount < MIN_BUY_IN && chair.chips == 0) {
            throw new CasinoServer.Refused("buy_in_too_low");
        }
        if (!CasinoServer.take(server, chair.player, amount, "Poker (buy-in)")) {
            throw new CasinoServer.Refused("insufficient");
        }
        chair.chips += amount;
        if (phase == Phase.WAITING && ready() >= 2 && deadline == 0) {
            deadline = now + NEXT_MS;
        }
    }

    /** After a move: the clock for the next player, or the end of the hand. */
    private void moved(MinecraftServer server, long now, int newCards) {
        if (hand.over()) {
            endHand(server, now, newCards);
        } else {
            deadline = now + TURN_MS + newCards * BOARD_MS;
        }
    }

    private void endHand(MinecraftServer server, long now, int newCards) {
        for (int i = 0; i < SEATS; i++) {
            Holdem.Seat seat = dealt(i);
            if (seat != null && chairs[i] != null) {
                chairs[i].chips = seat.stack;
            }
        }
        phase = Phase.RESULT;
        // Cards still to come out are shown one at a time before the winners.
        deadline = now + RESULT_MS + newCards * BOARD_MS + (hand.showdown() ? 1_500 : 0);
    }

    private int ready() {
        int n = 0;
        for (Chair chair : chairs) {
            if (chair != null && chair.chips > 0) {
                n++;
            }
        }
        return n;
    }

    private void startHand(long now) {
        Holdem.Seat[] seats = new Holdem.Seat[SEATS];
        int dealtIn = 0;
        for (int i = 0; i < SEATS; i++) {
            if (chairs[i] != null && chairs[i].chips > 0) {
                seats[i] = new Holdem.Seat(i, chairs[i].chips);
                dealtIn++;
            }
        }
        // The button moves to the next player with chips.
        for (int i = 1; i <= SEATS; i++) {
            int next = Math.floorMod(button + i, SEATS);
            if (seats[next] != null) {
                button = next;
                break;
            }
        }
        Deck deck = nextDeck != null ? nextDeck : new Deck();
        nextDeck = null;
        hand = new Holdem(seats, button, SMALL_BLIND, BIG_BLIND, deck);
        round++;
        phase = Phase.PLAYING;
        if (hand.over()) {
            // Everyone was all in on the blinds.
            endHand(null, now, hand.board().size());
            return;
        }
        deadline = now + TURN_MS + 2L * dealtIn * DEAL_MS;
    }

    @Override
    boolean tick(MinecraftServer server, long now) {
        switch (phase) {
            case WAITING -> {
                if (ready() < 2) {
                    boolean changed = deadline != 0;
                    deadline = 0;
                    return changed;
                }
                if (deadline == 0) {
                    deadline = now + NEXT_MS;
                    return true;
                }
                if (now >= deadline) {
                    startHand(now);
                    return true;
                }
                return false;
            }
            case PLAYING -> {
                if (now < deadline) {
                    return false;
                }
                int board = hand.board().size();
                hand.timeout();
                moved(server, now, hand.board().size() - board);
                return true;
            }
            case RESULT -> {
                if (now < deadline) {
                    return false;
                }
                hand = null;
                phase = Phase.WAITING;
                deadline = ready() >= 2 ? now + NEXT_MS / 2 : 0;
                return true;
            }
        }
        return false;
    }

    @Override
    void shutdown(MinecraftServer server) {
        for (int i = 0; i < SEATS; i++) {
            Chair chair = chairs[i];
            if (chair == null) {
                continue;
            }
            Holdem.Seat seat = dealt(i);
            long back;
            if (playing(i)) {
                // The hand is called off: everyone gets back what they put in.
                back = seat.stack + seat.put;
            } else {
                back = stack(i);
            }
            CasinoServer.give(server, chair.player, back, "Poker (cashed out)");
            chair.chips = 0;
        }
        hand = null;
    }

    @Override
    JsonObject gameState(UUID viewer, long now) {
        JsonObject json = new JsonObject();
        json.addProperty("phase", phase.name().toLowerCase(Locale.ROOT));
        json.addProperty("round", round);
        json.addProperty("deadline_in", left(deadline, now));
        json.addProperty("small_blind", SMALL_BLIND);
        json.addProperty("big_blind", BIG_BLIND);
        json.addProperty("min_buy_in", MIN_BUY_IN);
        json.addProperty("max_buy_in", MAX_BUY_IN);
        json.addProperty("button", button);
        boolean over = hand != null && hand.over();
        json.addProperty("turn", hand == null ? -1 : hand.turn());
        JsonArray board = new JsonArray();
        if (hand != null) {
            hand.board().forEach(board::add);
            json.addProperty("street", hand.street().name().toLowerCase(Locale.ROOT));
            json.addProperty("pot", hand.pot());
            json.addProperty("current_bet", hand.currentBet());
            json.addProperty("showdown", hand.showdown());
        }
        json.add("board", board);
        JsonArray list = new JsonArray();
        for (int i = 0; i < SEATS; i++) {
            Chair chair = chairs[i];
            if (chair == null) {
                list.add(com.google.gson.JsonNull.INSTANCE);
                continue;
            }
            boolean you = chair.player.equals(viewer);
            // A seat not dealt in shows its own chips; one in the hand shows its stack there.
            JsonObject s = new JsonObject();
            s.addProperty("name", chair.name);
            s.addProperty("you", you);
            s.addProperty("chips", stack(i));
            Holdem.Seat seat = dealt(i);
            s.addProperty("dealt", seat != null);
            JsonArray cards = new JsonArray();
            if (seat != null) {
                s.addProperty("bet", seat.bet);
                s.addProperty("put", seat.put);
                s.addProperty("folded", seat.folded);
                s.addProperty("all_in", seat.allIn);
                s.addProperty("last", seat.last);
                // Hole cards: your own, and everyone's still in at a showdown.
                boolean show = you || (over && hand.showdown() && !seat.folded);
                cards.add(show ? seat.hole[0] : Cards.HIDDEN);
                cards.add(show ? seat.hole[1] : Cards.HIDDEN);
                if (over) {
                    s.addProperty("won", seat.won);
                    if (seat.value >= 0) {
                        s.addProperty("hand", HandRank.category(seat.value).name().toLowerCase(Locale.ROOT));
                        s.addProperty("hand_lead", HandRank.lead(seat.value));
                        s.addProperty("hand_second", HandRank.second(seat.value));
                    }
                }
                if (you && hand.turn() == i) {
                    s.addProperty("to_call", hand.toCall(i));
                    s.addProperty("min_raise", hand.minRaiseTo(i));
                    s.addProperty("max_raise", hand.maxRaiseTo(i));
                }
            }
            s.add("cards", cards);
            list.add(s);
        }
        json.add("seats", list);
        return json;
    }
}
