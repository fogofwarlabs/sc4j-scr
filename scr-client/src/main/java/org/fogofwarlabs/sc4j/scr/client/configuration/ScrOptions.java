package org.fogofwarlabs.sc4j.scr.client.configuration;

import org.fogofwarlabs.sc4j.base.log.LogLevel;
import org.fogofwarlabs.sc4j.manifest.settings.*;
import org.fogofwarlabs.sc4j.manifest.text.LocalizedText;
import org.fogofwarlabs.sc4j.scr.ScrMod;
import org.fogofwarlabs.sc4j.scr.client.ReplayPlayback;
import org.fogofwarlabs.sc4j.scr.client.audio.SoundSettings;
import org.fogofwarlabs.sc4j.scr.client.ui.input.HotkeyBindingsUtils;
import org.fogofwarlabs.sc4j.scr.client.ui.input.HotkeyProfile;
import org.fogofwarlabs.sc4j.scr.client.ui.observer.ApmAlert;
import org.fogofwarlabs.sc4j.scr.data.format.casc.SoundPathResolver;
import org.fogofwarlabs.sc4j.scr.game.frame.GameSpeed;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Declares the SC:R client's in-game options as the engine options schema of the run ({@link #SCHEMA}, registered by the mod and read from the run's
 * options): one option per key of the client's option pages and menus, named {@code group.key}, read and written through its typed key constant. No
 * option is required. An option without a default holds a value only once one is chosen: the mouse sensitivity, whose default follows the system,
 * the last choices of the create game screen and the data folder. The display's vertical sync and window mode are the engine settings of the run and
 * the text language is the mod's setting ({@link ScrMod#LOCALE_SETTING}), not options of the client.
 */
public final class ScrOptions {
    /**
     * The graphics: SD or HD, whose quality the graphics device selects; a kept {@code hd2} reads as HD.
     */
    public static final @NotNull SettingKey<GraphicsChoice> RENDERER = SettingKey.of("graphics.renderer", GraphicsChoice.class);
    /**
     * The frame rate limit switch: on paces the frames with {@link #FRAME_RATE_LIMIT}.
     */
    public static final @NotNull SettingKey<Boolean> FRAME_RATE_LIMIT_ENABLED = SettingKey.of("graphics.fpsLimitEnabled", Boolean.class);
    /**
     * The frame rate limit in frames per second; {@code 0} is the native default limit.
     */
    public static final @NotNull SettingKey<Integer> FRAME_RATE_LIMIT = SettingKey.of("graphics.fpsLimit", Integer.class);
    /**
     * The smooth unit turning of the HD graphics.
     */
    public static final @NotNull SettingKey<Boolean> SMOOTH_TURNING = SettingKey.of("graphics.smoothTurning", Boolean.class);
    /**
     * The stacking of overlapping shadows.
     */
    public static final @NotNull SettingKey<Boolean> SHADOW_STACKING = SettingKey.of("graphics.shadowStacking", Boolean.class);
    /**
     * The environment effects of the HD graphics.
     */
    public static final @NotNull SettingKey<Boolean> ENVIRONMENT_EFFECTS = SettingKey.of("graphics.environmentEffects", Boolean.class);
    /**
     * The filter of the SD graphics, from {@code 0} sharp to {@link GraphicsSettings#MAXIMUM_SD_FILTER_MODE} filtered.
     */
    public static final @NotNull SettingKey<Integer> SD_FILTER_MODE = SettingKey.of("graphics.sdFilterMode", Integer.class);
    /**
     * The Original Aspect Ratio option, which keeps the {@code 4:3} game screen and also sets the glue width.
     */
    public static final @NotNull SettingKey<Boolean> ORIGINAL_ASPECT_RATIO = SettingKey.of("graphics.originalAspectRatio", Boolean.class);
    /**
     * The gamma in percent, from {@link GraphicsSettings#MINIMUM_GAMMA} to {@link GraphicsSettings#MAXIMUM_GAMMA}.
     */
    public static final @NotNull SettingKey<Integer> GAMMA = SettingKey.of("graphics.gamma", Integer.class);
    /**
     * The skin of the HD unit animations, one of {@code default}, {@code presale} and {@code carbot}.
     */
    public static final @NotNull SettingKey<String> HD_SKIN = SettingKey.of("graphics.hdSkin", String.class);
    /**
     * The real-time lighting of the HD graphics.
     */
    public static final @NotNull SettingKey<Boolean> HD_LIGHTING = SettingKey.of("graphics.hdLighting", Boolean.class);

