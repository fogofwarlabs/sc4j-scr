package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.engine.profile.ProfileReport;
import org.fogofwarlabs.sc4j.scr.client.configuration.ClientOptions;
import org.fogofwarlabs.sc4j.scr.client.debug.*;
import org.fogofwarlabs.sc4j.scr.client.ui.command.InterfaceSelection;
import org.fogofwarlabs.sc4j.scr.client.ui.console.ConsoleLayout;
import org.fogofwarlabs.sc4j.scr.client.ui.console.ConsoleModel;
import org.fogofwarlabs.sc4j.scr.client.ui.overlay.StatusOverlay;
import org.fogofwarlabs.sc4j.scr.client.world.ClientCamera;
import org.fogofwarlabs.sc4j.scr.client.world.GameViewport;
import org.fogofwarlabs.sc4j.scr.client.world.ScrGameView;
import org.fogofwarlabs.sc4j.scr.client.world.WorldSkin;
import org.fogofwarlabs.sc4j.scr.data.format.chk.ChkUnit;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayCommand;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayHeader;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplaySelectionCommand;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayTargetCommand;
import org.fogofwarlabs.sc4j.scr.data.format.terrain.TerrainTileset;
import org.fogofwarlabs.sc4j.scr.game.frame.GameSpeed;
import org.fogofwarlabs.sc4j.scr.game.presentation.ImageScriptPreview;
import org.fogofwarlabs.sc4j.scr.game.presentation.TimerTextUtils;
import org.fogofwarlabs.sc4j.scr.game.replay.ReplayCommandDescription;
import org.fogofwarlabs.sc4j.scr.game.replay.ReplayCommandIssuer;
import org.fogofwarlabs.sc4j.scr.game.sprite.SpriteImage;
import org.fogofwarlabs.sc4j.scr.game.terrain.GameMap;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.fogofwarlabs.sc4j.scr.render.WorldRenderer;
import org.fogofwarlabs.sc4j.scr.render.hd.HdImageSet;
import org.fogofwarlabs.sc4j.scr.render.hd.HdRenderAssets;
import org.fogofwarlabs.sc4j.scr.render.hd.HdSceneRenderer;
import org.fogofwarlabs.sc4j.scr.render.ui.InterfaceRenderer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Draws the developer view of the client: the debug panel with the replay progress, the debug overlay over the map, the inspected map placement
 * and the plain texts of a client without a playable game. The debug commands switch it ({@link DebugCommands}).
 */
final class DeveloperHud implements DebugCommands.Target {
    /**
     * The entry of the debug layers of the launch options that shows the panel without an overlay layer.
     */
    private static final @NotNull String PANEL_LAYER = "info";
    /**
     * The start of an entry of the debug layers that selects an HD lighting view.
     */
    private static final @NotNull String LIGHTING_LAYER = "lights";

    /**
     * The replay speeds in the order of the speed setting.
     */
    private static final @NotNull String @NotNull [] REPLAY_SPEED_NAMES = {"Slowest", "Slower", "Slow", "Normal", "Fast", "Faster", "Fastest"};

    private static final int TEXT_COLOR = 0xDAE3ECFF;
    private static final int MUTED_COLOR = 0x91A0B5FF;
    private static final int ACCENT_COLOR = 0x59D4B4FF;
    private static final int WARNING_COLOR = 0xECC77BFF;

    private static final int GOOD_FRAME_RATE_THRESHOLD = 55;
    private static final int WARNING_FRAME_RATE_THRESHOLD = 30;
    private static final int PERCENT_SCALE = 100;
    /**
     * The divisor that halves a length to its center.
     */
    private static final int CENTER_DIVISOR = 2;
    /**
     * The most unit handles a selection command's line names.
     */
    private static final int COMMAND_HANDLE_LIMIT = 4;

    private static final int PANEL_LEFT_INSET = 8;
    private static final int PANEL_TOP = 36;
    private static final int PANEL_CONSOLE_GAP = 6;
    private static final int PANEL_WINDOW_GAP = 8;

    /**
     * How long the status line shows.
     */
    private static final long STATUS_DURATION_NANOSECONDS = 3_000_000_000L;
    private static final int STATUS_TEXT_HEIGHT = 15;
    private static final int STATUS_HORIZONTAL_PADDING = 20;
    private static final int STATUS_PANEL_TOP = 40;
    private static final int STATUS_PANEL_HEIGHT = 24;
    private static final int STATUS_PANEL_COLOR = 0x0B1018E0;
    private static final int STATUS_TEXT_HORIZONTAL_INSET = 10;
    private static final int STATUS_TEXT_TOP = 44;
    private static final int STATUS_TEXT_COLOR = 0xE6ECF2FF;

    /**
     * The screen-coordinate inset at each horizontal end of the replay timeline.
     */
    private static final int TIMELINE_HORIZONTAL_INSET = 8;
    /**
     * The combined horizontal insets removed from the replay timeline width.
     */
    private static final int TIMELINE_HORIZONTAL_INSETS = TIMELINE_HORIZONTAL_INSET * 2;
    private static final int TIMELINE_STRIP_TOP = 6;
    /**
     * The screen-coordinate height of the replay timeline background and progress fill.
     */
    private static final int TIMELINE_STRIP_HEIGHT = 8;
    private static final int TIMELINE_BACKGROUND_COLOR = 0x0A0F16C0;
    private static final int TIMELINE_PROGRESS_COLOR = 0x4F8FB0FF;
    private static final int TIMELINE_MARKER_HORIZONTAL_INSET = 1;
    private static final int TIMELINE_MARKER_TOP = 3;
    private static final int TIMELINE_MARKER_WIDTH = 3;
    private static final int TIMELINE_MARKER_HEIGHT = 14;
    private static final int TIMELINE_MARKER_COLOR = 0xE0B050FF;
    private static final int TIMELINE_CLICK_HEIGHT = 18;

