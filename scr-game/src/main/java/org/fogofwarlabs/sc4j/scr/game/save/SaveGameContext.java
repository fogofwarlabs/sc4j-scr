package org.fogofwarlabs.sc4j.scr.game.save;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.replay.ReplayRuntime;
import org.fogofwarlabs.sc4j.scr.game.session.LiveGame;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Gives the parts of a saved game the objects they write or restore: the game, the runtime that runs it, the live game that issues its commands,
 * the record slot a written saved game names as the saving machine's own player record and whether a written saved game is a save of the game.
 */
public final class SaveGameContext {
    /**
     * Requires a player slot as the record slot.
     *
     * @param recordSlot the record slot
     * @return the record slot
     * @throws IllegalArgumentException if the record slot is not a player slot
     */
    private static int requireRecordSlot(int recordSlot) {
        if (recordSlot < 0 || recordSlot >= PlayerTable.PLAYER_SLOTS) {
            throw Exceptions.newIllegalArgumentException("The record slot {0} is not a player slot.", recordSlot);
        }

        return recordSlot;
    }


    private final @NotNull ReplayRuntime runtime;
    private final @Nullable LiveGame liveGame;
    private final int recordSlot;
    private final boolean gameSave;

    /**
     * Creates a {@link SaveGameContext} instance of a live game, whose local slot is the record slot, or of a game without one with the record
     * slot {@code 0}. A saved game written with it is a save of the game ({@link #isGameSave()}).
     *
     * @param runtime  the started runtime of the game
     * @param liveGame the live game, or {@code null} for a game without one (a replay played back or restored in tests)
     * @throws IllegalArgumentException if the runtime has not started successfully
     */
    public SaveGameContext(@NotNull ReplayRuntime runtime, @Nullable LiveGame liveGame) {
        this(runtime, liveGame, liveGame == null ? 0 : liveGame.getLocalSlot(), true);
    }

    /**
     * Creates a {@link SaveGameContext} instance of a game without a live game, such as a replay played back, whose written saved game names a
     * player record as the saving machine's own: the game loaded from it is played as that player. A saved game written with it is a copy of the
     * running game, not a save of the game ({@link #isGameSave()}).
     *
     * @param runtime    the started runtime of the game
     * @param recordSlot the player record the written saved game names as the saving machine's own
     * @throws IllegalArgumentException if the runtime has not started successfully or the record slot is not a player slot
     */
    public SaveGameContext(@NotNull ReplayRuntime runtime, int recordSlot) {
        this(runtime, null, requireRecordSlot(recordSlot), false);
    }

    private SaveGameContext(@NotNull ReplayRuntime runtime, @Nullable LiveGame liveGame, int recordSlot, boolean gameSave) {
        if (runtime.getSession() == null || runtime.getFailure() != null) {
            throw Exceptions.newIllegalArgumentException("A saved game needs a successfully started runtime.");
        }

        this.runtime    = runtime;
        this.liveGame   = liveGame;
        this.recordSlot = recordSlot;
        this.gameSave   = gameSave;
    }

    /**
     * @return the game
     */
    public @NotNull Game getGame() {
        return this.runtime.getGame();
    }

    /**
     * @return the runtime that runs the game
     */
    public @NotNull ReplayRuntime getRuntime() {
        return this.runtime;
    }

    /**
     * @return the live game, or {@code null} for a game without one
     */
    public @Nullable LiveGame getLiveGame() {
        return this.liveGame;
    }

    /**
     * @return the player record a written saved game names as the saving machine's own
     */
    public int getRecordSlot() {
        return this.recordSlot;
    }

    /**
     * Tests whether a saved game written with this context is a save of the game: a live game's Save Game, or the same save at its place in the
     * playback of the game's replay. A copy of the running game, such as a saved game written from a replay played back, is not.
     *
     * @return {@code true} if a written saved game is a save of the game, {@code false} otherwise
     */
    public boolean isGameSave() {
        return this.gameSave;
    }
}
