package org.fogofwarlabs.sc4j.scr.game.replay;

import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.simulation.TickEffects;
import org.fogofwarlabs.sc4j.engine.simulation.TickListener;
import org.fogofwarlabs.sc4j.scr.game.presentation.InterfaceLink;
import org.fogofwarlabs.sc4j.scr.game.presentation.MessageLines;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.jetbrains.annotations.NotNull;

/**
 * Runs the host display update of a game as a tick listener of the game's simulation: the local interface's display panels finish their frame
 * ({@link InterfaceLink#requestDisplayFrame}), then the message lines expire on the host clock ({@link MessageLines#expireByHostClock}). The
 * update runs after each startup phase ({@link #onSetupTick}) and after each game loop that ran a frame and did not end the game
 * ({@link #onTick}). After a restore the display panels finish a frame of the restored game ({@link #onRestore}).
 * <p>
 * The display listens after the replay session ({@link ReplaySession#createStart}). The message lines it expires are part of the game's state
 * snapshot but outside the state hash: they expire on the host clock after each game loop, also after one that runs again after a restore.
 */
public final class ReplayDisplay implements TickListener {
    private final @NotNull Game game;

    private final int totalFrames;
    private final int recordedFramePeriod;

    /**
     * Creates a {@link ReplayDisplay} instance for a game.
     *
     * @param game                the game
     * @param totalFrames         the recorded frame count of the replay
     * @param recordedFramePeriod the frame duration of the recorded speed
     */
    public ReplayDisplay(@NotNull Game game, int totalFrames, int recordedFramePeriod) {
        this.game = game;

        this.totalFrames         = totalFrames;
        this.recordedFramePeriod = recordedFramePeriod;
    }

    /**
     * Called after a setup tick ran, before the first tick ({@link Simulation#setupTick}). A setup tick runs once and never again: the effects
     * it raised are final, and a listener submits them with the tick {@link TickEffects#SETUP_TICK}.
     * <p>
     * Runs the host display update of the startup phase.
     *
     * @param game the game in its state after the setup tick
     * @throws UnsupportedOperationException if the local interface refuses the display frame
     */
    @Override
    public void onSetupTick(org.fogofwarlabs.sc4j.engine.game.@NotNull Game game) {
        this.update();
    }

    /**
     * Called after a tick ran, for the first time or again after a restore.
     * <p>
     * Runs the host display update of a game loop that completed its frame ({@link ReplayFrameRunner#isFrameCompleted()}); a held paused loop
     * and a loop that ended the game have none.
     *
     * @param game the game in its state after the tick
     * @param tick the tick, {@code 0} for the first
     * @throws UnsupportedOperationException if the local interface refuses the display frame
     */
    @Override
    public void onTick(org.fogofwarlabs.sc4j.engine.game.@NotNull Game game, int tick) {
        if (this.game.requireReplayFrameRunner().isFrameCompleted()) {
            this.update();
        }
    }

    /**
     * Called after the game was restored to its state before a tick, which runs next: state derived from the later ticks is stale. The game's
     * systems rebuilt their local state already.
     * <p>
     * Finishes a display frame of the restored game, so the display panels show its frame ({@link #finishFrame}); the message lines keep their
     * restored state.
     *
     * @param game the game in its restored state
     * @param tick the tick that runs next
     * @throws UnsupportedOperationException if the local interface refuses the display frame
     */
    @Override
    public void onRestore(org.fogofwarlabs.sc4j.engine.game.@NotNull Game game, int tick) {
        this.finishFrame();
    }

    /**
     * Runs the host display update: the local interface's display panels finish the frame ({@link #finishFrame}), then the message lines
     * expire on the host clock ({@link MessageLines#expireByHostClock}).
     *
     * @throws UnsupportedOperationException if the local interface refuses the display frame
     */
    private void update() {
        this.finishFrame();
        this.game.getInterfaceLink().getMessageLines().expireByHostClock();
    }

    /**
     * Finishes the local interface's display frame of the game's current frame ({@link InterfaceLink#requestDisplayFrame}).
     *
     * @throws UnsupportedOperationException if the local interface refuses the display frame
     */
    private void finishFrame() {
        this.game.getInterfaceLink().requestDisplayFrame(this.game.getCurrentFrame(), this.totalFrames, this.recordedFramePeriod);
    }
}
