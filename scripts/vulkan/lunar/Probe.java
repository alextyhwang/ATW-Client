package lab;

import java.util.Arrays;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.weavemc.api.Hook;
import org.lwjgl.opengl.GL11;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;

/** Test-only Weave hook for a disposable offline ATW copy. Never package this with a release. */
public final class Probe extends Hook {
    public Probe() { super("net/minecraft/client/Minecraft"); }

    @Override public void transform(ClassNode node, AssemblerConfig config) {
        if (!"1".equals(System.getenv("ATW_LAB_DISPOSABLE"))) return;
        for (MethodNode method : node.methods) {
            if (!method.name.equals("runGameLoop") || !method.desc.equals("()V")) continue;
            for (AbstractInsnNode insn : method.instructions.toArray()) {
                if (insn.getOpcode() == Opcodes.RETURN) {
                    method.instructions.insertBefore(insn, new MethodInsnNode(Opcodes.INVOKESTATIC,
                        "lab/Probe$Run", "frame", "()V", false));
                }
            }
        }
    }

    public static final class Run {
        private static final long[] times = new long[65536];
        private static final boolean rotate = "1".equals(System.getenv("ATW_LAB_ROTATE"));
        private static int calls, count;
        private static long start, previous;
        private static boolean done;

        public static void frame() {
            if (done) return;
            Minecraft mc = Minecraft.getMinecraft();
            if (++calls == 10) {
                String renderer = GL11.glGetString(GL11.GL_RENDERER);
                System.out.println("[ATW Lab] renderer=" + renderer + " version=" + GL11.glGetString(GL11.GL_VERSION));
                if (!renderer.contains("RTX 4070") || (System.getenv("GALLIUM_DRIVER") != null
                        && !renderer.toLowerCase(Locale.ROOT).contains("zink"))) {
                    done = true;
                    mc.shutdown();
                    return;
                }
                mc.gameSettings.pauseOnLostFocus = false;
                mc.gameSettings.limitFramerate = 260;
                mc.gameSettings.enableVsync = false;
            }
            if (calls == 60 && mc.theWorld == null) {
                mc.launchIntegratedServer("vulkanmod_test", "vulkanmod_test", null);
                return;
            }
            if (mc.theWorld == null || mc.thePlayer == null || !mc.isSingleplayer()) return;
            mc.theWorld.setWorldTime(6000);
            long now = System.nanoTime();
            if (start == 0) {
                boolean pack = mc.getResourcePackRepository().getRepositoryEntries().stream()
                        .anyMatch(entry -> entry.getResourcePackName().contains("ATW"));
                System.out.printf("[ATW Lab] world ready %dx%d rotate=%s chunks=%d ATWpack=%s%n",
                        mc.displayWidth, mc.displayHeight, rotate, mc.gameSettings.renderDistanceChunks, pack);
                if (!pack) {
                    done = true;
                    mc.shutdown();
                    return;
                }
                start = now + 15_000_000_000L;
            }
            // One full turn every five seconds, including three turns for warmup.
            float yaw = rotate ? 45 + (float) ((now - start) * 72e-9) : 45;
            mc.thePlayer.prevRotationYaw = mc.thePlayer.rotationYaw = yaw;
            mc.thePlayer.prevRotationPitch = mc.thePlayer.rotationPitch = 5;
            if (now < start) return;
            if (previous == 0) start = now;
            else times[count++] = now - previous;
            previous = now;
            if (now - start < 30_000_000_000L && count < times.length) return;
            done = true;
            Arrays.sort(times, 0, count);
            System.out.printf(Locale.ROOT, "[ATW Lab] frames=%d fps=%.1f p50=%.3f p95=%.3f p99=%.3f ms%n",
                count, count * 1e9 / (now - start), times[count / 2] / 1e6,
                times[count * 95 / 100] / 1e6, times[count * 99 / 100] / 1e6);
            mc.shutdown();
        }
    }
}
