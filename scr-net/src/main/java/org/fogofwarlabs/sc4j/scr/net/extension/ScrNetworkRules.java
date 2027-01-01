package org.fogofwarlabs.sc4j.scr.net.extension;

import org.fogofwarlabs.sc4j.engine.lockstep.WaitingTimes;
import org.fogofwarlabs.sc4j.engine.net.lobby.FolderLobbyMaps;
import org.fogofwarlabs.sc4j.engine.session.SessionRules;
import org.fogofwarlabs.sc4j.scr.net.room.ScrNetworkGameFactory;
import org.jetbrains.annotations.NotNull;

/**
 * Holds the rules of a network whose games run in the engine's room lobby and network game: the rules of the sessions, the waiting times of
 * the games and the longest map a joiner receives.
 */
public final class ScrNetworkRules {
    private final @NotNull SessionRules sessionRules;
    private final @NotNull WaitingTimes waitingTimes;
    private final long maximumMapLength;

    /**
     * Creates a {@link ScrNetworkRules} instance with the times of the native waiting dialog ({@link ScrNetworkGameFactory#WAITING_TIMES}) and
     * the longest map {@link FolderLobbyMaps#DEFAULT_MAXIMUM_MAP_LENGTH}.
     *
     * @param sessionRules the rules of the games' sessions
     */
    public ScrNetworkRules(@NotNull SessionRules sessionRules) {
        this(sessionRules, ScrNetworkGameFactory.WAITING_TIMES, FolderLobbyMaps.DEFAULT_MAXIMUM_MAP_LENGTH);
    }

    /**
     * Creates a {@link ScrNetworkRules} instance.
     *
     * @param sessionRules     the rules of the games' sessions
     * @param waitingTimes     the times after which an awaited participant is overdue, may be dropped by a person and is dropped by itself, per connection state
     * @param maximumMapLength the longest map a joiner of a room receives, in bytes
     */
    public ScrNetworkRules(@NotNull SessionRules sessionRules, @NotNull WaitingTimes waitingTimes, long maximumMapLength) {
        this.sessionRules     = sessionRules;
        this.waitingTimes     = waitingTimes;
        this.maximumMapLength = maximumMapLength;
    }

    /**
     * @return the rules of the games' sessions
     */
    public @NotNull SessionRules getSessionRules() {
        return this.sessionRules;
    }

    /**
     * @return the times after which an awaited participant is overdue, may be dropped by a person and is dropped by itself, per connection state
     */
    public @NotNull WaitingTimes getWaitingTimes() {
        return this.waitingTimes;
    }

    /**
     * @return the longest map a joiner of a room receives, in bytes
     */
    public long getMaximumMapLength() {
        return this.maximumMapLength;
    }
}
