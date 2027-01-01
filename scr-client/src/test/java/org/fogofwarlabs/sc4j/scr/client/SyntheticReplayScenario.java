package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.base.file.LocalFile;
import org.fogofwarlabs.sc4j.base.file.LocalFolder;
import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.TestWorkUtils;
import org.fogofwarlabs.sc4j.scr.game.test.ReplayFileScenario;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Writes and loads synthetic replays of one recorded command on a map with one neutral mineral field, whose game cannot start.
 */
final class SyntheticReplayScenario {
    /**
     * The player record whose player index and value a test chooses.
     */
    static final int RECORD_INDEX = 3;

    /**
     * The command block of a single command: the frame, the length, the issuer and the type bytes before the payload, and
     * the issuer and type bytes the length counts.
     */
    private static final int COMMAND_BLOCK_HEADER_SIZE = 7;
    private static final int COMMAND_PREFIX_SIZE = 2;

    /**
     * The synthetic replay header: its size, the engine and frame count fields, the map dimension fields and the player records.
     */
    private static final int REPLAY_HEADER_SIZE = 0x279;
    private static final int ENGINE_OFFSET = 0;
    private static final int BROOD_WAR_ENGINE = 1;
    private static final int FRAME_COUNT_OFFSET = 1;
    private static final int REPLAY_FRAMES = 10;
    private static final int MAP_WIDTH_OFFSET = 0x34;
    private static final int MAP_HEIGHT_OFFSET = 0x36;
    private static final int PLAYER_RECORD_COUNT = 12;
    private static final int PLAYER_INDEXES_OFFSET = 0xA1;
    private static final int PLAYER_VALUES_OFFSET = 0xA5;
    private static final int PLAYER_RECORD_SIZE = 36;

    /**
     * The synthetic scenario: a {@code 16 x 16} Badlands map with one neutral mineral field.
     */
    private static final int MAP_SIZE = 586;
    private static final int MAP_SIZE_TILES = 16;
    private static final @NotNull String DIMENSION_SECTION = "DIM ";
    private static final int DIMENSION_SECTION_SIZE = 4;
    private static final @NotNull String TILESET_SECTION = "ERA ";
    private static final int TILESET_SECTION_SIZE = 2;
    private static final int BADLANDS_TILESET = 0;
    private static final @NotNull String TILE_SECTION = "MTXM";
    private static final int TILE_SECTION_SIZE = 512;
    private static final @NotNull String UNIT_SECTION = "UNIT";
    private static final int UNIT_RECORD_SIZE = 36;
    private static final int UNIT_SERIAL = 1;
    private static final int UNIT_X_OFFSET = 4;
    private static final int UNIT_Y_OFFSET = 6;
    private static final int UNIT_TYPE_OFFSET = 8;
    private static final int UNIT_OWNER_OFFSET = 16;
    private static final int NEUTRAL_PLAYER = 11;
    static final int UNIT_POSITION = 256;
    static final int UNIT_TYPE = 176;
    /**
     * The scenario offsets of the unit section header and of its unit record.
     */
    static final int UNIT_SECTION_HEADER_OFFSET = 542;
    static final int UNIT_RECORD_OFFSET = 550;

    private static final @NotNull String REPLAY_FILE_NAME = "session.rep";

    /**
     * Loads a synthetic replay whose command names the first player record.
     *
     * @param directory    the folder the replay is written into
     * @param commandType  the recorded command opcode
     * @param commandFrame the recorded command frame
     * @return the loaded client session
     * @throws IOException if the replay cannot be written or loaded
     */
    static @NotNull ClientSession load(@NotNull Path directory, int commandType, int commandFrame) throws IOException {
        return load(directory, commandType, commandFrame, 0, new byte[0]);
    }

    /**
     * Loads a synthetic replay whose player records keep their own index as their values.
     *
     * @param directory      the folder the replay is written into
     * @param commandType    the recorded command opcode
     * @param commandFrame   the recorded command frame
     * @param recordedIssuer the recorded issuer byte
     * @param payload        the command payload
     * @return the loaded client session
     * @throws IOException if the replay cannot be written or loaded
     */
    static @NotNull ClientSession load(@NotNull Path directory, int commandType, int commandFrame, int recordedIssuer,
                                       byte @NotNull [] payload) throws IOException {
        return load(directory, commandType, commandFrame, recordedIssuer, payload, RECORD_INDEX, RECORD_INDEX);
    }

