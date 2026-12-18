package io.github.efkrdnz.blockphone.chess;

import io.github.efkrdnz.blockphone.chess.ChessLobby.Player;
import io.github.efkrdnz.blockphone.chess.ChessLobby.View;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Standalone rules and two-peer server simulation. */
public final class ChessCheck implements ChessLobby.Transport {
    private final Player a = new Player(UUID.randomUUID(), "Ada");
    private final Player b = new Player(UUID.randomUUID(), "Bea");
    private final Player c = new Player(UUID.randomUUID(), "Cal");
    private final ChessLobby lobby = new ChessLobby(this);
    private final Map<UUID, View> views = new HashMap<>();
    private long time;
    private String code;

    public Player find(String name) { return name.equals(b.name()) ? b : null; }
    public void invite(Player target, String name, String token) { code = token; }
    public void send(UUID id, View state) { views.put(id, state); }
    private View state() { return views.get(a.id()); }

    private static void require(boolean valid, String what) {
        if (!valid) throw new AssertionError(what);
    }

    private static long perft(Position pos, int depth) {
        var moves = pos.legal();
        if (depth == 1) return moves.size();
        long count = 0;
        for (var move : moves) count += perft(pos.play(move), depth - 1);
        return count;
    }

    private static Position position(String ranks, String rights, int ep) {
        String board = "";
        for (String rank : ranks.split("/")) {
            String row = "";
            for (char c : rank.toCharArray()) row += Character.isDigit(c) ? ".".repeat(c - '0') : c;
            board = row + board;
        }
        return new Position(board, true, rights, ep, 0);
    }

    private static void rules() {
        require(perft(Position.START, 4) == 197281, "initial perft depth 4");
        Position kiwipete = position("r3k2r/p1ppqpb1/bn2pnp1/3PN3/1p2P3/2N2Q1p/PPPBBPPP/R3K2R", "KQkq", -1);
        require(perft(kiwipete, 3) == 97862, "castling and pins");
        Position promo = position("7k/P7/8/8/8/8/8/K7", "", -1);
        for (char p : "QRBN".toCharArray()) {
            var move = new Position.Move(48, 56, p);
            require(promo.legal().contains(move) && promo.play(move).board.charAt(56) == p, "promotion");
        }
        Position pinned = position("7k/8/8/r4pPK/8/8/8/8", "", 45);
        Position free = position("7k/8/8/5pPK/8/8/8/8", "", 45);
        var ep = new Position.Move(38, 45, '.');
        require(!pinned.legal().contains(ep) && pinned.key(pinned.legal()).endsWith("-1"), "pinned en passant");
        require(free.legal().contains(ep) && free.play(ep).board.charAt(37) == '.', "en passant");
        Position stale = position("8/8/8/8/8/1q6/2k5/K7", "", -1);
        require(stale.legal().isEmpty() && !stale.check(true), "stalemate");
        Position dead = position("7k/8/8/8/8/4b3/8/K1B5", "", -1);
        require(dead.dead(), "same color bishops");
        Position wall = position("7k/8/8/p1p1p1p1/P1P1P1P1/8/8/K7", "", -1);
        require(!wall.legal().isEmpty() && wall.dead(), "locked pawn wall with mobile kings");
        require(wall.play(wall.legal().getFirst()).dead(), "locked on Black's turn");
        require(position("k7/8/1p1p1p1p/1P1P1P1P/8/8/8/7K", "", -1).dead(), "wall on h-file");
        Position gap = position("7k/8/8/p1p1p3/P1P1P3/8/8/K7", "", -1);
        require(!gap.dead(), "king can go around the wall");
        Position capture = position("7k/8/8/p1p1p1pp/P1P1P1PP/8/8/K7", "", -1);
        require(!capture.dead(), "adjacent files permit pawn captures");
        Position live = position("7k/P4K2/6P1/p1p1p1p1/P1P1P1P1/8/8/8", "", -1);
        var promote = new Position.Move(48, 56, 'Q');
        require(!live.dead() && live.legal().contains(promote) && live.play(promote).check(false)
                && live.play(promote).legal().isEmpty(), "passed pawn above wall mates by promotion");
        require(!position("7k/8/8/8/8/4r3/8/K1B5", "", -1).canMate(true), "bishop against rook on time");
        require(position("7k/8/8/8/8/8/8/KNN5", "", -1).canMate(true), "cooperative mate");
    }

