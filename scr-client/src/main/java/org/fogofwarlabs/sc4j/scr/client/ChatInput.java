package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.fogofwarlabs.sc4j.engine.client.console.ConsoleCommandRegistry;
import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.engine.client.input.KeyModifier;
import org.fogofwarlabs.sc4j.engine.client.ui.model.TextClipboard;
import org.fogofwarlabs.sc4j.engine.client.ui.model.TextEditOperation;
import org.fogofwarlabs.sc4j.engine.client.ui.model.WindowClipboard;
import org.fogofwarlabs.sc4j.scr.client.glue.campaign.CampaignEpisodes;
import org.fogofwarlabs.sc4j.scr.client.ui.dialog.EditText;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrInputPlugin;
import org.fogofwarlabs.sc4j.scr.game.session.LiveGame;
import org.fogofwarlabs.sc4j.scr.game.state.GameCheats;
import org.jetbrains.annotations.NotNull;

/**
 * Opens and edits the typed line ({@link ChatPrompt}) with the keys of the game and submits it: a command runs in the client, other text goes to
 * the live game.
 */
final class ChatInput {
    private static final @NotNull Logger LOGGER = Logger.of(ChatInput.class);

    private final @NotNull SceneClient client;
    private final @NotNull ClientGames games;
    private final @NotNull ChatPrompt prompt;
    private final @NotNull LocalInput localInput;

    private final @NotNull ClientCommands commands;
    private final @NotNull ClientSound sound;
    private final @NotNull GameExit exit;

    /**
     * The system clipboard of the client window.
     */
    private final @NotNull TextClipboard clipboard;

    /**
     * Creates a {@link ChatInput} instance.
     *
     * @param client     the engine client, whose time the line's edits carry
     * @param games      the client's loaded game, which receives the submitted text
     * @param prompt     the typed line
     * @param localInput the input state of the running game, which the game's plugins read and write at a submitted line
     * @param commands   the commands of the client
     * @param sound      the sound of the client, whose music the music-only cheat switches
     * @param exit       ends the game for a typed campaign mission
     */
    ChatInput(@NotNull SceneClient client, @NotNull ClientGames games, @NotNull ChatPrompt prompt, @NotNull LocalInput localInput,
              @NotNull ClientCommands commands, @NotNull ClientSound sound, @NotNull GameExit exit) {
        this.client     = client;
        this.games      = games;
        this.prompt     = prompt;
        this.localInput = localInput;

        this.commands = commands;
        this.sound    = sound;
        this.exit     = exit;

        this.clipboard = new WindowClipboard(() -> client.getDisplay().getWindow());
    }


    /**
     * Applies an edit operation (select all, cut, copy, paste, undo, redo) to the open line.
     *
     * @param key       the key
     * @param modifiers the modifier mask ({@link KeyModifier#getMask()} bits)
     * @return {@code true} if the line is open and the key is an edit operation, {@code false} otherwise
     */
    boolean applyOperation(@NotNull Key key, int modifiers) {
        TextEditOperation operation = TextEditOperation.ofKey(key, modifiers);

        if (!this.prompt.isOpen() || operation == null) {
            return false;
        }

        this.prompt.apply(operation, this.clipboard, this.client.getTime());

        return true;
    }

    /**
     * Applies the repeat of a held key to the open line.
     *
     * @param key       the key
     * @param modifiers the modifier mask ({@link KeyModifier#getMask()} bits)
     * @return {@code true} if the line is open, {@code false} otherwise
     */
    boolean repeatKey(@NotNull Key key, int modifiers) {
        if (!this.prompt.isOpen()) {
            return false;
        }

        this.prompt.pressKey(key, modifiers, this.client.getTime());

        return true;
    }

