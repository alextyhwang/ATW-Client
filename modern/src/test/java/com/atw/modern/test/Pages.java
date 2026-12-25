package com.atw.modern.test;

import com.atw.modern.game.Mc;
import com.atw.modern.link.LunarMods;
import com.atw.modern.menu.AtwScreen;
import com.atw.modern.mixin.PointerAccess;
import com.atw.modern.old.Display;
import com.atw.modern.old.Mouse;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;

/** The pointer, the window and Lunar's setting rows for the driver. Only in test jars. */
final class Pages {
    private Pages() {}

    /** Design pixels, as in the pages, to the game's interface units. */
    static double[] at(double x, double y, double notch) {
        double s = scale(notch), g = com.atw.modern.game.Canvas.scale();
        return new double[] {(Display.getWidth() / 2.0 + (x - 720) * s) / g, (Display.getHeight() / 2.0 + (y - 405) * s) / g};
    }

    /** Real pixels for one of the design. */
    static double scale(double notch) { return com.atw.rebrand.skin.RowTour.scale(); }

    static void point(double x, double y, double notch) {
        double[] at = at(x, y, notch);
        double g = com.atw.modern.game.Canvas.scale();
        ((PointerAccess) Mc.mc().mouseHandler).atw$x(at[0] * g);
        ((PointerAccess) Mc.mc().mouseHandler).atw$y(at[1] * g);
    }

    static boolean down(double x, double y, double notch) {
        point(x, y, notch);
        double[] at = at(x, y, notch);
        return ((AtwScreen) Mc.screen()).click(at[0], at[1], com.atw.modern.game.Keys.mouseToGame(0));
    }

    static void up() {
        Mouse.left = false;
    }

    private static Object field(Class<?> type, Object of, String name) throws Exception {
        Field f = null;
        for (Class<?> t = type; f == null && t != null; t = t.getSuperclass()) try { f = t.getDeclaredField(name); } catch (NoSuchFieldException above) { /* look further up */ }
        f.setAccessible(true);
        return f.get(of);
    }

    private static Object call(Class<?> type, Object of, String name, Class<?>[] takes, Object... with) throws Exception {
        Method m = type.getDeclaredMethod(name, takes);
        m.setAccessible(true);
        return m.invoke(of, with);
    }

    /** Scrolls the first setting of a kind (SWITCH, SLIDER, COLOR) into view and answers where it is. */
    private static float[] find(String kind) throws Exception {
        Class<?> rows = Class.forName("com.atw.rebrand.skin.OptionRows");
        Class<?> line = Class.forName("com.atw.rebrand.skin.OptionRows$Row");
        Object scroll = field(rows, null, "SCROLL");
        float y = 0;
        for (Object row : (List<?>) call(rows, null, "rows", new Class<?>[] {String.class}, "")) {
            float height = (Float) call(rows, null, "height", new Class<?>[] {line}, row);
            if (String.valueOf(field(line, row, "kind")).equals(kind) && field(line, row, "option") != null) {
                call(scroll.getClass(), scroll, "reset", new Class<?>[0]);
                call(scroll.getClass(), scroll, "wheel", new Class<?>[] {int.class}, -Math.round(y / 0.9f));
                float limit = (Float) field(scroll.getClass(), scroll, "target");
                LunarMods.Option option = (LunarMods.Option) field(line, row, "option");
                return new float[] {256 + y - limit, option.id.hashCode()};
            }
            y += height + 9;
        }
        return null;
    }

    private static LunarMods.Option option(String kind) throws Exception {
        Class<?> rows = Class.forName("com.atw.rebrand.skin.OptionRows"), line = Class.forName("com.atw.rebrand.skin.OptionRows$Row");
        for (Object row : (List<?>) call(rows, null, "rows", new Class<?>[] {String.class}, "")) if (String.valueOf(field(line, row, "kind")).equals(kind) && field(line, row, "option") != null) return (LunarMods.Option) field(line, row, "option");
        return null;
    }

    private static float top;

    static String scrollTo(String kind) throws Exception {
        float[] found = find(kind);
        if (found == null) return "no " + kind;
        top = found[0];
        return kind + " at " + top + " " + show(kind);
    }

    /** What the page has and what Lunar itself has. */
    static String show(String kind) throws Exception {
        LunarMods.Option o = option(kind);
        if (o == null) return kind + " none";
        String all = LunarMods.describe(o.key);
        int at = all.indexOf("; " + o.id + " = "), end = at < 0 ? -1 : all.indexOf("; ", at + 2);
        return kind + " " + o.key + "." + o.id + " page=" + o.word() + " lunar=" + (at < 0 ? "?" : all.substring(at + o.id.length() + 5, end < 0 ? all.length() : end));
    }

