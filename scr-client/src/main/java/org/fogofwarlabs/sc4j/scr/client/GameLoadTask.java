package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.client.scene.LoadingTask;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;

/**
 * Loads the game that waits for its load ({@link Main#loadPendingGame}) as one step.
 */
final class GameLoadTask implements LoadingTask {
    private final @NotNull Main main;
    private final @NotNull String title;

    private boolean finished;

    /**
     * Creates a {@link GameLoadTask} instance.
     *
     * @param main the client that loads the game
     * @param path the replay, map or saved game to load, or the path that names the glue's game
     */
    GameLoadTask(@NotNull Main main, @NotNull Path path) {
        this.main  = main;
        this.title = "Loading " + path.getFileName();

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
     * @throws UncheckedIOException if the load fails in a run with a frame limit
     * @implSpec Loads the whole game, which takes longer than the budget.
     */
    @Override
    public float advance(long budgetNanoseconds) {
        if (this.finished) {
            return 1;
        }

        this.finished = true;

        try {
            this.main.loadPendingGame();
        } catch (IOException exception) {
            throw Exceptions.newUncheckedIOException(exception);
        }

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
