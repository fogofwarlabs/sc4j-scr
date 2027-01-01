package org.fogofwarlabs.sc4j.scr.client.extension;

import org.fogofwarlabs.sc4j.engine.app.control.ClientControl;
import org.fogofwarlabs.sc4j.engine.client.console.ConsoleCommand;
import org.fogofwarlabs.sc4j.engine.client.console.ConsoleCommandRegistry;
import org.fogofwarlabs.sc4j.engine.script.inspector.ScriptInspector;
import org.fogofwarlabs.sc4j.engine.script.inspector.ScriptInspectorDomain;
import org.fogofwarlabs.sc4j.engine.script.inspector.ScriptInspectorParameterException;
import org.fogofwarlabs.sc4j.engine.script.inspector.ScriptInspectorRequest;
import org.fogofwarlabs.sc4j.manifest.settings.SettingDefinition;
import org.fogofwarlabs.sc4j.manifest.settings.StringSetting;
import org.fogofwarlabs.sc4j.manifest.text.LocalizedText;
import org.fogofwarlabs.sc4j.scr.data.resource.dialog.ScrDialogControlUtils;
import org.fogofwarlabs.sc4j.scr.data.resource.dialog.ScrDialogImportUtils;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrLocalClient;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrSimulationExtension;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Supplier;

/**
 * A client and simulation extension of the tests, named by the service files of the tests, that gives one keyed text in English and Korean,
 * registers one command, adds one function to a control, declares one launch option and creates no text presenter and no plugin.
 */
public final class TextGivingClientExtension implements ScrClientExtension, ScrSimulationExtension {
    /**
     * The key of the text the extension gives.
     */
    public static final @NotNull String TEXT_KEY = "test.leave";
    /**
     * The English text.
     */
    public static final @NotNull String ENGLISH_TEXT = "Leave";
    /**
     * The Korean text.
     */
    public static final @NotNull String KOREAN_TEXT = "나가기";

    /**
     * The name of the command the extension registers.
     */
    public static final @NotNull String COMMAND_NAME = "/testgame";
    /**
     * The reply of the command while no game runs.
     */
    public static final @NotNull String NO_GAME_REPLY = "No game.";

    /**
     * The launch option the extension declares.
     */
    public static final @NotNull StringSetting LAUNCH_OPTION = new StringSetting("test-option", LocalizedText.of(Map.of("en", "Test option")), null,
                                                                                 false, null, null, null);

    /**
     * The name of the control domain and of the script object with the function {@link #FRAME_FUNCTION}.
     */
    public static final @NotNull String CONTROL_NAME = "TestGame";
    /**
     * The function that returns the frame of the game as the property {@link #FRAME_PROPERTY} of the domain's answer or as the script value.
     */
    public static final @NotNull String FRAME_FUNCTION = "getFrame";
    public static final @NotNull String FRAME_PROPERTY = "frame";
    /**
     * The frame without a game.
     */
    public static final int NO_FRAME = -1;

    private static final @NotNull String GAME_REPLY = "A game.";
    private static final @NotNull String KOREAN_LANGUAGE = "ko";

    /**
     * Answers the requests of the domain {@link #CONTROL_NAME}.
     */
    private static final class FrameDomain implements ScriptInspectorDomain {
        private final @NotNull Supplier<@Nullable ScrLocalClient> localClient;

        private FrameDomain(@NotNull Supplier<@Nullable ScrLocalClient> localClient) {
            this.localClient = localClient;
        }

        /**
         * @return the name of the domain, the text before the dot of its methods and events
         */
        @Override
        public @NotNull String getName() {
            return CONTROL_NAME;
        }

        /**
         * Handles a request on the thread that calls {@link ScriptInspector#runRequests()}, never within a pause of the debugger. The requests of
         * a connection are handled in the order in which they were sent. The request may be answered later and from any thread.
         * A {@link RuntimeException} other than {@link ScriptInspectorParameterException} is logged and answered with an error that has its message.
         *
         * @param request the request
         */
        @Override
        public void handleRequest(@NotNull ScriptInspectorRequest request) {
            if (request.getMethod().equals(FRAME_FUNCTION)) {
                request.reply(Map.of(FRAME_PROPERTY, getFrame(this.localClient)));
            } else {
                request.failUnknownMethod();
            }
        }
    }

