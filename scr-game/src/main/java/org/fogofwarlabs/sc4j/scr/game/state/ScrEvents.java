package org.fogofwarlabs.sc4j.scr.game.state;

import org.fogofwarlabs.sc4j.engine.collision.UnitBlockingEvent;
import org.fogofwarlabs.sc4j.engine.content.type.TechType;
import org.fogofwarlabs.sc4j.engine.content.type.UpgradeType;
import org.fogofwarlabs.sc4j.engine.event.EventBus;
import org.fogofwarlabs.sc4j.engine.event.EventChannel;
import org.fogofwarlabs.sc4j.engine.game.GameDefinition;
import org.fogofwarlabs.sc4j.engine.game.system.SystemContext;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.production.*;
import org.fogofwarlabs.sc4j.scr.content.ScrNativeIds;
import org.fogofwarlabs.sc4j.scr.data.type.constant.UnitTypeFlags;
import org.fogofwarlabs.sc4j.scr.game.ability.FlagDropHook;
import org.fogofwarlabs.sc4j.scr.game.ability.PsiProviderHook;
import org.fogofwarlabs.sc4j.scr.game.ability.TransportLoadedEvent;
import org.fogofwarlabs.sc4j.scr.game.ability.TransportSizingEvent;
import org.fogofwarlabs.sc4j.scr.game.ability.TransportUpgradeHook;
import org.fogofwarlabs.sc4j.scr.game.ai.ComputerHooks;
import org.fogofwarlabs.sc4j.scr.game.creep.CreepProviderHook;
import org.fogofwarlabs.sc4j.scr.game.creep.ExtractorCreepHook;
import org.fogofwarlabs.sc4j.scr.game.movement.LarvaAndGatheringBlockingHook;
import org.fogofwarlabs.sc4j.scr.game.movement.PickupRequestingEvent;
import org.fogofwarlabs.sc4j.scr.game.order.DisabledOrderReachedEvent;
import org.fogofwarlabs.sc4j.scr.game.order.OrderTimerElapsedEvent;
import org.fogofwarlabs.sc4j.scr.game.resource.GeyserRestoreHook;
import org.fogofwarlabs.sc4j.scr.game.unit.*;
import org.fogofwarlabs.sc4j.scr.game.unit.finder.PlacementExemptingEvent;
import org.fogofwarlabs.sc4j.scr.game.unit.finder.ProducerAirPlacementHook;
import org.fogofwarlabs.sc4j.scr.game.unit.finder.UnitCollisionRules;
import org.fogofwarlabs.sc4j.scr.game.visibility.BurrowedTimerElapsedEvent;
import org.fogofwarlabs.sc4j.scr.game.visibility.TrapCompletionHook;
import org.jetbrains.annotations.NotNull;

/**
 * Registers the SC:R event listeners and publishes the events the SC:R systems own. The SC:R systems run the generic places of the simulation
 * (movement destinations, order updates, production queues, the unit lifecycle) and publish the events there; they hold no branch for the SC:R
 * computer players or the psi providers.
 * <p>
 * {@link #register} adds the SC:R listeners, in native call order per event: the computer player listeners ({@link ComputerHooks}), the trap
 * cloaking of a completed trap ({@link TrapCompletionHook}), the Flag drop after an owner change ({@link FlagDropHook}), the psi provider removal
 * of a dying Pylon ({@link PsiProviderHook}), the Extractor creep removal and the geyser restore of a dying gas structure
 * ({@link ExtractorCreepHook}, {@link GeyserRestoreHook}), the creep provider removal of a dying Zerg building ({@link CreepProviderHook}), the
 * transport upgrade test ({@link TransportUpgradeHook}), the Larva and gathering branches of the movement blocking rule
 * ({@link LarvaAndGatheringBlockingHook}) and the producer branch of the placement blocking rule ({@link ProducerAirPlacementHook}); the
 * collision rules over the last two events are {@link #getCollisionRules}. A mod adds further listeners after them. An instance gets the
 * channels of the events once, when the SC:R game attaches.
 * <p>
 * Determinism contract: the listeners of an event run in registration order inside the frame, at the publishing point; with no listener a
 * post-event does nothing, a unit does not remain, the terrain counts as released, a transport pickup test answers {@code false}, a transport
 * capacity stays the space the type provides, two colliding units block each other and units on the same layer block a placement.
 */
