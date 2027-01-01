package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.scr.client.debug.CameraCommands;
import org.fogofwarlabs.sc4j.scr.client.debug.ConsoleCommands;
import org.fogofwarlabs.sc4j.scr.client.debug.PreviewCommands;
import org.fogofwarlabs.sc4j.scr.client.debug.ReplayCommands;
import org.fogofwarlabs.sc4j.scr.client.ui.console.ConsoleModel;
import org.fogofwarlabs.sc4j.scr.client.world.ClientCamera;
import org.fogofwarlabs.sc4j.scr.client.world.GameViewport;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrCameraInput;
import org.fogofwarlabs.sc4j.scr.game.presentation.ImageScriptPreview;
import org.jetbrains.annotations.NotNull;

/**
 * Connects the client's camera, replay, console and preview commands ({@code /zoom}, {@code /pan}, {@code /replay}, {@code /console},
 * {@code /preview}) to the running client.
 */
final class ClientCommandTarget implements CameraCommands.Target, ReplayCommands.Target, ConsoleCommands.Target, PreviewCommands.Target {
    /**
     * The percent that a zoom ratio of {@code 1} stands for.
     */
    private static final float PERCENT = 100f;
    /**
     * The factor that takes the middle of a length.
     */
    private static final float HALF = 0.5f;

    private final @NotNull ClientGames games;
    private final @NotNull GameViewport viewport;
    private final @NotNull ReplayPlayback playback;
    private final @NotNull UnitInspection inspection;
    private final @NotNull MouseCamera mouseCamera;

    private final @NotNull GameRequests requests;
    private final @NotNull ReplaySeek seek;

    /**
     * Creates a {@link ClientCommandTarget} instance.
     *
     * @param games       the client's loaded game
     * @param viewport    the screen geometry of the game
     * @param playback    the playback, which a started preview pauses
     * @param inspection  the developer inspection of the clicked map placement
     * @param mouseCamera the wheel zoom and the drag panning
     * @param requests    opens the file dialog that chooses a replay to load
     * @param seek        restarts the session from its first frame
     */
    ClientCommandTarget(@NotNull ClientGames games, @NotNull GameViewport viewport, @NotNull ReplayPlayback playback,
                        @NotNull UnitInspection inspection, @NotNull MouseCamera mouseCamera,
                        @NotNull GameRequests requests, @NotNull ReplaySeek seek) {
        this.games       = games;
        this.viewport    = viewport;
        this.playback    = playback;
        this.inspection  = inspection;
        this.mouseCamera = mouseCamera;

        this.requests = requests;
        this.seek     = seek;
    }

    /**
     * @return {@code true} if a live game runs, where the viewer commands are refused, {@code false} otherwise
     */
    @Override
    public boolean isLiveGame() {
        return this.games.isLoaded() && this.games.requireSession().isLive();
    }

    /**
     * @return {@code true} if the mouse wheel zooms the game view, {@code false} otherwise
     */
    @Override
    public boolean isWheelZoom() {
        return this.mouseCamera.isWheelZoom();
    }

    /**
     * Sets whether mouse wheel input zooms the game view.
     *
     * @param enabled whether the mouse wheel zooms the game view
     */
    @Override
    public void setWheelZoom(boolean enabled) {
        this.mouseCamera.setWheelZoom(enabled);
    }

    /**
     * @return {@code true} if a middle or right drag pans the camera, {@code false} otherwise
     */
    @Override
    public boolean isDragPan() {
        return this.mouseCamera.isDragPan();
    }

    /**
     * Sets whether middle or right dragging pans the camera.
     *
     * @param enabled whether a middle or right drag pans the camera
     */
    @Override
    public void setDragPan(boolean enabled) {
        this.mouseCamera.setDragPan(enabled);
    }

    /**
     * @return {@code true} if a game view is shown for zooming, {@code false} otherwise
     */
    @Override
    public boolean hasGameView() {
        return this.games.isLoaded();
    }

    /**
     * @return {@code true} if the running game's plugins block the client's zoom ({@link ClientGames#isCameraInputBlocked}), {@code false} otherwise
     */
    @Override
    public boolean isZoomLocked() {
        return this.games.isCameraInputBlocked(ScrCameraInput.ZOOM);
    }

    /**
     * @return the game view's zoom in percent of the native scale; during an animated zoom, the zoom it approaches
     */
    @Override
    public int getZoomPercent() {
        ClientCamera camera = this.games.requireSession().getCamera();

        return Math.round(camera.getTargetZoom() / camera.getNativeZoom() * PERCENT);
    }

    /**
     * Sets the game view's zoom about its center; the camera keeps the zoom within its limits.
     * <p>
     * The zoom animates like the wheel zoom ({@link ClientCamera#approachZoom}) and stops a plugin's eased zoom ({@link ClientCamera#zoomTo}).
     *
     * @param percent the zoom in percent of the native scale
     */
    @Override
    public void setZoomPercent(int percent) {
        ClientCamera camera = this.games.requireSession().getCamera();
        float zoom = camera.getNativeZoom() * percent / PERCENT;

        camera.approachZoom(zoom, (this.viewport.getGameLeft() + this.viewport.getGameRight()) * HALF, this.viewport.getWindowHeight() * HALF);
    }

