package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValuesException;
import org.fogofwarlabs.sc4j.scr.client.debug.DebugOverlay;
import org.fogofwarlabs.sc4j.scr.client.debug.LightingView;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Tests which parts of the developer view the {@code --debug} option shows, and that its timeline takes no click without a replay.
 */
final class DeveloperHudTest {
    /**
     * The launch options that every client needs, without a debug option.
     */
    private static final @NotNull List<@NotNull String> CLIENT_ARGUMENTS = List.of("--replay", "absent.rep", "--hidden", "--control", "0");

    private ScrClientScenario scenario;

    @BeforeEach
    void openScenario(@TempDir @NotNull Path directory) throws Exception {
        this.scenario = new ScrClientScenario(directory);
    }

    @AfterEach
    void closeScenario() {
        this.scenario.close();
    }

    private @NotNull ScrClient createScrClient(@NotNull String @NotNull ... debugArguments) throws SettingValuesException {
        List<String> arguments = new ArrayList<>(CLIENT_ARGUMENTS);

        arguments.addAll(List.of(debugArguments));

        return this.scenario.createScrClient(arguments.toArray(String[]::new));
    }

    @Test
    void the_debug_option_shows_the_view_with_its_layers_and_lighting_view() throws SettingValuesException {
        DeveloperHud hud = this.createScrClient("--debug", "info, path,CREEP,lights=normals").developerHud;

        Assertions.assertTrue(hud.isDebugView());
        Assertions.assertEquals(Set.of(DebugOverlay.Layer.PATH, DebugOverlay.Layer.CREEP), hud.getOverlay().getEnabledLayers());
        Assertions.assertEquals(LightingView.NORMALS, hud.getLightingView());
    }

    @Test
    void the_debug_view_starts_hidden_without_the_option() throws SettingValuesException {
        DeveloperHud hud = this.createScrClient().developerHud;

        Assertions.assertFalse(hud.isDebugView());
        Assertions.assertEquals(LightingView.OFF, hud.getLightingView());
    }

    @Test
    void the_timeline_takes_no_click_without_a_replay() throws SettingValuesException {
        ScrClient client = this.createScrClient("--debug", "info");

        client.windowPointer.setPosition(0, 0);

        Assertions.assertFalse(client.developerHud.seekOnTimeline());
        Assertions.assertTrue(client.playback.getSeekTarget() < 0);
    }
}
