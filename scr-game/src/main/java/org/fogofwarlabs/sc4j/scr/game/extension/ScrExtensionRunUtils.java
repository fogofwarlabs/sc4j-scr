package org.fogofwarlabs.sc4j.scr.game.extension;

import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.fogofwarlabs.sc4j.engine.mod.ModContext;
import org.fogofwarlabs.sc4j.engine.mod.ModRun;
import org.fogofwarlabs.sc4j.manifest.settings.SettingDefinition;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValues;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.SequencedSet;

/**
 * Calls the game and the simulation extensions that the jar of the running mod names ({@link ScrGameExtensionUtils},
 * {@link ScrSimulationExtensionUtils}) when a run of the mod opens, starts its client and closes ({@link ScrRunListener}): the game extensions
 * first, then the simulation extensions, each in the order of its service file; the close goes in reverse order. An extension that is both is
 * called once, as a game extension.
 */
public final class ScrExtensionRunUtils {
    private static final @NotNull List<@NotNull ScrRunListener> LISTENERS = collectListeners(ScrGameExtensionUtils.getExtensions(),
                                                                                             ScrSimulationExtensionUtils.getExtensions());

    /**
     * Collects the listeners of a run: the game extensions, then the simulation extensions, each instance once at its first place.
     *
     * @param gameExtensions       the game extensions
     * @param simulationExtensions the simulation extensions
     * @return the listeners in call order
     */
    static @NotNull List<@NotNull ScrRunListener> collectListeners(@NotNull List<? extends @NotNull ScrRunListener> gameExtensions,
                                                                   @NotNull List<? extends @NotNull ScrRunListener> simulationExtensions) {
        SequencedSet<ScrRunListener> listeners = new LinkedHashSet<>(gameExtensions);

        listeners.addAll(simulationExtensions);

        return List.copyOf(listeners);
    }

    /**
     * Collects the launch options the extensions declare ({@link ScrRunListener#getLaunchOptions()}).
     *
     * @return the launch options in call order of the extensions
     */
    public static @NotNull List<@NotNull SettingDefinition<?>> collectLaunchOptions() {
        List<SettingDefinition<?>> options = new ArrayList<>();

        for (ScrRunListener listener : LISTENERS) {
            options.addAll(listener.getLaunchOptions());
        }

        return options;
    }

    /**
     * Calls every extension when a run of the mod opens ({@link ScrRunListener#onRunOpened}). If an extension fails, the extensions called before
     * are closed in reverse order ({@link ScrRunListener#onRunClosed()}), their failures suppressed in the extension's failure.
     *
     * @param context the context of the run
     */
    public static void openRun(@NotNull ModContext context) {
        openRun(context, LISTENERS);
    }

    /**
     * Calls every listener when a run of the mod opens ({@link ScrRunListener#onRunOpened}), in list order. If a listener fails, the listeners
     * called before are closed in reverse order ({@link ScrRunListener#onRunClosed()}), their failures suppressed in the listener's failure.
     *
     * @param context   the context of the run
     * @param listeners the listeners
     */
    static void openRun(@NotNull ModContext context, @NotNull List<@NotNull ScrRunListener> listeners) {
        int opened = 0;

        try {
            for (ScrRunListener listener : listeners) {
                listener.onRunOpened(context);
                opened++;
            }
        } catch (RuntimeException | Error failure) {
            for (int index = opened - 1; index >= 0; index--) {
                try {
                    listeners.get(index).onRunClosed();
                } catch (RuntimeException exception) {
                    failure.addSuppressed(exception);
                }
            }

            throw failure;
        }
    }

    /**
     * Calls every extension when the client of the run starts ({@link ScrRunListener#onClientStarted}), in list order.
     *
     * @param run           the run
     * @param launchOptions the values of the launch options, those of the extensions included
     */
    public static void startClient(@NotNull ModRun run, @NotNull SettingValues launchOptions) {
        for (ScrRunListener listener : LISTENERS) {
            listener.onClientStarted(run, launchOptions);
        }
    }

    /**
     * Calls every extension when the run of the mod closes ({@link ScrRunListener#onRunClosed()}), in reverse order; the failure of an extension
     * is logged, and the extensions after it are still called.
     */
    public static void closeRun() {
        closeRun(LISTENERS);
    }

    /**
     * Calls every listener when the run of the mod closes ({@link ScrRunListener#onRunClosed()}), in reverse list order; the failure of a
     * listener is logged, and the listeners after it are still called.
     *
     * @param listeners the listeners
     */
    static void closeRun(@NotNull List<@NotNull ScrRunListener> listeners) {
        for (int index = listeners.size() - 1; index >= 0; index--) {
            IgnoreException.execute(
                    listeners.get(index)::onRunClosed
            );
        }
    }


    private ScrExtensionRunUtils() {
    }
}
