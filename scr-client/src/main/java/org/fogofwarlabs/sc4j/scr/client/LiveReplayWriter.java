package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.base.file.LocalFile;
import org.fogofwarlabs.sc4j.base.file.LocalFolder;
import org.fogofwarlabs.sc4j.engine.file.AutomaticReplay;
import org.fogofwarlabs.sc4j.engine.session.TickWatch;
import org.fogofwarlabs.sc4j.scr.client.configuration.ClientOptions;
import org.fogofwarlabs.sc4j.scr.client.configuration.InstallLayout;
import org.fogofwarlabs.sc4j.scr.game.replay.LastReplayHeader;
import org.fogofwarlabs.sc4j.scr.game.replay.ScrReplayFormat;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Chooses the replay files of the client's live games and writes each through an engine {@link AutomaticReplay}.
 * <p>
 * The automatic file (the launch's explicit save file, else {@value #LAST_REPLAY_FILE} in the replay folder; none for a campaign mission) is
 * written at the end of a game and while a tick does not return ({@link TickWatch.Listener#onTickStalled}); a game whose replay is not
 * recorded ({@link ClientSession#isReplayRecorded()}) writes none. The replays are written in the SC:R mod's replay format
 * ({@link ClientSession#writeReplay}); the score screen's Save Replay copies the file written in the game ({@link #getLastWritten}).
 */
final class LiveReplayWriter {
    /**
     * The automatic replay file of the last non-campaign game, a file of the SC:R mod's replay format ({@link ScrReplayFormat}).
     */
    static final @NotNull String LAST_REPLAY_FILE = "LastReplay." + ScrReplayFormat.FILE_EXTENSION;

    private final @NotNull ClientOptions options;

    /**
     * The automatic replay of the running game, or {@code null} until it is first written; the thread of the tick watch also writes it.
     */
    private volatile @Nullable AutomaticReplay automatic;

    /**
     * Creates a {@link LiveReplayWriter} instance.
     *
     * @param options the launch options: the explicit save file, the campaign and the install layout's replay folder
     */
    LiveReplayWriter(@NotNull ClientOptions options) {
        this.options = options;

        this.automatic = null;
    }

    /**
     * @return the replay file written at the end of the running live game, or {@code null} if none was written since its session started
     */
    @Nullable LocalFile getLastWritten() {
        AutomaticReplay written = this.automatic;

        return written == null ? null : written.findStored();
    }

    /**
     * @return the install layout's replay folder ({@link InstallLayout#getReplayDirectory()})
     */
    @NotNull LocalFolder getReplayDirectory() {
        return this.options.getInstallLayout().getReplayDirectory();
    }

    /**
     * @return {@code true} if the launch setup names a built-in campaign mission, {@code false} otherwise
     */
    boolean isCampaignGame() {
        ClientOptions.Melee melee = this.options.getMelee();

        return melee != null && melee.getCampaign() != null;
    }

    /**
     * @return the launch's explicit save file, else {@value #LAST_REPLAY_FILE} in the replay folder, or {@code null} for a campaign mission
     */
    private @Nullable LocalFile getAutomaticFile() {
        ClientOptions.Melee melee = this.options.getMelee();
        LocalFile explicit = melee == null ? null : melee.getSave();

        if (explicit != null) {
            return explicit;
        }

        return this.isCampaignGame() ? null : this.getReplayDirectory().getFile(LAST_REPLAY_FILE);
    }


    /**
     * Finds the automatic replay of the running game, created at the first call after {@link #startSession}.
     *
     * @param session the running session
     * @return the automatic replay, or {@code null} for a campaign mission
     */
    private synchronized @Nullable AutomaticReplay findAutomaticReplay(@NotNull ClientSession session) {
        AutomaticReplay current = this.automatic;
        LocalFile file = this.getAutomaticFile();

        if (current == null && file != null) {
            current        = new AutomaticReplay(file, session::writeReplay);
            this.automatic = current;
        }

        return current;
    }

    /**
     * Clears the replay of the previous game at the start of the next one.
     */
    synchronized void startSession() {
        this.automatic = null;
    }

    /**
     * Writes the automatic replay of a live game whose replay is recorded at its end, once per game.
     *
     * @param session the running session, or {@code null} for none
     */
    void saveAtEnd(@Nullable ClientSession session) {
        if (session == null || !session.isReplayRecorded()) {
            return;
        }

        AutomaticReplay replay = this.findAutomaticReplay(session);

        if (replay != null) {
            replay.storeAtEnd();
        }
    }

    /**
     * Ends the recording of a session: writes the automatic replay of a live game ({@link #saveAtEnd}) and records the header fields that the
     * session leaves to the next live game ({@link LastReplayHeader}).
     *
     * @param ended  the session, or {@code null} for none
     * @param header the header fields of the client, or {@code null} without client resources
     */
    void endRecording(@Nullable ClientSession ended, @Nullable LastReplayHeader header) {
        if (ended == null) {
            return;
        }

        this.saveAtEnd(ended);

        if (header == null) {
            return;
        }

        if (!ended.isLive()) {
            header.recordLoadedReplay(ended.getReplay().getHeader());

            return;
        }

        header.recordGameEnd(Math.max(0, ended.getLastCompletedFrame()));

        if (this.getLastWritten() != null) {
            header.recordWrittenReplay(ended.getReplay().getHeader());
        }
    }

    /**
     * Writes the running live game's replay to the automatic file on the thread of the tick watch ({@link TickWatch.Listener#onTickStalled}), with
     * the commands executed so far, if the replay is recorded; the end of the game writes it again if the tick returns.
     *
     * @param running the running session, or {@code null} for none
     */
    void saveStalled(@Nullable ClientSession running) {
        if (running == null || !running.isReplayRecorded()) {
            return;
        }

        AutomaticReplay replay = this.findAutomaticReplay(running);

        if (replay != null) {
            replay.storeStalled();
        }
    }
}
