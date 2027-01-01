package org.fogofwarlabs.sc4j.scr.game.trigger;

import org.fogofwarlabs.sc4j.scr.game.test.StateHashTestUtils;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.Random;

/**
 * Checks that the state hash of a trigger definition is the same for every decode of a record, ignores the started bit of the actions and
 * changes with the values mixed before and the other action flags.
 */
final class TriggerDefinitionTest {
    private static final long SEED = 0x7219_2026L;
    private static final int RECORD_COUNT = 6;

    private static byte @NotNull [] createRandomRecord(@NotNull Random random) {
        byte[] record = new byte[TriggerRecordCodec.RECORD_SIZE];

        random.nextBytes(record);

        return record;
    }

    private static @NotNull TriggerDefinition decodeWithFirstActionFlag(byte @NotNull [] record, int flag) {
        byte[] changed = record.clone();

        changed[TriggerRecordCodec.ACTIONS_OFFSET + TriggerRecordCodec.ACTION_FLAGS_FIELD] ^= (byte) flag;

        return TriggerRecordCodec.decodeDefinition(changed, 0);
    }

    @Test
    void contribute_state_hash_should_match_a_fresh_decode_of_the_same_record() {
        Random random = new Random(SEED);

        for (int round = 0; round < RECORD_COUNT; round++) {
            byte[] record = createRandomRecord(random);
            TriggerDefinition definition = TriggerRecordCodec.decodeDefinition(record, 0);
            TriggerDefinition fresh = TriggerRecordCodec.decodeDefinition(record, 0);
            long hash = StateHashTestUtils.compute(definition::contributeStateHash);

            Assertions.assertEquals(StateHashTestUtils.compute(fresh::contributeStateHash), hash);
            Assertions.assertEquals(hash, StateHashTestUtils.compute(definition::contributeStateHash));
        }
    }

    @Test
    void contribute_state_hash_should_keep_the_values_mixed_before() {
        TriggerDefinition definition = TriggerRecordCodec.decodeDefinition(createRandomRecord(new Random(SEED)), 0);

        Assertions.assertNotEquals(StateHashTestUtils.compute(definition::contributeStateHash), StateHashTestUtils.compute(hash -> {
            hash.mix(1);

            definition.contributeStateHash(hash);
        }));
    }

    @Test
    void contribute_state_hash_should_ignore_the_started_bit_of_the_actions() {
        byte[] record = createRandomRecord(new Random(SEED));
        TriggerDefinition definition = TriggerRecordCodec.decodeDefinition(record, 0);
        TriggerDefinition started = decodeWithFirstActionFlag(record, TriggerFlags.ACTION_STARTED);
        TriggerDefinition disabled = decodeWithFirstActionFlag(record, TriggerFlags.ACTION_DISABLED);
        long hash = StateHashTestUtils.compute(definition::contributeStateHash);

        Assertions.assertEquals(hash, StateHashTestUtils.compute(started::contributeStateHash));
        Assertions.assertNotEquals(hash, StateHashTestUtils.compute(disabled::contributeStateHash));
    }
}
