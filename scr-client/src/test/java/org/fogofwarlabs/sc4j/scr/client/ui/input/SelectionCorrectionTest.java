package org.fogofwarlabs.sc4j.scr.client.ui.input;

import org.fogofwarlabs.sc4j.base.file.LocalFolder;
import org.fogofwarlabs.sc4j.engine.command.CommandSink;
import org.fogofwarlabs.sc4j.engine.rollback.DelayChoice;
import org.fogofwarlabs.sc4j.engine.session.InputMode;
import org.fogofwarlabs.sc4j.scr.client.ui.command.CommandCard;
import org.fogofwarlabs.sc4j.scr.client.ui.command.CommandInput;
import org.fogofwarlabs.sc4j.scr.client.ui.command.EncodedCommandSink;
import org.fogofwarlabs.sc4j.scr.client.ui.console.ConsoleModel;
import org.fogofwarlabs.sc4j.scr.client.world.ScrGameView;
import org.fogofwarlabs.sc4j.scr.client.world.ScrPresentation;
import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.core.test.TestWorkUtils;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayCommand;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayCommandIds;
import org.fogofwarlabs.sc4j.scr.game.frame.GameExecutionScope;
import org.fogofwarlabs.sc4j.scr.game.order.UnitSelection;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerRelations;
import org.fogofwarlabs.sc4j.scr.game.replay.ReplayCommandExecutor;
import org.fogofwarlabs.sc4j.scr.game.session.LiveGame;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.state.GameData;
import org.fogofwarlabs.sc4j.scr.game.test.RunningGameScenario;
import org.fogofwarlabs.sc4j.scr.game.test.SessionMapGameScenario;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.IntUnaryOperator;
import java.util.stream.IntStream;

/**
 * Checks that the local selection and the synchronized selection of a rollback session's player hold the same units after a tick that changed a
 * selected or grouped unit ran again with another result.
 */
@RequiresInstallation
final class SelectionCorrectionTest {
    private static final @NotNull String MAP_NAME = "(4)Blood Bath.scm";
    private static final @NotNull String GAME_NAME = "selection";
    private static final int SEED = 0x7E7E5;
    private static final int GAME_SPEED_SETTING = 6;
    private static final int REPLAY_SPEED = 1;

    /**
     * The network ids of the peers: the second peer runs ahead and runs ticks again when the command of the first peer arrives.
     */
    private static final int[] PLAYER_IDS = {0, 1};
    private static final int COMMANDING_PEER = 0;
    private static final int LEADING_PEER = 1;

    /**
     * The tick before which the leading peer selects its units.
     */
    private static final int SELECTION_TICK = 20;
    /**
     * The tick that may change the first selected unit.
     */
    private static final int CHANGING_TICK = 60;
    /**
     * The tick before which the leading peer reacts to its first run of the changing tick.
     */
    private static final int REACTION_TICK = 62;
    /**
     * The ticks before the changing tick at which the first peer allies, which the leading peer did not predict when it ran the changing tick.
     */
    private static final int COMMAND_LEAD_TICKS = 5;
    private static final int AHEAD_TICKS = 100;
    private static final int LAST_TICK = 120;

    private static final int SELECTED_COUNT = 3;
    private static final int CONTROL_GROUP = 4;

    /**
     * The payload of an Alliance command that allies every player.
     */
    private static final byte @NotNull [] ALLY_EVERY_PLAYER = {0x55, 0x55, 0x55, 0x55};

    /**
     * Decides from the state of a game whether the changing tick changes the unit.
     */
    @FunctionalInterface
    private interface ChangeRule {
        /**
         * @param allied whether the player of the first peer is allied with the player of the leading peer
         * @return {@code true} if the unit is changed, {@code false} otherwise
         */
        boolean isChanged(boolean allied);
    }

