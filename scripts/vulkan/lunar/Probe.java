package lab;

import java.util.Arrays;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.lang.reflect.Field;
import java.lang.management.ManagementFactory;
import com.mojang.authlib.GameProfile;
import net.minecraft.client.entity.EntityOtherPlayerMP;
import net.minecraft.client.network.NetworkPlayerInfo;
import net.minecraft.client.Minecraft;
import net.minecraft.client.particle.EntityFX;
import net.minecraft.client.renderer.WorldRenderer;
import net.minecraft.entity.Entity;
import net.weavemc.api.Hook;
import net.weavemc.api.event.EventBus;
import net.weavemc.api.event.RenderLivingEvent;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL33;
import org.lwjgl.opengl.GLContext;
import org.lwjgl.opengl.Display;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;

/** Test-only Weave hook for a disposable offline ATW copy. Never package this with a release. */
public final class Probe extends Hook {
    private static final String GAME = "net/minecraft/client/Minecraft";
    private static final boolean STAGES = "1".equals(System.getenv("ATW_LAB_STAGES"));

    public Probe() {
        super(STAGES ? new String[]{GAME, "net/minecraft/client/renderer/EntityRenderer",
                "net/minecraft/client/renderer/RenderGlobal", "net/minecraft/client/particle/EffectRenderer",
                "net/minecraft/client/renderer/entity/RendererLivingEntity"}
                : new String[]{GAME});
    }

    @Override public void transform(ClassNode node, AssemblerConfig config) {
        if (!"1".equals(System.getenv("ATW_LAB_DISPOSABLE"))) return;
        if (!node.name.equals(GAME)) {
            if (!STAGES) return;
            for (MethodNode method : node.methods) {
                if ((method.access & (Opcodes.ACC_ABSTRACT | Opcodes.ACC_BRIDGE)) != 0) continue;
                int group = switch (method.name) {
                    case "updateCameraAndRender" -> 0;
                    case "renderEntities" -> 1;
                    case "renderParticles" -> 2;
                    case "renderModel" -> 3;
                    case "renderLayers" -> 4;
                    case "$weave_potentialConflict$renderName" -> 5;
                    default -> -1;
                };
                if (group < 0 || !method.desc.endsWith(")V")) continue;
                for (AbstractInsnNode insn : method.instructions.toArray()) {
                    if (insn.getOpcode() == Opcodes.RETURN)
                        method.instructions.insertBefore(insn, stamp(group * 2 + 1));
                }
                method.instructions.insert(stamp(group * 2));
            }
            return;
        }
        for (MethodNode method : node.methods) {
            if (!method.name.equals("runGameLoop") || !method.desc.equals("()V")) continue;
            for (AbstractInsnNode insn : method.instructions.toArray()) {
                if (insn instanceof MethodInsnNode call && call.name.equals("updateDisplay")
                        && call.owner.equals(node.name) && call.desc.equals("()V")) {
                    method.instructions.set(call, new MethodInsnNode(Opcodes.INVOKESTATIC,
                            "lab/Probe$Run", "display", "(Lnet/minecraft/client/Minecraft;)V", false));
                }
                if (insn.getOpcode() == Opcodes.RETURN) {
                    method.instructions.insertBefore(insn, new MethodInsnNode(Opcodes.INVOKESTATIC,
                        "lab/Probe$Run", "frame", "()V", false));
                }
            }
        }
    }

