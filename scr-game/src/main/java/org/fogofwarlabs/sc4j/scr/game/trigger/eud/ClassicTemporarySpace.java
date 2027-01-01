package org.fogofwarlabs.sc4j.scr.game.trigger.eud;

import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.jetbrains.annotations.NotNull;

/**
 * Provides the EUD memory of a game that has not created its address space, through a {@link ClassicAddressSpace} that is not part of the game's
 * state ({@link ClassicMemoryAccess}). Its creation and its reads do not change the game.
 */
final class ClassicTemporarySpace {
    private final @NotNull Game world;
    private final @NotNull GameContextFields fields;
    private final @NotNull ClassicAddressSpace space;

    /**
     * The tick of the game at the last update of the copied values.
     */
    private int tick;

    /**
     * Creates a {@link ClassicTemporarySpace} instance for the game's current tick.
     *
     * @param world the game
     * @throws UnsupportedOperationException if the game has no unit accounting or a player colour lies outside the remapping tables
     * @throws NullPointerException          if the game was built without game data
     */
    ClassicTemporarySpace(@NotNull Game world) {
        this.world  = world;
        this.fields = GameContextFields.createTemporary(world);
        this.space  = ClassicAddressSpace.createTemporary(world, this.fields);

        this.tick = world.getEngineGame().getTick();
    }

    /**
     * @return the address space, which must not be written
     */
    @NotNull ClassicAddressSpace getSpace() {
        return this.space;
    }

    /**
     * Updates the values that the space does not read from the live state, if the game's tick changed since the last update: the copied game
     * context bytes, the player colour rows and the free-list heads of the pools.
     *
     * @throws UnsupportedOperationException if a player colour lies outside the remapping tables
     */
    void refresh() {
        int current = this.world.getEngineGame().getTick();

        if (current == this.tick) {
            return;
        }

        this.fields.refresh();
        this.space.refreshPoolHeads(this.world);

        this.tick = current;
    }
}
