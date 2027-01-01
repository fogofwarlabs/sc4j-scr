package org.fogofwarlabs.sc4j.scr.net.room;

import org.fogofwarlabs.sc4j.beaconlink.api.BeaconLinkSession;
import org.fogofwarlabs.sc4j.engine.lockstep.TurnSchedule;
import org.fogofwarlabs.sc4j.engine.lockstep.WaitingTimes;
import org.fogofwarlabs.sc4j.engine.session.SessionRules;
import org.fogofwarlabs.sc4j.scr.net.extension.ScrNetworkExtension;
import org.fogofwarlabs.sc4j.scr.net.extension.ScrNetworkRules;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Extends the network play of the scr-net tests: the Beacon.Link sessions a test gives rules ({@link #setRules}) play engine rooms. Every other
 * network keeps the native lobby and session.
 */
public final class ScrRoomTestExtension implements ScrNetworkExtension {
    private static final @NotNull SessionRules SESSION_RULES = SessionRules.turnBased(new TurnSchedule(ScrRoomTestUtils.TICKS_PER_TURN,
                                                                                                       ScrRoomTestUtils.LATENCY_TURNS));
    /**
     * Turn-based rules with the default waiting times and longest map.
     */
    static final @NotNull ScrNetworkRules RULES = new ScrNetworkRules(SESSION_RULES);
    /**
     * Turn-based rules with waiting times and a longest map other than the default ones.
     */
    static final @NotNull ScrNetworkRules TIMED_RULES = new ScrNetworkRules(SESSION_RULES, WaitingTimes.STANDARD, 2L << 30);

    private static final @NotNull Map<@NotNull BeaconLinkSession, @NotNull ScrNetworkRules> SESSIONS = new ConcurrentHashMap<>();

    /**
     * Sets the rules this extension creates for a Beacon.Link session.
     *
     * @param session the session
     * @param rules   the rules
     */
    static void setRules(@NotNull BeaconLinkSession session, @NotNull ScrNetworkRules rules) {
        SESSIONS.put(session, rules);
    }


    /**
     * Creates a {@link ScrRoomTestExtension} instance.
     */
    public ScrRoomTestExtension() {
    }

    /**
     * Creates the rules of the games of a network that run on the engine.
     *
     * @param session the Beacon.Link session of the network the client lists, hosts and joins its games on, or {@code null} for the local network
     * @return the rules a test set for the session ({@link #setRules}), or {@code null} if a test set none
     */
    @Override
    public @Nullable ScrNetworkRules createRules(@Nullable BeaconLinkSession session) {
        return session == null ? null : SESSIONS.get(session);
    }
}
