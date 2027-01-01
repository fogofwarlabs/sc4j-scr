package org.fogofwarlabs.sc4j.scr.client.ui.command;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.client.command.Selection;
import org.fogofwarlabs.sc4j.engine.simulation.StatePart;
import org.fogofwarlabs.sc4j.scr.client.world.ScrGameView;
import org.fogofwarlabs.sc4j.scr.data.type.ScrUnitTypeView;
import org.fogofwarlabs.sc4j.scr.game.order.UnitOrderEligibility;
import org.fogofwarlabs.sc4j.scr.game.order.UnitSelection;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.presentation.LocalSelection;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitQueries;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Holds the local selection array of the interface, its count and active unit; the console shows a copy of it ({@link PanelSelection}).
 * The replay viewer reads the recorded command selection; a local game reads the selection produced by its commands.
 * <p>
 * It is the engine {@link Selection} of the SC:R input. The selection is shared game state that selection commands change, so the engine
 * translator and other readers see it read-only. The slots keep their native holes; the engine view ({@link #getUnits()}) lists the units in
 * slot order without them. Every change of the slots or the shown player counts as a change ({@link #getChangeCount()}), and each call that counts
 * one calls the listeners once ({@link #addListener}), in the order they were added.
 */
public final class InterfaceSelection implements Selection, SelectedUnits, StatePart {
    /**
     * The number of selection slots.
     */
    public static final int CAPACITY = UnitSelection.MAXIMUM_SELECTED;

    private final @NotNull ScrUnitTypeView unitTypes;

    private final @Nullable Unit @NotNull [] units;
    private int count;
    private int player;
    private @Nullable Unit activeUnit;

    private int selectionCount;
    private int changeCount;

    private final @NotNull List<@NotNull Listener> listeners;

    /**
     * Creates an empty {@link InterfaceSelection} instance for player {@code 0}.
     *
     * @param unitTypes the unit types whose sublabel ranks the selected units
     */
    public InterfaceSelection(@NotNull ScrUnitTypeView unitTypes) {
        this.unitTypes = unitTypes;

        this.units      = new Unit[CAPACITY];
        this.count      = 0;
        this.player     = 0;
        this.activeUnit = null;

        this.selectionCount = 0;
        this.changeCount    = 0;

        this.listeners = new CopyOnWriteArrayList<>();
    }

    /**
     * @return the player whose selection is shown
     */
    @Override
    public int getPlayer() {
        return this.player;
    }

    /**
     * Sets the player whose selection is shown, which keeps its units. A change of the player counts as a change.
     *
     * @param player the player
     */
    public void setPlayer(int player) {
        if (this.player == player) {
            return;
        }

        this.player = player;
        this.changeCount++;

        this.notifyListeners();
    }

    /**
     * @return the number of selected units
     */
    @Override
    public int getCount() {
        return this.count;
    }

    /**
     * @return the number of selections made, which grows when the console is recomputed for a new selection
     * @implSpec Counts the selections made through {@link #select(int, Unit...)}.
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
        return this.units[Objects.checkIndex(slot, CAPACITY)];
    }

    /**
     * @return the active unit whose button set and status panel are shown, or {@code null} without a selection
     */
    @Override
    public @Nullable Unit getActiveUnit() {
        return this.activeUnit;
    }

    /**
     * @return the most units the selection holds, {@link #CAPACITY}
     */
    @Override
    public int getCapacity() {
        return CAPACITY;
    }

    /**
     * @return the selected units in selection order, a read-only list
     */
    @Override
    public @NotNull List<org.fogofwarlabs.sc4j.engine.entity.Unit> getUnits() {
        List<org.fogofwarlabs.sc4j.engine.entity.Unit> selected = new ArrayList<>(this.count);

        for (int slot = 0; slot < this.count; slot++) {
            Unit unit = this.units[slot];

            if (unit != null) {
                selected.add(unit);
            }
        }

        return Collections.unmodifiableList(selected);
    }

    /**
     * @return the number of selected units
     */
    @Override
    public int getSize() {
        int size = 0;

        for (int slot = 0; slot < this.count; slot++) {
            if (this.units[slot] != null) {
                size++;
            }
        }

        return size;
    }

    /**
     * @return {@code true} if no unit is selected, {@code false} otherwise
     */
    @Override
    public boolean isEmpty() {
        return this.count == 0;
    }

    /**
     * @return {@code true} if the selection holds {@link #getCapacity} units, {@code false} otherwise
     */
    @Override
    public boolean isFull() {
        return this.getSize() >= CAPACITY;
    }

    /**
     * Returns how often the selection changed. A change that left the units as they were may count as well.
     *
     * @return the number of changes since the selection was created
     */
    @Override
    public int getChangeCount() {
        return this.changeCount;
    }

    /**
     * Tells whether a unit is selected.
     *
     * @param unit the unit
     * @return {@code true} if the unit is selected, {@code false} otherwise
     */
    @Override
    public boolean contains(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit unit) {
        for (int slot = 0; slot < this.count; slot++) {
            if (this.units[slot] == unit) {
                return true;
            }
        }

        return false;
    }


    /**
     * Adds a listener of the selection's changes, called after the listeners added before it.
     *
     * @param listener the listener
     */
    @Override
    public void addListener(@NotNull Listener listener) {
        this.listeners.add(listener);
    }

    /**
     * Removes a listener of the selection's changes.
     *
     * @param listener the listener
     * @return {@code true} if the selection held the listener, {@code false} otherwise
     */
    @Override
    public boolean removeListener(@NotNull Listener listener) {
        return this.listeners.remove(listener);
    }


    /**
     * Sets one slot directly, as a raw write to the local selection array does: the other slots keep their units and holes are kept; the count
     * covers the slots up to the last unit, and the active unit is chosen again over all slots.
     *
     * @param player   the local player
     * @param position the slot from {@code 0} through {@code 11}
     * @param unit     the unit to store, or {@code null} for an empty slot
     */
    public void setSlot(int player, int position, @Nullable Unit unit) {
        this.player                                        = player;
        this.units[Objects.checkIndex(position, CAPACITY)] = unit;
        this.changeCount++;

        this.countSlots();
        this.activeUnit = this.findLeadingUnit();

        this.notifyListeners();
    }

    /**
     * Replaces all twelve slots with explicit units, as the start of the own local selection and the replay viewer's empty panel do.
     *
     * @param player the local player
     * @param units  up to twelve selected units
     * @throws IllegalArgumentException if more than twelve units are given
     */
    public void set(int player, @NotNull Unit @NotNull ... units) {
        if (units.length > CAPACITY) {
            throw Exceptions.newIllegalArgumentException("A selection holds at most twelve units.");
        }

        this.player = player;

        Arrays.fill(this.units, null);
        System.arraycopy(units, 0, this.units, 0, units.length);

        this.count = units.length;
        this.changeCount++;

        this.activeUnit = this.findLeadingUnit();

        this.notifyListeners();
    }

    /**
     * Sets the count to the slots up to the last unit, holes included.
     */
    private void countSlots() {
        this.count = 0;

        for (int slot = 0; slot < CAPACITY; slot++) {
            if (this.units[slot] != null) {
                this.count = slot + 1;
            }
        }
    }

    /**
     * Finds the unit that leads the selection as the units are now: in slot order, enabled units come before disabled ones and then strictly
     * higher unsigned ranks before lower ones. Equal ranks keep the earlier slot.
     *
     * @return the leading unit, or {@code null} without a selection
     */
    @Nullable Unit findLeadingUnit() {
        Unit active = null;

        for (int slot = 0; slot < CAPACITY; slot++) {
            Unit candidate = this.units[slot];

            if (candidate == null) {
                continue;
            }

            if (active == null) {
                active = candidate;

                continue;
            }

            boolean activeDisabled = UnitOrderEligibility.isDisabled(active);
            boolean candidateDisabled = UnitOrderEligibility.isDisabled(candidate);

            if (activeDisabled != candidateDisabled) {
                if (activeDisabled) {
                    active = candidate;
                }

                continue;
            }

            if (UnitQueries.getRank(this.unitTypes, candidate) > UnitQueries.getRank(this.unitTypes, active)) {
                active = candidate;
            }
        }

        return active;
    }

    /**
     * Reads the shared selection of a player from the game state. A change of the units or of the shown player counts as a change.
     *
     * @param view   the game view
     * @param player the player slot from {@code 0} through {@code 7}
     */
    public void update(@NotNull ScrGameView view, int player) {
        UnitSelection selection = view.getSelection();
        boolean readable = selection != null && player >= 0 && player < PlayerTable.PLAYABLE_PLAYER_SLOTS;
        boolean changed = this.player != player;

        this.player = player;
        this.count  = 0;

        for (int position = 0; position < CAPACITY; position++) {
            Unit unit = readable && this.count == position ? selection.getSelectedUnit(player, position) : null;

            if (unit != null) {
                this.count = position + 1;
            }

            changed |= this.units[position] != unit;

            this.units[position] = unit;
        }

        if (changed) {
            this.changeCount++;
        }

        this.activeUnit = this.findLeadingUnit();

        if (changed) {
            this.notifyListeners();
        }
    }

    /**
     * Selects explicit units as a local selection change does before its command is sent ({@link LocalSelection#replaceSlots}): the slots before
     * the first empty slot become empty and the units fill the first slots, while the slots after the first empty slot that the units do not reach
     * keep their units. Increments the selection count ({@link #getSelectionCount}) and the change count, even when the selected units did not
     * change.
     *
     * @param player the local player
     * @param units  up to twelve selected units
     * @throws IllegalArgumentException if more than twelve units are given
     */
    public void select(int player, @NotNull Unit @NotNull ... units) {
        if (units.length > CAPACITY) {
            throw Exceptions.newIllegalArgumentException("A selection holds at most twelve units.");
        }

        int[] slots = new int[CAPACITY];
        int[] selection = new int[units.length];

        for (int slot = 0; slot < CAPACITY; slot++) {
            Unit unit = this.units[slot];

            slots[slot] = unit == null ? LocalSelection.EMPTY_SLOT : unit.getIndex();
        }

        for (int slot = 0; slot < units.length; slot++) {
            selection[slot] = units[slot].getIndex();
        }

        LocalSelection.replaceSlots(slots, selection, units.length);

        this.player = player;

        for (int slot = 0; slot < CAPACITY; slot++) {
            if (slot < units.length) {
                this.units[slot] = units[slot];
            } else if (slots[slot] == LocalSelection.EMPTY_SLOT) {
                this.units[slot] = null;
            }
        }

        this.selectionCount++;
        this.changeCount++;

        this.countSlots();
        this.activeUnit = this.findLeadingUnit();

        this.notifyListeners();
    }

    /**
     * Saves the current values, between two ticks.
     * <p>
     * Saves the slots, the shown player, the active unit and the number of selections. The restore counts as a change.
     *
     * @return the saved values
     */
    @Override
    public StatePart.@NotNull SavedValues saveValues() {
        Unit[] savedUnits = this.units.clone();
        int savedCount = this.count;
        int savedPlayer = this.player;
        Unit savedActive = this.activeUnit;
        int savedSelections = this.selectionCount;

        return () -> {
            System.arraycopy(savedUnits, 0, this.units, 0, savedUnits.length);

            this.count      = savedCount;
            this.player     = savedPlayer;
            this.activeUnit = savedActive;

            this.selectionCount = savedSelections;
            this.changeCount++;

            this.notifyListeners();
        };
    }

    private void notifyListeners() {
        for (Listener listener : this.listeners) {
            listener.onSelectionChanged(this);
        }
    }
}
