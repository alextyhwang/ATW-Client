package com.atw.modern.game;

import com.atw.modern.mixin.OptionAccess;
import com.atw.rebrand.skin.GuiScale;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import net.minecraft.client.Options;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundSource;
//#if MC >= 11900
import net.minecraft.client.OptionInstance;
//#endif
//#if MC < 11700
import net.minecraft.client.BooleanOption;
//#endif
//#if MC < 11900
import net.minecraft.client.CycleOption;
import net.minecraft.client.Option;
import net.minecraft.client.ProgressOption;
import net.minecraft.client.gui.components.AbstractWidget;
//#endif

/**
 * Every option Minecraft has, read from its own list and set through its own objects. They are known by the key of their name in the
 * language files, such as "options.fov", which hardly ever changes, so one table of groups serves all versions.
 */
public final class GameOptions {
    /** These build the world or its pictures anew, so a slider waits until it is let go. */
    private static final Set<String> HEAVY = Set.of("options.biomeBlendRadius", "options.renderDistance", "options.simulationDistance", "options.renderCloudsDistance", "options.graphics.preset",
            "options.mipmapLevels", "options.maxAnisotropy");
    /** Minecraft shows these on one system only. */
    private static final Map<String, String> SYSTEMS = Map.of("options.preferDXGIPresent.experimental", "win", "options.macFullscreenMenuVisibility", "mac", "options.ctrlClickEmulatesRightClick", "mac");
    /** Has not done anything since 1.16.5, and Minecraft has no page with it. */
    private static final String SNOOPER = "options.snooper";
    private static final String GAMMA = "options.gamma", SCALE = "options.guiScale", DEBUG_SCALE = "options.debugGuiScale", FOV = "options.fov", SENSITIVITY = "options.sensitivity",
            CHAT_DELAY = "options.chat.delay_instant";

    private GameOptions() {}

    public static Options options() { return Mc.mc().options; }

    /** By key, in Minecraft's order. The objects stay good until the language changes. */
    public static Map<String, Setting> all() {
        Map<String, Setting> all = new LinkedHashMap<>();
        //#if MC >= 11900
        for (Field field : Options.class.getDeclaredFields()) if (field.getType() == OptionInstance.class) add(all, () -> of((OptionInstance<?>) read(field, options()), all.keySet(), field.getName()));
        //#else
        for (Field field : Option.class.getDeclaredFields()) if (Option.class.isAssignableFrom(field.getType())) add(all, () -> of((Option) read(field, null)));
        //#endif
        for (SoundSource source : SoundSource.values()) {
            //#if MC >= 11903
            add(all, () -> of(options().getSoundSourceOptionInstance(source), all.keySet(), source.getName()));
            //#else
            add(all, () -> volume(source));
            //#endif
        }
        if (all.containsKey(SCALE)) all.put(SCALE, scale(all.get(SCALE).name));
        // A Mac always shows its own resolution.
        if (!System.getProperty("os.name").startsWith("Mac")) add(all, VideoPage::resolution);
        return all;
    }

    /** Minecraft's own offers every number up to the largest; these are the ones that make a difference in this window. */
    private static Setting scale(String name) {
        return new Setting(Setting.Kind.CHOICE, SCALE, name) {
            private List<Integer> sizes() { return GuiScale.sizes(Mc.mc().getWindow().getWidth(), Mc.mc().getWindow().getHeight(), Mc.mc().isEnforceUnicode()); }

            private int now() {
                //#if MC >= 11900
                return options().guiScale().get();
                //#else
                return options().guiScale;
                //#endif
            }

            private void use(int size) {
                //#if MC >= 11900
                options().guiScale().set(size);
                //#else
                options().guiScale = size;
                //#endif
                // Newer versions have done it already.
                if (Canvas.scale() != Mc.mc().getWindow().calculateScale(size, Mc.mc().isEnforceUnicode())) Mc.resizeInterface();
                options().save();
                GuiScale.changed();
            }

            @Override public String text() { return "The size of the hotbar, the chat and Minecraft's own screens."; }

            @Override public String value() { return GuiScale.size(sizes(), now()); }

            @Override public void step(int by) { use(GuiScale.next(sizes(), now(), by)); }

            @Override public boolean plain() { return now() == 0; }

            @Override public void reset() { use(0); }
        };
    }

