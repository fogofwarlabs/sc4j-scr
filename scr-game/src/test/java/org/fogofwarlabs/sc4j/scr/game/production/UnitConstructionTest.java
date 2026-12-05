package org.fogofwarlabs.sc4j.scr.game.production;

import org.fogofwarlabs.sc4j.scr.content.ScrOrderIds;
import org.fogofwarlabs.sc4j.scr.content.ScrRaceIds;
import org.fogofwarlabs.sc4j.scr.content.ScrUnitIds;
import org.fogofwarlabs.sc4j.scr.content.ScrUpgradeIds;
import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.game.ai.ComputerPickupScenario;
import org.fogofwarlabs.sc4j.scr.game.order.OrderPool;
import org.fogofwarlabs.sc4j.scr.game.player.Player;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTypes;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerUpgrades;
import org.fogofwarlabs.sc4j.scr.game.replay.ReplayRuntime;
import org.fogofwarlabs.sc4j.scr.game.sprite.Sprite;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.state.GameData;
import org.fogofwarlabs.sc4j.scr.game.terrain.GameMap;
import org.fogofwarlabs.sc4j.scr.game.test.RunningGameScenario;
import org.fogofwarlabs.sc4j.scr.game.test.UnitTestUtils;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitStatusFlags;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.function.Consumer;

/**
 * Checks the Probe placement and the Drone landing: the Probe walks to its site without charging resources, also with an emptied queue slot, and
 * after a move that starts a computer transport pickup the pickup wait keeps its start state, while only an uninterruptible Drone lands.
 */
@RequiresInstallation
final class UnitConstructionTest {
    /**
     * The tileset of the test maps.
     */
    private static final int TILESET = 0;

    private static final int MAP_DIMENSION = 32;
    private static final int MAP_TILE_COUNT = MAP_DIMENSION * MAP_DIMENSION;

    /**
     * The pool index of the builder.
     */
    private static final int BUILDER_POOL_INDEX = 1;

    /**
     * The human player whose record the approach uses.
     */
    private static final int PLAYER = 0;
    /**
     * The player ID of the test player.
     */
    private static final int PLAYER_ID = 0;
    /**
     * The team of the test player.
     */
    private static final int TEAM = 0;
    /**
     * The minerals of the player, which the Probe's approach leaves unchanged.
     */
    private static final int MINERALS = 150;

    /**
     * The site position the Probe walks to.
     */
    private static final int TARGET_X = 320;
    private static final int TARGET_Y = 352;
    /**
     * The state of a Probe that walks to the building site.
     */
    private static final int APPROACHING_STATE = 1;

    /**
     * A Hatchery site on the map of the running game and the position of a Drone within landing reach below it, in a region that is not next to the
     * region of the site.
     */
    private static final int LANDING_SITE_X = 3552;
    private static final int LANDING_SITE_Y = 368;
    private static final int LANDING_DRONE_X = 3568;
    private static final int LANDING_DRONE_Y = 480;
    /**
     * The order states of a Drone that approaches its site and that lands.
     */
    private static final int LAND_STATE_APPROACHING = 1;
    private static final int LAND_STATE_LANDING = 2;

    private static @Nullable GameData gameData;

    @BeforeAll
    static void loadGameData() throws IOException {
        gameData = GameData.loadFrom(ExternalInput.INSTALLATION.getPath());
    }

    @AfterAll
    static void closeGameData() {
        if (gameData != null) {
            gameData.close();
        }
    }


    @Test
    void update_protoss_should_start_probe_approach_without_charging_resources() {
        Game game = Game.create(gameData, new GameMap(MAP_DIMENSION, MAP_DIMENSION, TILESET, new int[MAP_TILE_COUNT]), 0);
        Unit builder = UnitTestUtils.createUnit(BUILDER_POOL_INDEX);

        builder.setUnitId(ScrUnitIds.PROTOSS_PROBE);
        builder.setOrderTargetX(TARGET_X);
        builder.setOrderTargetY(TARGET_Y);
        builder.setPrimaryOrder(ScrOrderIds.PLACE_PROTOSS_BUILDING);

        Player player = new Player(PLAYER, PLAYER_ID, PlayerTypes.HUMAN, ScrRaceIds.PROTOSS, TEAM);

        player.setMinerals(MINERALS);
        game.getPlayerTable().setPlayer(PLAYER, player);

        game.getUnitConstruction().updateProtoss(builder, RunningGameScenario.INSTRUCTION_LIMIT);

        Assertions.assertEquals(APPROACHING_STATE, builder.getPrimaryOrderState());
        Assertions.assertEquals(TARGET_X, builder.getMovementDestinationX());
        Assertions.assertEquals(TARGET_Y, builder.getMovementDestinationY());
        Assertions.assertEquals(TARGET_X, builder.getDirectionTargetX());
        Assertions.assertEquals(TARGET_Y, builder.getDirectionTargetY());
        Assertions.assertEquals(MINERALS, player.getMinerals());
    }

