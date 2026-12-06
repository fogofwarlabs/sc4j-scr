package org.fogofwarlabs.sc4j.scr.client.ui;

import org.fogofwarlabs.sc4j.scr.client.world.ScrGameView;
import org.fogofwarlabs.sc4j.scr.game.player.Player;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerColorRows;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerRelations;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.state.GameData;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitCreationContext;
import org.fogofwarlabs.sc4j.scr.render.ui.InterfaceAssets;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.function.IntUnaryOperator;

/**
 * Resolves the color a player is shown in: its player color, the same in the unit wireframes, the observer panels and the dialogs, and the color
 * of its leaderboard box; under the player color mode ({@link PlayerColorMode}) the color of its units, its chat name, its minimap pings and its
 * replay wireframe.
 */
public final class PlayerColorUtils {
    /**
     * The color IDs whose rows show the players in {@link PlayerColorMode#ALLY_COLORS}: the local player teal, its allies yellow and the other
     * players red.
     */
    private static final int OWN_COLOR_ID = 2;
    private static final int ALLY_COLOR_ID = 7;
    private static final int ENEMY_COLOR_ID = 0;
    /**
     * The local player of a game without unit creation inputs, which matches no player.
     */
    private static final int NO_LOCAL_PLAYER = -1;

    /**
     * Team colors indexed by team minus one, with the last entry used for team zero: the standard colors of color IDs {@code 0..7}.
     */
    private static final int @NotNull [] TEAM_COLORS = {0xF40404FF, 0x0C48CCFF, 0x2CB494FF, 0x88409CFF,
                                                        0xF88C14FF, 0x703014FF, 0xCCE0D0FF, 0xFCFC38FF};

    /**
     * Returns the color a player is shown in ({@link PlayerColorRows#getPlayerColor}): its custom color when the game keeps its custom colors,
     * otherwise the tileset palette entry of its color row's first byte; without color rows (a color past the {@code tunit.pcx} rows), its color's
     * minimap color.
     *
     * @param players the player table
     * @param assets  the tileset interface assets
     * @param player  the player slot
     * @return the packed {@code 0xRRGGBBAA} color
     */
    public static int getPlayerColor(@NotNull PlayerTable players, @NotNull InterfaceAssets assets, int player) {
        boolean slot = player >= 0 && player < PlayerTable.PLAYER_SLOTS;
        PlayerColorRows rows = slot ? players.getPlayerColorRows() : null;

        if (rows != null) {
            return rows.getPlayerColor(player, assets::getPaletteColor);
        }

        Player record = slot ? players.getPlayer(player) : null;

        return assets.getMinimapPlayerColor(record != null ? record.getColor() : player);
    }

    /**
     * Returns the palette color of a player's minimap index, ignoring custom colors; without color rows, the minimap color of its color.
     *
     * @param players the player table
     * @param assets  the tileset interface assets
     * @param player  the player slot
     * @return the packed {@code 0xRRGGBBAA} color
     */
    public static int getMinimapIndexColor(@NotNull PlayerTable players, @NotNull InterfaceAssets assets, int player) {
        boolean slot = player >= 0 && player < PlayerTable.PLAYER_SLOTS;
        PlayerColorRows rows = slot ? players.getPlayerColorRows() : null;

        if (rows != null) {
            return assets.getPaletteColor(rows.getMinimapColor(player));
        }

        Player record = slot ? players.getPlayer(player) : null;

        return assets.getMinimapPlayerColor(record != null ? record.getColor() : player);
    }

    /**
     * Returns the color a player is shown in under a player color mode, with the local player and the replay or observer view of the game view;
     * without color rows, its player color ({@link #getPlayerColor}).
     *
     * @param view      the game view
     * @param assets    the tileset interface assets
     * @param colorMode the player color mode ({@link PlayerColorMode#getMode})
     * @param player    the player slot
     * @return the packed {@code 0xRRGGBBAA} color
     */
    public static int getShownColor(@NotNull ScrGameView view, @NotNull InterfaceAssets assets, int colorMode, int player) {
        PlayerTable players = view.getPlayerTable();
        PlayerColorRows rows = player >= 0 && player < PlayerTable.PLAYER_SLOTS ? players.getPlayerColorRows() : null;

        if (rows == null) {
            return getPlayerColor(players, assets, player);
        }

        UnitCreationContext creation = view.getUnitSystem().getUnitCreationContext();
        int localPlayer = creation != null ? creation.getLocalPlayer() : NO_LOCAL_PLAYER;

        return getShownColor(players, rows, assets::getPaletteColor, colorMode, view.getLocalVision().isReplayOrObserver(), localPlayer, player);
    }

