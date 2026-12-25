package com.atw.renderboost.hook;

import com.atw.renderboost.terrain.RegionCopies;
import net.weavemc.api.Hook;
import org.jetbrains.annotations.NotNull;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;

/** Lets OptiFine's Render Regions work where ARB_copy_buffer is missing ({@link RegionCopies}). OptiFine hears a yes only when its regions really ask us, so another OptiFine draws as before. */
public final class RegionCopyHook extends Hook {
    static final String GL = "net/minecraft/client/renderer/OpenGlHelper", REGION = "net/optifine/render/VboRegion", OPTION = "net/optifine/Config";
    private static final String OURS = "com/atw/renderboost/terrain/RegionCopies", CAPS = "org/lwjgl/opengl/ContextCapabilities";
    private static final int BINDS = 12, COPIES = 2;

    public RegionCopyHook() { super(GL, REGION, OPTION); }

    @Override public void transform(@NotNull ClassNode node, @NotNull AssemblerConfig cfg) {
        if (OPTION.equals(node.name)) {
            if (RegionCopies.asks() && !option(node)) System.out.println("[ATW Render Boost] Render Regions left as they are: another OptiFine");
            return;
        }
        if (!RegionCopies.wanted()) return;
        boolean done = GL.equals(node.name) ? asked(node) : moves(node);
        if (!done) System.out.println("[ATW Render Boost] Render Regions left as they are: " + node.name + " is another one");
    }

    static boolean option(ClassNode node) {
        for (MethodNode method : node.methods) if (method.name.equals("isRenderRegions") && method.desc.equals("()Z"))
            for (AbstractInsnNode insn : method.instructions.toArray()) if (insn.getOpcode() == Opcodes.IRETURN) {
                method.instructions.insertBefore(insn, new FieldInsnNode(Opcodes.GETSTATIC, GL, "vboRegions", "Z"));
                method.instructions.insertBefore(insn, new MethodInsnNode(Opcodes.INVOKESTATIC, OURS, "regions", "(ZZ)Z", false));
                return true;
            }
        return false;
    }

    /** OptiFine asks for the extension once, where it decides about regions. */
    static boolean asked(ClassNode node) {
        FieldInsnNode found = null;
        for (MethodNode method : node.methods) if (method.name.equals("initializeTextures") && method.desc.equals("()V"))
            for (AbstractInsnNode insn : method.instructions.toArray()) {
                if (!(insn instanceof FieldInsnNode)) continue;
                FieldInsnNode field = (FieldInsnNode) insn;
                if (!field.owner.equals(CAPS) || !field.name.equals("GL_ARB_copy_buffer")) continue;
                if (found != null) return false;
                found = field;
                method.instructions.insert(insn, new MethodInsnNode(Opcodes.INVOKESTATIC, OURS, "supported", "(Z)Z", false));
            }
        return found != null;
    }

    static boolean moves(ClassNode node) {
        int binds = 0, copies = 0;
        for (int pass = 0; pass < 2; pass++) {
            for (MethodNode method : node.methods) for (AbstractInsnNode insn : method.instructions.toArray()) {
                if (insn.getOpcode() != Opcodes.INVOKESTATIC) continue;
                MethodInsnNode call = (MethodInsnNode) insn;
                boolean bind = call.name.equals("glBindBuffer") && call.desc.equals("(II)V"), copy = call.name.equals("glCopyBufferSubData") && call.desc.equals("(IIJJJ)V");
                if (!call.owner.equals(GL) || !bind && !copy) continue;
                if (pass == 0) { if (bind) binds++; else copies++; continue; }
                call.owner = OURS;
                call.name = bind ? "bind" : "copy";
            }
            if (binds != BINDS || copies != COPIES) return false;
        }
        node.fields.add(new FieldNode(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC | Opcodes.ACC_FINAL | Opcodes.ACC_SYNTHETIC, RegionCopies.MARK, "Z", null, null));
        return true;
    }
}
