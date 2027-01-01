package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayCommand;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplaySelectionCommand;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayTargetCommand;
import org.fogofwarlabs.sc4j.scr.game.replay.ReplayCommandIssuer;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Path;

/**
 * Verifies that the pending command of a replay describes the raw handles of a selection, the fields of a target and the issuer of the command
 * without running the command or changing the game.
 */
@RequiresInstallation
final class PendingReplayCommandTest {
    /**
     * The command types of the synthetic replays.
     */
    private static final int SELECT_ADD_COMMAND_TYPE = 0x0A;
    private static final int PAUSE_COMMAND_TYPE = 0x10;
    private static final int RIGHT_CLICK_COMMAND_TYPE = 0x14;
    private static final int TARGETED_ORDER_COMMAND_TYPE = 0x15;
    private static final int RIGHT_CLICK_121_COMMAND_TYPE = 0x60;
    private static final int TARGETED_ORDER_121_COMMAND_TYPE = 0x61;
    private static final int SELECT_121_COMMAND_TYPE = 0x63;
    /**
     * The first command type whose unit handles are four bytes wide.
     */
    private static final int FIRST_WIDE_HANDLE_COMMAND_TYPE = 0x60;

    /**
     * The frame a command is recorded at.
     */
    private static final int COMMAND_FRAME = 2;

    /**
     * The player indexes and the value of the chosen player record.
     */
    private static final int HIGH_BIT_PLAYER_INDEX = 0x80000000;
    private static final int OTHER_PLAYER_INDEX = 7;
    private static final int EXTENDED_RECORD_VALUE = 0x10003;
    /**
     * A recorded issuer byte of a player record that keeps its own index as its values.
     */
    private static final int OTHER_ISSUER = 7;

    /**
     * The unit handle widths of the legacy and the extended commands.
     */
    private static final int NARROW_HANDLE_SIZE = 2;
    private static final int WIDE_HANDLE_SIZE = 4;
    /**
     * The extended selection payload: a count byte and two handles, all bits set and only the high bit set.
     */
    private static final int SELECTION_PAYLOAD_SIZE = 9;
    private static final int SELECTION_HANDLE_COUNT = 2;
    private static final int MAXIMUM_HANDLE = 0xFFFFFFFF;
    private static final int HIGH_BIT_HANDLE = 0x80000000;
    private static final long UNSIGNED_MAXIMUM_HANDLE = 0xFFFFFFFFL;
    private static final long UNSIGNED_HIGH_BIT_HANDLE = 0x80000000L;
    /**
     * The legacy selection payload: a count byte and forty-eight copies of one raw handle.
     */
    private static final int LEGACY_SELECTION_PAYLOAD_SIZE = 97;
    private static final int LEGACY_SELECTION_HANDLE_COUNT = 48;
    private static final int DUPLICATE_LEGACY_HANDLE = 0x8001;
    /**
     * The unit capacity of a replay without a capacity section.
     */
    private static final int DEFAULT_UNIT_CAPACITY = 1700;

    /**
     * The target payload fields: the target position, the largest legacy handle, the unit type, the order and the queue
     * flags, and the field bytes of a right click and of a targeted order besides the handle.
     */
    private static final int TARGET_X = 0xFFFF;
    private static final int TARGET_Y = 0x8000;
    private static final int MAXIMUM_NARROW_HANDLE = 0xFFFF;
    private static final long UNSIGNED_MAXIMUM_NARROW_HANDLE = 0xFFFFL;
    private static final int TARGET_UNIT_TYPE = 228;
    private static final int TARGET_ORDER = 74;
    private static final int QUEUE_FLAGS = 0xFE;
    private static final int RIGHT_CLICK_FIELDS_SIZE = 7;
    private static final int TARGETED_ORDER_FIELDS_SIZE = 8;

    private static @NotNull PendingReplayCommand requirePending(@NotNull ClientSession session) {
        PendingReplayCommand pending = PendingReplayCommand.find(session);

        Assertions.assertNotNull(pending);

        return pending;
    }


