package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.fogofwarlabs.sc4j.engine.client.game.GameScreen;
import org.fogofwarlabs.sc4j.engine.client.game.ScreenPointer;
import org.fogofwarlabs.sc4j.engine.client.hud.HudLayer;
import org.fogofwarlabs.sc4j.engine.client.hud.HudStyles;
import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.engine.client.ui.Widget;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.ColorBoxStyle;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.Theme;
import org.fogofwarlabs.sc4j.engine.client.world.layer.WorldView;
import org.fogofwarlabs.sc4j.engine.session.GameSession;
import org.fogofwarlabs.sc4j.scr.client.configuration.ClientOptions;
import org.fogofwarlabs.sc4j.scr.client.cursor.ScrCursorPresenter;
import org.fogofwarlabs.sc4j.scr.client.cursor.ScrCursorResolver;
import org.fogofwarlabs.sc4j.scr.client.debug.CameraCommands;
import org.fogofwarlabs.sc4j.scr.client.ui.command.InterfaceSelection;
import org.fogofwarlabs.sc4j.scr.client.ui.console.*;
import org.fogofwarlabs.sc4j.scr.client.ui.input.ScrScreenSelection;
import org.fogofwarlabs.sc4j.scr.client.ui.input.WorldInterface;
import org.fogofwarlabs.sc4j.scr.client.world.*;
import org.fogofwarlabs.sc4j.scr.data.format.casc.GameLocaleUtils;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrCameraInput;
import org.fogofwarlabs.sc4j.scr.render.ui.InterfaceFonts;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.List;

/**
 * Builds the engine's {@link GameScreen} of a loaded game with the console's parts on its HUD. The camera driver and the pointer that its screens
 * share stay over a change of the game.
 */
final class GameScreenFactory {
    private final @NotNull SceneClient client;
    private final @NotNull ClientOptions options;
    private final @NotNull ClientGames games;
    private final @NotNull ClientContextSource contexts;

    private final @NotNull ViewGeometry geometry;
    private final @NotNull WindowPointer pointer;
    private final @NotNull WindowCursor cursor;
    private final @NotNull GameDialogs dialogs;
    private final @NotNull ChatPrompt chatPrompt;
    private final @NotNull InterfaceCapture capture;

    /**
     * The camera driver of the game screens, which also steps the Center View scroll of the triggers.
     */
    private final @NotNull ScrCameraDriver cameraDriver;
    /**
     * The pointer the native scroll reads ({@link #createScrollPointer}), the pointer of the game screens.
     */
    private final @NotNull ScreenPointer scrollPointer;

    /**
     * Creates a {@link GameScreenFactory} instance with its camera driver and its pointer.
     *
     * @param client        the engine client, whose canvas and layers the screens use
     * @param options       the options of the run, which hold the scroll speeds and the ColorCycle option
     * @param games         the client's loaded game
     * @param contexts      the client resources
     * @param geometry      the geometry of the window
     * @param pointer       the client's pointer
     * @param cursor        the cursor of the window, whose presenter shows the cursor of the screens
     * @param dialogs       the dialogs over the game, which pause the scrolls
     * @param chatPrompt    the typed line, whose held keys do not scroll
     * @param capture       the drags of the game interface, which pause the scrolls while they confine the pointer
     * @param commandTarget where the zoom and drag panning commands act
     */
    GameScreenFactory(@NotNull SceneClient client, @NotNull ClientOptions options, @NotNull ClientGames games,
                      @NotNull ClientContextSource contexts, @NotNull ViewGeometry geometry, @NotNull WindowPointer pointer,
                      @NotNull WindowCursor cursor, @NotNull GameDialogs dialogs, @NotNull ChatPrompt chatPrompt,
                      @NotNull InterfaceCapture capture, CameraCommands.@NotNull Target commandTarget) {
        this.client   = client;
        this.options  = options;
        this.games    = games;
        this.contexts = contexts;

        this.geometry   = geometry;
        this.pointer    = pointer;
        this.cursor     = cursor;
        this.dialogs    = dialogs;
        this.chatPrompt = chatPrompt;
        this.capture    = capture;

        ScrScrollStepTable scrollSteps = new ScrScrollStepTable(
                () -> games.requireSession().getPresentation().getInterfaceLink().getLocalInterface()
        );

        this.cameraDriver  = new ScrCameraDriver(geometry.getViewport(), scrollSteps, this.createCameraDriverHost(), commandTarget);
        this.scrollPointer = this.createScrollPointer();
    }

