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

    @Test void joinedPathWrapsOnlyTheSuperCallAndRetainsBothFallbackGroups() throws IOException {
        for (boolean wear : new boolean[]{false, true}) {
            MethodNode m = lunarRender(wear);
            String owner = "net/minecraft/client/model/" + (wear ? "ModelPlayer" : "ModelBiped");
            assertTrue(PlayerDrawHook.install(m, owner, true));
            assertFalse(PlayerDrawHook.install(m, owner, true));
            StringBuilder calls = new StringBuilder();
            for (AbstractInsnNode n : m.instructions) {
                if (n instanceof MethodInsnNode call && call.owner.endsWith("/SkinBatch"))
                    calls.append(call.name).append(' ');
            }
            assertEquals(wear ? "beginJoin endJoin endJoin draw " : "claimJoin drawJoined draw ", calls.toString());
            if (wear) {
                TryCatchBlockNode cleanup = m.tryCatchBlocks.get(0);
                assertNull(cleanup.type);
                MethodInsnNode parent = (MethodInsnNode)cleanup.start.getNext();
                assertEquals(INVOKESPECIAL, parent.getOpcode());
                assertEquals("render", parent.name);
                assertSame(cleanup.end, parent.getNext());
            }
        }
    }

    @Test void changedSneakOrInterleavedWorkKeepsDrawsSeparate() throws IOException {
        for (boolean wear : new boolean[]{false, true}) {
            for (boolean changeSneak : new boolean[]{false, true}) {
                MethodNode m = lunarRender(wear);
                for (AbstractInsnNode n : m.instructions.toArray()) {
                    if (changeSneak && n instanceof LdcInsnNode dy && Float.valueOf(.2f).equals(dy.cst))
                        dy.cst = .25f;
                    if (!changeSneak && n instanceof MethodInsnNode call
                            && call.name.equals(wear ? "pushMatrix" : "popMatrix"))
                        m.instructions.insertBefore(call, new MethodInsnNode(INVOKESTATIC, "Extra", "callback", "()V", false));
                }
                assertTrue(PlayerDrawHook.install(m, "net/minecraft/client/model/" + (wear ? "ModelPlayer" : "ModelBiped"), true));
                for (AbstractInsnNode n : m.instructions)
                    if (n instanceof MethodInsnNode call && call.owner.endsWith("/SkinBatch"))
                        assertEquals("draw", call.name);
            }
        }
    }

    private static MethodNode lunarRender(boolean wear) throws IOException {
        Class<?> type = wear ? ModelPlayer.class : ModelBiped.class;
        ClassNode c = new ClassNode();
        try (var in = type.getResourceAsStream(type.getSimpleName() + ".class")) {
            new ClassReader(in).accept(c, 0);
        }
        MethodNode m = c.methods.stream().filter(method -> method.name.equals("render")).findFirst().orElseThrow();
        InsnList callback = new InsnList();
        callback.add(new VarInsnNode(ALOAD, 0));
        callback.add(new VarInsnNode(ALOAD, 1));
        for (int i = 2; i <= 7; i++) callback.add(new VarInsnNode(FLOAD, i));
        callback.add(new InsnNode(ACONST_NULL));
        callback.add(new MethodInsnNode(INVOKESPECIAL, c.name, "handler$test$lunar$onModelBipedRender",
                "(Lnet/minecraft/entity/Entity;FFFFFFLorg/spongepowered/asm/mixin/injection/callback/CallbackInfo;)V", false));
        for (AbstractInsnNode n : m.instructions) {
            if (n instanceof MethodInsnNode call && call.name.equals(wear ? "popMatrix" : "pushMatrix")) {
                if (wear) m.instructions.insertBefore(call, callback);
                else m.instructions.insert(call, callback);
                break;
            }
        }
        return m;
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
