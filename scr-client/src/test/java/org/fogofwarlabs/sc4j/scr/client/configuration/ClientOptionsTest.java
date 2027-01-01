package org.fogofwarlabs.sc4j.scr.client.configuration;

import org.fogofwarlabs.sc4j.base.file.LocalFile;
import org.fogofwarlabs.sc4j.base.file.LocalFolder;
import org.fogofwarlabs.sc4j.base.permission.Permission;
import org.fogofwarlabs.sc4j.base.permission.PermissionPrompt;
import org.fogofwarlabs.sc4j.base.permission.PermissionStatus;
import org.fogofwarlabs.sc4j.base.permission.Permissions;
import org.fogofwarlabs.sc4j.engine.mod.*;
import org.fogofwarlabs.sc4j.engine.mod.host.InstanceModSource;
import org.fogofwarlabs.sc4j.engine.mod.host.ModHost;
import org.fogofwarlabs.sc4j.engine.mod.host.ModHostOptions;
import org.fogofwarlabs.sc4j.manifest.ModManifest;
import org.fogofwarlabs.sc4j.manifest.ModManifestReader;
import org.fogofwarlabs.sc4j.manifest.settings.DisplayMode;
import org.fogofwarlabs.sc4j.manifest.settings.EngineSettings;
import org.fogofwarlabs.sc4j.manifest.settings.IntegerPair;
import org.fogofwarlabs.sc4j.manifest.settings.VsyncMode;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValues;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValuesException;
import org.fogofwarlabs.sc4j.manifest.version.EngineVersion;
import org.fogofwarlabs.sc4j.net.NetworkAddress;
import org.fogofwarlabs.sc4j.scr.ScrModTestResources;
import org.fogofwarlabs.sc4j.scr.client.audio.SoundSettings;
import org.fogofwarlabs.sc4j.scr.client.ui.input.HotkeyBindingsUtils;
import org.fogofwarlabs.sc4j.scr.client.ui.input.HotkeyProfile;
import org.fogofwarlabs.sc4j.scr.content.ScrRaceIds;
import org.fogofwarlabs.sc4j.scr.data.format.casc.SoundPathResolver;
import org.fogofwarlabs.sc4j.scr.net.discovery.LanPresenceInformation;
import org.fogofwarlabs.sc4j.scr.render.hd.HdRenderAssets;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.CompletableFuture;

/**
 * Verifies the launch options schema and the rules between launch options, the replay camera, audio set, renderer and seek options, the startup tips
 * of hidden runs, the hosted and the joined LAN game, the briefing of a Use Map Settings game, and file paths under the mod's storage folder; and
 * the run's options with synthetic saved values: the client starts with the values the options hold, applies the options changed later in the run,
 * and launch options override the options for the run.
 */
final class ClientOptionsTest {
    private static final int DEFAULT_LAN_PORT = 6118;

    private static final @NotNull String MANIFEST = """
                                                    {"format": 1, "id": "options", "name": {"en": "Options"}, "version": "1.0.0", "engine": "%s",
                                                     "entry": "org.example.EmptyMod"}
                                                    """.formatted(EngineVersion.CURRENT);

    /**
     * The speed index of {@code x2}.
     */
    private static final int DOUBLE_SPEED_INDEX = 3;
    /**
     * The neutral gamma, the default of the Video options.
     */
    private static final int NEUTRAL_GAMMA = 100;
    /**
     * A gamma inside the options' range, other than the default.
     */
    private static final int BRIGHT_GAMMA = 125;

    /**
     * The hotkey actions the hotkey tests bind: Move, Stop and Train SCV.
     */
    private static final int MOVE = 664;
    private static final int STOP = 665;
    private static final int TRAIN_SCV = 592;

    private static final @NotNull Map<String, Object> SAVED_OPTIONS = Map.of(
            "graphics.renderer", "hd2",
            "graphics.fpsLimitEnabled", true,
            "graphics.fpsLimit", 144L,
            "graphics.hdSkin", "carbot",
            "graphics.hdLighting", false,
            "audio.set", "classic",
            "input.mouseConfine", false,
            "game.speed", "x2",
            "maps.compatibility", true
    );

    /**
     * A data folder that is not a path: it holds a NUL character.
     */
    private static final @NotNull String NOT_A_PATH = "games\0SC";

    private static final int CHANGED_SOUND_EFFECTS_VOLUME = 35;
    private static final int CHANGED_GAME_SPEED = 6;

    /**
     * The frame rate limit of {@code --max-fps 60}.
     */
    private static final int RUN_FRAME_RATE_LIMIT = 60;

    /**
     * Registers nothing.
     */
    private static final class EmptyMod implements Mod {
        @Override
        public void load(@NotNull ModContext context, @NotNull ModRegistration registration) {
        }

        @Override
        public void close() {
        }
    }

    /**
     * Creates the options of a hosted LAN game from the other launch options of the host.
     */
    private static ClientOptions.@NotNull LanHost createLanHost(@NotNull String @NotNull ... arguments) throws SettingValuesException {
        List<String> launched = new ArrayList<>(List.of("--ums", "b.scx", "--lan"));

        launched.addAll(List.of(arguments));

        ClientOptions.Melee melee = ClientLaunchScenario.createOptions(launched.toArray(String[]::new)).getMelee();

        return Objects.requireNonNull(Objects.requireNonNull(melee).findLanHost());
    }


    @Test
    void create_should_inspect_map_only_with_inspect_map_or_focus_unit() throws SettingValuesException {
        Assertions.assertFalse(ClientLaunchScenario.createOptions("--replay", "test.rep").isInspectMap());
        Assertions.assertTrue(ClientLaunchScenario.createOptions("--replay", "test.rep", "--inspect-map").isInspectMap());
        Assertions.assertTrue(ClientLaunchScenario.createOptions("--replay", "test.rep", "--focus-unit", "0").isInspectMap());
    }

    @Test
    void create_should_reject_a_hidden_window_without_an_input_script_or_a_control_port() {
        Assertions.assertThrows(IllegalArgumentException.class, () -> ClientLaunchScenario.createOptions("--hidden"));
        Assertions.assertThrows(IllegalArgumentException.class, () -> ClientLaunchScenario.createOptions("--replay", "a.rep", "--hidden"));
    }

    @Test
    void create_should_run_a_hidden_window_with_an_input_script() throws SettingValuesException {
        Assertions.assertTrue(ClientLaunchScenario.createOptions("--ums", "b.scx", "--hidden", "--input-script", "steps.txt").isHidden());
    }

    @Test
    void create_should_run_a_hidden_window_with_a_control_port() throws SettingValuesException {
        ClientOptions options = ClientLaunchScenario.createOptions("--ums", "b.scx", "--hidden", "--control", "0");

        Assertions.assertTrue(options.isHidden());
        Assertions.assertTrue(options.isControlled());
        Assertions.assertFalse(ClientLaunchScenario.createOptions("--ums", "b.scx").isControlled());
    }

    @Test
    void create_should_reject_seek_and_inspection_options_with_a_control_port() {
        List<List<String>> refused = List.of(List.of("--replay", "a.rep", "--seek", "20"),
                                             List.of("--replay", "a.rep", "--inspect-map"), List.of("--replay", "a.rep", "--focus-unit", "0"));

        for (List<String> arguments : refused) {
            List<String> controlled = new ArrayList<>(arguments);

            controlled.addAll(List.of("--control", "0"));

            Assertions.assertDoesNotThrow(() -> ClientLaunchScenario.createOptions(arguments.toArray(String[]::new)), arguments::toString);
            Assertions.assertThrows(IllegalArgumentException.class, () -> ClientLaunchScenario.createOptions(controlled.toArray(String[]::new)),
                                    arguments::toString);
        }
    }

