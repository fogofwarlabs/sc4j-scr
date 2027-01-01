package org.fogofwarlabs.sc4j.scr.game.trigger.eud;

import org.fogofwarlabs.sc4j.base.file.LocalFile;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshot;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayFile;
import org.fogofwarlabs.sc4j.scr.game.NetworkReplayScenario;
import org.fogofwarlabs.sc4j.scr.game.map.MapStringSection;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerColorRows;
import org.fogofwarlabs.sc4j.scr.game.replay.GameSourceFile;
import org.fogofwarlabs.sc4j.scr.game.replay.ReplayRuntime;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.test.*;
import org.fogofwarlabs.sc4j.scr.game.trigger.ScrTriggerContext;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.unit.ClassicUnitTableRegion;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Verifies the memory view of a game ({@link Game#getMemoryView()}): the temporary address space does not change the game, has the values of the
 * current tick, refuses the regions it does not contain and is replaced by the address space that the game creates.
 */
@RequiresInstallation
@ExtendWith(GameResourcesExtension.class)
final class GameMemoryViewTest {
    private static final long ADDRESS_END = 0x1_0000_0000L;

    private static final int FRAME_COUNTER = ClassicAddressSpace.GAME_DATA_ADDRESS + GameStructureView.FRAME_OFFSET;
    private static final int PLAYER_TYPES = ClassicAddressSpace.GAME_DATA_ADDRESS + GameStructureView.PLAYER_TYPES_OFFSET;
    private static final int COLOR_ROWS = ClassicAddressSpace.GAME_DATA_ADDRESS + 0x2C86;
    /**
     * A field of the first unit entry whose access fails the game.
     */
    private static final int FAILING_UNIT_FIELD = ClassicUnitTableRegion.BASE + 0x74;
    /**
     * The GRP pointer table of the emulation's own storage.
     */
    private static final int EMULATOR_STORAGE = 0x51CED0;

    private static final int RESTORED_TICKS = 8;
    /**
     * The maximum number of ticks that a test runs until a change.
     */
    private static final int MAXIMUM_TICKS = 200;

    /**
     * A pattern that does not occur in the memory of a game. A search for it reads every region.
     */
    private static final byte @NotNull [] ABSENT_PATTERN = "no memory of a game holds this text".getBytes(StandardCharsets.US_ASCII);

    /**
     * Starts the melee replay, whose game never creates an EUD address space of its own, and runs it to its start frame.
     */
    private static @NotNull ReplayRuntime startMelee(@NotNull InstallationTestResources resources) throws IOException {
        return RunningGameScenario.startClientReplay(resources.getGameData(), GameTestResources.REPLAY_PVP_FORTRESS);
    }

    /**
     * Starts the EUD replay as a client with the installed game executable plays it back, before its first frame.
     */
    private static @NotNull ReplayRuntime startEud(@NotNull InstallationTestResources resources) throws IOException {
        Path replay = GameTestResources.getPath(GameTestResources.REPLAY_EUD_WORM_GROWING);
        byte[] contents = Files.readAllBytes(replay);
        ReplayRuntime runtime = RunningGameScenario.createRuntime(ReplayFile.parse(contents), resources.getGameData());

        NetworkReplayScenario.copyCodeConstants(runtime.getGame(), resources.getGamePath());
        NetworkReplayScenario.prepare(runtime.getGame());
        runtime.setSourceFile(GameSourceFile.create(LocalFile.of(replay), contents));
        runtime.start(0);

        Assertions.assertNull(runtime.getFailure());

        return runtime;
    }

    private static @NotNull ScrTriggerContext requireTriggers(@NotNull Game game) {
        ScrTriggerContext triggers = game.getTriggerContext();

        Assertions.assertNotNull(triggers);

        return triggers;
    }

    /**
     * Runs a game until its triggers created its EUD address space.
     */
    private static void runToOwnSpace(@NotNull ReplayRuntime runtime) {
        ScrTriggerContext triggers = requireTriggers(runtime.getGame());

        for (int tick = 0; tick < MAXIMUM_TICKS && triggers.findAddressSpace() == null; tick++) {
            Assertions.assertTrue(runtime.step(0));
        }

        Assertions.assertNotNull(triggers.findAddressSpace());
    }

    private static int readDword(@NotNull ClassicMemoryReader view, int address) {
        byte[] bytes = new byte[Integer.BYTES];

        Assertions.assertEquals(bytes.length, view.read(address, bytes, 0, bytes.length));

        return ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).getInt();
    }

    /**
     * Reads the free-list heads of the pools from a view.
     */
    private static @NotNull List<@NotNull Integer> readPoolHeads(@NotNull ClassicMemoryReader view, @NotNull Game game) {
        return ClassicPoolHeads.create(game).getRegions().stream().map(head -> readDword(view, head.getBase())).toList();
    }

    /**
     * Computes the free-list heads of the pools from the pools.
     */
    private static @NotNull List<@NotNull Integer> computePoolHeads(@NotNull Game game) {
        return ClassicPoolHeads.create(game).getRegions().stream().map(head -> head.readDword(0)).toList();
    }

    private static int getFirstTriggerNode(@NotNull Game game) {
        MapStringSection strings = game.getInterfaceLink().getMessageLines().getMapStringSection();

        return ClassicDynamicRegionsUtils.getFirstTriggerNodeBase(strings == null ? 0 : strings.getSize());
    }


    @Test
    void get_memory_view_and_its_reads_should_not_change_the_state_or_the_snapshot(@NotNull InstallationTestResources resources) throws IOException {
        for (ReplayRuntime runtime : List.of(startMelee(resources), startEud(resources))) {
            Game game = runtime.getGame();
            long hash = game.getEngineGame().computeStateHash();
            byte[] snapshot = SystemSnapshotScenario.writeSnapshot(StateSnapshot.capture(game.getEngineGame()));

            Assertions.assertFalse(game.getGameContext().hasContextSnapshots());

            ClassicMemoryReader view = game.getMemoryView();

            Assertions.assertEquals(-1, view.find(ABSENT_PATTERN, 0, ADDRESS_END));
            Assertions.assertNotEquals(0, readDword(view, PLAYER_TYPES), "the view contains the game-start snapshots");
            Assertions.assertFalse(game.getGameContext().hasContextSnapshots());
            Assertions.assertNull(requireTriggers(game).findAddressSpace());
            Assertions.assertEquals(hash, game.getEngineGame().computeStateHash());
            Assertions.assertArrayEquals(snapshot, SystemSnapshotScenario.writeSnapshot(StateSnapshot.capture(game.getEngineGame())));
        }
    }

    @Test
    void get_memory_view_should_contain_the_player_color_rows_created_later(@NotNull InstallationTestResources resources) throws IOException {
        Game game = startMelee(resources).getGame();
        byte[] shown = new byte[PlayerColorRows.SIZE];

        Assertions.assertEquals(shown.length, game.getMemoryView().read(COLOR_ROWS, shown, 0, shown.length));

        PlayerColorRows rows = game.getPlayerTable().getPlayerColorRows();
        byte[] filled = new byte[PlayerColorRows.SIZE];

        Assertions.assertNotNull(rows);

        for (int offset = 0; offset < filled.length; offset++) {
            filled[offset] = (byte) rows.readByte(offset);
        }

        Assertions.assertArrayEquals(filled, shown);
    }

    @Test
    void get_memory_view_should_have_the_current_values_after_a_tick_and_a_restore(@NotNull InstallationTestResources resources) throws IOException {
        ReplayRuntime runtime = startMelee(resources);
        Game game = runtime.getGame();
        List<Integer> firstHeads = readPoolHeads(game.getMemoryView(), game);
        int firstFrame = game.getCurrentFrame();
        StateSnapshot start = StateSnapshot.capture(game.getEngineGame());

        Assertions.assertEquals(computePoolHeads(game), firstHeads);

        for (int tick = 0; tick < MAXIMUM_TICKS && (tick < RESTORED_TICKS || computePoolHeads(game).equals(firstHeads)); tick++) {
            Assertions.assertTrue(runtime.step(0));
            Assertions.assertEquals(game.getCurrentFrame(), readDword(game.getMemoryView(), FRAME_COUNTER));
            Assertions.assertEquals(computePoolHeads(game), readPoolHeads(game.getMemoryView(), game));
        }

        Assertions.assertNotEquals(firstHeads, readPoolHeads(game.getMemoryView(), game), "the free-list heads change within the tick limit");

        start.restore(game.getEngineGame());

        Assertions.assertEquals(firstFrame, readDword(game.getMemoryView(), FRAME_COUNTER));
        Assertions.assertEquals(firstHeads, readPoolHeads(game.getMemoryView(), game));
    }

    @Test
    void find_refusal_should_distinguish_readable_addresses_from_eud_failures(@NotNull InstallationTestResources resources) throws IOException {
        ClassicMemoryReader view = startMelee(resources).getGame().getMemoryView();

        Assertions.assertNull(view.findRefusal(ClassicUnitTableRegion.BASE + Integer.BYTES));
        Assertions.assertEquals(ClassicMemoryRefusal.EUD_FAILURE, view.findRefusal(FAILING_UNIT_FIELD));
        Assertions.assertEquals(ClassicMemoryRefusal.EUD_FAILURE, view.findRefusal(ProvidedMemorySource.BASE));
        Assertions.assertNull(view.findRefusal(EMULATOR_STORAGE));
    }

    @Test
    void the_address_space_of_the_game_replaces_the_temporary_one(@NotNull InstallationTestResources resources) throws IOException {
        ReplayRuntime runtime = startEud(resources);
        Game game = runtime.getGame();
        int triggerNode = getFirstTriggerNode(game);
        ClassicMemoryReader temporary = game.getMemoryView();

        Assertions.assertEquals(ClassicMemoryRefusal.UNSUPPORTED, temporary.findRefusal(triggerNode));
        Assertions.assertEquals(ClassicMemoryRefusal.UNSUPPORTED, temporary.findRefusal(ClassicStormArchives.HEAD_BASE));

        runToOwnSpace(runtime);

        ClassicMemoryReader own = game.getMemoryView();

        Assertions.assertNull(own.findRefusal(triggerNode));
        Assertions.assertNull(own.findRefusal(ClassicStormArchives.HEAD_BASE));
        Assertions.assertEquals(game.getCurrentFrame(), readDword(own, FRAME_COUNTER));
    }

    @Test
    void plugins_receive_only_the_address_space_of_the_game(@NotNull InstallationTestResources resources) throws Throwable {
        MemoryReadingPluginSource.Counting counting = new MemoryReadingPluginSource.Counting(true);

        MemoryReadingPluginSource.count(counting, () -> {
            ReplayRuntime runtime = startEud(resources);

            Assertions.assertEquals(runtime.getGame().getCurrentFrame(), readDword(runtime.getGame().getMemoryView(), FRAME_COUNTER));
            Assertions.assertEquals(0, counting.getAddressSpaces());

            runToOwnSpace(runtime);

            Assertions.assertEquals(1, counting.getAddressSpaces());
        });
    }

    @Test
    void memory_of_sources_is_refused_until_the_game_creates_its_address_space(@NotNull InstallationTestResources resources) throws Throwable {
        ProvidedMemorySource.run(() -> {
            ReplayRuntime runtime = startEud(resources);
            ClassicMemoryReader temporary = runtime.getGame().getMemoryView();

            Assertions.assertEquals(ClassicMemoryRefusal.UNSUPPORTED, temporary.findRefusal(ProvidedMemorySource.BASE));
            Assertions.assertEquals(ClassicMemoryRefusal.UNSUPPORTED, temporary.findRefusal(EMULATOR_STORAGE));
            Assertions.assertEquals(runtime.getGame().getCurrentFrame(), readDword(temporary, FRAME_COUNTER));

            runToOwnSpace(runtime);

            ClassicMemoryReader own = runtime.getGame().getMemoryView();

            Assertions.assertNull(own.findRefusal(ProvidedMemorySource.BASE));
            Assertions.assertNull(own.findRefusal(EMULATOR_STORAGE));
        });
    }
}
