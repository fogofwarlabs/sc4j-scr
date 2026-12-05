package org.fogofwarlabs.sc4j.scr.game.presentation;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.scr.game.ability.TransportCargo;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrModCommandSubmitter;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrNetworkRequester;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrPauseRequester;
import org.fogofwarlabs.sc4j.scr.game.replay.ReplaySession;
import org.fogofwarlabs.sc4j.scr.game.session.OutgoingTurnBuffer;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.region.LocalInterfaceState;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.region.LocalKeyStates;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.region.LocalView;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;

/**
 * Connects one game to the local interface: the presentation events the simulation raises for the client (under-attack alerts, command errors,
 * notifications, message lines, display refreshes; the sounds are the game's {@link UnitSounds}) and the local inputs it reads (key states,
 * interface state, view, the local selection and cursor modes, the outgoing turn buffer and turn limits of the session), the mod command submitter
 * and the pause requester of a live session's local player, and the network requester of a live network game's local player.
 * <p>
 * None of this is simulation state; the state hash does not cover it.
 */
public final class InterfaceLink {
    /**
     * The value of the turn limits while no session supplied them.
     */
    private static final int UNSUPPLIED = -1;
    /**
     * The status panel cache entry of the first cargo slot.
     */
    private static final int FIRST_CARGO_CACHE_ENTRY = 1;

    private final @NotNull AttackAlertEvents attackAlertEvents;
    private final @NotNull CommandErrorEvents commandErrorEvents;
    private final @NotNull NotificationEvents notificationEvents;
    private final @NotNull MessageLines messageLines;

    private final @NotNull StatTextOverrides statTextOverrides;
    private final @NotNull ScrButtonStates buttonStates;

    private final @NotNull LocalKeyStates localKeyStates;
    private final @NotNull LocalInterfaceState localInterface;
    private final @NotNull LocalView localView;
    private final @NotNull LocalDisplay localDisplay;
    private @NotNull LocalSelection localSelection;
    private @NotNull LocalInterfaceMode localInterfaceMode;

    /**
     * The local outgoing command buffer, or {@code null} when no session supplies it.
     */
    private @Nullable OutgoingTurnBuffer outgoingTurn;
    /**
     * The turns in transit of the session, or {@link #UNSUPPLIED}.
     */
    private int latencyTurns;
    /**
     * The maximum turn bytes of the session, or {@link #UNSUPPLIED}.
     */
    private int maximumTurnBytes;

    /**
     * The mod command submitter of the live session's local player, or {@code null} when no session supplies it.
     */
    private @Nullable ScrModCommandSubmitter modCommandSubmitter;
    /**
     * The pause requester of the live session's local player, or {@code null} when no session supplies it.
     */
    private @Nullable ScrPauseRequester pauseRequester;
    /**
     * The network requester of the live network game's local player, or {@code null} when no client supplies it.
     */
    private @Nullable ScrNetworkRequester networkRequester;
    /**
     * The listener of the local interface's display panels, or {@code null} when no client shows them.
     */
    private @Nullable DisplayRefreshListener displayRefreshListener;

    /**
     * Creates an {@link InterfaceLink} instance without a local interface or session.
     */
    public InterfaceLink() {
        this.attackAlertEvents  = new AttackAlertEvents();
        this.commandErrorEvents = new CommandErrorEvents();
        this.notificationEvents = new NotificationEvents();
        this.messageLines       = new MessageLines();

        this.statTextOverrides = new StatTextOverrides();
        this.buttonStates      = new ScrButtonStates();

        this.localKeyStates     = new LocalKeyStates();
        this.localInterface     = new LocalInterfaceState();
        this.localView          = new LocalView();
        this.localDisplay       = new LocalDisplay();
        this.localSelection     = new HeadlessLocalSelection();
        this.localInterfaceMode = LocalInterfaceMode.NONE;

        this.outgoingTurn     = null;
        this.latencyTurns     = UNSUPPLIED;
        this.maximumTurnBytes = UNSUPPLIED;

        this.modCommandSubmitter    = null;
        this.pauseRequester         = null;
        this.networkRequester       = null;
        this.displayRefreshListener = null;
    }

    /**
     * @return the current frame's under-attack alert calls, excluded from simulation checksums
     */
    public @NotNull AttackAlertEvents getAttackAlertEvents() {
        return this.attackAlertEvents;
    }

    /**
     * Returns the command error messages raised by the commands and the frame of the current game-loop iteration. They are presentation only and
     * cleared when the next iteration starts ({@link ReplaySession#prepare}).
     *
     * @return the command error messages of the current iteration
     */
    public @NotNull CommandErrorEvents getCommandErrorEvents() {
        return this.commandErrorEvents;
    }

    /**
     * Returns the unit notifications raised during the current game-loop iteration. They are presentation only and cleared when the next iteration
     * starts ({@link ReplaySession#prepare}).
     *
     * @return the unit notifications of the current iteration
     */
    public @NotNull NotificationEvents getNotificationEvents() {
        return this.notificationEvents;
    }

