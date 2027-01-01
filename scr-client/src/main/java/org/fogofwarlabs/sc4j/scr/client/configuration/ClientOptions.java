package org.fogofwarlabs.sc4j.scr.client.configuration;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.file.LocalFile;
import org.fogofwarlabs.sc4j.base.file.LocalFolder;
import org.fogofwarlabs.sc4j.base.log.LogLevel;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.base.permission.Permission;
import org.fogofwarlabs.sc4j.engine.mod.*;
import org.fogofwarlabs.sc4j.manifest.settings.*;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValues;
import org.fogofwarlabs.sc4j.net.NetworkAddress;
import org.fogofwarlabs.sc4j.scr.client.ReplayPlayback;
import org.fogofwarlabs.sc4j.scr.client.audio.SoundSettings;
import org.fogofwarlabs.sc4j.scr.client.ui.input.HotkeyBindingsUtils;
import org.fogofwarlabs.sc4j.scr.client.ui.input.HotkeyProfile;
import org.fogofwarlabs.sc4j.scr.data.format.casc.SoundPathResolver;
import org.fogofwarlabs.sc4j.scr.game.frame.GameSpeed;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.session.setup.MeleeGameSetup;
import org.fogofwarlabs.sc4j.scr.net.discovery.LanPresenceInformation;
import org.fogofwarlabs.sc4j.scr.render.hd.HdRenderAssets;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Holds the client's launch options ({@link ScrLaunchOptions}), gives typed access to the run's options and engine display settings
 * ({@link OptionStore}), and checks the rules between launch options.
 */
public final class ClientOptions {
    private static final @NotNull Logger LOGGER = Logger.of(ClientOptions.class);

    /**
     * The video memory of a graphics device that is not known yet, as a device that reports none.
     */
    private static final long UNKNOWN_VIDEO_MEMORY = 0;

    private static final @NotNull String CONSOLE_REPLAY_SUFFIX = ":replay";
    private static final @NotNull String HD_CONSOLE_CENTERED = "centered";

    private static final @NotNull String DEFAULT_MELEE_RACE = "terran";
    private static final @NotNull String DEFAULT_MELEE_COMPUTERS = "";
    private static final @NotNull String DEFAULT_PLAYER_NAME = "Player";
    /**
     * The UDP port of a hosted LAN game. It differs from the game port, which another client of the same machine keeps.
     */
    private static final int DEFAULT_LAN_PORT = 6118;
    private static final int DEFAULT_LAN_PLAYERS = 1;
    /**
     * The race of a joining player: a melee game starts only after every player has chosen a race.
     */
    private static final @NotNull String DEFAULT_JOIN_RACE = "random";

    /**
     * The launch options that exclude {@code --join}: they choose a game or belong to its host.
     */
    private static final @NotNull List<@NotNull SettingDefinition<?>> JOIN_EXCLUSIONS = List.of(
            ScrLaunchOptions.MELEE, ScrLaunchOptions.UMS, ScrLaunchOptions.CAMPAIGN, ScrLaunchOptions.LAN,
            ScrLaunchOptions.SLOT, ScrLaunchOptions.COMPUTER, ScrLaunchOptions.GAME_SPEED, ScrLaunchOptions.RANDOM_SEED
    );

    /**
     * The launch options that require {@code --lan}.
     */
    private static final @NotNull List<@NotNull SettingDefinition<?>> LAN_HOST_OPTIONS = List.of(
            ScrLaunchOptions.LAN_PORT, ScrLaunchOptions.LAN_PLAYERS, ScrLaunchOptions.LAN_SLOTS
    );

    /**
     * A single-player game against computer players ({@code --melee}), with the map's own settings ({@code --ums}),
     * or a built-in campaign mission ({@code --campaign}); with {@code --lan} a melee or Use Map Settings game is hosted as a LAN game instead.
     */
    public static final class Melee {
        private final @Nullable LocalFile map;
        private final @Nullable String campaign;
        private final boolean usingMapSettings;
        private final boolean briefingSkipped;
        private final @Nullable LanHost lanHost;

        private final @NotNull String name;
        private final @NotNull String race;
        private final int slot;
        private final @NotNull String computers;

        private final int speed;
        private final @Nullable Integer randomSeed;
        private final @Nullable LocalFile save;

        /**
         * Creates a {@link Melee} instance.
         * <p>
         * A campaign mission has no map file. With the map's own settings the slot is the index among the map's human slots.
         *
         * @param map              the map file or raw {@code .chk}, or {@code null} for a campaign mission
         * @param campaign         the built-in campaign mission ({@code --campaign}: index or launch name such as {@code bw-terran-1})
         * @param usingMapSettings whether the map's own settings fix players, races and forces ({@code --ums})
         * @param briefingSkipped  whether the game starts without the briefing of the map ({@code --skip-briefing})
         * @param lanHost          how the game is hosted as a LAN game ({@code --lan}), or {@code null} for a single-player game
         * @param name             the human player's name ({@code --name})
         * @param race             the human race: {@code terran}, {@code zerg}, {@code protoss} or {@code random} ({@code --race})
         * @param slot             the human player's slot ({@code --slot})
         * @param computers        the comma-separated computer races ({@code --computer})
         * @param speed            the game speed {@code 0..6}, {@code 6 = Fastest} ({@code --game-speed})
         * @param randomSeed       the startup seed of the game ({@code --random-seed}), or {@code null} for a seed from the clock
         * @param save             where the replay is saved at the end, or {@code null} for the default path ({@code --save})
         */
        Melee(@Nullable LocalFile map, @Nullable String campaign, boolean usingMapSettings, boolean briefingSkipped, @Nullable LanHost lanHost,
              @NotNull String name, @NotNull String race, int slot,
              @NotNull String computers,
              int speed,
              @Nullable Integer randomSeed,
              @Nullable LocalFile save) {
            this.map              = map;
            this.campaign         = campaign;
            this.usingMapSettings = usingMapSettings;
            this.briefingSkipped  = briefingSkipped;
            this.lanHost          = lanHost;

            this.name      = name;
            this.race      = race;
            this.slot      = slot;
            this.computers = computers;

            this.speed      = speed;
            this.randomSeed = randomSeed;
            this.save       = save;
        }

        /**
         * @return the map file, or {@code null} for a campaign mission
         */
        public @Nullable LocalFile getMap() {
            return this.map;
        }

        /**
         * @return the campaign ID, or {@code null} when absent
         */
        public @Nullable String getCampaign() {
            return this.campaign;
        }

        /**
         * @return {@code true} if the map supplies game rules, {@code false} otherwise
         */
        public boolean isUsingMapSettings() {
            return this.usingMapSettings;
        }

        /**
         * @return {@code true} if the game shows the briefing of its map before it starts, {@code false} otherwise
         */
        public boolean isBriefingShown() {
            return this.usingMapSettings && !this.briefingSkipped;
        }

        /**
         * Finds how the game is hosted as a LAN game ({@code --lan}).
         *
         * @return the settings of the hosted game, or {@code null} for a single-player game
         */
        public @Nullable LanHost findLanHost() {
            return this.lanHost;
        }

