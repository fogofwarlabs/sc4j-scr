package org.fogofwarlabs.sc4j.scr.game.extension;

import org.fogofwarlabs.sc4j.scr.game.player.Player;
import org.jetbrains.annotations.NotNull;

/**
 * A game plugin that observes the triggers of the map: each trigger that an evaluation reaches and each action that the triggers execute. The
 * triggers of a mission briefing are not reported.
 * <p>
 * The methods are called inside the trigger step, between the reads and writes of the triggers. The plugin reads the game there and changes
 * nothing. Frames that the game runs again, for a seek in a replay or a rollback, call the methods again.
 * <p>
 * Several extensions: every plugin is called, in extension order.
 */
public interface ScrTriggerPlugin extends ScrGamePlugin {
    /**
     * Called when the evaluation of a player's triggers reaches a trigger, before its conditions are tested or its waiting actions continue: once
     * for each trigger in each evaluation, also for a disabled trigger. The triggers after an action that ends the evaluation are not reached.
     *
     * @param player       the player whose triggers are evaluated
     * @param triggerIndex the position of the trigger in this evaluation of the player's triggers, from {@code 0}
     * @param address      the address of the conditions of the trigger in the classic memory, or {@code 0} if the game does not evaluate its triggers from the classic memory
     */
    default void onTriggerReached(@NotNull Player player, int triggerIndex, int address) {
    }

    /**
     * Called after an action of the last reached trigger ({@link #onTriggerReached}) was executed. An action that waits is reported once, in the
     * evaluation in which its wait ends. A disabled action and No Action are not reported; an action whose type has no effect is.
     *
     * @param actionIndex the index of the action in the trigger, {@code 0} through {@code 63}
     * @param actionType  the type of the action, for example {@code 45} for Set Deaths
     */
    default void onActionExecuted(int actionIndex, int actionType) {
    }
}
