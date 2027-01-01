package org.fogofwarlabs.sc4j.scr.game.player;

import org.fogofwarlabs.sc4j.engine.state.snapshot.LocalSnapshotContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Holds the player IDs of the local machine: the local player and the local human, and the player and the human whose commands run.
 * <p>
 * A player ID names the owner of units, a human ID the record of the machine's own player, which selects and chats. They differ in a team game,
 * where the force leader owns the units of the whole force. The presentation, the local interface and the trigger actions that show something to one
 * player read the local IDs at every use. Between turns the active IDs hold the local ones ({@link #restoreActive()}).
 * <p>
 * Every machine keeps its own values; they are not part of the shared state. The values are part of the local section of the game's state snapshot
 * ({@link #writeLocalSnapshot}).
 */
public final class LocalPlayerIds implements LocalSnapshotContributor {
    /**
     * The ID of a machine without a local player.
     */
    public static final int NONE = -1;

    private int activePlayer;
    private int activeHuman;

    private int localPlayer;
    private int localHuman;

    /**
     * Creates a {@link LocalPlayerIds} instance whose active IDs are the local ones.
     *
     * @param localPlayer the owner of the local units: a player slot, an observer slot, player {@code 8} in a replay or {@link #NONE}
     * @param localHuman  the record of the local human
     */
    public LocalPlayerIds(int localPlayer, int localHuman) {
        this.activePlayer = localPlayer;
        this.activeHuman  = localHuman;

        this.localPlayer = localPlayer;
        this.localHuman  = localHuman;
    }

    /**
     * @return the player whose commands run, the local player between turns
     */
    public int getActivePlayer() {
        return this.activePlayer;
    }

    /**
     * Sets the player whose commands run.
     *
     * @param activePlayer the player ID
     */
    public void setActivePlayer(int activePlayer) {
        this.activePlayer = activePlayer;
    }

    /**
     * @return the human whose commands run, the local human between turns
     */
    public int getActiveHuman() {
        return this.activeHuman;
    }

    /**
     * Sets the human whose commands run.
     *
     * @param activeHuman the human ID
     */
    public void setActiveHuman(int activeHuman) {
        this.activeHuman = activeHuman;
    }

    /**
     * @return the owner of the local units
     */
    public int getLocalPlayer() {
        return this.localPlayer;
    }

    /**
     * Sets the owner of the local units. The vision of the local view keeps its players.
     *
     * @param localPlayer the player ID
     */
    public void setLocalPlayer(int localPlayer) {
        this.localPlayer = localPlayer;
    }

    /**
     * @return the record of the local human
     */
    public int getLocalHuman() {
        return this.localHuman;
    }

    /**
     * Sets the record of the local human.
     *
     * @param localHuman the human ID
     */
    public void setLocalHuman(int localHuman) {
        this.localHuman = localHuman;
    }


    /**
     * Makes the local IDs the active ones, as the end of the commands of a turn does.
     */
    public void restoreActive() {
        this.activePlayer = this.localPlayer;
        this.activeHuman  = this.localHuman;
    }

    /**
     * Writes the local values of this part into the local section of a state snapshot.
     * <p>
     * Writes the active player and human, then the local player and human.
     *
     * @param writer the writer of the snapshot
     */
    @Override
    public void writeLocalSnapshot(@NotNull StateSnapshotWriter writer) {
        writer.writeInt(this.activePlayer);
        writer.writeInt(this.activeHuman);
        writer.writeInt(this.localPlayer);
        writer.writeInt(this.localHuman);
    }

    /**
     * Reads the local values of this part back from the local section of a state snapshot, replacing the current values.
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the local section ends early or its values do not fit this part
     */
    @Override
    public void readLocalSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        this.activePlayer = reader.readInt();
        this.activeHuman  = reader.readInt();
        this.localPlayer  = reader.readInt();
        this.localHuman   = reader.readInt();
    }
}