    private static final int INITIALIZATION_PANEL_INSET = 24;
    private static final int INITIALIZATION_PANEL_HORIZONTAL_INSETS = 48;
    private static final int INITIALIZATION_PANEL_HEIGHT = 156;
    private static final int INITIALIZATION_PANEL_COLOR = 0x141B26EE;
    private static final int INITIALIZATION_TEXT_LEFT = 42;
    private static final int INITIALIZATION_TITLE_TOP = 46;
    private static final float INITIALIZATION_TITLE_SCALE = 1.8f;
    private static final int INITIALIZATION_TEXT_HORIZONTAL_INSETS = 84;
    private static final int INITIALIZATION_CHARACTER_WIDTH = 9;
    private static final int INITIALIZATION_STATUS_LINE_LIMIT = 3;
    private static final float INITIALIZATION_BODY_TOP = 82.0f;
    private static final int INITIALIZATION_BODY_LINE_HEIGHT = 22;
    private static final float INITIALIZATION_BODY_SCALE = 1.4f;
    private static final int PRINTABLE_CHARACTER_MINIMUM = 32;
    private static final int DELETE_CHARACTER = 127;

    private static final int INSPECTION_MINIMUM_RADIUS = 8;
    private static final int INSPECTION_WORLD_RADIUS = 18;
    private static final int INSPECTION_OUTLINE_THICKNESS = 2;
    private static final int DIAMETER_PER_RADIUS = 2;

    private static final int NO_REPLAY_TEXT_LEFT = 42;
    private static final int NO_REPLAY_TEXT_TOP = 64;
    private static final float NO_REPLAY_TEXT_SCALE = 1.5f;

    private static final int LOADING_BAR_MAXIMUM_WIDTH = 480;
    private static final int LOADING_BAR_HORIZONTAL_INSETS = 84;
    private static final int LOADING_CAPTION_GAP = 34;
    private static final float LOADING_CAPTION_SCALE = 1.5f;
    private static final int LOADING_BAR_HEIGHT = 10;
    private static final int LOADING_BAR_COLOR = 0x2A3442FF;

    /**
     * @param session the session of the game
     * @return the speed setting and factor of the game as a label such as {@code Fastest x4}
     */
    private static @NotNull String getReplaySpeedLabel(@NotNull ClientSession session) {
        GameSpeed timing = session.getFrameTiming();

        return REPLAY_SPEED_NAMES[timing.getSpeedIndex()] + (timing.getFactor() > 1 ? " x" + timing.getFactor() : "");
    }

    /**
     * Describes the map and the camera of a game.
     *
     * @param session the session of the game
     * @return the section of the panel
     */
    private static DebugPanel.@NotNull Section createCameraSection(@NotNull ClientSession session) {
        ScrGameView state = session.getView();
        ReplayHeader header = session.getReplay().getHeader();
        ClientCamera camera = session.getCamera();
        DebugPanel.Section view = new DebugPanel.Section(DebugPanel.Page.CAMERA, "Camera / map");

        view.add("Map", header.getMap() + "  " + state.getMap().getWidth() + "x" + state.getMap().getHeight() + "  tileset " +
                        state.getMap().getTileset());
        view.add("Camera",
                 Math.round(camera.getX()) + ", " + Math.round(camera.getY()) + "  zoom " +
                 Math.round(camera.getZoom() * PERCENT_SCALE) + "%");
        view.add("View", camera.getViewportWidth() + " x " + camera.getViewportHeight() + " px");

        return view;
    }

    /**
     * Describes the next recorded command.
     *
     * @param session the session of the game
     * @param lines   the lines to append to
     * @param colors  the line colours to append to
     */
    private static void collectCommandLines(@NotNull ClientSession session, @NotNull List<String> lines, @NotNull List<Integer> colors) {
        PendingReplayCommand pending = PendingReplayCommand.find(session);

        if (pending == null) {
            addHudLine(lines, colors, "Next command: none; turn markers " + session.getView().getCommandDispatchMarkerCount(),
                       MUTED_COLOR);

            return;
        }

        ReplayCommand command = pending.getCommand();
        ReplayCommandIssuer issuer = pending.getIssuer();
        String issuerText = issuer.getStatus() == ReplayCommandIssuer.Status.RESOLVED
                            ? "record " + issuer.getRecordIndex() + " -> player " + Integer.toUnsignedString(issuer.getCommandPlayerIndex())
                            : issuer.getStatus() == ReplayCommandIssuer.Status.UNRESOLVED_EXTENDED_RECORDS ? "issuer: extended records unknown"
                                                                                                           : "issuer: player records unknown";

        addHudLine(lines, colors, "Next command frame " + command.getFrame() + " opcode 0x" + Integer.toHexString(command.getTypeId()) +
                                  " issuer " + Integer.toUnsignedString(command.getPlayerId()) + " (" + issuerText + ")", TEXT_COLOR);

        ReplaySelectionCommand selection = pending.getSelection();
        ReplayTargetCommand target = pending.getTarget();

        if (selection != null) {
            StringBuilder handles = new StringBuilder();

            for (int index = 0; index < Math.min(COMMAND_HANDLE_LIMIT, selection.getHandleCount()); index++) {
                handles.append(String.format(Locale.ROOT,
                                             selection.getHandleWidthBytes() == Short.BYTES ? " 0x%04X" : " 0x%08X",
                                             selection.getHandle(index)));
            }

            if (selection.getHandleCount() > COMMAND_HANDLE_LIMIT) {
                handles.append(" +").append(selection.getHandleCount() - COMMAND_HANDLE_LIMIT);
            }

            addHudLine(lines, colors, selection.getOperation().name() + " " + selection.getHandleCount() + " x " +
                                      selection.getHandleWidthBytes() * Byte.SIZE + "-bit:" + handles, ACCENT_COLOR);
        } else if (target != null) {
            addHudLine(lines, colors, target.getOperation().name() + " at " + target.getX() + "," + target.getY() +
                                      String.format(Locale.ROOT, target.getHandleWidthBytes() == Short.BYTES ? " handle 0x%04X" : " handle 0x%08X",
                                                    target.getTargetHandle()) + " type " + target.getUnitTypeId() + " flags " +
                                      target.getQueueFlags() + (target.getOrderId() < 0 ? "" : " order " + target.getOrderId()),
                       ACCENT_COLOR);
        } else if (pending.getError() != null) {
            addHudLine(lines, colors, "Command payload invalid: " + pending.getError(), WARNING_COLOR);
        } else {
            ReplayCommandDescription description = ReplayCommandDescription.describe(command);

            addHudLine(lines, colors, description.getName() + " (" + command.getPayload().length + " bytes)", ACCENT_COLOR);

            for (String detail : description.getDetails()) {
                addHudLine(lines, colors, "  " + detail, TEXT_COLOR);
            }
        }
    }