    /**
     * Changes a unit so that no selection of several units takes it.
     */
    private enum UnitChange {
        LOCKDOWN {
            /**
             * Changes the unit.
             *
             * @param game        the game
             * @param unit        the unit
             * @param otherPlayer the player of the other peer
             */
            @Override
            void apply(@NotNull Game game, @NotNull Unit unit, int otherPlayer) {
                game.getUnitSpells().applyLockdown(unit, RunningGameScenario.INSTRUCTION_LIMIT);
            }
        },
        DEATH {
            /**
             * Changes the unit.
             *
             * @param game        the game
             * @param unit        the unit
             * @param otherPlayer the player of the other peer
             */
            @Override
            void apply(@NotNull Game game, @NotNull Unit unit, int otherPlayer) {
                game.getUnitLifecycle().kill(unit, RunningGameScenario.INSTRUCTION_LIMIT);
            }
        },
        GIFT {
            /**
             * Changes the unit.
             *
             * @param game        the game
             * @param unit        the unit
             * @param otherPlayer the player of the other peer
             */
            @Override
            void apply(@NotNull Game game, @NotNull Unit unit, int otherPlayer) {
                game.getUnitOwnership().giveUnit(unit, otherPlayer, RunningGameScenario.INSTRUCTION_LIMIT);
            }
        };

        /**
         * Changes the unit.
         *
         * @param game        the game
         * @param unit        the unit
         * @param otherPlayer the player of the other peer
         */
        abstract void apply(@NotNull Game game, @NotNull Unit unit, int otherPlayer);
    }

    /**
     * Holds a rollback session of two peers whose leading peer has a local interface.
     */
    private static final class CorrectionScenario {
        private final @NotNull ChangeRule rule;
        private final @NotNull UnitChange change;

        /**
         * The units that the leading peer selected at first, in its game.
         */
        private final @NotNull List<@NotNull Unit> selected;
        /**
         * The results of the leading peer's runs of the changing tick, in order.
         */
        private final @NotNull List<@NotNull Boolean> leadingRuns;

        /**
         * What the leading peer does before the reaction tick, or {@code null} for nothing or once it is done.
         */
        private @Nullable Runnable reaction;

        private final @NotNull SessionMapGameScenario session;
        private final @NotNull ConsoleModel console;
        private final @NotNull WorldInterface world;

        /**
         * Starts a {@link CorrectionScenario} instance and selects units of the leading peer.
         *
         * @param gameData the data of the installation
         * @param rule     whether the changing tick changes the first selected unit
         * @param change   the change of the unit
         * @throws IOException if the game cannot be started
         */
        private CorrectionScenario(@NotNull GameData gameData, @NotNull ChangeRule rule, @NotNull UnitChange change) throws IOException {
            Path mapPath = ExternalInput.INSTALLATION.resolveFile(ExternalInput.MAPS_FOLDER, MAP_NAME);
            DelayChoice choice = new DelayChoice(1, InputMode.ROLLBACK);

            this.rule   = rule;
            this.change = change;

            this.selected    = new ArrayList<>();
            this.leadingRuns = new ArrayList<>();

            this.reaction = null;

            this.session = SessionMapGameScenario.startMelee(gameData, mapPath, PLAYER_IDS, SEED, GAME_NAME, List.of(choice, choice),
                                                             (peer, runtime) -> runtime.getSimulation().addTickListener((engineGame, tick) -> {
                                                                 if (tick == CHANGING_TICK) {
                                                                     this.runChangingTick(peer, runtime.getGame());
                                                                 }
                                                             }));

            Game game = this.session.getGame(LEADING_PEER);
            LiveGame live = this.session.getLiveGame(LEADING_PEER);
            CommandSink sink = new EncodedCommandSink((player, typeId, payload) -> live.submit(typeId, payload));

            this.console = new ConsoleModel(new ScrGameView(game), new ScrPresentation(game));
            this.world   = new WorldInterface(this.console, sink, new ReplayCommandExecutor().getCommandTypes(), true, () -> 0L);

            game.getInterfaceLink().setLocalSelection(this.world);
            this.console.setOwnLocalSelection(live.getLocalPlayer());
            this.session.setStepAction(peer -> {
                if (peer == LEADING_PEER) {
                    this.updateConsole();
                    this.react();
                }
            });
            this.session.runTicks(SELECTION_TICK);

            Unit[] units = RunningGameScenario.findSelectableUnits(game, live.getLocalPlayer());

            this.selected.addAll(List.of(units).subList(0, SELECTED_COUNT));

            Assertions.assertEquals(CommandInput.Result.COMMAND, this.world.selectUnits(this.selected));
        }