    @Test
    void create_should_turn_the_startup_tips_off_for_a_controlled_run_and_read_no_options() throws SettingValuesException {
        OptionStore store = ClientLaunchScenario.createStore(Map.of("game.showTips", true, "game.tipNumber", 7L));
        ClientOptions controlled = ClientLaunchScenario.createOptions(ClientLaunchScenario.createLayout(Path.of("")), store, "--control", "0");

        Assertions.assertFalse(controlled.getInterfaceSettings().isTipsShown());
        Assertions.assertEquals(0, controlled.getInterfaceSettings().getTipNumber());
        Assertions.assertNotSame(store, controlled.getOptionStore(), "a controlled run does not use the option store of the run");
    }

    @Test
    void create_should_give_a_hidden_window_its_content_scale() throws SettingValuesException {
        Assertions.assertEquals(1, ClientLaunchScenario.createOptions("--hidden", "--control", "0").getContentScale());
        Assertions.assertEquals(2, ClientLaunchScenario.createOptions("--hidden", "--control", "0", "--content-scale", "2").getContentScale());
        Assertions.assertEquals(1.5f, ClientLaunchScenario.createOptions("--hidden", "--control", "0", "--content-scale", "1.5").getContentScale());
        Assertions.assertThrows(IllegalArgumentException.class, () -> ClientLaunchScenario.createOptions("--content-scale", "2"));
        Assertions.assertThrows(IllegalArgumentException.class,
                                () -> ClientLaunchScenario.createOptions("--hidden", "--input-script", "steps.txt", "--content-scale", "0"));
    }

    @Test
    void create_should_turn_the_startup_tips_off_for_a_hidden_run_and_read_no_options() throws SettingValuesException {
        OptionStore store = ClientLaunchScenario.createStore(Map.of("game.showTips", true, "game.tipNumber", 7L));
        InstallLayout layout = ClientLaunchScenario.createLayout(Path.of(""));

        Assertions.assertTrue(ClientLaunchScenario.createOptions("--replay", "test.rep").getInterfaceSettings().isTipsShown());
        Assertions.assertFalse(ClientLaunchScenario.createOptions("--hidden", "--input-script", "steps.txt").getInterfaceSettings().isTipsShown());

        ClientOptions hidden = ClientLaunchScenario.createOptions(layout, store, "--hidden", "--input-script", "steps.txt");

        Assertions.assertFalse(hidden.getInterfaceSettings().isTipsShown());
        Assertions.assertEquals(0, hidden.getInterfaceSettings().getTipNumber());
        Assertions.assertNotSame(store, hidden.getOptionStore(), "a hidden run keeps the menus' choices for the run only");
        Assertions.assertEquals(7, ClientLaunchScenario.createOptions(layout, store).getInterfaceSettings().getTipNumber());
    }

    @Test
    void create_should_accept_a_hidden_replay_with_spaces_in_paths() throws SettingValuesException {
        ClientOptions options = ClientLaunchScenario.createOptions("--data", "game data", "--replay", "recordings/test game.rep",
                                                                   "--hidden", "--input-script", "steps.txt", "--focus-unit", "14");

        Assertions.assertEquals(options.getInstallLayout().getRoot().getFolder("game data"), options.getGameDirectory());
        Assertions.assertEquals(options.getInstallLayout().getRoot().getFile("recordings/test game.rep"), options.getReplayPath());
        Assertions.assertEquals(14, options.getFocusUnit());
        Assertions.assertTrue(options.isHidden());
    }

    @Test
    void create_should_reject_invalid_arguments() {
        Assertions.assertThrows(SettingValuesException.class, () -> ClientLaunchScenario.createOptions("replay"));
        Assertions.assertThrows(SettingValuesException.class, () -> ClientLaunchScenario.createOptions("--focus-unit"));
        Assertions.assertThrows(SettingValuesException.class, () -> ClientLaunchScenario.createOptions("--unknown"));
        Assertions.assertThrows(SettingValuesException.class, () -> ClientLaunchScenario.createOptions("--focus-unit", "-1"));
        Assertions.assertThrows(IllegalArgumentException.class, () -> ClientLaunchScenario.createOptions("--focus-unit", "0"));
    }

    @Test
    void create_should_bound_unit_frame_and_mirror_unit_options() throws SettingValuesException {
        ClientOptions options = ClientLaunchScenario.createOptions("--replay", "test.rep", "--focus-unit", "14",
                                                                   "--unit-frame", "17", "--mirror-unit");

        Assertions.assertEquals(17, options.getUnitFrame());
        Assertions.assertTrue(options.isMirrorUnit());
        Assertions.assertEquals(0, ClientLaunchScenario.createOptions().getUnitFrame());
        Assertions.assertFalse(ClientLaunchScenario.createOptions().isMirrorUnit());
        Assertions.assertThrows(SettingValuesException.class, () -> ClientLaunchScenario.createOptions("--unit-frame", "-1"));
        Assertions.assertThrows(IllegalArgumentException.class, () -> ClientLaunchScenario.createOptions("--unit-frame", "1"));
        Assertions.assertThrows(IllegalArgumentException.class, () -> ClientLaunchScenario.createOptions("--unit-frame", "0"));
        Assertions.assertThrows(IllegalArgumentException.class, () -> ClientLaunchScenario.createOptions("--mirror-unit"));
        Assertions.assertThrows(SettingValuesException.class, () -> ClientLaunchScenario.createOptions("--unit-frame"));
    }

    @Test
    void create_should_bound_isolated_image_preview_options() throws SettingValuesException {
        ClientOptions options = ClientLaunchScenario.createOptions("--replay", "test.rep", "--focus-unit", "0",
                                                                   "--image-animation", "255", "--image-steps", "10000");

        Assertions.assertEquals(255, options.getImageAnimation());
        Assertions.assertEquals(10000, options.getImageSteps());
        Assertions.assertEquals(-1, ClientLaunchScenario.createOptions().getImageAnimation());
        Assertions.assertThrows(IllegalArgumentException.class, () -> ClientLaunchScenario.createOptions("--image-animation", "0"));
        Assertions.assertThrows(SettingValuesException.class, () -> ClientLaunchScenario.createOptions("--image-animation", "256"));
        Assertions.assertThrows(SettingValuesException.class, () -> ClientLaunchScenario.createOptions("--image-animation", "-1"));
        Assertions.assertThrows(IllegalArgumentException.class, () -> ClientLaunchScenario.createOptions("--image-steps", "0"));
        Assertions.assertThrows(SettingValuesException.class, () -> ClientLaunchScenario.createOptions("--image-steps", "10001"));
        Assertions.assertThrows(IllegalArgumentException.class,
                                () -> ClientLaunchScenario.createOptions("--replay", "test.rep", "--focus-unit", "0",
                                                                         "--image-animation", "0", "--unit-frame", "0"));
        Assertions.assertThrows(IllegalArgumentException.class,
                                () -> ClientLaunchScenario.createOptions("--replay", "test.rep", "--focus-unit", "0",
                                                                         "--image-animation", "0", "--mirror-unit"));
    }

    @Test
    void create_should_bound_preview_steps() throws SettingValuesException {
        ClientOptions options = ClientLaunchScenario.createOptions("--replay", "test.rep", "--preview-steps", "12");

        Assertions.assertEquals(12, options.getPreviewSteps());
        Assertions.assertEquals(0, ClientLaunchScenario.createOptions().getPreviewSteps());
        Assertions.assertThrows(IllegalArgumentException.class, () -> ClientLaunchScenario.createOptions("--preview-steps", "0"));
        Assertions.assertThrows(SettingValuesException.class,
                                () -> ClientLaunchScenario.createOptions("--replay", "test.rep", "--preview-steps", "-1"));
        Assertions.assertThrows(SettingValuesException.class,
                                () -> ClientLaunchScenario.createOptions("--replay", "test.rep", "--preview-steps", "10001"));
    }