    /**
     * @return the player whose recorded selection the console shows
     */
    @Override
    public int getConsolePlayer() {
        return this.games.getConsolePlayer();
    }

    /**
     * Sets the player whose recorded selection the console shows.
     *
     * @param player the player whose recorded selection the console shows, {@code 0..7}
     */
    @Override
    public void setConsolePlayer(int player) {
        this.games.setConsolePlayer(player);
    }

    /**
     * @return {@code true} if the command card shows replay controls, {@code false} otherwise
     */
    @Override
    public boolean isReplayControls() {
        return this.games.isReplayControls();
    }

    /**
     * Sets whether the command card shows replay controls.
     *
     * @param shown whether the command card shows the native replay controls
     */
    @Override
    public void setReplayControls(boolean shown) {
        this.games.setReplayControls(shown);
    }

    /**
     * @return {@code true} if a map placement is selected, {@code false} otherwise
     */
    @Override
    public boolean hasPlacement() {
        return this.games.isLoaded() && this.games.requireSession().getPlacementSelection().findPlacement() != null;
    }

    /**
     * @return {@code true} if a preview is open, {@code false} otherwise
     */
    @Override
    public boolean hasPreview() {
        return this.inspection.getPreview() != null;
    }

    /**
     * @return the GRP frame count, or {@code 0} while unknown
     */
    @Override
    public int getFrameCount() {
        return this.inspection.getFrameCount();
    }

    /**
     * @return the animation the preview requests
     */
    @Override
    public int getRequestedAnimation() {
        return this.inspection.getRequestedAnimation();
    }


    /**
     * Opens the file dialog that chooses a replay to load; a hidden run shows no dialog.
     *
     * @return {@code true} if the dialog was shown, {@code false} otherwise
     */
    @Override
    public boolean openReplay() {
        return this.requests.chooseReplay();
    }

    /**
     * Restarts the session from its first frame; nothing restarts without a session or when the restart fails.
     *
     * @return {@code true} if the session restarted, {@code false} otherwise
     */
    @Override
    public boolean restart() {
        return this.seek.restart();
    }

    /**
     * Zooms and centers the camera to show the whole map; the camera stays without a session.
     *
     * @return {@code true} if the camera moved, {@code false} otherwise
     */
    @Override
    public boolean fitMap() {
        if (!this.games.isLoaded()) {
            return false;
        }

        this.games.requireSession().getCamera().fitMap();

        return true;
    }

    /**
     * Returns the console to the console player's recorded selection, dropping the viewer's own local selection.
     *
     * @return {@code true} if a console is shown, {@code false} otherwise
     */
    @Override
    public boolean followRecordedSelection() {
        ConsoleModel model = this.games.findConsoleModel();

        if (model == null) {
            return false;
        }

        model.followSynchronizedSelection();

        return true;
    }

    /**
     * Starts the iscript preview of the selected placement and pauses the session; nothing starts without a selected placement.
     *
     * @return {@code true} if a preview started, {@code false} otherwise
     */
    @Override
    public boolean startPreview() {
        if (!this.inspection.startPreview(this.games.findSession())) {
            return false;
        }

        this.playback.setPlaying(false);

        return true;
    }

    /**
     * Closes the preview; the GRP frame shows again.
     */
    @Override
    public void closePreview() {
        this.inspection.closePreview();
    }

    /**
     * Steps the shown GRP frame of the selected placement and closes the preview.
     *
     * @param delta the frames to step, negative toward the first
     * @return the shown frame
     */
    @Override
    public int changeFrame(int delta) {
        this.inspection.changeFrame(this.games.findSession(), delta);

        return this.inspection.getFrame();
    }

    /**
     * Mirrors the shown GRP frame and closes the preview.
     *
     * @return {@code true} if the frame is mirrored after the toggle, {@code false} otherwise
     */
    @Override
    public boolean toggleMirror() {
        this.inspection.toggleMirror();

        return this.inspection.isFlipped();
    }

    /**
     * Changes the requested animation within {@code 0..255}.
     *
     * @param delta the change
     */
    @Override
    public void chooseAnimation(int delta) {
        this.inspection.chooseAnimation(delta);
    }

    /**
     * Requests the chosen animation in the open preview.
     */
    @Override
    public void playAnimation() {
        ImageScriptPreview preview = this.inspection.getPreview();

        if (preview != null) {
            preview.requestAnimation(this.inspection.getRequestedAnimation());
        }
    }

    /**
     * Runs one step of the open preview's iscript.
     */
    @Override
    public void stepPreview() {
        ImageScriptPreview preview = this.inspection.getPreview();

        if (preview != null) {
            preview.step();
        }
    }
}
