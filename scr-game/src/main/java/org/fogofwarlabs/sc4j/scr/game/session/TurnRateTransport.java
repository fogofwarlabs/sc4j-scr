package org.fogofwarlabs.sc4j.scr.game.session;

import org.fogofwarlabs.sc4j.engine.lockstep.LockstepTransport;
import org.jetbrains.annotations.NotNull;

/**
 * Provides the turn rate side of a network game's turn stream ({@link LockstepTransport}): the native turn rate of the room and the
 * network. A live game reads it from its transport when the transport offers it ({@link LiveGame#attachNetwork}); a transport without it
 * names no turn rate ({@link TurnRate#UNSPECIFIED}).
 */
public interface TurnRateTransport {
    /**
     * @return the turn rate of the session: the rate the room chose and the network's defaults
     */
    @NotNull TurnRate getTurnRate();
}
