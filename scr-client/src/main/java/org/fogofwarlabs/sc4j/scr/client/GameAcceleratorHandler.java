package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.engine.client.input.KeyModifier;
import org.fogofwarlabs.sc4j.engine.client.ui.model.TextEditOperation;
import org.fogofwarlabs.sc4j.scr.client.ui.command.CommandInput;
import org.fogofwarlabs.sc4j.scr.client.ui.input.GameAccelerators;
import org.fogofwarlabs.sc4j.scr.client.ui.input.WorldInterface;
import org.fogofwarlabs.sc4j.scr.client.ui.menu.GameMenu;
import org.fogofwarlabs.sc4j.scr.game.frame.GameSpeed;
import org.jetbrains.annotations.NotNull;

/**
 * Matches game accelerators to popup, chat and play modes, then applies wait and pause guards in order.
 */
final class GameAcceleratorHandler {
    private static final @NotNull Logger LOGGER = Logger.of(GameAcceleratorHandler.class);

    /**
     * The first supported live game speed.
     */
    private static final int SLOWEST_SPEED = 0;

    /**
     * Resolves the play accelerator that depends on the session: the speed increase opens the chat history in a network game.
     *
     * @param id          the accelerator ID
     * @param multiplayer whether the session is a network game
     * @return the ID of the action the accelerator runs
     */
    private static int resolvePlayAction(int id, boolean multiplayer) {
        if (id == GameAccelerators.INCREASE_SPEED_OR_CHAT_HISTORY) {
            return multiplayer ? GameAccelerators.CHAT_HISTORY : GameAccelerators.INCREASE_SPEED;
        }

        return id;
    }

    private final @NotNull SceneClient client;
    private final @NotNull ClientGames games;
    private final @NotNull ChatPrompt chatPrompt;
    private final @NotNull GlueState glueState;
    private final @NotNull GameDialogs dialogs;
    private final @NotNull WindowDisplay display;

    /**
     * Creates a {@link GameAcceleratorHandler} instance.
     *
     * @param client     the engine client, whose time a control group key carries
     * @param games      the client's loaded game
     * @param chatPrompt the typed line, whose opening selects the chat mode
     * @param glueState  the menus, whose options keep the toggled settings
     * @param dialogs    the dialogs over the game
     * @param display    the display of the window, whose full screen always confines the pointer
     */
    GameAcceleratorHandler(@NotNull SceneClient client, @NotNull ClientGames games, @NotNull ChatPrompt chatPrompt, @NotNull GlueState glueState,
                           @NotNull GameDialogs dialogs, @NotNull WindowDisplay display) {
        this.client     = client;
        this.games      = games;
        this.chatPrompt = chatPrompt;
        this.glueState  = glueState;
        this.dialogs    = dialogs;
        this.display    = display;
    }

    /**
     * @return popup mode while a game popup, the menus' popup over the game or a trigger pause is active, chat mode while the prompt is open, or play mode
     */
    @NotNull GameAccelerators.Mode getMode() {
        ClientSession session = this.games.findSession();

        if (this.games.isPopupOpen() || this.glueState.isPopupOverGame() || session != null && session.isTriggerPaused()) {
            return GameAccelerators.Mode.POPUP;
        }

        if (this.chatPrompt.isOpen()) {
            return GameAccelerators.Mode.CHAT;
        }

        return GameAccelerators.Mode.PLAY;
    }

    /**
     * Returns whether popup mode holds only because the triggers pause the game: no game popup, no menus' popup over the game and no open chat box.
     *
     * @return {@code true} if the triggers pause the game and nothing else takes the keys, {@code false} otherwise
     */
    boolean isTriggerPauseOnly() {
        ClientSession session = this.games.findSession();

        return session != null && session.isTriggerPaused() && !this.games.isPopupOpen() && !this.glueState.isPopupOverGame() &&
               !this.chatPrompt.isOpen();
    }

    /**
     * Runs the accelerator of a key of a live game.
     *
     * @param key       the key
     * @param modifiers the modifier mask ({@link KeyModifier#getMask()} bits, the same Shift, Ctrl and Alt bits as the table entries)
     * @param repeat    whether the event is a key repeat
     * @return {@code true} if the key is an accelerator of the active table (the key is then consumed), {@code false} otherwise
     */
    boolean handle(@NotNull Key key, int modifiers, boolean repeat) {
        GameAccelerators.Mode mode = this.getMode();
        GameAccelerators.Entry entry = GameAccelerators.find(mode, key, modifiers, repeat);

        if (entry == null) {
            return false;
        }

        if (mode == GameAccelerators.Mode.POPUP) {
            this.runPopup(entry.getId());
        } else {
            this.runPlay(entry.getId());
        }

        return true;
    }

