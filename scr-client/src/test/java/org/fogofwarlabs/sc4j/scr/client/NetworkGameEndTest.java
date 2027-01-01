package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.base.file.LocalFile;
import org.fogofwarlabs.sc4j.base.file.LocalFolder;
import org.fogofwarlabs.sc4j.engine.lockstep.*;
import org.fogofwarlabs.sc4j.engine.session.*;
import org.fogofwarlabs.sc4j.scr.content.ScrRaceIds;
import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.core.test.TestWorkUtils;
import org.fogofwarlabs.sc4j.scr.data.format.chk.ChkFile;
import org.fogofwarlabs.sc4j.scr.data.format.mpq.MpqArchive;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayCommandIds;
import org.fogofwarlabs.sc4j.scr.game.frame.GameSpeed;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.session.LiveGame;
import org.fogofwarlabs.sc4j.scr.game.session.NetworkPeerUtils;
import org.fogofwarlabs.sc4j.scr.game.session.setup.GameTemplate;
import org.fogofwarlabs.sc4j.scr.game.session.setup.LobbyResolution;
import org.fogofwarlabs.sc4j.scr.game.session.setup.MeleeGameSetup;
import org.fogofwarlabs.sc4j.scr.game.state.GameEnd;
import org.fogofwarlabs.sc4j.scr.game.test.RunningGameScenario;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Verifies the departures and the end of a native network game on a {@link GameStage}: each player that departs is reported once, and a client that
 * the others dropped ends its game as dropped.
 */
@RequiresInstallation
final class NetworkGameEndTest {
    private static final @NotNull String MAP_FILE = "(4)Blood Bath.scm";

    private static final int LOCAL_PLAYER = 0;
    private static final int DEPARTING_PLAYER = 1;
    private static final int REMAINING_PLAYER = 2;
    private static final int PLAYERS = 3;
    private static final int MELEE_FORCE = 1;
    private static final int GAME_SEED = 0x1234;

    private static final int TURNS_IN_TRANSIT = 3;
    private static final int DEPARTURE_TURN = 20;
    private static final int LAST_TURN = 40;
    private static final int STEP_LIMIT = 200;

    private static final LobbyResolution.@NotNull Options MELEE = new LobbyResolution.Options(true, false, 0, true, false);

    /**
     * Returns the local turns with Keep Alive turns of the other players. One of the others departs at {@link #DEPARTURE_TURN}, which each later
     * receive reports again, and after {@link #LAST_TURN} the local player leaves with a reason.
     */
    private static final class ScriptedTransport implements LockstepTransport {
        private final @NotNull DepartureReason localReason;

        private final @NotNull List<byte @NotNull []> sent;
        private int received;

        private ScriptedTransport(@NotNull DepartureReason localReason) {
            this.localReason = localReason;

            this.sent     = new ArrayList<>();
            this.received = 0;
        }

        /**
         * @return the local turns sent and not yet received back
         */
        @Override
        public int getTurnsInTransit() {
            return this.sent.size() - this.received;
        }

        /**
         * @return the local participant's departure once the session ended for it, or {@code null} while it takes part
         */
        @Override
        public @Nullable PeerDeparture findLocalDeparture() {
            return this.received < LAST_TURN
                   ? null
                   : new PeerDeparture(NetworkPeerUtils.getPeer(LOCAL_PLAYER), DepartureKind.LEFT, this.localReason);
        }

        /**
         * Sends the local participant's next turn. The transport copies the bytes; the caller may reuse the array.
         *
         * @param turn the turn bytes
         */
        @Override
        public void sendTurn(byte @NotNull [] turn) {
            this.sent.add(turn);
        }

        /**
         * Takes the next turn of every participant once all of them arrived. The list and its turns stay valid until the next receive.
         *
         * @return the participants' turns in execution order, or {@code null} while a participant's turn is missing
         */
        @Override
        public @Nullable List<@NotNull PeerTurn> receiveTurns() {
            if (this.received >= this.sent.size() || this.received >= LAST_TURN) {
                return null;
            }

            byte[] turn = this.sent.get(this.received++);
            List<PeerTurn> turns = new ArrayList<>();

            turns.add(new PeerTurn(NetworkPeerUtils.getPeer(REMAINING_PLAYER), new byte[]{ReplayCommandIds.KEEP_ALIVE}));

            if (this.received < DEPARTURE_TURN) {
                turns.add(new PeerTurn(NetworkPeerUtils.getPeer(DEPARTING_PLAYER), new byte[]{ReplayCommandIds.KEEP_ALIVE}));
            }

            turns.add(new PeerTurn(NetworkPeerUtils.getPeer(LOCAL_PLAYER), turn));

            return turns;
        }

