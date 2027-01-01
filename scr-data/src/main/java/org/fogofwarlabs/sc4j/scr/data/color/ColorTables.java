package org.fogofwarlabs.sc4j.scr.data.color;

import org.fogofwarlabs.sc4j.base.binary.LittleEndianUtils;
import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.resource.ResourceTypes;
import org.fogofwarlabs.sc4j.engine.resource.graphics.Palette;
import org.fogofwarlabs.sc4j.engine.state.snapshot.LocalSnapshotContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.fogofwarlabs.sc4j.scr.data.format.image.IndexedPictureUtils;
import org.fogofwarlabs.sc4j.scr.data.format.terrain.TerrainTileset;
import org.fogofwarlabs.sc4j.scr.data.resource.ScrResourceKeys;
import org.fogofwarlabs.sc4j.scr.data.resource.ScrResourceProvider;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.util.Arrays;

/**
 * Holds the colours a game is drawn with: the palette and the other tables of {@link ColorTable}, and the shown palette. A table of palette
 * indices gives a colour of the palette.
 * <p>
 * The palette changes only when it is loaded or written. The shown palette is a copy of the palette that the colour cycles change; the world is
 * drawn in its colours. The palette is copied when the tables are loaded and when {@link #showPalette} is called, so a written palette entry
 * changes the interface immediately and the world after the next copy.
 * <p>
 * The colours are local state of the game that its frames may write: the state hash leaves them out and the local section of the game's snapshot
 * holds them ({@link #writeLocalSnapshot}). A drawing cache made from the colours is remade when the change counts differ.
 */
public final class ColorTables implements LocalSnapshotContributor {
    /**
     * The number of palette entries.
     */
    public static final int PALETTE_ENTRIES = 256;
    /**
     * The number of text colour codes.
     */
    public static final int TEXT_CODES = 32;
    /**
     * The channels of a shared colour ({@link #getSharedChannel}).
     */
    public static final int RED = 0;
    public static final int GREEN = 1;
    public static final int BLUE = 2;
    public static final int ALPHA = 3;

    /**
     * The number of channels of a shared colour.
     */
    private static final int SHARED_CHANNELS = 4;

    /**
     * The colour-cycling palette ranges by tileset, as first and last entry.
     */
    private static final int @NotNull [] @NotNull [] CYCLING_RANGES = {
            {1, 6, 7, 13, 248, 254}, {}, {}, {1, 4, 5, 8, 9, 12},
            {1, 6, 7, 13, 248, 254}, {1, 13, 248, 254}, {1, 13, 248, 254}, {1, 13, 248, 254}
    };

    /**
     * The row of {@link ColorTable#TEXT} of every text colour code.
     */
    private static final int @NotNull [] TEXT_ROWS = {
            0, 0, 0, 1, 2, 3, 4, 5, 8, 0, 0, 0, 0, 0, 9, 10,
            11, 12, 0, 0, 0, 13, 14, 15, 16, 17, 0, 18, 19, 20, 21, 23
    };
    /**
     * The entries of a text row and the entry that colours the glyphs.
     */
    private static final int TEXT_ROW_SIZE = 8;
    private static final int TEXT_COLOR_ENTRY = 1;
    /**
     * The size of {@code game/tFontGam.pcx} in pixels, one pixel for each entry of the text rows.
     */
    private static final int TEXT_PICTURE_WIDTH = 64;
    private static final int TEXT_PICTURE_HEIGHT = 3;

    /**
     * The entries of a circle group and the entry that colours the circle.
     */
    private static final int CIRCLE_GROUP_SIZE = 8;
    private static final int CIRCLE_COLOR_ENTRY = 3;
    /**
     * The entries of {@code game/tselect.pcx}, three circle groups. The other groups start with entries of {@code 0}.
     */
    private static final int START_CIRCLE_ENTRIES = 24;

