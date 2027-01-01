package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.scr.client.audio.ClientAudio;
import org.fogofwarlabs.sc4j.scr.client.audio.SoundTable;
import org.fogofwarlabs.sc4j.scr.client.configuration.ClientOptions;
import org.fogofwarlabs.sc4j.scr.client.configuration.InterfaceSettings;
import org.fogofwarlabs.sc4j.scr.client.ui.console.ConsoleView;
import org.fogofwarlabs.sc4j.scr.client.ui.observer.ApmAlert;
import org.fogofwarlabs.sc4j.scr.client.ui.observer.ApmTracker;
import org.fogofwarlabs.sc4j.scr.client.world.ScrGameView;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayHeader;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrConsolePlacement;
import org.fogofwarlabs.sc4j.scr.game.frame.GameSpeed;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTypes;
import org.fogofwarlabs.sc4j.scr.game.replay.ReplayCommandIssuer;
import org.fogofwarlabs.sc4j.scr.game.session.LiveGame;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Counts the actions per minute (APM) of a loaded game for its console: of the local player of a live game, with the alert for a low rate, and of
 * every player of a replay, which the statistics panel shows.
 */
final class ActionRates {
    /**
     * The complete unsigned-byte ID space of replay players.
     */
    private static final int REPLAY_PLAYER_ID_COUNT = 256;

    /**
     * The frame of the alert before its first step.
     */
    private static final int NO_FRAME = -1;

    /**
     * Creates the slot of every command issuer byte of a session's game: the record index its commands act in
     * ({@link ReplayCommandIssuer#resolve}), {@code -1} for an issuer that resolves to no record.
     *
     * @param session the session
     * @return the record slot of every issuer byte, {@code -1} for an issuer that resolves to no record
     */
    static int @NotNull [] createCommandIssuerSlots(@NotNull ClientSession session) {
        int[] slots = new int[REPLAY_PLAYER_ID_COUNT];

        for (int issuer = 0; issuer < REPLAY_PLAYER_ID_COUNT; issuer++) {
            ReplayCommandIssuer resolution = session.resolveCommandIssuer(issuer);

            slots[issuer] = resolution.getStatus() == ReplayCommandIssuer.Status.RESOLVED ? resolution.getRecordIndex() : -1;
        }

        return slots;
    }

    private final @NotNull ClientSession session;
    private final @NotNull ClientOptions options;

    private final @NotNull ApmAlert alert;
    /**
     * The game frame of the last step of the alert.
     */
    private int alertFrame;

    /**
     * The counter of the live game, or {@code null} before the rate shows.
     */
    private @Nullable ApmTracker liveTracker;
    /**
     * The counter of the replay, or {@code null} before the statistics panel shows.
     */
    private @Nullable ApmTracker replayTracker;

    /**
     * Creates an {@link ActionRates} instance, which counts from the start of the game.
     *
     * @param session the session of the game
     * @param options the options of the run, which hold the display and the alert
     */
    ActionRates(@NotNull ClientSession session, @NotNull ClientOptions options) {
        this.session = session;
        this.options = options;

        this.alert      = new ApmAlert();
        this.alertFrame = NO_FRAME;

        this.liveTracker   = null;
        this.replayTracker = null;
    }

    /**
     * Updates the live local-player APM display and its alert once per game frame. Replay views hide this display, and while the game's plugins
     * hide the APM ({@link ScrGameView#isReadoutHidden}) it shows nothing and gives no alert, as with the option off.
     *
     * @param console    the console view of the game
     * @param sounds     the sound names of the game, or {@code null} without them
     * @param replayView whether a replay view is shown
     */
    void updateDisplay(@NotNull ConsoleView console, @Nullable SoundTable sounds, boolean replayView) {
        InterfaceSettings settings = this.options.getInterfaceSettings();
        LiveGame live = this.session.getLiveGame();
        boolean hidden = this.session.getView().isReadoutHidden(ScrConsolePlacement.Readout.APM);

        if (replayView || live == null || !settings.isActionsPerMinuteShown() || hidden) {
            console.setApmDisplay(false, 0, ApmAlert.NORMAL_CODE);

            return;
        }

        if (this.liveTracker == null) {
            this.liveTracker = new ApmTracker(live.getHistory(), createCommandIssuerSlots(this.session));
        }

        int frame = this.session.getView().getCurrentFrame();
        int speed = Math.clamp(this.session.getReplay().getHeader().getSpeed(), 0, GameSpeed.FASTEST);
        int[] actionsPerMinute = this.liveTracker.update(frame, GameSpeed.getBaseDuration(speed));
        int local = live.getLocalSlot();
        int shown = local >= 0 && local < actionsPerMinute.length ? actionsPerMinute[local] : 0;

        console.setApmDisplay(true, shown, ApmAlert.getColorCode(shown,
                                                                 settings.isActionsPerMinuteAlertEnabled(),
                                                                 settings.isActionsPerMinuteAlertColorEnabled(),
                                                                 settings.getActionsPerMinuteAlertThreshold()));

        if (frame == this.alertFrame) {
            return;
        }

        this.alertFrame = frame;

        if (!this.alert.tick(this.liveTracker.getClock(), shown,
                             settings.isActionsPerMinuteAlertEnabled(),
                             settings.isActionsPerMinuteAlertColorEnabled(),
                             settings.isActionsPerMinuteAlertSoundEnabled(),
                             settings.getActionsPerMinuteAlertThreshold())) {
            return;
        }

        int sound = sounds == null ? 0 : sounds.getSoundId(ApmAlert.SOUND);

        if (sound != 0) {
            this.session.playInterfaceSound(sound, -1, ClientAudio.MAXIMUM_VOLUME);
        }
    }

    /**
     * Updates the replay statistics panel from the game with its player names (by slot) and each slot's APM from the replay commands.
     *
     * @param console the console view of the game
     */
    void updateStatistics(@NotNull ConsoleView console) {
        ReplayHeader header = this.session.getReplay().getHeader();

        if (this.replayTracker == null) {
            this.replayTracker = new ApmTracker(this.session.getReplay().getCommands(), createCommandIssuerSlots(this.session));
        }

        String[] names = new String[PlayerTable.PLAYABLE_PLAYER_SLOTS];

        for (int index = 0; index < header.getPlayers().size() && index < PlayerTable.PLAYABLE_PLAYER_SLOTS; index++) {
            if (header.getPlayers().get(index).getType() != PlayerTypes.NONE) {
                names[index] = this.session.getReplay().getPlayerNames().get(index);
            }
        }

        ScrGameView view = this.session.getView();
        int[] apm = this.replayTracker.update(view.getCurrentFrame(), GameSpeed.getBaseDuration(Math.clamp(header.getSpeed(), 0, GameSpeed.FASTEST)));

        console.updateObserverStatistics(view, names, apm);
    }
}
