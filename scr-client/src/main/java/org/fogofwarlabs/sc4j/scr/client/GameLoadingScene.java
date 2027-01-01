package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.app.ClientScene;
import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.fogofwarlabs.sc4j.engine.client.scene.LoadingService;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Loads the pending game ({@link GameRequests#isPending}): a game the glue requested, a replay, a saved game or a network game whose
 * room started. The scene covers the scene the game starts from for a part of one pass: it prepares that scene, which queues the game's load
 * ({@link GameLoadTask}), presents a frame with the title of the load ({@link SceneClient#presentFrame}), loads the game and uncovers the scene
 * again, which shows the game or goes on after a failed load.
 */
final class GameLoadingScene extends LoadingScene {
    /**
     * Creates a {@link GameLoadingScene} instance of an SC:R client with a loading service of its own.
     *
     * @param scrClient the client, which the covered scene shares
     */
    GameLoadingScene(@NotNull ScrClient scrClient) {
        super(scrClient, new LoadingService());
    }


    /**
     * Advances the tasks of the scene that loads by one frame. Called at each update while a scene loads.
     *
     * @param scene the scene that loads
     * @param time  the client time in milliseconds
     * @return {@code true} if the loading scene goes on showing, {@code false} once it makes way for the scene
     * @implSpec Prepares the scene, presents the frame of the queued load and runs it whole. While the load waits for the user's answer about
     *         its files ({@link GameLoadTask}), the scene goes on showing that frame.
     */
    @Override
    protected boolean advanceLoading(@NotNull ClientScene scene, long time) {
        LoadingService loading = this.getLoading();

        if (!loading.isLoading()) {
            scene.prepare(loading);

            try {
                this.requireClient().presentFrame();
            } catch (IOException exception) {
                throw Exceptions.newUncheckedIOException(exception);
            }
        }

        loading.advance(LOADING_BUDGET_NANOS);

        return loading.isLoading();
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
     * @implSpec Renders the title of the load ({@link ClientFrame#drawCaption}).
     */
    @Override
    void renderFrame() {
        String title = this.getLoading().findTitle();

        if (title != null) {
            ClientFrame frame = this.getScrClient().frame;

            frame.drawCaption(title);
            frame.complete();
        }
    }
}
