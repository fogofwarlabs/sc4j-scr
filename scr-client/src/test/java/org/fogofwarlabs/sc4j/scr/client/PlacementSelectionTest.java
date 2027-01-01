package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.data.format.chk.ChkUnit;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;

/**
 * Verifies that a map placement is selected at the pointer and by its index without changing the game.
 */
@RequiresInstallation
final class PlacementSelectionTest {
    private static final int PAUSE_COMMAND_TYPE = 0x10;

    /**
     * The inspection viewport around the synthetic map unit, its center, and the zoom that keeps the unit at the center.
     */
    private static final int INSPECTION_VIEWPORT_SIZE = 256;
    private static final int INSPECTION_VIEWPORT_CENTER = 128;
    private static final float INSPECTION_ZOOM = 2.0f;

    @Test
    void selection_and_camera_do_not_change_simulation_state(@TempDir @NotNull Path directory) throws IOException {
        try (ClientSession session = SyntheticReplayScenario.load(directory, PAUSE_COMMAND_TYPE, 0)) {
            PlacementSelection selection = session.getPlacementSelection();
            long initialHash = session.getGame().getEngineGame().computeStateHash();

            session.getCamera().setViewportSize(INSPECTION_VIEWPORT_SIZE, INSPECTION_VIEWPORT_SIZE);
            session.getCamera().centerOn(SyntheticReplayScenario.UNIT_POSITION, SyntheticReplayScenario.UNIT_POSITION);

            ChkUnit selectedUnit = selection.selectAtScreen(INSPECTION_VIEWPORT_CENTER, INSPECTION_VIEWPORT_CENTER);

            Assertions.assertNotNull(selectedUnit);
            Assertions.assertEquals(SyntheticReplayScenario.UNIT_TYPE, selectedUnit.getUnitId());
            Assertions.assertSame(selectedUnit, selection.findPlacement());
            Assertions.assertNull(selection.selectAtScreen(INSPECTION_VIEWPORT_SIZE, INSPECTION_VIEWPORT_CENTER));
            Assertions.assertNull(selection.selectAtScreen(Float.NaN, INSPECTION_VIEWPORT_CENTER));

            session.getCamera().zoomAt(INSPECTION_ZOOM, INSPECTION_VIEWPORT_CENTER, INSPECTION_VIEWPORT_CENTER);

            Assertions.assertSame(selectedUnit, selection.selectAtScreen(INSPECTION_VIEWPORT_CENTER, INSPECTION_VIEWPORT_CENTER));

            selection.clear();

            Assertions.assertNull(selection.findPlacement());
            Assertions.assertEquals(initialHash, session.getGame().getEngineGame().computeStateHash());
        }
    }

    @Test
    void select_should_not_create_or_mutate_game_units(@TempDir @NotNull Path directory) throws IOException {
        try (ClientSession session = SyntheticReplayScenario.load(directory, PAUSE_COMMAND_TYPE, 0)) {
            PlacementSelection selection = session.getPlacementSelection();
            ChkUnit placement = session.getPlacements().getFirst();
            long initialHash = session.getGame().getEngineGame().computeStateHash();

            Assertions.assertSame(placement, selection.select(0));
            Assertions.assertSame(placement, selection.findPlacement());
            Assertions.assertThrows(IndexOutOfBoundsException.class, () -> selection.select(1));
            Assertions.assertSame(placement, selection.findPlacement());
            Assertions.assertEquals(initialHash, session.getGame().getEngineGame().computeStateHash());
            Assertions.assertFalse(session.stepFrame());
        }
    }
}
