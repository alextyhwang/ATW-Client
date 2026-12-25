package com.atw.rebrand.hook;

import static org.objectweb.asm.Opcodes.*;

import com.atw.rebrand.render.Retina;
import net.weavemc.api.Hook;
import org.jetbrains.annotations.NotNull;
import org.objectweb.asm.tree.*;

/** Puts {@link Retina} between LWJGL 2 and macOS, and tells the game the three things it would get wrong. Only on the Mac. */
public final class RetinaHook extends Hook {
    static final String RETINA = "com/atw/rebrand/render/Retina", WINDOW = "org/lwjgl/opengl/MacOSXDisplay", MOUSE = "org/lwjgl/opengl/MacOSXNativeMouse",
            LINES = "org/lwjgl/opengl/GL11", SCALED = "net/minecraft/client/gui/ScaledResolution";
    /** Lunar's own copy of ScaledResolution, by its name in the pinned jar. Lunar's HUD, the crosshair and the chat are placed with it. */
    static final String LUNAR_SCALED = "com/moonsworth/lunar/client/IIOICIIORRIICOHHOCHCICOHHIRHOO/HRICICROHOHHIHCCIIRHRHCOIIIOCI";
    /** Lunar's crosshair, which has a size of its own and divides it by the GUI scale. */
    static final String LUNAR_CROSSHAIR = "com/moonsworth/lunar/client/ICCOCRICROHCHHOOOOHHRRRCRRIHOC/CCIRCHROCOHOCHICRORRCIRCRRIOHR/IHHORHCROHCIHOCHRIIRRRCICIHHRI/CCIRCHROCOHOCHICRORRCIRCRRIOHR";
    /** The same places of LWJGL for Windows, for a window that pretends. */
    static final String TEST_WINDOW = "org/lwjgl/opengl/WindowsDisplay", TEST_MOUSE = "org/lwjgl/opengl/WindowsMouse";

    public RetinaHook() { super(WINDOW, MOUSE, LINES, SCALED, LUNAR_SCALED, LunarNames.GRAPHICS, LUNAR_CROSSHAIR, CloseHook.GAME, TEST_WINDOW, TEST_MOUSE); }

    @Override public void transform(@NotNull ClassNode node, @NotNull AssemblerConfig cfg) {
        if (!Retina.on()) return;
        boolean pretended = Retina.pretended();
        if ((node.name.equals(TEST_WINDOW) || node.name.equals(TEST_MOUSE)) && !pretended) return;
        if (node.name.startsWith("com/moonsworth/")) {
            if (!lunars(node)) System.out.println("[ATW Rebrand] Lunar's HUD may have the wrong place or size: " + node.name + " is another one");
            return;
        }
        change(node);
        if (node.name.equals(SCALED)) cfg.computeFrames();
    }

    static void change(ClassNode node) {
        for (MethodNode method : node.methods) switch (node.name) {
            case WINDOW, TEST_WINDOW -> window(method);
            case MOUSE, TEST_MOUSE -> mouse(method);
            case LINES -> { if (method.name.equals("glLineWidth") && method.desc.equals("(F)V")) replace(method, 0, FLOAD, "line", "(F)F"); }
            case SCALED -> { if (method.name.equals("<init>") && method.desc.equals("(Lnet/minecraft/client/Minecraft;)V")) scaled(node.name, method); }
            case CloseHook.GAME -> game(method);
            default -> { }
        }
    }

