package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.base.file.LocalFile;
import org.fogofwarlabs.sc4j.base.prompt.FileChoice;
import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.fogofwarlabs.sc4j.scr.client.configuration.ClientOptions;
import org.fogofwarlabs.sc4j.scr.client.configuration.InstallLayout;
import org.fogofwarlabs.sc4j.scr.client.glue.GlueGameRequest;
import org.fogofwarlabs.sc4j.scr.game.replay.ScrReplayFormat;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Holds the pending game and the request of the menus that the loaded game was started with. A new request replaces the pending game; the next pass
 * of the client loads it ({@link GameLoadTask}).
 */
final class GameRequests {
    private final @NotNull SceneClient client;
    private final @NotNull ClientOptions options;

    private @Nullable PendingGame pending;
    private @Nullable GlueGameRequest played;

    /**
     * Creates a {@link GameRequests} instance, in which the game or the replay of the launch options is pending. A LAN game and a game whose briefing
     * is shown start from the menus instead ({@link GlueState}).
     *
     * @param client  the engine client, on whose frame lane a chosen replay arrives
     * @param options the options of the run
     */
    GameRequests(@NotNull SceneClient client, @NotNull ClientOptions options) {
        this.client  = client;
        this.options = options;

        ClientOptions.Melee melee = options.getMelee();
        LocalFile replay = options.getReplayPath();

        this.pending = melee == null ? replay == null ? null : PendingGame.ofFile(replay)
                                     : melee.findLanHost() != null || melee.isBriefingShown() ? null : PendingGame.ofLaunch(melee);
        this.played  = null;
    }

    /**
     * @return {@code true} if a game is pending, {@code false} otherwise
     */
    boolean isPending() {
        return this.pending != null;
    }

    /**
     * @return the pending game, or {@code null} for none
     */
    @Nullable PendingGame findPending() {
        return this.pending;
    }

    /**
     * @return the request of the menus that the loaded game was started with, or {@code null} for a game of the launch options
     */
    @Nullable GlueGameRequest findPlayed() {
        return this.played;
    }


    /**
     * Requests the game that the menus requested. The game of the launch options loads with their setup, as it does without its briefing.
     *
     * @param request the request of the menus
     */
    void request(@NotNull GlueGameRequest request) {
        LocalFile file = request.getPath();

        if (request.getKind() == GlueGameRequest.Kind.LAUNCH && file != null) {
            this.pending = PendingGame.ofFile(file);
            this.played  = null;
        } else if (request.getKind() == GlueGameRequest.Kind.REPLAY && file != null) {
            this.pending = PendingGame.ofFile(file);
            this.played  = request;
        } else {
            this.pending = PendingGame.ofRequest(request);
            this.played  = request;
        }
    }

    /**
     * Requests a replay or a map.
     *
     * @param file the file
     */
    void requestFile(@NotNull LocalFile file) {
        this.pending = PendingGame.ofFile(file);
    }

    /**
     * Requests the loaded game again: with the request of the menus that started it, or the game of the launch options.
     *
     * @return {@code true} if the game was requested, {@code false} if neither started a game
     */
    boolean repeat() {
        ClientOptions.Melee melee = this.options.getMelee();

        if (this.played != null) {
            this.pending = PendingGame.ofRequest(this.played);
        } else if (melee != null) {
            this.pending = PendingGame.ofLaunch(melee);
        } else {
            return false;
        }

        return true;
    }

    /**
     * Opens the file dialog that chooses the next replay.
     *
     * @return {@code true} if the dialog was shown, {@code false} in a hidden run
     */
    boolean chooseReplay() {
        if (this.options.isHidden()) {
            return false;
        }

        InstallLayout layout = this.options.getInstallLayout();
        FileChoice choice = new FileChoice.Builder().addExtension(ScrReplayFormat.FILE_EXTENSION)
                                                    .setStartFolder(layout.getReplayDirectory().getLocation())
                                                    .build();

        layout.getFiles().chooseFile(choice).thenAcceptAsync(replay -> {
            if (replay != null) {
                this.requestFile(replay);
            }
        }, this.client.getFrameLane());

        return true;
    }

    /**
     * Returns the pending game and clears it.
     *
     * @return the game, or {@code null} for none
     */
    @Nullable PendingGame takePending() {
        PendingGame taken = this.pending;

        this.pending = null;

        return taken;
    }

    /**
     * Clears the request of the played game, which ended.
     */
    void clearPlayed() {
        this.played = null;
    }
}
