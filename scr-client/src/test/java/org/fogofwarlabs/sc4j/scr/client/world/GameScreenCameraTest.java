package org.fogofwarlabs.sc4j.scr.client.world;

import org.fogofwarlabs.sc4j.engine.client.camera.CameraScroll;
import org.fogofwarlabs.sc4j.engine.client.camera.ViewJumps;
import org.fogofwarlabs.sc4j.engine.client.camera.scripted.LinearScrollStepTable;
import org.fogofwarlabs.sc4j.engine.client.camera.scripted.SteppedScrollRate;
import org.fogofwarlabs.sc4j.engine.client.display.DisplayScale;
import org.fogofwarlabs.sc4j.engine.client.display.UiSurface;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.region.LocalView;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Tests the game screen's camera of the engine camera scrolls: whole map pixels of the game screen's top-left corner, the native 640 by 383
 * play view at the native scale, the range ending at the play view rows or the whole window's rows, moves that land on whole pixels and the
 * camera's own limits, a stepped engine scroll moving it, the range and jumps of a play view of the whole window height, and jumps that center in
 * the rows of trigger Center View in a window narrower than 4:3.
 */
final class GameScreenCameraTest {
    private static final int MAP_SIZE = 128 * 32;
    private static final int WINDOW_WIDTH = 1280;
    private static final int WINDOW_HEIGHT = 960;
    private static final int GAME_COLUMNS = 640;
    private static final int PLAY_ROWS = 383;
    private static final int WINDOW_ROWS = 480;
    private static final int TARGET_X = 1000;
    private static final int TARGET_Y = 500;
    private static final float ODD_CENTER = 1234.4f;
    private static final int STEP_UNIT = 8;
    /**
     * The step count of the test table, whose one speed row takes the step index times the unit.
     */
    private static final int STEP_COUNT = 7;
    /**
     * The first two steps of the test table: one unit, then two.
     */
    private static final int FIRST_TWO_STEPS = 3 * STEP_UNIT;
    private static final int EDGE_WIDTH = 2;
    private static final int INTERFACE_WIDTH = 640;
    private static final int INTERFACE_HEIGHT = 480;
    /**
     * The alignment of a centred jump, a point the jumps center, and the top rows they move to: the point less half the 383 play view rows
     * (191) and less half the 480 window rows (240), aligned down to the snap.
     */
    private static final int JUMP_SNAP = 8;
    private static final int JUMP_CENTER_Y = 1000;
    private static final int PLAY_VIEW_JUMP_Y = 808;
    private static final int FULL_HEIGHT_JUMP_Y = 760;
    /**
     * A window narrower than 4:3 at scale 2: 600 game rows, 120 of them above the interface, and the console's top at 120 + 383 rows.
     */
    private static final int NARROW_WINDOW_HEIGHT = 1200;
    private static final int NARROW_WINDOW_ROWS = 600;
    private static final int NARROW_CONSOLE_TOP = 503;

    private static @NotNull ClientCamera createCamera(@NotNull GameViewport viewport) {
        ClientCamera camera = new ClientCamera(MAP_SIZE, MAP_SIZE);

        viewport.setSurface(UiSurface.of(WINDOW_WIDTH, WINDOW_HEIGHT, DisplayScale.ONE));
        viewport.setInterface(false, true, false);
        camera.setViewport(viewport);
        camera.setNativeZoom();

        return camera;
    }

    @Test
    void game_screen_camera_moves_the_client_camera_in_whole_pixels_of_the_native_view() {
        GameViewport viewport = new GameViewport();
        ClientCamera client = createCamera(viewport);
        GameScreenCamera camera = GameScreenCamera.ofPlayView(client, viewport);
        GameScreenCamera centerView = GameScreenCamera.ofWholeView(client, viewport);

        Assertions.assertEquals(GAME_COLUMNS, camera.getViewWidth());
        Assertions.assertEquals(PLAY_ROWS, camera.getViewHeight());
        Assertions.assertEquals(MAP_SIZE - GAME_COLUMNS, camera.getMaximumX());
        Assertions.assertEquals(MAP_SIZE - PLAY_ROWS, camera.getMaximumY(), "the edge and key scroll end at the play view");
        Assertions.assertEquals(MAP_SIZE - WINDOW_ROWS, centerView.getMaximumY(), "a center view ends at the whole window");

        camera.moveTo(TARGET_X, TARGET_Y);

        Assertions.assertEquals(TARGET_X, camera.getX());
        Assertions.assertEquals(TARGET_Y, camera.getY());

        client.centerOn(ODD_CENTER, ODD_CENTER);

        Assertions.assertEquals(Math.rint(camera.getX()), camera.getX(), "a whole pixel");
        Assertions.assertEquals(Math.rint(camera.getY()), camera.getY());

        camera.moveTo(MAP_SIZE, MAP_SIZE);

        Assertions.assertEquals(camera.getMaximumX(), camera.getX(), "the client camera keeps its own limits");
        Assertions.assertEquals(camera.getMaximumY(), camera.getY());
    }

