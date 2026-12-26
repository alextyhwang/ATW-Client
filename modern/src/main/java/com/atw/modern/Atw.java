package com.atw.modern;

import com.atw.modern.feature.*;
import com.atw.modern.game.Canvas;
import com.atw.modern.game.Mc;
import com.atw.modern.game.View;
import com.atw.modern.menu.Menus;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.client.Minecraft;

/** What the hooks call. A fault in one part never reaches the game: Part switches off what keeps failing, and what we cannot do without is logged once. */
public final class Atw {
    private static final Set<String> reported = new HashSet<>();
    private static final Set<Integer> held = new HashSet<>();
    public static final Minimap minimap = new Minimap();
    public static final LevelTags tags = new LevelTags();

    private Atw() {}

    public static void log(String line) {
        System.out.println("[ATW] " + line);
    }

    public static void guard(String part, Runnable work) { tried(part, work); }

    /** False when it failed, which is written down once for each kind of error. */
    public static boolean tried(String part, Runnable work) {
        try {
            work.run();
            return true;
        } catch (Throwable t) {
            if (reported.add(part + t.getClass())) {
                log(part + " failed: " + t);
                t.printStackTrace();
            }
            return false;
        }
    }

    public static final boolean MAC = System.getProperty("os.name", "").startsWith("Mac");

    /** Whether work of a tick that nobody waits for comes in the frames after it. By itself only on the versions and systems it was measured on. */
    public static final String AFTER_TICK =
            //#if MC == 260401 || MC == 260300
            String.valueOf(!MAC);
            //#elif MC == 260200 || MC == 12111
            String.valueOf(System.getProperty("os.name", "").startsWith("Windows"));
            //#else
            "false";
            //#endif

    /** At the beginning of a frame, before its ticks. */
    public static void frame() {
        Part.MINIMAP.run(minimap::frame);
        guard("Random blocks", com.atw.modern.game.RandomBlocks::frame);
    }

    public static void tick() {
        guard("Menus", Menus::tick);
        guard("Menu link", com.atw.modern.link.Bridge::tick);
        guard("Lunar's minimap", com.atw.modern.link.LunarMap::tick);
        guard("Start", com.atw.modern.link.Start::tick);
        guard("Leaving", com.atw.rebrand.skin.Show::tick);
        guard("Shaders", com.atw.rebrand.skin.Shaders::tick);
        guard("Test", Selftest::tick);
        Part.MARKS.run(NameMarks::tick);
        if (Mc.mc().player == null || Mc.mc().level == null) {
            guard("Leave", () -> {
                BaseAlert.reset();
                tags.leave();
                minimap.leave();
            });
            return;
        }
        guard("Keys", Atw::keys);
        Part.MINIMAP.run(minimap::tick);
        Part.ALERTS.run(BaseAlert::tick);
        Part.LEVEL_HEAD.run(tags::tick);
        guard("Broken parts", Part::tell);
    }

    private static boolean pressed(int key) {
        boolean down = Mc.down(key);
        return down ? held.add(key) : held.remove(key) && false;
    }

    private static void keys() {
        Config c = Config.get();
        if (Mc.screen() != null) {
            held.clear();
            return;
        }
        if (pressed(c.keySafeWalk)) SafeWalk.toggle();
        if (pressed(c.keyBigMap)) minimap.big = !minimap.big;
        if (pressed(c.keyMapPointer)) minimap.point();
        if (pressed(c.keyZoomIn)) minimap.zoom("in");
        if (pressed(c.keyZoomOut)) minimap.zoom("out");
        if (pressed(c.keyZoomReset)) minimap.zoom("auto");
    }

    /** The left button, before anybody else hears of it. True when it was meant for something of ours on top of Lunar's editor. */
    public static boolean mouse(boolean down) {
        boolean[] ours = {false};
        guard("Click", () -> ours[0] = com.atw.modern.menu.Menus.ours() && com.atw.rebrand.skin.PauseMenu.pressInEditor(down) || minimap.mouse(down));
        return ours[0];
    }

    /** Under the game's own HUD, in every frame: Lunar shows a picture of the HUD for 50 ms, and in it the map and what belongs to a place in the world would move in steps. */
    public static void fresh(Canvas canvas, float partial) {
        minimap.covers = false;
        if (Mc.mc().player == null || Mc.mc().level == null || Mc.hudHidden()) return;
        canvas.push();
        canvas.below();
        try {
            View[] view = {null};
            guard("World marks", () -> view[0] = new View(partial));
            if (view[0] != null) {
                Part.PATHS.run(() -> Projectiles.draw(canvas, view[0], partial));
                Part.ZONE.run(() -> OptimalZone.draw(canvas, view[0], partial));
                Part.LEVEL_HEAD.run(() -> tags.draw(canvas, view[0], partial));
            }
            Part.MINIMAP.run(() -> minimap.draw(canvas, partial));
        } finally {
            canvas.pop();
            canvas.flush();
        }
    }

    /** Called with the game's own HUD, so F1 and the camera stay in step with it. With Lunar's HUD caching that is 20 times a second. */
    public static void hud(Canvas canvas, float partial) {
        Minecraft mc = Mc.mc();
        if (mc.player == null || mc.level == null || Mc.hudHidden()) return;
        if (com.atw.modern.menu.Menus.ours() && !tried("Options", () -> com.atw.rebrand.skin.PauseMenu.drawInEditor(canvas))) com.atw.modern.menu.Menus.editorFailed();
        Part.ALERTS.run(() -> BaseAlert.draw(canvas));
        if (com.atw.modern.menu.Menus.waiting()) canvas.centered("Opening", Canvas.width() / 2, Canvas.height() / 2, 0xFFF0F0F4, true);
    }

    /** True when the line was ours and must not reach the server. */
    public static boolean command(String line) {
        boolean[] ours = {false};
        guard("Commands", () -> ours[0] = Commands.run(line));
        return ours[0];
    }
}
