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
        SCROLL.measure((count + (count < MOST ? 1 : 0)) * 88 - 12, Room.end - Room.top);
        Page.clip(Room.left, Room.top, Room.width, Room.end - Room.top);
        int index = 0;
        for (Map.Entry<Object, Object> entry : ModsWindow.list(all.entrySet()).stream().map(e -> (Map.Entry<Object, Object>) e).toList()) {
            row(window, matrix, entry.getKey(), entry.getValue(), index, Room.top + 88 * index - SCROLL.at());
            index++;
        }
        if (count < MOST) {
            float y = Room.top + 88 * index - SCROLL.at();
            boolean hovered = Page.area(Room.left, y, Room.width, 76, button -> Lunar.call(Lunar.get(window, WINDOW_SAVE), PRESS, 0f, 0f, 0));
            Page.rect(Room.left, y, Room.width, 76, hovered ? 0xFF303032 : 0xFF2A2A2C);
            Paint.begin();
            Icon.PLUS.draw(Paint.x(Room.left + 26), Paint.y(y + 26), Icon.BOX * Paint.s, hovered ? Surface.LIT : Surface.QUIET, true);
            Paint.end();
            Page.text("New profile from these settings", Room.left + 76, Page.top(y + 38, Type.ROW), Type.ROW, hovered ? Surface.LIT : Surface.QUIET);
        }
        Page.unclip();
        SCROLL.bar( Room.top, Room.end - Room.top);
    }

    private static void use(Object window, Object profile, Object component) {
        Map<Object, Object> all = Lunar.get(window, WINDOW_PROFILES);
        java.io.File before = null, now = Lunar.call(profile, "getFile");
        for (Object each : all.keySet()) if (Lunar.<Boolean>call(each, "isActive")) before = Lunar.call(each, "getFile");
        Lunar.call(component, PRESS, -1f, -1f, 0);
        if (before != null && now != null && Lunar.<Boolean>call(profile, "isActive")) ProfileKeys.switched(before.toPath(), now.toPath());
    }

    private static void row(Object window, Object matrix, Object profile, Object component, int index, float y) {
        if (y > Room.end || y + 76 < Room.top) return;
        boolean active = Lunar.<Boolean>call(profile, "isActive"), hovered = Page.over(Room.left, y, Room.width, 76);
        Page.rect(Room.left, y, Room.width, 76, 0xFF343435);
        icon(profile, index, Room.left + 14, y + 14, 48, matrix);
        Page.name(Page.fit(Lunar.call(profile, "getDisplayName"), Type.ROW, Room.width - 270), Room.left + 76, Page.top(y + 38, Type.ROW), Type.ROW, Surface.TEXT);
        float width = active ? 84 : 76;
        // Outside the window's own bounds Lunar reads the click as "switch to this profile".
        Page.small(active ? "Active" : "Apply", Columns.right() - width, y + 14, width, active, component, button -> { if (!active) use(window, profile, component); });
        if (hovered) Page.icon(Icon.GEAR, Columns.right() - width - 58, y + 14, 44, "Rename, change icon or delete", button ->
                Lunar.call(component, PRESS, Lunar.x(window) + 100, Lunar.y(window) + 50 + 16 * index, 0));
    }
}
