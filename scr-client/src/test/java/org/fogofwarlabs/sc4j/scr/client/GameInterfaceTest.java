package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.scr.client.world.ClientCamera;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.game.test.GameTestResources;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.Map;

/**
 * Verifies the camera actions of the interface of a loaded game.
 */
@RequiresInstallation
final class GameInterfaceTest {
    private static final int SLOT = 1;
    private static final float ZOOM_FACTOR = 2f;
    /**
     * A distance in pixels beyond the size of every map.
     */
    private static final float MAP_EXTENT = 10_000f;
    private static final float TOLERANCE = 0.01f;

    @Test
    void the_camera_returns_to_a_stored_view_and_to_the_plain_zoom(@TempDir @NotNull Path directory) throws Exception {
        Path replay = GameTestResources.getPath(GameTestResources.REPLAY_ZVZ_COMPUTER_SHORT);

        try (ClientSceneScenario scenario = ClientSceneScenario.openControlledReplay(directory, Map.of("renderer", "sd"), replay)) {
            scenario.runToHeldGame();

            ScrClient client = scenario.getScrClient();
            GameInterface shown = client.games.requireInterface();
            ClientCamera camera = client.games.requireSession().getCamera();

            shown.resetZoom();

            Assertions.assertEquals(1f, camera.getZoom(), TOLERANCE);

            // The top left corner of the map.
            camera.pan(-MAP_EXTENT, -MAP_EXTENT);
            shown.storeView(SLOT);

            float storedX = camera.getX();
            float storedY = camera.getY();

            camera.pan(MAP_EXTENT, MAP_EXTENT);

            Assertions.assertNotEquals(storedX, camera.getX(), TOLERANCE);

            shown.recallView(SLOT);

            Assertions.assertEquals(storedX, camera.getX(), TOLERANCE);
            Assertions.assertEquals(storedY, camera.getY(), TOLERANCE);

            camera.zoomAt(ZOOM_FACTOR, 0, 0);

            Assertions.assertEquals(ZOOM_FACTOR, camera.getZoom(), TOLERANCE);

            shown.resetZoom();

            Assertions.assertEquals(1f, camera.getZoom(), TOLERANCE);
        }
    }
}
