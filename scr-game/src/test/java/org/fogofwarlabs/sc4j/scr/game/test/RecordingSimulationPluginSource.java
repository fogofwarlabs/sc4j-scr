package org.fogofwarlabs.sc4j.scr.game.test;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.scr.data.format.chk.ChkFile;
import org.fogofwarlabs.sc4j.scr.data.format.mpq.MpqArchive;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrSimulationExtension;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrSimulationPlugin;
import org.fogofwarlabs.sc4j.scr.game.extension.simulation.SimulationDecision;
import org.fogofwarlabs.sc4j.scr.game.extension.simulation.SimulationEvent;
import org.fogofwarlabs.sc4j.scr.game.player.Player;
import org.fogofwarlabs.sc4j.scr.game.session.PauseRule;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.state.GameSetup;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.function.Executable;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.function.ToIntFunction;

/**
 * A simulation extension of the tests, named by the service file of the tests, that creates a plugin only while a thread records with it
 * ({@link #record}): the plugin keeps the scenarios, map archives and replay sections its games were created with and the events, mod commands
 * and frame starts of the games the thread creates in a {@link Recording}, lets the recording's decider decide and its adjuster adjust, sets the
 * recording's replay section in its game, allows a save and supplies a pause rule as the recording says. It also creates the pause rule of a
 * live game without a plugin as the recording says, and creates no plugin when the recording says so. Without recording it creates neither
 * plugin nor rule, so the other tests run without one.
 */
public final class RecordingSimulationPluginSource implements ScrSimulationExtension {
    /**
     * The recording of the games the current thread creates, or {@code null} while the thread does not record.
     */
    private static final @NotNull ThreadLocal<@Nullable Recording> RECORDINGS = new ThreadLocal<>();

    /**
     * What the plugins of a recording heard.
     */
    public static final class Recording {
        private final @NotNull List<@Nullable ChkFile> scenarios;
        private final @NotNull List<@Nullable MpqArchive> mapArchives;
        private final @NotNull List<byte @Nullable []> replaySections;
        private final @NotNull List<SimulationEvent> events;
        private final @NotNull List<Player> modCommandPlayers;
        private final @NotNull List<byte[]> modCommandData;
        private final @NotNull List<Integer> frameValues;

        private @Nullable ToIntFunction<Game> frameProbe;
        private @Nullable Consumer<SimulationDecision> decider;
        private @Nullable ScrSimulationPlugin adjuster;
        private @Nullable String replaySectionTag;
        private byte @Nullable [] writtenReplaySection;
        private boolean saveAllowed;
        private @Nullable Supplier<@NotNull PauseRule> pauseRules;
        private @Nullable Supplier<@NotNull PauseRule> createdPauseRules;
        private boolean pluginCreated;

        /**
         * Creates a {@link Recording} instance without a frame probe, a decider, an adjuster, a replay section tag or a pause rule, which creates
         * plugins that allow a save.
         */
        public Recording() {
            this.scenarios         = new ArrayList<>();
            this.mapArchives       = new ArrayList<>();
            this.replaySections    = new ArrayList<>();
            this.events            = new ArrayList<>();
            this.modCommandPlayers = new ArrayList<>();
            this.modCommandData    = new ArrayList<>();
            this.frameValues       = new ArrayList<>();

            this.frameProbe           = null;
            this.decider              = null;
            this.adjuster             = null;
            this.replaySectionTag     = null;
            this.writtenReplaySection = null;
            this.saveAllowed          = true;
            this.pauseRules           = null;
            this.createdPauseRules    = null;
            this.pluginCreated        = true;
        }

        /**
         * @return the scenarios of the games' setups when their plugins were created, in creation order
         */
        public @NotNull List<@Nullable ChkFile> getScenarios() {
            return this.scenarios;
        }

        /**
         * @return the map archives of the games' setups when their plugins were created, in creation order
         */
        public @NotNull List<@Nullable MpqArchive> getMapArchives() {
            return this.mapArchives;
        }