    @Test
    void update_protoss_should_keep_walking_to_the_site_with_an_emptied_queue_slot() {
        Game game = Game.create(gameData, new GameMap(MAP_DIMENSION, MAP_DIMENSION, TILESET, new int[MAP_TILE_COUNT]), 0);
        Unit builder = UnitTestUtils.createUnit(BUILDER_POOL_INDEX);

        builder.setUnitId(ScrUnitIds.PROTOSS_PROBE);
        builder.setOrderTargetX(TARGET_X);
        builder.setOrderTargetY(TARGET_Y);
        builder.setPrimaryOrder(ScrOrderIds.PLACE_PROTOSS_BUILDING);
        builder.setBuildQueueIndex(0);
        builder.setFirstBuildQueueType(ScrUnitIds.NONE);

        game.getUnitConstruction().updateProtoss(builder, RunningGameScenario.INSTRUCTION_LIMIT);
        game.getUnitConstruction().updateProtoss(builder, RunningGameScenario.INSTRUCTION_LIMIT);

        Assertions.assertEquals(APPROACHING_STATE, builder.getPrimaryOrderState());
        Assertions.assertEquals(TARGET_X, builder.getMovementDestinationX());
        Assertions.assertEquals(TARGET_Y, builder.getMovementDestinationY());
    }

    @Test
    void update_protoss_should_keep_the_start_state_when_the_move_starts_a_computer_pickup() throws IOException {
        this.assertPickupKeepsStartState(ScrUnitIds.PROTOSS_PROBE, ScrUnitIds.PROTOSS_SHUTTLE, ScrOrderIds.PLACE_PROTOSS_BUILDING);
    }

    @Test
    void land_drone_should_keep_the_start_state_when_the_move_starts_a_computer_pickup() throws IOException {
        this.assertPickupKeepsStartState(ScrUnitIds.ZERG_DRONE, ScrUnitIds.ZERG_OVERLORD, ScrOrderIds.DRONE_LAND);
    }

    /**
     * Runs the start state of a computer builder's order towards a distant site on an unsafe route with an own transport nearby, and checks that
     * the move starts a pickup and leaves the activated pickup wait in its start state.
     */
    private void assertPickupKeepsStartState(int builderType, int transportType, int order) throws IOException {
        Assertions.assertNotNull(gameData);

        ReplayRuntime runtime = RunningGameScenario.start(gameData);

        RunningGameScenario.runInCommandDispatch(runtime, () -> {
            Game game = runtime.getGame();
            Unit builder = RunningGameScenario.createUnit(game,
                                                          builderType,
                                                          ComputerPickupScenario.UNIT_X, ComputerPickupScenario.UNIT_Y,
                                                          RunningGameScenario.COMPUTER);
            PlayerUpgrades upgrades = game.getPlayerTable().getPlayerUpgrades();

            Assertions.assertNotNull(upgrades);

            upgrades.setLevel(RunningGameScenario.COMPUTER, ScrUpgradeIds.VENTRAL_SACS, 1);
            ComputerPickupScenario.prepareUnsafeRoute(game, builder, transportType);
            game.getOrders().issue(builder,
                                   order,
                                   null,
                                   ComputerPickupScenario.DISTANT_X, ComputerPickupScenario.UNIT_Y,
                                   ScrUnitIds.NONE,
                                   false,
                                   RunningGameScenario.INSTRUCTION_LIMIT);

            if (order == ScrOrderIds.DRONE_LAND) {
                game.getUnitConstruction().landDrone(builder, RunningGameScenario.INSTRUCTION_LIMIT);
            } else {
                game.getUnitConstruction().updateProtoss(builder, RunningGameScenario.INSTRUCTION_LIMIT);
            }

            OrderPool.Order placement = builder.getFirstOrder();

            Assertions.assertEquals(ScrOrderIds.PICKUP4, builder.getPrimaryOrder(), "The move to the site starts a pickup.");
            Assertions.assertEquals(0, builder.getPrimaryOrderState(), "The pickup wait keeps its start state.");
            Assertions.assertNotNull(placement);
            Assertions.assertEquals(order, placement.getOrderId());
        });
    }

