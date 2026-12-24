import java.lang.instrument.ClassFileTransformer;
import java.lang.instrument.Instrumentation;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.ProtectionDomain;
import java.util.HashMap;
import java.util.Map;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Label;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

/**
 * A Java agent for the connection tests, never part of the client. Options: asm=JAR,dns=PORT[,dump=FOLDER]
 *
 * It needs -Djdk.net.hosts.file, which keeps every other name off the network, and then
 * - lets the lookup of a name hang for a minute when it starts with the text in the property atw.test.hang ("slowname" to begin with),
 *   as Windows does when its name server is gone. "sessionserver" makes the check of the account hang instead, before it asks anybody;
 * - sends SRV questions to server.py on this computer, not to the real name server;
 * - with atw.test.joined=true counts every account check as passed, so that a login gets past the encryption without an account;
 * - writes the connection classes to FOLDER as they really run, after every mod.
 */
public final class SlowNames {
    private static final String HANG = "atw.test.hang";
    private static final String[] MARKS = {"connect.connecting", "disconnect.endOfStream", "_minecraft._tcp.", "disconnect.loginFailedInfo", "multiplayer.status.cannot_connect", "gui.toMenu"};

    public static void premain(String options, Instrumentation jvm) throws Exception {
        Map<String, String> set = new HashMap<>();
        for (String one : options.split(",")) set.put(one.substring(0, one.indexOf('=')), one.substring(one.indexOf('=') + 1));
        URL own = SlowNames.class.getProtectionDomain().getCodeSource().getLocation();
        // ASM stays in a loader of its own: the game brings another one.
        ClassLoader apart = new URLClassLoader(new URL[] {own, Paths.get(set.get("asm")).toUri().toURL()}, ClassLoader.getPlatformClassLoader());
        ClassFileTransformer changes = (ClassFileTransformer) Class.forName("SlowNames$Changes", true, apart).getConstructor(String.class, String.class).newInstance(set.get("dns"), set.get("dump"));
        if (System.getProperty(HANG) == null) System.setProperty(HANG, "slowname");
        jvm.addTransformer(changes, true);
        for (String name : new String[] {"java.net.InetAddress$HostsFileNameService", "java.net.InetAddress$HostsFileResolver", "sun.net.dns.ResolverConfigurationImpl"})
            try { jvm.retransformClasses(Class.forName(name, false, null)); } catch (ClassNotFoundException otherJava) { }
        System.out.println("[ATWTEST] slow names on");
    }

    public static final class Changes implements ClassFileTransformer {
        private final String dns;
        private final Path dump;

        public Changes(String dns, String dump) {
            this.dns = dns;
            this.dump = dump == null ? null : Paths.get(dump);
        }

        @Override public byte[] transform(ClassLoader loader, String name, Class<?> type, ProtectionDomain domain, byte[] code) {
            try {
                if (name == null) return null;
                if (name.startsWith("java/net/InetAddress$HostsFile")) return change(code, "lookupAllHostAddr", "lookupByName");
                if (name.equals("sun/net/dns/ResolverConfigurationImpl")) return change(code, "nameservers");
                if (name.startsWith("com/mojang/authlib/") && name.endsWith("SessionService")) return change(code, "joinServer");
                if (dump != null && !name.startsWith("java/") && !name.startsWith("SlowNames")) keep(name, code);
            } catch (Throwable error) { System.out.println("[ATWTEST] ERROR slow names " + name + ": " + error); }
            return null;
        }

        private void keep(String name, byte[] code) throws Exception {
            String text = new String(code, StandardCharsets.ISO_8859_1);
            for (String mark : MARKS) if (text.contains(mark)) {
                Files.createDirectories(dump);
                Files.write(dump.resolve(name.replace('/', '.') + ".class"), code);
                return;
            }
        }

        private byte[] change(byte[] code, String... methods) {
            ClassReader from = new ClassReader(code);
            ClassWriter to = new ClassWriter(from, ClassWriter.COMPUTE_MAXS);
            from.accept(new ClassVisitor(Opcodes.ASM9, to) {
                @Override public MethodVisitor visitMethod(int access, String name, String desc, String signature, String[] errors) {
                    MethodVisitor on = super.visitMethod(access, name, desc, signature, errors);
                    for (String one : methods) if (one.equals(name) && (access & Opcodes.ACC_ABSTRACT) == 0) return start(on, name);
                    return on;
                }
            }, 0);
            return to.toByteArray();
        }

        /** Puts our lines before the method's own. */
        private MethodVisitor start(MethodVisitor on, String method) {
            return new MethodVisitor(Opcodes.ASM9, on) {
                @Override public void visitCode() {
                    super.visitCode();
                    Label rest = new Label();
                    if (method.equals("nameservers")) {
                        visitLdcInsn("127.0.0.1:" + dns);
                        visitMethodInsn(Opcodes.INVOKESTATIC, "java/util/Collections", "singletonList", "(Ljava/lang/Object;)Ljava/util/List;", false);
                        visitInsn(Opcodes.ARETURN);
                        // What follows is never reached, but has to say what it would find.
                        visitFrame(Opcodes.F_SAME, 0, null, 0, null);
                        return;
                    }
                    if (method.equals("joinServer")) {
                        Label ask = new Label();
                        visitLdcInsn("atw.test.joined");
                        visitMethodInsn(Opcodes.INVOKESTATIC, "java/lang/Boolean", "getBoolean", "(Ljava/lang/String;)Z", false);
                        visitJumpInsn(Opcodes.IFEQ, ask);
                        visitInsn(Opcodes.RETURN);
                        visitLabel(ask);
                        visitFrame(Opcodes.F_SAME, 0, null, 0, null);
                        visitLdcInsn("sessionserver");
                        hang(rest);
                    } else {
                        visitVarInsn(Opcodes.ALOAD, 1);
                        hang(rest);
                    }
                    visitLabel(rest);
                    visitFrame(Opcodes.F_SAME, 0, null, 0, null);
                }

                /** Sleeps a minute if the text on the stack starts with what the property says. */
                private void hang(Label rest) {
                    visitLdcInsn(HANG);
                    visitMethodInsn(Opcodes.INVOKESTATIC, "java/lang/System", "getProperty", "(Ljava/lang/String;)Ljava/lang/String;", false);
                    visitMethodInsn(Opcodes.INVOKEVIRTUAL, "java/lang/String", "startsWith", "(Ljava/lang/String;)Z", false);
                    visitJumpInsn(Opcodes.IFEQ, rest);
                    visitLdcInsn(60000L);
                    visitMethodInsn(Opcodes.INVOKESTATIC, "java/lang/Thread", "sleep", "(J)V", false);
                }
            };
        }
    }
}
