package org.fogofwarlabs.sc4j.scr.game.combat;

import org.fogofwarlabs.sc4j.scr.content.ScrOrderIds;
import org.fogofwarlabs.sc4j.scr.content.ScrUnitIds;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.game.ai.ComputerUnitRecord;
import org.fogofwarlabs.sc4j.scr.game.ai.ComputerUnitRecordScenario;
import org.fogofwarlabs.sc4j.scr.game.movement.UnitMovement;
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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.util.Objects;

/**
 * Checks the orders a tank and its turret take when the tank changes mode or loses a target, and the death of a turret.
 */
@RequiresInstallation
@ExtendWith(GameResourcesExtension.class)
final class UnitTurretTest {
    /**
     * The position of the tank, the vertical position of its target and the horizontal position of a second tank.
     */
    private static final int TANK_X = 3560;
    private static final int TANK_Y = 2300;
    private static final int TARGET_Y = 2460;
    private static final int SECOND_TANK_X = 3400;

    /**
     * The order state of Sieging and Unsieging that waits for the end of the morph, and the random source of the guard timer.
     */
    private static final int TRANSITION_STATE_MORPHING = 3;
    private static final int GUARD_RANDOM_SOURCE = 29;

    /**
     * Creates a tank in siege mode whose transition order has received the signal that its animation is over. The turret's own animation is over
     * too, so it takes orders.
     *
     * @param game      the game state
     * @param orderId   the transition order, Sieging or Unsieging
     * @param positionX the horizontal position
     * @param owner     the owner slot
     * @return the created tank
     */
    private static @NotNull Unit createTransitioningTank(@NotNull Game game, int orderId, int positionX, int owner) {
        Unit tank = RunningGameScenario.createUnit(game, ScrUnitIds.TERRAN_SIEGE_TANK_SIEGE_MODE, positionX, TANK_Y, owner);

        tank.setPrimaryOrder(orderId);
        tank.setPrimaryOrderState(TRANSITION_STATE_MORPHING);
        tank.setOrderSignal(Unit.ORDER_SIGNAL_ACTION_DONE);

        Unit turret = Objects.requireNonNull(tank.getSubunit());

        turret.setStatus(turret.getStatus() & ~UnitStatusFlags.ISCRIPT_NO_BREAK);

        Assertions.assertNull(tank.getFirstOrder());

        return tank;
    }

    private static @NotNull Unit createComputerTank(@NotNull Game game, int orderId, int positionX, int recordKind) {
        Unit tank = createTransitioningTank(game, orderId, positionX, RunningGameScenario.COMPUTER);

        tank.setComputerRecord(ComputerUnitRecordScenario.takeFreeRecord(game.requireComputerPlayerPhase(), recordKind));

        return tank;
    }

    /**
     * Creates a sieged tank whose watched target has disappeared, leaving its last position.
     *
     * @param game  the game state
     * @param type  the unit type of the tank
     * @param owner the owner slot
     * @return the created tank
     */
    private static @NotNull Unit createWatchingTank(@NotNull Game game, int type, int owner) {
        Unit tank = RunningGameScenario.createUnit(game, type, TANK_X, TANK_Y, owner);

        tank.setPrimaryOrder(ScrOrderIds.WATCH_TARGET);
        tank.setOrderTargetX(TANK_X);
        tank.setOrderTargetY(TARGET_Y);
        Assertions.assertNull(tank.getOrderTargetUnit());
        Assertions.assertNull(tank.getFirstOrder());

        return tank;
    }