public final class ScrEvents {
    /**
     * Registers the SC:R listeners on a game definition, in native call order per event.
     *
     * @param definition the open definition builder
     * @return the definition builder
     * @throws IllegalStateException if the definition is built
     */
    public static GameDefinition.@NotNull Builder register(GameDefinition.@NotNull Builder definition) {
        return definition.addEventListeners(ScrEvents::addListeners);
    }

    /**
     * Adds the SC:R listeners of a new game.
     */
    private static void addListeners(@NotNull SystemContext context, @NotNull EventBus events) {
        Game game = context.require(Game.SYSTEM_KEY);
        ComputerHooks computer = new ComputerHooks(game);
        TrapCompletionHook trapCompletion = new TrapCompletionHook(game);
        FlagDropHook flagDrop = new FlagDropHook(game);
        PsiProviderHook psiProvider = new PsiProviderHook(game);
        ExtractorCreepHook extractorCreep = new ExtractorCreepHook(game);
        GeyserRestoreHook geyserRestore = new GeyserRestoreHook(game);
        CreepProviderHook creepProvider = new CreepProviderHook(game);
        TransportUpgradeHook transportUpgrade = new TransportUpgradeHook(game);
        LarvaAndGatheringBlockingHook larvaAndGathering = new LarvaAndGatheringBlockingHook(game);
        ProducerAirPlacementHook producerAir = new ProducerAirPlacementHook(game);

        events.addListener(ScrUnitCompletedEvent.TYPE, trapCompletion::onUnitCompleted);
        events.addListener(UnitOwnerLeaveStartedEvent.TYPE, computer::onUnitOwnerLeaveStarted);
        events.addListener(UnitAdoptedEvent.TYPE, computer::onUnitAdopted);
        events.addListener(ScrUnitOwnerChangedEvent.TYPE, flagDrop::onUnitOwnerChanged);
        events.addListener(BuildingDestroyedEvent.TYPE, computer::onBuildingDestroyed);
        events.addListener(UnitDeathStartedEvent.TYPE, psiProvider::onUnitDeathStarted);
        events.addListener(UnitRemainingEvent.TYPE, extractorCreep::onUnitRemaining);
        events.addListener(UnitRemainingEvent.TYPE, geyserRestore::onUnitRemaining);
        events.addListener(TerrainReleasingEvent.TYPE, creepProvider::onTerrainReleasing);
        events.addListener(QueueEntryClearedEvent.TYPE, computer::onQueueEntryCleared);
        events.addListener(DisabledOrderReachedEvent.TYPE, computer::onDisabledOrderReached);
        events.addListener(OrderTimerElapsedEvent.TYPE, computer::onOrderTimerElapsed);
        events.addListener(PickupRequestingEvent.TYPE, computer::onPickupRequesting);
        events.addListener(TransportLoadedEvent.TYPE, computer::onTransportLoaded);
        events.addListener(BurrowedTimerElapsedEvent.TYPE, computer::onBurrowedTimerElapsed);
        events.addListener(TransportSizingEvent.TYPE, transportUpgrade::onTransportSizing);
        events.addListener(UnitBlockingEvent.TYPE, larvaAndGathering::onUnitBlocking);
        events.addListener(PlacementExemptingEvent.TYPE, producerAir::onPlacementExempting);
    }

    private final @NotNull Game game;

    private final @NotNull EventChannel<ScrUnitCompletedEvent> completed;
    private final @NotNull EventChannel<UnitOwnerLeaveStartedEvent> ownerLeaveStarted;
    private final @NotNull EventChannel<UnitAdoptedEvent> adopted;
    private final @NotNull EventChannel<ScrUnitOwnerChangedEvent> ownerChanged;
    private final @NotNull EventChannel<UnitDeathStartedEvent> deathStarted;
    private final @NotNull EventChannel<UnitRemainingEvent> remaining;
    private final @NotNull EventChannel<TerrainReleasingEvent> terrainReleasing;
    private final @NotNull EventChannel<BuildingDestroyedEvent> buildingDestroyed;

    private final @NotNull EventChannel<PickupRequestingEvent> pickupRequesting;
    private final @NotNull EventChannel<DisabledOrderReachedEvent> disabledOrderReached;
    private final @NotNull EventChannel<OrderTimerElapsedEvent> orderTimerElapsed;

