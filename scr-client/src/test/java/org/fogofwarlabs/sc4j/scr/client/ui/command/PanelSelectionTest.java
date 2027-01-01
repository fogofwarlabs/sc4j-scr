package org.fogofwarlabs.sc4j.scr.client.ui.command;

import org.fogofwarlabs.sc4j.scr.client.ClientReplayScenario;
import org.fogofwarlabs.sc4j.scr.client.ClientSession;
import org.fogofwarlabs.sc4j.scr.client.world.ScrGameView;
import org.fogofwarlabs.sc4j.scr.content.ScrUnitIds;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.test.GameTestResources;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.region.LocalInterfaceState;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;

/**
 * Verifies that the selection of the panels follows the local selection only while the selection refresh BYTE is nonzero.
 */
@RequiresInstallation
final class PanelSelectionTest {
    private static final int INTERACTION_FRAME = 6000;

    private static final int PLAYER = 0;
    private static final int SECOND_SLOT = 1;

    @Test
    void refresh_copies_the_local_selection_only_after_a_request() throws IOException {
        try (ClientSession session = ClientReplayScenario.start(GameTestResources.REPLAY_TVT_BAEKDUDAEGAN, INTERACTION_FRAME)) {
            Game game = session.getGame();
            List<Unit> workers = ClientReplayScenario.findCompletedUnits(game, PLAYER, ScrUnitIds.TERRAN_SCV);
            InterfaceSelection local = new InterfaceSelection(game.requireGameData().getUnitTypes());
            LocalInterfaceState localInterface = new LocalInterfaceState();
            PanelSelection panels = new PanelSelection(new ScrGameView(game), localInterface, local);

            local.set(PLAYER, workers.getFirst(), workers.get(1));
            panels.refresh();

            Assertions.assertEquals(0, panels.getCount());
            Assertions.assertNull(panels.getActiveUnit());

            localInterface.requestSelectionRefresh();
            panels.refresh();

            Assertions.assertEquals(2, panels.getCount());
            Assertions.assertSame(workers.getFirst(), panels.getActiveUnit());
            Assertions.assertSame(workers.get(1), panels.getUnit(SECOND_SLOT));

            local.setSlot(PLAYER, SECOND_SLOT, workers.get(2));
            panels.refresh();

            Assertions.assertSame(workers.get(1), panels.getUnit(SECOND_SLOT), "a write to the local selection alone is not shown");

            localInterface.requestSelectionRefresh();
            panels.refresh();

            Assertions.assertSame(workers.get(2), panels.getUnit(SECOND_SLOT));
        }
    }

    @Test
    void refresh_moves_a_single_unit_to_the_first_slot() throws IOException {
        try (ClientSession session = ClientReplayScenario.start(GameTestResources.REPLAY_TVT_BAEKDUDAEGAN, INTERACTION_FRAME)) {
            Game game = session.getGame();
            Unit worker = ClientReplayScenario.findCompletedUnits(game, PLAYER, ScrUnitIds.TERRAN_SCV).getFirst();
            InterfaceSelection local = new InterfaceSelection(game.requireGameData().getUnitTypes());
            LocalInterfaceState localInterface = new LocalInterfaceState();
            PanelSelection panels = new PanelSelection(new ScrGameView(game), localInterface, local);

            local.setSlot(PLAYER, SECOND_SLOT, worker);
            localInterface.requestSelectionRefresh();
            panels.refresh();

            Assertions.assertEquals(1, panels.getCount());
            Assertions.assertSame(worker, panels.getUnit(0));
            Assertions.assertNull(panels.getUnit(SECOND_SLOT));
        }
    }
}