    /**
     * The entries of {@code game/twire.pcx}. The other wireframe entries start with {@code 0}.
     */
    private static final int START_WIREFRAME_ENTRIES = 24;
    /**
     * The start of {@link ColorTable#TINT}: ten rows of the odd randomizer table, ten rows of the even randomizer table, eight shield rows and six
     * rows of the fixed table, each table from its lowest band.
     */
    private static final byte @NotNull [] START_TINT = {
            0x0a, 0x0a, 0x0a, 0x0a, 0x0a, 0x0a, 0x0a, 0x00, 0x0a, 0x0a, 0x00, 0x00, 0x0a, 0x0a, 0x00, 0x01, 0x0a, 0x0a, 0x01, 0x01,
            0x0a, 0x00, 0x01, 0x01, 0x0a, 0x01, 0x01, 0x01, 0x00, 0x01, 0x01, 0x01, 0x00, 0x01, 0x01, 0x01, 0x01, 0x01, 0x01, 0x01,
            0x0a, 0x0a, 0x0a, 0x0a, 0x0a, 0x0a, 0x0a, 0x00, 0x0a, 0x0a, 0x00, 0x00, 0x0a, 0x00, 0x00, 0x00, 0x0a, 0x00, 0x00, 0x01,
            0x00, 0x00, 0x00, 0x01, 0x00, 0x00, 0x01, 0x01, 0x00, 0x01, 0x01, 0x01, 0x00, 0x01, 0x01, 0x01, 0x01, 0x01, 0x01, 0x01,
            0x02, 0x02, 0x09, 0x02, 0x08, 0x09, 0x07, 0x08, 0x06, 0x07, 0x05, 0x06, 0x04, 0x05, 0x03, 0x04,
            0x0e, 0x06, 0x07, 0x08, 0x13, 0x0b, 0x0d, 0x06, 0x13, 0x0b, 0x0a, 0x10,
            0x01, 0x12, 0x14, 0x10, 0x01, 0x12, 0x14, 0x0c, 0x00, 0x01, 0x12, 0x0a
    };

    private static final int BYTE_MASK = 0xFF;
    /**
     * The alpha byte of an opaque {@code 0xRRGGBBAA} colour.
     */
    private static final int OPAQUE = 0xFF;
    /**
     * The shift of a DWORD's position inside a table to its byte offset.
     */
    private static final int DWORD_SHIFT = 2;
    /**
     * The mask of a byte's position inside its aligned DWORD.
     */
    private static final int DWORD_OFFSET_MASK = Integer.BYTES - 1;

    /**
     * Returns the colour-cycling palette ranges of a tileset.
     *
     * @param tileset the tileset index
     * @return the first and the last palette entry of every range, in cycle order
     * @throws UnsupportedOperationException if {@code tileset} is not one of the eight tilesets
     */
    public static int @NotNull [] getCyclingRanges(int tileset) {
        if (tileset < 0 || tileset >= CYCLING_RANGES.length) {
            throw Exceptions.newUnsupportedOperationException("Tileset {0} has no colour cycles.", tileset);
        }

        return CYCLING_RANGES[tileset].clone();
    }

    private static byte @NotNull [] loadIndices(@NotNull ScrResourceProvider resources, @NotNull String path, int width, int height) throws IOException {
        return IndexedPictureUtils.copyIndices(resources.load(ResourceTypes.SPRITE_SHEET, ScrResourceKeys.ofPcx(path)), width, height);
    }


    private final int @NotNull [] palette;
    private final int @NotNull [] shownPalette;
    private final boolean @NotNull [] cyclingEntries;

    /**
     * The bytes of every table by {@link ColorTable#ordinal()}; those of {@link ColorTable#PALETTE} are empty.
     */
    private final byte @NotNull [] @NotNull [] tables;

    private long paletteChangeCount;
    private long shownPaletteChangeCount;
    private long fixedShownPaletteChangeCount;
    private long tableChangeCount;

