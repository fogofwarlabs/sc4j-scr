package org.fogofwarlabs.sc4j.scr.game.state;

import org.fogofwarlabs.sc4j.base.file.LocalFolder;
import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.StateScope;
import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.fogofwarlabs.sc4j.scr.content.ScrRaceIds;
import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.core.test.TestWorkUtils;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayHeaderBuilder;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.session.DisconnectResult;
import org.fogofwarlabs.sc4j.scr.game.session.setup.MeleeGameSetup;
import org.fogofwarlabs.sc4j.scr.game.terrain.GameMap;
import org.fogofwarlabs.sc4j.scr.game.test.SnapshotRoundTripScenario;
import org.fogofwarlabs.sc4j.scr.game.test.SystemSnapshotScenario;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.GameStructureView;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/**
 * Checks which map file paths the game context accepts, the native offsets of the values the game stores in it, that its state snapshot holds no
 * local value and changes no state, and that it restores every context value of a running game.
 */
final class GameContextTest {
    /**
     * The most path bytes the game context keeps, one less than its path buffer.
     */
    private static final int KEPT_PATH_BYTES = GameContext.MAP_PATH_SIZE - 1;

    /**
     * A character of three UTF-8 bytes.
     */
    private static final @NotNull String HANGUL = "\ud55c";
    private static final int HANGUL_BYTES = 3;
    private static final @NotNull String DRIVE = "C:\\";
    private static final byte @NotNull [] FILE = {1};

    private static final int LOCAL_RELATION = 2;
    private static final int MUSIC_TRACK = 0x0102;

    /**
     * The native offsets of the context values without a public constant.
     */
    private static final int MUSIC_TRACK_OFFSET = 0xEE;
    private static final int NEXT_SCENARIO_OFFSET = 0x156;
    private static final int RACE_CHOICES_OFFSET = 0x176;
    private static final int MAP_TITLE_OFFSET = 0xD50;
    private static final int DISCONNECT_RESULT_OFFSET = 0x2C71;
    private static final int DROPPED_PLAYERS_OFFSET = 0x2C72;
    private static final int FORCE_NAMES_OFFSET = 0xE4CC;
    private static final int MAP_COLORS_OFFSET = 0x10352;

    private static final int PLAYER = 1;
    private static final int OBSERVER = PlayerTable.FIRST_OBSERVER_SLOT;
    private static final int FORCE = 2;
    private static final int CHAT_WORD = 0x1234;
    private static final int CHAT_RECIPIENT = 9;
    /**
     * A screen position whose low WORD is negative.
     */
    private static final int WRAPPED_SCREEN = 0x1FFF0;
    private static final int WRAPPED_SCREEN_WORD = -0x10;
    private static final int SCREEN = 640;

    /**
     * A system snapshot part that writes and reads the local section of a context.
     */
    private static final class LocalPart implements SnapshotContributor {
        private final @NotNull GameContext context;

        /**
         * Creates a {@link LocalPart} instance.
         *
         * @param context the context whose local section this part writes and reads
         */
        private LocalPart(@NotNull GameContext context) {
            this.context = context;
        }

        /**
         * Writes this part of the simulation state.
         *
         * @param writer the writer of the snapshot
         */
        @Override
        public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
            this.context.writeLocalSnapshot(writer);
        }

