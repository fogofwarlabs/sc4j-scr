package org.fogofwarlabs.sc4j.scr.game.trigger;

import org.jetbrains.annotations.NotNull;

/**
 * Executes one SC:R trigger action type for a running trigger ({@link ScrRunningTrigger}, with its execution flags and action cursor) and one
 * action record ({@link TriggerDefinition.Action}). An action is registered by its type in the action table of a {@link ScrTriggerContext};
 * the engine action of the record runs it ({@link TriggerDefinition.Action#execute}), which the action loop calls for every enabled action of a
 * running trigger, keeping the action cursor when it fails, so that the trigger resumes at that action. One instance may serve several types
 * that share their behavior.
 */
@FunctionalInterface
public interface ScrTriggerAction {
    /**
     * Executes the action.
     *
     * @param context the trigger context of the game
     * @param trigger the running trigger
     * @param action  the action record
     * @return {@code true} if the action is done, {@code false} if the trigger waits at it
     */
    boolean execute(@NotNull ScrTriggerContext context, @NotNull ScrRunningTrigger trigger, TriggerDefinition.@NotNull Action action);
}