    /**
     * Creates a {@link ColorTables} instance with the start values of {@link ColorTable#TINT} and {@link ColorTable#SHARED}. The other tables hold
     * {@code 0} until {@link #load}.
     */
    public ColorTables() {
        this.palette        = new int[PALETTE_ENTRIES];
        this.shownPalette   = new int[PALETTE_ENTRIES];
        this.cyclingEntries = new boolean[PALETTE_ENTRIES];

        this.tables = new byte[ColorTable.values().length][];

        for (ColorTable table : ColorTable.values()) {
            this.tables[table.ordinal()] = new byte[table == ColorTable.PALETTE ? 0 : table.getSize()];
        }

        this.paletteChangeCount           = 0;
        this.shownPaletteChangeCount      = 0;
        this.fixedShownPaletteChangeCount = 0;
        this.tableChangeCount             = 0;

        this.resetConstantTables();
    }

    /**
     * @return the number of changes of palette entries so far
     */
    public long getPaletteChangeCount() {
        return this.paletteChangeCount;
    }

    /**
     * @return the number of changes of shown palette entries so far, colour cycling included
     */
    public long getShownPaletteChangeCount() {
        return this.shownPaletteChangeCount;
    }

    /**
     * @return the number of changes so far of shown palette entries outside the colour-cycling ranges of the tileset
     */
    public long getFixedShownPaletteChangeCount() {
        return this.fixedShownPaletteChangeCount;
    }

    /**
     * @return the number of changes so far of the tables other than {@link ColorTable#PALETTE}
     */
    public long getTableChangeCount() {
        return this.tableChangeCount;
    }

    /**
     * Tests whether a palette entry belongs to a colour-cycling range of the tileset.
     *
     * @param index the palette index from {@code 0} through {@code 255}
     * @return {@code true} if the entry cycles, {@code false} otherwise
     */
    public boolean isCyclingEntry(int index) {
        return this.cyclingEntries[index];
    }

    /**
     * @param index the palette index, its low eight bits
     * @return the packed opaque {@code 0xRRGGBBAA} colour
     */
    public int getPaletteColor(int index) {
        return Integer.reverseBytes(this.palette[index & BYTE_MASK]) & ~BYTE_MASK | OPAQUE;
    }

    /**
     * @param index the palette index from {@code 0} through {@code 255}
     * @return the palette entry {@code 0x00BBGGRR}
     */
    public int getPaletteDword(int index) {
        return this.palette[index];
    }

    /**
     * Sets a palette entry.
     *
     * @param index the palette index from {@code 0} through {@code 255}
     * @param value the entry {@code 0x00BBGGRR}
     */
    public void setPaletteDword(int index, int value) {
        if (this.palette[index] == value) {
            return;
        }

        this.palette[index] = value;
        this.paletteChangeCount++;
    }

    /**
     * @param index the palette index from {@code 0} through {@code 255}
     * @return the shown palette entry {@code 0x00BBGGRR}
     */
    public int getShownPaletteDword(int index) {
        return this.shownPalette[index];
    }

    /**
     * Sets a shown palette entry. The palette keeps its entry.
     *
     * @param index the palette index from {@code 0} through {@code 255}
     * @param value the entry {@code 0x00BBGGRR}
     */
    public void setShownPaletteDword(int index, int value) {
        if (this.shownPalette[index] == value) {
            return;
        }

        this.shownPalette[index] = value;
        this.shownPaletteChangeCount++;

        if (!this.cyclingEntries[index]) {
            this.fixedShownPaletteChangeCount++;
        }
    }

    /**
     * Returns the colour of a text colour code. A code without a row of its own has the colour of the first row.
     *
     * @param code the colour code
     * @return the packed opaque {@code 0xRRGGBBAA} colour
     */
    public int getTextColor(int code) {
        int row = code >= 0 && code < TEXT_CODES ? TEXT_ROWS[code] : 0;

        return this.getPaletteColor(this.getTableByte(ColorTable.TEXT, row * TEXT_ROW_SIZE + TEXT_COLOR_ENTRY));
    }

    /**
     * @param color the interface colour
     * @return the packed opaque {@code 0xRRGGBBAA} colour
     */
    public int getNearestColor(@NotNull NearestColor color) {
        return this.getPaletteColor(this.getTableByte(ColorTable.NEAREST, color.ordinal()));
    }

