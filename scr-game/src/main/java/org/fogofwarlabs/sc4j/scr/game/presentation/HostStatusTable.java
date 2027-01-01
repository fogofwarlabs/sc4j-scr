package org.fogofwarlabs.sc4j.scr.game.presentation;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.fogofwarlabs.sc4j.scr.content.ScrUnitIds;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Holds the status panel table of a game: for each unit type a unit ID, a check function and a draw function ({@link StatusFunction}). The
 * status panel shows the selected unit with the draw function of its type, again when the check function of its type finds a change.
 * <p>
 * A game starts with the default table. Only the EUD emulation changes it, and its region writes the table in the state hash and the state
 * snapshot ({@link #contributeStateHash}, {@link #writeSnapshot}).
 */
public final class HostStatusTable implements SnapshotContributor {
    /**
     * The number of rows, one for each unit type.
     */
    public static final int ROW_COUNT = ScrUnitIds.NONE;

    /**
     * Returns the unit ID of a row of the default table: the unit type of the row, except for eight rows with ID {@code 0}.
     *
     * @param unitId the unit type of the row
     * @return the unit ID
     */
    private static int getDefaultUnitId(int unitId) {
        return switch (unitId) {
            case ScrUnitIds.SPECIAL_CARGO_SHIP, ScrUnitIds.SPECIAL_MERCENARY_GUNSHIP, ScrUnitIds.UNUSED_PROTOSS2, ScrUnitIds.UNUSED_ZERG_MARKER,
                 ScrUnitIds.UNUSED_TERRAN_MARKER, ScrUnitIds.UNUSED_PROTOSS_MARKER, ScrUnitIds.SPELL_DARK_SWARM,
                 ScrUnitIds.SPECIAL_START_LOCATION -> 0;
            default -> unitId;
        };
    }

    /**
     * Returns the check function of a row of the default table.
     *
     * @param unitId the unit type of the row
     * @return the check function
     */
    private static @NotNull StatusFunction getDefaultCheckFunction(int unitId) {
        return switch (unitId) {
            case ScrUnitIds.PROTOSS_SCARAB, ScrUnitIds.SPECIAL_MAP_REVEALER, ScrUnitIds.UNUSED_TERRAN1,
                 ScrUnitIds.UNUSED_ZERG2 -> StatusFunction.CHECK_UNIT;
            case ScrUnitIds.UNUSED_PROTOSS1 -> StatusFunction.CHECK_BUILDING;
            default -> switch (getDefaultDrawFunction(unitId)) {
                case DRAW_ITEM -> StatusFunction.CHECK_ITEM;
                case DRAW_EGG -> StatusFunction.CHECK_EGG;
                case DRAW_ARCHON -> StatusFunction.CHECK_ARCHON;
                case DRAW_HANGAR -> StatusFunction.CHECK_HANGAR;
                case DRAW_BUILDING -> StatusFunction.CHECK_BUILDING;
                case DRAW_TRANSPORT -> StatusFunction.CHECK_TRANSPORT;
                case DRAW_OVERLORD -> StatusFunction.CHECK_OVERLORD;
                case DRAW_UNIT -> StatusFunction.CHECK_UNIT;
                default -> StatusFunction.CHECK_NAME;
            };
        };
    }

    /**
     * Returns the draw function of a row of the default table.
     *
     * @param unitId the unit type of the row
     * @return the draw function
     */
    private static @NotNull StatusFunction getDefaultDrawFunction(int unitId) {
        return switch (unitId) {
            case ScrUnitIds.ZERG_OVERLORD, ScrUnitIds.HERO_YGGDRASILL -> StatusFunction.DRAW_OVERLORD;
            case ScrUnitIds.TERRAN_DROPSHIP, ScrUnitIds.PROTOSS_SHUTTLE, ScrUnitIds.TERRAN_BUNKER -> StatusFunction.DRAW_TRANSPORT;
            case ScrUnitIds.PROTOSS_CARRIER, ScrUnitIds.HERO_WARBRINGER, ScrUnitIds.HERO_GANTRITHOR,
                 ScrUnitIds.PROTOSS_REAVER -> StatusFunction.DRAW_HANGAR;
            case ScrUnitIds.ZERG_EGG, ScrUnitIds.ZERG_COCOON, ScrUnitIds.ZERG_LURKER_EGG -> StatusFunction.DRAW_EGG;
            case ScrUnitIds.PROTOSS_DARK_ARCHON, ScrUnitIds.PROTOSS_ARCHON -> StatusFunction.DRAW_ARCHON;
            case ScrUnitIds.TERRAN_VULTURE_SPIDER_MINE, ScrUnitIds.POWERUP_URAJ_CRYSTAL, ScrUnitIds.POWERUP_KHALIS_CRYSTAL,
                 ScrUnitIds.SPECIAL_FLOOR_MISSILE_TRAP, ScrUnitIds.SPECIAL_FLOOR_GUN_TRAP, ScrUnitIds.SPECIAL_WALL_MISSILE_TRAP,
                 ScrUnitIds.SPECIAL_WALL_FLAME_TRAP, ScrUnitIds.SPECIAL_RIGHT_WALL_MISSILE_TRAP, ScrUnitIds.SPECIAL_RIGHT_WALL_FLAME_TRAP,
                 ScrUnitIds.POWERUP_FLAG, ScrUnitIds.POWERUP_YOUNG_CHRYSALIS, ScrUnitIds.POWERUP_PSI_EMITTER, ScrUnitIds.POWERUP_DATA_DISK,
                 ScrUnitIds.POWERUP_KHAYDARIN_CRYSTAL, ScrUnitIds.POWERUP_MINERAL_CLUSTER_TYPE_1, ScrUnitIds.POWERUP_MINERAL_CLUSTER_TYPE_2,
                 ScrUnitIds.POWERUP_PROTOSS_GAS_ORB_TYPE_1, ScrUnitIds.POWERUP_PROTOSS_GAS_ORB_TYPE_2, ScrUnitIds.POWERUP_ZERG_GAS_SAC_TYPE_1,
                 ScrUnitIds.POWERUP_ZERG_GAS_SAC_TYPE_2, ScrUnitIds.POWERUP_TERRAN_GAS_TANK_TYPE_1,
                 ScrUnitIds.POWERUP_TERRAN_GAS_TANK_TYPE_2 -> StatusFunction.DRAW_ITEM;
            case ScrUnitIds.TERRAN_GOLIATH_TURRET, ScrUnitIds.TERRAN_NUCLEAR_MISSILE, ScrUnitIds.HERO_ALAN_SCHEZAR_TURRET,
                 ScrUnitIds.SPELL_SCANNER_SWEEP, ScrUnitIds.SPECIAL_CARGO_SHIP, ScrUnitIds.SPECIAL_MERCENARY_GUNSHIP, ScrUnitIds.SPELL_DISRUPTION_WEB,
                 ScrUnitIds.UNUSED_ZERG_MARKER, ScrUnitIds.UNUSED_TERRAN_MARKER, ScrUnitIds.UNUSED_PROTOSS_MARKER, ScrUnitIds.SPECIAL_FLOOR_HATCH,
                 ScrUnitIds.SPECIAL_UPPER_LEVEL_DOOR, ScrUnitIds.SPECIAL_RIGHT_UPPER_LEVEL_DOOR, ScrUnitIds.SPECIAL_PIT_DOOR,
                 ScrUnitIds.SPECIAL_RIGHT_PIT_DOOR, ScrUnitIds.PROTOSS_SCARAB, ScrUnitIds.SPECIAL_MAP_REVEALER, ScrUnitIds.UNUSED_TERRAN1,
                 ScrUnitIds.UNUSED_ZERG2, ScrUnitIds.UNUSED_PROTOSS1 -> StatusFunction.DRAW_NAME;
            default -> unitId >= ScrUnitIds.TERRAN_COMMAND_CENTER && unitId <= ScrUnitIds.SPELL_DARK_SWARM ||
                       unitId == ScrUnitIds.SPECIAL_START_LOCATION
                       ? StatusFunction.DRAW_BUILDING
                       : StatusFunction.DRAW_UNIT;
        };
    }

    private static void contributeFunctionHash(@NotNull StateHash hash, @NotNull StatusFunction @NotNull [] functions) {
        for (StatusFunction function : functions) {
            hash.mix(function.getClassicAddress());
        }
    }

    private static void writeFunctions(@NotNull StateSnapshotWriter writer, @NotNull StatusFunction @NotNull [] functions) {
        for (StatusFunction function : functions) {
            writer.writeInt(function.getClassicAddress());
        }
    }

    private static void readFunctions(@NotNull StateSnapshotReader reader, @NotNull StatusFunction @NotNull [] functions) throws IOException {
        for (int row = 0; row < ROW_COUNT; row++) {
            int value = reader.readInt();
            StatusFunction function = StatusFunction.findByClassicAddress(value);

            if (function == null) {
                throw Exceptions.newIOException("The state snapshot holds the unknown status function 0x{0}.", Integer.toHexString(value));
            }

            functions[row] = function;
        }
    }


    private final int @NotNull [] unitIds;
    private final @NotNull StatusFunction @NotNull [] checkFunctions;
    private final @NotNull StatusFunction @NotNull [] drawFunctions;

    /**
     * Creates a {@link HostStatusTable} instance with the default table.
     */
    public HostStatusTable() {
        this.unitIds        = new int[ROW_COUNT];
        this.checkFunctions = new StatusFunction[ROW_COUNT];
        this.drawFunctions  = new StatusFunction[ROW_COUNT];

        this.reset();
    }

    /**
     * Returns the unit ID a row holds. The status panel does not read it.
     *
     * @param row the unit type of the row, below {@link #ROW_COUNT}
     * @return the unit ID
     */
    public int getUnitId(int row) {
        return this.unitIds[row];
    }

    /**
     * Sets the unit ID of a row.
     *
     * @param row    the unit type of the row, below {@link #ROW_COUNT}
     * @param unitId the unit ID, any DWORD
     */
    public void setUnitId(int row, int unitId) {
        this.unitIds[row] = unitId;
    }

    /**
     * Returns the check function of a row.
     *
     * @param row the unit type of the row, below {@link #ROW_COUNT}
     * @return the check function
     */
    public @NotNull StatusFunction getCheckFunction(int row) {
        return this.checkFunctions[row];
    }

    /**
     * Sets the check function of a row.
     *
     * @param row      the unit type of the row, below {@link #ROW_COUNT}
     * @param function the function
     */
    public void setCheckFunction(int row, @NotNull StatusFunction function) {
        this.checkFunctions[row] = function;
    }

    /**
     * Returns the draw function of a row.
     *
     * @param row the unit type of the row, below {@link #ROW_COUNT}
     * @return the draw function
     */
    public @NotNull StatusFunction getDrawFunction(int row) {
        return this.drawFunctions[row];
    }

    /**
     * Sets the draw function of a row.
     *
     * @param row      the unit type of the row, below {@link #ROW_COUNT}
     * @param function the function
     */
    public void setDrawFunction(int row, @NotNull StatusFunction function) {
        this.drawFunctions[row] = function;
    }


    /**
     * Restores the default table.
     */
    public void reset() {
        for (int row = 0; row < ROW_COUNT; row++) {
            this.unitIds[row]        = getDefaultUnitId(row);
            this.checkFunctions[row] = getDefaultCheckFunction(row);
            this.drawFunctions[row]  = getDefaultDrawFunction(row);
        }
    }

    /**
     * Mixes the table into the state hash.
     *
     * @param hash the hash being computed
     */
    public void contributeStateHash(@NotNull StateHash hash) {
        hash.mixArray(this.unitIds);

        contributeFunctionHash(hash, this.checkFunctions);
        contributeFunctionHash(hash, this.drawFunctions);
    }

    /**
     * Writes this part of the simulation state.
     * <p>
     * Writes the unit IDs, the check functions and the draw functions, each function as its classic address.
     *
     * @param writer the writer of the snapshot
     */
    @Override
    public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        writer.writeInts(this.unitIds);

        writeFunctions(writer, this.checkFunctions);
        writeFunctions(writer, this.drawFunctions);
    }

    /**
     * Reads this part of the simulation state back, replacing the current values.
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the snapshot ends early or its values do not fit this part
     */
    @Override
    public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        reader.readInts(this.unitIds);

        readFunctions(reader, this.checkFunctions);
        readFunctions(reader, this.drawFunctions);
    }
}
