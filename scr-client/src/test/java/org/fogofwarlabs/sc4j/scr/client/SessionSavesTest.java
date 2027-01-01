package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.base.file.LocalFile;
import org.fogofwarlabs.sc4j.base.file.LocalFolder;
import org.fogofwarlabs.sc4j.engine.mod.ModFiles;
import org.fogofwarlabs.sc4j.scr.client.glue.popup.GlueSavePopup;
import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.core.test.TestWorkUtils;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrSaveRequester;
import org.fogofwarlabs.sc4j.scr.game.frame.GameSpeed;
import org.fogofwarlabs.sc4j.scr.game.session.setup.MeleeGameSetup;
import org.fogofwarlabs.sc4j.scr.game.test.GameTestResources;
import org.fogofwarlabs.sc4j.scr.game.test.RunningGameScenario;
import org.fogofwarlabs.sc4j.scr.game.test.StateDigestCheck;
import org.fogofwarlabs.sc4j.scr.net.test.TestModAccess;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/**
 * Verifies that a saved game resumes at its saved frame, that a save under a name which is no file name reports its failure, that an executed
 * Load Game command leaves its file for the client, and that a save of a replay leaves its playback unchanged.
 */
@RequiresInstallation
final class SessionSavesTest {
    private static final int SAVE_FRAME = 1500;
    private static final int CONTINUE_FRAMES = 800;
    private static final int SAVE_WAIT_FRAMES = 4;
    private static final @NotNull String SAVE_NAME = "round trip";
    private static final @NotNull String BAD_SAVE_NAME = "a?b";
    /**
     * The installed melee map of the saved game and its lobby: the human's race and the computer's race.
     */
    private static final @NotNull String MELEE_MAP = "(2)Bottleneck.scm";
    private static final @NotNull String PLAYER_NAME = "tester";
    private static final @NotNull String PLAYER_RACE = "protoss";
    private static final @NotNull String COMPUTER_RACE = "zerg";

    /**
     * The frame a replay is saved at and the frame its playback is compared at.
     */
    private static final int REPLAY_SAVE_FRAME = 500;
    private static final int REPLAY_COMPARED_FRAME = 700;

    /**
     * Loads a saved game with the borrowed installation and captures each resumed observable-state digest.
     *
     * @param installation          the borrowed installation
     * @param installationDirectory the installed data directory
     * @param file                  the saved game path
     * @param savedFrame            the expected saved frame
     * @param frames                the number of resumed frames
     * @return the ordered resumed observable-state digests
     * @throws IOException if the saved game cannot be loaded
     */
    private static @NotNull List<Long> loadAndContinue(@NotNull ScrInstallation installation,
                                                       @NotNull LocalFolder installationDirectory,
                                                       @NotNull Path file,
                                                       int savedFrame,
                                                       int frames) throws IOException {
        List<Long> stateDigests = new ArrayList<>();
        ModFiles files = TestModAccess.createAllowing(file.getParent()).getFiles();

        try (ClientSession loaded = ClientSession.startSavedGame(TestWorkUtils.getScope(), installationDirectory, installation,
                                                                 LocalFile.of(file), files, null)) {
            loaded.getCamera().setViewportSize(RunningGameScenario.VIEWPORT_WIDTH, RunningGameScenario.VIEWPORT_HEIGHT);
            loaded.startReplay();

            Assertions.assertTrue(loaded.getSaves().isSavedGame());
            Assertions.assertEquals(savedFrame, loaded.getGame().getCurrentFrame(), loaded.getStatus());

            for (int frame = 0; frame < frames; frame++) {
                Assertions.assertTrue(loaded.stepFrame(false), loaded.getStatus());
                stateDigests.add(StateDigestCheck.digestObservableState(loaded.getGame()));
            }
        }

        return stateDigests;
    }

    /**
     * Starts the melee game of these tests with a save folder.
     *
     * @param installation the borrowed installation
     * @param folder       the save folder
     * @return the started session
     * @throws IOException if the map cannot be read
     */
    private static @NotNull ClientSession startGame(@NotNull ScrInstallation installation, @NotNull Path folder) throws IOException {
        LocalFile map = LocalFile.of(ExternalInput.INSTALLATION.resolveFile(ExternalInput.MAPS_FOLDER, MELEE_MAP));
        MeleeGameSetup setup = MeleeGameSetup.load(map, PLAYER_NAME, PLAYER_RACE, COMPUTER_RACE, 0, GameSpeed.FASTEST);
        ClientSession session = ClientSession.startMelee(TestWorkUtils.getScope(), LocalFolder.of(ExternalInput.INSTALLATION.getPath()),
                                                         installation, map, setup, ClientSessionScenario.GAME_SEED, null);

        session.getSaves().setDirectory(LocalFolder.of(folder));
        session.getCamera().setViewportSize(RunningGameScenario.VIEWPORT_WIDTH, RunningGameScenario.VIEWPORT_HEIGHT);
        session.startReplay();

        return session;
    }

    private static void step(@NotNull ClientSession session, int frames) {
        for (int frame = 0; frame < frames; frame++) {
            Assertions.assertTrue(session.stepFrame(false), session.getStatus());
        }
    }

    private static void advanceToFrame(@NotNull ClientSession session, int frame) {
        while (session.getLastCompletedFrame() < frame) {
            Assertions.assertTrue(session.stepFrame(false), session.getStatus());
        }
    }

