package org.fogofwarlabs.sc4j.scr.game.extension;

import org.fogofwarlabs.sc4j.scr.data.extension.ScrExtensionUtils;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Creates the plugins of the {@link ScrGameExtension} implementations that the jar of the running mod names ({@link ScrExtensionUtils#load}).
 */
public final class ScrGameExtensionUtils {
    private static final @NotNull List<@NotNull ScrGameExtension> EXTENSIONS = ScrExtensionUtils.load(ScrGameExtension.class);

    /**
     * @return the extensions in the order of the service file
     */
    static @NotNull List<@NotNull ScrGameExtension> getExtensions() {
        return EXTENSIONS;
    }


    /**
     * Creates the plugins of the extensions for a game ({@link ScrGameExtension#createPlugin}). If an extension fails, the plugins created before
     * are closed in reverse extension order ({@link ScrGamePlugin#close()}), and a failure of the closes is suppressed in the extension's failure.
     *
     * @param game the game, attached and not yet initialized
     * @return the created plugins, {@link ScrGamePlugins#NONE} if no extension created one
     */
    public static @NotNull ScrGamePlugins createPlugins(@NotNull Game game) {
        List<ScrGamePlugin> plugins = ScrPluginUtils.createAll(EXTENSIONS, extension -> extension.createPlugin(game), ScrGamePlugin::close);

        return plugins.isEmpty() ? ScrGamePlugins.NONE : new ScrGamePlugins(plugins.toArray(new ScrGamePlugin[0]));
    }

    private ScrGameExtensionUtils() {
    }
}
