package com.atw.fast.crowd;

import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

import static org.junit.jupiter.api.Assertions.*;

class CornerShaderTest {
    @Test
    void uGrowsAlongEachFace() {
        float[] m = CornerShader.mesh();
        for (int i = 0; i < 24; i += 4) {
            int at = i * CornerShader.BOX_FLOATS;
            float[] n = {m[at + 7], m[at + 8], m[at + 9]}, t = {m[at + 16], m[at + 17], m[at + 18]};
            assertEquals(0, n[0] * t[0] + n[1] * t[1] + n[2] * t[2], 1e-6, "in the face");
            assertEquals(1, t[0] * t[0] + t[1] * t[1] + t[2] * t[2], 1e-6);
            for (int c = 1; c < 4; c++) {
                int to = (i + c) * CornerShader.BOX_FLOATS;
                float way = 0, u = (m[to + 3] - m[at + 3]) * 2 + (m[to + 4] - m[at + 4]) * 3;
                for (int k = 0; k < 3; k++) way += (m[to + k] - m[at + k]) * t[k];
                assertEquals(Math.signum(u), Math.signum(way), 1e-6, "face " + i / 4 + " corner " + c);
            }
            for (int k = 0; k < 4; k++) {
                float sum = 0;
                for (int c = 0; c < 4; c++) sum += m[(i + c) * CornerShader.BOX_FLOATS + 3 + k];
                assertEquals(sum / 4, m[at + 12 + k], 1e-6);
            }
        }
    }

    /** By hand from SVertexBuilder.calcNormal: a square toward the south, u to the east, v down. */
    @Test
    void aThingsFaceIsAsOptiFineSeesIt() {
        float[][] corners = {{0, 1, 0, 0, 0}, {0, 0, 0, 0, 1}, {1, 0, 0, 1, 1}, {1, 1, 0, 1, 0}};
        ByteBuffer mesh = ByteBuffer.allocateDirect(4 * Things.CORNER).order(ByteOrder.nativeOrder());
        for (float[] c : corners) mesh.putFloat(c[0]).putFloat(c[1]).putFloat(c[2]).putInt(-1).putFloat(c[3]).putFloat(c[4]).putInt(0);
        mesh.flip();
        ByteBuffer extra = CornerShader.extras(mesh);
        assertEquals(4 * CornerShader.EXTRA, extra.remaining());
        float[] want = {0.5F, 0.5F, 1, 0, 0, -1};
        for (int c = 0; c < 4; c++) for (int i = 0; i < 6; i++) assertEquals(want[i], extra.getFloat(c * CornerShader.EXTRA + i * 4), 1e-6, c + " " + i);
    }

    @Test
    void theLayoutIsWhatIsWritten() {
        assertEquals(CornerShader.STRIDE, CornerShader.ENTITY + 8);
        for (String shader : new String[]{CornerShader.BODY, CornerShader.ITEM}) {
            String source = CornerShader.source(shader);
            for (String name : CornerShader.OUT) assertTrue(source.contains(name + " ") || source.contains(name + ";"), name);
            assertTrue(source.indexOf("float mirrored()") < source.indexOf("mirrored());"));
        }
    }
}
