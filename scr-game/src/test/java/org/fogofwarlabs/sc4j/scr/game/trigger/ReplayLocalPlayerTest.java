package org.fogofwarlabs.sc4j.scr.game.trigger;

import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.fogofwarlabs.sc4j.base.file.LocalFolder;
import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.core.test.TestWorkUtils;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayFile;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayHeaderBuilder;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayWriter;
import org.fogofwarlabs.sc4j.scr.game.frame.GameSpeed;
import org.fogofwarlabs.sc4j.scr.game.player.Player;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTypes;
import org.fogofwarlabs.sc4j.scr.game.replay.ReplayRuntime;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.state.GameCheats;
import org.fogofwarlabs.sc4j.scr.game.state.GameData;
import org.fogofwarlabs.sc4j.scr.game.state.GameRulesVersion;
import org.fogofwarlabs.sc4j.scr.game.test.GameTestResources;
import org.fogofwarlabs.sc4j.scr.game.test.RunningGameScenario;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.List;

/**
 * Checks the local player of a replay whose first human follows a computer in the first slot, and of a replay without a human: the presented texts,
 * the end of a Transmission wait, the local player in the classic memory and the result cheats.
 */
@RequiresInstallation
final class ReplayLocalPlayerTest {
    private static final int HUMAN = RunningGameScenario.HUMAN;
    private static final int COMPUTER = RunningGameScenario.COMPUTER;
    /**
     * The local player of a replay that presents the triggers of no player.
     */
    private static final int NO_PLAYER = PlayerTable.PLAYABLE_PLAYER_SLOTS;

    /**
     * The address of the local player in the classic memory.
     */
    private static final int LOCAL_PLAYER_ADDRESS = 0x512684;

    /**
     * A frame after the first trigger pass, and the frames from the end of a Transmission wait to the next pass.
     */
    private static final int PASS_FRAME = 40;
    private static final int RESUME_FRAMES = 3;

    private static final int TRANSMISSION_DURATION = 1000;
    private static final int FINISHED_SWITCH = 5;

    private static @Nullable GameData gameData;

    @BeforeAll
    static void loadGameData() throws IOException {
        gameData = GameData.loadFrom(LocalFolder.of(ExternalInput.INSTALLATION.getPath()), TestWorkUtils.getCompute());
    }

    @AfterAll
    static void closeGameData() {
        if (gameData != null) {
            IgnoreException.execute(
                    gameData::close
            );
        }
    }

    private static @NotNull ReplayFile readReplay() throws IOException {
        return ReplayFile.parse(GameTestResources.readAllBytes(GameTestResources.REPLAY_TERRAN_VS_COMPUTER));
    }

    /**
     * Creates a {@link ReplayFile} instance of the same game without commands, in which a computer holds the slot of the human.
     *
     * @return the created {@link ReplayFile} instance
     * @throws IOException if the replay cannot be read
     */
    private static @NotNull ReplayFile createReplayWithoutHuman() throws IOException {
        ReplayFile replay = readReplay();
        byte[] header = replay.getHeaderSection();
        byte[] mapData = replay.getMapData();

        Assertions.assertNotNull(header);
        Assertions.assertNotNull(mapData);

        int record = ReplayHeaderBuilder.PLAYERS_OFFSET + HUMAN * ReplayHeaderBuilder.PLAYER_RECORD_SIZE;

        header = header.clone();

        header[record + ReplayHeaderBuilder.PLAYER_TYPE_OFFSET] = PlayerTypes.COMPUTER;

        return ReplayFile.create(header,
                                 List.of(),
                                 mapData,
                                 ReplayWriter.CURRENT_LIMITS.clone(),
                                 ReplayWriter.encodeVersionBlock(GameRulesVersion.CURRENT_BUILD, 0),
                                 ReplayWriter.CURRENT_FIX_FLAGS);
    }

    /**
     * Starts the playback of a replay.
     *
     * @param replay    the replay
     * @param presented whether the playback presents the triggers of the local player, as a viewer does
     * @return the started runtime
     * @throws IOException if an installed resource cannot be read
     */
    private static @NotNull ReplayRuntime start(@NotNull ReplayFile replay, boolean presented) throws IOException {
        Assertions.assertNotNull(gameData);

        ReplayRuntime runtime = RunningGameScenario.createRuntime(replay, gameData);

        if (presented) {
            runtime.useReplayLocalPlayer();
        }

        runtime.start(0);

        Assertions.assertNull(runtime.getFailure());

        return runtime;
    }

    private static void runToFrame(@NotNull ReplayRuntime runtime, int frame) {
        while (runtime.getGame().getCurrentFrame() < frame) {
            Assertions.assertTrue(runtime.step(GameSpeed.FASTEST_DURATION));
            Assertions.assertNull(runtime.getFailure());
        }
    }

    private static @NotNull ScrTriggerContext getTriggers(@NotNull ReplayRuntime runtime) {
        ScrTriggerContext triggers = runtime.getGame().getTriggerContext();

        Assertions.assertNotNull(triggers);

        return triggers;
    }