    private final @NotNull EventChannel<QueueEntryAddedEvent> queueEntryAdded;
    private final @NotNull EventChannel<QueueEntryMovedEvent> queueEntryMoved;
    private final @NotNull EventChannel<QueueEntryClearedEvent> queueEntryCleared;
    private final @NotNull EventChannel<UnitProducedEvent> unitProduced;
    private final @NotNull EventChannel<ResearchCompletedEvent> researchCompleted;

    private final @NotNull EventChannel<ConstructionStartedEvent> constructionStarted;
    private final @NotNull EventChannel<ConstructionCompletedEvent> constructionCompleted;
    private final @NotNull EventChannel<ConstructionCancelledEvent> constructionCancelled;

    private final @NotNull EventChannel<TransportLoadedEvent> transportLoaded;
    private final @NotNull EventChannel<BurrowedTimerElapsedEvent> burrowedTimerElapsed;
    private final @NotNull EventChannel<TransportSizingEvent> transportSizing;

    private final @NotNull UnitCollisionRules collisionRules;

    /**
     * Creates a {@link ScrEvents} instance over the event channels of a game.
     *
     * @param game   the SC:R game, whose data the announcements read
     * @param events the event bus of the engine game
     */
    ScrEvents(@NotNull Game game, @NotNull EventBus events) {
        this.game = game;

        this.completed         = events.getChannel(ScrUnitCompletedEvent.TYPE);
        this.ownerLeaveStarted = events.getChannel(UnitOwnerLeaveStartedEvent.TYPE);
        this.adopted           = events.getChannel(UnitAdoptedEvent.TYPE);
        this.ownerChanged      = events.getChannel(ScrUnitOwnerChangedEvent.TYPE);
        this.deathStarted      = events.getChannel(UnitDeathStartedEvent.TYPE);
        this.remaining         = events.getChannel(UnitRemainingEvent.TYPE);
        this.terrainReleasing  = events.getChannel(TerrainReleasingEvent.TYPE);
        this.buildingDestroyed = events.getChannel(BuildingDestroyedEvent.TYPE);

        this.pickupRequesting     = events.getChannel(PickupRequestingEvent.TYPE);
        this.disabledOrderReached = events.getChannel(DisabledOrderReachedEvent.TYPE);
        this.orderTimerElapsed    = events.getChannel(OrderTimerElapsedEvent.TYPE);

        this.queueEntryAdded   = events.getChannel(QueueEntryAddedEvent.TYPE);
        this.queueEntryMoved   = events.getChannel(QueueEntryMovedEvent.TYPE);
        this.queueEntryCleared = events.getChannel(QueueEntryClearedEvent.TYPE);
        this.unitProduced      = events.getChannel(UnitProducedEvent.TYPE);
        this.researchCompleted = events.getChannel(ResearchCompletedEvent.TYPE);

        this.constructionStarted   = events.getChannel(ConstructionStartedEvent.TYPE);
        this.constructionCompleted = events.getChannel(ConstructionCompletedEvent.TYPE);
        this.constructionCancelled = events.getChannel(ConstructionCancelledEvent.TYPE);

        this.transportLoaded      = events.getChannel(TransportLoadedEvent.TYPE);
        this.burrowedTimerElapsed = events.getChannel(BurrowedTimerElapsedEvent.TYPE);
        this.transportSizing      = events.getChannel(TransportSizingEvent.TYPE);

        this.collisionRules = new UnitCollisionRules(events.getChannel(UnitBlockingEvent.TYPE), events.getChannel(PlacementExemptingEvent.TYPE));
    }

    /**
     * @return the movement and placement blocking rules over the channels of {@link UnitBlockingEvent} and {@link PlacementExemptingEvent}
     */
    public @NotNull UnitCollisionRules getCollisionRules() {
        return this.collisionRules;
    }

    /**
     * Asks the listeners whether a transport picks a unit up ({@link PickupRequestingEvent}).
     *
     * @param unit      the unit about to move
     * @param positionX the x coordinate of the destination
     * @param positionY the y coordinate of the destination
     * @return {@code true} if a listener arranged a pickup and the unit does not move by itself, {@code false} otherwise
     */
    public boolean requiresPickup(@NotNull Unit unit, int positionX, int positionY) {
        EventChannel<PickupRequestingEvent> channel = this.pickupRequesting;

        if (!channel.isListened()) {
            return false;
        }

        PickupRequestingEvent event = channel.prepare();

        event.reset(unit, positionX, positionY);
        channel.publish(event);

        return event.isPickupRequired();
    }

