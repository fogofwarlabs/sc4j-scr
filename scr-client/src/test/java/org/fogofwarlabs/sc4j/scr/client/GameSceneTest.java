package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.engine.app.ClientScene;
import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.fogofwarlabs.sc4j.engine.client.audio.AudioMixer;
import org.fogofwarlabs.sc4j.engine.client.audio.SilentAudioDevice;
import org.fogofwarlabs.sc4j.engine.client.host.HostWindow;
import org.fogofwarlabs.sc4j.engine.client.host.PointerClip;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.engine.client.input.PointerButton;
import org.fogofwarlabs.sc4j.engine.client.render.image.ImageCanvas;
import org.fogofwarlabs.sc4j.engine.mod.LaunchRequest;
import org.fogofwarlabs.sc4j.engine.mod.ModException;
import org.fogofwarlabs.sc4j.engine.mod.host.ModHost;
import org.fogofwarlabs.sc4j.manifest.ManifestException;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValues;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValuesException;
import org.fogofwarlabs.sc4j.scr.ScrModTestResources;
import org.fogofwarlabs.sc4j.scr.client.configuration.ScrLaunchOptions;
import org.fogofwarlabs.sc4j.scr.client.ui.menu.OutcomeBox;
import org.fogofwarlabs.sc4j.scr.content.ScrUnitIds;
import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.game.presentation.PresentationSink;
import org.fogofwarlabs.sc4j.scr.game.trigger.ScrTriggerContext;
import org.fogofwarlabs.sc4j.scr.game.trigger.TriggerEvents;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.function.BooleanSupplier;

/**
 * Tests that the game scene of the SC:R client, run headless on the engine's offscreen scene client, ends a live game in the score screen when
 * its defeat box closes on its timer, that a minimap drag and a selection box keep the window's pointer in their area, and that a cancelled
 * transmission ends only while it is the shown one.
 */
@RequiresInstallation
final class GameSceneTest {
    private static final @NotNull String MELEE_MAP = "(4)Blood Bath.scm";
    private static final @NotNull String COMPUTER_RACE = "zerg";
    private static final @NotNull String GRAPHICS = "sd";

    private static final int FRAME_WIDTH = 1280;
    private static final int FRAME_HEIGHT = 720;
    private static final long FRAME_MILLISECONDS = 16L;
    private static final int NO_MODIFIERS = 0;
    /**
     * The largest difference of a clip edge in framebuffer pixels, from the conversion between framebuffer pixels and logical units.
     */
    private static final float CLIP_TOLERANCE = 0.01f;

    /**
     * The game frames the live game runs before its defeat box opens.
     */
    private static final long PLAYED_GAME_FRAMES = 48L;
    /**
     * The client frames the game may take to load and to reach its played frames.
     */
    private static final int LOADING_FRAME_LIMIT = 1500;
    private static final int TRANSMISSION_MILLISECONDS = 10_000;
    /**
     * The client time after the defeat box's close within which the score screen shows.
     */
    private static final long CLOSE_MARGIN_MILLISECONDS = 1000L;

    private static @NotNull ModHost openHost(@NotNull Path directory) throws IOException, ManifestException, SettingValuesException, ModException {
        return ScrModTestResources.openHost(directory.resolve("install"), ExternalInput.INSTALLATION.getPath().toString(),
                                            CompletableFuture::completedFuture);
    }

    /**
     * Creates a {@link SceneClient} instance that starts a melee game against a computer player in SD graphics.
     *
     * @param host the host of the SC:R mod
     * @return the created {@link SceneClient} instance, closed by the caller
     * @throws SettingValuesException if the launch options are invalid
     */
    private static @NotNull SceneClient createClient(@NotNull ModHost host) throws SettingValuesException {
        Path mapPath = ExternalInput.INSTALLATION.resolveFile(ExternalInput.MAPS_FOLDER, MELEE_MAP);
        SettingValues launchOptions = SettingValues.resolve(ScrLaunchOptions.SCHEMA,
                                                            Map.of("melee", mapPath.toString(), "computer", COMPUTER_RACE, "renderer", GRAPHICS));
        LaunchRequest request = new LaunchRequest.Builder().setOptions(launchOptions).build();

        return new SceneClient(host.getRun(), request, new ImageCanvas(FRAME_WIDTH, FRAME_HEIGHT),
                               new AudioMixer(new SilentAudioDevice(() -> 0)));
    }