    /**
     * @return the observable state of the test replay at {@link #REPLAY_COMPARED_FRAME}
     */
    private static long playReplay(@NotNull Path folder, boolean save) throws IOException {
        Path replay = GameTestResources.getPath(GameTestResources.REPLAY_PVP_FORTRESS);

        try (ClientSession session = ClientSession.load(TestWorkUtils.getScope(), LocalFolder.of(ExternalInput.INSTALLATION.getPath()),
                                                        LocalFile.of(replay))) {
            session.getSaves().setDirectory(LocalFolder.of(folder));
            session.getCamera().setViewportSize(RunningGameScenario.VIEWPORT_WIDTH, RunningGameScenario.VIEWPORT_HEIGHT);
            session.startReplay();
            advanceToFrame(session, REPLAY_SAVE_FRAME);

            if (save) {
                ScrSaveRequester requester = session.getSaves().createReplaySaveRequester();

                Assertions.assertNotNull(requester);
                Assertions.assertFalse(requester.saveGame(BAD_SAVE_NAME, 0));
                Assertions.assertTrue(requester.saveGame(SAVE_NAME, session.getActivePlayers()[0]));
            }

            advanceToFrame(session, REPLAY_COMPARED_FRAME);

            return StateDigestCheck.digestObservableState(session.getGame());
        }
    }


    /**
     * A saved game resumes at its saved frame, and two loads continue with matching observable-state digests. The live game continues after the save.
     */
    @Test
    void saved_game_loads_at_saved_frame_and_two_loads_continue_alike(@TempDir @NotNull Path folder) throws IOException {
        LocalFolder gameDirectory = LocalFolder.of(ExternalInput.INSTALLATION.getPath());

        try (ScrInstallation installation = ScrInstallation.open(gameDirectory, TestWorkUtils.getCompute())) {
            int savedFrame;
            Path file;

            try (ClientSession live = startGame(installation, folder)) {
                file = folder.resolve(SAVE_NAME + live.getSaves().getKind().getExtension());

                while (live.getGame().getCurrentFrame() < SAVE_FRAME) {
                    Assertions.assertTrue(live.stepFrame(false), live.getStatus());
                }

                Assertions.assertTrue(live.getSaves().canOpenSaveDialog(0));

                live.getSaves().requestSave(SAVE_NAME.getBytes(StandardCharsets.UTF_8), 0);

                int waited = 0;
                int frameBeforeStep = live.getGame().getCurrentFrame();

                while (!Files.isRegularFile(file) && waited++ < SAVE_WAIT_FRAMES) {
                    frameBeforeStep = live.getGame().getCurrentFrame();

                    Assertions.assertTrue(live.stepFrame(false), live.getStatus());
                }

                Assertions.assertTrue(Files.isRegularFile(file), "the Save Game command wrote the file");
                Assertions.assertNull(live.getSaves().takeFailure());

                // The file holds the game as the command found it: before the game update of the frame whose turn ran it.
                savedFrame = frameBeforeStep;

                step(live, CONTINUE_FRAMES);
            }

            List<Long> loadedStateDigests = loadAndContinue(installation, gameDirectory, file, savedFrame, CONTINUE_FRAMES + 1);
            List<Long> reloadedStateDigests = loadAndContinue(installation, gameDirectory, file, savedFrame, CONTINUE_FRAMES + 1);

            Assertions.assertEquals(loadedStateDigests, reloadedStateDigests, "two loads of the file continue alike");
        }
    }

    @Test
    void request_save_should_report_a_name_that_is_no_file_name(@TempDir @NotNull Path folder) throws IOException {
        try (ScrInstallation installation = ScrInstallation.open(LocalFolder.of(ExternalInput.INSTALLATION.getPath()), TestWorkUtils.getCompute());
             ClientSession session = startGame(installation, folder)) {
            session.getSaves().requestSave(BAD_SAVE_NAME.getBytes(StandardCharsets.UTF_8), 0);
            step(session, SAVE_WAIT_FRAMES);

            Assertions.assertEquals(GlueSavePopup.RESERVED_FILE_NAME_KEY, session.getSaves().takeFailure());
            Assertions.assertNull(session.getSaves().takeFailure(), "the failure is taken once");
        }
    }

    @Test
    void request_load_should_leave_the_saved_game_for_the_client(@TempDir @NotNull Path folder) throws IOException {
        try (ScrInstallation installation = ScrInstallation.open(LocalFolder.of(ExternalInput.INSTALLATION.getPath()), TestWorkUtils.getCompute());
             ClientSession session = startGame(installation, folder)) {
            LocalFile file = LocalFile.of(Files.createFile(folder.resolve(SAVE_NAME + session.getSaves().getKind().getExtension())));

            session.getSaves().requestLoad(file);

            Assertions.assertNull(session.getSaves().takeRequestedLoad(), "the command has not run yet");

            step(session, SAVE_WAIT_FRAMES);

            Assertions.assertEquals(file, session.getSaves().takeRequestedLoad());
            Assertions.assertNull(session.getSaves().takeRequestedLoad(), "the file is taken once");
        }
    }

    @Test
    void save_of_a_replay_should_leave_its_playback_unchanged(@TempDir @NotNull Path folder) throws IOException {
        long played = playReplay(folder, false);

        Assertions.assertEquals(played, playReplay(folder, true));

        try (Stream<Path> files = Files.list(folder)) {
            Assertions.assertEquals(1, files.count(), "only the save with a valid name wrote a file");
        }
    }
}
