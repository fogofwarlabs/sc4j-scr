package org.fogofwarlabs.sc4j.scr.game.session;

import org.jetbrains.annotations.NotNull;

/**
 * Is a network transport whose waiting dialog counts down with a {@link WaitCountdown}: the started game gives it the values of its local
 * interface to count in ({@link LiveGame#startSession}).
 */
public interface WaitDialogTransport {
    /**
     * Sets the values the waiting dialog counts in from its next opening on.
     *
     * @param values the values
     */
    void setWaitDialogValues(@NotNull WaitDialogValues values);
}