    /**
     * Returns whether a key press in play mode runs an accelerator of the interface rather than of the game ({@link GameAccelerators#isGameAction}):
     * the menus and their dialogs, the sound, music and graphics toggles, the chat history and the other interface switches.
     *
     * @param key       the key
     * @param modifiers the modifier mask ({@link KeyModifier#getMask()} bits)
     * @return {@code true} if the press runs an interface accelerator, {@code false} if it runs a game accelerator or none
     */
    boolean isInterfaceAccelerator(@NotNull Key key, int modifiers) {
        GameAccelerators.Entry entry = GameAccelerators.find(GameAccelerators.Mode.PLAY, key, modifiers, false);
        ClientSession session = this.games.findSession();

        return entry != null && !GameAccelerators.isGameAction(resolvePlayAction(entry.getId(), session != null && session.isNetworkGame()));
    }

    /**
     * Toggles the stored display of turns per second during a network game.
     */
    void toggleShowTurnRate() {
        ClientSession session = this.games.findSession();

        if (session == null || !session.isNetworkGame()) {
            return;
        }

        LOGGER.debug("UI SHOW TURN RATE: " + (this.glueState.toggleShowTurnRate() ? "on" : "off"));
    }

    /**
     * Toggles the stored frame-rate display.
     */
    void toggleShowFrameRate() {
        LOGGER.debug("UI SHOW FPS: " + (this.glueState.toggleShowFrameRate() ? "on" : "off"));
    }

    /**
     * Runs actions available in popup mode; the edit-operation IDs go to the focused edit of the open popup.
     *
     * @param id the accelerator ID
     */
    private void runPopup(int id) {
        if (id >= GameAccelerators.EDIT_SELECT_ALL && id <= GameAccelerators.EDIT_REDO) {
            // The pages of the game menu and the outcome box have no edit.
            if (this.glueState.isPopupOverGame()) {
                this.glueState.applyEditOperation(TextEditOperation.values()[id - GameAccelerators.EDIT_SELECT_ALL]);
            }

            return;
        }

        this.runAlways(id);
    }

    /**
     * Runs a play accelerator: the actions of every mode, then the menu actions unless the network wait dialog is open, then the in-game
     * actions unless the game is paused.
     *
     * @param id the accelerator ID
     */
    private void runPlay(int id) {
        ClientSession session = this.games.findSession();

        if (session == null) {
            return;
        }

        boolean multiplayer = session.isNetworkGame();
        int action = resolvePlayAction(id, multiplayer);

        this.runAlways(action);

        if (this.games.isWaitDialogOpen()) {
            return;
        }

        this.runMenus(action);

        if (session.isGamePaused() || this.dialogs.isSinglePlayerPaused()) {
            return;
        }

        this.runInGame(session, action, multiplayer);

        // Plain digit recall follows the guarded in-game actions.
        if (GameAccelerators.isInGroupRange(action, GameAccelerators.GROUP_RECALL)) {
            this.pressControlGroupKey(GameAccelerators.getGroupDigit(action, GameAccelerators.GROUP_RECALL), false, false, false);
        }
    }

    /**
     * Runs the accelerators of every mode: the music, sound and graphics toggles, the chat history and the mouse confinement. The frame rate
     * and turns per second displays toggle earlier, in the client's key dispatch.
     *
     * @param id the accelerator ID
     */
    private void runAlways(int id) {
        switch (id) {
            case GameAccelerators.TOGGLE_MUSIC -> this.toggleMusic();
            case GameAccelerators.TOGGLE_SOUND -> this.toggleSoundEffects();
            case GameAccelerators.GRAPHICS -> this.glueState.toggleGraphics();
            case GameAccelerators.CHAT_HISTORY -> this.openChatHistory();
            case GameAccelerators.MOUSE_CONFINE -> this.toggleMouseConfine();
            default -> {
            }
        }
    }

    /**
     * Toggles the stored music setting.
     */
    private void toggleMusic() {
        LOGGER.debug("UI MUSIC: " + (this.glueState.toggleMusicEnabled() ? "on" : "off"));
    }

    /**
     * Toggles the stored sound-effect setting.
     */
    private void toggleSoundEffects() {
        LOGGER.debug("UI SOUND EFFECTS: " + (this.glueState.toggleSoundEffectsEnabled() ? "on" : "off"));
    }

    /**
     * Toggles the stored pointer confinement while the window is not full screen.
     */
    private void toggleMouseConfine() {
        if (this.display.isFullScreen()) {
            return;
        }

        LOGGER.debug("UI MOUSE CONFINE: " + (this.glueState.toggleMouseConfine() ? "on" : "off"));
    }

    /**
     * Toggles the player rows of the leaderboard.
     */
    private void toggleLeaderboardPlayers() {
        GameInterface shown = this.games.findInterface();

        if (shown != null) {
            shown.toggleLeaderboardPlayers();
        }
    }

    /**
     * Resets the camera zoom.
     */
    private void resetZoom() {
        GameInterface shown = this.games.findInterface();

        if (shown != null) {
            shown.resetZoom();
        }
    }

    /**
     * Opens the message history of a network game.
     */
    private void openChatHistory() {
        GameMenus menus = this.games.findMenus();

        if (menus != null) {
            menus.openChatHistory();
        }
    }