    @Test
    void create_should_select_map_compatibility_only_on_request() throws SettingValuesException {
        Assertions.assertFalse(ClientLaunchScenario.createOptions("--replay", "test.rep").isMapCompatibility());
        Assertions.assertTrue(ClientLaunchScenario.createOptions("--replay", "test.rep", "--map-compat").isMapCompatibility());
    }

    @Test
    void create_should_reject_recording_options_as_unknown() {
        for (String option : new String[]{"--recording", "--save-recording", "--control-steps", "--move-to"}) {
            SettingValuesException exception = Assertions.assertThrows(SettingValuesException.class,
                                                                       () -> ClientLaunchScenario.createOptions("--replay", "test.rep", option));

            Assertions.assertTrue(exception.getMessage().contains(option), exception.getMessage());
        }
    }

    @Test
    void create_should_refuse_more_than_one_game_to_start() {
        Assertions.assertThrows(IllegalArgumentException.class, () -> ClientLaunchScenario.createOptions("--melee", "a.scm", "--ums", "b.scx"));
        Assertions.assertThrows(IllegalArgumentException.class, () -> ClientLaunchScenario.createOptions("--ums", "b.scx", "--campaign", "0"));
    }

    @Test
    void create_should_host_a_melee_or_use_map_settings_game_as_a_lan_game_and_refuse_the_other_forms() throws SettingValuesException {
        ClientOptions.Melee melee = ClientLaunchScenario.createOptions("--melee", "a.scm", "--race", "zerg", "--computer", "protoss,random", "--lan")
                                                        .getMelee();
        ClientOptions.Melee ums = ClientLaunchScenario.createOptions("--ums", "b.scx", "--lan").getMelee();
        ClientOptions.Melee direct = ClientLaunchScenario.createOptions("--melee", "a.scm", "--computer", "zerg").getMelee();

        Assertions.assertNotNull(melee);
        Assertions.assertNotNull(melee.findLanHost());
        Assertions.assertEquals(DEFAULT_LAN_PORT, melee.findLanHost().getPort());
        Assertions.assertEquals(1, melee.findLanHost().getPlayers());
        Assertions.assertNull(melee.findLanHost().findPlayerName(), "the name of the client's player");
        Assertions.assertArrayEquals(new int[]{ScrRaceIds.PROTOSS, ScrRaceIds.RANDOM}, melee.parseComputerRaces());
        Assertions.assertNotNull(ums);
        Assertions.assertNotNull(ums.findLanHost());
        Assertions.assertTrue(ums.isUsingMapSettings());
        Assertions.assertEquals(0, ums.parseComputerRaces().length);
        Assertions.assertNotNull(direct);
        Assertions.assertNull(direct.findLanHost());

        Assertions.assertThrows(IllegalArgumentException.class, () -> ClientLaunchScenario.createOptions("--lan"));
        Assertions.assertThrows(IllegalArgumentException.class, () -> ClientLaunchScenario.createOptions("--campaign", "0", "--lan"));
        Assertions.assertThrows(IllegalArgumentException.class, () -> ClientLaunchScenario.createOptions("--ums", "b.scx", "--lan", "--slot", "1"));
        Assertions.assertThrows(IllegalArgumentException.class,
                                () -> ClientLaunchScenario.createOptions("--melee", "a.scm", "--lan", "--computer", "elf"));
    }

    @Test
    void create_should_give_a_hosted_lan_game_its_port_players_name_and_seed_with_a_control_port() throws SettingValuesException {
        ClientOptions.Melee melee = ClientLaunchScenario.createOptions("--melee", "a.scm", "--lan", "--lan-port", "7000", "--lan-players", "3",
                                                                       "--name", "host", "--random-seed", "7", "--control", "0").getMelee();

        Assertions.assertNotNull(melee);
        Assertions.assertEquals(7, melee.findRandomSeed());

        ClientOptions.LanHost host = melee.findLanHost();

        Assertions.assertNotNull(host);
        Assertions.assertEquals(7000, host.getPort());
        Assertions.assertEquals(3, host.getPlayers());
        Assertions.assertEquals("host", host.findPlayerName());

        Assertions.assertThrows(IllegalArgumentException.class, () -> ClientLaunchScenario.createOptions("--ums", "b.scx", "--lan-port", "7000"));
        Assertions.assertThrows(IllegalArgumentException.class, () -> ClientLaunchScenario.createOptions("--ums", "b.scx", "--lan-players", "2"));
        Assertions.assertThrows(SettingValuesException.class,
                                () -> ClientLaunchScenario.createOptions("--ums", "b.scx", "--lan", "--lan-port", "0"));
        Assertions.assertThrows(SettingValuesException.class,
                                () -> ClientLaunchScenario.createOptions("--ums", "b.scx", "--lan", "--lan-players", "9"));
    }

    @Test
    void create_should_give_the_players_of_a_hosted_lan_game_their_slots() throws SettingValuesException {
        ClientOptions.LanHost listed = createLanHost("--name", "alice", "--lan-slots", "alice:2,bob:1");
        ClientOptions.LanHost partial = createLanHost("--name", "host", "--lan-players", "4", "--lan-slots", "a:b c:7,\uD64D\uAE38\uB3D9:0");

        Assertions.assertEquals(Map.of("alice", 2, "bob", 1), listed.getPlayerSlots());
        Assertions.assertEquals(2, listed.getPlayers(), "the listed players");
        Assertions.assertEquals(Map.of("a:b c", 7, "\uD64D\uAE38\uB3D9", 0), partial.getPlayerSlots(), "the last colon separates the slot");
        Assertions.assertEquals(4, partial.getPlayers());
        Assertions.assertEquals(3, createLanHost("--name", "host", "--lan-slots", "alice:2,bob:1").getPlayers(), "the listed players and the host");
        Assertions.assertEquals(2, createLanHost("--lan-slots", "alice:2,bob:1").getPlayers());
        Assertions.assertEquals(Map.of(), createLanHost("--lan-players", "2").getPlayerSlots());
    }

    @Test
    void create_should_refuse_player_slots_that_a_hosted_lan_game_cannot_give() {
        for (String slots : List.of("alice", "alice:", ":1", "alice:8", "alice:-1", "alice:x", "alice:1,", ",alice:1", "alice:1,bob")) {
            Assertions.assertThrows(SettingValuesException.class, () -> createLanHost("--lan-slots", slots), slots);
        }

        for (String slots : List.of("alice:1,alice:2", "alice:1,bob:1", " :1", "n".repeat(LanPresenceInformation.MAXIMUM_PLAYER_NAME_LENGTH + 1) + ":1")) {
            Assertions.assertThrows(IllegalArgumentException.class, () -> createLanHost("--lan-slots", slots), slots);
        }

        String full = "a:0,b:1,c:2,d:3,e:4,f:5,g:6,h:7";

        Assertions.assertThrows(IllegalArgumentException.class, () -> createLanHost("--lan-players", "1", "--lan-slots", "alice:1,bob:2"));
        Assertions.assertThrows(IllegalArgumentException.class,
                                () -> createLanHost("--lan-players", "2", "--name", "host", "--lan-slots", "alice:1,bob:2"));
        Assertions.assertThrows(IllegalArgumentException.class, () -> createLanHost("--name", "host", "--lan-slots", full));
        Assertions.assertDoesNotThrow(() -> createLanHost("--name", "a", "--lan-slots", full));

        for (List<String> arguments : List.of(List.of("--ums", "b.scx"), List.of("--join", "127.0.0.1:6118"))) {
            List<String> launched = new ArrayList<>(arguments);

            launched.addAll(List.of("--lan-slots", "alice:1"));

            IllegalArgumentException refusal = Assertions.assertThrows(IllegalArgumentException.class,
                                                                       () -> ClientLaunchScenario.createOptions(launched.toArray(String[]::new)));

            Assertions.assertEquals("--lan-slots requires --lan.", refusal.getMessage());
        }
    }

