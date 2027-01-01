package org.fogofwarlabs.sc4j.scr.client.ui.input;

import org.fogofwarlabs.sc4j.base.file.LocalFile;
import org.fogofwarlabs.sc4j.base.file.LocalFolder;
import org.fogofwarlabs.sc4j.engine.command.CommandSink;
import org.fogofwarlabs.sc4j.scr.client.ClientSession;
import org.fogofwarlabs.sc4j.scr.client.ClientSessionScenario;
import org.fogofwarlabs.sc4j.scr.client.ui.command.CommandCard;
import org.fogofwarlabs.sc4j.scr.client.ui.command.CommandInput;
import org.fogofwarlabs.sc4j.scr.client.ui.command.EncodedCommandSink;
import org.fogofwarlabs.sc4j.scr.client.ui.console.ConsoleModel;
import org.fogofwarlabs.sc4j.scr.client.world.ScrGameView;
import org.fogofwarlabs.sc4j.scr.client.world.ScrPresentation;
import org.fogofwarlabs.sc4j.scr.content.ScrOrderIds;
import org.fogofwarlabs.sc4j.scr.content.ScrUnitIds;
import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.core.test.TestWorkUtils;
import org.fogofwarlabs.sc4j.scr.data.format.terrain.TerrainTileset;
import org.fogofwarlabs.sc4j.scr.game.frame.GameExecutionScope;
import org.fogofwarlabs.sc4j.scr.game.frame.GameSpeed;
import org.fogofwarlabs.sc4j.scr.game.order.UnitSelection;
import org.fogofwarlabs.sc4j.scr.game.player.LocalPlayerIds;
import org.fogofwarlabs.sc4j.scr.game.replay.ReplayCommandExecutor;
import org.fogofwarlabs.sc4j.scr.game.session.setup.MeleeGameSetup;
import org.fogofwarlabs.sc4j.scr.game.sprite.Sprite;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.test.RunningGameScenario;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.region.LocalInterfaceState;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitPool;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitQueries;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;

/**
 * Verifies in a live melee game that a unit the game takes out of the local selection also leaves the player's synchronized selection.
 */
@RequiresInstallation
final class SelectionRemovalTest {
    private static final @NotNull String MAP = "(2)Bottleneck.scm";
    private static final @NotNull String PLAYER_NAME = "tester";
    private static final @NotNull String PLAYER_RACE = "terran";
    private static final @NotNull String COMPUTER_RACE = "zerg";
    private static final int START_SLOT = 0;
    private static final int GAME_SPEED_SETTING = 4;
    private static final int REPLAY_SPEED = 1;

    private static final int SETTLE_FRAMES = 2;
    private static final int COMMAND_FRAMES = 3;
    /**
     * The most frames a building takes to lift off or to land.
     */
    private static final int FLIGHT_FRAMES = 300;

    /**
     * The positions of the created units, from the local Command Center toward the map center.
     */
    private static final int BUILDING_OFFSET_X = 160;
    private static final int BUILDING_OFFSET_Y = 96;
    private static final int FIRST_UNIT_OFFSET_X = 0;
    private static final int SECOND_UNIT_OFFSET_X = 48;
    private static final int THIRD_UNIT_OFFSET_X = -48;
    private static final int UNIT_OFFSET_Y = 224;

    private static final int CENTER_DIVISOR = 2;

    private static final int CONTROL_GROUP = 5;

    /**
     * The comparison mask of a player slot that sees no tile of the map.
     */
    private static final int UNSEEING_PLAYER_MASK = 0x80;

    /**
     * Holds a live melee game of a Terran local player with the local interface that shows and commands it.
     */
    private static final class MeleeInterface implements AutoCloseable {
        private final @NotNull ClientSession session;
        private final @NotNull Game game;
        private final @NotNull ConsoleModel console;
        private final @NotNull WorldInterface world;