    /**
     * @return the camera driver of the game screens
     */
    @NotNull ScrCameraDriver getCameraDriver() {
        return this.cameraDriver;
    }


    /**
     * Creates the {@link ScrCameraDriver.Host} instance that the camera driver reads the running game through.
     *
     * @return the created {@link ScrCameraDriver.Host} instance
     */
    private ScrCameraDriver.@NotNull Host createCameraDriverHost() {
        return new ScrCameraDriver.Host() {
            /**
             * @return the camera of the running game
             */
            @Override
            public @NotNull ClientCamera getClientCamera() {
                return GameScreenFactory.this.games.requireSession().getCamera();
            }

            /**
             * @return {@code true} if the scroll pauses and the edge direction clears: no console layout or a confined pointer, {@code false} otherwise
             */
            @Override
            public boolean isScrollPaused() {
                ConsoleView console = GameScreenFactory.this.games.findConsoleView();
                ConsoleLayout layout = console == null ? null : console.getLayout();

                return layout == null || GameScreenFactory.this.capture.isPointerConfined();
            }

            /**
             * Tests whether a game dialog is open over the game: a menu page, a popup, a console dialog or the network waiting dialog
             * ({@link GameDialogs#isOpen}). An open dialog pauses the edge and key scroll but not a Center View scroll.
             *
             * @return {@code true} if a game dialog is open over the game, {@code false} otherwise
             */
            @Override
            public boolean isGameDialogOpen() {
                return GameScreenFactory.this.dialogs.isOpen();
            }

            /**
             * @return {@code true} if the Center View scroll holds its steps: a game dialog holds a live single-player game ({@link GameDialogs#isSinglePlayerPaused}), {@code false} otherwise
             */
            @Override
            public boolean isCenterViewPaused() {
                return GameScreenFactory.this.dialogs.isSinglePlayerPaused();
            }

            /**
             * @param key a scroll key
             * @return {@code true} if the key scrolls: the window holds it down and the game lets it scroll (Home only in a live game, none the chat line holds), {@code false} otherwise
             */
            @Override
            public boolean isScrollKeyDown(@NotNull Key key) {
                return (GameScreenFactory.this.games.requireSession().isLive() || key != Key.HOME) && GameScreenFactory.this.client.isKeyDown(key) &&
                       !GameScreenFactory.this.chatPrompt.isHoldingKey(key);
            }

            /**
             * @param input a kind of the local player's camera input
             * @return {@code true} if the game blocks the input, so that it does not move the camera: the running game's plugins block it ({@link ScrGameView#isCameraInputBlocked}), {@code false} otherwise
             */
            @Override
            public boolean isCameraInputBlocked(@NotNull ScrCameraInput input) {
                return GameScreenFactory.this.games.isCameraInputBlocked(input);
            }

            /**
             * @return the step table row of the key scroll: the key scroll speed of the options
             */
            @Override
            public int getKeyScrollSpeed() {
                return GameScreenFactory.this.options.getInterfaceSettings().getKeyScroll();
            }

            /**
             * @return the step table row of the edge scroll: the mouse scroll speed of the options
             */
            @Override
            public int getEdgeScrollSpeed() {
                return GameScreenFactory.this.options.getInterfaceSettings().getMouseScroll();
            }
        };
    }

