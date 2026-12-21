package com.atw.optimalzone.hook;

import com.atw.optimalzone.render.LabelRoot;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.*;

class LabelRootHookTest implements Opcodes {
    private static final String LIVING = "net/minecraft/entity/EntityLivingBase";
    private static final String CHAT = "net/minecraft/util/IChatComponent";

    @Test void admitsTheMappedPlayerChainOnceAndRejectsOverrides() throws IOException {
        for (String type : new String[]{LabelRootHook.REMOTE, LabelRootHook.CLIENT, LabelRootHook.PLAYER}) {
            ClassNode c = read(type);
            assertTrue(LabelRootHook.mark(c));
            assertFalse(LabelRootHook.mark(c));
            ClassNode changed = read(type);
            changed.methods.add(new MethodNode(ACC_PUBLIC, "getDisplayName", "()L" + CHAT + ";", null, null));
            assertFalse(LabelRootHook.mark(changed));
        }
        assertFalse(LabelRoot.nonempty(new Object()));
        assertFalse(LabelRoot.nonempty(null));
    }

    @Test void rejectsCustomChatConstructionAndExtraCallbacks() throws IOException {
        for (int i = 0; i < 3; i++) {
            ClassNode c = read(LabelRootHook.PLAYER);
            MethodNode m = c.methods.stream().filter(a -> a.name.equals("getDisplayName")).findFirst().orElseThrow();
            if (i == 0) m.instructions.insert(new MethodInsnNode(INVOKESTATIC, "Mod", "callback", "()V", false));
            if (i == 1) m.access |= ACC_SYNCHRONIZED;
            if (i == 2) for (AbstractInsnNode n : m.instructions)
                if (n instanceof MethodInsnNode call && call.name.equals("formatPlayerName")) call.owner = "Mod";
            assertFalse(LabelRootHook.mark(c));
        }
    }

    @Test void onlySkipsTheEmptinessCheckAndKeepsTheOriginalFallback() {
        MethodNode m = label();
        AbstractInsnNode original = m.instructions.getFirst();
        assertTrue(LabelRootHook.install(m));
        assertFalse(LabelRootHook.install(m));
        FastLabelHook.Cursor c = new FastLabelHook.Cursor(m.instructions.getFirst());
        assertTrue(c.call(INVOKESTATIC, "com/atw/optimalzone/render/LabelRoot", "nonempty", "(Ljava/lang/Object;)Z"));
        JumpInsnNode fallback = assertInstanceOf(JumpInsnNode.class, c.take());
        assertEquals(IFEQ, fallback.getOpcode());
        assertSame(original, fallback.label.getNext());
        assertTrue(c.load(ALOAD, 1));
        assertTrue(c.call(INVOKEVIRTUAL, LIVING, "getName", "()Ljava/lang/String;"));
        assertTrue(c.load(ASTORE, 15));
        JumpInsnNode eligible = assertInstanceOf(JumpInsnNode.class, c.take());
        assertEquals(GOTO, eligible.getOpcode());
        assertEquals("match", assertInstanceOf(MethodInsnNode.class, eligible.label.getNext()).name);
    }

    @Test void rejectsChangedBranchesAndLaterUsesOfTheDisplayName() {
        for (int i = 0; i < 3; i++) {
            MethodNode m = label();
            if (i == 0) for (AbstractInsnNode n : m.instructions)
                if (n instanceof JumpInsnNode j && j.getOpcode() == IFNE) j.label = new LabelNode();
            if (i == 1) m.instructions.add(new VarInsnNode(ALOAD, 14));
            if (i == 2) m.instructions.insert(m.instructions.get(2), new MethodInsnNode(INVOKESTATIC, "Mod", "extra", "()V", false));
            int before = m.instructions.size();
            assertFalse(LabelRootHook.install(m));
            assertEquals(before, m.instructions.size());
        }
    }

    private static ClassNode read(String type) throws IOException {
        ClassNode c = new ClassNode();
        try (var in = LabelRootHookTest.class.getResourceAsStream("/" + type + ".class")) {
            new ClassReader(in).accept(c, 0);
        }
        return c;
    }

    private static MethodNode label() {
        MethodNode m = new MethodNode(ACC_PUBLIC, "impl$renderLivingLabel",
                "(L" + LIVING + ";Lnet/kyori/adventure/text/TextComponent;DDDI)D", null, null);
        InsnList code = m.instructions;
        LabelNode skip = new LabelNode();
        code.add(new VarInsnNode(ALOAD, 1));
        code.add(new MethodInsnNode(INVOKEVIRTUAL, LIVING, "getDisplayName", "()L" + CHAT + ";", false));
        code.add(new VarInsnNode(ASTORE, 14));
        code.add(new VarInsnNode(ALOAD, 1));
        code.add(new MethodInsnNode(INVOKEVIRTUAL, LIVING, "getName", "()Ljava/lang/String;", false));
        code.add(new VarInsnNode(ASTORE, 15));
        code.add(new VarInsnNode(ALOAD, 1));
        code.add(new TypeInsnNode(INSTANCEOF, LabelRootHook.CLIENT));
        code.add(new JumpInsnNode(IFEQ, skip));
        code.add(new VarInsnNode(ALOAD, 14));
        code.add(new MethodInsnNode(INVOKEINTERFACE, CHAT, "getUnformattedText", "()Ljava/lang/String;", true));
        code.add(new MethodInsnNode(INVOKEVIRTUAL, "java/lang/String", "isEmpty", "()Z", false));
        code.add(new JumpInsnNode(IFNE, skip));
        code.add(new MethodInsnNode(INVOKESTATIC, "Lunar", "match", "()V", false));
        code.add(skip);
        return m;
    }
}
