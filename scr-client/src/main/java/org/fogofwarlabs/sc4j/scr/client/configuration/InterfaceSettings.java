package org.fogofwarlabs.sc4j.scr.client.configuration;

import org.fogofwarlabs.sc4j.scr.client.cursor.PointerSpeed;
import org.jetbrains.annotations.NotNull;

/**
 * Reads the client interface options for scrolling, display indicators, portraits, APM alerts and pointer behavior from the run's options
 * ({@link OptionStore#get}).
 */
public final class InterfaceSettings {
    /**
     * The slowest scroll speed.
     */
    public static final int MINIMUM_SCROLL_SPEED = 0;
    /**
     * The fastest scroll speed.
     */
    public static final int MAXIMUM_SCROLL_SPEED = 6;
    /**
     * The default scroll speed: the middle one.
     */
    public static final int DEFAULT_SCROLL_SPEED = 3;

    /**
     * The portraits mode that shows no portrait.
     */
    public static final int NO_PORTRAITS = 0;
    /**
     * The portraits mode whose portrait holds a still picture.
     */
    public static final int STILL_PORTRAITS = 1;
    /**
     * The portraits mode whose portrait clips play (the default).
     */
    public static final int ANIMATED_PORTRAITS = 2;

    /**
     * The largest APM threshold that the options page accepts (three digits).
     */
    public static final int MAXIMUM_ACTIONS_PER_MINUTE_ALERT_THRESHOLD = 999;

    /**
     * The Mouse Sensitivity of options without a value, which follows the system pointer speed.
     */
    public static final int SYSTEM_SENSITIVITY = -1;
    /**
     * The largest Mouse Sensitivity of the options page.
     */
    public static final int MAXIMUM_MOUSE_SENSITIVITY = PointerSpeed.MAXIMUM_SENSITIVITY;


    private final @NotNull OptionStore options;

    /**
     * Creates an {@link InterfaceSettings} instance.
     *
     * @param options the options the values are read from
     */
    public InterfaceSettings(@NotNull OptionStore options) {
        this.options = options;
    }

    /**
     * @return the keyboard scroll speed, {@code 0..6}
     */
    public int getKeyScroll() {
        return this.options.get(ScrOptions.KEY_SCROLL);
    }

    /**
     * @return the mouse (edge) scroll speed, {@code 0..6}
     */
    public int getMouseScroll() {
        return this.options.get(ScrOptions.MOUSE_SCROLL);
    }

    /**
     * @return {@code true} if the frame rate shows, {@code false} otherwise
     */
    public boolean isFrameRateShown() {
        return this.options.get(ScrOptions.SHOW_FRAME_RATE);
    }

    /**
     * @return {@code true} if the turns per second show in multiplayer games, {@code false} otherwise
     */
    public boolean isTurnRateShown() {
        return this.options.get(ScrOptions.SHOW_TURN_RATE);
    }

    /**
     * @return {@code true} if the game time shows, {@code false} otherwise
     */
    public boolean isGameTimer() {
        return this.options.get(ScrOptions.GAME_TIMER);
    }

    /**
     * @return the last shown StarCraft tip
     */
    public int getTipNumber() {
        return this.options.get(ScrOptions.TIP_NUMBER);
    }

    /**
     * @return {@code true} if the tips open at a mission start, {@code false} otherwise
     */
    public boolean isTipsShown() {
        return this.options.get(ScrOptions.SHOW_TIPS);
    }

    /**
     * @return {@code true} if the palette cycles, {@code false} otherwise
     */
    public boolean isColorCycling() {
        return this.options.get(ScrOptions.COLOR_CYCLING);
    }

    /**
     * @return the portraits mode: {@link #NO_PORTRAITS}, {@link #STILL_PORTRAITS} or {@link #ANIMATED_PORTRAITS}
     */
    public int getUnitPortraits() {
        return this.options.get(ScrOptions.UNIT_PORTRAITS);
    }

    /**
     * @return {@code true} if the minimap sits in the left corner of the HD console, {@code false} otherwise (the standard centered console)
     */
    public boolean isConsoleSplit() {
        return this.options.get(ScrOptions.CONSOLE_SPLIT);
    }

    /**
     * @return {@code true} if a live game shows actions per minute, {@code false} otherwise
     */
    public boolean isActionsPerMinuteShown() {
        return this.options.get(ScrOptions.SHOW_ACTIONS_PER_MINUTE);
    }

    /**
     * @return {@code true} if "Alert when APM falls below" is on, {@code false} otherwise
     */
    public boolean isActionsPerMinuteAlertEnabled() {
        return this.options.get(ScrOptions.ACTIONS_PER_MINUTE_ALERT);
    }

    /**
     * @return the actions-per-minute alert threshold
     */
    public int getActionsPerMinuteAlertThreshold() {
        return this.options.get(ScrOptions.ACTIONS_PER_MINUTE_ALERT_THRESHOLD);
    }

    /**
     * @return {@code true} if the actions-per-minute number takes the alert colors, {@code false} otherwise
     */
    public boolean isActionsPerMinuteAlertColorEnabled() {
        return this.options.get(ScrOptions.ACTIONS_PER_MINUTE_ALERT_COLOR);
    }

    /**
     * @return {@code true} if the alert plays its sound, {@code false} otherwise
     */
    public boolean isActionsPerMinuteAlertSoundEnabled() {
        return this.options.get(ScrOptions.ACTIONS_PER_MINUTE_ALERT_SOUND);
    }

    /**
     * @return {@code true} if the window sets the pointer speed, {@code false} otherwise
     */
    public boolean isMouseSensitivityEnabled() {
        return this.options.get(ScrOptions.MOUSE_SENSITIVITY_ENABLED);
    }

    /**
     * @return the Mouse Sensitivity {@code 0} to {@value #MAXIMUM_MOUSE_SENSITIVITY}, or {@link #SYSTEM_SENSITIVITY} without a value
     */
    public int getMouseSensitivity() {
        Integer sensitivity = this.options.find(ScrOptions.MOUSE_SENSITIVITY);

        return sensitivity == null ? SYSTEM_SENSITIVITY : sensitivity;
    }

    /**
     * @return {@code true} if Mouse Scaling is on, {@code false} otherwise
     */
    public boolean isMouseScaling() {
        return this.options.get(ScrOptions.MOUSE_SCALING);
    }

    /**
     * @return {@code true} if the cursor may be the platform pointer, {@code false} otherwise
     */
    public boolean isHardwareCursor() {
        return this.options.get(ScrOptions.HARDWARE_CURSOR);
    }
}
