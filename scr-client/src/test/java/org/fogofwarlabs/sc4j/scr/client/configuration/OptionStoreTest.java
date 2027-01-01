package org.fogofwarlabs.sc4j.scr.client.configuration;

import org.fogofwarlabs.sc4j.manifest.settings.DisplayMode;
import org.fogofwarlabs.sc4j.manifest.settings.EngineSettings;
import org.fogofwarlabs.sc4j.manifest.settings.SettingKey;
import org.fogofwarlabs.sc4j.manifest.settings.VsyncMode;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValues;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValuesException;
import org.fogofwarlabs.sc4j.scr.data.format.casc.SoundPathResolver;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.Map;

/**
 * Verifies the option store of a run: a store of defaults holds no saved values, also over the run's engine settings, chosen values are changes
 * the engine saves and read back from their saved form, only the engine settings of a store of defaults hold for the run only, and a run value
 * applies in place of the kept value until that value changes.
 */
final class OptionStoreTest {
    private static final int WRITTEN_FRAME_RATE_LIMIT = 240;
    private static final int WRITTEN_TIP_NUMBER = 101;
    private static final int WRITTEN_SOUND_EFFECTS_VOLUME = 35;
    private static final int WRITTEN_GAME_SPEED = 6;
    private static final int WRITTEN_GAME_TYPE = 3;
    private static final int RUN_GAMMA = 120;
    private static final int CHOSEN_GAMMA = 80;
    private static final int TOO_HIGH_GAMMA = 200;
    private static final int SYSTEM_SENSITIVITY = 45;
    /**
     * The values the change test sets: eleven options and two engine settings.
     */
    private static final int CHANGED_VALUE_COUNT = 13;

    @Test
    void create_defaults_should_hold_the_defaults_without_saved_values() {
        OptionStore store = OptionStore.createDefaults();

        Assertions.assertTrue(store.getOptions().toSavedValues().isEmpty());
        Assertions.assertTrue(store.getEngineSettings().toSavedValues().isEmpty());
        Assertions.assertEquals(ScrOptions.DEFAULT_GAME_SPEED, store.getOptions().get(ScrOptions.GAME_SPEED));
    }

    @Test
    void create_defaults_should_keep_the_given_engine_settings() {
        SettingValues engineSettings = OptionStore.createDefaults().getEngineSettings();

        engineSettings.set(EngineSettings.WINDOW_MODE, DisplayMode.FULLSCREEN);

        OptionStore store = OptionStore.createDefaults(engineSettings);

        Assertions.assertSame(engineSettings, store.getEngineSettings());
        Assertions.assertEquals(DisplayMode.FULLSCREEN, store.getEngineSettings().get(EngineSettings.WINDOW_MODE));
        Assertions.assertTrue(store.getOptions().toSavedValues().isEmpty());
    }

    @Test
    void options_keep_chosen_values_as_changes_of_the_run() throws SettingValuesException {
        OptionStore store = OptionStore.createDefaults();
        SettingValues options = store.getOptions();

        options.set(ScrOptions.CREATE_GAME_TYPE, WRITTEN_GAME_TYPE);
        options.set(ScrOptions.CREATE_GAME_SPEED, WRITTEN_GAME_SPEED);
        options.set(ScrOptions.RENDERER, GraphicsChoice.SD);
        options.set(ScrOptions.HD_LIGHTING, false);
        options.set(ScrOptions.FRAME_RATE_LIMIT, WRITTEN_FRAME_RATE_LIMIT);
        options.set(ScrOptions.GAME_SPEED, WRITTEN_GAME_SPEED);
        options.set(ScrOptions.TIP_NUMBER, WRITTEN_TIP_NUMBER);
        options.set(ScrOptions.CONSOLE_SPLIT, false);
        options.set(ScrOptions.AUDIO_SET, SoundPathResolver.AudioSet.CLASSIC);
        options.set(ScrOptions.SOUND_EFFECTS_VOLUME, WRITTEN_SOUND_EFFECTS_VOLUME);
        options.set(ScrOptions.MUSIC_ENABLED, false);
        store.getEngineSettings().set(EngineSettings.VSYNC, VsyncMode.ADAPTIVE);
        store.getEngineSettings().set(EngineSettings.WINDOW_MODE, DisplayMode.BORDERLESS);

        Assertions.assertEquals(CHANGED_VALUE_COUNT, options.getChangeCount() + store.getEngineSettings().getChangeCount(),
                                "every kept value is a change the engine saves");

        SettingValues saved = SettingValues.resolve(ScrOptions.SCHEMA, options.toSavedValues());

        Assertions.assertEquals(WRITTEN_GAME_TYPE, saved.get(ScrOptions.CREATE_GAME_TYPE));
        Assertions.assertEquals(WRITTEN_GAME_SPEED, saved.get(ScrOptions.CREATE_GAME_SPEED));
        Assertions.assertEquals(GraphicsChoice.SD, saved.get(ScrOptions.RENDERER));
        Assertions.assertFalse(saved.get(ScrOptions.HD_LIGHTING));
        Assertions.assertEquals(WRITTEN_FRAME_RATE_LIMIT, saved.get(ScrOptions.FRAME_RATE_LIMIT));
        Assertions.assertEquals(WRITTEN_GAME_SPEED, saved.get(ScrOptions.GAME_SPEED));
        Assertions.assertEquals(WRITTEN_TIP_NUMBER, saved.get(ScrOptions.TIP_NUMBER));
        Assertions.assertFalse(saved.get(ScrOptions.CONSOLE_SPLIT));
        Assertions.assertEquals(SoundPathResolver.AudioSet.CLASSIC, saved.get(ScrOptions.AUDIO_SET));
        Assertions.assertEquals(WRITTEN_SOUND_EFFECTS_VOLUME, saved.get(ScrOptions.SOUND_EFFECTS_VOLUME));
        Assertions.assertFalse(saved.get(ScrOptions.MUSIC_ENABLED));
        Assertions.assertEquals(Map.of(EngineSettings.VSYNC.getName(), "adaptive", EngineSettings.WINDOW_MODE.getName(), "borderless"),
                                store.getEngineSettings().toSavedValues());
    }

