package org.fogofwarlabs.sc4j.scr.net.extension;

import org.fogofwarlabs.sc4j.beaconlink.api.BeaconLinkSession;
import org.fogofwarlabs.sc4j.scr.data.extension.ScrExtensionUtils;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrSimulationExtension;
import org.fogofwarlabs.sc4j.scr.net.lan.LanLobby;
import org.fogofwarlabs.sc4j.scr.net.lan.LanTurnTransport;
import org.jetbrains.annotations.Nullable;

/**
 * Extends the network play of the SC:R mod. A mod built from the SC:R mod's sources adds an implementation with a public no-argument
 * constructor and names it in the resource {@code META-INF/services/org.fogofwarlabs.sc4j.scr.net.extension.ScrNetworkExtension} of its jar.
 * The SC:R mod itself names none, so its lobbies keep the native join version and the native start countdown, and its games run on the native
 * Storm session with the native countdown of the waiting dialog.
 * <ul>
 *     <li>Scope: the networks, lobbies and rooms of the mod and the network games started from them.</li>
 *     <li>Lifetime: one instance per loaded mod ({@link ScrExtensionUtils#load}), called once per opened network or lobby and per started
 *     game.</li>
 *     <li>Thread: the thread that opens the network or the lobby or starts the game.</li>
 *     <li>Several extensions: the first rules in extension order apply with all their parts, and the first start countdown and the first
 *     countdown of the waiting dialog. Extensions that give a join version give the same one.</li>
 * </ul>
 */
public interface ScrNetworkExtension {
    /**
     * Finds the LAN join version of the mod: a host refuses a joiner of another version ({@link LanLobby#JOIN_VERSION}). A mod with a simulation
     * extension ({@link ScrSimulationExtension}) or a start countdown ({@link #findStartCountdownSteps()}) gives a version of its own. The method
     * is called once, when the first lobby opens.
     *
     * @return the join version, an unsigned 16-bit value, or {@code null} for the version of the SC:R mod
     */
    default @Nullable Integer findJoinVersion() {
        return null;
    }

    /**
     * Finds the start countdown of the native lobby ({@link LanLobby}), on the local network and over Beacon.Link: the lobby steps from the host's
     * start command to the game, the steps of both included. A lobby step takes at least {@value LanLobby#STEP_INTERVAL} milliseconds and
     * completes when the turns of every player arrived. The lobby counts at least the {@code 8} steps in which the last requests of the players,
     * the host's answers and the game seed reach every player, so {@code 0} gives the shortest countdown. The lobby screen shows the seconds of
     * this countdown. A room that runs on the engine ({@link #createRules}) keeps the countdown of the SC:R mod.
     * <p>
     * Every client of a lobby counts for itself from the start command on, and a client reads the game seed only at the end of its own countdown.
     * Clients with different countdowns do not start the same game. A mod whose extension gives a countdown therefore needs a join version other
     * than the version of the SC:R mod ({@link #findJoinVersion()}); without one its lobby does not open. A mod that changes its countdown changes
     * its join version. The method returns the same value at every call.
     *
     * @return the countdown in lobby steps, {@code 0} or more, or {@code null} for the {@value LanLobby#START_COUNTDOWN} steps of the SC:R mod
     */
    default @Nullable Integer findStartCountdownSteps() {
        return null;
    }

    /**
     * Finds the countdown of the waiting dialog of the games on the native Storm session ({@link LanTurnTransport}). The dialog opens when the
     * turns of a participant are missing for {@code 2.5} seconds, also while the participant still loads the game. At the end of the countdown
     * the dialog enables its Drop Players button. A dialog that opens within two minutes after the previous one closed starts two seconds below
     * the last count of the previous one, at least at {@code 0}. The lobby and the mission briefing do not use this countdown, and a game that
     * runs on the engine has the times of its rules ({@link ScrNetworkRules#getWaitingTimes()}).
     * <p>
     * The countdown applies to the local client only. The clients of a game may have different countdowns: each client enables its own button,
     * and every player may press it. A press drops the players that do not respond at one turn for all clients, also for clients whose countdown
     * still runs; a player that still loads the game may be one of them. If fewer players respond than do not respond, or the local network is
     * offline, the press leaves the game instead. The method is called once per started game.
     *
     * @return the countdown in seconds, {@code 0} or more, or {@code null} for the {@code 45} seconds of the SC:R mod
     */
    default @Nullable Integer findWaitCountdownSeconds() {
        return null;
    }

    /**
     * Creates the rules of the games of a network that run on the engine. A network with rules hosts and joins its games in the engine's room
     * lobby and plays them on the engine's network game; a network without keeps the native lobby and the native Storm session. Engine rooms
     * need a Beacon.Link session: the local network keeps the native lobby and session with any rules.
     *
     * @param session the Beacon.Link session of the network the client lists, hosts and joins its games on, or {@code null} for the local network
     * @return the created rules, or {@code null} to keep the native lobby and session on the network
     */
    default @Nullable ScrNetworkRules createRules(@Nullable BeaconLinkSession session) {
        return null;
    }
}
