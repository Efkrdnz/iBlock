package io.github.efkrdnz.spytech.firewall;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

/**
 * The firewall's defence drills, as rules only: each round is made from a seed, so the phone
 * and the server deal the same one, and a round is replayed from what the player did (with
 * timestamps) to decide who won. The phone draws and plays them; the server has the last word.
 *
 * <p>All times are milliseconds from the moment the game opened. The first {@link #INTRO_MS}
 * are the terminal booting up and take no input.
 */
public final class FirewallGame {
    public static final int INTRO_MS = 1_900;
    public static final String FILTER = "filter";
    public static final String TRACE = "trace";
    public static final String SWEEP = "sweep";
    public static final List<String> GAMES = List.of(FILTER, TRACE, SWEEP);

    private FirewallGame() {
    }

    /** How long a game can last, boot included. */
    public static int limit(String game, long seed) {
        return switch (game) {
            case FILTER -> Filter.limit();
            case TRACE -> Trace.LIMIT_MS;
            case SWEEP -> Sweep.LIMIT_MS;
            default -> 0;
        };
    }

    // ---- Packet filter -------------------------------------------------------------------------

    /**
     * Packets reach the firewall one at a time: source address, port and the start of the
     * payload. Two ACL rules say what the intruder's traffic looks like. Allow or drop each one
     * before its time runs out (an undecided packet goes through). Two mistakes, either way, and
     * you're breached.
     */
    public static final class Filter {
        public static final int PACKETS = 10;
        public static final int GAP_MS = 400;
        public static final int LIVES = 2;

        public static final String SRC = "src";
        public static final String PORT = "port";
        public static final String DATA = "data";

        /** One packet at the gate. {@code rule} is the ACL rule it breaks, or null for good traffic. */
        public record Packet(String src, int port, String data, String rule) {
            public boolean bad() {
                return rule != null;
            }
        }

        private static final String[] BAD_NETS = {"185.66", "91.214", "45.13", "77.83", "203.0", "61.177"};
        private static final int[] BAD_PORTS = {4444, 1337, 6667, 31337, 5555, 2323};
        private static final String[] BAD_DATA = {"/bin/sh -i", "90 90 90 90", "' OR 1=1--", "rm -rf /", "nc -e sh", "wget x.sh"};
        /** Near misses for each bad payload: they look alike and are harmless. */
        private static final String[] LOOKALIKE_DATA = {"/bin/ls -la", "90 0a 9f 10", "' OR nm='", "rm tmp.log", "nc -z host", "wget a.png"};
        private static final int[] GOOD_PORTS = {443, 80, 25565, 53, 22, 8080, 993};
        private static final String[] GOOD_DATA = {"GET /index", "TLS hello", "ACK", "DNS query", "PING", "POST /chat", "SYN"};

        /** The ACL rules in force, as {@link #SRC}, {@link #PORT} or {@link #DATA}. */
        public final List<String> rules = new ArrayList<>();
        public final String badNet;
        public final int badPort;
        public final String badData;
        public final List<Packet> packets = new ArrayList<>();

        public Filter(long seed) {
            Random random = new Random(seed);
            int net = random.nextInt(BAD_NETS.length);
            badNet = BAD_NETS[net];
            badPort = BAD_PORTS[random.nextInt(BAD_PORTS.length)];
            int data = random.nextInt(BAD_DATA.length);
            badData = BAD_DATA[data];
            List<String> kinds = new ArrayList<>(List.of(SRC, PORT, DATA));
            kinds.remove(random.nextInt(3));
            rules.addAll(kinds);
            String off = List.of(SRC, PORT, DATA).stream().filter(k -> !rules.contains(k)).findFirst().orElseThrow();
            int bad = 0;
            for (int i = 0; i < PACKETS; i++) {
                // Between four and six bad ones, never the very first.
                int left = PACKETS - i;
                boolean isBad = i > 0 && (bad < 4 && left <= 4 - bad || bad < 6 && random.nextFloat() < 0.45f);
                String src = goodSrc(random);
                int port = GOOD_PORTS[random.nextInt(GOOD_PORTS.length)];
                String payload = GOOD_DATA[random.nextInt(GOOD_DATA.length)];
                String rule = null;
                if (isBad) {
                    bad++;
                    rule = rules.get(random.nextInt(rules.size()));
                    switch (rule) {
                        case SRC -> src = badNet + "." + random.nextInt(256) + "." + (1 + random.nextInt(254));
                        case PORT -> port = badPort;
                        default -> payload = badData;
                    }
                } else if (random.nextFloat() < 0.6f) {
                    // A trap: something close to a rule, or what the rule that isn't in force would catch.
                    String trap = random.nextFloat() < 0.35f ? off : rules.get(random.nextInt(rules.size()));
                    boolean exact = trap.equals(off);
                    switch (trap) {
                        case SRC -> src = (exact ? badNet : lookalikeNet(badNet, random)) + "." + random.nextInt(256) + "." + (1 + random.nextInt(254));
                        case PORT -> port = exact ? badPort : lookalikePort(badPort, random);
                        default -> payload = exact ? badData : LOOKALIKE_DATA[data];
                    }
                }
                packets.add(new Packet(src, port, payload, rule));
            }
        }

