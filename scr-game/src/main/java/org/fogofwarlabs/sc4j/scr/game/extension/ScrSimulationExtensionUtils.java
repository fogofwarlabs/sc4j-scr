package org.fogofwarlabs.sc4j.scr.game.extension;

import org.fogofwarlabs.sc4j.engine.game.GameDefinition;
import org.fogofwarlabs.sc4j.scr.data.extension.ScrExtensionUtils;
import org.fogofwarlabs.sc4j.scr.game.save.NativeSaveLayout;
import org.fogofwarlabs.sc4j.scr.game.save.SaveGameFile;
import org.fogofwarlabs.sc4j.scr.game.save.SaveLayout;
import org.fogofwarlabs.sc4j.scr.game.session.PauseRule;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.state.GameSetup;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.ClassicMemorySource;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Extends the game definition with the {@link ScrSimulationExtension} implementations that the jar of the running mod names
 * ({@link ScrExtensionUtils#load}), creates their memory sources, simulation plugins, pause rules and saved-game layouts, and returns the slot
 * rule they set.
 */
public final class ScrSimulationExtensionUtils {
    private static final @NotNull List<@NotNull ScrSimulationExtension> EXTENSIONS = ScrExtensionUtils.load(ScrSimulationExtension.class);

    /**
     * @return the extensions in the order of the service file
     */
    static @NotNull List<@NotNull ScrSimulationExtension> getExtensions() {
        return EXTENSIONS;
    }


    /**
     * Extends a game definition with every extension ({@link ScrSimulationExtension#extendDefinition}), in extension order.
     *
     * @param definition the open definition builder, with the SC:R simulation and the content of the games registered
     */
    public static void extendDefinition(GameDefinition.@NotNull Builder definition) {
        for (ScrSimulationExtension extension : EXTENSIONS) {
            extension.extendDefinition(definition);
        }
    }

    /**
     * Creates the memory sources of the extensions for a game ({@link ScrSimulationExtension#createMemorySource}).
     *
     * @param game the game, attached and not yet initialized
     * @return the created memory sources in extension order, empty without any
     */
    public static @NotNull ClassicMemorySource @NotNull [] createMemorySources(@NotNull Game game) {
        List<ClassicMemorySource> sources = new ArrayList<>();

        for (ScrSimulationExtension extension : EXTENSIONS) {
            ClassicMemorySource source = extension.createMemorySource(game);

            if (source != null) {
                sources.add(source);
            }
        }

        return sources.toArray(new ClassicMemorySource[0]);
    }

    /**
     * Creates the simulation plugins of the extensions for a game ({@link ScrSimulationExtension#createPlugin}). If an extension fails, the
     * plugins created before are closed in reverse extension order ({@link ScrSimulationPlugin#close()}), and a failure of the closes is
     * suppressed in the extension's failure.
     *
     * @param game the game, attached and not yet initialized
     * @return the created plugins in extension order, or {@code null} if no extension created one
     */
    public static @Nullable ScrSimulationPlugins createPlugins(@NotNull Game game) {
        List<ScrSimulationPlugin> plugins = ScrPluginUtils.createAll(EXTENSIONS, extension -> extension.createPlugin(game), ScrSimulationPlugin::close);

        return plugins.isEmpty() ? null : new ScrSimulationPlugins(game, plugins.toArray(new ScrSimulationPlugin[0]));
    }

    /**
     * Creates the pause rule of a live game: that of the first extension that creates one ({@link ScrSimulationExtension#createPauseRule}).
     *
     * @param setup the creation inputs of the game, when its session starts
     * @return the created rule, or {@code null} if no extension creates one
     */
    public static @Nullable PauseRule createPauseRule(@NotNull GameSetup setup) {
        for (ScrSimulationExtension extension : EXTENSIONS) {
            PauseRule rule = extension.createPauseRule(setup);

            if (rule != null) {
                return rule;
            }
        }

        return null;
    }

    /**
     * Creates the layout a running game is saved in: that of the first extension that creates one ({@link ScrSimulationExtension#createSaveLayout}),
     * otherwise the native layout.
     *
     * @param game the running game
     * @return the created layout
     */
    public static @NotNull SaveLayout createSaveLayout(@NotNull Game game) {
        for (ScrSimulationExtension extension : EXTENSIONS) {
            SaveLayout layout = extension.createSaveLayout(game);

            if (layout != null) {
                return layout;
            }
        }

        return new NativeSaveLayout();
    }

    /**
     * Finds the layout of the saved-game files with a format mark: the native layout for {@link SaveGameFile#FORMAT_MARK}, otherwise that of the
     * first extension that finds one ({@link ScrSimulationExtension#findSaveLayout}).
     *
     * @param formatMark the plain DWORD after the file's banner
     * @return the layout of the files with the mark, or {@code null} if neither the native layout nor an extension has the mark
     */
    public static @Nullable SaveLayout findSaveLayout(int formatMark) {
        if (formatMark == SaveGameFile.FORMAT_MARK) {
            return new NativeSaveLayout();
        }

        for (ScrSimulationExtension extension : EXTENSIONS) {
            SaveLayout layout = extension.findSaveLayout(formatMark);

            if (layout != null) {
                return layout;
            }
        }

        return null;
    }

    /**
     * Returns whether an extension allows computers in the player slots a Use Map Settings map leaves to humans
     * ({@link ScrSimulationExtension#allowsComputersInHumanSlots()}).
     *
     * @return {@code true} if an extension allows them, {@code false} otherwise
     */
    public static boolean allowsComputersInHumanSlots() {
        return EXTENSIONS.stream().anyMatch(ScrSimulationExtension::allowsComputersInHumanSlots);
    }

    /**
     * Returns whether the running mod names a simulation extension, which makes it a mod with an identity of its own
     * ({@link ScrSimulationExtension}).
     *
     * @return {@code true} if the running mod names a simulation extension, {@code false} otherwise
     */
    public static boolean hasExtensions() {
        return !EXTENSIONS.isEmpty();
    }

    private ScrSimulationExtensionUtils() {
    }
}