        private void updateConsole() {
            this.console.update(this.session.getLiveGame(LEADING_PEER).getLocalPlayer(), CommandCard.Perspective.PLAYER, false, GAME_SPEED_SETTING,
                                REPLAY_SPEED);
        }

        /**
         * Runs the reaction of the leading peer once it reaches the reaction tick, before it knows of the first peer's alliance.
         */
        private void react() {
            Runnable action = this.reaction;

            if (action != null && this.session.getRuntime(LEADING_PEER).getSimulation().getTick() >= REACTION_TICK) {
                this.reaction = null;

                Assertions.assertEquals(1, this.leadingRuns.size(), "the changing tick ran once");

                action.run();
            }
        }

        /**
         * Changes the first unit of the leading peer's player if the rule says so.
         *
         * @param peer the peer whose game runs the tick
         * @param game the game
         */
        private void runChangingTick(int peer, @NotNull Game game) {
            int commandingPlayer = this.session.getLiveGame(COMMANDING_PEER).getLocalPlayer();
            int leadingPlayer = this.session.getLiveGame(LEADING_PEER).getLocalPlayer();
            PlayerRelations relations = game.getPlayerTable().getPlayerRelations();
            GameExecutionScope scope = game.getExecutionScope();

            Assertions.assertNotNull(relations);
            Assertions.assertNotNull(scope);

            boolean changed = this.rule.isChanged(relations.getAlliance(commandingPlayer, leadingPlayer) != 0);

            if (peer == LEADING_PEER) {
                this.leadingRuns.add(changed);
            }

            if (!changed) {
                return;
            }

            scope.beginCommandDispatch();

            try {
                this.change.apply(game, RunningGameScenario.findSelectableUnits(game, leadingPlayer)[0], commandingPlayer);
            } finally {
                scope.endCommandDispatch();
            }
        }

        /**
         * Assigns the selected units of the leading peer to the control group, then selects only the last one.
         */
        private void assignGroup() {
            Assertions.assertEquals(CommandInput.Result.COMMAND, this.world.handleControlGroupKey(CONTROL_GROUP, true, false, false, 0L));

            this.selectAgain(SELECTED_COUNT - 1);
        }

        private void recallGroup() {
            Assertions.assertEquals(CommandInput.Result.COMMAND, this.world.handleControlGroupKey(CONTROL_GROUP, false, false, false, 0L));
        }

        /**
         * Selects some of the units selected at first.
         *
         * @param firstUnit the position of the first unit; the others follow it
         */
        private void selectAgain(int firstUnit) {
            Assertions.assertEquals(CommandInput.Result.COMMAND, this.world.selectUnits(this.selected.subList(firstUnit, SELECTED_COUNT)));
        }

        /**
         * Runs both peers past the changing tick, which the leading peer runs before it knows of the first peer's alliance.
         *
         * @param reaction what the leading peer does before the reaction tick
         */
        private void play(@NotNull Runnable reaction) {
            this.reaction = reaction;

            boolean[] commanded = new boolean[1];

            this.session.runAhead(AHEAD_TICKS, round -> {
                if (!commanded[0] && this.session.getSharedHashes(COMMANDING_PEER).size() == CHANGING_TICK - COMMAND_LEAD_TICKS) {
                    commanded[0] = this.session.getLiveGame(COMMANDING_PEER).submit(ReplayCommandIds.ALLIANCE, ALLY_EVERY_PLAYER);
                }
            });
            this.session.runTicks(LAST_TICK);

            Assertions.assertTrue(commanded[0], "the first peer allied");
            Assertions.assertTrue(this.leadingRuns.size() > 1, "the changing tick ran again");
            Assertions.assertEquals(this.rule.isChanged(false), this.leadingRuns.getFirst(), "the first run did not know of the alliance");
            Assertions.assertEquals(this.rule.isChanged(true), this.leadingRuns.getLast(), "the repeated run knew of the alliance");
        }