    private ChessCheck() {
        lobby.request(a, "create 1 2 W Bea", time);
        lobby.request(c, "join " + code, time);
        require(views.get(c.id()).phase().equals("home"), "private invite");
        lobby.request(a, "join " + code, time);
        require(state().phase().equals("waiting"), "self join");
        lobby.request(b, "open " + code, time);
        require(views.get(b.id()).phase().equals("preview"), "preview");
        lobby.request(b, "join " + code, time);
        require(state().phase().equals("play") && !views.get(b.id()).asWhite(), "join");
    }

    private void move(String moves) {
        for (String m : moves.split(" ")) {
            int ply = state().ply();
            lobby.request(state().turnWhite() ? a : b, "move " + code + " " + ply + " " + m, time += 500);
            require(state().ply() == ply + 1, "move " + m);
        }
    }

    private void match() {
        lobby.request(b, "move " + code + " 0 12-28", time);
        lobby.request(a, "move " + code + " 0 12-44", time);
        require(state().ply() == 0, "wrong turn or illegal move");
        move("13-21");
        require(state().w() == 61500, "increment");
        move("52-36 14-30 59-31");
        require(state().status().equals("Black: mate"), "fool's mate");
    }

    private void repeat(int times) {
        String loop = "6-21 62-45 21-6 45-62";
        move(loop + " 6-21 62-45 21-6");
        require(state().intended().contains("45-62"), "claim by intended move");
        if (times == 2) {
            lobby.request(b, "claim " + code + " 7 45-62", time);
        } else {
            move("45-62");
            require(state().claim(), "threefold");
            if (times == 3) lobby.request(a, "claim " + code, time);
            else move(loop + " " + loop);
        }
        require(state().status().equals(times == 5 ? "Draw: 5 repeats" : "Draw claimed"), "repetition");
    }

    private void reconnect() {
        lobby.connection(a.id(), false, 1000);
        lobby.connection(a.id(), true, 10000);
        require(state().w() == 50000, "clock runs while away");
        lobby.tick(60000);
        require(state().status().equals("Black: time"), "timeout");
    }

    private void moveLimit(boolean claim) {
        // Vary knight moves on each side's half to avoid captures and fivefold repetition.
        Position position = Position.START;
        var seen = new HashMap<String, Integer>();
        for (int i = 1; i <= 150; i++) {
            Position before = position;
            var choice = before.legal().stream()
                    .filter(m -> Character.toUpperCase(before.board.charAt(m.from())) == 'N')
                    .filter(m -> (m.to() < 32) == before.white)
                    .min(java.util.Comparator.comparingInt(m -> seen.getOrDefault(before.play(m).board, 0)))
                    .orElseThrow();
            if (i == 100) require(state().intended().contains(choice.code()), "intended 50 moves");
            move(choice.code());
            position = before.play(choice);
            seen.merge(position.board, 1, Integer::sum);
            if (i == 100 && claim) {
                lobby.request(a, "claim " + code, time);
                require(state().status().equals("Draw claimed"), "50 moves");
                return;
            }
        }
        require(state().status().equals("Draw: 75 moves"), "automatic 75 moves");
    }

    private void invitations() {
        lobby.request(a, "resign " + code, time);
        require(state().status().equals("Black: resign"), "resignation");
        lobby.request(a, "done " + code, time);
        lobby.request(a, "create 5 0 B", time += 11000);
        String open = state().code();
        lobby.request(c, "join " + open, time);
        require(views.get(c.id()).asWhite() && !state().asWhite(), "public code, black host");
        lobby.request(a, "resign " + code, time);
        require(state().phase().equals("play"), "reject stale command");
        lobby.connection(c.id(), false, time);
        lobby.tick(time += 60001);
        require(state().status().equals("Black: left"), "abandonment");
        lobby.request(a, "done " + open, time);
        lobby.request(a, "create 3 0 R", time);
        String expiring = state().code();
        lobby.tick(time + 299999);
        lobby.request(c, "join " + expiring, time + 300000);
        require(views.get(c.id()).status().equals("Invalid invite"), "expired code");
    }

    public static void main(String[] args) {
        rules();
        new ChessCheck().match();
        for (int i : new int[]{2,3,5}) new ChessCheck().repeat(i);
        new ChessCheck().reconnect();
        new ChessCheck().moveLimit(true);
        new ChessCheck().moveLimit(false);
        new ChessCheck().invitations();
        var game = new ChessCheck();
        game.lobby.request(game.a, "draw " + game.code, 0);
        game.lobby.request(game.b, "draw " + game.code, 1);
        require(game.state().status().equals("Draw agreed"), "draw agreement");
        System.out.println("Chess rules and lobby checks passed.");
    }
}