    private static void addHudLine(@NotNull List<String> lines, @NotNull List<Integer> colors, @NotNull String line, int color) {
        lines.add(line);
        colors.add(color);
    }

    private final @NotNull ClientOptions options;
    private final @NotNull ClientGames games;
    private final @NotNull ReplayPlayback playback;
    private final @NotNull UnitInspection inspection;
    private final @NotNull AssetWarnings warnings;

    private final @NotNull ClientContextSource contexts;
    private final @NotNull WorldSkin worldSkin;
    private final @NotNull GameViewport viewport;
    private final @NotNull WindowPointer pointer;
    private final @NotNull StatusOverlay statusOverlay;

    private final @NotNull DebugPanel panel;
    private final @NotNull DebugOverlay overlay;
    private final @NotNull DeveloperTextLayer texts;

    private boolean shown;
    private int visionPlayer;

    /**
     * The sections that {@link #drawHud} prepared for the panel of the frame, or {@code null} if the frame shows no panel.
     */
    private @Nullable List<DebugPanel.Section> sections;

    private @Nullable String statusMessage;
    private long statusDeadline;

    /**
     * The failure of the last load, seek or reset, or {@code null} for none.
     */
    private @Nullable String errorMessage;

    /**
     * Creates a {@link DeveloperHud} instance, shown with the debug layers of the launch options ({@link ClientOptions#getDebugLayers}).
     *
     * @param options       the client options
     * @param games         the client's loaded game
     * @param playback      the playback, which the frame commands and the timeline control
     * @param inspection    the inspection of the clicked map placement
     * @param warnings      the asset warnings, whose shown one the panel names
     * @param contexts      the source of the client resources, whose interface renderer draws the panel
     * @param worldSkin     the graphics of the world, whose lighting view the commands select
     * @param viewport      the screen geometry of the game
     * @param pointer       the client's pointer, which clicks the timeline
     * @param statusOverlay the status overlay, which measures the frame rate
     */
    DeveloperHud(@NotNull ClientOptions options, @NotNull ClientGames games, @NotNull ReplayPlayback playback, @NotNull UnitInspection inspection,
                 @NotNull AssetWarnings warnings, @NotNull ClientContextSource contexts, @NotNull WorldSkin worldSkin,
                 @NotNull GameViewport viewport, @NotNull WindowPointer pointer, @NotNull StatusOverlay statusOverlay) {
        this.options    = options;
        this.games      = games;
        this.playback   = playback;
        this.inspection = inspection;
        this.warnings   = warnings;

        this.contexts      = contexts;
        this.worldSkin     = worldSkin;
        this.viewport      = viewport;
        this.pointer       = pointer;
        this.statusOverlay = statusOverlay;

        this.panel   = new DebugPanel();
        this.overlay = new DebugOverlay();
        this.texts   = new DeveloperTextLayer();

        this.shown        = false;
        this.visionPlayer = 0;

        this.sections = null;

        this.statusMessage  = null;
        this.statusDeadline = 0;

        this.errorMessage = null;

        if (options.getDebugLayers() != null) {
            this.showLayers(options.getDebugLayers());
        }
    }

    /**
     * @return {@code true} if the debug view is shown, {@code false} otherwise
     */
    @Override
    public boolean isDebugView() {
        return this.shown;
    }

    /**
     * Sets whether the development panel and debug overlays are shown.
     *
     * @param shown whether the debug view (development panel and overlays) is shown
     */
    @Override
    public void setDebugView(boolean shown) {
        this.shown = shown;
    }

    /**
     * @return the overlay whose layers the commands switch
     */
    @Override
    public @NotNull DebugOverlay getOverlay() {
        return this.overlay;
    }

    /**
     * Sets the player whose vision the vision layer shows.
     *
     * @param player the player whose vision the vision layer shows
     */
    @Override
    public void setVisionPlayer(int player) {
        this.visionPlayer = player;
    }

    /**
     * @return the selected HD lighting debug view
     */
    @Override
    public @NotNull LightingView getLightingView() {
        return LightingView.values()[Math.max(this.worldSkin.getLightingDebugView(), 0)];
    }

