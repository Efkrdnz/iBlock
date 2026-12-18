package io.github.efkrdnz.blockphone.client.games;

import java.util.Random;

/** Tiny creative island. All coordinates, including the camera, are local to the toy. */
final class PebbleWorld {
    static final int[] COLORS = {0, 0x91ce51, 0xeeb06f, 0xa2a9c5, 0xe75a46, 0x36b77b, 0xff97b1, 0xffdf97};
    static final String[] NAMES = {"", "Grass", "Oak", "Rock", "Tile", "Leaf", "Bloom", "Sand"};
    private static final int SIZE = 32, HEIGHT = 20;
    private final byte[][][] blocks = new byte[SIZE][HEIGHT][SIZE];
    private double x = 14.5, y = 9.5, z = 3.5;
    private double yaw = .14, pitch = -.39;
    private double sinY, cosY, sinP, cosP;
    private int hitX, hitY, hitZ, sideX, sideY, sideZ;
    private double distance;

    PebbleWorld() {
        look(0, 0);
        Random random = new Random(330);
        for (int i = 0; i < SIZE; i++) {
            for (int k = 0; k < SIZE; k++) {
                double radius = Math.hypot(i - 16, k - 16) + random.nextDouble() * 1.4;
                int height = radius < 10 ? 3 : radius < 12 ? 2 : radius < 14 ? 1 : 0;
                for (int j = 0; j < height; j++) {
                    blocks[i][j][k] = (byte) (height < 3 ? 7 : j == 2 ? 1 : 3);
                }
            }
        }
        // A little cabin with a hollow interior, open door and stepped tile roof.
        for (int i = 16; i <= 22; i++) {
            for (int k = 15; k <= 21; k++) {
                for (int j = 3; j < 6; j++) {
                    if ((i == 16 || i == 22 || k == 15 || k == 21)
                            && !(i == 19 && k == 15 && j < 5)
                            && !(j == 4 && (k == 18 || i == 17 || i == 21))) blocks[i][j][k] = 2;
                }
                for (int j = 6; j < 9 - Math.abs(i - 19); j++) blocks[i][j][k] = 2;
            }
        }
        for (int i = 15; i <= 23; i++) {
            for (int k = 14; k <= 22; k++) blocks[i][9 - Math.abs(i - 19)][k] = 4;
        }
        for (int k = 10; k < 15; k++) blocks[19][2][k] = 7;
        tree(11, 14, 6);
        tree(12, 22, 5);
        tree(22, 11, 5);
        tree(9, 19, 5);
        blocks[14][3][11] = blocks[14][3][12] = blocks[14][4][12] = 3;
    }

    private void tree(int i, int k, int leaves) {
        for (int j = 3; j <= 6; j++) blocks[i][j][k] = 2;
        for (int a = -2; a <= 2; a++) {
            for (int b = -2; b <= 2; b++) {
                for (int h = -1; h <= 1; h++) {
                    if (a*a + b*b + 3*h*h <= 6) blocks[i+a][7+h][k+b] = (byte) leaves;
                }
            }
        }
    }

    void look(double turn, double tilt) {
        yaw += turn;
        pitch = Math.clamp(pitch + tilt, -1.54, 1.54);
        sinY = Math.sin(yaw);
        cosY = Math.cos(yaw);
        sinP = Math.sin(pitch);
        cosP = Math.cos(pitch);
    }

    // Slide along walls. Split longer strides to keep the camera out of solid cells.
    void move(double forward, double right, double up) {
        int steps = 1 + (int) (4 * (Math.abs(forward) + Math.abs(right) + Math.abs(up)));
        double dx = (forward * sinY + right * cosY) / steps;
        double dz = (forward * cosY - right * sinY) / steps;
        for (int i = 0; i < steps; i++) {
            if (clear(x + dx, y, z)) x += dx;
            if (clear(x, y, z + dz)) z += dz;
            if (clear(x, y + up / steps, z)) y += up / steps;
        }
    }

    private boolean clear(double a, double b, double c) {
        return a >= 0 && a < SIZE && c >= 0 && c < SIZE && b >= .5 && b < HEIGHT
                && blocks[(int) a][(int) b][(int) c] == 0;
    }

