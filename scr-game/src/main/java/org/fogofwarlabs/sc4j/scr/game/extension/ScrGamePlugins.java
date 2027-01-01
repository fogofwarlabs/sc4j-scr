package org.fogofwarlabs.sc4j.scr.game.extension;

import org.jetbrains.annotations.NotNull;

import java.util.Arrays;
import java.util.function.IntFunction;

/**
 * The game plugins of one game ({@link ScrGameExtensionUtils#createPlugins}): all of them, and those of each role, each in extension order. A
 * plugin has a role if its class implements the interface of the role; a plugin with several roles is in the plugins of each.
 * <p>
 * {@link ScrGamePluginSystem} creates and closes the plugins and holds their state in the game snapshot.
 */
public final class ScrGamePlugins {
    /**
     * The game plugins of a game without any.
     */
    static final @NotNull ScrGamePlugins NONE = new ScrGamePlugins(new ScrGamePlugin[0]);

    private static <T extends ScrGamePlugin> @NotNull T @NotNull [] select(@NotNull ScrGamePlugin @NotNull [] plugins, @NotNull Class<T> role,
                                                                           @NotNull IntFunction<@NotNull T @NotNull []> createArray) {
        return Arrays.stream(plugins).filter(role::isInstance).toArray(createArray);
    }


    private final @NotNull ScrGamePlugin @NotNull [] plugins;

    private final @NotNull ScrInputPlugin @NotNull [] inputPlugins;
    private final @NotNull ScrImagePlugin @NotNull [] imagePlugins;
    private final @NotNull ScrTerrainPlugin @NotNull [] terrainPlugins;
    private final @NotNull ScrConsolePlugin @NotNull [] consolePlugins;
    private final @NotNull ScrOverlayPlugin @NotNull [] overlayPlugins;
    private final @NotNull ScrSoundPlugin @NotNull [] soundPlugins;
    private final @NotNull ScrMessagePlugin @NotNull [] messagePlugins;
    private final @NotNull ScrWaitDialogPlugin @NotNull [] waitDialogPlugins;
    private final @NotNull ScrTriggerPlugin @NotNull [] triggerPlugins;

    /**
     * Creates a {@link ScrGamePlugins} instance.
     *
     * @param plugins the plugins in extension order
     */
    ScrGamePlugins(@NotNull ScrGamePlugin @NotNull [] plugins) {
        this.plugins = plugins;

        this.inputPlugins      = select(plugins, ScrInputPlugin.class, ScrInputPlugin[]::new);
        this.imagePlugins      = select(plugins, ScrImagePlugin.class, ScrImagePlugin[]::new);
        this.terrainPlugins    = select(plugins, ScrTerrainPlugin.class, ScrTerrainPlugin[]::new);
        this.consolePlugins    = select(plugins, ScrConsolePlugin.class, ScrConsolePlugin[]::new);
        this.overlayPlugins    = select(plugins, ScrOverlayPlugin.class, ScrOverlayPlugin[]::new);
        this.soundPlugins      = select(plugins, ScrSoundPlugin.class, ScrSoundPlugin[]::new);
        this.messagePlugins    = select(plugins, ScrMessagePlugin.class, ScrMessagePlugin[]::new);
        this.waitDialogPlugins = select(plugins, ScrWaitDialogPlugin.class, ScrWaitDialogPlugin[]::new);
        this.triggerPlugins    = select(plugins, ScrTriggerPlugin.class, ScrTriggerPlugin[]::new);
    }

    /**
     * @return the plugins in extension order; the array is shared and must not be changed
     */
    public @NotNull ScrGamePlugin @NotNull [] getPlugins() {
        return this.plugins;
    }

    /**
     * @return the plugins that receive the local input, in extension order; the array is shared and must not be changed
     */
    public @NotNull ScrInputPlugin @NotNull [] getInputPlugins() {
        return this.inputPlugins;
    }

    /**
     * @return the plugins that replace the graphics of sprite images, in extension order; the array is shared and must not be changed
     */
    public @NotNull ScrImagePlugin @NotNull [] getImagePlugins() {
        return this.imagePlugins;
    }

    /**
     * @return the plugins that replace the drawn terrain, in extension order; the array is shared and must not be changed
     */
    public @NotNull ScrTerrainPlugin @NotNull [] getTerrainPlugins() {
        return this.terrainPlugins;
    }

    /**
     * @return the plugins that change the console, in extension order; the array is shared and must not be changed
     */
    public @NotNull ScrConsolePlugin @NotNull [] getConsolePlugins() {
        return this.consolePlugins;
    }

    /**
     * @return the plugins that draw over the game, in extension order; the array is shared and must not be changed
     */
    public @NotNull ScrOverlayPlugin @NotNull [] getOverlayPlugins() {
        return this.overlayPlugins;
    }

    /**
     * @return the plugins that replace sound files, in extension order; the array is shared and must not be changed
     */
    public @NotNull ScrSoundPlugin @NotNull [] getSoundPlugins() {
        return this.soundPlugins;
    }

    /**
     * @return the plugins that replace message texts, in extension order; the array is shared and must not be changed
     */
    public @NotNull ScrMessagePlugin @NotNull [] getMessagePlugins() {
        return this.messagePlugins;
    }

    /**
     * @return the plugins that change the waiting-for-players dialog, in extension order; the array is shared and must not be changed
     */
    public @NotNull ScrWaitDialogPlugin @NotNull [] getWaitDialogPlugins() {
        return this.waitDialogPlugins;
    }

    /**
     * @return the plugins that observe the map's triggers, in extension order; the array is shared and must not be changed
     */
    public @NotNull ScrTriggerPlugin @NotNull [] getTriggerPlugins() {
        return this.triggerPlugins;
    }
}