    /**
     * Sets the selected HD lighting debug view and shows the message in the status line.
     *
     * @param view the view
     * @return the message describing the effect
     */
    @Override
    public @NotNull String setLightingView(@NotNull LightingView view) {
        this.worldSkin.setLightingDebugView(view.getRendererIndex());

        String message = "Lighting view: " + view.getName();

        if (this.worldSkin.getQuality() == null) {
            message += " (no effect in SD graphics; /graphics hd2 switches)";
        } else if (!this.options.isHdLighting()) {
            message += " (no effect: HD lighting is off, --hd-lighting on)";
        }

        this.statusMessage  = message;
        this.statusDeadline = System.nanoTime() + STATUS_DURATION_NANOSECONDS;

        return message + ".";
    }

    /**
     * @return {@code true} if the session is a network game, whose lockstep simulation the frame tools must not move, {@code false} otherwise
     */
    @Override
    public boolean isNetworkGame() {
        ClientSession session = this.games.findSession();

        return session != null && session.isNetworkGame();
    }

    /**
     * @return {@code true} if a replay plays, the only session {@code /seek} can move, {@code false} otherwise
     */
    @Override
    public boolean isReplay() {
        ClientSession session = this.games.findSession();

        return session != null && session.isPlaybackRequested();
    }

    /**
     * @return the last completed game frame
     */
    @Override
    public long getFrame() {
        ClientSession session = this.games.findSession();

        return session == null ? 0 : session.getLastCompletedFrame();
    }

    /**
     * Shows the next page of the debug panel.
     *
     * @return the page now shown
     */
    @Override
    public DebugPanel.@NotNull Page showNextDebugPage() {
        this.panel.cyclePage();

        return this.panel.getPage();
    }

    /**
     * Pauses and runs one game frame.
     */
    @Override
    public void step() {
        ClientSession session = this.games.findSession();

        this.playback.setPlaying(false);

        if (session != null) {
            session.stepFrame();
        }
    }

    /**
     * Requests a seek of the replay.
     *
     * @param frame the game frame to seek to
     * @return the requested frame after clamping it to the replay
     */
    @Override
    public long seek(long frame) {
        long target = Math.clamp(frame, 0, this.games.requireSession().getReplay().getHeader().getFrames());

        this.playback.requestSeek(target);

        return target;
    }

    /**
     * Shows a failure in the panel until {@link #clearError}.
     *
     * @param message the failure
     */
    void showError(@NotNull String message) {
        this.errorMessage = message;
    }

    /**
     * Removes the failure of {@link #showError}.
     */
    void clearError() {
        this.errorMessage = null;
    }

    /**
     * Seeks to the clicked position of the replay progress, which the debug view shows across the top of the window.
     *
     * @return {@code true} if the pointer was on the progress strip, {@code false} otherwise
     */
    boolean seekOnTimeline() {
        if (!this.shown || !this.isReplay() || this.pointer.getY() > TIMELINE_CLICK_HEIGHT) {
            return false;
        }

        int width = this.viewport.getWindowWidth() - TIMELINE_HORIZONTAL_INSETS;
        double fraction = Math.clamp((this.pointer.getX() - TIMELINE_HORIZONTAL_INSET) / width, 0, 1);

        this.playback.requestSeek(Math.round(fraction * this.games.requireSession().getReplay().getHeader().getFrames()));

        return true;
    }

    /**
     * Draws the enabled layers of the debug overlay over the map of the loaded game while the debug view is shown.
     *
     * @param renderer the interface renderer
     * @param camera   the camera of the game
     */
    void drawOverlay(@NotNull InterfaceRenderer renderer, @NotNull ClientCamera camera) {
        if (!this.shown) {
            return;
        }

        this.overlay.draw(this.games.requireSession().getView(), renderer, new DebugOverlay.View() {
            /**
             * @return the screen pixels per map pixel
             */
            @Override
            public float getZoom() {
                return camera.getZoom();
            }

            /**
             * Converts a horizontal map position to a screen column.
             *
             * @param mapX the horizontal map position
             * @return the screen column
             */
            @Override
            public float toScreenX(float mapX) {
                return camera.worldToScreenX(mapX);
            }

            /**
             * Converts a vertical map position to a screen row.
             *
             * @param mapY the vertical map position
             * @return the screen row
             */
            @Override
            public float toScreenY(float mapY) {
                return camera.worldToScreenY(mapY);
            }
        }, this.viewport.getWindowWidth(), this.viewport.getWindowHeight(), this.visionPlayer);
    }

