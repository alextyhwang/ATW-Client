package com.atw.rebrand.hook;

import static com.atw.rebrand.hook.LunarNames.*;
import static org.objectweb.asm.Opcodes.*;

import com.atw.rebrand.ATWRebrand;
import net.weavemc.api.Hook;
import org.jetbrains.annotations.NotNull;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.*;

/** Restyles Lunar's shared buttons and lays out its main menu. Click handlers are untouched. */
public final class LunarMenuHook extends Hook {
    private static final String BUTTONS = "com/atw/rebrand/skin/LunarButtons", MENU = "com/atw/rebrand/skin/MainMenu",
            SHAPES = "com/atw/rebrand/skin/MenuShapes", MODS = "com/atw/rebrand/skin/ModsWindow";
    private static final java.util.Set<String> LOGO_CHANNELS = java.util.Set.of("RCRHIRICOOCOCICRHCORRORIOIOCCI",
            "IOORHRHCHICICRCORIHCHCCRICOIRO", "OCHCIHIHHCHHRCORRCROOOORCOHHRH");
    private static final String TRANSLATE_DESC = "(Ljava/lang/String;[Ljava/lang/Object;)Ljava/lang/String;";

    public LunarMenuHook() { super(TEXT_BUTTON, ICON_BUTTON, MAIN_MENU, GRAPHICS, FONT, MENU_BASE,
            TEXT_FIELD, HUD_SCREEN, LOGO, HEADER, ACCOUNT, LOADING, WINDOW, SLIDER, SWITCH_OPTION, ARROW, LOGIN, GAME_SIDE, FIELD_KEYS); }

    @Override public void transform(@NotNull ClassNode node, @NotNull AssemblerConfig cfg) {
        boolean changed = node.name.equals(TEXT_BUTTON) ? textButton(node)
                : node.name.equals(ICON_BUTTON) ? iconButton(node)
                : node.name.equals(GRAPHICS) ? shapes(node)
                : node.name.equals(FONT) ? font(node)
                : node.name.equals(MENU_BASE) ? menuBase(node)
                : node.name.equals(ACCOUNT) ? account(node)
                : node.name.equals(LOADING) ? loading(node)
                : node.name.equals(WINDOW) ? window(node)
                : node.name.equals(SLIDER) ? slider(node)
                : node.name.equals(HUD_SCREEN) ? editor(node)
                : node.name.equals(SWITCH_OPTION) ? loose(node, null)
                : node.name.equals(ARROW) ? loose(node, "getResource")
                : node.name.equals(LOGIN) ? login(node)
                : node.name.equals(GAME_SIDE) ? escape(node)
                : node.name.equals(TEXT_FIELD) ? textField(node)
                : node.name.equals(FIELD_KEYS) ? fieldKeys(node)
                : node.name.equals(LOGO) || node.name.equals(HEADER) ? mark(node)
                : node.name.equals(MAIN_MENU) && mainMenu(node);
        if (changed) cfg.computeFrames();
        else {
            ATWRebrand.log("Menu style skipped an unfamiliar class: " + node.name);
            // One of the menus would then be Lunar's, so Gate opens the plain one.
            if (java.util.Set.of(MAIN_MENU, MENU_BASE, HUD_SCREEN, WINDOW, TEXT_BUTTON, ICON_BUTTON).contains(node.name)) System.setProperty("atw.unfamiliar", node.name);
        }
    }

