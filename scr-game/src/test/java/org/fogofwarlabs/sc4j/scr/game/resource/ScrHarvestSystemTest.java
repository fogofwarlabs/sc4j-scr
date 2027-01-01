package org.fogofwarlabs.sc4j.scr.game.resource;

import org.fogofwarlabs.sc4j.base.file.LocalFolder;
import org.fogofwarlabs.sc4j.engine.economy.HarvestSystem;
import org.fogofwarlabs.sc4j.engine.spatial.UnitFilter;
import org.fogofwarlabs.sc4j.scr.content.ScrResources;
import org.fogofwarlabs.sc4j.scr.content.ScrUnitIds;
import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.core.test.TestWorkUtils;
import org.fogofwarlabs.sc4j.scr.game.ability.TwoUnitGameScenario;
import org.fogofwarlabs.sc4j.scr.game.sprite.Sprite;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.state.GameData;
import org.fogofwarlabs.sc4j.scr.game.test.UnitTestUtils;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitPool;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;

/**
 * Checks the engine {@link HarvestSystem} view of SC:R harvesting: container kinds, carried resources, container amounts, searches,
 * worker reach and the absent trips.
 */
final class ScrHarvestSystemTest {
    /**
     * The amount a worker carries.
     */
    private static final int CARRIED_AMOUNT = 8;
    /**
     * The amount the mineral field and the geyser of the scenario hold.
     */
    private static final int CONTAINER_AMOUNT = 1500;

    /**
     * A search range that covers the scenario's map.
     */
    private static final int MAP_RANGE = 1000;
    /**
     * A search range that reaches no unit but the searching Drone.
     */
    private static final int SHORT_RANGE = 1;

    @Test
    void find_container_kind_should_name_minerals_and_gas_of_the_native_resource_types() {
        Assertions.assertSame(ScrResources.MINERALS, ScrHarvestSystem.findContainerKind(ScrUnitIds.RESOURCE_MINERAL_FIELD));
        Assertions.assertSame(ScrResources.MINERALS, ScrHarvestSystem.findContainerKind(ScrUnitIds.RESOURCE_MINERAL_FIELD_TYPE_3));
        Assertions.assertSame(ScrResources.GAS, ScrHarvestSystem.findContainerKind(ScrUnitIds.RESOURCE_VESPENE_GEYSER));
        Assertions.assertSame(ScrResources.GAS, ScrHarvestSystem.findContainerKind(ScrUnitIds.TERRAN_REFINERY));
        Assertions.assertSame(ScrResources.GAS, ScrHarvestSystem.findContainerKind(ScrUnitIds.ZERG_EXTRACTOR));
        Assertions.assertSame(ScrResources.GAS, ScrHarvestSystem.findContainerKind(ScrUnitIds.PROTOSS_ASSIMILATOR));
        Assertions.assertNull(ScrHarvestSystem.findContainerKind(ScrUnitIds.ZERG_HATCHERY));
        Assertions.assertNull(ScrHarvestSystem.findContainerKind(ScrUnitIds.POWERUP_MINERAL_CLUSTER_TYPE_1));
    }

    @Test
    void carried_kind_and_amount_follow_the_carrying_flags() {
        ScrHarvestSystem harvest = new ScrHarvestSystem();
        Unit worker = UnitTestUtils.createUnit(1);

        worker.setCarriedResourceAmount(CARRIED_AMOUNT);
        worker.setCarryingFlags(CarryingFlags.MINERALS);

        Assertions.assertSame(ScrResources.MINERALS, harvest.findCarriedKind(worker));
        Assertions.assertEquals(CARRIED_AMOUNT, harvest.getCarriedAmount(worker));

        worker.setCarryingFlags(CarryingFlags.GAS);

        Assertions.assertSame(ScrResources.GAS, harvest.findCarriedKind(worker));

        worker.setCarryingFlags(CarryingFlags.POWERUP);

        Assertions.assertNull(harvest.findCarriedKind(worker));
        Assertions.assertEquals(0, harvest.getCarriedAmount(worker));
    }