        /**
         * Starts a {@link MeleeInterface} instance and runs its first frames.
         *
         * @throws IOException if the game cannot be started
         */
        private MeleeInterface() throws IOException {
            LocalFolder installationDirectory = LocalFolder.of(ExternalInput.INSTALLATION.getPath());
            LocalFile map = LocalFile.of(ExternalInput.INSTALLATION.resolveFile(ExternalInput.MAPS_FOLDER, MAP));
            MeleeGameSetup setup = MeleeGameSetup.load(map, PLAYER_NAME, PLAYER_RACE, COMPUTER_RACE, START_SLOT, GameSpeed.FASTEST);

            this.session = ClientSession.startMelee(TestWorkUtils.getScope(), installationDirectory, map, setup, ClientSessionScenario.GAME_SEED, null);

            this.session.getCamera().setViewportSize(RunningGameScenario.VIEWPORT_WIDTH, RunningGameScenario.VIEWPORT_HEIGHT);
            this.session.startReplay();

            this.game    = this.session.getGame();
            this.console = new ConsoleModel(new ScrGameView(this.game), new ScrPresentation(this.game));

            CommandSink sink = new EncodedCommandSink(this.session::submitLocalCommand);

            this.world = new WorldInterface(this.console, sink, new ReplayCommandExecutor().getCommandTypes(), true, () -> 0L);

            this.game.getInterfaceLink().setLocalSelection(this.world);
            this.console.setOwnLocalSelection(this.session.getLocalPlayer());
            this.stepFrames(SETTLE_FRAMES);
        }

        private void stepFrames(int frames) {
            for (int frame = 0; frame < frames; frame++) {
                this.session.stepFrame(false);
                this.console.changeOwnLocalPlayer(this.session.getLocalPlayer());
                this.console.update(this.session.getLocalPlayer(), CommandCard.Perspective.PLAYER, true, GAME_SPEED_SETTING, REPLAY_SPEED);
            }
        }

        /**
         * Runs a change of the game inside a command dispatch.
         *
         * @param change the change
         */
        private void run(@NotNull Runnable change) {
            GameExecutionScope scope = this.game.getExecutionScope();

            Assertions.assertNotNull(scope);

            scope.beginCommandDispatch();

            try {
                change.run();
            } finally {
                scope.endCommandDispatch();
            }
        }

        /**
         * Creates a completed unit at an offset from the local Command Center toward the map center.
         *
         * @param unitType the unit type
         * @param owner    the owning player
         * @param offsetX  the horizontal offset in map pixels
         * @param offsetY  the vertical offset in map pixels
         * @return the created unit
         */
        private @NotNull Unit createUnit(int unitType, int owner, int offsetX, int offsetY) {
            Unit commandCenter = this.findCommandCenter();
            Unit[] created = new Unit[1];

            this.run(() -> created[0] = RunningGameScenario.createUnit(this.game,
                                                                       unitType,
                                                                       offsetTowardCenter(commandCenter.getPositionX(), offsetX,
                                                                                          this.game.getMap().getWidth()),
                                                                       offsetTowardCenter(commandCenter.getPositionY(), offsetY,
                                                                                          this.game.getMap().getHeight()),
                                                                       owner));

            return created[0];
        }

        private @NotNull Unit findCommandCenter() {
            UnitPool pool = this.game.getUnitSystem().requireUnitPool();

            for (int index = 1; index <= pool.getCapacity(); index++) {
                if (pool.isAllocated(index) && pool.getUnit(index).getOwnerIndex() == this.session.getLocalPlayer() &&
                    pool.getUnit(index).getUnitId() == ScrUnitIds.TERRAN_COMMAND_CENTER) {
                    return pool.getUnit(index);
                }
            }

            return Assertions.fail("The local player has no Command Center.");
        }

        /**
         * Orders a building to lift off or to land and runs frames until it stands or flies.
         *
         * @param building  the building
         * @param order     the lift-off or landing order
         * @param positionX the horizontal order target
         * @param positionY the vertical order target
         * @param grounded  whether the order puts the building on the ground
         */
        private void fly(@NotNull Unit building, int order, int positionX, int positionY, boolean grounded) {
            this.run(() -> this.game.getOrders().issue(building, order, null, positionX, positionY, ScrUnitIds.NONE, false,
                                                       RunningGameScenario.INSTRUCTION_LIMIT));

            for (int frame = 0; frame < FLIGHT_FRAMES && UnitQueries.isGroundedBuilding(building) != grounded; frame++) {
                this.stepFrames(1);
            }

            Assertions.assertEquals(grounded, UnitQueries.isGroundedBuilding(building));
        }

        /**
         * Selects units through the interface and runs the frames until the game has executed the command.
         *
         * @param units the units, in selection order
         */
        private void select(@NotNull Unit @NotNull ... units) {
            Assertions.assertEquals(CommandInput.Result.COMMAND, this.world.selectUnits(List.of(units)));

            this.stepFrames(COMMAND_FRAMES);
            this.assertSelected(units);
        }

