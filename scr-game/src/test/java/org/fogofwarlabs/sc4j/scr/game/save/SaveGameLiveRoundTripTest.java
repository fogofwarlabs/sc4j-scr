package org.fogofwarlabs.sc4j.scr.game.save;

import org.fogofwarlabs.sc4j.base.file.LocalFile;
import org.fogofwarlabs.sc4j.base.file.LocalFolder;
import org.fogofwarlabs.sc4j.scr.content.ScrRaceIds;
import org.fogofwarlabs.sc4j.scr.core.test.CorpusTest;
import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.TestWorkUtils;
import org.fogofwarlabs.sc4j.scr.data.format.mpq.MpqArchive;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayFile;
import org.fogofwarlabs.sc4j.scr.game.frame.GameSpeed;
import org.fogofwarlabs.sc4j.scr.game.replay.ReplayRuntime;
import org.fogofwarlabs.sc4j.scr.game.session.LiveGame;
import org.fogofwarlabs.sc4j.scr.game.session.setup.MeleeGameSetup;
import org.fogofwarlabs.sc4j.scr.game.state.GameData;
import org.fogofwarlabs.sc4j.scr.game.test.LiveMapGameScenario;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Checks live-game save round trips.
 */
@CorpusTest({ExternalInput.INSTALLATION, ExternalInput.MAPS})
final class SaveGameLiveRoundTripTest {
    private static final int SEED = 0x6AB9B92E;
    private static final int HUMAN_ROOM_SLOT = 0;
    private static final @NotNull String PLAYER_NAME = "tester";
    private static final @NotNull String SCENARIO_PATH = "staredit\\scenario.chk";

    private static final @NotNull String MELEE_CASE_NAME = "melee";
    private static final int CONTINUE_FRAMES = 2000;
    private static final int MELEE_SAVE_FRAME = 6000;

    private static final @NotNull String REPLAY_CASE_NAME = "melee replay";
    private static final int REPLAY_FRAMES = 1200;
    private static final int REPLAY_SAVE_FRAME = 300;
    private static final int REPLAY_COMPARE_FRAME = 800;
    private static final int REPLAY_CONTINUE_FRAMES = 600;
    private static final int SAVE_GAME_ID = 0x5A5E0001;

    /**
     * Starts a live game from a saved game and reads the saved game into it.
     *
     * @param gameData the installed game data
     * @param mapPath  the map file of the saved game
     * @param data     the saved game
     * @return the loaded game
     * @throws IOException if the saved game cannot start a game
     */
    private static @NotNull SaveGameRoundTripScenario.Loaded loadLive(@NotNull GameData gameData, @NotNull Path mapPath, byte @NotNull [] data) throws IOException {
        SaveGameFile file = SaveGameFile.parse(data);
        LiveGame live = SaveGameSession.read(file).createLiveGame();
        ReplayRuntime runtime = LiveMapGameScenario.startLive(gameData, live, mapPath);

        SaveGameUtils.read(file, new SaveGameContext(runtime, live));

        return new SaveGameRoundTripScenario.Loaded(runtime, live);
    }


    @Test
    void saved_melee_game_against_computers_resaves_and_continues_identically() throws Exception {
        Path installationDirectory = ExternalInput.INSTALLATION.getPath();
        Path mapPath = ExternalInput.MAPS.resolveFile("Download", "BloodBath.scm");

        byte[] mapData = MpqArchive.open(LocalFile.of(mapPath)).readFile(SCENARIO_PATH);
        MeleeGameSetup setup = new MeleeGameSetup(mapData,
                                                  PLAYER_NAME, ScrRaceIds.ZERG, HUMAN_ROOM_SLOT,
                                                  new int[]{ScrRaceIds.TERRAN, ScrRaceIds.PROTOSS, ScrRaceIds.ZERG},
                                                  GameSpeed.FASTEST);

        SaveGameRoundTripScenario.assumeSelected(MELEE_CASE_NAME);

        try (GameData gameData = GameData.loadFrom(LocalFolder.of(installationDirectory), TestWorkUtils.getCompute())) {
            LiveGame savedLive = new LiveGame(setup, SEED);
            ReplayRuntime saved = LiveMapGameScenario.startLive(gameData, savedLive, mapPath);

            while (saved.getGame().getCurrentFrame() < MELEE_SAVE_FRAME) {
                LiveMapGameScenario.stepFrame(saved, savedLive);
            }

            SaveGameRoundTripScenario.Result result = SaveGameRoundTripScenario.compare(saved, savedLive, file -> {
                LiveGame loadedLive = SaveGameSession.read(file).createLiveGame();
                ReplayRuntime loaded = LiveMapGameScenario.startLive(gameData, loadedLive, mapPath);

                SaveGameUtils.read(file, new SaveGameContext(loaded, loadedLive));

                return new SaveGameRoundTripScenario.Loaded(loaded, loadedLive);
            }, CONTINUE_FRAMES, LiveMapGameScenario::stepFrame);

            System.out.println("SAVE LIVE ROUND TRIP " + MELEE_CASE_NAME + " @" + MELEE_SAVE_FRAME + ": " + result.describe());

            Assertions.assertTrue(result.isResavedIdentically(), () -> result.describe());
            Assertions.assertEquals(-1, result.getFirstHashMismatchFrame(), () -> result.describe());
        }
    }

