package org.fogofwarlabs.sc4j.scr.net.extension;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.beaconlink.api.BeaconLinkSession;
import org.fogofwarlabs.sc4j.scr.data.extension.ScrExtensionUtils;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Calls the {@link ScrNetworkExtension} implementations that the jar of the running mod names ({@link ScrExtensionUtils#load}).
 */
public final class ScrNetworkExtensionUtils {
    private static final @NotNull List<@NotNull ScrNetworkExtension> EXTENSIONS = ScrExtensionUtils.load(ScrNetworkExtension.class);

    /**
     * Creates the rules of the games of a network that run on the engine: the rules of the first extension that creates some
     * ({@link ScrNetworkExtension#createRules}).
     *
     * @param session the Beacon.Link session of the network the client lists, hosts and joins its games on, or {@code null} for the local network
     * @return the created rules, or {@code null} when no extension creates them: the network keeps the native lobby and session
     */
    public static @Nullable ScrNetworkRules createRules(@Nullable BeaconLinkSession session) {
        return createRules(EXTENSIONS, session);
    }

    /**
     * Creates the rules of the games of a network that run on the engine: the rules of the first extension that creates some.
     *
     * @param extensions the extensions
     * @param session    the Beacon.Link session of the network, or {@code null} for the local network
     * @return the created rules, or {@code null} when no extension creates them
     */
    static @Nullable ScrNetworkRules createRules(@NotNull List<@NotNull ScrNetworkExtension> extensions, @Nullable BeaconLinkSession session) {
        for (ScrNetworkExtension extension : extensions) {
            ScrNetworkRules rules = extension.createRules(session);

            if (rules != null) {
                return rules;
            }
        }

        return null;
    }

    /**
     * Finds the LAN join version of the running mod: the version of the extensions that give one ({@link ScrNetworkExtension#findJoinVersion()}).
     *
     * @return the join version, or {@code null} if no extension gives one
     * @throws IllegalStateException if two extensions give different versions
     */
    public static @Nullable Integer findJoinVersion() {
        return findJoinVersion(EXTENSIONS);
    }

    /**
     * Finds the LAN join version that extensions give ({@link ScrNetworkExtension#findJoinVersion()}).
     *
     * @param extensions the extensions
     * @return the join version, or {@code null} if no extension gives one
     * @throws IllegalStateException if two extensions give different versions
     */
    static @Nullable Integer findJoinVersion(@NotNull List<@NotNull ScrNetworkExtension> extensions) {
        Integer found = null;

        for (ScrNetworkExtension extension : extensions) {
            Integer version = extension.findJoinVersion();

            if (version == null) {
                continue;
            }

            if (found != null && !found.equals(version)) {
                throw Exceptions.newIllegalStateException("The network extensions give the LAN join versions {0} and {1}.", found, version);
            }

            found = version;
        }

        return found;
    }

    /**
     * Finds the start countdown of the native lobby of the running mod: the countdown of the first extension that gives one
     * ({@link ScrNetworkExtension#findStartCountdownSteps()}).
     *
     * @return the countdown in lobby steps, or {@code null} if no extension gives one
     * @throws IllegalStateException if the countdown is negative
     */
    public static @Nullable Integer findStartCountdownSteps() {
        return findStartCountdownSteps(EXTENSIONS);
    }

    /**
     * Finds the start countdown of the native lobby that the first of the extensions gives
     * ({@link ScrNetworkExtension#findStartCountdownSteps()}).
     *
     * @param extensions the extensions
     * @return the countdown in lobby steps, or {@code null} if no extension gives one
     * @throws IllegalStateException if the countdown is negative
     */
    static @Nullable Integer findStartCountdownSteps(@NotNull List<@NotNull ScrNetworkExtension> extensions) {
        for (ScrNetworkExtension extension : extensions) {
            Integer steps = extension.findStartCountdownSteps();

            if (steps == null) {
                continue;
            }

            if (steps < 0) {
                throw Exceptions.newIllegalStateException("The network extensions give the negative start countdown {0}.", steps);
            }

            return steps;
        }

        return null;
    }

    /**
     * Finds the countdown of the waiting dialog of the running mod: the countdown of the first extension that gives one
     * ({@link ScrNetworkExtension#findWaitCountdownSeconds()}).
     *
     * @return the countdown in seconds, or {@code null} if no extension gives one
     * @throws IllegalStateException if the countdown is negative
     */
    public static @Nullable Integer findWaitCountdownSeconds() {
        return findWaitCountdownSeconds(EXTENSIONS);
    }

    /**
     * Finds the countdown of the waiting dialog that the first of the extensions gives ({@link ScrNetworkExtension#findWaitCountdownSeconds()}).
     *
     * @param extensions the extensions
     * @return the countdown in seconds, or {@code null} if no extension gives one
     * @throws IllegalStateException if the countdown is negative
     */
    static @Nullable Integer findWaitCountdownSeconds(@NotNull List<@NotNull ScrNetworkExtension> extensions) {
        for (ScrNetworkExtension extension : extensions) {
            Integer seconds = extension.findWaitCountdownSeconds();

            if (seconds == null) {
                continue;
            }

            if (seconds < 0) {
                throw Exceptions.newIllegalStateException("The network extensions give the negative waiting countdown {0}.", seconds);
            }

            return seconds;
        }

        return null;
    }

    private ScrNetworkExtensionUtils() {
    }
}