    /**
     * Checks the edges of the window's pointer clip.
     *
     * @param expected the expected clip in framebuffer pixels
     * @param actual   the window's clip, or {@code null} for none
     * @param message  the message of a failed check
     */
    private static void assertClip(@NotNull PointerClip expected, @Nullable PointerClip actual, @NotNull String message) {
        Assertions.assertNotNull(actual, message);
        Assertions.assertEquals(expected.getLeft(), actual.getLeft(), CLIP_TOLERANCE, message);
        Assertions.assertEquals(expected.getTop(), actual.getTop(), CLIP_TOLERANCE, message);
        Assertions.assertEquals(expected.getRight(), actual.getRight(), CLIP_TOLERANCE, message);
        Assertions.assertEquals(expected.getBottom(), actual.getBottom(), CLIP_TOLERANCE, message);
    }


    private long time;

    GameSceneTest() {
        this.time = 0L;
    }

    @Test
    void a_defeat_box_that_closes_on_its_timer_ends_the_game_in_the_score_screen(@TempDir @NotNull Path directory) throws Exception {
        try (ModHost host = openHost(directory);
             SceneClient client = createClient(host)) {
            ScrClient scrClient = this.startGame(client, host);

            scrClient.games.requirePresenter().presentOutcome(ScrTriggerContext.OUTCOME_DEFEAT_SCREEN);

            this.runFrames(client, (int) ((OutcomeBox.DEFEAT_CLOSE_MILLISECONDS + CLOSE_MARGIN_MILLISECONDS) / FRAME_MILLISECONDS),
                           () -> !scrClient.games.isLoaded());

            ClientScene shown = client.getScenes().requireScene();

            Assertions.assertNull(scrClient.games.findSession(), "the defeat box's close ends the game");
            Assertions.assertInstanceOf(GlueScene.class, shown, "the glue shows the score screen: " + shown);
            Assertions.assertFalse(client.isQuitRequested(), "the client goes on in the glue");
        }
    }

    @Test
    void a_drag_keeps_the_pointer_in_its_area_with_and_without_mouse_confinement(@TempDir @NotNull Path directory) throws Exception {
        try (ModHost host = openHost(directory);
             SceneClient client = createClient(host)) {
            ScrClient scrClient = this.startGame(client, host);
            HostWindow window = client.getDisplay().getWindow();
            PointerClip screen = scrClient.geometry.getViewport().getScreenClip();
            PointerClip play = scrClient.geometry.getViewport().getPlayClip();
            PointerClip minimap = scrClient.games.requireConsoleView().getMinimapClip();

            Assertions.assertNotNull(minimap);
            Assertions.assertNotEquals(screen, play);

            this.runFrame(client);

            assertClip(screen, window.findPointerClip(), "the confinement keeps the pointer in the game screen");

            this.drag(client, minimap, "a confined minimap drag");

            assertClip(screen, window.findPointerClip(), "the game screen's clip comes back after the minimap drag");

            this.drag(client, play, "a confined selection box");

            assertClip(screen, window.findPointerClip(), "the game screen's clip comes back after the selection box");

            scrClient.glueState.toggleMouseConfine();
            this.runFrame(client);

            Assertions.assertNull(window.findPointerClip(), "the pointer is free without confinement");

            this.drag(client, minimap, "a minimap drag without confinement");

            Assertions.assertNull(window.findPointerClip(), "the pointer is free after the minimap drag");

            this.drag(client, play, "a selection box without confinement");

            Assertions.assertNull(window.findPointerClip(), "the pointer is free after the selection box");
        }
    }

