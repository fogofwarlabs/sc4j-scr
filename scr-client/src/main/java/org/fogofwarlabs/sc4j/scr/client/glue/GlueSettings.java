package org.fogofwarlabs.sc4j.scr.client.glue;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.manifest.settings.SettingDefinition;
import org.fogofwarlabs.sc4j.manifest.settings.SettingKey;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValues;
import org.fogofwarlabs.sc4j.manifest.validation.ValidationResult;
import org.fogofwarlabs.sc4j.scr.ScrMod;
import org.fogofwarlabs.sc4j.scr.client.configuration.OptionStore;
import org.fogofwarlabs.sc4j.scr.client.configuration.ScrOptions;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;
import java.util.function.Predicate;

/**
 * Keeps the menu choices of the run: the client's options ({@link ScrOptions}) and the run's engine settings (vertical sync, window mode and,
 * in a run of the mod, the text language {@link ScrMod#LOCALE_KEY}), read and written through their typed keys. A changed value is applied
 * through the listeners of the values, and a chosen value the option held already through the application ({@link #setApplication}). A chosen
 * value replaces the run value of its option ({@link OptionStore#setRunValue}).
 * <p>
 * It also holds the client state that enables an option's control and the latency access of the running game, which is not kept in the
 * options.
 */
public final class GlueSettings {
    /**
     * No value stored.
     */
    public static final int NONE = -1;

    private static final @NotNull Logger LOGGER = Logger.of(GlueSettings.class);

    /**
     * The latency the latency access gives outside a game.
     */
    private static final int NO_LATENCY = -1;

    /**
     * Creates a {@link GlueSettings} instance over the default options and engine settings, kept for this run only.
     *
     * @return the created {@link GlueSettings} instance
     */
    public static @NotNull GlueSettings createInMemory() {
        return new GlueSettings(OptionStore.createDefaults());
    }


    private final @NotNull OptionStore store;

    private @NotNull Consumer<SettingKey<?>> application;
    private @NotNull Predicate<SettingKey<?>> availability;

    private @NotNull IntSupplier latencyAccess;
    private @NotNull IntConsumer latencyStage;

    /**
     * Creates a {@link GlueSettings} instance with every option enabled, without an application of unchanged values and without a running game.
     *
     * @param store the run's options and engine settings
     */
    public GlueSettings(@NotNull OptionStore store) {
        this.store = store;

        this.application  = key -> {
        };
        this.availability = key -> true;

        this.latencyAccess = () -> NO_LATENCY;
        this.latencyStage  = latency -> {
        };
    }

    /**
     * Returns the value the menus show for an option or engine setting: its value, or for an option without a value its run value
     * ({@link OptionStore#findRunValue}).
     *
     * @param <T> the Java type of the value
     * @param key the key of the option or engine setting
     * @return the value, or {@code null} if there is none
     * @throws IllegalArgumentException if neither the options nor the engine settings have a setting of the key
     */
    public <T> @Nullable T findOption(@NotNull SettingKey<T> key) {
        T value = this.store.requireValues(key).find(key);

        return value != null ? value : this.store.findRunValue(key);
    }

    /**
     * Sets an option or engine setting to a value the menus chose. The client applies a changed value through the listeners of the values, and a
     * value the setting held already through the application ({@link #setApplication}). A value the setting refuses is logged and not kept.
     *
     * @param <T>   the Java type of the value
     * @param key   the key of the option or engine setting
     * @param value the value
     * @throws IllegalArgumentException if neither the options nor the engine settings have a setting of the key
     */
    public <T> void setOption(@NotNull SettingKey<T> key, @NotNull T value) {
        SettingValues values = this.store.requireValues(key);
        ValidationResult.Builder problems = new ValidationResult.Builder();

        this.getDefinition(key).check(value, problems);

        if (!problems.isValid()) {
            LOGGER.warning("OPTION NOT KEPT: {0}: {1}", key, problems.build().describe());

            return;
        }

        this.store.setRunValue(key, null);

        if (value.equals(values.find(key))) {
            this.application.accept(key);
        } else {
            values.set(key, value);
        }
    }

    /**
     * Returns the definition of an option or engine setting, which gives its default value and range.
     *
     * @param <T> the Java type of the value
     * @param key the key of the option or engine setting
     * @return the definition
     * @throws IllegalArgumentException if neither the options nor the engine settings have a setting of the key
     */
    public <T> @NotNull SettingDefinition<T> getDefinition(@NotNull SettingKey<T> key) {
        SettingDefinition<T> definition = this.store.requireValues(key).getSchema().findDefinition(key);

        if (definition == null) {
            throw Exceptions.newIllegalArgumentException("There is no option {0}.", key);
        }

        return definition;
    }

    /**
     * Returns whether the options or the engine settings of the run have a setting of a key.
     *
     * @param key the key of the option or engine setting
     * @return {@code true} if the options or the engine settings have a setting of the key, {@code false} otherwise
     */
    public boolean hasOption(@NotNull SettingKey<?> key) {
        return this.store.findValues(key) != null;
    }

    /**
     * Sets the application of a chosen value that an option or engine setting held already: the client may run with another value, for example
     * one that a command gave, and takes the chosen one through it.
     *
     * @param application applies the value of an option or engine setting by its key
     */
    public void setApplication(@NotNull Consumer<SettingKey<?>> application) {
        this.application = application;
    }

    /**
     * Returns whether an option can be changed now: the options page disables some controls by the client's state.
     *
     * @param key the key of the option or engine setting
     * @return {@code true} if the option's control is enabled, {@code false} otherwise
     */
    public boolean isOptionEnabled(@NotNull SettingKey<?> key) {
        return this.availability.test(key);
    }

    /**
     * Sets the test of the options that are enabled only in some client states.
     *
     * @param availability the test by option key
     */
    public void setAvailability(@NotNull Predicate<SettingKey<?>> availability) {
        this.availability = availability;
    }

    /**
     * @return the latency of the running game the Network tab shows, or {@code -1} outside a game
     */
    public int getLatency() {
        return this.latencyAccess.getAsInt();
    }

    /**
     * Sets the latency chosen on the Network tab for the running game, which the game sends when the options close.
     *
     * @param latency the latency
     */
    public void setLatency(int latency) {
        this.latencyStage.accept(latency);
    }

    /**
     * Sets the latency access of the Network tab: the running game's latency.
     *
     * @param access the shown latency, or {@code -1} outside a game
     * @param stage  takes a chosen latency
     */
    public void setLatencyAccess(@NotNull IntSupplier access, @NotNull IntConsumer stage) {
        this.latencyAccess = access;
        this.latencyStage  = stage;
    }


    /**
     * Reads a value last chosen on the create screen.
     *
     * @param key the key of a {@code createGame} option, for example {@link ScrOptions#CREATE_GAME_SPEED}
     * @return the value, or {@link #NONE}
     */
    public int getCreateGameValue(@NotNull SettingKey<Integer> key) {
        Integer value = this.store.getOptions().find(key);

        return value == null ? NONE : value;
    }
}