    /** What the player should not see on this computer. It counts as known, not as forgotten. */
    public static boolean elsewhere(String id) {
        String system = SYSTEMS.get(id), here = System.getProperty("os.name").toLowerCase(java.util.Locale.ROOT);
        return id.equals(SNOOPER) || system != null && !here.startsWith(system);
    }

    /** One that cannot be read must not take the others along. It is still on Minecraft's own page, which General leads to. */
    private static void add(Map<String, Setting> all, java.util.function.Supplier<Setting> from) {
        try {
            Setting setting = from.get();
            if (setting == null) return;
            setting.text();
            all.put(setting.id, setting);
        } catch (RuntimeException | LinkageError unusual) {
            com.atw.modern.Atw.log("An option stays on Minecraft's page: " + unusual);
        }
    }

    private static Object read(Field field, Object of) {
        try {
            field.setAccessible(true);
            return field.get(of);
        } catch (ReflectiveOperationException closed) { throw new IllegalStateException(closed); }
    }

    static String key(Component words) {
        //#if MC >= 11900
        return words.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents ? ((net.minecraft.network.chat.contents.TranslatableContents) words.getContents()).getKey() : words.getString();
        //#else
        return words instanceof net.minecraft.network.chat.TranslatableComponent ? ((net.minecraft.network.chat.TranslatableComponent) words).getKey() : words.getString();
        //#endif
    }

    /** Labels often repeat the name: "FOV: Normal". */
    private static String value(Component label, String name) {
        String all = label.getString();
        return all.startsWith(name) && all.length() > name.length() ? all.substring(name.length()).replaceFirst("^\\s*[:\uff1a]\\s*", "") : all;
    }

    /** Whether it says On or Off, as a switch does, and not two words of its own. */
    private static boolean switches(Object value, String label) {
        return value instanceof Boolean && label.equals(((Boolean) value ? CommonComponents.OPTION_ON : CommonComponents.OPTION_OFF).getString());
    }

    /** Everything a change needs that Minecraft does in its screens and not in the option. */
    private static void changed(boolean save) {
        if (save) options().save();
        VideoPage.warn();
    }

    // ---- What only some can do

    private static boolean usable(String id) {
        switch (id) {
            case "options.narrator":
                //#if MC >= 11900
                return Mc.mc().getNarrator().isActive();
                //#else
                return net.minecraft.client.gui.chat.NarratorChatListener.INSTANCE.isActive();
                //#endif
            //#if MC >= 12111
            case "options.maxAnisotropy": return options().textureFiltering().get() == net.minecraft.client.TextureFilteringMethod.ANISOTROPIC;
            //#endif
            //#if MC >= 11904
            case "options.accessibility.high_contrast": return Mc.mc().getResourcePackRepository().getAvailableIds().contains("high_contrast");
            //#endif
            //#if MC >= 12103
            case "options.rotateWithMinecart": return Mc.mc().level != null && Mc.mc().level.enabledFeatures().contains(net.minecraft.world.flag.FeatureFlags.MINECART_IMPROVEMENTS);
            //#endif
            //#if MC >= 260200
            case "options.inGameNotification": return Mc.mc().getPlayerSocialManager().isFriendListEnabled();
            //#endif
            //#if MC >= 11903
            case "options.telemetry.button": return Mc.mc().extraTelemetryAvailable();
            //#endif
            default: return true;
        }
    }

    private static String why(String id) {
        switch (id) {
            case "options.narrator": return I18n.get("options.narrator.notavailable");
            case "options.maxAnisotropy": return "Only with anisotropic texture filtering.";
            case "options.accessibility.high_contrast": return I18n.get("options.accessibility.high_contrast.error.tooltip");
            case "options.rotateWithMinecart": return "Only in worlds with the minecart experiment.";
            case "options.inGameNotification": return "Needs the friends list.";
            default: return "Minecraft does not offer this here.";
        }
    }

    // ---- One option

    //#if MC >= 11900
    /** What a set of values can do. Its interfaces are closed to us before 26.2 and their names are scrambled, so the methods are found by what they take and return. */
    private static final class Shape {
        Method to, from, list, setter;
        boolean atOnce = true, cycles;
        final Object values;

        Shape(Object values) {
            this.values = values;
            look(values.getClass());
        }

