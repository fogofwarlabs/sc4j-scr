package org.fogofwarlabs.sc4j.scr.game.player;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.system.GameSystem;
import org.fogofwarlabs.sc4j.engine.game.system.SystemKey;
import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.StateHashContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.fogofwarlabs.sc4j.scr.game.state.GameData;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Owns the per-player tables of one game: the player slots, the start locations, relations, upgrades, technology, unit availability, production
 * statistics, unit accounting and the player color rows.
 * <p>
 * The tables other than the slots and start locations are installed by world initialization and stay {@code null} until then. The class also owns the
 * player slot numbers every game package uses.
 * <p>
 * The SC:R game creates its player table with itself, and the engine game registers that instance under {@link #KEY}, so the engine state hash
 * and the state snapshot hold the per-player state through this system.
 */
public final class PlayerTable implements GameSystem, StateHashContributor, SnapshotContributor {
    /**
     * The key of the player table of an SC:R game.
     */
    public static final @NotNull SystemKey<PlayerTable> KEY = SystemKey.of("scr-players", PlayerTable.class);

    /**
     * The number of player slots, including the unused and the neutral slots.
     */
    public static final int PLAYER_SLOTS = 12;
    /**
     * The neutral player slot, the last one.
     */
    public static final int NEUTRAL_PLAYER_ID = 11;
    /**
     * The number of playable player slots ({@code 0}-{@code 7}); slots {@code 8}-{@code 10} are unused and {@link #NEUTRAL_PLAYER_ID} is neutral.
     */
    public static final int PLAYABLE_PLAYER_SLOTS = 8;
    /**
     * The number of forces (teams) of a map.
     */
    public static final int FORCE_COUNT = 4;
    /**
     * The number of the first force; force numbers run from this number to {@link #FORCE_COUNT}.
     */
    public static final int FIRST_FORCE = 1;
    /**
     * The first local slot of an observer, which is also its network player ID; the observer slots follow it.
     */
    public static final int FIRST_OBSERVER_SLOT = 0x80;
    /**
     * The number of observer slots.
     */
    public static final int OBSERVER_SLOTS = 4;

    /**
     * The shift from a bit index to its byte in the per-player bit sets (researching and upgrading bits).
     */
    static final int BIT_SET_BYTE_SHIFT = 3;
    /**
     * The mask of a bit index within its byte in the per-player bit sets.
     */
    static final int BIT_SET_BIT_MASK = Byte.SIZE - 1;

    /**
     * The number of values a start location is written as in the state snapshot.
     */
    private static final int START_LOCATION_VALUES = 3;

    /*
     * Rows of a map's per-player settings section (UPGR and PUPx, PTEC and PTEx), in units of the entry count: the first
     * values of every player, the second values of every player, the default first value, the default second value, then
     * the use-default flags of every player.
     */
    /**
     * The row of the players' second values.
     */
    static final int SETTINGS_PLAYER_SECOND_ROW = PLAYER_SLOTS;
    /**
     * The row of the default first values.
     */
    static final int SETTINGS_DEFAULT_FIRST_ROW = SETTINGS_PLAYER_SECOND_ROW + PLAYER_SLOTS;
    /**
     * The row of the default second values.
     */
    static final int SETTINGS_DEFAULT_SECOND_ROW = SETTINGS_DEFAULT_FIRST_ROW + 1;
    /**
     * The row of the players' use-default flags.
     */
    public static final int SETTINGS_USE_DEFAULT_ROW = SETTINGS_DEFAULT_SECOND_ROW + 1;
    /**
     * The number of rows of the section.
     */
    public static final int SETTINGS_ROWS = SETTINGS_USE_DEFAULT_ROW + PLAYER_SLOTS;


    /**
     * Tests whether a local slot is an observer's.
     *
     * @param slot the local slot
     * @return {@code true} if the slot is one of the {@link #OBSERVER_SLOTS} slots from {@link #FIRST_OBSERVER_SLOT}, {@code false} otherwise
     */
    public static boolean isObserverSlot(int slot) {
        return slot >= FIRST_OBSERVER_SLOT && slot < FIRST_OBSERVER_SLOT + OBSERVER_SLOTS;
    }

    /**
     * Tests whether the local view of a game is a viewer's: the game plays a replay, or the local slot is an observer's
     * ({@link #isObserverSlot}). A viewer's start draws per human, starts on the first human's start location and has the
     * Terran console.
     *
     * @param replayPlayback whether the game plays a replay
     * @param localSlot      the local slot
     * @return {@code true} if the game plays a replay or the local slot is an observer's, {@code false} otherwise
     */
    public static boolean isReplayOrObserver(boolean replayPlayback, int localSlot) {
        return replayPlayback || isObserverSlot(localSlot);
    }


    private final @Nullable GameData gameData;

    private final @Nullable Player @NotNull [] players;
    private final @NotNull List<StartLocation> startLocations;

    /**
     * The engine game of the table, whose relations mirror the player relations ({@link #attach}), or {@code null} before it attaches.
     */
    private @Nullable Game engineGame;

    private @Nullable PlayerRelations playerRelations;
    private @Nullable PlayerUpgrades playerUpgrades;
    private @Nullable PlayerTechnology playerTechnology;
    private @Nullable PlayerUnitAvailability playerUnitAvailability;
    private @Nullable ProductionStatistics productionStatistics;
    private @Nullable UnitAccounting unitAccounting;

    /**
     * The player color rows of the game context, filled on first use ({@link #getPlayerColorRows()}).
     */
    private @Nullable PlayerColorRows playerColorRows;
    /**
     * Whether the first use filled {@link #playerColorRows}, which stays {@code null} if a player's color lies outside the {@code tunit.pcx} rows.
     */
    private boolean playerColorRowsCreated;

    /**
     * The map's {@code COLR} sections that remap the player color rows when they are filled.
     */
    private @NotNull List<byte[]> mapColorSections;
    /**
     * The custom color table the player color rows take when they are filled, or {@code null} for none.
     */
    private byte @Nullable [] customColorTable;

    /**
     * Creates a {@link PlayerTable} instance with empty slots.
     *
     * @param gameData the player color tables, or {@code null} for a world built without game data
     */
    public PlayerTable(@Nullable GameData gameData) {
        this.gameData = gameData;

        this.players        = new Player[PLAYER_SLOTS];
        this.startLocations = new ArrayList<>();

        this.engineGame = null;

        this.playerRelations        = null;
        this.playerUpgrades         = null;
        this.playerTechnology       = null;
        this.playerUnitAvailability = null;
        this.productionStatistics   = null;
        this.unitAccounting         = null;

        this.playerColorRows        = null;
        this.playerColorRowsCreated = false;

        this.mapColorSections = List.of();
        this.customColorTable = null;
    }

    /**
     * @param slotId the slot ID
     * @return the player, or {@code null} if the slot is empty
     */
    public @Nullable Player getPlayer(int slotId) {
        return this.players[slotId];
    }

    /**
     * Returns the player of a slot that must be occupied: every slot of a game created from a setup is.
     *
     * @param slotId the slot ID
     * @return the player
     * @throws IllegalStateException if the slot is empty
     */
    public @NotNull Player requirePlayer(int slotId) {
        Player player = this.players[slotId];

        if (player == null) {
            throw Exceptions.newIllegalStateException("The player slot {0} is empty.", slotId);
        }

        return player;
    }

    /**
     * Sets the player of the given slot.
     *
     * @param slotId the slot ID
     * @param player the player
     */
    public void setPlayer(int slotId, @NotNull Player player) {
        this.players[slotId] = player;
    }

    /**
     * @return the players of the occupied slots in slot order, as an unmodifiable list
     */
    public @NotNull List<Player> getOccupiedPlayers() {
        List<Player> occupiedPlayers = new ArrayList<>();

        for (Player player : this.players) {
            if (player != null) {
                occupiedPlayers.add(player);
            }
        }

        return Collections.unmodifiableList(occupiedPlayers);
    }

    /**
     * @return the start locations in CHK order
     */
    public @NotNull List<StartLocation> getStartLocations() {
        return this.startLocations;
    }

    /**
     * Resolves what this system uses from the game. Called once, after every system exists.
     * <p>
     * Binds the engine game of the table: the engine relations ({@link Game#getRelations()}) mirror the player relations, those installed now and
     * those installed later ({@link #setPlayerRelations}).
     *
     * @param game the game
     */
    @Override
    public void attach(@NotNull Game game) {
        this.engineGame = game;

        PlayerRelations relations = this.playerRelations;

        if (relations != null) {
            relations.setMirror(game);
        }
    }

    /**
     * @return the player relations, or {@code null} before initialization
     */
    public @Nullable PlayerRelations getPlayerRelations() {
        return this.playerRelations;
    }

    /**
     * Returns the player relations of an initialized world.
     *
     * @return the player relations
     * @throws UnsupportedOperationException if the player relations are not initialized
     */
    public @NotNull PlayerRelations requirePlayerRelations() {
        PlayerRelations playerRelations = this.playerRelations;

        if (playerRelations == null) {
            throw Exceptions.newUnsupportedOperationException("The player relations are not initialized.");
        }

        return playerRelations;
    }

    /**
     * Sets the player relations produced by world initialization; with an engine game ({@link #attach}) the engine relations mirror them from now
     * on, and no longer the relations they replace.
     *
     * @param relations the player relations produced by world initialization
     */
    public void setPlayerRelations(@NotNull PlayerRelations relations) {
        PlayerRelations previous = this.playerRelations;

        if (previous != null && previous != relations) {
            previous.setMirror(null);
        }

        this.playerRelations = relations;

        relations.setMirror(this.engineGame);
    }

    /**
     * @return the player upgrade storage, or {@code null} before initialization
     */
    public @Nullable PlayerUpgrades getPlayerUpgrades() {
        return this.playerUpgrades;
    }

    /**
     * Returns the player upgrade storage of an initialized world.
     *
     * @return the player upgrade storage
     * @throws UnsupportedOperationException if the player upgrade storage is not initialized
     */
    public @NotNull PlayerUpgrades requirePlayerUpgrades() {
        PlayerUpgrades playerUpgrades = this.playerUpgrades;

        if (playerUpgrades == null) {
            throw Exceptions.newUnsupportedOperationException("The player upgrade storage is not initialized.");
        }

        return playerUpgrades;
    }

    /**
     * Sets the upgrade storage whose fresh context and game mode have been established.
     *
     * @param upgrades the initialized storage
     * @throws IllegalStateException if upgrade storage is already installed
     */
    public void setPlayerUpgrades(@NotNull PlayerUpgrades upgrades) {
        if (this.playerUpgrades != null) {
            throw Exceptions.newIllegalStateException("Player upgrade storage is already initialized.");
        }

        this.playerUpgrades = upgrades;
    }

    /**
     * @return the player technology storage, or {@code null} before initialization
     */
    public @Nullable PlayerTechnology getPlayerTechnology() {
        return this.playerTechnology;
    }

    /**
     * Returns the player technology storage of an initialized world.
     *
     * @return the player technology storage
     * @throws UnsupportedOperationException if the player technology storage is not initialized
     */
    public @NotNull PlayerTechnology requirePlayerTechnology() {
        PlayerTechnology playerTechnology = this.playerTechnology;

        if (playerTechnology == null) {
            throw Exceptions.newUnsupportedOperationException("The player technology storage is not initialized.");
        }

        return playerTechnology;
    }

    /**
     * Sets the player technology storage for the established game mode; with the accounting installed, the death table is linked to the technology
     * bytes that follow it in the game context.
     *
     * @param technology the initialized storage
     * @throws IllegalStateException if technology storage is already installed
     */
    public void setPlayerTechnology(@NotNull PlayerTechnology technology) {
        if (this.playerTechnology != null) {
            throw Exceptions.newIllegalStateException("Player technology storage is already initialized.");
        }

        this.playerTechnology = technology;

        this.linkDeathTable();
    }

    /**
     * @return the per-player unit availability of a map-settings game, or {@code null} when every unit is allowed
     */
    public @Nullable PlayerUnitAvailability getPlayerUnitAvailability() {
        return this.playerUnitAvailability;
    }

    /**
     * Sets the unit availability loaded from a map-settings game.
     *
     * @param availability the loaded availability
     * @throws IllegalStateException if availability is already installed
     */
    public void setPlayerUnitAvailability(@NotNull PlayerUnitAvailability availability) {
        if (this.playerUnitAvailability != null) {
            throw Exceptions.newIllegalStateException("Player unit availability is already initialized.");
        }

        this.playerUnitAvailability = availability;
    }

    /**
     * @return the production statistics, or {@code null} before initialization
     */
    public @Nullable ProductionStatistics getProductionStatistics() {
        return this.productionStatistics;
    }

    /**
     * Returns the production statistics of an initialized world.
     *
     * @return the production statistics
     * @throws UnsupportedOperationException if the production statistics are not initialized
     */
    public @NotNull ProductionStatistics requireProductionStatistics() {
        ProductionStatistics productionStatistics = this.productionStatistics;

        if (productionStatistics == null) {
            throw Exceptions.newUnsupportedOperationException("The production statistics are not initialized.");
        }

        return productionStatistics;
    }

    /**
     * Sets the production statistics established by world initialization.
     *
     * @param statistics the sample and accumulator storage
     * @throws IllegalStateException if statistics storage is already installed
     */
    public void setProductionStatistics(@NotNull ProductionStatistics statistics) {
        if (this.productionStatistics != null) {
            throw Exceptions.newIllegalStateException("Production statistics are already initialized.");
        }

        this.productionStatistics = statistics;
    }

    /**
     * @return the accounting storage, or {@code null} before context initialization
     */
    public @Nullable UnitAccounting getUnitAccounting() {
        return this.unitAccounting;
    }

    /**
     * Returns the accounting storage of an initialized world.
     *
     * @return the accounting storage
     * @throws UnsupportedOperationException if the unit accounting is not initialized
     */
    public @NotNull UnitAccounting requireUnitAccounting() {
        UnitAccounting unitAccounting = this.unitAccounting;

        if (unitAccounting == null) {
            throw Exceptions.newUnsupportedOperationException("The unit accounting is not initialized.");
        }

        return unitAccounting;
    }

    /**
     * Sets the accounting storage after its game-context initialization is established; with the technology storage installed, the death table is
     * linked to the technology bytes that follow it in the game context.
     *
     * @param accounting the initialized counters
     * @throws IllegalStateException if accounting storage is already installed
     */
    public void setUnitAccounting(@NotNull UnitAccounting accounting) {
        if (this.unitAccounting != null) {
            throw Exceptions.newIllegalStateException("Unit accounting is already initialized.");
        }

        this.unitAccounting = accounting;

        this.linkDeathTable();
    }

    /**
     * Sets the game start inputs of the player color rows: the map's {@code COLR} sections, which remap the rows in order once the players' colors
     * filled them ({@link PlayerColorRows#applyMapColors}), and the game's custom colors ({@link PlayerColorRows#setCustomColors}).
     *
     * @param mapColorSections the {@code COLR} sections in map order
     * @param customColors     the custom color table, or {@code null} for none
     * @throws IllegalStateException if the rows are already filled
     */
    public synchronized void setStartColors(@NotNull List<byte[]> mapColorSections, byte @Nullable [] customColors) {
        if (this.playerColorRowsCreated) {
            throw Exceptions.newIllegalStateException("The player color rows are already filled.");
        }

        this.mapColorSections = List.copyOf(mapColorSections);
        this.customColorTable = customColors;
    }

    /**
     * Returns the player color rows of the game context, filled on first use from the players' colors and the start inputs
     * ({@link #setStartColors}); EUD writes change them and every draw reads them.
     *
     * @return the rows, or {@code null} if a player's color lies outside the {@code tunit.pcx} rows
     * @throws NullPointerException if the rows are not created yet and the table was built without game data
     */
    public synchronized @Nullable PlayerColorRows getPlayerColorRows() {
        if (!this.playerColorRowsCreated) {
            GameData gameData = this.gameData;

            if (gameData == null) {
                throw Exceptions.newNullPointerException("The player table was built without game data.");
            }

            PlayerColorRows rows = PlayerColorRows.create(gameData, this);

            if (rows != null) {
                for (byte[] section : this.mapColorSections) {
                    rows.applyMapColors(section);
                }

                rows.setCustomColors(this.customColorTable);
            }

            this.playerColorRows        = rows;
            this.playerColorRowsCreated = true;
        }

        return this.playerColorRows;
    }

    /**
     * Mixes this part of the simulation state into the hash.
     * <p>
     * Mixes whether the player relations are installed, their state ({@link PlayerRelations#computeStateHash}), then for the upgrades, the unit
     * accounting and the production statistics whether each is installed and its state, then the hashed values of every player slot ({@code -1}
     * for an empty one) and the owner and position of every start location.
     *
     * @param hash the hash being computed
     */
    @Override
    public void contributeStateHash(@NotNull StateHash hash) {
        PlayerRelations relations = this.playerRelations;

        hash.mixBoolean(relations != null);

        if (relations != null) {
            hash.mix(relations.computeStateHash(0));
        }

        PlayerUpgrades upgrades = this.playerUpgrades;

        hash.mixBoolean(upgrades != null);

        if (upgrades != null) {
            hash.mix(upgrades.computeStateHash(0));
        }

        UnitAccounting accounting = this.unitAccounting;

        hash.mixBoolean(accounting != null);

        if (accounting != null) {
            accounting.contributeStateHash(hash);
        }

        ProductionStatistics statistics = this.productionStatistics;

        hash.mixBoolean(statistics != null);

        if (statistics != null) {
            hash.mix(statistics.computeStateHash(0));
        }

        for (int slot = 0; slot < this.players.length; slot++) {
            Player player = this.players[slot];

            if (player == null) {
                hash.mix(-1);
            } else {
                hash.mix(player.getCommandPlayerIndex());

                // Only a slot index other than the record's own slot mixes in.
                if (player.getSlotIndex() != slot) {
                    hash.mix(player.getSlotIndex());
                }

                hash.mix(player.getId());
                hash.mix(player.getType());
                hash.mix(player.getRace());
                hash.mix(player.getTeam());
                hash.mix(player.getVictoryState());
                hash.mix(player.getMinerals());
                hash.mix(player.getGatheredMinerals());
                hash.mix(player.getGatheredGas());
                hash.mix(player.getGas());
            }
        }

        for (StartLocation startLocation : this.startLocations) {
            hash.mix(startLocation.getOwner());
            hash.mix(startLocation.getX());
            hash.mix(startLocation.getY());
        }
    }

    /**
     * Writes this part of the simulation state.
     * <p>
     * Writes every player slot ({@link Player#writeSnapshot}) after whether it is occupied, the start locations, then for the relations, the
     * upgrades (with the expansion BYTE they share with the technology), the technology, the unit availability, the production statistics, the
     * unit accounting and the player color rows whether each is installed and its state. The upgrade, technology, availability, type count, death
     * and kill columns of the content tables are the engine snapshot's own part.
     *
     * @param writer the writer of the snapshot
     */
    @Override
    public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        for (Player player : this.players) {
            if (writer.writePresence(player)) {
                player.writeSnapshot(writer);
            }
        }

        this.writeStartLocations(writer);

        PlayerRelations relations = this.playerRelations;

        if (writer.writePresence(relations)) {
            relations.writeSnapshot(writer);
        }

        PlayerUpgrades upgrades = this.playerUpgrades;

        if (writer.writePresence(upgrades)) {
            writer.writeInt(upgrades.getExpansion().getValue());
        }

        writer.writePresence(this.playerTechnology);
        writer.writePresence(this.playerUnitAvailability);

        ProductionStatistics statistics = this.productionStatistics;

        if (writer.writePresence(statistics)) {
            statistics.writeSnapshot(writer);
        }

        UnitAccounting accounting = this.unitAccounting;

        if (writer.writePresence(accounting)) {
            accounting.writeSnapshot(writer);
        }

        this.writeColorRows(writer);
    }

    /**
     * Reads this part of the simulation state back, replacing the current values.
     * <p>
     * Color rows the snapshot does not hold are created again from the start colors at their next use.
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the snapshot ends early, differs in the occupied slots or installed tables, or its values do not fit the tables
     */
    @Override
    public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        for (int slotId = 0; slotId < PLAYER_SLOTS; slotId++) {
            Player player = this.players[slotId];

            if (reader.readPresence(player, "player slot " + slotId)) {
                player.readSnapshot(reader);
            }
        }

        this.readStartLocations(reader);

        PlayerRelations relations = this.playerRelations;

        if (reader.readPresence(relations, "player relations")) {
            relations.readSnapshot(reader);
        }

        PlayerUpgrades upgrades = this.playerUpgrades;

        if (reader.readPresence(upgrades, "player upgrades")) {
            upgrades.getExpansion().setValue(reader.readInt());
        }

        reader.readPresence(this.playerTechnology, "player technology");
        reader.readPresence(this.playerUnitAvailability, "player unit availability");

        ProductionStatistics statistics = this.productionStatistics;

        if (reader.readPresence(statistics, "production statistics")) {
            statistics.readSnapshot(reader);
        }

        UnitAccounting accounting = this.unitAccounting;

        if (reader.readPresence(accounting, "unit accounting")) {
            accounting.readSnapshot(reader);
        }

        this.readColorRows(reader);
    }

    /**
     * Writes the start locations as {@link #START_LOCATION_VALUES} values each: owner, horizontal and vertical position.
     *
     * @param writer the writer of the snapshot
     */
    private void writeStartLocations(@NotNull StateSnapshotWriter writer) {
        int[] values = new int[this.startLocations.size() * START_LOCATION_VALUES];

        for (int index = 0; index < this.startLocations.size(); index++) {
            StartLocation startLocation = this.startLocations.get(index);
            int offset = index * START_LOCATION_VALUES;

            values[offset]     = startLocation.getOwner();
            values[offset + 1] = startLocation.getX();
            values[offset + 2] = startLocation.getY();
        }

        writer.writeInts(values);
    }

    /**
     * Reads the start locations written by {@link #writeStartLocations}, replacing the current ones.
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the snapshot ends early or the values are no whole number of start locations
     */
    private void readStartLocations(@NotNull StateSnapshotReader reader) throws IOException {
        int[] values = reader.readIntArray();

        if (values.length % START_LOCATION_VALUES != 0) {
            throw Exceptions.newIOException("The state snapshot holds start locations of {0} values.", values.length);
        }

        this.startLocations.clear();

        for (int offset = 0; offset < values.length; offset += START_LOCATION_VALUES) {
            this.startLocations.add(new StartLocation(values[offset], values[offset + 1], values[offset + 2]));
        }
    }

    /**
     * Writes whether the player color rows are filled, then the rows.
     *
     * @param writer the writer of the snapshot
     */
    private synchronized void writeColorRows(@NotNull StateSnapshotWriter writer) {
        PlayerColorRows rows = this.playerColorRowsCreated ? this.playerColorRows : null;

        if (writer.writePresence(rows)) {
            rows.writeSnapshot(writer);
        }
    }

    /**
     * Reads the player color rows written by {@link #writeColorRows}: into the rows, created from the start colors if they are not yet, or the
     * rows are dropped to be created again at their next use.
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the snapshot ends early, holds rows the game cannot create or holds rows of another size
     */
    private synchronized void readColorRows(@NotNull StateSnapshotReader reader) throws IOException {
        if (!reader.readBoolean()) {
            this.playerColorRows        = null;
            this.playerColorRowsCreated = false;

            return;
        }

        PlayerColorRows rows = this.getPlayerColorRows();

        if (rows == null) {
            throw Exceptions.newIOException("The state snapshot holds player color rows, which the game cannot create.");
        }

        rows.readSnapshot(reader);
    }

    /**
     * Links the death table to the classic technology availability bytes that follow it in the game context, once both the accounting and the
     * technology storage are installed.
     */
    private void linkDeathTable() {
        UnitAccounting accounting = this.unitAccounting;
        PlayerTechnology technology = this.playerTechnology;

        if (accounting != null && technology != null) {
            accounting.getScores().getDeathTable().setSuccessor(technology);
        }
    }
}
