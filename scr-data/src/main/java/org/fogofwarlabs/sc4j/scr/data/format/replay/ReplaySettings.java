package org.fogofwarlabs.sc4j.scr.data.format.replay;

import org.fogofwarlabs.sc4j.base.binary.LittleEndianUtils;
import org.fogofwarlabs.sc4j.scr.core.GameSettings;
import org.jetbrains.annotations.NotNull;

/**
 * Represents the game setup fields stored in the replay header.
 */
public final class ReplaySettings extends GameSettings {
    /**
     * The offset of the victory condition byte in the game options block.
     */
    public static final int VICTORY_CONDITION_OFFSET = 0x08;
    /**
     * The offset of the teams option byte in the game options block.
     */
    public static final int TEAMS_OFFSET = 0x10;

    /**
     * The offsets of the other settings in the game options block.
     */
    private static final int SUBTYPE_VALUE_OFFSET = 0x04;
    private static final int RESOURCE_TYPE_OFFSET = 0x09;
    private static final int STANDARD_UNIT_STATS_OFFSET = 0x0A;
    private static final int FOG_OF_WAR_OFFSET = 0x0B;
    private static final int INITIAL_UNITS_OFFSET = 0x0C;
    private static final int FIXED_POSITIONS_OFFSET = 0x0D;
    private static final int RESTRICTION_FLAGS_OFFSET = 0x0E;
    private static final int ALLIES_OFFSET = 0x0F;
    private static final int CHEATS_OFFSET = 0x11;
    private static final int TOURNAMENT_MODE_OFFSET = 0x12;
    private static final int VICTORY_CONDITION_VALUE_OFFSET = 0x13;
    private static final int STARTING_MINERALS_OFFSET = 0x17;
    private static final int STARTING_GAS_OFFSET = 0x1B;

    private static final int BYTE_MASK = 0xFF;

    /**
     * Reads the settings from a game options block ({@link ReplayHeaderBuilder#GAME_OPTIONS_OFFSET} in a game header).
     *
     * @param data                      the bytes that hold the block
     * @param offset                    the offset of the block in the bytes
     * @param createMeleeUnitsForPlayer the per-player melee starting-unit flags, retained
     * @return the created {@link ReplaySettings} instance
     */
    public static @NotNull ReplaySettings read(byte @NotNull [] data, int offset, boolean @NotNull [] createMeleeUnitsForPlayer) {
        return new ReplaySettings(LittleEndianUtils.readUnsigned32(data, offset + SUBTYPE_VALUE_OFFSET),
                                  data[offset + VICTORY_CONDITION_OFFSET] & BYTE_MASK,
                                  data[offset + RESOURCE_TYPE_OFFSET] & BYTE_MASK,
                                  data[offset + STANDARD_UNIT_STATS_OFFSET] & BYTE_MASK,
                                  data[offset + FOG_OF_WAR_OFFSET] & BYTE_MASK,
                                  data[offset + INITIAL_UNITS_OFFSET] & BYTE_MASK,
                                  data[offset + FIXED_POSITIONS_OFFSET] & BYTE_MASK,
                                  data[offset + RESTRICTION_FLAGS_OFFSET] & BYTE_MASK,
                                  data[offset + ALLIES_OFFSET] & BYTE_MASK, data[offset + TEAMS_OFFSET] & BYTE_MASK,
                                  data[offset + CHEATS_OFFSET] & BYTE_MASK,
                                  data[offset + TOURNAMENT_MODE_OFFSET] & BYTE_MASK,
                                  LittleEndianUtils.readUnsigned32(data, offset + VICTORY_CONDITION_VALUE_OFFSET),
                                  LittleEndianUtils.readUnsigned32(data, offset + STARTING_MINERALS_OFFSET),
                                  LittleEndianUtils.readUnsigned32(data, offset + STARTING_GAS_OFFSET),
                                  createMeleeUnitsForPlayer);
    }


    private final long subtypeValue;

