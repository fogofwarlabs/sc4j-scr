package org.fogofwarlabs.sc4j.scr.data.color;

/**
 * Names the tables of {@link ColorTables}.
 */
public enum ColorTable {
    /**
     * The palette: {@code 256} DWORDs {@code 0x00BBGGRR}.
     */
    PALETTE(0x400),
    /**
     * The text colours: {@code 24} rows of eight palette indices, whose entry {@code 1} colours the glyphs.
     */
    TEXT(0xC0),
    /**
     * The interface colours: the palette index of every {@link NearestColor}, then two bytes without a colour.
     */
    NEAREST(0x1C),
    /**
     * The selection circle colours: {@code 256} groups of eight palette indices, whose entry {@code 3} colours a circle.
     */
    CIRCLES(0x800),
    /**
     * The wireframe colours: the palette index of every wireframe entry.
     */
    WIREFRAME(0x100),
    /**
     * The wireframe entries of the damage and shield rows, then {@code 16} bytes of {@code 0}.
     */
    TINT(0x88),
    /**
     * The colours of {@link SharedColor}: red, green, blue and alpha as floats.
     */
    SHARED(0x60);

    private final int size;

    ColorTable(int size) {
        this.size = size;
    }

    /**
     * @return the size in bytes, a multiple of a DWORD
     */
    public int getSize() {
        return this.size;
    }
}