    /**
     * The sound set, read at start.
     */
    public static final @NotNull SettingKey<SoundPathResolver.AudioSet> AUDIO_SET = SettingKey.of("audio.set", SoundPathResolver.AudioSet.class);
    /**
     * The music volume in percent, from {@code 0} silent to {@link SoundSettings#MAXIMUM_VOLUME} full.
     */
    public static final @NotNull SettingKey<Integer> MUSIC_VOLUME = SettingKey.of("audio.musicVolume", Integer.class);
    /**
     * The music switch: off silences the music volume.
     */
    public static final @NotNull SettingKey<Boolean> MUSIC_ENABLED = SettingKey.of("audio.musicEnabled", Boolean.class);
    /**
     * The sound effects volume in percent, from {@code 0} silent to {@link SoundSettings#MAXIMUM_VOLUME} full.
     */
    public static final @NotNull SettingKey<Integer> SOUND_EFFECTS_VOLUME = SettingKey.of("audio.sfxVolume", Integer.class);
    /**
     * The sound effects switch: off silences the sound effects volume.
     */
    public static final @NotNull SettingKey<Boolean> SOUND_EFFECTS_ENABLED = SettingKey.of("audio.sfxEnabled", Boolean.class);
    /**
     * The unit speech.
     */
    public static final @NotNull SettingKey<Boolean> UNIT_SPEECH = SettingKey.of("audio.unitSpeech", Boolean.class);
    /**
     * The unit acknowledgments.
     */
    public static final @NotNull SettingKey<Boolean> UNIT_ACKNOWLEDGMENTS = SettingKey.of("audio.unitAcknowledgments", Boolean.class);
    /**
     * The building sounds.
     */
    public static final @NotNull SettingKey<Boolean> BUILDING_SOUNDS = SettingKey.of("audio.buildingSounds", Boolean.class);
    /**
     * The sound while the window is in the background.
     */
    public static final @NotNull SettingKey<Boolean> SOUND_IN_BACKGROUND = SettingKey.of("audio.soundInBackground", Boolean.class);
    /**
     * The subtitles of the game's transmissions.
     */
    public static final @NotNull SettingKey<Boolean> GAME_SUBTITLES = SettingKey.of("audio.gameSubtitles", Boolean.class);
    /**
     * The subtitles of the cinematics.
     */
    public static final @NotNull SettingKey<Boolean> CINEMATIC_SUBTITLES = SettingKey.of("audio.cinematicSubtitles", Boolean.class);
    /**
     * The Original Unit Voice Overs option: the original English unit voices.
     */
    public static final @NotNull SettingKey<Boolean> ORIGINAL_UNIT_VOICES = SettingKey.of("audio.originalUnitVoices", Boolean.class);
    /**
     * The original campaign voice-over option: the campaign establishing shots use their original scripts, not the HD ones.
     */
    public static final @NotNull SettingKey<Boolean> ORIGINAL_CAMPAIGN = SettingKey.of("audio.originalCampaign", Boolean.class);

