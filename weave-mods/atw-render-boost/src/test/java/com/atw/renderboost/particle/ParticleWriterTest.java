package com.atw.renderboost.particle;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Random;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ParticleWriterTest {
    @Test void byteExactForPositionUvOverbrightColorsAndBothLightChannels() {
        ByteBuffer actual = ByteBuffer.allocateDirect(168).order(ByteOrder.LITTLE_ENDIAN);
        ByteBuffer expected = ByteBuffer.allocate(168).order(ByteOrder.LITTLE_ENDIAN);
        Random r = new Random(189);
        for (int n = 0; n < 1024; ++n) {
            int start = 28 * (1 + n % 4);
            double x = n == 0 ? -0.0 : r.nextGaussian(), y = r.nextGaussian(), z = r.nextGaussian();
            double u = r.nextDouble(), v = r.nextDouble();
            float red = -r.nextFloat(), green = 2f * r.nextFloat(), blue = r.nextFloat(), alpha = 1f;
            int sky = r.nextInt(), block = r.nextInt();
            expected.position(start);
            expected.putFloat((float)(x + 0.0)).putFloat((float)y).putFloat((float)z).putFloat((float)u).putFloat((float)v);
            expected.put((byte)(red * 255)).put((byte)(green * 255)).put((byte)(blue * 255)).put((byte)(alpha * 255));
            expected.putShort((short)block).putShort((short)sky);
            ParticleWriter.pack(actual, start, x, y, z, u, v, red, green, blue, alpha, sky, block);
            expected.position(0);
            assertEquals(0, actual.position());
            assertEquals(expected, actual);
        }
    }
}
