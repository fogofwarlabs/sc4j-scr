package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.engine.app.control.ClientControl;
import org.fogofwarlabs.sc4j.engine.script.inspector.DevToolsClientScenario;
import org.fogofwarlabs.sc4j.scr.client.extension.ScrClientExtension;
import org.fogofwarlabs.sc4j.scr.client.extension.TextGivingClientExtension;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.data.extension.ScrExtensionUtils;
import org.fogofwarlabs.sc4j.scr.game.test.GameTestResources;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.nio.file.Path;
import java.util.Map;
import java.util.Objects;

/**
 * Verifies that a client extension registers its control functions once in a client with a control and not at all without one, and that an
 * external program reaches them and the game through the control port.
 */
@RequiresInstallation
final class ControlledExtensionTest {
    private static final int TICKS = 20;

    private static @NotNull TextGivingClientExtension getExtension() {
        return (TextGivingClientExtension) ScrExtensionUtils.load(ScrClientExtension.class).getFirst();
    }

    private static @NotNull DevToolsClientScenario connect(@NotNull ClientSceneScenario scenario) throws Exception {
        ClientControl control = Objects.requireNonNull(scenario.getClient().findControl());

        return DevToolsClientScenario.connect(URI.create(control.getSocketUrl()).getPort(), () -> {
            try {
                scenario.runFrame();
            } catch (IOException exception) {
                throw new UncheckedIOException(exception);
            }
        });
    }

    private static long requestFrame(@NotNull DevToolsClientScenario program) {
        Map<String, Object> answer = program.call(TextGivingClientExtension.CONTROL_NAME + "." + TextGivingClientExtension.FRAME_FUNCTION, Map.of());

        return ((Number) Objects.requireNonNull(answer.get(TextGivingClientExtension.FRAME_PROPERTY))).longValue();
    }


    @Test
    void a_domain_of_an_extension_reads_the_game_through_the_control_port(@TempDir @NotNull Path directory) throws Exception {
        String map = GameTestResources.getPath(GameTestResources.MAP_EUD_COMPUTER).toString();
        int registrations = getExtension().getControlRegistrations();

        try (ClientSceneScenario scenario = ClientSceneScenario.openControlled(directory, Map.of("ums", map, "skip-briefing", true, "renderer", "sd"));
             DevToolsClientScenario program = connect(scenario)) {
            Assertions.assertEquals(registrations + 1, getExtension().getControlRegistrations());

            scenario.runToHeldGame();

            Assertions.assertEquals(0, requestFrame(program));

            scenario.advance(TICKS);

            Assertions.assertEquals(TICKS, requestFrame(program));
            Assertions.assertEquals(registrations + 1, getExtension().getControlRegistrations());
        }
    }

    @Test
    void the_functions_of_an_extension_get_no_local_client_without_a_game(@TempDir @NotNull Path directory) throws Exception {
        try (ClientSceneScenario scenario = ClientSceneScenario.openControlled(directory, Map.of("renderer", "sd"));
             DevToolsClientScenario program = connect(scenario)) {
            Assertions.assertEquals(TextGivingClientExtension.NO_FRAME, requestFrame(program));
        }
    }

    @Test
    void a_client_without_a_control_registers_no_control_functions(@TempDir @NotNull Path directory) throws Exception {
        int registrations = getExtension().getControlRegistrations();

        try (ClientSceneScenario scenario = new ClientSceneScenario(directory, Map.of("renderer", "sd"))) {
            scenario.runToMenus();
        }

        Assertions.assertEquals(registrations, getExtension().getControlRegistrations());
    }
}
