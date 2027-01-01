package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.base.file.LocalFile;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValuesException;
import org.fogofwarlabs.sc4j.scr.client.configuration.ClientLaunchScenario;
import org.fogofwarlabs.sc4j.scr.client.glue.GlueGameRequest;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

/**
 * Verifies which game is pending after the start of a run, a request of the menus, a dropped file and a restart.
 */
final class GameRequestsTest {
    private static final @NotNull String PLAYER_NAME = "Tester";

    private static @Nullable String findPendingName(@NotNull GameRequests requests) {
        PendingGame pending = requests.findPending();

        return pending == null ? null : pending.getName();
    }

    private static @NotNull LocalFile createFile(@NotNull String name) {
        return LocalFile.of(Path.of(name).toAbsolutePath());
    }

    private @NotNull ScrClientScenario scenario;

    @BeforeEach
    void openScenario(@TempDir @NotNull Path directory) throws Exception {
        this.scenario = new ScrClientScenario(directory);
    }

    @AfterEach
    void closeScenario() {
        this.scenario.close();
    }

    private @NotNull GameRequests createRequests(@NotNull String @NotNull ... arguments) throws SettingValuesException {
        return new GameRequests(this.scenario.getClient(), ClientLaunchScenario.createOptions(arguments));
    }

    @Test
    void a_replay_or_a_map_of_the_launch_options_waits_and_a_briefing_or_a_lan_game_starts_from_the_menus() throws SettingValuesException {
        Assertions.assertEquals("a.rep", findPendingName(this.createRequests("--replay", "a.rep")));
        Assertions.assertEquals("b.scx", findPendingName(this.createRequests("--ums", "b.scx", "--skip-briefing")));
        Assertions.assertFalse(this.createRequests("--ums", "b.scx").isPending());
        Assertions.assertFalse(this.createRequests("--melee", "a.scm", "--lan").isPending());
    }

    @Test
    void a_taken_game_no_longer_waits() throws SettingValuesException {
        GameRequests requests = this.createRequests("--replay", "a.rep");

        Assertions.assertNotNull(requests.takePending());
        Assertions.assertFalse(requests.isPending());
        Assertions.assertNull(requests.takePending());
    }

    @Test
    void a_restart_requests_the_game_of_the_menus_before_the_game_of_the_launch_options() throws SettingValuesException {
        GameRequests requests = this.createRequests("--ums", "b.scx");
        GlueGameRequest campaign = GlueGameRequest.createCampaign(PLAYER_NAME, true, 1);

        requests.request(campaign);
        requests.takePending();

        Assertions.assertTrue(requests.repeat());

        PendingGame repeated = requests.takePending();

        Assertions.assertNotNull(repeated);
        Assertions.assertSame(campaign, repeated.findRequest());

        requests.clearPlayed();

        Assertions.assertTrue(requests.repeat());
        Assertions.assertEquals("b.scx", findPendingName(requests));
    }

    @Test
    void a_restart_requests_nothing_without_a_request_and_a_map() throws SettingValuesException {
        GameRequests requests = this.createRequests();

        Assertions.assertFalse(requests.repeat());
        Assertions.assertFalse(requests.isPending());
    }

    @Test
    void the_game_of_the_launch_options_loads_with_their_setup_after_its_briefing() throws SettingValuesException {
        GameRequests requests = this.createRequests("--ums", "b.scx");

        requests.request(GlueGameRequest.createCampaign(PLAYER_NAME, true, 1));
        requests.request(GlueGameRequest.createLaunch(createFile("b.scx"), PLAYER_NAME, 0, 0));

        PendingGame pending = requests.takePending();

        Assertions.assertNotNull(pending);
        Assertions.assertEquals("b.scx", pending.getName());
        Assertions.assertNull(pending.findRequest());
        Assertions.assertNull(requests.findPlayed());
    }

    @Test
    void a_replay_of_the_menus_loads_as_a_file_and_stays_the_played_request() throws SettingValuesException {
        GameRequests requests = this.createRequests();
        GlueGameRequest replay = GlueGameRequest.createReplay(createFile("c.rep"), PLAYER_NAME, true);

        requests.request(replay);

        PendingGame pending = requests.takePending();

        Assertions.assertNotNull(pending);
        Assertions.assertNull(pending.findRequest());
        Assertions.assertSame(replay, requests.findPlayed());
    }

    @Test
    void a_dropped_file_replaces_the_waiting_game() throws SettingValuesException {
        GameRequests requests = this.createRequests("--replay", "a.rep");

        requests.requestFile(createFile("d.rep"));

        Assertions.assertEquals("d.rep", findPendingName(requests));
    }
}
