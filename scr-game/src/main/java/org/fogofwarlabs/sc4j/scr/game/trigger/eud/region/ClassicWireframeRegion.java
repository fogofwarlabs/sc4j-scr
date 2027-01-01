package org.fogofwarlabs.sc4j.scr.game.trigger.eud.region;

import org.fogofwarlabs.sc4j.base.binary.LittleEndianUtils;
import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.StateScope;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.fogofwarlabs.sc4j.scr.game.state.GameData;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.ClassicRegion;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.ClassicStorageChanges;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.MemoryLayout;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.zip.CRC32;

/**
 * The emulation's copy of a wireframe GRP file, cut or padded to a fixed size: in {@link MemoryLayout#X86} the file itself, in
 * {@link MemoryLayout#X64} the header, the frame entries widened to {@code 12} bytes and the frame data. Reads and writes reach every byte of the
 * copy.
 * <p>
 * Once a write reached the copy, a wireframe frame shows the installed frame whose picture the copy holds for it ({@link #findShownFrame}). Pictures
 * are compared by the CRC-32 of their decoded pixels.
 *
 * @implSpec The pictures of the copy are decoded from frame entries read {@code 8} bytes apart, those of the installed file from its own entries.
 */
public final class ClassicWireframeRegion implements ClassicRegion {
    /**
     * The size of a GRP header: the frame count, width and height WORDs.
     */
    private static final int HEADER_SIZE = 6;
    /**
     * The size of a GRP frame entry: x, y, width and height bytes and the data offset DWORD.
     */
    private static final int FRAME_ENTRY_SIZE = 8;
    private static final int FRAME_WIDTH_OFFSET = 2;
    private static final int FRAME_HEIGHT_OFFSET = 3;
    private static final int FRAME_DATA_OFFSET = 4;
    /**
     * The bits of the data offset DWORD that hold the offset.
     */
    private static final int DATA_OFFSET_MASK = 0x7FFFFFFF;
    /**
     * The bytes each frame entry grows by when its data offset becomes a QWORD.
     */
    private static final int FRAME_ENTRY_GROWTH = Long.BYTES - Integer.BYTES;

    /**
     * The picture buffer the frames are decoded into.
     */
    private static final int PICTURE_WIDTH = 0x10E;
    private static final int PICTURE_HEIGHT = 0x5C;
    /**
     * The value of a picture pixel no frame data wrote.
     */
    private static final byte EMPTY_PIXEL = (byte) 0xFF;

    /**
     * The control byte of a run of skipped pixels: the bit and the length bits below it.
     */
    private static final int SKIP_BIT = 0x80;
    private static final int SKIP_LENGTH_MASK = 0x7F;
    /**
     * The control byte of a run of one colour: the bit and the length bits below it.
     */
    private static final int REPEAT_BIT = 0x40;
    private static final int REPEAT_LENGTH_MASK = 0x3F;

    /**
     * The picture key of a frame that cannot be decoded.
     */
    private static final int INVALID_KEY = 0xFFFFFFFF;

    /**
     * The wireframe GRP files the emulation copies.
     */
    public enum Sheet {
        /**
         * The wireframe of a single selected unit.
         */
        SELECTED("unit/wirefram/wirefram.grp", 0x190913E0, 0x4AED5),
        /**
         * The wireframes of a selected group.
         */
        GROUP("unit/wirefram/grpwire.grp", 0x190DC2C0, 0xBE4A),
        /**
         * The wireframes of the units in a transport.
         */
        CARGO("unit/wirefram/tranwire.grp", 0x190E8110, 0xC807);

        private final @NotNull String file;

        private final int base;
        private final int size;

        Sheet(@NotNull String file, int base, int size) {
            this.file = file;

            this.base = base;
            this.size = size;
        }

        /**
         * @return the installed GRP file
         */
        public @NotNull String getFile() {
            return this.file;
        }

        /**
         * @return the classic address of the copy
         */
        public int getBase() {
            return this.base;
        }

        /**
         * @return the size of the copy in bytes
         */
        public int getSize() {
            return this.size;
        }
    }


    /**
     * Creates a {@link ClassicWireframeRegion} instance over a copy of the installed file of a sheet, in the memory layout of the game data.
     *
     * @param gameData the installed game data
     * @param sheet    the sheet
     * @return the created {@link ClassicWireframeRegion} instance
     * @throws UncheckedIOException if the installed file cannot be read
     */
    public static @NotNull ClassicWireframeRegion load(@NotNull GameData gameData, @NotNull Sheet sheet) {
        try {
            return new ClassicWireframeRegion(sheet.getBase(), sheet.getSize(), gameData.readInstalledFile(sheet.getFile()),
                                              gameData.getMemoryLayout());
        } catch (IOException exception) {
            throw Exceptions.newUncheckedIOException(exception, "The EUD wireframe copy needs {0}.", sheet.getFile());
        }
    }