        private void look(Class<?> type) {
            if (type == null || type == Object.class) return;
            for (Class<?> each : type.getInterfaces()) {
                Method own = null;
                boolean slides = false;
                for (Method method : each.getDeclaredMethods()) {
                    if (java.lang.reflect.Modifier.isStatic(method.getModifiers())) continue;
                    Class<?>[] takes = method.getParameterTypes();
                    Class<?> gives = method.getReturnType();
                    if (takes.length == 1 && takes[0] == Object.class && gives == double.class) { to = method; slides = true; }
                    else if (takes.length == 1 && takes[0] == double.class && gives == Object.class) { from = method; slides = true; }
                    else if (takes.length == 0 && gives == LIST) list = method;
                    else if (takes.length == 0 && gives == boolean.class) own = method;
                    //#if MC < 260400
                    else if (takes.length == 0 && gives.isInterface() && gives != LIST && gives.getDeclaredMethods().length == 1 && gives.getDeclaredMethods()[0].getParameterCount() == 2) setter = method;
                    //#endif
                }
                if (own != null) {
                    if (slides) atOnce = (Boolean) call(own, values);
                    else cycles = (Boolean) call(own, values);
                }
                look(each);
            }
            look(type.getSuperclass());
        }

        boolean slider() { return to != null && from != null && !(list != null && (cycles || MODERN)); }

        double share(Object value) { return (Double) call(to, values, value); }

        Object at(double share) { return call(from, values, share); }

        List<?> choices() {
            //#if MC >= 260400
            return ((net.minecraft.client.gui.components.AbstractCycleButton.ValueListSupplier<?>) call(list, values)).getSelectedList();
            //#else
            return ((net.minecraft.client.gui.components.CycleButton.ValueListSupplier<?>) call(list, values)).getSelectedList();
            //#endif
        }

        void set(OptionInstance<Object> option, Object value) {
            Object way = setter == null ? null : call(setter, values);
            if (way == null) option.set(value);
            else call(setter.getReturnType().getDeclaredMethods()[0], way, option, value);
        }

        private static Object call(Method method, Object on, Object... with) {
            try {
                method.setAccessible(true);
                return method.invoke(on, with);
            } catch (InvocationTargetException thrown) {
                throw new IllegalStateException(thrown.getCause());
            } catch (IllegalAccessException closed) { throw new IllegalStateException(closed); }
        }
    }

    //#if MC >= 260400
    private static final boolean MODERN = true;
    private static final Class<?> LIST = net.minecraft.client.gui.components.AbstractCycleButton.ValueListSupplier.class;
    //#else
    private static final boolean MODERN = false;
    private static final Class<?> LIST = net.minecraft.client.gui.components.CycleButton.ValueListSupplier.class;
    //#endif

