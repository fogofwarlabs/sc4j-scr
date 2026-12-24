package org.fogofwarlabs.sc4j.scr.render.ui;

import org.fogofwarlabs.sc4j.base.binary.BigEndianUtils;
import org.jetbrains.annotations.NotNull;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

/**
 * Holds the legacy {@code kern} table of a font file: the horizontal pairs of its version {@code 0} subtables of format {@code 0}, by the glyph
 * indices that the file's character map gives two characters.
 * <p>
 * The character map is the last Unicode or Windows Unicode ({@code 3/1}, {@code 3/10}) encoding of the {@code cmap} table, in format
 * {@code 0}, {@code 4}, {@code 6}, {@code 12} or {@code 13}. A format {@code 4} segment with a range offset maps to the glyph array value
 * without the segment's delta. A character the map does not hold, or a map in another format, has the glyph index {@code 0}.
 */
final class KernTable {
    /**
     * The table directory: table count, records, record size, tag length, and the table offset and length fields.
     */
    private static final int TABLE_COUNT_OFFSET = 4;
    private static final int TABLE_RECORDS_OFFSET = 12;
    private static final int TABLE_RECORD_SIZE = 16;
    private static final int TABLE_TAG_LENGTH = 4;
    private static final int TABLE_OFFSET_FIELD = 8;
    private static final int TABLE_LENGTH_FIELD = 12;

    /**
     * The {@code kern} table: version {@code 0} header, subtable header fields and format {@code 0} pairs.
     */
    private static final int KERN_TABLE_VERSION = 0;
    private static final int KERN_PAIR_FORMAT = 0;
    private static final int KERN_TABLE_COUNT_OFFSET = 2;
    private static final int KERN_SUBTABLES_OFFSET = 4;
    private static final int KERN_SUBTABLE_HEADER_SIZE = 6;
    private static final int KERN_SUBTABLE_LENGTH_OFFSET = 2;
    private static final int KERN_SUBTABLE_COVERAGE_OFFSET = 4;
    private static final int KERN_PAIR_COUNT_OFFSET = 6;
    private static final int KERN_PAIRS_OFFSET = 14;
    private static final int KERN_PAIR_SIZE = 6;
    private static final int KERN_PAIR_RIGHT_OFFSET = 2;
    private static final int KERN_PAIR_VALUE_OFFSET = 4;

    private static final int KERNING_FORMAT_SHIFT = 8;
    private static final int KERNING_HORIZONTAL_FLAG = 1;
    private static final int KERNING_GLYPH_INDEX_SHIFT = 16;

    /**
     * The {@code cmap} table: encoding count, encoding records, record size, and the platform, encoding and subtable offset fields.
     */
    private static final int CMAP_ENCODING_COUNT_OFFSET = 2;
    private static final int CMAP_ENCODINGS_OFFSET = 4;
    private static final int CMAP_ENCODING_SIZE = 8;
    private static final int CMAP_ENCODING_ID_OFFSET = 2;
    private static final int CMAP_SUBTABLE_OFFSET_FIELD = 4;

    /**
     * The platforms and Windows encodings of a Unicode character map.
     */
    private static final int UNICODE_PLATFORM = 0;
    private static final int WINDOWS_PLATFORM = 3;
    private static final int WINDOWS_UNICODE_BMP_ENCODING = 1;
    private static final int WINDOWS_UNICODE_FULL_ENCODING = 10;

    /**
     * The character map formats.
     */
    private static final int BYTE_FORMAT = 0;
    private static final int SEGMENT_FORMAT = 4;
    private static final int TRIMMED_FORMAT = 6;
    private static final int SEGMENTED_COVERAGE_FORMAT = 12;
    private static final int MANY_TO_ONE_FORMAT = 13;

    /**
     * Format {@code 0}: the length field and the glyph array, which starts this many bytes past the subtable header.
     */
    private static final int BYTE_LENGTH_OFFSET = 2;
    private static final int BYTE_GLYPHS_OFFSET = 6;

    /**
     * Format {@code 4}: the segment count, search range, entry selector and range shift fields, the end codes, and the gap between two arrays.
     */
    private static final int SEGMENT_COUNT_OFFSET = 6;
    private static final int SEGMENT_SEARCH_RANGE_OFFSET = 8;
    private static final int SEGMENT_ENTRY_SELECTOR_OFFSET = 10;
    private static final int SEGMENT_RANGE_SHIFT_OFFSET = 12;
    private static final int SEGMENT_END_CODES_OFFSET = 14;
    private static final int SEGMENT_RESERVED_SIZE = 2;
    private static final int SEGMENT_START_CODES_ARRAYS = 1;
    private static final int SEGMENT_DELTAS_ARRAYS = 2;
    private static final int SEGMENT_RANGE_OFFSETS_ARRAYS = 3;
    private static final int LARGEST_SEGMENT_CODE_POINT = 0xFFFF;

