package org.fogofwarlabs.sc4j.scr.game.extension;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * Creates and closes the plugins the extensions of the running mod have in one game.
 */
final class ScrPluginUtils {
    /**
     * Creates the plugins of a game in extension order. If an extension fails, the plugins created before are closed ({@link #closeAll}), and a
     * failure of the closes is suppressed in the extension's failure.
     *
     * @param extensions the extensions
     * @param create     creates the plugin of an extension, {@code null} for none
     * @param close      closes a plugin
     * @param <E>        the type of the extensions
     * @param <P>        the type of the plugins
     * @return the created plugins in extension order
     */
    static <E, P> @NotNull List<@NotNull P> createAll(@NotNull List<@NotNull E> extensions, @NotNull Function<@NotNull E, @Nullable P> create,
                                                      @NotNull Consumer<@NotNull P> close) {
        List<P> plugins = new ArrayList<>(extensions.size());

        try {
            for (E extension : extensions) {
                P plugin = create.apply(extension);

                if (plugin != null) {
                    plugins.add(plugin);
                }
            }
        } catch (RuntimeException | Error failure) {
            try {
                closeAll(plugins, close);
            } catch (RuntimeException closeFailure) {
                failure.addSuppressed(closeFailure);
            }

            throw failure;
        }

        return plugins;
    }

    /**
     * Closes plugins in reverse extension order. A plugin whose close fails does not keep the others from closing.
     *
     * @param plugins the plugins in extension order
     * @param close   closes a plugin
     * @param <P>     the type of the plugins
     * @throws RuntimeException if a close fails: the first failure, with the later ones suppressed
     */
    static <P> void closeAll(@NotNull List<@NotNull P> plugins, @NotNull Consumer<@NotNull P> close) {
        RuntimeException failure = null;

        for (P plugin : plugins.reversed()) {
            try {
                close.accept(plugin);
            } catch (RuntimeException exception) {
                if (failure == null) {
                    failure = exception;
                } else {
                    failure.addSuppressed(exception);
                }
            }
        }

        if (failure != null) {
            throw failure;
        }
    }

    private ScrPluginUtils() {
    }
}