    @SuppressWarnings("unchecked")
    private static Setting of(OptionInstance<?> from, Set<String> known, String field) {
        if (from == null) return null;
        OptionInstance<Object> option = (OptionInstance<Object>) from;
        OptionAccess inside = (OptionAccess) (Object) option;
        String called = key(inside.atw$caption()), caption = inside.atw$caption().getString();
        // Since 26.3 the F3 screen has a scale with the same name. It must not stand in for the real one.
        String id = known.contains(called) ? "options." + field : called, name = id.equals(DEBUG_SCALE) ? "Scale of the F3 screen" : id.equals(CHAT_DELAY) ? "Chat delay" : caption;
        Shape shape = new Shape(option.values());
        boolean slider = shape.slider();
        Setting.Kind kind = switches(option.get(), value(inside.atw$label().apply(option.get()), caption)) ? Setting.Kind.SWITCH : slider ? Setting.Kind.SLIDER : shape.list != null ? Setting.Kind.CHOICE : null;
        if (kind == null) return null;
        return new Setting(kind, id, name) {
            /** What the slider in the hand would set. */
            private Object waiting;

            private void put(Object value, boolean save) {
                boolean other = !Objects.equals(value, option.get());
                if (other) shape.set(option, value);
                // The first change only makes Lunar let go, and puts back what was set before.
                if (other && id.equals(GAMMA) && !Objects.equals(value, option.get())) shape.set(option, value);
                if (other || save) changed(save);
            }

            /** Lunar's Lighting mod sets the brightness to 10000. */
            private boolean held() { return id.equals(GAMMA) && option.get() instanceof Double && (Double) option.get() > 1; }

            private Object now() { return waiting != null ? waiting : option.get(); }

            @Override public boolean usable() { return GameOptions.usable(id); }

            @Override public String text() {
                if (held()) return "The Lighting mod makes everything bright now. A change here turns that off.";
                String tip = tip(inside, now());
                return usable() ? tip : tip.isEmpty() ? why(id) : why(id) + "\n" + tip;
            }

            @Override public String note() { return tip(inside, now()).startsWith(I18n.get("options.needsRestart")) ? "After a restart" : ""; }

            @Override public boolean on() { return Boolean.TRUE.equals(option.get()); }

            @Override public void flip() { put(!on(), true); }

            @Override public String value() {
                return held() ? "Full bright" : words(now());
            }

            private String words(Object value) {
                String plain = number(id, value), said = plain != null ? plain : GameOptions.value(inside.atw$label().apply(value), caption);
                return plain == null && slider ? amount(said) : said;
            }

            @Override public String digits() { return kind != Kind.SLIDER ? null : held() ? "" : com.atw.rebrand.skin.Numbers.field(now(), share(), shape::at, this::words); }

            @Override public void type(double number) {
                Object value = com.atw.rebrand.skin.Numbers.nearest(number, shape::at, shape::share, this::words);
                waiting = null;
                if (value != null) put(value, true);
            }

            @Override public void step(int by) {
                List<?> choices = shape.choices();
                if (!choices.isEmpty()) put(choices.get(Math.floorMod(choices.indexOf(option.get()) + by, choices.size())), true);
            }

            @Override public double share() { return shape.share(now()); }

            @Override public void slide(double share, boolean done) {
                Object value = shape.at(share);
                boolean waits = HEAVY.contains(id) || !shape.atOnce;
                waiting = waits && !done ? value : null;
                if (!waits || done) put(value, done);
            }

            @Override public boolean plain() { return Objects.equals(inside.atw$first(), option.get()); }

            @Override public void reset() { put(inside.atw$first(), true); }
        };
    }

    /** Minecraft writes "Normal", "Quake Pro", "*yawn*" and "Moody" on some sliders. A number says how much it is. */
    private static String number(String id, Object value) {
        if (id.equals(FOV)) return String.valueOf(value);
        if (id.equals(SENSITIVITY)) return Math.round((Double) value * 200) + "%";
        if (id.equals(GAMMA)) return Math.round((Double) value * 100) + "%";
        if (id.equals("options.mouseWheelSensitivity")) return Math.round((Double) value * 100) + "%";
        if (id.equals("options.accessibility.menu_background_blurriness")) return (Integer) value * 10 + "%";
        // Minecraft counts ticks here.
        if (id.equals("options.sprintWindow") && (Integer) value > 0) return String.format(java.util.Locale.ROOT, "%.2f seconds", (Integer) value / 20.0);
        return id.equals(DEBUG_SCALE) && (Integer) value < 0 ? "Same as GUI scale" : null;
    }

    /** Some sliders say their name in other words than the option has: "Chunk Fade: 0.75 second(s)". */
    static String amount(String label) { return label.replaceFirst("^[^:\uff1a\\d]+[:\uff1a]\\s*(?=.)", "").replace("second(s)", "seconds"); }

    private static String tip(OptionAccess inside, Object value) {
        //#if MC >= 11903
        var tip = inside.atw$tip().apply(value);
        if (tip == null) return "";
        //#if MC >= 260400
        StringBuilder out = new StringBuilder();
        for (Component line : ((com.atw.modern.mixin.TipAccess) tip).atw$words()) out.append(out.length() == 0 ? "" : "\n").append(line.getString());
        return out.toString();
        //#else
        return ((com.atw.modern.mixin.TipAccess) tip).atw$words().getString();
        //#endif
        //#else
        return lines(inside.atw$tip().apply(Mc.mc()).apply(value));
        //#endif
    }
    //#endif

    //#if MC < 11903
    /** Older tooltips are already cut into lines. */
    private static String lines(List<net.minecraft.util.FormattedCharSequence> lines) {
        StringBuilder out = new StringBuilder();
        if (lines != null) for (net.minecraft.util.FormattedCharSequence line : lines) {
            if (out.length() > 0) out.append(' ');
            line.accept((at, style, letter) -> { out.appendCodePoint(letter); return true; });
        }
        return out.toString();
    }

