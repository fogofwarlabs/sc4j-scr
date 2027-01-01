package org.fogofwarlabs.sc4j.scr.game.extension;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Checks that the plugins of a game close in reverse extension order and independently of each other, also when a later extension fails to create
 * its plugin.
 */
final class ScrPluginUtilsTest {
    /**
     * Creates a close operation that adds the name of a plugin to a list and then fails for the names of a set with the name as the message.
     */
    private static @NotNull Consumer<String> createClose(@NotNull List<String> closed, @NotNull Set<String> failing) {
        return plugin -> {
            closed.add(plugin);

            if (failing.contains(plugin)) {
                throw Exceptions.newIllegalStateException(plugin);
            }
        };
    }

    @Test
    void close_all_should_close_every_plugin_when_a_close_fails_and_throw_the_first_failure() {
        List<String> closed = new ArrayList<>();
        Consumer<String> close = createClose(closed, Set.of("first", "third"));
        List<String> plugins = List.of("first", "second", "third");

        RuntimeException thrown = Assertions.assertThrows(RuntimeException.class, () -> ScrPluginUtils.closeAll(plugins, close));

        Assertions.assertEquals(List.of("third", "second", "first"), closed, "every plugin closes, in reverse extension order");
        Assertions.assertEquals("third", thrown.getMessage(), "the first failure is thrown");
        Assertions.assertEquals(1, thrown.getSuppressed().length);
        Assertions.assertEquals("first", thrown.getSuppressed()[0].getMessage(), "the later failure is suppressed");
    }

    @Test
    void create_all_should_close_the_created_plugins_when_an_extension_fails() {
        List<String> closed = new ArrayList<>();
        List<String> extensions = List.of("first", "none", "second", "failing", "last");

        RuntimeException thrown = Assertions.assertThrows(RuntimeException.class, () -> ScrPluginUtils.createAll(extensions, extension -> {
            if (extension.equals("failing")) {
                throw Exceptions.newIllegalStateException(extension);
            }

            return extension.equals("none") ? null : extension;
        }, createClose(closed, Set.of("second"))));

        Assertions.assertEquals("failing", thrown.getMessage());
        Assertions.assertEquals(List.of("second", "first"), closed);
        Assertions.assertEquals("second", thrown.getSuppressed()[0].getMessage(), "the failure of a close is suppressed");
    }
}
