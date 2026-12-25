package com.atw.modern.link;

import com.atw.modern.Atw;
import com.atw.modern.game.Mc;
import com.atw.modern.game.Setting;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * What Sodium, Iris and other mods add to Sodium's page, by mod, without the settings that are Minecraft's own. Sodium's names are not scrambled, so everything goes
 * by name. From 0.8 on there is one list for all mods (ConfigManager). Before that the page itself has the list, so one is made that nobody sees.
 */
public final class SodiumOptions {
    /** Name of the mod to its rows. Read once for each visit. */
    private static Map<String, List<Setting>> all;
    private static final Map<String, String> TITLES = Map.of("BBE", "Better Block Entities");

    private SodiumOptions() {}

    public static void forget() { all = null; }

    /** The name we have for a mod that calls itself something shorter. */
    public static String title(String name) { return TITLES.getOrDefault(name, name); }

    public static Map<String, List<Setting>> all() {
        if (all != null) return all;
        all = new LinkedHashMap<>();
        for (OtherMods.Entry mod : OtherMods.all()) if (mod.id.equals("sodium") && mod.running) {
            try {
                Object config = config();
                if (config != null) read(config);
                else pages(mod);
            } catch (RuntimeException | LinkageError other) {
                Atw.log("Settings of this Sodium stay on its own page: " + other);
                all.clear();
            }
            // Whatever could not be read is still one click away.
            List<Setting> rows = all.computeIfAbsent("Sodium", ignored -> new ArrayList<>());
            if (mod.hasSettings()) rows.add(Setting.button("sodium.page", rows.isEmpty() ? "Sodium's settings" : "Sodium's own page", "Open", "", mod::open));
        } else if (mod.id.equals("iris") && mod.running && mod.hasSettings()) {
            // Its looks are on our Shaders page.
            all.computeIfAbsent("Iris", ignored -> new ArrayList<>()).add(Setting.button("iris.page", "Iris's own page", "Open", "", mod::open));
        }
        return all;
    }

    // ---- Names

    static Object call(Object on, String name, Object... with) {
        for (Class<?> type = on.getClass(); type != null; type = type.getSuperclass()) for (Method method : type.getDeclaredMethods()) {
            if (!method.getName().equals(name) || method.getParameterCount() != with.length || method.isBridge()) continue;
            try {
                method.setAccessible(true);
                return method.invoke(on, with);
            } catch (InvocationTargetException thrown) {
                throw new IllegalStateException(name, thrown.getCause());
            } catch (IllegalAccessException closed) { throw new IllegalStateException(name, closed); }
        }
        throw new IllegalStateException("no " + name);
    }

    private static Object field(Object of, String name) {
        for (Class<?> type = of.getClass(); type != null; type = type.getSuperclass()) try {
            Field field = type.getDeclaredField(name);
            field.setAccessible(true);
            return field.get(of);
        } catch (NoSuchFieldException above) {
            // Further up.
        } catch (IllegalAccessException closed) { throw new IllegalStateException(name, closed); }
        throw new IllegalStateException("no " + name);
    }

    /** Sodium 0.2 has plain text where later ones have the game's. */
    private static String words(Object words) { return words == null ? "" : words instanceof Component ? ((Component) words).getString() : String.valueOf(words); }

    /** Only what can really be read; the rest is on Sodium's own page. */
    private static void add(List<Setting> rows, Setting setting) {
        try {
            setting.text();
            setting.usable();
            setting.value();
            if (setting.kind == Setting.Kind.SLIDER) setting.share();
            rows.add(setting);
        } catch (RuntimeException | LinkageError unusual) { Atw.log(setting.id + " stays on Sodium's page: " + unusual); }
    }

    /** The same for both: how a change of one is applied and saved. */
    private abstract static class Row extends Setting {
        private Integer waiting;

        Row(Kind kind, String id, String name) { super(kind, id, name); }

        abstract Object now();

        abstract void set(Object value);

        abstract List<?> choices();

        abstract String label(Object value);

        /** Least, most and step of a slider. */
        abstract int[] range();

        @Override public boolean on() { return Boolean.TRUE.equals(now()); }

        @Override public void flip() { set(!on()); }

        /** Empty for a switch, which has no words. */
        @Override public String value() { return kind == Kind.SWITCH ? "" : label(waiting != null ? waiting : now()); }

        @Override public void step(int by) {
            List<?> choices = choices();
            if (!choices.isEmpty()) set(choices.get(Math.floorMod(choices.indexOf(now()) + by, choices.size())));
        }

        @Override public double share() {
            int[] range = range();
            return ((waiting != null ? waiting : (Integer) now()) - range[0]) / (double) Math.max(1, range[1] - range[0]);
        }

        /** Many of these build the world anew, so they all wait until the slider is let go. */
        @Override public void slide(double share, boolean done) {
            int[] range = range();
            int value = Math.min(range[1], range[0] + (int) Math.round(share * (range[1] - range[0]) / range[2]) * range[2]);
            waiting = done ? null : value;
            if (done && !now().equals(value)) set(value);
        }

        private Object at(double share) {
            int[] range = range();
            return Math.min(range[1], range[0] + (int) Math.round(share * (range[1] - range[0]) / range[2]) * range[2]);
        }

        @Override public String digits() { return kind == Kind.SLIDER ? com.atw.rebrand.skin.Numbers.field(now(), share(), this::at, this::label) : null; }

        @Override public void type(double number) {
            Object value = com.atw.rebrand.skin.Numbers.<Object>nearest(number, this::at, each -> 0, this::label);
            waiting = null;
            if (value != null && !now().equals(value)) set(value);
        }
    }

