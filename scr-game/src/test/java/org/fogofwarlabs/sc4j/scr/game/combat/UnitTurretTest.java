package org.fogofwarlabs.sc4j.scr.game.combat;

import org.fogofwarlabs.sc4j.scr.content.ScrOrderIds;
import org.fogofwarlabs.sc4j.scr.content.ScrUnitIds;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.game.ai.ComputerUnitRecord;
import org.fogofwarlabs.sc4j.scr.game.ai.ComputerUnitRecordScenario;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTypes;
import org.fogofwarlabs.sc4j.scr.game.replay.ReplayRuntime;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.test.GameResourcesExtension;
import org.fogofwarlabs.sc4j.scr.game.test.InstallationTestResources;
import org.fogofwarlabs.sc4j.scr.game.test.RunningGameScenario;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitStatusFlags;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.io.IOException;
import java.util.Objects;

/**
 * Checks the orders a computer tank and its turret take when the tank finishes sieging or unsieging.
 */
@RequiresInstallation
@ExtendWith(GameResourcesExtension.class)
final class UnitTurretTest {
    private static final int TANK_X = 3560;
    private static final int TANK_Y = 2300;
    private static final int TARGET_Y = 2460;
    private static final int MORPHING = 3;
    private static final int GUARD_RANDOM_SOURCE = 29;

    /**
     * Starts at the last step of Sieging, after the type change and before the order consumes the animation signal. The turret's own animation
     * is over, so it takes orders.
     */
    private static @NotNull Unit createSiegingTank(@NotNull Game game, int recordKind) {
        Unit tank = RunningGameScenario.createUnit(game, ScrUnitIds.TERRAN_SIEGE_TANK_SIEGE_MODE, TANK_X, TANK_Y, RunningGameScenario.COMPUTER);

        tank.setComputerRecord(ComputerUnitRecordScenario.takeFreeRecord(game.requireComputerPlayerPhase(), recordKind));
        tank.setPrimaryOrder(ScrOrderIds.SIEGING);
        tank.setPrimaryOrderState(MORPHING);
        tank.setOrderSignal(Unit.ORDER_SIGNAL_ACTION_DONE);

        Unit turret = Objects.requireNonNull(tank.getSubunit());

        turret.setStatus(turret.getStatus() & ~UnitStatusFlags.ISCRIPT_NO_BREAK);

        Assertions.assertNull(tank.getFirstOrder());

        return tank;
    }

    private static void assertIdle(@NotNull Game game, @NotNull Unit unit) {
        Assertions.assertEquals(game.requireGameData().getUnitTypes().getReturnToIdleOrder(unit.getUnitId()), unit.getPrimaryOrder());
        Assertions.assertNull(unit.getFirstOrder());
    }

    @Test
    void guard_draws_its_timer_on_the_siege_completion_frame(@NotNull InstallationTestResources resources) throws IOException {
        try (ReplayRuntime runtime = RunningGameScenario.start(resources.getGameData())) {
            RunningGameScenario.runInCommandDispatch(runtime, () -> {
                Game game = runtime.getGame();
                Unit tank = createSiegingTank(game, ComputerUnitRecord.KIND_GUARD);

                game.getRandom().setEnabled(1);

                int draws = game.getRandom().getCallCount(GUARD_RANDOM_SOURCE);

                game.getUnitOrders().updatePrimary(tank, PlayerTypes.COMPUTER, RunningGameScenario.INSTRUCTION_LIMIT);

                Assertions.assertEquals(draws + 1, game.getRandom().getCallCount(GUARD_RANDOM_SOURCE));
                Assertions.assertEquals(ScrOrderIds.GUARD_POST, tank.getPrimaryOrder());
                Assertions.assertEquals(0, tank.getOrderSignal() & Unit.ORDER_SIGNAL_ACTION_DONE);
            });
        }
    }

    @Test
    void guard_keeps_a_queued_watch_target_after_sieging(@NotNull InstallationTestResources resources) throws IOException {
        try (ReplayRuntime runtime = RunningGameScenario.start(resources.getGameData())) {
            RunningGameScenario.runInCommandDispatch(runtime, () -> {
                Game game = runtime.getGame();
                Unit tank = createSiegingTank(game, ComputerUnitRecord.KIND_GUARD);
                Unit target = RunningGameScenario.createUnit(game, ScrUnitIds.TERRAN_MARINE, TANK_X, TARGET_Y, RunningGameScenario.HUMAN);

                game.getOrders().queueBack(tank, ScrOrderIds.WATCH_TARGET, target, TANK_X, TARGET_Y, ScrUnitIds.NONE);
                game.getUnitTurret().updateSieging(tank, RunningGameScenario.INSTRUCTION_LIMIT);

                Assertions.assertEquals(ScrOrderIds.WATCH_TARGET, tank.getPrimaryOrder());
                Assertions.assertSame(target, tank.getOrderTargetUnit());
                Assertions.assertNull(tank.getFirstOrder());
            });
        }
    }

    @Test
    void military_tank_and_its_turret_take_their_idle_orders_after_sieging(@NotNull InstallationTestResources resources) throws IOException {
        try (ReplayRuntime runtime = RunningGameScenario.start(resources.getGameData())) {
            RunningGameScenario.runInCommandDispatch(runtime, () -> {
                Game game = runtime.getGame();
                Unit tank = createSiegingTank(game, ComputerUnitRecord.KIND_MILITARY);

                game.getUnitTurret().updateSieging(tank, RunningGameScenario.INSTRUCTION_LIMIT);

                assertIdle(game, tank);
                assertIdle(game, Objects.requireNonNull(tank.getSubunit()));
            });
        }
    }

    @Test
    void military_tank_and_its_turret_take_their_idle_orders_after_unsieging(@NotNull InstallationTestResources resources) throws IOException {
        try (ReplayRuntime runtime = RunningGameScenario.start(resources.getGameData())) {
            RunningGameScenario.runInCommandDispatch(runtime, () -> {
                Game game = runtime.getGame();
                Unit tank = createSiegingTank(game, ComputerUnitRecord.KIND_MILITARY);

                tank.setPrimaryOrder(ScrOrderIds.UNSIEGING);
                game.getUnitTurret().updateUnsieging(tank, RunningGameScenario.INSTRUCTION_LIMIT);

                Assertions.assertEquals(ScrUnitIds.TERRAN_SIEGE_TANK_TANK_MODE, tank.getUnitId());
                assertIdle(game, tank);
                assertIdle(game, Objects.requireNonNull(tank.getSubunit()));
            });
        }
    }
}
