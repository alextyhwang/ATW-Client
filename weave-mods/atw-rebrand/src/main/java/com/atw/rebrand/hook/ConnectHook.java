package com.atw.rebrand.hook;

import static org.objectweb.asm.Opcodes.*;

import com.atw.rebrand.ATWRebrand;
import net.weavemc.api.Hook;
import org.jetbrains.annotations.NotNull;
import org.objectweb.asm.tree.*;

/** Puts {@link com.atw.rebrand.connect.Connecting} into the connecting screen, its thread and what they call. */
public final class ConnectHook extends Hook {
    private static final String CLIENT = "net/minecraft/client/", SCREEN = CLIENT + "gui/GuiScreen", CONNECTING = CLIENT + "multiplayer/GuiConnecting", THREAD = CONNECTING + "$1",
            ADDRESS = CLIENT + "multiplayer/ServerAddress", PLAY = CLIENT + "network/NetHandlerPlayClient", MANAGER = "net/minecraft/network/NetworkManager", ONCE = "net/minecraft/util/LazyLoadBase",
            OURS = "com/atw/rebrand/connect/Connecting", TARGET = OURS + "$Target", FUTURE = "io/netty/channel/ChannelFuture";

    public ConnectHook() { super(CONNECTING, THREAD, ADDRESS, PLAY, MANAGER, ONCE); }

    @Override public void transform(@NotNull ClassNode node, @NotNull AssemblerConfig cfg) {
        int done, wanted;
        switch (node.name) {
            case CONNECTING: done = screen(node); wanted = 6; break;
            case THREAD: done = thread(node); wanted = 4; break;
            case ADDRESS: done = address(node); wanted = 1; break;
            case PLAY: done = play(node); wanted = 1; break;
            case ONCE: done = once(node); wanted = 1; break;
            default: done = manager(node); wanted = 1;
        }
        if (done != wanted) ATWRebrand.log("Cancelling a connection: " + done + " of " + wanted + " places found in " + node.name);
        cfg.computeFrames();
    }

    private static int screen(ClassNode node) {
        int done = 0;
        for (FieldNode field : node.fields) if (field.name.equals("previousGuiScreen")) field.access &= ~ACC_FINAL;
        for (MethodNode method : node.methods) {
            InsnList code = new InsnList();
            switch (method.name + method.desc) {
                case "<init>(L" + SCREEN + ";L" + CLIENT + "Minecraft;L" + CLIENT + "multiplayer/ServerData;)V":
                    for (AbstractInsnNode insn : method.instructions.toArray())
                        if (insn instanceof MethodInsnNode && ((MethodInsnNode) insn).owner.equals(ADDRESS) && ((MethodInsnNode) insn).name.equals("fromString")) {
                            method.instructions.set(insn, ours("address", "(Ljava/lang/String;)L" + ADDRESS + ";"));
                            done++;
                        }
                    continue;
                case "connect(Ljava/lang/String;I)V":
                    code.add(new VarInsnNode(ALOAD, 0));
                    code.add(ours("started", "(L" + CONNECTING + ";)V"));
                    code.add(new VarInsnNode(ALOAD, 0));
                    before(code);
                    code.add(ours("parent", "(L" + SCREEN + ";)L" + SCREEN + ";"));
                    code.add(new FieldInsnNode(PUTFIELD, CONNECTING, "previousGuiScreen", "L" + SCREEN + ";"));
                    break;
                case "updateScreen()V":
                    code.add(new VarInsnNode(ALOAD, 0));
                    before(code);
                    code.add(new VarInsnNode(ALOAD, 0));
                    code.add(new FieldInsnNode(GETFIELD, CONNECTING, "networkManager", "L" + MANAGER + ";"));
                    code.add(ours("tick", "(L" + CONNECTING + ";L" + SCREEN + ";L" + MANAGER + ";)Z"));
                    returnIfTrue(code, false);
                    break;
                case "keyTyped(CI)V":
                    code.add(new VarInsnNode(ALOAD, 0));
                    before(code);
                    code.add(new VarInsnNode(ILOAD, 2));
                    code.add(ours("typed", "(L" + CONNECTING + ";L" + SCREEN + ";I)Z"));
                    returnIfTrue(code, true);
                    break;
                case "actionPerformed(L" + CLIENT + "gui/GuiButton;)V":
                    // Before Lunar's own check at the start, which drops the press.
                    code.add(new VarInsnNode(ALOAD, 0));
                    before(code);
                    code.add(new VarInsnNode(ALOAD, 1));
                    code.add(ours("pressed", "(L" + CONNECTING + ";L" + SCREEN + ";L" + CLIENT + "gui/GuiButton;)Z"));
                    returnIfTrue(code, true);
                    break;
                case "drawScreen(IIF)V":
                    for (AbstractInsnNode insn : method.instructions.toArray()) if (insn.getOpcode() == RETURN) {
                        InsnList line = new InsnList();
                        line.add(new VarInsnNode(ALOAD, 0));
                        line.add(ours("draw", "(L" + CONNECTING + ";)V"));
                        method.instructions.insertBefore(insn, line);
                    }
                    break;
                default: continue;
            }
            method.instructions.insert(code);
            done++;
        }
        return done;
    }

