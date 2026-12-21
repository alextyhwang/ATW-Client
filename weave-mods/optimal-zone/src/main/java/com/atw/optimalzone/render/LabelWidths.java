package com.atw.optimalzone.render;

import net.minecraft.client.Minecraft;

/** Direct-mapped render-thread cache of immutable Adventure components, valid for one client tick. */
public final class LabelWidths {
    private static final LabelWidths CACHE = new LabelWidths();
    private final Object[] labels = new Object[512];
    private final float[] widths = new float[512];
    private Object font;
    private int tick;
    private boolean reported;

    public static void clear() {
        CACHE.font = null;
        java.util.Arrays.fill(CACHE.labels, null);
    }

    private static boolean eligible(Object component, Object font) {
        return font != null && component != null
                && component.getClass().getName().equals("net.kyori.adventure.text.TextComponentImpl");
    }

    public static float lookup(Object component, Object font) {
        if (!eligible(component, font)) return -1;
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.thePlayer == null) return -1;
        float width = CACHE.get(component, font, mc.thePlayer.ticksExisted);
        if (width >= 0 && !CACHE.reported) {
            CACHE.reported = true;
            System.out.println("[ATW Overlay] Reusing Lunar label widths");
        }
        return width;
    }

    public static float save(Object component, Object font, float width) {
        if (eligible(component, font) && CACHE.font == font) CACHE.put(component, width);
        return width;
    }

    float get(Object label, Object renderer, int now) {
        if (renderer != font || tick != now) {
            java.util.Arrays.fill(labels, null);
            font = renderer;
            tick = now;
            return -1;
        }
        int i = index(label);
        return label.equals(labels[i]) ? widths[i] : -1;
    }

    void put(Object label, float width) {
        if (!Float.isFinite(width) || width < 0) return;
        int i = index(label);
        labels[i] = label;
        widths[i] = width;
    }

    private int index(Object label) {
        int hash = label.hashCode();
        return (hash ^ hash >>> 16) & (labels.length - 1);
    }
}