    /**
     * @param group the circle group, its low eight bits
     * @return the palette index of the colour of a circle
     */
    public int getCirclePaletteIndex(int group) {
        return this.getTableByte(ColorTable.CIRCLES, (group & BYTE_MASK) * CIRCLE_GROUP_SIZE + CIRCLE_COLOR_ENTRY);
    }

    /**
     * @param group the circle group, its low eight bits
     * @return the packed opaque {@code 0xRRGGBBAA} colour
     */
    public int getCircleColor(int group) {
        return this.getPaletteColor(this.getCirclePaletteIndex(group));
    }

    /**
     * @param entry the wireframe entry, its low eight bits
     * @return the packed opaque {@code 0xRRGGBBAA} colour
     */
    public int getWireframeColor(int entry) {
        return this.getPaletteColor(this.getTableByte(ColorTable.WIREFRAME, entry & BYTE_MASK));
    }

    /**
     * Returns the wireframe entry at an index of {@link ColorTable#TINT}.
     *
     * @param index the index
     * @return the wireframe entry, {@code 0} outside the table
     */
    public int getWireframeEntry(long index) {
        return index >= 0 && index < ColorTable.TINT.getSize() ? this.getTableByte(ColorTable.TINT, (int) index) : 0;
    }

    /**
     * Returns a shared colour in eight bits per channel, each channel limited to {@code 0} through {@code 1}.
     *
     * @param color the shared colour
     * @return the packed opaque {@code 0xRRGGBBAA} colour
     */
    public int getSharedColor(@NotNull SharedColor color) {
        int red = Math.round(Math.clamp(this.getSharedChannel(color, RED), 0, 1) * BYTE_MASK);
        int green = Math.round(Math.clamp(this.getSharedChannel(color, GREEN), 0, 1) * BYTE_MASK);
        int blue = Math.round(Math.clamp(this.getSharedChannel(color, BLUE), 0, 1) * BYTE_MASK);

        return red << 3 * Byte.SIZE | green << 2 * Byte.SIZE | blue << Byte.SIZE | OPAQUE;
    }

    /**
     * Returns a channel of a shared colour. The value is {@code 0} for a channel that is not a number, and the largest finite value of the same
     * sign for an infinite channel.
     *
     * @param color   the shared colour
     * @param channel {@link #RED}, {@link #GREEN}, {@link #BLUE} or {@link #ALPHA}
     * @return the channel value, which may lie outside {@code 0} through {@code 1}
     */
    public float getSharedChannel(@NotNull SharedColor color, int channel) {
        int offset = (color.ordinal() * SHARED_CHANNELS + channel) * Float.BYTES;
        float value = Float.intBitsToFloat(LittleEndianUtils.readInt32(this.tables[ColorTable.SHARED.ordinal()], offset));

        return Float.isNaN(value) ? 0 : Math.clamp(value, -Float.MAX_VALUE, Float.MAX_VALUE);
    }

    private int getTableByte(@NotNull ColorTable table, int offset) {
        return Byte.toUnsignedInt(this.tables[table.ordinal()][offset]);
    }

    private void setTableByte(@NotNull ColorTable table, int offset, int value) {
        this.tables[table.ordinal()][offset] = (byte) value;
    }


