package io.github.efkrdnz.spytech.firewall.stash;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * STASHED: the firewall's first mini-games (Brick it up, Squash, Honeypot). They are out of
 * the rotation and only come back if a server sets {@code firewallArcade} in spytech.json.
 * Kept whole so they can be brought back or reworked later.
 *
 * <p>The firewall's arcade mini-games, as rules only: what a round looks like (made from a seed, so the
 * phone and the server see the same round) and whether what the player did wins it. The phone
 * draws and plays them; the server replays the moves it was sent and decides.
 *
 * <p>All times are milliseconds from the moment the game opened. The first {@link #INTRO_MS}
 * show the game's name and take no input.
 */
public final class ArcadeGames {
    public static final int INTRO_MS = 1_200;
    public static final String BRICK = "brick";
    public static final String SQUASH = "squash";
    public static final String HONEYPOT = "honeypot";
    public static final List<String> GAMES = List.of(BRICK, SQUASH, HONEYPOT);

    private ArcadeGames() {
    }

    /** How long a game lasts, intro included. */
    public static int limit(String game, long seed) {
        return switch (game) {
            case BRICK -> Brick.LIMIT_MS;
            case SQUASH -> new Squash(seed).limit();
            case HONEYPOT -> Honeypot.LIMIT_MS;
            default -> 0;
        };
    }

    // ---- Brick it up ---------------------------------------------------------------------------

    /**
     * Three holes in a burning wall. A brick swings along a rail above; drop it so it lands in
     * the lit-up hole. Each hole is narrower and the brick faster. Four bricks for three holes.
     */
    public static final class Brick {
        public static final int HOLES = 3;
        public static final int BRICKS = 4;
        public static final int LIMIT_MS = 8_500;
        /** After a drop, the next brick swings in this much later. */
        public static final int DROP_MS = 520;
        /** How wide each hole (and its brick) is, as a share of the wall, in the order they're filled. */
        public static final float[] WIDTH = {0.20f, 0.17f, 0.145f};
        /** How long the brick takes to swing there and back, per hole. */
        public static final int[] PERIOD = {1_900, 1_650, 1_450};
        /** How far off centre a brick may land and still fill the hole, as a share of its width. */
        public static final float SLACK = 0.45f;

        /** Where each hole's centre is, 0 to 1 across the wall, in the order they're filled. */
        public final float[] hole = new float[HOLES];
        private final float[] phase = new float[HOLES];

        public Brick(long seed) {
            Random random = new Random(seed);
            // One hole in each third of the wall, filled in a random order.
            int[] order = {0, 1, 2};
            for (int i = HOLES - 1; i > 0; i--) {
                int j = random.nextInt(i + 1);
                int t = order[i];
                order[i] = order[j];
                order[j] = t;
            }
            for (int i = 0; i < HOLES; i++) {
                float third = order[i] / 3f;
                float half = WIDTH[i] / 2;
                float lo = third + half + 0.02f;
                float hi = third + 1 / 3f - half - 0.02f;
                hole[i] = lo + random.nextFloat() * Math.max(0, hi - lo);
                phase[i] = random.nextFloat();
            }
        }

        /** Where the swinging brick's centre is (0 to 1), {@code ms} after it swung in over hole {@code i}. */
        public float brickAt(int i, int ms) {
            float w = WIDTH[i];
            float t = ms / (float) PERIOD[i] + phase[i];
            float tri = 1 - Math.abs(2 * (t - (float) Math.floor(t)) - 1);
            return w / 2 + tri * (1 - w);
        }

        public boolean fits(int i, float x) {
            return Math.abs(x - hole[i]) <= WIDTH[i] * SLACK;
        }

        /** A game replayed from its drops. */
        public static final class Play {
            /** The hole the next brick is for; {@link #HOLES} once all are filled. */
            public int filled;
            public int missed;
            /** When the brick being swung came in. */
            public int swingFrom = INTRO_MS;
            public boolean won;
            public boolean lost;

            public boolean over() {
                return won || lost;
            }

            public int bricksLeft() {
                return BRICKS - filled - missed;
            }
        }

        /**
         * Drops a brick at {@code ms}. Returns whether it filled the hole, or null when no brick
         * was ready (still swinging in, or the game is over).
         */
        public Boolean drop(Play play, int ms) {
            if (play.over() || ms < play.swingFrom || ms > LIMIT_MS) {
                return null;
            }
            boolean fits = fits(play.filled, brickAt(play.filled, ms - play.swingFrom));
            if (fits) {
                play.filled++;
            } else {
                play.missed++;
            }
            play.swingFrom = ms + DROP_MS;
            if (play.filled >= HOLES) {
                play.won = true;
            } else if (play.bricksLeft() <= 0) {
                play.lost = true;
            }
            return fits;
        }

        public boolean wins(int[] drops) {
            Play play = new Play();
            for (int ms : drops) {
                drop(play, ms);
            }
            return play.won;
        }
    }

    // ---- Squash --------------------------------------------------------------------------------

    /**
     * Bugs pop out of nine ports; hit them before they duck back in. Some of what pops out is
     * your own files: hitting one costs two. Score five to win.
     */
    public static final class Squash {
        public static final int PORTS = 9;
        public static final int POPS = 10;
        public static final int NEED = 5;
        public static final int FILE_COST = 2;

        /** One thing popping out of port {@code port}, from {@code at} for {@code ms}. */
        public record Pop(int port, int at, int ms, boolean bug) {
            public boolean up(int t) {
                return t >= at && t <= at + ms;
            }
        }

        public final List<Pop> pops = new ArrayList<>();

        public Squash(long seed) {
            Random random = new Random(seed);
            // Two of the ten are files, never the first two.
            int fileA = 2 + random.nextInt(POPS - 2);
            int fileB;
            do {
                fileB = 2 + random.nextInt(POPS - 2);
            } while (fileB == fileA);
            int t = INTRO_MS + 250;
            for (int i = 0; i < POPS; i++) {
                int ms = 1_000 - i * 35;
                int port;
                int tries = 0;
                do {
                    port = random.nextInt(PORTS);
                } while (busy(port, t) && ++tries < 50);
                pops.add(new Pop(port, t, ms, i != fileA && i != fileB));
                t += 380 + random.nextInt(220);
            }
        }

        private boolean busy(int port, int t) {
            for (Pop pop : pops) {
                if (pop.port() == port && t < pop.at() + pop.ms() + 200) {
                    return true;
                }
            }
            return false;
        }

        public int limit() {
            Pop last = pops.getLast();
            return last.at() + last.ms() + 250;
        }

        /** A game replayed from its hits. */
        public static final class Play {
            public final boolean[] hit = new boolean[POPS];
            public int score;
        }

        /** Swings at port {@code port} at {@code ms}. Returns the pop it hit, or -1 for a miss. */
        public int swing(Play play, int ms, int port) {
            if (ms > limit()) {
                return -1;
            }
            for (int i = 0; i < pops.size(); i++) {
                Pop pop = pops.get(i);
                if (!play.hit[i] && pop.port() == port && pop.up(ms)) {
                    play.hit[i] = true;
                    play.score += pop.bug() ? 1 : -FILE_COST;
                    return i;
                }
            }
            return -1;
        }

        /** {@code swings} holds pairs: time, port. */
        public boolean wins(int[][] swings) {
            Play play = new Play();
            for (int[] swing : swings) {
                if (swing.length == 2 && swing[1] >= 0 && swing[1] < PORTS) {
                    swing(play, swing[0], swing[1]);
                }
            }
            return play.score >= NEED;
        }
    }

    // ---- Honeypot ------------------------------------------------------------------------------

    /**
     * A grid of cable tiles between the hacker's plug and your honeypot. Turn tiles until the
     * hacker's signal runs all the way into the pot.
     */
    public static final class Honeypot {
        public static final int COLS = 4;
        public static final int ROWS = 3;
        public static final int LIMIT_MS = 9_000;
        public static final int N = 1;
        public static final int E = 2;
        public static final int S = 4;
        public static final int W = 8;

        /** Which row the hacker's plug is on (left) and the honeypot (right). */
        public final int in;
        public final int out;
        /** Each tile's cable as dealt, before any turns: sides as N/E/S/W bits. Index col + row * COLS. */
        public final int[] dealt = new int[COLS * ROWS];

        public Honeypot(long seed) {
            Random random = new Random(seed);
            in = random.nextInt(ROWS);
            int[] solved = new int[COLS * ROWS];
            int row = in;
            int outRow = row;
            for (int col = 0; col < COLS; col++) {
                int to = random.nextInt(ROWS);
                int enter = W;
                int r = row;
                while (true) {
                    int exit = r == to ? E : (to > r ? S : N);
                    solved[col + r * COLS] = enter | exit;
                    if (exit == E) {
                        break;
                    }
                    r += exit == S ? 1 : -1;
                    enter = exit == S ? N : S;
                }
                row = to;
                outRow = to;
            }
            out = outRow;
            int[] shapes = {N | S, E | W, N | E, E | S, S | W, W | N};
            for (int i = 0; i < solved.length; i++) {
                if (solved[i] == 0) {
                    solved[i] = shapes[random.nextInt(shapes.length)];
                }
            }
            // Turn tiles at random until the puzzle is properly scrambled.
            for (int attempt = 0; ; attempt++) {
                int wrong = 0;
                for (int i = 0; i < solved.length; i++) {
                    dealt[i] = turn(solved[i], random.nextInt(4));
                }
                for (int i = 0; i < solved.length; i++) {
                    if (onPath(solved, i) && dealt[i] != solved[i]) {
                        wrong++;
                    }
                }
                if ((wrong >= 4 && !connected(dealt)) || attempt > 40) {
                    break;
                }
            }
        }

        /** Whether the solved layout's tile {@code i} is on the route from plug to pot. */
        private boolean onPath(int[] solved, int i) {
            return powered(solved)[i];
        }

        /** A cable shape turned a quarter clockwise {@code times} times. */
        public static int turn(int sides, int times) {
            int s = sides & 15;
            for (int i = 0; i < ((times % 4) + 4) % 4; i++) {
                s = ((s << 1) | (s >> 3)) & 15;
            }
            return s;
        }

        /** The tiles as they are after these many turns each. */
        public int[] after(int[] turns) {
            int[] tiles = new int[dealt.length];
            for (int i = 0; i < tiles.length; i++) {
                tiles[i] = turn(dealt[i], i < turns.length ? turns[i] : 0);
            }
            return tiles;
        }

        /** Which tiles the hacker's signal reaches, following cable from the plug. */
        public boolean[] powered(int[] tiles) {
            boolean[] lit = new boolean[tiles.length];
            int start = in * COLS;
            if ((tiles[start] & W) == 0) {
                return lit;
            }
            List<Integer> queue = new ArrayList<>();
            queue.add(start);
            lit[start] = true;
            while (!queue.isEmpty()) {
                int i = queue.removeLast();
                int col = i % COLS;
                int row = i / COLS;
                int[][] steps = {{N, 0, -1, S}, {E, 1, 0, W}, {S, 0, 1, N}, {W, -1, 0, E}};
                for (int[] step : steps) {
                    if ((tiles[i] & step[0]) == 0) {
                        continue;
                    }
                    int c = col + step[1];
                    int r = row + step[2];
                    if (c < 0 || c >= COLS || r < 0 || r >= ROWS) {
                        continue;
                    }
                    int j = c + r * COLS;
                    if (!lit[j] && (tiles[j] & step[3]) != 0) {
                        lit[j] = true;
                        queue.add(j);
                    }
                }
            }
            return lit;
        }

        /** Whether the signal reaches the honeypot. */
        public boolean connected(int[] tiles) {
            int end = (COLS - 1) + out * COLS;
            return powered(tiles)[end] && (tiles[end] & E) != 0;
        }

        /** Turns for each tile that lead the plug into the pot, found by following the cable. Null if none do. */
        public int[] solve() {
            int[] turns = new int[dealt.length];
            return walk(in * COLS, W, turns, new boolean[dealt.length]) ? turns : null;
        }

        private boolean walk(int i, int from, int[] turns, boolean[] used) {
            if (used[i]) {
                return false;
            }
            used[i] = true;
            int col = i % COLS;
            int row = i / COLS;
            for (int t = 0; t < 4; t++) {
                int sides = turn(dealt[i], t);
                if ((sides & from) == 0) {
                    continue;
                }
                turns[i] = t;
                int exit = sides & ~from;
                if (exit == E && col == COLS - 1 && row == out) {
                    return true;
                }
                int c = col + (exit == E ? 1 : exit == W ? -1 : 0);
                int r = row + (exit == S ? 1 : exit == N ? -1 : 0);
                if (c < 0 || c >= COLS || r < 0 || r >= ROWS) {
                    continue;
                }
                int back = exit == N ? S : exit == S ? N : exit == E ? W : E;
                if (walk(c + r * COLS, back, turns, used)) {
                    return true;
                }
            }
            used[i] = false;
            turns[i] = 0;
            return false;
        }

        public boolean wins(int[] turns, int ms) {
            return turns.length == dealt.length && ms <= LIMIT_MS && connected(after(turns));
        }
    }
}
