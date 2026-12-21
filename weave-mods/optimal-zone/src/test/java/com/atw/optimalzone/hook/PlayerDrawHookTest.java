package com.atw.optimalzone.hook;

import net.minecraft.client.model.ModelBiped;
import net.minecraft.client.model.ModelPlayer;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;

import java.io.IOException;
import static org.junit.jupiter.api.Assertions.*;

class PlayerDrawHookTest implements Opcodes {
    @Test void installsOnceAndKeepsEveryOriginalPartCall() throws IOException {
        for (Class<?> type : new Class<?>[]{ModelBiped.class, ModelPlayer.class}) {
            ClassNode c = new ClassNode();
            try (var in = type.getResourceAsStream(type.getSimpleName() + ".class")) {
                new ClassReader(in).accept(c, 0);
            }
            MethodNode render = c.methods.stream().filter(m -> m.name.equals("render")).findFirst().orElseThrow();
            assertTrue(PlayerDrawHook.install(render, c.name));
            assertFalse(PlayerDrawHook.install(render, c.name));
            int original = 0, batch = 0;
            for (AbstractInsnNode n : render.instructions) {
                if (n instanceof MethodInsnNode call && call.owner.endsWith("/ModelRenderer")
                        && call.name.equals("render")) original++;
                if (n instanceof MethodInsnNode call && call.owner.endsWith("/SkinBatch")) batch++;
            }
            assertEquals(1, batch);
            assertEquals(type == ModelBiped.class ? 14 : 10, original);
        }
    }

    @Test void leavesInterleavedCallbacksAlone() throws IOException {
        ClassNode c = new ClassNode();
        try (var in = ModelBiped.class.getResourceAsStream("ModelBiped.class")) {
            new ClassReader(in).accept(c, 0);
        }
        MethodNode m = c.methods.stream().filter(method -> method.name.equals("render")).findFirst().orElseThrow();
        for (AbstractInsnNode n : m.instructions.toArray()) {
            if (n instanceof FieldInsnNode f && f.name.equals("bipedBody"))
                m.instructions.insertBefore(f, new MethodInsnNode(INVOKESTATIC, "Other", "callback", "()V", false));
        }
        assertFalse(PlayerDrawHook.install(m, c.name));
    }

    @Test void labelsRequireOneExactLunarWidthCall() {
        MethodNode m = new MethodNode();
        assertFalse(LabelWidthHook.install(m));
        MethodInsnNode width = new MethodInsnNode(INVOKESTATIC, "com/moonsworth/lunar/Labels", "getTextWidth",
                "(Lnet/kyori/adventure/text/Component;Lcom/moonsworth/lunar/Font;)F", false);
        m.instructions.add(width);
        m.instructions.add(width.clone(null));
        assertFalse(LabelWidthHook.install(m));
        m.instructions.remove(m.instructions.getLast());
        assertTrue(LabelWidthHook.install(m));
        assertFalse(LabelWidthHook.install(m));
        assertTrue(m.instructions.contains(width));
    }
}