    @Test
    void create_should_give_a_joined_lan_game_its_address_race_name_and_briefing() throws SettingValuesException {
        ClientOptions.LanJoin plain = ClientLaunchScenario.createOptions("--join", "127.0.0.1:6118").findLanJoin();
        ClientOptions.LanJoin join = ClientLaunchScenario.createOptions("--join", "192.0.2.1:7000", "--race", "zerg", "--name", "guest",
                                                                        "--skip-briefing", "--control", "0").findLanJoin();

        Assertions.assertNotNull(plain);
        Assertions.assertEquals(NetworkAddress.ofLoopback(DEFAULT_LAN_PORT), plain.getAddress());
        Assertions.assertEquals("random", plain.getRace());
        Assertions.assertNull(plain.findPlayerName(), "the name of the client's player");
        Assertions.assertFalse(plain.isBriefingSkipped());
        Assertions.assertNotNull(join);
        Assertions.assertEquals(NetworkAddress.parse("192.0.2.1", 7000), join.getAddress());
        Assertions.assertEquals("zerg", join.getRace());
        Assertions.assertEquals("guest", join.findPlayerName());
        Assertions.assertTrue(join.isBriefingSkipped());
        Assertions.assertNull(ClientLaunchScenario.createOptions("--ums", "b.scx", "--lan").findLanJoin());
    }

    @Test
    void create_should_refuse_the_options_of_a_game_and_of_its_host_for_a_join() {
        List<List<String>> refused = List.of(List.of("--melee", "a.scm"), List.of("--ums", "b.scx"), List.of("--campaign", "0"), List.of("--lan"),
                                             List.of("--replay", "a.rep"), List.of("--slot", "1"), List.of("--computer", "zerg"),
                                             List.of("--game-speed", "3"), List.of("--random-seed", "7"));

        for (List<String> arguments : refused) {
            List<String> joined = new ArrayList<>(arguments);

            joined.addAll(List.of("--join", "127.0.0.1:6118"));

            IllegalArgumentException refusal = Assertions.assertThrows(IllegalArgumentException.class,
                                                                       () -> ClientLaunchScenario.createOptions(joined.toArray(String[]::new)));

            Assertions.assertEquals("--join excludes " + arguments.getFirst() + ".", refusal.getMessage());
        }

        Assertions.assertThrows(IllegalArgumentException.class,
                                () -> ClientLaunchScenario.createOptions("--join", "127.0.0.1:6118", "--race", "elf"));
    }

    @Test
    void create_should_refuse_a_player_name_that_a_lan_cannot_publish() throws SettingValuesException {
        String longest = "n".repeat(LanPresenceInformation.MAXIMUM_PLAYER_NAME_LENGTH);

        Assertions.assertNotNull(ClientLaunchScenario.createOptions("--join", "127.0.0.1:6118", "--name", longest).findLanJoin());

        for (String name : List.of(longest + "n", " ")) {
            Assertions.assertThrows(IllegalArgumentException.class,
                                    () -> ClientLaunchScenario.createOptions("--ums", "b.scx", "--lan", "--name", name));
            Assertions.assertThrows(IllegalArgumentException.class,
                                    () -> ClientLaunchScenario.createOptions("--join", "127.0.0.1:6118", "--name", name));
        }
    }

    @Test
    void create_should_show_the_briefing_of_a_use_map_settings_game_unless_it_is_skipped() throws SettingValuesException {
        ClientOptions.Melee shown = ClientLaunchScenario.createOptions("--ums", "b.scx", "--hidden", "--control", "0").getMelee();
        ClientOptions.Melee skipped = ClientLaunchScenario.createOptions("--ums", "b.scx", "--skip-briefing").getMelee();
        ClientOptions.Melee melee = ClientLaunchScenario.createOptions("--melee", "a.scm", "--lan").getMelee();

        Assertions.assertNotNull(shown);
        Assertions.assertTrue(shown.isBriefingShown());
        Assertions.assertNotNull(skipped);
        Assertions.assertFalse(skipped.isBriefingShown());
        Assertions.assertNotNull(melee);
        Assertions.assertFalse(melee.isBriefingShown());

        Assertions.assertThrows(IllegalArgumentException.class,
                                () -> ClientLaunchScenario.createOptions("--melee", "a.scm", "--lan", "--skip-briefing"));
        Assertions.assertThrows(IllegalArgumentException.class, () -> ClientLaunchScenario.createOptions("--replay", "a.rep", "--skip-briefing"));
    }

    @Test
    void create_should_give_a_game_of_the_launch_options_its_random_seed() throws SettingValuesException {
        ClientOptions.Melee melee = ClientLaunchScenario.createOptions("--melee", "a.scm", "--computer", "zerg", "--random-seed", "0").getMelee();
        ClientOptions.Melee ums = ClientLaunchScenario.createOptions("--ums", "b.scx", "--random-seed", "-5").getMelee();
        ClientOptions.Melee campaign = ClientLaunchScenario.createOptions("--campaign", "0", "--random-seed", "2147483647").getMelee();
        ClientOptions.Melee unseeded = ClientLaunchScenario.createOptions("--ums", "b.scx").getMelee();

        Assertions.assertNotNull(melee);
        Assertions.assertEquals(0, melee.findRandomSeed());
        Assertions.assertNotNull(ums);
        Assertions.assertEquals(-5, ums.findRandomSeed());
        Assertions.assertNotNull(campaign);
        Assertions.assertEquals(Integer.MAX_VALUE, campaign.findRandomSeed());
        Assertions.assertNotNull(unseeded);
        Assertions.assertNull(unseeded.findRandomSeed());
    }

    @Test
    void create_should_refuse_a_random_seed_without_a_game() {
        IllegalArgumentException withoutGame = Assertions.assertThrows(IllegalArgumentException.class,
                                                                       () -> ClientLaunchScenario.createOptions("--random-seed", "7"));

        Assertions.assertEquals("--random-seed requires --melee, --ums or --campaign.", withoutGame.getMessage());
        Assertions.assertThrows(IllegalArgumentException.class,
                                () -> ClientLaunchScenario.createOptions("--replay", "test.rep", "--random-seed", "7"));
        Assertions.assertThrows(SettingValuesException.class, () -> ClientLaunchScenario.createOptions("--ums", "b.scx", "--random-seed", "x"));
    }

    @Test
    void create_should_refuse_a_direct_melee_game_without_a_computer() throws SettingValuesException {
        IllegalArgumentException refusal = Assertions.assertThrows(IllegalArgumentException.class,
                                                                   () -> ClientLaunchScenario.createOptions("--melee", "a.scm"));

        Assertions.assertEquals("--melee without --lan requires --computer.", refusal.getMessage());
        Assertions.assertThrows(IllegalArgumentException.class, () -> ClientLaunchScenario.createOptions("--melee", "a.scm", "--computer", " "));
        Assertions.assertNotNull(ClientLaunchScenario.createOptions("--melee", "a.scm", "--lan").getMelee(),
                                 "a LAN lobby applies its own start checks");
        Assertions.assertNotNull(ClientLaunchScenario.createOptions("--ums", "b.scx").getMelee());
    }

    @Test
    void create_should_resolve_relative_files_under_the_storage_folder_and_preserve_absolute_files() throws SettingValuesException {
        Path root = Path.of("chosen root").toAbsolutePath().normalize();
        Path absoluteReplay = Path.of("outside root", "game.rep").toAbsolutePath();
        InstallLayout layout = ClientLaunchScenario.createLayout(root);

        ClientOptions options = ClientLaunchScenario.createOptions(layout, null, "--data", "game data",
                                                                   "--replay", "recordings/game.rep");

        Assertions.assertEquals(LocalFolder.of(root.resolve("game data")), options.getGameDirectory());
        Assertions.assertEquals(LocalFile.of(Path.of("recordings/game.rep")), options.getReplayPath(), "the file of the launch request");

        ClientOptions absolute = ClientLaunchScenario.createOptions(layout, null, "--replay", absoluteReplay.toString());

        Assertions.assertEquals(LocalFile.of(absoluteReplay), absolute.getReplayPath());
    }