    private static boolean textButton(ClassNode node) {
        MethodNode draw = drawMethod(node);
        MethodInsnNode translate = null;
        if (draw == null || !hasFields(node, "text", "active", TEXT_CENTER_ICON, TEXT_SIDE_ICON, TEXT_EDITING)) return false;
        for (AbstractInsnNode insn : draw.instructions.toArray())
            if (insn instanceof MethodInsnNode && ((MethodInsnNode) insn).desc.equals(TRANSLATE_DESC)) translate = (MethodInsnNode) insn;
        MethodInsnNode panel = panelCall(draw);
        if (translate == null || panel == null) return false;

        InsnList code = new InsnList();
        LabelNode special = new LabelNode(), plain = new LabelNode(), ready = new LabelNode(), original = new LabelNode();
        code.add(new VarInsnNode(ALOAD, 0));
        bounds(code, node.name);
        code.add(new VarInsnNode(ALOAD, 0));
        code.add(field(node, "text"));
        code.add(new InsnNode(ICONST_0));
        code.add(new TypeInsnNode(ANEWARRAY, "java/lang/Object"));
        // translate is an instance call: this, key, arguments.
        InsnList self = new InsnList();
        self.add(new VarInsnNode(ALOAD, 0));
        code.insertBefore(code.get(code.size() - 4), self);
        code.add(translate.clone(java.util.Map.of()));
        hovered(code, node.name);
        code.add(new VarInsnNode(ALOAD, 0));
        code.add(field(node, "active"));
        for (String icon : new String[]{TEXT_CENTER_ICON, TEXT_SIDE_ICON}) {
            code.add(new VarInsnNode(ALOAD, 0));
            code.add(field(node, icon));
            code.add(new JumpInsnNode(IFNONNULL, special));
        }
        code.add(new VarInsnNode(ALOAD, 0));
        code.add(field(node, TEXT_EDITING));
        code.add(new JumpInsnNode(IFEQ, plain));
        code.add(special);
        code.add(new InsnNode(ICONST_1));
        code.add(new JumpInsnNode(GOTO, ready));
        code.add(plain);
        code.add(new InsnNode(ICONST_0));
        code.add(ready);
        code.add(new MethodInsnNode(INVOKESTATIC, BUTTONS, "text", "(Ljava/lang/Object;FFFFLjava/lang/String;ZZZ)Z", false));
        code.add(new JumpInsnNode(IFEQ, original));
        // Keep Lunar's tooltip, which it draws between the panel and the label.
        tooltip(code, node.name, draw.desc);
        code.add(new InsnNode(RETURN));
        code.add(original);
        draw.instructions.insert(code);
        replacePanel(panel);
        return true;
    }

    private static boolean iconButton(ClassNode node) {
        MethodNode draw = drawMethod(node);
        MethodInsnNode panel = draw == null ? null : panelCall(draw);
        if (panel == null) return false;
        InsnList code = new InsnList();
        LabelNode original = new LabelNode();
        code.add(new VarInsnNode(ALOAD, 0));
        bounds(code, node.name);
        hovered(code, node.name);
        code.add(new MethodInsnNode(INVOKESTATIC, BUTTONS, "custom", "(Ljava/lang/Object;FFFFZ)Z", false));
        code.add(new JumpInsnNode(IFEQ, original));
        code.add(new InsnNode(RETURN));
        code.add(original);
        draw.instructions.insert(code);
        replacePanel(panel);
        return true;
    }

    private static boolean mainMenu(ClassNode node) {
        MethodNode init = method(node, "init", "()V"), logo = method(node, SHOW_LOGO, "()Z"), overlay = null, constructor = method(node, "<init>", "()V");
        for (MethodNode m : node.methods)
            if (m.name.equals(MENU_OVERLAY) && m.desc.startsWith("(L") && m.desc.endsWith(";FF)V")) overlay = m;
        FieldInsnNode promotions = null;
        if (constructor != null) for (AbstractInsnNode insn : constructor.instructions.toArray())
            if (insn.getOpcode() == GETSTATIC && ((FieldInsnNode) insn).name.equals(PROMOTIONS)) promotions = (FieldInsnNode) insn;
        if (init == null || logo == null || overlay == null || promotions == null
                || !promotions.desc.equals("Ljava/util/List;")
                || !hasFields(node, SINGLEPLAYER, MULTIPLAYER, STORE)) return false;

        // Seasonal themes keep their background but add no controls, such as December's music player.
        for (AbstractInsnNode insn : constructor.instructions.toArray())
            if (insn instanceof MethodInsnNode && ((MethodInsnNode) insn).desc.equals("(Ljava/util/List;)V") && insn.getOpcode() != INVOKESPECIAL)
                // Lunar still positions these controls, so it gets to create them, in a list nothing draws.
                constructor.instructions.insertBefore(insn, unusedList());
        beforeReturns(init, "layout");
        for (AbstractInsnNode insn : overlay.instructions.toArray()) {
            if (insn.getOpcode() != INVOKEINTERFACE || !((MethodInsnNode) insn).desc.endsWith(";FFFF)V")) continue;
            // The matching drawing call: theme, matrix and four numbers.
            overlay.instructions.insertBefore(insn, new InsnNode(POP2));
            overlay.instructions.insertBefore(insn, new InsnNode(POP2));
            overlay.instructions.set(insn, new InsnNode(POP2));
        }
        beforeReturns(overlay, "title");
        // Lunar's logo and its LUNAR CLIENT text both ask this method.
        logo.instructions.clear();
        logo.tryCatchBlocks.clear();
        if (logo.localVariables != null) logo.localVariables.clear();
        logo.instructions.add(new InsnNode(ICONST_0));
        logo.instructions.add(new InsnNode(IRETURN));
        // Blog, trailer and event cards come from this list.
        constructor.instructions.set(promotions, new MethodInsnNode(INVOKESTATIC, "java/util/Collections", "emptyList", "()Ljava/util/List;", false));
        return true;
    }