    /**
     * @return the displayed message lines, which EUD-mode maps can read
     */
    public @NotNull MessageLines getMessageLines() {
        return this.messageLines;
    }

    /**
     * @return the {@code stat_txt} strings shown instead of those of the game's table
     */
    public @NotNull StatTextOverrides getStatTextOverrides() {
        return this.statTextOverrides;
    }

    /**
     * @return the local command card state a game plugin sets: the plugin button states and the requested button set
     */
    public @NotNull ScrButtonStates getButtonStates() {
        return this.buttonStates;
    }

    /**
     * @return the local key states, a local input that EUD-mode maps can read
     */
    public @NotNull LocalKeyStates getLocalKeyStates() {
        return this.localKeyStates;
    }

    /**
     * @return the local interface state (mouse buttons and chat mode) that the EUD emulation serves
     */
    public @NotNull LocalInterfaceState getLocalInterface() {
        return this.localInterface;
    }

    /**
     * @return the local view (screen and mouse position) that the EUD emulation serves, a local input of the interface
     */
    public @NotNull LocalView getLocalView() {
        return this.localView;
    }

    /**
     * @return the game screen of the local machine as the client last drew it, a local input of the interface
     */
    public @NotNull LocalDisplay getLocalDisplay() {
        return this.localDisplay;
    }

    /**
     * @return the local interface's selection the simulation reports to; without a local interface a {@link HeadlessLocalSelection} holding {@link LocalSelection#CAPACITY} slots
     */
    public @NotNull LocalSelection getLocalSelection() {
        return this.localSelection;
    }

    /**
     * @return the local interface's cursor modes the simulation ends; without a local interface {@link LocalInterfaceMode#NONE}
     */
    public @NotNull LocalInterfaceMode getLocalInterfaceMode() {
        return this.localInterfaceMode;
    }

    /**
     * @return the local outgoing turn buffer
     * @throws UnsupportedOperationException if neither a live session nor replay playback supplied it
     */
    public @NotNull OutgoingTurnBuffer getOutgoingTurn() {
        if (this.outgoingTurn == null) {
            throw Exceptions.newUnsupportedOperationException("EUD addresses 0x00654880 and 0x00654AA0 are the local outgoing turn buffer and " +
                                                              "its length, which no session supplied.");
        }

        return this.outgoingTurn;
    }

    /**
     * @return the turns in transit of the session
     * @throws UnsupportedOperationException if no session supplied the turn limits
     */
    public int getLatencyTurns() {
        if (this.latencyTurns < 0) {
            throw Exceptions.newUnsupportedOperationException("EUD address 0x0057F090 is the session's turns in transit, which no session supplied.");
        }

        return this.latencyTurns;
    }

    /**
     * @return the maximum bytes of one outgoing turn of the session
     * @throws UnsupportedOperationException if no session supplied the turn limits
     */
    public int getMaximumTurnBytes() {
        if (this.maximumTurnBytes < 0) {
            throw Exceptions.newUnsupportedOperationException("EUD address 0x0057F0D8 is the session's maximum turn bytes, " +
                                                              "which no session supplied.");
        }

        return this.maximumTurnBytes;
    }

    /**
     * Returns the submitter of the local player's mod commands, which a live session supplies when it starts unless the local player observes.
     *
     * @return the submitter, or {@code null} in a replay, while observing and before the session starts
     */
    public @Nullable ScrModCommandSubmitter getModCommandSubmitter() {
        return this.modCommandSubmitter;
    }

    /**
     * Returns the requester of the local player's menu pause and resume, which a live session supplies when it starts.
     *
     * @return the requester, or {@code null} in a replay and before the session starts
     */
    public @Nullable ScrPauseRequester getPauseRequester() {
        return this.pauseRequester;
    }

    /**
     * Returns the requester of the waiting dialog's network actions of the local player, which the client supplies when a network game starts.
     *
     * @return the requester, or {@code null} in a single-player game, in a replay and before the game starts
     */
    public @Nullable ScrNetworkRequester getNetworkRequester() {
        return this.networkRequester;
    }

    /**
     * Sets the local interface's selection that the simulation reports to (live play only; a replay records the resulting commands).
     *
     * @param localSelection the local selection, or {@code null} for a new {@link HeadlessLocalSelection}
     */
    public void setLocalSelection(@Nullable LocalSelection localSelection) {
        this.localSelection = localSelection != null ? localSelection : new HeadlessLocalSelection();
    }

    /**
     * Sets the local interface's cursor modes that the simulation ends (live play and replay viewing).
     *
     * @param localInterfaceMode the cursor modes, or {@code null} for {@link LocalInterfaceMode#NONE}
     */
    public void setLocalInterfaceMode(@Nullable LocalInterfaceMode localInterfaceMode) {
        this.localInterfaceMode = localInterfaceMode != null ? localInterfaceMode : LocalInterfaceMode.NONE;
    }

    /**
     * Sets the local outgoing turn buffer, which the live session or replay playback owns.
     *
     * @param outgoingTurn the buffer, or {@code null} when not available
     */
    public void setOutgoingTurn(@Nullable OutgoingTurnBuffer outgoingTurn) {
        this.outgoingTurn = outgoingTurn;
    }