    private static InsnList stamp(int index) {
        InsnList code = new InsnList();
        code.add(new IntInsnNode(Opcodes.BIPUSH, index));
        code.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "lab/Probe$Run", "stamp", "(I)V", false));
        return code;
    }

    public static final class Run {
        // The camera span includes entities and particles. Sample only complete,
        // single-pass frames. GPU timestamps include any gaps in command delivery.
        private static final int[] queries = new int[6];
        private static final long[] wall = new long[6], gpu = new long[6];
        private static final long[] wallSum = new long[3], gpuSum = new long[3];
        // Per-player GPU queries would perturb command submission. Accumulate
        // wall time only, counting calls so a missing Lunar hook is apparent.
        private static final long[] begin = new long[3], elapsed = new long[3], totals = new long[3];
        private static final int[] callsInFrame = new int[3], measuredCalls = new int[3];
        private static int stamps, samples;
        private static boolean recording, pending;

        public static void stamp(int index) {
            if (!recording) return;
            if (index >= 6) {
                int i = (index - 6) / 2;
                if ((index & 1) == 0) begin[i] = System.nanoTime();
                else {
                    elapsed[i] += System.nanoTime() - begin[i];
                    callsInFrame[i]++;
                }
                return;
            }
            int bit = 1 << index;
            if ((stamps & bit) != 0) {
                recording = false;
                return;
            }
            stamps |= bit;
            GL33.glQueryCounter(queries[index], GL33.GL_TIMESTAMP);
            wall[index] = System.nanoTime();
        }

        private static void sampleStages() {
            if (recording) {
                pending = stamps == (1 << queries.length) - 1;
                recording = false;
            }
            if ((count & 31) != 0 || !GLContext.getCapabilities().OpenGL33) return;
            if (pending) {
                for (int id : queries)
                    if (GL15.glGetQueryObjecti(id, GL15.GL_QUERY_RESULT_AVAILABLE) == 0) return;
                for (int i = 0; i < queries.length; ++i)
                    gpu[i] = GL33.glGetQueryObjectui64(queries[i], GL15.GL_QUERY_RESULT);
                for (int i = 0; i < 3; ++i) {
                    int k = 2 * i;
                    gpuSum[i] += gpu[k+1] - gpu[k];
                    wallSum[i] += wall[k+1] - wall[k];
                    totals[i] += elapsed[i];
                    measuredCalls[i] += callsInFrame[i];
                }
                samples++;
                pending = false;
            }
            if (queries[0] == 0)
                for (int i = 0; i < queries.length; ++i) queries[i] = GL15.glGenQueries();
            stamps = 0;
            Arrays.fill(elapsed, 0);
            Arrays.fill(callsInFrame, 0);
            recording = true;
        }

        private static void reportStages() {
            recording = false;
            for (int id : queries) if (id != 0) GL15.glDeleteQueries(id);
            if (samples == 0) {
                System.out.println("[ATW Lab] No complete stage samples");
                return;
            }
            String[] names = {"camera", "entities", "particles"};
            for (int i = 0; i < names.length; ++i)
                System.out.printf(Locale.ROOT, "[ATW Lab] stage=%s samples=%d wallMs=%.4f gpuSpanMs=%.4f%n",
                        names[i], samples, wallSum[i] / 1e6 / samples, gpuSum[i] / 1e6 / samples);
            String[] subpasses = {"model", "layers", "name"};
            for (int i = 0; i < subpasses.length; ++i)
                System.out.printf(Locale.ROOT, "[ATW Lab] subpass=%s callsPerFrame=%.2f wallMs=%.4f%n",
                        subpasses[i], (double) measuredCalls[i] / samples, totals[i] / 1e6 / samples);
        }
        private static final int crowd = Integer.parseInt(System.getenv().getOrDefault("ATW_LAB_CROWD", "0"));
        private static final boolean front = "1".equals(System.getenv("ATW_LAB_FRONT"));
        private static final boolean fullscreen = "1".equals(System.getenv("ATW_LAB_FULLSCREEN"));
        private static final boolean compareStencil = "1".equals(System.getenv("ATW_LAB_COMPARE_STENCIL"));
        private static final int chunks = Integer.parseInt(System.getenv().getOrDefault("ATW_LAB_CHUNKS", "0"));
        private static final int particles = Integer.parseInt(System.getenv().getOrDefault("ATW_LAB_PARTICLES", "0"));
        private static long billboards;
        private static int draws;
        private static long cpuStart;
        private static final long[] times = new long[65536];
        private static final boolean rotate = "1".equals(System.getenv("ATW_LAB_ROTATE"));
        private static int calls, count;
        private static long start, previous, joined;
        private static boolean done;
        private static final boolean offscreen = "1".equals(System.getenv("ATW_LAB_NO_PRESENT"));
        private static final String trial = System.getenv().getOrDefault("ATW_LAB_PAIRED", "");
        private static final int[] ORDER = switch (trial) {
            case "1" -> new int[]{0, 1, 1, 0, 1, 0, 0, 1};
            case "reverse" -> new int[]{1, 0, 0, 1, 0, 1, 1, 0};
            case "long" -> new int[]{1, 0, 0, 1};
            case "long-reverse" -> new int[]{0, 1, 1, 0};
            default -> null;
        };
        private static final boolean paired = ORDER != null;
        // Only a disposable candidate reads this switch. The stock mods ignore it.
        public static int mode;
        private static int block;
        private static final long BLOCK_NS = trial.startsWith("long") ? 30_000_000_000L : 5_000_000_000L;
        private static final long[][] pooled = paired ? new long[2][times.length] : null;
        private static final int[] frames = new int[2];
        private static final long[] duration = new long[2];
        private static long displayNs;
        private static int displayCount;

        public static void display(Minecraft mc) {
            long displayStart = System.nanoTime();
            if (offscreen && !done && start != 0 && mc.isSingleplayer() && mc.theWorld != null) {
                GL11.glFlush();
                Display.processMessages();
            } else {
                mc.updateDisplay();
            }
            if (previous == 0) return;
            displayNs += System.nanoTime() - displayStart;
            displayCount++;
        }

        public static void frame() {
            if (done) return;
            Minecraft mc = Minecraft.getMinecraft();
            if (++calls == 10) {
                if (paired && (!front || !fullscreen || !rotate || chunks != 12 || crowd != 80
                        || particles != 2000 || offscreen || compareStencil || STAGES)) {
                    System.out.println("[ATW Lab] Paired tests require the full presented crowd workload");
                    done = true;
                    mc.shutdown();
                    return;
                }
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
                if (fullscreen && !mc.isFullScreen()) mc.toggleFullscreen();
            }
            if (calls == 60 && mc.theWorld == null) {
                if (chunks != 0) {
                    if (chunks < 2 || chunks > 32) throw new IllegalArgumentException("ATW_LAB_CHUNKS out of range");
                    mc.gameSettings.renderDistanceChunks = chunks;
                }
                mc.launchIntegratedServer("vulkanmod_test", "vulkanmod_test", null);
                return;
            }
            if (mc.theWorld == null || mc.thePlayer == null || !mc.isSingleplayer()) return;
            mc.theWorld.setWorldTime(6000);
            long now = System.nanoTime();
            if (offscreen && start != 0 && now >= start && (previous == 0
                    || now - start >= 30_000_000_000L || count == times.length - 1)) {
                GL11.glFinish();
                now = System.nanoTime();
            }
            if (start == 0) {
                if (joined == 0) joined = now;
                if (now - joined < 2_000_000_000L) return;
                boolean pack = mc.getResourcePackRepository().getRepositoryEntries().stream()
                        .anyMatch(entry -> entry.getResourcePackName().contains("ATW"));
                System.out.printf("[ATW Lab] world ready %dx%d rotate=%s chunks=%d ATWpack=%s%n",
                        mc.displayWidth, mc.displayHeight, rotate, mc.gameSettings.renderDistanceChunks, pack);
                if (!pack || (chunks != 0 && chunks != mc.gameSettings.renderDistanceChunks)
                        || (fullscreen && !mc.isFullScreen())) {
                    done = true;
                    mc.shutdown();
                    return;
                }
                if (crowd != 0) {
                    try {
                        addCrowd(mc);
                    } catch (Exception error) {
                        System.out.println("[ATW Lab] Crowd failed " + error);
                        done = true;
                        mc.shutdown();
                        return;
                    }
                }
                if (particles < 0 || particles > 3500) throw new IllegalArgumentException("ATW_LAB_PARTICLES out of range");
                for (int i = 0; i < particles; i++) mc.effectRenderer.addEffect(new Billboard(mc, i));
                start = System.nanoTime() + 15_000_000_000L;
                if (paired) mode = 1 - ORDER[0];
            }
            // Warm both paths before the first scored sweep.
            if (paired && block == 0 && now >= start - 7_500_000_000L) mode = ORDER[0];
            // One full turn every five seconds, including three turns for warmup.
            float yaw = front ? (float)(12 * Math.sin((now - start) * Math.PI * 4e-10))
                    : rotate ? 45 + (float) ((now - start) * 72e-9) : 45;
            mc.thePlayer.prevRotationYaw = mc.thePlayer.rotationYaw = yaw;
            mc.thePlayer.prevRotationPitch = mc.thePlayer.rotationPitch = 5;
            if (compareStencil && now >= start - 12_000_000_000L) {
                System.out.println("[ATW Lab] Stencil comparison only, timing skipped");
                done = true;
                mc.shutdown();
                return;
            }
            if (now < start) return;
            if (chunks != 0 && chunks != mc.gameSettings.renderDistanceChunks) {
                System.out.println("[ATW Lab] render distance changed, discarding trial");
                done = true;
                mc.shutdown();
                return;
            }
            if (paired) {
                if (!mc.isFullScreen() || mc.displayWidth != 2560 || mc.displayHeight != 1440
                        || mode != ORDER[block]) {
                    System.out.println("[ATW Lab] Paired scene or mode changed, discarding trial");
                    done = true;
                    mc.shutdown();
                    return;
                }
                if (previous == 0 || now - start >= BLOCK_NS) {
                    GL11.glFinish();
                    now = System.nanoTime();
                }
            }
            if (previous == 0) {
                if (offscreen) System.out.println("[ATW Lab] NO PRESENT: offscreen throughput only");
                start = now;
                draws = 0;
                billboards = 0;
                cpuStart = ManagementFactory.getThreadMXBean().getCurrentThreadCpuTime();
            }
            else times[count++] = now - previous;
            previous = now;
            if (front && (draws != crowd * count || billboards != (long)particles * count
                    || mc.theWorld.playerEntities.size() != crowd + 1 || displayCount != count)) {
                System.out.println("[ATW Lab] Front workload or display count changed, discarding trial");
                done = true;
                mc.shutdown();
                return;
            }
            if (paired) {
                if (now - start >= BLOCK_NS || count == times.length) finishBlock(mc, now - start);
                return;
            }
            if (now - start < 30_000_000_000L && count < times.length) {
                if (STAGES) sampleStages();
                return;
            }
            done = true;
            if (STAGES) reportStages();
            if (offscreen && displayCount != count) {
                System.out.println("[ATW Lab] Missing display hook, discarding offscreen trial");
                mc.shutdown();
                return;
            }
            long cpu = ManagementFactory.getThreadMXBean().getCurrentThreadCpuTime() - cpuStart;
            if (particles != 0) {
                System.out.printf(Locale.ROOT, "[ATW Lab] particles=%d billboardsPerFrame=%.2f%n",
                        particles, (double)billboards / count);
                if (billboards != (long)particles * count) {
                    System.out.println("[ATW Lab] Unexpected particle workload, discarding trial");
                    mc.shutdown();
                    return;
                }
            }
            System.out.printf(Locale.ROOT, "[ATW Lab] players=%d front=%s drawsPerFrame=%.2f clientCpuMsPerFrame=%.3f%n",
                    mc.theWorld.playerEntities.size(), front, (double)draws / count, cpu / 1e6 / count);
            if (displayCount == count) {
                System.out.printf(Locale.ROOT, "[ATW Lab] meanUpdateDisplayMs=%.3f meanOutsideUpdateMs=%.3f%n",
                        displayNs / 1e6 / count, (now - start - displayNs) / 1e6 / count);
            }
            int over360 = 0, over240 = 0, over237 = 0, over120 = 0, over40 = 0;
            for (int i = 0; i < count; i++) {
                if (times[i] > 1_000_000_000L / 360) over360++;
                if (times[i] > 1_000_000_000L / 240) over240++;
                if (times[i] > 1_000_000_000L / 237) over237++;
                if (times[i] > 1_000_000_000L / 120) over120++;
                if (times[i] > 25_000_000L) over40++;
            }
            Arrays.sort(times, 0, count);
            System.out.printf(Locale.ROOT, "[ATW Lab] frames=%d %s=%.1f p50=%.3f p95=%.3f p99=%.3f "
                            + "max=%.3f ms over240=%d over40=%d over237=%d over120=%d p999=%.3f over360=%d%n",
                count, offscreen ? "offscreenFps" : "fps", count * 1e9 / (now - start), times[(count - 1) / 2] / 1e6,
                times[(count * 95 - 1) / 100] / 1e6, times[(count * 99 - 1) / 100] / 1e6,
                    times[count - 1] / 1e6, over240, over40, over237, over120, times[(count * 999 - 1) / 1000] / 1e6, over360);
            mc.shutdown();
        }

        private static void finishBlock(Minecraft mc, long ns) {
            if (ns < BLOCK_NS || frames[mode] + count > times.length) {
                System.out.println("[ATW Lab] Pair sample capacity exceeded, discarding trial");
                done = true;
                mc.shutdown();
                return;
            }
            System.arraycopy(times, 0, pooled[mode], frames[mode], count);
            frames[mode] += count;
            duration[mode] += ns;
            Arrays.sort(times, 0, count);
            System.out.printf(Locale.ROOT, "[ATW Lab] block=%d mode=%d frames=%d meanMs=%.5f "
                            + "p50=%.3f p95=%.3f p99=%.3f%n", block, mode, count, ns / 1e6 / count,
                    times[(count - 1) / 2] / 1e6, times[(count * 95 - 1) / 100] / 1e6,
                    times[(count * 99 - 1) / 100] / 1e6);
            if (++block < ORDER.length) {
                mode = ORDER[block];
                count = displayCount = 0;
                previous = displayNs = 0;
                start = System.nanoTime() + 1_000_000_000L;
                return;
            }
            done = true;
            mode = 0;
            for (int i = 0; i < 2; i++) {
                int n = frames[i];
                long[] data = pooled[i];
                Arrays.sort(data, 0, n);
                int missed = 0;
                for (int j = 0; j < n; j++) if (data[j] > 1_000_000_000L / 360) missed++;
                System.out.printf(Locale.ROOT, "[ATW Lab] pairedMode=%d frames=%d fps=%.2f p50=%.3f "
                                + "p95=%.3f p99=%.3f over360=%d%n", i, n, n * 1e9 / duration[i],
                        data[(n - 1) / 2] / 1e6, data[(n * 95 - 1) / 100] / 1e6,
                        data[(n * 99 - 1) / 100] / 1e6, missed);
            }
            mc.shutdown();
        }

        // Isolated singleplayer only. No connections, packets or remote skins.
        @SuppressWarnings("unchecked")
        private static void addCrowd(Minecraft mc) throws ReflectiveOperationException {
            if (crowd < 1 || crowd > 128 || !mc.isSingleplayer()) throw new IllegalArgumentException();
            var handler = mc.getNetHandler();
            EventBus.subscribe(RenderLivingEvent.Pre.class, event -> {
                if (event.getEntity() instanceof EntityOtherPlayerMP) draws++;
            });
            UUID self = mc.thePlayer.getUniqueID();
            for (Field field : net.minecraft.client.network.NetHandlerPlayClient.class.getDeclaredFields()) {
                if (!Map.class.isAssignableFrom(field.getType())) continue;
                field.setAccessible(true);
                Map<UUID, NetworkPlayerInfo> roster = (Map<UUID, NetworkPlayerInfo>)field.get(handler);
                if (roster == null || (roster.values() != handler.getPlayerInfoMap()
                        && !(roster.get(self) instanceof NetworkPlayerInfo))) continue;
                for (int i = 0; i < crowd; i++) {
                    UUID id = UUID.nameUUIDFromBytes(("ATWLab" + i).getBytes(java.nio.charset.StandardCharsets.US_ASCII));
                    GameProfile profile = new GameProfile(id, "BenchPlayer" + i);
                    roster.put(id, new LocalInfo(profile));
                    EntityOtherPlayerMP player = new EntityOtherPlayerMP(mc.theWorld, profile);
                    double angle = i * 2.399963229728653;
                    double radius = 4 + (i % 8) * 1.3;
                    double x = front ? (i % 12 - 5.5) * 1.05 : radius * Math.sin(angle);
                    double z = front ? 6 + i / 12 * 1.5 : radius * Math.cos(angle);
                    player.setPositionAndRotation(mc.thePlayer.posX + x, mc.thePlayer.posY,
                            mc.thePlayer.posZ + z, (float)Math.toDegrees(angle), 0);
                    mc.theWorld.addEntityToWorld(-30000 - i, player);
                }
                System.out.println("[ATW Lab] Added local players=" + crowd);
                return;
            }
            throw new IllegalStateException("No local roster");
        }
    }

    // Stable synthetic billboard population. Use Minecraft's own lighting and particle draw path.
    public static final class Billboard extends EntityFX {
        Billboard(Minecraft mc, int i) {
            super(mc.theWorld, mc.thePlayer.posX + (i % 43 - 21) * 0.21,
                    mc.thePlayer.posY + 0.4 + (i * 17 % 41) * 0.065,
                    mc.thePlayer.posZ + 5.5 + (i * 31 % 97) * 0.09);
            particleScale = 0.55F + (i % 7) * 0.08F;
            setRBGColorF(0.9F, 0.35F + (i % 9) * 0.07F, 0.5F);
            setParticleTextureIndex(i % 8);
        }
        @Override public void onUpdate() {}
        @Override public void renderParticle(WorldRenderer buffer, Entity camera, float partial,
                float x, float z, float yz, float xy, float xz) {
            Run.billboards++;
            super.renderParticle(buffer, camera, partial, x, z, yz, xy, xz);
        }
    }

    public static final class LocalInfo extends NetworkPlayerInfo {
        public LocalInfo(GameProfile profile) { super(profile); }
        @Override protected void loadPlayerTextures() {}
    }
}
