package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.engine.client.ui.UiKey;
import org.fogofwarlabs.sc4j.engine.client.ui.definition.ControlDefinition;
import org.fogofwarlabs.sc4j.scr.client.configuration.ClientOptions;
import org.fogofwarlabs.sc4j.scr.client.configuration.InterfaceSettings;
import org.fogofwarlabs.sc4j.scr.client.extension.ScrTextPresenter;
import org.fogofwarlabs.sc4j.scr.client.ui.console.ConsoleView;
import org.fogofwarlabs.sc4j.scr.client.ui.dialog.ListBox;
import org.fogofwarlabs.sc4j.scr.client.ui.dialog.ScrControl;
import org.fogofwarlabs.sc4j.scr.client.ui.dialog.ScrDialog;
import org.fogofwarlabs.sc4j.scr.client.ui.menu.*;
import org.fogofwarlabs.sc4j.scr.client.ui.text.GluText;
import org.fogofwarlabs.sc4j.scr.client.ui.text.ShownTextUtils;
import org.fogofwarlabs.sc4j.scr.client.ui.text.StatText;
import org.fogofwarlabs.sc4j.scr.data.format.casc.GameLocaleUtils;
import org.fogofwarlabs.sc4j.scr.data.resource.dialog.ScrDialogControlUtils;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrNetworkRequester;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.session.LiveGame;
import org.fogofwarlabs.sc4j.scr.game.trigger.ScrTriggerContext;
import org.fogofwarlabs.sc4j.scr.game.trigger.TriggerPlayerResults;
import org.fogofwarlabs.sc4j.scr.render.ui.InterfaceFonts;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.List;

/**
 * Represents the game menu of one state of a loaded game: the menu with its message history, keystroke help and tips pages, and the waiting
 * dialog of a network game. It runs the results of the menu, and draws the open page or the open outcome box of the game and the waiting dialog
 * over the console. Without a menu, before {@link #open} and after {@link #close}, no page opens.
 */
final class GameMenus implements AutoCloseable {
    /**
     * The list control of the message history dialog ({@code chathist.ui.json}).
     */
    private static final int CHAT_HISTORY_LIST = 1;
    private static final int OBJECTIVES_TEXT_CONTROL = 2;
    /**
     * The numbered game-tip text table.
     */
    private static final @NotNull String TIPS_TABLE = "tips_txt.json";
    private static final int ASCII_CHARACTER_LIMIT = 0x80;

    /**
     * Reads the state of the game for the controls of the menu.
     */
    private static final class SessionContext implements GameMenu.Context {
        private final @NotNull ClientSession session;

        /**
         * Creates a {@link SessionContext} instance.
         *
         * @param session the session of the game
         */
        private SessionContext(@NotNull ClientSession session) {
            this.session = session;
        }

        /**
         * @return {@code true} if the game is paused, {@code false} otherwise
         */
        @Override
        public boolean isPaused() {
            return this.session.isGamePaused();
        }

        /**
         * @return {@code true} if the local player's record is a human (type {@code 2}), {@code false} otherwise
         */
        @Override
        public boolean isLocalPlayerHuman() {
            LiveGame live = this.session.getLiveGame();

            return live != null && !live.isLocalObserver();
        }

        /**
         * @return {@code true} if the local player is the first active player of the game, {@code false} otherwise
         */
        @Override
        public boolean isLocalPlayerFirst() {
            LiveGame live = this.session.getLiveGame();

            return live != null && live.isLocalPlayerFirst();
        }

        /**
         * @return {@code true} if the local player is an observer, {@code false} otherwise
         */
        @Override
        public boolean isLocalPlayerObserver() {
            LiveGame live = this.session.getLiveGame();

            return live != null && live.isLocalObserver();
        }

        /**
         * @return {@code true} if the local player's outcome is victory ({@code 3}), {@code false} otherwise
         */
        @Override
        public boolean isLocalPlayerVictorious() {
            LiveGame live = this.session.getLiveGame();

            return live != null && live.getLocalOutcome() == TriggerPlayerResults.VICTORY;
        }

        /**
         * @return {@code true} if the game page permits Save Game, {@code false} otherwise
         */
        @Override
        public boolean isSaveGameShown() {
            return this.session.getSaves().isSaveShown();
        }

