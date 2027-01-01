package org.fogofwarlabs.sc4j.scr.game.extension;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.mod.Mod;
import org.fogofwarlabs.sc4j.engine.mod.ModContext;
import org.fogofwarlabs.sc4j.engine.mod.ModException;
import org.fogofwarlabs.sc4j.engine.mod.ModRegistration;
import org.fogofwarlabs.sc4j.engine.mod.host.ModHost;
import org.fogofwarlabs.sc4j.engine.mod.test.TestModHost;
import org.fogofwarlabs.sc4j.manifest.ManifestException;
import org.fogofwarlabs.sc4j.manifest.ModManifestReader;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValuesException;
import org.fogofwarlabs.sc4j.manifest.version.EngineVersion;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;

/**
 * Checks that the run listeners are called for the opening in list order and for the closing in reverse order, that a listener of both kinds is
 * called once, and that a failed open closes the listeners opened before it.
 */
final class ScrExtensionRunUtilsTest {
    private static final @NotNull String MANIFEST = """
                                                    {"format": 1, "id": "plain", "name": {"en": "Plain"}, "version": "1.0.0", "engine": "%s",
                                                     "entry": "org.example.PlainMod"}
                                                    """.formatted(EngineVersion.CURRENT);

    private static final class PlainMod implements Mod {
        @Override
        public void load(@NotNull ModContext context, @NotNull ModRegistration registration) {
        }

        @Override
        public void close() {
        }
    }

    /**
     * Writes each open and close to a shared list of events and fails on the events of a shared set.
     */
    private static final class RecordingListener implements ScrRunListener {
        private final @NotNull String name;
        private final @NotNull List<@NotNull String> events;
        private final @NotNull Set<@NotNull String> failingEvents;

        private RecordingListener(@NotNull String name, @NotNull List<@NotNull String> events, @NotNull Set<@NotNull String> failingEvents) {
            this.name          = name;
            this.events        = events;
            this.failingEvents = failingEvents;
        }

        @Override
        public void onRunOpened(@NotNull ModContext context) {
            this.record("open " + this.name);
        }

        @Override
        public void onRunClosed() {
            this.record("close " + this.name);
        }

        private void record(@NotNull String event) {
            this.events.add(event);

            if (this.failingEvents.contains(event)) {
                throw Exceptions.newIllegalStateException(event);
            }
        }
    }


    private ModHost host;

    @BeforeEach
    void openHost(@TempDir @NotNull Path directory) throws ManifestException, ModException, IOException, SettingValuesException {
        this.host = TestModHost.open(ModManifestReader.parse(MANIFEST.getBytes(StandardCharsets.UTF_8)), new PlainMod(), directory);
    }

    @AfterEach
    void closeHost() {
        this.host.close();
    }

    @Test
    void open_run_and_close_run_should_call_the_listeners_in_order_and_in_reverse_order() {
        List<String> events = new ArrayList<>();
        List<ScrRunListener> listeners = List.of(new RecordingListener("first", events, Set.of()), new RecordingListener("second", events, Set.of()));

        ScrExtensionRunUtils.openRun(this.host.getRun().getContext(), listeners);
        ScrExtensionRunUtils.closeRun(listeners);

        Assertions.assertEquals(List.of("open first", "open second", "close second", "close first"), events);
    }

    @Test
    void collect_listeners_should_return_a_listener_of_both_kinds_once_at_its_first_place() {
        List<String> events = new ArrayList<>();
        ScrRunListener game = new RecordingListener("game", events, Set.of());
        ScrRunListener both = new RecordingListener("both", events, Set.of());
        ScrRunListener simulation = new RecordingListener("simulation", events, Set.of());

        Assertions.assertEquals(List.of(game, both, simulation), ScrExtensionRunUtils.collectListeners(List.of(game, both), List.of(simulation, both)));
    }

    @Test
    void open_run_should_close_the_opened_listeners_in_reverse_order_when_a_listener_fails() {
        List<String> events = new ArrayList<>();
        Set<String> failingEvents = Set.of("close second", "open third");
        List<ScrRunListener> listeners = List.of(new RecordingListener("first", events, failingEvents),
                                                 new RecordingListener("second", events, failingEvents),
                                                 new RecordingListener("third", events, failingEvents),
                                                 new RecordingListener("fourth", events, failingEvents));

        ModContext context = this.host.getRun().getContext();
        IllegalStateException failure = Assertions.assertThrows(IllegalStateException.class, () -> ScrExtensionRunUtils.openRun(context, listeners));

        Assertions.assertEquals("open third", failure.getMessage());
        Assertions.assertEquals(List.of("close second"), Arrays.stream(failure.getSuppressed()).map(Throwable::getMessage).toList());
        Assertions.assertEquals(List.of("open first", "open second", "open third", "close second", "close first"), events);
    }

    @Test
    void close_run_should_close_every_listener_when_a_listener_fails() {
        List<String> events = new ArrayList<>();
        Set<String> failingEvents = Set.of("close second");
        List<ScrRunListener> listeners = List.of(new RecordingListener("first", events, failingEvents),
                                                 new RecordingListener("second", events, failingEvents));

        ScrExtensionRunUtils.closeRun(listeners);

        Assertions.assertEquals(List.of("close second", "close first"), events);
    }
}