    /** Shared rectangles. The replacements act only while a Lunar menu is being drawn. */
    private static boolean shapes(ClassNode node) {
        MethodNode screen = null;
        int restyled = 0;
        for (MethodNode m : node.methods) {
            if (m.name.equals(PANEL) && m.desc.startsWith("(L") && m.desc.endsWith(";IIF)V") && (m.access & ACC_STATIC) == 0) screen = m;
            if ((m.access & ACC_STATIC) == 0 || !m.desc.startsWith("(L")) continue;
            String shape = m.desc.substring(m.desc.indexOf(';') + 1), call = null;
            if (shape.equals("FFFFFIII)V") && m.name.equals(PANEL)) call = "box";
            else if (shape.equals("FFFFFI)V") && m.name.equals(FILL)) call = "fill";
            else if (shape.equals("FFFFFI)V") && m.name.equals(OUTLINE)) call = "outline";
            else if (shape.equals("FFFFFIZZZZ)V") && m.name.equals(CORNER_FILL)) call = "cornerFill";
            else if (shape.equals("FFFFFIZZZZ)V") && m.name.equals(PANEL)) call = "cornerOutline";
            if (call == null) continue;
            InsnList code = new InsnList();
            Type[] types = Type.getArgumentTypes(m.desc);
            for (int i = 1; i < types.length && i < 9; i++) if (types[i] != Type.BOOLEAN_TYPE) code.add(new VarInsnNode(types[i].getOpcode(ILOAD), i));
            String desc = "(" + shape.substring(0, shape.indexOf(')')).replace("Z", "") + ")Z";
            LabelNode original = new LabelNode();
            code.add(new MethodInsnNode(INVOKESTATIC, SHAPES, call, desc, false));
            code.add(new JumpInsnNode(IFEQ, original));
            code.add(new InsnNode(RETURN));
            code.add(original);
            m.instructions.insert(code);
            restyled++;
        }
        MethodNode clip = method(node, PUSH_CLIP, "(IIIIFI)V");
        if (screen == null || restyled != 5 || clip == null) return false;
        InsnList own = new InsnList();
        for (int i = 0; i < 4; i++) own.add(new VarInsnNode(ILOAD, i));
        ask(clip, own, MODS, "clip", "(IIII)Z", new InsnNode(RETURN));
        // The wordmark in the mods window: true would tint it with Lunar's logo color.
        for (MethodNode m : node.methods) if (m.name.equals(HEADER_MARK) && m.desc.startsWith("(L") && m.desc.endsWith(";FFZ)V")) {
            m.instructions.insert(new VarInsnNode(ISTORE, 3));
            m.instructions.insert(new InsnNode(ICONST_0));
        }
        screen.instructions.insert(new MethodInsnNode(INVOKESTATIC, SHAPES, "menuStarts", "()V", false));
        for (AbstractInsnNode insn : screen.instructions.toArray())
            if (insn.getOpcode() == RETURN)
                screen.instructions.insertBefore(insn, new MethodInsnNode(INVOKESTATIC, SHAPES, "menuEnds", "()V", false));
        return true;
    }

    /** The ATW mark stays white instead of taking Lunar's separate logo color. */
    private static boolean mark(ClassNode node) {
        int changed = 0;
        for (MethodNode m : node.methods) for (AbstractInsnNode insn : m.instructions.toArray()) {
            if (insn.getOpcode() == INVOKEVIRTUAL && ((MethodInsnNode) insn).desc.equals("(F)F")
                    && LOGO_CHANNELS.contains(((MethodInsnNode) insn).name)) {
                m.instructions.set(insn, new MethodInsnNode(INVOKESTATIC, SHAPES, "white", "(Ljava/lang/Object;F)F", false));
                changed++;
            }
        }
        return changed > 0;
    }