    /** The thread that looks the name up, connects and says hello. */
    private static int thread(ClassNode node) {
        String host = null, port = null, screen = null;
        for (FieldNode field : node.fields) {
            if (field.desc.equals("Ljava/lang/String;")) host = field.name;
            else if (field.desc.equals("I")) port = field.name;
            else if (field.desc.equals("L" + CONNECTING + ";")) screen = field.name;
            else continue;
            field.access &= ~ACC_FINAL;
        }
        if (host == null || port == null || screen == null) return 0;
        int done = 0;
        for (MethodNode method : node.methods) {
            if (!method.name.equals("run") || !method.desc.equals("()V")) continue;
            java.util.Set<LabelNode> handlers = new java.util.LinkedHashSet<>();
            for (TryCatchBlockNode block : method.tryCatchBlocks)
                if ("java/net/UnknownHostException".equals(block.type) || "java/lang/Exception".equals(block.type)) handlers.add(block.handler);
            for (LabelNode handler : handlers) {
                AbstractInsnNode first = handler;
                while (first.getOpcode() < 0) first = first.getNext();
                InsnList code = new InsnList();
                LabelNode original = new LabelNode();
                int error = method.maxLocals;
                code.add(new VarInsnNode(ASTORE, error));
                code.add(field(screen, "L" + CONNECTING + ";"));
                code.add(field(screen, "L" + CONNECTING + ";"));
                code.add(new MethodInsnNode(INVOKESTATIC, CONNECTING, "access$200", "(L" + CONNECTING + ";)L" + SCREEN + ";", false));
                code.add(new VarInsnNode(ALOAD, error));
                code.add(field(host, "Ljava/lang/String;"));
                code.add(field(port, "I"));
                code.add(ours("failed", "(L" + CONNECTING + ";L" + SCREEN + ";Ljava/lang/Throwable;Ljava/lang/String;I)Z"));
                code.add(new JumpInsnNode(IFEQ, original));
                code.add(new InsnNode(RETURN));
                code.add(original);
                code.add(new VarInsnNode(ALOAD, error));
                method.instructions.insertBefore(first, code);
                done++;
            }
            for (AbstractInsnNode insn : method.instructions.toArray()) {
                if (insn.getOpcode() != INVOKESTATIC || !((MethodInsnNode) insn).owner.equals(CONNECTING) || !((MethodInsnNode) insn).desc.equals("(L" + CONNECTING + ";L" + MANAGER + ";)L" + MANAGER + ";")) continue;
                // networkManager = the new connection; the value itself is thrown away right after.
                InsnList code = new InsnList();
                LabelNode wanted = new LabelNode();
                code.add(new InsnNode(DUP));
                code.add(field(screen, "L" + CONNECTING + ";"));
                code.add(new InsnNode(SWAP));
                code.add(ours("connected", "(L" + CONNECTING + ";L" + MANAGER + ";)Z"));
                code.add(new JumpInsnNode(IFNE, wanted));
                code.add(new InsnNode(POP));
                code.add(new InsnNode(RETURN));
                code.add(wanted);
                method.instructions.insert(insn, code);
                done++;
            }
            InsnList code = new InsnList();
            LabelNode go = new LabelNode();
            int target = method.maxLocals + 1;
            code.add(field(screen, "L" + CONNECTING + ";"));
            code.add(field(host, "Ljava/lang/String;"));
            code.add(field(port, "I"));
            code.add(ours("begin", "(L" + CONNECTING + ";Ljava/lang/String;I)L" + TARGET + ";"));
            code.add(new VarInsnNode(ASTORE, target));
            code.add(new VarInsnNode(ALOAD, target));
            code.add(new JumpInsnNode(IFNONNULL, go));
            code.add(new InsnNode(RETURN));
            code.add(go);
            for (String part : new String[] {"host", "port"}) {
                String desc = part.equals("host") ? "Ljava/lang/String;" : "I";
                code.add(new VarInsnNode(ALOAD, 0));
                code.add(new VarInsnNode(ALOAD, target));
                code.add(new FieldInsnNode(GETFIELD, TARGET, part, desc));
                code.add(new FieldInsnNode(PUTFIELD, THREAD, part.equals("host") ? host : port, desc));
            }
            method.instructions.insert(code);
            method.maxLocals += 2;
            done++;
        }
        return done;
    }

