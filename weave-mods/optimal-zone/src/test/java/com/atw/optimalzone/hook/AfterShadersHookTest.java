package com.atw.optimalzone.hook;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import net.minecraft.client.renderer.EntityRenderer;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.*;

class AfterShadersHookTest {
    @Test void drawsOnceBeforeTheWorldAndOnceAfterItInMapped189() throws IOException {
        ClassNode renderer = new ClassNode();
        try (var input = EntityRenderer.class.getResourceAsStream("EntityRenderer.class")) {
            new ClassReader(input).accept(renderer, 0);
        }
        MethodNode frame = renderer.methods.stream().filter(m -> m.name.equals("updateCameraAndRender")).findFirst().orElseThrow();
        assertTrue(AfterShadersHook.install(frame));
        assertFalse(AfterShadersHook.install(frame));
        int count = 0;
        for (AbstractInsnNode op : frame.instructions) if (op instanceof MethodInsnNode call && call.owner.endsWith("/AfterShaders")) {
            assertEquals("renderWorld", ((MethodInsnNode) (call.name.equals("before") ? call.getNext() : call.getPrevious())).name);
            count++;
        }
        assertEquals(2, count);
    }
}
