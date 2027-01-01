package org.fogofwarlabs.sc4j.scr.game.extension;

import org.fogofwarlabs.sc4j.engine.mod.ModContext;
import org.fogofwarlabs.sc4j.engine.mod.ModRun;
import org.fogofwarlabs.sc4j.manifest.settings.SettingDefinition;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValues;
import org.fogofwarlabs.sc4j.scr.data.extension.ScrExtensionUtils;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Receives the opening, the client start and the closing of a run of the SC:R mod, and declares launch options of the client. An extension keeps
 * what the games of the run share between the calls and gives its plugins the run's work scope. The game and the simulation extensions are the
 * listeners ({@link ScrGameExtension}, {@link ScrSimulationExtension}), which {@link ScrExtensionRunUtils} calls. The methods do nothing by default.
 * <ul>
 *     <li>Scope: the run of the mod, which is open before its first game is created and closes after its last.</li>
 *     <li>Lifetime: one instance per loaded mod ({@link ScrExtensionUtils#load}). A run opens once and closes once if it opened; a task starts no
 *     client.</li>
 *     <li>Thread: the thread that loads, starts and closes the mod.</li>
 *     <li>Several extensions: the game extensions are called first, then the simulation extensions, each in extension order; the closing goes in
 *     reverse order. An extension that is both is called once, as a game extension.</li>
 * </ul>
 */
public interface ScrRunListener {
    /**
     * Declares launch options of the mod behind the client's own. The method is called when the mod registers its client and when the client
     * reads the options, before the run opens as well, and returns the same options each time. The values reach every listener when the client
     * starts ({@link #onClientStarted}).
     *
     * @return the launch options, whose names differ from those of the client and of the other extensions
     */
    default @NotNull List<@NotNull SettingDefinition<?>> getLaunchOptions() {
        return List.of();
    }

    /**
     * Called once when a run of the mod opens, before the run creates a game. The tasks and threads that the extension and its plugins start
     * for the run belong in the run's work scope, which closes after the run.
     *
     * @param context the context of the run
     */
    default void onRunOpened(@NotNull ModContext context) {
    }

    /**
     * Called once when the client of the run starts, before it creates a game. A task starts no client.
     *
     * @param run           the run
     * @param launchOptions the values of the launch options, those of the listeners included ({@link #getLaunchOptions()})
     */
    default void onClientStarted(@NotNull ModRun run, @NotNull SettingValues launchOptions) {
    }

    /**
     * Called once when the run of the mod closes, after its games and before its work scope closes.
     */
    default void onRunClosed() {
    }
}
