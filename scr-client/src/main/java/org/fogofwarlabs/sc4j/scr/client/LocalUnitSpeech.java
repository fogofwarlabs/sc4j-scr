package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.fogofwarlabs.sc4j.engine.simulation.StatePart;
import org.fogofwarlabs.sc4j.scr.client.audio.ClientAudio;
import org.fogofwarlabs.sc4j.scr.client.audio.SoundSettings;
import org.fogofwarlabs.sc4j.scr.client.audio.SoundTable;
import org.fogofwarlabs.sc4j.scr.client.audio.UnitSpeech;
import org.fogofwarlabs.sc4j.scr.client.ui.console.ConsoleView;
import org.fogofwarlabs.sc4j.scr.client.ui.input.WorldInterface;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Speaks for the units of a live game's local player: the selection and acknowledgement sounds and the alerts of {@link UnitSpeech} play through
 * the interface sound output of the session, and the speaking unit shows its talking portrait in the console.
 */
final class LocalUnitSpeech implements UnitSpeech.Output, WorldInterface.Responses, StatePart {
    private static final @NotNull Logger LOGGER = Logger.of(LocalUnitSpeech.class);

    private final @NotNull ClientSession session;
    private final @NotNull SceneClient client;
    private final @NotNull GameInterface shown;

    private final @NotNull UnitSpeech speech;

    /**
     * Creates a {@link LocalUnitSpeech} instance.
     *
     * @param session  the live session
     * @param client   the engine client, whose scene time starts the talking portraits
     * @param shown    the interface of the game, whose console shows the talking portraits
     * @param sounds   the sound table
     * @param settings the sound settings, which choose the responses that play
     */
    LocalUnitSpeech(@NotNull ClientSession session, @NotNull SceneClient client, @NotNull GameInterface shown, @NotNull SoundTable sounds,
                    @NotNull SoundSettings settings) {
        this.session = session;
        this.client  = client;
        this.shown   = shown;

        this.speech = new UnitSpeech(sounds, settings);
    }

    /**
     * @return {@code true} if the running game has muted unit speech, {@code false} otherwise
     */
    boolean isMuted() {
        return this.session.getPresentation().getInterfaceLink().getLocalInterface().getUnitSpeechMuted() != 0;
    }

    /**
     * @return {@code true} if the cooldown after an off-screen attack alert runs, {@code false} otherwise
     */
    boolean isAlertCoolingDown() {
        return this.speech.isAlertCoolingDown();
    }

    /**
     * @param name the sound name of sfx.json
     * @return the sound index, or {@code 0} for an unknown name
     */
    int getSoundId(@NotNull String name) {
        return this.speech.getSoundId(name);
    }

    /**
     * @param sound the sound index
     * @return the duration in milliseconds for which a unit talks with the sound
     */
    long getTalkDuration(int sound) {
        return this.speech.getTalkDurationMilliseconds(this, sound);
    }

    /**
     * @param sound the sound index
     * @return the decoded length in milliseconds, {@code 0} if unknown
     */
    @Override
    public int getLength(int sound) {
        return this.session.getSoundLength(sound);
    }

    /**
     * Counts down the cooldowns of the speech and the attack alert marks of the game, at most once per interface tick of the interface time.
     */
    void tick() {
        this.speech.tick(this.session.getInterfaceTime(), this.session.getPresentation().getLocalInterfaceEffects());
    }

    /**
     * Speaks the attack alert of a damaged unit and starts the alert cooldown ({@link UnitSpeech#requestAttackAlert}).
     *
     * @param unit the damaged unit
     * @param race the race of the console
     */
    void respondToAttack(@NotNull Unit unit, int race) {
        this.speech.requestAttackAlert(unit, race, this);
    }

    /**
     * Requests an interface sound when enabled.
     *
     * @param sound   the sound index
     * @param unit    the speaking unit, or {@code null}
     * @param enabled whether the caller enables this response
     * @return {@code true} if the sound started, {@code false} otherwise
     */
    @Override
    public boolean play(int sound, @Nullable Unit unit, boolean enabled) {
        return enabled && this.session.playInterfaceSound(sound, unit == null ? -1 : unit.getUnitId(), ClientAudio.MAXIMUM_VOLUME);
    }

    /**
     * Requests a talking portrait for the unit.
     *
     * @param unit                 the speaking unit
     * @param durationMilliseconds the talk duration in milliseconds
     */
    @Override
    public void talk(@NotNull Unit unit, long durationMilliseconds) {
        ConsoleView console = this.shown.findConsoleView();

        if (console != null) {
            console.showTransmission(unit.getUnitId(), durationMilliseconds, this.client.getTime());
        }
    }

    /**
     * Explodes a critter after repeated selection clicks in a single-player game.
     *
     * @param unit the critter
     */
    @Override
    public void explodeCritter(@NotNull Unit unit) {
        LOGGER.debug("UI CRITTER: " + this.session.killCritterFromInterface(unit.getIndex()));
    }

    /**
     * Responds to a new selection made by a click, a box or a type selection (with sound).
     *
     * @param selection the resulting selection in order
     */
    @Override
    public void respondToSelection(@NotNull List<Unit> selection) {
        this.speech.requestSelectionResponse(this.session.getView(), this.session.getPresentation(),
                                             UnitSpeech.findSelectionSpeaker(this.session.getView(), selection),
                                             this.session.getLocalPlayer(),
                                             false, !this.session.isNetworkGame(),
                                             this);
    }

    /**
     * Responds to an order given to the active unit: a right click, a targeted order or Return Cargo.
     *
     * @param active the active unit
     */
    @Override
    public void respondToOrderAcknowledgement(@NotNull Unit active) {
        this.speech.requestOrderAcknowledgment(this.session.getView(), this.session.getPresentation(), active, this.session.getLocalPlayer(),
                                               false, this);
    }

    /**
     * Saves the current values, between two ticks.
     * <p>
     * Saves the counters of the speech ({@link UnitSpeech#saveValues}).
     *
     * @return the saved values
     */
    @Override
    public StatePart.@NotNull SavedValues saveValues() {
        return this.speech.saveValues();
    }
}
