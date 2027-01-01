package org.fogofwarlabs.sc4j.scr.game.session;

import org.fogofwarlabs.sc4j.engine.lockstep.LockstepPeer;
import org.fogofwarlabs.sc4j.engine.lockstep.LockstepTransport;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Drops the players of a network game's turn stream ({@link LockstepTransport}) that do not take part as a player must: those that stall and
 * those whose turn holds another number of turn markers than one. A live game tells its transport the players with such turns when the
 * transport offers it ({@link LiveGame#attachNetwork}), and keeps the result of a drop in the game context.
 */
public interface PlayerDropTransport {
    /**
     * Drops players after a turn step, together with those that do not respond. The players that respond decide
     * ({@link DisconnectResult#decide}): with fewer of them than of the others the local player is disconnected from the others instead.
     *
     * @param peers the players of the step whose turns were faulty, each peer the network player ID
     */
    void dropFaultyPlayers(@NotNull List<@NotNull LockstepPeer> peers);

    /**
     * Takes the result of the last drop, also of one the waiting-for-players dialog made.
     *
     * @return the result, or {@code null} if no drop since the previous call has one
     */
    @Nullable DisconnectResult takeDisconnectResult();
}
