package org.fogofwarlabs.sc4j.scr.client.control;

import org.fogofwarlabs.sc4j.base.exception.FailureTextUtils;
import org.fogofwarlabs.sc4j.engine.game.PlayerOutcome;
import org.fogofwarlabs.sc4j.engine.game.tick.StalledTickException;
import org.fogofwarlabs.sc4j.engine.session.SimulationEnd;
import org.fogofwarlabs.sc4j.scr.client.ClientSession;
import org.fogofwarlabs.sc4j.scr.client.SessionFailure;
import org.fogofwarlabs.sc4j.scr.game.ai.StalledComputerScriptException;
import org.fogofwarlabs.sc4j.scr.game.player.Player;
import org.fogofwarlabs.sc4j.scr.game.trigger.ScrTriggerContext;
import org.fogofwarlabs.sc4j.scr.game.trigger.StalledTriggerException;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.ClassicMemoryRefusal;
import org.jetbrains.annotations.NotNull;

/**
 * Creates the {@link SimulationEnd} instances of the SC:R games. Besides the reasons of {@link SimulationEnd} a game can end with
 * {@link #EUD_FAILURE_REASON} and {@link #UNSUPPORTED_REASON}.
 */
public final class ScrSimulationEndUtils {
    /**
     * The reason of a game that accessed an EUD address without native memory. StarCraft: Remastered also ends the game on this access.
     */
    public static final @NotNull String EUD_FAILURE_REASON = "eudFailure";
    /**
     * The reason of a game that stopped at a feature the simulation does not support.
     */
    public static final @NotNull String UNSUPPORTED_REASON = "unsupported";

    /**
     * The detail of an EUD failure with the unsigned classic address, and of a tick that was stopped in its triggers with the unsigned classic
     * address of the record of a trigger ({@link StalledTriggerException#getAddress()}).
     */
    public static final @NotNull String ADDRESS_DETAIL = "address";
    /**
     * The detail of an EUD failure with the number that the notice of the client shows.
     */
    public static final @NotNull String CODE_DETAIL = "code";
    /**
     * The detail of a tick that was stopped in the triggers or a computer script with the slot of their player.
     */
    public static final @NotNull String PLAYER_DETAIL = "player";
    /**
     * The detail of a failure with the step of the game that failed.
     */
    public static final @NotNull String BOUNDARY_DETAIL = "boundary";
    /**
     * The detail of a failure with its phase: {@link #LOAD_PHASE}, {@link #START_PHASE} or {@link #TICK_PHASE}.
     */
    public static final @NotNull String PHASE_DETAIL = "phase";

    /**
     * The phase of a game that could not be loaded.
     */
    public static final @NotNull String LOAD_PHASE = "load";
    /**
     * The phase of a loaded game that could not start.
     */
    public static final @NotNull String START_PHASE = "start";
    /**
     * The phase of a game that stopped in one of its ticks.
     */
    public static final @NotNull String TICK_PHASE = "tick";

    /**
     * Creates the end of a game that is decided for its local player. The outcome screen is {@link ScrTriggerContext#OUTCOME_DEFEAT_SCREEN} or
     * {@link ScrTriggerContext#OUTCOME_VICTORY_SCREEN}.
     *
     * @param session the session of the game
     * @param screen  the outcome screen of the local player, used if the player has no victory state
     * @return the created {@link SimulationEnd} instance
     */
    public static @NotNull SimulationEnd createOutcome(@NotNull ClientSession session, int screen) {
        Player player = session.getView().getPlayerTable().getPlayer(session.getLocalPlayer());
        PlayerOutcome outcome = player != null ? Player.toOutcome(player.getVictoryState()) : PlayerOutcome.PLAYING;

        if (outcome == PlayerOutcome.PLAYING) {
            outcome = screen == ScrTriggerContext.OUTCOME_VICTORY_SCREEN ? PlayerOutcome.VICTORY : PlayerOutcome.DEFEAT;
        }

        return SimulationEnd.ofOutcome(outcome);
    }

    /**
     * Creates the end of a game that accessed an EUD address without native memory.
     *
     * @param address the classic address without native memory
     * @return the created {@link SimulationEnd} instance
     */
    public static @NotNull SimulationEnd createEudFailure(int address) {
        return new SimulationEnd.Builder(EUD_FAILURE_REASON)
                .setMessage(ClassicMemoryRefusal.EUD_FAILURE.createMessage(address))
                .addDetail(ADDRESS_DETAIL, Integer.toUnsignedLong(address))
                .addDetail(CODE_DETAIL, Integer.toUnsignedLong(~address))
                .build();
    }

    /**
     * Creates the end of a game that could not be loaded.
     *
     * @param failure the exception of the load
     * @return the created {@link SimulationEnd} instance
     */
    public static @NotNull SimulationEnd createLoadFailure(@NotNull Throwable failure) {
        return createFailureBuilder(failure, LOAD_PHASE).build();
    }

    /**
     * Creates the end of a loaded game that a failure stopped. The reason is {@link SimulationEnd#STALLED_REASON} if the tick exceeded its time
     * limit.
     *
     * @param failure the failure of the session ({@link ClientSession#findFailure()})
     * @param phase   the phase of the failure, {@link #START_PHASE} or {@link #TICK_PHASE}
     * @return the created {@link SimulationEnd} instance
     */
    public static @NotNull SimulationEnd createFailure(@NotNull SessionFailure failure, @NotNull String phase) {
        return createFailureBuilder(failure.getException(), phase)
                .addDetail(BOUNDARY_DETAIL, failure.getBoundary())
                .build();
    }

    private static SimulationEnd.@NotNull Builder createFailureBuilder(@NotNull Throwable failure, @NotNull String phase) {
        SimulationEnd end = SimulationEnd.ofFailure(failure);
        StalledTickException stalled = StalledTickException.find(failure);
        SimulationEnd.Builder builder = stalled == null && isUnsupported(failure) ? new SimulationEnd.Builder(UNSUPPORTED_REASON) : end.toBuilder();

        if (stalled == null) {
            builder.setMessage(FailureTextUtils.describe(failure));
        }

        builder.addDetail(PHASE_DETAIL, phase);

        if (stalled instanceof StalledTriggerException trigger) {
            builder.addDetail(PLAYER_DETAIL, trigger.getPlayer())
                   .addDetail(ADDRESS_DETAIL, Integer.toUnsignedLong(trigger.getAddress()));
        } else if (stalled instanceof StalledComputerScriptException script) {
            builder.addDetail(PLAYER_DETAIL, script.getPlayer());
        }

        return builder;
    }

    private static boolean isUnsupported(@NotNull Throwable failure) {
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (cause instanceof UnsupportedOperationException) {
                return true;
            }
        }

        return false;
    }

    private ScrSimulationEndUtils() {
    }
}
