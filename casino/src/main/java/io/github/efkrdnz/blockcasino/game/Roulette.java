package io.github.efkrdnz.blockcasino.game;

/**
 * European roulette: one zero, 37 pockets. Bets and what they pay, as on the table:
 * <ul>
 * <li>inside, on the numbers: a single number 35 to 1, a split of two neighbours 17 to 1, a
 *     street of three 11 to 1, a corner of four 8 to 1, a six line 5 to 1, and with the zero the
 *     trios 0-1-2 and 0-2-3 (11 to 1) and the first four 0-1-2-3 (8 to 1);
 * <li>outside: a dozen or a column 2 to 1, red/black, odd/even and 1-18/19-36 even money.
 *     Zero loses every outside bet.
 * </ul>
 * On the board the numbers run in three rows, 3-6-9... on top and 1-4-7... at the bottom, with
 * the zero at the left end.
 */
public final class Roulette {
    public static final int POCKETS = 37;
    /** The numbers in their order around the wheel, clockwise from zero. */
    public static final int[] WHEEL = {0, 32, 15, 19, 4, 21, 2, 25, 17, 34, 6, 27, 13, 36, 11, 30, 8, 23, 10,
            5, 24, 16, 33, 1, 20, 14, 31, 9, 22, 18, 29, 7, 28, 12, 35, 3, 26};
    private static final boolean[] RED = new boolean[POCKETS];

    static {
        for (int n : new int[] {1, 3, 5, 7, 9, 12, 14, 16, 18, 19, 21, 23, 25, 27, 30, 32, 34, 36}) {
            RED[n] = true;
        }
    }

    public enum Kind {
        STRAIGHT(35), SPLIT(17), STREET(11), CORNER(8), LINE(5), TRIO(11), FIRST_FOUR(8),
        RED(1), BLACK(1), ODD(1), EVEN(1), LOW(1), HIGH(1), DOZEN(2), COLUMN(2);

        /** Winnings per emerald bet, besides getting the bet back. */
        public final int pays;

        Kind(int pays) {
            this.pays = pays;
        }
    }

    /**
     * A bet. {@code n} says where it is:
     * <ul>
     * <li>{@link Kind#STRAIGHT}: the number, 0 to 36;
     * <li>{@link Kind#SPLIT}: both numbers, the smaller times 100 plus the larger (1720 is 17 and
     *     20); they must touch on the board, the zero touching 1, 2 and 3;
     * <li>{@link Kind#STREET} and {@link Kind#LINE}: the first number of the (first) street,
     *     1, 4, 7...;
     * <li>{@link Kind#CORNER}: its smallest number, not in the top row;
     * <li>{@link Kind#TRIO}: 1 for 0-1-2, 2 for 0-2-3;
     * <li>{@link Kind#DOZEN} and {@link Kind#COLUMN}: which, 1 to 3 (column 1 is 1-4-7...);
     * <li>0 for the others.
     * </ul>
     */
    public record Bet(Kind kind, int n, long amount) {
        public boolean valid() {
            return switch (kind) {
                case STRAIGHT -> n >= 0 && n < POCKETS;
                case SPLIT, STREET, CORNER, LINE, TRIO -> numbers(kind, n).length > 0;
                case DOZEN, COLUMN -> n >= 1 && n <= 3;
                default -> n == 0;
            };
        }

        public boolean wins(int number) {
            return covers(kind, n, number);
        }

        /** What this bet gives back when {@code number} comes up: bet plus winnings, or 0. */
        public long returns(int number) {
            return wins(number) ? amount * (kind.pays + 1) : 0;
        }
    }

    private Roulette() {
    }

    /**
     * The numbers an inside bet covers, or an empty array if it isn't a place on the board.
     * Outside bets give an empty array too.
     */
    public static int[] numbers(Kind kind, int n) {
        return switch (kind) {
            case STRAIGHT -> n >= 0 && n < POCKETS ? new int[] {n} : new int[0];
            case SPLIT -> {
                int a = n / 100;
                int b = n % 100;
                boolean ok = a < b && b <= 36 && (a == 0 ? b <= 3 : b == a + 3 || (b == a + 1 && a % 3 != 0));
                yield ok ? new int[] {a, b} : new int[0];
            }
            case STREET -> n >= 1 && n <= 34 && n % 3 == 1 ? new int[] {n, n + 1, n + 2} : new int[0];
            case LINE -> n >= 1 && n <= 31 && n % 3 == 1
                    ? new int[] {n, n + 1, n + 2, n + 3, n + 4, n + 5} : new int[0];
            case CORNER -> n >= 1 && n <= 32 && n % 3 != 0 ? new int[] {n, n + 1, n + 3, n + 4} : new int[0];
            case TRIO -> n == 1 ? new int[] {0, 1, 2} : n == 2 ? new int[] {0, 2, 3} : new int[0];
            case FIRST_FOUR -> n == 0 ? new int[] {0, 1, 2, 3} : new int[0];
            default -> new int[0];
        };
    }

    public static boolean inside(Kind kind) {
        return switch (kind) {
            case STRAIGHT, SPLIT, STREET, CORNER, LINE, TRIO, FIRST_FOUR -> true;
            default -> false;
        };
    }

    /** Whether a bet of this kind on {@code n} wins on {@code number}. */
    public static boolean covers(Kind kind, int n, int number) {
        if (inside(kind)) {
            for (int covered : numbers(kind, n)) {
                if (covered == number) {
                    return true;
                }
            }
            return false;
        }
        if (number == 0) {
            return false;
        }
        return switch (kind) {
            case RED -> RED[number];
            case BLACK -> !RED[number];
            case ODD -> number % 2 == 1;
            case EVEN -> number % 2 == 0;
            case LOW -> number <= 18;
            case HIGH -> number >= 19;
            case DOZEN -> (number - 1) / 12 + 1 == n;
            case COLUMN -> (number - 1) % 3 + 1 == n;
            default -> false;
        };
    }

    public static boolean red(int number) {
        return number > 0 && RED[number];
    }

    /** Where a number is around the wheel, 0 to 36. */
    public static int pocketOf(int number) {
        for (int i = 0; i < WHEEL.length; i++) {
            if (WHEEL[i] == number) {
                return i;
            }
        }
        throw new IllegalArgumentException("no pocket " + number);
    }
}
