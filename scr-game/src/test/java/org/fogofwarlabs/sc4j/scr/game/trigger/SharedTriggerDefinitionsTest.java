package org.fogofwarlabs.sc4j.scr.game.trigger;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Checks that trigger records share a decoded definition exactly when their definition bytes are equal.
 */
final class SharedTriggerDefinitionsTest {
    /**
     * The number of records in the test bytes.
     */
    private static final int RECORD_COUNT = 3;
    /**
     * The amount DWORD of the first condition, which every record holds.
     */
    private static final byte CONDITION_AMOUNT = 0x2A;

    /**
     * Creates {@link #RECORD_COUNT} equal trigger records whose first condition holds {@link #CONDITION_AMOUNT}.
     *
     * @return the record bytes
     */
    private static byte @NotNull [] createRecords() {
        byte[] records = new byte[RECORD_COUNT * TriggerRecordCodec.RECORD_SIZE];

        for (int record = 0; record < RECORD_COUNT; record++) {
            records[record * TriggerRecordCodec.RECORD_SIZE + TriggerRecordCodec.CONDITION_AMOUNT_FIELD] = CONDITION_AMOUNT;
        }

        return records;
    }


    @Test
    void decode_should_share_the_definition_of_records_that_differ_only_in_execution_flags_and_cursor() {
        byte[] records = createRecords();
        int second = TriggerRecordCodec.RECORD_SIZE;

        records[second + TriggerRecordCodec.FLAGS_OFFSET]        = 1;
        records[second + TriggerRecordCodec.ACTION_INDEX_OFFSET] = 1;

        SharedTriggerDefinitions definitions = new SharedTriggerDefinitions();

        Assertions.assertSame(definitions.decode(records, 0), definitions.decode(records, second));
    }

    @Test
    void decode_should_decode_a_new_definition_for_other_owner_selectors() {
        byte[] records = createRecords();
        int last = (RECORD_COUNT - 1) * TriggerRecordCodec.RECORD_SIZE;

        records[last + TriggerRecordCodec.OWNERS_OFFSET + TriggerPlayerSelectors.FORCE_1] = 1;

        SharedTriggerDefinitions definitions = new SharedTriggerDefinitions();
        TriggerDefinition first = definitions.decode(records, 0);
        TriggerDefinition other = definitions.decode(records, last);

        Assertions.assertNotSame(first, other);
        Assertions.assertSame(other, definitions.decode(records, last));
    }

    @Test
    void decode_copied_should_keep_the_definition_after_the_read_buffer_changes() {
        byte[] buffer = new byte[TriggerRecordCodec.RECORD_SIZE];

        buffer[TriggerRecordCodec.CONDITION_AMOUNT_FIELD] = CONDITION_AMOUNT;

        SharedTriggerDefinitions definitions = new SharedTriggerDefinitions();
        TriggerDefinition first = definitions.decodeCopied(buffer);

        buffer[TriggerRecordCodec.CONDITION_AMOUNT_FIELD] = 0;

        TriggerDefinition other = definitions.decodeCopied(buffer);

        buffer[TriggerRecordCodec.CONDITION_AMOUNT_FIELD] = CONDITION_AMOUNT;

        Assertions.assertNotSame(first, other);
        Assertions.assertSame(first, definitions.decodeCopied(buffer));
    }
}