    /**
     * Returns the color a player is shown in under a player color mode.
     * <p>
     * In {@link PlayerColorMode#ALLY_COLORS} a replay or an observer shows the player's team color ({@link #getTeamColor}); in play the local
     * player takes color ID {@code 2}, a player its alliance byte from the local player marks as allied color ID {@code 7}, every other player color
     * ID {@code 0}, and the color is the palette entry of the first byte of the row of the first playable slot whose color is that ID; with no such
     * slot the color ID itself names the row. Custom colors do not apply. The other modes show the player color
     * ({@link PlayerColorRows#getPlayerColor}).
     *
     * @param players          the player table
     * @param rows             the player color rows of the table
     * @param palette          the packed {@code 0xRRGGBBAA} color of a palette index
     * @param colorMode        the player color mode ({@link PlayerColorMode#getMode})
     * @param replayOrObserver whether the local view is a replay or an observer's
     * @param localPlayer      the local player, or {@code -1} for none
     * @param player           the player slot
     * @return the packed {@code 0xRRGGBBAA} color
     */
    public static int getShownColor(@NotNull PlayerTable players, @NotNull PlayerColorRows rows, @NotNull IntUnaryOperator palette,
                                    int colorMode, boolean replayOrObserver, int localPlayer, int player) {
        if (colorMode != PlayerColorMode.ALLY_COLORS) {
            return rows.getPlayerColor(player, palette);
        }

        if (replayOrObserver) {
            return getTeamColor(players.getPlayer(player));
        }

        return palette.applyAsInt(rows.getUnitColor(findAllyColorRow(players, localPlayer, player), 0));
    }

    /**
     * Copies the unit color rows the player slots are shown with under a player color mode: the rows the classic graphics remap a player's units
     * with.
     * <p>
     * In {@link PlayerColorMode#ALLY_COLORS} in play each player takes the row whose first byte gives its color of {@link #getShownColor}; a replay
     * or an observer shows each player with the {@code tunit.pcx} row of its team color ID ({@link #getTeamColorId}), whose standard color is the
     * team color. The other modes, and a team color ID past the color tables, keep the player's own row.
     *
     * @param players          the player table
     * @param rows             the player color rows of the table, which stay unchanged
     * @param colorTables      the {@code tunit.pcx} rows by color ID ({@link GameData#getPlayerColorTables})
     * @param colorMode        the player color mode ({@link PlayerColorMode#getMode})
     * @param replayOrObserver whether the local view is a replay or an observer's
     * @param localPlayer      the local player, or {@code -1} for none
     * @param destination      the array receiving the {@link PlayerColorRows#UNIT_ROW} palette indices of every player slot
     */
    public static void copyShownRows(@NotNull PlayerTable players, @NotNull PlayerColorRows rows, int @NotNull [] @NotNull [] colorTables,
                                     int colorMode, boolean replayOrObserver, int localPlayer,
                                     byte @NotNull [] destination) {
        rows.copyUnitRows(destination);

        if (colorMode != PlayerColorMode.ALLY_COLORS) {
            return;
        }

        for (int player = 0; player < PlayerTable.PLAYER_SLOTS; player++) {
            int offset = player * PlayerColorRows.UNIT_ROW;

            if (!replayOrObserver) {
                int row = findAllyColorRow(players, localPlayer, player);

                for (int index = 0; index < PlayerColorRows.UNIT_ROW; index++) {
                    destination[offset + index] = (byte) rows.getUnitColor(row, index);
                }

                continue;
            }

            int colorId = getTeamColorId(players.getPlayer(player));

            if (colorId >= colorTables.length) {
                continue;
            }

            for (int index = 0; index < PlayerColorRows.UNIT_ROW; index++) {
                destination[offset + index] = (byte) colorTables[colorId][index];
            }
        }
    }

    /**
     * Finds the slot whose color row shows a player in {@link PlayerColorMode#ALLY_COLORS} in play: the local player takes color ID {@code 2}, a
     * player its alliance byte from the local player marks as allied color ID {@code 7}, every other player color ID {@code 0}, and the row is the
     * first playable slot whose color is that ID; with no such slot the color ID itself names the row.
     *
     * @param players     the player table
     * @param localPlayer the local player, or {@code -1} for none
     * @param player      the player slot
     * @return the player slot of the row
     */
    private static int findAllyColorRow(@NotNull PlayerTable players, int localPlayer, int player) {
        PlayerRelations relations = players.getPlayerRelations();
        boolean allied = relations != null && localPlayer >= 0 && localPlayer < PlayerTable.PLAYER_SLOTS &&
                         relations.getAlliance(localPlayer, player) != 0;
        int colorId = player == localPlayer ? OWN_COLOR_ID : allied ? ALLY_COLOR_ID : ENEMY_COLOR_ID;

        for (int slot = 0; slot < PlayerTable.PLAYABLE_PLAYER_SLOTS; slot++) {
            Player record = players.getPlayer(slot);

            if (record != null && record.getColor() == colorId) {
                return slot;
            }
        }

        return colorId;
    }

    /**
     * Returns the team color of a player: the color of its team, or the last color for team {@code 0} and a missing player.
     *
     * @param player the player, or {@code null}
     * @return the packed opaque {@code 0xRRGGBBAA} color
     */
    public static int getTeamColor(@Nullable Player player) {
        return TEAM_COLORS[getTeamColorId(player)];
    }

    /**
     * Returns the color ID whose standard color is a player's team color: its team minus one, or the last team color ID for team {@code 0} and a
     * missing player.
     *
     * @param player the player, or {@code null}
     * @return the color ID {@code 0..7}
     */
    public static int getTeamColorId(@Nullable Player player) {
        int team = player != null ? player.getTeam() : 0;

        return team == 0 ? TEAM_COLORS.length - 1 : Math.clamp(team - 1, 0, TEAM_COLORS.length - 1);
    }

    private PlayerColorUtils() {
    }
}
