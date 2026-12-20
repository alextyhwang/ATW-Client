package com.atw.optimalzone.hook;

import java.io.IOException;
import com.atw.optimalzone.render.MinimapFrames;
import net.minecraft.client.Minecraft;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;

import static org.junit.jupiter.api.Assertions.*;

class MinimapFrameHookTest {
    @Test void cachedHudNeverCapturesASecondMap() throws Exception {
        var active = MinimapFrames.class.getDeclaredField("active");
        active.setAccessible(true);
        int[] draws = {0};
        int cachedCopies = 0;
        MinimapFrames.register(() -> draws[0]++);
        try {
            assertFalse(MinimapFrames.active());
            for (int frame = 0; frame < 240; frame++) {
                MinimapFrames.begin();
                if (frame % 12 == 0 && !MinimapFrames.active()) cachedCopies++;
                MinimapFrames.draw();
            }
            assertEquals(0, cachedCopies);
            assertEquals(240, draws[0]);
        } finally {
            MinimapFrames.register(null);
            active.setBoolean(null, false);
        }
    }

    @Test void bracketsOnlyTheRealCameraPassInMapped189() throws IOException {
        ClassNode client = new ClassNode();
        try (var input = Minecraft.class.getResourceAsStream("Minecraft.class")) {
            new ClassReader(input).accept(client, 0);
        }
        MethodNode loop = client.methods.stream().filter(m -> m.name.equals("runGameLoop")
                && m.desc.equals("()V")).findFirst().orElseThrow();
        int original = loop.instructions.size();
        assertTrue(MinimapFrameHook.install(loop));
        assertFalse(MinimapFrameHook.install(loop));
        assertEquals(original + 2, loop.instructions.size());
        int count = 0;
        for (AbstractInsnNode op : loop.instructions) {
            if (op instanceof MethodInsnNode call && call.name.equals("updateCameraAndRender")) {
                assertEquals("begin", ((MethodInsnNode) call.getPrevious()).name);
                assertEquals("draw", ((MethodInsnNode) call.getNext()).name);
                count++;
            }
        }
        assertEquals(1, count);
        ClassWriter writer = new ClassWriter(0);
        client.accept(writer);
        assertDoesNotThrow(() -> new ClassReader(writer.toByteArray()));
    }

    @Test void ambiguousOrAbsentPassesPreserveTheHudFallback() {
        MethodNode loop = new MethodNode();
        assertFalse(MinimapFrameHook.install(loop));
        for (int i = 0; i < 2; i++) {
            loop.instructions.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL,
                    "net/minecraft/client/renderer/EntityRenderer", "updateCameraAndRender", "(FJ)V", false));
        }
        assertFalse(MinimapFrameHook.install(loop));
        assertEquals(2, loop.instructions.size());
    }
}
