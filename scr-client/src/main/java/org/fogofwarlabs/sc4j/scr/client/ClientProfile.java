package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.engine.profile.Profile;
import org.fogofwarlabs.sc4j.engine.profile.ProfileCounter;
import org.fogofwarlabs.sc4j.engine.profile.ProfileSection;
import org.fogofwarlabs.sc4j.engine.profile.ProfileSource;
import org.fogofwarlabs.sc4j.scr.client.world.ScrWorldPass;
import org.fogofwarlabs.sc4j.scr.render.hd.HdImageSet;
import org.fogofwarlabs.sc4j.scr.render.hd.HdSceneRenderer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;
import java.util.function.Supplier;

/**
 * Measures the SC:R client's frames in the engine client's profile: the world layers, overlay, HUD and console sections under the engine's
 * draw section, the sound section under its update section, and the draw calls of the HD scene. Each client frame follows the client's game
 * ({@link #follow}) for its sound and its turn stream; the stage of the client measures the ticks and the network session of the game
 * ({@link ClientStage}).
 */
final class ClientProfile implements ProfileSource {
    /**
     * The name of the section of the world pass.
     */
    static final @NotNull String WORLD_SECTION = "world";
    /**
     * The name of the section of the drawing over the world: the SD interface, the pillarbox and the debug marks.
     */
    static final @NotNull String OVERLAY_SECTION = "overlay";
    /**
     * The name of the section of the debug HUD and the developer texts.
     */
    static final @NotNull String HUD_SECTION = "hud";
    /**
     * The name of the section of the console, the debug panel and the glue over the game.
     */
    static final @NotNull String CONSOLE_SECTION = "console";
    /**
     * The name of the section of the game's sound events.
     */
    static final @NotNull String SOUND_SECTION = "sound";
    /**
     * The name of the counter of the HD scene's draw calls.
     */
    static final @NotNull String DRAW_CALLS_COUNTER = "draw calls";
    /**
     * The name of the source in the reports, which describes the HD scene's texture memory.
     */
    static final @NotNull String SOURCE_NAME = "graphics";

    private static final double NANOSECONDS_PER_MILLISECOND = 1_000_000.0;

    private final @NotNull Profile profile;

    private final @NotNull ProfileSection world;
    private final @NotNull ProfileSection overlay;
    private final @NotNull ProfileSection hud;
    private final @NotNull ProfileSection console;
    private final @NotNull ProfileSection sound;

    private final @NotNull ProfileCounter drawCalls;
    private final @NotNull Supplier<@Nullable HdSceneRenderer> hdScene;
    private @Nullable HdSceneRenderer sampledScene;
    private long sampledDrawCalls;

    private @Nullable ClientSession session;
    private @Nullable ProfileSource transportSource;

    /**
     * Creates a {@link ClientProfile} instance that adds the SC:R sections to the engine client's profile and measures the world pass's layers.
     *
     * @param profile   the engine client's profile
     * @param update    the engine client's update section
     * @param draw      the engine client's draw section
     * @param worldPass the world pass, whose layers are measured under the world section
     * @param hdScene   gives the HD scene of the shown graphics, or {@code null} without one
     */
    ClientProfile(@NotNull Profile profile, @NotNull ProfileSection update, @NotNull ProfileSection draw, @NotNull ScrWorldPass worldPass,
                  @NotNull Supplier<@Nullable HdSceneRenderer> hdScene) {
        this.profile = profile;

        this.world   = profile.addSection(WORLD_SECTION, draw);
        this.overlay = profile.addSection(OVERLAY_SECTION, draw);
        this.hud     = profile.addSection(HUD_SECTION, draw);
        this.console = profile.addSection(CONSOLE_SECTION, draw);
        this.sound   = profile.addSection(SOUND_SECTION, update);

        this.drawCalls        = profile.addCounter(DRAW_CALLS_COUNTER);
        this.hdScene          = hdScene;
        this.sampledScene     = null;
        this.sampledDrawCalls = 0L;

        this.session         = null;
        this.transportSource = null;

        worldPass.measureIn(profile, this.world);
        profile.addSource(this);
    }

