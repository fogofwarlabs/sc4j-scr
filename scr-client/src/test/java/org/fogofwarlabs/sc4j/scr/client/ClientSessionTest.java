package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.file.LocalFile;
import org.fogofwarlabs.sc4j.base.file.LocalFolder;
import org.fogofwarlabs.sc4j.base.json.JsonReader;
import org.fogofwarlabs.sc4j.engine.session.GameSession;
import org.fogofwarlabs.sc4j.engine.session.SimulationPacer;
import org.fogofwarlabs.sc4j.scr.client.extension.SnapshotlessSimulationExtension;
import org.fogofwarlabs.sc4j.scr.client.world.ClientCamera;
import org.fogofwarlabs.sc4j.scr.content.ScrUnitIds;
import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.core.test.TestWorkUtils;
import org.fogofwarlabs.sc4j.scr.data.format.casc.SoundPathResolver;
import org.fogofwarlabs.sc4j.scr.data.format.chk.ChkUnit;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayCommand;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayCommandIds;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayFile;
import org.fogofwarlabs.sc4j.scr.data.format.terrain.TerrainTileset;
import org.fogofwarlabs.sc4j.scr.data.type.constant.ButtonSetIds;
import org.fogofwarlabs.sc4j.scr.game.frame.GameExecutionScope;
import org.fogofwarlabs.sc4j.scr.game.frame.GameSpeed;
import org.fogofwarlabs.sc4j.scr.game.player.Player;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTypes;
import org.fogofwarlabs.sc4j.scr.game.presentation.*;
import org.fogofwarlabs.sc4j.scr.game.session.setup.MeleeGameSetup;
import org.fogofwarlabs.sc4j.scr.game.sprite.Sprite;
import org.fogofwarlabs.sc4j.scr.game.sprite.SpritePool;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.state.GameData;
import org.fogofwarlabs.sc4j.scr.game.state.GameEnd;
import org.fogofwarlabs.sc4j.scr.game.state.GameLoader;
import org.fogofwarlabs.sc4j.scr.game.test.GameTestResources;
import org.fogofwarlabs.sc4j.scr.game.test.RunningGameScenario;
import org.fogofwarlabs.sc4j.scr.game.test.TriggerEventsAssert;
import org.fogofwarlabs.sc4j.scr.game.trigger.ScrTriggerContext;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.region.LocalInterfaceState;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.region.LocalView;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitPool;
import org.fogofwarlabs.sc4j.scr.game.visibility.LocalVision;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/**
 * Verifies that a client session loads synthetic replays without executing them, retains startup and frame failures, ends a frame failure
 * by a seek back past it, seeks back by a restart a replay whose game cannot snapshot, restarts installed replays with their camera and vision,
 * starts a replay at the first human start location and at the viewer's speed setting, runs the paused viewer's held loops, plays alike whatever
 * the audio set and seeks, keeps the viewer's local view over a seek back, reports command errors and notifications of live games, writes the
 * replay of a stopped live game and ends an EUD replay at its EUD failure.
 */
@RequiresInstallation
final class ClientSessionTest {
    private static final int FIRST_PLAYER = 0x01;
    /**
     * The vision mask of the eight playable players.
     */
    private static final int ALL_PLAYERS_MASK = 0xFF;

    /**
     * The frame of {@link GameTestResources#REPLAY_STALE_RESTART_GAME} whose stale Restart Game command ends native replay playback.
     */
    private static final int STALE_RESTART_GAME_FRAME = 14988;

    /**
     * The game type and the victory condition that the header of the one-on-one replay records.
     */
    private static final int ONE_ON_ONE_GAME_TYPE = 4;
    private static final int RECORDED_VICTORY_CONDITION = 7;
    /**
     * The unit types the one-on-one replay starts with: the mineral field types, the geyser, the Drone and the Hatchery.
     */
    private static final int FIRST_MINERAL_FIELD_TYPE = 176;
    private static final int LAST_MINERAL_FIELD_TYPE = 178;
    private static final int VESPENE_GEYSER_TYPE = 188;
    private static final int DRONE_TYPE = 41;
    private static final int HATCHERY_TYPE = 131;
    private static final int STARTING_WORKERS = 8;
    private static final int STARTING_BASES = 2;

    /**
     * A frame whose phase is left open in the running world, which stops its next step, and the state frame of that step.
     */
    private static final int OPEN_PHASE_FRAME = 100;
    private static final int INTERRUPTED_STATE_FRAME = 2;

    private static final int KEEP_ALIVE_COMMAND_TYPE = 0x05;
    private static final int PAUSE_COMMAND_TYPE = 0x10;
    /**
     * A command type without a dispatcher, which the parser skips with the rest of its command block.
     */
    private static final int UNKNOWN_COMMAND_TYPE = 0xFF;
    /**
     * The frames the synthetic commands are recorded at.
     */
    private static final int COMMAND_FRAME = 2;
    private static final int SKIPPED_COMMAND_FRAME = 3;

    /**
     * The view of the playback runs that switch the audio set and seek.
     */
    private static final int PLAYBACK_VIEWPORT_WIDTH = 980;
    private static final int PLAYBACK_VIEWPORT_HEIGHT = 668;
    /**
     * The sound whose classic and remastered files differ ({@code Misc\Buzz.wav}).
     */
    private static final int BUZZ_SOUND = 2;
    /**
     * The frames played, and the frame at which the audio set switches.
     */
    private static final int PLAYED_FRAMES = 2000;
    private static final int SWITCH_FRAME = 1000;
    /**
     * The seek and step targets as fractions of the replay's frames: a seek to two thirds, back to one third, steps to one half, a seek back to
     * one quarter, muted steps to one third and a seek to one half.
     */
    private static final int TWO_THIRDS_MULTIPLIER = 2;
    private static final int THIRD_DIVISOR = 3;
    private static final int HALF_DIVISOR = 2;
    private static final int QUARTER_DIVISOR = 4;

    /**
     * The name the replay of the campaign mission whose start screen is checked is copied to.
     */
    private static final @NotNull String CAMPAIGN_REPLAY_FILE_NAME = "campaign-bw-zerg-2-transmissions.rep";
    /**
     * The player slot of the mission's human, the replay local player of the viewer.
     */
    private static final int REPLAY_LOCAL_PLAYER = 3;
    /**
     * The game screen of a {@code 1280 x 800} window at {@code 480} rows, and a screen taller than the map allows.
     */
    private static final int SCREEN_WIDTH = 768;
    private static final int SCREEN_HEIGHT = 480;
    private static final int TALL_SCREEN_HEIGHT = 1000;
    /**
     * The frames after the viewer's Play until its Replay Speed command ran: the next turn step sends it and the one after runs it.
     */
    private static final int REPLAY_SPEED_COMMAND_FRAMES = 4;
    /**
     * The frame the viewer pauses the replay at, and the held paused game loops one update of the paused viewer runs.
     */
    private static final int PAUSE_FRAME = 24;
    private static final int PAUSED_LOOPS = 8;
    /**
     * The frame a seek back from the paused frame brings the replay to, and a frame after the paused frame that the replay plays to after it.
     */
    private static final int SEEK_BACK_FRAME = 12;
    private static final int AFTER_PAUSE_FRAME = 48;
    /**
     * The frame after which a game loop fails part way, the frame a seek back past the failed loop brings the replay to, and a frame after the
     * failed loop that the replay plays to after the seek.
     */
    private static final int FAILED_LOOP_FRAME = 36;
    private static final int SEEK_BEFORE_FAILURE_FRAME = 12;
    private static final int AFTER_FAILURE_FRAME = 60;
    /**
     * The frame at which the viewer selects units, before the replay player's snapshot at tick {@code 1000}, the frame the viewer seeks back from
     * and the frame after the snapshot it seeks back to, the number of Probes the viewer selects, and the camera center the viewer moves to before
     * the seek.
     */
    private static final int VIEWER_SELECTION_FRAME = 4;
    private static final int LOCAL_VIEW_SEEK_FROM_FRAME = 1300;
    private static final int LOCAL_VIEW_SEEK_BACK_FRAME = 1200;
    private static final int VIEWER_SELECTED_UNITS = 2;
    private static final float VIEWER_CAMERA_X = 1200.0f;
    private static final float VIEWER_CAMERA_Y = 900.0f;
    /**
     * The screen top-left corners centered on the start location in the screen width and the 383-row play view, and with the tall screen clamped
     * to the map.
     */
    private static final int START_SCREEN_X = 2976;
    private static final int START_SCREEN_Y = 3569;
    private static final int CLAMPED_SCREEN_Y = 3096;

    /**
     * The Fastest game speed of the live games.
     */
    private static final int FASTEST_SPEED = 6;
    /**
     * The campaign mission the command error tests play, its human's name and the locale.
     */
    private static final @NotNull String CAMPAIGN_MISSION = "bw-terran-1";
    private static final @NotNull String PLAYER_NAME = "Tester";
    private static final @NotNull String LOCALE = "enUS";