    /** Lunar's fields copy and paste by the signs Ctrl makes of letters. Cmd on the Mac makes none. */
    private static boolean fieldKeys(ClassNode node) {
        for (MethodNode m : node.methods) {
            if (!m.desc.startsWith("(CL") || !m.desc.endsWith(";)Z")) continue;
            for (AbstractInsnNode insn : m.instructions.toArray()) {
                if (insn.getOpcode() != LOOKUPSWITCH || !((LookupSwitchInsnNode) insn).keys.equals(java.util.List.of(1, 3, 22, 24))) continue;
                InsnList code = new InsnList();
                code.add(new VarInsnNode(ILOAD, 1));
                code.add(new MethodInsnNode(INVOKESTATIC, "com/atw/rebrand/skin/TextKeys", "forLunar", "(C)C", false));
                code.add(new VarInsnNode(ISTORE, 1));
                m.instructions.insert(code);
                return true;
            }
        }
        return false;
    }

    private static boolean textField(ClassNode node) {
        MethodInsnNode panel = null;
        for (MethodNode m : node.methods) if (panel == null) panel = panelCall(m);
        if (panel == null) return false;
        panel.owner = SHAPES;
        panel.name = "field";
        panel.desc = "(Ljava/lang/Object;FFFFFIII)V";
        return true;
    }

    private static boolean menuBase(ClassNode node) {
        MethodNode init = method(node, "init", "()V"), render = null, notice = null;
        for (MethodNode m : node.methods) {
            if (m.name.equals(MENU_RENDER) && m.desc.startsWith("(L") && m.desc.endsWith(";IIF)V")) render = m;
            for (AbstractInsnNode insn : m.instructions.toArray())
                if (insn instanceof LdcInsnNode && String.valueOf(((LdcInsnNode) insn).cst).startsWith("Not affiliated with Mojang")) notice = m;
        }
        JumpInsnNode world = null;
        if (render != null) for (AbstractInsnNode insn : render.instructions.toArray())
            if (world == null && insn.getOpcode() == IFNONNULL) world = (JumpInsnNode) insn;
        if (init == null || world == null || notice == null || !notice.desc.endsWith(";)V") || !hasFields(node, COSMETICS, SKINS, INTRO)) return false;
        beforeReturns(init, "trim");
        for (MethodNode m : node.methods) if (m.name.equals(SCREEN_KEY) && m.desc.startsWith("(CL") && m.desc.endsWith(";)V")) {
            InsnList key = new InsnList();
            key.add(new VarInsnNode(ALOAD, 0));
            key.add(new VarInsnNode(ALOAD, 2));
            key.add(new MethodInsnNode(INVOKESTATIC, MENU, "key", "(Ljava/lang/Object;Ljava/lang/Object;)V", false));
            m.instructions.insert(key);
        }
        InsnList background = new InsnList();
        background.add(new VarInsnNode(ALOAD, 0));
        background.add(new MethodInsnNode(INVOKESTATIC, MENU, "background", "(Ljava/lang/Object;)Z", false));
        background.add(new JumpInsnNode(IFNE, world.label));
        render.instructions.insert(background);
        // The design's own footer replaces this one, on the main menu only.
        skipWhen(notice, MENU, "styled");
        return true;
    }

    /** The whole window is drawn by the skin; its pages stay in place behind it and keep doing the work. */
    private static boolean window(ClassNode node) {
        MethodNode draw = drawMethod(node), wheel = method(node, WHEEL, "(I)Z"), key = null;
        for (MethodNode m : node.methods) if (m.name.equals(KEY) && m.desc.startsWith("(CL") && m.desc.endsWith(";)V")) key = m;
        if (draw == null || wheel == null || key == null
                || !hasFields(node, WINDOW_TABS, WINDOW_EDIT, WINDOW_SAVE, WINDOW_MODS, WINDOW_SETTINGS, WINDOW_WAYPOINTS, WINDOW_CONTENT, WINDOW_PROFILES, WINDOW_PARENT, WINDOW_STAFF)) return false;
        InsnList code = new InsnList();
        code.add(new VarInsnNode(ALOAD, 0));
        code.add(new VarInsnNode(ALOAD, 1));
        ask(draw, code, MODS, "draw", "(Ljava/lang/Object;Ljava/lang/Object;)Z", new InsnNode(RETURN));
        code = new InsnList();
        code.add(new VarInsnNode(ILOAD, 1));
        ask(wheel, code, MODS, "wheel", "(I)Z", new InsnNode(ICONST_1), new InsnNode(IRETURN));
        code = new InsnList();
        code.add(new VarInsnNode(ALOAD, 2));
        ask(key, code, MODS, "ignoresKeys", "(Ljava/lang/Object;)Z", new InsnNode(RETURN));
        return true;
    }