        private static String goodSrc(Random random) {
            int[] firsts = {10, 172, 192, 82, 151, 23, 104};
            return firsts[random.nextInt(firsts.length)] + "." + random.nextInt(256) + "." + random.nextInt(256) + "." + (1 + random.nextInt(254));
        }

        private static String lookalikeNet(String net, Random random) {
            String[] parts = net.split("\\.");
            int b = Integer.parseInt(parts[1]);
            int a = Integer.parseInt(parts[0]);
            return random.nextBoolean() ? a + "." + (b + 1 + random.nextInt(2)) : (a + 1) + "." + b;
        }

        private static int lookalikePort(int port, Random random) {
            return random.nextBoolean() ? port + 1 : port - 1;
        }

        /** How long packet {@code i} waits at the gate. */
        public static int window(int i) {
            return 4_500 - i * 180;
        }

        public static int limit() {
            int t = INTRO_MS;
            for (int i = 0; i < PACKETS; i++) {
                t += window(i) + GAP_MS;
            }
            return t + 200;
        }

        /** A game replayed from its verdicts. */
        public static final class Play {
            /** The packet at the gate. */
            public int index;
            /** When it reached the gate. */
            public int at = INTRO_MS;
            public int mistakes;
            /** What happened to each packet: 1 dropped, 0 allowed, -1 not yet. */
            public final int[] verdict = new int[PACKETS];
            /** Whether each verdict was right. */
            public final boolean[] right = new boolean[PACKETS];
            public final int[] decidedAt = new int[PACKETS];
            public boolean won;
            public boolean lost;

            public Play() {
                Arrays.fill(verdict, -1);
            }

            public boolean over() {
                return won || lost;
            }

            public int deadline() {
                return at + window(index);
            }
        }

        private void settle(Play play, int ms, boolean drop) {
            Packet packet = packets.get(play.index);
            boolean right = drop == packet.bad();
            play.verdict[play.index] = drop ? 1 : 0;
            play.right[play.index] = right;
            play.decidedAt[play.index] = ms;
            if (!right) {
                play.mistakes++;
            }
            play.index++;
            play.at = ms + GAP_MS;
            if (play.mistakes >= LIVES) {
                play.lost = true;
            } else if (play.index >= PACKETS) {
                play.won = true;
            }
        }

        /** Lets through every packet whose time ran out before {@code ms}. Returns how many. */
        public int expire(Play play, int ms) {
            int n = 0;
            while (!play.over() && ms > play.deadline()) {
                settle(play, play.deadline(), false);
                n++;
            }
            return n;
        }

        /** Allows or drops the packet at the gate. Returns whether that was right, or null if no packet was there. */
        public Boolean decide(Play play, int ms, boolean drop) {
            expire(play, ms);
            if (play.over() || ms < play.at || ms > play.deadline()) {
                return null;
            }
            int i = play.index;
            settle(play, ms, drop);
            return play.right[i];
        }

        /** {@code verdicts} holds pairs: time, 1 to drop or 0 to allow. */
        public boolean wins(int[][] verdicts) {
            Play play = new Play();
            for (int[] v : verdicts) {
                if (v.length == 2) {
                    decide(play, v[0], v[1] == 1);
                }
            }
            expire(play, limit());
            return play.won;
        }
    }