    @Test
    void settle_permissions_should_allow_typed_files_and_ask_only_for_the_network_of_a_lan_game(@TempDir @NotNull Path folder) throws Exception {
        String map = folder.resolve("outside").resolve("game.scm").toString();
        String save = folder.resolve("outside").resolve("game.rep").toString();
        String notTyped = folder.resolve("outside").resolve("other.scx").toString();
        List<Permission> asked = new ArrayList<>();
        PermissionPrompt prompt = permissions -> {
            asked.addAll(permissions);

            return CompletableFuture.completedFuture(permissions);
        };
        ModManifest manifest = ModManifestReader.parse(MANIFEST.getBytes(StandardCharsets.UTF_8));
        ModHostOptions options = ScrModTestResources.createOptions(folder.resolve("install"), manifest, prompt)
                                                    .setArguments(List.of("--melee", map, "--lan", "--save", save))
                                                    .setArgumentsTyped(true).build();

        try (ModHost host = ModHost.open(InstanceModSource.of(manifest, new EmptyMod()), options)) {
            SettingValues launchOptions = SettingValues.resolve(ScrLaunchOptions.SCHEMA, Map.of("melee", map, "lan", true, "save", save,
                                                                                                "ums", notTyped));

            ClientOptions.settlePermissions(launchOptions, new LaunchRequest.Builder().build(), host.getRun().getContext());

            Permissions permissions = host.getRun().getContext().getPermissions();

            Assertions.assertEquals(List.of(Permission.ofNetwork()), asked);
            Assertions.assertEquals(PermissionStatus.GRANTED, permissions.getStatus(Permission.ofReadFile(map)));
            Assertions.assertEquals(PermissionStatus.GRANTED, permissions.getStatus(Permission.ofWriteFile(save)));
            Assertions.assertEquals(PermissionStatus.UNDECIDED, permissions.getStatus(Permission.ofReadFile(notTyped)), "an option nobody typed");
        }
    }

    @Test
    void settle_permissions_should_ask_for_the_network_of_a_joined_lan_game(@TempDir @NotNull Path folder) throws Exception {
        List<Permission> asked = new ArrayList<>();
        PermissionPrompt prompt = permissions -> {
            asked.addAll(permissions);

            return CompletableFuture.completedFuture(permissions);
        };
        ModManifest manifest = ModManifestReader.parse(MANIFEST.getBytes(StandardCharsets.UTF_8));
        LaunchRequest request = new LaunchRequest.Builder().setJoin(JoinTarget.parse("127.0.0.1:6118")).build();

        try (ModHost host = ModHost.open(InstanceModSource.of(manifest, new EmptyMod()),
                                         ScrModTestResources.createOptions(folder.resolve("install"), manifest, prompt).build())) {
            ClientOptions.settlePermissions(SettingValues.ofDefaults(ScrLaunchOptions.SCHEMA), request, host.getRun().getContext());

            Assertions.assertEquals(List.of(Permission.ofNetwork()), asked);
        }
    }

    @Test
    void create_should_place_paths_under_a_given_root(@TempDir @NotNull Path root) throws SettingValuesException {
        InstallLayout layout = ClientLaunchScenario.createLayout(root.resolve("userdata").resolve("mods").resolve("scr"));
        ClientOptions options = ClientLaunchScenario.createOptions(layout, null, "--data", "game data",
                                                                   "--melee", "maps/game.scm", "--computer", "random");
        ClientOptions.Melee melee = options.getMelee();

        Assertions.assertSame(layout, options.getInstallLayout());
        Assertions.assertEquals(layout.getRoot().getFolder("game data"), options.getGameDirectory());
        Assertions.assertTrue(options.getOptionStore().getOptions().toSavedValues().isEmpty(), "a run without options starts from the defaults");
        Assertions.assertNotNull(melee);
        Assertions.assertEquals(layout.getMapDirectory().getFile("game.scm"), melee.getMap());
    }

    @Test
    void create_should_resolve_map_and_save_paths_under_the_storage_folder(@TempDir @NotNull Path root) throws SettingValuesException {
        InstallLayout layout = ClientLaunchScenario.createLayout(root);

        ClientOptions options = ClientLaunchScenario.createOptions(layout, null, "--data", "game data", "--ums", "maps/game.scx",
                                                                   "--save", "replays/game.rep");
        ClientOptions.Melee melee = options.getMelee();

        Assertions.assertEquals(LocalFolder.of(root.resolve("game data")), options.getGameDirectory());
        Assertions.assertNotNull(melee);
        Assertions.assertEquals(LocalFile.of(root.resolve("maps/game.scx")), melee.getMap());
        Assertions.assertEquals(LocalFile.of(root.resolve("replays/game.rep")), melee.getSave());

        ClientOptions campaign = ClientLaunchScenario.createOptions(layout, null, "--campaign", "bw-terran-1");
        ClientOptions.Melee campaignGame = campaign.getMelee();

        Assertions.assertNotNull(campaignGame);
        Assertions.assertNull(campaignGame.getMap(), "a mission has no map file");
        Assertions.assertEquals("bw-terran-1", campaignGame.getCampaign());
    }

    @Test
    void create_should_read_initial_replay_camera_and_default_to_unset() throws SettingValuesException {
        ClientOptions options = ClientLaunchScenario.createOptions("--replay", "test.rep", "--camera", "3850,3800.5", "--zoom", "2");

        Assertions.assertEquals(3850, options.getCameraX());
        Assertions.assertEquals(3800.5f, options.getCameraY());
        Assertions.assertEquals(2, options.getZoom());

        ClientOptions defaults = ClientLaunchScenario.createOptions("--replay", "test.rep");

        Assertions.assertTrue(Float.isNaN(defaults.getCameraX()));
        Assertions.assertTrue(Float.isNaN(defaults.getCameraY()));
        Assertions.assertTrue(Float.isNaN(defaults.getZoom()));
    }

    @Test
    void create_should_reject_invalid_camera_and_zoom() {
        Assertions.assertThrows(IllegalArgumentException.class, () -> ClientLaunchScenario.createOptions("--camera", "10,10"));
        Assertions.assertThrows(SettingValuesException.class, () -> ClientLaunchScenario.createOptions("--replay", "test.rep", "--camera", "10"));
        Assertions.assertThrows(SettingValuesException.class, () -> ClientLaunchScenario.createOptions("--replay", "test.rep", "--camera", "NaN,1"));
        Assertions.assertThrows(IllegalArgumentException.class, () -> ClientLaunchScenario.createOptions("--replay", "test.rep", "--zoom", "0"));
        Assertions.assertThrows(SettingValuesException.class, () -> ClientLaunchScenario.createOptions("--replay", "test.rep", "--zoom"));
    }

    @Test
    void create_should_default_audio_to_remastered_independent_of_renderer() throws SettingValuesException {
        Assertions.assertEquals(SoundPathResolver.AudioSet.REMASTERED, ClientLaunchScenario.createOptions().getAudioSet());
        Assertions.assertEquals(SoundPathResolver.AudioSet.REMASTERED, ClientLaunchScenario.createOptions("--renderer", "sd").getAudioSet());
        Assertions.assertEquals(SoundPathResolver.AudioSet.CLASSIC,
                                ClientLaunchScenario.createOptions("--audio", "classic", "--renderer", "hd2").getAudioSet());
        Assertions.assertEquals(SoundPathResolver.AudioSet.REMASTERED, ClientLaunchScenario.createOptions("--audio", "remastered").getAudioSet());
    }

    @Test
    void create_should_reject_unknown_audio_set() {
        Assertions.assertThrows(SettingValuesException.class, () -> ClientLaunchScenario.createOptions("--audio", "hd"));
    }