        /**
         * @return {@code true} if the game's pause rule lets the local player pause, {@code false} otherwise
         */
        @Override
        public boolean canLocalPlayerPause() {
            LiveGame live = this.session.getLiveGame();

            return live != null && live.canPause(live.getLocalPlayer());
        }
    }

    private final @NotNull ClientSession session;
    private final @NotNull OutcomeDialogs outcomes;
    private final @NotNull GameInterface gameInterface;

    private final @NotNull ScrTextPresenter textPresenter;
    private final @NotNull ClientOptions options;
    private final @NotNull GlueState glueState;
    private final @NotNull GameDialogs dialogs;
    private final @NotNull TriggerSounds triggerSounds;
    private final @NotNull AssetWarnings warnings;
    private final @NotNull GameExit exit;

    private final GameMenu.@NotNull Context menuContext;
    /**
     * The network actions of the local player, which the waiting dialog passes to the plugins of the game.
     */
    private final @NotNull ScrNetworkRequester networkRequester;

    private @Nullable GameMenu menu;
    /**
     * The waiting dialog of a live network game, or {@code null} in another game.
     */
    private @Nullable NetworkWaitDialog waitDialog;
    /**
     * The state of the StarCraft Tips page ({@code tipnum}, {@code tip}), or {@code null} before it opens.
     */
    private @Nullable GameTips tips;
    /**
     * The list of the Keystroke Help page while the page is open, otherwise {@code null}.
     */
    private @Nullable ListBox keystrokeHelpList;

    /**
     * Creates a {@link GameMenus} instance without a menu.
     *
     * @param game          the loaded game
     * @param gameInterface the interface of the game, whose console view draws the pages
     * @param textPresenter how the client shows map texts
     * @param options       the options of the run, which hold the tip number and whether tips open at the start
     * @param glueState     the menus, whose options keep the tip number and the startup choice
     * @param dialogs       opens the options, the save dialog and the load dialog
     * @param triggerSounds the trigger sounds, which stop when a page opens
     * @param warnings      shows the pages and texts that cannot be loaded
     * @param exit          ends the game for Quit Mission and Exit Program
     */
    GameMenus(@NotNull LoadedGame game, @NotNull GameInterface gameInterface, @NotNull ScrTextPresenter textPresenter, @NotNull ClientOptions options,
              @NotNull GlueState glueState, @NotNull GameDialogs dialogs, @NotNull TriggerSounds triggerSounds, @NotNull AssetWarnings warnings,
              @NotNull GameExit exit) {
        this.session       = game.getSession();
        this.outcomes      = game.getOutcomes();
        this.gameInterface = gameInterface;

        this.textPresenter = textPresenter;
        this.options       = options;
        this.glueState     = glueState;
        this.dialogs       = dialogs;
        this.triggerSounds = triggerSounds;
        this.warnings      = warnings;
        this.exit          = exit;

        this.menuContext      = new SessionContext(this.session);
        this.networkRequester = new GameNetworkRequester(this::runNetworkResult, this::dropWaitingPlayers);

        this.menu              = null;
        this.waitDialog        = null;
        this.tips              = null;
        this.keystrokeHelpList = null;
    }

    /**
     * @return {@code true} if a page of the menu is open, {@code false} otherwise
     */
    boolean isOpen() {
        return this.menu != null && this.menu.isOpen();
    }

    /**
     * @return the open popup of the game, the outcome box or else the page of the menu, or {@code null} if none is open or the game has no console view
     */
    @Nullable ScrDialog findPopup() {
        if (this.gameInterface.findConsoleView() == null) {
            return null;
        }

        return this.outcomes.isOpen() ? this.outcomes.findDialog() : this.findPage();
    }

    /**
     * @return the dialog of the open page of the menu, or {@code null} if none is open
     */
    private @Nullable ScrDialog findPage() {
        GameMenu current = this.menu;

        return current == null ? null : current.getDialog();
    }

    /**
     * @return the open waiting dialog, or {@code null} if it is not open
     */
    @Nullable ScrDialog findWaitDialog() {
        NetworkWaitDialog wait = this.waitDialog;

        return wait == null ? null : wait.getOpenDialog();
    }


