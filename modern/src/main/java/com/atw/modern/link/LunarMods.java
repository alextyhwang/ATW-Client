package com.atw.modern.link;

import com.atw.modern.Atw;
import com.atw.modern.game.Keys;
import com.atw.rebrand.skin.Offered;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Lunar's own mods and settings. Names, words and choices come from its menu page. Switches and
 * settings of mods are changed on Lunar's own objects ({@link LunarParts}), because the page only
 * takes changes to the general settings.
 */
public final class LunarMods {
    private static final long SETTLE = 500_000_000L;

    public static final class Mod {
        /** text is Lunar's own description, or empty. */
        public String id, name, text;
        public boolean allowed;
        public final List<String> tags = new ArrayList<>(), words = new ArrayList<>();
        public final List<Mod> children = new ArrayList<>();
        private boolean on;

        public boolean on() {
            LunarParts parts = parts(id);
            if (parts != null && parts.switchable()) try {
                on = parts.on();
            } catch (ReflectiveOperationException gone) {
                // The last known state stays.
            }
            return on;
        }

        public boolean switchable() {
            LunarParts parts = parts(id);
            return parts != null && parts.switchable();
        }

        public void turn(boolean wanted) {
            try {
                parts(id).turn(wanted, OBJECTS.get(id));
            } catch (ReflectiveOperationException refused) {
                Atw.log("Lunar kept " + name + " as it was: " + refused.getCause());
            }
        }
    }

    public static final class Choice {
        public String id, name;
    }

    /** One setting. Changing it changes the copy here at once and Lunar's a moment later. */
    public static final class Option {
        public String key, id, name, text, type, kind;
        public JsonElement value, standard;
        public boolean plain, hidden, clash;
        public double min, max, round;
        public final List<Choice> choices = new ArrayList<>();
        public final List<Option> children = new ArrayList<>();

        public boolean on() {
            return value != null && value.isJsonPrimitive() && value.getAsBoolean();
        }

        public double number() {
            try {
                return value.getAsDouble();
            } catch (RuntimeException notANumber) {
                return 0;
            }
        }

        public String word() {
            return value == null || value.isJsonNull() ? "" : value.isJsonPrimitive() ? value.getAsString() : value.toString();
        }

        public void set(JsonElement next, String sent) {
            value = next;
            plain = next.equals(standard);
            LunarParts parts = parts(key);
            if (parts == null || !parts.set(id, sent)) Bridge.command("invoke", "settings", "update", scope(), id, sent, feature());
            touched(key);
        }

        public void reset() {
            LunarParts parts = parts(key);
            if (parts == null || !parts.reset(id)) Bridge.command("invoke", "settings", "reset", scope(), id, feature());
            if (standard != null) value = standard;
            plain = true;
            touched(key);
        }

        public void press() {
            Bridge.command("invoke", "settings", "invokeAction", scope(), id, feature());
            touched(key);
        }

        /**
         * A new key, by Lunar's name; "NONE" clears it. Lunar itself only listens for keys while its own page is open.
         * Some settings take keys held with the new one, "LSHIFT", "LCONTROL" or "LMENU"; they are objects.
         */
        public void bind(String name, java.util.Collection<String> held) {
            if (!value.isJsonObject()) {
                set(new JsonPrimitive(name), "KEY_" + name);
                return;
            }
            JsonObject shown = new JsonObject(), sent = new JsonObject();
            shown.addProperty("value", name);
            sent.addProperty("value", "KEY_" + name);
            for (JsonObject each : new JsonObject[]{shown, sent}) {
                each.addProperty("shift", held.contains("LSHIFT"));
                each.addProperty("control", held.contains("LCONTROL"));
                each.addProperty("alt", held.contains("LMENU"));
            }
            shown.addProperty("modifier", "NONE");
            sent.addProperty("modifier", "KEY_NONE");
            set(shown, sent.toString());
        }

        private String scope() {
            return GROUPS.contains(key) ? key.toUpperCase(Locale.ROOT) : "FEATURE";
        }

        private String feature() {
            return GROUPS.contains(key) ? "" : key;
        }
    }

