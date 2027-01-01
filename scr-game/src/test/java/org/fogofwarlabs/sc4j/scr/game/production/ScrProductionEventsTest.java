package org.fogofwarlabs.sc4j.scr.game.production;

import org.fogofwarlabs.sc4j.base.file.LocalFolder;
import org.fogofwarlabs.sc4j.engine.action.ActionRequest;
import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.event.EventBus;
import org.fogofwarlabs.sc4j.engine.game.GameDefinition;
import org.fogofwarlabs.sc4j.engine.game.system.SystemContext;
import org.fogofwarlabs.sc4j.engine.production.*;
import org.fogofwarlabs.sc4j.scr.content.*;
import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.core.test.TestWorkUtils;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayCommandIds;
import org.fogofwarlabs.sc4j.scr.data.type.ScrUnitTypeView;
import org.fogofwarlabs.sc4j.scr.game.frame.GameFrame;
import org.fogofwarlabs.sc4j.scr.game.frame.GameFrameScenario;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTechnology;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerUpgrades;
import org.fogofwarlabs.sc4j.scr.game.replay.NativeCommandScenario;
import org.fogofwarlabs.sc4j.scr.game.sprite.Sprite;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.state.GameData;
import org.fogofwarlabs.sc4j.scr.game.test.PlayerProgressTestUtils;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitStatusFlags;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Checks where the SC:R production publishes the engine production events: the added, cleared and moved queue entries, also through the Cancel
 * Train command, the made unit, the completed research and the started, completed and cancelled construction of Terran and Protoss buildings and
 * add-ons, each with the state the native routine left at that point.
 */
@RequiresInstallation
final class ScrProductionEventsTest {
    private static final int INSTRUCTION_LIMIT = 10000;

    private static final int PLAYER = ProductionScenario.PLAYER;
    private static final int STARTING_MINERALS = ProductionScenario.STARTING_MINERALS;

    private static final int NEXUS_X = 400;
    private static final int NEXUS_Y = 400;
    private static final int ACADEMY_X = 200;
    private static final int ACADEMY_Y = 200;
    private static final int DEPOT_X = 368;
    private static final int DEPOT_Y = 352;
    private static final int PYLON_X = 352;
    private static final int PYLON_Y = 352;
    private static final int COMMAND_CENTER_X = 160;
    private static final int COMMAND_CENTER_Y = 144;

    /**
     * The {@link ScrOrderIds#TRAIN} secondary order state of a unit under construction.
     */
    private static final int TRAINING_STATE_BUILDING = 2;
    /**
     * The Probes the training tests queue.
     */
    private static final int QUEUED_PROBES = 3;
    /**
     * The {@link ScrOrderIds#PLACE_BUILDING} state of an SCV that walks to its site, and the {@link ScrOrderIds#CONSTRUCTING_BUILDING} state of
     * an SCV that picks its next point on the building.
     */
    private static final int PLACE_STATE_MOVING = 1;
    private static final int CONSTRUCT_STATE_PICKING = 4;
    /**
     * The {@link ScrOrderIds#PLACE_PROTOSS_BUILDING} state of a Probe that braked at its site, and the {@link ScrOrderIds#INCOMPLETE_WARPING}
     * state that completes the building.
     */
    private static final int PROBE_STATE_BRAKING = 2;
    private static final int WARPING_STATE_COMPLETION = 3;
    /**
     * The frames the construction may take beyond the build time before the test stops it.
     */
    private static final int CONSTRUCTION_FRAME_MARGIN = 10;
    /**
     * The quarters of the cost that a cancelled building refunds.
     */
    private static final int REFUND_QUARTERS = 3;
    private static final int QUARTERS = 4;

    /**
     * The queue entry the Cancel Train test cancels, counted from the current entry.
     */
    private static final int CANCELLED_ENTRY = 1;

    /**
     * The upgrade level the test upgrade reaches, and the maximum level of its owner.
     */
    private static final int UPGRADE_LEVEL = 1;
    private static final int MAXIMUM_UPGRADE_LEVEL = 3;

    /**
     * The events the listeners heard, each with the state the test reads at the publishing point.
     */
    private static final @NotNull List<String> HEARD = new ArrayList<>();

    private static @Nullable GameData gameData;

