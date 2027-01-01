package org.fogofwarlabs.sc4j.scr.game.trigger.eud.region;

import org.fogofwarlabs.sc4j.scr.core.GameSettings;
import org.fogofwarlabs.sc4j.scr.data.format.replay.*;
import org.fogofwarlabs.sc4j.scr.game.frame.GameSpeed;
import org.fogofwarlabs.sc4j.scr.game.order.UnitSelection;
import org.fogofwarlabs.sc4j.scr.game.player.Player;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerRelations;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTypes;
import org.fogofwarlabs.sc4j.scr.game.session.setup.GameTemplate;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.state.GameSetup;
import org.fogofwarlabs.sc4j.scr.game.state.VictoryCondition;
import org.fogofwarlabs.sc4j.scr.game.terrain.GameMap;
import org.fogofwarlabs.sc4j.scr.game.test.PlayerProgressTestUtils;
import org.fogofwarlabs.sc4j.scr.game.test.SystemSnapshotScenario;
import org.fogofwarlabs.sc4j.scr.game.trigger.ScrTriggerContext;
import org.fogofwarlabs.sc4j.scr.game.trigger.TriggerModifiers;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;

/**
 * Checks the live game information block ({@link ClassicGameInfoRegion}) and the settings of the running game that follow it.
 */
final class ClassicGameInfoRegionTest {
    /**
     * The offsets of the game type WORD, the subtype WORD and the turn rate DWORD in the block.
     */
    private static final int GAME_TYPE = 0x28;
    private static final int SUBTYPE = 0x2A;
    private static final int TURN_RATE = 0x2C;
    /**
     * The offsets of the game options the running game follows.
     */
    private static final int TEMPLATE_TYPE = 0x6D;
    private static final int VICTORY = 0x75;
    private static final int INITIAL_UNITS = 0x79;
    private static final int ALLIES = 0x7C;
    private static final int TEAMS = 0x7D;
    private static final int CHEATS = 0x7E;
    private static final int TOURNAMENT = 0x7F;
    private static final int MINERALS = 0x84;

    private static final int SUBTYPE_VALUE = 3;
    private static final int CHANGED_VALUE = 0x7F;
    private static final int ADDED_MINERALS = 50;

    /**
     * The runs of the same writes, each undone by a restore.
     */
    private static final int RUNS = 2;

    private static final int MAP_SIZE = 64;
    private static final int UNIT_CAPACITY = 16;

    private static final int TWO_TEAMS = 2;
    private static final int TWO_TEAM_SIZE = 4;
    private static final int UNSUPPORTED_TEAMS = 9;
    /**
     * The players of the active-player walk of the leaders in a game that started without teams: slot 0 for each force.
     */
    private static final int @NotNull [] START_LEADERS = new int[PlayerTable.FORCE_COUNT];

    private static final int START_TURN_RATE = 8;
    private static final int CHANGED_TURN_RATE = 12;
    private static final int NETWORK_TURN_RATE = 24;

    private static byte @NotNull [] createHeader() {
        return new ReplayHeaderBuilder().setGameType(GameTemplate.TYPE_TOP_VS_BOTTOM, SUBTYPE_VALUE).build();
    }

    private static @NotNull Game createGame() {
        return initializeGame(Game.create(null, new GameMap(MAP_SIZE, MAP_SIZE, 0, new int[MAP_SIZE * MAP_SIZE]), 0));
    }

    /**
     * Creates a game that plays back a replay without commands.
     *
     * @param network whether the replay records a network game
     * @return the created {@link Game} instance
     * @throws IOException if the replay cannot be created
     */
    private static @NotNull Game createPlayback(boolean network) throws IOException {
        byte[] header = createHeader();

        header[ReplayHeaderBuilder.START_COMMAND_OFFSET] = (byte) (network ? ReplayCommandIds.SAVED_DATA : 0);

        ReplayFile replay = ReplayFile.create(header, List.of(), new byte[0], ReplayWriter.CURRENT_LIMITS, ReplayWriter.encodeVersionBlock(0, 0), 0);
        GameMap map = new GameMap(MAP_SIZE, MAP_SIZE, 0, new int[MAP_SIZE * MAP_SIZE]);
        Game game = initializeGame(Game.create(new GameSetup.Builder(null, map, 0).setReplay(replay).build()));

        game.setReplayPlayback(true);

        return game;
    }

