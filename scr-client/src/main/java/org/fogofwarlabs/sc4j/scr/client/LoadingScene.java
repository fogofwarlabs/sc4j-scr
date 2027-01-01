package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.app.ClientScene;
import org.fogofwarlabs.sc4j.engine.app.FrameRenderer;
import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.fogofwarlabs.sc4j.engine.client.display.UiSurface;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.render.GraphicsDevice;
import org.fogofwarlabs.sc4j.engine.client.scene.LoadingService;
import org.fogofwarlabs.sc4j.engine.client.scene.SceneSwitcher;
import org.fogofwarlabs.sc4j.engine.client.ui.UiLayer;
import org.jetbrains.annotations.NotNull;

/**
 * Shows the SC:R client's loading over the scene it interrupts, which it covers on the switcher ({@link SceneSwitcher#cover}).
 * <p>
 * Each pass advances the tasks of the client's loading service, prepares the covered scene again when they finished
 * ({@link ScrClientScene#prepare}) and updates the glue's loading panel. The frame draws the covered scene's loading look (the glue's screen with
 * its loading panel, the panel over the game frame, or the loading bar). The covered scene stays open and takes the window's input and the frame
 * limit; the switcher's switches while the loading runs replace it, and the tasks go on for the scene in its place. Once the loading finished, or
 * when a game is pending, the scene uncovers the covered scene, which runs the rest of the pass.
 */
class LoadingScene extends org.fogofwarlabs.sc4j.engine.app.scene.LoadingScene {
    private final @NotNull ScrClient scrClient;
    private final @NotNull FrameRenderer frameRenderer;

    /**
     * Creates a {@link LoadingScene} instance of an SC:R client.
     *
     * @param scrClient the client, which the covered scene shares
     * @param loading   the loading service that runs the tasks of the covered scene
     */
    LoadingScene(@NotNull ScrClient scrClient, @NotNull LoadingService loading) {
        super(loading);

        this.scrClient     = scrClient;
        this.frameRenderer = this::render;
    }

    /**
     * Finds the renderer of the scene's own render passes, which renders each frame into the window's target before the canvas drawing. The
     * default is none: the client draws a black background and then the scene on the canvas.
     *
     * @return the renderer, or {@code null} if the scene draws only on the canvas
     * @implSpec Renders the loading frame ({@link #renderFrame}).
     */
    @Override
    public @NotNull FrameRenderer findFrameRenderer() {
        return this.frameRenderer;
    }

    /**
     * Returns whether an edit control of the scene has the focus, for example a focused text input of its layer
     * ({@link UiLayer#isTakingText}): while it does, the client enables the window's input method and
     * hands the scene the composition events ({@link InputEvent#isCompositionEvent}). The default is
     * {@code false}: keys reach the scene as plain keys and typed characters.
     *
     * @return {@code true} if the scene takes composed text, {@code false} otherwise
     * @implSpec Returns whether the covered scene takes text.
     */
    @Override
    public boolean isTakingText() {
        return this.requireCovered().isTakingText();
    }

    /**
     * @return the client the covered scene shares
     */
    final @NotNull ScrClient getScrClient() {
        return this.scrClient;
    }

    /**
     * @return the scene of the client the loading scene covers
     * @throws IllegalStateException if the scene covers no scene of the SC:R client
     */
    private @NotNull ScrClientScene requireCovered() {
        if (!(this.findLoadedScene() instanceof ScrClientScene covered)) {
            throw Exceptions.newIllegalStateException("The loading scene covers no scene of the client.");
        }

        return covered;
    }


    /**
     * Updates the scene at the supplied time.
     *
     * @param time the client time in milliseconds
     * @implSpec Begins the SC:R client's pass at the time ({@link ScrClient#beginPass}) and runs the scene's pass ({@link #runPass}).
     */
    @Override
    public void update(long time) {
        this.scrClient.beginPass(time);

        this.runPass(time);
    }

    /**
     * Runs the scene's pass of a frame after the SC:R client began it ({@link ScrClient#beginPass}): advances the loading or runs the rest of the
     * pass in the covered scene.
     *
     * @param time the scene time in milliseconds
     */
    final void runPass(long time) {
        super.update(time);
    }

    /**
     * Advances the tasks of the scene that loads by one frame. Called at each update while a scene loads.
     *
     * @param scene the scene that loads
     * @param time  the client time in milliseconds
     * @return {@code true} if the loading scene goes on showing, {@code false} once it makes way for the scene
     * @implSpec Ends the showing for a pending game ({@link GameRequests#isPending}) and while the window's framebuffer has no size.
     *         Otherwise advances the tasks and updates the glue's loading panel ({@link ScrClient#updateGlue}); input and simulation wait.
     */
    @Override
    protected boolean advanceLoading(@NotNull ClientScene scene, long time) {
        if (this.scrClient.requests.isPending() || !this.scrClient.geometry.hasFramebuffer() || !super.advanceLoading(scene, time)) {
            return false;
        }

        this.scrClient.passClock.markStale();
        this.scrClient.updateGlue(time, true);

        return true;
    }

    /**
     * Makes way for the scene that loaded. Called once {@link #advanceLoading} ended the loading.
     *
     * @param scene the scene that loaded
     * @param time  the client time in milliseconds
     * @implSpec Uncovers the covered scene ({@link SceneSwitcher#uncover}), which closes this scene, and continues the pass in the covered
     *         scene ({@link ScrClientScene#continuePass}) at the client's scene time ({@link SceneClient#getTime}), which a loaded game can change.
     */
    @Override
    protected final void finishLoading(@NotNull ClientScene scene, long time) {
        ScrClientScene covered = this.requireCovered();

        this.requireClient().getScenes().uncover();

        covered.continuePass(this.scrClient.getSceneClient().getTime());
    }

    /**
     * Cancels the tasks of the scene that loads. Called when another scene loads in its place and when the loading scene closes.
     *
     * @implSpec Does nothing: the client's scenes share the tasks of its loading service, which the client cancels as it ends.
     */
    @Override
    protected void cancelLoading() {
    }

    /**
     * Renders the loading frame into the window's target, completed with the status overlay and the cursor.
     *
     * @implSpec Renders the covered scene's loading frame ({@link ScrClientScene#drawLoadingFrame}) with the screenshot due on it
     *         ({@link ClientCommands#captureLoadingFrame}) while the window's framebuffer has a size.
     */
    void renderFrame() {
        if (this.scrClient.geometry.hasFramebuffer()) {
            this.requireCovered().drawLoadingFrame();

            this.scrClient.commands.captureLoadingFrame();
            this.scrClient.frame.complete();
        }
    }

    private void render(@NotNull GraphicsDevice device, @NotNull UiSurface surface) {
        this.renderFrame();
    }

    /**
     * Draws the scene.
     *
     * @param surface the surface
     * @implSpec Draws nothing: the scene renders its whole frame with the SC:R client's own passes before the canvas ({@link #findFrameRenderer}).
     */
    @Override
    public final void draw(@NotNull Canvas surface) {
    }

    /**
     * Handles an input event while the scene is current and no layer over it took the event ({@link SceneSwitcher#handleInput}). A covered scene
     * gets only the events the covering scene hands on. The default returns {@code false}.
     *
     * @param event the event
     * @return {@code true} if the scene used the event, {@code false} otherwise
     * @implSpec Passes every event to the covered scene.
     */
    @Override
    public boolean handleInput(@NotNull InputEvent event) {
        return this.requireCovered().handleInput(event);
    }
}
