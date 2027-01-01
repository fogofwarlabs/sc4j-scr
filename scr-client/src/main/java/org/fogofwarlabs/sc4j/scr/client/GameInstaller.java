package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.fogofwarlabs.sc4j.scr.render.WorldRenderer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;

/**
 * Makes a started session the loaded game of the client: it replaces the running game, which closes after its replay was stored, and opens the
 * interface and starts the music of the new one.
 */
final class GameInstaller {
    private final @NotNull ClientGames games;
    private final @NotNull ClientStage stage;
    private final @NotNull LoadedGameFactory factory;

    private final @NotNull WorldGraphics graphics;
    private final @NotNull ClientContextSource contexts;
    private final @NotNull LiveReplayWriter replayWriter;
    private final @NotNull ReplayPlayback playback;

    private final @NotNull TriggerSounds triggerSounds;
    private final @NotNull ClientSound sound;

    private final @NotNull GameClientState gameClientState;
    private final @NotNull GameExit exit;
    private final @NotNull InterfaceBuilder interfaceBuilder;

    /**
     * Creates a {@link GameInstaller} instance.
     *
     * @param games            receives the loaded game
     * @param stage            the stage, which leaves the running game
     * @param factory          creates the loaded game of a session
     * @param graphics         receives the world renderer of the game
     * @param contexts         the client resources, which keep the global state of the running game
     * @param replayWriter     stores the replay of the running game
     * @param playback         the playback, which a live game starts
     * @param triggerSounds    the trigger sounds, which stop with the running game
     * @param sound            starts the music of the game
     * @param gameClientState  the input state of the game interface, which starts over
     * @param exit             closes the interface of the running game
     * @param interfaceBuilder opens the interface of the game
     */
    GameInstaller(@NotNull ClientGames games, @NotNull ClientStage stage, @NotNull LoadedGameFactory factory, @NotNull WorldGraphics graphics,
                  @NotNull ClientContextSource contexts, @NotNull LiveReplayWriter replayWriter, @NotNull ReplayPlayback playback,
                  @NotNull TriggerSounds triggerSounds, @NotNull ClientSound sound, @NotNull GameClientState gameClientState, @NotNull GameExit exit,
                  @NotNull InterfaceBuilder interfaceBuilder) {
        this.games   = games;
        this.stage   = stage;
        this.factory = factory;

        this.graphics     = graphics;
        this.contexts     = contexts;
        this.replayWriter = replayWriter;
        this.playback     = playback;

        this.triggerSounds = triggerSounds;
        this.sound         = sound;

        this.gameClientState  = gameClientState;
        this.exit             = exit;
        this.interfaceBuilder = interfaceBuilder;
    }


    /**
     * Installs a started session with its world renderer, then closes the running game and its renderer. The client owns both from the moment that
     * {@link ClientGames#findSession} and {@link WorldGraphics#findRenderer} return them.
     *
     * @param session  the started session
     * @param renderer the world renderer of the session
     * @throws IOException if the client resources cannot be opened
     */
    void install(@NotNull ClientSession session, @NotNull WorldRenderer renderer) throws IOException {
        LoadedGame previousGame = this.games.findGame();
        ClientSession previousSession = this.games.findSession();
        WorldRenderer previousRenderer = this.graphics.requireRenderer();

        // A previous live game that ended without writing its replay writes it now, before its session closes.
        this.replayWriter.saveAtEnd(previousSession);
        this.triggerSounds.stop();

        LoadedGame game = this.factory.create(session, renderer);

        if (previousGame != null) {
            previousGame.getOutcomes().close();
        }

        // The loaded session and renderer are installed before the previous ones close.
        this.games.setGame(game);
        this.graphics.setRenderer(renderer);

        session.setPresentationSink(game.getPresenter());

        this.replayWriter.startSession();

        this.stage.leave();

        // The HD image set stays resident (ClientContext); only the scene of the previous map closes. A failing close is logged and the later
        // ones still run.
        IgnoreException.execute(
                this.graphics::closeScenes,
                previousRenderer::close,
                () -> this.closePrevious(previousSession)
        );

        this.sound.startGameMusic(session);
        this.gameClientState.resetGameInterface();

        this.games.resetConsole();

        if (session.isLive()) {
            // A live game runs at once.
            this.playback.setPlaying(true);
        }

        this.exit.closeInterface();
        this.interfaceBuilder.open(game);
    }

    private void closePrevious(@Nullable ClientSession previous) throws IOException {
        if (previous != null) {
            this.contexts.require().keepGlobalState(previous);
            previous.close();
        }
    }
}
