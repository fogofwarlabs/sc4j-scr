package org.fogofwarlabs.sc4j.scr.game.session;

import org.fogofwarlabs.sc4j.engine.lockstep.LockstepPeer;
import org.fogofwarlabs.sc4j.engine.lockstep.LockstepTransport;
import org.jetbrains.annotations.NotNull;

/**
 * The waiting side of a network game's turn stream beyond the engine's waiting state ({@link LockstepTransport#getWaitingPeers()}): the state
 * of the connection to each awaited participant, the rule of the waiting dialog's countdown and its count. A live game reads it from its
 * transport when the transport offers it ({@link LiveGame#attachNetwork}).
 */
public interface WaitingTransport {
    /**
     * @param peer a participant, the peer its network id
     * @return the state of the connection to the participant, {@link WaitingLink#CONNECTED} for a network that cannot tell
     */
    @NotNull WaitingLink getWaitingLink(@NotNull LockstepPeer peer);

    /**
     * Sets the rule of the waiting dialog's countdown; the transport starts with the native rule ({@link NativeWaitRule}).
     *
     * @param rule the rule
     */
    void setWaitRule(@NotNull WaitRule rule);

    /**
     * @return the seconds the waiting dialog shows by the transport's countdown rule, {@code 0} once the overdue participants may be dropped, {@link WaitCountdown#CLOSED} while no dialog shows
     */
    int getWaitCountdown();
}