        /**
         * Asserts that the local selection, the selection the panels show and the synchronized selection of the player hold the same units.
         *
         * @param units the expected units, in selection order
         */
        private void assertSelected(@NotNull Unit @NotNull ... units) {
            LocalInterfaceState localInterface = this.game.getInterfaceLink().getLocalInterface();
            UnitSelection synchronizedSelection = this.game.requireSelection();

            Assertions.assertEquals(units.length, localInterface.getInterfaceUnitCount());

            for (int slot = 0; slot < UnitSelection.MAXIMUM_SELECTED; slot++) {
                int expected = slot < units.length ? units[slot].getIndex() : 0;

                Assertions.assertEquals(expected, this.world.getSelectedPoolIndex(slot), "local selection slot " + slot);
                Assertions.assertEquals(expected, localInterface.getInterfaceSelectedPoolIndex(slot), "panel slot " + slot);
                Assertions.assertEquals(expected, synchronizedSelection.getSelectedPoolIndex(this.session.getLocalPlayer(), slot),
                                        "synchronized selection slot " + slot);
            }
        }

        /**
         * Closes the session.
         *
         * @throws IOException if the session cannot be closed
         */
        @Override
        public void close() throws IOException {
            this.session.close();
        }
    }

    /**
     * Moves a coordinate by an offset toward the center of the map.
     *
     * @param position  the coordinate in map pixels
     * @param offset    the offset in map pixels
     * @param tileCount the map size in tiles along the axis
     * @return the moved coordinate
     */
    private static int offsetTowardCenter(int position, int offset, int tileCount) {
        return position < tileCount * TerrainTileset.TILE_SIZE / CENTER_DIVISOR ? position + offset : position - offset;
    }

    @Test
    void a_building_that_lands_should_leave_the_selected_group() throws IOException {
        try (MeleeInterface melee = new MeleeInterface()) {
            int player = melee.session.getLocalPlayer();
            Unit barracks = melee.createUnit(ScrUnitIds.TERRAN_BARRACKS, player, BUILDING_OFFSET_X, BUILDING_OFFSET_Y);
            Unit marine = melee.createUnit(ScrUnitIds.TERRAN_MARINE, player, FIRST_UNIT_OFFSET_X, UNIT_OFFSET_Y);
            int landingX = barracks.getPositionX();
            int landingY = barracks.getPositionY();

            melee.fly(barracks, ScrOrderIds.BUILDING_LIFTOFF, landingX, landingY, false);
            melee.select(barracks, marine);
            melee.fly(barracks, ScrOrderIds.BUILDING_LAND, landingX, landingY, true);
            melee.stepFrames(COMMAND_FRAMES);

            melee.assertSelected(marine);
        }
    }

    @Test
    void a_drone_that_morphs_into_a_building_should_leave_the_selected_group() throws IOException {
        try (MeleeInterface melee = new MeleeInterface()) {
            int player = melee.session.getLocalPlayer();
            Unit first = melee.createUnit(ScrUnitIds.ZERG_DRONE, player, FIRST_UNIT_OFFSET_X, UNIT_OFFSET_Y);
            Unit second = melee.createUnit(ScrUnitIds.ZERG_DRONE, player, SECOND_UNIT_OFFSET_X, UNIT_OFFSET_Y);
            Unit third = melee.createUnit(ScrUnitIds.ZERG_DRONE, player, THIRD_UNIT_OFFSET_X, UNIT_OFFSET_Y);

            melee.select(first, second, third);
            melee.run(() -> melee.game.getUnitMorphing().morph(second, ScrUnitIds.ZERG_EXTRACTOR, RunningGameScenario.INSTRUCTION_LIMIT));
            melee.stepFrames(COMMAND_FRAMES);

            melee.assertSelected(first, third);
        }
    }

    @Test
    void a_disabled_unit_should_leave_the_selected_group() throws IOException {
        try (MeleeInterface melee = new MeleeInterface()) {
            int player = melee.session.getLocalPlayer();
            Unit first = melee.createUnit(ScrUnitIds.TERRAN_VULTURE, player, FIRST_UNIT_OFFSET_X, UNIT_OFFSET_Y);
            Unit second = melee.createUnit(ScrUnitIds.TERRAN_VULTURE, player, SECOND_UNIT_OFFSET_X, UNIT_OFFSET_Y);

            melee.select(first, second);
            melee.run(() -> melee.game.getUnitSpells().applyLockdown(first, RunningGameScenario.INSTRUCTION_LIMIT));
            melee.stepFrames(COMMAND_FRAMES);

            melee.assertSelected(second);

            // A unit that is selected alone stays selected.
            melee.run(() -> melee.game.getUnitSpells().applyLockdown(second, RunningGameScenario.INSTRUCTION_LIMIT));
            melee.stepFrames(COMMAND_FRAMES);

            melee.assertSelected(second);
        }
    }

