package org.fogofwarlabs.sc4j.scr.game.trigger.eud;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.file.LocalFile;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshot;
import org.fogofwarlabs.sc4j.scr.content.ScrUnitIds;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.game.frame.GameSpeed;
import org.fogofwarlabs.sc4j.scr.game.map.MapStringSection;
import org.fogofwarlabs.sc4j.scr.game.replay.ReplayRuntime;
import org.fogofwarlabs.sc4j.scr.game.session.LiveGame;
import org.fogofwarlabs.sc4j.scr.game.session.setup.MeleeGameSetup;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.test.*;
import org.fogofwarlabs.sc4j.scr.game.trigger.ScrTriggerContext;
import org.fogofwarlabs.sc4j.scr.game.trigger.TriggerModifiers;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.region.ClassicHostValueRegion;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.region.ClassicReplayFlagRegion;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.region.ClassicStatTextRegion;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.region.ClassicStorageRegion;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.unit.ClassicUnitTableRegion;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Verifies the writes into the memory of a game ({@link Game#writeMemory}): their effect equals that of EUD triggers, equal writes give equal states,
 * and a refused write names its reason and address.
 */
@RequiresInstallation
@ExtendWith(GameResourcesExtension.class)
final class GameMemoryWriteTest {
    private static final @NotNull String PLAYER_NAME = "player";
    private static final int SEED = 0x1234;

    private static final int MINERALS = 0x57F0F0;
    private static final int SWITCHES = 0x58DC40;
    private static final int FIRST_ACTIVE_UNIT = 0x628430;

    /**
     * The view position in tiles, and the map size after it.
     */
    private static final int VIEW_TILES = 0x57F1D0;
    private static final int MAP_SIZE = 0x57F1D4;
    /**
     * The BYTE of the next message line. Its region ends after it.
     */
    private static final int MESSAGE_CURSOR = 0x640B58;
    /**
     * The GRP pointer table of the emulation's own storage, which ignores writes.
     */
    private static final int GRP_TABLE = 0x51CED0;
    /**
     * An address outside the native regions, for storage and, after it, for a value that refuses its writes.
     */
    private static final int ADDED_STORAGE = 0x0F000000;
    private static final int REFUSING_VALUE = ADDED_STORAGE + Integer.BYTES;
    /**
     * The key states whose DWORDs show the live keys and ignore writes.
     */
    private static final int LIVE_KEYS = 0x596A48;

    private static final int HIT_POINTS_FIELD = 0x08;
    private static final int SUBUNIT_FIELD = 0x70;
    /**
     * The field after {@link #SUBUNIT_FIELD}, whose access fails the game.
     */
    private static final int FAILING_FIELD = 0x74;
    /**
     * The timer DWORD whose write also stores the next DWORD.
     */
    private static final int TIMER_FIELD = 0xE0;
    private static final int TYPE_FIELD = 0x64;
    /**
     * The WORD of the order target type, the only value of its DWORD.
     */
    private static final int ORDER_TARGET_TYPE_FIELD = 0x50;
    /**
     * The DWORD that holds one byte of a unit that is neither a Pylon nor a building with a rally point.
     */
    private static final int KIND_FIELD = 0xF8;
    /**
     * The DWORD that holds a value of a worker and of a mineral field, but none of a Marine.
     */
    private static final int GATHERER_FIELD = 0xD8;

    private static final int AMOUNT = 12_345;
    private static final int HIT_POINTS = 5 * 256;
    private static final int WRITTEN_MAP_WIDTH = 64;
    private static final int TEXT_OFFSET = 0x1001;

    private static final int TICKS = 30;
    /**
     * The number of ticks after which the first pass of the triggers has created the address space.
     */
    private static final int FIRST_PASS_TICKS = 2;

    /**
     * Starts a game with EUD triggers, before its first tick.
     */
    private static @NotNull ReplayRuntime startEud(@NotNull InstallationTestResources resources, boolean networkGame) throws IOException {
        Path map = GameTestResources.getPath(GameTestResources.MAP_EUD_COMPUTER);
        LiveGame live = new LiveGame(MeleeGameSetup.loadUseMapSettings(LocalFile.of(map), PLAYER_NAME, "terran", 0, GameSpeed.FASTEST), SEED);

        return LiveMapGameScenario.startLive(resources.getGameData(), live, map, networkGame);
    }

    /**
     * Starts a single-player game with EUD triggers and runs it through the first pass of the triggers, which creates its address space.
     */
    private static @NotNull ReplayRuntime startEudWithSpace(@NotNull InstallationTestResources resources) throws IOException {
        ReplayRuntime runtime = startEud(resources, false);

        for (int tick = 0; tick < FIRST_PASS_TICKS; tick++) {
            Assertions.assertTrue(runtime.step(0));
        }

        Assertions.assertNotNull(requireTriggers(runtime.getGame()).findAddressSpace());

        return runtime;
    }

    private static @NotNull ScrTriggerContext requireTriggers(@NotNull Game game) {
        ScrTriggerContext triggers = game.getTriggerContext();

        Assertions.assertNotNull(triggers);

        return triggers;
    }

    private static byte @NotNull [] createBytes(int... values) {
        ByteBuffer bytes = ByteBuffer.allocate(values.length * Integer.BYTES).order(ByteOrder.LITTLE_ENDIAN);

        for (int value : values) {
            bytes.putInt(value);
        }

        return bytes.array();
    }

    private static byte @NotNull [] read(@NotNull Game game, int address, int length) {
        byte[] bytes = new byte[length];

        Assertions.assertEquals(length, game.getMemoryView().read(address, bytes, 0, length), () -> String.format("0x%08X", address));

        return bytes;
    }

    private static int readDword(@NotNull Game game, int address) {
        return ByteBuffer.wrap(read(game, address, Integer.BYTES)).order(ByteOrder.LITTLE_ENDIAN).getInt();
    }

    private static long computeHash(@NotNull Game game) {
        return game.getEngineGame().computeStateHash();
    }

    /**
     * Runs a game and returns its state hashes, the first one before the first of the ticks.
     */
    private static @NotNull List<@NotNull Long> run(@NotNull ReplayRuntime runtime) {
        List<Long> hashes = new ArrayList<>();

        hashes.add(computeHash(runtime.getGame()));

        for (int tick = 0; tick < TICKS; tick++) {
            Assertions.assertTrue(runtime.step(0));

            hashes.add(computeHash(runtime.getGame()));
        }

        return hashes;
    }

    /**
     * Finds the first entry of the unit table with the type Terran Marine, used or not.
     */
    private static int findMarine(@NotNull Game game) {
        for (int entry = 0; entry < ClassicUnitTableRegion.ENTRY_COUNT; entry++) {
            int address = ClassicUnitTableRegion.BASE + entry * ClassicUnitTableRegion.ENTRY_SIZE;

            if ((readDword(game, address + TYPE_FIELD) & 0xFFFF) == ScrUnitIds.TERRAN_MARINE) {
                return address;
            }
        }

        return Assertions.fail("No entry has the type Terran Marine.");
    }

    /**
     * Writes player values, a switch and fields of the first active unit.
     */
    private static void writeValues(@NotNull Game game) {
        int unit = readDword(game, FIRST_ACTIVE_UNIT);

        game.writeMemory(MINERALS, createBytes(AMOUNT, AMOUNT + 1));
        game.writeMemory(SWITCHES, createBytes(1));
        game.writeMemory(unit + HIT_POINTS_FIELD, createBytes(HIT_POINTS));
        game.writeMemory(unit + TIMER_FIELD, createBytes(0x01020304));
    }

    /**
     * Writes the values of {@link #writeValues} with Set Deaths actions of an EUD trigger.
     */
    private static void setDeathsValues(@NotNull Game game) {
        ClassicAddressSpace space = requireTriggers(game).findAddressSpace();
        int unit = readDword(game, FIRST_ACTIVE_UNIT);

        Assertions.assertNotNull(space);

        setDeaths(space, MINERALS, AMOUNT);
        setDeaths(space, MINERALS + Integer.BYTES, AMOUNT + 1);
        setDeaths(space, SWITCHES, 1);
        setDeaths(space, unit + HIT_POINTS_FIELD, HIT_POINTS);
        setDeaths(space, unit + TIMER_FIELD, 0x01020304);
        space.commitModifiedRegions(game);
    }

    private static void setDeaths(@NotNull ClassicAddressSpace space, int address, int value) {
        space.setExtendedDeaths((address - ClassicAddressSpace.DEATH_TABLE_ADDRESS) / Integer.BYTES, 0, TriggerModifiers.SET_TO, value);
    }

    /**
     * Checks that a game refuses a write for a reason at an address.
     */
    private static void checkRefusal(@NotNull ClassicMemoryRefusal refusal, int refusedAddress,
                                     @NotNull Game game, int address, byte @NotNull [] bytes) {
        ClassicMemoryRefusalException exception = Assertions.assertThrows(ClassicMemoryRefusalException.class,
                                                                          () -> game.writeMemory(address, bytes));

        Assertions.assertEquals(refusal, exception.getRefusal(), exception.getMessage());
        Assertions.assertEquals(refusedAddress, exception.getAddress(), exception.getMessage());
    }


    @Test
    void equal_writes_at_equal_ticks_give_equal_state_hashes_without_eud_triggers(@NotNull InstallationTestResources resources) throws IOException {
        ReplayRuntime unwritten = RunningGameScenario.startLiveGame(resources.getGameData());
        ReplayRuntime first = RunningGameScenario.startLiveGame(resources.getGameData());
        ReplayRuntime second = RunningGameScenario.startLiveGame(resources.getGameData());

        Assertions.assertEquals(0, requireTriggers(first.getGame()).getExtendedDeathsMode());
        Assertions.assertEquals(computeHash(unwritten.getGame()), computeHash(first.getGame()));

        writeValues(first.getGame());
        writeValues(second.getGame());

        Assertions.assertEquals(AMOUNT, readDword(first.getGame(), MINERALS));

        List<Long> hashes = run(first);

        Assertions.assertEquals(hashes, run(second));
        Assertions.assertNotEquals(hashes, run(unwritten));
    }

    @Test
    void a_write_has_the_effect_of_an_eud_trigger_write(@NotNull InstallationTestResources resources) throws IOException {
        ReplayRuntime written = startEudWithSpace(resources);
        ReplayRuntime triggered = startEudWithSpace(resources);
        long unwritten = computeHash(written.getGame());

        writeValues(written.getGame());
        setDeathsValues(triggered.getGame());

        List<Long> hashes = run(written);

        Assertions.assertNotEquals(unwritten, hashes.getFirst());
        Assertions.assertEquals(run(triggered), hashes);
    }

    @Test
    void write_memory_should_keep_the_other_bytes_of_a_dword(@NotNull InstallationTestResources resources) throws IOException {
        Game game = RunningGameScenario.startLiveGame(resources.getGameData()).getGame();

        game.writeMemory(MINERALS, createBytes(0x03020100, 0x07060504, 0x0B0A0908));
        game.writeMemory(MINERALS + 3, new byte[]{0x13, 0x14, 0x15, 0x16, 0x17, 0x18});
        game.writeMemory(MINERALS + 10, new byte[]{0x1A});
        game.writeMemory(MINERALS, new byte[0]);

        Assertions.assertArrayEquals(createBytes(0x13020100, 0x17161514, 0x0B1A0918), read(game, MINERALS, 3 * Integer.BYTES));
    }

    @Test
    void reads_after_a_write_should_not_change_the_state_hash(@NotNull InstallationTestResources resources) throws IOException {
        Game game = RunningGameScenario.startLiveGame(resources.getGameData()).getGame();

        writeValues(game);

        long hash = computeHash(game);

        Assertions.assertEquals(-1, game.getMemoryView().find("no memory of a game holds this text".getBytes(StandardCharsets.US_ASCII), 0, 1L << Integer.SIZE));
        Assertions.assertEquals(hash, computeHash(game));
    }

    @Test
    void a_restore_to_a_state_before_the_first_write_should_remove_the_writes(@NotNull InstallationTestResources resources) throws IOException {
        ReplayRuntime runtime = RunningGameScenario.startLiveGame(resources.getGameData());
        Game game = runtime.getGame();
        StateSnapshot unwritten = StateSnapshot.capture(game.getEngineGame());
        long hash = computeHash(game);

        writeValues(game);

        StateSnapshot written = StateSnapshot.capture(game.getEngineGame());
        long writtenHash = computeHash(game);

        unwritten.restore(game.getEngineGame());

        Assertions.assertEquals(hash, computeHash(game));
        Assertions.assertNotEquals(AMOUNT, readDword(game, MINERALS));

        written.restore(game.getEngineGame());

        Assertions.assertEquals(writtenHash, computeHash(game));
        Assertions.assertEquals(AMOUNT, readDword(game, MINERALS));
    }

    @Test
    void written_status_text_is_the_text_of_a_game_without_eud_triggers(@NotNull InstallationTestResources resources) throws IOException {
        Game game = RunningGameScenario.startLiveGame(resources.getGameData()).getGame();

        Assertions.assertNull(game.getGameContext().getStatTextTable());

        game.writeMemory(ClassicStatTextRegion.BASE + TEXT_OFFSET, new byte[]{'t', 'e', 'x', 't'});

        byte[] table = game.getGameContext().getStatTextTable();

        Assertions.assertNotNull(table);
        Assertions.assertArrayEquals(new byte[]{'t', 'e', 'x', 't'}, Arrays.copyOfRange(table, TEXT_OFFSET, TEXT_OFFSET + Integer.BYTES));
    }

    @Test
    void a_refused_address_stores_nothing(@NotNull InstallationTestResources resources) throws IOException {
        for (ReplayRuntime runtime : List.of(RunningGameScenario.startLiveGame(resources.getGameData()), startEudWithSpace(resources))) {
            Game game = runtime.getGame();
            ClassicAddressSpace space = requireTriggers(game).findAddressSpace();
            int unit = readDword(game, FIRST_ACTIVE_UNIT);
            long hash = computeHash(game);

            checkRefusal(ClassicMemoryRefusal.EUD_FAILURE, unit + FAILING_FIELD, game, unit + SUBUNIT_FIELD, createBytes(1, 1));
            checkRefusal(ClassicMemoryRefusal.EUD_FAILURE, 0, game, 0, createBytes(1));
            checkRefusal(ClassicMemoryRefusal.READ_ONLY, GRP_TABLE + 1, game, GRP_TABLE + 1, new byte[]{1});
            checkRefusal(ClassicMemoryRefusal.EUD_FAILURE, ClassicUnitTableRegion.BASE + FAILING_FIELD, game,
                         ClassicUnitTableRegion.BASE + FAILING_FIELD, createBytes(1));

            Assertions.assertEquals(hash, computeHash(game));
            Assertions.assertSame(space, requireTriggers(game).findAddressSpace());
        }
    }

    @Test
    void bytes_that_ignore_writes_are_read_only(@NotNull InstallationTestResources resources) throws IOException {
        Game game = startEudWithSpace(resources).getGame();
        int cursor = read(game, MESSAGE_CURSOR, 1)[0];

        checkRefusal(ClassicMemoryRefusal.READ_ONLY, MESSAGE_CURSOR + 1, game, MESSAGE_CURSOR, createBytes(cursor + 1));
        checkRefusal(ClassicMemoryRefusal.READ_ONLY, LIVE_KEYS, game, LIVE_KEYS - 1, new byte[]{1, 1});

        Assertions.assertEquals(cursor, read(game, MESSAGE_CURSOR, 1)[0]);

        game.writeMemory(MESSAGE_CURSOR, new byte[]{(byte) (cursor + 1)});

        Assertions.assertEquals(cursor + 1, read(game, MESSAGE_CURSOR, 1)[0]);
    }

    @Test
    void a_unit_field_without_a_value_for_the_unit_type_is_read_only(@NotNull InstallationTestResources resources) throws IOException {
        Game game = RunningGameScenario.startLiveGame(resources.getGameData()).getGame();
        int field = findMarine(game) + GATHERER_FIELD;

        Assertions.assertEquals(0, readDword(game, field));

        checkRefusal(ClassicMemoryRefusal.READ_ONLY, field, game, field, createBytes(1));
    }

    @Test
    void the_bytes_after_a_short_unit_field_are_read_only(@NotNull InstallationTestResources resources) throws IOException {
        Game game = RunningGameScenario.startLiveGame(resources.getGameData()).getGame();
        int unit = findMarine(game);

        checkRefusal(ClassicMemoryRefusal.READ_ONLY, unit + ORDER_TARGET_TYPE_FIELD + Short.BYTES,
                     game, unit + ORDER_TARGET_TYPE_FIELD, createBytes(1));
        checkRefusal(ClassicMemoryRefusal.READ_ONLY, unit + KIND_FIELD + 1, game, unit + KIND_FIELD, createBytes(1));

        game.writeMemory(unit + ORDER_TARGET_TYPE_FIELD, new byte[]{1, 2});
        game.writeMemory(unit + KIND_FIELD, new byte[]{3});

        Assertions.assertEquals(0x0201, readDword(game, unit + ORDER_TARGET_TYPE_FIELD));
        Assertions.assertEquals(3, readDword(game, unit + KIND_FIELD));
    }

    @Test
    void the_memory_of_the_triggers_is_unsupported_in_a_game_without_eud_triggers(@NotNull InstallationTestResources resources) throws IOException {
        Game game = RunningGameScenario.startLiveGame(resources.getGameData()).getGame();
        MapStringSection strings = game.getInterfaceLink().getMessageLines().getMapStringSection();
        int node = ClassicDynamicRegionsUtils.getFirstTriggerNodeBase(strings == null ? 0 : strings.getSize());
        long hash = computeHash(game);

        checkRefusal(ClassicMemoryRefusal.UNSUPPORTED, node, game, node, createBytes(1));

        Assertions.assertEquals(hash, computeHash(game));
        Assertions.assertNull(requireTriggers(game).findAddressSpace());
    }

    @Test
    void a_write_of_the_map_size_changes_the_size_of_the_map(@NotNull InstallationTestResources resources) throws IOException {
        Game game = startEudWithSpace(resources).getGame();
        int height = game.getMap().getHeight();

        game.writeMemory(VIEW_TILES, createBytes(0x00030002, WRITTEN_MAP_WIDTH | height << Short.SIZE));

        Assertions.assertEquals(0x00030002, readDword(game, VIEW_TILES));
        Assertions.assertEquals(WRITTEN_MAP_WIDTH | height << Short.SIZE, readDword(game, MAP_SIZE));
        Assertions.assertEquals(WRITTEN_MAP_WIDTH, game.getMap().getWidth());
        Assertions.assertEquals(height, game.getMap().getHeight());
    }

    @Test
    void a_refused_value_ends_the_write_and_keeps_the_values_before_it(@NotNull InstallationTestResources resources) throws IOException {
        Game game = startEudWithSpace(resources).getGame();
        ClassicAddressSpace space = requireTriggers(game).findAddressSpace();

        Assertions.assertNotNull(space);

        space.add(new ClassicStorageRegion(ADDED_STORAGE, Integer.BYTES));
        space.add(new ClassicHostValueRegion(REFUSING_VALUE, () -> 0, value -> {
            throw Exceptions.newUnsupportedOperationException("The value refuses the write of {0}.", value);
        }));

        checkRefusal(ClassicMemoryRefusal.UNSUPPORTED, REFUSING_VALUE, game, ADDED_STORAGE, createBytes(AMOUNT, 1));

        Assertions.assertEquals(AMOUNT, readDword(game, ADDED_STORAGE));
        Assertions.assertEquals(0, readDword(game, REFUSING_VALUE));
    }

    @Test
    void a_write_reaches_the_memory_that_only_the_address_space_of_the_game_has(@NotNull InstallationTestResources resources) throws Throwable {
        ProvidedMemorySource.run(() -> {
            Game game = startEud(resources, false).getGame();

            Assertions.assertNull(requireTriggers(game).findAddressSpace());
            Assertions.assertEquals(ClassicMemoryRefusal.UNSUPPORTED, game.getMemoryView().findRefusal(ProvidedMemorySource.BASE));

            game.writeMemory(ProvidedMemorySource.BASE, createBytes(AMOUNT));

            Assertions.assertNotNull(requireTriggers(game).findAddressSpace());
            Assertions.assertEquals(AMOUNT, readDword(game, ProvidedMemorySource.BASE));
        });
    }

    @Test
    void a_replay_cannot_be_written(@NotNull InstallationTestResources resources) throws IOException {
        Game game = RunningGameScenario.startClientReplay(resources.getGameData(), GameTestResources.REPLAY_PVP_FORTRESS).getGame();
        long hash = computeHash(game);

        checkRefusal(ClassicMemoryRefusal.GAME_NOT_WRITABLE, MINERALS, game, MINERALS, createBytes(AMOUNT));

        Assertions.assertEquals(hash, computeHash(game));
    }

    @Test
    void a_write_of_the_replay_flag_keeps_a_live_game_writable(@NotNull InstallationTestResources resources) throws IOException {
        Game game = RunningGameScenario.startLiveGame(resources.getGameData()).getGame();

        game.writeMemory(ClassicReplayFlagRegion.BASE, createBytes(1));
        game.writeMemory(MINERALS, createBytes(AMOUNT));

        Assertions.assertTrue(game.isReplayPlayback());
        Assertions.assertEquals(AMOUNT, readDword(game, MINERALS));
    }

    @Test
    void equal_writes_give_equal_state_hashes_in_network_games(@NotNull InstallationTestResources resources) throws IOException {
        ReplayRuntime first = startEud(resources, true);
        ReplayRuntime second = startEud(resources, true);

        Assertions.assertNotEquals(0, requireTriggers(first.getGame()).getMultiplayerSession());

        writeValues(first.getGame());
        writeValues(second.getGame());

        Assertions.assertEquals(AMOUNT, readDword(first.getGame(), MINERALS));
        Assertions.assertEquals(run(first), run(second));
    }

    @Test
    void a_game_cannot_be_written_within_a_tick(@NotNull InstallationTestResources resources) throws IOException {
        ReplayRuntime runtime = RunningGameScenario.startLiveGame(resources.getGameData());
        Game game = runtime.getGame();
        List<Integer> ticks = new ArrayList<>();

        runtime.getSimulation().addTickListener((stepped, tick) -> {
            checkRefusal(ClassicMemoryRefusal.GAME_NOT_WRITABLE, MINERALS, game, MINERALS, createBytes(AMOUNT));
            ticks.add(tick);
        });

        Assertions.assertTrue(runtime.step(0));
        Assertions.assertNull(runtime.getFailure());
        Assertions.assertEquals(1, ticks.size());

        game.writeMemory(MINERALS, createBytes(AMOUNT));

        Assertions.assertEquals(AMOUNT, readDword(game, MINERALS));
    }
}