    private static boolean editor(ClassNode node) {
        String skin = "com/atw/rebrand/skin/HudEditor";
        MethodNode init = method(node, "init", "()V"), draw = null, frame = null, title = null;
        for (MethodNode m : node.methods) {
            if (m.name.equals(HUD_DRAW) && m.desc.startsWith("(L") && m.desc.endsWith(";FF)V")) draw = m;
            if (m.desc.startsWith("(L") && m.desc.endsWith(";)V") && m.desc.indexOf(';') == m.desc.length() - 3) {
                if (m.name.equals(HUD_FRAME)) frame = m;
                if (m.name.equals(HUD_TITLE)) title = m;
            }
        }
        if (init == null || draw == null || frame == null || title == null || !hasFields(node, HUD_MODS, HUD_COSMETICS, HUD_EMOTES, HUD_HELP, HUD_REPORT, HUD_X, HUD_Y, HUD_UNDO, HUD_MOVING, HUD_SCALING)) return false;
        MethodNode key = null, close = method(node, "close", "()V");
        for (MethodNode m : node.methods) if (m.name.equals(SCREEN_KEY) && m.desc.startsWith("(CL") && m.desc.endsWith(";)V")) key = m;
        if (key == null || close == null) return false;
        InsnList pressed = new InsnList();
        pressed.add(new VarInsnNode(ALOAD, 0));
        pressed.add(new VarInsnNode(ALOAD, 2));
        pressed.add(new MethodInsnNode(INVOKESTATIC, skin, "key", "(Ljava/lang/Object;Ljava/lang/Object;)V", false));
        key.instructions.insert(pressed);
        close.instructions.insert(new MethodInsnNode(INVOKESTATIC, skin, "closed", "(Ljava/lang/Object;)V", false));
        close.instructions.insert(new VarInsnNode(ALOAD, 0));
        for (AbstractInsnNode insn : draw.instructions.toArray()) {
            if (insn.getOpcode() != INVOKESTATIC || !((MethodInsnNode) insn).owner.equals(GRAPHICS)) continue;
            MethodInsnNode call = (MethodInsnNode) insn;
            if (call.name.equals(OUTLINE) && call.desc.endsWith(";FFFFI)V")) call.desc = "(Ljava/lang/Object;FFFFI)V";
            else if (call.name.equals(PANEL) && call.desc.endsWith(";FFFFFII)V")) call.desc = "(Ljava/lang/Object;FFFFFII)V";
            else continue;
            call.name = call.name.equals(OUTLINE) ? "fill" : "outline";
            call.owner = skin;
        }
        ask(frame, new InsnList(), skin, "grid", "()Z", new InsnNode(RETURN));
        ask(title, new InsnList(), skin, "title", "()Z", new InsnNode(RETURN));
        for (AbstractInsnNode insn : init.instructions.toArray()) if (insn.getOpcode() == RETURN) {
            init.instructions.insertBefore(insn, new VarInsnNode(ALOAD, 0));
            init.instructions.insertBefore(insn, new MethodInsnNode(INVOKESTATIC, skin, "layout", "(Ljava/lang/Object;)V", false));
        }
        return true;
    }

    /** Escape goes one step back instead of straight to the game. Lunar has already let its own pages refuse the key. */
    private static boolean escape(ClassNode node) {
        MethodNode key = method(node, "keyTyped", "(CI)V");
        if (key == null || !hasFields(node, GAME_SCREEN)) return false;
        boolean asks = false;
        for (AbstractInsnNode insn : key.instructions.toArray()) {
            if (insn instanceof MethodInsnNode && ((MethodInsnNode) insn).name.equals("isCancelled")) asks = true;
            if (!asks || insn.getOpcode() != INVOKESPECIAL || !((MethodInsnNode) insn).name.equals("keyTyped")) continue;
            AbstractInsnNode first = insn.getPrevious().getPrevious().getPrevious();
            if (first.getOpcode() != ALOAD) return false;
            LabelNode handled = new LabelNode();
            InsnList code = new InsnList();
            code.add(new VarInsnNode(ALOAD, 0));
            code.add(new MethodInsnNode(INVOKESTATIC, "com/atw/rebrand/skin/HudEditor", "escape", "(Ljava/lang/Object;)Z", false));
            code.add(new JumpInsnNode(IFNE, handled));
            key.instructions.insertBefore(first, code);
            key.instructions.insert(insn, handled);
            return true;
        }
        return false;
    }

