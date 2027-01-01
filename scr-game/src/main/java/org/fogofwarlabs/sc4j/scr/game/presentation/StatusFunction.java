package org.fogofwarlabs.sc4j.scr.game.presentation;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Names the functions that a row of the status panel table ({@link HostStatusTable}) can hold, each with its classic address. A check function
 * returns whether the panel of the selected unit must be drawn again. A draw function fills the panel with the view of the selected unit.
 */
public enum StatusFunction {
    /**
     * No function.
     */
    NONE(0),
    /**
     * Checks nothing, since the view of {@link #DRAW_NAME} does not change.
     */
    CHECK_NAME(0x424500),
    /**
     * Checks the values of {@link #DRAW_ITEM}.
     */
    CHECK_ITEM(0x424520),
    /**
     * Checks the values of {@link #DRAW_UNIT}.
     */
    CHECK_UNIT(0x424980),
    /**
     * Checks the values of {@link #DRAW_EGG}.
     */
    CHECK_EGG(0x424AC0),
    /**
     * Checks the values of {@link #DRAW_ARCHON}.
     */
    CHECK_ARCHON(0x424AF0),
    /**
     * Checks the values of {@link #DRAW_HANGAR}.
     */
    CHECK_HANGAR(0x424B50),
    /**
     * Checks the values of {@link #DRAW_TRANSPORT}.
     */
    CHECK_TRANSPORT(0x424F10),
    /**
     * Checks the values of {@link #DRAW_BUILDING}.
     */
    CHECK_BUILDING(0x425180),
    /**
     * Checks the values of {@link #DRAW_OVERLORD}.
     */
    CHECK_OVERLORD(0x425900),
    /**
     * Shows only the unit name.
     */
    DRAW_NAME(0x425EE0),
    /**
     * Shows the stat icons and the health of an item or a trap.
     */
    DRAW_ITEM(0x426EE0),
    /**
     * Shows the stat icons, the kills and the health of a unit.
     */
    DRAW_UNIT(0x426F50),
    /**
     * Shows the progress of a morphing egg or cocoon.
     */
    DRAW_EGG(0x427260),
    /**
     * Shows the progress of a merging Archon, or the unit view.
     */
    DRAW_ARCHON(0x4273E0),
    /**
     * Shows the production queue of a unit that builds its own units, or the unit view.
     */
    DRAW_HANGAR(0x4274A0),
    /**
     * Shows the construction, the production, the research or the values of a building.
     */
    DRAW_BUILDING(0x427890),
    /**
     * Shows the loaded units, or the unit or building view.
     */
    DRAW_TRANSPORT(0x427C90),
    /**
     * Shows the loaded units, or the supply.
     */
    DRAW_OVERLORD(0x427D30);

    private static final @NotNull StatusFunction @NotNull [] VALUES = values();

    /**
     * Finds the function at a classic address.
     *
     * @param classicAddress the classic address
     * @return the function, or {@code null} if no function has the address
     */
    public static @Nullable StatusFunction findByClassicAddress(int classicAddress) {
        for (StatusFunction function : VALUES) {
            if (function.classicAddress == classicAddress) {
                return function;
            }
        }

        return null;
    }


    private final int classicAddress;

    StatusFunction(int classicAddress) {
        this.classicAddress = classicAddress;
    }

    /**
     * @return the classic address of the function, {@code 0} for {@link #NONE}
     */
    public int getClassicAddress() {
        return this.classicAddress;
    }
}
