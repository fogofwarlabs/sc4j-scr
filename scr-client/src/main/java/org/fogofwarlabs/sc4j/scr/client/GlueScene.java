package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.scr.client.glue.GlueScreen;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Shows a screen of the SC:R client's glue: the scene enters the screen into the glue when it opens and leaves it when it closes; while the
 * scene is current, its pass updates the glue and its frame draws it, and the glue takes the window's input until it asks for a game.
 */
final class GlueScene extends ScrClientScene {
    private final @NotNull GlueState glue;
    private final @NotNull GlueScreen screen;

    /**
     * Creates a {@link GlueScene} instance of an SC:R client.
     *
     * @param scrClient the client, which the scenes share
     * @param glue      the client's glue
     * @param screen    the screen the scene shows
     */
    GlueScene(@NotNull ScrClient scrClient, @NotNull GlueState glue, @NotNull GlueScreen screen) {
        super(scrClient);

        this.glue   = glue;
        this.screen = screen;
    }

    /**
     * @return the client state that takes the window's input while the scene is current
     * @implSpec The glue while it shows its menus, else the client state over the game the glue requested ({@link ClientInput#getGameInputState}).
     */
    @Override
    @NotNull ClientState getInputState() {
        return this.isShowingMenus() ? this.glue : this.getScrClient().input.getGameInputState();
    }

    /**
     * @return {@code true} if the scene shows the glue's menus and they take the window's input, {@code false} otherwise
     * @implSpec Whether no game runs or is pending.
     */
    @Override
    boolean isShowingMenus() {
        ScrClient scrClient = this.getScrClient();

        return !scrClient.games.isLoaded() && !scrClient.requests.isPending();
    }


    /**
     * Enters what the scene shows once the scene is open, after the SC:R client is open.
     *
     * @throws IOException if the screen's dialog, palette or assets cannot be read
     * @implSpec Enters the screen as the glue's current screen ({@link GlueState#enterScreen}).
     */
    @Override
    void enter() throws IOException {
        this.glue.enterScreen(this.screen);
    }

    /**
     * Runs the scene's pass of a frame after the SC:R client began it ({@link ScrClient#beginPass}): its steps of the client, the glue it shows and
     * whether the engine client draws the frame. A scene that makes another scene current runs the rest of the pass in it
     * ({@link #handOver}).
     *
     * @param time the scene time in milliseconds
     * @implSpec A game the glue requested that started at the start of the pass makes the glue enter the game ({@link GlueState#enterGame}),
     *         which shows the game scene, and the game scene runs the pass. Otherwise shows the loading scene while the client's loading runs,
     *         or runs the client's steps without a game ({@link ScrClient#updateClient}) and updates the glue ({@link ScrClient#updateGlue}).
     */
    @Override
    void runPass(long time) {
        ScrClient scrClient = this.getScrClient();

        if (scrClient.games.isLoaded()) {
            this.glue.enterGame();

            if (this.handOver(time)) {
                return;
            }
        }

        if (this.prepareLoading()) {
            this.showLoading(time);

            return;
        }

        if (scrClient.updateClient(time)) {
            scrClient.updateGlue(time, false);
        }
    }

    /**
     * Draws the frame of what the scene shows into the window's target, without the status overlay and the cursor.
     *
     * @implSpec Draws the glue's current screen and its popups ({@link ClientFrame#drawMenus}).
     */
    @Override
    void drawFrame() {
        this.getScrClient().frame.drawMenus();
    }

    /**
     * Draws the loading frame of what the scene shows into the window's target while the loading scene covers it, without the status overlay
     * and the cursor.
     *
     * @implSpec Draws the glue's current screen with its loading panel ({@link ClientFrame#drawMenus}).
     */
    @Override
    void drawLoadingFrame() {
        this.getScrClient().frame.drawMenus();
    }

    /**
     * Leaves what the scene shows as the scene closes, before the last scene ends the SC:R client.
     *
     * @implSpec Leaves the screen ({@link GlueState#leaveScreen}).
     */
    @Override
    void leave() {
        this.glue.leaveScreen(this.screen);
    }
}
