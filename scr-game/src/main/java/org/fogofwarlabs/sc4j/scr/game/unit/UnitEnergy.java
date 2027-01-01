package org.fogofwarlabs.sc4j.scr.game.unit;

import org.fogofwarlabs.sc4j.scr.content.ScrTechIds;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.state.GameCheats;
import org.fogofwarlabs.sc4j.scr.game.state.GameData;
import org.jetbrains.annotations.NotNull;

/**
 * Holds the energy cost of the technologies, and tests and spends unit energy, honoring {@link GameCheats#THE_GATHERING}.
 * <p>
 * The cheat bypasses the sufficiency comparison and energy subtraction.
 */
public final class UnitEnergy {
    /**
     * The mask of the WORD an energy cost is truncated to.
     */
    private static final int WORD_MASK = 0xFFFF;

    /**
     * Returns the energy cost of using a technology: its {@code techdata.dat} energy with eight fractional bits, truncated to a WORD.
     *
     * @param data       the game data
     * @param technology the {@code techdata.dat} index
     * @return the energy cost with eight fractional bits, {@code 0} from {@link ScrTechIds#NONE} on
     */
    public static int getTechnologyCost(@NotNull GameData data, int technology) {
        return technology >= ScrTechIds.NONE ? 0 : UnitQueries.toStoredPoints(data.getTechTypes().getEnergyCost(technology)) & WORD_MASK;
    }

    /**
     * Returns the energy cost of an order: the cost of its {@code orders.dat} technology ({@link #getTechnologyCost}).
     *
     * @param data  the game data
     * @param order the {@code orders.dat} index
     * @return the energy cost with eight fractional bits, {@code 0} for an order without a technology
     */
    public static int getOrderCost(@NotNull GameData data, int order) {
        return getTechnologyCost(data, data.getOrderTypes().getTechnology(order));
    }


    private final @NotNull Game game;

    /**
     * Creates a {@link UnitEnergy} instance for one game.
     *
     * @param game the game this system belongs to
     */
    public UnitEnergy(@NotNull Game game) {
        this.game = game;
    }

    /**
     * Tests whether a unit may spend an energy cost: always under the cheat, otherwise when its energy reaches the cost.
     *
     * @param unit the caster
     * @param cost the energy cost with eight fractional bits
     * @return {@code true} if the unit may spend the cost, {@code false} otherwise
     */
    public boolean hasEnergy(@NotNull Unit unit, int cost) {
        return (this.game.getCheatFlags() & GameCheats.THE_GATHERING) != 0 || unit.getEnergy() >= cost;
    }

    /**
     * Subtracts an energy cost from a unit's energy unless the cheat is on.
     *
     * @param unit the caster
     * @param cost the energy cost with eight fractional bits
     */
    public void spend(@NotNull Unit unit, int cost) {
        if ((this.game.getCheatFlags() & GameCheats.THE_GATHERING) == 0) {
            unit.setEnergy(unit.getEnergy() - cost);
        }
    }
}
