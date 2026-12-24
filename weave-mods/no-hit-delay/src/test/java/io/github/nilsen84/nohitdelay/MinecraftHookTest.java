package io.github.nilsen84.nohitdelay;

import net.weavemc.api.Hook;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.IntInsnNode;
import org.objectweb.asm.tree.LabelNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.Mockito.mock;

class MinecraftHookTest {
    private static final String CLIENT = "net/minecraft/client/Minecraft";
    private final MinecraftHook hook = new MinecraftHook();
    private final Hook.AssemblerConfig config = mock(Hook.AssemblerConfig.class);

    @Test
    void removesBothDelaysInMappedMinecraft() throws IOException {
        ClassNode node = new ClassNode();
        try (InputStream bytes = getClass().getResourceAsStream("/" + CLIENT + ".class")) {
            assertNotNull(bytes);
            new ClassReader(bytes).accept(node, 0);
        }
        MethodNode click = node.methods.stream()
                .filter(method -> method.name.equals("clickMouse") && method.desc.equals("()V"))
                .findFirst().orElseThrow();
        List<IntInsnNode> delays = new ArrayList<>();
        for (AbstractInsnNode instruction : click.instructions) {
            if (instruction instanceof FieldInsnNode field && field.getOpcode() == Opcodes.PUTFIELD
                    && field.name.equals("leftClickCounter")) {
                delays.add((IntInsnNode) field.getPrevious());
            }
        }
        assertEquals(2, delays.size());
        delays.forEach(delay -> assertEquals(10, delay.operand));
        hook.transform(node, config);
        hook.transform(node, config);
        for (AbstractInsnNode instruction : click.instructions)
            if (instruction instanceof FieldInsnNode field && field.getOpcode() == Opcodes.PUTFIELD && field.name.equals("leftClickCounter")) assertAsks(field.getPrevious());
    }

    private static void assertAsks(AbstractInsnNode value) {
        MethodInsnNode call = (MethodInsnNode) value;
        assertEquals("io/github/nilsen84/nohitdelay/NoHitDelay.ticks()I", call.owner + "." + call.name + call.desc);
    }

    @Test
    void theSwitchDecidesAndIsRemembered() {
        assertEquals(0, NoHitDelay.ticks());
        NoHitDelay.turn(false);
        assertEquals(10, NoHitDelay.ticks());
        assertEquals("off", NoHitDelay.saved());
        NoHitDelay.turn(true);
        assertEquals(0, NoHitDelay.ticks());
        assertEquals("on", NoHitDelay.saved());
    }

    @Test
    void preservesOtherFieldsOverloadsAndConstants() {
        ClassNode node = new ClassNode();
        node.name = CLIENT;
        MethodNode overload = new MethodNode(Opcodes.ACC_PUBLIC, "clickMouse", "(I)V", null, null);
        node.methods.add(overload);
        IntInsnNode overloadDelay = write(overload, CLIENT, "leftClickCounter", 10);
        MethodNode other = new MethodNode(Opcodes.ACC_PUBLIC, "other", "()V", null, null);
        node.methods.add(other);
        IntInsnNode otherDelay = write(other, CLIENT, "leftClickCounter", 10);
        MethodNode click = new MethodNode(Opcodes.ACC_PUBLIC, "clickMouse", "()V", null, null);
        node.methods.add(click);
        IntInsnNode delay = write(click, CLIENT, "leftClickCounter", 10);
        IntInsnNode shorterDelay = write(click, CLIENT, "leftClickCounter", 6);
        IntInsnNode otherField = write(click, CLIENT, "other", 10);
        IntInsnNode otherOwner = write(click, "example/Other", "leftClickCounter", 10);

        hook.transform(node, config);
        assertAsks(click.instructions.get(0));
        assertEquals(6, shorterDelay.operand);
        assertEquals(10, otherField.operand);
        assertEquals(10, otherOwner.operand);
        assertEquals(10, overloadDelay.operand);
        assertEquals(10, otherDelay.operand);
    }

    private static IntInsnNode write(MethodNode method, String owner, String field, int ticks) {
        IntInsnNode value = new IntInsnNode(Opcodes.BIPUSH, ticks);
        method.instructions.add(value);
        method.instructions.add(new LabelNode());
        method.instructions.add(new FieldInsnNode(Opcodes.PUTFIELD, owner, field, "I"));
        return value;
    }
}
