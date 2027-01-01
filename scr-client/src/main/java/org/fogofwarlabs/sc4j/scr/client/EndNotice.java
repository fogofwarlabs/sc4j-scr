package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.scr.client.ui.input.WorldInterface;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Shows the fatal notice of a game that cannot continue: an EUD failure, or a network game whose simulation stopped. The game returns to the menus
 * once the player closed the notice ({@link #takeClosed}).
 */
final class EndNotice {
    /**
     * The notice text key of an EUD failure in a region that the game supports in part.
     */
    private static final @NotNull String EUD_UNSUPPORTED_TEXT = "strERROR_NOT_SUPPORTED_EUD_MAP";
    /**
     * The notice text key of an EUD failure in a region that the game does not support at all.
     */
    private static final @NotNull String EUD_UNSUPPORTED_AT_ALL_TEXT = "strERROR_NOT_SUPPORTED_AT_ALL_EUD_MAP";
    /**
     * The format of the failure value under the notice text.
     */
    private static final @NotNull String EUD_ERROR_FORMAT = "EUD ERROR: 0x%08X";

    private final @NotNull ClientGames games;
    private final @NotNull ClientContextSource contexts;
    private final @NotNull GlueState glueState;

    private boolean shown;

    /**
     * Creates an {@link EndNotice} instance without a notice.
     *
     * @param games     the client's loaded game, whose open menu page closes under the notice
     * @param contexts  the client resources, which give the fonts of the notice
     * @param glueState the menus, which show the notice over the game
     */
    EndNotice(@NotNull ClientGames games, @NotNull ClientContextSource contexts, @NotNull GlueState glueState) {
        this.games     = games;
        this.contexts  = contexts;
        this.glueState = glueState;

        this.shown = false;
    }

    /**
     * @return {@code true} if a notice was shown whose game has not returned to the menus yet, {@code false} otherwise
     */
    boolean isShown() {
        return this.shown;
    }


    /**
     * Cancels the placement and targeting, closes the page of the game menu and shows the notice of an EUD failure with its code.
     *
     * @param unsupportedAtAll whether the failed region carries the unsupported-region flag
     * @param code             the failure value displayed by the notice
     */
    void showEudFailure(boolean unsupportedAtAll, int code) {
        WorldInterface world = this.games.findWorldInterface();

        if (world != null) {
            world.cancelMode();
        }

        this.games.closeMenuPage();

        this.show(unsupportedAtAll ? EUD_UNSUPPORTED_AT_ALL_TEXT : EUD_UNSUPPORTED_TEXT, String.format(EUD_ERROR_FORMAT, code));
    }

    /**
     * Shows why the simulation of a network game stopped.
     *
     * @param message the reason
     */
    void showStop(@NotNull String message) {
        this.show(message, null);
    }

    /**
     * Consumes a notice that the player closed.
     *
     * @return {@code true} if a shown notice is closed and its game ends, {@code false} otherwise
     */
    boolean takeClosed() {
        if (!this.shown || this.glueState.isPopupOpen()) {
            return false;
        }

        this.shown = false;

        return true;
    }

    private void show(@NotNull String text, @Nullable String detail) {
        ClientContext context = this.contexts.find();

        this.shown = true;

        if (context != null && this.glueState.openOverGame()) {
            this.glueState.showFatal(text, detail, context.getGameFonts());
        }
    }
}