    @Test
    void find_run_value_should_read_the_engine_settings_of_a_store_of_defaults_only() {
        OptionStore defaults = OptionStore.createDefaults();

        Assertions.assertEquals(DisplayMode.WINDOWED, defaults.findRunValue(EngineSettings.WINDOW_MODE));

        defaults.getEngineSettings().set(EngineSettings.WINDOW_MODE, DisplayMode.FULLSCREEN);

        Assertions.assertEquals(DisplayMode.FULLSCREEN, defaults.findRunValue(EngineSettings.WINDOW_MODE));

        SettingValues runSettings = OptionStore.createDefaults().getEngineSettings();

        Assertions.assertNull(new OptionStore(defaults.getOptions(), runSettings).findRunValue(EngineSettings.WINDOW_MODE));
        Assertions.assertNull(OptionStore.createDefaults(runSettings).findRunValue(EngineSettings.WINDOW_MODE));
    }

    @Test
    void run_value_should_apply_until_the_kept_value_changes() {
        OptionStore store = OptionStore.createDefaults(OptionStore.createDefaults().getEngineSettings());

        store.setRunValue(ScrOptions.GAMMA, RUN_GAMMA);
        store.setRunValue(EngineSettings.WINDOW_MODE, DisplayMode.FULLSCREEN);

        Assertions.assertEquals(RUN_GAMMA, store.get(ScrOptions.GAMMA));
        Assertions.assertEquals(DisplayMode.FULLSCREEN, store.get(EngineSettings.WINDOW_MODE));
        Assertions.assertEquals(0, store.getOptions().getChangeCount() + store.getEngineSettings().getChangeCount(), "the engine saves no run value");

        store.getOptions().set(ScrOptions.GAMMA, CHOSEN_GAMMA);
        store.getEngineSettings().set(EngineSettings.WINDOW_MODE, DisplayMode.BORDERLESS);

        Assertions.assertEquals(CHOSEN_GAMMA, store.get(ScrOptions.GAMMA));
        Assertions.assertNull(store.findRunValue(ScrOptions.GAMMA));
        Assertions.assertEquals(DisplayMode.BORDERLESS, store.get(EngineSettings.WINDOW_MODE));
    }

    @Test
    void run_value_should_give_an_option_without_a_value_one() {
        OptionStore store = OptionStore.createDefaults();

        Assertions.assertNull(store.find(ScrOptions.MOUSE_SENSITIVITY));

        store.setRunValue(ScrOptions.MOUSE_SENSITIVITY, SYSTEM_SENSITIVITY);

        Assertions.assertEquals(SYSTEM_SENSITIVITY, store.find(ScrOptions.MOUSE_SENSITIVITY));
        Assertions.assertNull(store.getOptions().find(ScrOptions.MOUSE_SENSITIVITY));
    }

    @Test
    void set_run_value_should_refuse_a_value_out_of_range_and_an_unknown_key() {
        OptionStore store = OptionStore.createDefaults();

        Assertions.assertThrows(IllegalArgumentException.class, () -> store.setRunValue(ScrOptions.GAMMA, TOO_HIGH_GAMMA));
        Assertions.assertThrows(IllegalArgumentException.class, () -> store.setRunValue(SettingKey.of("game.unknown", Boolean.class), true));
        Assertions.assertNull(store.findRunValue(ScrOptions.GAMMA));
    }
}
