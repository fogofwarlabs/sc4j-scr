package org.fogofwarlabs.sc4j.scr.game.extension;

import org.fogofwarlabs.sc4j.scr.game.trigger.eud.region.LocalView;
import org.jetbrains.annotations.NotNull;

/**
 * A game plugin that receives the local input of its game: the keys, the mouse buttons and the mouse wheel over the map, the chat lines and the
 * presses of the command card, each until a plugin consumes it. It also decides which camera input is blocked, whether keys reach it while the
 * triggers pause the game and whether the pointer moves at the resume.
 * <p>
 * The plugin turns local input into simulation input only through mod commands: it queues mod commands of the local player through the submitter of
 * the game's local client ({@link ScrLocalClient#getModCommandSubmitter()}), which a live session supplies after the plugin is created; the game's
 * simulation plugins receive them at the same frame on every machine ({@link ScrSimulationPlugin#onModCommand}).
 * <p>
 * Several extensions: an input reaches the plugins in extension order until one consumes it. A camera input is blocked if one plugin blocks it, and
 * the pointer stays if one plugin keeps it.
 */
public interface ScrInputPlugin extends ScrGamePlugin {
    /**
     * Called when the local player presses or releases a key in a running game, live or replayed, before the game's own keys see the press: the
     * command card hotkeys, the control group and screen position keys, the speed keys and Escape. The plugins see an input in extension order
     * until one consumes it. The client delivers a press only while the game takes play keys: not while the chat box is open, a game menu or
     * dialog is open, or the triggers pause the game; while the triggers pause the game it delivers to the plugins that take keys then
     * ({@link #isKeyInputTakenWhileTriggerPaused}). It does not deliver the keys that open the chat box (Enter) and the game menu (F10), the
     * presses that run an interface accelerator (the menus and their dialogs, the sound, music and graphics toggles, the chat history), nor the
     * repeats of a held key.
     * <p>
     * A release is delivered when its press was, also if the chat box opened in between; a release reaches no game key, so its consumption has no
     * effect.
     *
     * @param input the key input
     * @return {@code true} if the plugin consumed the press, which then reaches neither the later plugins nor the game, {@code false} otherwise
     */
    default boolean onKeyInput(@NotNull ScrKeyInput input) {
        return false;
    }

    /**
     * Called when the local player presses or releases a mouse button over the map of a running game, live or replayed, before the game's own
     * handling: selection, orders, targeting and placement. The plugins see an input in extension order until one consumes it. The client delivers
     * a press over the map view only: not over the console, its minimap and dialogs, the replay controls or a game menu. A release is delivered when
     * its press was, wherever the pointer is; it reaches the game when its press did, whatever the plugin returns for it.
     *
     * @param input the mouse input
     * @return {@code true} if the plugin consumed the press, which then reaches neither the later plugins nor the game, {@code false} otherwise
     */
    default boolean onMouseInput(@NotNull ScrMouseInput input) {
        return false;
    }

    /**
     * Called when the local player turns the mouse wheel over the map of a running game, live or replayed, before the client's own wheel zoom. The
     * plugins see an input in extension order until one consumes it. The client delivers a movement over the map view only: not over the console,
     * its minimap and dialogs or the replay side bar, nor while a game menu or dialog is open; the open message history takes the wheel first.
     *
     * @param input the wheel input
     * @return {@code true} if the plugin consumed the movement, which then reaches neither the later plugins nor the game, {@code false} otherwise
     */
    default boolean onMouseWheelInput(@NotNull ScrMouseWheelInput input) {
        return false;
    }

    /**
     * Called when the local player submits a chat line in a running live game, before the game's own handling of the line: the cheat codes, then
     * the chat to the chosen recipients. The plugins see a line in extension order until one consumes it. The client does not deliver the empty
     * lines nor the lines of its own commands ({@code /} lines).
     *
     * @param text the typed line
     * @return {@code true} if the plugin consumed the line, which then reaches neither the later plugins nor the game, {@code false} otherwise
     */
    default boolean onChatInput(@NotNull String text) {
        return false;
    }

    /**
     * Called when the local player presses an enabled command card button in a running live game, by a mouse click or a hotkey, before the
     * button's action runs; and when the local player targets a map point or unit with a plugin target button, instead of an order. The plugins
     * see an input in extension order until one consumes it.
     * <p>
     * A consumed press runs no action: no command, no targeting or placement mode, no card change. A consumed target leaves the targeting mode
     * waiting for another target, as a refused target of an order does. A press of a plugin button runs nothing itself, and the targeting mode
     * of a plugin target button ends at a target that no plugin consumed.
     *
     * @param input the button input
     * @return {@code true} if the plugin consumed the input, which then reaches neither the later plugins nor the game, {@code false} otherwise
     */
    default boolean onButtonInput(@NotNull ScrButtonInput input) {
        return false;
    }

    /**
     * Returns whether the plugin blocks a kind of the local player's camera input, which then does not move the camera; the trigger camera moves and
     * the plugin's own moves ({@link LocalView#moveScreen}) still do. The client calls the method at every interface tick and at every input of the
     * kind, live and in replays; an input is blocked while any plugin of the game blocks it. The player's own scroll settings stay as they are.
     *
     * @param input the kind of camera input
     * @return {@code true} if the plugin blocks the input, {@code false} otherwise
     */
    default boolean isCameraInputBlocked(@NotNull ScrCameraInput input) {
        return false;
    }

    /**
     * Returns whether the plugin takes key input while the triggers pause the game (the Pause Game action), when no game menu, dialog or chat box is
     * open. The client calls the method at every such press and delivers the press ({@link #onKeyInput}) to the plugins that take it, in extension
     * order until one consumes it; it does not deliver the keys of the popup accelerators that stay with the client (the sound, music and graphics
     * toggles, the window mode and the edit keys) nor the keys that open the chat box (Enter) and the game menu (F10). A press that no plugin
     * consumes goes on to the popup accelerators. Its release goes to the same plugins.
     *
     * @return {@code true} if the plugin takes key input while the triggers pause the game, {@code false} otherwise
     */
    default boolean isKeyInputTakenWhileTriggerPaused() {
        return false;
    }

    /**
     * Returns whether the client moves the pointer to the middle of the game screen when the triggers resume the game (the Unpause Game action). The
     * client calls the method at every such resume; the pointer stays where it is while any plugin of the game returns {@code false}. The cursor and
     * the accelerators the resume restores are the same either way.
     *
     * @return {@code true} if the pointer moves to the middle of the game screen at the resume, {@code false} if it stays
     */
    default boolean isPointerRecentredAtUnpause() {
        return true;
    }
}