    @Test
    void replay_of_a_loaded_game_that_saved_plays_and_saves_like_the_live_game() throws Exception {
        Path installationDirectory = ExternalInput.INSTALLATION.getPath();
        Path mapPath = ExternalInput.MAPS.resolveFile("Download", "BloodBath.scm");

        byte[] mapData = MpqArchive.open(LocalFile.of(mapPath)).readFile(SCENARIO_PATH);
        MeleeGameSetup setup = new MeleeGameSetup(mapData,
                                                  PLAYER_NAME, ScrRaceIds.ZERG, HUMAN_ROOM_SLOT,
                                                  new int[]{ScrRaceIds.TERRAN, ScrRaceIds.PROTOSS, ScrRaceIds.ZERG},
                                                  GameSpeed.FASTEST);
        SaveGameDescription description = SaveGameRoundTripScenario.createDescription(false, REPLAY_CASE_NAME);

        SaveGameRoundTripScenario.assumeSelected(REPLAY_CASE_NAME);

        try (GameData gameData = GameData.loadFrom(LocalFolder.of(installationDirectory), TestWorkUtils.getCompute())) {
            LiveGame savedLive = new LiveGame(setup, SEED);
            ReplayRuntime saved = LiveMapGameScenario.startLive(gameData, savedLive, mapPath);

            while (saved.getGame().getCurrentFrame() < MELEE_SAVE_FRAME) {
                LiveMapGameScenario.stepFrame(saved, savedLive);
            }

            SaveGameFile file = SaveGameUtils.write(new SaveGameContext(saved, savedLive), description, SAVE_GAME_ID);
            LiveGame loadedLive = SaveGameSession.read(file).createLiveGame();
            ReplayRuntime loaded = LiveMapGameScenario.startLive(gameData, loadedLive, mapPath);

            SaveGameUtils.read(file, new SaveGameContext(loaded, loadedLive));

            int startFrame = loaded.getGame().getCurrentFrame();
            int recordSlot = loadedLive.getLocalSlot();
            List<Long> hashes = new ArrayList<>();
            byte[] liveSave = null;

            // The live game saves once as a Save Game command does, then writes a copy of the game, which keeps no save point.
            for (int frame = 0; frame < REPLAY_FRAMES; frame++) {
                if (frame == REPLAY_SAVE_FRAME) {
                    SaveGameUtils.write(new SaveGameContext(loaded, loadedLive), description, SAVE_GAME_ID);
                }

                if (frame == REPLAY_COMPARE_FRAME) {
                    liveSave = SaveGameUtils.write(new SaveGameContext(loaded, recordSlot), description, SAVE_GAME_ID).toByteArray();
                }

                LiveMapGameScenario.stepFrame(loaded, loadedLive);
                hashes.add(loaded.getGame().getEngineGame().computeSharedStateHash());
            }

            ReplayFile replay = ReplayFile.parse(loadedLive.writeReplay(loaded.getGame().getCurrentFrame(), 0));
            ReplayRuntime playback = SaveGameRoundTripScenario.startReplay(gameData, replay);
            byte[] replaySave = null;

            Assertions.assertNotNull(replay.getSavedGame());
            Assertions.assertEquals(1, replay.getSavePoints().size());
            Assertions.assertEquals(startFrame, playback.getGame().getCurrentFrame());

            // The replay's observer view keeps other local state than the player's view, so the shared state is compared.
            for (int frame = 0; frame < REPLAY_FRAMES; frame++) {
                if (frame == REPLAY_COMPARE_FRAME) {
                    replaySave = SaveGameUtils.write(new SaveGameContext(playback, recordSlot), description, SAVE_GAME_ID).toByteArray();
                }

                Assertions.assertTrue(SaveGameRoundTripScenario.stepFrame(playback));
                Assertions.assertEquals(hashes.get(frame), playback.getGame().getEngineGame().computeSharedStateHash(), "frame " + (startFrame + frame));
            }

            Assertions.assertNotNull(liveSave);
            Assertions.assertNotNull(replaySave);

            SaveGameRoundTripScenario.Loaded fromLive = loadLive(gameData, mapPath, liveSave);
            SaveGameRoundTripScenario.Loaded fromReplay = loadLive(gameData, mapPath, replaySave);

            for (int frame = 0; frame < REPLAY_CONTINUE_FRAMES; frame++) {
                Assertions.assertEquals(fromLive.getRuntime().getGame().getEngineGame().computeSharedStateHash(),
                                        fromReplay.getRuntime().getGame().getEngineGame().computeSharedStateHash(),
                                        "loaded frame " + fromLive.getRuntime().getGame().getCurrentFrame());

                LiveMapGameScenario.stepFrame(fromLive.getRuntime(), fromLive.getLive());
                LiveMapGameScenario.stepFrame(fromReplay.getRuntime(), fromReplay.getLive());
            }
        }
    }
}