    @BeforeAll
    static void loadGameData() throws IOException {
        GameData installed = GameData.loadFrom(LocalFolder.of(ExternalInput.INSTALLATION.getPath()), TestWorkUtils.getCompute());
        GameDefinition.Builder definition = Game.register(new GameDefinition.Builder());

        installed.registerContent(definition);
        definition.addEventListeners(ScrProductionEventsTest::addRecorders);
        installed.setGameDefinition(definition.build());

        gameData = installed;
    }

    @AfterAll
    static void closeGameData() {
        GameData installed = gameData;

        gameData = null;

        if (installed != null) {
            installed.close();
        }
    }

    /**
     * Adds a listener of each production event that records the event and the state it reads at the publishing point.
     */
    private static void addRecorders(@NotNull SystemContext context, @NotNull EventBus events) {
        Game game = context.require(Game.SYSTEM_KEY);

        events.addListener(QueueEntryAddedEvent.TYPE, event -> HEARD.add("added " + event.getSlot() + " minerals " + getMinerals(game)));
        events.addListener(QueueEntryClearedEvent.TYPE, event -> HEARD.add(
                "cleared " + event.getCause() + " " + event.getSlot() + " index " + Unit.of(event.getProducer()).getBuildQueueIndex() + " minerals " +
                getMinerals(game)
        ));
        events.addListener(QueueEntryMovedEvent.TYPE, event -> HEARD.add("moved " + event.getSourceSlot() + " to " + event.getSlot()));
        events.addListener(UnitProducedEvent.TYPE, event -> HEARD.add(
                "produced " + event.getUnit().getIndex() + " index " + Unit.of(event.getProducer()).getBuildQueueIndex() + " building " +
                Unit.of(event.getProducer()).hasCurrentBuildUnit()
        ));
        events.addListener(ResearchCompletedEvent.TYPE, event -> HEARD.add(
                "research " + event.getResearch().getId() + " level " + event.getLevel() + " player " + event.getPlayer().getIndex() + " tech " +
                Unit.of(event.getProducer()).getResearchType() + " upgrade " + Unit.of(event.getProducer()).getUpgradeType()
        ));
        events.addListener(ConstructionStartedEvent.TYPE, event -> HEARD.add(
                "started " + event.getBuilder().getIndex() + " " + event.getBuilding().getIndex() + " minerals " + getMinerals(game)
        ));
        events.addListener(ConstructionCompletedEvent.TYPE, event -> HEARD.add(
                "completed " + event.getBuilding().getIndex() + " status " + (Unit.of(event.getBuilding()).getStatus() & UnitStatusFlags.COMPLETED)
        ));
        events.addListener(ConstructionCancelledEvent.TYPE, event -> HEARD.add(
                "cancelled " + event.getBuilding().getIndex() + " minerals " + getMinerals(game) + " order " +
                Unit.of(event.getBuilding()).getPrimaryOrder()
        ));
    }

    private static int getMinerals(@NotNull Game game) {
        return game.getPlayerTable().requirePlayer(PLAYER).getMinerals();
    }

    private static @NotNull Game createGame() {
        Game game = ProductionScenario.createConstructionGame(gameData);

        HEARD.clear();

        return game;
    }

    private static @NotNull ScrUnitTypeView getUnitTypes() {
        GameData installed = gameData;

        Assertions.assertNotNull(installed);

        return installed.getUnitTypes();
    }

    /**
     * Creates a completed Nexus that queues three Probes and starts the first one, checking that each added entry is announced after its cost is
     * spent.
     */
    private static @NotNull Unit startTraining(@NotNull Game game) {
        Unit nexus = ProductionScenario.createCompletedUnit(game, ScrUnitIds.PROTOSS_NEXUS, NEXUS_X, NEXUS_Y, PLAYER);
        int probeCost = getUnitTypes().getMineralCost(ScrUnitIds.PROTOSS_PROBE);

        HEARD.clear();

        for (int slot = 0; slot < QUEUED_PROBES; slot++) {
            Assertions.assertEquals(slot, game.getUnitProduction().pushBuildQueue(nexus, ScrUnitIds.PROTOSS_PROBE));
        }

        Assertions.assertEquals(List.of("added 0 minerals " + (STARTING_MINERALS - probeCost),
                                        "added 1 minerals " + (STARTING_MINERALS - probeCost * 2),
                                        "added 2 minerals " + (STARTING_MINERALS - probeCost * 3)), HEARD);

        nexus.setSecondaryOrder(ScrOrderIds.TRAIN);
        nexus.setSecondaryOrderState(0);
        game.getUnitTraining().update(nexus, INSTRUCTION_LIMIT);

        Unit probe = nexus.getCurrentBuildUnit();

        Assertions.assertNotNull(probe);
        Assertions.assertEquals(TRAINING_STATE_BUILDING, nexus.getSecondaryOrderState());

        probe.setRemainingBuildTime(0);
        HEARD.clear();

        return nexus;
    }