    // ---- Trace cut -----------------------------------------------------------------------------

    /**
     * A network map between the intruder's entry point and your phone. The intruder hops one
     * node at a time down the shortest open route. You have three firewall rules: each blocks a
     * node once it has compiled, which takes a moment. Cut every route before they reach you.
     */
    public static final class Trace {
        public static final int COLS = 7;
        public static final int ROWS = 4;
        public static final int NODES = COLS * ROWS;
        public static final int RULES = 3;
        public static final int COMPILE_MS = 450;
        public static final int STEP_MS = 760;
        /** The intruder makes its first hop almost at once: no blocking the front door. */
        public static final int FIRST_STEP = INTRO_MS + 320;
        public static final int LIMIT_MS = FIRST_STEP + 16 * STEP_MS;

        public final boolean[] exists = new boolean[NODES];
        public final boolean[][] link = new boolean[NODES][NODES];
        public final int start;
        public final int core;
        /** A small offset per node, so the map doesn't look like a grid. */
        public final int[] jitterX = new int[NODES];
        public final int[] jitterY = new int[NODES];
        /** The last part of each node's address. */
        public final int[] address = new int[NODES];

        public static int node(int col, int row) {
            return col * ROWS + row;
        }

        public Trace(long seed) {
            Random random = new Random(seed);
            int s = 0;
            int c = 0;
            for (int attempt = 0; attempt < 400; attempt++) {
                Arrays.fill(exists, false);
                for (boolean[] row : link) {
                    Arrays.fill(row, false);
                }
                s = node(0, 1 + random.nextInt(2));
                c = node(COLS - 1, 1 + random.nextInt(2));
                exists[s] = true;
                exists[c] = true;
                for (int col = 1; col < COLS - 1; col++) {
                    int gone = random.nextFloat() < 0.4f ? random.nextInt(ROWS) : -1;
                    for (int row = 0; row < ROWS; row++) {
                        exists[node(col, row)] = row != gone;
                    }
                }
                for (int col = 1; col < COLS - 1; col++) {
                    for (int row = 0; row < ROWS; row++) {
                        int a = node(col, row);
                        if (!exists[a]) {
                            continue;
                        }
                        if (col == 1) {
                            connect(s, a);
                        }
                        if (col == COLS - 2) {
                            connect(a, c);
                            continue;
                        }
                        boolean any = false;
                        for (int dr = -1; dr <= 1; dr++) {
                            int r = row + dr;
                            if (r >= 0 && r < ROWS && exists[node(col + 1, r)] && random.nextFloat() < (dr == 0 ? 0.6f : 0.4f)) {
                                connect(a, node(col + 1, r));
                                any = true;
                            }
                        }
                        if (!any) {
                            connect(a, nearest(col + 1, row));
                        }
                        if (row + 1 < ROWS && exists[node(col, row + 1)] && random.nextFloat() < 0.3f) {
                            connect(a, node(col, row + 1));
                        }
                    }
                }
                // Every node needs a way in from the left.
                for (int col = 2; col < COLS - 1; col++) {
                    for (int row = 0; row < ROWS; row++) {
                        int a = node(col, row);
                        if (!exists[a]) {
                            continue;
                        }
                        boolean in = false;
                        for (int r = 0; r < ROWS; r++) {
                            in |= link[a][node(col - 1, r)];
                        }
                        if (!in) {
                            connect(a, nearest(col - 1, row));
                        }
                    }
                }
                if (smallestCut(s, c) == RULES) {
                    break;
                }
            }
            start = s;
            core = c;
            for (int i = 0; i < NODES; i++) {
                jitterX[i] = random.nextInt(7) - 3;
                jitterY[i] = random.nextInt(5) - 2;
                address[i] = 2 + random.nextInt(250);
            }
        }

        private void connect(int a, int b) {
            link[a][b] = true;
            link[b][a] = true;
        }

        private int nearest(int col, int row) {
            for (int d = 0; d < ROWS; d++) {
                for (int r : new int[]{row - d, row + d}) {
                    if (r >= 0 && r < ROWS && exists[node(col, r)]) {
                        return node(col, r);
                    }
                }
            }
            return node(col, row);
        }