    /**
     * Creates the bytes of a copy: in {@link MemoryLayout#X86} the file, in {@link MemoryLayout#X64} the GRP header, the frame entries widened to
     * 12 bytes and their frame data, where each data offset becomes a QWORD adjusted by the table growth. The result is cut or padded to the
     * given size.
     *
     * @param file   the installed GRP file
     * @param size   the buffer size
     * @param layout the memory layout
     * @return the buffer
     * @throws IOException if the file is not a GRP whose frame table fits
     */
    private static byte @NotNull [] createCopy(byte @NotNull [] file, int size, @NotNull MemoryLayout layout) throws IOException {
        if (file.length < HEADER_SIZE) {
            throw Exceptions.newIOException("A wireframe GRP needs its 6-byte header.");
        }

        int frames = LittleEndianUtils.readUnsigned16(file, 0);
        int table = HEADER_SIZE + frames * FRAME_ENTRY_SIZE;

        if (table > file.length) {
            throw Exceptions.newIOException("The wireframe GRP frame table exceeds the file.");
        }

        if (layout == MemoryLayout.X86) {
            return Arrays.copyOf(file, size);
        }

        ByteBuffer destination = ByteBuffer.allocate(file.length + frames * FRAME_ENTRY_GROWTH).order(ByteOrder.LITTLE_ENDIAN);

        destination.put(file, 0, HEADER_SIZE);

        for (int frame = 0; frame < frames; frame++) {
            int entry = HEADER_SIZE + frame * FRAME_ENTRY_SIZE;

            destination.put(file, entry, FRAME_DATA_OFFSET);
            destination.putLong(Integer.toUnsignedLong(LittleEndianUtils.readInt32(file, entry + FRAME_DATA_OFFSET)) +
                                frames * (long) FRAME_ENTRY_GROWTH);
        }

        destination.put(file, table, file.length - table);

        return Arrays.copyOf(destination.array(), size);
    }

    /**
     * Computes the picture key of every frame of GRP bytes, the frame count of the header many.
     *
     * @param bytes the GRP bytes
     * @return the CRC-32 of each decoded picture, {@link #INVALID_KEY} for a frame that cannot be decoded
     */
    private static int @NotNull [] computePictureKeys(byte @NotNull [] bytes) {
        int[] keys = new int[LittleEndianUtils.readUnsigned16(bytes, 0)];
        byte[] picture = new byte[PICTURE_WIDTH * PICTURE_HEIGHT];
        CRC32 checksum = new CRC32();

        for (int frame = 0; frame < keys.length; frame++) {
            Arrays.fill(picture, EMPTY_PIXEL);

            int length = decodeFrame(bytes, HEADER_SIZE + frame * FRAME_ENTRY_SIZE, picture);

            if (length < 0) {
                keys[frame] = INVALID_KEY;

                continue;
            }

            checksum.reset();
            checksum.update(picture, 0, length);

            keys[frame] = (int) checksum.getValue();
        }

        return keys;
    }

    /**
     * Decodes a frame into the picture buffer. The rows follow each other at the frame width plus the picture width; skipped pixels keep their
     * value, and a run of single colours advances neither the picture nor the data.
     *
     * @param bytes   the GRP bytes
     * @param entry   the offset of the frame entry
     * @param picture the picture buffer
     * @return the picture bytes the rows cover, or {@code -1} if the frame cannot be decoded or leaves the bytes or the picture
     */
    private static int decodeFrame(byte @NotNull [] bytes, int entry, byte @NotNull [] picture) {
        if (entry + FRAME_ENTRY_SIZE > bytes.length) {
            return -1;
        }

        int width = bytes[entry + FRAME_WIDTH_OFFSET] & BYTE_MASK;
        int height = bytes[entry + FRAME_HEIGHT_OFFSET] & BYTE_MASK;
        long start = LittleEndianUtils.readInt32(bytes, entry + FRAME_DATA_OFFSET) & DATA_OFFSET_MASK;
        int position = 0;

        for (int row = 0; row < height; row++) {
            long rowEntry = start + (long) row * Short.BYTES;

            if (rowEntry + Short.BYTES > bytes.length) {
                return -1;
            }

            int rowOffset = (short) LittleEndianUtils.readUnsigned16(bytes, (int) rowEntry);

            if (rowOffset <= 0) {
                return -1;
            }

            position = decodeRow(bytes, start + rowOffset, width, picture, position);

            if (position < 0) {
                return -1;
            }

            position += PICTURE_WIDTH;
        }

        return position <= picture.length ? position : -1;
    }

    /**
     * Decodes a row of a frame.
     *
     * @param bytes    the GRP bytes
     * @param data     the offset of the row's data
     * @param width    the frame width
     * @param picture  the picture buffer
     * @param position the row's place in the picture
     * @return the place after the row, or {@code -1} if the row cannot be decoded or leaves the bytes or the picture
     */
    private static int decodeRow(byte @NotNull [] bytes, long data, int width, byte @NotNull [] picture, int position) {
        int remaining = width;

        while (remaining > 0) {
            if (data >= bytes.length) {
                return -1;
            }

            int control = bytes[(int) data++] & BYTE_MASK;

            if ((control & SKIP_BIT) != 0) {
                int skipped = control & SKIP_LENGTH_MASK;

                position += Math.min(skipped, remaining);
                remaining -= skipped;

                continue;
            }

            if ((control & REPEAT_BIT) == 0) {
                if (control == 0) {
                    return -1;
                }

                remaining -= control;

                continue;
            }

            int repeated = control & REPEAT_LENGTH_MASK;
            int written = Math.min(repeated, remaining);

            if (written == 0 || data >= bytes.length || position + written > picture.length) {
                return -1;
            }

            Arrays.fill(picture, position, position + written, bytes[(int) data++]);

            position += written;
            remaining -= repeated;
        }

        return position;
    }