    /**
     * Format {@code 6}: the first code and count fields and the glyph array.
     */
    private static final int TRIMMED_FIRST_CODE_OFFSET = 6;
    private static final int TRIMMED_COUNT_OFFSET = 8;
    private static final int TRIMMED_GLYPHS_OFFSET = 10;

    /**
     * Formats {@code 12} and {@code 13}: the group count, the groups, a group's size, and its end code and glyph fields.
     */
    private static final int GROUP_COUNT_OFFSET = 12;
    private static final int GROUPS_OFFSET = 16;
    private static final int GROUP_SIZE = 12;
    private static final int GROUP_END_CODE_OFFSET = 4;
    private static final int GROUP_GLYPH_OFFSET = 8;

    private static final int UNSIGNED_16_SIZE = 2;
    private static final int UNSIGNED_16_MASK = 0xFFFF;
    private static final int BYTE_MASK = 0xFF;

    /**
     * Reads the {@code kern} table and the character map of a font file.
     *
     * @param font the font file
     * @return the read table, without pairs when the file has no readable {@code kern} table
     */
    static @NotNull KernTable read(byte @NotNull [] font) {
        return new KernTable(readPairs(font), readCharacterMap(font));
    }

    /**
     * Returns the offset of the record of a table in the table directory.
     *
     * @param font the font file
     * @param tag  the four-character table tag
     * @return the record offset, or {@code -1} when the font has no such table
     */
    private static int findTableRecord(byte @NotNull [] font, @NotNull String tag) {
        int count = BigEndianUtils.readUnsigned16(font, TABLE_COUNT_OFFSET);

        for (int index = 0; index < count; index++) {
            int record = TABLE_RECORDS_OFFSET + index * TABLE_RECORD_SIZE;
            boolean matches = true;

            for (int character = 0; character < TABLE_TAG_LENGTH && matches; character++) {
                matches = font[record + character] == tag.charAt(character);
            }

            if (matches) {
                return record;
            }
        }

        return -1;
    }

    /**
     * Reads the horizontal pairs of the version {@code 0} subtables of format {@code 0}.
     *
     * @param font the font file
     * @return the kerning values by left and right glyph index, empty without a readable table
     */
    private static @NotNull Map<Long, Short> readPairs(byte @NotNull [] font) {
        Map<Long, Short> pairs = new HashMap<>();
        int record = findTableRecord(font, "kern");

        if (record < 0) {
            return pairs;
        }

        int kern = (int) BigEndianUtils.readUnsigned32(font, record + TABLE_OFFSET_FIELD);

        if (BigEndianUtils.readUnsigned16(font, kern) != KERN_TABLE_VERSION) {
            return pairs;
        }

        int tables = BigEndianUtils.readUnsigned16(font, kern + KERN_TABLE_COUNT_OFFSET);
        int offset = kern + KERN_SUBTABLES_OFFSET;

        for (int index = 0; index < tables && offset + KERN_SUBTABLE_HEADER_SIZE <= font.length; index++) {
            int length = BigEndianUtils.readUnsigned16(font, offset + KERN_SUBTABLE_LENGTH_OFFSET);
            int coverage = BigEndianUtils.readUnsigned16(font, offset + KERN_SUBTABLE_COVERAGE_OFFSET);

            if ((coverage >> KERNING_FORMAT_SHIFT) == KERN_PAIR_FORMAT && (coverage & KERNING_HORIZONTAL_FLAG) != 0) {
                int count = BigEndianUtils.readUnsigned16(font, offset + KERN_PAIR_COUNT_OFFSET);

                for (int pair = 0; pair < count; pair++) {
                    int pairRecord = offset + KERN_PAIRS_OFFSET + pair * KERN_PAIR_SIZE;

                    if (pairRecord + KERN_PAIR_SIZE > font.length) {
                        break;
                    }

                    pairs.put((long) BigEndianUtils.readUnsigned16(font, pairRecord) << KERNING_GLYPH_INDEX_SHIFT |
                              BigEndianUtils.readUnsigned16(font, pairRecord + KERN_PAIR_RIGHT_OFFSET),
                              (short) BigEndianUtils.readUnsigned16(font, pairRecord + KERN_PAIR_VALUE_OFFSET));
                }
            }

            offset += length;
        }

        return pairs;
    }