        /**
         * @return the name of the player of a single-player game
         */
        public @NotNull String getName() {
            return this.name;
        }

        /**
         * @return the local player race
         */
        public @NotNull String getRace() {
            return this.race;
        }

        /**
         * @return the local player slot
         */
        public int getSlot() {
            return this.slot;
        }

        /**
         * @return the computer-player specification
         */
        public @NotNull String getComputers() {
            return this.computers;
        }

        /**
         * Reads the computer races of the computer-player specification ({@link MeleeGameSetup#parseRaces}), none for an empty one.
         *
         * @return the computer races in the order of the specification
         * @throws IllegalArgumentException if a name is not a race
         */
        public int @NotNull [] parseComputerRaces() {
            return MeleeGameSetup.parseRaces(this.computers);
        }

        /**
         * @return the initial game speed
         */
        public int getSpeed() {
            return this.speed;
        }

        /**
         * Finds the startup seed of the game.
         *
         * @return the seed, any {@code int}, or {@code null} for a seed from the clock
         */
        public @Nullable Integer findRandomSeed() {
            return this.randomSeed;
        }

        /**
         * @return the replay destination, or {@code null} to use the default path
         */
        public @Nullable LocalFile getSave() {
            return this.save;
        }
    }

    /**
     * How a game is hosted as a LAN game ({@code --lan}).
     */
    public static final class LanHost {
        private final int port;
        private final int players;
        private final @NotNull Map<@NotNull String, @NotNull Integer> playerSlots;
        private final @Nullable String playerName;

        /**
         * Creates a {@link LanHost} instance.
         *
         * @param port        the UDP port of the game ({@code --lan-port})
         * @param players     the number of human players, the host included, that the game starts with ({@code --lan-players})
         * @param playerSlots the slots of players by name ({@code --lan-slots}), each as the index among the player slots of the map
         * @param playerName  the name of the local player ({@code --name}), or {@code null} for the name of the client's player
         */
        LanHost(int port, int players, @NotNull Map<@NotNull String, @NotNull Integer> playerSlots, @Nullable String playerName) {
            this.port        = port;
            this.players     = players;
            this.playerSlots = Collections.unmodifiableMap(new LinkedHashMap<>(playerSlots));
            this.playerName  = playerName;
        }

        /**
         * @return the UDP port of the game
         */
        public int getPort() {
            return this.port;
        }

        /**
         * @return the number of human players, the host included, that the game starts with
         */
        public int getPlayers() {
            return this.players;
        }

        /**
         * @return the slots of players by name, in the order of the launch option, each as the index among the player slots of the map; empty if the option is not given
         */
        public @NotNull Map<@NotNull String, @NotNull Integer> getPlayerSlots() {
            return this.playerSlots;
        }

        /**
         * Finds the name of the local player that the launch options give.
         *
         * @return the name, or {@code null} for the name of the client's player
         */
        public @Nullable String findPlayerName() {
            return this.playerName;
        }
    }

    /**
     * A LAN game that the client joins ({@code --join}).
     */
    public static final class LanJoin {
        private final @NotNull NetworkAddress address;
        private final @NotNull String race;
        private final @Nullable String playerName;
        private final boolean briefingSkipped;

        /**
         * Creates a {@link LanJoin} instance.
         *
         * @param address         the address of the game
         * @param race            the race of the local player: {@code terran}, {@code zerg}, {@code protoss} or {@code random} ({@code --race})
         * @param playerName      the name of the local player ({@code --name}), or {@code null} for the name of the client's player
         * @param briefingSkipped whether the client reports itself ready without waiting for the player ({@code --skip-briefing})
         */
        LanJoin(@NotNull NetworkAddress address, @NotNull String race, @Nullable String playerName, boolean briefingSkipped) {
            this.address         = address;
            this.race            = race;
            this.playerName      = playerName;
            this.briefingSkipped = briefingSkipped;
        }

        /**
         * @return the address of the game
         */
        public @NotNull NetworkAddress getAddress() {
            return this.address;
        }

        /**
         * @return the race of the local player
         */
        public @NotNull String getRace() {
            return this.race;
        }

        /**
         * Finds the name of the local player that the launch options give.
         *
         * @return the name, or {@code null} for the name of the client's player
         */
        public @Nullable String findPlayerName() {
            return this.playerName;
        }

        /**
         * @return {@code true} if the client reports itself ready as soon as the briefing is open, {@code false} if the player does
         */
        public boolean isBriefingSkipped() {
            return this.briefingSkipped;
        }
    }