    @Test
    void create_should_select_renderer_quality_and_reject_unknown_renderer() throws SettingValuesException {
        long videoMemory = GraphicsChoice.HD_VIDEO_MEMORY;

        Assertions.assertEquals(HdRenderAssets.Quality.HD, ClientLaunchScenario.createOptions().getSceneQuality(videoMemory));
        Assertions.assertEquals(HdRenderAssets.Quality.HD2, ClientLaunchScenario.createOptions().getSceneQuality(videoMemory - 1));
        Assertions.assertNull(ClientLaunchScenario.createOptions("--renderer", "sd").getSceneQuality(videoMemory));
        Assertions.assertEquals(HdRenderAssets.Quality.HD2, ClientLaunchScenario.createOptions("--renderer", "hd2").getSceneQuality(videoMemory));
        Assertions.assertEquals(HdRenderAssets.Quality.HD, ClientLaunchScenario.createOptions("--renderer", "hd").getSceneQuality(0));
        Assertions.assertThrows(SettingValuesException.class, () -> ClientLaunchScenario.createOptions("--renderer", "carbot"));
        Assertions.assertThrows(SettingValuesException.class, () -> ClientLaunchScenario.createOptions("--renderer"));
    }

    @Test
    void create_should_read_one_seek_frame() throws SettingValuesException {
        Assertions.assertEquals(42, ClientLaunchScenario.createOptions("--replay", "a.rep", "--seek", "42").getSeekFrame());
        Assertions.assertEquals(-1, ClientLaunchScenario.createOptions("--replay", "a.rep").getSeekFrame());
        Assertions.assertThrows(SettingValuesException.class,
                                () -> ClientLaunchScenario.createOptions("--replay", "a.rep", "--seek", "900", "--seek", "100"));
    }

    @Test
    void create_should_read_the_window_size_as_a_pair_of_integers() throws SettingValuesException {
        ClientOptions options = ClientLaunchScenario.createOptions("--window", "640x480");

        Assertions.assertEquals(new IntegerPair(640, 480), options.findWindowSize());
        Assertions.assertEquals(DisplayMode.WINDOWED, options.findDisplayModeOverride());
        Assertions.assertThrows(SettingValuesException.class, () -> ClientLaunchScenario.createOptions("--window", "0x480"));
        Assertions.assertThrows(SettingValuesException.class, () -> ClientLaunchScenario.createOptions("--window", "640,480"));
        Assertions.assertThrows(SettingValuesException.class, () -> ClientLaunchScenario.createOptions("--window", "319x240"));
        Assertions.assertThrows(SettingValuesException.class, () -> ClientLaunchScenario.createOptions("--window", "320x239"));
        Assertions.assertEquals(new IntegerPair(320, 240), ClientLaunchScenario.createOptions("--window", "320x240").findWindowSize());
        Assertions.assertNull(ClientLaunchScenario.createOptions().findWindowSize());
    }

    @Test
    void create_should_read_the_short_help_option_as_its_alias() throws SettingValuesException {
        Assertions.assertTrue(ClientLaunchScenario.createOptions("-h").isHelp());
        Assertions.assertTrue(ClientLaunchScenario.createOptions("--help").isHelp());
        Assertions.assertFalse(ClientLaunchScenario.createOptions("--replay", "test.rep").isHelp());
    }

    @Test
    void create_should_skip_the_lan_refusals_under_help() throws SettingValuesException {
        Assertions.assertTrue(ClientLaunchScenario.createOptions("--help", "--lan").isHelp());
        Assertions.assertTrue(ClientLaunchScenario.createOptions("--help", "--ums", "b.scx", "--lan", "--slot", "1").isHelp());
        Assertions.assertTrue(ClientLaunchScenario.createOptions("--help", "--ums", "b.scx", "--lan", "--lan-slots", "a:1,a:2").isHelp());
        Assertions.assertTrue(ClientLaunchScenario.createOptions("--help", "--ums", "b.scx", "--join", "127.0.0.1:6118").isHelp());
        Assertions.assertTrue(ClientLaunchScenario.createOptions("--help", "--melee", "a.scm", "--lan", "--computer", "elf").isHelp());
    }

    @Test
    void create_should_reject_partial_speed_label() {
        Assertions.assertThrows(SettingValuesException.class, () -> ClientLaunchScenario.createOptions("--replay", "a.rep", "--speed", "ax"));
    }

    @Test
    void create_should_reject_malformed_values_with_the_option_name() {
        String[][] invalidArguments = {{"--replay", "a.rep", "--seek", ","}, {"--replay", "a.rep", "--console", ":replay"},
                                       {"--replay", "a.rep", "--focus-unit", "x"}, {"--replay", "a.rep", "--camera", "1,y"},
                                       {"--window", "640xlarge"}};

        for (String[] arguments : invalidArguments) {
            String option = arguments[arguments.length - 2].substring(2);
            SettingValuesException exception = Assertions.assertThrows(SettingValuesException.class,
                                                                       () -> ClientLaunchScenario.createOptions(arguments));

            Assertions.assertTrue(exception.getMessage().contains(option), () -> option + ": " + exception.getMessage());
        }
    }

    @Test
    void create_should_read_the_values_the_options_hold() throws SettingValuesException {
        OptionStore store = ClientLaunchScenario.createStore(SAVED_OPTIONS);
        ClientOptions options = ClientLaunchScenario.createOptions(ClientLaunchScenario.createLayout(Path.of("")), store);
        GraphicsSettings graphics = options.getGraphicsSettings();

        Assertions.assertSame(store, options.getOptionStore());
        Assertions.assertTrue(graphics.isFrameRateLimitEnabled());
        Assertions.assertEquals(144, graphics.getFrameRateLimit());
        Assertions.assertEquals(HdRenderAssets.Quality.HD, options.getSceneQuality(GraphicsChoice.HD_VIDEO_MEMORY), "a kept hd2 reads as HD");
        Assertions.assertEquals("Carbot", options.getHdSkin());
        Assertions.assertFalse(options.isHdLighting());
        Assertions.assertEquals(SoundPathResolver.AudioSet.CLASSIC, options.getAudioSet());
        Assertions.assertTrue(options.isNoGrab());
        Assertions.assertEquals(DOUBLE_SPEED_INDEX, options.getSpeedIndex());
        Assertions.assertTrue(options.isMapCompatibility());
        Assertions.assertEquals(ScrOptions.DEFAULT_GAME_SPEED, options.getGameSpeed(), "an option without a saved value has its default");
    }

    @Test
    void create_should_apply_the_options_changed_later_in_the_run() throws SettingValuesException {
        OptionStore store = ClientLaunchScenario.createStore(Map.of());
        ClientOptions options = ClientLaunchScenario.createOptions(ClientLaunchScenario.createLayout(Path.of("")), store);
        Map<Integer, Integer> keys = Map.of(MOVE, (int) ';');

        store.getOptions().set(ScrOptions.SOUND_EFFECTS_VOLUME, CHANGED_SOUND_EFFECTS_VOLUME);
        store.getOptions().set(ScrOptions.GAMMA, BRIGHT_GAMMA);
        store.getOptions().set(ScrOptions.SHOW_FRAME_RATE, true);
        store.getOptions().set(ScrOptions.GAME_SPEED, CHANGED_GAME_SPEED);
        store.getOptions().set(ScrOptions.MOUSE_CONFINE, false);
        store.getOptions().set(ScrOptions.HOTKEYS, HotkeyBindingsUtils.toBindings(keys));
        store.getEngineSettings().set(EngineSettings.VSYNC, VsyncMode.ADAPTIVE);
        store.getEngineSettings().set(EngineSettings.WINDOW_MODE, DisplayMode.BORDERLESS);

        Assertions.assertEquals(CHANGED_SOUND_EFFECTS_VOLUME, options.getSoundSettings().getSoundEffectsVolume());
        Assertions.assertEquals(BRIGHT_GAMMA, options.getGraphicsSettings().getGamma());
        Assertions.assertTrue(options.getInterfaceSettings().isFrameRateShown());
        Assertions.assertEquals(CHANGED_GAME_SPEED, options.getGameSpeed());
        Assertions.assertTrue(options.isNoGrab());
        Assertions.assertEquals(keys, options.getHotkeys());
        Assertions.assertEquals(VsyncMode.ADAPTIVE, options.getVsync());
        Assertions.assertEquals(DisplayMode.BORDERLESS, options.getDisplayMode());
    }