    private static final int MISSION_START_FRAMES = 4;
    private static final int ERROR_WAIT_MULTIPLIER = 4;
    private static final int ERROR_WAIT_FRAMES = MISSION_START_FRAMES * ERROR_WAIT_MULTIPLIER;
    private static final int TRAINING_FRAMES = 600;

    private static final int SELECT_OPCODE = ReplayCommandIds.SELECT_121;
    private static final int TRAIN_OPCODE = ReplayCommandIds.TRAIN;
    private static final int BUILD_OPCODE = ReplayCommandIds.BUILD;

    private static final int BUILDING_MINERALS = 1000;
    /**
     * Order {@code PlaceBuilding} ({@code 30}), the SCV's build order.
     */
    private static final int PLACE_BUILDING_ORDER = 30;
    private static final int TILE_SIZE = 32;

    private static final int MINERALS_TEXT = 850;
    /**
     * The text of placement code {@code 4} (blocked).
     */
    private static final int BLOCKED_TEXT = 856;

    /**
     * The installed maps and the lobby of the live melee games: the human's name and race.
     */
    private static final @NotNull String MELEE_PLAYER_NAME = "tester";
    private static final @NotNull String MELEE_PLAYER_RACE = "terran";
    /**
     * The file the replay of a live game is saved to.
     */
    private static final @NotNull String LAST_REPLAY_FILE_NAME = "LastReplay.rep";

    /**
     * The frames a live game of the EUD worm growing map, whose first view read stops the frame, may run after the stop, and the Stop command type.
     */
    private static final int MAXIMUM_STOP_FRAMES = 1000;
    private static final int STOP_COMMAND_TYPE = 0x1A;

    /**
     * The frames the live game of the civilization defense map runs before its replay is viewed.
     */
    private static final int EUD_LIVE_FRAMES = 400;
    /**
     * The frame at which the replay branch of the civilization defense map reads an EUD address without a classic region.
     */
    private static final int EUD_FAILURE_FRAME = 2;
    /**
     * The error-notice value shown when the replay branch reaches an unrepresented EUD address.
     */
    private static final int EUD_FAILURE_CODE = 0xD7279F57;
    /**
     * The game view the viewer inputs supply: half the viewport in each direction.
     */
    private static final int VIEWPORT_DIVISOR = 2;
    private static final int VIEW_WIDTH = RunningGameScenario.VIEWPORT_WIDTH / VIEWPORT_DIVISOR;
    private static final int VIEW_HEIGHT = RunningGameScenario.VIEWPORT_HEIGHT / VIEWPORT_DIVISOR;
    private static final @NotNull Charset SOURCE_PATH_CHARSET = Charset.forName("x-windows-949");

    private static final @NotNull String NETWORK_TEXTS = "locales/enUS/Assets/rez/network.json";
    private static final @NotNull String STATISTICS_TEXTS = "locales/enUS/Assets/rez/stat_txt.json";
    private static final @NotNull String TEXT_KEY = "Key";
    private static final @NotNull String TEXT_VALUE = "Value";

    /**
     * Plays the same frame sequence while switching the audio set at its midpoint.
     *
     * @param session the playback session
     * @return the completed frame and random-state counters
     */
    private static @NotNull String playFramesAndDescribeState(@NotNull ClientSession session) {
        session.getCamera().setViewportSize(PLAYBACK_VIEWPORT_WIDTH, PLAYBACK_VIEWPORT_HEIGHT);
        session.startReplay();

        for (int frame = 0; frame < PLAYED_FRAMES && session.stepFrame(true); frame++) {
            if (frame == SWITCH_FRAME) {
                session.setAudioSet(session.getAudioSet() == SoundPathResolver.AudioSet.CLASSIC
                                    ? SoundPathResolver.AudioSet.REMASTERED
                                    : SoundPathResolver.AudioSet.CLASSIC);
            }
        }

        return session.getLastCompletedFrame() + " " + Integer.toUnsignedString(session.getGame().getRandom().getState()) + " " +
               session.getGame().getRandom().getTotalRandomCounts();
    }

    /**
     * Steps playback until the requested frame or the session stops.
     *
     * @param session the playback session
     * @param frame   the target completed frame
     * @param audible whether the stepped loops play their sounds
     */
    private static void advanceToFrame(@NotNull ClientSession session, long frame, boolean audible) {
        while (session.getLastCompletedFrame() < frame && session.stepFrame(audible)) {
        }
    }

    /**
     * Seeks the replay to a frame through the seek of its replay player, one seek budget per update, as the viewer does; a frame before the last
     * completed frame restores a snapshot of the same game first.
     *
     * @param session the playback session
     * @param frame   the target frame
     */
    private static void seekToFrame(@NotNull ClientSession session, long frame) {
        Game game = session.getGame();

        session.requestSeek(frame);

        Assertions.assertSame(game, session.getGame(), "A seek keeps the game.");

        while (session.isSeeking() && session.updateSeek() > 0) {
        }

        Assertions.assertFalse(session.isSeeking(), session.getStatus());
        Assertions.assertEquals(frame, session.getLastCompletedFrame(), session.getStatus());
    }

    /**
     * Reads the tick of the started game's simulation: the game loops the replay player ran since the replay's start.
     *
     * @param session the playback session
     * @return the tick
     */
    private static int readTick(@NotNull ClientSession session) {
        GameSession gameSession = session.getGameSession();

        Assertions.assertNotNull(gameSession, session.getStatus());

        return gameSession.getSimulation().getTick();
    }

    /**
     * Describes the final state of a played session.
     *
     * @param session the playback session
     * @return the last completed frame, the RNG state and count, and the session status
     */
    private static @NotNull String describeFinalState(@NotNull ClientSession session) {
        return session.getLastCompletedFrame() + " " + session.getGame().getRandom().getState() + "/" +
               session.getGame().getRandom().getTotalRandomCounts() + " " + session.getStatus();
    }

    /**
     * Sizes the viewport, starts the mission and runs its first frames.
     *
     * @param session the started campaign session
     */
    private static void startMission(@NotNull ClientSession session) {
        session.getCamera().setViewportSize(RunningGameScenario.VIEWPORT_WIDTH, RunningGameScenario.VIEWPORT_HEIGHT);
        session.startReplay();

        for (int frame = 0; frame < MISSION_START_FRAMES; frame++) {
            session.stepFrame(false);
        }
    }

    /**
     * Queues a Select command of one unit of the local player.
     *
     * @param session the running session
     * @param player  the local player
     * @param handle  the unit handle
     */
    private static void selectUnit(@NotNull ClientSession session, int player, int handle) {
        session.submitLocalCommand(player,
                                   SELECT_OPCODE,
                                   new byte[]{1, (byte) handle, (byte) (handle >>> Byte.SIZE), (byte) (handle >>> Short.SIZE),
                                              (byte) (handle >>> (Integer.SIZE - Byte.SIZE))});
    }

    /**
     * Finds the first allocated unit of the required type and owner.
     *
     * @param game  the initialized world
     * @param owner the required owner
     * @param type  the required unit type
     * @return the matching unit
     * @throws AssertionError if the fixture contains no matching unit
     */
    private static @NotNull Unit findUnit(@NotNull Game game, int owner, int type) {
        UnitPool pool = game.getUnitSystem().getUnitPool();

        Assertions.assertNotNull(pool);

        for (int index = 1; index <= pool.getCapacity(); index++) {
            if (pool.isAllocated(index) && pool.getUnit(index).getOwnerIndex() == owner && pool.getUnit(index).getUnitId() == type) {
                return pool.getUnit(index);
            }
        }

        throw Exceptions.newAssertionError("No unit of type {0}", type);
    }

    /**
     * Finds the first allocated units of a type that have a sprite.
     *
     * @param game  the initialized world
     * @param type  the unit type
     * @param count the number of units
     * @return the units in pool order
     * @throws AssertionError if the world has fewer such units
     */
    private static @NotNull Unit @NotNull [] findUnits(@NotNull Game game, int type, int count) {
        UnitPool pool = game.getUnitSystem().getUnitPool();
        List<Unit> found = new ArrayList<>();

        Assertions.assertNotNull(pool);

        for (int index = 1; index <= pool.getCapacity() && found.size() < count; index++) {
            if (pool.isAllocated(index) && pool.getUnit(index).getUnitId() == type && pool.getUnit(index).getSpriteOrNull() != null) {
                found.add(pool.getUnit(index));
            }
        }

        Assertions.assertEquals(count, found.size(), "units of type " + type);

        return found.toArray(Unit[]::new);
    }