    /**
     * Creates a {@link ScreenPointer} instance that gives the game screen ({@link GameScreen#getPointer}) the pointer the native scroll reads:
     * the position of the pointer device while it is in the window ({@link #isPointerInWindow}), else no pointer
     * ({@link ScrCameraDriver#NO_POINTER}). The game screen is laid out in window pixels ({@link #layOut}), the units of the client's pointer.
     *
     * @return the created {@link ScreenPointer} instance
     */
    private @NotNull ScreenPointer createScrollPointer() {
        return new ScreenPointer() {
            /**
             * @return the logical column of the pointer, negative without pointer
             */
            @Override
            public float getPointerX() {
                return GameScreenFactory.this.isPointerInWindow()
                       ? GameScreenFactory.this.pointer.getMouse().getDeviceX()
                       : ScrCameraDriver.NO_POINTER;
            }

            /**
             * @return the logical row of the pointer
             */
            @Override
            public float getPointerY() {
                return GameScreenFactory.this.isPointerInWindow()
                       ? GameScreenFactory.this.pointer.getMouse().getDeviceY()
                       : ScrCameraDriver.NO_POINTER;
            }
        };
    }

    /**
     * Returns whether the native scroll reads the pointer device: its position was reported and lies inside the client area while the window has the
     * focus. An input script or a control moves the pointer of a hidden window, which never has the focus; a cursor outside the client area (an
     * unconfined cursor off the window) does not scroll.
     *
     * @return {@code true} if the pointer is in the window, {@code false} otherwise
     */
    boolean isPointerInWindow() {
        return this.pointer.isScrolling(this.client.getDisplay().getWindow().isFocused(),
                                        this.geometry.getViewWidth(), this.geometry.getViewHeight());
    }

    /**
     * Creates the game screen of the shown game for the game scene ({@link GameScene}): the session's camera with the native scroll
     * ({@link ScrCameraDriver}), the native selection ({@link ScrScreenSelection}), the world interface's issuer, the colour cycle of the
     * display palette as the only world layer ({@link #createColorCycleLayer}; the client's world pass draws the world), the console panels as
     * HUD parts at the console's dialogs while the console shows ({@link #createHud}), the engine notices, the client's input route, the native
     * scroll's pointer ({@link #createScrollPointer}), the world interface's cursor resolver and the client's cursor presenter
     * ({@link ScrCursorPresenter}).
     *
     * @param shown       the shown session
     * @param gameSession the engine game session of the shown session
     * @param world       the world interface of the shown game state
     * @param console     the shown console, whose panels the HUD's parts show, or {@code null} while the console does not show
     * @param clientState the client state over the game, which handles the input of the screen
     * @return the created {@link GameScreen} instance
     * @throws IOException if the text tables cannot be read
     */
    @NotNull GameScreen create(@NotNull ClientSession shown, @NotNull GameSession gameSession, @NotNull WorldInterface world,
                               @Nullable ConsoleView console, @NotNull GameClientState clientState) throws IOException {
        ClientContext context = this.contexts.require();
        ScrGameView view = shown.getView();
        ClientCamera camera = shown.getCamera();
        InterfaceSelection selection = this.games.requireConsoleModel().getSelection();
        ScrContentNames names = new ScrContentNames(view, context.getTextTables(this.contexts.getTextLocale()).getStatText());
        ScrCursorResolver resolver = this.games.requireInterface().findCursorResolver();
        GameScreen created = new GameScreen.Builder(gameSession, view, this.client.getCanvas(), this.client.getLayers(),
                                                    context.getGameFonts().getFont(InterfaceFonts.NORMAL), camera.getCamera().getProjection(), names,
                                                    GameLocaleUtils.toLocale(shown.getLocale()))
                .setCamera(camera.getCamera())
                .setCameraDriver(part -> this.cameraDriver)
                .setSelection(part -> new ScrScreenSelection(world, selection, camera, clientState::cancelSelectionBox))
                .setIssuer(part -> world.getIssuer())
                .setWorldView(part -> new WorldView(List.of(this.createColorCycleLayer(shown))))
                .setHud(part -> this.createHud(part, shown, console, view, clientState))
                .setInput(clientState::createInputRoute)
                .setPointer(this.scrollPointer)
                .setWaitingDialogShown(false)
                .build();

        if (resolver != null) {
            created.setCursorResolver(resolver);
        }

        created.setCursor(this.cursor.getPresenter());

        return created;
    }

