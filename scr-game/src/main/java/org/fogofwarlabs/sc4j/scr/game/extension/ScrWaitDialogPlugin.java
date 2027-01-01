package org.fogofwarlabs.sc4j.scr.game.extension;

import org.fogofwarlabs.sc4j.engine.lockstep.ConnectionState;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/**
 * A game plugin that changes the waiting-for-players dialog of its network game: the lines of the awaited players and the controls that a mod adds.
 * <p>
 * Several extensions: the first line in extension order is shown, and a press reaches the plugins in extension order until one consumes it.
 */
public interface ScrWaitDialogPlugin extends ScrGamePlugin {
    /**
     * Finds the line the waiting-for-players dialog shows for an awaited player instead of the native line, the player's name. The client
     * calls the method for every shown line while the dialog is open, on the plugins in extension order until one returns a text.
     *
     * @param name            the player's name
     * @param connectionState the state of the connection to the player
     * @param target          the text language of the client
     * @return the line, or {@code null} for the player's name
     */
    default @Nullable String findWaitingPlayerText(@NotNull String name, @NotNull ConnectionState connectionState, @NotNull Locale target) {
        return null;
    }

    /**
     * Called when the local player presses a control of the waiting-for-players dialog ({@code timeout}) other than its Drop Players button, for
     * example a button a mod adds to the dialog through its resources. The plugins see a press in extension order until one consumes it.
     *
     * @param control   the control ID
     * @param requester the network actions of the local player
     * @return {@code true} if the plugin consumed the press, which then reaches no later plugin, {@code false} otherwise
     */
    default boolean onWaitDialogPress(int control, @NotNull ScrNetworkRequester requester) {
        return false;
    }
}