    private static void window(MethodNode method) {
        switch (method.name) {
            case "createWindow" -> {
                InsnList before = new InsnList();
                before.add(call("window", "()V"));
                // createWindow(drawable, mode, parent, x, y)
                for (int at : new int[]{4, 5}) {
                    before.add(new VarInsnNode(ILOAD, at));
                    before.add(new VarInsnNode(ALOAD, 2));
                    before.add(new MethodInsnNode(INVOKEVIRTUAL, "org/lwjgl/opengl/DisplayMode", at == 4 ? "getWidth" : "getHeight", "()I", false));
                    before.add(new InsnNode(at == 4 ? ICONST_1 : ICONST_0));
                    before.add(call("place", "(IIZ)I"));
                    before.add(new VarInsnNode(ISTORE, at));
                }
                method.instructions.insert(before);
                for (AbstractInsnNode insn : method.instructions.toArray()) if (insn.getOpcode() == RETURN) method.instructions.insertBefore(insn, call("opened", "()V"));
            }
            case "setScaleFactor" -> {
                InsnList before = new InsnList();
                before.add(new VarInsnNode(FLOAD, 1));
                before.add(call("screen", "(F)V"));
                method.instructions.insert(before);
            }
            case "getWidth", "getHeight" -> { if (method.desc.equals("()I")) answer(method, IRETURN, "pixels", "(I)I"); }
            case "wasResized" -> answer(method, IRETURN, "resized", "(Z)Z");
            case "getAvailableDisplayModes" -> answer(method, ARETURN, "modes", "([Lorg/lwjgl/opengl/DisplayMode;)[Lorg/lwjgl/opengl/DisplayMode;");
            case "getPixelScaleFactor" -> {
                method.instructions.clear();
                method.tryCatchBlocks.clear();
                method.localVariables = null;
                method.instructions.add(call("scale", "()F"));
                method.instructions.add(new InsnNode(FRETURN));
            }
            default -> { }
        }
    }

    private static void mouse(MethodNode method) {
        switch (method.name) {
            // Both first arguments are the place. How far it moved comes after them and stays.
            case "mouseMoved" -> { for (int at : new int[]{1, 2}) replace(method, at, FLOAD, "mouse", "(F)F"); }
            case "setCursorPosition" -> { for (int at : new int[]{1, 2}) replace(method, at, ILOAD, "point", "(I)I"); }
            // Windows, pretended.
            case "handleMouseMoved" -> { for (int at : new int[]{1, 2}) replace(method, at, ILOAD, "pixels", "(I)I"); }
            default -> { }
        }
    }

    private static void game(MethodNode method) {
        if (method.name.equals("createDisplay") && method.desc.equals("()V")) {
            for (AbstractInsnNode insn : method.instructions.toArray()) if (insn.getOpcode() == RETURN) {
                method.instructions.insertBefore(insn, new VarInsnNode(ALOAD, 0));
                method.instructions.insertBefore(insn, call("made", "(L" + CloseHook.GAME + ";)V"));
            }
        } else if (method.name.equals("checkWindowResize") && method.desc.equals("()V")) {
            for (AbstractInsnNode insn : method.instructions.toArray())
                if (insn instanceof FieldInsnNode field && field.getOpcode() == GETFIELD && field.owner.equals(CloseHook.GAME) && field.name.equals("fullscreen"))
                    method.instructions.insert(insn, call("fullscreen", "(Z)Z"));
        }
    }

