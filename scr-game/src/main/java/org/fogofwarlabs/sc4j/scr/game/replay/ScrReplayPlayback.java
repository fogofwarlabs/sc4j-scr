package org.fogofwarlabs.sc4j.scr.game.replay;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.file.GamePlayback;
import org.fogofwarlabs.sc4j.engine.game.GameFactory;
import org.fogofwarlabs.sc4j.engine.game.GameSetup;
import org.fogofwarlabs.sc4j.engine.session.ReplayEnd;
import org.fogofwarlabs.sc4j.engine.session.ReplayPlayer;
import org.fogofwarlabs.sc4j.engine.session.ReplayStart;
import org.fogofwarlabs.sc4j.scr.data.format.chk.ChkFile;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayFile;
import org.fogofwarlabs.sc4j.scr.game.presentation.MusicRotation;
import org.fogofwarlabs.sc4j.scr.game.presentation.StartScreenUtils;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.state.GameData;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.io.UncheckedIOException;

/**
 * Plays a {@code .rep} file back on the engine ({@link ScrReplayFormat#readPlayback}): each game of the playback starts from the setup of a fresh
 * replay session of the file ({@link ReplayLoaderUtils#createReplaySetup}), whose SC:R game the engine creates, and runs the native game loop of
 * the replay over that game ({@link ReplayRuntime#createPlayback}): its startup phases as setup ticks and its session ({@link ReplaySession}) as
 * the inputs, the end and a tick listener of the player. The session runs at the default game screen size, without a viewer.
 * <p>
 * A setup carries the session's start state (the random generators and the creation context), which the game created from it and the replay's
 * startup share, so every game starts from a setup of its own. An SC:R game takes snapshots: a seeking engine replay player seeks back by
 * restoring the nearest snapshot of its timeline, from which it runs the replay's own game loops without the ones the playback ran paused; a
 * forward-only player, which the engine's replay task asks for, keeps no timeline.
 */
public final class ScrReplayPlayback implements GamePlayback {
    /**
     * The script and movement budget of each invocation.
     */
    private static final int INSTRUCTION_LIMIT = 100_000;

    private final @NotNull ReplayFile replay;
    private final @NotNull ChkFile mapFile;
    private final @NotNull GameData gameData;

    private final @NotNull ReplayInitialization initialization;
    private final @NotNull GameSetup setup;

    /**
     * Creates a {@link ScrReplayPlayback} instance: the setup of a fresh replay session of the file, which a file list shows.
     *
     * @param replay   the replay file
     * @param mapFile  the replay's embedded map in its section order
     * @param gameData the installed game data
     * @throws IOException                   if a required installed resource cannot be read
     * @throws UnsupportedOperationException if the replay's game mode is not represented
     * @throws IllegalArgumentException      if the replay's speed override selector lies outside the override table
     */
    public ScrReplayPlayback(@NotNull ReplayFile replay, @NotNull ChkFile mapFile, @NotNull GameData gameData) throws IOException {
        this.replay   = replay;
        this.mapFile  = mapFile;
        this.gameData = gameData;

        this.initialization = this.createInitialization();
        this.setup          = this.createSessionSetup(this.initialization);
    }

    /**
     * @return the setup of the recorded game, which a file list or a viewer shows: its map and players
     * @implSpec The engine setup of the SC:R setup of a fresh replay session, which holds the SC:R setup as its game option.
     */
    @Override
    public @NotNull GameSetup getSetup() {
        return this.setup;
    }

    /**
     * @return the tick the recording ended at, the first tick it did not record, or {@link ReplayEnd#UNKNOWN_TICK} if the playback's own start decides its end ({@link #createStart})
     * @implSpec {@link ReplayEnd#UNKNOWN_TICK}: the session decides the end ({@link ReplaySession#isReached}).
     */
    @Override
    public int getEndTick() {
        return ReplayEnd.UNKNOWN_TICK;
    }


    /**
     * Creates the setup of one game of the replay: each game the playback plays is created from a setup of its own.
     *
     * @return the setup of a new game
     * @throws UncheckedIOException if a required installed resource cannot be read
     * @implSpec The engine setup of a fresh replay session of the file, with random generators and a creation context of its own.
     */
    @Override
    public @NotNull GameSetup createSetup() {
        try {
            return this.createSessionSetup(this.createInitialization());
        } catch (IOException exception) {
            throw Exceptions.newUncheckedIOException(exception);
        }
    }