        /** Nodes you may put a rule on: everything but the two ends. */
        public boolean blockable(int n) {
            return n >= 0 && n < NODES && exists[n] && n != start && n != core;
        }

        /** The fewest middle nodes (columns 2 on) that cut the entry off from the core, up to 4. */
        private int smallestCut(int s, int c) {
            List<Integer> middle = new ArrayList<>();
            for (int n = node(2, 0); n < node(COLS - 1, 0); n++) {
                if (exists[n]) {
                    middle.add(n);
                }
            }
            boolean[] blocked = new boolean[NODES];
            if (!connected(s, c, blocked)) {
                return 0;
            }
            for (int size = 1; size <= 3; size++) {
                if (cutOf(middle, 0, size, blocked, s, c)) {
                    return size;
                }
            }
            return 4;
        }

        private boolean cutOf(List<Integer> middle, int from, int left, boolean[] blocked, int s, int c) {
            if (left == 0) {
                return !connected(s, c, blocked);
            }
            for (int i = from; i < middle.size(); i++) {
                blocked[middle.get(i)] = true;
                boolean cut = cutOf(middle, i + 1, left - 1, blocked, s, c);
                blocked[middle.get(i)] = false;
                if (cut) {
                    return true;
                }
            }
            return false;
        }

        private boolean connected(int from, int to, boolean[] blocked) {
            return distances(to, blocked)[from] >= 0;
        }

        /** Hops from every node to {@code to}, avoiding blocked nodes; -1 where there's no way. */
        public int[] distances(int to, boolean[] blocked) {
            int[] dist = new int[NODES];
            Arrays.fill(dist, -1);
            ArrayDeque<Integer> queue = new ArrayDeque<>();
            dist[to] = 0;
            queue.add(to);
            while (!queue.isEmpty()) {
                int n = queue.poll();
                for (int m = 0; m < NODES; m++) {
                    if (link[n][m] && exists[m] && !blocked[m] && dist[m] < 0) {
                        dist[m] = dist[n] + 1;
                        queue.add(m);
                    }
                }
            }
            return dist;
        }

        /** A smallest set of middle nodes that cuts the intruder off. For tests and the demo. */
        public int[] solve() {
            List<Integer> middle = new ArrayList<>();
            for (int n = node(2, 0); n < node(COLS - 1, 0); n++) {
                if (exists[n]) {
                    middle.add(n);
                }
            }
            boolean[] blocked = new boolean[NODES];
            for (int size = 1; size <= RULES; size++) {
                int[] pick = new int[size];
                if (pickCut(middle, 0, 0, pick, blocked)) {
                    return pick;
                }
            }
            return new int[0];
        }

        private boolean pickCut(List<Integer> middle, int from, int k, int[] pick, boolean[] blocked) {
            if (k == pick.length) {
                return !connected(start, core, blocked);
            }
            for (int i = from; i < middle.size(); i++) {
                pick[k] = middle.get(i);
                blocked[pick[k]] = true;
                boolean cut = pickCut(middle, i + 1, k + 1, pick, blocked);
                blocked[pick[k]] = false;
                if (cut) {
                    return true;
                }
            }
            return false;
        }

        /** A game replayed from its rules. */
        public static final class Play {
            public int intruder;
            public final boolean[] compromised = new boolean[NODES];
            /** When each node's rule finishes compiling, or -1 for none. */
            public final int[] ruleAt = new int[NODES];
            /** Rules that have compiled and hold. */
            public final boolean[] blocked = new boolean[NODES];
            /** Rules that compiled on a node the intruder already had: wasted. */
            public final boolean[] burned = new boolean[NODES];
            public int rulesLeft = RULES;
            public int steps;
            /** The time everything has been worked out up to. */
            public int clock;
            public boolean won;
            public boolean lost;
            public int endedAt = -1;

            public boolean over() {
                return won || lost;
            }
        }

        public Play newPlay() {
            Play play = new Play();
            Arrays.fill(play.ruleAt, -1);
            play.intruder = start;
            play.compromised[start] = true;
            return play;
        }