    /**
     * Creates the menu, and in a live network game the waiting dialog. If one cannot be loaded, a warning is shown and the game has none.
     */
    void open() {
        ConsoleView console = this.gameInterface.findConsoleView();
        boolean network = this.session.isLive() && this.session.isNetworkGame();
        GameMenu.Mode mode = network ? GameMenu.Mode.MULTIPLAYER : this.session.isLive() ? GameMenu.Mode.SINGLE_PLAYER : GameMenu.Mode.REPLAY;

        try {
            this.menu       = new GameMenu(this.session.getResources(), mode, console == null ? key -> "" : console::getControlString);
            this.waitDialog = network ? new NetworkWaitDialog(this.session.getResources()) : null;
        } catch (IOException exception) {
            this.warnings.show("Game menu: " + exception.getMessage());
        }
    }

    /**
     * Handles a key for the popups of the game: F10 opens or closes the menu; Escape takes the page's default "Previous" / "Return to Game"
     * button and Enter its default button; the navigation keys move the list of the page. An open outcome box takes every key
     * ({@link OutcomeDialogs#pressKey}).
     *
     * @param key the key
     * @return {@code true} if the key was consumed, {@code false} otherwise
     */
    boolean handleKey(@NotNull Key key) {
        if (this.outcomes.isOpen()) {
            this.outcomes.pressKey(key);

            return true;
        }

        GameMenu current = this.menu;

        if (current == null) {
            return false;
        }

        if (key == Key.F10) {
            current.toggle();

            if (current.isOpen()) {
                this.triggerSounds.stop();
            }

            return true;
        }

        // The menu accelerators (Alt+M, Alt+H / F11, Ctrl/Alt+X, Ctrl/Alt+Q, Alt+O) are table entries of the GameAcceleratorHandler.
        if (!current.isOpen()) {
            return false;
        }

        if (key == Key.ESCAPE) {
            this.runResult(current.escape());
        } else if (key == Key.ENTER || key == Key.KEYPAD_ENTER) {
            this.runResult(current.enter());
        } else {
            this.pressListKey(key);
        }

        return true;
    }

    /**
     * Presses the button of the open page whose hotkey is a typed character.
     *
     * @param codePoint the typed character
     * @return {@code true} if the open page accepted the character, {@code false} otherwise
     */
    boolean pressCharacter(int codePoint) {
        ConsoleView console = this.gameInterface.findConsoleView();
        GameMenu current = this.menu;

        if (current == null || !current.isOpen() || this.outcomes.isOpen() || console == null || !Character.isBmpCodePoint(codePoint)) {
            return false;
        }

        char key = codePoint < ASCII_CHARACTER_LIMIT ? Character.toLowerCase((char) codePoint) : (char) codePoint;

        this.runResult(current.pressHotkey(key, console::getControlString));

        return true;
    }

    /**
     * Runs a released control of the open popup: of the outcome box, otherwise of the page of the menu.
     *
     * @param control the released control
     */
    void press(int control) {
        GameMenu current = this.menu;

        if (this.outcomes.isOpen()) {
            this.outcomes.press(control);
        } else if (current != null) {
            this.runResult(current.press(control));
        }
    }

    /**
     * Runs a released control of the open waiting dialog: Drop Players drops the waiting players, the other controls go to the game's plugins
     * ({@link NetworkWaitDialog#press}).
     *
     * @param control the released control
     */
    void pressWaitDialog(int control) {
        NetworkWaitDialog wait = this.waitDialog;

        if (wait != null) {
            wait.press(control, this.session.getView().getGamePlugins().getWaitDialogPlugins(), this.networkRequester);
        }
    }

    /**
     * Opens the menu, or closes its open page, as the menu button of the console does.
     */
    void toggle() {
        if (this.menu != null) {
            this.menu.toggle();
        }
    }

    /**
     * Opens a page of the menu and stops the running trigger sounds, unless an outcome box is open.
     *
     * @param page the page
     */
    void openPage(GameMenu.@NotNull Page page) {
        GameMenu current = this.menu;

        if (current == null || this.outcomes.isOpen()) {
            return;
        }

        current.openPage(page);
        this.triggerSounds.stop();
    }

