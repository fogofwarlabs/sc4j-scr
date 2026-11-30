package org.fogofwarlabs.sc4j.scr.game.session;

import org.fogofwarlabs.sc4j.scr.game.extension.ScrGamePlugin;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Decides the countdown of a network game's waiting-for-players dialog on the waiting side: whether the countdown holds at its count instead of
 * counting down. The rule changes only the local countdown and nothing in the turns, so the game stays the same on every peer and in its replay.
 * The network game's transport takes the rule of the game's plugins when the session starts ({@link ScrGamePlugin#findWaitRule()}), otherwise
 * it keeps the native rule ({@link NativeWaitRule}).
 */
public interface WaitRule {
    /**
     * Tells whether the countdown holds at its count, asked at every receive that waits for overdue players while the dialog shows. A held count
     * does not reach zero, so the dialog does not offer the drop of the awaited players; after a hold the next second counts down a full second
     * after the last held receive.
     *
     * @param links        the connection states of the awaited players and observers
     * @param waitedMillis the time since the last receive that took every turn, in milliseconds
     * @return {@code true} if the countdown holds, {@code false} if it counts down
     */
    boolean holdsCountdown(@NotNull List<@NotNull WaitingLink> links, long waitedMillis);
}