    /**
     * Draws why a replay's units could not be constructed, over the view.
     *
     * @param renderer the world renderer
     */
    void drawInitializationFailure(@NotNull WorldRenderer renderer) {
        ClientSession session = this.games.requireSession();

        if (!session.isPlaybackRequested() || session.getView().getUnitSystem().getUnitPool() != null) {
            return;
        }

        int width = this.viewport.getWindowWidth();

        renderer.fillRectangle(INITIALIZATION_PANEL_INSET, INITIALIZATION_PANEL_INSET,
                               Math.max(1, width - INITIALIZATION_PANEL_HORIZONTAL_INSETS), INITIALIZATION_PANEL_HEIGHT,
                               INITIALIZATION_PANEL_COLOR);
        this.texts.queue("REPLAY INITIALIZATION FAILED",
                         INITIALIZATION_TEXT_LEFT, INITIALIZATION_TITLE_TOP,
                         INITIALIZATION_TITLE_SCALE, WARNING_COLOR);

        String statusText = session.getStatus();
        int availableTextWidth = width - INITIALIZATION_TEXT_HORIZONTAL_INSETS;
        int lineLength = Math.max(1, availableTextWidth / INITIALIZATION_CHARACTER_WIDTH);
        int characterLimit = lineLength * INITIALIZATION_STATUS_LINE_LIMIT;
        StringBuilder visibleStatusText = new StringBuilder(Math.min(statusText.length(), characterLimit));

        for (int characterIndex = 0; characterIndex < statusText.length() && visibleStatusText.length() < characterLimit; characterIndex++) {
            char character = statusText.charAt(characterIndex);

            if (character == '\n' || character == '\r' || character == '\t') {
                visibleStatusText.append(' ');
            } else if (character >= PRINTABLE_CHARACTER_MINIMUM && character != DELETE_CHARACTER) {
                // The renderer draws non-ASCII characters from the installed multilingual font.
                visibleStatusText.append(character);
            }
        }

        String remainingStatusText = visibleStatusText.toString();

        for (int lineIndex = 0; !remainingStatusText.isEmpty() && lineIndex < INITIALIZATION_STATUS_LINE_LIMIT; lineIndex++) {
            int splitPosition = Math.min(lineLength, remainingStatusText.length());

            if (splitPosition < remainingStatusText.length()) {
                int separatorPosition = remainingStatusText.lastIndexOf(' ', splitPosition);

                if (separatorPosition > lineLength / CENTER_DIVISOR) {
                    splitPosition = separatorPosition;
                }
            }

            this.texts.queue(remainingStatusText.substring(0, splitPosition),
                             INITIALIZATION_TEXT_LEFT, INITIALIZATION_BODY_TOP + lineIndex * INITIALIZATION_BODY_LINE_HEIGHT,
                             INITIALIZATION_BODY_SCALE, TEXT_COLOR);

            remainingStatusText = remainingStatusText.substring(splitPosition).stripLeading();
        }
    }

    /**
     * Draws a frame around the inspected map placement.
     *
     * @param renderer the world renderer
     * @param camera   the camera of the game
     */
    void drawPlacementOutline(@NotNull WorldRenderer renderer, @NotNull ClientCamera camera) {
        ChkUnit placement = this.games.requireSession().getPlacementSelection().findPlacement();

        if (placement == null) {
            return;
        }

        float horizontal = camera.worldToScreenX(placement.getX());
        float vertical = camera.worldToScreenY(placement.getY());
        float radius = Math.max(INSPECTION_MINIMUM_RADIUS, INSPECTION_WORLD_RADIUS * camera.getZoom());
        float size = radius * DIAMETER_PER_RADIUS;

        renderer.fillRectangle(horizontal - radius, vertical - radius, size, INSPECTION_OUTLINE_THICKNESS, ACCENT_COLOR);
        renderer.fillRectangle(horizontal - radius, vertical + radius - INSPECTION_OUTLINE_THICKNESS, size, INSPECTION_OUTLINE_THICKNESS,
                               ACCENT_COLOR);
        renderer.fillRectangle(horizontal - radius, vertical - radius, INSPECTION_OUTLINE_THICKNESS, size, ACCENT_COLOR);
        renderer.fillRectangle(horizontal + radius - INSPECTION_OUTLINE_THICKNESS, vertical - radius, INSPECTION_OUTLINE_THICKNESS, size,
                               ACCENT_COLOR);
    }

    /**
     * Draws how to open a replay, over the empty view of a client without a game.
     */
    void drawOpeningHint() {
        this.texts.queue("Drop a .rep file here, or press Enter and type /replay open.",
                         NO_REPLAY_TEXT_LEFT, NO_REPLAY_TEXT_TOP, NO_REPLAY_TEXT_SCALE, TEXT_COLOR);
    }

    /**
     * Draws a loading bar in the middle of the view.
     *
     * @param renderer the world renderer
     * @param caption  the text above the bar
     * @param progress the progress {@code 0..1}
     */
    void drawLoadingBar(@NotNull WorldRenderer renderer, @NotNull String caption, float progress) {
        int width = this.viewport.getWindowWidth();
        float barWidth = Math.min(LOADING_BAR_MAXIMUM_WIDTH, width - LOADING_BAR_HORIZONTAL_INSETS);
        float left = (width - barWidth) / CENTER_DIVISOR;
        float top = this.viewport.getWindowHeight() / (float) CENTER_DIVISOR;

        this.texts.queue(caption, left, top - LOADING_CAPTION_GAP, LOADING_CAPTION_SCALE, TEXT_COLOR);
        renderer.fillRectangle(left, top, barWidth, LOADING_BAR_HEIGHT, LOADING_BAR_COLOR);
        renderer.fillRectangle(left, top, barWidth * Math.min(1, progress), LOADING_BAR_HEIGHT, ACCENT_COLOR);
    }

    /**
     * Draws the replay progress and prepares the sections of the panel ({@link DebugPanel}) that {@link #drawPanel} draws over the console, while
     * the debug view is shown and in a client without a playing game.
     *
     * @param renderer       the world renderer
     * @param profile        the frame times of the client
     * @param loadingMessage the loading message, or {@code null} outside a load
     */
    void drawHud(@NotNull WorldRenderer renderer, @NotNull ClientProfile profile, @Nullable String loadingMessage) {
        ClientSession session = this.games.findSession();
        boolean playing = session != null && session.isPlaybackRequested();

        if (!this.shown && playing) {
            return;
        }

        List<DebugPanel.Section> sections = new ArrayList<>();
        DebugPanel.Section performance = this.createPerformanceSection(profile);

        sections.add(performance);

        if (session == null) {
            DebugPanel.Section game = new DebugPanel.Section(DebugPanel.Page.GAME, "Game state");

            game.add("Status", loadingMessage != null ? loadingMessage : "No replay loaded. Type /replay open or drop a file.",
                     DebugPanel.WARNING_COLOR);
            sections.add(game);
        } else {
            this.addGameSections(sections, session);
        }

        if (this.errorMessage != null) {
            performance.add("Error", this.errorMessage, DebugPanel.ERROR_COLOR);
        }

        if (this.warnings.findWarning() != null) {
            performance.add("Warning", this.warnings.findWarning(), DebugPanel.WARNING_COLOR);
        }

        this.sections = sections;

        if (playing) {
            this.drawTimeline(renderer, session);
        }
    }

