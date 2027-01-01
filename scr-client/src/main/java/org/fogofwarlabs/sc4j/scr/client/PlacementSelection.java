package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.scr.client.world.ClientCamera;
import org.fogofwarlabs.sc4j.scr.data.format.chk.ChkUnit;
import org.fogofwarlabs.sc4j.scr.data.type.ScrUnitTypeView;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Keeps the map placement of a session that the developer inspects: a record of the map file, not a unit of the game.
 */
final class PlacementSelection {
    /**
     * The inspection pointer padding in screen pixels.
     */
    private static final float INSPECTION_PADDING_PIXELS = 4.0f;

    private final @NotNull ClientSession session;

    private @Nullable ChkUnit placement;

    /**
     * Creates a {@link PlacementSelection} instance without a selected placement.
     *
     * @param session the session whose placements are selected
     */
    PlacementSelection(@NotNull ClientSession session) {
        this.session = session;

        this.placement = null;
    }

    /**
     * @return the selected placement, or {@code null} if none is selected
     */
    @Nullable ChkUnit findPlacement() {
        return this.placement;
    }


    /**
     * Selects the nearest placement center whose DAT bounds cover the pointer; a closed or played session selects none.
     * <p>
     * Bounds receive four screen pixels of inspection padding. This is a client selection policy, not the native selection,
     * visibility or ownership rules.
     *
     * @param horizontal the pointer position from the left viewport edge in screen pixels
     * @param vertical   the pointer position from the top viewport edge in screen pixels
     * @return the selected placement, or {@code null} if the viewport position does not hit a unit
     * @throws NullPointerException if the world was built without game data
     */
    @Nullable ChkUnit selectAtScreen(float horizontal, float vertical) {
        ClientCamera camera = this.session.getCamera();

        this.placement = null;

        if (this.session.isClosed() || this.session.isPlaybackRequested() || !Float.isFinite(horizontal) || !Float.isFinite(vertical) ||
            horizontal < 0 || vertical < 0 || horizontal >= camera.getViewportWidth() || vertical >= camera.getViewportHeight()) {
            return null;
        }

        int worldHorizontal = camera.getMapPixelX(horizontal);
        int worldVertical = camera.getMapPixelY(vertical);
        float padding = INSPECTION_PADDING_PIXELS / camera.getZoom();
        float closestDistance = Float.POSITIVE_INFINITY;
        ScrUnitTypeView units = this.session.getView().requireGameData().getUnitTypes();
        List<ChkUnit> currentUnits = this.session.getPlacements();

        for (int unitIndex = currentUnits.size() - 1; unitIndex >= 0; unitIndex--) {
            ChkUnit unit = currentUnits.get(unitIndex);
            int unitType = unit.getUnitId();

            if (unitType >= units.getCount()) {
                continue;
            }

            float relativeHorizontal = worldHorizontal - unit.getX();
            float relativeVertical = worldVertical - unit.getY();

            if (relativeHorizontal < -units.getDimensionLeft(unitType) - padding ||
                relativeHorizontal > units.getDimensionRight(unitType) + padding ||
                relativeVertical < -units.getDimensionUp(unitType) - padding ||
                relativeVertical > units.getDimensionDown(unitType) + padding) {
                continue;
            }

            float distance = relativeHorizontal * relativeHorizontal + relativeVertical * relativeVertical;

            if (distance < closestDistance) {
                closestDistance = distance;
                this.placement  = unit;
            }
        }

        return this.placement;
    }

    /**
     * Selects an exact CHK UNIT record for local inspection.
     * <p>
     * This index is not a game unit handle and never issues a gameplay command.
     * Unlike pointer hit testing, this also distinguishes units at the same position.
     *
     * @param unitIndex the zero-based index in the map input list
     * @return the selected placement
     * @throws IllegalStateException     if the session is closed
     * @throws IndexOutOfBoundsException if the index is outside the current unit list
     */
    @NotNull ChkUnit select(int unitIndex) {
        if (this.session.isClosed()) {
            throw Exceptions.newIllegalStateException("The session is closed.");
        }

        this.placement = this.session.getPlacements().get(unitIndex);

        return this.placement;
    }

    /**
     * Clears the selection without changing simulation state.
     */
    void clear() {
        this.placement = null;
    }
}