    /**
     * Sets the turn limits of the local session: the turns in transit and the maximum bytes of one turn.
     *
     * @param latencyTurns     the turns in transit
     * @param maximumTurnBytes the maximum turn bytes
     */
    public void setSessionTurnLimits(int latencyTurns, int maximumTurnBytes) {
        this.latencyTurns     = latencyTurns;
        this.maximumTurnBytes = maximumTurnBytes;
    }

    /**
     * Sets the submitter of the local player's mod commands, which the live session owns.
     *
     * @param modCommandSubmitter the submitter, or {@code null} when the local player submits none
     */
    public void setModCommandSubmitter(@Nullable ScrModCommandSubmitter modCommandSubmitter) {
        this.modCommandSubmitter = modCommandSubmitter;
    }

    /**
     * Sets the requester of the local player's menu pause and resume, which the live session owns.
     *
     * @param pauseRequester the requester, or {@code null} when the local player requests none
     */
    public void setPauseRequester(@Nullable ScrPauseRequester pauseRequester) {
        this.pauseRequester = pauseRequester;
    }

    /**
     * Sets the requester of the waiting dialog's network actions of the local player, which the client owns.
     *
     * @param networkRequester the requester, or {@code null} outside a live network game
     */
    public void setNetworkRequester(@Nullable ScrNetworkRequester networkRequester) {
        this.networkRequester = networkRequester;
    }

    /**
     * Sets the listener of the local interface's display panels, which the client that shows them owns.
     *
     * @param displayRefreshListener the listener, or {@code null} when no client shows the panels
     */
    public void setDisplayRefreshListener(@Nullable DisplayRefreshListener displayRefreshListener) {
        this.displayRefreshListener = displayRefreshListener;
    }


    /**
     * Removes a unit the lifecycle retires, hides or gives away from the local selection ({@link LocalSelection#removeUnit}); when that leaves the
     * local selection without a unit, the cursor modes end ({@link LocalInterfaceMode#leaveModes}). Nothing is sent.
     *
     * @param unit the unit
     */
    public void deselectUnit(@NotNull Unit unit) {
        if (this.localSelection.getSelectedPoolIndex(0) == LocalSelection.EMPTY_SLOT) {
            return;
        }

        this.localSelection.removeUnit(unit);

        if (this.localSelection.getSelectedPoolIndex(0) == LocalSelection.EMPTY_SLOT) {
            this.localInterfaceMode.leaveModes();
        }
    }

    /**
     * Requests fresh display panels of the local interface at the game's start ({@link DisplayRefreshListener#onDisplayStart}); without a
     * listener nothing happens.
     *
     * @param panelOffset the columns the viewport reaches right of the classic console
     * @param localPlayer the local player
     * @param speedIndex  the index of the game speed
     * @throws IOException                   if a resource of the panels cannot be read
     * @throws UnsupportedOperationException if the listener refuses the start
     */
    public void requestDisplayStart(int panelOffset, int localPlayer, int speedIndex) throws IOException {
        DisplayRefreshListener listener = this.displayRefreshListener;

        if (listener != null) {
            listener.onDisplayStart(panelOffset, localPlayer, speedIndex);
        }
    }

    /**
     * Requests a refresh of the local interface's display state ({@link DisplayRefreshListener#onDisplayRefresh}); without a listener nothing
     * happens.
     *
     * @throws UnsupportedOperationException if the listener refuses the refresh
     */
    public void requestDisplayRefresh() {
        DisplayRefreshListener listener = this.displayRefreshListener;

        if (listener != null) {
            listener.onDisplayRefresh();
        }
    }

    /**
     * Requests the end of the local interface's host display frame of a game loop ({@link DisplayRefreshListener#onDisplayFrame}); without a
     * listener nothing happens.
     *
     * @param frame       the game's current frame
     * @param totalFrames the recorded frame count of the replay
     * @param framePeriod the frame duration of the recorded speed
     * @throws UnsupportedOperationException if the listener refuses the frame
     */
    public void requestDisplayFrame(int frame, int totalFrames, int framePeriod) {
        DisplayRefreshListener listener = this.displayRefreshListener;

        if (listener != null) {
            listener.onDisplayFrame(frame, totalFrames, framePeriod);
        }
    }

    /**
     * Publishes the raw hit points of every cargo slot to the status panel cache, using {@code 0} for a slot without a live unit.
     *
     * @param transport the cargo of this game's transports
     * @param unit      the displayed transport
     */
    public void cacheCargoHitPoints(@NotNull TransportCargo transport, @NotNull Unit unit) {
        for (int slot = 0; slot < Unit.LOADED_UNIT_SLOTS; slot++) {
            Unit carried = transport.getLoadedUnit(unit, slot);

            this.localInterface.setStatusPanelCacheEntry(FIRST_CARGO_CACHE_ENTRY + slot, carried == null ? 0 : carried.getHitPoints());
        }
    }
}