    /**
     * Selects units in the local selection and marks their circles as the console does, as a local action of the game.
     *
     * @param session the playback session
     * @param units   the selected units
     */
    private static void selectLocally(@NotNull ClientSession session, @NotNull Unit @NotNull [] units) {
        Game game = session.getGame();
        InterfaceLink link = game.getInterfaceLink();

        link.runLocalAction(() -> {
            UnitPool pool = game.getUnitSystem().getUnitPool();
            LocalSelection selection = link.getLocalSelection();
            Unit[] previous = new Unit[LocalSelection.CAPACITY];

            Assertions.assertNotNull(pool);

            for (int position = 0; position < LocalSelection.CAPACITY; position++) {
                int poolIndex = selection.getSelectedPoolIndex(position);

                previous[position] = poolIndex == LocalSelection.EMPTY_SLOT ? null : pool.getUnit(poolIndex);
            }

            selection.showSelection(units);
            session.getPresentation().getSelectionImages().changeLocalSelection(previous, units);
        });
    }

    /**
     * @param sprite the sprite, or {@code null}
     * @return {@code true} if the sprite is selected or shows its selection circle, {@code false} otherwise
     */
    private static boolean isMarked(@Nullable Sprite sprite) {
        return sprite != null && (sprite.getFlags() & (Sprite.FLAG_SELECTED | Sprite.FLAG_SELECTION_CIRCLE)) != 0;
    }

    /**
     * Supplies the local viewer inputs and initializes message layouts on their first use.
     *
     * @param game the replay world
     * @throws IOException if the installed status texts cannot be read
     */
    private static void supplyViewerInputs(@NotNull Game game) throws IOException {
        MessageLines lines = game.getInterfaceLink().getMessageLines();

        if (!lines.hasLayout()) {
            lines.setLayout(text -> new int[]{text.length});
            lines.setHostClock(() -> game.getCurrentFrame() * GameSpeed.FASTEST_DURATION);
            lines.setSubtitles(Boolean.TRUE);

            Map<String, byte[]> keyed = new HashMap<>();
            List<byte[]> numbered = new ArrayList<>();

            GameData networkData = game.getGameData();

            Assertions.assertNotNull(networkData);

            if (JsonReader.parse(networkData.readInstalledFile(NETWORK_TEXTS)) instanceof List<?> entries) {
                for (Object entry : entries) {
                    if (entry instanceof Map<?, ?> record && record.get(TEXT_KEY) instanceof String key &&
                        record.get(TEXT_VALUE) instanceof String value) {
                        keyed.put(key, value.getBytes(StandardCharsets.UTF_8));
                    }
                }
            }

            GameData statisticsData = game.getGameData();

            Assertions.assertNotNull(statisticsData);

            if (JsonReader.parse(statisticsData.readInstalledFile(STATISTICS_TEXTS)) instanceof List<?> entries) {
                for (Object entry : entries) {
                    numbered.add(entry instanceof Map<?, ?> record && record.get(TEXT_VALUE) instanceof String value
                                 ? value.getBytes(StandardCharsets.UTF_8)
                                 : null);
                }
            }

            lines.setStatusTexts(new MessageLines.StatusTexts() {
                /**
                 * Resolves a localized keyed text.
                 *
                 * @param key the string key
                 * @return the localized text bytes, or {@code null} when the key is unknown
                 */
                @Override
                public byte @Nullable [] resolveKeyedText(@NotNull String key) {
                    return keyed.get(key);
                }

                /**
                 * Resolves a localized numbered text.
                 *
                 * @param textId the 1-based {@code stat_txt} id
                 * @return the localized text bytes, or {@code null} when the id is unknown
                 */
                @Override
                public byte @Nullable [] resolveNumberedText(int textId) {
                    return textId >= 1 && textId <= numbered.size() ? numbered.get(textId - 1) : null;
                }
            });

            LocalInterfaceState local = game.getInterfaceLink().getLocalInterface();

            local.setMouseButtons(0);
            local.setChatMode(0);
            local.setGluePalette(0);
            local.setDisplayedButtonSet(ButtonSetIds.EMPTY);
            game.getInterfaceLink().getLocalKeyStates().setAllReleased();
            game.getInterfaceLink().getLocalView().setScreenGeometry(RunningGameScenario.VIEWPORT_WIDTH, RunningGameScenario.VIEWPORT_HEIGHT,
                                                                     LocalView.calculatePlayViewRows(RunningGameScenario.VIEWPORT_HEIGHT),
                                                                     game.getMap().getWidth() * TerrainTileset.TILE_SIZE -
                                                                     RunningGameScenario.VIEWPORT_WIDTH,
                                                                     game.getMap().getHeight() * TerrainTileset.TILE_SIZE -
                                                                     RunningGameScenario.VIEWPORT_HEIGHT);
        }

        game.getInterfaceLink().getLocalView().setView(game.getInterfaceLink().getLocalView().isKnown()
                                                       ? game.getInterfaceLink().getLocalView().getScreenX()
                                                       : 0,
                                                       game.getInterfaceLink().getLocalView().isKnown()
                                                       ? game.getInterfaceLink().getLocalView().getScreenY()
                                                       : 0,
                                                       VIEW_WIDTH, VIEW_HEIGHT);
        game.getInterfaceLink().getLocalView().takeWritten();
    }

    private static @NotNull SessionFailure requireFailure(@NotNull ClientSession session) {
        SessionFailure failure = session.findFailure();

        Assertions.assertNotNull(failure, session.getStatus());

        return failure;
    }

    @TempDir
    @Nullable Path temporaryDirectory;

    private @NotNull Path requireDirectory() {
        Path directory = this.temporaryDirectory;

        Assertions.assertNotNull(directory);

        return directory;
    }


    @Test
    void one_on_one_replay_starts_with_map_resources_two_bases_and_eight_workers() throws IOException {
        Path replayPath = GameTestResources.getPath(GameTestResources.REPLAY_ZVZ_HEARTBREAK_RIDGE);

        try (ClientSession session = ClientSession.load(TestWorkUtils.getScope(), LocalFolder.of(ExternalInput.INSTALLATION.getPath()),
                                                        LocalFile.of(replayPath))) {
            Assertions.assertEquals(ONE_ON_ONE_GAME_TYPE, session.getReplay().getHeader().getType());
            Assertions.assertEquals(RECORDED_VICTORY_CONDITION, session.getReplay().getHeader().getSettings().getVictoryCondition());

            session.getCamera().setViewportSize(RunningGameScenario.VIEWPORT_WIDTH, RunningGameScenario.VIEWPORT_HEIGHT);
            session.startReplay();

            UnitPool pool = session.getGame().getUnitSystem().getUnitPool();

            Assertions.assertNotNull(pool, session.getStatus());

            int mineralCount = 0;
            int geyserCount = 0;
            int workerCount = 0;
            int baseCount = 0;

            for (int unitIndex = 1; unitIndex <= pool.getCapacity(); unitIndex++) {
                if (!pool.isAllocated(unitIndex)) {
                    continue;
                }

                int unitType = pool.getUnit(unitIndex).getUnitId();

                if (unitType >= FIRST_MINERAL_FIELD_TYPE && unitType <= LAST_MINERAL_FIELD_TYPE) {
                    mineralCount++;
                }

                if (unitType == VESPENE_GEYSER_TYPE) {
                    geyserCount++;
                }

                if (unitType == DRONE_TYPE) {
                    workerCount++;
                }

                if (unitType == HATCHERY_TYPE) {
                    baseCount++;
                }
            }

            int sourceMinerals = 0;
            int sourceGeysers = 0;

            for (ChkUnit placement : session.getPlacements()) {
                if (placement.getUnitId() >= FIRST_MINERAL_FIELD_TYPE && placement.getUnitId() <= LAST_MINERAL_FIELD_TYPE) {
                    sourceMinerals++;
                }

                if (placement.getUnitId() == VESPENE_GEYSER_TYPE) {
                    sourceGeysers++;
                }
            }

            Assertions.assertTrue(sourceMinerals > 0);
            Assertions.assertTrue(sourceGeysers > 0);
            Assertions.assertEquals(sourceMinerals, mineralCount);
            Assertions.assertEquals(sourceGeysers, geyserCount);
            Assertions.assertEquals(STARTING_WORKERS, workerCount);
            Assertions.assertEquals(STARTING_BASES, baseCount);
        }
    }

    @Test
    void replay_viewer_ends_at_a_stale_restart_game_command() throws IOException {
        try (ClientSession session = ClientReplayScenario.start(GameTestResources.REPLAY_STALE_RESTART_GAME, Long.MAX_VALUE)) {
            Assertions.assertEquals(GameEnd.RESTART, session.getEnd(), session.getStatus());
            Assertions.assertEquals(STALE_RESTART_GAME_FRAME, session.getLastCompletedFrame());
            Assertions.assertTrue(session.isEnded());
            Assertions.assertFalse(session.isFinished());
            Assertions.assertFalse(session.canStep());
            Assertions.assertFalse(session.stepFrame(false));

            session.setReplayPaused(true);

            Assertions.assertEquals(0, session.updatePausedReplay(0, () -> true));
            Assertions.assertNull(session.getFailureBoundary(), session.getStatus());
            Assertions.assertEquals(STALE_RESTART_GAME_FRAME, session.getLastCompletedFrame());
        }
    }

