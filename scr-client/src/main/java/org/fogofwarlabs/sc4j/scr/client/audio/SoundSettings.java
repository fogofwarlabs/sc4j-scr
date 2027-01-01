package org.fogofwarlabs.sc4j.scr.client.audio;

import org.fogofwarlabs.sc4j.scr.client.configuration.OptionStore;
import org.fogofwarlabs.sc4j.scr.client.configuration.ScrOptions;
import org.jetbrains.annotations.NotNull;

/**
 * Reads the music, sound effect, voice and subtitle options from the run's options ({@link OptionStore#get}) and derives the linear sound effects
 * gain.
 */
public final class SoundSettings {
    /**
     * The default music volume.
     */
    public static final int DEFAULT_MUSIC_VOLUME = 25;
    /**
     * The default sound effect volume.
     */
    public static final int DEFAULT_SOUND_EFFECTS_VOLUME = 50;
    /**
     * The highest volume.
     */
    public static final int MAXIMUM_VOLUME = 100;


    private final @NotNull OptionStore options;

    /**
     * Creates a {@link SoundSettings} instance.
     *
     * @param options the options the values are read from
     */
    public SoundSettings(@NotNull OptionStore options) {
        this.options = options;
    }

    /**
     * @return {@code music_volume}, from {@code 0} to {@code 100}
     */
    public int getMusicVolume() {
        return this.options.get(ScrOptions.MUSIC_VOLUME);
    }

    /**
     * @return {@code true} if {@code music_enabled} is on, {@code false} otherwise
     */
    public boolean isMusicEnabled() {
        return this.options.get(ScrOptions.MUSIC_ENABLED);
    }

    /**
     * @return {@code sfx_volume}, from {@code 0} to {@code 100}
     */
    public int getSoundEffectsVolume() {
        return this.options.get(ScrOptions.SOUND_EFFECTS_VOLUME);
    }

    /**
     * @return {@code true} if {@code sfx_enabled} is on, {@code false} otherwise
     */
    public boolean isSoundEffectsEnabled() {
        return this.options.get(ScrOptions.SOUND_EFFECTS_ENABLED);
    }

    /**
     * Returns the sound effect volume divided by the maximum while effects are enabled, otherwise {@code 0}.
     *
     * @return the linear gain from {@code 0} to {@code 1}
     */
    public float getSoundEffectsGain() {
        return this.isSoundEffectsEnabled() ? this.getSoundEffectsVolume() / (float) MAXIMUM_VOLUME : 0.0f;
    }

    /**
     * @return {@code true} if effects are enabled with nonzero volume, {@code false} otherwise
     */
    public boolean isSoundEffectsAudible() {
        return this.isSoundEffectsEnabled() && this.getSoundEffectsVolume() != 0;
    }

    /**
     * @return {@code true} if {@code unitspeech} is on (the advisor lines: unit ready, work done, under attack), {@code false} otherwise
     */
    public boolean isUnitSpeech() {
        return this.options.get(ScrOptions.UNIT_SPEECH);
    }

    /**
     * @return {@code true} if {@code unitnoise} is on (the selection and order responses of units), {@code false} otherwise
     */
    public boolean isUnitAcknowledgments() {
        return this.options.get(ScrOptions.UNIT_ACKNOWLEDGMENTS);
    }

    /**
     * @return {@code true} if {@code bldgnoise} is on (the selection sounds of buildings and the add-on detached line), {@code false} otherwise
     */
    public boolean isBuildingSounds() {
        return this.options.get(ScrOptions.BUILDING_SOUNDS);
    }

    /**
     * @return {@code true} if {@code sound_in_background} is on, {@code false} otherwise
     */
    public boolean isSoundInBackground() {
        return this.options.get(ScrOptions.SOUND_IN_BACKGROUND);
    }

    /**
     * @return {@code true} if {@code trigtext} is on, {@code false} otherwise
     */
    public boolean isGameSubtitles() {
        return this.options.get(ScrOptions.GAME_SUBTITLES);
    }

    /**
     * @return {@code true} if cinematics start with subtitles shown, {@code false} otherwise
     */
    public boolean isCinematicSubtitles() {
        return this.options.get(ScrOptions.CINEMATIC_SUBTITLES);
    }

    /**
     * @return {@code true} if original English unit voices are selected, {@code false} otherwise
     */
    public boolean isOriginalUnitVoices() {
        return this.options.get(ScrOptions.ORIGINAL_UNIT_VOICES);
    }

    /**
     * @return {@code true} if Original 1998 Campaign is selected, {@code false} otherwise
     */
    public boolean isOriginalCampaign() {
        return this.options.get(ScrOptions.ORIGINAL_CAMPAIGN);
    }
}