    /**
     * @return the engine client's profile
     */
    @NotNull Profile getProfile() {
        return this.profile;
    }

    /**
     * @return the section of the world pass
     */
    @NotNull ProfileSection getWorld() {
        return this.world;
    }

    /**
     * @return the section of the drawing over the world
     */
    @NotNull ProfileSection getOverlay() {
        return this.overlay;
    }

    /**
     * @return the section of the debug HUD and the developer texts
     */
    @NotNull ProfileSection getHud() {
        return this.hud;
    }

    /**
     * @return the section of the console, the debug panel and the glue over the game
     */
    @NotNull ProfileSection getConsole() {
        return this.console;
    }

    /**
     * @return the recent time of a client frame in milliseconds
     */
    double getRecentFrameMilliseconds() {
        return this.profile.getRecentFrameNanos() / NANOSECONDS_PER_MILLISECOND;
    }


    /**
     * Follows the client's game: measures the sound of a game that plays and adds the profile source of its turn stream
     * ({@link ClientSession#findTransportProfileSource()}) to the sources of the profile. The sound of the previously followed game is no longer
     * measured.
     *
     * @param current the client's game, or {@code null} without one
     */
    void follow(@Nullable ClientSession current) {
        ClientSession followed = this.session;
        ClientSession playing = current != null && current.isPlaybackRequested() ? current : null;

        if (playing != followed) {
            if (followed != null) {
                followed.setSoundSection(null);
            }

            if (playing != null) {
                playing.setSoundSection(this.sound);
            }

            this.session = playing;
        }

        this.setTransportSource(playing == null ? null : playing.findTransportProfileSource());
    }

    /**
     * Describes the recent time per client frame of the top sections, such as {@code "events 0.1, update 1.2, draw 3.4, present 0.5, pace 10.8"}.
     *
     * @return the description in milliseconds
     */
    @NotNull String describeRecentSections() {
        StringBuilder description = new StringBuilder();

        for (ProfileSection section : this.profile.getSections()) {
            if (section.findParent() != null) {
                continue;
            }

            if (!description.isEmpty()) {
                description.append(", ");
            }

            description.append(section.getName())
                       .append(' ')
                       .append(String.format(Locale.ROOT, "%.1f", section.getRecentNanos() / NANOSECONDS_PER_MILLISECOND));
        }

        return description.toString();
    }

    /**
     * @return the name of the source in the reports, {@value #SOURCE_NAME}
     */
    @Override
    public @NotNull String getName() {
        return SOURCE_NAME;
    }

    /**
     * Adds what changed since the last frame to the profile's sections and counters: the draw calls the HD scene made in the frame. The first
     * frame of another scene counts none.
     *
     * @param profile the profile whose frame ends
     */
    @Override
    public void sample(@NotNull Profile profile) {
        HdSceneRenderer scene = this.hdScene.get();

        if (scene == null) {
            this.sampledScene = null;

            return;
        }

        long calls = scene.getDrawCalls();

        if (scene == this.sampledScene) {
            this.drawCalls.add(calls - this.sampledDrawCalls);
        }

        this.sampledScene     = scene;
        this.sampledDrawCalls = calls;
    }

    /**
     * Describes the source's state for a report of the report interval: the resident texture memory of the HD scene.
     *
     * @return a short text such as {@code "hd textures 512 MB"}, or {@code null} without an HD scene
     */
    @Override
    public @Nullable String describe() {
        HdSceneRenderer scene = this.hdScene.get();

        return scene == null ? null : "hd textures " + (scene.getTextureBytes() >> HdImageSet.MEBIBYTE_SHIFT) + " MB";
    }

    private void setTransportSource(@Nullable ProfileSource source) {
        ProfileSource previous = this.transportSource;

        if (source == previous) {
            return;
        }

        if (previous != null) {
            this.profile.removeSource(previous);
        }

        this.transportSource = source;

        if (source != null) {
            this.profile.addSource(source);
        }
    }
}
