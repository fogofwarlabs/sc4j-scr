package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.fogofwarlabs.sc4j.engine.session.GameSession;
import org.fogofwarlabs.sc4j.scr.client.configuration.ClientOptions;
import org.fogofwarlabs.sc4j.scr.client.world.GameViewport;
import org.fogofwarlabs.sc4j.scr.client.world.ScrCameraDriver;
import org.fogofwarlabs.sc4j.scr.render.WorldRenderer;
import org.jetbrains.annotations.NotNull;

/**
 * Creates the {@link LoadedGame} of a started session: the presenter of its events, its outcome boxes and its action rates.
 */
final class LoadedGameFactory {
    private final @NotNull SceneClient client;
    private final @NotNull ClientOptions options;
    private final @NotNull ClientGames games;
    private final @NotNull ClientContextSource contexts;
    private final @NotNull AssetWarnings warnings;
    private final @NotNull ClientStage stage;

    private final @NotNull GameViewport viewport;
    private final @NotNull ScrCameraDriver cameraDriver;
    private final @NotNull TriggerSounds triggerSounds;
    private final @NotNull LocalInput localInput;
    private final @NotNull EndNotice endNotice;
    private final @NotNull ScoreScreens scoreScreens;

    /**
     * Creates a {@link LoadedGameFactory} instance.
     *
     * @param client        the engine client, whose scene time the presenter and the outcome boxes follow
     * @param options       the options of the run
     * @param games         the client's loaded game, whose interface shows the events
     * @param contexts      the client resources, whose timers close a defeat box
     * @param warnings      shows an outcome box that cannot be loaded
     * @param stage         the stage that shows the game, which the outcome ends
     * @param viewport      the screen geometry of the game
     * @param cameraDriver  the camera driver, which scrolls to the places the triggers show
     * @param triggerSounds the trigger sounds
     * @param localInput    the input state of the game, which takes the writes of the simulation
     * @param endNotice     the fatal notice, which an EUD failure shows
     * @param scoreScreens  opens the score screen of the game
     */
    LoadedGameFactory(@NotNull SceneClient client, @NotNull ClientOptions options, @NotNull ClientGames games, @NotNull ClientContextSource contexts,
                      @NotNull AssetWarnings warnings, @NotNull ClientStage stage, @NotNull GameViewport viewport,
                      @NotNull ScrCameraDriver cameraDriver, @NotNull TriggerSounds triggerSounds, @NotNull LocalInput localInput,
                      @NotNull EndNotice endNotice, @NotNull ScoreScreens scoreScreens) {
        this.client   = client;
        this.options  = options;
        this.games    = games;
        this.contexts = contexts;
        this.warnings = warnings;
        this.stage    = stage;

        this.viewport      = viewport;
        this.cameraDriver  = cameraDriver;
        this.triggerSounds = triggerSounds;
        this.localInput    = localInput;
        this.endNotice     = endNotice;
        this.scoreScreens  = scoreScreens;
    }


    /**
     * Creates the {@link LoadedGame} instance of a started session.
     *
     * @param session  the session
     * @param renderer the world renderer of the session, whose palette turns grey while the game is paused
     * @return the created {@link LoadedGame} instance
     */
    @NotNull LoadedGame create(@NotNull ClientSession session, @NotNull WorldRenderer renderer) {
        GamePresenter presenter = new GamePresenter(session, renderer, this.client, this.options, this.games, this.viewport, this.cameraDriver,
                                                    this.triggerSounds, this.localInput, this.stage, this.endNotice);
        OutcomeDialogs outcomes = new OutcomeDialogs(session, this.client, this.games, this.contexts, this.triggerSounds, this.warnings,
                                                     this.scoreScreens);
        GameSession running = session.getGameSession();

        if (running != null) {
            running.getSimulation().addStatePart(presenter);
        }

        return new LoadedGame(session, presenter, outcomes, new ActionRates(session, this.options));
    }
}