    /**
     * Draws the queued plain texts.
     *
     * @param renderer the interface renderer, or {@code null} to draw nothing
     */
    void drawTexts(@Nullable InterfaceRenderer renderer) {
        this.texts.draw(renderer, this.viewport.getWindowWidth(), this.viewport.getWindowHeight());
    }

    /**
     * Draws the status line and the panel that {@link #drawHud} prepared over the console layer, left in the game screen and above the console.
     */
    void drawPanel() {
        InterfaceRenderer renderer = this.contexts.findInterfaceRenderer();
        List<DebugPanel.Section> sections = this.sections;

        this.sections = null;

        if (renderer == null) {
            return;
        }

        if (this.statusMessage != null) {
            this.drawStatus(renderer, this.statusMessage);
        }

        if (sections == null) {
            return;
        }

        ConsoleLayout layout = this.games.isConsoleShown() ? this.games.requireConsoleView().getLayout() : null;
        float bottom = layout != null ? layout.toScreenY(layout.getConsoleTop()) - PANEL_CONSOLE_GAP
                                      : this.viewport.getWindowHeight() - PANEL_WINDOW_GAP;

        renderer.begin(this.viewport.getWindowWidth(), this.viewport.getWindowHeight());
        this.panel.draw(renderer,
                        sections,
                        "Enter /help lists the commands \u00b7 /help debug explains this view \u00b7 F5 graphics",
                        this.viewport.getGameLeft() + PANEL_LEFT_INSET, PANEL_TOP,
                        bottom);
        renderer.end();
    }

    /**
     * Shows the debug view with the overlay layers and the lighting view of the launch options.
     *
     * @param layers the names of the layers, separated by commas
     */
    private void showLayers(@NotNull String layers) {
        for (DebugOverlay.Layer layer : DebugOverlay.Layer.values()) {
            this.overlay.setEnabled(layer, false);
        }

        this.shown = true;

        for (String layer : layers.split(",")) {
            String name = layer.trim().toLowerCase(Locale.ROOT);

            if (name.startsWith(LIGHTING_LAYER)) {
                LightingView view = LightingView.find(name.contains("=") ? name.substring(name.indexOf('=') + 1) : LightingView.LIGHTS.getName());

                this.worldSkin.setLightingDebugView(view == null ? -1 : view.getRendererIndex());
            } else if (!name.isEmpty() && !name.equals(PANEL_LAYER)) {
                this.overlay.setEnabled(DebugOverlay.Layer.valueOf(name.toUpperCase(Locale.ROOT)), true);
            }
        }
    }

    /**
     * Describes the frame rate, the frame times and the graphics.
     *
     * @param profile the frame times of the client
     * @return the section of the panel
     */
    private DebugPanel.@NotNull Section createPerformanceSection(@NotNull ClientProfile profile) {
        DebugPanel.Section performance = new DebugPanel.Section(DebugPanel.Page.PERFORMANCE, "Performance");
        float framesPerSecond = this.statusOverlay.getFramesPerSecond();

        performance.add("FPS", String.format(Locale.ROOT, "%.0f", framesPerSecond),
                        framesPerSecond >= GOOD_FRAME_RATE_THRESHOLD ? DebugPanel.GOOD_COLOR
                                                                     : framesPerSecond >= WARNING_FRAME_RATE_THRESHOLD ? DebugPanel.WARNING_COLOR
                                                                                                                       : DebugPanel.ERROR_COLOR);

        ProfileReport report = profile.getProfile().findLastReport();

        performance.add("Frame", String.format(Locale.ROOT, "%.1f ms", profile.getRecentFrameMilliseconds()));
        performance.add("Sections", profile.describeRecentSections());

        if (report != null) {
            List<String> lines = report.formatLines();

            for (int index = 0; index < lines.size(); index++) {
                performance.add(index == 0 ? "Last report" : "", lines.get(index), DebugPanel.MUTED_COLOR);
            }
        }

        HdRenderAssets.Quality quality = this.worldSkin.getQuality();
        String rendererName = quality == null ? "SD" : quality.name() + (this.options.isHdLighting() ? " lit" : " forward");
        int lightingView = Math.max(this.worldSkin.getLightingDebugView(), 0);

        performance.add("Renderer", rendererName + " (F5 next)");
        performance.add("Lighting", (quality == null ? "SD (none)" : this.options.isHdLighting() ? "on" : "off") + ", view " +
                                    HdSceneRenderer.LIGHTING_DEBUG_VIEWS[lightingView] + " (/debug lighting next)");

        int frameRateLimit = this.options.getEffectiveFrameRateLimit();

        performance.add("Pacing",
                        "vsync " + (this.options.isHidden() ? "off (hidden)" : this.options.getVsync().name().toLowerCase(Locale.ROOT)) +
                        ", limit " + (frameRateLimit == 0 ? "none" : frameRateLimit + " fps"),
                        DebugPanel.MUTED_COLOR);

        HdSceneRenderer hdScene = this.worldSkin.getHdScene();

        if (hdScene != null) {
            performance.add("HD textures", (hdScene.getTextureBytes() >> HdImageSet.MEBIBYTE_SHIFT) + " MB", DebugPanel.MUTED_COLOR);
        }

        return performance;
    }

