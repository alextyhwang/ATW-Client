package com.atw.optimalzone.render;

import static org.junit.jupiter.api.Assertions.*;

import com.atw.optimalzone.map.MapArt;
import com.atw.optimalzone.map.MapPen;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class MapBatchTest {
    /** What the shapes asked for, one after the other. */
    private static final class Plain implements MapPen {
        final List<float[]> corners = new ArrayList<>();
        final List<Integer> colors = new ArrayList<>();

        @Override public void quad(float x1, float y1, float x2, float y2, float x3, float y3, float x4, float y4, int argb) {
            for (float[] corner : new float[][]{{x1, y1}, {x2, y2}, {x3, y3}, {x4, y4}}) { corners.add(corner); colors.add(argb); }
        }
    }

    private static void shapes(MapPen pen, float turn) {
        MapArt.back(pen, 74, 74, 62, true);
        MapArt.frame(pen, 74, 74, 62, true, 0);
        MapArt.compass(pen, 74, 74, 63, true, Math.sin(turn), Math.cos(turn), 0.8, 0xFFFFFFFF);
        for (int i = 0; i < 100; i++) MapArt.headFrame(pen, 20 + i * 0.93F, 30 + i * 0.71F, 0xFF55FF55, i % 9 == 0);
        MapArt.creature(pen, 33.3F, 41.7F, true);
        MapArt.self(pen, 74, 74, 0);
    }

    /** Also the second time, when stamps come from what was kept, and in the same order. */
    @Test void theListHoldsWhatTheShapesAskFor() {
        MapBatch batch = new MapBatch();
        int before = 0;
        for (float turn : new float[]{0.3F, 0.3F, 2.1F}) {
            Plain plain = new Plain();
            shapes(plain, turn);
            shapes(batch, turn);
            int[] data = batch.data();
            assertEquals(plain.corners.size(), batch.corners() - before);
            for (int i = 0; i < plain.corners.size(); i++) {
                int at = (before + i) * MapBatch.CORNER;
                assertEquals(plain.corners.get(i)[0], Float.intBitsToFloat(data[at]), 1e-4);
                assertEquals(plain.corners.get(i)[1], Float.intBitsToFloat(data[at + 1]), 1e-4);
                assertEquals(MapBatch.bytes(plain.colors.get(i)), data[at + 4]);
                assertEquals(HeadAtlas.WIDTH - 0.5F, Float.intBitsToFloat(data[at + 2]) * HeadAtlas.WIDTH);
                assertEquals(HeadAtlas.HEIGHT - 0.5F, Float.intBitsToFloat(data[at + 3]) * HeadAtlas.HEIGHT);
            }
            before = batch.corners();
        }
    }

    @Test void aColorLiesInMemoryAsRedGreenBlueAlpha() {
        ByteBuffer four = ByteBuffer.allocate(4).order(ByteOrder.nativeOrder());
        four.putInt(0, MapBatch.bytes(0x11223344));
        assertArrayEquals(new byte[]{0x22, 0x33, 0x44, 0x11}, four.array());
    }
}
