package io.github.efkrdnz.blockphone.client.handheld;

/** Position in the panel's logical pixels. Independent of the arm's distance and projection. */
final class HandPointer {
    static final int WIDTH = 90;
    static final int HEIGHT = 150;
    private double x = WIDTH / 2.0;
    private double y = HEIGHT / 2.0;
    private boolean landscape;
    private double wheel;
    private int buttons;
    private float previous;
    private float amount;

    void orient(boolean side) {
        if (landscape != side) {
            double oldX = x;
            x = side ? y : WIDTH - y;
            y = side ? WIDTH - oldX : oldX;
            landscape = side;
            move(0, 0);
        }
    }

    void move(double dx, double dy) {
        if (!Double.isFinite(dx) || !Double.isFinite(dy)) return;
        x = Math.clamp(x + dx, 0.5, width() - 0.5);
        y = Math.clamp(y + dy, 0.5, height() - 0.5);
    }

    static final float SKY_RADIUS = 5F;

    /** Constrain the same position used for input and the rendered dot to the rounded glass. */
    void constrainToGlass() {
        double cx = Math.clamp(x, SKY_RADIUS, width() - SKY_RADIUS);
        double cy = Math.clamp(y, SKY_RADIUS, height() - SKY_RADIUS);
        double dx = x - cx, dy = y - cy;
        double limit = SKY_RADIUS - 0.5;
        if (dx * dx + dy * dy > limit * limit) {
            double scale = limit / Math.sqrt(dx * dx + dy * dy);
            x = cx + dx * scale;
            y = cy + dy * scale;
        }
    }

    double x() { return x; }
    double y() { return y; }
    int width() { return landscape ? HEIGHT : WIDTH; }
    int height() { return landscape ? WIDTH : HEIGHT; }
    float modelX() { return (float) (landscape ? WIDTH - y : x); }
    float modelY() { return (float) (landscape ? x : y); }

    /** Convert the live picture's rectangle to window GUI pixels, including its own status bar. */
    static int project(double coordinate, int extent, int origin, int size) {
        return origin + Math.clamp((int) (coordinate * size / extent), 0, size - 1);
    }

    /** Only key-driven views need discrete steps. Scrollable screens receive fractional deltas. */
    int steps(double delta) {
        if (wheel * delta < 0) wheel = 0;
        wheel += delta;
        int steps = (int) wheel;
        wheel -= steps;
        return Math.clamp(steps, -8, 8);
    }

    void take(int button) {
        buttons |= 1 << button;
    }

    boolean release(int button) {
        int bit = 1 << button;
        boolean ours = (buttons & bit) != 0;
        buttons &= ~bit;
        return ours;
    }

    void cancel() {
        buttons = 0;
        clearWheel();
    }

    void clearWheel() {
        wheel = 0;
    }

    void tick(boolean held) {
        previous = amount;
        amount = Math.clamp(amount + (held ? 0.25F : -0.25F), 0F, 1F);
    }

    float approach(float delta) {
        float t = previous + (amount - previous) * Math.clamp(delta, 0F, 1F);
        return t * t * (3 - 2 * t);
    }
}