    private static @NotNull Game initializeGame(@NotNull Game game) {
        game.getUnitSystem().initializeUnitPool(UNIT_CAPACITY);
        game.setSelection(new UnitSelection(game.getUnitSystem().requireUnitPool(), true, 0, 0));
        game.getGameContext().setGameHeaderSection(createHeader());

        return game;
    }

    private static @NotNull ScrTriggerContext createTriggers(int multiplayerSession) {
        ScrTriggerContext triggers = new ScrTriggerContext();
        Player[] players = new Player[PlayerTable.PLAYABLE_PLAYER_SLOTS];

        for (int slot = 0; slot < players.length; slot++) {
            players[slot] = new Player(slot, slot, PlayerTypes.HUMAN, 0, 0);
        }

        triggers.initializeClassicPlayerRecords(players);
        triggers.initializeEvaluation(PlayerProgressTestUtils.createUnitAccounting(),
                                      new PlayerRelations(new int[PlayerTable.PLAYER_SLOTS], false, false, false),
                                      new int[]{0, 0, multiplayerSession, 0, 0});

        return triggers;
    }

    private static @NotNull ClassicGameInfoRegion createRegion(@NotNull Game game, int multiplayerSession) {
        ScrTriggerContext triggers = createTriggers(multiplayerSession);
        byte[] information = game.getGameContext().getGameInformation();

        Assertions.assertNotNull(information);
        game.setTriggerContext(triggers);

        return new ClassicGameInfoRegion(information, game, triggers);
    }


    @Test
    void read_byte_should_give_the_game_type_and_subtype_words_of_the_game_header() {
        ClassicGameInfoRegion region = createRegion(createGame(), 1);

        Assertions.assertEquals(GameTemplate.TYPE_TOP_VS_BOTTOM, region.readByte(GAME_TYPE));
        Assertions.assertEquals(0, region.readByte(GAME_TYPE + 1));
        Assertions.assertEquals(SUBTYPE_VALUE, region.readByte(SUBTYPE));
        Assertions.assertEquals(0, region.readByte(SUBTYPE + 1));
        Assertions.assertEquals(GameTemplate.TYPE_TOP_VS_BOTTOM | SUBTYPE_VALUE << Short.SIZE, region.readDword(GAME_TYPE));
    }

    @Test
    void write_byte_should_store_every_byte_of_the_block() {
        Game game = createGame();
        ClassicGameInfoRegion region = createRegion(game, 1);

        for (int offset = 0; offset < region.getSize(); offset++) {
            region.writeByte(offset, CHANGED_VALUE);

            Assertions.assertEquals(CHANGED_VALUE, region.readByte(offset));
        }
    }

    @Test
    void write_byte_should_change_the_options_of_the_running_game() {
        Game game = createGame();
        ClassicGameInfoRegion region = createRegion(game, 1);

        region.writeByte(TEMPLATE_TYPE, GameTemplate.TYPE_TOP_VS_BOTTOM);
        region.writeByte(VICTORY, VictoryCondition.CAPTURE_THE_FLAG.getValue());
        region.writeByte(ALLIES, 1);
        region.writeByte(CHEATS, 1);
        region.writeByte(TOURNAMENT, 1);

        Assertions.assertEquals(GameTemplate.TYPE_TOP_VS_BOTTOM, game.getGameContext().getGameType());
        Assertions.assertTrue(game.areCheatsEnabled());

        ReplaySettings settings = Assertions.assertInstanceOf(ReplaySettings.class, game.getGameSettings());

        Assertions.assertEquals(VictoryCondition.CAPTURE_THE_FLAG.getValue(), settings.getVictoryCondition());
        Assertions.assertEquals(1, settings.getAlliesEnabled());
        Assertions.assertEquals(1, settings.getTournamentMode());

        region.writeByte(VICTORY, 0);
        region.writeByte(CHEATS, 0);
        region.writeByte(TOURNAMENT, 0);
        region.writeByte(INITIAL_UNITS, 0);

        GameSettings restored = game.getGameSettings();

        Assertions.assertNotNull(restored);
        Assertions.assertTrue(restored.usesMapSettings());
        Assertions.assertFalse(game.areCheatsEnabled());
    }