        /**
         * Returns the replay sections of the replay section tag ({@link #setReplaySectionTag}) that the games' setups offered when their plugins
         * were created.
         *
         * @return the replay sections in creation order, none without a tag
         */
        public @NotNull List<byte @Nullable []> getReplaySections() {
            return this.replaySections;
        }

        /**
         * @return the events in report order
         */
        public @NotNull List<SimulationEvent> getEvents() {
            return this.events;
        }

        /**
         * Finds the events of a kind.
         *
         * @param <E>  the event class
         * @param kind the event class
         * @return the events of the kind in report order
         */
        public <E extends SimulationEvent> @NotNull List<E> findEvents(@NotNull Class<E> kind) {
            List<E> found = new ArrayList<>();

            for (SimulationEvent event : this.events) {
                if (kind.isInstance(event)) {
                    found.add(kind.cast(event));
                }
            }

            return found;
        }

        /**
         * @return the players of the received mod commands in run order
         */
        public @NotNull List<Player> getModCommandPlayers() {
            return this.modCommandPlayers;
        }

        /**
         * @return the data of the received mod commands in run order
         */
        public @NotNull List<byte[]> getModCommandData() {
            return this.modCommandData;
        }

        /**
         * @return the values the frame probe read at each frame start, or none without a probe
         */
        public @NotNull List<Integer> getFrameValues() {
            return this.frameValues;
        }

        /**
         * Sets what the plugin reads from its game at each frame start.
         *
         * @param frameProbe the probe, or {@code null} for none
         */
        public void setFrameProbe(@Nullable ToIntFunction<Game> frameProbe) {
            this.frameProbe = frameProbe;
        }

        /**
         * Sets how the plugin decides.
         *
         * @param decider the decider, or {@code null} to leave every decision unchanged
         */
        public void setDecider(@Nullable Consumer<SimulationDecision> decider) {
            this.decider = decider;
        }

        /**
         * Sets the plugin whose adjustments the recording's plugins return.
         *
         * @param adjuster the adjuster, or {@code null} to leave every value unchanged
         */
        public void setAdjuster(@Nullable ScrSimulationPlugin adjuster) {
            this.adjuster = adjuster;
        }

        /**
         * Sets the replay section the plugins read from their game's setup when they are created and the data they then set as their game's
         * replay section of the tag.
         *
         * @param tag  the section tag, or {@code null} to read and set none
         * @param data the data each plugin sets, or {@code null} to set none
         */
        public void setReplaySection(@Nullable String tag, byte @Nullable [] data) {
            this.replaySectionTag     = tag;
            this.writtenReplaySection = data;
        }

        /**
         * Sets whether the plugins allow a save.
         *
         * @param saveAllowed whether a save is allowed
         */
        public void setSaveAllowed(boolean saveAllowed) {
            this.saveAllowed = saveAllowed;
        }

        /**
         * Sets where the plugins take their pause rule ({@link ScrSimulationPlugin#findPauseRule()}): one new rule per created plugin.
         *
         * @param pauseRules the rule source, or {@code null} for the native rule
         */
        public void setPauseRules(@Nullable Supplier<@NotNull PauseRule> pauseRules) {
            this.pauseRules = pauseRules;
        }

        /**
         * Sets where the extension takes the pause rule it creates without a plugin ({@link ScrSimulationExtension#createPauseRule}): one new
         * rule per live game session.
         *
         * @param createdPauseRules the rule source, or {@code null} for none
         */
        public void setCreatedPauseRules(@Nullable Supplier<@NotNull PauseRule> createdPauseRules) {
            this.createdPauseRules = createdPauseRules;
        }

        /**
         * Sets whether the extension creates a plugin for the games.
         *
         * @param pluginCreated whether a plugin is created
         */
        public void setPluginCreated(boolean pluginCreated) {
            this.pluginCreated = pluginCreated;
        }
    }