    private static int readLocalPlayer(@NotNull Game game) {
        byte[] bytes = new byte[Integer.BYTES];

        Assertions.assertEquals(bytes.length, game.getMemoryView().read(LOCAL_PLAYER_ADDRESS, bytes, 0, bytes.length));

        return ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).getInt();
    }

    /**
     * Counts the events a text of a player's triggers adds.
     */
    private static int countTextEvents(@NotNull ScrTriggerContext triggers, int player) {
        triggers.getEvents().clear();
        triggers.displayText(player, "text", true);

        return triggers.getEvents().getCount();
    }

    /**
     * Creates a trigger of the human that plays a Transmission and then sets {@link #FINISHED_SWITCH}.
     *
     * @return the trigger record
     */
    private static byte @NotNull [] createTransmissionRecord() {
        byte[] records = new byte[TriggerRecordCodec.RECORD_SIZE];
        ByteBuffer record = TriggerRecordScenario.createRecord(records, 0);

        record.put(TriggerRecordCodec.CONDITION_TYPE_FIELD, (byte) TriggerConditionIds.ALWAYS);

        int action = TriggerRecordCodec.ACTIONS_OFFSET;

        record.putInt(action + TriggerRecordCodec.ACTION_LOCATION_FIELD, 1);
        record.putInt(action + TriggerRecordCodec.ACTION_SECONDARY_FIELD, TRANSMISSION_DURATION);
        record.put(action + TriggerRecordCodec.ACTION_TYPE_FIELD, (byte) TriggerActionIds.TRANSMISSION);
        record.put(action + TriggerRecordCodec.ACTION_MODIFIER_FIELD, (byte) TriggerModifiers.SET_TO);

        action += TriggerRecordCodec.ACTION_SIZE;

        record.putInt(action + TriggerRecordCodec.ACTION_SECONDARY_FIELD, FINISHED_SWITCH);
        record.put(action + TriggerRecordCodec.ACTION_TYPE_FIELD, (byte) TriggerActionIds.SET_SWITCH);
        record.put(action + TriggerRecordCodec.ACTION_MODIFIER_FIELD, (byte) TriggerModifiers.SET);
        record.put(TriggerRecordCodec.OWNERS_OFFSET + HUMAN, (byte) 1);

        return records;
    }


    @Test
    void playback_presents_the_texts_of_the_human_and_memory_holds_its_slot() throws IOException {
        ReplayRuntime viewer = start(readReplay(), true);

        Assertions.assertEquals(0, countTextEvents(getTriggers(viewer), COMPUTER));
        Assertions.assertEquals(1, countTextEvents(getTriggers(viewer), HUMAN));
        Assertions.assertEquals(HUMAN, readLocalPlayer(viewer.getGame()));

        ReplayRuntime headless = start(readReplay(), false);

        Assertions.assertEquals(0, countTextEvents(getTriggers(headless), HUMAN), "a playback without a viewer presents no triggers");
        Assertions.assertEquals(HUMAN, readLocalPlayer(headless.getGame()));
    }

    @Test
    void end_of_the_portrait_ends_the_transmission_wait_of_the_human() throws IOException {
        ReplayRuntime runtime = start(readReplay(), true);
        ScrTriggerContext triggers = getTriggers(runtime);

        triggers.loadRecords(createTransmissionRecord());

        runToFrame(runtime, PASS_FRAME);

        Assertions.assertTrue(triggers.isWaiting(HUMAN));
        Assertions.assertFalse(triggers.isSwitchSet(FINISHED_SWITCH));

        triggers.completeTransmission();

        runToFrame(runtime, PASS_FRAME + RESUME_FRAMES);

        Assertions.assertFalse(triggers.isWaiting(HUMAN));
        Assertions.assertTrue(triggers.isSwitchSet(FINISHED_SWITCH));
    }

    @Test
    void cheat_victory_goes_to_the_human() throws IOException {
        ReplayRuntime runtime = start(readReplay(), false);

        runtime.getGame().requireFrame().getVisibility().setCheatFlags(GameCheats.THERE_IS_NO_COW_LEVEL);

        runToFrame(runtime, PASS_FRAME);

        PlayerTable players = runtime.getGame().getPlayerTable();

        Assertions.assertEquals(Player.VICTORY_STATE_VICTORY, players.requirePlayer(HUMAN).getVictoryState());
        Assertions.assertEquals(Player.VICTORY_STATE_DEFEATED, players.requirePlayer(COMPUTER).getVictoryState());
    }

    @Test
    void replay_without_a_human_presents_the_triggers_of_no_player_and_has_no_cheat_result() throws IOException {
        ReplayRuntime runtime = start(createReplayWithoutHuman(), true);
        ScrTriggerContext triggers = getTriggers(runtime);

        for (int player = 0; player < PlayerTable.PLAYABLE_PLAYER_SLOTS; player++) {
            Assertions.assertEquals(0, countTextEvents(triggers, player), "player " + player);
        }

        Assertions.assertEquals(NO_PLAYER, readLocalPlayer(runtime.getGame()));

        runtime.getGame().requireFrame().getVisibility().setCheatFlags(GameCheats.THERE_IS_NO_COW_LEVEL | GameCheats.STAYING_ALIVE);

        runToFrame(runtime, PASS_FRAME);

        for (int player = 0; player < PlayerTable.PLAYABLE_PLAYER_SLOTS; player++) {
            Assertions.assertEquals(TriggerPlayerResults.NONE, triggers.getPlayerResult(player), "player " + player);
        }
    }
}
