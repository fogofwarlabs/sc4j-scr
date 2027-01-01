/*
 * The script objects of the SC:R client, besides the object `control` of the engine.
 *
 * The event `Game.ended` has, besides the reasons of the engine, the reason "eudFailure" with the details `address` and `code`, and the reason
 * "unsupported". The details of "unsupported" and "error" are `phase` ("load", "start" or "tick") and, if it is known, `boundary`, the step of the
 * game that failed. The details of "stalled" are these, `millis`, `player`, the slot of the player whose triggers or computer script ran,
 * and for triggers `address`, the address of the conditions of the next trigger. If the triggers form a cycle, that trigger is one of the cycle.
 */

/**
 * The reason of a failed call. "eudFailure": StarCraft: Remastered has no memory at the address and ends a game that accesses it. "unsupported":
 * SC4J does not support the address, or a write has a value that SC4J does not support there. "noGame": no game is loaded; for the
 * functions of `view` also: the game was left; for a write also: the game ended or was left. "readOnly": the address ignores writes.
 * "gameNotWritable": the game is a replay, or one of its ticks runs, as in a listener of `control.on("tick")`. For a network game also: the game is
 * not held, an advance runs, the next tick has begun and waits for the other players, or the network session can restore an earlier state (rollback).
 * The message names the reason.
 */
type ScrErrorCode = "eudFailure" | "unsupported" | "noGame" | "readOnly" | "gameNotWritable";

/**
 * The error of a failed call. An invalid argument throws a TypeError or RangeError instead.
 */
interface ScrError extends Error {
    code: ScrErrorCode;
    /** The first address that cannot be read, or the first address that was not written. */
    address?: number;
}

/** A position in pixels: of the map or of the window. */
interface ScrPoint {
    x: number;
    y: number;
}

/**
 * The classic StarCraft memory layout that SC4J serves in every game, with or without EUD triggers (docs/control-memory.md). `read`,
 * `readBytes` and `find` do not change the state of the game. After a game ends or is left, its memory can be read until the next game is loaded. The
 * memory of a network game can be read only until the game is left.
 *
 * `write` and `writeBytes` have the effect of Set Deaths actions of an EUD trigger. They write a game that is not a replay between two ticks, until
 * the game ends. In a LAN game they write only the game of this client, while it is held and no advance runs: do the same writes at the same tick on
 * every client, otherwise the games of the clients differ. All addresses are checked before the first byte is stored. If the game then refuses a
 * value, the call fails and the bytes before `address` stay written. A replay and a saved game do not contain the writes: a replay of the game can
 * run differently, and a saved game keeps the written values only as far as its format holds them.
 */
declare const memory: {
    /**
     * Reads an unsigned DWORD.
     *
     * @param address the address of the first byte; no alignment is required
     * @throws {ScrError} if the address cannot be read
     */
    read(address: number): number;

    /**
     * Reads bytes. The call fails if the range contains an unreadable address. The unit table contains unreadable fields.
     *
     * @param address the address of the first byte
     * @param length  the number of bytes, at most 1048576
     * @throws {ScrError} if one of the bytes cannot be read
     */
    readBytes(address: number, length: number): Uint8Array;

    /**
     * Finds the first occurrence of a byte pattern in a range. Unreadable memory is skipped, and a match does not span it.
     *
     * @param pattern 1 to 4096 bytes
     * @param from    the first address of the range
     * @param to      the address after the range, at most 0x100000000
     * @returns the address of the first byte of the match, or -1 if there is none
     */
    find(pattern: ArrayLike<number>, from: number, to: number): number;

    /**
     * Writes a DWORD.
     *
     * @param address the address of the first byte; no alignment is required
     * @param value   an integer from -2147483648 to 4294967295
     * @throws {ScrError} if the DWORD cannot be written
     */
    write(address: number, value: number): void;

    /**
     * Writes bytes.
     *
     * @param address the address of the first byte
     * @param bytes   1 to 1048576 integers from 0 to 255
     * @throws {ScrError} if one of the bytes cannot be written
     */
    writeBytes(address: number, bytes: ArrayLike<number>): void;
};

/**
 * The view of the running game. Map positions are in map pixels; a tile has 32 by 32. Window positions are in pixels of a screenshot, as for
 * `control.click`. The window position of a map position outside the view is outside the window.
 */
declare const view: {
    /**
     * Centers the view on a map position. The view position is limited to the map. EUD triggers can read the view position, so the call can
     * change the course of the game.
     */
    centerOn(x: number, y: number): void;

    /** Converts a map position to a window position. */
    toWindow(x: number, y: number): ScrPoint;

    /** Converts a window position to a map position. */
    toMap(x: number, y: number): ScrPoint;

    /**
     * Converts a pixel of the game screen to the window position of its center. At the native zoom the rows of the game screen are 0 to 479; at
     * another zoom a pixel of the game screen is a map pixel, counted from its upper left corner. If the pointer is at the returned
     * position, the mouse position in the game's memory is this pixel after the next tick.
     */
    screenToWindow(x: number, y: number): ScrPoint;
};
