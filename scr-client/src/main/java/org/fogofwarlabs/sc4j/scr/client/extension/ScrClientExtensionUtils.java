package org.fogofwarlabs.sc4j.scr.client.extension;

import org.fogofwarlabs.sc4j.base.file.LocalFolder;
import org.fogofwarlabs.sc4j.engine.app.control.ClientControl;
import org.fogofwarlabs.sc4j.engine.client.console.ConsoleCommandRegistry;
import org.fogofwarlabs.sc4j.engine.mod.ModContext;
import org.fogofwarlabs.sc4j.scr.data.extension.ScrExtensionUtils;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrLocalClient;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;

/**
 * Creates the text presenter, finds the texts, returns the chat key rule and registers the slash commands and the control functions of the
 * {@link ScrClientExtension} implementations that the jar of the running mod names ({@link ScrExtensionUtils#load}).
 */
public final class ScrClientExtensionUtils {
    private static final @NotNull List<@NotNull ScrClientExtension> EXTENSIONS = ScrExtensionUtils.load(ScrClientExtension.class);

    /**
     * Creates the text presenter of the client: that of the first extension that creates one ({@link ScrClientExtension#createTextPresenter}).
     *
     * @param context      the context of the mod
     * @param installation the folder of the SC:R installation, which the client opened
     * @return the created presenter, or {@link ScrTextPresenter#UNCHANGED} when no extension creates one
     */
    public static @NotNull ScrTextPresenter createTextPresenter(@NotNull ModContext context, @NotNull LocalFolder installation) {
        for (ScrClientExtension extension : EXTENSIONS) {
            ScrTextPresenter presenter = extension.createTextPresenter(context, installation);

            if (presenter != null) {
                return presenter;
            }
        }

        return ScrTextPresenter.UNCHANGED;
    }

    /**
     * Finds a keyed text of the mod in a language: that of the first extension that has one ({@link ScrClientExtension#findText}).
     *
     * @param key    the text key
     * @param target the text language of the client
     * @return the text, or {@code null} when no extension has one
     */
    public static @Nullable String findText(@NotNull String key, @NotNull Locale target) {
        for (ScrClientExtension extension : EXTENSIONS) {
            String text = extension.findText(key, target);

            if (text != null) {
                return text;
            }
        }

        return null;
    }

    /**
     * Returns whether an extension lets the open chat line take the caret keys ({@link ScrClientExtension#allowsChatCaretKeys()}).
     *
     * @return {@code true} if an extension allows them, {@code false} otherwise
     */
    public static boolean allowsChatCaretKeys() {
        return EXTENSIONS.stream().anyMatch(ScrClientExtension::allowsChatCaretKeys);
    }

    /**
     * Registers the slash commands of every extension in extension order ({@link ScrClientExtension#registerCommands}).
     *
     * @param registry    the slash commands of the client
     * @param localClient supplies the local client of the running game, live or a replay, or {@code null} while none runs
     */
    public static void registerCommands(@NotNull ConsoleCommandRegistry registry, @NotNull Supplier<@Nullable ScrLocalClient> localClient) {
        for (ScrClientExtension extension : EXTENSIONS) {
            extension.registerCommands(registry, localClient);
        }
    }

    /**
     * Registers the control functions of every extension in extension order ({@link ScrClientExtension#registerControlFunctions}).
     *
     * @param control     the control of the client
     * @param localClient supplies the local client of the running game, live or a replay, or that of the last game until the next one is loaded, or {@code null} without an open game
     */
    public static void registerControlFunctions(@NotNull ClientControl control, @NotNull Supplier<@Nullable ScrLocalClient> localClient) {
        for (ScrClientExtension extension : EXTENSIONS) {
            extension.registerControlFunctions(control, localClient);
        }
    }

    private ScrClientExtensionUtils() {
    }
}