    private static Setting volume(SoundSource source) {
        return new Setting(Setting.Kind.SLIDER, "soundCategory." + source.getName(), I18n.get("soundCategory." + source.getName())) {
            @Override public double share() { return options().getSoundSourceVolume(source); }

            @Override public String value() { return share() == 0 ? CommonComponents.OPTION_OFF.getString() : Math.round(share() * 100) + "%"; }

            @Override public void slide(double share, boolean done) {
                options().setSoundCategoryVolume(source, (float) share);
                if (done) options().save();
            }

            @Override public String digits() { return String.valueOf(Math.round(share() * 100)); }

            @Override public void type(double number) { slide(Math.max(0, Math.min(1, number / 100)), true); }

            @Override public boolean plain() { return share() == 1; }

            @Override public void reset() { slide(1, true); }
        };
    }
    //#endif

    //#if MC < 11900
    /** The options of 1.16.5 to 1.18.2. They do not know what they were at first, so these rows cannot be reset. */
    private static Setting of(Option option) {
        if (option == null) return null;
        Component caption = ((OptionAccess) option).atw$caption();
        String id = key(caption), name = caption.getString();
        Setting.Kind kind = option instanceof ProgressOption ? Setting.Kind.SLIDER : switches(option, name) ? Setting.Kind.SWITCH : Setting.Kind.CHOICE;
        return new Setting(kind, id, name) {
            private double waiting = Double.NaN;

            @Override public boolean usable() { return GameOptions.usable(id); }

            @Override public String text() {
                //#if MC >= 11700
                AbstractWidget button = widget(option);
                String tip = button instanceof net.minecraft.client.gui.components.TooltipAccessor ? lines(((net.minecraft.client.gui.components.TooltipAccessor) button).getTooltip()) : "";
                //#else
                widget(option);
                String tip = option.getTooltip().map(GameOptions::lines).orElse("");
                //#endif
                return usable() ? tip : why(id);
            }

            @Override public boolean on() { return GameOptions.on(option); }

            @Override public void flip() { step(1); }

            @Override public String value() {
                if (Double.isNaN(waiting)) return GameOptions.value(label(option), name);
                // The label reads the option itself, so the waiting value goes in for a moment.
                return String.valueOf(Math.round(((ProgressOption) option).toValue(waiting)));
            }

            @Override public void step(int by) {
                turn(option, by);
                changed(true);
            }

            @Override public double share() {
                ProgressOption slider = (ProgressOption) option;
                return Double.isNaN(waiting) ? slider.toPct(slider.get(options())) : waiting;
            }

            @Override public void slide(double share, boolean done) {
                ProgressOption slider = (ProgressOption) option;
                boolean waits = HEAVY.contains(id);
                waiting = waits && !done ? slider.toPct(slider.toValue(share)) : Double.NaN;
                if ((!waits || done) && slider.toValue(share) != slider.get(options())) slider.set(options(), slider.toValue(share));
                if (done) changed(true);
            }
        };
    }

    private static AbstractWidget widget(Option option) { return option.createButton(options(), 0, 0, 150); }

    //#if MC >= 11700
    /** These options only show themselves through their button, so it is asked, and turned with its wheel. */
    private static boolean switches(Option option, String name) {
        Object value = ((net.minecraft.client.gui.components.CycleButton<?>) widget(option)).getValue();
        return switches(value, value(label(option), name));
    }

    private static boolean on(Option option) { return Boolean.TRUE.equals(((net.minecraft.client.gui.components.CycleButton<?>) widget(option)).getValue()); }

    private static Component label(Option option) { return option instanceof ProgressOption ? ((ProgressOption) option).getMessage(options()) : widget(option).getMessage(); }

    private static void turn(Option option, int by) { widget(option).mouseScrolled(0, 0, -by); }
    //#else
    private static boolean switches(Option option, String name) { return option instanceof BooleanOption; }

    private static boolean on(Option option) { return ((BooleanOption) option).get(options()); }

    private static Component label(Option option) {
        return option instanceof ProgressOption ? ((ProgressOption) option).getMessage(options()) : option instanceof CycleOption ? ((CycleOption) option).getMessage(options()) : ((BooleanOption) option).getMessage(options());
    }

    private static void turn(Option option, int by) {
        if (option instanceof BooleanOption) ((BooleanOption) option).toggle(options());
        else ((CycleOption) option).toggle(options(), by);
    }
    //#endif
    //#endif
}
