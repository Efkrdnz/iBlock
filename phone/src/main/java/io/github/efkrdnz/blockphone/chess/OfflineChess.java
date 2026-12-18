package io.github.efkrdnz.blockphone.chess;

import io.github.efkrdnz.blockphone.chess.ChessLobby.Player;
import io.github.efkrdnz.blockphone.chess.ChessLobby.View;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadLocalRandom;

/** Client-owned match. The worker reads a single position and publishes only a move. */
public final class OfflineChess implements ChessLobby.Transport, AutoCloseable {
    private static final Player HUMAN = new Player(new UUID(0, 1), "You");
    private static final java.util.concurrent.ExecutorService WORKER = Executors.newSingleThreadExecutor(
            Thread.ofPlatform().daemon().priority(Thread.MIN_PRIORITY).name("BlockPhone chess").factory());

    public final ChessBot bot;
    private final Player opponent;
    private final ChessLobby lobby = new ChessLobby(this);
    private View view;
    private Future<Position.Move> search;
    private long respondAt;
    private boolean closed;

    public OfflineChess(ChessBot bot, char color, int minutes, int seconds, long now) {
        this.bot = bot;
        opponent = new Player(new UUID(0, 2), bot.name);
        boolean white = color == 'W' || color == 'R' && ThreadLocalRandom.current().nextBoolean();
        lobby.startLocal(HUMAN, opponent, white, minutes, seconds, now);
        tick(now);
    }

    public View view() { return view; }
    public Player find(String name) { return null; }
    public void invite(Player target, String host, String code) { throw new IllegalStateException(); }
    public void send(UUID id, View state) {
        if (id.equals(HUMAN.id())) view = state;
    }

    public void play(String command, long now) {
        if (closed || !view.phase().equals("play")) return;
        lobby.request(HUMAN, command, now);
        tick(now);
    }

    public void tick(long now) {
        if (closed) return;
        lobby.tick(now);
        if (!view.phase().equals("play")) {
            close();
            return;
        }
        if (view.turnWhite() == view.asWhite()) return;
        if (search == null) {
            Position snapshot = lobby.snapshot(opponent);
            long clock = view.turnWhite() ? view.w() : view.b();
            respondAt = now + Math.min(clock / 8, ThreadLocalRandom.current().nextLong(440, 900));
            int budget = (int) Math.min(bot.millis, clock / 12);
            search = WORKER.submit(() -> bot.choose(snapshot, budget));
        }
        if (now < respondAt || !search.isDone()) return;
        Position position = lobby.snapshot(opponent);
        int score = ChessBot.evaluate(position);
        if (view.claim() && score <= 0) {
            lobby.request(opponent, "claim local", now);
        } else if (view.offer().equals("sent") && (score < -150 || view.ply() >= 60 && score <= 0)) {
            lobby.request(opponent, "draw local", now);
        } else {
            String move = search.state() == Future.State.SUCCESS ? search.resultNow().code() : view.moves().getFirst();
            lobby.request(opponent, "move local " + view.ply() + " " + move, now);
        }
        search = null;
        if (view.phase().equals("end")) close();
    }

    @Override
    public void close() {
        closed = true;
        if (search != null) search.cancel(true);
        search = null;
    }
}