    /**
     * The confinement of the cursor to the window.
     */
    public static final @NotNull SettingKey<Boolean> MOUSE_CONFINE = SettingKey.of("input.mouseConfine", Boolean.class);
    /**
     * The mouse sensitivity switch: on paces the pointer with {@link #MOUSE_SENSITIVITY}.
     */
    public static final @NotNull SettingKey<Boolean> MOUSE_SENSITIVITY_ENABLED = SettingKey.of("input.useMouseSensitivity", Boolean.class);
    /**
     * The mouse sensitivity, from {@code 0} to {@link InterfaceSettings#MAXIMUM_MOUSE_SENSITIVITY}; without a value it follows the system.
     */
    public static final @NotNull SettingKey<Integer> MOUSE_SENSITIVITY = SettingKey.of("input.mouseSensitivity", Integer.class);
    /**
     * The scaling of the cursor with the display.
     */
    public static final @NotNull SettingKey<Boolean> MOUSE_SCALING = SettingKey.of("input.mouseScaling", Boolean.class);
    /**
     * The hardware cursor.
     */
    public static final @NotNull SettingKey<Boolean> HARDWARE_CURSOR = SettingKey.of("input.hardwareCursor", Boolean.class);
    /**
     * The key scroll speed, from {@link InterfaceSettings#MINIMUM_SCROLL_SPEED} to {@link InterfaceSettings#MAXIMUM_SCROLL_SPEED}.
     */
    public static final @NotNull SettingKey<Integer> KEY_SCROLL = SettingKey.of("input.keyScroll", Integer.class);
    /**
     * The mouse scroll speed, from {@link InterfaceSettings#MINIMUM_SCROLL_SPEED} to {@link InterfaceSettings#MAXIMUM_SCROLL_SPEED}.
     */
    public static final @NotNull SettingKey<Integer> MOUSE_SCROLL = SettingKey.of("input.mouseScroll", Integer.class);
    /**
     * The hotkey profile, one of {@code $device} and {@code $nohotkeys}.
     */
    public static final @NotNull SettingKey<String> HOTKEY_PROFILE = SettingKey.of("input.hotkeyProfile", String.class);
    /**
     * The hotkeys of the device profile by command name.
     */
    public static final @NotNull SettingKey<KeyBindings> HOTKEYS = SettingKey.of("input.hotkeys", KeyBindings.class);

    /**
     * The replay speed, a label such as {@code x2} ({@link ReplayPlayback#parseSpeed(String)}).
     */
    public static final @NotNull SettingKey<String> REPLAY_SPEED = SettingKey.of("game.speed", String.class);
    /**
     * The speed of the games started from the menus, from {@code 0} to {@link GameSpeed#FASTEST}.
     */
    public static final @NotNull SettingKey<Integer> GAME_SPEED = SettingKey.of("game.gameSpeed", Integer.class);
    /**
     * The extended unit limits of created games.
     */
    public static final @NotNull SettingKey<Boolean> EXTENDED_UNIT_LIMITS = SettingKey.of("game.extendedUnitLimits", Boolean.class);
    /**
     * The player hotkey profiles of created games.
     */
    public static final @NotNull SettingKey<Boolean> CUSTOM_HOTKEYS = SettingKey.of("game.customHotkeys", Boolean.class);
    /**
     * The frame rate display.
     */
    public static final @NotNull SettingKey<Boolean> SHOW_FRAME_RATE = SettingKey.of("game.showFps", Boolean.class);
    /**
     * The turns per second display.
     */
    public static final @NotNull SettingKey<Boolean> SHOW_TURN_RATE = SettingKey.of("game.showTurnRate", Boolean.class);
    /**
     * The game timer display.
     */
    public static final @NotNull SettingKey<Boolean> GAME_TIMER = SettingKey.of("game.gameTimer", Boolean.class);
    /**
     * The last shown tip.
     */
    public static final @NotNull SettingKey<Integer> TIP_NUMBER = SettingKey.of("game.tipNumber", Integer.class);
    /**
     * The tips at a mission start.
     */
    public static final @NotNull SettingKey<Boolean> SHOW_TIPS = SettingKey.of("game.showTips", Boolean.class);
    /**
     * The palette color cycling.
     */
    public static final @NotNull SettingKey<Boolean> COLOR_CYCLING = SettingKey.of("game.colorCycling", Boolean.class);
    /**
     * The unit portraits, from {@link InterfaceSettings#NO_PORTRAITS} to {@link InterfaceSettings#ANIMATED_PORTRAITS}.
     */
    public static final @NotNull SettingKey<Integer> UNIT_PORTRAITS = SettingKey.of("game.unitPortraits", Integer.class);
    /**
     * The split console of the HD graphics, with the minimap in the left corner.
     */
    public static final @NotNull SettingKey<Boolean> CONSOLE_SPLIT = SettingKey.of("game.consoleSplit", Boolean.class);
    /**
     * The actions per minute display.
     */
    public static final @NotNull SettingKey<Boolean> SHOW_ACTIONS_PER_MINUTE = SettingKey.of("game.showApm", Boolean.class);
    /**
     * The actions per minute alert.
     */
    public static final @NotNull SettingKey<Boolean> ACTIONS_PER_MINUTE_ALERT = SettingKey.of("game.apmAlert", Boolean.class);
    /**
     * The actions per minute the alert falls below, from {@code 0} to {@link InterfaceSettings#MAXIMUM_ACTIONS_PER_MINUTE_ALERT_THRESHOLD}.
     */
    public static final @NotNull SettingKey<Integer> ACTIONS_PER_MINUTE_ALERT_THRESHOLD = SettingKey.of("game.apmAlertValue", Integer.class);
    /**
     * The color of the actions per minute alert.
     */
    public static final @NotNull SettingKey<Boolean> ACTIONS_PER_MINUTE_ALERT_COLOR = SettingKey.of("game.apmAlertColor", Boolean.class);
    /**
     * The sound of the actions per minute alert.
     */
    public static final @NotNull SettingKey<Boolean> ACTIONS_PER_MINUTE_ALERT_SOUND = SettingKey.of("game.apmAlertSound", Boolean.class);

