package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.app.ClientScene;
import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.fogofwarlabs.sc4j.engine.client.scene.LoadingService;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Loads the game that waits for its load ({@link Main#isLoadPending}): a game the glue asked for, a replay, a saved game or a network game whose
 * room started. The scene covers the scene the game starts from for a part of one pass: it prepares that scene, which queues the game's load
 * ({@link GameLoadTask}), presents a frame with the title of the load ({@link SceneClient#presentFrame}), loads the game and uncovers the scene
 * again, which shows the game or goes on after a failed load.
 */
final class GameLoadingScene extends LoadingScene {
    /**
     * Creates a {@link GameLoadingScene} instance of an SC:R client with a loading service of its own.
     *
     * @param main the client, which the covered scene shares
     */
    GameLoadingScene(@NotNull Main main) {
        super(main, new LoadingService());
    }


    /**
     * Advances the tasks of the scene that loads by one frame. Called at each update while a scene loads.
     *
     * @param scene the scene that loads
     * @param time  the client time in milliseconds
     * @return {@code true} if the loading scene goes on showing, {@code false} once it makes way for the scene
     * @implSpec Prepares the scene, presents the frame of the queued load and runs it whole.
     */
    @Override
    protected boolean advanceLoading(@NotNull ClientScene scene, long time) {
        scene.prepare(this.getLoading());

        try {
            this.requireClient().presentFrame();
        } catch (IOException exception) {
            throw Exceptions.newUncheckedIOException(exception);
        }

        this.getLoading().advance(LOADING_BUDGET_NANOSECONDS);

        return false;
    }

    /**
     * Cancels the tasks of the scene that loads. Called when another scene loads in its place and when the loading scene closes.
     *
     * @implSpec Cancels the load if it did not run ({@link LoadingService#cancel}).
     */
    @Override
    protected void cancelLoading() {
        this.getLoading().cancel();
    }

    /**
     * Renders the loading frame into the window's target, completed with the status overlay and the cursor.
     *
     * @implSpec Renders the title of the load ({@link Main#renderCaption}).
     */
    @Override
    void renderFrame() {
        String title = this.getLoading().getTitle();

        if (title != null) {
            this.getMain().renderCaption(title);
        }
    }
}