    @Test
    void made_unit_should_be_announced_after_its_entry_left_the_queue() {
        Game game = createGame();
        Unit nexus = startTraining(game);
        Unit probe = nexus.getCurrentBuildUnit();

        Assertions.assertNotNull(probe);

        Sprite sprite = probe.requireSprite();

        // A shown sprite completes at its position without the placement search.
        sprite.setFlags(sprite.getFlags() & ~Sprite.FLAG_HIDDEN);
        game.getUnitTraining().update(nexus, INSTRUCTION_LIMIT);

        int minerals = STARTING_MINERALS - getUnitTypes().getMineralCost(ScrUnitIds.PROTOSS_PROBE) * QUEUED_PROBES;

        Assertions.assertEquals(List.of("cleared " + ClearCause.PRODUCED + " 0 index 0 minerals " + minerals,
                                        "produced " + probe.getIndex() + " index 1 building false"), HEARD);
    }

    @Test
    void unplaced_unit_and_cancelled_entry_should_be_announced_after_their_refunds() {
        Game game = createGame();
        Unit nexus = startTraining(game);
        int probeCost = getUnitTypes().getMineralCost(ScrUnitIds.PROTOSS_PROBE);
        int minerals = STARTING_MINERALS - probeCost * QUEUED_PROBES;

        // The placement search of the construction game finds no position for the Probe.
        game.getUnitTraining().update(nexus, INSTRUCTION_LIMIT);

        Assertions.assertEquals(List.of("cleared " + ScrClearCauses.PLACEMENT_FAILED + " 0 index 0 minerals " + (minerals + probeCost)), HEARD);

        HEARD.clear();
        game.getUnitLifecycle().cancelBuildQueueEntry(nexus, 1, INSTRUCTION_LIMIT);

        // The cancelled entry is the last one: the empty slot after it moves without an announcement.
        Assertions.assertEquals(List.of("cleared " + ClearCause.CANCELLED + " 1 index 1 minerals " + (minerals + probeCost * 2)), HEARD);
    }

    @Test
    void cancel_train_command_should_announce_the_cancelled_entry_and_then_each_moved_entry() throws IOException {
        Game game = createGame();
        Unit nexus = startTraining(game);
        GameData installed = gameData;

        Assertions.assertNotNull(installed);

        GameFrame frame = GameFrameScenario.createFrame(game, installed);

        frame.prepare(0, frame.getViewport(), INSTRUCTION_LIMIT);
        game.setFrame(frame);

        ActionRequest cancel = NativeCommandScenario.createRequest(game, PLAYER, ReplayCommandIds.CANCEL_TRAIN);
        QueueEntry entry = ScrProductionSystem.of(game.getEngineGame()).createCommandEntry(nexus, CANCELLED_ENTRY);
        int probeCost = getUnitTypes().getMineralCost(ScrUnitIds.PROTOSS_PROBE);

        HEARD.clear();

        Assertions.assertSame(ActionVerdict.ALLOWED, game.getEngineGame().getPlayerActions().cancelTraining(cancel, entry));
        Assertions.assertEquals(List.of("cleared " + ClearCause.CANCELLED + " " + CANCELLED_ENTRY + " index 0 minerals " +
                                        (STARTING_MINERALS - probeCost * (QUEUED_PROBES - 1)),
                                        "moved " + (CANCELLED_ENTRY + 1) + " to " + CANCELLED_ENTRY), HEARD);
    }