    /**
     * The game type last chosen on the create screen.
     */
    public static final @NotNull SettingKey<Integer> CREATE_GAME_TYPE = SettingKey.of("createGame.type", Integer.class);
    /**
     * The game subtype last chosen on the create screen.
     */
    public static final @NotNull SettingKey<Integer> CREATE_GAME_SUBTYPE = SettingKey.of("createGame.subtype", Integer.class);
    /**
     * The custom game type last chosen on the create screen.
     */
    public static final @NotNull SettingKey<Integer> CREATE_GAME_CUSTOM_TYPE = SettingKey.of("createGame.customType", Integer.class);
    /**
     * The game speed last chosen on the create screen.
     */
    public static final @NotNull SettingKey<Integer> CREATE_GAME_SPEED = SettingKey.of("createGame.speed", Integer.class);
    /**
     * The turns per second last chosen on the create screen.
     */
    public static final @NotNull SettingKey<Integer> CREATE_GAME_TURN_RATE = SettingKey.of("createGame.turnRate", Integer.class);
    /**
     * The game name last chosen on the create screen.
     */
    public static final @NotNull SettingKey<String> CREATE_GAME_NAME = SettingKey.of("createGame.name", String.class);

    /**
     * The log threshold.
     */
    public static final @NotNull SettingKey<LogLevel> LOG_LEVEL = SettingKey.of("logging.level", LogLevel.class);
    /**
     * The data folder, as written ({@link InstallLayout#resolveDataDirectory(String)}).
     */
    public static final @NotNull SettingKey<String> DATA_FOLDER = SettingKey.of("paths.data", String.class);
    /**
     * The relaxed map rules of the {@code 1.16} era.
     */
    public static final @NotNull SettingKey<Boolean> MAP_COMPATIBILITY = SettingKey.of("maps.compatibility", Boolean.class);

    /**
     * The default speed of the games started from the menus.
     */
    static final int DEFAULT_GAME_SPEED = 4;

    private static final int DEFAULT_SD_FILTER_MODE = 1;

    private static final @NotNull String ENGLISH = "en";
    private static final int NO_LIMIT = 0;
    private static final @NotNull Pattern SPEED_PATTERN = Pattern.compile("(?i)(x)?(1/4|1/2|1|2|4|8|16|max)");
    private static final @NotNull Pattern FOLDER_PATTERN = Pattern.compile(".*\\S.*");

    /**
     * The choices of {@code graphics.hdSkin} and {@code input.hotkeyProfile}, in lower case; the first choice of each is its default.
     */
    private static final @NotNull List<@NotNull String> HD_SKINS = List.of("default", "presale", "carbot");
    private static final @NotNull List<@NotNull String> HOTKEY_PROFILES = List.of(HotkeyProfile.DEVICE,
                                                                                  HotkeyProfile.NO_HOTKEYS.toLowerCase(Locale.ROOT));