        /**
         * Asserts that the selection of the leading peer's player holds some of the units selected at first in its local interface and in the game
         * of each peer.
         *
         * @param firstUnit the position of the first held unit among the units selected at first; the others follow it
         */
        private void assertSelectedFrom(int firstUnit) {
            int player = this.session.getLiveGame(LEADING_PEER).getLocalPlayer();
            List<Integer> expected = this.selected.stream().skip(firstUnit).map(Unit::getIndex).sorted().toList();

            Assertions.assertEquals(expected, collectSorted(this.world::getSelectedPoolIndex), "local selection");

            for (int peer = 0; peer < this.session.getPeerCount(); peer++) {
                UnitSelection selection = this.session.getGame(peer).requireSelection();

                Assertions.assertEquals(expected, collectSorted(position -> selection.getSelectedPoolIndex(player, position)),
                                        "synchronized selection of peer " + peer);
            }
        }

        /**
         * @return the types of the selection commands that the leading peer's player gave, in order
         */
        private @NotNull List<@NotNull Integer> findSelectionCommands() {
            List<Integer> types = new ArrayList<>();

            for (ReplayCommand command : this.session.getLiveGame(COMMANDING_PEER).getHistory()) {
                int type = command.getTypeId();

                if (command.getPlayerId() == PLAYER_IDS[LEADING_PEER] &&
                    (type == ReplayCommandIds.SELECT_121 || type == ReplayCommandIds.SELECT_ADD_121 || type == ReplayCommandIds.SELECT_REMOVE_121)) {
                    types.add(type);
                }
            }

            return types;
        }
    }

    /**
     * Collects the pool indices of the taken selection slots.
     *
     * @param slots the pool index of each slot
     * @return the pool indices in ascending order
     */
    private static @NotNull List<@NotNull Integer> collectSorted(@NotNull IntUnaryOperator slots) {
        return IntStream.range(0, UnitSelection.MAXIMUM_SELECTED).map(slots).filter(poolIndex -> poolIndex != 0).sorted().boxed().toList();
    }

    @Test
    void a_unit_that_leaves_the_selection_only_in_the_repeated_tick_is_removed_by_command() throws IOException {
        try (GameData gameData = GameData.loadFrom(LocalFolder.of(ExternalInput.INSTALLATION.getPath()), TestWorkUtils.getCompute())) {
            CorrectionScenario scenario = new CorrectionScenario(gameData, allied -> allied, UnitChange.LOCKDOWN);

            scenario.play(() -> {
            });

            scenario.assertSelectedFrom(1);
            Assertions.assertEquals(List.of(ReplayCommandIds.SELECT_121, ReplayCommandIds.SELECT_REMOVE_121), scenario.findSelectionCommands());
            scenario.session.assertSameEnd();
        }
    }

    @Test
    void a_unit_that_left_the_selection_only_in_the_first_run_leaves_the_local_selection() throws IOException {
        try (GameData gameData = GameData.loadFrom(LocalFolder.of(ExternalInput.INSTALLATION.getPath()), TestWorkUtils.getCompute())) {
            CorrectionScenario scenario = new CorrectionScenario(gameData, allied -> !allied, UnitChange.LOCKDOWN);

            scenario.play(() -> {
            });

            scenario.assertSelectedFrom(1);
            Assertions.assertEquals(List.of(ReplayCommandIds.SELECT_121, ReplayCommandIds.SELECT_REMOVE_121), scenario.findSelectionCommands());
            scenario.session.assertSameEnd();
        }
    }

    @Test
    void a_repeated_tick_with_the_same_selection_sends_no_command() throws IOException {
        try (GameData gameData = GameData.loadFrom(LocalFolder.of(ExternalInput.INSTALLATION.getPath()), TestWorkUtils.getCompute())) {
            CorrectionScenario scenario = new CorrectionScenario(gameData, allied -> true, UnitChange.LOCKDOWN);

            scenario.play(() -> {
            });

            scenario.assertSelectedFrom(1);
            Assertions.assertEquals(List.of(ReplayCommandIds.SELECT_121, ReplayCommandIds.SELECT_REMOVE_121), scenario.findSelectionCommands());
            scenario.session.assertSameEnd();
        }
    }