    public static final List<String> GROUPS = List.of("general", "performance", "controls");
    private static final Map<String, Object> OBJECTS = new HashMap<>();
    private static final Map<String, List<Option>> OPTIONS = new HashMap<>();
    private static final Map<String, Long> ASKED = new HashMap<>(), TOUCHED = new HashMap<>();
    private static List<Mod> mods = List.of();
    private static final Map<String, LunarParts> PARTS = new HashMap<>();
    private static boolean looked;
    /** Lunar's key for its menu, which opens ours. Null until Lunar has said. */
    private static Option menuKey;
    /** Counts every answer, so a page knows when to build its rows again. */
    public static int version;

    private LunarMods() {}

    /** For tests. */
    public static String describe(String id) {
        return String.valueOf(parts(id));
    }

    public static Option menuKey() {
        return menuKey;
    }

    /** The number of that key, or 0 when it is none or a mouse button. */
    public static int menuCode() {
        if (menuKey == null) return 344;
        JsonElement value = menuKey.value;
        if (value.isJsonObject()) value = value.getAsJsonObject().get("value");
        return value == null || !value.isJsonPrimitive() ? 0 : Keys.named(value.getAsString());
    }

    /** One of Lunar's mods without asking its page, or null until Lunar has started them. */
    static LunarParts direct(String id) {
        if (!looked && (Bridge.ready() || com.atw.modern.game.Mc.mc().level != null)) look();
        return parts(id);
    }

    private static LunarParts parts(String id) {
        Object known = OBJECTS.get(id), mod = known != null ? known : inner(id);
        return mod == null ? null : PARTS.computeIfAbsent(id, ignored -> new LunarParts(mod));
    }

    /** A mod inside another. Lunar's page keeps an old copy of its settings, so a changed slider would jump back on screen. */
    private static Object inner(String id) {
        for (Mod mod : mods) for (Mod child : mod.children) if (child.id.equals(id) && OBJECTS.containsKey(mod.id)) {
            Object found = parts(mod.id).inner.get(id);
            if (found != null) OBJECTS.put(id, found);
            return found;
        }
        return null;
    }

    public static List<Mod> all() {
        ask("mods", null);
        return mods;
    }

    /** Null until Lunar has answered. key is a mod's id or one of {@link #GROUPS}. */
    public static List<Option> options(String key) {
        ask("options", key);
        return OPTIONS.get(key);
    }

    private static void ask(String what, String key) {
        String name = key == null ? what : key;
        long now = System.nanoTime();
        Long before = ASKED.get(name);
        // An answer that never came is asked for again.
        if (before != null && ((key == null ? !mods.isEmpty() : OPTIONS.containsKey(key)) || now - before < 3_000_000_000L)) return;
        ASKED.put(name, now);
        if (key == null) Bridge.command(what);
        else Bridge.command(what, key);
    }

    private static void touched(String key) {
        TOUCHED.put(key, System.nanoTime());
    }

    /** Some settings show or change others, so Lunar is asked again once the player pauses. */
    static void tick() {
        if (TOUCHED.isEmpty()) return;
        long now = System.nanoTime();
        for (String key : new ArrayList<>(TOUCHED.keySet())) if (now - TOUCHED.get(key) > SETTLE) {
            TOUCHED.remove(key);
            if (parts(key) != null && OPTIONS.containsKey(key)) for (Option option : OPTIONS.get(key)) parts(key).refresh(option);
            else Bridge.command("options", key, "fresh");
        }
    }

    /** A new visit starts from what Lunar has now. */
    public static void forget() {
        ASKED.clear();
        OPTIONS.clear();
        Bridge.command("options", "general", "fresh");
        Bridge.command("options", "controls", "fresh");
    }

    static void heardMods(JsonArray list) {
        if (!looked) look();
        List<Mod> found = new ArrayList<>();
        for (JsonElement e : list) found.add(mod(e.getAsJsonObject()));
        mods = found;
        version++;
    }

    private static Mod mod(JsonObject o) {
        Mod m = new Mod();
        m.id = o.get("id").getAsString();
        m.name = o.has("name") && !o.get("name").isJsonNull() ? o.get("name").getAsString() : m.id;
        m.text = text(o, "text");
        m.on = o.has("on") && o.get("on").getAsBoolean();
        m.allowed = !o.has("allowed") || o.get("allowed").getAsBoolean();
        words(o, "tags", m.tags);
        words(o, "words", m.words);
        if (o.has("children")) for (JsonElement c : o.getAsJsonArray("children")) m.children.add(mod(c.getAsJsonObject()));
        return m;
    }