    /**
     * The options schema of the SC:R client.
     */
    public static final @NotNull SettingsSchema SCHEMA = SettingsSchema.of(List.of(
            new EnumSetting<>(RENDERER.getName(), label("Graphics"), null, false, GraphicsChoice.HD, null, GraphicsChoice.class),
            flag(FRAME_RATE_LIMIT_ENABLED, "Frame rate limit", false),
            number(FRAME_RATE_LIMIT, "Frame rate limit (fps)",
                   NO_LIMIT, ClientValuesUtils.MAXIMUM_FRAME_RATE_LIMIT, GraphicsSettings.DEFAULT_FRAME_RATE_LIMIT),
            flag(SMOOTH_TURNING, "Smooth turning", true),
            flag(SHADOW_STACKING, "Shadow stacking", true),
            flag(ENVIRONMENT_EFFECTS, "Environment effects", true),
            number(SD_FILTER_MODE, "SD filter", 0, GraphicsSettings.MAXIMUM_SD_FILTER_MODE, DEFAULT_SD_FILTER_MODE),
            flag(ORIGINAL_ASPECT_RATIO, "Original aspect ratio", false),
            number(GAMMA, "Gamma", GraphicsSettings.MINIMUM_GAMMA, GraphicsSettings.MAXIMUM_GAMMA, GraphicsSettings.DEFAULT_GAMMA),
            choice(HD_SKIN, "HD skin", HD_SKINS),
            flag(HD_LIGHTING, "HD lighting", true),
            new EnumSetting<>(AUDIO_SET.getName(), label("Audio"), null,
                              false, SoundPathResolver.AudioSet.REMASTERED, null, SoundPathResolver.AudioSet.class),
            number(MUSIC_VOLUME, "Music volume", 0, SoundSettings.MAXIMUM_VOLUME, SoundSettings.DEFAULT_MUSIC_VOLUME),
            flag(MUSIC_ENABLED, "Music", true),
            number(SOUND_EFFECTS_VOLUME, "Sound volume", 0, SoundSettings.MAXIMUM_VOLUME, SoundSettings.DEFAULT_SOUND_EFFECTS_VOLUME),
            flag(SOUND_EFFECTS_ENABLED, "Sound", true),
            flag(UNIT_SPEECH, "Unit speech", true),
            flag(UNIT_ACKNOWLEDGMENTS, "Unit acknowledgments", true),
            flag(BUILDING_SOUNDS, "Building sounds", true),
            flag(SOUND_IN_BACKGROUND, "Sound in background", true),
            flag(GAME_SUBTITLES, "Game subtitles", true),
            flag(CINEMATIC_SUBTITLES, "Cinematic subtitles", true),
            flag(ORIGINAL_UNIT_VOICES, "Original unit voices", false),
            flag(ORIGINAL_CAMPAIGN, "Original 1998 Campaign", false),
            flag(MOUSE_CONFINE, "Mouse confine", true),
            flag(MOUSE_SENSITIVITY_ENABLED, "Mouse sensitivity", true),
            number(MOUSE_SENSITIVITY, "Mouse sensitivity", 0, InterfaceSettings.MAXIMUM_MOUSE_SENSITIVITY, null),
            flag(MOUSE_SCALING, "Mouse scaling", false),
            flag(HARDWARE_CURSOR, "Hardware cursor", true),
            number(KEY_SCROLL, "Key scroll speed",
                   InterfaceSettings.MINIMUM_SCROLL_SPEED, InterfaceSettings.MAXIMUM_SCROLL_SPEED, InterfaceSettings.DEFAULT_SCROLL_SPEED),
            number(MOUSE_SCROLL, "Mouse scroll speed",
                   InterfaceSettings.MINIMUM_SCROLL_SPEED, InterfaceSettings.MAXIMUM_SCROLL_SPEED, InterfaceSettings.DEFAULT_SCROLL_SPEED),
            choice(HOTKEY_PROFILE, "Hotkey profile", HOTKEY_PROFILES),
            new KeyBindingSetting(HOTKEYS.getName(), label("Hotkeys"), null, false, KeyBindings.EMPTY, null, HotkeyBindingsUtils.getNames(), true),
            text(REPLAY_SPEED, "Replay speed", SPEED_PATTERN, ReplayPlayback.getNormalSpeedLabel()),
            number(GAME_SPEED, "Game speed", 0, GameSpeed.FASTEST, DEFAULT_GAME_SPEED),
            flag(EXTENDED_UNIT_LIMITS, "Extended unit limits", true),
            flag(CUSTOM_HOTKEYS, "Custom hotkeys", true),
            flag(SHOW_FRAME_RATE, "Show frame rate", false),
            flag(SHOW_TURN_RATE, "Show turn rate", false),
            flag(GAME_TIMER, "Game timer", false),
            number(TIP_NUMBER, "Tip", 0, Integer.MAX_VALUE, 0),
            flag(SHOW_TIPS, "Show tips", true),
            flag(COLOR_CYCLING, "Color cycling", true),
            number(UNIT_PORTRAITS, "Unit portraits",
                   InterfaceSettings.NO_PORTRAITS, InterfaceSettings.ANIMATED_PORTRAITS, InterfaceSettings.ANIMATED_PORTRAITS),
            flag(CONSOLE_SPLIT, "Split console", true),
            flag(SHOW_ACTIONS_PER_MINUTE, "Show APM", false),
            flag(ACTIONS_PER_MINUTE_ALERT, "APM alert", false),
            number(ACTIONS_PER_MINUTE_ALERT_THRESHOLD, "APM alert value",
                   0, InterfaceSettings.MAXIMUM_ACTIONS_PER_MINUTE_ALERT_THRESHOLD, ApmAlert.DEFAULT_THRESHOLD),
            flag(ACTIONS_PER_MINUTE_ALERT_COLOR, "APM alert color", false),
            flag(ACTIONS_PER_MINUTE_ALERT_SOUND, "APM alert sound", false),
            number(CREATE_GAME_TYPE, "Game type", 0, Integer.MAX_VALUE, null),
            number(CREATE_GAME_SUBTYPE, "Game subtype", 0, Integer.MAX_VALUE, null),
            number(CREATE_GAME_CUSTOM_TYPE, "Custom game type", 0, Integer.MAX_VALUE, null),
            number(CREATE_GAME_SPEED, "Game speed", 0, Integer.MAX_VALUE, null),
            number(CREATE_GAME_TURN_RATE, "Turn rate", 0, Integer.MAX_VALUE, null),
            text(CREATE_GAME_NAME, "Game name", null, null),
            new EnumSetting<>(LOG_LEVEL.getName(), label("Log level"), null, false, LogLevel.INFO, null, LogLevel.class),
            text(DATA_FOLDER, "Data folder", FOLDER_PATTERN, null),
            flag(MAP_COMPATIBILITY, "Map compatibility", false)
    ));

