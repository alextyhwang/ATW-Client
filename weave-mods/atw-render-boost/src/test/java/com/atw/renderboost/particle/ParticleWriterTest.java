package com.atw.renderboost.particle;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Random;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ParticleWriterTest {
    @Test void groupedStoreMatchesFourPackedCornersIncludingAdjacentBytesAndCursor() {
        ByteBuffer actual = ByteBuffer.allocateDirect(336).order(ByteOrder.LITTLE_ENDIAN);
        ByteBuffer expected = ByteBuffer.allocate(336).order(ByteOrder.LITTLE_ENDIAN);
        Random r = new Random(104);
        float[] v = new float[20];
        for (int n = 0; n < 1024; n++) {
            for (int i = 0; i < v.length; i++) v[i] = r.nextFloat() * 20f - 10f;
            v[n % v.length] = -0f;
            float red = r.nextFloat() * 3, green = -r.nextFloat(), blue = r.nextFloat(), alpha = r.nextFloat();
            int sky = r.nextInt(), block = r.nextInt();
            int offset = 112 * (n % 3);
            for (int i = 0; i < 4; i++) {
                int base = i * 5;
                ParticleWriter.pack(expected, offset + i * 28, v[base], v[base+1], v[base+2], v[base+3], v[base+4],
                        red, green, blue, alpha, sky, block);
            }
            ParticleWriter.packQuad(actual, offset, v[0], v[1], v[2], v[3], v[4], v[5], v[6], v[7], v[8], v[9],
                    v[10], v[11], v[12], v[13], v[14], v[15], v[16], v[17], v[18], v[19],
                    ParticleWriter.colorLight(red, green, blue, alpha, sky, block));
            assertEquals(0, actual.position());
            assertEquals(expected, actual);
        }
    }

    @Test void wideStoresMatchTheExistingWriterAcrossQuadAlignmentAndColorRanges() {
        ByteBuffer actual = ByteBuffer.allocateDirect(112).order(ByteOrder.LITTLE_ENDIAN);
        ByteBuffer expected = ByteBuffer.allocate(112).order(ByteOrder.LITTLE_ENDIAN);
        Random r = new Random(123);
        for (int n = 0; n < 1024; n++) {
            float red = r.nextFloat() * 2, green = -r.nextFloat(), blue = r.nextFloat(), alpha = r.nextFloat();
            int sky = r.nextInt(), block = r.nextInt();
            long lit = ParticleWriter.colorLight(red, green, blue, alpha, sky, block);
            for (int offset = 0; offset < 112; offset += 28) {
                float x = n == 0 ? -0f : (float)r.nextGaussian(), y = -r.nextFloat(), z = r.nextFloat();
                float u = n == 0 ? -0f : r.nextFloat(), v = r.nextFloat();
                ParticleWriter.pack(expected, offset, x, y, z, u, v, red, green, blue, alpha, sky, block);
                ParticleWriter.packWide(actual, offset, x, y, z, u, v, lit);
            }
            assertEquals(0, actual.position());
            assertEquals(expected, actual);
        }
    }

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