    /**
     * Announces that a disabled or immobile unarmed unit runs its main order ({@link DisabledOrderReachedEvent}).
     *
     * @param unit the unit
     */
    public void notifyDisabledOrder(@NotNull Unit unit) {
        EventChannel<DisabledOrderReachedEvent> channel = this.disabledOrderReached;

        if (channel.isListened()) {
            DisabledOrderReachedEvent event = channel.prepare();

            event.set(unit);
            channel.publish(event);
        }
    }

    /**
     * Announces that the timed order of a unit is about to run ({@link OrderTimerElapsedEvent}).
     *
     * @param unit the unit
     */
    public void notifyOrderTimer(@NotNull Unit unit) {
        EventChannel<OrderTimerElapsedEvent> channel = this.orderTimerElapsed;

        if (channel.isListened()) {
            OrderTimerElapsedEvent event = channel.prepare();

            event.set(unit);
            channel.publish(event);
        }
    }

    /**
     * Announces that an entry was added to the queue of a producer ({@link QueueEntryAddedEvent}).
     *
     * @param producer the producing unit
     * @param slot     the slot of the added entry, counted from the current entry
     */
    public void notifyQueueEntryAdded(@NotNull Unit producer, int slot) {
        EventChannel<QueueEntryAddedEvent> channel = this.queueEntryAdded;

        if (channel.isListened()) {
            QueueEntryAddedEvent event = channel.prepare();

            event.set(producer, slot);
            channel.publish(event);
        }
    }

    /**
     * Announces that a queue entry of a producer moved ({@link QueueEntryMovedEvent}).
     *
     * @param producer   the producing unit
     * @param slot       the slot that receives the entry, counted from the current entry
     * @param sourceSlot the slot the entry leaves, counted from the current entry
     */
    public void notifyQueueSlotMoved(@NotNull Unit producer, int slot, int sourceSlot) {
        EventChannel<QueueEntryMovedEvent> channel = this.queueEntryMoved;

        if (channel.isListened()) {
            QueueEntryMovedEvent event = channel.prepare();

            event.set(producer, slot, sourceSlot);
            channel.publish(event);
        }
    }

    /**
     * Announces that a queue slot of a producer became empty ({@link QueueEntryClearedEvent}).
     *
     * @param producer the producing unit
     * @param slot     the emptied slot, counted from the current entry
     * @param cause    why the entry left its slot
     */
    public void notifyQueueSlotCleared(@NotNull Unit producer, int slot, @NotNull ClearCause cause) {
        EventChannel<QueueEntryClearedEvent> channel = this.queueEntryCleared;

        if (channel.isListened()) {
            QueueEntryClearedEvent event = channel.prepare();

            event.set(producer, slot, cause);
            channel.publish(event);
        }
    }

    /**
     * Announces that a producer made a unit whose entry left the queue ({@link UnitProducedEvent}).
     *
     * @param producer the producing unit
     * @param unit     the made unit
     */
    public void notifyUnitProduced(@NotNull Unit producer, @NotNull Unit unit) {
        EventChannel<UnitProducedEvent> channel = this.unitProduced;

        if (channel.isListened()) {
            UnitProducedEvent event = channel.prepare();

            event.set(producer, unit);
            channel.publish(event);
        }
    }

    /**
     * Announces that a building finished a tech ({@link ResearchCompletedEvent}) for its owner, at level {@code 1}. A producer without owner or a
     * tech without content type announces nothing.
     *
     * @param producer   the researching building
     * @param technology the {@code techdata.dat} tech
     */
    public void notifyTechCompleted(@NotNull Unit producer, int technology) {
        EventChannel<ResearchCompletedEvent> channel = this.researchCompleted;

        if (channel.isListened()) {
            Player player = producer.getOwner();
            TechType research = ScrNativeIds.techOf(technology);

            if (player != null && research != null) {
                ResearchCompletedEvent event = channel.prepare();

                event.set(producer, player, research, 1);
                channel.publish(event);
            }
        }
    }

