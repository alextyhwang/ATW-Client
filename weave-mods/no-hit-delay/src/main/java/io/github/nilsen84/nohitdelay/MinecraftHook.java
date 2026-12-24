package io.github.nilsen84.nohitdelay;

import net.weavemc.api.Hook;
import org.jetbrains.annotations.NotNull;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.IntInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

/** Asks {@link NoHitDelay} how long to wait after a missed click, where Minecraft always waits ten ticks. */
public class MinecraftHook extends Hook {
    public MinecraftHook() {
        super("net/minecraft/client/Minecraft");
    }

    @Override
    public void transform(@NotNull ClassNode node, @NotNull AssemblerConfig cfg) {
        for (MethodNode method : node.methods) {
            if (!method.name.equals("clickMouse") || !method.desc.equals("()V")) continue;

            // The null-hit and miss branches each set the counter. Lunar can
            // add unrelated constants to this method before Weave runs.
            for (AbstractInsnNode instruction : method.instructions) {
                if (instruction.getOpcode() != Opcodes.PUTFIELD) continue;
                FieldInsnNode write = (FieldInsnNode) instruction;
                if (!write.owner.equals(node.name) || !write.name.equals("leftClickCounter")
                        || !write.desc.equals("I")) continue;

                AbstractInsnNode value = write.getPrevious();
                while (value != null && value.getOpcode() < 0) {
                    value = value.getPrevious();
                }
                if (value instanceof IntInsnNode delay && delay.getOpcode() == Opcodes.BIPUSH
                        && delay.operand == 10) {
                    method.instructions.set(delay, new MethodInsnNode(Opcodes.INVOKESTATIC, "io/github/nilsen84/nohitdelay/NoHitDelay", "ticks", "()I", false));
                }
            }
        }
    }
}