    /** Controls that some Lunar screens draw outside the mods window. */
    private static boolean loose(ClassNode node, String image) {
        MethodNode draw = drawMethod(node), source = null;
        for (MethodNode m : node.methods) if (m.name.equals(image) && m.desc.startsWith("()L")) source = m;
        if (draw == null || image != null && source == null) return false;
        InsnList code = new InsnList();
        code.add(new VarInsnNode(ALOAD, 0));
        if (source != null) {
            code.add(new VarInsnNode(ALOAD, 0));
            code.add(new MethodInsnNode(INVOKEVIRTUAL, node.name, source.name, source.desc, false));
        }
        ask(draw, code, "com/atw/rebrand/skin/OptionsPage", source == null ? "looseSwitch" : "looseArrow", source == null ? "(Ljava/lang/Object;)Z" : "(Ljava/lang/Object;Ljava/lang/Object;)Z", new InsnNode(RETURN));
        return true;
    }

    private static boolean login(ClassNode node) {
        MethodNode init = method(node, "init", "()V");
        if (init == null || !hasFields(node, LOGIN_BUTTON)) return false;
        beforeReturns(init, "login");
        return true;
    }

    /** Dragging happens inside Lunar's drawing, so only the two shapes it draws are replaced. */
    private static boolean slider(ClassNode node) {
        MethodNode draw = drawMethod(node), knob = null;
        for (MethodNode m : node.methods) if (m.name.equals(SLIDER_KNOB) && m.desc.startsWith("(L") && m.desc.endsWith(";F)V")) knob = m;
        if (draw == null || knob == null) return false;
        MethodInsnNode track = null;
        for (AbstractInsnNode insn : draw.instructions.toArray())
            if (track == null && insn.getOpcode() == INVOKESTATIC && ((MethodInsnNode) insn).owner.equals(GRAPHICS) && ((MethodInsnNode) insn).desc.endsWith(";FFFFI)V")) track = (MethodInsnNode) insn;
        if (track == null) return false;
        track.owner = "com/atw/rebrand/skin/OptionsPage";
        track.name = "track";
        track.desc = "(Ljava/lang/Object;FFFFI)V";
        InsnList code = new InsnList();
        code.add(new VarInsnNode(ALOAD, 0));
        code.add(new VarInsnNode(FLOAD, 2));
        code.add(new MethodInsnNode(INVOKESTATIC, track.owner, "knob", "(Ljava/lang/Object;F)V", false));
        code.add(new InsnNode(RETURN));
        knob.instructions.clear();
        knob.tryCatchBlocks.clear();
        if (knob.localVariables != null) knob.localVariables.clear();
        knob.instructions.add(code);
        return true;
    }

    /** At the start of the method: when the skin answers true, run the given exit instead. */
    private static void ask(MethodNode method, InsnList code, String owner, String question, String desc, AbstractInsnNode... exit) {
        LabelNode original = new LabelNode();
        code.add(new MethodInsnNode(INVOKESTATIC, owner, question, desc, false));
        code.add(new JumpInsnNode(IFEQ, original));
        for (AbstractInsnNode insn : exit) code.add(insn);
        code.add(original);
        method.instructions.insert(code);
    }

    private static void skipWhen(MethodNode method, String owner, String question) {
        InsnList code = new InsnList();
        LabelNode original = new LabelNode();
        code.add(new MethodInsnNode(INVOKESTATIC, owner, question, "()Z", false));
        code.add(new JumpInsnNode(IFEQ, original));
        code.add(new InsnNode(RETURN));
        code.add(original);
        method.instructions.insert(code);
    }

