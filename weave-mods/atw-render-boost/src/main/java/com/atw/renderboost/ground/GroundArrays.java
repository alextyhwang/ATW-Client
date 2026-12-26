package com.atw.renderboost.ground;

import java.nio.IntBuffer;
import org.lwjgl.BufferUtils;

/** A region's pieces as quads, with OpenGL 1.4. */
final class GroundArrays {
    private static IntBuffer first = BufferUtils.createIntBuffer(1024), count = BufferUtils.createIntBuffer(1024);

    private GroundArrays() {}

    static void draw(Ground.Ranges group) {
        if (first.capacity() < group.n) {
            first = BufferUtils.createIntBuffer(group.n * 2);
            count = BufferUtils.createIntBuffer(group.n * 2);
        }
        first.clear();
        count.clear();
        first.put(group.first, 0, group.n).flip();
        count.put(group.count, 0, group.n).flip();
        if (!OptiFine.shaders() || !Triangles.draw(first, count)) OptiFine.draw(Ground.QUADS, first, count);
    }
}
