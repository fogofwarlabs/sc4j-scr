package org.fogofwarlabs.sc4j.scr.game.trigger;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

/**
 * Decodes the definitions of trigger records ({@link TriggerRecordCodec#decodeDefinition}) so that records with equal definition bytes share one
 * definition. The definition bytes are a record's bytes without its execution flags DWORD and action cursor: the conditions, the actions and the
 * owner selectors.
 */
final class SharedTriggerDefinitions {
    /**
     * The multiplier that combines the bytes of a definition hash.
     */
    private static final int HASH_MULTIPLIER = 31;

    /**
     * The definition bytes of one record: the record at an offset of a byte array, which must not change while the key is held.
     */
    private static final class DefinitionKey {
        private final byte @NotNull [] source;
        private final int offset;
        private final int hash;

        /**
         * Creates a {@link DefinitionKey} instance for a record.
         *
         * @param source the bytes holding the record
         * @param offset the record offset
         */
        DefinitionKey(byte @NotNull [] source, int offset) {
            this.source = source;
            this.offset = offset;
            this.hash   = hashDefinitionBytes(source, offset);
        }

        /**
         * @param other the other object
         * @return {@code true} if the other object is a key with the same definition bytes, {@code false} otherwise
         */
        @Override
        public boolean equals(@Nullable Object other) {
            if (!(other instanceof DefinitionKey key) || key.hash != this.hash) {
                return false;
            }

            return Arrays.equals(this.source, this.offset, this.offset + TriggerRecordCodec.FLAGS_OFFSET,
                                 key.source, key.offset, key.offset + TriggerRecordCodec.FLAGS_OFFSET) &&
                   Arrays.equals(this.source, this.offset + TriggerRecordCodec.OWNERS_OFFSET, this.offset + TriggerRecordCodec.ACTION_INDEX_OFFSET,
                                 key.source, key.offset + TriggerRecordCodec.OWNERS_OFFSET, key.offset + TriggerRecordCodec.ACTION_INDEX_OFFSET);
        }

        /**
         * @return the hash of the definition bytes
         */
        @Override
        public int hashCode() {
            return this.hash;
        }
    }

    private static int hashDefinitionBytes(byte @NotNull [] source, int offset) {
        int hash = 1;

        for (int index = offset; index < offset + TriggerRecordCodec.FLAGS_OFFSET; index++) {
            hash = HASH_MULTIPLIER * hash + source[index];
        }

        for (int index = offset + TriggerRecordCodec.OWNERS_OFFSET; index < offset + TriggerRecordCodec.ACTION_INDEX_OFFSET; index++) {
            hash = HASH_MULTIPLIER * hash + source[index];
        }

        return hash;
    }


    private final @NotNull Map<@NotNull DefinitionKey, @NotNull TriggerDefinition> definitions;

    /**
     * Creates a {@link SharedTriggerDefinitions} instance that holds no definition.
     */
    SharedTriggerDefinitions() {
        this.definitions = new HashMap<>();
    }

    /**
     * Returns the definition of a record whose bytes stay unchanged while this instance is used: the definition already decoded from equal
     * definition bytes, or the definition decoded from the record.
     *
     * @param source the bytes holding the record
     * @param offset the record offset
     * @return the definition of the record
     */
    @NotNull TriggerDefinition decode(byte @NotNull [] source, int offset) {
        return this.definitions.computeIfAbsent(new DefinitionKey(source, offset), key -> TriggerRecordCodec.decodeDefinition(source, offset));
    }

    /**
     * Returns the definition of a record whose bytes may change after the call, such as a reused read buffer: the definition already decoded from
     * equal definition bytes, or the definition decoded from the record, which this instance keeps with a copy of the record.
     *
     * @param record the {@link TriggerRecordCodec#RECORD_SIZE} bytes of the record
     * @return the definition of the record
     */
    @NotNull TriggerDefinition decodeCopied(byte @NotNull [] record) {
        TriggerDefinition definition = this.definitions.get(new DefinitionKey(record, 0));

        if (definition == null) {
            definition = TriggerRecordCodec.decodeDefinition(record, 0);

            this.definitions.put(new DefinitionKey(record.clone(), 0), definition);
        }

        return definition;
    }
}