    /**
     * Creates a {@link ClientOptions} instance from the values of the launch options ({@link ScrLaunchOptions#SCHEMA}) and the replay of the
     * launch request, with relative paths and the client folders below a given root. The launch options given for an option or engine display
     * setting become run values of the store ({@link OptionStore#setRunValue}), which apply until the value is chosen in the run. A hidden run, a
     * controlled run, {@code --help}, a client without a run and a run whose options are ignored (a data folder that is not a path) start from the
     * defaults of the options and keep the menus' choices for the run only.
     *
     * @param launchOptions the values of the launch options, of {@link ScrLaunchOptions#SCHEMA}
     * @param request       the launch request, which holds the replay, the address of a LAN game to join, the input script, the control port and the hidden window
     * @param layout        the client root and its folders
     * @param run           the store of the run's options ({@link ScrOptions}) and engine settings (vertical sync, window mode) that the client starts from and keeps the menus' choices in, or {@code null} for a client without a run
     * @return the created {@link ClientOptions} instance
     * @throws IllegalArgumentException if a launch option needs or excludes another one, or a value of a composite form is out of its range
     */
    public static @NotNull ClientOptions create(@NotNull SettingValues launchOptions, @NotNull LaunchRequest request, @NotNull InstallLayout layout,
                                                @Nullable OptionStore run) {
        ReplayRequest replay = request.findReplay();
        LocalFile replayPath = replay != null ? replay.getFile() : null;
        boolean controlled = request.findControlPort() != null;
        boolean hidden = request.isHidden();

        boolean help = isSet(launchOptions, ScrLaunchOptions.HELP);
        float contentScale = readScale(launchOptions, ScrLaunchOptions.CONTENT_SCALE, "--content-scale", 1);

        String data = launchOptions.find(ScrLaunchOptions.DATA.getKey());
        InstallLayout.DataDirectory dataDirectory = data == null ? null
                                                                 : new InstallLayout.DataDirectory(layout.resolveUserFolder(data), "--data");

        int previewSteps = readInteger(launchOptions, ScrLaunchOptions.PREVIEW_STEPS, 0);
        int focusUnit = readInteger(launchOptions, ScrLaunchOptions.FOCUS_UNIT, -1);
        int unitFrame = readInteger(launchOptions, ScrLaunchOptions.UNIT_FRAME, 0);
        boolean mirrorUnit = isSet(launchOptions, ScrLaunchOptions.MIRROR_UNIT);
        int imageAnimation = readInteger(launchOptions, ScrLaunchOptions.IMAGE_ANIMATION, -1);
        int imageSteps = readInteger(launchOptions, ScrLaunchOptions.IMAGE_STEPS, 0);
        boolean inspectMap = isSet(launchOptions, ScrLaunchOptions.INSPECT_MAP);

        boolean playRequested = isSet(launchOptions, ScrLaunchOptions.PLAY);
        int seekFrame = readInteger(launchOptions, ScrLaunchOptions.SEEK, -1);

        DecimalPair camera = launchOptions.find(ScrLaunchOptions.CAMERA.getKey());
        float cameraX = camera == null ? Float.NaN : (float) camera.getFirst();
        float cameraY = camera == null ? Float.NaN : (float) camera.getSecond();
        float zoom = readScale(launchOptions, ScrLaunchOptions.ZOOM, "--zoom", Float.NaN);

        if (camera != null && (!Float.isFinite(cameraX) || !Float.isFinite(cameraY))) {
            throw Exceptions.newIllegalArgumentException("--camera coordinates must be finite.");
        }

        String console = launchOptions.find(ScrLaunchOptions.CONSOLE.getKey());
        boolean consoleReplayControls = console != null && console.endsWith(CONSOLE_REPLAY_SUFFIX);
        String consoleSlot = consoleReplayControls ? console.substring(0, console.length() - CONSOLE_REPLAY_SUFFIX.length()) : console;
        int consolePlayer = consoleSlot == null ? -1 : ClientValuesUtils.parseInteger("--console", consoleSlot);

        String locale = launchOptions.find(ScrLaunchOptions.LOCALE.getKey());

        String debugLayers = launchOptions.find(ScrLaunchOptions.DEBUG.getKey());
        IntegerPair windowSize = launchOptions.find(ScrLaunchOptions.WINDOW.getKey());

        String melee = launchOptions.find(ScrLaunchOptions.MELEE.getKey());
        String ums = launchOptions.find(ScrLaunchOptions.UMS.getKey());
        String campaign = launchOptions.find(ScrLaunchOptions.CAMPAIGN.getKey());
        String save = launchOptions.find(ScrLaunchOptions.SAVE.getKey());
        LocalFile meleeMap = null;

        if ((melee != null ? 1 : 0) + (ums != null ? 1 : 0) + (campaign != null ? 1 : 0) > 1) {
            throw Exceptions.newIllegalArgumentException("--melee, --ums and --campaign exclude each other.");
        }

        if (melee != null) {
            meleeMap = layout.resolveUserPath(melee);
        }

        if (ums != null) {
            meleeMap = layout.resolveUserPath(ums);
        }

        boolean lan = isSet(launchOptions, ScrLaunchOptions.LAN);
        JoinTarget join = request.findJoin();

        if (!help) {
            checkGameOptions(launchOptions, request);
            checkRunOptions(launchOptions, request);
        }

        // A hidden or controlled run and --help start from the defaults and keep the menus' choices for this run only.
        OptionStore store = hidden || controlled || help || run == null ? OptionStore.createDefaults() : run;
        String dataFolder = null;

        // A hidden or controlled run opens no tips at a mission start.
        if (hidden || controlled) {
            store.getOptions().set(ScrOptions.SHOW_TIPS, false);
        }

        try {
            // A data folder that is not a path ignores all options.
            dataFolder = readDataFolder(store.getOptions(), layout);
        } catch (IllegalArgumentException exception) {
            LOGGER.warning("OPTIONS IGNORED: {0}", exception.getMessage());

            // The client runs with the defaults, which the menus show and keep for this run only.
            store = OptionStore.createDefaults(store.getEngineSettings());
        }

        if (dataDirectory == null) {
            dataDirectory = layout.resolveDataDirectory(dataFolder);
        }

        String playerName = launchOptions.find(ScrLaunchOptions.NAME.getKey());

        if (playerName != null && (lan || join != null) && !help) {
            checkLanPlayerName(ScrLaunchOptions.NAME, playerName);
        }

        boolean briefingSkipped = isSet(launchOptions, ScrLaunchOptions.SKIP_BRIEFING);
        LanHost lanHost = lan && !help ? createLanHost(launchOptions, playerName) : null;
        Melee meleeGame = null;

        if (meleeMap != null || campaign != null) {
            meleeGame = new Melee(meleeMap, campaign, ums != null, briefingSkipped, lanHost,
                                  readText(launchOptions, ScrLaunchOptions.NAME, DEFAULT_PLAYER_NAME),
                                  readText(launchOptions, ScrLaunchOptions.RACE, DEFAULT_MELEE_RACE),
                                  readInteger(launchOptions, ScrLaunchOptions.SLOT, 0),
                                  readText(launchOptions, ScrLaunchOptions.COMPUTER, DEFAULT_MELEE_COMPUTERS),
                                  readInteger(launchOptions, ScrLaunchOptions.GAME_SPEED, GameSpeed.FASTEST),
                                  launchOptions.find(ScrLaunchOptions.RANDOM_SEED.getKey()),
                                  save == null ? null : layout.resolveUserPath(save));
        }

        // A game that shows a menu screen first has its races checked before the menus open.
        if (meleeGame != null && (lan || meleeGame.isBriefingShown()) && !help) {
            MeleeGameSetup.parseRace(meleeGame.getRace());
            meleeGame.parseComputerRaces();
        }

        NetworkAddress joinAddress = join == null ? null : join.findAddress();
        LanJoin lanJoin = null;

        if (joinAddress != null && !help) {
            lanJoin = new LanJoin(joinAddress, readText(launchOptions, ScrLaunchOptions.RACE, DEFAULT_JOIN_RACE), playerName, briefingSkipped);

            MeleeGameSetup.parseRace(lanJoin.getRace());
        }

        setRunValues(store, launchOptions);

        return new ClientOptions(layout,
                                 dataDirectory,
                                 replayPath,
                                 previewSteps,
                                 focusUnit, unitFrame, mirrorUnit,
                                 imageAnimation, imageSteps,
                                 controlled, hidden, contentScale,
                                 inspectMap || focusUnit >= 0,
                                 playRequested,
                                 seekFrame,
                                 help,
                                 cameraX, cameraY, zoom,
                                 launchOptions.find(ScrLaunchOptions.RENDERER.getKey()),
                                 launchOptions.find(ScrLaunchOptions.MAXIMUM_FPS.getKey()),
                                 consolePlayer, consoleReplayControls,
                                 debugLayers,
                                 windowSize,
                                 locale,
                                 meleeGame, lanJoin,
                                 store);
    }

