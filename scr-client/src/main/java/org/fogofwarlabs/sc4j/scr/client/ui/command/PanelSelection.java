package org.fogofwarlabs.sc4j.scr.client.ui.command;

import org.fogofwarlabs.sc4j.engine.simulation.StatePart;
import org.fogofwarlabs.sc4j.scr.client.world.ScrGameView;
import org.fogofwarlabs.sc4j.scr.game.presentation.LocalSelection;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.region.LocalInterfaceState;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitPool;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;

/**
 * Shows the units of the local selection to the status panel and the command card through the copy that the local interface state holds
 * ({@link LocalInterfaceState#getInterfaceSelectedPoolIndex}) with its unit count and its leading unit.
 * <p>
 * The copy follows the local selection only while the selection refresh BYTE is nonzero ({@link #refresh}). Until then it keeps its units, count
 * and leading unit; a direct write to a slot of the copy changes only the unit of that slot.
 */
public final class PanelSelection implements SelectedUnits, StatePart {
    private final @NotNull ScrGameView view;
    private final @NotNull LocalInterfaceState localInterface;
    private final @NotNull InterfaceSelection localSelection;

    private int selectionCount;

    /**
     * Creates a {@link PanelSelection} instance and an empty copy when the local interface state holds none.
     *
     * @param view           the game view
     * @param localInterface the local interface state of the viewed game, which holds the copy
     * @param localSelection the local selection the copy follows
     */
    public PanelSelection(@NotNull ScrGameView view, @NotNull LocalInterfaceState localInterface, @NotNull InterfaceSelection localSelection) {
        this.view           = view;
        this.localInterface = localInterface;
        this.localSelection = localSelection;

        this.selectionCount = 0;

        if (!localInterface.isInterfaceSelectionKnown()) {
            localInterface.setInterfaceSelection(new int[InterfaceSelection.CAPACITY], LocalSelection.EMPTY_SLOT);
        }
    }

    /**
     * @return the player whose selection is shown
     */
    @Override
    public int getPlayer() {
        return this.localSelection.getPlayer();
    }

    /**
     * @return the number of selected units
     */
    @Override
    public int getCount() {
        return this.localInterface.getInterfaceUnitCount();
    }

    /**
     * @return the number of selections made, which grows when the console is recomputed for a new selection
     * @implSpec Counts the copies of the local selection.
     */
    @Override
    public int getSelectionCount() {
        return this.selectionCount;
    }

    /**
     * @param slot the slot from {@code 0} through {@code 11}
     * @return the selected unit in the slot, or {@code null}
     */
    @Override
    public @Nullable Unit getUnit(int slot) {
        return this.findUnit(this.localInterface.getInterfaceSelectedPoolIndex(slot));
    }

    /**
     * @return the active unit whose button set and status panel are shown, or {@code null} without a selection
     */
    @Override
    public @Nullable Unit getActiveUnit() {
        return this.findUnit(this.localInterface.getInterfaceLeader());
    }

    private @Nullable Unit findUnit(int poolIndex) {
        UnitPool pool = this.view.getUnitSystem().getUnitPool();

        return poolIndex != LocalSelection.EMPTY_SLOT && pool != null && poolIndex <= pool.getCapacity() && pool.isAllocated(poolIndex)
               ? pool.getUnit(poolIndex)
               : null;
    }


    /**
     * Copies the local selection while the selection refresh BYTE is nonzero, which the copy clears; otherwise the copy stays as it is. The
     * leading unit is chosen again ({@link InterfaceSelection#findLeadingUnit}). A single unit moves to the first slot.
     */
    public void refresh() {
        if (this.localInterface.getSelectionRefresh() == 0) {
            return;
        }

        int[] slots = new int[InterfaceSelection.CAPACITY];
        int count = 0;

        for (int slot = 0; slot < slots.length; slot++) {
            Unit unit = this.localSelection.getUnit(slot);

            slots[slot] = unit == null ? LocalSelection.EMPTY_SLOT : unit.getIndex();

            if (unit != null) {
                count++;
            }
        }

        Unit leading = this.localSelection.findLeadingUnit();
        int leader = leading == null ? LocalSelection.EMPTY_SLOT : leading.getIndex();

        if (count == 1) {
            Arrays.fill(slots, LocalSelection.EMPTY_SLOT);

            slots[0] = leader;
        }

        this.localInterface.setInterfaceSelection(slots, leader);
        this.selectionCount++;
    }

    /**
     * Saves the current values, between two ticks.
     * <p>
     * Saves the number of the copies made. The copy is part of the local interface state.
     *
     * @return the saved values
     */
    @Override
    public StatePart.@NotNull SavedValues saveValues() {
        int savedSelections = this.selectionCount;

        return () -> this.selectionCount = savedSelections;
    }
}
