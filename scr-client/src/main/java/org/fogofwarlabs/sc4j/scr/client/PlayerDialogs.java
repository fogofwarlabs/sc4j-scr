package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.scr.client.ui.console.ConsoleView;
import org.fogofwarlabs.sc4j.scr.client.ui.menu.AllianceDialog;
import org.fogofwarlabs.sc4j.scr.client.ui.menu.VisionDialog;
import org.fogofwarlabs.sc4j.scr.client.ui.text.GluText;
import org.fogofwarlabs.sc4j.scr.content.ScrRaceIds;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayHeader;
import org.fogofwarlabs.sc4j.scr.game.player.Player;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTypes;
import org.fogofwarlabs.sc4j.scr.game.session.ShuffleUtils;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;

/**
 * Opens the console dialogs about the players of the loaded game: the vision dialog of a replay, and the alliance and messaging dialogs of a
 * network game.
 */
final class PlayerDialogs {
    private final @NotNull ClientGames games;

    /**
     * Creates a {@link PlayerDialogs} instance.
     *
     * @param games the client's loaded game, whose console view shows the dialogs
     */
    PlayerDialogs(@NotNull ClientGames games) {
        this.games = games;
    }

    /**
     * Opens the replay vision dialog with the replay's human and computer players (slots {@code 0..7}).
     */
    void openVision() {
        ConsoleView console = this.games.findConsoleView();
        ClientSession current = this.games.findSession();

        if (console == null || current == null || !current.isPlaybackRequested()) {
            return;
        }

        List<VisionDialog.Row> rows = new ArrayList<>();
        GluText glueText = console.getGluText();
        String[] tags = {"tag_zerg", "tag_terran", "tag_protoss"};

        for (ReplayHeader.ReplayPlayer player : current.getReplay().getHeader().getPlayers()) {
            if (player.getSlotId() >= PlayerTable.PLAYABLE_PLAYER_SLOTS || player.getType() == PlayerTypes.NONE || player.getName().isEmpty()) {
                continue;
            }

            Player record = current.getView().getPlayerTable().getPlayer(player.getSlotId());
            int race = record != null ? record.getRace() : player.getRace();
            String tag = glueText == null ? "" : glueText.get(race >= 0 && race < ScrRaceIds.PLAYABLE_COUNT ? tags[race] : "tag_random");

            rows.add(new VisionDialog.Row(player.getSlotId(), "[" + tag + "] " + player.getName(),
                                          console.getPlayerColor(current.getView().getPlayerTable(), player.getSlotId())));
        }

        List<VisionDialog.Row> shuffled = ShuffleUtils.shuffle(rows, (int) current.getReplay().getHeader().getRandomSeed(),
                                                               current.getPresentation().getRuntimeRandom());

        console.getVisionDialog().open(shuffled, current.getView().getLocalVision());
    }

    /**
     * Opens diplomacy rows for the active network players, using game-seeded order and the team and computer restrictions. An observer, which
     * holds no player record, has no diplomacy.
     */
    void openAlliances() {
        ConsoleView console = this.games.findConsoleView();
        ClientSession current = this.games.findSession();

        if (current == null || !current.isNetworkGame() || current.isLocalObserver() || console == null) {
            return;
        }

        int local = current.getLocalPlayer();
        boolean allies = current.areAlliancesAllowed();
        boolean team = current.isTeamGame();
        List<VisionDialog.Row> players = new ArrayList<>();

        for (int slot : current.getActivePlayers()) {
            players.add(new VisionDialog.Row(slot, current.getPlayerName(slot),
                                             console.getPlayerColor(current.getView().getPlayerTable(), slot)));
        }

        List<AllianceDialog.Row> rows = new ArrayList<>();

        for (VisionDialog.Row player : ShuffleUtils.shuffle(players, current.getGameSeed(), current.getPresentation().getRuntimeRandom())) {
            int slot = player.getPlayer();
            boolean boxes = team ? current.getPlayerForce(slot) != current.getPlayerForce(local) : slot != local;
            boolean computer = current.getPlayerType(slot) == PlayerTypes.COMPUTER;
            boolean visionAllowed = current.getPresentation().getPlayerDeparture().canShareVision(local, slot);

            rows.add(new AllianceDialog.Row(player, boxes, allies && !computer, !computer && visionAllowed));
        }

        console.getAllianceDialog().open(rows, current.getLocalAlliances(), current.getLocalSharedVision(), local, allies);
    }

    /**
     * Opens network messaging recipients in reverse shuffled order, excluding computers and the local player.
     */
    void openMessaging() {
        ConsoleView console = this.games.findConsoleView();
        ClientSession current = this.games.findSession();

        if (current == null || !current.isNetworkGame() || console == null) {
            return;
        }

        int local = current.getLocalPlayer();
        List<VisionDialog.Row> players = new ArrayList<>();
        boolean team = current.isTeamGame();

        for (int slot : current.getActivePlayers()) {
            players.add(new VisionDialog.Row(slot, current.getPlayerName(slot)));
        }

        List<VisionDialog.Row> listed = new ArrayList<>();
        List<VisionDialog.Row> shuffled = ShuffleUtils.shuffle(players, current.getGameSeed(), current.getPresentation().getRuntimeRandom());

        for (int index = shuffled.size() - 1; index >= 0; index--) {
            int slot = shuffled.get(index).getPlayer();

            if (current.getPlayerType(slot) == PlayerTypes.COMPUTER || slot == local) {
                continue;
            }

            if (team) {
                int force = current.getPlayerForce(slot);

                listed.add(new VisionDialog.Row(force, current.getForceDisplayName(force)));
            } else {
                listed.add(shuffled.get(index));
            }
        }

        console.getMessagingDialog().open(current.getChat().getRecipient(), listed, current.areAlliancesAllowed(), current.isLocalObserver());
    }
}