    @Test
    void a_cancelled_transmission_ends_only_while_no_later_one_replaced_it(@TempDir @NotNull Path directory) throws Exception {
        try (ModHost host = openHost(directory);
             SceneClient client = createClient(host)) {
            GamePresenter presenter = this.startGame(client, host).games.requirePresenter();
            PresentationSink.Handle replaced = presenter.showTransmission(ScrUnitIds.TERRAN_MARINE, TriggerEvents.NO_POSITION,
                                                                          TriggerEvents.NO_POSITION, TRANSMISSION_MILLISECONDS);
            PresentationSink.Handle shown = presenter.showTransmission(ScrUnitIds.TERRAN_FIREBAT, TriggerEvents.NO_POSITION,
                                                                       TriggerEvents.NO_POSITION, TRANSMISSION_MILLISECONDS);

            replaced.cancel();

            Assertions.assertTrue(presenter.isTransmissionShown(), "the later transmission goes on");

            shown.cancel();

            Assertions.assertFalse(presenter.isTransmissionShown());
        }
    }

    /**
     * Starts the client's game, closes its startup tips and runs it for {@value #PLAYED_GAME_FRAMES} game frames.
     *
     * @param client the client
     * @param host   the host of the SC:R mod
     * @return the SC:R client, which runs the live game
     * @throws Exception if the client cannot be started or a client frame fails
     */
    private @NotNull ScrClient startGame(@NotNull SceneClient client, @NotNull ModHost host) throws Exception {
        client.start(host.findClient());

        ScrClient scrClient = ((ScrClientScene) client.getScenes().requireScene()).getScrClient();

        this.runFrames(client, LOADING_FRAME_LIMIT, () -> scrClient.games.isLoaded() && scrClient.games.isConsoleShown());

        // The startup tips pause the single-player game; Escape closes them.
        if (scrClient.dialogs.isSinglePlayerPaused()) {
            client.handleInput(InputEvent.createKey(InputEvent.Type.KEY_PRESSED, Key.ESCAPE, NO_MODIFIERS));
            client.handleInput(InputEvent.createKey(InputEvent.Type.KEY_RELEASED, Key.ESCAPE, NO_MODIFIERS));
        }

        this.runFrames(client, LOADING_FRAME_LIMIT, () -> scrClient.games.requireSession().getLastCompletedFrame() >= PLAYED_GAME_FRAMES);

        Assertions.assertTrue(scrClient.games.requireSession().isLive(), scrClient.games.requireSession().getStatus());

        return scrClient;
    }

    /**
     * Drags with the left button from the middle of an area over a client frame, checks that the area is the window's pointer clip during the
     * drag, and releases the button.
     *
     * @param client the client
     * @param area   the area in framebuffer pixels
     * @param name   the name of the drag in the message of a failed check
     * @throws IOException if a client frame fails
     */
    private void drag(@NotNull SceneClient client, @NotNull PointerClip area, @NotNull String name) throws IOException {
        float x = (area.getLeft() + area.getRight()) / 2;
        float y = (area.getTop() + area.getBottom()) / 2;

        client.handleInput(InputEvent.createPointerMoved(x, y));
        client.handleInput(InputEvent.createButtonPressed(PointerButton.LEFT, NO_MODIFIERS, x, y, false));
        this.runFrame(client);

        assertClip(area, client.getDisplay().getWindow().findPointerClip(), name + " keeps the pointer in its area");

        client.handleInput(InputEvent.createButtonReleased(PointerButton.LEFT, NO_MODIFIERS, x, y));
        this.runFrame(client);
    }

    private void runFrame(@NotNull SceneClient client) throws IOException {
        this.time += FRAME_MILLISECONDS;
        client.runFrame(this.time, FRAME_WIDTH, FRAME_HEIGHT);
    }

    /**
     * Runs client frames {@value #FRAME_MILLISECONDS} ms apart until the condition holds after a frame.
     *
     * @param client    the client
     * @param limit     the most frames to run
     * @param condition the condition that ends the frames
     * @throws IOException if a client frame fails
     */
    private void runFrames(@NotNull SceneClient client, int limit, @NotNull BooleanSupplier condition) throws IOException {
        for (int frame = 0; frame < limit; frame++) {
            this.runFrame(client);

            if (condition.getAsBoolean()) {
                return;
            }
        }

        Assertions.fail("The condition did not hold within " + limit + " frames.");
    }
}