        /**
         * Takes the departures reported by the receives since the previous call. A departure is reported at the first receive without a turn of
         * the participant, the same turn step on every machine.
         *
         * @return the departures in the order of the receives, the participants' execution order within one receive; empty if there is none
         */
        @Override
        public @NotNull List<@NotNull PeerDeparture> takeDepartures() {
            return this.received < DEPARTURE_TURN
                   ? List.of()
                   : List.of(new PeerDeparture(NetworkPeerUtils.getPeer(DEPARTING_PLAYER), DepartureKind.DROPPED, LiveGame.DROP_REASON));
        }
    }

    /**
     * Records the departures that the stage reports.
     */
    private static final class DepartureRecorder implements GameStageListener {
        private final @NotNull List<@NotNull PeerDeparture> departures;

        private DepartureRecorder() {
            this.departures = new ArrayList<>();
        }

        /**
         * Called once for each other participant of the shown network game that departed ({@link NetworkEvents#onDeparture}). The departure of the local
         * participant is not reported.
         *
         * @param departure the departure
         * @param tick      the tick about to run, the same on every machine
         */
        @Override
        public void onDeparted(@NotNull PeerDeparture departure, int tick) {
            this.departures.add(departure);
        }
    }

    private static LobbyResolution.@NotNull Table createTable() {
        LobbyResolution.Table table = new LobbyResolution.Table();

        for (int slot = 0; slot < PlayerTable.PLAYABLE_PLAYER_SLOTS; slot++) {
            table.type[slot]         = LobbyResolution.TYPE_CLOSED;
            table.templateType[slot] = LobbyResolution.TYPE_OPEN;
            table.savedType[slot]    = LobbyResolution.TYPE_OPEN;
            table.race[slot]         = ScrRaceIds.TERRAN;
            table.templateRace[slot] = ScrRaceIds.TERRAN;
            table.team[slot]         = MELEE_FORCE;
            table.templateTeam[slot] = MELEE_FORCE;
            table.lobbyColor[slot]   = slot;
        }

        for (int player = 0; player < PLAYERS; player++) {
            table.playerId[player] = player;
            table.type[player]     = MeleeGameSetup.TYPE_HUMAN;
            table.name[player]     = "player" + player;
        }

        return table;
    }


    @Test
    void a_client_that_the_others_dropped_ends_its_game_as_dropped() throws IOException {
        this.assertEnd(LiveGame.DROP_REASON, SimulationEnd.DROPPED_REASON);
    }

    @Test
    void a_client_that_left_the_network_game_does_not_end_it_as_dropped() throws IOException {
        this.assertEnd(DepartureReason.LEAVE, SimulationEnd.LEFT_REASON);
    }

    /**
     * Plays a game that the local player leaves with a reason and checks its departures and its end on the stage.
     */
    private void assertEnd(@NotNull DepartureReason localReason, @NotNull String expectedEnd) throws IOException {
        LocalFolder gameDirectory = LocalFolder.of(ExternalInput.INSTALLATION.getPath());
        Path mapPath = ExternalInput.INSTALLATION.resolveFile(ExternalInput.MAPS_FOLDER, MAP_FILE);
        byte[] mapData = MpqArchive.open(LocalFile.of(mapPath)).readFile(ChkFile.ARCHIVE_ENTRY);
        MeleeGameSetup setup = MeleeGameSetup.createNetwork(mapData, "player0", createTable(), MELEE, GameTemplate.MELEE, GameSpeed.FASTEST, true);
        ScriptedTransport transport = new ScriptedTransport(localReason);

        try (ScrInstallation installation = ScrInstallation.open(gameDirectory, TestWorkUtils.getCompute());
             ClientSession session = ClientSession.startNetwork(TestWorkUtils.getScope(), gameDirectory, installation, LocalFile.of(mapPath), setup,
                                                                GAME_SEED, LOCAL_PLAYER, transport, TURNS_IN_TRANSIT, null)) {
            GameStage stage = new GameStage();
            DepartureRecorder recorder = new DepartureRecorder();

            session.getCamera().setViewportSize(RunningGameScenario.VIEWPORT_WIDTH, RunningGameScenario.VIEWPORT_HEIGHT);
            session.startReplay();
            stage.addListener(recorder);

            GameSession gameSession = session.getGameSession();

            Assertions.assertNotNull(gameSession);
            Assertions.assertNotNull(session.findActivePacer());
            Assertions.assertEquals(GameSession.Kind.NETWORK, gameSession.getKind());

            stage.show(gameSession, session.findActivePacer());

            for (int step = 0; step < STEP_LIMIT && session.getEnd() == null; step++) {
                stage.beginUpdate();
                session.stepFrame(false);
                stage.endUpdate();
            }

            Assertions.assertEquals(GameEnd.LEFT_NETWORK, session.getEnd());

            stage.leave();

            SimulationEnd end = stage.findEnd();

            Assertions.assertNotNull(end);
            Assertions.assertEquals(expectedEnd, end.getReason());
            Assertions.assertEquals(1, recorder.departures.size(), "the departure of the other player is reported once, that of the local one never");
            Assertions.assertEquals(NetworkPeerUtils.getPeer(DEPARTING_PLAYER), recorder.departures.getFirst().getPeer());
        }
    }
}
