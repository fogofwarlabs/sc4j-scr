package org.fogofwarlabs.sc4j.scr.client.configuration;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.manifest.settings.EngineSettings;
import org.fogofwarlabs.sc4j.manifest.settings.SettingDefinition;
import org.fogofwarlabs.sc4j.manifest.settings.SettingKey;
import org.fogofwarlabs.sc4j.manifest.settings.SettingsSchema;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValues;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValuesException;
import org.fogofwarlabs.sc4j.manifest.validation.ValidationResult;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;

/**
 * Holds the client's options ({@link ScrOptions}) and the run's engine settings, which hold the display's vertical sync
 * ({@link EngineSettings#VSYNC}) and window mode ({@link EngineSettings#WINDOW_MODE}). The client's option pages and menus keep their choices in
 * them. The engine saves the changed values of a run after the client's frame and at the end of the run; the default options and engine settings
 * of a store of defaults ({@link #createDefaults()}) are kept for the run only.
 * <p>
 * A run value ({@link #setRunValue}), such as the one of a launch option, applies in place of the value of its option or engine setting until
 * that value changes. The engine does not save it.
 */
public final class OptionStore {
    /**
     * Creates an {@link OptionStore} instance of the default options and engine settings, which nothing saves.
     *
     * @return the created {@link OptionStore} instance
     */
    public static @NotNull OptionStore createDefaults() {
        return new OptionStore(createDefaultValues(ScrOptions.SCHEMA), createDefaultValues(EngineSettings.SCHEMA), false);
    }

    /**
     * Creates an {@link OptionStore} instance of the default options, which nothing saves, and the run's engine settings.
     *
     * @param engineSettings the run's engine settings
     * @return the created {@link OptionStore} instance
     */
    public static @NotNull OptionStore createDefaults(@NotNull SettingValues engineSettings) {
        return new OptionStore(createDefaultValues(ScrOptions.SCHEMA), engineSettings, true);
    }

    private static @NotNull SettingValues createDefaultValues(@NotNull SettingsSchema schema) {
        try {
            return SettingValues.ofDefaults(schema);
        } catch (SettingValuesException exception) {
            throw Exceptions.newIllegalStateException(exception, "The defaults fail their checks.");
        }
    }


    private final @NotNull SettingValues options;
    private final @NotNull SettingValues engineSettings;
    /**
     * Whether the engine settings are the run's, which the engine applies and saves.
     */
    private final boolean engineSettingsSaved;

    private final @NotNull Map<SettingKey<?>, Object> runValues;

    /**
     * Creates an {@link OptionStore} instance.
     *
     * @param options        the run's options, of {@link ScrOptions#SCHEMA}
     * @param engineSettings the run's engine settings
     */
    public OptionStore(@NotNull SettingValues options, @NotNull SettingValues engineSettings) {
        this(options, engineSettings, true);
    }

    private OptionStore(@NotNull SettingValues options, @NotNull SettingValues engineSettings, boolean engineSettingsSaved) {
        this.options             = options;
        this.engineSettings      = engineSettings;
        this.engineSettingsSaved = engineSettingsSaved;

        this.runValues = new HashMap<>();

        options.addListener(this.runValues::remove);
        engineSettings.addListener(this.runValues::remove);
    }

    /**
     * @return the run's options, of {@link ScrOptions#SCHEMA}
     */
    public @NotNull SettingValues getOptions() {
        return this.options;
    }

    /**
     * @return the run's engine settings, or the engine settings of a store of defaults, which the engine neither applies nor saves
     */
    public @NotNull SettingValues getEngineSettings() {
        return this.engineSettings;
    }

    /**
     * Returns the value of an option or engine setting that applies to this run: its run value, else the value that is kept.
     *
     * @param <T> the Java type of the value
     * @param key the key of the option or engine setting
     * @return the value
     * @throws IllegalArgumentException if neither the options nor the engine settings have a setting of the key
     * @throws IllegalStateException    if there is no value
     */
    public <T> @NotNull T get(@NotNull SettingKey<T> key) {
        T value = this.findRunValue(key);

        return value != null ? value : this.requireValues(key).get(key);
    }

    /**
     * Finds the value of an option or engine setting that applies to this run: its run value, else the value that is kept.
     *
     * @param <T> the Java type of the value
     * @param key the key of the option or engine setting
     * @return the value, or {@code null} if there is none
     * @throws IllegalArgumentException if neither the options nor the engine settings have a setting of the key
     */
    public <T> @Nullable T find(@NotNull SettingKey<T> key) {
        T value = this.findRunValue(key);

        return value != null ? value : this.requireValues(key).find(key);
    }

    /**
     * Finds the value of an option or engine setting that applies to this run only: its run value, else the engine setting of a store of
     * defaults.
     *
     * @param <T> the Java type of the value
     * @param key the key of the option or engine setting
     * @return the value, or {@code null} if the value that is kept applies
     * @throws IllegalArgumentException if neither the options nor the engine settings have a setting of the key
     */
    public <T> @Nullable T findRunValue(@NotNull SettingKey<T> key) {
        SettingValues values = this.requireValues(key);
        Object value = this.runValues.get(key);

        if (value != null) {
            return key.getValueType().cast(value);
        }

        return values == this.engineSettings && !this.engineSettingsSaved ? values.find(key) : null;
    }

    /**
     * Sets the run value of an option or engine setting. It applies until the value of the option or engine setting changes.
     *
     * @param <T>   the Java type of the value
     * @param key   the key of the option or engine setting
     * @param value the run value, or {@code null} for none
     * @throws IllegalArgumentException if neither the options nor the engine settings have a setting of the key, or the value fails its checks
     */
    public <T> void setRunValue(@NotNull SettingKey<T> key, @Nullable T value) {
        SettingDefinition<T> definition = this.requireValues(key).getSchema().findDefinition(key);

        if (value == null) {
            this.runValues.remove(key);

            return;
        }

        ValidationResult.Builder problems = new ValidationResult.Builder();

        definition.check(value, problems);

        if (!problems.isValid()) {
            throw Exceptions.newIllegalArgumentException("Invalid run value of the setting {0}: {1}", key, problems.build().describe());
        }

        this.runValues.put(key, value);
    }

    /**
     * Finds the values that hold an option or engine setting.
     *
     * @param key the key of the option or engine setting
     * @return the options if they have a setting of the key, else the engine settings if they have one, or {@code null} for neither
     */
    public @Nullable SettingValues findValues(@NotNull SettingKey<?> key) {
        if (this.options.getSchema().findDefinition(key) != null) {
            return this.options;
        }

        return this.engineSettings.getSchema().findDefinition(key) != null ? this.engineSettings : null;
    }

    /**
     * Returns the values that hold an option or engine setting.
     *
     * @param key the key of the option or engine setting
     * @return the options if they have a setting of the key, the engine settings otherwise
     * @throws IllegalArgumentException if neither the options nor the engine settings have a setting of the key
     */
    public @NotNull SettingValues requireValues(@NotNull SettingKey<?> key) {
        SettingValues values = this.findValues(key);

        if (values == null) {
            throw Exceptions.newIllegalArgumentException("There is no option {0}.", key);
        }

        return values;
    }
}