    @Test
    void pending_command_inspects_unsigned_selection_handles_without_applying_command(@TempDir @NotNull Path directory) throws IOException {
        byte[] payload = ByteBuffer.allocate(SELECTION_PAYLOAD_SIZE).order(ByteOrder.LITTLE_ENDIAN)
                                   .put((byte) SELECTION_HANDLE_COUNT).putInt(MAXIMUM_HANDLE).putInt(HIGH_BIT_HANDLE).array();

        try (ClientSession session = SyntheticReplayScenario.load(directory, SELECT_121_COMMAND_TYPE, COMMAND_FRAME, OTHER_ISSUER, payload)) {
            long initialHash = session.getGame().getEngineGame().computeStateHash();
            PendingReplayCommand pending = requirePending(session);
            ReplayCommand command = pending.getCommand();
            ReplaySelectionCommand selection = pending.getSelection();

            Assertions.assertEquals(COMMAND_FRAME, command.getFrame());
            Assertions.assertEquals(OTHER_ISSUER, command.getPlayerId());
            Assertions.assertEquals(SELECT_121_COMMAND_TYPE, command.getTypeId());
            Assertions.assertNotNull(selection);
            Assertions.assertEquals(ReplaySelectionCommand.Operation.REPLACE, selection.getOperation());
            Assertions.assertEquals(SELECTION_HANDLE_COUNT, selection.getHandleCount());
            Assertions.assertEquals(WIDE_HANDLE_SIZE, selection.getHandleWidthBytes());
            Assertions.assertEquals(UNSIGNED_MAXIMUM_HANDLE, selection.getHandle(0));
            Assertions.assertEquals(UNSIGNED_HIGH_BIT_HANDLE, selection.getHandle(1));
            Assertions.assertEquals(DEFAULT_UNIT_CAPACITY, session.getReplay().getLimits().getUnitCapacity());
            Assertions.assertFalse(session.getReplay().getLimits().hasExplicitSection());
            Assertions.assertNull(pending.getError());
            Assertions.assertEquals(initialHash, session.getGame().getEngineGame().computeStateHash());
            Assertions.assertFalse(session.stepFrame());
            Assertions.assertFalse(session.stepFrame());

            long stoppedHash = session.getGame().getEngineGame().computeStateHash();

            Assertions.assertFalse(session.stepFrame());
            Assertions.assertEquals(stoppedHash, session.getGame().getEngineGame().computeStateHash());
            Assertions.assertSame(command, requirePending(session).getCommand());

            session.reset();

            Assertions.assertSame(command, requirePending(session).getCommand());
            Assertions.assertEquals(initialHash, session.getGame().getEngineGame().computeStateHash());
        }
    }

    @Test
    void pending_command_keeps_large_legacy_selection_with_duplicate_raw_handles_for_inspection(@TempDir @NotNull Path directory) throws IOException {
        ByteBuffer payload = ByteBuffer.allocate(LEGACY_SELECTION_PAYLOAD_SIZE).order(ByteOrder.LITTLE_ENDIAN);

        payload.put((byte) LEGACY_SELECTION_HANDLE_COUNT);

        for (int handleIndex = 0; handleIndex < LEGACY_SELECTION_HANDLE_COUNT; handleIndex++) {
            payload.putShort((short) DUPLICATE_LEGACY_HANDLE);
        }

        try (ClientSession session = SyntheticReplayScenario.load(directory, SELECT_ADD_COMMAND_TYPE, 0, SyntheticReplayScenario.RECORD_INDEX,
                                                                  payload.array())) {
            long initialHash = session.getGame().getEngineGame().computeStateHash();
            ReplaySelectionCommand selection = requirePending(session).getSelection();

            Assertions.assertNotNull(selection);
            Assertions.assertEquals(ReplaySelectionCommand.Operation.ADD, selection.getOperation());
            Assertions.assertEquals(LEGACY_SELECTION_HANDLE_COUNT, selection.getHandleCount());
            Assertions.assertEquals(NARROW_HANDLE_SIZE, selection.getHandleWidthBytes());
            Assertions.assertEquals(DUPLICATE_LEGACY_HANDLE, selection.getHandle(LEGACY_SELECTION_HANDLE_COUNT - 1));
            Assertions.assertFalse(session.canStep());
            Assertions.assertFalse(session.stepFrame());
            Assertions.assertEquals(initialHash, session.getGame().getEngineGame().computeStateHash());
        }
    }