    @Test
    void session_retains_partial_frame_and_pending_command_until_reset() throws IOException {
        Path replayPath = GameTestResources.getPath(GameTestResources.REPLAY_ZVP_FIGHTING_SPIRIT);

        try (ClientSession session = ClientSession.load(TestWorkUtils.getScope(), LocalFolder.of(ExternalInput.INSTALLATION.getPath()),
                                                        LocalFile.of(replayPath))) {
            session.getCamera().setViewportSize(RunningGameScenario.VIEWPORT_WIDTH, RunningGameScenario.VIEWPORT_HEIGHT);
            session.getPlacementSelection().select(0);
            session.startReplay();

            Assertions.assertTrue(session.canStep(), session.getStatus());
            Assertions.assertNull(session.getPlacementSelection().findPlacement());
            Assertions.assertTrue(session.stepFrame(), session.getStatus());
            Assertions.assertEquals(1, session.getLastCompletedFrame());

            Game runningState = session.getGame();
            PendingReplayCommand pendingCommand = PendingReplayCommand.find(session);
            GameExecutionScope interruptedScope = runningState.getExecutionScope();

            Assertions.assertNotNull(interruptedScope);

            interruptedScope.beginFramePhase(OPEN_PHASE_FRAME);

            Assertions.assertFalse(session.stepFrame());

            PendingReplayCommand retainedCommand = PendingReplayCommand.find(session);

            Assertions.assertSame(runningState, session.getGame());
            Assertions.assertEquals(1, session.getLastCompletedFrame());
            Assertions.assertEquals(INTERRUPTED_STATE_FRAME, runningState.getCurrentFrame());
            Assertions.assertEquals(0, runningState.getRandom().getEnabled());
            Assertions.assertFalse(session.canStep());
            Assertions.assertNotNull(pendingCommand);
            Assertions.assertNotNull(retainedCommand);
            Assertions.assertSame(pendingCommand.getCommand(), retainedCommand.getCommand());
            Assertions.assertTrue(session.getStatus().contains("completed frame 1, state frame 2"));

            long interruptedHash = runningState.getEngineGame().computeStateHash();
            String interruptionStatus = session.getStatus();

            Assertions.assertFalse(session.stepFrame());
            Assertions.assertEquals(interruptedHash, runningState.getEngineGame().computeStateHash());
            Assertions.assertEquals(interruptionStatus, session.getStatus());

            ClientCamera camera = session.getCamera();

            session.reset();

            Assertions.assertSame(camera, session.getCamera());
            Assertions.assertNotSame(runningState, session.getGame());
            Assertions.assertTrue(session.canStep(), session.getStatus());
            Assertions.assertEquals(0, session.getLastCompletedFrame());
            Assertions.assertEquals(0, session.getGame().getCurrentFrame());
            Assertions.assertNull(session.getPlacementSelection().findPlacement());
        }
    }

    @Test
    void reset_should_keep_the_replay_vision_and_the_reveal_of_the_vision_dialog() throws IOException {
        Path replayPath = GameTestResources.getPath(GameTestResources.REPLAY_ZVP_FIGHTING_SPIRIT);

        try (ClientSession session = ClientSession.load(TestWorkUtils.getScope(), LocalFolder.of(ExternalInput.INSTALLATION.getPath()),
                                                        LocalFile.of(replayPath))) {
            session.getCamera().setViewportSize(RunningGameScenario.VIEWPORT_WIDTH, RunningGameScenario.VIEWPORT_HEIGHT);
            session.startReplay();
            session.getGame().getLocalVision().acceptDialog(FIRST_PLAYER, false);
            session.reset();

            LocalVision restarted = session.getGame().getLocalVision();

            Assertions.assertEquals(FIRST_PLAYER, restarted.getReplayMask(), "The players the dialog unchecked stay hidden.");
            Assertions.assertEquals(FIRST_PLAYER, restarted.getComparisonMask());
            Assertions.assertFalse(restarted.isRevealed());

            restarted.acceptDialog(FIRST_PLAYER, true);
            session.reset();

            LocalVision revealed = session.getGame().getLocalVision();

            Assertions.assertTrue(revealed.isRevealed(), "A restart keeps the reveal.");
            Assertions.assertEquals(ALL_PLAYERS_MASK, revealed.getReplayMask());
            Assertions.assertEquals(ALL_PLAYERS_MASK, revealed.getComparisonMask());
        }
    }

    @Test
    void get_active_players_should_drop_a_computer_out_of_the_game() throws IOException {
        Path replayPath = GameTestResources.getPath(GameTestResources.REPLAY_ZVP_FIGHTING_SPIRIT);

        try (ClientSession session = ClientSession.load(TestWorkUtils.getScope(), LocalFolder.of(ExternalInput.INSTALLATION.getPath()),
                                                        LocalFile.of(replayPath))) {
            session.getCamera().setViewportSize(RunningGameScenario.VIEWPORT_WIDTH, RunningGameScenario.VIEWPORT_HEIGHT);
            session.startReplay();

            int slot = session.getActivePlayers()[0];
            Player player = session.getGame().getPlayerTable().getPlayer(slot);

            Assertions.assertNotNull(player);

            player.setType(PlayerTypes.COMPUTER);
            player.setVictoryState(Player.VICTORY_STATE_DEFEATED);

            Assertions.assertTrue(Arrays.stream(session.getActivePlayers()).noneMatch(active -> active == slot),
                                  "A defeated computer leaves the alliance and messaging dialog rows.");
        }
    }

    @Test
    void session_retains_startup_failure_without_executing_skipped_commands() throws IOException {
        try (ClientSession session = SyntheticReplayScenario.load(this.requireDirectory(), UNKNOWN_COMMAND_TYPE, SKIPPED_COMMAND_FRAME)) {
            session.getCamera().setViewportSize(RunningGameScenario.VIEWPORT_WIDTH, RunningGameScenario.VIEWPORT_HEIGHT);
            session.startReplay();

            Assertions.assertTrue(session.isPlaybackRequested());
            Assertions.assertFalse(session.canStep());
            Assertions.assertFalse(session.stepFrame());
            Assertions.assertEquals(-1, session.getLastCompletedFrame());
            Assertions.assertTrue(session.hasPlaybackFailure());
            Assertions.assertTrue(session.getStatus().startsWith("Startup "));
            Assertions.assertThrows(IllegalStateException.class, session::startReplay);

            session.reset();

            Assertions.assertTrue(session.isPlaybackRequested());
            Assertions.assertFalse(session.canStep());
            Assertions.assertEquals(-1, session.getLastCompletedFrame());
            Assertions.assertTrue(session.hasPlaybackFailure(), "The restarted replay fails its startup again.");
        }
    }

    @Test
    void session_retains_inputs_without_executing_uninitialized_world() throws IOException {
        for (int commandType : new int[]{KEEP_ALIVE_COMMAND_TYPE, PAUSE_COMMAND_TYPE}) {
            try (ClientSession session = SyntheticReplayScenario.load(this.requireDirectory(), commandType, COMMAND_FRAME)) {
                long initialHash = session.getGame().getEngineGame().computeStateHash();
                GameLoader.InitializationRequest request = session.getInitializationRequests().getFirst();

                Assertions.assertEquals(GameLoader.InitializationRoute.UNIT_RECORD, request.getRoute());
                Assertions.assertEquals(SyntheticReplayScenario.UNIT_SECTION_HEADER_OFFSET, request.getSectionHeaderOffset());
                Assertions.assertEquals(SyntheticReplayScenario.UNIT_RECORD_OFFSET, request.getRecordOffset());
                Assertions.assertEquals(SyntheticReplayScenario.UNIT_TYPE, request.getTypeId());
                Assertions.assertThrows(UnsupportedOperationException.class, () -> session.getInitializationRequests().clear());
                Assertions.assertThrows(UnsupportedOperationException.class, () -> session.getPlacements().clear());
                Assertions.assertNotNull(PendingReplayCommand.find(session));
                Assertions.assertFalse(session.canStep());
                Assertions.assertFalse(session.stepFrame());
                Assertions.assertEquals(0, session.getGame().getCurrentFrame());
                Assertions.assertEquals(0, session.getGame().getCommandDispatchMarkerCount());
                Assertions.assertEquals(initialHash, session.getGame().getEngineGame().computeStateHash());
                Assertions.assertTrue(session.getStatus().contains("world initialization"));

                session.reset();

                Assertions.assertEquals(initialHash, session.getGame().getEngineGame().computeStateHash());
                Assertions.assertSame(request, session.getInitializationRequests().getFirst());
            }
        }
    }