    /**
     * Opens the game page again after a dialog that the menu opened, unless an outcome box is open.
     */
    void reopen() {
        if (this.menu != null && !this.outcomes.isOpen()) {
            this.menu.openPage(GameMenu.Page.GAME);
        }
    }

    /**
     * Closes the open page of the menu.
     */
    void closePage() {
        if (this.menu != null) {
            this.menu.close();
        }
    }

    /**
     * Opens the message history of a live network game, unless an outcome box is open.
     */
    void openChatHistory() {
        ConsoleView console = this.gameInterface.findConsoleView();
        GameMenu current = this.menu;

        if (!this.session.isLive() || !this.session.isNetworkGame() || current == null || console == null || this.outcomes.isOpen()) {
            return;
        }

        current.openPage(GameMenu.Page.CHAT_HISTORY);

        ScrDialog dialog = current.getDialog();
        ControlDefinition control = dialog == null ? null : ScrDialogControlUtils.findControl(dialog.getDefinition(), CHAT_HISTORY_LIST);

        if (control == null) {
            return;
        }

        ListBox list = console.openPopupList(dialog, control);

        this.keystrokeHelpList = null;
        this.gameInterface.getChatHistory().open(list, text -> console.measurePopupText(control, text), console.getPopupListRows(list));
    }

    /**
     * Passes a supported navigation key to the open message history or keystroke help list.
     *
     * @param key the key
     */
    private void pressListKey(@NotNull Key key) {
        ConsoleView console = this.gameInterface.findConsoleView();
        ListBox history = this.gameInterface.getChatHistory().getList();
        ListBox list = history != null ? history : this.keystrokeHelpList;

        if (list == null || console == null) {
            return;
        }

        UiKey move = switch (key) {
            case PAGE_UP, PAGE_DOWN, END, HOME, UP, DOWN -> UiKey.find(key);
            default -> null;
        };

        if (move != null) {
            console.pressPopupListKey(list, move);
        }
    }

    /**
     * Scrolls the open message history by a wheel notch.
     *
     * @param down whether the notch scrolls down
     * @return {@code true} if the message history is open, {@code false} otherwise
     */
    boolean scrollChatHistory(boolean down) {
        ConsoleView console = this.gameInterface.findConsoleView();
        ListBox list = this.gameInterface.getChatHistory().getList();

        if (list == null || console == null) {
            return false;
        }

        console.scrollPopupList(list, true, down);

        return true;
    }

    /**
     * Runs the action of a press in the menu.
     *
     * @param result the result of the press
     */
    private void runResult(GameMenu.@NotNull Result result) {
        switch (result) {
            case QUIT_MISSION -> {
                if (this.session.isNetworkGame() || !this.session.isLive()) {
                    this.outcomes.quitToScore();
                } else {
                    this.exit.endWithoutScore();
                }
            }
            case RESTART_MISSION -> {
                if (this.session.isLive()) {
                    this.session.requestRestartGame();
                }
            }
            case EXIT_PROGRAM -> this.exit.endProgram();
            case OPTIONS -> this.dialogs.openOptions();
            // Pause or resume through the turn buffer; the menu page stays open.
            case PAUSE_GAME -> this.session.requestPause();
            case RESUME_GAME -> this.session.requestResume();
            case KEYSTROKE_HELP -> this.fillKeystrokeHelp();
            case TIPS -> this.showTips(false);
            case NEXT_TIP -> this.stepTip(1);
            case PREVIOUS_TIP -> this.stepTip(-1);
            case SAVE_GAME -> this.dialogs.openSaveGame(true);
            case LOAD_GAME -> this.dialogs.openLoadGame(true);
            case TIPS_AT_STARTUP -> this.storeStartupChoice();
            default -> {
            }
        }
    }

    /**
     * Runs a result of the network requester ({@link ScrNetworkRequester#leaveGame()}) while the network game runs.
     *
     * @param result the result of the menu
     */
    private void runNetworkResult(GameMenu.@NotNull Result result) {
        if (this.waitDialog != null) {
            this.runResult(result);
        }
    }

    /**
     * Presses Drop Players of the waiting dialog ({@link ClientSession#dropWaitingPlayers()}) while the network game runs.
     */
    private void dropWaitingPlayers() {
        if (this.waitDialog != null) {
            this.session.dropWaitingPlayers();
        }
    }

