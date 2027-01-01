package org.fogofwarlabs.sc4j.scr.game.production;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.action.ActionRequest;
import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.action.PlayerActions;
import org.fogofwarlabs.sc4j.engine.content.economy.ResourceCost;
import org.fogofwarlabs.sc4j.engine.content.economy.TypeAmounts;
import org.fogofwarlabs.sc4j.engine.content.type.CapacityKind;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.order.OrderTarget;
import org.fogofwarlabs.sc4j.engine.production.*;
import org.fogofwarlabs.sc4j.engine.rules.requirement.RequirementAction;
import org.fogofwarlabs.sc4j.engine.rules.requirement.RequirementSystem;
import org.fogofwarlabs.sc4j.scr.content.*;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayCommandIds;
import org.fogofwarlabs.sc4j.scr.data.type.ScrUnitTypeView;
import org.fogofwarlabs.sc4j.scr.game.order.ScrOrderSystem;
import org.fogofwarlabs.sc4j.scr.game.player.Player;
import org.fogofwarlabs.sc4j.scr.game.replay.ScrCommandType;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitLifecycle;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitStatusFlags;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitTypeTraitsUtils;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Serves the SC:R production as the engine {@link ProductionSystem}: the five unit type slots of a producer's build queue, read from its current
 * queue index ({@link Unit#getBuildQueueIndex()}, wrapping at {@link Unit#BUILD_QUEUE_SLOTS}), where {@link ScrUnits#NATIVE_NONE} marks an empty
 * slot, each read as an entry aimed at nothing ({@link #getQueueEntries}); the queue push of the computer players and abilities
 * ({@link UnitProduction#pushBuildQueue}), which tests and spends the cost, and the entry cancellation ({@link UnitLifecycle#cancelBuildQueueEntry}).
 * The system holds no state and contributes nothing to the state hash.
 * <p>
 * The native routines announce the queue events, with the slots counted from the current entry: the push an added entry
 * ({@link QueueEntryAddedEvent}), the cancellation the cancelled entry after its refund ({@link QueueEntryClearedEvent},
 * {@link ClearCause#CANCELLED}) and then each moved entry ({@link QueueEntryMovedEvent}), and the training the current entry once its unit is made
 * ({@link ClearCause#PRODUCED}) and the made unit after the entry left the queue ({@link UnitProducedEvent}). A made unit that cannot be placed is
 * cancelled and its entry announced as {@link ScrClearCauses#PLACEMENT_FAILED}.
 * <p>
 * The checks are the native tests without their side effects: the production requirements ({@link ScrRequirementSystem#checkBuild}), whether the
 * type is a queue type, the free queue slot, the minerals and gas of the owner and, for an entry that would start at once, the supply
 * ({@link SupplyCheck}). The front entry has started once its unit exists ({@link Unit#getCurrentBuildUnit()}). Every unit has the native queue of
 * {@link Unit#BUILD_QUEUE_SLOTS} entries. The queues advance in the unit phase of the SC:R frame sequence, so this system is not a tick phase of
 * the game.
 * <p>
 * The native Train, Unit Morph, Building Morph and Cancel Train commands reach this system through the player actions with their request, which
 * the request forms tell apart by the command's type byte ({@link ScrCommandType#findId}): a request of one of them gets the form of the command
 * for the unit ({@link #enqueue}, {@link #cancelTraining}), with the instruction limit of the current frame; its preview runs the tests of the
 * form without their side effects, so it gets the verdict of the execution. The recorded slot of a Cancel Train command names its entry, where
 * {@code 254} names the last occupied one. Cancel Build and Cancel Morph are cancellations of the construction system
 * ({@link ConstructionSystem#cancelConstruction(ActionRequest, org.fogofwarlabs.sc4j.engine.entity.Unit)}). A request without native command
 * gets the checks and the queue push without the order of a command. The queue keeps the order of its entries
 * ({@link ProductionSystem#moveQueueEntry}).
 */
public final class ScrProductionSystem implements ProductionSystem {
    /**
     * The slot of the Cancel Train command that names the last occupied entry of the queue.
     */
    private static final int LAST_OCCUPIED_SLOT = 254;
    /**
     * The mask of the unsigned WORD slot of the Cancel Train command.
     */
    private static final int WORD_MASK = 0xFFFF;
    /**
     * The largest remaining build time of a unit, a WORD.
     */
    private static final int WORD_MAXIMUM = 0xFFFF;

    /**
     * Checks whether Cancel Train leaves the queue of a base type alone: the Zerg types whose queue holds their morph.
     */
    private static boolean isMorphQueue(int baseType) {
        return switch (baseType) {
            case ScrUnitIds.ZERG_LARVA, ScrUnitIds.ZERG_MUTALISK, ScrUnitIds.ZERG_HYDRALISK, ScrUnitIds.ZERG_HATCHERY, ScrUnitIds.ZERG_LAIR,
                 ScrUnitIds.ZERG_SPIRE, ScrUnitIds.ZERG_CREEP_COLONY -> true;
            default -> false;
        };
    }

    /**
     * Returns the SC:R production system of an engine game.
     *
     * @param game the engine game of the SC:R definition
     * @return the production system
     * @throws IllegalStateException if the game's production system is not the SC:R one
     */
    static @NotNull ScrProductionSystem of(org.fogofwarlabs.sc4j.engine.game.@NotNull Game game) {
        if (!(game.getSystem(ProductionSystem.KEY) instanceof ScrProductionSystem production)) {
            throw Exceptions.newIllegalStateException("The game has no SC:R production system.");
        }

        return production;
    }


    private @Nullable Game game;

    /**
     * Creates a {@link ScrProductionSystem} instance; it serves the SC:R game it finds when it is attached.
     */
    public ScrProductionSystem() {
        this.game = null;
    }

    /**
     * Resolves what this system uses from the game. Called once, after every system exists.
     *
     * @param game the game
     */
    @Override
    public void attach(org.fogofwarlabs.sc4j.engine.game.@NotNull Game game) {
        this.game = game.getSystem(Game.SYSTEM_KEY);
    }

    /**
     * Returns how many entries a producer's queue holds at most.
     *
     * @param producer the producing unit
     * @return the queue capacity, {@code 0} for a unit that trains nothing
     */
    @Override
    public int getQueueCapacity(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit producer) {
        return Unit.BUILD_QUEUE_SLOTS;
    }

    /**
     * Returns the length of a producer's queue.
     *
     * @param producer the producing unit
     * @return the number of entries in the producer's queue
     * @throws IllegalArgumentException if the producer is not an SC:R unit
     */
    @Override
    public int getQueueLength(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit producer) {
        Unit unit = Unit.of(producer);
        int first = unit.getBuildQueueIndex();
        int length = 0;

        if (first >= Unit.BUILD_QUEUE_SLOTS) {
            return 0;
        }

        while (length < Unit.BUILD_QUEUE_SLOTS && unit.getBuildQueueUnitType((first + length) % Unit.BUILD_QUEUE_SLOTS) != ScrUnits.NATIVE_NONE) {
            length++;
        }

        return length;
    }

    /**
     * Returns the entries of a producer's queue, front to back. The list is a new read-only list; its entries are valid until the producer's
     * queue changes.
     *
     * @param producer the producing unit
     * @return the entries, empty if the queue is
     * @throws IllegalArgumentException if the producer is not an SC:R unit
     */
    @Override
    public @NotNull List<@NotNull QueueEntry> getQueueEntries(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit producer) {
        Unit unit = Unit.of(producer);
        int length = this.getQueueLength(unit);
        List<QueueEntry> queued = new ArrayList<>(length);

        for (int slot = 0; slot < length; slot++) {
            queued.add(new ScrQueueEntry(this, unit, slot));
        }

        return Collections.unmodifiableList(queued);
    }

    /**
     * Checks whether the front entry of a producer's queue has started.
     *
     * @param producer the producing unit
     * @return {@code true} if the front entry has started, {@code false} otherwise or for an empty queue
     * @throws IllegalArgumentException if the producer is not an SC:R unit
     */
    @Override
    public boolean isQueueStarted(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit producer) {
        return this.getQueueLength(producer) > 0 && Unit.of(producer).getCurrentBuildUnit() != null;
    }

    /**
     * Returns the ticks the front entry of a producer's queue still needs.
     *
     * @param producer the producing unit
     * @return the remaining ticks, {@code 0} if the front entry has not started or the queue is empty
     * @throws IllegalArgumentException if the producer is not an SC:R unit
     */
    @Override
    public int getQueueRemainingTime(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit producer) {
        Unit built = this.isQueueStarted(producer) ? Unit.of(producer).getCurrentBuildUnit() : null;

        return built != null ? built.getRemainingBuildTime() : 0;
    }

    /**
     * Sets the ticks the started front entry of a producer's queue still needs. Changes nothing for a producer whose front entry has not started.
     * <p>
     * The ticks are the native remaining build time of the unit in training.
     *
     * @param producer the producing unit
     * @param time     the remaining ticks, {@code 0} to {@code 65535}
     * @throws IllegalArgumentException if the ticks are negative or above {@code 65535}, or the producer is not an SC:R unit
     */
    @Override
    public void setQueueRemainingTime(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit producer, int time) {
        if (time < 0 || time > WORD_MAXIMUM) {
            throw Exceptions.newIllegalArgumentException("Invalid remaining time of a queue entry: {0}", time);
        }

        Unit built = this.isQueueStarted(producer) ? Unit.of(producer).getCurrentBuildUnit() : null;

        if (built != null) {
            built.setRemainingBuildTime(time);
        }
    }

    /**
     * Returns the total ticks of the front entry of a producer's queue.
     *
     * @param producer the producing unit
     * @return the ticks of the front entry, {@code 0} for an empty queue
     * @throws IllegalArgumentException if the producer is not an SC:R unit
     * @throws IllegalStateException    if the system is not attached
     * @throws NullPointerException     if the world was built without game data
     */
    @Override
    public int getQueueTotalTime(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit producer) {
        if (this.getQueueLength(producer) == 0) {
            return 0;
        }

        Unit unit = Unit.of(producer);

        return this.requireGame().requireGameData().getUnitTypes().getBuildTime(unit.getBuildQueueUnitType(unit.getBuildQueueIndex()));
    }

    /**
     * Checks whether the front entry of a producer's queue waits for its owner's capacity before it starts.
     *
     * @param producer the producing unit
     * @return {@code true} if the front entry waits for capacity, {@code false} otherwise
     * @throws IllegalArgumentException if the producer is not an SC:R unit
     * @throws IllegalStateException    if the system is not attached
     */
    @Override
    public boolean isWaitingForCapacity(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit producer) {
        if (this.getQueueLength(producer) == 0 || this.isQueueStarted(producer)) {
            return false;
        }

        Unit unit = Unit.of(producer);

        return this.requireGame().getSupplyCheck().check(unit.getBuildQueueUnitType(unit.getBuildQueueIndex()), unit.getOwnerIndex()) !=
               SupplyCheck.PASSED;
    }

    /**
     * Returns what training a unit type costs.
     *
     * @param type the unit type
     * @return the cost
     * @throws IllegalStateException if the system is not attached
     * @throws NullPointerException  if the world was built without game data
     */
    @Override
    public @NotNull ResourceCost getCost(@NotNull UnitType type) {
        ScrUnitTypeView units = this.requireGame().requireGameData().getUnitTypes();
        int unitType = this.toUnitType(type);

        return new ResourceCost.Builder().add(ScrResources.MINERALS, units.getMineralCost(unitType))
                                         .add(ScrResources.GAS, units.getGasCost(unitType))
                                         .build();
    }

    /**
     * Returns the capacity of each kind a trained unit of a type uses.
     *
     * @param type the unit type
     * @return the capacity amounts, of the kinds the type uses any of
     * @throws IllegalStateException if the system is not attached
     * @throws NullPointerException  if the world was built without game data
     */
    @Override
    public @NotNull TypeAmounts<CapacityKind> getCapacityCost(@NotNull UnitType type) {
        int supply = this.requireGame().getSupplyCheck().getRequiredSupply(this.toUnitType(type));

        return supply != 0 ? TypeAmounts.of(ScrCapacityKinds.SUPPLY, supply) : TypeAmounts.empty();
    }


    /**
     * Checks whether a producer offers the training of a unit type, now or once its requirement is met: it has an owner, its type lists the type
     * ({@link PlayerActions#getTrainingOffers}) and the requirement system's result for {@link RequirementAction#BUILD_UNIT} can be met. Every
     * unit has a queue.
     *
     * @param producer the producing unit
     * @param type     the unit type to make
     * @return {@code true} if the producer offers the type, {@code false} otherwise
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public boolean isOffered(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit producer, @NotNull UnitType type) {
        org.fogofwarlabs.sc4j.engine.player.Player owner = producer.findOwner();

        if (owner == null || this.getQueueCapacity(producer) <= 0) {
            return false;
        }

        org.fogofwarlabs.sc4j.engine.game.Game engineGame = this.requireGame().getEngineGame();

        return engineGame.getPlayerActions().getTrainingOffers(producer).contains(type) &&
               engineGame.getSystem(RequirementSystem.KEY).check(RequirementAction.BUILD_UNIT, type, owner, producer).isAttainable();
    }

    /**
     * Checks whether a producer may queue a unit type for its owner, by the rules {@link #enqueue} applies.
     *
     * @param producer the producing unit
     * @param type     the unit type to make
     * @return {@link ActionVerdict#ALLOWED} if the entry would be accepted, else why not
     * @throws IllegalArgumentException if the producer is not an SC:R unit
     * @throws IllegalStateException    if the system is not attached
     * @throws NullPointerException     if the world was built without game data
     */
    @Override
    public @NotNull ActionVerdict checkTraining(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit producer, @NotNull UnitType type) {
        return this.checkEntry(Unit.of(producer), this.toUnitType(type));
    }

    /**
     * Checks whether an accepted entry of a unit type would wait for its owner's capacity when it comes to the front.
     *
     * @param producer the producing unit
     * @param type     the unit type to make
     * @return {@link ActionVerdict#ALLOWED} if the entry would not wait, else the verdict of the capacity it would wait for
     * @throws IllegalArgumentException if the producer is not an SC:R unit
     * @throws IllegalStateException    if the system is not attached
     */
    @Override
    public @NotNull ActionVerdict checkWaiting(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit producer, @NotNull UnitType type) {
        return this.checkSupply(Unit.of(producer), this.toUnitType(type));
    }

    /**
     * Adds an entry that makes a unit type at the end of a producer's queue for the request of an action after checking it
     * ({@link #checkTraining}); its cost is spent at once. The player actions ({@link PlayerActions#train}) have checked that the request's
     * player owns the producer. A preview request ({@link ActionRequest#isPreview()}) is only checked and changes nothing.
     * <p>
     * The native queue keeps no target: a target that names a point, a unit or an operand is refused with {@link ActionVerdict#UNSUPPORTED}.
     * A request of the native Train, Unit Morph or Building Morph command is checked by the rules of the command; an executing one pushes the
     * type ({@link UnitProduction#pushBuildQueue}) and gives the producer the order of the command, and a refused push shows the text of its
     * failed cost test. The cost of a Building Morph is spent when the morph starts ({@link UnitConstruction#startZergBuildingMorph}). A request
     * without native command is checked ({@link #checkTraining}), and an executing one pushes the type.
     *
     * @param request  the request of the action: the issuing player, the command that carries it and whether it is a preview
     * @param producer the producing unit
     * @param type     the unit type to make
     * @param target   what the entry is aimed at, {@link OrderTarget#NONE} for nothing
     * @return {@link ActionVerdict#ALLOWED} if the entry was added (or would be, for a preview), else why not, and nothing changed
     * @throws IllegalArgumentException      if the producer is not an SC:R unit
     * @throws IllegalStateException         if the system is not attached
     * @throws NullPointerException          if the world was built without game data
     * @throws UnsupportedOperationException if no frame runs for an executing morph command
     */
    @Override
    public @NotNull ActionVerdict enqueue(@NotNull ActionRequest request, org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit producer,
                                          @NotNull UnitType type, @NotNull OrderTarget target) {
        if (!target.isNone() || target.findOperand() != null) {
            return ActionVerdict.UNSUPPORTED;
        }

        return switch (ScrCommandType.findId(request)) {
            case ReplayCommandIds.TRAIN -> this.train(request, Unit.of(producer), this.toUnitType(type));
            case ReplayCommandIds.UNIT_MORPH -> this.morph(request, Unit.of(producer), this.toUnitType(type));
            case ReplayCommandIds.BUILDING_MORPH -> this.morphBuilding(request, Unit.of(producer), this.toUnitType(type));
            default -> this.enqueueEntry(request, Unit.of(producer), this.toUnitType(type));
        };
    }

    /**
     * Cancels an entry of a producer's queue for the request of an action ({@link PlayerActions#cancelTraining}), which has checked that the
     * request's player owns the producer; the later entries move up. A preview request ({@link ActionRequest#isPreview()}) is only checked and
     * changes nothing.
     * <p>
     * A request of the native Cancel Train command is checked by the rules of the command; an entry whose slot is outside the queue or empty
     * cancels nothing. Cancel Build and Cancel Morph go to the construction system
     * ({@link ConstructionSystem#cancelConstruction(ActionRequest, org.fogofwarlabs.sc4j.engine.entity.Unit)}) with the entry's producer. A
     * request without native command answers a preview by whether the entry's slot is below the queue length ({@link #getQueueLength}) and
     * cancels the entry of an executing request if its slot holds one.
     *
     * @param request the request of the action: the issuing player, the command that carries it and whether it is a preview
     * @param entry   the entry, read from this system
     * @return {@link ActionVerdict#ALLOWED} if the entry was cancelled (or would be), {@link ActionVerdict#INVALID_TARGET} for an entry that is not in the queue, else why not
     * @throws IllegalArgumentException      if the base type of a Cancel Train unit is no unit type
     * @throws IllegalStateException         if the system is not attached
     * @throws UnsupportedOperationException if no frame runs for an executing request
     */
    @Override
    public @NotNull ActionVerdict cancelTraining(@NotNull ActionRequest request, @NotNull QueueEntry entry) {
        if (!(entry instanceof ScrQueueEntry own) || !own.isOf(this)) {
            return ActionVerdict.INVALID_TARGET;
        }

        Unit producer = own.getProducer();
        int slot = own.getSlot();

        return switch (ScrCommandType.findId(request)) {
            case ReplayCommandIds.CANCEL_TRAIN -> this.cancelEntry(request, producer, slot);
            case ReplayCommandIds.CANCEL_BUILD,
                 ReplayCommandIds.CANCEL_MORPH -> this.requireGame().getEngineGame().getSystem(ConstructionSystem.KEY).cancelConstruction(request, producer);
            default -> this.cancelEntryWithoutCommand(request, producer, slot);
        };
    }


    /**
     * Returns the unit type of one queue entry.
     *
     * @param producer the producing unit
     * @param slot     the queue slot, below the queue length
     * @return the unit type
     * @throws IndexOutOfBoundsException if the slot is not below the queue length
     * @throws IllegalStateException     if the system is not attached
     */
    @NotNull UnitType getQueuedType(@NotNull Unit producer, int slot) {
        int length = this.getQueueLength(producer);

        if (slot < 0 || slot >= length) {
            throw Exceptions.newIndexOutOfBoundsException("No build queue entry {0}; the queue holds {1}.", slot, length);
        }

        int unitType = producer.getBuildQueueUnitType((producer.getBuildQueueIndex() + slot) % Unit.BUILD_QUEUE_SLOTS);
        int index = unitType >= ScrAddedUnitTypes.FIRST_ID ? ScrAddedUnitTypes.toContentIndex(unitType) : unitType;

        return this.requireGame().getEngineGame().getContent().getDefinition().getTypes(UnitType.KIND).get(index);
    }

    /**
     * Creates the entry of a producer's queue that the slot of the native Cancel Train command names: the unsigned WORD slot, where {@code 254}
     * names the last occupied entry. The entry may name an empty slot or one outside the queue, which the cancellation refuses
     * ({@link #cancelTraining}).
     *
     * @param producer    the producing unit
     * @param commandSlot the recorded slot of the command
     * @return the entry the slot names
     */
    @NotNull QueueEntry createCommandEntry(@NotNull Unit producer, int commandSlot) {
        int slot = commandSlot & WORD_MASK;

        if (slot == LAST_OCCUPIED_SLOT) {
            // The last occupied circular slot, searched from the last entry down.
            slot = Unit.BUILD_QUEUE_SLOTS - 1;

            while (slot >= 0 && producer.getBuildQueueUnitType((producer.getBuildQueueIndex() + slot) % Unit.BUILD_QUEUE_SLOTS) == ScrUnitIds.NONE) {
                slot--;
            }
        }

        return new ScrQueueEntry(this, producer, slot);
    }


    /**
     * Queues a unit type in the form of the native Train command ({@link #enqueue}); a preview only checks.
     */
    private @NotNull ActionVerdict train(@NotNull ActionRequest request, @NotNull Unit producer, int unitType) {
        if (request.isPreview()) {
            return this.checkEntry(producer, unitType);
        }

        ActionVerdict verdict = this.checkTrainingRules(producer, unitType);

        if (verdict.isAllowed()) {
            verdict = this.pushEntry(producer, unitType);
        }

        if (verdict.isAllowed()) {
            ScrOrderSystem.setSecondaryOrder(producer, ScrOrderIds.TRAIN);
        }

        return verdict;
    }

    /**
     * Queues a unit type in the form of the native Unit Morph command ({@link #enqueue}); a preview only checks.
     */
    private @NotNull ActionVerdict morph(@NotNull ActionRequest request, @NotNull Unit producer, int unitType) {
        Game game = this.requireGame();
        int owner = producer.getOwnerIndex();
        int producerType = game.getBaseType(producer);
        int requirement;

        if (producerType == ScrUnitIds.ZERG_HYDRALISK && game.getBaseType(unitType) == ScrUnitIds.ZERG_LURKER) {
            requirement = game.getRequirements().checkTechnologyUse(producer, ScrTechIds.LURKER_ASPECT, owner);
        } else if (producerType == ScrUnitIds.ZERG_LARVA || producerType == ScrUnitIds.ZERG_MUTALISK) {
            requirement = game.getRequirements().checkBuild(producer, unitType, owner);
        } else {
            return ActionVerdict.UNSUPPORTED;
        }

        if (requirement != 0) {
            return ActionVerdict.ofRequirement(ScrRequirementResult.of(requirement));
        }

        if (producer.getPrimaryOrder() == ScrOrderIds.ZERG_UNIT_MORPH) {
            return ActionVerdict.BUSY;
        }

        if (request.isPreview()) {
            return this.checkQueueEntry(producer, unitType);
        }

        ActionVerdict verdict = this.pushEntry(producer, unitType);

        if (verdict.isAllowed()) {
            game.getOrders().issueUntargeted(producer, ScrOrderIds.ZERG_UNIT_MORPH, game.requireFrame().getInstructionLimit());
        }

        return verdict;
    }

    /**
     * Queues a building type in the form of the native Building Morph command ({@link #enqueue}); a preview only checks.
     */
    private @NotNull ActionVerdict morphBuilding(@NotNull ActionRequest request, @NotNull Unit building, int unitType) {
        Game game = this.requireGame();
        boolean nativeType = unitType >= ScrUnitIds.ZERG_INFESTED_COMMAND_CENTER && unitType <= ScrUnitIds.SPECIAL_CEREBRATE_DAGGOTH;

        if (!nativeType && !game.getUnitProduction().isAddedBuildingMorphType(unitType)) {
            return ActionVerdict.UNSUPPORTED;
        }

        if (building.getUnitId() < ScrUnitIds.ZERG_INFESTED_COMMAND_CENTER || building.getUnitId() > ScrUnitIds.SPECIAL_CEREBRATE_DAGGOTH) {
            return ActionVerdict.UNSUPPORTED;
        }

        int requirement = game.getRequirements().checkBuild(building, unitType, building.getOwnerIndex());

        if (requirement != 0) {
            return ActionVerdict.ofRequirement(ScrRequirementResult.of(requirement));
        }

        if (request.isPreview()) {
            return this.checkQueueEntry(building, unitType);
        }

        ActionVerdict verdict = this.pushEntry(building, unitType);

        if (verdict.isAllowed() && building.getPrimaryOrder() != ScrOrderIds.ZERG_BUILDING_MORPH) {
            game.getOrders().issueUntargeted(building, ScrOrderIds.ZERG_BUILDING_MORPH, game.requireFrame().getInstructionLimit());
        }

        return verdict;
    }

    /**
     * Queues a unit type for a request without native command ({@link #enqueue}): checks the entry and pushes an accepted one of an executing
     * request; a preview only checks.
     */
    private @NotNull ActionVerdict enqueueEntry(@NotNull ActionRequest request, @NotNull Unit unit, int unitType) {
        ActionVerdict verdict = this.checkEntry(unit, unitType);

        return verdict.isAllowed() && !request.isPreview() ? this.pushEntry(unit, unitType) : verdict;
    }

    /**
     * Cancels a queue entry in the form of the native Cancel Train command ({@link #cancelTraining}); a preview only checks.
     */
    private @NotNull ActionVerdict cancelEntry(@NotNull ActionRequest request, @NotNull Unit unit, int slot) {
        if ((unit.getStatus() & UnitStatusFlags.COMPLETED) == 0) {
            return ActionVerdict.NOT_COMPLETE;
        }

        Game game = this.requireGame();

        if (isMorphQueue(ScrUnitIds.requireValidOrAdded(game.getBaseType(unit)))) {
            return ActionVerdict.UNSUPPORTED;
        }

        // The native cancellation leaves the queue alone for an entry outside it or an empty one.
        if (slot < 0 || slot >= Unit.BUILD_QUEUE_SLOTS ||
            unit.getBuildQueueUnitType((unit.getBuildQueueIndex() + slot) % Unit.BUILD_QUEUE_SLOTS) == ScrUnitIds.NONE) {
            return ActionVerdict.INVALID_TARGET;
        }

        if (request.isPreview()) {
            return ActionVerdict.ALLOWED;
        }

        game.getUnitLifecycle().cancelBuildQueueEntry(unit, slot, game.requireFrame().getInstructionLimit());

        return ActionVerdict.ALLOWED;
    }

    /**
     * Cancels a queue entry for a request without native command ({@link #cancelTraining}): a preview is answered by whether the slot is below
     * the queue length; an executing request cancels the entry if the slot holds one.
     */
    private @NotNull ActionVerdict cancelEntryWithoutCommand(@NotNull ActionRequest request, @NotNull Unit unit, int slot) {
        if (request.isPreview()) {
            return slot >= 0 && slot < this.getQueueLength(unit) ? ActionVerdict.ALLOWED : ActionVerdict.INVALID_TARGET;
        }

        if (slot < 0 || slot >= Unit.BUILD_QUEUE_SLOTS ||
            unit.getBuildQueueUnitType((unit.getBuildQueueIndex() + slot) % Unit.BUILD_QUEUE_SLOTS) == ScrUnits.NATIVE_NONE) {
            return ActionVerdict.INVALID_TARGET;
        }

        Game game = this.requireGame();

        game.getUnitLifecycle().cancelBuildQueueEntry(unit, slot, game.requireFrame().getInstructionLimit());

        return ActionVerdict.ALLOWED;
    }

    /**
     * Checks whether a producer may queue a type now: the rules of the type ({@link #checkTrainingRules}), then the queue entry
     * ({@link #checkQueueEntry}).
     */
    private @NotNull ActionVerdict checkEntry(@NotNull Unit unit, int unitType) {
        ActionVerdict verdict = this.checkTrainingRules(unit, unitType);

        return verdict.isAllowed() ? this.checkQueueEntry(unit, unitType) : verdict;
    }

    /**
     * Checks the rules of a type for a producer before its queue: the production requirements of the producer's owner and whether the type is a
     * queue type.
     */
    private @NotNull ActionVerdict checkTrainingRules(@NotNull Unit unit, int unitType) {
        Game game = this.requireGame();
        int requirement = game.getRequirements().checkBuild(unit, unitType, unit.getOwnerIndex());

        if (requirement != 0) {
            return ActionVerdict.ofRequirement(ScrRequirementResult.of(requirement));
        }

        boolean queueType = UnitTypeTraitsUtils.isQueueUnitType(game.requireGameData().getUnitTypes(), unitType);

        return queueType ? ActionVerdict.ALLOWED : ActionVerdict.UNSUPPORTED;
    }

    /**
     * Checks whether a producer's queue takes a type: a free slot, the minerals and gas of the owner and, for an entry that would start at once,
     * the supply.
     */
    private @NotNull ActionVerdict checkQueueEntry(@NotNull Unit unit, int unitType) {
        Game game = this.requireGame();
        int length = this.getQueueLength(unit);

        if (length == Unit.BUILD_QUEUE_SLOTS) {
            return ActionVerdict.QUEUE_FULL;
        }

        ScrUnitTypeView units = game.requireGameData().getUnitTypes();
        Player player = game.getPlayerTable().getPlayer(unit.getOwnerIndex());

        if (player != null && player.getMinerals() < units.getMineralCost(unitType)) {
            return ActionVerdict.ofMissingResource(ScrResources.MINERALS);
        }

        if (player != null && player.getGas() < units.getGasCost(unitType)) {
            return ActionVerdict.ofMissingResource(ScrResources.GAS);
        }

        return length == 0 ? this.checkSupply(unit, unitType) : ActionVerdict.ALLOWED;
    }

    /**
     * Checks whether the owner of a producer has the supply of a type.
     */
    private @NotNull ActionVerdict checkSupply(@NotNull Unit unit, int unitType) {
        int result = this.requireGame().getSupplyCheck().check(unitType, unit.getOwnerIndex());

        return result == SupplyCheck.PASSED ? ActionVerdict.ALLOWED : ActionVerdict.ofMissingCapacity(ScrCapacityKinds.SUPPLY);
    }

    /**
     * Pushes a type into a producer's queue ({@link UnitProduction#pushBuildQueue}), which tests and spends the cost; a refused push gives the
     * verdict of the queue's check, or else the missing supply.
     */
    private @NotNull ActionVerdict pushEntry(@NotNull Unit unit, int unitType) {
        if (this.requireGame().getUnitProduction().pushBuildQueue(unit, unitType) >= 0) {
            return ActionVerdict.ALLOWED;
        }

        ActionVerdict verdict = this.checkQueueEntry(unit, unitType);

        return verdict.isAllowed() ? ActionVerdict.ofMissingCapacity(ScrCapacityKinds.SUPPLY) : verdict;
    }

    /**
     * Returns the SC:R unit type id of a unit type: its content index for a native type, the added type id for an added one.
     *
     * @param type the unit type
     * @return the SC:R unit type id
     */
    private int toUnitType(@NotNull UnitType type) {
        return UnitTypeIdUtils.toUnitTypeId(this.requireGame().getEngineGame().getContent().getDefinition(), type);
    }

    private @NotNull Game requireGame() {
        Game attached = this.game;

        if (attached == null) {
            throw Exceptions.newIllegalStateException("The SC:R production system is not attached.");
        }

        return attached;
    }
}
