package com.atw.renderboost.hook;

import java.io.File;
import java.io.InputStream;
import java.util.*;
import java.util.zip.ZipFile;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.*;
import org.objectweb.asm.tree.analysis.Analyzer;
import org.objectweb.asm.tree.analysis.BasicVerifier;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class ActiveChunkHookTest {
    @Test void distinctCentersPreserveFirstInsertionsAndOverflowSafely() {
        Random r = new Random(1689);
        ChunkCenters seen = ChunkCenters.begin(true);
        Set<Long> actual = new LinkedHashSet<>(), expected = new LinkedHashSet<>();
        for (int i = 0; i < 600; i++) {
            int x = r.nextInt(17) - 8, z = r.nextInt(17) - 8, radius = i / 200 + 2;
            boolean duplicate = ChunkCenters.duplicate(seen, x, z, radius);
            for (int a = x-radius; a <= x+radius; a++) {
                for (int b = z-radius; b <= z+radius; b++) {
                    long key = ((long)a << 32) | (b & 0xffffffffL);
                    expected.add(key);
                    if (!duplicate && !ChunkCenters.covered(seen, a-x, b-z)) actual.add(key);
                }
            }
        }
        assertEquals(new ArrayList<>(expected), new ArrayList<>(actual));
    }

    @Test void aOneChunkStepAddsExactlyOneNewStrip() {
        ChunkCenters seen = ChunkCenters.begin(true);
        assertFalse(ChunkCenters.duplicate(seen, -1, -2, 12));
        assertFalse(ChunkCenters.covered(seen, 0, 0));
        assertFalse(ChunkCenters.duplicate(seen, 0, -2, 12));
        for (int x = -12; x <= 12; x++) {
            for (int z = -12; z <= 12; z++) assertEquals(x != 12, ChunkCenters.covered(seen, x, z));
        }
        assertFalse(ChunkCenters.duplicate(seen, 0, -2, 8));
        assertFalse(ChunkCenters.covered(seen, 0, 0));
        assertFalse(ChunkCenters.covered(null, 0, 0));
    }

    @Test void distantCentersAndUnexpectedRadiiUseTheOriginalInsertions() {
        ChunkCenters seen = ChunkCenters.begin(true);
        for (int radius : new int[]{0, 12, 65}) {
            assertFalse(ChunkCenters.duplicate(seen, Integer.MIN_VALUE, 0, radius));
            assertFalse(ChunkCenters.duplicate(seen, Integer.MAX_VALUE, 0, radius));
            assertFalse(ChunkCenters.covered(seen, 0, 0));
        }
    }

    @Test void noServerOrCrossTickReuse() {
        for (int i = 0; i < 2; i++) {
            ChunkCenters seen = ChunkCenters.begin(true);
            assertFalse(ChunkCenters.duplicate(seen, -1, -1, 12));
            assertTrue(ChunkCenters.duplicate(seen, -1, -1, 12));
            assertFalse(ChunkCenters.duplicate(seen, -1, -1, 8));
            assertFalse(ChunkCenters.duplicate(ChunkCenters.begin(false), -1, -1, 12));
        }
    }

    @Test void mappedWorldVerifiesAndOnlyPatchesOnce() throws Exception {
        File jar = new File(System.getProperty("atwboost.namePrepMappedJar", ""));
        assumeTrue(jar.isFile());
        ClassNode node = new ClassNode();
        try (ZipFile zip = new ZipFile(jar);
             InputStream in = zip.getInputStream(zip.getEntry("net/minecraft/world/World.class"))) {
            new ClassReader(in).accept(node, 0);
        }
        MethodNode target = node.methods.stream().filter(m -> m.name.equals("setActivePlayerChunksAndCheckLight"))
                .findFirst().get();
        assertTrue(ActiveChunkHook.patch(target));
        assertFalse(ActiveChunkHook.patch(target));
        new Analyzer<>(new BasicVerifier()).analyze(node.name, target);
    }
}
