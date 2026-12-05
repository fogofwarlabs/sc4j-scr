package org.fogofwarlabs.sc4j.scr.game.frame;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.game.tick.PhaseSchedule;
import org.fogofwarlabs.sc4j.engine.game.tick.TickPhase;
import org.fogofwarlabs.sc4j.scr.game.replay.ReplayFrameRunner;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.trigger.ScrTriggerSystem;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Holds the engine tick phases of one SC:R game in the native frame order ({@link Step}), which {@link Game#register} registers as the mod's phase
 * list together with the phase of the trigger system ({@link ScrTriggerSystem}), which runs between {@link Step#FOLIAGE} and
 * {@link Step#DISPLAY_CLOCK}.
 * <p>
 * The world phases of the frame ({@link ScrFramePhase}) are steps of their own, in native order between the begin and end brackets of the world
 * ({@link Step#WORLD_BEGIN}, {@link Step#WORLD_END}), which open and close the frame phase of the execution scope and the SC:R random gate (the
 * generator's enable flag) around them ({@link GameFrame#beginWorld}, {@link GameFrame#endWorld}); a world step that throws ends the frame phase. The
 * random gate follows the native scopes, independent of the engine's active range; the trigger system opens and closes it around the trigger
 * evaluation ({@link ReplayFrameRunner#updateTriggers()}). Setup ticks run only the world steps, as the native startup frames do. The steps after the
 * world need the established frame caller ({@link Game#requireReplayFrameRunner()}).
 */
public final class FrameSequence {
    /**
     * The steps of a frame in native order.
     */
    public enum Step {
        /**
         * Advances the frame counter ({@link ReplayFrameRunner#startFrame()}).
         */
        FRAME_START(PhaseSchedule.RUNNING),
        /**
         * Advances the production statistics by the recorded frame duration ({@link ReplayFrameRunner#advanceProductionStatistics()}).
         */
        PRODUCTION_STATISTICS(PhaseSchedule.RUNNING),
        /**
         * Opens the world of the frame ({@link GameFrame#beginWorld}): the frame phase of the execution scope and the random gate; setup frames run
         * it too, as every world step.
         */
        WORLD_BEGIN(PhaseSchedule.RUNNING_AND_SETUP),
        /**
         * Recedes the creep ({@link ScrFramePhase#CREEP}).
         */
        CREEP(ScrFramePhase.CREEP),
        /**
         * Runs the computer players ({@link ScrFramePhase#COMPUTER_PLAYERS}).
         */
        COMPUTER_PLAYERS(ScrFramePhase.COMPUTER_PLAYERS),
        /**
         * Updates the map visibility ({@link ScrFramePhase#VISIBILITY}).
         */
        VISIBILITY(ScrFramePhase.VISIBILITY),
        /**
         * Updates the units ({@link ScrFramePhase#UNITS}).
         */
        UNITS(ScrFramePhase.UNITS),
        /**
         * Updates the bullets ({@link ScrFramePhase#BULLETS}).
         */
        BULLETS(ScrFramePhase.BULLETS),
        /**
         * Moves the flingies ({@link ScrFramePhase#FLINGIES}).
         */
        FLINGIES(ScrFramePhase.FLINGIES),
        /**
         * Updates the secondary sprite effects ({@link ScrFramePhase#SPRITE_EFFECTS}).
         */
        SPRITE_EFFECTS(ScrFramePhase.SPRITE_EFFECTS),
        /**
         * Closes the world of the frame ({@link GameFrame#endWorld}): the random gate and the frame phase of the execution scope.
         */
        WORLD_END(PhaseSchedule.RUNNING_AND_SETUP),
        /**
         * Updates the inactive foliage animations when foliage is shown ({@link ReplayFrameRunner#updateFoliage()}).
         */
        FOLIAGE(PhaseSchedule.RUNNING),
        /**
         * Refreshes the display state when the display clock second changes ({@link ReplayFrameRunner#updateDisplayClock()}).
         */
        DISPLAY_CLOCK(PhaseSchedule.RUNNING_AND_PAUSED);

        private final @NotNull PhaseSchedule schedule;
        private final @Nullable ScrFramePhase worldPhase;

        Step(@NotNull PhaseSchedule schedule) {
            this.schedule   = schedule;
            this.worldPhase = null;
        }

        Step(@NotNull ScrFramePhase worldPhase) {
            this.schedule   = PhaseSchedule.RUNNING_AND_SETUP;
            this.worldPhase = worldPhase;
        }

        /**
         * @return when the engine tick runs the step
         */
        public @NotNull PhaseSchedule getSchedule() {
            return this.schedule;
        }

        /**
         * @return the world phase the step runs, or {@code null} for a step outside the world phases
         */
        public @Nullable ScrFramePhase getWorldPhase() {
            return this.worldPhase;
        }
    }

    /**
     * Runs one step of the frame sequence of a game.
     */
    private static final class StepPhase implements TickPhase {
        private final @NotNull Game game;
        private final @NotNull Step step;

        private StepPhase(@NotNull Game game, @NotNull Step step) {
            this.game = game;
            this.step = step;
        }

        /**
         * @return the ticks this phase runs in: the schedule of its step
         */
        @Override
        public @NotNull PhaseSchedule getSchedule() {
            return this.step.getSchedule();
        }

        /**
         * Runs this phase of the current tick. A world phase that throws still ends the frame phase of the execution scope
         * ({@link GameFrame#abortWorld}), and the phase index of the frame does not advance.
         *
         * @param game the game
         */
        @Override
        public void run(org.fogofwarlabs.sc4j.engine.game.@NotNull Game game) {
            ScrFramePhase worldPhase = this.step.getWorldPhase();

            if (worldPhase != null) {
                GameFrame frame = this.game.requireFrame();
                boolean completed = false;

                try {
                    worldPhase.update(this.game, frame);

                    completed = true;
                } finally {
                    if (!completed) {
                        frame.abortWorld(this.game);
                    }
                }

                return;
            }

            switch (this.step) {
                case FRAME_START -> this.game.requireReplayFrameRunner().startFrame();
                case PRODUCTION_STATISTICS -> this.game.requireReplayFrameRunner().advanceProductionStatistics();
                case WORLD_BEGIN -> this.game.requireFrame().beginWorld(this.game);
                case WORLD_END -> this.game.requireFrame().endWorld(this.game);
                case FOLIAGE -> this.game.requireReplayFrameRunner().updateFoliage();
                case DISPLAY_CLOCK -> this.game.requireReplayFrameRunner().updateDisplayClock();
                default -> throw Exceptions.newIllegalStateException("The frame step {0} has no phase.", this.step);
            }
        }
    }

    private final @NotNull StepPhase @NotNull [] phases;

    /**
     * Creates a {@link FrameSequence} instance with one phase per step for a game.
     *
     * @param game the game whose frames the phases run
     */
    public FrameSequence(@NotNull Game game) {
        Step[] steps = Step.values();

        this.phases = new StepPhase[steps.length];

        for (Step step : steps) {
            this.phases[step.ordinal()] = new StepPhase(game, step);
        }
    }

    /**
     * Returns the phase of one step.
     *
     * @param step the step
     * @return the phase that runs the step
     */
    public @NotNull TickPhase getPhase(@NotNull Step step) {
        return this.phases[step.ordinal()];
    }
}
