package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.fogofwarlabs.sc4j.engine.client.game.GameScreen;
import org.fogofwarlabs.sc4j.engine.client.ui.UiLayer;
import org.fogofwarlabs.sc4j.scr.client.ui.console.ConsoleDialog;
import org.fogofwarlabs.sc4j.scr.client.ui.console.ConsoleLayout;
import org.fogofwarlabs.sc4j.scr.client.ui.console.ConsoleView;
import org.fogofwarlabs.sc4j.scr.client.ui.dialog.ScrDialog;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * Keeps the open dialogs of the loaded game on the dialog stack of the client: the dialogs of the console, the pages of the game menu, the waiting
 * dialog and the popups of the menus over the game.
 */
final class GameDialogLayers {
    /**
     * The asset warning prefix of a failed dialog update.
     */
    static final @NotNull String WARNING_PREFIX = "Dialogs: ";

    private final @NotNull SceneClient client;
    private final @NotNull ClientGames games;
    private final @NotNull ClientContextSource contexts;
    private final @NotNull AssetWarnings warnings;

    private final @NotNull ChatPrompt chatPrompt;
    private final @NotNull GlueState glueState;
    private final @NotNull InterfaceCapture capture;

    /**
     * The dialogs on the stack, bottom first.
     */
    private final @NotNull List<@NotNull ScrDialog> layers;
    /**
     * The console dialog of each dialog among {@link #layers} that belongs to the console.
     */
    private final @NotNull Map<@NotNull ScrDialog, @NotNull ConsoleDialog> consoleDialogs;

    /**
     * Creates a {@link GameDialogLayers} instance without dialogs.
     *
     * @param client     the engine client, whose scene holds the game screen
     * @param games      the client's loaded game
     * @param contexts   the client resources, on whose stack the dialogs open
     * @param warnings   shows a dialog that cannot be loaded
     * @param chatPrompt the typed line, which the text box dialog shows
     * @param glueState  the menus, whose popups open over the game
     * @param capture    the running drag, which a modal dialog cancels
     */
    GameDialogLayers(@NotNull SceneClient client, @NotNull ClientGames games, @NotNull ClientContextSource contexts, @NotNull AssetWarnings warnings,
                     @NotNull ChatPrompt chatPrompt, @NotNull GlueState glueState, @NotNull InterfaceCapture capture) {
        this.client   = client;
        this.games    = games;
        this.contexts = contexts;
        this.warnings = warnings;

        this.chatPrompt = chatPrompt;
        this.glueState  = glueState;
        this.capture    = capture;

        this.layers         = new ArrayList<>();
        this.consoleDialogs = new IdentityHashMap<>();
    }

    /**
     * @return the layout of the console while it takes input: it is shown, laid out and has the interface of the game, {@code null} otherwise
     */
    @Nullable ConsoleLayout findConsoleLayout() {
        ConsoleView console = this.games.findConsoleView();

        if (console == null || this.games.findWorldInterface() == null || !this.games.isConsoleShown()) {
            return null;
        }

        return console.getLayout();
    }

    /**
     * @return {@code true} if a modal dialog is open on the stack of the client, {@code false} otherwise
     */
    boolean hasModal() {
        ClientContext context = this.contexts.find();

        return context != null && context.getLayers().hasModal();
    }

    /**
     * Finds the console dialog of an open dialog.
     *
     * @param dialog the dialog
     * @return the console dialog, or {@code null} for a dialog that does not belong to the console
     */
    @Nullable ConsoleDialog findConsoleDialog(@NotNull ScrDialog dialog) {
        return this.consoleDialogs.get(dialog);
    }


    /**
     * Updates the stack with the dialogs that are open now, if the console takes input ({@link #findConsoleLayout}). A modal dialog cancels the
     * running drag and the press of the game screen's HUD.
     */
    void update() {
        ConsoleLayout layout = this.findConsoleLayout();

        if (layout == null) {
            return;
        }

        try {
            this.synchronize(layout);
        } catch (IOException exception) {
            this.warnings.show(WARNING_PREFIX + exception.getMessage());
        }
    }

