package org.fogofwarlabs.sc4j.scr.game.presentation;

import org.fogofwarlabs.sc4j.engine.state.snapshot.LocalSnapshotContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.fogofwarlabs.sc4j.scr.game.order.UnitSelection;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Decides when the local selection of a game whose ticks run again must be compared with the player's {@link UnitSelection}.
 * <p>
 * A selection command, a hotkey command included, is made from the state its tick has at that time and stays sent when a restore undoes the tick.
 * A comparison is due after a restore of a state from before a sent command, and after a repeated tick made a command, which is not sent. It is
 * ready once every sent command has run, so the player's selection changes by no command in transit.
 * <p>
 * The player's selection is the one every machine has, so the local selection takes it over. Only after a command that was not sent the local
 * selection, which has the result of that command, is sent; another comparison follows it.
 */
public final class SelectionCorrection implements LocalSnapshotContributor {
    private long sentCommands;
    /**
     * The number of the sent commands that wait in the outgoing turn.
     */
    private int queuedCommands;
    private long executedCommands;
    private boolean due;
    private boolean commandUnsent;

    /**
     * Creates a {@link SelectionCorrection} instance without commands.
     */
    public SelectionCorrection() {
        this.sentCommands     = 0L;
        this.queuedCommands   = 0;
        this.executedCommands = 0L;
        this.due              = false;
        this.commandUnsent    = false;
    }

    /**
     * @return {@code true} if the selections must be compared and every sent command has run, {@code false} otherwise
     */
    public boolean isReady() {
        return this.due && this.executedCommands >= this.sentCommands;
    }

    /**
     * @return {@code true} if a repeated tick made a command that was not sent since the last comparison, {@code false} otherwise
     */
    public boolean isCommandUnsent() {
        return this.commandUnsent;
    }


    /**
     * Notes a selection command of the local player.
     *
     * @param sent {@code true} if the command is sent, {@code false} for the command of a repeated tick
     */
    public void onCommand(boolean sent) {
        if (sent) {
            this.sentCommands++;
            this.queuedCommands++;
        } else {
            this.due           = true;
            this.commandUnsent = true;
        }
    }

    /**
     * Notes that the outgoing turn was sent. A map can write the turn, so it may hold other commands than the noted ones.
     *
     * @param count the number of selection commands in the sent turn
     */
    public void onTurnSent(int count) {
        this.sentCommands += count - this.queuedCommands;
        this.queuedCommands = 0;
    }

    /**
     * Notes that selection commands of the local player run. Commands beyond the sent ones do not count.
     *
     * @param count the number of commands
     */
    public void onExecution(int count) {
        this.executedCommands = Math.min(this.executedCommands + count, this.sentCommands);
    }

    /**
     * Ends the due comparison. After one that may have sent the local selection another one is due.
     */
    public void complete() {
        this.due           = this.commandUnsent;
        this.commandUnsent = false;
    }

    /**
     * Writes the local values of this part into the local section of a state snapshot: the numbers of sent and executed commands, whether a
     * comparison is due and whether a command was not sent.
     *
     * @param writer the writer of the snapshot
     */
    @Override
    public void writeLocalSnapshot(@NotNull StateSnapshotWriter writer) {
        writer.writeLong(this.sentCommands);
        writer.writeLong(this.executedCommands);
        writer.writeBoolean(this.due);
        writer.writeBoolean(this.commandUnsent);
    }

    /**
     * Reads the local values of this part back from the local section of a state snapshot, replacing the current values.
     * <p>
     * The commands sent since the snapshot stay sent, and a comparison is due if there are any.
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the local section ends early
     */
    @Override
    public void readLocalSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        long sent = reader.readLong();

        this.executedCommands = reader.readLong();
        this.due              = reader.readBoolean() || this.sentCommands > sent;
        this.commandUnsent    = reader.readBoolean();
        this.sentCommands     = Math.max(this.sentCommands, sent);
    }
}