    /**
     * Sets the launch options given for an option or engine display setting as its run values ({@link OptionStore#setRunValue}).
     *
     * @param store         the store of the run's options and engine settings
     * @param launchOptions the values of the launch options
     */
    private static void setRunValues(@NotNull OptionStore store, @NotNull SettingValues launchOptions) {
        String hdConsole = launchOptions.find(ScrLaunchOptions.HD_CONSOLE.getKey());
        Boolean noGrab = launchOptions.find(ScrLaunchOptions.NO_GRAB.getKey());

        setRunValue(store, ScrOptions.HD_SKIN, launchOptions, ScrLaunchOptions.HD_SKIN);
        setRunValue(store, ScrOptions.HD_LIGHTING, launchOptions, ScrLaunchOptions.HD_LIGHTING);
        setRunValue(store, ScrOptions.SMOOTH_TURNING, launchOptions, ScrLaunchOptions.SMOOTH_TURNING);
        setRunValue(store, ScrOptions.SHADOW_STACKING, launchOptions, ScrLaunchOptions.SHADOW_STACKING);
        setRunValue(store, ScrOptions.ENVIRONMENT_EFFECTS, launchOptions, ScrLaunchOptions.ENVIRONMENT_EFFECTS);
        setRunValue(store, ScrOptions.SD_FILTER_MODE, launchOptions, ScrLaunchOptions.SD_FILTER);
        setRunValue(store, ScrOptions.ORIGINAL_ASPECT_RATIO, launchOptions, ScrLaunchOptions.ORIGINAL_ASPECT_RATIO);
        setRunValue(store, ScrOptions.GAMMA, launchOptions, ScrLaunchOptions.GAMMA);
        setRunValue(store, ScrOptions.AUDIO_SET, launchOptions, ScrLaunchOptions.AUDIO);
        setRunValue(store, ScrOptions.REPLAY_SPEED, launchOptions, ScrLaunchOptions.SPEED);
        setRunValue(store, ScrOptions.MAP_COMPATIBILITY, launchOptions, ScrLaunchOptions.MAP_COMPATIBILITY);
        setRunValue(store, ScrOptions.LOG_LEVEL, launchOptions, ScrLaunchOptions.LOG_LEVEL);
        setRunValue(store, EngineSettings.VSYNC, launchOptions, ScrLaunchOptions.VSYNC);

        // The wide layout is the split console of the options' Mini-Map Position.
        if (hdConsole != null) {
            store.setRunValue(ScrOptions.CONSOLE_SPLIT, !HD_CONSOLE_CENTERED.equals(hdConsole));
        }

        if (noGrab != null) {
            store.setRunValue(ScrOptions.MOUSE_CONFINE, !noGrab);
        }

        if (isGiven(launchOptions, ScrLaunchOptions.WINDOW)) {
            store.setRunValue(EngineSettings.WINDOW_MODE, DisplayMode.WINDOWED);
        }
    }

    private static <T> void setRunValue(@NotNull OptionStore store, @NotNull SettingKey<T> key,
                                        @NotNull SettingValues launchOptions, @NotNull SettingDefinition<T> option) {
        T value = launchOptions.find(option.getKey());

        if (value != null) {
            store.setRunValue(key, value);
        }
    }

    /**
     * Checks that the launch options of a hosted, joined, melee, Use Map Settings or campaign game fit together and fit the replay.
     *
     * @param launchOptions the values of the launch options
     * @param request       the launch request
     * @throws IllegalArgumentException if an option needs or excludes another one
     */
    private static void checkGameOptions(@NotNull SettingValues launchOptions, @NotNull LaunchRequest request) {
        boolean melee = isGiven(launchOptions, ScrLaunchOptions.MELEE);
        boolean ums = isGiven(launchOptions, ScrLaunchOptions.UMS);
        boolean campaign = isGiven(launchOptions, ScrLaunchOptions.CAMPAIGN);
        boolean lan = isSet(launchOptions, ScrLaunchOptions.LAN);
        boolean join = request.findJoin() != null;

        if (join) {
            checkJoin(launchOptions, request.findReplay());
        }

        if (lan && !melee && !ums) {
            throw Exceptions.newIllegalArgumentException("--lan requires --melee or --ums.");
        }

        if (lan && isGiven(launchOptions, ScrLaunchOptions.SLOT)) {
            throw Exceptions.newIllegalArgumentException("--lan excludes --slot.");
        }

        for (SettingDefinition<?> option : LAN_HOST_OPTIONS) {
            if (!lan && isGiven(launchOptions, option)) {
                throw Exceptions.newIllegalArgumentException("--{0} requires --lan.", option.getName());
            }
        }

        if (isSet(launchOptions, ScrLaunchOptions.SKIP_BRIEFING) && !ums && !join) {
            throw Exceptions.newIllegalArgumentException("--skip-briefing requires --ums or --join.");
        }

        if (isGiven(launchOptions, ScrLaunchOptions.RANDOM_SEED) && !melee && !ums && !campaign) {
            throw Exceptions.newIllegalArgumentException("--random-seed requires --melee, --ums or --campaign.");
        }

        // A LAN room applies its own start checks; a direct melee game needs a computer opponent.
        if (melee && !lan) {
            int[] computerRaces = MeleeGameSetup.parseRaces(readText(launchOptions, ScrLaunchOptions.COMPUTER, DEFAULT_MELEE_COMPUTERS));

            if (!MeleeGameSetup.hasComputerOpponent(computerRaces)) {
                throw Exceptions.newIllegalArgumentException("--melee without --lan requires --computer.");
            }
        }
    }

    /**
     * Checks that the launch options of a hidden run, a controlled run and the view of a replay fit together and fit the launch request.
     *
     * @param launchOptions the values of the launch options
     * @param request       the launch request
     * @throws IllegalArgumentException if an option needs or excludes another one
     */
    private static void checkRunOptions(@NotNull SettingValues launchOptions, @NotNull LaunchRequest request) {
        boolean controlled = request.findControlPort() != null;
        boolean replay = request.findReplay() != null;

        boolean inspectMap = isSet(launchOptions, ScrLaunchOptions.INSPECT_MAP);
        boolean focusUnit = isGiven(launchOptions, ScrLaunchOptions.FOCUS_UNIT);
        boolean unitFrame = isGiven(launchOptions, ScrLaunchOptions.UNIT_FRAME);
        boolean mirrorUnit = isSet(launchOptions, ScrLaunchOptions.MIRROR_UNIT);
        boolean imageAnimation = isGiven(launchOptions, ScrLaunchOptions.IMAGE_ANIMATION);
        boolean seek = isGiven(launchOptions, ScrLaunchOptions.SEEK);

        if (request.isHidden() && !request.isInputScripted() && !controlled) {
            throw Exceptions.newIllegalArgumentException("--hidden requires --input-script or --control.");
        }

        if (controlled && (seek || inspectMap || focusUnit)) {
            throw Exceptions.newIllegalArgumentException("--control excludes --seek, --inspect-map and --focus-unit.");
        }

        if (isGiven(launchOptions, ScrLaunchOptions.CONTENT_SCALE) && !request.isHidden()) {
            throw Exceptions.newIllegalArgumentException("--content-scale requires --hidden.");
        }

        if (focusUnit && !replay) {
            throw Exceptions.newIllegalArgumentException("--focus-unit requires --replay.");
        }

        if (seek && (!replay || inspectMap || focusUnit)) {
            throw Exceptions.newIllegalArgumentException("--seek requires --replay without map or unit inspection.");
        }

        if (isSet(launchOptions, ScrLaunchOptions.PLAY) && (!replay || inspectMap || focusUnit)) {
            throw Exceptions.newIllegalArgumentException("--play requires --replay without map or unit inspection.");
        }

        if (isGiven(launchOptions, ScrLaunchOptions.PREVIEW_STEPS) && !replay) {
            throw Exceptions.newIllegalArgumentException("--preview-steps requires --replay.");
        }

        if ((unitFrame || mirrorUnit) && !focusUnit) {
            throw Exceptions.newIllegalArgumentException("--unit-frame and --mirror-unit require --focus-unit.");
        }

        if (imageAnimation && (!focusUnit || unitFrame || mirrorUnit)) {
            throw Exceptions.newIllegalArgumentException("--image-animation requires --focus-unit and cannot combine with manual frame or " +
                                                         "mirror options.");
        }

        if (isGiven(launchOptions, ScrLaunchOptions.IMAGE_STEPS) && !imageAnimation) {
            throw Exceptions.newIllegalArgumentException("--image-steps requires --image-animation.");
        }

        if ((isGiven(launchOptions, ScrLaunchOptions.CAMERA) || isGiven(launchOptions, ScrLaunchOptions.ZOOM)) && !replay) {
            throw Exceptions.newIllegalArgumentException("--camera and --zoom require --replay.");
        }

        if (isGiven(launchOptions, ScrLaunchOptions.CONSOLE) && (!replay || inspectMap || focusUnit)) {
            throw Exceptions.newIllegalArgumentException("--console requires --replay without map or unit inspection.");
        }
    }