    private final int base;

    private final byte @NotNull [] file;
    private final byte @NotNull [] bytes;
    private final @NotNull ClassicStorageChanges changes;

    /**
     * Whether a write has reached the copy.
     */
    private boolean written;

    /**
     * The last installed frame of each picture key, or {@code null} until the first use.
     */
    private @Nullable Map<@NotNull Integer, @NotNull Integer> installedFrames;
    /**
     * The picture keys of the copy, or {@code null} after a write until the next use.
     */
    private int @Nullable [] pictureKeys;


    /**
     * Creates a {@link ClassicWireframeRegion} instance over a copy of a GRP file.
     *
     * @param base   the classic base
     * @param size   the size of the copy in bytes
     * @param file   the GRP file, retained
     * @param layout the memory layout of the copy
     * @throws IOException if the file is not a GRP whose frame table fits
     */
    public ClassicWireframeRegion(int base, int size, byte @NotNull [] file, @NotNull MemoryLayout layout) throws IOException {
        this.base = base;

        this.file    = file;
        this.bytes   = createCopy(file, size, layout);
        this.changes = new ClassicStorageChanges(this.bytes);

        this.written = false;

        this.installedFrames = null;
        this.pictureKeys     = null;
    }

    /**
     * @return the classic base address
     */
    @Override
    public int getBase() {
        return this.base;
    }

    /**
     * @return the size in bytes
     */
    @Override
    public int getSize() {
        return this.bytes.length;
    }


    /**
     * Finds the frame shown for a wireframe frame: the last installed frame with the picture the written copy holds for the frame.
     *
     * @param frame the wireframe frame
     * @return the shown frame, which is the frame itself before the first write, for a frame the copy lacks and for a picture that no installed frame has
     */
    public int findShownFrame(int frame) {
        if (!this.written) {
            return frame;
        }

        int[] keys = this.pictureKeys;

        if (keys == null) {
            keys             = computePictureKeys(this.bytes);
            this.pictureKeys = keys;
        }

        return frame < 0 || frame >= keys.length ? frame : this.getInstalledFrames().getOrDefault(keys[frame], frame);
    }

    private @NotNull Map<@NotNull Integer, @NotNull Integer> getInstalledFrames() {
        Map<Integer, Integer> frames = this.installedFrames;

        if (frames == null) {
            int[] keys = computePictureKeys(this.file);

            frames = new HashMap<>();

            for (int frame = 0; frame < keys.length; frame++) {
                frames.put(keys[frame], frame);
            }

            this.installedFrames = frames;
        }

        return frames;
    }

    /**
     * Reads the unsigned byte at an offset.
     *
     * @param offset the byte offset, below {@link #getSize()}
     * @return the unsigned byte at the offset
     */
    @Override
    public int readByte(int offset) {
        return this.bytes[offset] & BYTE_MASK;
    }

    /**
     * Stores one byte, changing the domain state that holds it.
     *
     * @param offset the byte offset, below {@link #getSize()}
     * @param value  the byte value in the low eight bits
     */
    @Override
    public void writeByte(int offset, int value) {
        this.changes.prepareWrite();

        this.bytes[offset] = (byte) value;
        this.written       = true;
        this.pictureKeys   = null;
    }

    /**
     * Mixes the region's own state, which {@link #writeSnapshot} writes, into the state hash, as the pass of a scope holds it.
     * <p>
     * Mixes the copy ({@link ClassicStorageChanges#contributeStateHash}) and whether a write has reached it.
     *
     * @param hash  the hash being computed
     * @param scope the scope of the pass, {@link StateScope#SHARED} for the shared state hash or {@link StateScope#MACHINE} for the full one
     */
    @Override
    public void contributeStateHash(@NotNull StateHash hash, @NotNull StateScope scope) {
        this.changes.contributeStateHash(hash);
        hash.mixBoolean(this.written);
    }

    /**
     * Writes this part of the simulation state.
     * <p>
     * Writes the copy ({@link ClassicStorageChanges#writeSnapshot}) and whether a write has reached it.
     *
     * @param writer the writer of the snapshot
     */
    @Override
    public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        this.changes.writeSnapshot(writer);
        writer.writeBoolean(this.written);
    }

    /**
     * Reads this part of the simulation state back, replacing the current values.
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the snapshot ends early or its values do not fit this part
     */
    @Override
    public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        this.changes.readSnapshot(reader);

        this.written     = reader.readBoolean();
        this.pictureKeys = null;
    }
}