    @Test
    void create_should_let_a_choice_replace_the_display_values_of_the_launch_options() throws SettingValuesException {
        OptionStore store = ClientLaunchScenario.createStore(Map.of());
        ClientOptions options = ClientLaunchScenario.createOptions(ClientLaunchScenario.createLayout(Path.of("")), store,
                                                                   "--window", "640x480", "--vsync", "adaptive");

        Assertions.assertEquals(DisplayMode.WINDOWED, options.findDisplayModeOverride());
        Assertions.assertEquals(VsyncMode.ADAPTIVE, options.findVsyncOverride());

        store.getEngineSettings().set(EngineSettings.WINDOW_MODE, DisplayMode.FULLSCREEN);
        store.getEngineSettings().set(EngineSettings.VSYNC, VsyncMode.ON);

        Assertions.assertNull(options.findDisplayModeOverride());
        Assertions.assertNull(options.findVsyncOverride());
        Assertions.assertEquals(DisplayMode.FULLSCREEN, options.getDisplayMode());
        Assertions.assertEquals(VsyncMode.ON, options.getVsync());
    }

    @Test
    void create_should_keep_the_display_values_of_a_controlled_run_apart_from_the_engine_settings() throws SettingValuesException {
        OptionStore store = ClientLaunchScenario.createStore(Map.of());

        store.getEngineSettings().set(EngineSettings.WINDOW_MODE, DisplayMode.BORDERLESS);
        store.getEngineSettings().set(EngineSettings.VSYNC, VsyncMode.ON);

        ClientOptions options = ClientLaunchScenario.createOptions(ClientLaunchScenario.createLayout(Path.of("")), store, "--control", "0");

        Assertions.assertEquals(DisplayMode.WINDOWED, options.findDisplayModeOverride());
        Assertions.assertEquals(VsyncMode.OFF, options.findVsyncOverride());

        options.getOptionStore().getEngineSettings().set(EngineSettings.WINDOW_MODE, DisplayMode.FULLSCREEN);

        Assertions.assertEquals(DisplayMode.FULLSCREEN, options.findDisplayModeOverride());
        Assertions.assertEquals(DisplayMode.BORDERLESS, store.getEngineSettings().get(EngineSettings.WINDOW_MODE));
    }

    @Test
    void create_should_let_launch_options_override_the_options_for_the_run() throws SettingValuesException {
        OptionStore store = ClientLaunchScenario.createStore(SAVED_OPTIONS);
        InstallLayout layout = ClientLaunchScenario.createLayout(Path.of(""));

        store.getEngineSettings().set(EngineSettings.VSYNC, VsyncMode.ADAPTIVE);

        ClientOptions fromOptions = ClientLaunchScenario.createOptions(layout, store);

        Assertions.assertEquals(VsyncMode.ADAPTIVE, fromOptions.getVsync());
        Assertions.assertEquals(144, fromOptions.getGraphicsSettings().getFrameRateLimit());
        Assertions.assertEquals(HdRenderAssets.Quality.HD, fromOptions.getSceneQuality(GraphicsChoice.HD_VIDEO_MEMORY));
        Assertions.assertEquals("Carbot", fromOptions.getHdSkin());
        Assertions.assertEquals(SoundPathResolver.AudioSet.CLASSIC, fromOptions.getAudioSet());
        Assertions.assertNull(fromOptions.getLocale(), "the locale comes from --locale only");
        Assertions.assertNull(fromOptions.findVsyncOverride());
        Assertions.assertEquals(144, fromOptions.getEffectiveFrameRateLimit());

        // Another run of the client reads the same options.
        store = new OptionStore(store.getOptions(), store.getEngineSettings());

        ClientOptions overridden = ClientLaunchScenario.createOptions(layout, store, "--vsync", "off", "--max-fps", "60",
                                                                      "--hd-skin", "default", "--renderer", "sd",
                                                                      "--audio", "remastered",
                                                                      "--locale", "enUS");

        Assertions.assertEquals(VsyncMode.ADAPTIVE, store.getEngineSettings().get(EngineSettings.VSYNC), "--vsync applies to the run only");
        Assertions.assertEquals(144, overridden.getGraphicsSettings().getFrameRateLimit(), "--max-fps applies to the run only");
        Assertions.assertEquals(VsyncMode.OFF, overridden.findVsyncOverride());
        Assertions.assertEquals(60, overridden.getEffectiveFrameRateLimit());
        Assertions.assertNull(overridden.getHdSkin());
        Assertions.assertNull(overridden.getSceneQuality(GraphicsChoice.HD_VIDEO_MEMORY));
        Assertions.assertEquals(SoundPathResolver.AudioSet.REMASTERED, overridden.getAudioSet());
        Assertions.assertEquals("enUS", overridden.getLocale());

        ClientOptions none = ClientLaunchScenario.createOptions(layout, null);

        Assertions.assertNull(none.getHdSkin());
        Assertions.assertEquals(SoundPathResolver.AudioSet.REMASTERED, none.getAudioSet());
        Assertions.assertNotSame(store, none.getOptionStore());
    }

    @Test
    void find_frame_limit_override_should_prefer_max_fps_to_the_limit_of_the_options() throws SettingValuesException {
        OptionStore store = ClientLaunchScenario.createStore(SAVED_OPTIONS);
        InstallLayout layout = ClientLaunchScenario.createLayout(Path.of(""));

        ClientOptions fromOptions = ClientLaunchScenario.createOptions(layout, store);
        ClientOptions limited = ClientLaunchScenario.createOptions(layout, store, "--max-fps", String.valueOf(RUN_FRAME_RATE_LIMIT));
        ClientOptions unlimited = ClientLaunchScenario.createOptions(layout, store, "--max-fps", "0");

        Assertions.assertEquals(144, fromOptions.findFrameLimitOverride());
        Assertions.assertEquals(RUN_FRAME_RATE_LIMIT, limited.findFrameLimitOverride());
        Assertions.assertNull(unlimited.findFrameLimitOverride(), "--max-fps 0 leaves the limits of the engine settings");
        Assertions.assertEquals(0, unlimited.getEffectiveFrameRateLimit(), "--max-fps 0 throttles nothing");
        Assertions.assertTrue(unlimited.getGraphicsSettings().isFrameRateLimitEnabled(), "--max-fps applies to the run only");
    }

    @Test
    void create_should_read_the_data_folder_option_and_let_data_override_it() throws SettingValuesException {
        OptionStore store = ClientLaunchScenario.createStore(Map.of("paths.data", "games/SC"));
        InstallLayout layout = ClientLaunchScenario.createLayout(Path.of(""));

        ClientOptions fromOptions = ClientLaunchScenario.createOptions(layout, store);

        Assertions.assertEquals(fromOptions.getInstallLayout().getRoot().getFolder("games/SC"), fromOptions.getGameDirectory());
        Assertions.assertEquals("option paths.data", fromOptions.getDataDirectory().getSource());

        ClientOptions overridden = ClientLaunchScenario.createOptions(layout, store, "--data", "other");

        Assertions.assertEquals(overridden.getInstallLayout().getRoot().getFolder("other"), overridden.getGameDirectory());
        Assertions.assertEquals("--data", overridden.getDataDirectory().getSource());

        // Without --data or paths.data: -Dsc4j.data (set by the build for tests) or <install root>/data.
        ClientOptions none = ClientLaunchScenario.createOptions(layout, null);
        String property = System.getProperty(InstallLayout.DATA_PROPERTY, "");
        Path expectedDirectory = Path.of("").toAbsolutePath().resolve(property.isBlank() ? "data" : property).normalize();

        Assertions.assertEquals(LocalFolder.of(expectedDirectory), none.getGameDirectory());
    }

