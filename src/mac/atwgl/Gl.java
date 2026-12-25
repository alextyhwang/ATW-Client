package com.atw.metal;

import java.lang.instrument.ClassFileTransformer;
import java.lang.instrument.Instrumentation;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.ProtectionDomain;
import java.util.Map;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.ToIntBiFunction;
import java.util.function.ToLongFunction;
import jdk.internal.org.objectweb.asm.*;

/** Java 17 agent, before Weave: LWJGL 2 gets its OpenGL functions from our library and ends its frames there. Classes of the game see only types of Java itself. */
public final class Gl {
    private static final String ASM = "jdk.internal.org.objectweb.asm", FIND = "atw.gl.find", END = "atw.gl.end", SYNC = "atw.gl.sync", MAKE = "atw.gl.make", HAND = "atw.gl.hand";

    public static void premain(String option, Instrumentation instrumentation) throws Exception {
        if (!"metal".equals(System.getProperty("atw.gl"))) return;
        Path home = Path.of(Gl.class.getProtectionDomain().getCodeSource().getLocation().toURI()).getParent();
        String why = trust(home);
        if (why != null) { System.err.println("[ATW Metal] This start takes Apple's OpenGL. " + why); return; }
        try { System.load(home.resolve("libatwgl.dylib").toString()); }
        catch (UnsatisfiedLinkError wrong) { System.err.println("[ATW Metal] This start takes Apple's OpenGL. " + wrong.getMessage()); return; }
        instrumentation.redefineModule(Object.class.getModule(), Set.of(), Map.of(ASM, Set.of(Gl.class.getModule())), Map.of(), Set.of(), Map.of());
        // Slower with Apple's OpenGL and therefore off on a Mac. Here the chip needs 6 % less, with the same ground.
        if (System.getProperty("atw.ground.sides") == null) System.setProperty("atw.ground.sides", "true");
        System.getProperties().put(FIND, (ToLongFunction<String>) Gl::address);
        System.getProperties().put(END, (Runnable) Gl::frame);
        System.getProperties().put(SYNC, (Consumer<Integer>) on -> sync(on != 0));
        // For our own mods: Metal functions of theirs, and many draws in one call. gl.mm says how a list looks.
        System.getProperties().put(MAKE, (BiFunction<String[], int[], Integer>) Gl::make);
        System.getProperties().put(HAND, (ToIntBiFunction<ByteBuffer, ByteBuffer>) Gl::hand);
        instrumentation.addTransformer(new Turn());
        System.setProperty("atw.gl.on", "true");
        System.err.println("[ATW Metal] our OpenGL is ready");
    }

    /**
     * Why not to start with our library, or null. "apple" holds a reason, written by the library itself, until there is another library. "library" says which one was here last, by its contents: an update
     * gives its files the date they were made, which can lie before that of an old reason. "running" is there while a game runs:
     * "starting" until it has drawn 600 frames, then "playing". Found at a start, the last game did not end by itself. One that never got going is enough, of the others two in a row.
     */
    private static String trust(Path home) {
        Path apple = home.resolve("apple"), running = home.resolve("running"), ended = home.resolve("ended"), last = home.resolve("library");
        try {
            java.util.zip.CRC32 sum = new java.util.zip.CRC32();
            byte[] all = Files.readAllBytes(home.resolve("libatwgl.dylib"));
            sum.update(all);
            String now = all.length + " " + Long.toHexString(sum.getValue());
            if (!Files.exists(last) || !Files.readString(last).equals(now)) {
                // What was held against another library does not count for this one.
                for (Path old : new Path[]{apple, running, ended}) Files.deleteIfExists(old);
                Files.writeString(last, now);
            }
            if (Files.exists(apple)) return "The last one said: " + Files.readString(apple);
            if (Files.exists(running)) {
                boolean early = Files.readString(running).startsWith("starting"), again = Files.exists(ended);
                if (early || again) {
                    String why = early ? "the last start did not get going" : "the last two games did not end by themselves";
                    Files.writeString(apple, why);
                    Files.deleteIfExists(running);
                    Files.deleteIfExists(ended);
                    return why;
                }
                Files.writeString(ended, "1");
            } else Files.deleteIfExists(ended);
            Files.writeString(running, "starting");
            Runtime.getRuntime().addShutdownHook(new Thread(() -> { try { Files.deleteIfExists(running); } catch (java.io.IOException held) { /* The next start counts it. */ } }));
            return null;
        } catch (java.io.IOException wrong) { return "Its folder cannot be written: " + wrong; }
    }

    private static native long address(String name);
    private static native void frame();
    private static native int make(String[] words, int[] state);
    private static native int hand(ByteBuffer list, ByteBuffer records);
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