    /**
     * Checks that the launch options and the replay fit a game that is joined ({@code --join}): its host chooses the map, the computer players,
     * the speed and the seed.
     *
     * @param launchOptions the values of the launch options
     * @param replay        the replay of the launch request, or {@code null} for none
     * @throws IllegalArgumentException if an option or the replay excludes the join
     */
    private static void checkJoin(@NotNull SettingValues launchOptions, @Nullable ReplayRequest replay) {
        if (replay != null) {
            throw Exceptions.newIllegalArgumentException("--join excludes --replay.");
        }

        for (SettingDefinition<?> option : JOIN_EXCLUSIONS) {
            if (isGiven(launchOptions, option)) {
                throw Exceptions.newIllegalArgumentException("--join excludes --{0}.", option.getName());
            }
        }
    }

    /**
     * Checks that a player name of the launch options can be published in the LAN.
     *
     * @param option the launch option with the name
     * @param name   the player name
     * @throws IllegalArgumentException if the name is blank or too long
     */
    private static void checkLanPlayerName(@NotNull SettingDefinition<?> option, @NotNull String name) {
        if (name.isBlank() || name.getBytes(StandardCharsets.UTF_8).length > LanPresenceInformation.MAXIMUM_PLAYER_NAME_LENGTH) {
            throw Exceptions.newIllegalArgumentException("A player name of a LAN game (--{0}) must have 1 to {1} UTF-8 bytes and not only spaces.",
                                                         option.getName(), LanPresenceInformation.MAXIMUM_PLAYER_NAME_LENGTH);
        }
    }

    /**
     * Creates a {@link LanHost} instance from the launch options of a hosted LAN game. Without {@code --lan-players} the game starts with the
     * players that {@code --lan-slots} lists and the host.
     *
     * @param launchOptions the values of the launch options
     * @param playerName    the name of the local player, or {@code null} for the name of the client's player, which counts as listed
     * @return the created {@link LanHost} instance
     * @throws IllegalArgumentException if {@code --lan-slots} has a name or a slot twice, a name that cannot be published, or too many players
     */
    private static @NotNull LanHost createLanHost(@NotNull SettingValues launchOptions, @Nullable String playerName) {
        Map<String, Integer> playerSlots = parsePlayerSlots(launchOptions.find(ScrLaunchOptions.LAN_SLOTS.getKey()));
        int listed = playerName == null || playerSlots.containsKey(playerName) ? playerSlots.size() : playerSlots.size() + 1;
        int players = readInteger(launchOptions, ScrLaunchOptions.LAN_PLAYERS, Math.max(listed, DEFAULT_LAN_PLAYERS));

        if (!playerSlots.isEmpty() && listed > Math.min(players, PlayerTable.PLAYABLE_PLAYER_SLOTS)) {
            throw Exceptions.newIllegalArgumentException("--lan-slots needs {0} players with the host; the game has {1}.",
                                                         listed, Math.min(players, PlayerTable.PLAYABLE_PLAYER_SLOTS));
        }

        return new LanHost(readInteger(launchOptions, ScrLaunchOptions.LAN_PORT, DEFAULT_LAN_PORT), players, playerSlots, playerName);
    }

    /**
     * Parses the player slots of a hosted LAN game ({@code --lan-slots <name>:<slot>,...}).
     *
     * @param text the value of the option, or {@code null} if it is not given
     * @return the slots by name, in the order of the entries
     * @throws IllegalArgumentException if a name or a slot is there twice, or a name cannot be published
     */
    private static @NotNull Map<@NotNull String, @NotNull Integer> parsePlayerSlots(@Nullable String text) {
        Map<String, Integer> playerSlots = new LinkedHashMap<>();

        if (text == null) {
            return playerSlots;
        }

        for (String entry : text.split(",")) {
            int separator = entry.lastIndexOf(':');
            String name = entry.substring(0, separator);
            int slot = ClientValuesUtils.parseInteger("--lan-slots", entry.substring(separator + 1));

            checkLanPlayerName(ScrLaunchOptions.LAN_SLOTS, name);

            if (playerSlots.containsValue(slot)) {
                throw Exceptions.newIllegalArgumentException("--lan-slots has the slot {0} twice.", slot);
            }

            if (playerSlots.put(name, slot) != null) {
                throw Exceptions.newIllegalArgumentException("--lan-slots has the name {0} twice.", name);
            }
        }

        return playerSlots;
    }

    /**
     * Requests the permissions the client needs before it starts, while the thread can still wait for the answer of the user. The files and
     * folders typed as launch options are allowed without a question ({@link ProgramArguments}); a LAN game that is hosted or joined requests
     * the network.
     *
     * @param launchOptions the values of the launch options
     * @param request       the launch request, which holds the address of a LAN game to join
     * @param context       the context of the run
     */
    public static void settlePermissions(@NotNull SettingValues launchOptions, @NotNull LaunchRequest request, @NotNull ModContext context) {
        ProgramArguments arguments = context.getArguments();

        allowTyped(launchOptions, ScrLaunchOptions.DATA, arguments::getFolder);
        allowTyped(launchOptions, ScrLaunchOptions.MELEE, arguments::getFile);
        allowTyped(launchOptions, ScrLaunchOptions.UMS, arguments::getFile);
        allowTyped(launchOptions, ScrLaunchOptions.SAVE, arguments::getSaveFile);

        if (isSet(launchOptions, ScrLaunchOptions.LAN) || request.findJoin() != null) {
            context.getPermissions().request(Permission.ofNetwork()).join();
        }
    }