    /**
     * Sets every table to its start values for a tileset: the palette and the palette index tables of the installation, the palette entries nearest
     * to the interface colours ({@link #findNearestEntry}), and the tint entries and shared colours of a new game. The shown palette is
     * set to the loaded palette.
     *
     * @param resources the resource provider of the installation
     * @param tileset   the map tileset index from {@code 0} through {@code 7}
     * @throws IOException if the tileset index is unsupported or a table is missing or malformed
     */
    public void load(@NotNull ScrResourceProvider resources, int tileset) throws IOException {
        if (tileset < 0 || tileset >= TerrainTileset.TILESET_COUNT) {
            throw Exceptions.newIOException("Unsupported tileset index: {0}", tileset);
        }

        Palette source = resources.load(ResourceTypes.PALETTE, ScrResourceKeys.ofTilesetPalette(tileset));

        if (source.getSize() != PALETTE_ENTRIES) {
            throw Exceptions.newIOException("The WPE palette must have 256 four-byte entries.");
        }

        byte[] text = loadIndices(resources, "game/tFontGam.pcx", TEXT_PICTURE_WIDTH, TEXT_PICTURE_HEIGHT);
        byte[] circles = loadIndices(resources, "game/tselect.pcx", START_CIRCLE_ENTRIES, 1);
        byte[] wireframe = loadIndices(resources, "game/twire.pcx", START_WIREFRAME_ENTRIES, 1);

        Arrays.fill(this.cyclingEntries, false);

        for (int index = 0; index < CYCLING_RANGES[tileset].length; index += 2) {
            Arrays.fill(this.cyclingEntries, CYCLING_RANGES[tileset][index], CYCLING_RANGES[tileset][index + 1] + 1, true);
        }

        for (int index = 0; index < PALETTE_ENTRIES; index++) {
            this.palette[index] = Integer.reverseBytes(source.getColor(index)) >>> Byte.SIZE;
        }

        this.resetTable(ColorTable.TEXT, text);
        this.resetTable(ColorTable.CIRCLES, circles);
        this.resetTable(ColorTable.WIREFRAME, wireframe);
        this.resetTable(ColorTable.NEAREST, new byte[0]);

        for (NearestColor color : NearestColor.values()) {
            this.setTableByte(ColorTable.NEAREST, color.ordinal(), this.findNearestEntry(color.getTarget()));
        }

        this.resetConstantTables();

        this.paletteChangeCount++;
        this.tableChangeCount++;

        this.showPalette();
    }

    /**
     * Copies the palette into the shown palette, the entries that the colour cycles changed included.
     */
    public void showPalette() {
        for (int index = 0; index < PALETTE_ENTRIES; index++) {
            this.setShownPaletteDword(index, this.palette[index]);
        }
    }

    private void resetConstantTables() {
        this.resetTable(ColorTable.TINT, START_TINT);

        byte[] shared = this.tables[ColorTable.SHARED.ordinal()];

        for (SharedColor color : SharedColor.values()) {
            int offset = color.ordinal() * SHARED_CHANNELS * Float.BYTES;

            LittleEndianUtils.writeInt32(shared, offset + RED * Float.BYTES, Float.floatToRawIntBits(color.getStartRed()));
            LittleEndianUtils.writeInt32(shared, offset + GREEN * Float.BYTES, Float.floatToRawIntBits(color.getStartGreen()));
            LittleEndianUtils.writeInt32(shared, offset + BLUE * Float.BYTES, Float.floatToRawIntBits(color.getStartBlue()));
            LittleEndianUtils.writeInt32(shared, offset + ALPHA * Float.BYTES, Float.floatToRawIntBits(1));
        }
    }

    private void resetTable(@NotNull ColorTable table, byte @NotNull [] start) {
        byte[] bytes = this.tables[table.ordinal()];

        Arrays.fill(bytes, (byte) 0);
        System.arraycopy(start, 0, bytes, 0, start.length);
    }

    /**
     * Finds the entry of the current palette nearest to a colour by squared RGB distance. The entries {@code 1} through {@code 255} outside the
     * colour-cycling ranges are searched, retaining the first strictly smaller distance.
     *
     * @param rgb the packed {@code 0xRRGGBB} colour
     * @return the palette index
     */
    public int findNearestEntry(int rgb) {
        int red = rgb >>> 2 * Byte.SIZE & BYTE_MASK;
        int green = rgb >>> Byte.SIZE & BYTE_MASK;
        int blue = rgb & BYTE_MASK;
        int best = 0;
        int bestDistance = Integer.MAX_VALUE;

        for (int index = 1; index < PALETTE_ENTRIES; index++) {
            if (this.cyclingEntries[index]) {
                continue;
            }

            int entry = this.palette[index];
            int redDifference = (entry & BYTE_MASK) - red;
            int greenDifference = (entry >>> Byte.SIZE & BYTE_MASK) - green;
            int blueDifference = (entry >>> 2 * Byte.SIZE & BYTE_MASK) - blue;
            int distance = redDifference * redDifference + greenDifference * greenDifference + blueDifference * blueDifference;

            if (distance < bestDistance) {
                best         = index;
                bestDistance = distance;
            }
        }

        return best;
    }