        /** Works the game out up to {@code ms}: rules compiling, the intruder hopping. */
        public void advance(Play play, int ms) {
            while (!play.over()) {
                int step = FIRST_STEP + play.steps * STEP_MS;
                int compile = Integer.MAX_VALUE;
                int which = -1;
                for (int n = 0; n < NODES; n++) {
                    if (play.ruleAt[n] >= 0 && !play.blocked[n] && !play.burned[n] && play.ruleAt[n] < compile) {
                        compile = play.ruleAt[n];
                        which = n;
                    }
                }
                int next = Math.min(step, compile);
                if (next > ms) {
                    break;
                }
                play.clock = next;
                if (compile <= step) {
                    if (play.compromised[which]) {
                        play.burned[which] = true;
                    } else {
                        play.blocked[which] = true;
                        if (distances(core, play.blocked)[play.intruder] < 0) {
                            play.won = true;
                            play.endedAt = next;
                        }
                    }
                    continue;
                }
                play.steps++;
                int hop = nextHop(play);
                if (hop < 0) {
                    play.won = true;
                    play.endedAt = next;
                    continue;
                }
                play.intruder = hop;
                play.compromised[hop] = true;
                if (hop == core) {
                    play.lost = true;
                    play.endedAt = next;
                }
            }
            play.clock = Math.max(play.clock, Math.min(ms, LIMIT_MS));
            if (!play.over() && ms >= LIMIT_MS) {
                play.won = true;
                play.endedAt = LIMIT_MS;
            }
        }

        /** Where the intruder goes next: one hop down the shortest open route. -1 when cut off. */
        public int nextHop(Play play) {
            int[] dist = distances(core, play.blocked);
            if (dist[play.intruder] < 0) {
                return -1;
            }
            int best = -1;
            for (int m = 0; m < NODES; m++) {
                if (link[play.intruder][m] && exists[m] && !play.blocked[m] && dist[m] >= 0
                        && dist[m] == dist[play.intruder] - 1 && best < 0) {
                    best = m;
                }
            }
            return best;
        }

        /** The route the intruder means to take from here, as it stands. */
        public List<Integer> route(Play play) {
            List<Integer> route = new ArrayList<>();
            int[] dist = distances(core, play.blocked);
            int at = play.intruder;
            while (dist[at] > 0) {
                int best = -1;
                for (int m = 0; m < NODES; m++) {
                    if (link[at][m] && exists[m] && !play.blocked[m] && dist[m] == dist[at] - 1 && best < 0) {
                        best = m;
                    }
                }
                if (best < 0) {
                    break;
                }
                route.add(best);
                at = best;
            }
            return route;
        }

        /** Puts a rule on node {@code n} at {@code ms}. Returns whether it was taken. */
        public boolean rule(Play play, int ms, int n) {
            advance(play, ms);
            if (play.over() || ms < INTRO_MS || !blockable(n) || play.rulesLeft <= 0 || play.ruleAt[n] >= 0 || play.compromised[n]) {
                return false;
            }
            play.ruleAt[n] = ms + COMPILE_MS;
            play.rulesLeft--;
            return true;
        }

        /** {@code rules} holds pairs: time, node. */
        public boolean wins(int[][] rules) {
            Play play = newPlay();
            for (int[] r : rules) {
                if (r.length == 2) {
                    rule(play, r[0], r[1]);
                }
            }
            advance(play, LIMIT_MS);
            return play.won;
        }
    }

    // ---- Port scan -----------------------------------------------------------------------------

    /**
     * Your phone's ports around a radar, and the intruder's scanner sweeping round it. Services
     * keep coming up: close each open port before the sweep reaches it. Two exploited ports and
     * you're breached; hold out until the scan gives up.
     */
    public static final class Sweep {
        public static final int PORTS = 8;
        public static final int PERIOD_MS = 2_200;
        public static final int LIMIT_MS = INTRO_MS + 9_000;
        public static final int LIVES = 2;
        private static final int[] NUMBERS = {21, 22, 23, 25, 53, 80, 110, 143, 443, 3306, 3389, 8080, 25565};