    /**
     * Describes the loaded game: its map and camera, the selection and its orders, and the state of the game or of the inspected map. The
     * Selection and Orders sections show the console's active unit, the unit whose status panel and command card the console shows.
     *
     * @param sections the sections to append to
     * @param session  the session of the game
     */
    private void addGameSections(@NotNull List<DebugPanel.Section> sections, @NotNull ClientSession session) {
        sections.add(createCameraSection(session));

        this.addSelectionSections(sections);

        sections.add(this.createStateSection(session));
    }

    /**
     * Describes the selection of the console's active unit and the orders of that unit.
     *
     * @param sections the sections to append to
     */
    private void addSelectionSections(@NotNull List<DebugPanel.Section> sections) {
        ConsoleModel model = this.games.findConsoleModel();
        DebugPanel.Section selection = new DebugPanel.Section(DebugPanel.Page.SELECTION, "Selection");
        DebugPanel.Section orders = new DebugPanel.Section(DebugPanel.Page.ORDERS, "Orders / paths");
        InterfaceSelection consoleSelection = model != null ? model.getSelection() : null;
        int selected = consoleSelection != null ? consoleSelection.getCount() : 0;
        Unit unit = consoleSelection != null ? consoleSelection.getActiveUnit() : null;

        selection.add("Selected", selected + (selected == 1 ? " unit" : " units"));
        orders.add("Layers", this.overlay.getEnabledLayers().toString().toLowerCase(Locale.ROOT), DebugPanel.MUTED_COLOR);

        if (unit != null) {
            DebugUnitRowUtils.addSelectionRows(selection, unit);
            DebugUnitRowUtils.addOrderRows(orders, unit);
        }

        sections.add(selection);
        sections.add(orders);
    }

    /**
     * Describes the state of the game and the next command of a replay, or the inspected map placement.
     *
     * @param session the session of the game
     * @return the section of the panel
     */
    private DebugPanel.@NotNull Section createStateSection(@NotNull ClientSession session) {
        ScrGameView state = session.getView();
        ReplayHeader header = session.getReplay().getHeader();
        DebugPanel.Section game = new DebugPanel.Section(DebugPanel.Page.GAME, "Game state");
        long completed = Math.max(0, session.getLastCompletedFrame());

        game.add("Frame", session.getLastCompletedFrame() + " / " + header.getFrames() + "  " +
                          TimerTextUtils.formatGameTime((int) completed) + " / " + TimerTextUtils.formatGameTime((int) header.getFrames()));
        game.add("RNG", Integer.toUnsignedString(state.getRandomState()) + "  calls " + state.getRandomCallCount());
        game.add("Seed", Long.toUnsignedString(header.getRandomSeed()));

        String objectCount = session.isPlaybackRequested()
                             ? state.getUnitSystem().getUnitPool() == null
                               ? "units not constructed"
                               : "units " + state.getUnitSystem().getUnitPool().getAllocatedCount()
                             : "placements " + session.getPlacements().size();

        game.add("Speed",
                 (session.hasFrameTiming()
                  ? getReplaySpeedLabel(session) + " (" + session.getFrameDuration() + " ms)  "
                  : "  ") +
                 objectCount);
        game.add("Status", session.isPlaybackRequested() ? this.getPlaybackLine(session) : session.getStatus(),
                 DebugPanel.WARNING_COLOR);

        if (session.isPlaybackRequested() && session.getFailureBoundary() != null) {
            game.add("", "Stopped in " + session.getRuntimePhase() + " at state frame " + session.getView().getCurrentFrame() + ".",
                     DebugPanel.WARNING_COLOR);
        }

        List<String> lines = new ArrayList<>();
        List<Integer> colors = new ArrayList<>();

        if (session.isPlaybackRequested()) {
            collectCommandLines(session, lines, colors);
        } else if (this.inspection.getPreview() != null) {
            this.collectImageLines(lines, colors);
        } else {
            this.collectPlacementLines(session, lines, colors);
        }

        for (int index = 0; index < lines.size(); index++) {
            game.add(index == 0 ? "Next" : "", lines.get(index), colors.get(index));
        }

        return game;
    }

    /**
     * Describes the progress of a replay, or why it stopped.
     *
     * @param session the session of the replay
     * @return the description
     */
    private @NotNull String getPlaybackLine(@NotNull ClientSession session) {
        long completed = session.getLastCompletedFrame();
        long total = session.getReplay().getHeader().getFrames();
        String boundary = session.getFailureBoundary();

        if (boundary != null) {
            return "Failed after frame " + completed + " of " + total + "; boundary " + boundary;
        }

        if (session.isFinished()) {
            return "Finished at frame " + completed + " of " + total + ".";
        }

        if (completed < 0) {
            return "Replay starting.";
        }

        return (this.playback.isPlaying() ? "Playing" : "Paused") + " at frame " + completed + " of " + total +
               ", speed " + getReplaySpeedLabel(session) + ".";
    }