    /**
     * Opens, edits, submits or closes the line according to the current session and modifier keys; the line does not open while the game's
     * plugins hide the text box ({@link ClientGames#isTextBoxHidden}).
     * <p>
     * Enter follows the chat mode ({@link ChatPrompt#getMode()}): while it is {@link ChatPrompt#MODE_CLOSED}, Enter chooses the mode and shows
     * the line, which keeps the text of an open line; any other mode submits and closes the line. A client command runs in every mode.
     *
     * @param key       the key
     * @param modifiers the modifier mask ({@link KeyModifier#getMask()} bits)
     * @return {@code true} if the line accepted the key, {@code false} otherwise
     */
    boolean pressKey(@NotNull Key key, int modifiers) {
        boolean enter = key == Key.ENTER || key == Key.KEYPAD_ENTER;
        int mode = this.prompt.getMode();
        EditText line = this.prompt.getText();

        if (line == null) {
            // Both Enter keys open the typed line, unless the text box is hidden.
            if (!enter || this.games.isTextBoxHidden()) {
                return false;
            }

            if (mode == ChatPrompt.MODE_CLOSED) {
                ClientSession session = this.games.findSession();

                this.prompt.open("", this.chooseMode(modifiers), session != null && session.isLive());
                this.showLabel();
            } else {
                this.prompt.close();
            }

            return true;
        }

        if (enter && mode == ChatPrompt.MODE_CLOSED && !ConsoleCommandRegistry.isCommand(line.getText())) {
            this.prompt.setMode(this.chooseMode(modifiers));
            this.showLabel();
        } else if (enter) {
            this.submitLine(this.prompt.take(), mode);
        } else if (key == Key.ESCAPE) {
            this.prompt.close();
        } else {
            this.prompt.pressKey(key, modifiers, this.client.getTime());
        }

        return true;
    }

    /**
     * Types a character into the open line.
     *
     * @param codePoint the Unicode code point
     * @return {@code true} if the line is open, {@code false} otherwise
     */
    boolean typeCharacter(int codePoint) {
        if (!this.prompt.isOpen()) {
            return false;
        }

        this.prompt.type(codePoint, this.client.getTime());

        return true;
    }

    /**
     * Chooses the chat mode the line is shown in: a network game's by its recipient and the modifier keys ({@link ChatPrompt#chooseMode}).
     *
     * @param modifiers the modifier mask ({@link KeyModifier#getMask()} bits)
     * @return the chat mode
     */
    private int chooseMode(int modifiers) {
        ClientSession session = this.games.findSession();

        if (session != null && !session.isLive()) {
            return ChatPrompt.MODE_OBSERVERS;
        }

        if (session != null && session.isNetworkGame()) {
            return ChatPrompt.chooseMode(true, session.isLocalObserver(), modifiers, session.areAlliancesAllowed(), session.getChat().getRecipient());
        }

        return ChatPrompt.MODE_SINGLE_PLAYER;
    }

    /**
     * Shows the label of the line's chat mode in the interface of the loaded game.
     */
    private void showLabel() {
        GameInterface shown = this.games.findInterface();

        if (shown != null) {
            shown.showChatLabel(this.prompt.getMode());
        }
    }

    /**
     * Runs client commands locally and submits live-game text to the session; dropped lines perform no action.
     *
     * @param line the submitted line
     * @param mode the chat mode at the submission
     */
    private void submitLine(@NotNull String line, int mode) {
        ClientSession session = this.games.findSession();

        switch (ChatPrompt.route(line, session != null && session.isLive())) {
            case COMMAND -> this.commands.runTyped(line);
            case GAME_TEXT -> this.submitGameText(this.games.requireSession(), line, mode);
            case DROPPED -> {
            }
        }
    }

    /**
     * Submits live-game text and sends discarded network text through chat, unless one of the game's plugins consumes the line
     * ({@link ScrInputPlugin#onChatInput}). Discarded single-player text may choose a campaign mission while {@link GameCheats#OPHELIA} is set;
     * the music-only cheat switches the music ({@link ClientSound#switchRadioFreeZerg}).
     *
     * @param session the active session
     * @param line    the submitted text
     * @param mode    the chat mode at the submission
     */
    private void submitGameText(@NotNull ClientSession session, @NotNull String line, int mode) {
        boolean consumed = false;

        this.localInput.supplyLocalInterface();

        for (ScrInputPlugin plugin : session.getView().getGamePlugins().getInputPlugins()) {
            if (plugin.onChatInput(line)) {
                consumed = true;
                break;
            }
        }

        this.localInput.applyWrites();

        if (consumed) {
            return;
        }

        int result = session.submitChat(line);

        if (result == LiveGame.TEXT_DISCARDED && session.isNetworkGame()) {
            session.getChat().send(line, mode);
        } else if (result == LiveGame.TEXT_DISCARDED && (session.getView().getCheatFlags() & GameCheats.OPHELIA) != 0) {
            CampaignEpisodes.Entry mission = CampaignEpisodes.findTypedMission(line);

            if (mission != null) {
                this.exit.endWithoutScore(mission);
            }
        } else if (result == LiveGame.TEXT_CHEAT_UNCHANGED) {
            this.sound.switchRadioFreeZerg();
        }

        LOGGER.debug("CHAT: \"" + line + "\" -> " + result);
    }
}
