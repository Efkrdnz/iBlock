package io.github.efkrdnz.blockphone.client.games;

import java.util.Random;

public final class PebbleCheck {
    public static void main(String[] args) {
        PebbleWorld world = new PebbleWorld();
        int start = world.pixel(0, 0);
        if (!world.edit(0, 0, 0) || start == world.pixel(0, 0)) {
            throw new AssertionError("Breaking should reveal the next surface");
        }
        int cleared = world.pixel(0, 0);
        if (!world.edit(0, 0, 6) || cleared == world.pixel(0, 0)) {
            throw new AssertionError("Placing a bloom should change the visible face");
        }
        if (!world.edit(0, 0, 0) || cleared != world.pixel(0, 0)) {
            throw new AssertionError("Breaking the new block should restore the prior view");
        }
        world.look(0, Math.PI);
        if (world.edit(0, 0, 4) || world.edit(0, 0, 0)) {
            throw new AssertionError("Cannot edit the open sky");
        }
        // Longer strides exercise world boundaries and collisions at all camera angles.
        Random random = new Random(22);
        for (int i = 0; i < 100_000; i++) {
            world.move(random.nextDouble() - .5, random.nextDouble() - .5, random.nextDouble() - .5);
            world.look(random.nextDouble() - .5, random.nextDouble() - .5);
            if (world.pixel(0, 0) >>> 24 != 0) throw new AssertionError("Expected RGB");
            world.edit(random.nextDouble() - .5, random.nextDouble() - .5, random.nextInt(8));
        }
    }
}