        /**
         * Reads this part of the simulation state back, replacing the current values.
         *
         * @param reader the reader of the snapshot
         * @throws IOException if the snapshot ends early or its values do not fit this part
         */
        @Override
        public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
            this.context.readLocalSnapshot(reader);
        }
    }

    private static void setLocalValues(@NotNull GameContext context) {
        for (int player = 0; player < PlayerTable.PLAYER_SLOTS; player++) {
            context.setLocalRelation(player, LOCAL_RELATION);
        }

        for (int slot = 0; slot < GameContext.SAVED_SCREEN_COUNT; slot++) {
            context.setSavedScreen(slot, WRAPPED_SCREEN + slot, SCREEN + slot);
        }

        context.setChatReceiveFilter(CHAT_WORD);
        context.setChatSendMask(CHAT_WORD + 1);
        context.setChatRecipient(CHAT_RECIPIENT);
        context.setConsoleRace(ScrRaceIds.PROTOSS);
    }

    private static void assertLocalValues(@NotNull GameContext context) {
        for (int player = 0; player < PlayerTable.PLAYER_SLOTS; player++) {
            Assertions.assertEquals(LOCAL_RELATION, context.getLocalRelation(player));
        }

        for (int slot = 0; slot < GameContext.SAVED_SCREEN_COUNT; slot++) {
            Assertions.assertEquals(WRAPPED_SCREEN_WORD + slot, context.getSavedScreenX(slot), "the position is a signed WORD");
            Assertions.assertEquals(SCREEN + slot, context.getSavedScreenY(slot));
        }

        Assertions.assertEquals(CHAT_WORD, context.getChatReceiveFilter());
        Assertions.assertEquals(CHAT_WORD + 1, context.getChatSendMask());
        Assertions.assertEquals(CHAT_RECIPIENT, context.getChatRecipient());
        Assertions.assertEquals(ScrRaceIds.PROTOSS, context.getConsoleRace());
    }

    /**
     * Creates a {@link GameContext} instance on a one-tile map without game data.
     *
     * @return the created {@link GameContext} instance
     */
    private static @NotNull GameContext createContext() {
        return new GameContext(null, new GameMap(1, 1, 0, new int[1]));
    }

    /**
     * Creates a game header section whose only values are those of the game information that differ per machine.
     *
     * @return the header bytes
     */
    private static byte @NotNull [] createMachineHeader() {
        byte[] header = new byte[ReplayHeaderBuilder.HEADER_SIZE];

        header[ReplayHeaderBuilder.PLAYERS_CURRENT_OFFSET] = 1;
        header[ReplayHeaderBuilder.GAME_STATE_OFFSET]      = 1;

        Arrays.fill(header, ReplayHeaderBuilder.GAME_NAME_OFFSET, ReplayHeaderBuilder.GAME_NAME_OFFSET + ReplayHeaderBuilder.GAME_NAME_SIZE, (byte) 1);

        return header;
    }

    private static long computeHash(@NotNull GameContext context, @NotNull StateScope scope) {
        StateHash hash = new StateHash();

        context.contributeStateHash(hash, scope);

        return hash.getValue();
    }


    @Test
    void has_map_archive_file_should_refuse_a_path_whose_cut_splits_a_character() {
        GameContext context = createContext();

        // The cut keeps the first byte of the last character.
        byte[] split = (DRIVE + "x".repeat(KEPT_PATH_BYTES - DRIVE.length() - 1) + HANGUL).getBytes(StandardCharsets.UTF_8);
        byte[] whole = (DRIVE + "x".repeat(KEPT_PATH_BYTES - DRIVE.length() - HANGUL_BYTES) + HANGUL + "yy").getBytes(StandardCharsets.UTF_8);

        context.setMapArchive(split, FILE);

        Assertions.assertFalse(context.hasMapArchiveFile());

        context.setMapArchive(whole, FILE);

        Assertions.assertTrue(context.hasMapArchiveFile(), "A cut between characters keeps a file name.");
    }

    @Test
    void has_map_archive_file_should_need_a_path_and_the_read_file() {
        GameContext context = createContext();
        byte[] path = "C:\\maps\\a.scx".getBytes(StandardCharsets.UTF_8);

        Assertions.assertFalse(context.hasMapArchiveFile());

        context.setMapArchive(path, null);

        Assertions.assertFalse(context.hasMapArchiveFile());

        context.setMapArchive(new byte[0], FILE);

        Assertions.assertFalse(context.hasMapArchiveFile());

        context.setMapArchive(path, FILE);

        Assertions.assertTrue(context.hasMapArchiveFile());
    }

    @Test
    void active_player_count_should_follow_the_session_members_at_a_stored_departure() {
        GameContext context = createContext();
        byte[] storage = context.getContextStorage();

        context.setSessionPlayers(new int[]{0, PLAYER, OBSERVER, -1});

        Assertions.assertEquals(3, storage[GameStructureView.ACTIVE_PLAYER_COUNT_OFFSET], "observers count, empty records do not");

        context.removeSessionPlayer(PLAYER);

        Assertions.assertFalse(context.isSessionPlayer(PLAYER));
        Assertions.assertTrue(context.isSessionPlayer(OBSERVER));
        Assertions.assertEquals(3, storage[GameStructureView.ACTIVE_PLAYER_COUNT_OFFSET]);

        context.storeActivePlayerCount();

        Assertions.assertEquals(2, storage[GameStructureView.ACTIVE_PLAYER_COUNT_OFFSET]);
    }

    @Test
    void active_player_count_of_a_game_outside_a_session_should_be_one() {
        GameContext context = createContext();

        context.storeActivePlayerCount();

        Assertions.assertEquals(1, context.getContextStorage()[GameStructureView.ACTIVE_PLAYER_COUNT_OFFSET]);
    }

    @Test
    void session_values_should_stand_at_their_native_offsets() {
        GameContext context = createContext();
        byte[] storage = context.getContextStorage();
        byte[] choices = {0, 1, 2, 6, 7, 7, 7, 7};

        context.setPlayerDropped(PLAYER);
        context.setPlayerDropped(OBSERVER);
        context.setDisconnectResult(DisconnectResult.DISCONNECTED);
        context.setRaceChoices(choices);
        context.setMusicTrack(MUSIC_TRACK);

        Assertions.assertArrayEquals(new byte[]{0, 1, 0, 0, 0, 0, 0, 0},
                                     Arrays.copyOfRange(storage, DROPPED_PLAYERS_OFFSET, DROPPED_PLAYERS_OFFSET + PlayerTable.PLAYABLE_PLAYER_SLOTS));
        Assertions.assertEquals(DisconnectResult.DISCONNECTED.getValue(), storage[DISCONNECT_RESULT_OFFSET]);
        Assertions.assertEquals(DisconnectResult.DISCONNECTED.getValue(), context.getDisconnectResult());
        Assertions.assertArrayEquals(choices, Arrays.copyOfRange(storage, RACE_CHOICES_OFFSET, RACE_CHOICES_OFFSET + choices.length));
        Assertions.assertEquals(MeleeGameSetup.NO_RACE_CHOICE, storage[RACE_CHOICES_OFFSET + choices.length]);
        Assertions.assertEquals(MUSIC_TRACK, context.getMusicTrack());
        Assertions.assertEquals((byte) MUSIC_TRACK, storage[MUSIC_TRACK_OFFSET]);
    }

    @Test
    void map_texts_should_be_cut_and_replace_the_whole_name_before_them() {
        GameContext context = createContext();
        byte[] storage = context.getContextStorage();

        context.setMapTitle("x".repeat(GameContext.SCENARIO_NAME_SIZE).getBytes(StandardCharsets.UTF_8));
        context.setNextScenario("mission02".getBytes(StandardCharsets.UTF_8));
        context.setNextScenario("end".getBytes(StandardCharsets.UTF_8));
        context.setForceName(FORCE, "North".getBytes(StandardCharsets.UTF_8));

        Assertions.assertEquals('x', storage[MAP_TITLE_OFFSET + GameContext.SCENARIO_NAME_SIZE - 2]);
        Assertions.assertEquals(0, storage[MAP_TITLE_OFFSET + GameContext.SCENARIO_NAME_SIZE - 1], "the title keeps its terminating zero");
        Assertions.assertArrayEquals("end".getBytes(StandardCharsets.UTF_8), context.getNextScenario());
        Assertions.assertEquals('e', storage[NEXT_SCENARIO_OFFSET]);
        Assertions.assertEquals('N', storage[FORCE_NAMES_OFFSET + FORCE * GameContext.FORCE_NAME_SIZE]);
    }

    @Test
    void next_scenario_should_change_the_state_hash_only_once_it_is_set() {
        GameContext context = createContext();
        long initial = computeHash(context, StateScope.SHARED);

        context.setMapTitle("title".getBytes(StandardCharsets.UTF_8));
        context.setMusicTrack(MUSIC_TRACK);

        Assertions.assertEquals(initial, computeHash(context, StateScope.SHARED));

        context.setNextScenario("mission02".getBytes(StandardCharsets.UTF_8));

        Assertions.assertNotEquals(initial, computeHash(context, StateScope.SHARED));
    }

    @Test
    void map_colors_should_keep_only_other_colors_within_the_rows() {
        GameContext context = createContext();

        // Slots 0 and 1 swap their colors, slot 2 keeps its own, slot 3 names a color past the rows, slot 4 takes row 11.
        context.applyMapColors(new byte[]{1, 0, 2, 12, 11, 5, 6, 7});
        context.applyMapColors(new byte[]{5, 5, 5});

        Assertions.assertEquals(1, context.getMapColor(0));
        Assertions.assertEquals(0, context.getMapColor(1), "map color 0 reads as none, as the native table does");
        Assertions.assertEquals(0, context.getMapColor(2), "a slot's own color is not a map color");
        Assertions.assertEquals(0, context.getMapColor(3));
        Assertions.assertEquals(11, context.getMapColor(4));
        Assertions.assertEquals(11, context.getContextStorage()[MAP_COLORS_OFFSET + 4]);
    }

    @Test
    void write_snapshot_should_write_zeros_for_the_local_values_and_keep_them() throws IOException {
        GameContext local = createContext();
        GameContext shared = createContext();

        setLocalValues(local);

        byte[] header = createMachineHeader();

        Arrays.fill(header, 0, ReplayHeaderBuilder.START_COMMAND_OFFSET, (byte) 1);

        local.setMusicTrack(MUSIC_TRACK);
        local.setForceName(FORCE, "North".getBytes(StandardCharsets.UTF_8));
        local.setGameHeaderSection(header.clone());
        shared.setGameHeaderSection(new byte[ReplayHeaderBuilder.HEADER_SIZE]);

        byte[] storage = local.getContextStorage().clone();

        Assertions.assertArrayEquals(SystemSnapshotScenario.captureSnapshot(shared), SystemSnapshotScenario.captureSnapshot(local));
        Assertions.assertArrayEquals(storage, local.getContextStorage(), "writing the snapshot changes no context byte");
        Assertions.assertArrayEquals(header, local.getGameHeaderSection());

        assertLocalValues(local);
    }

    @Test
    void read_snapshot_should_keep_the_local_values_and_the_local_section_should_carry_them() throws IOException {
        GameContext context = createContext();
        GameContext other = createContext();

        setLocalValues(context);
        SystemSnapshotScenario.copySnapshot(other, context);

        assertLocalValues(context);

        SystemSnapshotScenario.copySnapshot(new LocalPart(context), new LocalPart(other));

        assertLocalValues(other);
    }

    @Test
    void game_information_of_the_machine_should_stay_out_of_the_shared_snapshot_and_be_in_the_local_section() throws IOException {
        GameContext context = createContext();
        GameContext other = createContext();

        context.setGameHeaderSection(createMachineHeader());
        other.setGameHeaderSection(new byte[ReplayHeaderBuilder.HEADER_SIZE]);

        byte[] information = context.getGameInformation();

        Assertions.assertNotNull(information);

        byte[] machine = information.clone();

        SystemSnapshotScenario.copySnapshot(other, context);

        Assertions.assertSame(information, context.getGameInformation(), "The block is restored in place.");
        Assertions.assertArrayEquals(machine, information, "The bytes of the machine stay.");

        SystemSnapshotScenario.copySnapshot(new LocalPart(context), new LocalPart(other));

        Assertions.assertArrayEquals(machine, other.getGameInformation());
    }

    @Test
    void changed_game_information_should_change_the_hash_of_its_scope() {
        GameContext created = createContext();
        GameContext joined = createContext();

        created.setGameHeaderSection(createMachineHeader());
        joined.setGameHeaderSection(new byte[ReplayHeaderBuilder.HEADER_SIZE]);

        long shared = computeHash(created, StateScope.SHARED);
        long machine = computeHash(created, StateScope.MACHINE);
        byte[] information = created.getGameInformation();

        Assertions.assertNotNull(information);
        Assertions.assertEquals(computeHash(joined, StateScope.SHARED), shared, "The machines of a game have equal shared hashes.");

        information[ReplayHeaderBuilder.PLAYERS_CURRENT_OFFSET - GameContext.GAME_INFORMATION_OFFSET]++;

        Assertions.assertEquals(shared, computeHash(created, StateScope.SHARED));
        Assertions.assertNotEquals(machine, computeHash(created, StateScope.MACHINE));

        information[ReplayHeaderBuilder.GAME_OPTIONS_OFFSET - GameContext.GAME_INFORMATION_OFFSET]++;

        Assertions.assertNotEquals(shared, computeHash(created, StateScope.SHARED));
    }

    @Test
    void get_console_race_should_read_terran_from_a_byte_that_names_no_playable_race() {
        GameContext context = createContext();

        context.setConsoleRace(ScrRaceIds.PROTOSS + 1);

        Assertions.assertEquals(ScrRaceIds.TERRAN, context.getConsoleRace());

        context.setConsoleRace(ScrRaceIds.ZERG);

        Assertions.assertEquals(ScrRaceIds.ZERG, context.getConsoleRace());
    }

    @Test
    @RequiresInstallation
    void read_snapshot_should_restore_equal_state_and_ticks() throws IOException {
        try (GameData gameData = GameData.loadFrom(LocalFolder.of(ExternalInput.INSTALLATION.getPath()), TestWorkUtils.getCompute())) {
            SnapshotRoundTripScenario.checkRoundTrip(gameData, Game::getGameContext, runtime -> {
                GameContext context = runtime.getGame().getGameContext();

                context.setContextTileset(context.getContextTileset() + 1);
                context.setGameSeed(context.getGameSeed() + 1);
                context.setVisibleFogLevel(context.getVisibleFogLevel() + 1);
                context.setLastErrorBytes(FILE);
                context.getContextStorage()[0]++;
                context.setMusicTrack(context.getMusicTrack() + 1);
                context.setSessionPlayers(new int[]{0, PLAYER});
                context.getHostButtonSets().replace(0, 1, null, 1);
            });
        }
    }
}
