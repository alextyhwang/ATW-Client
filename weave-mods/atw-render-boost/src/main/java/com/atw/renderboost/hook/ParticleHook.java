package com.atw.renderboost.hook;

import net.weavemc.api.Hook;
import org.objectweb.asm.tree.*;

import static org.objectweb.asm.Opcodes.*;

/** Specialize only the four standard billboard vertices. Leave other particle renderers alone. */
public final class ParticleHook extends Hook {
    private static final String FX = "net/minecraft/client/particle/EntityFX";
    private static final String WR = "net/minecraft/client/renderer/WorldRenderer";
    private static final String BUFFER = "L" + WR + ";";
    private static final String ACCESS = "com/atw/renderboost/particle/ParticleBufferAccess";
    private static final String WRITER = "com/atw/renderboost/particle/ParticleWriter";
    private static final String[] NAMES = {"pos", "tex", "color", "lightmap", "endVertex"};
    private static final String[] DESCS = {"(DDD)" + BUFFER, "(DD)" + BUFFER, "(FFFF)" + BUFFER, "(II)" + BUFFER, "()V"};

    public ParticleHook() { super(FX, WR); }

    @Override public void transform(ClassNode node, AssemblerConfig config) {
        if (!HookSupport.zinkFeature("ATW_PACKED_PARTICLES")) return;
        boolean wide = "1".equals(System.getenv("ATW_FAST_PARTICLES"));
        boolean quad = !wide && HookSupport.zinkFeature("ATW_QUAD_PARTICLES");
        boolean ok = WR.equals(node.name) ? addGuard(node, quad) : FX.equals(node.name) && patchBillboard(node, wide, quad);
        if (ok) config.computeFrames();
        System.out.println("[ATW Render Boost] Particle hook " + node.name + (ok ? " ready" : " unavailable"));
    }

    static boolean addGuard(ClassNode node) {
        return addGuard(node, false);
    }

    static boolean addGuard(ClassNode node, boolean quad) {
        if (node.interfaces.contains(ACCESS)) return false;
        MethodNode guard = new MethodNode(ACC_PUBLIC | ACC_SYNTHETIC, "atwboost$particleReady", "()Z", null, null);
        LabelNode reject = new LabelNode();
        InsnList out = guard.instructions;
        int found = 0;
        for (FieldNode field : node.fields) {
            if ((field.access & ACC_STATIC) != 0) continue;
            boolean translation = field.name.equals("xOffset") || field.name.equals("yOffset") || field.name.equals("zOffset");
            boolean drawing = field.name.equals("isDrawing");
            boolean sprites = field.name.equals("quadSprites");
            boolean index = field.name.equals("vertexFormatIndex");
            if (!translation && !drawing && !sprites && !index && !field.name.equals("noColor")) continue;
            if (sprites ? !field.desc.startsWith("[") : !field.desc.equals(translation ? "D" : index ? "I" : "Z")) return false;
            if (!sprites) found++;
            out.add(new VarInsnNode(ALOAD, 0));
            out.add(new FieldInsnNode(GETFIELD, WR, field.name, field.desc));
            if (translation) {
                out.add(new InsnNode(DCONST_0));
                out.add(new InsnNode(DCMPL));
            }
            out.add(new JumpInsnNode(sprites ? IFNONNULL : drawing ? IFEQ : IFNE, reject));
        }
        if (found != 6) return false;
        // Reuse OptiFine's actual shader predicate if the builder contains shader hooks.
        MethodInsnNode shaders = null;
        boolean shaderCalls = false;
        for (MethodNode method : node.methods) {
            if (method.name.equals(guard.name)) return false;
            for (AbstractInsnNode i : method.instructions.toArray()) {
                if (!(i instanceof MethodInsnNode)) continue;
                MethodInsnNode call = (MethodInsnNode)i;
                if (call.owner.endsWith("/SVertexBuilder")) shaderCalls = true;
                if (i.getOpcode() == INVOKESTATIC && "isShaders".equals(call.name) && "()Z".equals(call.desc)) shaders = call;
            }
        }
        if (shaderCalls && shaders == null) return false;
        if (shaders != null) {
            out.add(shaders.clone(null));
            out.add(new JumpInsnNode(IFNE, reject));
        }
        out.add(new InsnNode(ICONST_1));
        out.add(new InsnNode(IRETURN));
        out.add(reject);
        out.add(new InsnNode(ICONST_0));
        out.add(new InsnNode(IRETURN));
        guard.maxStack = 4;
        guard.maxLocals = 1;
        node.methods.add(guard);
        node.interfaces.add(ACCESS);
        if (quad) ParticleQuadGuard.install(node, shaders);
        return true;
    }

    static boolean patchBillboard(ClassNode node) {
        return patchBillboard(node, false);
    }

    static boolean patchBillboard(ClassNode node, boolean wide) {
        return patchBillboard(node, wide, false);
    }

