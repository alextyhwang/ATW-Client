package com.atw.optimalzone.hook;

import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.*;

class LabelBridgeHookTest implements Opcodes {
    private static final String BRIDGE = "bridge$getDisplayNameComponent";
    private static final String DESC = "()Lnet/kyori/adventure/text/Component;";
    private static final String MARKER = "com/atw/optimalzone/render/LabelBridge$";

    @Test void acceptsOnlyKnownHoverInputs() throws IOException {
        ClassNode entity = new ClassNode();
        try (var in = getClass().getResourceAsStream("/" + LabelBridgeHook.ENTITY + ".class")) {
            new ClassReader(in).accept(entity, 0);
        }
        LabelBridgeHook.mark(entity);
        assertTrue(entity.interfaces.remove(MARKER + "Hover"));
        MethodNode hover = entity.methods.stream().filter(m -> m.name.equals("getHoverEvent")).findFirst().orElseThrow();
        for (AbstractInsnNode n : hover.instructions)
            if (n instanceof LdcInsnNode field && "id".equals(field.cst)) field.cst = "other";
        LabelBridgeHook.mark(entity);
        assertFalse(entity.interfaces.contains(MARKER + "Hover"));
    }

    @Test void guardsTheLivingBridgeAndEveryDescendantOverride() {
        ClassNode living = new ClassNode();
        living.name = LabelBridgeHook.LIVING;
        living.superName = LabelBridgeHook.ENTITY;
        MethodNode bridge = new MethodNode(ACC_PUBLIC, BRIDGE, DESC, null, null);
        living.methods.add(bridge);
        bridge.instructions.add(new VarInsnNode(ALOAD, 0));
        bridge.instructions.add(new MethodInsnNode(INVOKEVIRTUAL, living.name, "getDisplayName",
                "()Lnet/minecraft/util/IChatComponent;", false));
        bridge.instructions.add(new VarInsnNode(ASTORE, 1));
        bridge.instructions.add(new VarInsnNode(ALOAD, 1));
        bridge.instructions.add(new TypeInsnNode(CHECKCAST, "com/moonsworth/lunar/Chat"));
        bridge.instructions.add(new MethodInsnNode(INVOKESTATIC, "com/moonsworth/lunar/Text", "asAdventure",
                "(Lcom/moonsworth/lunar/Chat;)Lnet/kyori/adventure/text/Component;", false));
        bridge.instructions.add(new InsnNode(ARETURN));
        LabelBridgeHook.mark(living);
        assertTrue(living.interfaces.remove(MARKER + "Living"));
        bridge.instructions.insert(new MethodInsnNode(INVOKESTATIC, "Mod", "event", "()V", false));
        LabelBridgeHook.mark(living);
        assertFalse(living.interfaces.contains(MARKER + "Living"));
        for (String type : new String[]{LabelRootHook.PLAYER, LabelRootHook.CLIENT, LabelRootHook.REMOTE}) {
            living.name = type;
            LabelBridgeHook.mark(living);
            assertTrue(living.interfaces.remove(MARKER + "Override"));
        }
    }

    @Test void preservesTheOriginalMissAndListEventAndRejectsUnknownConsumers() {
        MethodNode m = new MethodNode(ACC_PUBLIC, "renderName", "(L" + LabelBridgeHook.LIVING + ";DDD)V", null, null);
        m.instructions.add(new VarInsnNode(ALOAD, 1));
        m.instructions.add(new TypeInsnNode(CHECKCAST, "com/moonsworth/lunar/Player"));
        MethodInsnNode call = new MethodInsnNode(INVOKEINTERFACE, "com/moonsworth/lunar/Player", BRIDGE, DESC, true);
        m.instructions.add(call);
        assertFalse(LabelBridgeHook.install(m));
        MethodInsnNode add = new MethodInsnNode(INVOKEINTERFACE, "java/util/List", "add", "(ILjava/lang/Object;)V", true);
        m.instructions.add(add);
        assertTrue(LabelBridgeHook.install(m));
        assertFalse(LabelBridgeHook.install(m));
        assertTrue(m.instructions.contains(call));
        assertSame(add, m.instructions.getLast());
        assertEquals("save", assertInstanceOf(MethodInsnNode.class, call.getNext().getNext()).name);
        assertSame(add, call.getNext().getNext().getNext().getNext());
    }
}