    /** The SRV lookup, which the screen's constructor would otherwise wait for. */
    private static int address(ClassNode node) {
        for (MethodNode method : node.methods) {
            if (!method.desc.equals("(Ljava/lang/String;)[Ljava/lang/String;")) continue;
            InsnList code = new InsnList();
            LabelNode ask = new LabelNode();
            int answer = method.maxLocals++;
            code.add(new VarInsnNode(ALOAD, 0));
            code.add(ours("unasked", "(Ljava/lang/String;)[Ljava/lang/String;"));
            code.add(new VarInsnNode(ASTORE, answer));
            code.add(new VarInsnNode(ALOAD, answer));
            code.add(new JumpInsnNode(IFNULL, ask));
            code.add(new VarInsnNode(ALOAD, answer));
            code.add(new InsnNode(ARETURN));
            code.add(ask);
            method.instructions.insert(code);
            return 1;
        }
        return 0;
    }

    /** The first packet of a world, once it is on the client thread. */
    private static int play(ClassNode node) {
        for (MethodNode method : node.methods) {
            if (!method.name.equals("handleJoinGame")) continue;
            for (AbstractInsnNode insn : method.instructions.toArray()) {
                if (insn.getOpcode() != INVOKESTATIC || !((MethodInsnNode) insn).name.equals("checkThreadAndEnqueue")) continue;
                InsnList code = new InsnList();
                LabelNode wanted = new LabelNode();
                code.add(new VarInsnNode(ALOAD, 0));
                code.add(new FieldInsnNode(GETFIELD, PLAY, "netManager", "L" + MANAGER + ";"));
                code.add(ours("joined", "(L" + MANAGER + ";)Z"));
                code.add(new JumpInsnNode(IFNE, wanted));
                code.add(new InsnNode(RETURN));
                code.add(wanted);
                method.instructions.insert(insn, code);
                return 1;
            }
        }
        return 0;
    }

    /** The network threads are made on first use. Of two that ask at once, as a ping and a join right after the start, one would get nothing. */
    private static int once(ClassNode node) {
        for (MethodNode method : node.methods) if (method.name.equals("getValue")) { method.access |= ACC_SYNCHRONIZED; return 1; }
        return 0;
    }

    private static int manager(ClassNode node) {
        for (MethodNode method : node.methods) {
            if (!method.name.equals("createNetworkManagerAndConnect")) continue;
            for (AbstractInsnNode insn : method.instructions.toArray())
                if (insn instanceof MethodInsnNode && ((MethodInsnNode) insn).name.equals("syncUninterruptibly")) {
                    method.instructions.set(insn, ours("await", "(L" + FUTURE + ";)L" + FUTURE + ";"));
                    return 1;
                }
        }
        return 0;
    }

    private static void before(InsnList code) {
        code.add(new VarInsnNode(ALOAD, 0));
        code.add(new FieldInsnNode(GETFIELD, CONNECTING, "previousGuiScreen", "L" + SCREEN + ";"));
    }

    private static InsnList field(String name, String desc) {
        InsnList code = new InsnList();
        code.add(new VarInsnNode(ALOAD, 0));
        code.add(new FieldInsnNode(GETFIELD, THREAD, name, desc));
        return code;
    }

    private static MethodInsnNode ours(String name, String desc) { return new MethodInsnNode(INVOKESTATIC, OURS, name, desc, false); }

    /** Returns when the call before it said so; with {@code cancelled} Minecraft's own flag is set as well. */
    private static void returnIfTrue(InsnList code, boolean cancelled) {
        LabelNode original = new LabelNode();
        code.add(new JumpInsnNode(IFEQ, original));
        if (cancelled) {
            code.add(new VarInsnNode(ALOAD, 0));
            code.add(new InsnNode(ICONST_1));
            code.add(new FieldInsnNode(PUTFIELD, CONNECTING, "cancel", "Z"));
        }
        code.add(new InsnNode(RETURN));
        code.add(original);
    }
}
