package io.github.efkrdnz.blockphone.chess;

import java.util.ArrayList;
import java.util.List;

/** Immutable positions, indexed a1..h8. Uppercase is white. */
final class Position {
    static final Position START = new Position("RNBQKBNRPPPPPPPP" + ".".repeat(32)
            + "pppppppprnbqkbnr", true, "KQkq", -1, 0);

    final String board;
    final boolean white;
    final String rights;
    final int ep, quiet;
    private static final int[][] STEPS = {
            {1,0},{0,1},{-1,0},{0,-1},{1,1},{-1,1},{1,-1},{-1,-1},
            {2,1},{2,-1},{-2,1},{-2,-1},{1,2},{1,-2},{-1,2},{-1,-2}
    };

    Position(String board, boolean white, String rights, int ep, int quiet) {
        this.board = board;
        this.white = white;
        this.rights = rights;
        this.ep = ep;
        this.quiet = quiet;
    }

    private static int step(int square, int dx, int dy) {
        int x = square % 8 + dx, y = square / 8 + dy;
        return (x | y) < 0 || x > 7 || y > 7 ? -1 : x + y * 8;
    }

    boolean check(boolean side) {
        return attacked(board.indexOf(side ? 'K' : 'k'), side);
    }

    private boolean attacked(int king, boolean side) {
        for (int i = 0; i < STEPS.length; i++) {
            int dx = STEPS[i][0], dy = STEPS[i][1];
            int first = step(king, dx, dy);
            for (int at = first; at >= 0; at = step(at, dx, dy)) {
                char p = board.charAt(at);
                if (p == '.' && i < 8) continue;
                if (p == '.' || Character.isUpperCase(p) == side) break;
                char type = Character.toUpperCase(p);
                if (i >= 8) {
                    if (type == 'N') return true;
                } else {
                    if (type == 'Q' || type == (i < 4 ? 'R' : 'B')) return true;
                    if (at == first && (type == 'K' || type == 'P' && i >= 4 && dy == (side ? 1 : -1)))
                        return true;
                }
                break;
            }
        }
        return false;
    }

    record Move(int from, int to, char promotion) {
        String code() {
            return from + "-" + to + (promotion == '.' ? "" : promotion);
        }
    }

    List<Move> legal() {
        List<Move> moves = new ArrayList<>();
        for (int from = 0; from < 64; from++) {
            char p = board.charAt(from);
            if (p == '.' || Character.isUpperCase(p) != white) continue;
            char type = Character.toUpperCase(p);
            if (type == 'P') {
                int dy = white ? 1 : -1;
                int next = from + 8 * dy;
                if (board.charAt(next) == '.') {
                    pawn(moves, from, next);
                    if (from / 8 == (white ? 1 : 6) && board.charAt(next + dy * 8) == '.')
                        moves.add(new Move(from, next + dy * 8, '.'));
                }
                for (int dx = -1; dx <= 1; dx += 2) {
                    int to = step(from, dx, dy);
                    if (to < 0) continue;
                    char victim = board.charAt(to);
                    if (to == ep || victim != '.' && Character.isUpperCase(victim) != white)
                        pawn(moves, from, to);
                }
                continue;
            }
            if (type == 'K' && !check(white)) {
                castle(moves, from, 1, white ? "K" : "k");
                castle(moves, from, -1, white ? "Q" : "q");
            }
            int end = type == 'N' ? 16 : type == 'R' ? 4 : 8;
            for (int i = type == 'N' ? 8 : type == 'B' ? 4 : 0; i < end; i++) {
                int dx = STEPS[i][0], dy = STEPS[i][1];
                for (int to = step(from, dx, dy); to >= 0; to = step(to, dx, dy)) {
                    char target = board.charAt(to);
                    if (target != '.' && Character.isUpperCase(target) == white) break;
                    moves.add(new Move(from, to, '.'));
                    if (target != '.' || type == 'K' || type == 'N') break;
                }
            }
        }
        moves.removeIf(m -> play(m).check(white));
        return moves;
    }

    private void castle(List<Move> moves, int from, int direction, String right) {
        if (!rights.contains(right)) return;
        for (int i = 1; i <= (direction > 0 ? 2 : 3); i++)
            if (board.charAt(from + i * direction) != '.') return;
        if (!attacked(from + direction, white)) moves.add(new Move(from, from + direction * 2, '.'));
    }

    private void pawn(List<Move> moves, int from, int to) {
        if (to < 8 || to >= 56) {
            for (char piece : "QRBN".toCharArray()) moves.add(new Move(from, to, piece));
        } else moves.add(new Move(from, to, '.'));
    }