    @Test
    void session_blocks_every_step_when_parser_skipped_command_block() throws IOException {
        try (ClientSession session = SyntheticReplayScenario.load(this.requireDirectory(), UNKNOWN_COMMAND_TYPE, SKIPPED_COMMAND_FRAME)) {
            long initialHash = session.getGame().getEngineGame().computeStateHash();

            Assertions.assertEquals(1, session.getReplay().getUnknownTypeCount());
            Assertions.assertNull(PendingReplayCommand.find(session));
            Assertions.assertFalse(session.canStep());
            Assertions.assertFalse(session.stepFrame());
            Assertions.assertEquals(initialHash, session.getGame().getEngineGame().computeStateHash());
            Assertions.assertTrue(session.getStatus().contains("inspection only"));
        }
    }

    @Test
    void closed_session_cannot_step_select_or_reset() throws IOException {
        ClientSession session = SyntheticReplayScenario.load(this.requireDirectory(), PAUSE_COMMAND_TYPE, COMMAND_FRAME);

        session.close();
        session.close();

        Assertions.assertFalse(session.canStep());
        Assertions.assertFalse(session.stepFrame());
        Assertions.assertNull(session.getPlacementSelection().selectAtScreen(0, 0));
        Assertions.assertThrows(IllegalStateException.class, () -> session.getPlacementSelection().select(0));
        Assertions.assertThrows(IllegalStateException.class, session::reset);
        Assertions.assertEquals("Session closed.", session.getStatus());
    }


    /**
     * The replay and its restart start on the screen of the first human start location with the set screen size.
     */
    @Test
    void replay_starts_on_first_human_start_location(@TempDir @NotNull Path folder) throws IOException {
        Path recording = GameTestResources.getPath(GameTestResources.REPLAY_CAMPAIGN_ZERG);
        Path replay = folder.resolve(CAMPAIGN_REPLAY_FILE_NAME);

        Files.copy(recording, replay);

        try (ClientSession session = ClientSession.load(TestWorkUtils.getScope(), LocalFolder.of(ExternalInput.INSTALLATION.getPath()),
                                                        LocalFile.of(replay))) {
            session.getCamera().setViewportSize(RunningGameScenario.VIEWPORT_WIDTH, RunningGameScenario.VIEWPORT_HEIGHT);
            session.setInteractiveReplay(true);
            session.setScreenSize(SCREEN_WIDTH, SCREEN_HEIGHT);
            session.startReplay();

            Assertions.assertNull(session.getFailureBoundary(), session.getStatus());
            // The human of the mission is player 4 (player slot 3), the local player of the replay.
            Assertions.assertEquals(REPLAY_LOCAL_PLAYER, session.getTriggerLocalPlayer());
            // A 768 x 480 screen (a 1280 x 800 window at the native 480 rows) with (3360,3760) in the middle of its width and play view: the local
            // view the triggers read starts on it, and the client's camera takes it.
            Assertions.assertEquals(START_SCREEN_Y, session.getGame().getInterfaceLink().getLocalView().getScreenY());
            Assertions.assertArrayEquals(new int[]{START_SCREEN_X, START_SCREEN_Y}, session.placeStartScreen(SCREEN_WIDTH, SCREEN_HEIGHT));

            // A restart places it with the screen size of its time: each axis is clamped to the 128 x 128 map less the screen, 3760 - 500 passes
            // 4096 - 1000.
            session.setScreenSize(SCREEN_WIDTH, TALL_SCREEN_HEIGHT);
            session.reset();

            Assertions.assertEquals(CLAMPED_SCREEN_Y, session.getGame().getInterfaceLink().getLocalView().getScreenY());
            Assertions.assertArrayEquals(new int[]{START_SCREEN_X, CLAMPED_SCREEN_Y}, session.placeStartScreen(SCREEN_WIDTH, TALL_SCREEN_HEIGHT));
        }
    }

    /**
     * The viewer starts a replay at its options' speed setting, and its Play keeps that setting: the speed its frames and its trigger Waits run at.
     */
    @Test
    void replay_viewer_plays_at_its_speed_setting_after_play() throws IOException {
        Path replay = GameTestResources.getPath(GameTestResources.REPLAY_UMS_SURVIVAL);

        try (ClientSession session = ClientSession.load(TestWorkUtils.getScope(), LocalFolder.of(ExternalInput.INSTALLATION.getPath()),
                                                        LocalFile.of(replay))) {
            session.getCamera().setViewportSize(RunningGameScenario.VIEWPORT_WIDTH, RunningGameScenario.VIEWPORT_HEIGHT);
            session.setInteractiveReplay(true);
            session.setReplaySpeedSetting(GameSpeed.FASTEST);
            session.startReplay();

            Assertions.assertNull(session.getFailureBoundary(), session.getStatus());
            Assertions.assertEquals(GameSpeed.FASTEST_DURATION, session.getFrameDuration());

            session.playOrPauseReplay();
            advanceToFrame(session, REPLAY_SPEED_COMMAND_FRAMES, false);

            Assertions.assertEquals(REPLAY_SPEED_COMMAND_FRAMES, session.getLastCompletedFrame(), session.getStatus());
            Assertions.assertEquals(GameSpeed.FASTEST_DURATION, session.getFrameDuration());
        }
    }

    /**
     * The paused viewer runs held paused game loops at the pace of the replay player without completing a frame; a gate that resumes the
     * playback or refuses a loop stops the update.
     */
    @Test
    void update_paused_replay_should_run_held_loops_until_the_gate_stops_them() throws IOException {
        Path replay = GameTestResources.getPath(GameTestResources.REPLAY_PVP_FORTRESS);

        try (ClientSession session = ClientSession.load(TestWorkUtils.getScope(), LocalFolder.of(ExternalInput.INSTALLATION.getPath()),
                                                        LocalFile.of(replay))) {
            session.getCamera().setViewportSize(PLAYBACK_VIEWPORT_WIDTH, PLAYBACK_VIEWPORT_HEIGHT);
            session.startReplay();
            advanceToFrame(session, PAUSE_FRAME, false);

            Assertions.assertEquals(0, session.updatePausedReplay(0, () -> true), "A playing replay runs no paused loop.");

            session.setReplayPaused(true);

            SimulationPacer pacer = session.getPacer();

            Assertions.assertNotNull(pacer);

            long loopsMilliseconds = (long) pacer.getTickRate().getMillis() * PAUSED_LOOPS;
            int[] gateCalls = {0};

            Assertions.assertEquals(PAUSED_LOOPS, session.updatePausedReplay(loopsMilliseconds, () -> true), session.getStatus());
            Assertions.assertEquals(PAUSE_FRAME, session.getLastCompletedFrame());
            Assertions.assertEquals(PAUSE_FRAME, session.getGame().getCurrentFrame());
            Assertions.assertEquals(1, session.updatePausedReplay(loopsMilliseconds, () -> {
                if (++gateCalls[0] > 1) {
                    session.setReplayPaused(false);
                }

                return true;
            }), session.getStatus());

            session.setReplayPaused(true);

            Assertions.assertEquals(0, session.updatePausedReplay(loopsMilliseconds, () -> false), session.getStatus());
            Assertions.assertNull(session.getFailureBoundary(), session.getStatus());
            Assertions.assertEquals(PAUSE_FRAME, session.getLastCompletedFrame());
        }
    }

    /**
     * The audio set switches the sound files (classic {@code SD/sound/} versus remastered {@code sound/}) without touching the simulation.
     */
    @Test
    void switching_audio_set_changes_sound_files_but_not_simulation() throws Exception {
        Path replay = GameTestResources.getPath(GameTestResources.REPLAY_PVP_FORTRESS);
        String remasteredRun;
        byte[] remastered;

        try (ClientSession session = ClientSession.load(TestWorkUtils.getScope(), LocalFolder.of(ExternalInput.INSTALLATION.getPath()),
                                                        LocalFile.of(replay))) {
            Assertions.assertEquals(SoundPathResolver.AudioSet.REMASTERED, session.getAudioSet());

            remastered    = session.getSoundFiles().read(session.getGameData().getSoundTypes(), BUZZ_SOUND);
            remasteredRun = playFramesAndDescribeState(session);
        }

        try (ClientSession session = ClientSession.load(TestWorkUtils.getScope(), LocalFolder.of(ExternalInput.INSTALLATION.getPath()),
                                                        LocalFile.of(replay))) {
            session.setAudioSet(SoundPathResolver.AudioSet.CLASSIC);

            byte[] classic = session.getSoundFiles().read(session.getGameData().getSoundTypes(), BUZZ_SOUND);

            Assertions.assertFalse(Arrays.equals(remastered, classic), "Classic and remastered Misc\\Buzz.wav are different files.");
            Assertions.assertEquals(remasteredRun, playFramesAndDescribeState(session));

            session.setAudioSet(SoundPathResolver.AudioSet.REMASTERED);

            Assertions.assertArrayEquals(remastered, session.getSoundFiles().read(session.getGameData().getSoundTypes(), BUZZ_SOUND));
        }
    }