    /** Presses the setting found last. words is SWITCH or COLOR, or SLIDER, HUE, STRENGTH, BRIGHT with how far along, 0 to 1. */
    static boolean use(String words) {
        String[] w = words.split(" ");
        double far = w.length > 1 ? Double.parseDouble(w[1]) : 0.8;
        switch (w[0]) {
            case "SWITCH": return down(1000, top + 34, 1);
            case "SLIDER": return down(960 + 267 * far, top + 38, 1);
            case "COLOR": return down(600, top + 34, 1);
            case "HUE": return down(430 + 797 * far, top + 69 + 22, 1);
            case "STRENGTH": return down(430 + 797 * far, top + 69 + 60, 1);
            case "BRIGHT": return down(430 + 797 * far, top + 69 + 98, 1);
            default: return false;
        }
    }

    /** Puts the first setting of a kind back to what Lunar starts with. */
    static void reset(String kind) throws Exception {
        LunarMods.Option o = option(kind);
        if (o != null) o.reset();
    }

    /** setting GROUP ID [VALUE]: one of Lunar's general settings; without a value it only answers, "?" lists all. Ask once, wait, then set. */
    static String setting(String words) {
        String[] w = words.split(" ");
        List<LunarMods.Option> options = LunarMods.options(w[0]);
        if (options == null) return "asked";
        java.util.ArrayDeque<LunarMods.Option> left = new java.util.ArrayDeque<>(options);
        for (LunarMods.Option o; (o = left.poll()) != null; left.addAll(o.children)) if (o.id.equalsIgnoreCase(w[1])) {
            if (w.length > 2 && w[2].startsWith("=")) o.bind(w[2].substring(1), java.util.Arrays.asList(w).subList(3, w.length));
            else if (w.length > 2) o.set(new com.google.gson.JsonPrimitive(Boolean.parseBoolean(w[2])), w[2]);
            return o.id + " = " + o.word();
        }
        if (!w[1].equals("?")) return "no " + w[1];
        StringBuilder all = new StringBuilder();
        left.addAll(options);
        for (LunarMods.Option o; (o = left.poll()) != null; left.addAll(o.children)) all.append(o.id).append(':').append(o.type).append('/').append(o.kind).append('=').append(o.word()).append("  ");
        return all.toString();
    }

    /** Every card of the Mods page with its switch, by its place in the picture. */
    /** Every card of the Mods page, whoever made the mod. */
    private static List<Object> modCards() throws Exception {
        Class<?> page = Class.forName("com.atw.rebrand.skin.ModsPage");
        call(page, null, "collect", new Class<?>[0]);
        List<Object> cards = new java.util.ArrayList<>();
        for (String list : new String[] {"OWN", "YOURS", "LUNAR"}) cards.addAll((List<?>) field(page, null, list));
        return cards;
    }

    /** Opens the page of a mod as a click on its card does. */
    static boolean mod(String name) throws Exception {
        for (Object card : modCards()) if (name.equals(field(card.getClass(), card, "name"))) {
            Method open = card.getClass().getDeclaredMethod("open");
            open.setAccessible(true);
            open.invoke(card);
            return true;
        }
        return false;
    }

    /** Cards that have no words of ours. */
    static String words() throws Exception {
        StringBuilder out = new StringBuilder();
        int all = 0;
        for (Object card : modCards()) {
            all++;
            Object about = field(card.getClass(), card, "about");
            if (!(Boolean) field(about.getClass(), about, "ours")) out.append(" | ").append(field(card.getClass(), card, "id")).append(" = ").append(field(card.getClass(), card, "name")).append(": ").append(field(about.getClass(), about, "line"));
        }
        return "cards=" + all + " without words:" + out;
    }

    private static final String SETTINGS = "com.atw.rebrand.skin.SettingsPage";

    /** How many settings each group has, and the options of Minecraft that have none. */
    static String settings() throws Exception {
        Class<?> page = Class.forName(SETTINGS);
        StringBuilder out = new StringBuilder();
        for (Object group : (List<?>) call(page, null, "groups", new Class<?>[0])) out.append(group).append(' ').append(((List<?>) call(page, null, "of", new Class<?>[] {String.class}, group)).size()).append(", ");
        out.append("without a group:");
        for (Object lost : (List<?>) call(page, null, "lost", new Class<?>[0])) out.append(' ').append(((com.atw.modern.game.Setting) lost).id);
        return out.toString();
    }

    static void group(String name) throws Exception { call(Class.forName(SETTINGS), null, "choose", new Class<?>[] {String.class}, name); }