    @Test
    void research_should_announce_the_tech_and_the_upgrade_level_after_the_building_state_is_cleared() {
        Game game = createGame();
        PlayerTechnology technologies = PlayerProgressTestUtils.createPlayerTechnology(true);
        PlayerUpgrades upgrades = game.getPlayerTable().requirePlayerUpgrades();

        game.getPlayerTable().setPlayerTechnology(technologies);

        Unit academy = ProductionScenario.createCompletedUnit(game, ScrUnitIds.TERRAN_ACADEMY, ACADEMY_X, ACADEMY_Y, PLAYER);

        academy.setResearchType(ScrTechIds.STIM_PACKS);
        academy.setUpgradeResearchTime(0);
        technologies.setResearching(PLAYER, ScrTechIds.STIM_PACKS, true);
        HEARD.clear();
        game.getUnitResearch().updateResearch(academy, INSTRUCTION_LIMIT);

        Assertions.assertEquals(List.of("research " + ScrTechs.get(ScrTechIds.STIM_PACKS).getId() + " level 1 player " + PLAYER + " tech " +
                                        ScrTechIds.NONE + " upgrade " + ScrUpgradeIds.NONE), HEARD);

        upgrades.setMaximumLevel(PLAYER, ScrUpgradeIds.TERRAN_INFANTRY_WEAPONS, MAXIMUM_UPGRADE_LEVEL);
        academy.setUpgradeType(ScrUpgradeIds.TERRAN_INFANTRY_WEAPONS);
        academy.setUpgradeLevel(UPGRADE_LEVEL);
        academy.setUpgradeResearchTime(0);
        upgrades.setUpgrading(PLAYER, ScrUpgradeIds.TERRAN_INFANTRY_WEAPONS, true);
        HEARD.clear();
        game.getUnitResearch().updateUpgrade(academy, INSTRUCTION_LIMIT);

        Assertions.assertEquals(List.of("research " + ScrUpgrades.get(ScrUpgradeIds.TERRAN_INFANTRY_WEAPONS).getId() + " level " + UPGRADE_LEVEL +
                                        " player " + PLAYER + " tech " + ScrTechIds.NONE + " upgrade " + ScrUpgradeIds.NONE), HEARD);
    }

    @Test
    void construction_should_announce_the_placed_and_the_completed_building() {
        Game game = createGame();
        Unit scv = ProductionScenario.createCompletedUnit(game, ScrUnitIds.TERRAN_SCV, DEPOT_X, DEPOT_Y, PLAYER);

        scv.setBuildQueueIndex(0);
        scv.setFirstBuildQueueType(ScrUnitIds.TERRAN_SUPPLY_DEPOT);
        game.getOrders().issue(scv, ScrOrderIds.PLACE_BUILDING, null, DEPOT_X, DEPOT_Y, ScrUnitIds.NONE, false, INSTRUCTION_LIMIT);
        game.getUnitTerranConstruction().placeBuilding(scv, INSTRUCTION_LIMIT);

        Assertions.assertEquals(PLACE_STATE_MOVING, scv.getPrimaryOrderState());

        HEARD.clear();
        game.getUnitTerranConstruction().placeBuilding(scv, INSTRUCTION_LIMIT);

        Unit depot = scv.getOrderTargetUnit();
        int depotCost = getUnitTypes().getMineralCost(ScrUnitIds.TERRAN_SUPPLY_DEPOT);

        Assertions.assertNotNull(depot);
        Assertions.assertEquals(List.of("started " + scv.getIndex() + " " + depot.getIndex() + " minerals " + (STARTING_MINERALS - depotCost)),
                                HEARD);

        int buildTime = getUnitTypes().getBuildTime(ScrUnitIds.TERRAN_SUPPLY_DEPOT);

        scv.setPrimaryOrderState(CONSTRUCT_STATE_PICKING);
        HEARD.clear();

        for (int frame = 0; (depot.getStatus() & UnitStatusFlags.COMPLETED) == 0 && frame < buildTime + CONSTRUCTION_FRAME_MARGIN; frame++) {
            game.getUnitTerranConstruction().updateConstructing(scv, INSTRUCTION_LIMIT);
        }

        Assertions.assertEquals(List.of("completed " + depot.getIndex() + " status " + UnitStatusFlags.COMPLETED), HEARD);
    }