    /**
     * Loads the localized rows of the Keystroke Help page and opens its list.
     */
    private void fillKeystrokeHelp() {
        ConsoleView console = this.gameInterface.findConsoleView();
        ScrDialog dialog = this.findPage();
        ControlDefinition control = dialog == null ? null : ScrDialogControlUtils.findControl(dialog.getDefinition(), KeystrokeHelp.LIST);

        if (control == null || console == null) {
            return;
        }

        GluText table;

        try {
            table = GluText.load(this.session.getResources(), this.session.getLocale(), KeystrokeHelp.TABLE);
        } catch (IOException exception) {
            this.warnings.show("Keystroke help: " + exception.getMessage());

            return;
        }

        // Replace the message-history list so only one list popup remains open.
        this.gameInterface.getChatHistory().close();

        ListBox list = console.openPopupList(dialog, control);

        list.setItems(new KeystrokeHelp(table).getRows());

        this.keystrokeHelpList = list;
    }

    /**
     * Opens the tips page at the start of a single-player game that is no saved game, if the option is on. The console is shown
     * ({@link ClientGames#isConsoleShown}).
     */
    void openStartupTips() {
        GameMenu current = this.menu;

        if (!this.session.isLive() || this.session.isNetworkGame() || this.session.getSaves().isSavedGame() || current == null ||
            !this.options.getInterfaceSettings().isTipsShown()) {
            return;
        }

        current.openPage(GameMenu.Page.TIPS);
        this.showTips(true);
    }

    /**
     * Shows the tip of an opened tips page and its startup check box.
     *
     * @param missionStart whether the page opens at the mission start
     */
    private void showTips(boolean missionStart) {
        GameTips current = this.tips;

        if (current == null) {
            InterfaceSettings settings = this.options.getInterfaceSettings();

            current   = new GameTips(this.session.getReplay().getHeader().getEngine() != 0, settings.getTipNumber(), settings.isTipsShown());
            this.tips = current;
        }

        int number = current.open(missionStart, this.session.getReplay().getHeader().getCampaignMission());
        ScrDialog dialog = this.findPage();
        ScrControl box = dialog == null ? null : dialog.findControl(GameMenu.TIPS_AT_STARTUP_BOX);

        if (box != null) {
            box.setChecked(current.isShowAtStartup());
        }

        this.setTipText(number);
    }

    /**
     * Shows the next or the previous tip.
     *
     * @param delta the tip step, positive for the next tip and negative for the previous one
     */
    private void stepTip(int delta) {
        if (this.tips != null) {
            this.setTipText(this.tips.step(delta));
        }
    }

    /**
     * Shows a tip in a fitting font and stores its number and the startup choice.
     *
     * @param number the tip number
     */
    private void setTipText(int number) {
        ConsoleView console = this.gameInterface.findConsoleView();
        ScrDialog dialog = this.findPage();
        ControlDefinition control = dialog == null ? null : ScrDialogControlUtils.findControl(dialog.getDefinition(), GameMenu.TIP_TEXT);

        if (control == null || console == null) {
            return;
        }

        String text;

        try {
            text = GluText.load(this.session.getResources(), this.session.getLocale(), TIPS_TABLE).getByNumber(number);
        } catch (IOException exception) {
            this.warnings.show("Tips: " + exception.getMessage());

            text = "";
        }

        ScrControl tip = dialog.requireControl(control);

        tip.setReplacedText(text);
        tip.setFontSlot(console.isPopupTextFitting(control, text, InterfaceFonts.BIG) ? InterfaceFonts.BIG : InterfaceFonts.NORMAL);

        this.storeTips();
    }

    /**
     * Stores the choice of the startup check box of the tips page.
     */
    private void storeStartupChoice() {
        ScrDialog dialog = this.findPage();
        ScrControl box = dialog == null ? null : dialog.findControl(GameMenu.TIPS_AT_STARTUP_BOX);

        if (dialog != null && this.tips != null) {
            this.tips.setShowAtStartup(box != null && box.isChecked());
            this.storeTips();
        }
    }

    /**
     * Stores the number of the shown tip and the startup choice in the options.
     */
    private void storeTips() {
        if (this.tips != null) {
            this.glueState.storeTips(this.tips.getNumber(), this.tips.isShowAtStartup());
        }
    }

