package com.atw.optimalzone.map;

/** Session-only. The widest steps fit the two existing terrain caches. */
public final class MapZoom {
    private static final double[] STEPS = {0.5, 0.75, 1.0, 1.5, 2.0};
    private static final int NORMAL_MAX = 3, EXPANDED_MAX = 4;
    private int normal = -1;
    private int expanded = EXPANDED_MAX;

    public double normalScale(double adaptive) {
        return normal < 0 ? adaptive : STEPS[normal];
    }

    public double expandedScale() {
        return STEPS[expanded];
    }

    public int level(boolean big) {
        return big ? expanded : normal + 1;
    }

    public void setLevel(boolean big, int level) {
        if (level < 0 || level > (big ? EXPANDED_MAX : NORMAL_MAX + 1)) throw new IllegalArgumentException("No such zoom");
        if (big) expanded = level;
        else normal = level - 1;
    }

    public String change(String action, boolean big, double adaptive) {
        if ("auto".equals(action)) {
            normal = -1;
            expanded = EXPANDED_MAX;
            return "reset to automatic.";
        }
        int max = big ? EXPANDED_MAX : NORMAL_MAX;
        double current = big ? expandedScale() : normalScale(adaptive);
        int index = 0;
        while (index < max && STEPS[index] < current) index++;
        if ("in".equals(action)) index = Math.max(0, index - 1);
        else if ("out".equals(action)) index = Math.min(max, index + 1);
        else throw new IllegalArgumentException(action);
        if (big) expanded = index;
        else normal = index;
        return (big ? "expanded " : "corner ") + STEPS[index] + " blocks/pixel.";
    }
}
