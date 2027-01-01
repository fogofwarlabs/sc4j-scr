package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.base.permission.PermissionStatus;
import org.fogofwarlabs.sc4j.engine.client.scene.LoadingTask;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.concurrent.CompletableFuture;

/**
 * Loads the pending game ({@link SessionLoader#loadPending}) as one step, once the user answered whether the client may read its
 * files ({@link SessionLoader#requestFiles}). A refused file fails the load.
 */
final class GameLoadTask implements LoadingTask {
    private final @NotNull SessionLoader loader;
    private final @NotNull PendingGame game;
    private final @NotNull String title;

    /**
     * The user's answer about the files of the game, or {@code null} before the user is asked.
     */
    private @Nullable CompletableFuture<@NotNull PermissionStatus> answer;
    private boolean finished;

    /**
     * Creates a {@link GameLoadTask} instance.
     *
     * @param loader loads the game
     * @param game   the game to load
     */
    GameLoadTask(@NotNull SessionLoader loader, @NotNull PendingGame game) {
        this.loader = loader;
        this.game   = game;
        this.title  = "Loading " + game.getName();

        this.answer   = null;
        this.finished = false;
    }

    /**
     * @return the text shown on the loading screen
     */
    @Override
    public @NotNull String getTitle() {
        return this.title;
    }

    /**
     * @return {@code true} if the task is complete or cancelled, {@code false} otherwise
     */
    @Override
    public boolean isFinished() {
        return this.finished;
    }


    /**
     * Does up to about {@code budgetNanoseconds} of work on the render thread with the graphics context current.
     *
     * @param budgetNanoseconds the time budget in nanoseconds
     * @return the progress from {@code 0} to {@code 1}
     * @implSpec Loads the whole game, which takes longer than the budget, or nothing while the user has not answered yet.
     */
    @Override
    public float advance(long budgetNanoseconds) {
        if (this.finished) {
            return 1;
        }

        if (this.answer == null) {
            this.answer = this.loader.requestFiles(this.game);
        }

        if (!this.answer.isDone()) {
            return 0;
        }

        this.finished = true;

        this.loader.loadPending();

        return 1;
    }

    /**
     * Stops the task and frees its partial work; afterwards {@link #isFinished()} returns {@code true}.
     */
    @Override
    public void cancel() {
        this.finished = true;
    }
}