    /**
     * Allows the path of a launch option; a value that is no argument of the run, such as the mod's own data folder, changes nothing.
     *
     * @param launchOptions the values of the launch options
     * @param option        the option of the path
     * @param place         finds the place of an argument, which allows it
     */
    private static void allowTyped(@NotNull SettingValues launchOptions, @NotNull StringSetting option, @NotNull Consumer<@NotNull String> place) {
        String path = launchOptions.find(option.getKey());

        if (path == null) {
            return;
        }

        try {
            place.accept(path);
        } catch (IllegalArgumentException exception) {
            LOGGER.debug("LAUNCH OPTION {0} NOT TYPED: {1}", option.getName(), path);
        }
    }

    private static boolean isSet(@NotNull SettingValues launchOptions, @NotNull BooleanSetting option) {
        return Boolean.TRUE.equals(launchOptions.find(option.getKey()));
    }

    private static boolean isGiven(@NotNull SettingValues launchOptions, @NotNull SettingDefinition<?> option) {
        return launchOptions.hasValue(option.getKey());
    }

    /**
     * Reads the data folder of the options ({@link ScrOptions#DATA_FOLDER}).
     *
     * @param values the run's options
     * @param layout the client root and its folders
     * @return the folder as written, or {@code null} without a value
     * @throws IllegalArgumentException if the folder is not a valid path
     */
    private static @Nullable String readDataFolder(@NotNull SettingValues values, @NotNull InstallLayout layout) {
        String folder = values.find(ScrOptions.DATA_FOLDER);

        if (folder != null) {
            try {
                layout.resolveUserFolder(folder);
            } catch (IllegalArgumentException exception) {
                throw Exceptions.newIllegalArgumentException(exception, "{0} is not a valid path: {1}", ScrOptions.DATA_FOLDER, folder);
            }
        }

        return folder;
    }

    private static int readInteger(@NotNull SettingValues launchOptions, @NotNull IntegerSetting option, int absent) {
        Integer value = launchOptions.find(option.getKey());

        return value == null ? absent : value;
    }

    private static @NotNull String readText(@NotNull SettingValues launchOptions, @NotNull StringSetting option, @NotNull String absent) {
        String value = launchOptions.find(option.getKey());

        return value == null ? absent : value;
    }

    /**
     * Reads a positive finite scale of a launch option, as a {@code float}.
     *
     * @param launchOptions the values of the launch options
     * @param option        the scale option
     * @param name          the option name of the failure message
     * @param absent        the scale without a value
     * @return the scale, or {@code absent} without a value
     * @throws IllegalArgumentException if the scale is not positive and finite
     */
    private static float readScale(@NotNull SettingValues launchOptions, @NotNull DecimalSetting option, @NotNull String name, float absent) {
        Double value = launchOptions.find(option.getKey());

        if (value == null) {
            return absent;
        }

        float scale = value.floatValue();

        if (!Float.isFinite(scale) || scale <= 0) {
            throw Exceptions.newIllegalArgumentException("{0} must be a positive finite scale.", name);
        }

        return scale;
    }

    private final @NotNull InstallLayout installLayout;

    private final @NotNull InstallLayout.DataDirectory dataDirectory;

    private final @Nullable LocalFile replayPath;

    private final int previewSteps;

    private final int focusUnit;
    private final int unitFrame;
    private final boolean mirrorUnit;

    private final int imageAnimation;
    private final int imageSteps;

    private final boolean controlled;
    private final boolean hidden;
    private final float contentScale;

    private final boolean inspectMap;
    private final boolean playRequested;
    private final int seekFrame;

    private final boolean help;

    private final float cameraX;
    private final float cameraY;
    private final float zoom;

    private final @Nullable GraphicsChoice requestedRenderer;
    private final @Nullable Integer frameRateLimitOverride;

    private final int consolePlayer;
    private final boolean consoleReplayControls;

    private final @Nullable String debugLayers;

    private final @Nullable IntegerPair windowSize;

    private final @Nullable String locale;

    private final @Nullable Melee melee;
    private final @Nullable LanJoin lanJoin;

    private final @NotNull OptionStore optionStore;
    /**
     * The sound set of the options at the start, which the client plays until it ends.
     */
    private final @NotNull SoundPathResolver.AudioSet audioSet;

    private final @NotNull GraphicsSettings graphics;
    private final @NotNull SoundSettings sound;
    private final @NotNull InterfaceSettings interfaceSettings;

    /**
     * Creates a {@link ClientOptions} instance.
     *
     * @param installLayout          the selected install layout
     * @param dataDirectory          the data directory and its configuration source
     * @param replayPath             the replay path, or {@code null} when absent
     * @param previewSteps           the preview step count
     * @param focusUnit              the CHK placement index of the unit to preview, or {@code -1} for none
     * @param unitFrame              the unit preview frame
     * @param mirrorUnit             whether the unit preview is mirrored
     * @param imageAnimation         the iscript animation to preview, or {@code -1} for none
     * @param imageSteps             the iscript preview step count
     * @param controlled             whether the client has a control port ({@code --control})
     * @param hidden                 whether the client runs without a visible window
     * @param contentScale           the display scale of the hidden window's monitor
     * @param inspectMap             whether map inspection is enabled
     * @param playRequested          whether replay playback starts immediately
     * @param seekFrame              the completed frame to reach after loading, or {@code -1} for none
     * @param help                   whether usage help was requested
     * @param cameraX                the initial camera x-coordinate
     * @param cameraY                the initial camera y-coordinate
     * @param zoom                   the initial camera zoom
     * @param requestedRenderer      the exact graphics {@code --renderer} names, or {@code null} for the graphics of the options
     * @param frameRateLimitOverride the frame rate limit {@code --max-fps} names, or {@code null} for the limit of the options
     * @param consolePlayer          the player slot whose console shows from startup, or {@code -1} for none
     * @param consoleReplayControls  whether the console shows replay controls
     * @param debugLayers            the requested debug layers, or {@code null} when absent
     * @param windowSize             the width and the height of the window, or {@code null} for the engine settings' size
     * @param locale                 the requested locale, or {@code null} when absent
     * @param melee                  the game creation options, or {@code null} when absent
     * @param lanJoin                the LAN game to join, or {@code null} for none
     * @param optionStore            the store of the run's options and engine settings
     */
    private ClientOptions(@NotNull InstallLayout installLayout,
                          @NotNull InstallLayout.DataDirectory dataDirectory,
                          @Nullable LocalFile replayPath,
                          int previewSteps,
                          int focusUnit, int unitFrame, boolean mirrorUnit,
                          int imageAnimation, int imageSteps,
                          boolean controlled, boolean hidden, float contentScale,
                          boolean inspectMap,
                          boolean playRequested,
                          int seekFrame,
                          boolean help,
                          float cameraX, float cameraY, float zoom,
                          @Nullable GraphicsChoice requestedRenderer,
                          @Nullable Integer frameRateLimitOverride,
                          int consolePlayer, boolean consoleReplayControls,
                          @Nullable String debugLayers,
                          @Nullable IntegerPair windowSize,
                          @Nullable String locale,
                          @Nullable Melee melee, @Nullable LanJoin lanJoin,
                          @NotNull OptionStore optionStore) {
        this.installLayout = installLayout;

        this.dataDirectory = dataDirectory;

        this.replayPath = replayPath;

        this.previewSteps = previewSteps;

        this.focusUnit  = focusUnit;
        this.unitFrame  = unitFrame;
        this.mirrorUnit = mirrorUnit;

        this.imageAnimation = imageAnimation;
        this.imageSteps     = imageSteps;

        this.controlled   = controlled;
        this.hidden       = hidden;
        this.contentScale = contentScale;

        this.inspectMap    = inspectMap;
        this.playRequested = playRequested;
        this.seekFrame     = seekFrame;

        this.help = help;

        this.cameraX = cameraX;
        this.cameraY = cameraY;
        this.zoom    = zoom;

        this.requestedRenderer      = requestedRenderer;
        this.frameRateLimitOverride = frameRateLimitOverride;

        this.consolePlayer         = consolePlayer;
        this.consoleReplayControls = consoleReplayControls;

        this.debugLayers = debugLayers;

        this.windowSize = windowSize;

        this.locale = locale;

        this.melee   = melee;
        this.lanJoin = lanJoin;

        this.optionStore = optionStore;
        this.audioSet    = optionStore.get(ScrOptions.AUDIO_SET);

        this.graphics          = new GraphicsSettings(optionStore);
        this.sound             = new SoundSettings(optionStore);
        this.interfaceSettings = new InterfaceSettings(optionStore);
    }