    @Test
    void create_should_ignore_the_options_when_the_data_folder_is_not_a_path() throws SettingValuesException {
        OptionStore store = ClientLaunchScenario.createStore(Map.of("paths.data", NOT_A_PATH, "graphics.gamma", (long) BRIGHT_GAMMA));
        InstallLayout layout = ClientLaunchScenario.createLayout(Path.of(""));
        ClientOptions options = ClientLaunchScenario.createOptions(layout, store);
        OptionStore shown = options.getOptionStore();

        Assertions.assertEquals(NEUTRAL_GAMMA, options.getGraphicsSettings().getGamma());
        Assertions.assertEquals(ClientLaunchScenario.createOptions(layout, null).getGameDirectory(), options.getGameDirectory());

        Assertions.assertNotSame(store, shown, "the menus keep their choices for the run only");
        Assertions.assertSame(store.getEngineSettings(), shown.getEngineSettings());
        Assertions.assertEquals(NEUTRAL_GAMMA, shown.getOptions().get(ScrOptions.GAMMA), "the menus show the defaults the client runs with");

        shown.getOptions().set(ScrOptions.GAMMA, BRIGHT_GAMMA);

        Assertions.assertEquals(BRIGHT_GAMMA, options.getGraphicsSettings().getGamma());
        Assertions.assertEquals(NOT_A_PATH, store.getOptions().get(ScrOptions.DATA_FOLDER));
        Assertions.assertEquals(0, store.getOptions().getChangeCount(), "the ignored options stay as they are");
    }

    @Test
    void create_should_keep_the_native_graphics_defaults_until_set() throws SettingValuesException {
        GraphicsSettings defaults = new GraphicsSettings(OptionStore.createDefaults());

        Assertions.assertTrue(defaults.isSmoothTurning(), "SC:R's UseHDRotation defaults to on");
        Assertions.assertTrue(defaults.isShadowStacking(), "SC:R's ShadowStacking defaults to on");
        Assertions.assertEquals(NEUTRAL_GAMMA, defaults.getGamma());

        OptionStore store = ClientLaunchScenario.createStore(Map.of("graphics.smoothTurning", false, "graphics.shadowStacking", false,
                                                                    "graphics.gamma", (long) BRIGHT_GAMMA));
        InstallLayout layout = ClientLaunchScenario.createLayout(Path.of(""));
        GraphicsSettings graphics = ClientLaunchScenario.createOptions(layout, store).getGraphicsSettings();

        Assertions.assertFalse(graphics.isSmoothTurning());
        Assertions.assertFalse(graphics.isShadowStacking());
        Assertions.assertEquals(BRIGHT_GAMMA, graphics.getGamma());
    }

    @Test
    void create_should_keep_the_native_sound_defaults_until_set() throws SettingValuesException {
        Map<String, Object> saved = new LinkedHashMap<>();

        saved.put("audio.set", "classic");
        saved.put("audio.musicVolume", 40L);
        saved.put("audio.unitSpeech", false);
        saved.put("audio.sfxEnabled", false);
        saved.put("audio.sfxVolume", 75L);
        saved.put("audio.gameSubtitles", false);

        InstallLayout layout = ClientLaunchScenario.createLayout(Path.of(""));
        SoundSettings sound = ClientLaunchScenario.createOptions(layout, ClientLaunchScenario.createStore(saved)).getSoundSettings();

        Assertions.assertEquals(40, sound.getMusicVolume());
        Assertions.assertTrue(sound.isMusicEnabled(), "absent values keep the native default");
        Assertions.assertEquals(75, sound.getSoundEffectsVolume());
        Assertions.assertFalse(sound.isSoundEffectsEnabled());
        Assertions.assertFalse(sound.isUnitSpeech());
        Assertions.assertTrue(sound.isUnitAcknowledgments());
        Assertions.assertFalse(sound.isGameSubtitles());
    }

    @Test
    void create_should_keep_the_sound_set_of_the_start_after_another_one_is_chosen() throws SettingValuesException {
        OptionStore store = ClientLaunchScenario.createStore(Map.of());
        ClientOptions options = ClientLaunchScenario.createOptions(ClientLaunchScenario.createLayout(Path.of("")), store);

        store.getOptions().set(ScrOptions.AUDIO_SET, SoundPathResolver.AudioSet.CLASSIC);

        Assertions.assertEquals(SoundPathResolver.AudioSet.REMASTERED, options.getAudioSet());
    }

    @Test
    void create_should_let_a_choice_replace_the_values_of_the_launch_options() throws SettingValuesException {
        OptionStore store = ClientLaunchScenario.createStore(Map.of());
        ClientOptions options = ClientLaunchScenario.createOptions(ClientLaunchScenario.createLayout(Path.of("")), store,
                                                                   "--gamma", String.valueOf(BRIGHT_GAMMA), "--sd-filter", "3",
                                                                   "--hd-console", "centered", "--smooth-turning", "false");

        Assertions.assertEquals(BRIGHT_GAMMA, options.getGraphicsSettings().getGamma());
        Assertions.assertEquals(3, options.getGraphicsSettings().getSdFilterMode());
        Assertions.assertFalse(options.getInterfaceSettings().isConsoleSplit());
        Assertions.assertFalse(options.getGraphicsSettings().isSmoothTurning());
        Assertions.assertTrue(store.getOptions().toSavedValues().isEmpty(), "the launch options apply to the run only");

        store.getOptions().set(ScrOptions.GAMMA, BRIGHT_GAMMA + 1);

        Assertions.assertEquals(BRIGHT_GAMMA + 1, options.getGraphicsSettings().getGamma());
        Assertions.assertEquals(3, options.getGraphicsSettings().getSdFilterMode(), "the other launch options still apply");
    }

    @Test
    void create_should_read_saved_hotkey_bindings() throws SettingValuesException {
        OptionStore store = ClientLaunchScenario.createStore(Map.of("input.mouseConfine", false));
        Map<Integer, Integer> keys = new LinkedHashMap<>();

        keys.put(MOVE, (int) ';');
        keys.put(STOP, (int) 's');
        keys.put(TRAIN_SCV, (int) 'ㅅ');

        store.getOptions().set(ScrOptions.HOTKEY_PROFILE, HotkeyProfile.DEVICE);
        store.getOptions().set(ScrOptions.HOTKEYS, HotkeyBindingsUtils.toBindings(keys));

        Map<String, Object> saved = store.getOptions().toSavedValues();

        Assertions.assertEquals(Map.of("STR_MAKE_T_SCV", "'ㅅ'", "STR_MOVE", "';'", "STR_STOP", "'s'"), saved.get(ScrOptions.HOTKEYS.getName()));

        InstallLayout layout = ClientLaunchScenario.createLayout(Path.of(""));
        ClientOptions options = ClientLaunchScenario.createOptions(layout, ClientLaunchScenario.createStore(saved));

        Assertions.assertEquals(keys, options.getHotkeys());
        Assertions.assertEquals(HotkeyProfile.DEVICE, options.getHotkeyProfile());
        Assertions.assertTrue(options.isNoGrab());

        options.getOptionStore().getOptions().set(ScrOptions.HOTKEY_PROFILE, HotkeyProfile.NO_HOTKEYS.toLowerCase(Locale.ROOT));

        Assertions.assertEquals(HotkeyProfile.NO_HOTKEYS, options.getHotkeyProfile());
    }
}
