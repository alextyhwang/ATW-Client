package com.atw.rebrand.skin;

import com.atw.modern.Atw;
import com.atw.modern.game.Batch;
import com.atw.modern.game.Canvas;
import com.atw.modern.game.Mc;
import com.atw.modern.menu.AtwScreen;
import com.atw.modern.menu.Menus;
import com.atw.modern.old.DynamicTexture;
import com.atw.modern.old.Minecraft;
import com.atw.modern.old.Textures;
import java.awt.image.BufferedImage;
import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.*;
import net.minecraft.client.gui.screens.inventory.*;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.gui.screens.worldselection.SelectWorldScreen;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;

/**
 * Minecraft's own screens: options, worlds, servers and the rest, as weave-mods/atw-rebrand's class of
 * the same name draws them. Sizes, clicks and dragging stay the game's. Every method says whether it
 * drew; after an error none does, and the game's own look is back until the next start.
 */
public final class GameButtons {
    /** What may change on a screen: nothing, its controls, or its background as well. */
    private static final int NOTHING = 0, CONTROLS = 1, ALL = 2;
    private static final Map<Class<?>, Integer> KINDS = new HashMap<>();
    private static boolean failed = Menus.plain();
    private static final java.util.Set<Class<?>> TOLD = new java.util.HashSet<>();

    private GameButtons() {}

    private static boolean fail(Throwable error) {
        // Minecraft draws this one itself; the next is tried again.
        if (TOLD.add(error.getClass())) Atw.log("A control of Minecraft's was left to it: " + error);
        return false;
    }

    private static int kind(Screen screen) {
        return failed || screen == null ? NOTHING : KINDS.computeIfAbsent(screen.getClass(), type -> kindOf(screen, type.getName()));
    }

    private static int kindOf(Screen screen, String name) {
        if (screen instanceof AtwScreen || name.startsWith("com.moonsworth.") || name.startsWith("com.lunarclient.")) return NOTHING;
        if (screen instanceof AbstractContainerScreen || screen instanceof ChatScreen || sign(screen)) return NOTHING;
        // Screens of other mods draw more than their buttons, and that was made for the game's background.
        if (!name.startsWith("net.minecraft.") && !name.startsWith("com.mojang.realmsclient.")) return CONTROLS;
        return screen instanceof TitleScreen || screen instanceof WinScreen || screen instanceof DeathScreen || screen instanceof PauseScreen || screen instanceof ErrorScreen
                || screen instanceof BookViewScreen || screen instanceof BookEditScreen || screen instanceof AbstractCommandBlockEditScreen || screen instanceof StructureBlockEditScreen
                || screen instanceof JigsawBlockEditScreen || screen instanceof net.minecraft.client.gui.screens.advancements.AdvancementsScreen ? CONTROLS : ALL;
    }

    private static boolean sign(Screen screen) {
        //#if MC >= 11903
        return screen instanceof AbstractSignEditScreen;
        //#else
        return screen instanceof SignEditScreen;
        //#endif
    }

    private static boolean controls() { return !failed && kind(Mc.screen()) != NOTHING; }

    /** Whether this screen gets our background. The parts the game would draw for it are then left out. */
    public static boolean covers(Screen screen) { return kind(screen) == ALL; }

    // ---- background and lists

    private static Object drawn;

    /** The dimmed lobby, or the softened game while a world is open. */
    public static boolean background(Canvas canvas, Screen screen) {
        if (!covers(screen)) return false;
        try {
            open(canvas);
            try { Backdrop.window(); }
            finally { Paint.close(); }
            drawn = canvas.frame();
            return true;
        } catch (RuntimeException | LinkageError error) {
            fail(error);
            // Behind Minecraft's screens would be a panorama, which is Lunar's.
            com.atw.modern.menu.Safe.ground(canvas);
            return true;
        }
    }