    /** After Minecraft has chosen a scale, ours takes its place where it differs. */
    private static void scaled(String owner, MethodNode method) {
        for (AbstractInsnNode insn : method.instructions.toArray()) if (insn.getOpcode() == RETURN) {
            LabelNode same = new LabelNode();
            int scale = method.maxLocals;
            InsnList last = new InsnList();
            for (String size : new String[]{"displayWidth", "displayHeight"}) {
                last.add(new VarInsnNode(ALOAD, 1));
                last.add(new FieldInsnNode(GETFIELD, CloseHook.GAME, size, "I"));
            }
            last.add(new VarInsnNode(ALOAD, 1));
            last.add(new FieldInsnNode(GETFIELD, CloseHook.GAME, "gameSettings", "Lnet/minecraft/client/settings/GameSettings;"));
            last.add(new FieldInsnNode(GETFIELD, "net/minecraft/client/settings/GameSettings", "guiScale", "I"));
            last.add(new VarInsnNode(ALOAD, 1));
            last.add(new MethodInsnNode(INVOKEVIRTUAL, CloseHook.GAME, "isUnicode", "()Z", false));
            last.add(call("gui", "(IIIZ)I"));
            last.add(new InsnNode(DUP));
            last.add(new VarInsnNode(ISTORE, scale));
            last.add(new JumpInsnNode(IFEQ, same));
            last.add(new VarInsnNode(ALOAD, 0));
            last.add(new VarInsnNode(ILOAD, scale));
            last.add(new FieldInsnNode(PUTFIELD, owner, "scaleFactor", "I"));
            for (String way : new String[]{"Width", "Height"}) {
                last.add(new VarInsnNode(ALOAD, 0));
                last.add(new VarInsnNode(ALOAD, 1));
                last.add(new FieldInsnNode(GETFIELD, CloseHook.GAME, "display" + way, "I"));
                last.add(new InsnNode(I2D));
                last.add(new VarInsnNode(ILOAD, scale));
                last.add(new InsnNode(I2D));
                last.add(new InsnNode(DDIV));
                last.add(new FieldInsnNode(PUTFIELD, owner, "scaled" + way + "D", "D"));
                last.add(new VarInsnNode(ALOAD, 0));
                last.add(new VarInsnNode(ALOAD, 0));
                last.add(new FieldInsnNode(GETFIELD, owner, "scaled" + way + "D", "D"));
                last.add(new MethodInsnNode(INVOKESTATIC, "java/lang/Math", "ceil", "(D)D", false));
                last.add(new InsnNode(D2I));
                last.add(new FieldInsnNode(PUTFIELD, owner, "scaled" + way, "I"));
            }
            last.add(same);
            method.instructions.insertBefore(insn, last);
        }
    }

    /** False if one of Lunar's three classes does not look as it does in the pinned jar. */
    static boolean lunars(ClassNode node) {
        return node.name.equals(LUNAR_SCALED) ? lunar(node) : points(node, node.name.equals(LunarNames.GRAPHICS) ? TABLESWITCH : PUTFIELD) == 1;
    }

    /** Lunar asks for the wanted scale once, and then counts up to it as Minecraft does. */
    static boolean lunar(ClassNode node) {
        int asked = 0;
        for (MethodNode method : node.methods) if (method.name.equals("<init>")) for (AbstractInsnNode insn : method.instructions.toArray())
            if (insn instanceof MethodInsnNode call && call.name.equals("bridge$getGuiScale") && call.desc.equals("()I")) {
                method.instructions.insert(insn, call("lunar", "(I)I"));
                asked++;
            }
        return asked == 1;
    }

    /**
     * Where Lunar needs the scale in points: a table for the scales 1 to 4 that keeps its HUD at one size, and the size of its crosshair. What comes right after
     * its question tells these from the many places that want real pixels.
     */
    private static int points(ClassNode node, int next) {
        int found = 0;
        for (MethodNode method : node.methods) for (AbstractInsnNode insn : method.instructions.toArray())
            if (insn instanceof MethodInsnNode call && call.owner.equals(LUNAR_SCALED) && call.desc.equals("()I") && call.getNext() != null && call.getNext().getOpcode() == next) {
                method.instructions.insert(insn, call("points", "(I)I"));
                found++;
            }
        return found;
    }

    private static void replace(MethodNode method, int at, int load, String name, String desc) {
        InsnList before = new InsnList();
        before.add(new VarInsnNode(load, at));
        before.add(call(name, desc));
        before.add(new VarInsnNode(load == FLOAD ? FSTORE : ISTORE, at));
        method.instructions.insert(before);
    }

    private static void answer(MethodNode method, int end, String name, String desc) {
        for (AbstractInsnNode insn : method.instructions.toArray()) if (insn.getOpcode() == end) method.instructions.insertBefore(insn, call(name, desc));
    }

    private static MethodInsnNode call(String name, String desc) { return new MethodInsnNode(INVOKESTATIC, RETINA, name, desc, false); }
}