    /**
     * Opens a page of the game menu.
     *
     * @param page the page
     */
    private void openMenuPage(GameMenu.@NotNull Page page) {
        GameMenus menus = this.games.findMenus();

        if (menus != null) {
            menus.openPage(page);
        }
    }

    /**
     * Runs the play accelerators of the dialogs and the actions that do not change the game.
     *
     * @param id the accelerator ID
     */
    private void runMenus(int id) {
        switch (id) {
            case GameAccelerators.EXIT_PROGRAM -> this.openMenuPage(GameMenu.Page.EXIT_PROGRAM);
            case GameAccelerators.QUIT_MISSION -> this.openMenuPage(GameMenu.Page.QUIT_MISSION);
            case GameAccelerators.OPTIONS -> this.dialogs.openOptions();
            case GameAccelerators.HELP -> this.openMenuPage(GameMenu.Page.HELP);
            case GameAccelerators.LEADERBOARD_PLAYERS -> this.toggleLeaderboardPlayers();
            // Save and load dialogs open at depth one so Cancel closes them.
            case GameAccelerators.SAVE_GAME -> this.dialogs.openSaveGame(false);
            case GameAccelerators.LOAD_GAME -> this.dialogs.openLoadGame(false);
            case GameAccelerators.GAME_MENU -> this.openMenuPage(GameMenu.Page.GAME);
            case GameAccelerators.RESET_ZOOM -> this.resetZoom();
            // The provider-specific action has no handler here.
            case GameAccelerators.BATTLE_NET_ACTION -> {
            }
            default -> {
            }
        }
    }

    /**
     * Runs the play accelerators that act on the game: control groups, stored views, centering and speed changes.
     *
     * @param session     the running session
     * @param id          the accelerator ID
     * @param multiplayer whether the session is a network game
     */
    private void runInGame(@NotNull ClientSession session, int id, boolean multiplayer) {
        GameInterface shown = this.games.findInterface();
        WorldInterface world = this.games.findWorldInterface();

        if (GameAccelerators.isInGroupRange(id, GameAccelerators.GROUP_ADD)) {
            this.pressControlGroupKey(GameAccelerators.getGroupDigit(id, GameAccelerators.GROUP_ADD), false, true, false);

            return;
        }

        if (GameAccelerators.isInGroupRange(id, GameAccelerators.GROUP_ASSIGN)) {
            this.pressControlGroupKey(GameAccelerators.getGroupDigit(id, GameAccelerators.GROUP_ASSIGN), true, false, false);

            return;
        }

        if (GameAccelerators.isInGroupRange(id, GameAccelerators.GROUP_CENTER)) {
            this.pressControlGroupKey(GameAccelerators.getGroupDigit(id, GameAccelerators.GROUP_CENTER), false, false, true);

            return;
        }

        if (id >= GameAccelerators.VIEW_STORE && id < GameAccelerators.VIEW_STORE + GameAccelerators.VIEW_SLOTS) {
            if (shown != null) {
                shown.storeView(id - GameAccelerators.VIEW_STORE);
            }

            return;
        }

        if (id >= GameAccelerators.VIEW_RECALL && id < GameAccelerators.VIEW_RECALL + GameAccelerators.VIEW_SLOTS) {
            if (shown != null) {
                shown.recallView(id - GameAccelerators.VIEW_RECALL);
            }

            return;
        }

        switch (id) {
            case GameAccelerators.CENTER_ON_UNIT -> {
                if (world != null) {
                    world.centerOnActiveUnit();
                }
            }
            // Live speed changes work only outside network games; replay keys press the viewer's Speed Up and Slow Down.
            case GameAccelerators.INCREASE_SPEED -> {
                if (!session.isLive()) {
                    session.increaseReplaySpeed();
                } else if (!multiplayer && session.getGameSpeed() < GameSpeed.FASTEST && world != null) {
                    world.submitGameSpeed(session.getGameSpeed() + 1);
                }
            }
            case GameAccelerators.DECREASE_SPEED -> {
                if (!session.isLive()) {
                    session.decreaseReplaySpeed();
                } else if (!multiplayer && session.getGameSpeed() != SLOWEST_SPEED && world != null) {
                    world.submitGameSpeed(session.getGameSpeed() - 1);
                }
            }
            default -> {
            }
        }
    }

    /**
     * Passes a control group key to the world interface while the console is shown.
     *
     * @param digit   the control group digit
     * @param control whether the group is assigned
     * @param shift   whether the selection is added to the group
     * @param alt     whether the camera centers on the group
     */
    private void pressControlGroupKey(int digit, boolean control, boolean shift, boolean alt) {
        WorldInterface world = this.games.findWorldInterface();

        if (this.games.isConsoleShown() && world != null) {
            CommandInput.Result result = world.handleControlGroupKey(digit, control, shift, alt, this.games.requireSession().getInterfaceTime());

            LOGGER.debug("UI CONTROL GROUP: " + result);
        }
    }
}