    /** The slightly darker panel under the rows of a list. */
    public static boolean list(Canvas canvas, int left, int top, int width, int height) {
        Screen screen = Mc.screen();
        if (!covers(screen)) return false;
        //#if MC < 12005
        // Some screens leave the whole background to their list.
        if (drawn != canvas.frame() && !background(canvas, screen)) return false;
        //#endif
        return panel(canvas, left, top, width, height);
    }

    /** Behind a row of tabs. */
    public static boolean header(Canvas canvas, int width, int height) { return covers(Mc.screen()) && panel(canvas, 0, 0, width, height); }

    private static boolean panel(Canvas canvas, int left, int top, int width, int height) {
        try {
            float unit = open(canvas);
            try {
                Paint.begin();
                Paint.rect(left * unit, top * unit, width * unit, height * unit, 0x99141418);
                Paint.end();
            } finally { Paint.close(); }
            return true;
        } catch (RuntimeException | LinkageError error) {
            return fail(error);
        }
    }

    // ---- controls

    /** What is remembered of a control between frames, so its label is measured once. */
    private static final class Control {
        Component words;
        Mc.Label label;
        String shown;
        int room, size, width;
        float unit;
        boolean accent, pressed;
        float lit;
    }

    private static final Map<Object, Control> CONTROLS_SEEN = new WeakHashMap<>();
    /** The control whose body was drawn last, and where, for the label that follows. */
    private static AbstractWidget last;
    private static Canvas lastCanvas;

    private static float open(Canvas canvas) {
        Minecraft.canvas = canvas;
        Paint.alpha = 1;
        Paint.lift = 0;
        return Paint.open();
    }

    /** Edge, glow and shadow follow the GUI scale here, not the window: an edge of two units on a button of twenty. */
    private static float scale(int height, float unit) { return Paint.s = unit / 2 * Math.min(1, height / 16f); }

    private static int face(int height, float unit) { return Math.round(height * unit) - Math.max(1, Math.round(Surface.Size.SMALL.edge * Paint.s)); }

    /** Draws a button without its label, or the groove of a slider. */
    public static boolean body(Canvas canvas, AbstractWidget widget) {
        last = null;
        if (!controls()) return false;
        try {
            Control control = CONTROLS_SEEN.computeIfAbsent(widget, ignored -> new Control());
            boolean over = Mc.lit(widget) && widget.active;
            control.lit = Surface.hover(widget, over);
            control.pressed = false;
            float unit = open(canvas);
            try {
                int x = Mc.x(widget), y = Mc.y(widget), width = widget.getWidth(), height = widget.getHeight();
                scale(height, unit);
                if (widget instanceof AbstractSliderButton) {
                    control.accent = false;
                    Surface.groove(x * unit, y * unit, width * unit, height * unit, widget.active);
                } else {
                    control.accent = widget.active && primary(widget);
                    control.pressed = over && Mc.screen().isDragging() && !Mc.marked(widget);
                    raised(x, y, width, height, unit, control.accent, control.lit, control.pressed, widget.active);
                }
                if (Mc.marked(widget)) mark(x, y, width, height, unit, Surface.TEXT);
            } finally { Paint.close(); }
            last = widget;
            lastCanvas = canvas;
            return true;
        } catch (RuntimeException | LinkageError error) {
            return fail(error);
        }
    }

    private static void raised(int x, int y, int width, int height, float unit, boolean accent, float lit, boolean pressed, boolean enabled) {
        if (!enabled) Face.draw(Face.OFF, accent, x, y, width, height, unit, 1);
        else if (pressed) Face.draw(Face.PRESSED, accent, x, y, width, height, unit, 1);
        else {
            Face.draw(Face.REST, accent, x, y, width, height, unit, 1);
            if (lit > 0) Face.draw(Face.LIT, accent, x, y, width, height, unit, lit);
        }
    }

    private static void mark(int x, int y, int width, int height, float unit, int color) {
        Paint.begin();
        Paint.outline(x * unit, y * unit, width * unit, height * unit, Math.max(1, Math.round(unit / 2)), color);
        Paint.end();
    }