    @Test
    @RequiresInstallation
    void resource_queries_read_the_native_containers_and_search_with_the_unit_finder() throws IOException {
        try (GameData data = GameData.loadFrom(LocalFolder.of(ExternalInput.INSTALLATION.getPath()), TestWorkUtils.getCompute())) {
            Game game = TwoUnitGameScenario.createGame(data, ScrUnitIds.ZERG_DRONE, ScrUnitIds.RESOURCE_MINERAL_FIELD,
                                                       ScrUnitIds.RESOURCE_VESPENE_GEYSER);
            UnitPool pool = game.getUnitSystem().requireUnitPool();
            Unit drone = pool.getUnit(TwoUnitGameScenario.CASTER_INDEX);
            Unit mineralField = pool.getUnit(TwoUnitGameScenario.TARGET_INDEX);
            Unit geyser = pool.getUnit(TwoUnitGameScenario.THIRD_INDEX);
            HarvestSystem harvest = game.getEngineGame().getSystem(HarvestSystem.KEY);
            Sprite sprite = drone.requireSprite();

            harvest.setResources(mineralField, ScrResources.MINERALS, CONTAINER_AMOUNT);
            harvest.setResources(geyser, ScrResources.GAS, CONTAINER_AMOUNT);

            Assertions.assertEquals(CONTAINER_AMOUNT, harvest.getResourceAmount(mineralField));
            Assertions.assertEquals(0, harvest.getResourceAmount(drone));
            Assertions.assertSame(mineralField, harvest.findResourceContainer(null, sprite.getX(), sprite.getY(), MAP_RANGE, UnitFilter.ANY));
            Assertions.assertSame(geyser, harvest.findResourceContainer(ScrResources.GAS, sprite.getX(), sprite.getY(), MAP_RANGE, UnitFilter.ANY));
            Assertions.assertNull(harvest.findResourceContainer(null, sprite.getX(), sprite.getY(), SHORT_RANGE, UnitFilter.ANY));
            Assertions.assertSame(geyser, harvest.findResourceContainer(null, sprite.getX(), sprite.getY(), MAP_RANGE, unit -> unit != mineralField));
            Assertions.assertNull(harvest.findDropOff(drone));

            harvest.setResources(mineralField, ScrResources.MINERALS, 0);

            Assertions.assertSame(geyser, harvest.findResourceContainer(null, sprite.getX(), sprite.getY(), MAP_RANGE, UnitFilter.ANY));
        }
    }

    @Test
    @RequiresInstallation
    void is_in_reach_should_use_the_mining_reach_for_minerals_and_the_trip_arrival_otherwise() throws IOException {
        try (GameData data = GameData.loadFrom(LocalFolder.of(ExternalInput.INSTALLATION.getPath()), TestWorkUtils.getCompute())) {
            Game game = TwoUnitGameScenario.createGame(data, ScrUnitIds.ZERG_DRONE, ScrUnitIds.RESOURCE_MINERAL_FIELD,
                                                       ScrUnitIds.RESOURCE_VESPENE_GEYSER);
            UnitPool pool = game.getUnitSystem().requireUnitPool();
            Unit drone = pool.getUnit(TwoUnitGameScenario.CASTER_INDEX);
            Unit mineralField = pool.getUnit(TwoUnitGameScenario.TARGET_INDEX);
            Unit geyser = pool.getUnit(TwoUnitGameScenario.THIRD_INDEX);
            HarvestSystem harvest = game.getEngineGame().getSystem(HarvestSystem.KEY);
            Sprite sprite = drone.requireSprite();

            Assertions.assertTrue(harvest.isInReach(drone, mineralField));
            Assertions.assertFalse(harvest.isInReach(drone, geyser));

            drone.setMovementTargetUnit(geyser);
            drone.setMovementDestinationX(sprite.getX());
            drone.setMovementDestinationY(sprite.getY());

            Assertions.assertTrue(harvest.isInReach(drone, geyser));

            drone.setMovementDestinationX(geyser.requireSprite().getX());

            Assertions.assertFalse(harvest.isInReach(drone, geyser));
        }
    }

    @Test
    void trip_steps_should_throw_because_workers_gather_by_their_orders() {
        ScrHarvestSystem harvest = new ScrHarvestSystem();
        Unit worker = UnitTestUtils.createUnit(1);
        Unit container = UnitTestUtils.createUnit(2);

        Assertions.assertThrows(UnsupportedOperationException.class, () -> harvest.setCarried(worker, ScrResources.MINERALS, CARRIED_AMOUNT));
        Assertions.assertThrows(UnsupportedOperationException.class, () -> harvest.setGatherTarget(worker, container));
        Assertions.assertThrows(UnsupportedOperationException.class, () -> harvest.gather(worker, container));
        Assertions.assertThrows(UnsupportedOperationException.class, () -> harvest.deliver(worker, container));
    }
}