    /**
     * Playback speed and seeking cannot change replay results: forward seeks of the replay player, backward seeks through a snapshot of the
     * replay player's timeline, muted fast forward and ordinary stepping reach the same final frame and RNG state.
     */
    @Test
    void seeking_and_muted_fast_forward_reach_same_final_state() throws Exception {
        Path replay = GameTestResources.getPath(GameTestResources.REPLAY_PVP_FORTRESS);
        String straight;

        try (ClientSession session = ClientSession.load(TestWorkUtils.getScope(), LocalFolder.of(ExternalInput.INSTALLATION.getPath()),
                                                        LocalFile.of(replay))) {
            session.getCamera().setViewportSize(PLAYBACK_VIEWPORT_WIDTH, PLAYBACK_VIEWPORT_HEIGHT);
            session.startReplay();

            while (session.stepFrame(true)) {
            }

            straight = describeFinalState(session);
        }

        String seeking;

        try (ClientSession session = ClientSession.load(TestWorkUtils.getScope(), LocalFolder.of(ExternalInput.INSTALLATION.getPath()),
                                                        LocalFile.of(replay))) {
            session.getCamera().setViewportSize(PLAYBACK_VIEWPORT_WIDTH, PLAYBACK_VIEWPORT_HEIGHT);
            session.startReplay();

            long total = session.getReplay().getHeader().getFrames();

            seekToFrame(session, total * TWO_THIRDS_MULTIPLIER / THIRD_DIVISOR);
            seekToFrame(session, total / THIRD_DIVISOR);
            advanceToFrame(session, total / HALF_DIVISOR, true);
            seekToFrame(session, total / QUARTER_DIVISOR);
            advanceToFrame(session, total / THIRD_DIVISOR, false);
            seekToFrame(session, total / HALF_DIVISOR);

            while (session.stepFrame(true)) {
            }

            seeking = describeFinalState(session);
        }

        Assertions.assertEquals(straight, seeking);
    }

    /**
     * A seek back restores a snapshot of the same game, keeps the vision dialog's choice and runs only the replay's own game loops: the paused
     * loops the viewer ran before the seek do not run again, and the replay reaches a later frame at the tick and in the state of straight
     * playback.
     */
    @Test
    void request_seek_should_restore_the_same_game_without_the_paused_loops_when_seeking_back() throws IOException {
        Path replay = GameTestResources.getPath(GameTestResources.REPLAY_PVP_FORTRESS);
        int straightTick;
        String straight;

        try (ClientSession session = ClientSession.load(TestWorkUtils.getScope(), LocalFolder.of(ExternalInput.INSTALLATION.getPath()),
                                                        LocalFile.of(replay))) {
            session.getCamera().setViewportSize(PLAYBACK_VIEWPORT_WIDTH, PLAYBACK_VIEWPORT_HEIGHT);
            session.startReplay();
            advanceToFrame(session, AFTER_PAUSE_FRAME, true);

            straightTick = readTick(session);
            straight     = describeFinalState(session);
        }

        try (ClientSession session = ClientSession.load(TestWorkUtils.getScope(), LocalFolder.of(ExternalInput.INSTALLATION.getPath()),
                                                        LocalFile.of(replay))) {
            session.getCamera().setViewportSize(PLAYBACK_VIEWPORT_WIDTH, PLAYBACK_VIEWPORT_HEIGHT);
            session.startReplay();
            advanceToFrame(session, PAUSE_FRAME, true);
            session.setReplayPaused(true);

            SimulationPacer pacer = session.getPacer();

            Assertions.assertNotNull(pacer);

            long loopsMilliseconds = (long) pacer.getTickRate().getMillis() * PAUSED_LOOPS;

            Assertions.assertEquals(PAUSED_LOOPS, session.updatePausedReplay(loopsMilliseconds, () -> true), session.getStatus());

            Game game = session.getGame();

            game.getLocalVision().acceptDialog(FIRST_PLAYER, false);
            seekToFrame(session, SEEK_BACK_FRAME);

            Assertions.assertSame(pacer, session.getPacer(), "The replay player keeps its pacer.");
            Assertions.assertEquals(FIRST_PLAYER, game.getLocalVision().getReplayMask(), "The players the dialog unchecked stay hidden.");
            Assertions.assertTrue(session.canStep(), session.getStatus());

            advanceToFrame(session, AFTER_PAUSE_FRAME, true);

            Assertions.assertEquals(straightTick, readTick(session), "The paused loops do not run again.");
            Assertions.assertEquals(straight, describeFinalState(session));
        }
    }

    /**
     * The listener of the changes that were not presented receives the restore of a seek back and the end of each seek after its last game loop.
     */
    @Test
    void resync_listener_receives_the_end_of_a_seek() throws IOException {
        Path replay = GameTestResources.getPath(GameTestResources.REPLAY_PVP_FORTRESS);

        try (ClientSession session = ClientSession.load(TestWorkUtils.getScope(), LocalFolder.of(ExternalInput.INSTALLATION.getPath()),
                                                        LocalFile.of(replay))) {
            session.getCamera().setViewportSize(PLAYBACK_VIEWPORT_WIDTH, PLAYBACK_VIEWPORT_HEIGHT);
            session.startReplay();
            advanceToFrame(session, PAUSE_FRAME, true);

            List<String> heard = new ArrayList<>();

            session.setResyncListener(() -> heard.add(session.isSeeking() + " " + session.getLastCompletedFrame()));
            seekToFrame(session, SEEK_BACK_FRAME);

            Assertions.assertEquals(2, heard.size(), "The restore and the end of the seek back are heard: " + heard);
            Assertions.assertEquals("false " + SEEK_BACK_FRAME, heard.getLast());

            seekToFrame(session, AFTER_PAUSE_FRAME);

            Assertions.assertEquals(List.of("false " + AFTER_PAUSE_FRAME), heard.subList(2, heard.size()), "The end of the seek forward is heard.");

            advanceToFrame(session, AFTER_PAUSE_FRAME + 1, true);

            Assertions.assertEquals(3, heard.size(), "A frame step is presented and not heard.");
        }
    }

    /**
     * A seek back of a replay whose game cannot snapshot (a simulation plugin without a snapshot form) restarts the replay on a new game, keeps the
     * vision dialog's choice and runs forward from the replay's start, and the replay reaches a later frame at the tick and in the state of
     * straight playback.
     */
    @Test
    void request_seek_should_restart_a_replay_whose_game_cannot_snapshot_when_seeking_back() throws Throwable {
        Path replay = GameTestResources.getPath(GameTestResources.REPLAY_PVP_FORTRESS);
        int straightTick;
        String straight;

        try (ClientSession session = ClientSession.load(TestWorkUtils.getScope(), LocalFolder.of(ExternalInput.INSTALLATION.getPath()),
                                                        LocalFile.of(replay))) {
            session.getCamera().setViewportSize(PLAYBACK_VIEWPORT_WIDTH, PLAYBACK_VIEWPORT_HEIGHT);
            session.startReplay();
            advanceToFrame(session, AFTER_PAUSE_FRAME, true);

            straightTick = readTick(session);
            straight     = describeFinalState(session);
        }

        SnapshotlessSimulationExtension.run(() -> {
            try (ClientSession session = ClientSession.load(TestWorkUtils.getScope(), LocalFolder.of(ExternalInput.INSTALLATION.getPath()),
                                                            LocalFile.of(replay))) {
                session.getCamera().setViewportSize(PLAYBACK_VIEWPORT_WIDTH, PLAYBACK_VIEWPORT_HEIGHT);
                session.startReplay();
                advanceToFrame(session, PAUSE_FRAME, true);

                Game game = session.getGame();

                Assertions.assertFalse(game.getEngineGame().canSnapshot());

                game.getLocalVision().acceptDialog(FIRST_PLAYER, false);
                session.requestSeek(SEEK_BACK_FRAME);

                Assertions.assertNotSame(game, session.getGame(), "A seek back of a game that cannot snapshot restarts the replay.");

                while (session.isSeeking() && session.updateSeek() > 0) {
                }

                LocalVision restarted = session.getGame().getLocalVision();

                Assertions.assertFalse(session.isSeeking(), session.getStatus());
                Assertions.assertEquals(SEEK_BACK_FRAME, session.getLastCompletedFrame(), session.getStatus());
                Assertions.assertEquals(FIRST_PLAYER, restarted.getReplayMask(), "The players the dialog unchecked stay hidden.");
                Assertions.assertTrue(session.canStep(), session.getStatus());

                advanceToFrame(session, AFTER_PAUSE_FRAME, true);

                Assertions.assertEquals(straightTick, readTick(session));
                Assertions.assertEquals(straight, describeFinalState(session));
            }
        });
    }

