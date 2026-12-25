package com.atw.rebrand.skin;

import java.util.ArrayList;
import java.util.List;

/** Whether the parts of a drawn row touch. For the tests here and for the drivers, which check every setting of a running game with it (modern/build.py --test). */
final class RowCheck {
    /** The window Minecraft opens, small and usual ones, and those of a MacBook, whose screen has two pixels for a point: the last number. */
    static final float[][] WINDOWS = {{854, 480}, {1024, 600}, {1080, 607}, {1100, 640}, {1200, 675}, {1200, 780}, {1280, 720}, {1366, 768}, {1440, 900}, {1512, 864}, {1512, 982}, {1600, 900}, {1680, 1050}, {1728, 1117}, {1920, 1001}, {1920, 1017},
            {1920, 1080}, {1920, 1200}, {2400, 1350}, {2400, 1560}, {2560, 1361}, {2560, 1377}, {2560, 1421}, {2560, 1440}, {2880, 1800}, {3440, 1440}, {3840, 2160}, {5120, 2880},
            {1708, 960, 2}, {2400, 1350, 2}, {2400, 1560, 2}, {2560, 1600, 2}, {3024, 1890, 2}, {3456, 2234, 2}};

    static String name(float[] window) { return (int) window[0] + "x" + (int) window[1] + (window.length > 2 ? " Retina" : ""); }

    private RowCheck() {}

    static List<Paint.Mark> drawn(Runnable drawing) {
        Paint.marks = new ArrayList<>();
        drawing.run();
        return Paint.marks;
    }

    /** What is wrong with a row between left and right, or null. */
    static String touching(List<Paint.Mark> marks, float left, float right) {
        for (int i = 0; i < marks.size(); i++) {
            Paint.Mark a = marks.get(i);
            if (a.x() < Paint.x(left) - 1.5f || a.x() + a.width() > Paint.x(right) + 1.5f) return a.what() + " \"" + a.words() + "\" leaves the row";
            if (a.what().equals("text") && a.height() < Type.capitals(Type.LEAST)) return "small letters: " + a.words();
            for (int j = i + 1; j < marks.size(); j++) {
                Paint.Mark b = marks.get(j);
                if (Math.min(a.x() + a.width(), b.x() + b.width()) - Math.max(a.x(), b.x()) < 0.5f || Math.min(a.y() + a.height(), b.y() + b.height()) - Math.max(a.y(), b.y()) < 0.5f) continue;
                // The shadow under words, the handle on its track, and the label on its button.
                if (a.words().equals(b.words()) && Math.abs(a.x() - b.x()) < 1) continue;
                if (a.what().equals("slider") && b.what().equals("button") || a.what().equals("switch") && b.what().equals("button")) continue;
                if (a.what().equals("button") && b.what().equals("text") && b.x() >= a.x() && b.x() + b.width() <= a.x() + a.width() && b.y() >= a.y() && b.y() + b.height() <= a.y() + a.height()) continue;
                return a.what() + " \"" + a.words() + "\" touches " + b.what() + " \"" + b.words() + "\"";
            }
        }
        return null;
    }
}
