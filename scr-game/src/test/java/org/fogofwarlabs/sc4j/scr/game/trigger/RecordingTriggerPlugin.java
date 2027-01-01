package org.fogofwarlabs.sc4j.scr.game.trigger;

import org.fogofwarlabs.sc4j.scr.game.extension.ScrTriggerPlugin;
import org.fogofwarlabs.sc4j.scr.game.player.Player;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;

/**
 * A trigger plugin that records its calls as texts, in the order of the calls.
 */
final class RecordingTriggerPlugin implements ScrTriggerPlugin {
    /**
     * Formats a call of {@link #onTriggerReached}.
     *
     * @param player       the slot of the player
     * @param triggerIndex the position of the trigger
     * @param address      the address of the conditions of the trigger, or {@code 0}
     * @return the text of the call
     */
    static @NotNull String formatTrigger(int player, int triggerIndex, int address) {
        return "trigger " + triggerIndex + " of player " + player + " at 0x" + Integer.toHexString(address);
    }

    /**
     * Formats a call of {@link #onActionExecuted}.
     *
     * @param actionIndex the index of the action
     * @param actionType  the type of the action
     * @return the text of the call
     */
    static @NotNull String formatAction(int actionIndex, int actionType) {
        return "action " + actionIndex + " of type " + actionType;
    }


    private final @NotNull List<@NotNull String> calls;

    /**
     * Creates a {@link RecordingTriggerPlugin} instance without calls.
     */
    RecordingTriggerPlugin() {
        this.calls = new ArrayList<>();
    }

    /**
     * Returns the recorded calls and removes them from the plugin.
     *
     * @return the calls since the last take, in their order
     */
    @NotNull List<@NotNull String> takeCalls() {
        List<String> taken = List.copyOf(this.calls);

        this.calls.clear();

        return taken;
    }


    /**
     * Called when the evaluation of a player's triggers reaches a trigger, before its conditions are tested or its waiting actions continue: once
     * for each trigger in each evaluation, also for a disabled trigger. The triggers after an action that ends the evaluation are not reached.
     *
     * @param player       the player whose triggers are evaluated
     * @param triggerIndex the position of the trigger in this evaluation of the player's triggers, from {@code 0}
     * @param address      the address of the conditions of the trigger in the classic memory, or {@code 0} if the game does not evaluate its triggers from the classic memory
     */
    @Override
    public void onTriggerReached(@NotNull Player player, int triggerIndex, int address) {
        this.calls.add(formatTrigger(player.getSlotIndex(), triggerIndex, address));
    }

    /**
     * Called after an action of the last reached trigger ({@link #onTriggerReached}) was executed. An action that waits is reported once, in the
     * evaluation in which its wait ends. A disabled action and No Action are not reported; an action whose type has no effect is.
     *
     * @param actionIndex the index of the action in the trigger, {@code 0} through {@code 63}
     * @param actionType  the type of the action, for example {@code 45} for Set Deaths
     */
    @Override
    public void onActionExecuted(int actionIndex, int actionType) {
        this.calls.add(formatAction(actionIndex, actionType));
    }
}
