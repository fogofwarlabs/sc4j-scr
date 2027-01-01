package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.scr.client.world.ClientCamera;
import org.fogofwarlabs.sc4j.scr.client.world.GameViewport;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Restarts the loaded game from its first frame and runs the seeks that the playback requested ({@link ReplayPlayback#requestSeek}).
 */
final class ReplaySeek {
    private final @NotNull ClientGames games;
    private final @NotNull ViewGeometry geometry;
    private final @NotNull WorldGraphics graphics;
    private final @NotNull ReplayPlayback playback;

    private final @NotNull UnitInspection inspection;
    private final @NotNull DeveloperHud developerHud;

    /**
     * Creates a {@link ReplaySeek} instance.
     *
     * @param games        the client's loaded game
     * @param geometry     the geometry of the window, whose game screen size a restarted replay starts with
     * @param graphics     the graphics of the world, whose palette a seek back restores
     * @param playback     the playback, which holds the target of the seek
     * @param inspection   the developer inspection, which a restart closes
     * @param developerHud shows a failed restart or seek
     */
    ReplaySeek(@NotNull ClientGames games, @NotNull ViewGeometry geometry, @NotNull WorldGraphics graphics, @NotNull ReplayPlayback playback,
               @NotNull UnitInspection inspection, @NotNull DeveloperHud developerHud) {
        this.games    = games;
        this.geometry = geometry;
        this.graphics = graphics;
        this.playback = playback;

        this.inspection   = inspection;
        this.developerHud = developerHud;
    }


    /**
     * Restarts the session from its first frame, paused. A failed restart shows its error.
     *
     * @return {@code true} if the session restarted, {@code false} otherwise
     */
    boolean restart() {
        this.playback.setPlaying(false);

        if (!this.games.isLoaded()) {
            return false;
        }

        try {
            this.restartAtStartScreen();
            this.inspection.clear();
            this.developerHud.clearError();

            return true;
        } catch (IOException | RuntimeException exception) {
            this.developerHud.showError("Reset failed: " + exception.getMessage());

            return false;
        }
    }

    /**
     * Runs the frames of a requested seek that fit into a pass, after the start of the seek in its first pass. A seek back runs forward from the
     * restored snapshot. A seek that cannot start shows its error and ends.
     *
     * @return {@code true} if the pass belonged to a seek, {@code false} without a requested seek
     */
    boolean advance() {
        long target = this.playback.getSeekTarget();

        if (target < 0) {
            return false;
        }

        ClientSession session = this.games.requireSession();

        if (this.playback.takeSeekStart()) {
            try {
                this.start(target);
            } catch (IOException | RuntimeException exception) {
                this.developerHud.showError("Seek restart failed: " + exception.getMessage());
                session.cancelSeek();
                this.playback.finishSeek();

                return true;
            }
        }

        session.updateSeek();

        if (!session.isSeeking()) {
            this.playback.finishSeek();
        }

        return true;
    }

    /**
     * Restarts the session ({@link ClientSession#reset}) with the displayed game screen size ({@link ClientSession#setScreenSize}): a restarted
     * replay starts on the start screen of that size, which the camera then shows at its current scale.
     *
     * @throws IOException if the embedded map cannot be loaded
     */
    private void restartAtStartScreen() throws IOException {
        ClientSession session = this.games.requireSession();
        ClientCamera camera = session.getCamera();
        GameViewport viewport = this.geometry.getViewport();

        session.setScreenSize(viewport.getViewTileWidth(camera.getZoom()), viewport.getViewTileHeight(camera.getZoom()));
        session.reset();

        if (session.isPlaybackRequested()) {
            this.geometry.showStartScreen(session);
        }
    }

    /**
     * Starts the seek of the replay to a frame ({@link ClientSession#requestSeek}). A seek back restores the game from a snapshot, or restarts a
     * replay whose game cannot snapshot and runs forward from its start, and continues unpaused, with the loaded palette; the camera stays where it
     * is. A seek back after a game loop that failed in the simulation's tick runner restores a snapshot before the failed loop, which ends the
     * failure ({@link ClientSession#canSeekBackPastFailure()}). A seek back after any other failure that stopped the playback (a failed restore or
     * start) restarts the session on the start screen first ({@link #restartAtStartScreen}), and the seek runs forward from the replay's start.
     *
     * @param target the frame to reach
     * @throws IOException if the restarted replay does not start
     */
    private void start(long target) throws IOException {
        ClientSession current = this.games.requireSession();
        boolean back = target < current.getLastCompletedFrame();

        if (back && current.hasPlaybackFailure() && !current.canSeekBackPastFailure()) {
            this.restartAtStartScreen();
        }

        current.requestSeek(target);

        // A seek back that did not fail shows the game in its own colours.
        if (back && !current.hasPlaybackFailure()) {
            this.graphics.requireRenderer().setPaletteGrayscale(false);
        }
    }
}