    private static @NotNull Unit createWatchingComputerTank(@NotNull Game game, int type, int recordKind) {
        Unit tank = createWatchingTank(game, type, RunningGameScenario.COMPUTER);

        tank.setComputerRecord(ComputerUnitRecordScenario.takeFreeRecord(game.requireComputerPlayerPhase(), recordKind));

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
                Unit tank = createComputerTank(game, ScrOrderIds.SIEGING, TANK_X, ComputerUnitRecord.KIND_GUARD);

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
                Unit tank = createComputerTank(game, ScrOrderIds.SIEGING, TANK_X, ComputerUnitRecord.KIND_GUARD);
                Unit target = RunningGameScenario.createUnit(game, ScrUnitIds.TERRAN_MARINE, TANK_X, TARGET_Y, RunningGameScenario.HUMAN);

                game.getOrders().queueBack(tank, ScrOrderIds.WATCH_TARGET, target, TANK_X, TARGET_Y, ScrUnitIds.NONE);

                game.getUnitTurret().updateSieging(tank, RunningGameScenario.INSTRUCTION_LIMIT);

                Assertions.assertEquals(ScrOrderIds.WATCH_TARGET, tank.getPrimaryOrder());
                Assertions.assertSame(target, tank.getOrderTargetUnit());
                Assertions.assertNull(tank.getFirstOrder());
            });
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {ComputerUnitRecord.KIND_MILITARY, ComputerUnitRecord.KIND_GUARD})
    void tank_resumes_computer_ai_when_it_loses_its_target(int recordKind, @NotNull InstallationTestResources resources) throws IOException {
        try (ReplayRuntime runtime = RunningGameScenario.start(resources.getGameData())) {
            RunningGameScenario.runInCommandDispatch(runtime, () -> {
                Game game = runtime.getGame();
                Unit tank = createWatchingComputerTank(game, ScrUnitIds.TERRAN_SIEGE_TANK_SIEGE_MODE, recordKind);

                game.getUnitTurret().updateWatchTarget(tank, RunningGameScenario.INSTRUCTION_LIMIT);

                Assertions.assertEquals(ScrOrderIds.COMPUTER_AI, tank.getPrimaryOrder());
                Assertions.assertNull(tank.getFirstOrder());
            });
        }
    }

    @Test
    void hero_tank_resumes_computer_ai_when_it_loses_its_target(@NotNull InstallationTestResources resources) throws IOException {
        try (ReplayRuntime runtime = RunningGameScenario.start(resources.getGameData())) {
            RunningGameScenario.runInCommandDispatch(runtime, () -> {
                Game game = runtime.getGame();
                Unit tank = createWatchingComputerTank(game, ScrUnitIds.HERO_EDMUND_DUKE_SIEGE_MODE, ComputerUnitRecord.KIND_MILITARY);

                game.getUnitTurret().updateWatchTarget(tank, RunningGameScenario.INSTRUCTION_LIMIT);

                Assertions.assertEquals(ScrOrderIds.COMPUTER_AI, tank.getPrimaryOrder());
                Assertions.assertNull(tank.getFirstOrder());
            });
        }
    }

    @Test
    void queued_order_waits_for_the_script_without_the_order_done_flag(@NotNull InstallationTestResources resources) throws IOException {
        try (ReplayRuntime runtime = RunningGameScenario.start(resources.getGameData())) {
            RunningGameScenario.runInCommandDispatch(runtime, () -> {
                Game game = runtime.getGame();
                Unit tank = createWatchingTank(game, ScrUnitIds.TERRAN_SIEGE_TANK_SIEGE_MODE, RunningGameScenario.HUMAN);

                tank.setStatus(tank.getStatus() | UnitStatusFlags.ISCRIPT_NO_BREAK);
                tank.setUserActionFlags(tank.getUserActionFlags() & ~Unit.USER_ACTION_ORDER_DONE);
                game.getOrders().queueBack(tank, ScrOrderIds.UNSIEGING, null, TANK_X, TANK_Y, ScrUnitIds.NONE);

                game.getUnitTurret().updateWatchTarget(tank, RunningGameScenario.INSTRUCTION_LIMIT);

                Assertions.assertEquals(ScrOrderIds.WATCH_TARGET, tank.getPrimaryOrder());
                Assertions.assertNotNull(tank.getFirstOrder());
                Assertions.assertEquals(0, tank.getUserActionFlags() & Unit.USER_ACTION_ORDER_DONE);
            });
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {ComputerUnitRecord.KIND_MILITARY, ComputerUnitRecord.KIND_GUARD})
    void queued_unsiege_precedes_computer_ai(int recordKind, @NotNull InstallationTestResources resources) throws IOException {
        try (ReplayRuntime runtime = RunningGameScenario.start(resources.getGameData())) {
            RunningGameScenario.runInCommandDispatch(runtime, () -> {
                Game game = runtime.getGame();
                Unit tank = createWatchingComputerTank(game, ScrUnitIds.TERRAN_SIEGE_TANK_SIEGE_MODE, recordKind);

                game.getOrders().queueBack(tank, ScrOrderIds.UNSIEGING, null, TANK_X, TANK_Y, ScrUnitIds.NONE);

                game.getUnitTurret().updateWatchTarget(tank, RunningGameScenario.INSTRUCTION_LIMIT);

                Assertions.assertEquals(ScrOrderIds.UNSIEGING, tank.getPrimaryOrder());
                Assertions.assertNull(tank.getFirstOrder());
            });
        }
    }

    @Test
    void player_tank_returns_to_idle_at_the_last_target_position(@NotNull InstallationTestResources resources) throws IOException {
        try (ReplayRuntime runtime = RunningGameScenario.start(resources.getGameData())) {
            RunningGameScenario.runInCommandDispatch(runtime, () -> {
                Game game = runtime.getGame();
                Unit tank = createWatchingTank(game, ScrUnitIds.TERRAN_SIEGE_TANK_SIEGE_MODE, RunningGameScenario.HUMAN);

                game.getUnitTurret().updateWatchTarget(tank, RunningGameScenario.INSTRUCTION_LIMIT);

                assertIdle(game, tank);
                Assertions.assertEquals(TANK_X, tank.getOrderTargetX());
                Assertions.assertEquals(TARGET_Y, tank.getOrderTargetY());
            });
        }
    }

    @Test
    void sieged_tank_takes_its_idle_order_instead_of_a_queued_move(@NotNull InstallationTestResources resources) throws IOException {
        try (ReplayRuntime runtime = RunningGameScenario.start(resources.getGameData())) {
            RunningGameScenario.runInCommandDispatch(runtime, () -> {
                Game game = runtime.getGame();
                Unit tank = createTransitioningTank(game, ScrOrderIds.SIEGING, TANK_X, RunningGameScenario.HUMAN);

                game.getOrders().queueBack(tank, ScrOrderIds.MOVE, null, TANK_X, TARGET_Y, ScrUnitIds.NONE);

                game.getUnitTurret().updateSieging(tank, RunningGameScenario.INSTRUCTION_LIMIT);

                assertIdle(game, tank);
            });
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {ScrOrderIds.SIEGING, ScrOrderIds.UNSIEGING})
    void player_and_computer_tanks_and_their_turrets_take_their_idle_orders(int orderId, @NotNull InstallationTestResources resources) throws IOException {
        try (ReplayRuntime runtime = RunningGameScenario.start(resources.getGameData())) {
            RunningGameScenario.runInCommandDispatch(runtime, () -> {
                Game game = runtime.getGame();
                Unit playerTank = createTransitioningTank(game, orderId, TANK_X, RunningGameScenario.HUMAN);
                Unit computerTank = createComputerTank(game, orderId, SECOND_TANK_X, ComputerUnitRecord.KIND_MILITARY);

                for (Unit tank : new Unit[]{playerTank, computerTank}) {
                    if (orderId == ScrOrderIds.SIEGING) {
                        game.getUnitTurret().updateSieging(tank, RunningGameScenario.INSTRUCTION_LIMIT);
                    } else {
                        game.getUnitTurret().updateUnsieging(tank, RunningGameScenario.INSTRUCTION_LIMIT);
                    }

                    assertIdle(game, tank);
                    assertIdle(game, Objects.requireNonNull(tank.getSubunit()));
                }
            });
        }
    }

    @Test
    void unit_update_runs_a_turret_with_the_player_type_of_its_own_owner(@NotNull InstallationTestResources resources) throws IOException {
        try (ReplayRuntime runtime = RunningGameScenario.start(resources.getGameData())) {
            RunningGameScenario.runInCommandDispatch(runtime, () -> {
                Game game = runtime.getGame();

                for (int turretOwner : new int[]{RunningGameScenario.COMPUTER, RunningGameScenario.HUMAN}) {
                    int tankOwner = turretOwner == RunningGameScenario.COMPUTER ? RunningGameScenario.HUMAN : RunningGameScenario.COMPUTER;
                    int tankPlayerType = game.requireFrame().getOwnerPlayerTypes()[tankOwner];
                    Unit tank = RunningGameScenario.createUnit(game, ScrUnitIds.TERRAN_SIEGE_TANK_TANK_MODE, TANK_X, TANK_Y, tankOwner);
                    Unit turret = tank.getSubunit();

                    Assertions.assertNotNull(turret);

                    turret.setOwnerIndex(turretOwner);
                    turret.setPrimaryOrder(ScrOrderIds.GUARD);
                    turret.setPrimaryOrderCountdown(0);

                    game.getUnitOrders().update(tank, tankPlayerType, RunningGameScenario.INSTRUCTION_LIMIT);

                    int guardOrder = turretOwner == RunningGameScenario.COMPUTER ? ScrOrderIds.COMPUTER_AI : ScrOrderIds.PLAYER_GUARD;

                    Assertions.assertEquals(guardOrder, turret.getPrimaryOrder());
                    Assertions.assertDoesNotThrow(() -> game.getUnitOrders().updateHidden(new UnitMovement.Context(0, 0),
                                                                                          tank,
                                                                                          tankPlayerType,
                                                                                          RunningGameScenario.INSTRUCTION_LIMIT));
                }
            });
        }
    }

    @Test
    void turret_cannot_die_without_its_main_unit(@NotNull InstallationTestResources resources) throws IOException {
        try (ReplayRuntime runtime = RunningGameScenario.start(resources.getGameData())) {
            RunningGameScenario.runInCommandDispatch(runtime, () -> {
                Game game = runtime.getGame();
                Unit tank = RunningGameScenario.createUnit(game, ScrUnitIds.TERRAN_SIEGE_TANK_TANK_MODE, TANK_X, TANK_Y, RunningGameScenario.HUMAN);
                Unit turret = Objects.requireNonNull(tank.getSubunit());

                Assertions.assertThrows(IllegalStateException.class,
                                        () -> game.getUnitLifecycle().die(turret, RunningGameScenario.INSTRUCTION_LIMIT));
                Assertions.assertNotNull(tank.getSpriteOrNull());

                game.getUnitLifecycle().die(tank, RunningGameScenario.INSTRUCTION_LIMIT);

                Assertions.assertNull(turret.getSpriteOrNull());
                Assertions.assertNull(tank.getSubunit());
            });
        }
    }
}
