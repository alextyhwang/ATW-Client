package com.atw.fast.crowd;

import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class BonesTest {
    private static float[] places(int parts, float first) {
        float[] m = new float[parts * Pose.SIZE];
        for (int i = 0; i < m.length; i++) m[i] = first + i;
        return m;
    }

    @Test
    void everyCopyLiesWhereTheShaderLooks() {
        Bones bones = new Bones();
        List<Bones.Run> riders = new ArrayList<>();
        Bones.Run run = bones.of(riders, 7, 100);
        boolean[] seen = new boolean[100];
        java.util.Arrays.fill(seen, true);
        seen[99] = false;
        for (int copy = 0; copy < 5; copy++) run.add(places(100, copy * 10000), seen, 0xF000A0, 0xA0003, 0x80402010);
        assertSame(run, bones.of(riders, 7, 100));
        assertEquals(2, run.most());
        Bones.Run other = bones.of(new ArrayList<>(), 1, 1);
        other.add(places(1, 5), new boolean[]{true}, 0, 0, -1);
        ByteBuffer all = bones.write(256);
        for (int copy = 0; copy < 5; copy++) {
            assertEquals(0, run.block(copy) % 256);
            for (int part = 0; part < 100; part++) {
                int at = run.block(copy) + (copy % 2 * 100 + part) * 64;
                for (int i = 0; i < 12; i++) assertEquals(part == 99 ? 0 : copy * 10000 + part * 12 + i, all.getFloat(at + i * 4));
                assertEquals(0xA0 + 0xF0 * 256, all.getFloat(at + 48));
                assertEquals(3 + 10 * 256, all.getFloat(at + 52));
                assertEquals(0x40 + 0x20 * 256, all.getFloat(at + 56));
                assertEquals(0x10 + 0x80 * 256, all.getFloat(at + 60));
            }
        }
        assertEquals(5, all.getFloat(other.block(0)));
        assertTrue(all.limit() >= other.block(0) + 64);
    }

    @Test
    void whatWasSentIsNotSentAgain() {
        Bones bones = new Bones();
        bones.of(new ArrayList<>(), 0, 1).add(places(1, 1), new boolean[]{true}, 0, 0, 0);
        assertEquals(256, bones.write(256).limit());
        assertEquals(0, bones.write(256).limit());
        bones.clear();
        Bones.Run run = bones.of(new ArrayList<>(), 0, 1);
        assertEquals(0, run.count());
        run.add(places(1, 2), new boolean[]{true}, 0, 0, 0);
        assertEquals(2, bones.write(256).getFloat(0));
    }
}
