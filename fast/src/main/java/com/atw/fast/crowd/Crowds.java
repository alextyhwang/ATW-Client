package com.atw.fast.crowd;

import com.atw.fast.RenderBackend;
import java.nio.ByteBuffer;

/** Where another way out than OpenGL takes the crowd's records. Render thread only. */
public final class Crowds {
    /** {@link Boxes} with textures; then outlines: the shapes, and the larger ones around them, where each pixel takes one color only over both. */
    public static final int BODIES_V1 = 0x02010001, FILLS_V1 = 0x02020001, EDGES_V1 = 0x02030001;
    /** Letters of one page ({@link LabelBank}): kept by id and revision, draws nothing. Then the places of all labels, drawn with the letters of the same id. */
    public static final int GLYPHS_V1 = 0x02110001, LABELS_V1 = 0x02120001;
    public static final int PLACE_STRIDE = 16;
    /** Before the first record of every batch but the letters, as little endian floats, each entry 16 bytes: two lamps' directions, their colors, ambient, flash, right, down. */
    public static final int HEADER = 256, LAMPS = 0, LAMP_COLORS = 32, AMBIENT = 64, FLASH = 80, RIGHT = 96, DOWN = 112;

    /** Null for OpenGL. A class named by -Datw.crowd.backend is made once, for trials. */
    public static volatile RenderBackend backend = named(System.getProperty("atw.crowd.backend"));

    private Crowds() {}

    private static RenderBackend named(String name) {
        if (name == null) return null;
        try { return (RenderBackend) Class.forName(name, true, Crowds.class.getClassLoader()).getDeclaredConstructor().newInstance(); }
        catch (ReflectiveOperationException | LinkageError | ClassCastException wrong) {
            System.out.println("[ATW Overlay] No crowd backend " + name + ": " + wrong);
            return null;
        }
    }

    public static void put(ByteBuffer header, int at, float x, float y, float z, float w) { header.putFloat(at, x).putFloat(at + 4, y).putFloat(at + 8, z).putFloat(at + 12, w); }
}
