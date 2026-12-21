package org.fogofwarlabs.sc4j.scr.game.save.section;

import org.fogofwarlabs.sc4j.scr.game.path.PathSystem;
import org.fogofwarlabs.sc4j.scr.game.save.SaveFileReader;
import org.fogofwarlabs.sc4j.scr.game.save.SaveFileWriter;
import org.fogofwarlabs.sc4j.scr.game.save.SaveGameContext;
import org.fogofwarlabs.sc4j.scr.game.save.SaveSection;
import org.fogofwarlabs.sc4j.scr.game.terrain.TerrainContours;
import org.fogofwarlabs.sc4j.scr.game.terrain.TerrainRegions;
import org.jetbrains.annotations.NotNull;

import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * Writes the extension block between triggers and selections: the DWORD size {@code 0}, or a nonzero DWORD size followed by a section.
 * <p>
 * The block is empty unless the game's current terrain contours are not the contours it started with ({@link PathSystem#getStartTerrainContours}).
 * The block then holds the start contours: the tag {@code STCT}, the regions ({@link TerrainRegions#writeSaveData}) and the contours
 * ({@link TerrainContours#writeSaveData}). A read restores them as the start contours ({@link PathSystem#restoreStartTerrainContours}) and
 * discards a block with another tag.
 */
public final class ExtensionBlockSection implements SaveSection {
    /**
     * The tag of a block that holds the start terrain contours.
     */
    static final int START_CONTOURS_TAG = 'S' | 'T' << Byte.SIZE | 'C' << Short.SIZE | 'T' << (Integer.SIZE - Byte.SIZE);

    /**
     * The size of the block header, the tag DWORD.
     */
    private static final int HEADER_SIZE = Integer.BYTES;

    /**
     * Creates an {@link ExtensionBlockSection} instance.
     */
    public ExtensionBlockSection() {
    }

    /**
     * Writes the part from the saved game.
     *
     * @param context the saved game
     * @param output  the file output
     */
    @Override
    public void write(@NotNull SaveGameContext context, @NotNull SaveFileWriter output) {
        PathSystem paths = context.getGame().getPathSystem();
        TerrainContours startContours = paths.getStartTerrainContours();

        if (startContours == null || startContours == paths.getTerrainContours()) {
            output.writeDword(0);

            return;
        }

        int contoursOffset = HEADER_SIZE + TerrainRegions.SAVED_SIZE;
        ByteBuffer data = ByteBuffer.allocate(contoursOffset + startContours.getSavedSize()).order(ByteOrder.LITTLE_ENDIAN);

        data.putInt(START_CONTOURS_TAG);
        startContours.getRegions().writeSaveData(data.slice(HEADER_SIZE, TerrainRegions.SAVED_SIZE).order(ByteOrder.LITTLE_ENDIAN));
        startContours.writeSaveData(data.slice(contoursOffset, startContours.getSavedSize()).order(ByteOrder.LITTLE_ENDIAN));

        output.writeDword(data.capacity());
        output.writeSection(data.array());
    }

    /**
     * Reads the part into the restored game.
     *
     * @param context the restored game
     * @param input   the file input
     * @throws UncheckedIOException  if a block of the start contours is too short for its regions and contour header
     * @throws IllegalStateException if the block holds start contours and the restored game has no terrain contours
     */
    @Override
    public void read(@NotNull SaveGameContext context, @NotNull SaveFileReader input) {
        int size = input.readDword();

        if (size == 0) {
            return;
        }

        ByteBuffer data = ByteBuffer.wrap(input.readSection(size)).order(ByteOrder.LITTLE_ENDIAN);

        if (size < HEADER_SIZE || data.getInt(0) != START_CONTOURS_TAG) {
            return;
        }

        int contoursOffset = HEADER_SIZE + TerrainRegions.SAVED_SIZE;

        if (size < contoursOffset + TerrainContours.SAVED_HEADER_SIZE) {
            throw SaveFileReader.createFailure("The saved start terrain contours have {0} bytes.", size);
        }

        ByteBuffer regionData = data.slice(HEADER_SIZE, TerrainRegions.SAVED_SIZE).order(ByteOrder.LITTLE_ENDIAN);
        ByteBuffer contourData = data.slice(contoursOffset, size - contoursOffset).order(ByteOrder.LITTLE_ENDIAN);

        context.getGame().getPathSystem().restoreStartTerrainContours(TerrainContours.createSaved(regionData, contourData));
    }
}
