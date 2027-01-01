package org.fogofwarlabs.sc4j.scr.game.extension;

import org.fogofwarlabs.sc4j.scr.game.presentation.*;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.region.LocalInterfaceState;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.region.LocalKeyStates;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.region.LocalView;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The local client of one game as the extensions of the mod read it ({@link Game#getLocalClient()}): what the local machine shows and what the
 * local player does, and the requests the plugins make for the local player. The client and the live session supply the values; none of them is
 * simulation state, and they differ between the machines of a network game.
 * <ul>
 *     <li>Scope: the one game. A replay and a game without a client have a local client too: without a submitter or a requester the getter returns
 *     {@code null}, and the local input holds the values of a game that nobody shows.</li>
 *     <li>Lifetime: that of the game. A plugin reads the submitter, the requesters and the zoom each time it uses them, because the session and the
 *     client supply them after the plugins are created.</li>
 *     <li>Thread: the thread that runs and draws the game.</li>
 * </ul>
 */
public interface ScrLocalClient {
    /**
     * @return the game whose local client this is
     */
    @NotNull Game getGame();

    /**
     * @return the displayed message lines, which EUD maps can read
     */
    @NotNull MessageLines getMessageLines();

    /**
     * @return the {@code stat_txt} strings shown instead of those of the game's table
     */
    @NotNull StatTextOverrides getStatTextOverrides();

    /**
     * @return the local command card state a game plugin sets: the plugin button states and the requested button set
     */
    @NotNull ScrButtonStates getButtonStates();

    /**
     * @return the local key states, a local input that EUD maps can read
     */
    @NotNull LocalKeyStates getLocalKeyStates();

    /**
     * @return the local interface state (mouse buttons and chat mode) that the EUD emulation serves
     */
    @NotNull LocalInterfaceState getLocalInterface();

    /**
     * @return the local view (screen and mouse position) that the EUD emulation serves, a local input of the interface
     */
    @NotNull LocalView getLocalView();

    /**
     * @return the game screen of the local machine as the client last drew it, a local input of the interface
     */
    @NotNull LocalDisplay getLocalDisplay();

    /**
     * @return the local interface's selection the simulation reports to, or a {@link HeadlessLocalSelection} without a local interface
     */
    @NotNull LocalSelection getLocalSelection();

    /**
     * Returns the submitter of the local player's mod commands, which a live session supplies when it starts unless the local player observes.
     *
     * @return the submitter, or {@code null} in a replay, while observing and before the session starts
     */
    @Nullable ScrModCommandSubmitter getModCommandSubmitter();

    /**
     * Returns the requester of the local player's menu pause and resume, which a live session supplies when it starts.
     *
     * @return the requester, or {@code null} in a replay and before the session starts
     */
    @Nullable ScrPauseRequester getPauseRequester();

    /**
     * Returns the requester of saved games of a replay played back, which the client supplies while it plays the replay back.
     *
     * @return the requester, or {@code null} in a live game and without a client
     */
    @Nullable ScrSaveRequester getSaveRequester();

    /**
     * Returns the zoom of the game view, which the client supplies while it shows the game, live or replayed.
     *
     * @return the zoom, or {@code null} while no client shows the game
     */
    @Nullable ScrCameraZoom getCameraZoom();
}