    @Test
    void full_height_play_view_gives_the_scroll_range_and_the_jumps_the_whole_window_rows() {
        GameViewport viewport = new GameViewport();
        ClientCamera client = createCamera(viewport);
        GameScreenCamera camera = GameScreenCamera.ofPlayView(client, viewport);
        ViewJumps jumps = new ViewJumps(camera, 0, JUMP_SNAP);

        jumps.centerOn(TARGET_X, JUMP_CENTER_Y);

        Assertions.assertEquals(PLAY_VIEW_JUMP_Y, camera.getY(), "the jump centers in the play view above the console");

        viewport.setInterface(false, true, true);
        client.applyViewport();
        jumps.centerOn(TARGET_X, JUMP_CENTER_Y);

        Assertions.assertEquals(WINDOW_ROWS, camera.getViewHeight());
        Assertions.assertEquals(FULL_HEIGHT_JUMP_Y, camera.getY(), "the jump centers in the whole window rows");
        Assertions.assertEquals(MAP_SIZE - WINDOW_ROWS, camera.getMaximumY(), "the edge and key scroll reach the window bottom");
        Assertions.assertEquals(MAP_SIZE - WINDOW_ROWS, client.getMaximumScreenY());

        camera.moveTo(MAP_SIZE, MAP_SIZE);

        Assertions.assertEquals(MAP_SIZE - WINDOW_ROWS, camera.getY());
        Assertions.assertEquals(MAP_SIZE, client.screenToWorldY(WINDOW_HEIGHT), "the map's bottom edge stops at the window's bottom edge");
    }

    @Test
    void jumps_center_in_the_rows_of_trigger_center_view_in_a_window_narrower_than_four_by_three() {
        GameViewport viewport = new GameViewport();
        ClientCamera client = new ClientCamera(MAP_SIZE, MAP_SIZE);

        viewport.setSurface(UiSurface.of(WINDOW_WIDTH, NARROW_WINDOW_HEIGHT, DisplayScale.ONE));
        viewport.setInterface(false, true, false);
        client.setViewport(viewport);
        client.setNativeZoom();

        GameScreenCamera camera = GameScreenCamera.ofPlayView(client, viewport);
        ViewJumps jumps = new ViewJumps(camera, 0, JUMP_SNAP);
        int centeringRows = LocalView.calculatePlayViewRows(NARROW_WINDOW_ROWS);

        jumps.centerOn(TARGET_X, JUMP_CENTER_Y);

        Assertions.assertEquals(centeringRows, camera.getViewHeight(), "the rows trigger Center View centers in");
        Assertions.assertEquals((JUMP_CENTER_Y - centeringRows / 2) & -JUMP_SNAP, camera.getY());
        Assertions.assertEquals(MAP_SIZE - NARROW_CONSOLE_TOP, camera.getMaximumY(), "the edge and key scroll still end at the console");
    }

    @Test
    void stepped_engine_scroll_moves_the_game_screen_camera() {
        GameViewport viewport = new GameViewport();
        ClientCamera client = createCamera(viewport);
        GameScreenCamera camera = GameScreenCamera.ofPlayView(client, viewport);
        CameraScroll scroll = new CameraScroll(EDGE_WIDTH, new SteppedScrollRate(new LinearScrollStepTable(1, STEP_COUNT, STEP_UNIT)));

        camera.moveTo(TARGET_X, TARGET_Y);
        scroll.update(camera, 1, -1, 0, 0, true, INTERFACE_WIDTH, INTERFACE_HEIGHT, 0);
        scroll.update(camera, 1, -1, 0, 0, true, INTERFACE_WIDTH, INTERFACE_HEIGHT, 0);

        Assertions.assertEquals(TARGET_X + FIRST_TWO_STEPS, camera.getX(), "steps 1 and 2");
        Assertions.assertEquals(TARGET_Y - FIRST_TWO_STEPS, camera.getY());
    }
}
