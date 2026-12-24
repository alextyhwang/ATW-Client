package com.atw.rebrand.skin;

import static com.atw.rebrand.hook.LunarNames.*;

import java.util.Map;

/** Lunar's profiles as the design's list. Switching, editing and saving are Lunar's. */
final class ProfilesPage {
    private static final String[] ICONS = {"reach_display", "grass", "crosshair", "coordinates", "armorstatus", "minimap", "time_changer", "level_head"};
    private static final int MOST = 8;
    private static final Scroll SCROLL = new Scroll();

    private ProfilesPage() {}

    static void reset() { SCROLL.reset(); }

    static void wheel(int amount) { SCROLL.wheel(amount); }

    /** The icon chosen in Lunar's profile editor, or one of the design's. */
    static void icon(Object profile, int index, float x, float y, float size, Object matrix) {
        Object chosen = Lunar.call(profile, "getIcon");
        if (chosen == null) {
            Sprites.draw(ICONS[index % ICONS.length], Paint.x(x), Paint.y(y), size * Paint.s, false);
            return;
        }
        float s = Paint.s, inset = size * 0.12f;
        ModsWindow.inLunarUnits(() -> {
            net.minecraft.client.renderer.GlStateManager.color(1, 1, 1, 1);
            float cell = ModsWindow.cell(), side = (size - 2 * inset) * s / cell;
            Lunar.call(Lunar.type(ModsWindow.window(), GRAPHICS), DRAW_IMAGE, matrix, chosen, Paint.x(x + inset) / cell, Paint.y(y + inset) / cell, side, side);
        });
    }

    static void draw(Object window, Object matrix) {
        Map<Object, Object> all = Lunar.get(window, WINDOW_PROFILES);
        int count = all.size();
        SCROLL.measure((count + (count < MOST ? 1 : 0)) * 89 - 12, ModsWindow.END - ModsWindow.TOP);
        Page.clip(ModsWindow.LEFT, ModsWindow.TOP, ModsWindow.WIDTH, ModsWindow.END - ModsWindow.TOP);
        int index = 0;
        for (Map.Entry<Object, Object> entry : ModsWindow.list(all.entrySet()).stream().map(e -> (Map.Entry<Object, Object>) e).toList()) {
            row(window, matrix, entry.getKey(), entry.getValue(), index, ModsWindow.TOP + 89 * index - SCROLL.at());
            index++;
        }
        if (count < MOST) {
            float y = ModsWindow.TOP + 89 * index - SCROLL.at();
            boolean hovered = Page.area(ModsWindow.LEFT, y, ModsWindow.WIDTH, 77, button -> Lunar.call(Lunar.get(window, WINDOW_SAVE), PRESS, 0f, 0f, 0));
            Page.rect(ModsWindow.LEFT, y, ModsWindow.WIDTH, 77, hovered ? 0xFF303032 : 0xFF2A2A2C);
            Paint.begin();
            Icon.PLUS.draw(Paint.x(223), Paint.y(y + 29.5f), 18 * Paint.s, hovered ? Surface.LIT : Surface.QUIET, true);
            Paint.end();
            Page.text("New profile from these settings", 269, Page.top(y + 38.5f, 22), 22, hovered ? Surface.LIT : Surface.QUIET);
        }
        Page.unclip();
        SCROLL.bar(1256, ModsWindow.TOP, ModsWindow.END - ModsWindow.TOP);
    }

    private static void use(Object window, Object profile, Object component) {
        Map<Object, Object> all = Lunar.get(window, WINDOW_PROFILES);
        java.io.File before = null, now = Lunar.call(profile, "getFile");
        for (Object each : all.keySet()) if (Lunar.<Boolean>call(each, "isActive")) before = Lunar.call(each, "getFile");
        Lunar.call(component, PRESS, -1f, -1f, 0);
        if (before != null && now != null && Lunar.<Boolean>call(profile, "isActive")) ProfileKeys.switched(before.toPath(), now.toPath());
    }

    private static void row(Object window, Object matrix, Object profile, Object component, int index, float y) {
        if (y > ModsWindow.END || y + 77 < ModsWindow.TOP) return;
        boolean active = Lunar.<Boolean>call(profile, "isActive"), hovered = Page.over(ModsWindow.LEFT, y, ModsWindow.WIDTH, 77);
        Page.rect(ModsWindow.LEFT, y, ModsWindow.WIDTH, 77, 0xFF343435);
        icon(profile, index, 213, y + 19.5f, 38, matrix);
        Page.text(Page.fit(Lunar.call(profile, "getDisplayName"), 22, 700), 269, Page.top(y + 38.5f, 22), 22, Surface.TEXT);
        float width = active ? 82.2f : 73.9f;
        // Outside the window's own bounds Lunar reads the click as "switch to this profile".
        Page.small(active ? "Active" : "Apply", 1227 - width, y + 17, width, active, component, button -> { if (!active) use(window, profile, component); });
        if (hovered) Page.icon(Icon.GEAR, 1227 - width - 58, y + 17, 43, 20, "Rename, change icon or delete", button ->
                Lunar.call(component, PRESS, Lunar.x(window) + 100, Lunar.y(window) + 50 + 16 * index, 0));
    }
}