    /**
     * Announces that a building finished an upgrade ({@link ResearchCompletedEvent}) for its owner, with the level the owner now has. A producer
     * without owner or an upgrade without content type announces nothing.
     *
     * @param producer the upgrading building
     * @param upgrade  the {@code upgrades.dat} upgrade
     * @throws UnsupportedOperationException if player upgrade storage is absent
     */
    public void notifyUpgradeCompleted(@NotNull Unit producer, int upgrade) {
        EventChannel<ResearchCompletedEvent> channel = this.researchCompleted;

        if (channel.isListened()) {
            Player player = producer.getOwner();
            UpgradeType research = ScrNativeIds.upgradeOf(upgrade);

            if (player != null && research != null) {
                ResearchCompletedEvent event = channel.prepare();
                int level = this.game.getPlayerTable().requirePlayerUpgrades().getLevel(producer.getOwnerIndex(), upgrade);

                event.set(producer, player, research, level);
                channel.publish(event);
            }
        }
    }

    /**
     * Announces that a building was placed and its construction started ({@link ConstructionStartedEvent}).
     *
     * @param builder  the unit that placed the building, the building itself for a building morph
     * @param building the placed building
     */
    public void notifyConstructionStarted(@NotNull Unit builder, @NotNull Unit building) {
        EventChannel<ConstructionStartedEvent> channel = this.constructionStarted;

        if (channel.isListened()) {
            ConstructionStartedEvent event = channel.prepare();

            event.set(builder, building);
            channel.publish(event);
        }
    }

    /**
     * Announces that the construction of a building completed ({@link ConstructionCompletedEvent}). A completed unit whose type is no
     * {@code units.dat} building announces nothing.
     *
     * @param building the completed unit
     * @throws NullPointerException if the world was built without game data
     */
    public void notifyConstructionCompleted(@NotNull Unit building) {
        EventChannel<ConstructionCompletedEvent> channel = this.constructionCompleted;

        if (channel.isListened() && (this.game.requireGameData().getUnitTypes().getFlags(building.getUnitId()) & UnitTypeFlags.BUILDING) != 0) {
            ConstructionCompletedEvent event = channel.prepare();

            event.set(building);
            channel.publish(event);
        }
    }

    /**
     * Announces that the construction of a building was cancelled after its refund ({@link ConstructionCancelledEvent}).
     *
     * @param building the cancelled building
     */
    public void notifyConstructionCancelled(@NotNull Unit building) {
        EventChannel<ConstructionCancelledEvent> channel = this.constructionCancelled;

        if (channel.isListened()) {
            ConstructionCancelledEvent event = channel.prepare();

            event.set(building);
            channel.publish(event);
        }
    }

    /**
     * Announces that a unit is loaded into a transport ({@link TransportLoadedEvent}).
     *
     * @param unit the loaded unit
     */
    public void notifyTransportLoaded(@NotNull Unit unit) {
        EventChannel<TransportLoadedEvent> channel = this.transportLoaded;

        if (channel.isListened()) {
            TransportLoadedEvent event = channel.prepare();

            event.set(unit);
            channel.publish(event);
        }
    }

    /**
     * Announces that the order timer of a burrowed unit with a computer record elapsed ({@link BurrowedTimerElapsedEvent}).
     *
     * @param unit             the burrowed unit
     * @param instructionLimit the instruction limit of each iscript run a listener starts
     */
    public void notifyBurrowedTimer(@NotNull Unit unit, int instructionLimit) {
        EventChannel<BurrowedTimerElapsedEvent> channel = this.burrowedTimerElapsed;

        if (channel.isListened()) {
            BurrowedTimerElapsedEvent event = channel.prepare();

            event.set(unit, instructionLimit);
            channel.publish(event);
        }
    }

    /**
     * Asks the listeners for the transport capacity of a unit ({@link TransportSizingEvent}).
     *
     * @param unit     the unit
     * @param capacity the space the unit type provides
     * @return the capacity the listeners left, or the given capacity without a listener
     */
    public int getTransportCapacity(@NotNull Unit unit, int capacity) {
        EventChannel<TransportSizingEvent> channel = this.transportSizing;

        if (!channel.isListened()) {
            return capacity;
        }

        TransportSizingEvent event = channel.prepare();

        event.reset(unit, capacity);
        channel.publish(event);

        return event.getCapacity();
    }

