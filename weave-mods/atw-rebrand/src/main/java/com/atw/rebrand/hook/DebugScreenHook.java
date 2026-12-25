package com.atw.rebrand.hook;

import static org.objectweb.asm.Opcodes.*;

import com.atw.rebrand.skin.Version;
import net.weavemc.api.Hook;
import org.jetbrains.annotations.NotNull;
import org.objectweb.asm.tree.*;

/**
 * F3, crash reports and what a server is told name the client the player started. The name is written into the classes once, so it costs nothing in a frame.
 * ClientBrandRetriever itself stays Lunar's, for Lunar's own parts.
 */
public final class DebugScreenHook extends Hook {
    static final String F3 = "net/minecraft/client/gui/GuiOverlayDebug", RETRIEVER = "net/minecraft/client/ClientBrandRetriever", SERVER = "net/minecraft/client/network/NetHandlerPlayClient";
    private static final String THEIRS = "[LC Async Resources]", OURS = "[Async Resources]";

    /** The next two are the "Is Modded" lines of a crash report, in the game and in its own world. The network's sends the name to a server. */
    public DebugScreenHook() { super(F3, SERVER, "net/minecraft/client/Minecraft$2", "net/minecraft/server/integrated/IntegratedServer$2", LunarNames.ASYNC_RESOURCES); }

    @Override public void transform(@NotNull ClassNode node, @NotNull AssemblerConfig cfg) {
        for (MethodNode method : node.methods) for (AbstractInsnNode insn : method.instructions.toArray()) {
            if (insn instanceof InvokeDynamicInsnNode) theirs((InvokeDynamicInsnNode) insn);
            if (!(insn instanceof MethodInsnNode)) continue;
            MethodInsnNode call = (MethodInsnNode) insn;
            if (call.owner.equals(RETRIEVER) && call.name.equals("getClientModName")) method.instructions.set(call, new LdcInsnNode(node.name.equals(SERVER) ? Version.BRAND : Version.NAME));
            // "Shader: minecraft:shaders/post/lunar_motionblur.json"
            else if (node.name.equals(F3) && call.name.equals("getShaderGroupName") && call.desc.equals("()Ljava/lang/String;"))
                method.instructions.insert(call, new MethodInsnNode(INVOKESTATIC, "com/atw/rebrand/skin/Version", "shader", "(Ljava/lang/String;)Ljava/lang/String;", false));
        }
    }

    private static void theirs(InvokeDynamicInsnNode joined) {
        for (int i = 0; i < joined.bsmArgs.length; i++)
            if (joined.bsmArgs[i] instanceof String && ((String) joined.bsmArgs[i]).startsWith(THEIRS)) joined.bsmArgs[i] = OURS + ((String) joined.bsmArgs[i]).substring(THEIRS.length());
    }
}