    private static @NotNull LocalizedText label(@NotNull String english) {
        return LocalizedText.of(Map.of(ENGLISH, english));
    }

    private static @NotNull BooleanSetting flag(@NotNull SettingKey<Boolean> key, @NotNull String english, boolean defaultValue) {
        return new BooleanSetting(key.getName(), label(english), null, false, defaultValue, null);
    }

    /**
     * Creates an integer option; one without default holds a value only once one is chosen.
     */
    private static @NotNull IntegerSetting number(@NotNull SettingKey<Integer> key, @NotNull String english,
                                                  int minimum, int maximum, @Nullable Integer defaultValue) {
        return new IntegerSetting(key.getName(), label(english), null, false, defaultValue, null, minimum, maximum);
    }

    /**
     * Creates a choice option whose default is its first choice.
     */
    private static @NotNull ChoiceSetting choice(@NotNull SettingKey<String> key, @NotNull String english, @NotNull List<@NotNull String> options) {
        return new ChoiceSetting(key.getName(), label(english), null, false, options.getFirst(), null, options, false);
    }

    /**
     * Creates a text option; one without default holds a value only once one is chosen.
     */
    private static @NotNull StringSetting text(@NotNull SettingKey<String> key, @NotNull String english,
                                               @Nullable Pattern pattern, @Nullable String defaultValue) {
        return new StringSetting(key.getName(), label(english), null, false, defaultValue, null, pattern);
    }


    private ScrOptions() {
    }
}