        /** Each port's place on the radar: degrees clockwise from the top, and 0 to 1 out from the middle. */
        public final float[] angle = new float[PORTS];
        public final float[] radius = new float[PORTS];
        public final int[] number = new int[PORTS];
        /** Where the sweep starts, in degrees. */
        public final float phase;

        /** A service coming up on port {@code port} at {@code at}. */
        public record Open(int port, int at) {
        }

        public final List<Open> opens = new ArrayList<>();

        public Sweep(long seed) {
            Random random = new Random(seed);
            List<Integer> numbers = new ArrayList<>();
            for (int n : NUMBERS) {
                numbers.add(n);
            }
            java.util.Collections.shuffle(numbers, random);
            for (int i = 0; i < PORTS; i++) {
                angle[i] = (i * 45 + random.nextInt(25) - 12 + 360) % 360;
                radius[i] = 0.42f + random.nextFloat() * 0.48f;
                number[i] = numbers.get(i);
            }
            phase = random.nextInt(360);
            int[] busyUntil = new int[PORTS];
            int t = INTRO_MS + 300;
            int k = 0;
            while (t < LIMIT_MS - 1_100) {
                List<Integer> fair = new ArrayList<>();
                for (int p = 0; p < PORTS; p++) {
                    int wait = crossing(p, t) - t;
                    if (busyUntil[p] <= t && wait >= 700 && wait <= 1_600) {
                        fair.add(p);
                    }
                }
                if (fair.isEmpty()) {
                    t += 80;
                    continue;
                }
                int p = fair.get(random.nextInt(fair.size()));
                opens.add(new Open(p, t));
                busyUntil[p] = crossing(p, t) + 150;
                t += Math.max(260, 620 - k * 28) + random.nextInt(260);
                k++;
            }
        }

        /** Where the sweep points at {@code ms}, in degrees. */
        public float sweepAt(int ms) {
            return (phase + (ms - INTRO_MS) * 360f / PERIOD_MS) % 360;
        }

        /** The first time at or after {@code ms} that the sweep passes port {@code p}. */
        public int crossing(int p, int ms) {
            float ahead = ((angle[p] - sweepAt(ms)) % 360 + 360) % 360;
            return ms + (int) Math.ceil(ahead * PERIOD_MS / 360f);
        }

        /** A game replayed from its closes. */
        public static final class Play {
            /** When each opening was closed, or -1. */
            public final int[] closedAt;
            public Play(int opens) {
                closedAt = new int[opens];
                Arrays.fill(closedAt, -1);
            }
        }

        public Play newPlay() {
            return new Play(opens.size());
        }

        /** Whether opening {@code i} is up at {@code ms}: opened, not closed, not yet hit. */
        public boolean open(Play play, int i, int ms) {
            Open o = opens.get(i);
            return ms >= o.at() && play.closedAt[i] < 0 && ms < crossing(o.port(), o.at());
        }

        /** Whether opening {@code i} was exploited by {@code ms}. */
        public boolean exploited(Play play, int i, int ms) {
            Open o = opens.get(i);
            int hit = crossing(o.port(), o.at());
            return hit <= ms && hit <= LIMIT_MS && (play.closedAt[i] < 0 || play.closedAt[i] > hit);
        }

        public int breaches(Play play, int ms) {
            int n = 0;
            for (int i = 0; i < opens.size(); i++) {
                if (exploited(play, i, ms)) {
                    n++;
                }
            }
            return n;
        }

        /** Closes port {@code p} at {@code ms}. Returns the opening it closed, or -1 if it wasn't open. */
        public int close(Play play, int ms, int p) {
            if (ms > LIMIT_MS || breaches(play, ms) >= LIVES) {
                return -1;
            }
            for (int i = 0; i < opens.size(); i++) {
                if (opens.get(i).port() == p && open(play, i, ms)) {
                    play.closedAt[i] = ms;
                    return i;
                }
            }
            return -1;
        }

        /** {@code closes} holds pairs: time, port. */
        public boolean wins(int[][] closes) {
            Play play = newPlay();
            for (int[] c : closes) {
                if (c.length == 2) {
                    close(play, c[0], c[1]);
                }
            }
            return breaches(play, LIMIT_MS) < LIVES;
        }
    }
}
