package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.base.file.LocalFile;
import org.fogofwarlabs.sc4j.base.file.LocalFolder;
import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.core.test.TestWorkUtils;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayCommandIds;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayFile;
import org.fogofwarlabs.sc4j.scr.game.frame.GameSpeed;
import org.fogofwarlabs.sc4j.scr.game.session.LiveGame;
import org.fogofwarlabs.sc4j.scr.game.session.setup.MeleeGameSetup;
import org.fogofwarlabs.sc4j.scr.game.test.RunningGameScenario;
import org.fogofwarlabs.sc4j.scr.net.room.ScrGameChat;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;

/**
 * Verifies that the chat of a session sends a typed line as the packet and to the players of its mode, and records the sent lines but no whisper.
 */
@RequiresInstallation
final class SessionChatTest {
    private static final @NotNull String MELEE_MAP = "(2)Bottleneck.scm";
    private static final @NotNull String PLAYER_NAME = "tester";
    private static final @NotNull String PLAYER_RACE = "protoss";
    private static final @NotNull String COMPUTER_RACE = "zerg";

    private static final @NotNull String LINE = "hi";
    private static final byte @NotNull [] CHAT_PACKET = {0, 0, 'h', 'i', 0};
    private static final byte @NotNull [] WHISPER_PACKET = {1, 0, 'h', 'i', 0};
    private static final int @NotNull [] OBSERVER_IDS = {0x80, 0x81, 0x82, 0x83};

    /**
     * Records the last packet and its recipients.
     */
    private static final class RecordingGameChat implements ScrGameChat {
        private final boolean sending;

        private byte @Nullable [] packet;
        private int @Nullable [] playerIds;

        /**
         * Creates a {@link RecordingGameChat} instance.
         *
         * @param sending whether a packet is sent
         */
        private RecordingGameChat(boolean sending) {
            this.sending = sending;

            this.packet    = null;
            this.playerIds = null;
        }

        @Override
        public boolean sendToAll(byte @NotNull [] packet) {
            return this.record(packet, null);
        }

        @Override
        public boolean send(byte @NotNull [] packet, int @NotNull [] playerIds) {
            return this.record(packet, playerIds);
        }

        @Override
        public @NotNull List<@NotNull Message> receive() {
            return List.of();
        }

        @Override
        public int getPlayerCount() {
            return 1;
        }

        private boolean record(byte @NotNull [] packet, int @Nullable [] playerIds) {
            this.packet    = packet;
            this.playerIds = playerIds;

            return this.sending;
        }
    }

    /**
     * Starts the melee game of these tests.
     *
     * @param installation the borrowed installation
     * @return the started session
     * @throws IOException if the map cannot be read
     */
    private static @NotNull ClientSession startGame(@NotNull ScrInstallation installation) throws IOException {
        LocalFile map = LocalFile.of(ExternalInput.INSTALLATION.resolveFile(ExternalInput.MAPS_FOLDER, MELEE_MAP));
        MeleeGameSetup setup = MeleeGameSetup.load(map, PLAYER_NAME, PLAYER_RACE, COMPUTER_RACE, 0, GameSpeed.FASTEST);
        ClientSession session = ClientSession.startMelee(TestWorkUtils.getScope(), LocalFolder.of(ExternalInput.INSTALLATION.getPath()),
                                                         installation, map, setup, ClientSessionScenario.GAME_SEED, null);

        session.getCamera().setViewportSize(RunningGameScenario.VIEWPORT_WIDTH, RunningGameScenario.VIEWPORT_HEIGHT);
        session.startReplay();

        return session;
    }

    /**
     * @return the number of chat lines in the replay the session writes
     */
    private static long countRecordedLines(@NotNull ClientSession session) throws IOException {
        return ReplayFile.parse(session.writeReplay()).getCommands().stream()
                         .filter(command -> command.getTypeId() == ReplayCommandIds.CHAT)
                         .count();
    }


    @Test
    void send_should_choose_the_packet_and_the_recipients_of_the_mode() throws IOException {
        try (ScrInstallation installation = ScrInstallation.open(LocalFolder.of(ExternalInput.INSTALLATION.getPath()), TestWorkUtils.getCompute());
             ClientSession session = startGame(installation)) {
            RecordingGameChat sent = new RecordingGameChat(true);
            LiveGame game = session.getLiveGame();

            Assertions.assertNotNull(game);

            int[] own = {game.getPlayerId(session.getLocalPlayer())};

            session.getChat().setGameChat(sent);
            session.getChat().setRecipient(session.getLocalPlayer());

            session.getChat().send(LINE, ChatPrompt.MODE_ALL);

            Assertions.assertArrayEquals(CHAT_PACKET, sent.packet);
            Assertions.assertNull(sent.playerIds, "the line goes to all players");

            session.getChat().send(LINE, ChatPrompt.MODE_OBSERVERS);

            Assertions.assertArrayEquals(CHAT_PACKET, sent.packet);
            Assertions.assertArrayEquals(OBSERVER_IDS, sent.playerIds);

            session.getChat().send(LINE, ChatPrompt.MODE_RECIPIENT);

            Assertions.assertArrayEquals(WHISPER_PACKET, sent.packet);
            Assertions.assertArrayEquals(own, sent.playerIds);
        }
    }

    @Test
    void send_should_record_only_ordinary_chat_that_was_sent() throws IOException {
        try (ScrInstallation installation = ScrInstallation.open(LocalFolder.of(ExternalInput.INSTALLATION.getPath()), TestWorkUtils.getCompute());
             ClientSession session = startGame(installation)) {
            SessionChat chat = session.getChat();

            session.stepFrame(false);
            chat.setRecipient(session.getLocalPlayer());

            chat.setGameChat(new RecordingGameChat(false));
            chat.send(LINE, ChatPrompt.MODE_ALL);

            Assertions.assertEquals(0, countRecordedLines(session), "a line that was not sent is not recorded");

            chat.setGameChat(new RecordingGameChat(true));
            chat.send(LINE, ChatPrompt.MODE_ALL);
            chat.send(LINE, ChatPrompt.MODE_RECIPIENT);

            Assertions.assertEquals(1, countRecordedLines(session), "a whisper is not recorded");
        }
    }
}