    /**
     * A game loop that fails part way stops the session. A seek back restores a snapshot before the failed loop and ends the failure: the
     * session drops its stopping reason and plays on through the failed loop to the state of straight playback; a seek forward after the failure
     * starts none.
     */
    @Test
    void request_seek_should_end_a_failed_game_loop_when_seeking_back_past_it() throws IOException {
        Path replay = GameTestResources.getPath(GameTestResources.REPLAY_PVP_FORTRESS);
        int straightTick;
        String straight;

        try (ClientSession session = ClientSession.load(TestWorkUtils.getScope(), LocalFolder.of(ExternalInput.INSTALLATION.getPath()),
                                                        LocalFile.of(replay))) {
            session.getCamera().setViewportSize(PLAYBACK_VIEWPORT_WIDTH, PLAYBACK_VIEWPORT_HEIGHT);
            session.startReplay();
            advanceToFrame(session, AFTER_FAILURE_FRAME, true);

            straightTick = readTick(session);
            straight     = describeFinalState(session);
        }

        try (ClientSession session = ClientSession.load(TestWorkUtils.getScope(), LocalFolder.of(ExternalInput.INSTALLATION.getPath()),
                                                        LocalFile.of(replay))) {
            session.getCamera().setViewportSize(PLAYBACK_VIEWPORT_WIDTH, PLAYBACK_VIEWPORT_HEIGHT);
            session.startReplay();
            advanceToFrame(session, FAILED_LOOP_FRAME, true);
            session.getGame().requireExecutionScope().beginFramePhase(OPEN_PHASE_FRAME);

            Assertions.assertFalse(session.stepFrame(true));
            Assertions.assertTrue(session.hasPlaybackFailure());
            Assertions.assertFalse(session.canStep());
            Assertions.assertTrue(session.canSeekBackPastFailure(), session.getStatus());
            Assertions.assertInstanceOf(IllegalStateException.class, requireFailure(session).getException());

            session.requestSeek(AFTER_FAILURE_FRAME);

            Assertions.assertFalse(session.isSeeking(), "A seek forward after the failure starts none.");
            Assertions.assertTrue(session.hasPlaybackFailure());

            seekToFrame(session, SEEK_BEFORE_FAILURE_FRAME);

            Assertions.assertFalse(session.hasPlaybackFailure(), session.getStatus());
            Assertions.assertNull(session.getFailureBoundary());
            Assertions.assertNull(session.findFailure());
            Assertions.assertTrue(session.canStep(), session.getStatus());

            advanceToFrame(session, AFTER_FAILURE_FRAME, true);

            Assertions.assertEquals(straightTick, readTick(session));
            Assertions.assertEquals(straight, describeFinalState(session));
        }
    }

    /**
     * A seek back keeps the viewer's local view: the camera and the vision dialog's choice stay, and the local selection is empty with no selection
     * circle marked, although the restored snapshot holds the selection the viewer made before it with its circles.
     */
    @Test
    void seek_back_keeps_the_viewer_local_view() throws IOException {
        Path replay = GameTestResources.getPath(GameTestResources.REPLAY_PVP_FORTRESS);

        try (ClientSession session = ClientSession.load(TestWorkUtils.getScope(), LocalFolder.of(ExternalInput.INSTALLATION.getPath()),
                                                        LocalFile.of(replay))) {
            session.getCamera().setViewportSize(PLAYBACK_VIEWPORT_WIDTH, PLAYBACK_VIEWPORT_HEIGHT);
            session.startReplay();
            advanceToFrame(session, VIEWER_SELECTION_FRAME, true);

            Game game = session.getGame();
            Unit[] selected = findUnits(game, ScrUnitIds.PROTOSS_PROBE, VIEWER_SELECTED_UNITS);

            selectLocally(session, selected);

            for (Unit unit : selected) {
                Assertions.assertTrue(isMarked(unit.getSpriteOrNull()), "The viewer's selection marks its circles.");
            }

            advanceToFrame(session, LOCAL_VIEW_SEEK_FROM_FRAME, true);

            ClientCamera camera = session.getCamera();

            camera.centerOn(VIEWER_CAMERA_X, VIEWER_CAMERA_Y);
            game.getLocalVision().acceptDialog(FIRST_PLAYER, false);

            float cameraX = camera.getX();
            float cameraY = camera.getY();

            seekToFrame(session, LOCAL_VIEW_SEEK_BACK_FRAME);

            Assertions.assertEquals(cameraX, camera.getX(), "The camera stays.");
            Assertions.assertEquals(cameraY, camera.getY(), "The camera stays.");
            Assertions.assertEquals(FIRST_PLAYER, game.getLocalVision().getReplayMask(), "The players the dialog unchecked stay hidden.");

            LocalSelection selection = game.getInterfaceLink().getLocalSelection();

            for (int position = 0; position < LocalSelection.CAPACITY; position++) {
                Assertions.assertEquals(LocalSelection.EMPTY_SLOT, selection.getSelectedPoolIndex(position), "The local selection is empty.");
            }

            SpritePool sprites = game.getSpriteSystem().getSpritePool();

            Assertions.assertNotNull(sprites);

            for (int poolIndex = 0; poolIndex < sprites.getCapacity(); poolIndex++) {
                Assertions.assertFalse(isMarked(sprites.getSprite(poolIndex)), "No selection circle stays marked.");
            }
        }
    }

    @Test
    void start_campaign_should_use_the_given_seed_on_a_borrowed_installation() throws IOException {
        LocalFolder gameDirectory = LocalFolder.of(ExternalInput.INSTALLATION.getPath());

        try (ScrInstallation installation = ScrInstallation.open(gameDirectory, TestWorkUtils.getCompute());
             ClientSession session = ClientSession.startCampaign(TestWorkUtils.getScope(), gameDirectory, installation, CAMPAIGN_MISSION, PLAYER_NAME,
                                                                 FASTEST_SPEED, 0, LOCALE)) {
            Assertions.assertEquals(0, session.getReplay().getHeader().getRandomSeed());
        }
    }

    @Test
    void rejected_train_raises_mineral_error() throws IOException {
        try (ClientSession session = ClientSession.startCampaign(TestWorkUtils.getScope(), LocalFolder.of(ExternalInput.INSTALLATION.getPath()),
                                                                 CAMPAIGN_MISSION, PLAYER_NAME, FASTEST_SPEED, ClientSessionScenario.GAME_SEED,
                                                                 LOCALE)) {
            startMission(session);

            Game game = session.getGame();
            int player = session.getLocalPlayer();
            Unit commandCenter = findUnit(game, player, ScrUnitIds.TERRAN_COMMAND_CENTER);
            UnitPool pool = game.getUnitSystem().getUnitPool();

            Assertions.assertNotNull(pool);

            int handle = pool.getHandle(commandCenter.getIndex());

            selectUnit(session, player, handle);
            session.stepFrame(false);

            // Fewer minerals than an SCV costs: the queue rejects the Train command.
            Player localPlayer = game.getPlayerTable().getPlayer(player);

            Assertions.assertNotNull(localPlayer);

            localPlayer.setMinerals(0);
            session.submitLocalCommand(player, TRAIN_OPCODE, new byte[]{(byte) ScrUnitIds.TERRAN_SCV, 0});

            boolean found = false;

            for (int frame = 0; frame < ERROR_WAIT_FRAMES && !found; frame++) {
                session.stepFrame(false);

                CommandErrorEvents events = game.getInterfaceLink().getCommandErrorEvents();

                for (int index = 0; index < events.getCount(); index++) {
                    CommandErrorEvents.Event event = events.get(index);

                    found |= event.getPlayer() == player && event.getTextId() == MINERALS_TEXT;
                }
            }

            Assertions.assertTrue(found, "a rejected Train shows the mineral error after the step");
            Assertions.assertEquals(player, session.getLocalPlayer());
        }
    }

