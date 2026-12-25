package com.atw.metal;

import java.lang.instrument.ClassFileTransformer;
import java.lang.instrument.Instrumentation;
import java.nio.file.Path;
import java.security.ProtectionDomain;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.ToLongFunction;
import jdk.internal.org.objectweb.asm.*;

/** Java 17 agent, before Weave: LWJGL 2 gets its OpenGL functions from our library and ends its frames there. Classes of the game see only types of Java itself. */
public final class Gl {
    private static final String ASM = "jdk.internal.org.objectweb.asm", FIND = "atw.gl.find", END = "atw.gl.end", SYNC = "atw.gl.sync";

    public static void premain(String option, Instrumentation instrumentation) throws Exception {
        if (!"metal".equals(System.getProperty("atw.gl"))) return;
        Path home = Path.of(Gl.class.getProtectionDomain().getCodeSource().getLocation().toURI()).getParent();
        System.load(home.resolve("libatwgl.dylib").toString());
        instrumentation.redefineModule(Object.class.getModule(), Set.of(), Map.of(ASM, Set.of(Gl.class.getModule())), Map.of(), Set.of(), Map.of());
        System.getProperties().put(FIND, (ToLongFunction<String>) Gl::address);
        System.getProperties().put(END, (Runnable) Gl::frame);
        System.getProperties().put(SYNC, (Consumer<Integer>) on -> sync(on != 0));
        instrumentation.addTransformer(new Turn());
        System.err.println("[ATW Metal] our OpenGL is ready");
    }

    private static native long address(String name);
    private static native void frame();
    private static native void sync(boolean on);

    private static final class Turn implements ClassFileTransformer {
        public byte[] transform(ClassLoader loader, String name, Class<?> type, ProtectionDomain domain, byte[] bytes) {
            boolean find = "org/lwjgl/opengl/GLContext".equals(name);
            if (!find && !"org/lwjgl/opengl/MacOSXContextImplementation".equals(name)) return null;
            ClassReader reader = new ClassReader(bytes);
            ClassWriter writer = new ClassWriter(reader, ClassWriter.COMPUTE_MAXS);
            int[] turned = {0};
            reader.accept(new ClassVisitor(Opcodes.ASM8, writer) {
                public MethodVisitor visitMethod(int flags, String method, String desc, String signature, String[] exceptions) {
                    MethodVisitor v = super.visitMethod(flags, method, desc, signature, exceptions);
                    boolean ends = !find && method.equals("swapBuffers") && desc.equals("()V"), waits = !find && method.equals("setSwapInterval") && desc.equals("(I)V");
                    if (find ? !method.equals("getFunctionAddress") || !desc.equals("(Ljava/lang/String;)J") : !ends && !waits) return v;
                    turned[0]++;
                    // The whole method is ours. What stood there is dropped.
                    v.visitCode();
                    v.visitMethodInsn(Opcodes.INVOKESTATIC, "java/lang/System", "getProperties", "()Ljava/util/Properties;", false);
                    v.visitLdcInsn(find ? FIND : ends ? END : SYNC);
                    v.visitMethodInsn(Opcodes.INVOKEVIRTUAL, "java/util/Properties", "get", "(Ljava/lang/Object;)Ljava/lang/Object;", false);
                    String as = find ? "java/util/function/ToLongFunction" : ends ? "java/lang/Runnable" : "java/util/function/Consumer";
                    v.visitTypeInsn(Opcodes.CHECKCAST, as);
                    if (find) {
                        v.visitVarInsn(Opcodes.ALOAD, 0);
                        v.visitMethodInsn(Opcodes.INVOKEINTERFACE, as, "applyAsLong", "(Ljava/lang/Object;)J", true);
                        v.visitInsn(Opcodes.LRETURN);
                    } else if (ends) {
                        v.visitMethodInsn(Opcodes.INVOKEINTERFACE, as, "run", "()V", true);
                        v.visitInsn(Opcodes.RETURN);
                    } else {
                        v.visitVarInsn(Opcodes.ILOAD, (flags & Opcodes.ACC_STATIC) != 0 ? 0 : 1);
                        v.visitMethodInsn(Opcodes.INVOKESTATIC, "java/lang/Integer", "valueOf", "(I)Ljava/lang/Integer;", false);
                        v.visitMethodInsn(Opcodes.INVOKEINTERFACE, as, "accept", "(Ljava/lang/Object;)V", true);
                        v.visitInsn(Opcodes.RETURN);
                    }
                    v.visitMaxs(4, 4);
                    v.visitEnd();
                    return null;
                }
            }, 0);
            System.err.println("[ATW Metal] " + name + ": " + turned[0] + " places ours");
            return writer.toByteArray();
        }
    }
}
