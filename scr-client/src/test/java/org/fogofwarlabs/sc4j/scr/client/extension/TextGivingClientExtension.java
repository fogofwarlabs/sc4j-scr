package org.fogofwarlabs.sc4j.scr.client.extension;

import org.fogofwarlabs.sc4j.engine.client.console.ConsoleCommand;
import org.fogofwarlabs.sc4j.engine.client.console.ConsoleCommandRegistry;
import org.fogofwarlabs.sc4j.manifest.settings.SettingDefinition;
import org.fogofwarlabs.sc4j.manifest.settings.StringSetting;
import org.fogofwarlabs.sc4j.manifest.text.LocalizedText;
import org.fogofwarlabs.sc4j.scr.client.configuration.ScrLaunchOptions;
import org.fogofwarlabs.sc4j.scr.client.world.ScrPresentation;
import org.fogofwarlabs.sc4j.scr.data.resource.dialog.ScrDialogControlUtils;
import org.fogofwarlabs.sc4j.scr.data.resource.dialog.ScrDialogImportUtils;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrRunListener;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Supplier;

/**
 * A client extension of the tests, named by the service file of the tests, that gives one keyed text in English and Korean, registers one command,
 * declares one launch option and creates no text presenter.
 */
public final class TextGivingClientExtension implements ScrClientExtension {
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

    private static final @NotNull String GAME_REPLY = "A game.";
    private static final @NotNull String KOREAN_LANGUAGE = "ko";

    /**
     * Creates a {@link TextGivingClientExtension} instance.
     */
    public TextGivingClientExtension() {
    }

    /**
     * Finds a keyed text of the mod in a language, such as the text of a control that a dialog overlay of the mod adds
     * ({@link ScrDialogImportUtils}) and names by its key
     * ({@link ScrDialogControlUtils#getModTextKey}). The client asks for a key that its
     * installed keyed text tables lack, each time it shows the text; the extensions are asked in extension order until one has the text.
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
     * Registers {@link #COMMAND_NAME}, which tells whether a game runs.
     *
     * @param registry the slash commands of the client
     * @param game     supplies the presentation state of the running game, live or a replay, or {@code null} while none runs
     */
    @Override
    public void registerCommands(@NotNull ConsoleCommandRegistry registry, @NotNull Supplier<@Nullable ScrPresentation> game) {
        registry.register(ConsoleCommand.of(COMMAND_NAME, "", "tell whether a game runs")
                                        .whenEmpty("tell whether a game runs", arguments -> game.get() == null ? NO_GAME_REPLY : GAME_REPLY));
    }

    /**
     * Declares launch options of the mod behind the client's own ({@link ScrLaunchOptions#SCHEMA}), once, when the mod registers its client. The
     * game and simulation extensions get their values when the client starts ({@link ScrRunListener#onClientStarted}).
     *
     * @return {@link #LAUNCH_OPTION}
     */
    @Override
    public @NotNull List<@NotNull SettingDefinition<?>> getLaunchOptions() {
        return List.of(LAUNCH_OPTION);
    }
}
