package io.github.efkrdnz.spytech.client;

/** A screen where the player fights off an attack on their phone. */
public interface FirewallFight {
    /** Whether this is a real fight (false for practice). */
    boolean live();

    /** The server ended the fight on its own: the hacker gave up, or time ran out. */
    void serverEnded(boolean won, String reason);
}