    @Test
    void a_unit_should_leave_the_selected_group_in_the_tick_that_changes_the_local_player() throws IOException {
        try (MeleeInterface melee = new MeleeInterface()) {
            int player = melee.session.getLocalPlayer();
            Unit first = melee.createUnit(ScrUnitIds.TERRAN_VULTURE, player, FIRST_UNIT_OFFSET_X, UNIT_OFFSET_Y);
            Unit second = melee.createUnit(ScrUnitIds.TERRAN_VULTURE, player, SECOND_UNIT_OFFSET_X, UNIT_OFFSET_Y);
            LocalPlayerIds localPlayerIds = melee.game.getInterfaceLink().getLocalPlayerIds();

            melee.select(first, second);
            localPlayerIds.setLocalPlayer(1 - player);
            melee.stepFrames(1);
            melee.run(() -> {
                localPlayerIds.setLocalPlayer(player);
                melee.world.removeUnitWithCommand(first);
            });
            melee.stepFrames(COMMAND_FRAMES);

            melee.assertSelected(second);
        }
    }

    @Test
    void a_recall_of_a_group_of_loaded_units_keeps_the_selection_and_the_group() throws IOException {
        try (MeleeInterface melee = new MeleeInterface()) {
            int player = melee.session.getLocalPlayer();
            Unit dropship = melee.createUnit(ScrUnitIds.TERRAN_DROPSHIP, player, FIRST_UNIT_OFFSET_X, UNIT_OFFSET_Y);
            Unit first = melee.createUnit(ScrUnitIds.TERRAN_MARINE, player, SECOND_UNIT_OFFSET_X, UNIT_OFFSET_Y);
            Unit second = melee.createUnit(ScrUnitIds.TERRAN_MARINE, player, THIRD_UNIT_OFFSET_X, UNIT_OFFSET_Y);
            UnitSelection selection = melee.game.requireSelection();

            melee.select(first, second);

            Assertions.assertEquals(CommandInput.Result.COMMAND, melee.world.handleControlGroupKey(CONTROL_GROUP, true, false, false, 0L));

            melee.stepFrames(COMMAND_FRAMES);
            melee.run(() -> {
                melee.game.getUnitTransport().load(dropship, first, RunningGameScenario.INSTRUCTION_LIMIT);
                melee.game.getUnitTransport().load(dropship, second, RunningGameScenario.INSTRUCTION_LIMIT);
            });
            melee.select(dropship);

            int firstHandle = selection.getControlGroupHandle(player, CONTROL_GROUP, 0);
            int secondHandle = selection.getControlGroupHandle(player, CONTROL_GROUP, 1);

            Assertions.assertEquals(CommandInput.Result.IGNORED, melee.world.handleControlGroupKey(CONTROL_GROUP, false, false, false, 0L));

            melee.stepFrames(COMMAND_FRAMES);

            melee.assertSelected(dropship);
            Assertions.assertNotEquals(0, secondHandle, "the group holds both units");
            Assertions.assertEquals(firstHandle, selection.getControlGroupHandle(player, CONTROL_GROUP, 0));
            Assertions.assertEquals(secondHandle, selection.getControlGroupHandle(player, CONTROL_GROUP, 1));
        }
    }

    @Test
    void a_unit_that_leaves_the_vision_should_leave_the_selection() throws IOException {
        try (MeleeInterface melee = new MeleeInterface()) {
            Unit enemy = melee.createUnit(ScrUnitIds.ZERG_DRONE, 1 - melee.session.getLocalPlayer(), FIRST_UNIT_OFFSET_X, UNIT_OFFSET_Y);

            melee.stepFrames(SETTLE_FRAMES);
            melee.select(enemy);
            melee.run(() -> {
                enemy.requireSprite().setVisibilityFlags(Sprite.VISIBLE_TO_ALL_PLAYERS);
                melee.game.getSpriteVisibility().update(enemy, melee.game.getMap(), UNSEEING_PLAYER_MASK);
            });
            melee.stepFrames(COMMAND_FRAMES);

            melee.assertSelected();
        }
    }
}