    /**
     * Removes the dialogs from the stack.
     */
    void close() {
        ClientContext context = this.contexts.find();

        if (context != null) {
            for (ScrDialog layer : this.layers) {
                context.closeDialog(layer);
            }
        }

        this.layers.clear();
        this.consoleDialogs.clear();
    }

    /**
     * Refreshes the in-game dialogs on the client's dialog stack in drawing order, placing open game and glue popups above the console dialogs:
     * the dialogs no longer open are closed, the open ones move to the top in order and keep their press and hover; a modal dialog on the stack
     * cancels the running drag and the press of the game screen's HUD ({@link UiLayer#cancelPress}). Nothing changes without the client's
     * context.
     *
     * @param layout the console's layout
     * @throws IOException if a dialog asset cannot be loaded
     */
    private void synchronize(@NotNull ConsoleLayout layout) throws IOException {
        ClientContext context = this.contexts.find();

        if (context == null) {
            return;
        }

        List<ScrDialog> previous = List.copyOf(this.layers);

        this.layers.clear();
        this.consoleDialogs.clear();

        this.collect(layout);

        context.placeConsoleDialogs(layout);

        for (ScrDialog layer : previous) {
            if (!this.layers.contains(layer)) {
                context.closeDialog(layer);
            }
        }

        for (ScrDialog layer : this.layers) {
            context.openDialog(layer);
        }

        // A modal dialog over the game (a popup, the network wait dialog, a glue popup) ends the running drag and the press a part of the HUD
        // holds before it takes the release; a button still held does not resume them.
        if (context.getLayers().hasModal()) {
            this.capture.cancel();

            GameScreen screen = GameScene.findScreen(this.client);

            if (screen != null) {
                screen.getHud().cancelPress();
            }
        }
    }

    /**
     * Lists the open in-game dialogs, bottom first: the shown console dialogs, the shown text box, the replay vision, alliance and Messaging
     * dialogs, the game popup, the network wait dialog and the glue's popups over the game.
     *
     * @param layout the console's layout
     * @throws IOException if a dialog asset cannot be loaded
     */
    private void collect(@NotNull ConsoleLayout layout) throws IOException {
        ConsoleView console = this.games.requireConsoleView();

        // A dialog the console placement hides and a replay's hidden pane are not in the list (ConsoleView.isConsoleDialogShown).
        for (ConsoleDialog dialog : layout.getDialogs()) {
            if (console.isConsoleDialogShown(dialog.getLayout())) {
                this.addConsoleDialog(dialog);
            }
        }

        ConsoleDialog textBox = console.getTextBoxLayer(this.chatPrompt.isOpen());

        if (textBox != null && console.isConsoleDialogShown(textBox.getLayout())) {
            this.addConsoleDialog(textBox);
        }

        ScrDialog vision = console.getVisionLayer();

        if (vision != null) {
            this.layers.add(vision);
        }

        ScrDialog alliance = console.getAllianceLayer();

        if (alliance != null) {
            this.layers.add(alliance);
        }

        ScrDialog messaging = console.getMessagingLayer();

        if (messaging != null) {
            this.layers.add(messaging);
        }

        GameMenus menus = this.games.findMenus();
        ScrDialog popup = menus == null ? null : menus.findPopup();

        if (popup != null) {
            this.layers.add(console.getPopupLayer(popup));
        }

        // The waiting-for-players modal layer appears above the console.
        ScrDialog waiting = menus == null ? null : menus.findWaitDialog();

        if (waiting != null) {
            this.layers.add(console.getPopupLayer(waiting));
        }

        // The glue's popups over the game (the options popup and its confirmations), modal dialogs on top.
        this.layers.addAll(this.glueState.getPopupLayersOverGame());
    }

    private void addConsoleDialog(@NotNull ConsoleDialog dialog) {
        this.layers.add(dialog.getDialog());
        this.consoleDialogs.put(dialog.getDialog(), dialog);
    }
}
