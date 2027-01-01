package org.fogofwarlabs.sc4j.scr.client.configuration;

import org.fogofwarlabs.sc4j.base.file.LocalFile;
import org.fogofwarlabs.sc4j.engine.mod.JoinTarget;
import org.fogofwarlabs.sc4j.engine.mod.LaunchRequest;
import org.fogofwarlabs.sc4j.engine.mod.ReplayRequest;
import org.fogofwarlabs.sc4j.manifest.settings.EngineSettings;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingArgumentsUtils;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValues;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValuesException;
import org.fogofwarlabs.sc4j.scr.game.replay.ScrReplayFormat;
import org.fogofwarlabs.sc4j.scr.net.test.TestModAccess;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Creates the client's options from command line arguments as a client run does: the runtime's {@code --replay <file>} becomes the replay of
 * the launch request, its {@code --input-script <file>} the launch request's input script, its {@code --control <port>} opens a
 * control port, its {@code --join <address>} joins a LAN game and its {@code --hidden} hides the window; the other arguments are read against the
 * launch options schema and its aliases ({@link ScrLaunchOptions#SCHEMA}, {@link ScrLaunchOptions#ALIASES}). The run's options come from a store
 * of saved option values.
 */
public final class ClientLaunchScenario {
    private static final @NotNull String REPLAY_OPTION = "--replay";
    private static final @NotNull String INPUT_SCRIPT_OPTION = "--input-script";
    private static final @NotNull String CONTROL_OPTION = "--control";
    private static final @NotNull String JOIN_OPTION = "--join";
    private static final @NotNull String HIDDEN_OPTION = "--hidden";

    /**
     * Creates the client's folders in the files of the mod whose storage folder is given.
     *
     * @param storage the mod's storage folder
     * @return the created {@link InstallLayout} instance
     */
    public static @NotNull InstallLayout createLayout(@NotNull Path storage) {
        return InstallLayout.of(TestModAccess.createAllowing(storage).getFiles());
    }

    /**
     * Creates the store of a run whose options hold saved values, with the default engine settings.
     *
     * @param saved the saved option values by name
     * @return the created {@link OptionStore} instance
     * @throws SettingValuesException if a value does not pass the options schema
     */
    public static @NotNull OptionStore createStore(@NotNull Map<String, ?> saved) throws SettingValuesException {
        return new OptionStore(SettingValues.resolve(ScrOptions.SCHEMA, saved), SettingValues.ofDefaults(EngineSettings.SCHEMA));
    }

    /**
     * Creates the options of a client without a run whose storage folder is the working directory.
     *
     * @param arguments the command line arguments
     * @return the created {@link ClientOptions} instance
     * @throws SettingValuesException if an argument is no launch option or a value fails its option's checks
     */
    public static @NotNull ClientOptions createOptions(@NotNull String @NotNull ... arguments) throws SettingValuesException {
        return createOptions(createLayout(Path.of("")), null, arguments);
    }

    /**
     * Creates the options of a client in given folders.
     *
     * @param layout    the client's folders
     * @param run       the store of the run's options and engine settings, or {@code null} for a client without a run
     * @param arguments the command line arguments
     * @return the created {@link ClientOptions} instance
     * @throws SettingValuesException if an argument is no launch option or a value fails its option's checks
     */
    public static @NotNull ClientOptions createOptions(@NotNull InstallLayout layout, @Nullable OptionStore run,
                                                       @NotNull String @NotNull ... arguments) throws SettingValuesException {
        List<String> optionArguments = new ArrayList<>(List.of(arguments));
        String replay = takeOption(optionArguments, REPLAY_OPTION);
        String inputScript = takeOption(optionArguments, INPUT_SCRIPT_OPTION);
        String controlPort = takeOption(optionArguments, CONTROL_OPTION);
        String join = takeOption(optionArguments, JOIN_OPTION);
        LaunchRequest request = new LaunchRequest.Builder()
                .setReplay(replay == null ? null : new ReplayRequest(LocalFile.of(Path.of(replay)), new ScrReplayFormat(null)))
                .setInputScript(inputScript == null ? null : Path.of(inputScript))
                .setControlPort(controlPort == null ? null : Integer.valueOf(controlPort))
                .setJoin(join == null ? null : JoinTarget.parse(join))
                .setHidden(optionArguments.remove(HIDDEN_OPTION))
                .build();

        Map<String, Object> values = SettingArgumentsUtils.parse(ScrLaunchOptions.SCHEMA, ScrLaunchOptions.ALIASES, optionArguments);
        SettingValues launchOptions = SettingValues.resolve(ScrLaunchOptions.SCHEMA, values);

        return ClientOptions.create(launchOptions, request, layout, run);
    }

    /**
     * Removes an option and its value from the arguments.
     *
     * @param arguments the arguments, without the option afterwards
     * @param option    the option
     * @return the value, or {@code null} if the option is not given
     */
    private static @Nullable String takeOption(@NotNull List<@NotNull String> arguments, @NotNull String option) {
        int index = arguments.indexOf(option);

        if (index < 0) {
            return null;
        }

        arguments.remove(index);

        return arguments.remove(index);
    }

    private ClientLaunchScenario() {
    }
}