    /** The label of the control just drawn. False leaves it to the game, which knows more kinds of text. */
    public static boolean label(AbstractWidget widget) {
        if (failed || last != widget) return false;
        try {
            Control control = CONTROLS_SEEN.get(widget);
            boolean slider = widget instanceof AbstractSliderButton;
            int color = !widget.active ? Surface.OFF : control.pressed ? Paint.brighten(control.accent ? Surface.ON_ACCENT : Surface.TEXT, 0.94f)
                    : Paint.mix(control.accent ? Surface.ON_ACCENT : Surface.TEXT, Surface.LIT, control.lit);
            float unit = open(lastCanvas);
            try {
                scale(widget.getHeight(), unit);
                return words(control, widget, Mc.x(widget), Mc.y(widget), widget.getWidth(), face(widget.getHeight(), unit), unit, control.pressed && !slider ? Math.max(1, Math.round(3 * Paint.s)) : 0, color);
            } finally { Paint.close(); }
        } catch (RuntimeException | LinkageError error) {
            return fail(error);
        }
    }

    private static final int CAPITALS = 7;

    private static boolean words(Control control, AbstractWidget widget, int x, int y, int width, int face, float unit, int move, int color) {
        int room = Math.round((width - 4) * unit);
        if (control.words != widget.getMessage() || control.room != room || control.unit != unit) measure(control, widget.getMessage(), room, unit);
        if (control.label.special) return false;
        if (control.shown.isEmpty()) return true;
        if (control.label.red && widget.active) color = 0xFFFF9A9A;
        // The last letter's gap and half of the shadow count, or the words look off center.
        int size = control.size, left = Math.round(x * unit + (width * unit - (control.width - 1) * size) / 2), top = Math.round(y * unit + move + (face - (CAPITALS + 0.5f) * size) / 2);
        Minecraft.canvas.push();
        Minecraft.canvas.translate(left, top);
        Minecraft.canvas.scale(size, size);
        Minecraft.canvas.label(control.shown, Surface.TEXT_SHADOW, color);
        Minecraft.canvas.pop();
        return true;
    }

    /** Whole pixels per font pixel: the GUI scale, or less for words that would leave the button. */
    private static void measure(Control control, Component words, int room, float unit) {
        control.words = words;
        control.room = room;
        control.unit = unit;
        control.label = Mc.label(words);
        String text = Mc.plain(control.label.text.toString());
        int size = Math.max(1, Math.round(unit)), width = Canvas.textWidth(text);
        while (size > 1 && width * size > room) size--;
        if (width * size > room) {
            while (!text.isEmpty() && Canvas.textWidth(text + "...") * size > room) text = text.substring(0, text.length() - 1);
            text = text.trim() + "...";
            width = Canvas.textWidth(text);
        }
        control.shown = text;
        control.size = size;
        control.width = width;
    }

    /** The raised part of a slider. A fifth darker than a button at rest: the label runs across it. */
    public static boolean handle(AbstractWidget slider, double value) {
        if (failed || last != slider) return false;
        try {
            Control control = CONTROLS_SEEN.get(slider);
            float unit = open(lastCanvas);
            try {
                int x = Mc.x(slider) + (int) (value * (slider.getWidth() - 8)), y = Mc.y(slider), height = slider.getHeight();
                scale(height, unit);
                if (!slider.active) Face.draw(Face.OFF, false, x, y, 8, height, unit, 1);
                else {
                    Face.draw(Face.DIM, true, x, y, 8, height, unit, 1);
                    if (control.lit > 0) Face.draw(Face.EVEN, true, x, y, 8, height, unit, control.lit);
                }
            } finally { Paint.close(); }
            return true;
        } catch (RuntimeException | LinkageError error) {
            return fail(error);
        }
    }

