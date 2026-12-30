package org.fogofwarlabs.sc4j.scr.client.extension;

import org.fogofwarlabs.sc4j.base.file.LocalFolder;
import org.fogofwarlabs.sc4j.engine.client.console.ConsoleCommandRegistry;
import org.fogofwarlabs.sc4j.engine.mod.ModContext;
import org.fogofwarlabs.sc4j.manifest.settings.SettingDefinition;
import org.fogofwarlabs.sc4j.manifest.settings.SettingsSchema;
import org.fogofwarlabs.sc4j.scr.client.configuration.ScrLaunchOptions;
import org.fogofwarlabs.sc4j.scr.client.world.ScrPresentation;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.ServiceLoader;
import java.util.function.Supplier;

/**
 * Creates the text presenter, finds the texts, asks the slot and chat key rules, registers the slash commands and lists the launch options of the
 * {@link ScrClientExtension} implementations that the jar of the running mod names. They are found once per class loader, with the class
 * loader of {@link ScrClientExtension}; a mod jar in its own class loader finds its own implementations.
 */
public final class ScrClientExtensionUtils {
    private static final @NotNull List<@NotNull ScrClientExtension> EXTENSIONS = ServiceLoader.load(ScrClientExtension.class,
                                                                                                    ScrClientExtension.class.getClassLoader())
                                                                                              .stream()
                                                                                              .map(ServiceLoader.Provider::get)
                                                                                              .toList();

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
     * Tells whether an extension lets the single-player create screen offer computers in the human slots of a Use Map Settings map
     * ({@link ScrClientExtension#allowsComputersInHumanSlots()}).
     *
     * @return {@code true} if an extension allows them, {@code false} otherwise
     */
    public static boolean allowsComputersInHumanSlots() {
        return EXTENSIONS.stream().anyMatch(ScrClientExtension::allowsComputersInHumanSlots);
    }

    /**
     * Tells whether an extension lets the open chat line take the caret keys ({@link ScrClientExtension#allowsChatCaretKeys()}).
     *
     * @return {@code true} if an extension allows them, {@code false} otherwise
     */
    public static boolean allowsChatCaretKeys() {
        return EXTENSIONS.stream().anyMatch(ScrClientExtension::allowsChatCaretKeys);
    }

    /**
     * Registers the slash commands of every extension in extension order ({@link ScrClientExtension#registerCommands}).
     *
     * @param registry the slash commands of the client
     * @param game     supplies the presentation state of the running game, live or a replay, or {@code null} while none runs
     */
    public static void registerCommands(@NotNull ConsoleCommandRegistry registry, @NotNull Supplier<@Nullable ScrPresentation> game) {
        for (ScrClientExtension extension : EXTENSIONS) {
            extension.registerCommands(registry, game);
        }
    }

    /**
     * Creates the launch options schema of the running mod: the client's own options ({@link ScrLaunchOptions#SCHEMA}), then those of every
     * extension in extension order ({@link ScrClientExtension#getLaunchOptions()}).
     *
     * @return the created schema
     * @throws IllegalArgumentException if two options have the same name
     */
    public static @NotNull SettingsSchema createLaunchSchema() {
        List<SettingDefinition<?>> definitions = new ArrayList<>(ScrLaunchOptions.SCHEMA.getDefinitions());

        for (ScrClientExtension extension : EXTENSIONS) {
            definitions.addAll(extension.getLaunchOptions());
        }

        return SettingsSchema.of(definitions);
    }

    private ScrClientExtensionUtils() {
    }
}