    private static String revoke(String rights, int sq) {
        return switch (sq) {
            case 0 -> rights.replace("Q", "");
            case 7 -> rights.replace("K", "");
            case 56 -> rights.replace("q", "");
            case 63 -> rights.replace("k", "");
            case 4 -> rights.replace("K", "").replace("Q", "");
            case 60 -> rights.replace("k", "").replace("q", "");
            default -> rights;
        };
    }

    Position play(Move move) {
        int a = move.from, b = move.to;
        char[] next = board.toCharArray();
        char piece = next[a], type = Character.toUpperCase(piece);
        boolean capture = next[b] != '.';
        next[a] = '.';
        next[b] = move.promotion == '.' ? piece : white ? move.promotion : Character.toLowerCase(move.promotion);
        if (type == 'P' && b == ep) next[b + (white ? -8 : 8)] = '.';
        if (type == 'K' && Math.abs(b - a) == 2) {
            next[a + (b > a ? 3 : -4)] = '.';
            next[(a + b) / 2] = white ? 'R' : 'r';
        }
        return new Position(new String(next), !white, revoke(revoke(rights, a), b),
                type == 'P' && Math.abs(b - a) == 16 ? (a + b) / 2 : -1,
                type == 'P' || capture ? 0 : quiet + 1);
    }

    String key(List<Move> moves) {
        boolean possible = ep >= 0 && moves.stream().anyMatch(m -> m.to == ep
                && Character.toUpperCase(board.charAt(m.from)) == 'P');
        return board + white + rights + (possible ? ep : -1);
    }

    boolean dead() {
        if (!canMate(true) && !canMate(false)) return true;
        if (ep >= 0 || check(white)) return false;
        // Prove that a first pawn move or capture is impossible. Until then the
        // pawn attacks are fixed and kings alone can never give legal check.
        long whitePawns = 0, blackPawns = 0;
        for (int i = 0; i < 64; i++) {
            switch (board.charAt(i)) {
                case 'P' -> whitePawns |= 1L << i;
                case 'p' -> blackPawns |= 1L << i;
                case '.', 'K', 'k' -> {}
                default -> { return false; }
            }
        }
        if ((whitePawns << 8) != blackPawns) return false;
        long whiteAttacks = pawnAttacks(whitePawns, true);
        long blackAttacks = pawnAttacks(blackPawns, false);
        if ((whiteAttacks & blackPawns) != 0 || (blackAttacks & whitePawns) != 0) return false;
        return !canReachPawn('K', whitePawns | blackAttacks, blackPawns)
                && !canReachPawn('k', blackPawns | whiteAttacks, whitePawns);
    }

    private static long pawnAttacks(long pawns, boolean white) {
        long ahead = white ? pawns << 8 : pawns >>> 8;
        return ((ahead & 0xfefefefefefefefeL) >>> 1) | ((ahead & 0x7f7f7f7f7f7f7f7fL) << 1);
    }

    // Ignoring the opposing king enlarges the reachable area. Only an unreachable
    // capture proves a lock. Each square enters the frontier at most once.
    private boolean canReachPawn(char king, long blocked, long targets) {
        long frontier = 1L << board.indexOf(king);
        long seen = frontier | blocked;
        while (frontier != 0) {
            int square = Long.numberOfTrailingZeros(frontier);
            frontier &= frontier - 1;
            for (int i = 0; i < 8; i++) {
                int to = step(square, STEPS[i][0], STEPS[i][1]);
                if (to < 0) continue;
                long bit = 1L << to;
                if ((seen & bit) != 0) continue;
                if ((targets & bit) != 0) return true;
                seen |= bit;
                frontier |= bit;
            }
        }
        return false;
    }

    // Cooperative mate matters on flag fall. Two knights can mate, even if they cannot force it.
    boolean canMate(boolean side) {
        int knights = 0, bishops = 0, colors = 0;
        boolean blocker = false, enemyRook = false;
        for (int i = 0; i < 64; i++) {
            char p = board.charAt(i);
            boolean own = Character.isUpperCase(p) == side;
            switch (Character.toUpperCase(p)) {
                case 'P' -> {
                    if (own) return true;
                    blocker = true;
                }
                case 'R' -> { if (own) return true; else enemyRook = true; }
                case 'Q' -> { if (own) return true; }
                case 'N' -> { if (own) knights++; else blocker = true; }
                case 'B' -> {
                    colors |= 1 << ((i + i / 8) & 1);
                    if (own) bishops++;
                }
            }
        }
        if (knights > 0) return knights > 1 || blocker || enemyRook || colors != 0;
        return bishops > 0 && (blocker || colors == 3);
    }
}