    @Test
    void warping_building_should_be_announced_when_the_probe_places_it_and_when_its_warp_completes() {
        Game game = createGame();
        Unit probe = ProductionScenario.createCompletedUnit(game, ScrUnitIds.PROTOSS_PROBE, PYLON_X, PYLON_Y, PLAYER);

        probe.setBuildQueueIndex(0);
        probe.setFirstBuildQueueType(ScrUnitIds.PROTOSS_PYLON);
        probe.setOrderTargetX(PYLON_X);
        probe.setOrderTargetY(PYLON_Y);
        probe.setPrimaryOrderState(PROBE_STATE_BRAKING);
        HEARD.clear();
        game.getUnitConstruction().updateProtoss(probe, INSTRUCTION_LIMIT);

        Unit pylon = probe.getOrderTargetUnit();
        int pylonCost = getUnitTypes().getMineralCost(ScrUnitIds.PROTOSS_PYLON);

        Assertions.assertNotNull(pylon);
        Assertions.assertEquals(List.of("started " + probe.getIndex() + " " + pylon.getIndex() + " minerals " + (STARTING_MINERALS - pylonCost)),
                                HEARD);

        pylon.setPrimaryOrderState(WARPING_STATE_COMPLETION);
        pylon.setOrderSignal(pylon.getOrderSignal() | Unit.ORDER_SIGNAL_ACTION_DONE);
        HEARD.clear();
        game.getUnitWarping().update(pylon, INSTRUCTION_LIMIT);

        Assertions.assertEquals(List.of("completed " + pylon.getIndex() + " status " + UnitStatusFlags.COMPLETED), HEARD);
    }

    @Test
    void addon_should_be_announced_with_its_building_as_the_builder_after_its_cost_is_spent() {
        Game game = createGame();
        Unit commandCenter = ProductionScenario.createCompletedUnit(game, ScrUnitIds.TERRAN_COMMAND_CENTER, COMMAND_CENTER_X, COMMAND_CENTER_Y,
                                                                    PLAYER);

        commandCenter.setAddonBuildType(ScrUnitIds.TERRAN_COMSAT_STATION);
        game.getOrders().issue(commandCenter, ScrOrderIds.PLACE_ADDON, null, COMMAND_CENTER_X, COMMAND_CENTER_Y, ScrUnitIds.NONE, false,
                               INSTRUCTION_LIMIT);
        HEARD.clear();
        // A grounded building at its site moves to it and places the add-on in the same update.
        game.getUnitAddons().placeAddon(commandCenter, INSTRUCTION_LIMIT);

        Unit addon = commandCenter.getCurrentBuildUnit();
        int addonCost = getUnitTypes().getMineralCost(ScrUnitIds.TERRAN_COMSAT_STATION);

        Assertions.assertNotNull(addon);
        Assertions.assertEquals(List.of("started " + commandCenter.getIndex() + " " + addon.getIndex() + " minerals " +
                                        (STARTING_MINERALS - addonCost)), HEARD);
    }

    @Test
    void cancelled_construction_should_be_announced_after_the_refund_and_before_the_building_dies() {
        Game game = createGame();
        Unit depot = ProductionScenario.createCompletedUnit(game, ScrUnitIds.TERRAN_SUPPLY_DEPOT, DEPOT_X, DEPOT_Y, PLAYER);

        depot.setStatus(depot.getStatus() & ~UnitStatusFlags.COMPLETED | UnitStatusFlags.GROUNDED_BUILDING);
        depot.setPrimaryOrder(ScrOrderIds.INCOMPLETE_BUILDING);
        HEARD.clear();

        Assertions.assertTrue(game.getUnitConstruction().cancelBuildingUnit(depot, INSTRUCTION_LIMIT));

        int refund = getUnitTypes().getMineralCost(ScrUnitIds.TERRAN_SUPPLY_DEPOT) * REFUND_QUARTERS / QUARTERS;

        Assertions.assertEquals(List.of("cancelled " + depot.getIndex() + " minerals " + (STARTING_MINERALS + refund) + " order " +
                                        ScrOrderIds.INCOMPLETE_BUILDING), HEARD);
        Assertions.assertEquals(ScrOrderIds.DIE, depot.getPrimaryOrder());
    }
}