    @Test
    void land_drone_should_wait_for_the_pickup_that_its_landing_move_starts() throws IOException {
        this.runLandingThatStartsPickup(0, drone -> {
            OrderPool.Order landing = drone.getFirstOrder();

            Assertions.assertEquals(ScrOrderIds.PICKUP4, drone.getPrimaryOrder(), "The landing move starts a pickup.");
            Assertions.assertEquals(0, drone.getPrimaryOrderState(), "The pickup wait keeps its start state.");
            Assertions.assertNotNull(landing);
            Assertions.assertEquals(ScrOrderIds.DRONE_LAND, landing.getOrderId());
        });
    }

    @Test
    void land_drone_should_land_an_uninterruptible_drone_whose_landing_move_starts_a_pickup() throws IOException {
        this.runLandingThatStartsPickup(UnitStatusFlags.ISCRIPT_NO_BREAK, drone -> {
            OrderPool.Order pickup = drone.getFirstOrder();

            Assertions.assertNotNull(pickup);
            Assertions.assertEquals(ScrOrderIds.PICKUP4, pickup.getOrderId(), "The landing move starts a pickup.");
            Assertions.assertEquals(ScrOrderIds.DRONE_LAND, drone.getPrimaryOrder());
            Assertions.assertEquals(LAND_STATE_LANDING, drone.getPrimaryOrderState(), "The uninterruptible Drone lands.");
            Assertions.assertNotEquals(0, drone.getStatus() & UnitStatusFlags.ORDER_NOT_INTERRUPTIBLE);
        });
    }

    /**
     * Runs the approach state of a computer Drone that stands at its destination within landing reach of its Hatchery site, on an unsafe route
     * with an own Overlord nearby, so that its landing move starts a pickup, and checks the Drone.
     *
     * @param status the status flags the Drone has besides its own
     * @param check  the check of the Drone
     * @throws IOException if the replay cannot be read
     */
    private void runLandingThatStartsPickup(int status, @NotNull Consumer<@NotNull Unit> check) throws IOException {
        Assertions.assertNotNull(gameData);

        ReplayRuntime runtime = RunningGameScenario.start(gameData);

        RunningGameScenario.runInCommandDispatch(runtime, () -> {
            Game game = runtime.getGame();
            Unit drone = RunningGameScenario.createUnit(game, ScrUnitIds.ZERG_DRONE, LANDING_DRONE_X, LANDING_DRONE_Y, RunningGameScenario.COMPUTER);
            PlayerUpgrades upgrades = game.getPlayerTable().getPlayerUpgrades();

            Assertions.assertNotNull(upgrades);

            upgrades.setLevel(RunningGameScenario.COMPUTER, ScrUpgradeIds.VENTRAL_SACS, 1);
            ComputerPickupScenario.prepareUnsafeRoute(game, drone, ScrUnitIds.ZERG_OVERLORD);
            drone.setBuildQueueIndex(0);
            drone.setFirstBuildQueueType(ScrUnitIds.ZERG_HATCHERY);
            drone.setOrderTargetX(LANDING_SITE_X);
            drone.setOrderTargetY(LANDING_SITE_Y);
            game.getUnitConstruction().startDroneBuild(drone, RunningGameScenario.INSTRUCTION_LIMIT);

            Sprite sprite = drone.requireSprite();

            drone.setPrimaryOrderState(LAND_STATE_APPROACHING);
            drone.setMovementDestinationX(sprite.getX());
            drone.setMovementDestinationY(sprite.getY());
            drone.setStatus(drone.getStatus() | status);

            game.getUnitConstruction().landDrone(drone, RunningGameScenario.INSTRUCTION_LIMIT);

            check.accept(drone);
        });
    }
}