    /** set ID flip, step N, slide 0.5, reset, press or write WORDS; without that it only answers. ID is a part of the setting's id, or all of it with = in front. */
    static String set(String words) throws Exception {
        String[] w = words.split(" ", 3);
        Class<?> page = Class.forName(SETTINGS), line = Class.forName("com.atw.rebrand.skin.OptionRows$Row");
        StringBuilder out = new StringBuilder();
        for (Object group : (List<?>) call(page, null, "groups", new Class<?>[0])) for (Object row : (List<?>) call(page, null, "of", new Class<?>[] {String.class}, group)) {
            var setting = (com.atw.modern.game.Setting) field(line, row, "setting");
            if (setting == null || !(w[0].startsWith("=") ? setting.id.equals(w[0].substring(1)) : setting.id.contains(w[0]))) continue;
            if (w.length > 1) switch (w[1]) {
                case "flip": setting.flip(); break;
                case "step": setting.step(Integer.parseInt(w[2])); break;
                case "slide": setting.slide(Double.parseDouble(w[2]), true); break;
                case "reset": setting.reset(); break;
                case "press": setting.press(); break;
                case "write": setting.write(w.length > 2 ? w[2] : ""); break;
                default: return "unknown " + w[1];
            }
            String state = setting.kind == com.atw.modern.game.Setting.Kind.SWITCH || setting.kind == com.atw.modern.game.Setting.Kind.PICK ? String.valueOf(setting.on()) : setting.value();
            out.append(" | ").append(setting.id).append(" \"").append(setting.name).append("\" ").append(setting.kind).append(" = ").append(state).append(setting.plain() ? "" : " changed").append(setting.usable() ? "" : " off").append(setting.note().isEmpty() ? "" : " (" + setting.note() + ")");
            if (w.length > 1 || w[0].startsWith("=")) return String.valueOf(group) + out;
        }
        return out.toString();
    }

    static void turn(String words) {
        List<String> w = java.util.Arrays.asList(words.split(" "));
        StringBuilder on = new StringBuilder();
        for (LunarMods.Mod mod : LunarMods.all()) {
            if (w.size() > 1 && w.contains(mod.id)) mod.turn(w.get(0).equals("on"));
            if (mod.on()) on.append(' ').append(mod.id);
        }
        System.out.println("[ATWTEST] on" + on);
    }

    /** Lunar's settings that are a button, after "rows ask"; with MOD ID one of them is pressed. */
    static void actions(String words) {
        java.util.ArrayDeque<LunarMods.Option> left = new java.util.ArrayDeque<>();
        List<String> keys = new java.util.ArrayList<>(LunarMods.GROUPS);
        for (LunarMods.Mod mod : LunarMods.all()) { keys.add(mod.id); for (LunarMods.Mod child : mod.children) keys.add(child.id); }
        for (String key : keys) if (LunarMods.options(key) != null) left.addAll(LunarMods.options(key));
        for (LunarMods.Option o; (o = left.poll()) != null; left.addAll(o.children)) if (o.type.equals("button")) {
            if (words.isEmpty()) System.out.println("[ATWTEST] action " + o.key + " " + o.id + " " + o.name + (com.atw.rebrand.skin.Offered.out(o.key.toLowerCase(java.util.Locale.ROOT) + "/" + o.id) ? " (not offered)" : ""));
            else if (words.equals(o.key + " " + o.id)) o.press();
        }
    }

    static String list() {
        StringBuilder out = new StringBuilder();
        for (LunarMods.Mod mod : LunarMods.all()) out.append(mod.id.toLowerCase()).append(' ');
        return out.toString();
    }

    static String cards(String wanted) throws Exception {
        StringBuilder out = new StringBuilder();
        int all = 0, switches = 0, on = 0;
        for (LunarMods.Mod mod : LunarMods.all()) {
            all++;
            if (mod.switchable()) switches++;
            if (mod.on()) on++;
            if (!mod.switchable()) out.append(' ').append(mod.id);
            if (mod.id.equalsIgnoreCase(wanted)) out.insert(0, " | " + mod.id + " on=" + mod.on() + " |");
        }
        return "lunar=" + all + " switchable=" + switches + " on=" + on + out;
    }

    static void window(int width, int height) {
        //#if MC >= 260300
        Mc.mc().getWindow().setWindowed(width, height);
        //#elif MC >= 12109
        org.lwjgl.glfw.GLFW.glfwSetWindowSize(Mc.mc().getWindow().handle(), width, height);
        //#else
        org.lwjgl.glfw.GLFW.glfwSetWindowSize(Mc.mc().getWindow().getWindow(), width, height);
        //#endif
    }

    static void scale(int wanted) {
        //#if MC >= 11900
        Mc.mc().options.guiScale().set(wanted);
        //#else
        Mc.mc().options.guiScale = wanted;
        //#endif
        //#if MC >= 260100
        Mc.mc().resizeGui();
        //#else
        Mc.mc().resizeDisplay();
        //#endif
    }

    /** Whether our loading screen has been drawn since the game started, how long ago, and how far it got. */
    static String loaded() throws Exception {
        Class<?> type = Class.forName("com.atw.rebrand.skin.Loading");
        long at = (Long) field(type, null, "lastDrawn");
        return at == 0 ? "never" : "drawn " + (System.nanoTime() - at) / 1_000_000 + " ms ago at " + field(type, null, "done");
    }

    static boolean loading() {
        //#if MC >= 260200
        return Mc.mc().gui.overlay() != null;
        //#else
        return Mc.mc().getOverlay() != null;
        //#endif
    }
}