    private static void words(JsonObject o, String name, List<String> into) {
        if (o.has(name) && o.get(name).isJsonArray()) for (JsonElement e : o.getAsJsonArray(name)) into.add(e.getAsString());
    }

    static void heardOptions(JsonObject said) {
        String key = said.get("key").getAsString();
        // An answer from before the last change would undo it on screen.
        if (TOUCHED.containsKey(key)) return;
        List<Option> list = new ArrayList<>();
        for (JsonElement e : said.getAsJsonArray("list")) list.add(option(key, e.getAsJsonObject()));
        if (parts(key) != null) for (Option option : list) parts(key).refresh(option);
        OPTIONS.put(key, list);
        if (key.equals("controls")) for (Option option : list) if (option.id.equals("modMenu")) menuKey = option;
        version++;
    }

    private static String text(JsonObject o, String name) {
        return o.has(name) && o.get(name).isJsonPrimitive() ? o.get(name).getAsString() : "";
    }

    private static double number(JsonObject o, String name) {
        try {
            return o.has(name) ? o.get(name).getAsDouble() : 0;
        } catch (RuntimeException notANumber) {
            return 0;
        }
    }

    private static Option option(String key, JsonObject o) {
        Option out = new Option();
        out.key = key;
        out.id = text(o, "id");
        String id = key.toLowerCase(Locale.ROOT) + "/" + out.id;
        out.name = Offered.name(id, text(o, "name"));
        out.text = Offered.text(id, text(o, "text"));
        out.type = text(o, "type");
        out.kind = text(o, "kind");
        out.value = o.has("value") ? o.get("value") : new JsonPrimitive("");
        out.standard = o.get("def");
        out.plain = !o.has("plain") || o.get("plain").getAsBoolean();
        out.hidden = Offered.out(id) || o.has("hidden") && o.get("hidden").getAsBoolean();
        out.clash = o.has("clash") && o.get("clash").isJsonPrimitive() && o.get("clash").getAsBoolean();
        out.min = number(o, "min");
        out.max = number(o, "max");
        out.round = number(o, "round");
        if (o.has("choices") && o.get("choices").isJsonArray()) for (JsonElement e : o.getAsJsonArray("choices")) {
            Choice c = new Choice();
            c.id = text(e.getAsJsonObject(), "id");
            c.name = Offered.plain(text(e.getAsJsonObject(), "name"));
            out.choices.add(c);
        }
        if (o.has("children")) for (JsonElement e : o.getAsJsonArray("children")) out.children.add(option(key, e.getAsJsonObject()));
        return out;
    }

    // ---- The switches

    /**
     * Lunar's names are scrambled anew in every build, so its mods are found by their shape: things in
     * its registry that can be listed and have the plain methods getId, isEnabled and updateEnabled.
     * The packaging script finds the registry's class (scripts/versions/lunarnames.py).
     */
    private static void look() {
        looked = true;
        String registry = System.getProperty("atw.lunar.registry");
        if (registry == null) return;
        try {
            Class<?> type = Class.forName(registry, true, Thread.currentThread().getContextClassLoader());
            Consumer<Object> each = service -> {
                if (service instanceof Iterable<?>) for (Object item : (Iterable<?>) service) {
                    if (item == null || !mod(item.getClass())) return;
                    try {
                        Method id = item.getClass().getMethod("getId");
                        id.setAccessible(true);
                        OBJECTS.put((String) id.invoke(item), item);
                    } catch (ReflectiveOperationException unusual) {
                        return;
                    }
                }
            };
            type.getMethod("forEach", Consumer.class).invoke(null, each);
            Atw.log("Lunar mods that can be switched: " + OBJECTS.size());
        } catch (ReflectiveOperationException | LinkageError | RuntimeException changed) {
            Atw.log("Lunar's mods cannot be switched here: " + changed);
        }
    }

    /** Everything in Lunar's registry, for what is found there by another shape. */
    static void services(Consumer<Object> each) throws ReflectiveOperationException {
        String registry = System.getProperty("atw.lunar.registry");
        if (registry != null) Class.forName(registry, true, Thread.currentThread().getContextClassLoader()).getMethod("forEach", Consumer.class).invoke(null, each);
    }

    private static boolean mod(Class<?> type) {
        try {
            return type.getMethod("getId").getReturnType() == String.class && type.getMethod("isEnabled").getReturnType() == boolean.class && type.getMethod("updateEnabled") != null;
        } catch (NoSuchMethodException other) {
            return false;
        }
    }
}