    /**
     * Creates the start of one game of the replay: a new game at the replay's start, its simulation after the game's setup ticks and without
     * inputs, the replay's inputs and the replay's end.
     *
     * @param games creates the game from its setup
     * @return the created start
     * @throws IllegalArgumentException if the factory has no map of the replay
     * @throws IOException              if the replay's start does not fit the game
     * @implSpec Creates the game from the setup of a fresh replay session, gives it the session's player relations and settings
     *         ({@link ReplayLoaderUtils#finishReplayWorld}) and runs the replay's startup on it ({@link ReplayRuntime#start}), whose phases are
     *         setup ticks of the game's simulation; the start's inputs and end are the started session ({@link ReplayRuntime#createStart}). A
     *         failed startup phase fails the start.
     */
    @Override
    public @NotNull ReplayStart createStart(@NotNull GameFactory games) throws IOException {
        ReplayInitialization started = this.createInitialization();
        Game world = games.createGame(this.createSessionSetup(started)).getSystem(Game.SYSTEM_KEY);

        ReplayLoaderUtils.finishReplayWorld(world, started, this.replay, this.mapFile);

        ReplayRuntime runtime = ReplayRuntime.createPlayback(this.replay, this.mapFile, this.gameData, started, world,
                                                             StartScreenUtils.DEFAULT_SCREEN_WIDTH, StartScreenUtils.DEFAULT_SCREEN_HEIGHT,
                                                             INSTRUCTION_LIMIT);

        runtime.start(0);

        Exception failure = runtime.getFailure();

        if (failure != null) {
            throw Exceptions.newIOException(failure, "The replay does not start at {0}: {1}", runtime.getPhase(), failure.getMessage());
        }

        return runtime.createStart();
    }

    /**
     * Creates the player of the replay: the driver that the engine's replay task and replay scene run, over the start of a new game
     * ({@link #createStart}). A seeking player creates another start for every seek back of a game that cannot snapshot; a forward-only player
     * ({@link ReplayPlayer#FORWARD_ONLY}), which the replay task asks for, runs the simulation directly and records every tick.
     *
     * @param games            creates the games of the playback from their setups
     * @param snapshotInterval the ticks between two snapshots of the player's timeline, at least {@code 1}, or {@link ReplayPlayer#FORWARD_ONLY}
     * @return the created player
     * @throws IllegalArgumentException if the factory has no map of the replay or the interval is negative
     * @throws IOException              if the replay's start does not fit the game
     * @implSpec The player of a replay session's games with the interval it is asked for ({@link ReplaySession#createReplayPlayer}): its pause
     *         runs the game loops as held paused ticks ({@link ReplayPlayer.PauseMode#PAUSED_TICKS}), as the session's viewer pauses; its pacer
     *         runs at the replay's frame duration ({@link ReplayInitialization#getFrameTiming()}). An SC:R game takes snapshots, so a seeking
     *         player's seek back restores the nearest snapshot of its timeline and runs only the replay's own game loops from there, without the
     *         paused ones ({@link ReplayPlayer.SeekBackMode#DROP_HELD_TICKS}), as a restarted replay runs only its recorded frames; a forward-only
     *         player has no timeline and captures no snapshot.
     */
    @Override
    public @NotNull ReplayPlayer createPlayer(@NotNull GameFactory games, int snapshotInterval) throws IOException {
        ReplayPlayer player = ReplaySession.createReplayPlayer(() -> this.createStart(games), snapshotInterval);

        player.getPacer().setTickRate(this.initialization.getFrameTiming().getTickRate());

        return player;
    }


    /**
     * Creates the start state of a fresh replay session of the file: its random generators, creation context and frame timing.
     */
    private @NotNull ReplayInitialization createInitialization() {
        return ReplayInitialization.createFreshReplay(this.replay.getHeader(), this.replay.getSpeedOverrideIndex(), new MusicRotation());
    }

    /**
     * Creates the engine setup of a fresh replay session of the file over the session's start state.
     *
     * @throws IOException                   if a required installed resource cannot be read
     * @throws UnsupportedOperationException if the replay's game mode is not represented
     */
    private @NotNull GameSetup createSessionSetup(@NotNull ReplayInitialization started) throws IOException {
        return ReplayLoaderUtils.createReplaySetup(started, this.replay, this.mapFile, this.gameData,
                                                   StartScreenUtils.DEFAULT_SCREEN_WIDTH, StartScreenUtils.DEFAULT_SCREEN_HEIGHT,
                                                   INSTRUCTION_LIMIT).createEngineSetup();
    }
}
