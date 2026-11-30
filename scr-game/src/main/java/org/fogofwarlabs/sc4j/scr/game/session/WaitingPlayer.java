package org.fogofwarlabs.sc4j.scr.game.session;

import org.jetbrains.annotations.NotNull;

/**
 * Names a player the waiting-for-players dialog shows: the player's name and the state of the connection to the player.
 */
public final class WaitingPlayer {
    private final @NotNull String name;
    private final @NotNull WaitingLink link;

    /**
     * Creates a {@link WaitingPlayer} instance.
     *
     * @param name the player's name
     * @param link the state of the connection to the player
     */
    public WaitingPlayer(@NotNull String name, @NotNull WaitingLink link) {
        this.name = name;
        this.link = link;
    }

    /**
     * @return the player's name
     */
    public @NotNull String getName() {
        return this.name;
    }

    /**
     * @return the state of the connection to the player
     */
    public @NotNull WaitingLink getLink() {
        return this.link;
    }
}
