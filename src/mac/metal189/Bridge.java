package com.atw.metal;

import java.lang.instrument.ClassFileTransformer;
import java.lang.instrument.Instrumentation;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.ProtectionDomain;
import java.util.Map;
import java.util.Set;
import java.util.function.BiPredicate;
import java.util.function.ToLongBiFunction;
import jdk.internal.org.objectweb.asm.*;

/** Java 17 premain for the private renderer lab. Installed before Weave. */
public final class Bridge {
    private static final String ASM = "jdk.internal.org.objectweb.asm";
    private static final String LOOKUP = "atw.metal.lookup", FRAME = "atw.metal.frame";

    public static void premain(String option, Instrumentation instrumentation) throws Exception {
        Path home = Path.of(Bridge.class.getProtectionDomain().getCodeSource().getLocation().toURI()).getParent();
        Path pending = home.resolve(".metal-before-menu");
        boolean enabled = false;
        if ("metal".equals(System.getProperty("atw.gl")) && "Mac OS X".equals(System.getProperty("os.name"))
                && "aarch64".equals(System.getProperty("os.arch"))) {
            Path driver = home.resolve("libmetalgldrv.dylib");
            try {
                if (Files.isRegularFile(pending)) {
                    System.err.println("[ATW Metal] Previous start did not reach the menu. Using Apple OpenGL.");
                } else if (Files.isRegularFile(driver)) {
                    Files.createFile(pending);
                    System.load(driver.toString());
                    enabled = true;
                    System.err.println("[ATW Metal] " + System.getProperty("metalgldrv.activation"));
                }
            } catch (java.io.IOException | UnsatisfiedLinkError failure) {
                System.err.println("[ATW Metal] Cannot start driver. Using Apple OpenGL.");
            }
        }
        String capture = System.getProperty("atw.gl.record");
        if (!enabled && capture == null) return;
        instrumentation.redefineModule(Object.class.getModule(), Set.of(),
                Map.of(ASM, Set.of(Bridge.class.getModule())), Map.of(), Set.of(), Map.of());
        if (enabled) instrumentation.addTransformer(new Menu(pending.toString()));
        if (enabled && "com.atw.metal.MetalBackend".equals(System.getProperty("atw.crowd.backend"))) {
            System.getProperties().put("atw.metal.batch.v1", (BiPredicate<ByteBuffer, ByteBuffer>) Bridge::batch);
        }
        if (capture == null) return;
        System.load(home.resolve("record.dylib").toString());
        open(Path.of(capture).toAbsolutePath().toString());
        instrumentation.addTransformer(new Recorder());
        // Lunar's isolated loader cannot resolve premain classes. Only JDK types cross the boundary.
        System.getProperties().put(LOOKUP, (ToLongBiFunction<Long,String>) Bridge::address);
        System.getProperties().put(FRAME, (Runnable) Bridge::frame);
    }

    private static native boolean batch(ByteBuffer header, ByteBuffer data);
    private static native void open(String path);
    private static native long address(long original, String name);
    private static native void frame();

    // Leave the marker on crashes and on unknown menu versions. Re-enabling requires an explicit reset.
    private record Menu(String marker) implements ClassFileTransformer {
        public byte[] transform(ClassLoader loader, String name, Class<?> type, ProtectionDomain domain, byte[] bytes) {
            if (!"com/atw/rebrand/skin/MainMenu".equals(name)) return null;
            ClassReader reader = new ClassReader(bytes);
            ClassWriter writer = new ClassWriter(reader, ClassWriter.COMPUTE_MAXS);
            reader.accept(new ClassVisitor(Opcodes.ASM8, writer) {
                public MethodVisitor visitMethod(int flags, String method, String desc, String signature, String[] exceptions) {
                    MethodVisitor v = super.visitMethod(flags, method, desc, signature, exceptions);
                    if (!method.equals("title") || !desc.equals("(Ljava/lang/Object;)V")) return v;
                    return new MethodVisitor(Opcodes.ASM8, v) {
                        public void visitInsn(int op) {
                            if (op == Opcodes.RETURN) {
                                super.visitTypeInsn(Opcodes.NEW, "java/io/File");
                                super.visitInsn(Opcodes.DUP);
                                super.visitLdcInsn(marker);
                                super.visitMethodInsn(Opcodes.INVOKESPECIAL, "java/io/File", "<init>", "(Ljava/lang/String;)V", false);
                                super.visitMethodInsn(Opcodes.INVOKEVIRTUAL, "java/io/File", "delete", "()Z", false);
                                super.visitInsn(Opcodes.POP);
                            }
                            super.visitInsn(op);
                        }
                    };
                }
            }, 0);
            return writer.toByteArray();
        }
    }

    private static final class Recorder implements ClassFileTransformer {
        public byte[] transform(ClassLoader loader, String name, Class<?> type, ProtectionDomain domain, byte[] bytes) {
            boolean lookup = "org/lwjgl/opengl/GLContext".equals(name);
            if (!lookup && !"org/lwjgl/opengl/MacOSXContextImplementation".equals(name)) return null;
            ClassReader reader = new ClassReader(bytes);
            ClassWriter writer = new ClassWriter(reader, ClassWriter.COMPUTE_MAXS);
            int[] hooks = {0};
            reader.accept(new ClassVisitor(Opcodes.ASM8, writer) {
                public MethodVisitor visitMethod(int flags, String method, String desc, String signature, String[] exceptions) {
                    MethodVisitor v = super.visitMethod(flags, method, desc, signature, exceptions);
                    if (lookup ? !method.equals("getFunctionAddress") || !desc.equals("(Ljava/lang/String;)J")
                               : !method.equals("swapBuffers") || !desc.equals("()V")) return v;
                    return new MethodVisitor(Opcodes.ASM8, v) {
                        private void callback(String key, String type) {
                            super.visitMethodInsn(Opcodes.INVOKESTATIC, "java/lang/System", "getProperties", "()Ljava/util/Properties;", false);
                            super.visitLdcInsn(key);
                            super.visitMethodInsn(Opcodes.INVOKEVIRTUAL, "java/util/Properties", "get", "(Ljava/lang/Object;)Ljava/lang/Object;", false);
                            super.visitTypeInsn(Opcodes.CHECKCAST, type);
                        }
                        public void visitInsn(int op) {
                            if (lookup && op == Opcodes.LRETURN) {
                                super.visitMethodInsn(Opcodes.INVOKESTATIC, "java/lang/Long", "valueOf", "(J)Ljava/lang/Long;", false);
                                callback(LOOKUP, "java/util/function/ToLongBiFunction");
                                super.visitInsn(Opcodes.SWAP);
                                super.visitVarInsn(Opcodes.ALOAD, 0);
                                super.visitMethodInsn(Opcodes.INVOKEINTERFACE, "java/util/function/ToLongBiFunction", "applyAsLong", "(Ljava/lang/Object;Ljava/lang/Object;)J", true);
                                hooks[0]++;
                            }
                            super.visitInsn(op);
                        }
                        public void visitCode() {
                            super.visitCode();
                            if (!lookup) {
                                callback(FRAME, "java/lang/Runnable");
                                super.visitMethodInsn(Opcodes.INVOKEINTERFACE, "java/lang/Runnable", "run", "()V", true);
                                hooks[0]++;
                            }
                        }
                    };
                }
            }, 0);
            System.err.println("[ATW Metal] " + name + " recorder hooks " + hooks[0]);
            return writer.toByteArray();
        }
    }
}