    static boolean patchBillboard(ClassNode node, boolean wide, boolean quad) {
        for (MethodNode method : node.methods) {
            if (!"renderParticle".equals(method.name) || !method.desc.equals("(" + BUFFER + "Lnet/minecraft/entity/Entity;FFFFFF)V")) continue;
            AbstractInsnNode start = null;
            int vertices = 0;
            for (AbstractInsnNode insn : method.instructions.toArray()) {
                if (!(insn instanceof MethodInsnNode)) continue;
                MethodInsnNode call = (MethodInsnNode)insn;
                if (WRITER.equals(call.owner)) return false;
                if (WR.equals(call.owner) && call.name.equals("pos")) {
                    if (vertices++ == 0) start = call;
                }
            }
            if (vertices != 4) return false;
            while (start != null && !rendererLoad(start)) start = start.getPrevious();
            if (start == null) return false;
            LabelNode original = new LabelNode(), done = new LabelNode();
            InsnList fast = new InsnList();
            int callIndex = 0, loads = 0;
            for (AbstractInsnNode i = start; i != null; i = i.getNext()) {
                int op = i.getOpcode();
                if (op < 0) continue;
                if (op == INVOKEVIRTUAL) {
                    MethodInsnNode call = (MethodInsnNode)i;
                    int step = callIndex++ % NAMES.length;
                    if (!call.owner.equals(WR) || !call.name.equals(NAMES[step]) || !call.desc.equals(DESCS[step])) return false;
                    if (step != 4) continue;
                    fast.add(new MethodInsnNode(INVOKESTATIC, WRITER, "emit", "(" + BUFFER + "DDDDDFFFFII)V", false));
                    if (callIndex == 20) {
                        if (loads != 4) return false;
                        InsnList head = new InsnList();
                        head.add(new VarInsnNode(ALOAD, 1));
                        head.add(new MethodInsnNode(INVOKESTATIC, WRITER, "eligible", "(" + BUFFER + ")Z", false));
                        head.add(new JumpInsnNode(IFEQ, original));
                        if (wide && specialize(fast, method.maxLocals, false)) method.maxLocals += 2;
                        else if (quad && addQuad(head, fast, method.maxLocals, done)) {
                            method.maxLocals += 2;
                            // Up to three previous sets of five floats remain on the stack.
                            method.maxStack = Math.max(20, method.maxStack) + 15;
                        }
                        fast.insert(head);
                        fast.add(new JumpInsnNode(GOTO, done));
                        fast.add(original);
                        method.instructions.insertBefore(start, fast);
                        method.instructions.insert(i, done);
                        method.maxStack = Math.max(20, method.maxStack);
                        return true;
                    }
                } else {
                    // Copy only side-effect-free argument expressions, including the original camera math.
                    if (op != FLOAD && op != ILOAD && op != ALOAD && op != F2D && op != FMUL
                            && op != FADD && op != FSUB && op != GETFIELD) return false;
                    if (rendererLoad(i)) loads++;
                    fast.add(i.clone(null));
                }
            }
        }
        return false;
    }

    private static boolean addQuad(InsnList head, InsnList packed, int slot, LabelNode done) {
        InsnList quad = new InsnList();
        for (AbstractInsnNode insn : packed) quad.add(insn.clone(null));
        if (!specialize(quad, slot, true)) return false;
        LabelNode separate = new LabelNode();
        head.add(new VarInsnNode(ALOAD, 1));
        head.add(new MethodInsnNode(INVOKESTATIC, WRITER, "canCommitQuad", "(" + BUFFER + ")Z", false));
        head.add(new JumpInsnNode(IFEQ, separate));
        head.add(quad);
        head.add(new JumpInsnNode(GOTO, done));
        head.add(separate);
        return true;
    }

    // Operate only on the detached, already validated fast branch. For the standard quad
    // all four colors come from this particle and both light values are unchanged locals.
    private static boolean specialize(InsnList fast, int slot, boolean quad) {
        MethodInsnNode[] emits = new MethodInsnNode[4];
        String[] fields = {"particleRed", "particleGreen", "particleBlue", "particleAlpha"};
        int[] light = new int[2];
        int count = 0, conversions = 0;
        for (AbstractInsnNode i : fast) {
            if (i.getOpcode() == F2D) conversions++;
            if (!(i instanceof MethodInsnNode) || !"emit".equals(((MethodInsnNode)i).name)) continue;
            if (conversions != 5) return false;
            conversions = 0;
            AbstractInsnNode arg = i;
            for (int n = 1; n >= 0; --n) {
                arg = arg.getPrevious();
                if (arg == null || arg.getOpcode() != ILOAD) return false;
                int index = ((VarInsnNode)arg).var;
                if (count != 0 && light[n] != index) return false;
                light[n] = index;
            }
            for (int n = 3; n >= 0; --n) {
                arg = arg.getPrevious();
                if (arg == null || arg.getOpcode() != GETFIELD) return false;
                FieldInsnNode field = (FieldInsnNode)arg;
                if (!FX.equals(field.owner) || !fields[n].equals(field.name) || !"F".equals(field.desc)) return false;
                arg = arg.getPrevious();
                if (arg == null || arg.getOpcode() != ALOAD || ((VarInsnNode)arg).var != 0) return false;
            }
            emits[count++] = (MethodInsnNode)i;
        }
        if (count != 4) return false;
        for (AbstractInsnNode i : fast.toArray()) {
            if (i.getOpcode() == F2D || (quad && i != fast.getFirst() && rendererLoad(i))) fast.remove(i);
        }
        for (MethodInsnNode emit : emits) {
            if (emit == emits[0]) {
                fast.insertBefore(emit, new MethodInsnNode(INVOKESTATIC, WRITER, "colorLight", "(FFFFII)J", false));
                fast.insertBefore(emit, new VarInsnNode(LSTORE, slot));
            } else {
                for (int n = 0; n < 10; ++n) fast.remove(emit.getPrevious());
            }
            if (quad && emit != emits[3]) {
                fast.remove(emit);
            } else {
                fast.insertBefore(emit, new VarInsnNode(LLOAD, slot));
                emit.name = quad ? "emitQuad" : "emitWide";
                emit.desc = "(" + BUFFER + (quad ? "FFFFFFFFFFFFFFFFFFFF" : "FFFFF") + "J)V";
            }
        }
        return true;
    }

    private static boolean rendererLoad(AbstractInsnNode node) {
        return node.getOpcode() == ALOAD && ((VarInsnNode)node).var == 1;
    }
}