    /**
     * Encodes a command block with its issuer mapping and loads the synthetic replay.
     *
     * @param directory           the folder the replay is written into
     * @param commandType         the recorded command opcode
     * @param commandFrame        the recorded command frame
     * @param recordedIssuer      the recorded issuer byte
     * @param payload             the command payload
     * @param commandPlayerIndex  the player index of the synthetic record
     * @param recordedPlayerValue the value in that player record
     * @return the loaded client session
     * @throws IOException if the replay cannot be written or loaded
     */
    static @NotNull ClientSession load(@NotNull Path directory, int commandType, int commandFrame,
                                       int recordedIssuer,
                                       byte @NotNull [] payload,
                                       int commandPlayerIndex, int recordedPlayerValue) throws IOException {
        ByteBuffer commands = ByteBuffer.allocate(COMMAND_BLOCK_HEADER_SIZE + payload.length).order(ByteOrder.LITTLE_ENDIAN);

        commands.putInt(commandFrame).put((byte) (COMMAND_PREFIX_SIZE + payload.length)).put((byte) recordedIssuer).put((byte) commandType)
                .put(payload);

        return load(directory, commands.array(), commandPlayerIndex, recordedPlayerValue);
    }

    /**
     * Writes the synthetic header, command block and map into a checksummed replay.
     *
     * @param directory           the folder the replay is written into
     * @param commands            the encoded command block
     * @param commandPlayerIndex  the player index of the synthetic record
     * @param recordedPlayerValue the value in that player record
     * @return the loaded client session
     * @throws IOException if the replay cannot be written or loaded
     */
    private static @NotNull ClientSession load(@NotNull Path directory, byte @NotNull [] commands,
                                               int commandPlayerIndex, int recordedPlayerValue) throws IOException {
        ByteBuffer header = ByteBuffer.allocate(REPLAY_HEADER_SIZE).order(ByteOrder.LITTLE_ENDIAN);

        header.put(ENGINE_OFFSET, (byte) BROOD_WAR_ENGINE);
        header.putInt(FRAME_COUNT_OFFSET, REPLAY_FRAMES);
        header.putShort(MAP_WIDTH_OFFSET, (short) MAP_SIZE_TILES);
        header.putShort(MAP_HEIGHT_OFFSET, (short) MAP_SIZE_TILES);

        for (int recordIndex = 0; recordIndex < PLAYER_RECORD_COUNT; recordIndex++) {
            header.putInt(PLAYER_INDEXES_OFFSET + recordIndex * PLAYER_RECORD_SIZE,
                          recordIndex == RECORD_INDEX ? commandPlayerIndex : recordIndex);
            header.putInt(PLAYER_VALUES_OFFSET + recordIndex * PLAYER_RECORD_SIZE,
                          recordIndex == RECORD_INDEX ? recordedPlayerValue : recordIndex);
        }

        ByteBuffer map = ByteBuffer.allocate(MAP_SIZE).order(ByteOrder.LITTLE_ENDIAN);

        map.put(DIMENSION_SECTION.getBytes(StandardCharsets.US_ASCII)).putInt(DIMENSION_SECTION_SIZE)
           .putShort((short) MAP_SIZE_TILES).putShort((short) MAP_SIZE_TILES);
        map.put(TILESET_SECTION.getBytes(StandardCharsets.US_ASCII)).putInt(TILESET_SECTION_SIZE).putShort((short) BADLANDS_TILESET);
        map.put(TILE_SECTION.getBytes(StandardCharsets.US_ASCII)).putInt(TILE_SECTION_SIZE);
        map.position(map.position() + TILE_SECTION_SIZE);
        map.put(UNIT_SECTION.getBytes(StandardCharsets.US_ASCII)).putInt(UNIT_RECORD_SIZE);

        int unitOffset = map.position();

        map.putInt(unitOffset, UNIT_SERIAL);
        map.putShort(unitOffset + UNIT_X_OFFSET, (short) UNIT_POSITION);
        map.putShort(unitOffset + UNIT_Y_OFFSET, (short) UNIT_POSITION);
        map.putShort(unitOffset + UNIT_TYPE_OFFSET, (short) UNIT_TYPE);
        map.put(unitOffset + UNIT_OWNER_OFFSET, (byte) NEUTRAL_PLAYER);

        Path replayPath = directory.resolve(REPLAY_FILE_NAME);

        Files.write(replayPath, ReplayFileScenario.encode(header.array(), commands, map.array()));

        return ClientSession.load(TestWorkUtils.getScope(), LocalFolder.of(ExternalInput.INSTALLATION.getPath()), LocalFile.of(replayPath));
    }


    /**
     * Creates a {@link SyntheticReplayScenario} instance.
     */
    private SyntheticReplayScenario() {
    }
}
