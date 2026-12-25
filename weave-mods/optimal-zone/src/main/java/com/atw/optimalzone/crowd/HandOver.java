package com.atw.optimalzone.crowd;

import com.atw.fast.Batch;
import com.atw.fast.RenderBackend;
import com.atw.fast.crowd.*;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.*;

import java.nio.ByteBuffer;
import java.nio.FloatBuffer;

/** Gives the records to another way out than OpenGL ({@link Crowds#backend}). Nothing is changed when it says no. */
final class HandOver {
    private static final Batch batch = new Batch();
    private static final FloatBuffer numbers = BufferUtils.createFloatBuffer(16);
    private static ByteBuffer places = BufferUtils.createByteBuffer(Crowds.HEADER + 256 * Crowds.PLACE_STRIDE);

    private HandOver() {}

    static boolean asked() { return Crowds.backend != null; }

    static boolean boxes(Boxes boxes, int layout, int atlas, long generation) {
        RenderBackend to = Crowds.backend;
        if (to == null) return false;
        ByteBuffer data = boxes.bytes();
        prepare(layout);
        lamps(data);
        batch.data = data;
        batch.offset = Crowds.HEADER;
        batch.count = boxes.count();
        batch.stride = Boxes.STRIDE;
        batch.length = batch.count * Boxes.STRIDE;
        batch.atlas = atlas;
        batch.atlasGeneration = generation;
        batch.depthWrite = layout == Crowds.BODIES_V1;
        if (batch.depthWrite) { batch.srcAlpha = 770; batch.dstAlpha = 771; }
        return batch.valid() && to.draw(batch);
    }

    /** All letters first, so that a no comes before anything is drawn. */
    static boolean labels(float[] at, int labels, float[] right, float[] down) {
        RenderBackend to = Crowds.backend;
        if (to == null) return false;
        for (int page : Names.PAGES) {
            LabelBank bank = Names.bank(page);
            if (bank.quads() == 0) continue;
            batch.reset();
            batch.layout = Crowds.GLYPHS_V1;
            batch.data = bank.all();
            batch.stride = LabelBank.STRIDE;
            batch.count = bank.quads() * 4;
            batch.length = batch.count * LabelBank.STRIDE;
            batch.id = id(page);
            batch.revision = bank.revision();
            if (!batch.valid() || !to.draw(batch)) return false;
        }
        int size = Crowds.HEADER + labels * Crowds.PLACE_STRIDE;
        if (places.capacity() < size) places = BufferUtils.createByteBuffer(size * 2);
        lamps(places);
        Crowds.put(places, Crowds.RIGHT, right[0], right[1], right[2], 0);
        Crowds.put(places, Crowds.DOWN, down[0], down[1], down[2], 0);
        for (int i = 0; i < labels * 4; i++) places.putFloat(Crowds.HEADER + i * 4, at[i]);
        boolean some = false;
        for (int page : Names.PAGES) {
            if (Names.bank(page).quads() == 0) continue;
            prepare(Crowds.LABELS_V1);
            batch.data = places;
            batch.offset = Crowds.HEADER;
            batch.stride = Crowds.PLACE_STRIDE;
            batch.count = labels;
            batch.length = labels * Crowds.PLACE_STRIDE;
            batch.id = id(page);
            batch.revision = Names.bank(page).revision();
            batch.atlas = Labels.texture(page);
            batch.depthWrite = true;
            // After the first page a no would draw the others twice: it is taken for a yes.
            if (!(batch.valid() && to.draw(batch)) && !some) return false;
            some = true;
        }
        return some;
    }

    static void release(int page) { RenderBackend to = Crowds.backend; if (to != null) to.release(id(page)); }

    private static long id(int page) { return 0x4E414D45L << 32 | page + 1; }

    private static void prepare(int layout) {
        batch.reset();
        batch.layout = layout;
        batch.depthFunc = 515;
        read(GL11.GL_MODELVIEW_MATRIX, batch.view);
        read(GL11.GL_PROJECTION_MATRIX, batch.projection);
        GL13.glActiveTexture(GL13.GL_TEXTURE1);
        batch.lightmap = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        GL13.glActiveTexture(GL13.GL_TEXTURE0);
        if (GL11.glIsEnabled(GL11.GL_FOG)) {
            batch.fogMode = GL11.glGetInteger(GL11.GL_FOG_MODE);
            batch.fogStart = GL11.glGetFloat(GL11.GL_FOG_START);
            batch.fogEnd = GL11.glGetFloat(GL11.GL_FOG_END);
            // Batch has no room of its own for this one.
            batch.light[0] = GL11.glGetFloat(GL11.GL_FOG_DENSITY);
            numbers.clear();
            GL11.glGetFloat(GL11.GL_FOG_COLOR, numbers);
            for (int i = 0; i < 4; i++) batch.fogColor[i] = numbers.get(i);
        }
    }

    private static void read(int matrix, float[] into) {
        numbers.clear();
        GL11.glGetFloat(matrix, numbers);
        numbers.get(into, 0, 16);
    }

    private static void lamps(ByteBuffer header) {
        for (int i = 0; i < Crowds.HEADER; i += 4) header.putInt(i, 0);
        for (int i = 0; i < 2; i++) {
            light(header, Crowds.LAMPS + i * 16, GL11.GL_LIGHT0 + i, GL11.GL_POSITION);
            light(header, Crowds.LAMP_COLORS + i * 16, GL11.GL_LIGHT0 + i, GL11.GL_DIFFUSE);
        }
        numbers.clear();
        GL11.glGetFloat(GL11.GL_LIGHT_MODEL_AMBIENT, numbers);
        Crowds.put(header, Crowds.AMBIENT, numbers.get(0), numbers.get(1), numbers.get(2), 0);
        float[] f = Bodies.flash;
        Crowds.put(header, Crowds.FLASH, f[0], f[1], f[2], f[3]);
    }

    private static void light(ByteBuffer header, int at, int lamp, int what) {
        numbers.clear();
        GL11.glGetLight(lamp, what, numbers);
        Crowds.put(header, at, numbers.get(0), numbers.get(1), numbers.get(2), 0);
    }
}