    /**
     * Describes the selected map placement in the map inspection.
     *
     * @param session the session of the game
     * @param lines   the lines to append to
     * @param colors  the line colours to append to
     */
    private void collectPlacementLines(@NotNull ClientSession session, @NotNull List<String> lines, @NotNull List<Integer> colors) {
        ChkUnit selectedUnit = session.getPlacementSelection().findPlacement();

        if (selectedUnit == null) {
            addHudLine(lines, colors, "Click a unit on the map to inspect its map input values.", MUTED_COLOR);

            return;
        }

        ScrGameView state = session.getView();

        addHudLine(lines, colors, "Placement type " + selectedUnit.getUnitId() + " serial " + selectedUnit.getSerial() + " owner " +
                                  selectedUnit.getOwner() + " at " + selectedUnit.getX() + "," + selectedUnit.getY(), TEXT_COLOR);
        addHudLine(lines, colors, String.format(Locale.ROOT, "Input health %d%% shields %d%% resources %d", selectedUnit.getHitPointsPercent(),
                                                selectedUnit.getShieldPointsPercent(), selectedUnit.getResourceAmount()), TEXT_COLOR);

        addHudLine(lines, colors,
                   "GRP frame " + this.inspection.getFrame() + " / " + this.inspection.getFrameCount() +
                   (this.inspection.isFlipped() ? " mirrored" : "") + "  [ ] frame  M mirror  I image script",
                   ACCENT_COLOR);

        GameMap map = state.getMap();
        int tileHorizontal = selectedUnit.getX() / TerrainTileset.TILE_SIZE;
        int tileVertical = selectedUnit.getY() / TerrainTileset.TILE_SIZE;

        if (map.hasTileFlags() && tileHorizontal >= 0 && tileHorizontal < map.getWidth() && tileVertical >= 0 && tileVertical < map.getHeight()) {
            addHudLine(lines, colors,
                       String.format(Locale.ROOT, "Initial terrain 0x%08X", map.getTileFlags(tileHorizontal, tileVertical)), MUTED_COLOR);
        }
    }

    /**
     * Describes the manual iscript preview.
     *
     * @param lines  the lines to append to
     * @param colors the line colours to append to
     */
    private void collectImageLines(@NotNull List<String> lines, @NotNull List<Integer> colors) {
        ImageScriptPreview preview = this.inspection.getPreview();

        if (preview == null) {
            return;
        }

        SpriteImage image = preview.getImage();

        addHudLine(lines, colors, "Image " + image.getImageTypeId() + " script " + preview.getScriptId() + " animation " +
                                  image.getAnimationType() + " request " + this.inspection.getRequestedAnimation(), ACCENT_COLOR);
        addHudLine(lines, colors, "Frame " + image.getDrawnFrameIndex() + " wait " + image.getWait() + " offset " + image.getProgramCounter() +
                                  " calls " + preview.getInvocationCount(), TEXT_COLOR);
        addHudLine(lines, colors, "I restart  T invoke  J/K choose  Enter request  Backspace GRP view", MUTED_COLOR);

        String status = preview.getStopReason();

        if (status != null) {
            addHudLine(lines, colors, status, WARNING_COLOR);
        } else if (preview.isEnded()) {
            addHudLine(lines, colors, "Image ended. World state unchanged.", WARNING_COLOR);
        }
    }

    /**
     * Draws the replay progress across the top of the view; a click there seeks ({@link #seekOnTimeline()}).
     *
     * @param renderer the world renderer
     * @param session  the session of the replay
     */
    private void drawTimeline(@NotNull WorldRenderer renderer, @NotNull ClientSession session) {
        float width = this.viewport.getWindowWidth() - TIMELINE_HORIZONTAL_INSETS;
        long total = Math.max(1, session.getReplay().getHeader().getFrames());
        long completed = Math.max(0, session.getLastCompletedFrame());

        renderer.fillRectangle(TIMELINE_HORIZONTAL_INSET, TIMELINE_STRIP_TOP, width, TIMELINE_STRIP_HEIGHT,
                               TIMELINE_BACKGROUND_COLOR);
        renderer.fillRectangle(TIMELINE_HORIZONTAL_INSET, TIMELINE_STRIP_TOP,
                               width * Math.min(1f, completed / (float) total), TIMELINE_STRIP_HEIGHT,
                               TIMELINE_PROGRESS_COLOR);

        long seekTarget = this.playback.getSeekTarget();

        if (seekTarget >= 0) {
            renderer.fillRectangle(
                    TIMELINE_HORIZONTAL_INSET + width * Math.min(1f, seekTarget / (float) total) - TIMELINE_MARKER_HORIZONTAL_INSET,
                    TIMELINE_MARKER_TOP,
                    TIMELINE_MARKER_WIDTH, TIMELINE_MARKER_HEIGHT,
                    TIMELINE_MARKER_COLOR
            );
        }
    }

    /**
     * Draws the status line at the top of the game screen until its time is over.
     *
     * @param renderer the interface renderer
     * @param message  the message
     */
    private void drawStatus(@NotNull InterfaceRenderer renderer, @NotNull String message) {
        if (System.nanoTime() - this.statusDeadline > 0) {
            this.statusMessage = null;

            return;
        }

        float width = renderer.measureText(message, STATUS_TEXT_HEIGHT) + STATUS_HORIZONTAL_PADDING;
        float left = (this.viewport.getGameLeft() + this.viewport.getGameRight() - width) / CENTER_DIVISOR;

        renderer.begin(this.viewport.getWindowWidth(), this.viewport.getWindowHeight());
        renderer.fillRectangle(left, STATUS_PANEL_TOP, width, STATUS_PANEL_HEIGHT, STATUS_PANEL_COLOR);
        renderer.drawText(message, left + STATUS_TEXT_HORIZONTAL_INSET, STATUS_TEXT_TOP, STATUS_TEXT_HEIGHT, STATUS_TEXT_COLOR);
        renderer.end();
    }
}
