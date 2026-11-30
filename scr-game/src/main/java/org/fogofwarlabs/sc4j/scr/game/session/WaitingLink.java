package org.fogofwarlabs.sc4j.scr.game.session;

/**
 * Lists the states of the connection to a player whose turns a network game awaits, which the waiting-for-players dialog may show and the
 * waiting rule may decide on ({@link WaitRule}).
 */
public enum WaitingLink {
    /**
     * The network opens the connection to the player again: a kept connection closed and its reopening is in progress.
     */
    CONNECTING,
    /**
     * The network has no connection to the player: reopening it fails.
     */
    NO_CONNECTION,
    /**
     * A connection to the player is there, but its turns are late; also the state of a network that cannot tell.
     */
    CONNECTED
}