    /**
     * Copies the text colours by colour code ({@link #getTextColor}).
     *
     * @return the packed {@code 0xRRGGBBAA} colours of the {@value #TEXT_CODES} codes
     */
    public int @NotNull [] copyTextColors() {
        int[] colors = new int[TEXT_CODES];

        for (int code = 0; code < colors.length; code++) {
            colors[code] = this.getTextColor(code);
        }

        return colors;
    }

    /**
     * Copies the shown palette.
     *
     * @param destination the array receiving the {@value #PALETTE_ENTRIES} entries {@code 0x00BBGGRR}
     */
    public void copyShownPalette(int @NotNull [] destination) {
        System.arraycopy(this.shownPalette, 0, destination, 0, PALETTE_ENTRIES);
    }

    /**
     * Stores one byte of a table.
     *
     * @param table  the table
     * @param offset the byte offset, below {@link ColorTable#getSize()}
     * @param value  the byte value in the low eight bits
     */
    public void writeByte(@NotNull ColorTable table, int offset, int value) {
        if (table == ColorTable.PALETTE) {
            int index = offset >>> DWORD_SHIFT;

            this.setPaletteDword(index, LittleEndianUtils.replaceByte(this.palette[index], (offset & DWORD_OFFSET_MASK) * Byte.SIZE, value));
        } else if (this.getTableByte(table, offset) != (value & BYTE_MASK)) {
            this.setTableByte(table, offset, value);

            this.tableChangeCount++;
        }
    }

    /**
     * Stores a little-endian DWORD of a table.
     *
     * @param table  the table
     * @param offset the byte offset of the DWORD, aligned to a DWORD
     * @param value  the DWORD
     */
    public void writeDword(@NotNull ColorTable table, int offset, int value) {
        if (table == ColorTable.PALETTE) {
            this.setPaletteDword(offset >>> DWORD_SHIFT, value);
        } else if (LittleEndianUtils.readInt32(this.tables[table.ordinal()], offset) != value) {
            LittleEndianUtils.writeInt32(this.tables[table.ordinal()], offset, value);

            this.tableChangeCount++;
        }
    }

    /**
     * Writes the local values of this part into the local section of a state snapshot.
     * <p>
     * Writes the palette and the shown palette, then the bytes of the other tables in the order of {@link ColorTable}.
     *
     * @param writer the writer of the snapshot
     */
    @Override
    public void writeLocalSnapshot(@NotNull StateSnapshotWriter writer) {
        writer.writeInts(this.palette);
        writer.writeInts(this.shownPalette);

        for (byte[] bytes : this.tables) {
            writer.writeByteRange(bytes, 0, bytes.length);
        }
    }

    /**
     * Reads the local values of this part back from the local section of a state snapshot, replacing the current values.
     * <p>
     * The change counts grow when the values differ.
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the local section ends early or its values do not fit this part
     */
    @Override
    public void readLocalSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        int[] colors = new int[PALETTE_ENTRIES];
        int[] shownColors = new int[PALETTE_ENTRIES];

        reader.readInts(colors);
        reader.readInts(shownColors);

        for (int index = 0; index < PALETTE_ENTRIES; index++) {
            this.setPaletteDword(index, colors[index]);
            this.setShownPaletteDword(index, shownColors[index]);
        }

        for (byte[] bytes : this.tables) {
            byte[] read = new byte[bytes.length];

            reader.readByteRange(read, 0, read.length);

            if (!Arrays.equals(read, bytes)) {
                System.arraycopy(read, 0, bytes, 0, bytes.length);

                this.tableChangeCount++;
            }
        }
    }
}
