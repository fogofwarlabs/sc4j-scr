package org.fogofwarlabs.sc4j.scr.client.extension;

import org.fogofwarlabs.sc4j.base.file.LocalFolder;
import org.fogofwarlabs.sc4j.engine.app.control.ClientControl;
import org.fogofwarlabs.sc4j.engine.client.console.ConsoleCommandRegistry;
import org.fogofwarlabs.sc4j.engine.mod.ModContext;
import org.fogofwarlabs.sc4j.scr.data.extension.ScrExtensionUtils;
import org.fogofwarlabs.sc4j.scr.data.resource.dialog.ScrDialogControlUtils;
import org.fogofwarlabs.sc4j.scr.data.resource.dialog.ScrDialogImportUtils;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrLocalClient;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;
import java.util.function.Supplier;

/**
 * Extends the client of the SC:R mod: how it shows map texts and the texts of other players, the texts of the mod's own dialog controls, the
 * keys its chat line takes, its slash commands and the functions of its control. A mod built from the SC:R mod's sources adds an implementation
 * with a public no-argument constructor and names it in the resource
 * {@code META-INF/services/org.fogofwarlabs.sc4j.scr.client.extension.ScrClientExtension} of its jar. The SC:R mod itself names none.
 * <ul>
 *     <li>Scope: the client of the run, its screens and its games.</li>
 *     <li>Lifetime: one instance per loaded mod ({@link ScrExtensionUtils#load}). The presenter is created when the mod registers its client, the
 *     commands and the control functions are registered when the client starts, and the texts and the chat keys are requested while the client runs.</li>
 *     <li>Thread: the thread that loads the mod for the presenter, and the client's user interface thread for the rest.</li>
 *     <li>Several extensions: the first presenter and the first text of a key in extension order apply. One extension is enough to allow the
 *     caret keys. The commands and the control functions of all are registered in extension order.</li>
 * </ul>
 */
public interface ScrClientExtension {
    /**
     * Creates the presenter of the client's texts, once, when the mod registers its client.
     *
     * @param context      the context of the mod, with its settings and the run's translator
     * @param installation the folder of the SC:R installation, which the client opened
     * @return the created presenter, or {@code null} if the extension does not change how texts are shown
     */
    default @Nullable ScrTextPresenter createTextPresenter(@NotNull ModContext context, @NotNull LocalFolder installation) {
        return null;
    }

    /**
     * Finds a keyed text of the mod in a language, such as the text of a control that a dialog overlay of the mod adds ({@link ScrDialogImportUtils})
     * and names by its key ({@link ScrDialogControlUtils#getModTextKey}). The client requests a key that its installed keyed text tables lack, each
     * time it shows the text; the method is called on the extensions in extension order until one returns a text.
     * <p>
     * A text whose first character is its hotkey marks the hotkey's letter with the code {@code 0x04}, as the installed page strings do
     * ({@code l<04>L<01>eave}); a text without the mark has no hotkey.
     *
     * @param key    the text key
     * @param target the text language of the client
     * @return the text, or {@code null} if the extension has none for the key
     */
    default @Nullable String findText(@NotNull String key, @NotNull Locale target) {
        return null;
    }

    /**
     * Returns whether the open chat line takes the caret keys as an edit control does: Left and Right move the caret by one character, Home and
     * End to the start and the end, and Shift held extends the selection. A caret key the chat line takes does not scroll the map until it is
     * released. When no extension allows them, the chat line leaves these keys to the map's key scroll as in the SC:R mod; the extension
     * answers the same every time.
     *
     * @return {@code true} if the chat line takes the caret keys, {@code false} otherwise
     */
    default boolean allowsChatCaretKeys() {
        return false;
    }

    /**
     * Registers slash commands of the mod behind the client's own, once, when the client starts. A command runs on the thread that runs and
     * draws the game, in the glue screens as well, where no game runs.
     *
     * @param registry    the slash commands of the client
     * @param localClient supplies the local client of the running game, live or a replay, or {@code null} while none runs
     */
    default void registerCommands(@NotNull ConsoleCommandRegistry registry, @NotNull Supplier<@Nullable ScrLocalClient> localClient) {
    }

    /**
     * Registers functions of the mod at the control of the client, with which an external program controls it: script functions
     * ({@link ClientControl#addConsoleApi}) and protocol domains ({@link ClientControl#addDomain}). Called once, when the client starts with a
     * control, after the client registered its own functions; not called without a control.
     *
     * @param control     the control of the client
     * @param localClient supplies the local client of the running game, live or a replay, or that of the last game until the next one is loaded, or {@code null} without an open game
     */
    default void registerControlFunctions(@NotNull ClientControl control, @NotNull Supplier<@Nullable ScrLocalClient> localClient) {
    }
}