    private static int getFrame(@NotNull Supplier<@Nullable ScrLocalClient> localClient) {
        ScrLocalClient client = localClient.get();

        return client == null ? NO_FRAME : client.getGame().getCurrentFrame();
    }


    private int controlRegistrations;

    /**
     * Creates a {@link TextGivingClientExtension} instance.
     */
    public TextGivingClientExtension() {
        this.controlRegistrations = 0;
    }

    /**
     * @return the number of calls of {@link #registerControlFunctions}
     */
    public int getControlRegistrations() {
        return this.controlRegistrations;
    }


    /**
     * Finds a keyed text of the mod in a language, such as the text of a control that a dialog overlay of the mod adds ({@link ScrDialogImportUtils})
     * and names by its key ({@link ScrDialogControlUtils#getModTextKey}). The client requests a key that its installed keyed text tables lack, each
     * time it shows the text; the method is called on the extensions in extension order until one returns a text.
     * <p>
     * A text whose first character is its hotkey marks the hotkey's letter with the code {@code 0x04}, as the installed page strings do
     * ({@code l<04>L<01>eave}); a text without the mark has no hotkey.
     * <p>
     * Gives the text of {@link #TEXT_KEY} only, without a hotkey mark.
     *
     * @param key    the text key
     * @param target the text language of the client
     * @return the Korean text for Korean, the English text otherwise, or {@code null} for another key
     */
    @Override
    public @Nullable String findText(@NotNull String key, @NotNull Locale target) {
        if (!TEXT_KEY.equals(key)) {
            return null;
        }

        return KOREAN_LANGUAGE.equals(target.getLanguage()) ? KOREAN_TEXT : ENGLISH_TEXT;
    }

    /**
     * Registers slash commands of the mod behind the client's own, once, when the client starts. A command runs on the thread that runs and
     * draws the game, in the glue screens as well, where no game runs.
     * <p>
     * Registers {@link #COMMAND_NAME}, which reports whether a game runs.
     *
     * @param registry    the slash commands of the client
     * @param localClient supplies the local client of the running game, live or a replay, or {@code null} while none runs
     */
    @Override
    public void registerCommands(@NotNull ConsoleCommandRegistry registry, @NotNull Supplier<@Nullable ScrLocalClient> localClient) {
        registry.register(ConsoleCommand.of(COMMAND_NAME, "", "tell whether a game runs")
                                        .whenEmpty("tell whether a game runs", arguments -> localClient.get() == null ? NO_GAME_REPLY : GAME_REPLY));
    }

    /**
     * Registers functions of the mod at the control of the client, with which an external program controls it: script functions
     * ({@link ClientControl#addConsoleApi}) and protocol domains ({@link ClientControl#addDomain}). Called once, when the client starts with a
     * control, after the client registered its own functions; not called without a control.
     * <p>
     * Registers {@link #FRAME_FUNCTION} as a script function and as a method of a domain.
     *
     * @param control     the control of the client
     * @param localClient supplies the local client of the running game, live or a replay, or that of the last game until the next one is loaded, or {@code null} without an open game
     */
    @Override
    public void registerControlFunctions(@NotNull ClientControl control, @NotNull Supplier<@Nullable ScrLocalClient> localClient) {
        this.controlRegistrations++;

        control.addDomain(new FrameDomain(localClient));
        control.addConsoleApi(definition -> definition.createNamespace(CONTROL_NAME).defineFunction(FRAME_FUNCTION, 0, call -> getFrame(localClient)));
    }

    /**
     * Declares launch options of the mod behind the client's own. The method is called when the mod registers its client and when the client
     * reads the options, before the run opens as well, and returns the same options each time. The values reach every listener when the client
     * starts ({@link #onClientStarted}).
     *
     * @return {@link #LAUNCH_OPTION}
     */
    @Override
    public @NotNull List<@NotNull SettingDefinition<?>> getLaunchOptions() {
        return List.of(LAUNCH_OPTION);
    }
}
