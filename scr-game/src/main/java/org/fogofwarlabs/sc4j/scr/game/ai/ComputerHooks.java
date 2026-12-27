package org.fogofwarlabs.sc4j.scr.game.ai;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.production.ClearCause;
import org.fogofwarlabs.sc4j.engine.production.QueueEntryClearedEvent;
import org.fogofwarlabs.sc4j.scr.game.ability.TransportLoadedEvent;
import org.fogofwarlabs.sc4j.scr.game.movement.PickupRequestingEvent;
import org.fogofwarlabs.sc4j.scr.game.order.DisabledOrderReachedEvent;
import org.fogofwarlabs.sc4j.scr.game.order.OrderTimerElapsedEvent;
import org.fogofwarlabs.sc4j.scr.game.production.ScrClearCauses;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.state.ScrEvents;
import org.fogofwarlabs.sc4j.scr.game.unit.BuildingDestroyedEvent;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitAdoptedEvent;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitOwnerLeaveStartedEvent;
import org.fogofwarlabs.sc4j.scr.game.visibility.BurrowedTimerElapsedEvent;
import org.jetbrains.annotations.NotNull;

/**
 * Listens to the events the SC:R computer players react to and forwards each to the game's computer player systems; {@link ScrEvents}
 * registers it. The listener holds no state of its own.
 * <p>
 * The computer players' frame work is run by the computer player system ({@link ScrComputerPlayerSystem}), not by these listeners.
 */
public final class ComputerHooks {
    private final @NotNull Game game;

    /**
     * Creates a {@link ComputerHooks} instance for one game.
     *
     * @param game the SC:R game
     */
    public ComputerHooks(@NotNull Game game) {
        this.game = game;
    }

    /**
     * Called when a unit leaves its owner.
     * <p>
     * The computer players drop the unit from their records ({@link ComputerUnits#notifyRemoved}).
     *
     * @param event the event
     */
    public void onUnitOwnerLeaveStarted(@NotNull UnitOwnerLeaveStartedEvent event) {
        this.game.getComputerUnits().notifyRemoved(event.getUnit(), event.isDeath());
    }

    /**
     * Called when a unit has its new owner.
     * <p>
     * A computer owner takes the unit into its records ({@link ComputerUnits#notifyAdopted}).
     *
     * @param event the event
     */
    public void onUnitAdopted(@NotNull UnitAdoptedEvent event) {
        this.game.getComputerUnits().notifyAdopted(event.getUnit(), event.getInstructionLimit());
    }

    /**
     * Called when a building dies.
     * <p>
     * The computer players refresh their unit status, which clears every claimed-target mark.
     *
     * @param event the event
     */
    public void onBuildingDestroyed(@NotNull BuildingDestroyedEvent event) {
        ComputerPlayerPhase computer = this.game.getComputerPlayerPhase();

        if (computer != null) {
            computer.requestUnitStatusRefresh();
        }
    }

    /**
     * Called when a queue slot became empty.
     * <p>
     * When the unit of the entry was made ({@link ClearCause#PRODUCED}) or could not be placed ({@link ScrClearCauses#PLACEMENT_FAILED}), the
     * building record of a computer producer clears the request kind and town of the build queue slot, the queue index plus the slot without
     * wrapping ({@link ComputerPlayerPhase#notifyQueueSlotCleared}); other causes leave the record.
     *
     * @param event the event
     * @throws IllegalArgumentException if the producer is not an SC:R unit
     */
    public void onQueueEntryCleared(@NotNull QueueEntryClearedEvent event) {
        ClearCause cause = event.getCause();

        if (cause != ClearCause.PRODUCED && cause != ScrClearCauses.PLACEMENT_FAILED) {
            return;
        }

        Unit producer = Unit.of(event.getProducer());

        ComputerPlayerPhase.notifyQueueSlotCleared(producer, producer.getBuildQueueIndex() + event.getSlot());
    }

    /**
     * Called when a disabled or immobile unarmed unit runs its main order.
     * <p>
     * Computer units react to the exposed unit ({@link ComputerDefense#alertDisabled}).
     *
     * @param event the event
     */
    public void onDisabledOrderReached(@NotNull DisabledOrderReachedEvent event) {
        this.game.getComputerDefense().alertDisabled(event.getUnit());
    }

    /**
     * Called before the timed order of a unit runs.
     * <p>
     * Acid-spored units and the first Interceptor of the frame expose themselves to computer units
     * ({@link ComputerDefense#alertOnOrderTimer}).
     *
     * @param event the event
     */
    public void onOrderTimerElapsed(@NotNull OrderTimerElapsedEvent event) {
        this.game.getComputerDefense().alertOnOrderTimer(event.getUnit());
    }

    /**
     * Called when a unit is about to move to a point by itself; a pickup an earlier listener arranged stays.
     * <p>
     * The computer transport test ({@link ComputerCombat#requiresPickup}) arranges a pickup and marks it on the event.
     *
     * @param event the event
     */
    public void onPickupRequesting(@NotNull PickupRequestingEvent event) {
        if (event.isPickupRequired()) {
            return;
        }

        if (this.game.getComputerCombat().requiresPickup(event.getUnit(), event.getPositionX(), event.getPositionY())) {
            event.setPickupRequired(true);
        }
    }

    /**
     * Called when a unit is loaded into a transport.
     * <p>
     * A loaded SCV stops being the reserved worker of its computer town ({@link ComputerPlayerPhase#notifyLoaded}).
     *
     * @param event the event
     * @throws NullPointerException if the world was built without game data
     */
    public void onTransportLoaded(@NotNull TransportLoadedEvent event) {
        Unit unit = event.getUnit();

        ComputerPlayerPhase.notifyLoaded(unit, this.game.requireGameData().getBaseType(unit));
    }

    /**
     * Called when the order timer of a burrowed unit elapses.
     * <p>
     * A burrowed unit with a computer record casts a spell, or else picks a target.
     *
     * @param event the event
     * @throws UnsupportedOperationException if the computer-player phase is absent
     */
    public void onBurrowedTimerElapsed(@NotNull BurrowedTimerElapsedEvent event) {
        Unit unit = event.getUnit();
        int instructionLimit = event.getInstructionLimit();
        ComputerPlayerPhase phase = this.game.getComputerPlayerPhase();

        if (phase == null) {
            throw Exceptions.newUnsupportedOperationException("Burrowed computer units require the computer-player phase.");
        }

        if (!ComputerSpells.cast(phase, this.game, unit, false)) {
            this.game.getComputerCombat().acquireTarget(unit, 0, true, false, instructionLimit);
        }
    }
}