    /**
     * Creates the HUD of the game screen: the console plate, the resource display, the minimap, the selection display, the command display, the
     * replay controls of a replay and the message display over the areas where the console draws them, placed at the console's dialogs by
     * {@link ScrHudLayout}, and over them the replay side bar and the cover of a game popup ({@link ScrHudLayer}). The queue region that hosts
     * the replay controls draws no box: the console draws the replay pane. While the console does not show, the HUD holds only the cover of a
     * game popup.
     *
     * @param context the context of the screen being built
     * @param session the shown session
     * @param console the console that draws the panels, or {@code null} while the console does not show
     * @param view    the game view of the shown game
     * @param state   the client state over the game, which runs the actions of the replay side bar
     * @return the created {@link HudLayer} instance
     */
    private @NotNull HudLayer createHud(GameScreen.@NotNull PartContext context, @NotNull ClientSession session,
                                        @Nullable ConsoleView console, @NotNull ScrGameView view, @NotNull GameClientState state) {
        Theme theme = new Theme.Builder().set(Widget.FONT, context.getFont()).set(HudStyles.QUEUE_PANEL, ColorBoxStyle.NONE).build();
        ScrGamePopupCover popupCover = new ScrGamePopupCover(this.games::isPopupOpen);

        if (console == null) {
            return new ScrHudLayer(theme, context.getTexts(), null, popupCover);
        }

        ScrSideBarArea sideBar = new ScrSideBarArea(console, state::performSideBarAction);
        HudLayer created = new ScrHudLayer(theme, context.getTexts(), sideBar, popupCover);

        created.setHudLayout(new ScrHudLayout(this.geometry.getViewport(), console, this.games::isConsoleShown, this.games::isConsoleDrawn));
        created.setConsolePlate(new ScrConsolePlate(console::isConsoleHit));
        created.setResourceDisplay(new ScrResourceDisplay());
        created.setMinimapDisplay(new ScrMinimapDisplay(console, view.getMapWidth(), view.getMapHeight()));
        created.setSelectionDisplay(new ScrSelectionDisplay());
        created.setCommandDisplay(new ScrCommandDisplay());
        created.setMessageDisplay(new ScrMessageDisplay(console));

        if (!session.isLive()) {
            created.setReplayControls(new ScrReplayControls(session::getReplayPlayer));
        }

        return created;
    }

    /**
     * Creates a {@link ScrColorCycleLayer} instance that cycles the shown palette of the session's game: on the session's host clock, under the
     * ColorCycle option, the host window's minimized state and the game's pause.
     *
     * @param session the shown session
     * @return the created {@link ScrColorCycleLayer} instance
     */
    private @NotNull ScrColorCycleLayer createColorCycleLayer(@NotNull ClientSession session) {
        return new ScrColorCycleLayer(session.getHostTickClock(), new ScrColorCycleLayer.Context() {
            /**
             * @return {@code true} if the shown game has colours that cycle, {@code false} otherwise
             */
            @Override
            public boolean hasCyclingColors() {
                return session.hasCyclingColors();
            }

            /**
             * @return {@code true} if the ColorCycle option is on, {@code false} otherwise
             */
            @Override
            public boolean isColorCycling() {
                return GameScreenFactory.this.options.getInterfaceSettings().isColorCycling();
            }

            /**
             * @return {@code true} if the host window is minimized, {@code false} otherwise
             */
            @Override
            public boolean isMinimized() {
                return GameScreenFactory.this.client.getDisplay().getWindow().isMinimized();
            }

            /**
             * @return {@code true} if a trigger phase gate pauses the game, {@code false} otherwise
             */
            @Override
            public boolean isGamePaused() {
                return session.isGamePaused();
            }

            /**
             * Advances the colour cycles of the shown game by one step.
             */
            @Override
            public void advanceColorCycles() {
                session.advanceColorCycles();
            }
        });
    }

    /**
     * Lays a game screen out on the window, for the camera's view insets and the HUD parts' bounds, while the window has a size.
     *
     * @param screen the game screen
     */
    void layOut(@NotNull GameScreen screen) {
        GameViewport viewport = this.geometry.getViewport();
        int width = viewport.getWindowWidth();
        int height = viewport.getWindowHeight();

        if (width > 0 && height > 0) {
            screen.layOut(width, height);
        }
    }
}