    /**
     * Announces that a unit is completed ({@link ScrUnitCompletedEvent}).
     *
     * @param unit the completed unit
     */
    public void notifyCompleted(@NotNull Unit unit) {
        EventChannel<ScrUnitCompletedEvent> channel = this.completed;

        if (channel.isListened()) {
            ScrUnitCompletedEvent event = channel.prepare();

            event.set(unit);
            channel.publish(event);
        }
    }

    /**
     * Announces that a unit leaves its owner ({@link UnitOwnerLeaveStartedEvent}).
     *
     * @param unit  the unit
     * @param death {@code true} if the unit dies, {@code false} if it changes owner
     */
    public void notifyRemoved(@NotNull Unit unit, boolean death) {
        EventChannel<UnitOwnerLeaveStartedEvent> channel = this.ownerLeaveStarted;

        if (channel.isListened()) {
            UnitOwnerLeaveStartedEvent event = channel.prepare();

            event.set(unit, death);
            channel.publish(event);
        }
    }

    /**
     * Announces that a unit has a new owner ({@link UnitAdoptedEvent}).
     *
     * @param unit             the unit
     * @param instructionLimit the instruction limit of each iscript run a listener starts
     */
    public void notifyAdopted(@NotNull Unit unit, int instructionLimit) {
        EventChannel<UnitAdoptedEvent> channel = this.adopted;

        if (channel.isListened()) {
            UnitAdoptedEvent event = channel.prepare();

            event.set(unit, instructionLimit);
            channel.publish(event);
        }
    }

    /**
     * Announces that the owner change of a unit is finished ({@link ScrUnitOwnerChangedEvent}).
     *
     * @param unit             the unit
     * @param instructionLimit the instruction limit of each iscript run a listener starts
     */
    public void notifyOwnerChanged(@NotNull Unit unit, int instructionLimit) {
        EventChannel<ScrUnitOwnerChangedEvent> channel = this.ownerChanged;

        if (channel.isListened()) {
            ScrUnitOwnerChangedEvent event = channel.prepare();

            event.set(unit, instructionLimit);
            channel.publish(event);
        }
    }

    /**
     * Announces that a unit dies and leaves the systems it provides for ({@link UnitDeathStartedEvent}).
     *
     * @param unit the dying unit
     */
    public void notifyDying(@NotNull Unit unit) {
        EventChannel<UnitDeathStartedEvent> channel = this.deathStarted;

        if (channel.isListened()) {
            UnitDeathStartedEvent event = channel.prepare();

            event.set(unit);
            channel.publish(event);
        }
    }

    /**
     * Asks the listeners whether a dying unit stays as something else ({@link UnitRemainingEvent}).
     *
     * @param unit             the dying unit
     * @param instructionLimit the instruction limit of each iscript run a listener starts
     * @return {@code true} if a listener kept the unit, which ends its death, {@code false} otherwise
     */
    public boolean notifyRemains(@NotNull Unit unit, int instructionLimit) {
        EventChannel<UnitRemainingEvent> channel = this.remaining;

        if (!channel.isListened()) {
            return false;
        }

        UnitRemainingEvent event = channel.prepare();

        event.reset(unit, instructionLimit);
        channel.publish(event);

        return event.isCancelled();
    }

    /**
     * Asks the listeners to release the terrain a removed unit changed ({@link TerrainReleasingEvent}).
     *
     * @param unit the removed unit
     * @return {@code true} if the terrain is released, also without a listener, {@code false} if a release must be retried
     */
    public boolean notifyTerrainRelease(@NotNull Unit unit) {
        EventChannel<TerrainReleasingEvent> channel = this.terrainReleasing;

        if (!channel.isListened()) {
            return true;
        }

        TerrainReleasingEvent event = channel.prepare();

        event.reset(unit);
        channel.publish(event);

        return event.isReleased();
    }

    /**
     * Announces that a building is destroyed ({@link BuildingDestroyedEvent}).
     *
     * @param unit the destroyed building
     */
    public void notifyBuildingDestroyed(@NotNull Unit unit) {
        EventChannel<BuildingDestroyedEvent> channel = this.buildingDestroyed;

        if (channel.isListened()) {
            BuildingDestroyedEvent event = channel.prepare();

            event.set(unit);
            channel.publish(event);
        }
    }
}