    /**
     * @return the data directory: {@code --data}, else the option {@code paths.data}, the JVM property {@code sc4j.data} or the default folder
     */
    public @NotNull LocalFolder getGameDirectory() {
        return this.dataDirectory.getPath();
    }

    /**
     * @return the data directory with the setting it came from
     */
    @NotNull InstallLayout.DataDirectory getDataDirectory() {
        return this.dataDirectory;
    }

    /**
     * @return the client's folders in the mod's files
     */
    public @NotNull InstallLayout getInstallLayout() {
        return this.installLayout;
    }

    /**
     * @return the requested replay path, or {@code null}
     */
    public @Nullable LocalFile getReplayPath() {
        return this.replayPath;
    }

    /**
     * @return the configured preview step count
     */
    public int getPreviewSteps() {
        return this.previewSteps;
    }

    /**
     * @return the CHK placement index of the unit selected for preview, or {@code -1} for none
     */
    public int getFocusUnit() {
        return this.focusUnit;
    }

    /**
     * @return the configured unit preview frame
     */
    public int getUnitFrame() {
        return this.unitFrame;
    }

    /**
     * @return the iscript animation selected for preview, or {@code -1} for none
     */
    public int getImageAnimation() {
        return this.imageAnimation;
    }

    /**
     * @return the configured iscript preview step count
     */
    public int getImageSteps() {
        return this.imageSteps;
    }

    /**
     * @return {@code true} if the unit preview is mirrored, {@code false} otherwise
     */
    public boolean isMirrorUnit() {
        return this.mirrorUnit;
    }

    /**
     * @return {@code true} if the client has a control port ({@code --control}), {@code false} otherwise
     */
    public boolean isControlled() {
        return this.controlled;
    }

    /**
     * @return {@code true} if the client window is hidden, {@code false} otherwise
     */
    public boolean isHidden() {
        return this.hidden;
    }

    /**
     * Returns the display scale of the hidden window's monitor. The hidden window is its size times this scale in pixels, as a visible window is
     * on a monitor of that scale.
     *
     * @return the display scale of the hidden window's monitor ({@code --content-scale}, default {@code 1})
     */
    public float getContentScale() {
        return this.contentScale;
    }

    /**
     * @return {@code true} if replay playback starts at game speed after loading and the client exits when it stops, {@code false} otherwise
     */
    public boolean isPlayRequested() {
        return this.playRequested;
    }

    /**
     * @return the initial playback speed index
     */
    public int getSpeedIndex() {
        return ReplayPlayback.parseSpeed(this.optionStore.get(ScrOptions.REPLAY_SPEED));
    }

    /**
     * @return the completed frame to reach after loading, or {@code -1} for none
     */
    public int getSeekFrame() {
        return this.seekFrame;
    }

    /**
     * @return {@code true} if map inspection is requested, {@code false} otherwise
     */
    public boolean isInspectMap() {
        return this.inspectMap;
    }

    /**
     * @return {@code true} if command-line help is requested, {@code false} otherwise
     */
    public boolean isHelp() {
        return this.help;
    }

    /**
     * @return the requested initial camera center x-coordinate in map pixels, or {@link Float#NaN} when the map is fitted
     */
    public float getCameraX() {
        return this.cameraX;
    }

    /**
     * @return the requested initial camera center y-coordinate in map pixels, or {@link Float#NaN} when the map is fitted
     */
    public float getCameraY() {
        return this.cameraY;
    }

    /**
     * @return the requested initial screen pixels per map pixel, or {@link Float#NaN} for the default
     */
    public float getZoom() {
        return this.zoom;
    }

    /**
     * Returns the HD scene asset quality the run starts with: the one {@code --renderer} names, else for the HD graphics of the options (the
     * default) the quality the graphics device takes ({@link GraphicsChoice#selectHdQuality}); a kept {@code hd2} reads as HD.
     *
     * @param videoMemory the video memory the graphics device reports in bytes, {@code 0} if it reports none
     * @return the HD quality, or {@code null} for the SD graphics
     */
    public HdRenderAssets.@Nullable Quality getSceneQuality(long videoMemory) {
        if (this.requestedRenderer != null) {
            return this.requestedRenderer.getQuality();
        }

        return this.optionStore.get(ScrOptions.RENDERER) == GraphicsChoice.SD ? null : GraphicsChoice.selectHdQuality(videoMemory);
    }

    /**
     * Returns the HD scene asset quality the run starts with before the graphics device is known ({@link #getSceneQuality} on a device that
     * reports no video memory).
     *
     * @return the HD quality, or {@code null} for the SD graphics
     */
    public HdRenderAssets.@Nullable Quality getInitialSceneQuality() {
        return this.getSceneQuality(UNKNOWN_VIDEO_MEMORY);
    }

    /**
     * @return {@code true} if the HD renderer uses deferred lighting, {@code false} otherwise ({@code --hd-lighting})
     */
    public boolean isHdLighting() {
        return this.optionStore.get(ScrOptions.HD_LIGHTING);
    }

    /**
     * @return the HD unit skin folder selected by {@code --hd-skin} ({@code PreSale} or {@code Carbot}), or {@code null} for the default animations
     */
    public @Nullable String getHdSkin() {
        return ClientValuesUtils.parseHdSkin(ScrOptions.HD_SKIN.getName(), this.optionStore.get(ScrOptions.HD_SKIN));
    }

    /**
     * @return the player slot whose in-game console is shown from startup, or {@code -1} for none
     */
    public int getConsolePlayer() {
        return this.consolePlayer;
    }

