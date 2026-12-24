package com.atw.lunarenable;

import java.lang.instrument.ClassFileTransformer;
import java.security.ProtectionDomain;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

/**
 * LWJGL 2 gives OpenAL its list of settings with the position behind the last one. OpenAL then reads what lies in memory after the list until it
 * finds a zero, and now and then runs into memory that is not there: the game dies while it starts, in ALC10.nalcCreateContext.
 * Nearly always it found the zero at once and used the sound card's own rate. With an empty list it always does.
 */
final class SoundTransformer implements ClassFileTransformer {
    @Override
    public byte[] transform(ClassLoader loader, String className, Class<?> classBeingRedefined, ProtectionDomain protectionDomain, byte[] classfileBuffer) {
        if (!"org/lwjgl/openal/ALCcontext".equals(className) || classfileBuffer == null) return null;
        try {
            ClassReader reader = new ClassReader(classfileBuffer);
            ClassNode classNode = new ClassNode();
            reader.accept(classNode, 0);
            for (MethodNode method : classNode.methods) {
                if (!"createAttributeList".equals(method.name) || !method.desc.endsWith(")Ljava/nio/IntBuffer;")) continue;
                for (AbstractInsnNode instruction : method.instructions.toArray()) {
                    if (instruction.getOpcode() != Opcodes.ARETURN) continue;
                    InsnList rewind = new InsnList();
                    rewind.add(new InsnNode(Opcodes.DUP));
                    rewind.add(new InsnNode(Opcodes.ICONST_0));
                    rewind.add(new InsnNode(Opcodes.ICONST_0));
                    rewind.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "java/nio/IntBuffer", "put", "(II)Ljava/nio/IntBuffer;", false));
                    rewind.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "java/nio/Buffer", "rewind", "()Ljava/nio/Buffer;", false));
                    rewind.add(new InsnNode(Opcodes.POP));
                    method.instructions.insertBefore(instruction, rewind);
                }
                method.maxStack += 3;
                ClassWriter writer = new ClassWriter(reader, 0);
                classNode.accept(writer);
                System.out.println("[ATW] The sound card is asked for with its own settings.");
                return writer.toByteArray();
            }
        } catch (Throwable error) {
            System.err.println("[ATW] Sound settings stay as they are: " + error);
        }
        return null;
    }
}