    @Test
    void trained_unit_raises_unit_ready_notification() throws IOException {
        try (ClientSession session = ClientSession.startCampaign(TestWorkUtils.getScope(), LocalFolder.of(ExternalInput.INSTALLATION.getPath()),
                                                                 CAMPAIGN_MISSION, PLAYER_NAME, FASTEST_SPEED, ClientSessionScenario.GAME_SEED,
                                                                 LOCALE)) {
            startMission(session);

            Game game = session.getGame();
            int player = session.getLocalPlayer();
            Unit commandCenter = findUnit(game, player, ScrUnitIds.TERRAN_COMMAND_CENTER);
            UnitPool pool = game.getUnitSystem().getUnitPool();

            Assertions.assertNotNull(pool);

            int handle = pool.getHandle(commandCenter.getIndex());

            selectUnit(session, player, handle);
            session.stepFrame(false);
            session.submitLocalCommand(player, TRAIN_OPCODE, new byte[]{(byte) ScrUnitIds.TERRAN_SCV, 0});

            boolean ready = false;

            for (int frame = 0; frame < TRAINING_FRAMES && !ready; frame++) {
                session.stepFrame(false);

                NotificationEvents events = game.getInterfaceLink().getNotificationEvents();

                for (int index = 0; index < events.getCount(); index++) {
                    ready |= events.get(index).getKind() == NotificationEvents.Kind.UNIT_READY && events.get(index).getOwner() == player;
                }
            }

            Assertions.assertTrue(ready, "a trained SCV raises the unit-ready notification");
        }
    }

    @Test
    void blocked_build_site_shows_placement_text_without_sound() throws IOException {
        try (ClientSession session = ClientSession.startCampaign(TestWorkUtils.getScope(), LocalFolder.of(ExternalInput.INSTALLATION.getPath()),
                                                                 CAMPAIGN_MISSION, PLAYER_NAME, FASTEST_SPEED, ClientSessionScenario.GAME_SEED,
                                                                 LOCALE)) {
            startMission(session);

            Game game = session.getGame();
            int player = session.getLocalPlayer();
            Unit commandCenter = findUnit(game, player, ScrUnitIds.TERRAN_COMMAND_CENTER);
            Unit worker = findUnit(game, player, ScrUnitIds.TERRAN_SCV);
            UnitPool pool = game.getUnitSystem().getUnitPool();

            Assertions.assertNotNull(pool);

            int handle = pool.getHandle(worker.getIndex());

            selectUnit(session, player, handle);
            session.stepFrame(false);

            Player localPlayer = game.getPlayerTable().getPlayer(player);

            Assertions.assertNotNull(localPlayer);

            localPlayer.setMinerals(BUILDING_MINERALS);

            // A Supply Depot (2x2) on the Command Center's footprint: the blocked site raises its placement text.
            int tileX = commandCenter.getPositionX() / TILE_SIZE;
            int tileY = commandCenter.getPositionY() / TILE_SIZE;

            session.submitLocalCommand(player,
                                       BUILD_OPCODE,
                                       new byte[]{(byte) PLACE_BUILDING_ORDER, (byte) tileX, (byte) (tileX >>> Byte.SIZE), (byte) tileY,
                                                  (byte) (tileY >>> Byte.SIZE), (byte) ScrUnitIds.TERRAN_SUPPLY_DEPOT,
                                                  (byte) (ScrUnitIds.TERRAN_SUPPLY_DEPOT >>> Byte.SIZE)});

            boolean found = false;

            for (int frame = 0; frame < ERROR_WAIT_FRAMES && !found; frame++) {
                session.stepFrame(false);

                CommandErrorEvents events = game.getInterfaceLink().getCommandErrorEvents();

                for (int index = 0; index < events.getCount(); index++) {
                    CommandErrorEvents.Event event = events.get(index);

                    found |= event.getPlayer() == player && event.getTextId() == BLOCKED_TEXT &&
                             event.getSound() == CommandErrorEvents.Sound.NONE;
                }
            }

            Assertions.assertTrue(found, "a blocked build site shows the placement text without a sound");
        }
    }

    /**
     * A live game whose simulation stops (an EUD map without a supplied local view stops the frame at its first view read) writes its replay
     * at the stop, with every command executed before the stop and ending at the last completed frame.
     */
    @Test
    void stopped_live_game_writes_replay_up_to_stop(@TempDir @NotNull Path folder) throws IOException {
        LocalFolder gameDirectory = LocalFolder.of(ExternalInput.INSTALLATION.getPath());
        Path map = GameTestResources.getPath(GameTestResources.MAP_EUD_WORM_GROWING);

        MeleeGameSetup setup = MeleeGameSetup.loadUseMapSettings(LocalFile.of(map), MELEE_PLAYER_NAME, MELEE_PLAYER_RACE, 0, FASTEST_SPEED);

        try (ClientSession session = ClientSession.startMelee(TestWorkUtils.getScope(), gameDirectory, LocalFile.of(map), setup,
                                                              ClientSessionScenario.GAME_SEED, null)) {
            session.getCamera().setViewportSize(RunningGameScenario.VIEWPORT_WIDTH, RunningGameScenario.VIEWPORT_HEIGHT);
            session.startReplay();

            int player = session.getLocalPlayer();

            // Stop (0x1A, not queued) of the empty selection: recorded when it executes on the next frame.
            Assertions.assertTrue(session.submitLocalCommand(player, STOP_COMMAND_TYPE, new byte[]{0}));

            int completed = 0;

            while (completed < MAXIMUM_STOP_FRAMES && session.stepFrame(false)) {
                completed++;
            }

            Assertions.assertTrue(completed < MAXIMUM_STOP_FRAMES, "the simulation stopped");
            Assertions.assertNotNull(session.getFailureBoundary(), session.getStatus());
            Assertions.assertInstanceOf(UnsupportedOperationException.class, requireFailure(session).getException());

            long lastFrame = session.getLastCompletedFrame();

            Assertions.assertTrue(lastFrame >= 1, "the stop comes after the command's frame");

            Path saved = folder.resolve(LAST_REPLAY_FILE_NAME);

            Files.write(saved, session.writeReplay());

            ReplayFile replay = ReplayFile.parse(Files.readAllBytes(saved));

            Assertions.assertEquals(lastFrame, replay.getHeader().getFrames(), "the replay ends at the last completed frame");

            boolean recorded = false;

            for (ReplayCommand command : replay.getCommands()) {
                recorded |= command.getTypeId() == STOP_COMMAND_TYPE && command.getFrame() <= lastFrame;
            }

            Assertions.assertTrue(recorded, "the command executed before the stop is in the replay");
        }
    }

    /**
     * The replay viewer of an EUD map keeps the replay file's path and ends the game with the EUD error notice at the frame whose replay
     * branch reads an EUD address without a classic region; the game neither stops nor plays to the end.
     */
    @Test
    void eud_map_replay_ends_at_its_eud_failure_in_viewer(@TempDir @NotNull Path folder) throws IOException {
        LocalFolder gameDirectory = LocalFolder.of(ExternalInput.INSTALLATION.getPath());
        Path map = GameTestResources.getPath(GameTestResources.MAP_EUD_CIVILIZATION_DEFENSE);

        Path replay = folder.resolve(LAST_REPLAY_FILE_NAME);
        MeleeGameSetup setup = MeleeGameSetup.loadUseMapSettings(LocalFile.of(map), MELEE_PLAYER_NAME, MELEE_PLAYER_RACE, 0, GameSpeed.FASTEST);

        try (ClientSession live = ClientSession.startMelee(TestWorkUtils.getScope(), gameDirectory, LocalFile.of(map), setup,
                                                           ClientSessionScenario.GAME_SEED, null)) {
            live.getCamera().setViewportSize(RunningGameScenario.VIEWPORT_WIDTH, RunningGameScenario.VIEWPORT_HEIGHT);
            live.startReplay();
            supplyViewerInputs(live.getGame());

            while (live.getLastCompletedFrame() < EUD_LIVE_FRAMES && live.stepFrame(false)) {
                supplyViewerInputs(live.getGame());
            }

            Assertions.assertEquals(EUD_LIVE_FRAMES, live.getLastCompletedFrame(), live.getStatus());

            Files.write(replay, live.writeReplay());
        }

        try (ClientSession viewer = ClientSession.load(TestWorkUtils.getScope(), gameDirectory, LocalFile.of(replay))) {
            viewer.getCamera().setViewportSize(RunningGameScenario.VIEWPORT_WIDTH, RunningGameScenario.VIEWPORT_HEIGHT);
            viewer.startReplay();

            Game game = viewer.getGame();

            Assertions.assertArrayEquals(replay.toAbsolutePath().normalize().toString().getBytes(SOURCE_PATH_CHARSET),
                                         game.getGameContext().getMapArchivePath(),
                                         "the game context keeps the replay file's path");

            supplyViewerInputs(game);

            while (viewer.stepFrame(false)) {
                supplyViewerInputs(game);
            }

            ScrTriggerContext triggers = game.getTriggerContext();

            Assertions.assertNotNull(triggers);
            Assertions.assertNull(viewer.getFailureBoundary(), viewer.getStatus());
            Assertions.assertFalse(viewer.isFinished(), viewer.getStatus());
            Assertions.assertFalse(viewer.canStep(), viewer.getStatus());
            Assertions.assertEquals(EUD_FAILURE_FRAME, viewer.getLastCompletedFrame());
            TriggerEventsAssert.assertEudFailureNotices(triggers.getEvents(), EUD_FAILURE_CODE);
        }
    }
}
