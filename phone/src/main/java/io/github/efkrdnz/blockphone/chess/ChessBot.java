package io.github.efkrdnz.blockphone.chess;

import java.util.Comparator;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/** Stateless opponents. Each search owns its budget and works on immutable positions. */
public enum ChessBot {
    PIP("Pip", "Easy", "Knights go boing!", 1, 10, 80),
    EMBER("Ember", "Medium", "I chase checks!", 2, 25, 260),
    SAGE("Sage", "Hard", "Own the centre.", 3, 50, 900),
    ONYX("Onyx", "Expert", "I count every trade.", 5, 70, 1800);

    public final String name, difficulty, motto;
    final int depth, millis, expansions;

    ChessBot(String name, String difficulty, String motto, int depth, int millis, int expansions) {
        this.name = name;
        this.difficulty = difficulty;
        this.motto = motto;
        this.depth = depth;
        this.millis = millis;
        this.expansions = expansions;
    }

    private static final int MATE = 30000;

    public String thinking(int ply) {
        return switch (this) {
            case PIP -> ply < 2 ? "Let's hop!" : "Ooh, what if...";
            case EMBER -> ply < 2 ? "Game on!" : "Where's the spark?";
            case SAGE -> ply < 2 ? "Start in the middle." : "Patience...";
            case ONYX -> ply < 2 ? "Board scanned." : "Calculating...";
        };
    }

    private static int value(char piece) {
        return switch (Character.toUpperCase(piece)) {
            case 'P' -> 100;
            case 'N' -> 320;
            case 'B' -> 335;
            case 'R' -> 500;
            case 'Q' -> 920;
            default -> 0;
        };
    }

    static int evaluate(Position p) {
        int score = 0;
        for (int i = 0; i < 64; i++) {
            char piece = p.board.charAt(i);
            if (piece == '.') continue;
            boolean white = Character.isUpperCase(piece);
            int rank = white ? i / 8 : 7 - i / 8;
            int file = i % 8;
            int centre = 7 - Math.abs(2 * file - 7) / 2 - Math.abs(2 * rank - 7) / 2;
            int bonus = switch (Character.toUpperCase(piece)) {
                case 'P' -> rank * rank * 2 + centre * 3;
                case 'N', 'B' -> centre * 7;
                case 'K' -> rank == 0 && (file == 6 || file == 2) ? 35 : -rank * 10;
                case 'R' -> rank == 6 ? 18 : 0;
                default -> 0;
            };
            score += (white == p.white ? 1 : -1) * (value(piece) + bonus);
        }
        return score;
    }

    private int preference(Position p, Position.Move move, Position next) {
        return switch (this) {
            case PIP -> ThreadLocalRandom.current().nextInt(130)
                    + (Character.toUpperCase(p.board.charAt(move.from())) == 'N' ? 35 : 0);
            case EMBER -> (next.check(next.white) ? 55 : 0) + ThreadLocalRandom.current().nextInt(18);
            case SAGE -> (0x00003c3c3c3c0000L & (1L << move.to())) != 0 ? 14 : 0;
            case ONYX -> 0;
        };
    }

    Position.Move choose(Position p, int budgetMs) {
        return new Search(Math.min(millis, budgetMs)).choose(p);
    }

    private final class Search {
        final long deadline;
        int remaining = expansions;
        boolean stopped;

        Search(int ms) {
            deadline = System.nanoTime() + ms * 1_000_000L;
        }

        private boolean stop() {
            return stopped |= Thread.currentThread().isInterrupted() || System.nanoTime() - deadline >= 0;
        }

        private List<Position.Move> ordered(Position p) {
            var moves = p.legal();
            moves.sort(Comparator.<Position.Move>comparingInt(m ->
                    10 * (value(p.board.charAt(m.to())) + value(m.promotion()))
                            - value(p.board.charAt(m.from()))).reversed());
            return moves;
        }

        Position.Move choose(Position p) {
            var moves = ordered(p);
            if (moves.isEmpty()) return null;
            if (ChessBot.this == PIP && ThreadLocalRandom.current().nextInt(3) == 0)
                return moves.get(ThreadLocalRandom.current().nextInt(moves.size()));
            Position.Move best = moves.getFirst();
            for (int d = 1; d <= depth; d++) {
                int alpha = -2 * MATE;
                Position.Move winner = best;
                for (var move : moves) {
                    if (stop()) return best;
                    Position next = p.play(move);
                    int bias = preference(p, move, next);
                    int score = bias - search(next, d - 1, -2 * MATE, bias - alpha, 1);
                    if (stopped) return best;
                    if (d == 1 && score - bias == MATE - 1) return move;
                    if (score > alpha) {
                        alpha = score;
                        winner = move;
                    }
                }
                // Keep only completed depths. Search the previous best first for faster cutoffs.
                best = winner;
                if (alpha >= MATE - depth) break;
                moves.remove(best);
                moves.addFirst(best);
            }
            return best;
        }

        private int search(Position p, int left, int alpha, int beta, int ply) {
            if (stop()) return 0;
            boolean check = p.check(p.white);
            if (left == 0 && !check && ply > 1) return evaluate(p);
            if (--remaining < 0) {
                stopped = true;
                return 0;
            }
            var moves = ordered(p);
            if (moves.isEmpty()) return check ? ply - MATE : 0;
            if (p.quiet >= 150 || p.dead()) return 0;
            if (left == 0) return evaluate(p);
            int best = -2 * MATE;
            for (var move : moves) {
                int score = -search(p.play(move), left - 1, -beta, -alpha, ply + 1);
                if (stopped) return 0;
                best = Math.max(best, score);
                alpha = Math.max(alpha, score);
                if (alpha >= beta) break;
            }
            return best;
        }
    }
}