    // ---- From 0.8 on

    private static Object config() {
        try { return Class.forName("net.caffeinemc.mods.sodium.client.config.ConfigManager").getField("CONFIG").get(null); }
        catch (ReflectiveOperationException older) { return null; }
    }

    private static void read(Object config) {
        call(config, "resetAllOptionsFromBindings");
        List<Object[]> found = new ArrayList<>();
        Object minecraft = null;
        for (Object mod : (List<?>) call(config, "getModOptions")) for (Object page : (List<?>) call(mod, "pages")) {
            for (Object group : (List<?>) call(page, "groups")) for (Object option : (List<?>) call(group, "options")) {
                found.add(new Object[]{mod, option});
                // Whatever is saved with VSync is saved in Minecraft's options, so it is one of them.
                if (String.valueOf(field(option, "id")).equals("sodium:general.vsync")) minecraft = field(option, "storage");
            }
        }
        for (Object[] each : found) {
            Object option = each[1];
            String type = option.getClass().getSimpleName(), mod = String.valueOf(call(each[0], "name"));
            List<Setting> rows = all.computeIfAbsent(mod, ignored -> new ArrayList<>());
            if (type.equals("ExternalButtonOption")) {
                rows.add(external(option));
                continue;
            }
            Setting.Kind kind = type.equals("BooleanOption") ? Setting.Kind.SWITCH : type.equals("IntegerOption") ? Setting.Kind.SLIDER : type.equals("EnumOption") ? Setting.Kind.CHOICE : null;
            if (kind != null && field(option, "storage") != minecraft) add(rows, stateful(config, option, kind));
        }
        all.values().removeIf(List::isEmpty);
    }

    @SuppressWarnings("unchecked")
    private static Setting external(Object option) {
        String id = String.valueOf(field(option, "id"));
        return Setting.button(id, words(call(option, "getName")), "Open", words(call(option, "getTooltip")), () -> ((Consumer<Screen>) field(option, "currentScreenConsumer")).accept(Mc.screen()));
    }

    private static Setting stateful(Object config, Object option, Setting.Kind kind) {
        Object id = field(option, "id");
        return new Row(kind, String.valueOf(id), words(call(option, "getName"))) {
            @Override Object now() { return call(option, "getValidatedValue"); }

            @Override void set(Object value) {
                call(option, "modifyValue", value);
                // Applies only what changed, saves it, and does what the option asks for, such as building the world anew.
                call(config, "applyAllOptions");
            }

            @Override List<?> choices() {
                List<Object> allowed = new ArrayList<>();
                for (Object each : ((Class<?>) call(option, "getEnumClass")).getEnumConstants()) if ((Boolean) call(option, "isValueAllowed", each)) allowed.add(each);
                return allowed;
            }

            @Override String label(Object value) { return words(call(option, kind == Kind.CHOICE ? "getElementName" : "formatValue", value)); }

            @Override int[] range() {
                Object range = call(option, "getSteppedValidator");
                return new int[]{(Integer) call(range, "min"), (Integer) call(range, "max"), Math.max(1, (Integer) call(range, "step"))};
            }

            @Override public String text() { return words(call(option, "getTooltip")); }

            @Override public boolean usable() { return (Boolean) call(option, "isEnabled"); }

            @Override public boolean plain() { return now().equals(call(field(option, "defaultValue"), "get", config)); }

            @Override public void reset() {
                call(option, "resetToDefault");
                call(config, "applyAllOptions");
            }
        };
    }

    // ---- Before 0.8

    private static void pages(OtherMods.Entry mod) {
        Object page = mod.page();
        List<Setting> rows = new ArrayList<>();
        for (Object each : (List<?>) field(page, "pages")) for (Object option : (List<?>) call(each, "getOptions")) {
            if (call(option, "getStorage").getClass().getSimpleName().equals("MinecraftOptionsStorage")) continue;
            String control = call(option, "getControl").getClass().getSimpleName();
            Setting.Kind kind = control.equals("TickBoxControl") ? Setting.Kind.SWITCH : control.equals("CyclingControl") ? Setting.Kind.CHOICE : control.endsWith("SliderControl") ? Setting.Kind.SLIDER : null;
            if (kind != null) add(rows, older(page, option, kind));
        }
        if (!rows.isEmpty()) all.put("Sodium", rows);
    }

    private static Setting older(Object page, Object option, Setting.Kind kind) {
        String name = words(call(option, "getName"));
        Object control = call(option, "getControl");
        return new Row(kind, "sodium." + name, name) {
            @Override Object now() { return call(option, "getValue"); }

            @Override void set(Object value) {
                call(option, "setValue", value);
                call(page, "applyChanges");
            }

            @Override List<?> choices() { return Arrays.asList((Object[]) field(control, "allowedValues")); }

            @Override String label(Object value) { return kind == Kind.CHOICE ? words(((Object[]) field(control, "names"))[((Enum<?>) value).ordinal()]) : words(call(field(control, "mode"), "format", value)); }

            @Override int[] range() {
                Object most = field(control, "max");
                return new int[]{(Integer) field(control, "min"), most instanceof java.util.function.IntSupplier ? ((java.util.function.IntSupplier) most).getAsInt() : (Integer) most, (Integer) field(control, "interval")};
            }

            @Override public String text() { return words(call(option, "getTooltip")); }

            @Override public boolean usable() { return (Boolean) call(option, "isAvailable"); }
        };
    }
}