    /**
     * Reads the character map: the bytes from the last Unicode encoding's subtable to the end of the {@code cmap} table.
     *
     * @param font the font file
     * @return the character map, empty when the file has no Unicode encoding
     */
    private static byte @NotNull [] readCharacterMap(byte @NotNull [] font) {
        int record = findTableRecord(font, "cmap");

        if (record < 0) {
            return new byte[0];
        }

        int cmap = (int) BigEndianUtils.readUnsigned32(font, record + TABLE_OFFSET_FIELD);
        long end = Math.min(font.length, cmap + BigEndianUtils.readUnsigned32(font, record + TABLE_LENGTH_FIELD));
        int encodings = BigEndianUtils.readUnsigned16(font, cmap + CMAP_ENCODING_COUNT_OFFSET);
        int subtable = -1;

        for (int index = 0; index < encodings; index++) {
            int encoding = cmap + CMAP_ENCODINGS_OFFSET + index * CMAP_ENCODING_SIZE;
            int platform = BigEndianUtils.readUnsigned16(font, encoding);
            int encodingId = BigEndianUtils.readUnsigned16(font, encoding + CMAP_ENCODING_ID_OFFSET);
            boolean windowsUnicode = encodingId == WINDOWS_UNICODE_BMP_ENCODING || encodingId == WINDOWS_UNICODE_FULL_ENCODING;

            if (platform == UNICODE_PLATFORM || platform == WINDOWS_PLATFORM && windowsUnicode) {
                subtable = cmap + (int) BigEndianUtils.readUnsigned32(font, encoding + CMAP_SUBTABLE_OFFSET_FIELD);
            }
        }

        if (subtable < 0 || subtable >= end) {
            return new byte[0];
        }

        return Arrays.copyOfRange(font, subtable, (int) end);
    }


    /**
     * The kerning values by left and right glyph index.
     */
    private final @NotNull Map<Long, Short> pairs;
    /**
     * The character map subtable and the rest of the {@code cmap} table after it.
     */
    private final byte @NotNull [] characterMap;

    private KernTable(@NotNull Map<Long, Short> pairs, byte @NotNull [] characterMap) {
        this.pairs        = pairs;
        this.characterMap = characterMap;
    }

    /**
     * Returns the kerning of a character pair.
     *
     * @param leftCodePoint  the Unicode code point of the left character
     * @param rightCodePoint the Unicode code point of the right character
     * @return the kerning in font units, {@code 0} without a pair
     */
    int getKerning(int leftCodePoint, int rightCodePoint) {
        if (this.pairs.isEmpty()) {
            return 0;
        }

        Short pair = this.pairs.get((long) this.findGlyphIndex(leftCodePoint) << KERNING_GLYPH_INDEX_SHIFT | this.findGlyphIndex(rightCodePoint));

        return pair == null ? 0 : pair;
    }

    /**
     * Returns the glyph index of a character in the character map.
     *
     * @param codePoint the Unicode code point
     * @return the glyph index, {@code 0} when the map does not hold the character
     */
    int findGlyphIndex(int codePoint) {
        if (codePoint < 0) {
            return 0;
        }

        int format = this.readUnsigned16(0);

        if (format == BYTE_FORMAT) {
            int length = this.readUnsigned16(BYTE_LENGTH_OFFSET);

            return codePoint < length - BYTE_GLYPHS_OFFSET ? this.readUnsigned8(BYTE_GLYPHS_OFFSET + codePoint) : 0;
        }

        if (format == TRIMMED_FORMAT) {
            int first = this.readUnsigned16(TRIMMED_FIRST_CODE_OFFSET);
            int count = this.readUnsigned16(TRIMMED_COUNT_OFFSET);

            if (codePoint < first || codePoint >= first + count) {
                return 0;
            }

            return this.readUnsigned16(TRIMMED_GLYPHS_OFFSET + (codePoint - first) * UNSIGNED_16_SIZE);
        }

        if (format == SEGMENT_FORMAT) {
            return this.findSegmentGlyphIndex(codePoint);
        }

        if (format == SEGMENTED_COVERAGE_FORMAT || format == MANY_TO_ONE_FORMAT) {
            return this.findGroupGlyphIndex(codePoint, format == MANY_TO_ONE_FORMAT);
        }

        return 0;
    }