    /** All of a slider. */
    public static boolean slider(Canvas canvas, AbstractWidget slider, double value) {
        if (!body(canvas, slider) || !handle(slider, value)) return false;
        if (!label(slider)) canvas.centered(slider.getMessage().getString(), Mc.x(slider) + slider.getWidth() / 2, Mc.y(slider) + (slider.getHeight() - 8) / 2, Surface.TEXT, true);
        return true;
    }

    private static final String[] CHECK = {"......#", ".....##", "#...##.", "##.##..", ".###...", "..#...."};

    /** Drawn over the game's own box, which is as large. */
    public static void checkbox(Canvas canvas, AbstractWidget box, boolean on, int size) {
        if (!controls()) return;
        try {
            float unit = open(canvas), over = Surface.hover(box, Mc.lit(box) && box.active);
            try {
                int x = Mc.x(box), y = Mc.y(box);
                scale(size, unit);
                if (on) {
                    raised(x, y, size, size, unit, true, over, false, box.active);
                    int cell = Math.max(1, Math.round(unit * size / 14)), face = face(size, unit);
                    Paint.begin();
                    float left = Math.round(x * unit + (size * unit - 7 * cell) / 2), top = Math.round(y * unit + (face - 6 * cell) / 2f);
                    Paint.cells(CHECK, left, top + cell, cell, Surface.TEXT_SHADOW);
                    Paint.cells(CHECK, left, top, cell, box.active ? Surface.ON_ACCENT : Surface.OFF);
                    Paint.end();
                } else {
                    Surface.groove(x * unit, y * unit, size * unit, size * unit, box.active);
                    mark(x, y, size, size, unit, Paint.mix(0xFF53555D, Surface.QUIET, over));
                }
                if (Mc.marked(box)) mark(x, y, size, size, unit, Surface.TEXT);
            } finally { Paint.close(); }
        } catch (RuntimeException | LinkageError error) {
            fail(error);
        }
    }

    /** The recess of a text field. The writing in it stays the game's. */
    public static boolean field(Canvas canvas, int x, int y, int width, int height, boolean enabled, boolean writing) {
        if (!controls()) return false;
        try {
            float unit = open(canvas);
            try {
                scale(height, unit);
                Surface.groove(x * unit, y * unit, width * unit, height * unit, enabled);
                if (writing) mark(x, y, width, height, unit, Surface.QUIET);
            } finally { Paint.close(); }
            return true;
        } catch (RuntimeException | LinkageError error) {
            return fail(error);
        }
    }

    /** A tab with its label. The chosen one has the accent. */
    public static boolean tab(Canvas canvas, AbstractWidget tab, boolean chosen) {
        if (!controls()) return false;
        try {
            Control control = CONTROLS_SEEN.computeIfAbsent(tab, ignored -> new Control());
            float unit = open(canvas), over = Surface.hover(tab, Mc.lit(tab) && tab.active);
            try {
                int x = Mc.x(tab) + 1, y = Mc.y(tab) + 2, width = tab.getWidth() - 2, height = tab.getHeight() - 4;
                scale(height, unit);
                raised(x, y, width, height, unit, chosen, over, false, tab.active);
                if (Mc.marked(tab)) mark(x, y, width, height, unit, Surface.TEXT);
                words(control, tab, x, y, width, face(height, unit), unit, 0, !tab.active ? Surface.OFF : chosen ? Surface.ON_ACCENT : Paint.mix(Surface.TEXT, Surface.LIT, over));
            } finally { Paint.close(); }
            return true;
        } catch (RuntimeException | LinkageError error) {
            return fail(error);
        }
    }

    /** The one action a screen is there for. */
    private static boolean primary(AbstractWidget button) {
        Screen screen = Mc.screen();
        String key = screen instanceof JoinMultiplayerScreen ? "selectServer.select" : screen instanceof SelectWorldScreen ? "selectWorld.select" : null;
        return key != null && button.getMessage().getString().equals(I18n.get(key));
    }