    boolean edit(double u, double v, int material) {
        if (trace(u, v) == 0 || distance * distance * (1 + u*u + v*v) > 256) return false;
        int a = hitX, b = hitY, c = hitZ;
        if (material != 0) {
            a += sideX;
            b += sideY;
            c += sideZ;
            if (!inside(a, b, c) || (a == (int)x && b == (int)y && c == (int)z)) return false;
        }
        blocks[a][b][c] = (byte) material;
        return true;
    }

    private static boolean inside(int a, int b, int c) {
        return a >= 0 && a < SIZE && b >= 0 && b < HEIGHT && c >= 0 && c < SIZE;
    }

    // Traverse voxel boundaries in increasing ray distance. Rendering and editing use
    // exactly the same perspective projection and first visible face.
    private int trace(double u, double v) {
        double horizontal = cosP - v * sinP;
        double dx = horizontal * sinY + u * cosY;
        double dy = sinP + v * cosP;
        double dz = horizontal * cosY - u * sinY;
        int a = (int)x, b = (int)y, c = (int)z;
        int sx = dx < 0 ? -1 : 1, sy = dy < 0 ? -1 : 1, sz = dz < 0 ? -1 : 1;
        double ix = Math.abs(1 / dx), iy = Math.abs(1 / dy), iz = Math.abs(1 / dz);
        double tx = (dx < 0 ? x-a : a+1-x) * ix;
        double ty = (dy < 0 ? y-b : b+1-y) * iy;
        double tz = (dz < 0 ? z-c : c+1-z) * iz;
        while (true) {
            sideX = sideY = sideZ = 0;
            if (tx <= ty && tx <= tz) {
                distance = tx;
                tx += ix;
                a += sx;
                sideX = -sx;
            } else if (ty <= tz) {
                distance = ty;
                ty += iy;
                b += sy;
                sideY = -sy;
            } else {
                distance = tz;
                tz += iz;
                c += sz;
                sideZ = -sz;
            }
            if (!inside(a, b, c)) return 0;
            if (blocks[a][b][c] != 0) {
                hitX = a;
                hitY = b;
                hitZ = c;
                return blocks[a][b][c];
            }
        }
    }

    int pixel(double u, double v) {
        int material = trace(u, v);
        double dy = sinP + v * cosP;
        if (material == 0) {
            double altitude = dy / Math.sqrt(1 + u*u + v*v);
            if (altitude < 0) return altitude < -.12 ? 0x39b7ca : 0x72dada;
            double east = (cosP - v * sinP) * sinY + u * cosY;
            if (Math.abs(east - .43) < .09 && Math.abs(dy - .33) < .09
                    && (cosP - v * sinP) * cosY - u * sinY > 0) return 0xfff9c6;
            return mix(0xffdeb2, 0x55b6f3, Math.min(1, altitude * 1.8));
        }
        int color = COLORS[material];
        if (material == 1 && sideY != 1) {
            color = y + distance * dy - hitY > .76 ? 0x78ba44 : 0xb97852;
        }
        double shade = sideY == 1 ? 0 : sideY == -1 ? .46 : sideX == 0 ? .14 : .3;
        if (sideY == 1 && hitY + 1 < HEIGHT && blocks[hitX][hitY+1][hitZ] == 0) {
            for (int j = hitY+2; j < HEIGHT; j++) {
                if (blocks[hitX][j][hitZ] != 0) {
                    shade += .22;
                    break;
                }
            }
        }
        shade += ((hitX * 17 + hitY * 13 + hitZ * 7) & 3) * .024;
        return mix(mix(color, 0x252046, shade), 0xffe6d8, Math.clamp((distance - 9) * .022, 0, .6));
    }

    private static int mix(int a, int b, double ratio) {
        int weight = (int) (ratio * 256);
        int rb = (a & 0xff00ff) * (256 - weight) + (b & 0xff00ff) * weight;
        int g = (a & 0xff00) * (256 - weight) + (b & 0xff00) * weight;
        return (rb >>> 8 & 0xff00ff) | (g >>> 8 & 0xff00);
    }
}