    /**
     * Runs an action with this extension's plugin in every game the current thread creates.
     *
     * @param recording the recording the plugins write
     * @param action    the action
     * @throws Throwable if the action fails
     */
    public static void record(@NotNull Recording recording, @NotNull Executable action) throws Throwable {
        RECORDINGS.set(recording);

        try {
            action.execute();
        } finally {
            RECORDINGS.remove();
        }
    }

    /**
     * Creates a plugin while the current thread records.
     *
     * @param game the game, attached and not yet initialized
     * @return the created plugin, or {@code null} while the thread does not record
     */
    @Override
    public @Nullable ScrSimulationPlugin createPlugin(@NotNull Game game) {
        Recording recording = RECORDINGS.get();

        if (recording == null || !recording.pluginCreated) {
            return null;
        }

        String tag = recording.replaySectionTag;
        Supplier<PauseRule> pauseRules = recording.pauseRules;
        PauseRule pauseRule = pauseRules == null ? null : pauseRules.get();

        recording.scenarios.add(game.getSetup().getScenario());
        recording.mapArchives.add(game.getSetup().getMapArchive());

        if (tag != null) {
            try {
                recording.replaySections.add(game.getSetup().readReplaySection(tag));
            } catch (IOException exception) {
                throw Exceptions.newUncheckedIOException(exception);
            }

            byte[] written = recording.writtenReplaySection;

            if (written != null) {
                game.setReplaySection(tag, written);
            }
        }

        return new ScrSimulationPlugin() {
            @Override
            public void onFrameStarted() {
                ToIntFunction<Game> probe = recording.frameProbe;

                if (probe != null) {
                    recording.frameValues.add(probe.applyAsInt(game));
                }
            }

            @Override
            public void onEvent(@NotNull SimulationEvent event) {
                recording.events.add(event);
            }

            @Override
            public void decide(@NotNull SimulationDecision decision) {
                Consumer<SimulationDecision> decider = recording.decider;

                if (decider != null) {
                    decider.accept(decision);
                }
            }

            @Override
            public int adjustWeaponRange(@NotNull Unit unit, int weapon, int range) {
                ScrSimulationPlugin adjuster = recording.adjuster;

                return adjuster != null ? adjuster.adjustWeaponRange(unit, weapon, range) : range;
            }

            @Override
            public int adjustMovementSpeed(@NotNull Unit unit, int speed) {
                ScrSimulationPlugin adjuster = recording.adjuster;

                return adjuster != null ? adjuster.adjustMovementSpeed(unit, speed) : speed;
            }

            @Override
            public int adjustAcceleration(@NotNull Unit unit, int acceleration) {
                ScrSimulationPlugin adjuster = recording.adjuster;

                return adjuster != null ? adjuster.adjustAcceleration(unit, acceleration) : acceleration;
            }

            @Override
            public int adjustMaximumHitPoints(@NotNull Unit unit, int maximumHitPoints) {
                ScrSimulationPlugin adjuster = recording.adjuster;

                return adjuster != null ? adjuster.adjustMaximumHitPoints(unit, maximumHitPoints) : maximumHitPoints;
            }

            @Override
            public void onModCommand(@NotNull Player player, byte @NotNull [] data) {
                recording.modCommandPlayers.add(player);
                recording.modCommandData.add(data);
            }

            @Override
            public boolean allowsSave() {
                return recording.saveAllowed;
            }

            @Override
            public @Nullable PauseRule findPauseRule() {
                return pauseRule;
            }
        };
    }

    /**
     * Creates the pause rule of a live game while the current thread records with a rule source ({@link Recording#setCreatedPauseRules}).
     *
     * @param setup the creation inputs of the game
     * @return the created rule, or {@code null} while the thread does not record or the recording has no rule source
     */
    @Override
    public @Nullable PauseRule createPauseRule(@NotNull GameSetup setup) {
        Recording recording = RECORDINGS.get();
        Supplier<PauseRule> createdPauseRules = recording == null ? null : recording.createdPauseRules;

        return createdPauseRules == null ? null : createdPauseRules.get();
    }
}