    /**
     * The raised surface as a picture. Its glow and shadow are a thousand small shapes, too many to send for each
     * button and frame, so each height and state is painted once and stretched between its two ends.
     */
    private static final class Face {
        static final int REST = 0, LIT = 1, PRESSED = 2, OFF = 3, DIM = 4, EVEN = 5;
        private static final int MOST = 200;
        private static final Map<Long, Face> FACES = new HashMap<>();
        private static final Batch SHAPE = new Batch();
        private static float unit;

        private DynamicTexture picture;
        /** The picture's size, the space around the face for its shadow, and the ends that are not stretched. */
        private int width, height, around, end;

        /** x, y, width and height are the whole control in interface units, edge included. */
        static void draw(int look, boolean accent, int x, int y, int width, int height, float scale, float alpha) {
            int wide = Math.round(width * scale), high = Math.round(height * scale), left = Math.round(x * scale), top = Math.round(y * scale);
            if (wide < 1 || high < 1) return;
            Face face = of(look, accent ? Theme.accent() : null, wide, high, scale);
            float w = face.width, side = face.around + face.end, bottom = top - face.around + face.height;
            int color = Math.round(255 * alpha) << 24 | 0xFFFFFF;
            SHAPE.clear();
            if (face.end == 0) SHAPE.picture(left - face.around, top - face.around, left - face.around + w, bottom, 0, 0, 1, 1, color);
            else {
                float middle = (side + 0.5f) / w, from = left + face.end, to = left + wide - face.end;
                SHAPE.picture(left - face.around, top - face.around, from, bottom, 0, 0, side / w, 1, color);
                SHAPE.picture(from, top - face.around, to, bottom, middle, 0, middle, 1, color);
                SHAPE.picture(to, top - face.around, left + wide + face.around, bottom, (side + 1) / w, 0, 1, 1, color);
            }
            SHAPE.core(left, top, left + wide, top + high);
            Minecraft.canvas.draw(SHAPE, Textures.name(face.picture.getGlTextureId()));
        }

        private static Face of(int look, Theme.Accent accent, int wide, int high, float scale) {
            if (scale != unit || FACES.size() > MOST) {
                FACES.values().forEach(old -> old.picture.deleteGlTexture());
                FACES.clear();
                unit = scale;
            }
            int end = (int) Math.ceil(16 * Paint.s);
            if (wide > 2 * end) wide = 2 * end + 1;
            else end = 0;
            long key = (long) wide << 32 | (long) high << 8 | look << 4 | (accent == null ? 15 : accent.ordinal());
            Face face = FACES.get(key);
            if (face == null) FACES.put(key, face = new Face(look, accent, wide, high, end));
            return face;
        }

        private Face(int look, Theme.Accent accent, int wide, int high, int end) {
            Surface.Size size = Surface.Size.SMALL;
            float s = Paint.s;
            around = (int) Math.ceil((1.5f * size.softness + size.drop) * s) + 1;
            this.end = end;
            width = wide + 2 * around;
            height = high + 2 * around;
            float[] light = new float[4 * width * height];
            float over = look == LIT ? 1 : look == DIM ? -1 : 0;
            int face = high - Math.max(1, Math.round(size.edge * s));
            Paint.into(shape -> shape.paint(light, width, height), () -> Surface.raised(around, around, wide, face, size, accent, over, look == PRESSED, look != OFF));
            BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
            for (int y = 0, i = 0; y < height; y++) for (int x = 0; x < width; x++, i += 4) {
                // These two lie over another face, whose shadow is enough.
                boolean outside = x < around || x >= around + wide || y < around || y >= around + high;
                float alpha = light[i + 3];
                if (alpha <= 0 || outside && (look == LIT || look == EVEN)) continue;
                image.setRGB(x, y, Math.round(alpha * 255) << 24 | part(light[i], alpha) << 16 | part(light[i + 1], alpha) << 8 | part(light[i + 2], alpha));
            }
            picture = new DynamicTexture(image);
        }

        private static int part(float light, float alpha) { return Math.max(0, Math.min(255, Math.round(light / alpha))); }
    }
}