    /**
     * The standard unit stats option byte of the recorded game options.
     */
    private final int useStandardUnitStats;
    /**
     * The fog of war option byte of the recorded game options.
     */
    private final int fogOfWarEnabled;
    /**
     * The fixed positions option byte of the recorded game options.
     */
    private final int useFixedPositions;
    private final int restrictionFlags;

    private final int alliesEnabled;
    private final int teamsEnabled;
    private final int cheatsEnabled;

    /**
     * The victory condition value DWORD of the recorded game options.
     */
    private final long victoryConditionValue;

    private final long startingGas;

    /**
     * Creates a {@link ReplaySettings} instance.
     *
     * @param subtypeValue              the subtype value DWORD at header {@code 0x85}
     * @param victoryCondition          the victory condition ID
     * @param resourceType              the resource setting ID
     * @param useStandardUnitStats      whether standard unit stats are enabled
     * @param fogOfWarEnabled           whether fog of war is enabled
     * @param createInitialUnits        the initial unit setting
     * @param useFixedPositions         whether fixed positions are enabled
     * @param restrictionFlags          the unit/tech/upgrade restriction flags
     * @param alliesEnabled             whether allied victory is enabled
     * @param teamsEnabled              whether teams are enabled
     * @param cheatsEnabled             whether cheats are enabled
     * @param tournamentMode            whether tournament mode is enabled
     * @param victoryConditionValue     the victory condition value
     * @param startingMinerals          the starting minerals
     * @param startingGas               the raw field at header offset {@code 0x9c}, named starting gas
     * @param createMeleeUnitsForPlayer per-player melee starting unit flags (8 entries)
     */
    public ReplaySettings(long subtypeValue,
                          int victoryCondition,
                          int resourceType,
                          int useStandardUnitStats,
                          int fogOfWarEnabled,
                          int createInitialUnits,
                          int useFixedPositions,
                          int restrictionFlags,
                          int alliesEnabled, int teamsEnabled,
                          int cheatsEnabled,
                          int tournamentMode,
                          long victoryConditionValue,
                          long startingMinerals, long startingGas,
                          boolean @NotNull [] createMeleeUnitsForPlayer) {
        super(victoryCondition, resourceType, startingMinerals, createInitialUnits, createMeleeUnitsForPlayer, tournamentMode);

        this.subtypeValue = subtypeValue;

        this.useStandardUnitStats = useStandardUnitStats;
        this.fogOfWarEnabled      = fogOfWarEnabled;
        this.useFixedPositions    = useFixedPositions;
        this.restrictionFlags     = restrictionFlags;

        this.alliesEnabled = alliesEnabled;
        this.teamsEnabled  = teamsEnabled;
        this.cheatsEnabled = cheatsEnabled;

        this.victoryConditionValue = victoryConditionValue;

        this.startingGas = startingGas;
    }

    /**
     * @return the subtype value DWORD of the game options: the template's Greed resources, Slaughter minutes, team count or Top vs Bottom top slots
     */
    public long getSubtypeValue() {
        return this.subtypeValue;
    }

    /**
     * @return the game-option byte stored here as the restriction flags
     */
    public int getRestrictionFlags() {
        return this.restrictionFlags;
    }

    /**
     * @return the game-option byte enabling allies
     */
    public int getAlliesEnabled() {
        return this.alliesEnabled;
    }

    /**
     * @return the game-option byte enabling teams
     */
    public int getTeamsEnabled() {
        return this.teamsEnabled;
    }

    /**
     * @return the game-option byte controlling cheat commands
     */
    public int getCheatsEnabled() {
        return this.cheatsEnabled;
    }

    /**
     * Returns the header field named starting gas.
     * <p>
     * Its meaning is not known; the value is kept raw, not read as a resource amount.
     *
     * @return the raw unsigned value at header offset {@code 0x9c}
     */
    public long getStartingGas() {
        return this.startingGas;
    }
}