    /** Lunar opens and closes the list and handles its clicks; the skin moves its rows and draws them. */
    private static boolean account(ClassNode node) {
        String skin = "com/atw/rebrand/skin/AccountList";
        MethodNode draw = drawMethod(node), wheel = method(node, WHEEL, "(I)Z");
        MethodInsnNode online = null;
        if (draw == null || wheel == null || !hasFields(node, ACCOUNT_OPEN, ACCOUNT_WIDTH, ACCOUNT_HEIGHT, ACCOUNT_SCROLL)) return false;
        for (AbstractInsnNode insn : draw.instructions.toArray())
            if (insn instanceof MethodInsnNode && ((MethodInsnNode) insn).owner.equals(node.name) && ((MethodInsnNode) insn).desc.equals("()Z")) {
                if (online != null) return false;
                online = (MethodInsnNode) insn;
            }
        if (online == null || online.getPrevious().getOpcode() != ALOAD) return false;
        InsnList code = new InsnList();
        LabelNode original = new LabelNode();
        code.add(new VarInsnNode(ALOAD, 0));
        code.add(new VarInsnNode(ILOAD, 4));
        code.add(new VarInsnNode(ALOAD, 0));
        code.add(field(node, ACCOUNT_OPEN));
        code.add(new MethodInsnNode(INVOKESTATIC, skin, "draw", "(Ljava/lang/Object;ZZ)Z", false));
        code.add(new JumpInsnNode(IFEQ, original));
        code.add(new InsnNode(RETURN));
        code.add(original);
        draw.instructions.insertBefore(online.getPrevious(), code);
        InsnList first = new InsnList();
        first.add(new VarInsnNode(ALOAD, 0));
        first.add(new MethodInsnNode(INVOKESTATIC, skin, "hold", "(Ljava/lang/Object;)V", false));
        draw.instructions.insert(first);
        InsnList turned = new InsnList();
        turned.add(new VarInsnNode(ALOAD, 0));
        turned.add(new VarInsnNode(ILOAD, 1));
        ask(wheel, turned, skin, "wheel", "(Ljava/lang/Object;I)Z", new InsnNode(ICONST_1), new InsnNode(IRETURN));
        return true;
    }

    /** Lunar draws its bar last, with everything already set up in real pixels. */
    private static boolean loading(ClassNode node) {
        if (!hasFields(node, LOADING_NOW, LOADING_ALL, LOADING_DONE, LOADING_STEP, LOADING_TEXT)) return false;
        for (MethodNode m : node.methods) {
            if (!m.name.equals(LOADING_BAR) || !m.desc.startsWith("(L") || !m.desc.endsWith(";)V") || (m.access & ACC_STATIC) != 0) continue;
            InsnList code = new InsnList();
            LabelNode original = new LabelNode();
            code.add(new VarInsnNode(ALOAD, 0));
            code.add(new MethodInsnNode(INVOKESTATIC, "com/atw/rebrand/skin/Loading", "draw", "(Ljava/lang/Object;)Z", false));
            code.add(new JumpInsnNode(IFEQ, original));
            code.add(new InsnNode(RETURN));
            code.add(original);
            m.instructions.insert(code);
            return true;
        }
        return false;
    }

    private static boolean font(ClassNode node) {
        MethodNode width = method(node, TEXT_WIDTH, "(Ljava/lang/String;)F"), draw = null;
        for (MethodNode m : node.methods) if (m.desc.startsWith("(L") && m.desc.endsWith(";Ljava/lang/String;DDIZ)F")) draw = m;
        if (width == null || draw == null) return false;
        InsnList measure = new InsnList();
        measure.add(new VarInsnNode(ALOAD, 0));
        measure.add(new VarInsnNode(ALOAD, 1));
        returnIfKnown(measure, "width", "(Ljava/lang/Object;Ljava/lang/String;)F");
        width.instructions.insert(measure);
        InsnList paint = new InsnList();
        paint.add(new VarInsnNode(ALOAD, 0));
        paint.add(new VarInsnNode(ALOAD, 0));
        paint.add(new MethodInsnNode(INVOKEVIRTUAL, node.name, "getHeight", "()I", false));
        paint.add(new VarInsnNode(ALOAD, 2));
        paint.add(new VarInsnNode(DLOAD, 3));
        paint.add(new VarInsnNode(DLOAD, 5));
        paint.add(new VarInsnNode(ILOAD, 7));
        paint.add(new VarInsnNode(ILOAD, 8));
        returnIfKnown(paint, "draw", "(Ljava/lang/Object;ILjava/lang/String;DDIZ)F");
        draw.instructions.insert(paint);
        return true;
    }

