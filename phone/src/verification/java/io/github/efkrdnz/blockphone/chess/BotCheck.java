package io.github.efkrdnz.blockphone.chess;

import java.lang.management.ManagementFactory;
import java.util.Arrays;
import java.util.concurrent.TimeUnit;

public final class BotCheck {
    private static void require(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
    }

    private static void reply(OfflineChess match, int ply, long now) throws InterruptedException {
        match.tick(now + 100);
        require(match.view().ply() == ply, "thinking delay");
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
        while (match.view().ply() == ply && System.nanoTime() < deadline) {
            match.tick(now + 1000);
            Thread.sleep(2);
        }
        require(match.view().ply() == ply + 1 && match.view().turnWhite() == match.view().asWhite(),
                "one legal bot reply");
    }

    private static void play(ChessBot bot) throws InterruptedException {
        try (var game = new OfflineChess(bot, 'W', 3, 2, 0)) {
            require(game.view().black().equals(bot.name) && game.view().asWhite(), "opponent");
            game.play("move local 0 12-44", 100);
            require(game.view().ply() == 0, "illegal move rejected");
            game.play("move local 0 12-28", 500);
            reply(game, 1, 500);
            require(game.view().w() == 181500 && game.view().b() == 181000, "clock and increment");
            game.play("resign local", 1600);
            require(game.view().status().equals("Black: resign"), "resign");
        }
        try (var game = new OfflineChess(bot, 'B', 1, 0, 0)) {
            require(game.view().white().equals(bot.name), "bot plays White");
            reply(game, 0, 0);
            game.tick(62000);
            require(game.view().status().equals("White: time"), "human timeout");
        }
        try (var game = new OfflineChess(bot, 'B', 1, 0, 0)) {
            game.play("resign local", 10);
            game.tick(3000);
            require(game.view().ply() == 0 && game.view().phase().equals("end"), "cancel pending bot");
        }
    }

    private static void replacement() throws InterruptedException {
        var previous = new OfflineChess(ChessBot.ONYX, 'B', 1, 0, 0);
        previous.close();
        try (var next = new OfflineChess(ChessBot.EMBER, 'W', 5, 0, 0)) {
            next.play("move local 0 11-27", 50);
            reply(next, 1, 50);
            previous.tick(2000);
            require(previous.view().ply() == 0, "closed game stayed closed");
            require(next.view().board().charAt(27) == 'P' && next.view().ply() == 2,
                    "replacement kept its own board");
            next.tick(3000);
            require(next.view().ply() == 2, "no stale reply in replacement");
        }
    }

    private static void tactics() {
        Position p = Position.START;
        for (var m : new String[]{"13-21", "52-36", "14-30"}) {
            p = p.play(p.legal().stream().filter(move -> move.code().equals(m)).findFirst().orElseThrow());
        }
        for (ChessBot bot : ChessBot.values()) {
            if (bot == ChessBot.PIP) continue;
            require(bot.choose(p, 100).code().equals("59-31"), bot + " immediate mate");
        }
        require(p.legal().contains(ChessBot.ONYX.choose(p, 0)), "legal fallback at deadline");
    }

    // Report timings, without making correctness depend on host speed or scheduling.
    private static void profile(ChessBot bot) {
        var bean = ManagementFactory.getThreadMXBean();
        long[] samples = new long[12];
        long cpu = bean.isCurrentThreadCpuTimeSupported() ? bean.getCurrentThreadCpuTime() : 0;
        Position p = Position.START;
        for (int i = 0; i < samples.length; i++) {
            long start = System.nanoTime();
            var move = bot.choose(p, bot.millis);
            samples[i] = System.nanoTime() - start;
            require(p.legal().contains(move), "legal move for " + bot);
            p = p.play(move);
            if (p.legal().isEmpty()) p = Position.START;
        }
        long used = cpu == 0 ? 0 : bean.getCurrentThreadCpuTime() - cpu;
        Arrays.sort(samples);
        System.out.printf("%s median %.2f ms, max %.2f ms, mean CPU %.2f ms%n",
                bot, samples[6] / 1e6, samples[11] / 1e6, used / 12e6);
    }

    public static void main(String[] args) throws InterruptedException {
        for (ChessBot bot : ChessBot.values()) play(bot);
        replacement();
        tactics();
        for (ChessBot bot : ChessBot.values()) profile(bot);
        try (var game = new OfflineChess(ChessBot.ONYX, 'B', 5, 0, 0)) {
            long start = System.nanoTime();
            for (int i = 0; i < 10000; i++) game.tick(10);
            System.out.printf("Mean pending tick %.3f us%n", (System.nanoTime() - start) / 1e7);
        }
        System.out.println("Offline bot checks passed");
    }
}