    /**
     * Updates the open page and the waiting dialog from the game and draws the open popup and the waiting dialog. The lists of pages that closed
     * close here.
     *
     * @throws IOException if a popup image cannot be loaded
     */
    void draw() throws IOException {
        ConsoleView console = this.gameInterface.findConsoleView();

        if (console == null) {
            return;
        }

        GameMenu current = this.menu;

        if (current != null) {
            current.refresh(this.menuContext, console::getControlString);
        }

        this.updateLists(console, current == null ? null : current.getPage());

        if (!this.outcomes.isOpen() && current != null && current.getPage() == GameMenu.Page.OBJECTIVES && current.getDialog() != null) {
            this.updateObjectives(current.getDialog());
        }

        ScrDialog popup = this.findPopup();

        if (popup != null) {
            console.drawPopup(popup);
        }

        NetworkWaitDialog wait = this.waitDialog;

        if (wait != null) {
            this.updateWaitDialog(wait);

            if (wait.getOpenDialog() != null) {
                console.drawPopup(wait.getOpenDialog());
            }
        }
    }

    /**
     * Updates the message history and closes the message history and the keystroke help list whose pages are not open.
     *
     * @param console the console view of the game
     * @param page    the open page of the menu, or {@code null} if none is open
     */
    private void updateLists(@NotNull ConsoleView console, GameMenu.@Nullable Page page) {
        ChatHistory history = this.gameInterface.getChatHistory();

        if (history.getList() != null && page != GameMenu.Page.CHAT_HISTORY) {
            history.close();
            console.closePopupList();
        }

        history.update();

        if (this.keystrokeHelpList != null && page != GameMenu.Page.KEYSTROKE_HELP) {
            this.keystrokeHelpList = null;
            console.closePopupList();
        }
    }

    /**
     * Shows the mission objectives of the local player, a string of the map, in the Mission Objectives page.
     *
     * @param dialog the dialog of the page
     */
    private void updateObjectives(@NotNull ScrDialog dialog) {
        ScrControl objectives = dialog.findControl(OBJECTIVES_TEXT_CONTROL);

        if (objectives == null) {
            return;
        }

        String text = ShownTextUtils.presentMapText(this.textPresenter, this.session.getMapString(this.getMissionObjectivesStringIndex()),
                                                    GameLocaleUtils.toLocale(this.session.getLocale()));

        objectives.setReplacedText(StatText.stripColors(text));
    }

    /**
     * Returns the map string of the mission objectives of the local player of the session ({@link ScrTriggerContext#getSessionPlayer()}).
     *
     * @return the one-based map string index, {@code 0} without triggers, without objectives and for an observer
     */
    private int getMissionObjectivesStringIndex() {
        ScrTriggerContext triggers = this.session.getView().getTriggerContext();

        if (triggers == null) {
            return 0;
        }

        int player = triggers.getSessionPlayer();

        return player >= 0 && player < PlayerTable.PLAYABLE_PLAYER_SLOTS ? triggers.getMissionObjectivesStringIndex(player) : 0;
    }

    /**
     * Opens, updates or closes the waiting dialog for the players whose turns the game waits for.
     *
     * @param wait the waiting dialog
     */
    private void updateWaitDialog(@NotNull NetworkWaitDialog wait) {
        List<String> players = NetworkWaitDialog.describePlayers(this.session.getNetworkWaitingPlayers(),
                                                                 this.session.getView().getGamePlugins().getWaitDialogPlugins(),
                                                                 GameLocaleUtils.toLocale(this.session.getLocale()));

        this.session.publishNetworkWaitCountdown();
        wait.update(this.session.getNetworkWaitCountdown(), this.session.canDropNetworkWaitingPlayers(), players);
    }

    /**
     * Closes the open page and its list, and ends the menu: no page and no waiting dialog opens afterwards.
     */
    @Override
    public void close() {
        ConsoleView console = this.gameInterface.findConsoleView();

        this.closePage();

        if (this.keystrokeHelpList != null && console != null) {
            console.closePopupList();
        }

        this.menu              = null;
        this.waitDialog        = null;
        this.keystrokeHelpList = null;
    }
}