    /** NaN means the pixel face cannot show this text, so Lunar's font does. */
    private static void returnIfKnown(InsnList code, String call, String desc) {
        LabelNode original = new LabelNode();
        code.add(new MethodInsnNode(INVOKESTATIC, "com/atw/rebrand/skin/MenuText", call, desc, false));
        code.add(new InsnNode(DUP));
        code.add(new MethodInsnNode(INVOKESTATIC, "java/lang/Float", "isNaN", "(F)Z", false));
        code.add(new JumpInsnNode(IFNE, original));
        code.add(new InsnNode(FRETURN));
        code.add(original);
        code.add(new InsnNode(POP));
    }

    private static InsnList unusedList() {
        InsnList code = new InsnList();
        code.add(new InsnNode(POP));
        code.add(new TypeInsnNode(NEW, "java/util/ArrayList"));
        code.add(new InsnNode(DUP));
        code.add(new MethodInsnNode(INVOKESPECIAL, "java/util/ArrayList", "<init>", "()V", false));
        return code;
    }

    private static void beforeReturns(MethodNode method, String call) {
        for (AbstractInsnNode insn : method.instructions.toArray()) {
            if (insn.getOpcode() != RETURN) continue;
            InsnList code = new InsnList();
            code.add(new VarInsnNode(ALOAD, 0));
            code.add(new MethodInsnNode(INVOKESTATIC, MENU, call, "(Ljava/lang/Object;)V", false));
            method.instructions.insertBefore(insn, code);
        }
    }

    private static MethodNode drawMethod(ClassNode node) {
        for (MethodNode m : node.methods)
            if (m.name.equals(DRAW) && m.desc.startsWith("(L") && m.desc.endsWith(";FFZ)V")) return m;
        return null;
    }

    private static MethodNode method(ClassNode node, String name, String desc) {
        for (MethodNode m : node.methods) if (m.name.equals(name) && m.desc.equals(desc)) return m;
        return null;
    }

    private static boolean hasFields(ClassNode node, String... names) {
        for (String name : names) if (node.fields.stream().noneMatch(f -> f.name.equals(name))) return false;
        return true;
    }

    private static FieldInsnNode field(ClassNode node, String name) {
        FieldNode found = node.fields.stream().filter(f -> f.name.equals(name)).findFirst().orElseThrow();
        return new FieldInsnNode(GETFIELD, node.name, name, found.desc);
    }

    private static void bounds(InsnList code, String owner) {
        for (String name : new String[]{"x", "y", "width", "height"}) {
            code.add(new VarInsnNode(ALOAD, 0));
            code.add(new FieldInsnNode(GETFIELD, owner, name, "F"));
        }
    }

    /** Pointer inside the button, and Lunar says nothing covers it. */
    private static void hovered(InsnList code, String owner) {
        code.add(new VarInsnNode(ALOAD, 0));
        code.add(new VarInsnNode(FLOAD, 2));
        code.add(new VarInsnNode(FLOAD, 3));
        code.add(new MethodInsnNode(INVOKEVIRTUAL, owner, IS_HOVERED, "(FF)Z", false));
        code.add(new VarInsnNode(ILOAD, 4));
        code.add(new InsnNode(IAND));
    }

    private static void tooltip(InsnList code, String owner, String desc) {
        code.add(new VarInsnNode(ALOAD, 0));
        code.add(new VarInsnNode(ALOAD, 1));
        code.add(new VarInsnNode(FLOAD, 2));
        code.add(new VarInsnNode(FLOAD, 3));
        code.add(new VarInsnNode(ILOAD, 4));
        code.add(new MethodInsnNode(INVOKEVIRTUAL, owner, TOOLTIP, desc, false));
    }

    private static MethodInsnNode panelCall(MethodNode draw) {
        MethodInsnNode found = null;
        for (AbstractInsnNode insn : draw.instructions.toArray()) {
            if (insn.getOpcode() != INVOKESTATIC) continue;
            MethodInsnNode call = (MethodInsnNode) insn;
            if (!call.owner.equals(GRAPHICS) || !call.name.equals(PANEL) || !call.desc.endsWith(";FFFFFIII)V")
                    || Type.getArgumentTypes(call.desc).length != 9) continue;
            if (found != null) return null;
            found = call;
        }
        return found;
    }

    private static void replacePanel(MethodInsnNode call) {
        call.owner = BUTTONS;
        call.name = "panel";
        call.desc = "(Ljava/lang/Object;FFFFFIII)V";
    }
}