    @Test
    void a_recall_without_a_unit_that_the_repeated_tick_leaves_alone_shows_the_unit() throws IOException {
        try (GameData gameData = GameData.loadFrom(LocalFolder.of(ExternalInput.INSTALLATION.getPath()), TestWorkUtils.getCompute())) {
            CorrectionScenario scenario = new CorrectionScenario(gameData, allied -> !allied, UnitChange.LOCKDOWN);

            scenario.assignGroup();
            scenario.play(scenario::recallGroup);

            scenario.assertSelectedFrom(0);
            Assertions.assertEquals(List.of(ReplayCommandIds.SELECT_121, ReplayCommandIds.SELECT_121), scenario.findSelectionCommands());
            scenario.session.assertSameEnd();
        }
    }

    @Test
    void a_recalled_unit_that_the_repeated_tick_disables_leaves_the_local_selection() throws IOException {
        try (GameData gameData = GameData.loadFrom(LocalFolder.of(ExternalInput.INSTALLATION.getPath()), TestWorkUtils.getCompute())) {
            CorrectionScenario scenario = new CorrectionScenario(gameData, allied -> allied, UnitChange.LOCKDOWN);

            scenario.assignGroup();
            scenario.play(scenario::recallGroup);

            scenario.assertSelectedFrom(1);
            Assertions.assertEquals(List.of(ReplayCommandIds.SELECT_121, ReplayCommandIds.SELECT_121), scenario.findSelectionCommands());
            scenario.session.assertSameEnd();
        }
    }

    @Test
    void a_recalled_first_unit_that_the_repeated_tick_gives_away_leaves_the_local_selection() throws IOException {
        try (GameData gameData = GameData.loadFrom(LocalFolder.of(ExternalInput.INSTALLATION.getPath()), TestWorkUtils.getCompute())) {
            CorrectionScenario scenario = new CorrectionScenario(gameData, allied -> allied, UnitChange.GIFT);

            scenario.assignGroup();
            scenario.play(scenario::recallGroup);

            scenario.assertSelectedFrom(1);
            scenario.session.assertSameEnd();
        }
    }

    @Test
    void a_recall_after_a_tick_with_the_same_result_sends_no_selection() throws IOException {
        try (GameData gameData = GameData.loadFrom(LocalFolder.of(ExternalInput.INSTALLATION.getPath()), TestWorkUtils.getCompute())) {
            CorrectionScenario scenario = new CorrectionScenario(gameData, allied -> false, UnitChange.LOCKDOWN);

            scenario.assignGroup();
            scenario.play(scenario::recallGroup);

            scenario.assertSelectedFrom(0);
            Assertions.assertEquals(List.of(ReplayCommandIds.SELECT_121, ReplayCommandIds.SELECT_121), scenario.findSelectionCommands());
            scenario.session.assertSameEnd();
        }
    }

    @Test
    void a_clicked_unit_that_dies_in_the_repeated_tick_leaves_the_local_selection() throws IOException {
        try (GameData gameData = GameData.loadFrom(LocalFolder.of(ExternalInput.INSTALLATION.getPath()), TestWorkUtils.getCompute())) {
            CorrectionScenario scenario = new CorrectionScenario(gameData, allied -> allied, UnitChange.DEATH);

            scenario.selectAgain(SELECTED_COUNT - 1);
            scenario.play(() -> scenario.selectAgain(0));

            scenario.assertSelectedFrom(1);
            Assertions.assertEquals(List.of(ReplayCommandIds.SELECT_121, ReplayCommandIds.SELECT_121, ReplayCommandIds.SELECT_121),
                                    scenario.findSelectionCommands());
            scenario.session.assertSameEnd();
        }
    }

    @Test
    void a_right_click_after_a_repeated_tick_is_sent() throws IOException {
        try (GameData gameData = GameData.loadFrom(LocalFolder.of(ExternalInput.INSTALLATION.getPath()), TestWorkUtils.getCompute())) {
            CorrectionScenario scenario = new CorrectionScenario(gameData, allied -> false, UnitChange.LOCKDOWN);

            scenario.play(() -> {
            });

            Unit unit = scenario.selected.getFirst();

            Assertions.assertFalse(scenario.console.isLocalSelection());
            Assertions.assertEquals(CommandInput.Result.COMMAND,
                                    scenario.world.handleMinimapRightClick(unit.getPositionX(), unit.getPositionY(), false));
        }
    }
}
