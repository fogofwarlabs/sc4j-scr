package org.fogofwarlabs.sc4j.scr.net.extension;

import org.fogofwarlabs.sc4j.beaconlink.api.BeaconLinkSession;
import org.fogofwarlabs.sc4j.engine.lockstep.TurnSchedule;
import org.fogofwarlabs.sc4j.engine.lockstep.WaitingTimes;
import org.fogofwarlabs.sc4j.engine.session.SessionRules;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;

/**
 * Checks that the network extensions of a mod give one LAN join version and that the first rules, the first start countdown and the first
 * countdown of the waiting dialog in extension order apply.
 */
final class ScrNetworkExtensionUtilsTest {
    private static @NotNull ScrNetworkExtension createJoinVersionExtension(@Nullable Integer joinVersion) {
        return new ScrNetworkExtension() {
            @Override
            public @Nullable Integer findJoinVersion() {
                return joinVersion;
            }
        };
    }

    private static @NotNull ScrNetworkExtension createRulesExtension(@Nullable ScrNetworkRules rules) {
        return new ScrNetworkExtension() {
            @Override
            public @Nullable ScrNetworkRules createRules(@Nullable BeaconLinkSession session) {
                return rules;
            }
        };
    }

    private static @NotNull ScrNetworkExtension createWaitCountdownExtension(@Nullable Integer seconds) {
        return new ScrNetworkExtension() {
            @Override
            public @Nullable Integer findWaitCountdownSeconds() {
                return seconds;
            }
        };
    }

    private static @NotNull ScrNetworkExtension createStartCountdownExtension(@Nullable Integer steps) {
        return new ScrNetworkExtension() {
            @Override
            public @Nullable Integer findStartCountdownSteps() {
                return steps;
            }
        };
    }


    @Test
    void create_rules_should_return_the_rules_of_the_first_extension_that_creates_some() {
        SessionRules sessionRules = SessionRules.turnBased(new TurnSchedule(1, 1));
        ScrNetworkRules first = new ScrNetworkRules(sessionRules);
        ScrNetworkRules second = new ScrNetworkRules(sessionRules, WaitingTimes.STANDARD, 1L);

        Assertions.assertSame(first, ScrNetworkExtensionUtils.createRules(List.of(createRulesExtension(null), createRulesExtension(first),
                                                                                  createRulesExtension(second)), null));
        Assertions.assertNull(ScrNetworkExtensionUtils.createRules(List.of(createRulesExtension(null)), null));
    }

    @Test
    void find_join_version_should_return_the_version_the_extensions_give() {
        Assertions.assertNull(ScrNetworkExtensionUtils.findJoinVersion(List.of(createJoinVersionExtension(null))));
        Assertions.assertEquals(6, ScrNetworkExtensionUtils.findJoinVersion(List.of(createJoinVersionExtension(null), createJoinVersionExtension(6),
                                                                                    createJoinVersionExtension(6))));
    }

    @Test
    void find_join_version_should_refuse_two_different_versions() {
        List<ScrNetworkExtension> extensions = List.of(createJoinVersionExtension(6), createJoinVersionExtension(7));

        Assertions.assertThrows(IllegalStateException.class, () -> ScrNetworkExtensionUtils.findJoinVersion(extensions));
    }

    @Test
    void find_start_countdown_steps_should_return_the_countdown_of_the_first_extension_that_gives_one() {
        Assertions.assertNull(ScrNetworkExtensionUtils.findStartCountdownSteps(List.of()));
        Assertions.assertNull(ScrNetworkExtensionUtils.findStartCountdownSteps(List.of(createStartCountdownExtension(null))));
        Assertions.assertEquals(0, ScrNetworkExtensionUtils.findStartCountdownSteps(List.of(createStartCountdownExtension(null),
                                                                                            createStartCountdownExtension(0),
                                                                                            createStartCountdownExtension(20))));
    }

    @Test
    void find_start_countdown_steps_should_reject_a_negative_countdown() {
        List<ScrNetworkExtension> extensions = List.of(createStartCountdownExtension(-1));

        Assertions.assertThrows(IllegalStateException.class, () -> ScrNetworkExtensionUtils.findStartCountdownSteps(extensions));
    }

    @Test
    void find_wait_countdown_seconds_should_return_the_countdown_of_the_first_extension_that_gives_one() {
        Assertions.assertNull(ScrNetworkExtensionUtils.findWaitCountdownSeconds(List.of()));
        Assertions.assertNull(ScrNetworkExtensionUtils.findWaitCountdownSeconds(List.of(createWaitCountdownExtension(null))));
        Assertions.assertEquals(5, ScrNetworkExtensionUtils.findWaitCountdownSeconds(List.of(createWaitCountdownExtension(null),
                                                                                             createWaitCountdownExtension(5),
                                                                                             createWaitCountdownExtension(10))));
    }

    @Test
    void find_wait_countdown_seconds_should_reject_a_negative_countdown() {
        List<ScrNetworkExtension> extensions = List.of(createWaitCountdownExtension(-1));

        Assertions.assertThrows(IllegalStateException.class, () -> ScrNetworkExtensionUtils.findWaitCountdownSeconds(extensions));
    }
}