    @Test
    void pending_command_inspects_command_issuer_mapping_without_passing_command_barrier(@TempDir @NotNull Path directory) throws IOException {
        try (ClientSession session = SyntheticReplayScenario.load(directory, PAUSE_COMMAND_TYPE, 0,
                                                                  SyntheticReplayScenario.RECORD_INDEX,
                                                                  new byte[0],
                                                                  HIGH_BIT_PLAYER_INDEX, SyntheticReplayScenario.RECORD_INDEX)) {
            long initialHash = session.getGame().getEngineGame().computeStateHash();
            ReplayCommandIssuer issuer = requirePending(session).getIssuer();

            Assertions.assertEquals(ReplayCommandIssuer.Status.RESOLVED, issuer.getStatus());
            Assertions.assertEquals(SyntheticReplayScenario.RECORD_INDEX, issuer.getRecordIndex());
            Assertions.assertEquals(HIGH_BIT_PLAYER_INDEX, issuer.getCommandPlayerIndex());
            Assertions.assertFalse(session.stepFrame());
            Assertions.assertEquals(initialHash, session.getGame().getEngineGame().computeStateHash());

            session.reset();

            Assertions.assertEquals(issuer.getCommandPlayerIndex(), requirePending(session).getIssuer().getCommandPlayerIndex());
            Assertions.assertEquals(initialHash, session.getGame().getEngineGame().computeStateHash());
        }

        try (ClientSession session = SyntheticReplayScenario.load(directory, PAUSE_COMMAND_TYPE, 0,
                                                                  SyntheticReplayScenario.RECORD_INDEX,
                                                                  new byte[0],
                                                                  OTHER_PLAYER_INDEX, EXTENDED_RECORD_VALUE)) {
            ReplayCommandIssuer.Status expectedStatus = ReplayCommandIssuer.Status.UNRESOLVED_EXTENDED_RECORDS;

            Assertions.assertEquals(expectedStatus, requirePending(session).getIssuer().getStatus());
            Assertions.assertFalse(session.stepFrame());
        }
    }

    @Test
    void pending_command_inspects_target_fields_without_binding_units_or_executing_orders(@TempDir @NotNull Path directory) throws IOException {
        for (int commandType : new int[]{RIGHT_CLICK_COMMAND_TYPE, TARGETED_ORDER_COMMAND_TYPE,
                                         RIGHT_CLICK_121_COMMAND_TYPE, TARGETED_ORDER_121_COMMAND_TYPE}) {
            boolean targetedOrder = commandType == TARGETED_ORDER_COMMAND_TYPE || commandType == TARGETED_ORDER_121_COMMAND_TYPE;
            int handleWidth = commandType < FIRST_WIDE_HANDLE_COMMAND_TYPE ? NARROW_HANDLE_SIZE : WIDE_HANDLE_SIZE;
            int fieldsSize = targetedOrder ? TARGETED_ORDER_FIELDS_SIZE : RIGHT_CLICK_FIELDS_SIZE;
            ByteBuffer payload = ByteBuffer.allocate(handleWidth + fieldsSize).order(ByteOrder.LITTLE_ENDIAN);

            payload.putShort((short) TARGET_X).putShort((short) TARGET_Y);

            if (handleWidth == NARROW_HANDLE_SIZE) {
                payload.putShort((short) MAXIMUM_NARROW_HANDLE);
            } else {
                payload.putInt(MAXIMUM_HANDLE);
            }

            payload.putShort((short) TARGET_UNIT_TYPE);

            if (targetedOrder) {
                payload.put((byte) TARGET_ORDER);
            }

            payload.put((byte) QUEUE_FLAGS);

            try (ClientSession session = SyntheticReplayScenario.load(directory, commandType, 0, SyntheticReplayScenario.RECORD_INDEX, payload.array())) {
                long initialHash = session.getGame().getEngineGame().computeStateHash();
                PendingReplayCommand pending = requirePending(session);
                ReplayTargetCommand target = pending.getTarget();

                Assertions.assertNotNull(target);
                Assertions.assertNull(pending.getSelection());
                Assertions.assertNull(pending.getError());
                Assertions.assertEquals(TARGET_X, target.getX());
                Assertions.assertEquals(TARGET_Y, target.getY());
                Assertions.assertEquals(handleWidth == NARROW_HANDLE_SIZE ? UNSIGNED_MAXIMUM_NARROW_HANDLE : UNSIGNED_MAXIMUM_HANDLE,
                                        target.getTargetHandle());
                Assertions.assertEquals(handleWidth, target.getHandleWidthBytes());
                Assertions.assertEquals(TARGET_UNIT_TYPE, target.getUnitTypeId());
                Assertions.assertEquals(targetedOrder ? TARGET_ORDER : -1, target.getOrderId());
                Assertions.assertEquals(QUEUE_FLAGS, target.getQueueFlags());
                Assertions.assertFalse(session.canStep());
                Assertions.assertFalse(session.stepFrame());
                Assertions.assertEquals(initialHash, session.getGame().getEngineGame().computeStateHash());

                session.reset();

                Assertions.assertSame(pending.getCommand(), requirePending(session).getCommand());
            }
        }
    }
}
