package org.fogofwarlabs.sc4j.scr.game.ai;

import org.fogofwarlabs.sc4j.engine.production.ClearCause;
import org.fogofwarlabs.sc4j.scr.game.production.ScrClearCauses;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.state.ScrEvents;
import org.fogofwarlabs.sc4j.scr.game.terrain.GameMap;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitPool;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitPoolScenario;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Checks the queue hooks of the computer players: a building record clears the build queue slot of a cleared entry only for a made or an unplaced
 * unit, at the queue index plus the slot, and a moved entry moves the request kind of the build queue slot.
 */
final class ComputerHooksTest {
    /**
     * The current build queue slot of the producer.
     */
    private static final int QUEUE_INDEX = 3;
    /**
     * The slot of the entry after the current one, counted from the current entry.
     */
    private static final int NEXT_ENTRY = 1;

    /**
     * The request kinds of the build queue slots, by build queue slot.
     */
    private static final byte @NotNull [] REQUEST_KINDS = {1, 2, 3, 4, 5};

    /**
     * Creates the producer, a unit of a pool of its own whose building record holds {@link #REQUEST_KINDS}, with its queue at {@link #QUEUE_INDEX}.
     */
    private static @NotNull Unit createProducer(@NotNull ComputerUnitRecord record) {
        UnitPool units = new UnitPool(1);

        System.arraycopy(REQUEST_KINDS, 0, record.queueKinds, 0, REQUEST_KINDS.length);
        UnitPoolScenario.bindComputerRecords(units, ComputerUnitRecordScenario.createRecordPools(record));

        Unit producer = units.getUnit(1);

        producer.setComputerRecord(record);
        producer.setBuildQueueIndex(QUEUE_INDEX);

        return producer;
    }

    private static @NotNull ScrEvents createEvents() {
        return Game.create(null, new GameMap(1, 1, 0, new int[1]), 0).getScrEvents();
    }


    @Test
    void cleared_slot_should_clear_the_build_queue_slot_only_for_a_made_or_unplaced_unit() {
        ScrEvents events = createEvents();
        ComputerUnitRecord record = new ComputerUnitRecord(ComputerUnitRecord.KIND_BUILDING, 0);
        Unit producer = createProducer(record);

        events.notifyQueueSlotCleared(producer, NEXT_ENTRY, ClearCause.CANCELLED);

        Assertions.assertArrayEquals(REQUEST_KINDS, record.queueKinds, "a cancelled entry leaves the record");

        events.notifyQueueSlotCleared(producer, 0, ClearCause.PRODUCED);

        Assertions.assertArrayEquals(new byte[]{1, 2, 3, 0, 5}, record.queueKinds, "the current entry is build queue slot 3");

        events.notifyQueueSlotCleared(producer, NEXT_ENTRY, ScrClearCauses.PLACEMENT_FAILED);

        Assertions.assertArrayEquals(new byte[]{1, 2, 3, 0, 0}, record.queueKinds, "the next entry is build queue slot 4");
    }

    @Test
    void moved_slot_should_move_the_request_kind_between_the_build_queue_slots_without_an_event() {
        ScrEvents events = createEvents();
        ComputerUnitRecord record = new ComputerUnitRecord(ComputerUnitRecord.KIND_BUILDING, 0);
        Unit producer = createProducer(record);

        events.notifyQueueSlotMoved(producer, 0, NEXT_ENTRY);

        Assertions.assertArrayEquals(REQUEST_KINDS, record.queueKinds, "the moved entry event leaves the record");

        ComputerPlayerPhase.notifyQueueSlotMoved(producer, QUEUE_INDEX, QUEUE_INDEX + 1);

        Assertions.assertArrayEquals(new byte[]{1, 2, 3, 5, 5}, record.queueKinds);
    }
}
