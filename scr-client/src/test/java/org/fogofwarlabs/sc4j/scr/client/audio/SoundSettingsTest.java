package org.fogofwarlabs.sc4j.scr.client.audio;

import org.fogofwarlabs.sc4j.scr.client.configuration.OptionStore;
import org.fogofwarlabs.sc4j.scr.client.configuration.ScrOptions;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Checks the defaults and mixer gains of {@link SoundSettings}.
 */
final class SoundSettingsTest {
    private static final int DEFAULT_MUSIC_VOLUME = 25;
    private static final int DEFAULT_SOUND_EFFECTS_VOLUME = 50;

    @Test
    void sound_settings_of_default_options_have_the_native_defaults() {
        SoundSettings settings = new SoundSettings(OptionStore.createDefaults());

        Assertions.assertEquals(DEFAULT_MUSIC_VOLUME, settings.getMusicVolume());
        Assertions.assertEquals(DEFAULT_SOUND_EFFECTS_VOLUME, settings.getSoundEffectsVolume());
        Assertions.assertTrue(settings.isMusicEnabled());
        Assertions.assertTrue(settings.isSoundEffectsEnabled());
        Assertions.assertTrue(settings.isUnitSpeech());
        Assertions.assertTrue(settings.isUnitAcknowledgments());
        Assertions.assertTrue(settings.isBuildingSounds());
        Assertions.assertTrue(settings.isSoundInBackground());
        Assertions.assertTrue(settings.isGameSubtitles());
    }

    @Test
    void volumes_map_to_linear_group_gains() {
        OptionStore store = OptionStore.createDefaults();
        SoundSettings settings = new SoundSettings(store);

        Assertions.assertEquals(0.5f, settings.getSoundEffectsGain());

        store.getOptions().set(ScrOptions.SOUND_EFFECTS_VOLUME, 0);

        Assertions.assertEquals(0.0f, settings.getSoundEffectsGain());
        Assertions.assertFalse(settings.isSoundEffectsAudible(), "a volume of 0 stops sound effects from starting");

        Assertions.assertEquals(0.5f, ClientAudio.getGain(50));
        Assertions.assertEquals(1.0f, ClientAudio.getGain(150));
    }
}
