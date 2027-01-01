package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.scr.client.configuration.ClientOptions;
import org.fogofwarlabs.sc4j.scr.client.world.ClientCamera;
import org.fogofwarlabs.sc4j.scr.data.format.chk.ChkUnit;
import org.fogofwarlabs.sc4j.scr.game.presentation.ImageScriptPreview;
import org.fogofwarlabs.sc4j.scr.render.WorldRenderer;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Chooses what a loaded game shows first: the start screen of a live game and a replay, or the camera, the map placement and the image animation of
 * the launch options.
 */
final class OpeningView {
    private static final @NotNull Logger LOGGER = Logger.of(OpeningView.class);

    /**
     * The divisor that halves a length to its center.
     */
    private static final float CENTER_DIVISOR = 2.0f;

    private final @NotNull ClientOptions options;
    private final @NotNull ViewGeometry geometry;
    private final @NotNull UnitInspection inspection;
    private final @NotNull ReplayPlayback playback;

    /**
     * Creates an {@link OpeningView} instance.
     *
     * @param options    the options of the run, which hold the camera, the inspected placement and the image animation
     * @param geometry   the geometry of the window
     * @param inspection the developer inspection of the placement
     * @param playback   the playback, which a started image animation pauses
     */
    OpeningView(@NotNull ClientOptions options, @NotNull ViewGeometry geometry, @NotNull UnitInspection inspection,
                @NotNull ReplayPlayback playback) {
        this.options    = options;
        this.geometry   = geometry;
        this.inspection = inspection;
        this.playback   = playback;
    }


    /**
     * Checks that a session has the map placement that the options inspect.
     *
     * @param session the session
     * @throws IOException if the session has no placement of that index
     */
    void checkPlacement(@NotNull ClientSession session) throws IOException {
        if (this.options.getFocusUnit() >= session.getPlacements().size()) {
            throw Exceptions.newIOException("Focus unit index {0} exceeds the loaded unit count {1}",
                                            this.options.getFocusUnit(), session.getPlacements().size());
        }
    }

    /**
     * Gives the camera of a session the viewport, before the session is the loaded game, and selects the map placement that the options inspect.
     *
     * @param session  the session
     * @param renderer the world renderer of the session, which holds the images of the placement
     * @return the GRP frame count of the inspected placement, or {@code 0} without one
     * @throws IOException if the placement has no frame of the index that the options show
     */
    int prepare(@NotNull ClientSession session, @NotNull WorldRenderer renderer) throws IOException {
        ClientCamera camera = session.getCamera();

        this.geometry.attachCamera(camera);

        if (this.options.getFocusUnit() < 0) {
            return 0;
        }

        ChkUnit focusUnit = session.getPlacements().get(this.options.getFocusUnit());

        this.zoomTo(camera, 1);
        camera.centerOn(focusUnit.getX(), focusUnit.getY());

        ChkUnit inspectedUnit = session.getPlacementSelection().select(this.options.getFocusUnit());
        int frameCount = renderer.getUnitFrameCount(inspectedUnit.getUnitId());

        if (this.options.getUnitFrame() >= frameCount) {
            throw Exceptions.newIOException("GRP frame {0} exceeds the selected unit frame count {1}", this.options.getUnitFrame(), frameCount);
        }

        LOGGER.debug("FOCUS UNIT: index " + this.options.getFocusUnit() + ", type " + inspectedUnit.getUnitId() +
                     ", owner " + inspectedUnit.getOwner() + ", position " + inspectedUnit.getX() + "," + inspectedUnit.getY() +
                     ", manual GRP frame " + this.options.getUnitFrame() + "/" + frameCount +
                     ", mirrored " + this.options.isMirrorUnit());

        return frameCount;
    }

    /**
     * Opens the inspection of the options and places the camera of the loaded game.
     *
     * @param session    the session of the loaded game
     * @param frameCount the GRP frame count of the inspected placement ({@link #prepare})
     */
    void show(@NotNull ClientSession session, int frameCount) {
        this.inspection.load(this.options.getUnitFrame(), frameCount, this.options.isMirrorUnit(), this.options.getImageAnimation());

        if (this.options.getImageAnimation() >= 0 && this.inspection.startPreview(session)) {
            this.runPreview(session);
        }

        ClientCamera camera = session.getCamera();

        if (this.options.getFocusUnit() < 0) {
            camera.fitMap();
        }

        if (session.isLive()) {
            this.showLiveStart(session);
        }

        if (!Float.isNaN(this.options.getZoom())) {
            this.zoomTo(camera, this.options.getZoom());
        } else if (!session.isLive() && this.options.getFocusUnit() < 0) {
            camera.setNativeZoom();
            this.geometry.showStartScreen(session);
        }

        if (!Float.isNaN(this.options.getCameraX())) {
            camera.centerOn(this.options.getCameraX(), this.options.getCameraY());
        }
    }

    /**
     * Pauses the playback and runs the steps of the opened image animation that the options request.
     *
     * @param session the session of the loaded game
     */
    private void runPreview(@NotNull ClientSession session) {
        ImageScriptPreview preview = this.inspection.getPreview();

        if (preview == null) {
            return;
        }

        this.playback.setPlaying(false);

        for (int step = 0; step < this.options.getImageSteps() && preview.getStopReason() == null && !preview.isEnded(); step++) {
            preview.step();
        }

        LOGGER.debug("IMAGE PREVIEW: script " + preview.getScriptId() +
                     ", animation " + preview.getImage().getAnimationType() +
                     ", frame " + preview.getImage().getDrawnFrameIndex() +
                     ", wait " + preview.getImage().getWait() +
                     ", images " + preview.getSprite().getImages().size() +
                     ", calls " + preview.getInvocationCount() +
                     ", status " + (preview.getStopReason() != null ? preview.getStopReason() : preview.isEnded() ? "ended" : "ready") +
                     ", world frame " + session.getView().getCurrentFrame());
    }

    /**
     * Shows the start screen of the local player of a live game at the native scale, which keeps the whole-tile snap.
     *
     * @param session the session of the live game
     */
    private void showLiveStart(@NotNull ClientSession session) {
        ClientCamera camera = session.getCamera();

        camera.setNativeZoom();

        int[] start = this.geometry.showStartScreen(session);

        if (start == null) {
            return;
        }

        LOGGER.info("LIVE START: player " + session.getLocalPlayer() + ", start screen " + start[ViewGeometry.START_SCREEN_X_INDEX] + "," +
                    start[ViewGeometry.START_SCREEN_Y_INDEX] + ", camera " +
                    Math.round(camera.screenToWorldX(this.geometry.getViewport().getGameLeft())) + "," +
                    Math.round(camera.getY()) + " viewport " + camera.getViewportWidth() + "x" + camera.getViewportHeight());
    }

    /**
     * Zooms a camera to a scale around the middle of the window.
     *
     * @param camera the camera
     * @param zoom   the scale
     */
    private void zoomTo(@NotNull ClientCamera camera, float zoom) {
        camera.zoomAt(zoom / camera.getZoom(), this.geometry.getViewWidth() / CENTER_DIVISOR, this.geometry.getViewHeight() / CENTER_DIVISOR);
    }
}