    /**
     * @return {@code true} if the console shows replay controls instead of the player's command card, {@code false} otherwise
     */
    public boolean isConsoleReplayControls() {
        return this.consoleReplayControls;
    }

    /**
     * @return the debug layers shown from startup as a comma-separated list of {@code /debug} arguments, or {@code null} for none
     */
    public @Nullable String getDebugLayers() {
        return this.debugLayers;
    }

    /**
     * @return the width and the height of the window of the {@code --window} option, or {@code null} for the size of the engine settings
     */
    public @Nullable IntegerPair findWindowSize() {
        return this.windowSize;
    }

    /**
     * @return the game locale such as {@code koKR} for interface text and speech ({@code --locale}), or {@code null} for the installed locale
     */
    public @Nullable String getLocale() {
        return this.locale;
    }

    /**
     * @return the single-player or LAN game to start instead of a replay, or {@code null}
     */
    public @Nullable Melee getMelee() {
        return this.melee;
    }

    /**
     * Finds the LAN game to join ({@code --join}).
     *
     * @return the game, or {@code null} for none
     */
    public @Nullable LanJoin findLanJoin() {
        return this.lanJoin;
    }

    /**
     * @return the active hotkey profile ({@code input.hotkeyProfile}, default {@code $device})
     */
    public @NotNull String getHotkeyProfile() {
        return this.optionStore.get(ScrOptions.HOTKEY_PROFILE).equalsIgnoreCase(HotkeyProfile.NO_HOTKEYS) ? HotkeyProfile.NO_HOTKEYS
                                                                                                          : HotkeyProfile.DEVICE;
    }

    /**
     * @return the hotkey overrides of the options by {@code stat_txt} ID ({@code input.hotkeys})
     */
    public @NotNull Map<Integer, Integer> getHotkeys() {
        return Map.copyOf(HotkeyBindingsUtils.fromBindings(this.optionStore.get(ScrOptions.HOTKEYS)));
    }

    /**
     * @return {@code true} if maps load with the relaxed {@code 1.16}-era rules ({@code --map-compat}), {@code false} otherwise
     */
    public boolean isMapCompatibility() {
        return this.optionStore.get(ScrOptions.MAP_COMPATIBILITY);
    }

    /**
     * @return {@code true} if the cursor is left free ({@code --no-grab}, for debugging), {@code false} otherwise (confined to the window)
     */
    public boolean isNoGrab() {
        return !this.optionStore.get(ScrOptions.MOUSE_CONFINE);
    }

    /**
     * @return the remastered or classic sound set the client started with, independent of the renderer; a later choice applies at the next start
     */
    public @NotNull SoundPathResolver.AudioSet getAudioSet() {
        return this.audioSet;
    }

    /**
     * @return the speed of the games started from the menus ({@code game.gameSpeed})
     */
    public int getGameSpeed() {
        return this.optionStore.get(ScrOptions.GAME_SPEED);
    }

    /**
     * @return {@code true} if created games use extended unit limits, {@code false} otherwise (classic limits)
     */
    public boolean isExtendedUnitLimits() {
        return this.optionStore.get(ScrOptions.EXTENDED_UNIT_LIMITS);
    }

    /**
     * @return {@code true} if created games allow player hotkey profiles, {@code false} otherwise (default hotkeys)
     */
    public boolean isCustomHotkeys() {
        return this.optionStore.get(ScrOptions.CUSTOM_HOTKEYS);
    }

    /**
     * Returns the store of the run's options and engine settings that keeps the menus' choices. A hidden run, a controlled run, {@code --help}, a
     * client without a run and a run whose options are ignored have a store of the defaults, kept for the run only.
     *
     * @return the store of the menus' choices
     */
    public @NotNull OptionStore getOptionStore() {
        return this.optionStore;
    }

    /**
     * @return the log threshold: {@code --log-level}, else the options' {@code logging.level}, else {@link LogLevel#INFO}
     */
    public @NotNull LogLevel getLogLevel() {
        return this.optionStore.get(ScrOptions.LOG_LEVEL);
    }

    /**
     * @return the current frame rate limit, gamma and graphics options
     */
    public @NotNull GraphicsSettings getGraphicsSettings() {
        return this.graphics;
    }

    /**
     * Finds the display mode of this run only: windowed mode for the {@code --window} option until a display mode is chosen in the run, and the
     * default and the choices of a hidden or controlled run.
     *
     * @return the display mode of this run, or {@code null} for the run's engine setting
     */
    public @Nullable DisplayMode findDisplayModeOverride() {
        return this.optionStore.findRunValue(EngineSettings.WINDOW_MODE);
    }

    /**
     * @return the display mode of the run: the one of this run only, otherwise the engine setting's
     */
    public @NotNull DisplayMode getDisplayMode() {
        return this.optionStore.get(EngineSettings.WINDOW_MODE);
    }

    /**
     * Finds the vertical sync of this run only: the one of the {@code --vsync} option until a vertical sync is chosen in the run, and the default
     * and the choices of a hidden or controlled run.
     *
     * @return the vertical sync of this run, or {@code null} for the run's engine setting
     */
    public @Nullable VsyncMode findVsyncOverride() {
        return this.optionStore.findRunValue(EngineSettings.VSYNC);
    }

    /**
     * @return the vertical sync of the run: the one of this run only, otherwise the engine setting's
     */
    public @NotNull VsyncMode getVsync() {
        return this.optionStore.get(EngineSettings.VSYNC);
    }

    /**
     * Finds the frame limit that applies in place of the engine settings' limits ({@link #getEffectiveFrameRateLimit}).
     *
     * @return the frame limit, or {@code null} for the engine settings' limits
     */
    public @Nullable Integer findFrameLimitOverride() {
        int limit = this.getEffectiveFrameRateLimit();

        return limit > 0 ? Integer.valueOf(limit) : null;
    }

    /**
     * Returns the frame rate limit the run paces its frames with: the {@code --max-fps} option's, otherwise the options'
     * ({@link GraphicsSettings#getEffectiveFrameRateLimit}). {@code --max-fps 0} turns the options' limit off.
     *
     * @return the frame rate limit the run paces its frames with, {@code 0} for none
     */
    public int getEffectiveFrameRateLimit() {
        return this.frameRateLimitOverride != null ? this.frameRateLimitOverride : this.graphics.getEffectiveFrameRateLimit();
    }

    /**
     * @return the current sound options
     */
    public @NotNull SoundSettings getSoundSettings() {
        return this.sound;
    }

    /**
     * @return the in-game interface settings (scroll speeds, frame rate and turns per second display), from the options or the native defaults
     */
    public @NotNull InterfaceSettings getInterfaceSettings() {
        return this.interfaceSettings;
    }


    /**
     * Checks that the data directory holds a StarCraft: Remastered installation and returns it.
     *
     * @return the data directory
     * @throws IOException if the data directory holds no installation; the message names the path tried and how to set it
     */
    public @NotNull LocalFolder requireGameDirectory() throws IOException {
        if (!this.dataDirectory.isPresent()) {
            throw Exceptions.newIOException(this.dataDirectory.describeMissing());
        }

        return this.dataDirectory.getPath();
    }
}