    /**
     * Returns the glyph index of a character in a format {@code 4} map: a binary search of the segment end codes by the search range, entry
     * selector and range shift fields.
     *
     * @param codePoint the Unicode code point
     * @return the glyph index, {@code 0} when no segment holds the character
     */
    private int findSegmentGlyphIndex(int codePoint) {
        if (codePoint > LARGEST_SEGMENT_CODE_POINT) {
            return 0;
        }

        int segmentCount = this.readUnsigned16(SEGMENT_COUNT_OFFSET) >> 1;
        int searchRange = this.readUnsigned16(SEGMENT_SEARCH_RANGE_OFFSET) >> 1;
        int entrySelector = this.readUnsigned16(SEGMENT_ENTRY_SELECTOR_OFFSET);
        int rangeShift = this.readUnsigned16(SEGMENT_RANGE_SHIFT_OFFSET) >> 1;
        int search = SEGMENT_END_CODES_OFFSET;

        if (codePoint >= this.readUnsigned16(search + rangeShift * UNSIGNED_16_SIZE)) {
            search += rangeShift * UNSIGNED_16_SIZE;
        }

        // The search ends on the last end code below the character, and the segment is the one after it.
        search -= UNSIGNED_16_SIZE;

        for (; entrySelector > 0; entrySelector--) {
            searchRange >>= 1;

            if (codePoint > this.readUnsigned16(search + searchRange * UNSIGNED_16_SIZE)) {
                search += searchRange * UNSIGNED_16_SIZE;
            }
        }

        search += UNSIGNED_16_SIZE;

        int segment = ((search - SEGMENT_END_CODES_OFFSET) / UNSIGNED_16_SIZE) & UNSIGNED_16_MASK;
        int arraySize = segmentCount * UNSIGNED_16_SIZE;
        int segmentOffset = SEGMENT_END_CODES_OFFSET + SEGMENT_RESERVED_SIZE + segment * UNSIGNED_16_SIZE;
        int start = this.readUnsigned16(segmentOffset + arraySize * SEGMENT_START_CODES_ARRAYS);
        int last = this.readUnsigned16(SEGMENT_END_CODES_OFFSET + segment * UNSIGNED_16_SIZE);

        if (codePoint < start || codePoint > last) {
            return 0;
        }

        int rangeOffsetPosition = segmentOffset + arraySize * SEGMENT_RANGE_OFFSETS_ARRAYS;
        int rangeOffset = this.readUnsigned16(rangeOffsetPosition);

        if (rangeOffset == 0) {
            return (codePoint + (short) this.readUnsigned16(segmentOffset + arraySize * SEGMENT_DELTAS_ARRAYS)) & UNSIGNED_16_MASK;
        }

        return this.readUnsigned16(rangeOffsetPosition + rangeOffset + (codePoint - start) * UNSIGNED_16_SIZE);
    }

    /**
     * Returns the glyph index of a character in a format {@code 12} or {@code 13} map: a binary search of the groups.
     *
     * @param codePoint the Unicode code point
     * @param manyToOne whether every character of a group has the group's glyph (format {@code 13})
     * @return the glyph index, {@code 0} when no group holds the character
     */
    private int findGroupGlyphIndex(int codePoint, boolean manyToOne) {
        int low = 0;
        int high = (int) this.readUnsigned32(GROUP_COUNT_OFFSET);

        while (low < high) {
            int middle = low + ((high - low) >> 1);
            int group = GROUPS_OFFSET + middle * GROUP_SIZE;
            long startCode = this.readUnsigned32(group);
            long endCode = this.readUnsigned32(group + GROUP_END_CODE_OFFSET);

            if (codePoint < startCode) {
                high = middle;
            } else if (codePoint > endCode) {
                low = middle + 1;
            } else {
                long startGlyph = this.readUnsigned32(group + GROUP_GLYPH_OFFSET);

                return (int) (manyToOne ? startGlyph : startGlyph + codePoint - startCode);
            }
        }

        return 0;
    }

    private int readUnsigned8(int offset) {
        return offset >= 0 && offset < this.characterMap.length ? this.characterMap[offset] & BYTE_MASK : 0;
    }

    private int readUnsigned16(int offset) {
        return offset >= 0 && offset + UNSIGNED_16_SIZE <= this.characterMap.length ? BigEndianUtils.readUnsigned16(this.characterMap, offset) : 0;
    }

    private long readUnsigned32(int offset) {
        return offset >= 0 && offset + Integer.BYTES <= this.characterMap.length ? BigEndianUtils.readUnsigned32(this.characterMap, offset) : 0;
    }
}
