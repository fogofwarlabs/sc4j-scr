package org.fogofwarlabs.sc4j.scr.client.ui.command;

import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.jetbrains.annotations.Nullable;

/**
 * Reads the units of a selection by slot, their count and the unit that leads them: the local selection ({@link InterfaceSelection}) or the copy
 * of it that the console shows ({@link PanelSelection}).
 */
public interface SelectedUnits {
    /**
     * @return the player whose selection is shown
     */
    int getPlayer();

    /**
     * @return the number of selected units
     */
    int getCount();

    /**
     * @return the number of selections made, which grows when the console is recomputed for a new selection
     */
    int getSelectionCount();

    /**
     * @param slot the slot from {@code 0} through {@code 11}
     * @return the selected unit in the slot, or {@code null}
     */
    @Nullable Unit getUnit(int slot);

    /**
     * @return the active unit whose button set and status panel are shown, or {@code null} without a selection
     */
    @Nullable Unit getActiveUnit();
}