    @Test
    void write_byte_should_turn_a_multiplayer_game_into_a_team_game() {
        Game game = createGame();
        ClassicGameInfoRegion region = createRegion(game, 1);
        ScrTriggerContext triggers = game.getTriggerContext();

        Assertions.assertNotNull(triggers);

        region.writeByte(TEAMS, TWO_TEAMS);

        Assertions.assertTrue(game.isTeamGame());
        Assertions.assertEquals(TWO_TEAM_SIZE, game.requireSelection().getTeamSize());
        Assertions.assertArrayEquals(START_LEADERS, triggers.getActivePlayers());

        region.writeByte(TEAMS, UNSUPPORTED_TEAMS);

        Assertions.assertEquals(0, game.requireSelection().getTeamSize());

        region.writeByte(TEAMS, 0);

        Assertions.assertFalse(game.isTeamGame());
        Assertions.assertEquals(PlayerTable.PLAYABLE_PLAYER_SLOTS, triggers.getActivePlayers().length);
    }

    @Test
    void write_byte_should_not_turn_a_single_player_game_into_a_team_game() {
        Game game = createGame();

        createRegion(game, 0).writeByte(TEAMS, TWO_TEAMS);

        Assertions.assertFalse(game.isTeamGame());
        Assertions.assertEquals(0, game.requireSelection().getTeamSize());
    }

    @Test
    void write_byte_should_turn_the_playback_of_a_network_game_alone_into_a_team_game() throws IOException {
        for (boolean network : new boolean[]{false, true}) {
            Game game = createPlayback(network);
            ClassicGameInfoRegion region = createRegion(game, 0);
            ScrTriggerContext triggers = game.getTriggerContext();

            Assertions.assertNotNull(triggers);

            region.writeByte(ALLIES, 1);

            Assertions.assertEquals(PlayerTable.PLAYABLE_PLAYER_SLOTS, triggers.getActivePlayers().length, "Another option leaves the walk as it is.");

            region.writeByte(TEAMS, TWO_TEAMS);

            Assertions.assertEquals(network, game.isTeamGame());
            Assertions.assertEquals(network ? TWO_TEAM_SIZE : 0, game.requireSelection().getTeamSize());
            Assertions.assertEquals(network ? START_LEADERS.length : PlayerTable.PLAYABLE_PLAYER_SLOTS, triggers.getActivePlayers().length);
        }
    }

    @Test
    void turn_rate_should_be_the_one_of_the_multiplayer_timing() {
        Game game = createGame();
        GameSpeed timing = new GameSpeed(GameSpeed.SPEED_COUNT - 1, 1, 0, 0);
        ClassicGameInfoRegion region = createRegion(game, 1);
        ScrTriggerContext triggers = game.getTriggerContext();

        Assertions.assertNotNull(triggers);

        timing.startSession(1, START_TURN_RATE, NETWORK_TURN_RATE);
        triggers.setFrameTiming(timing);

        int timeout = timing.getTimeouts()[0];

        Assertions.assertEquals(START_TURN_RATE, region.readDword(TURN_RATE));

        region.writeDword(TURN_RATE, CHANGED_TURN_RATE);

        Assertions.assertEquals(CHANGED_TURN_RATE, timing.getTurnRate());
        Assertions.assertEquals(timeout, timing.getTimeouts()[0], "The timeouts take the turn rate at the next fill.");

        timing.setTurnRate(NETWORK_TURN_RATE);

        Assertions.assertEquals(NETWORK_TURN_RATE, region.readDword(TURN_RATE));
    }

    @Test
    void restored_game_information_should_show_in_the_region_and_change_the_options_of_the_game() throws IOException {
        Game started = createGame();
        Game game = createGame();
        ClassicGameInfoRegion region = createRegion(game, 1);

        for (int run = 0; run < RUNS; run++) {
            region.writeByte(ALLIES, 1);
            region.writeModified(MINERALS, TriggerModifiers.ADD, ADDED_MINERALS);

            ReplaySettings written = Assertions.assertInstanceOf(ReplaySettings.class, game.getGameSettings());

            Assertions.assertEquals(1, written.getAlliesEnabled(), "The same write takes effect after a restore.");
            Assertions.assertEquals(ADDED_MINERALS, written.getStartingMinerals());

            SystemSnapshotScenario.copySnapshot(started.getGameContext(), game.getGameContext());

            ReplaySettings restored = Assertions.assertInstanceOf(ReplaySettings.class, game.getGameSettings());

            Assertions.assertEquals(0, region.readByte(ALLIES));
            Assertions.assertEquals(0, region.readDword(MINERALS));
            Assertions.assertEquals(0, restored.getAlliesEnabled());
            Assertions.assertEquals(0, restored.getStartingMinerals());
        }
    }
}
