package com.atw.optimalzone.map;

/** Everything on the map but the ground and the faces: its measures, its frame and its markers, the same in every Minecraft. */
public final class MapArt {
    /** The small map's side and its distance to the edges of the screen, in interface pixels. */
    public static final int SMALL = 128, MARGIN = 10;
    /** The big map's side at most, and what stays free around it. */
    public static final int BIG = 252, BIG_MARGIN = 24;
    /** Between the frame and the ground. */
    public static final int PADDING = 2;
    public static final float HEAD = 8;
    /** The rings around a base on the big map: where alerts begin, and the inner one. */
    public static final int OUTER_ZONE = 0xC8FFE066, INNER_ZONE = 0xD8FF6060;
    private static final float HEAD_BORDER = 0.85F, HEAD_OUTLINE = 0.75F;
    /** Farther than this above or below, a player gets an arrow. */
    private static final double SAME_HEIGHT = 1.5;
    private static final float ARROW_WIDTH = 4.2F, ARROW_HEIGHT = 3.4F, ARROW_GAP = 1.6F, ARROW_OUTLINE = 1;
    private static final int OUTLINE = 0xD0000000;
    private static final float GLOW_OUTER = 3.1F, GLOW_INNER = 1.3F;
    private static final float ZONE_LINE = 1.35F;
    /** Half of a waypoint's side, and how far its middle stays from the frame. */
    public static final float MARK = 4.5F;
    private static final float MARK_EDGE = 6.5F, MARK_TIP = 3;
    private static final int FRAME = 0xAAFFFFFF;

    private MapArt() {}

    /** A team's color, light enough to be seen on the ground. */
    public static int bright(int rgb) {
        int red = rgb >> 16 & 255, green = rgb >> 8 & 255, blue = rgb & 255;
        return Math.round(red + (255 - red) * 0.35F) << 16 | Math.round(green + (255 - green) * 0.35F) << 8 | Math.round(blue + (255 - blue) * 0.35F);
    }

    public static float bigSize(int width, int height) {
        return Math.min(BIG, Math.min(Math.max(SMALL, width - BIG_MARGIN * 2), Math.max(SMALL, height - BIG_MARGIN * 2)));
    }

    /** How far away a player can be and still be on the map, in map pixels from its middle. */
    public static float markerReach(float radius, boolean big) {
        return big ? radius - HEAD * 0.5F - HEAD_BORDER - HEAD_OUTLINE : radius;
    }

    /** Behind the ground. radius is that of the ground. */
    public static void back(MapPen pen, float x, float y, float radius, boolean round) {
        float all = radius + PADDING;
        if (round) disc(pen, x, y, all, 0xB0000000);
        else pen.rect(x - all, y - all, x + all, y + all, 0x88000000);
    }

    /** Around the ground. */
    public static void frame(MapPen pen, float x, float y, float radius, boolean round) {
        frame(pen, x, y, radius, round, 0);
    }

    /** color is the player's own choice, or 0 for the usual one. */
    public static void frame(MapPen pen, float x, float y, float radius, boolean round, int color) {
        pen.stamp((round ? 'O' : '#') * 1_000_003L + Float.floatToIntBits(radius) << 32 ^ color, x, y, (to, atX, atY) -> outline(to, atX, atY, radius, round, color));
    }

    private static void outline(MapPen pen, float x, float y, float radius, boolean round, int color) {
        if (round) {
            ring(pen, x, y, radius + 1.5F, radius, color == 0 ? 0xE8FFFFFF : color);
            ring(pen, x, y, radius + 2.5F, radius + 1.5F, 0xD0000000);
            return;
        }
        int line = color == 0 ? FRAME : color;
        float left = x - radius - PADDING, top = y - radius - PADDING, right = x + radius + PADDING, bottom = y + radius + PADDING;
        pen.rect(left, top, right, top + 1, line);
        pen.rect(left, bottom - 1, right, bottom, line);
        pen.rect(left, top + 1, left + 1, bottom - 1, line);
        pen.rect(right - 1, top + 1, right, bottom - 1, line);
    }

    public static void disc(MapPen pen, float x, float y, float radius, int argb) {
        for (int i = 0; i < MinimapCircle.SEGMENTS; i += 2) {
            pen.quad(x, y, x + MinimapCircle.x(i) * radius, y + MinimapCircle.y(i) * radius, x + MinimapCircle.x(i + 1) * radius, y + MinimapCircle.y(i + 1) * radius,
                    x + MinimapCircle.x(i + 2) * radius, y + MinimapCircle.y(i + 2) * radius, argb);
        }
    }

    private static void ring(MapPen pen, float x, float y, float outer, float inner, int argb) {
        for (int i = 0; i < MinimapCircle.SEGMENTS; i++) {
            float c1 = MinimapCircle.x(i), s1 = MinimapCircle.y(i), c2 = MinimapCircle.x(i + 1), s2 = MinimapCircle.y(i + 1);
            pen.quad(x + c1 * outer, y + s1 * outer, x + c2 * outer, y + s2 * outer, x + c2 * inner, y + s2 * inner, x + c1 * inner, y + s1 * inner, argb);
        }
    }

    /** A circle on the ground of the big map, as the tilt shows it. What falls outside the map is left out. */
    public static void zone(MapPen pen, float mapX, float mapY, float clip, float x, float y, float radius, float depth, int argb) {
        float inner = Math.max(0, radius - ZONE_LINE * 0.5F), outer = radius + ZONE_LINE * 0.5F, limit = clip * clip;
        for (int i = 0; i < MinimapCircle.SEGMENTS; i++) {
            float c1 = MinimapCircle.x(i), s1 = MinimapCircle.y(i) * depth, c2 = MinimapCircle.x(i + 1), s2 = MinimapCircle.y(i + 1) * depth;
            float ax = x + c1 * outer, ay = y + s1 * outer, bx = x + c2 * outer, by = y + s2 * outer;
            float cx = x + c2 * inner, cy = y + s2 * inner, dx = x + c1 * inner, dy = y + s1 * inner;
            if (far(ax - mapX, ay - mapY, limit) || far(bx - mapX, by - mapY, limit) || far(cx - mapX, cy - mapY, limit) || far(dx - mapX, dy - mapY, limit)) continue;
            pen.quad(ax, ay, bx, by, cx, cy, dx, dy, argb);
        }
    }

    private static boolean far(float x, float y, float limit) {
        return x * x + y * y > limit;
    }

    /** What lies around a player's face of HEAD by HEAD pixels, drawn before it. */
    public static void headFrame(MapPen pen, float x, float y, int color, boolean invisible) {
        float half = HEAD * 0.5F + HEAD_BORDER;
        if (invisible) {
            square(pen, x, y, half + GLOW_OUTER, 0x9024EFFF);
            square(pen, x, y, half + GLOW_INNER, 0xD8FFFFFF);
        }
        square(pen, x, y, half + HEAD_OUTLINE, OUTLINE);
        square(pen, x, y, half, color);
    }

    public static void square(MapPen pen, float x, float y, float half, int argb) {
        pen.rect(x - half, y - half, x + half, y + half, argb);
    }

    /** Points up or down at a player who stands higher or lower. */
    public static void heightArrow(MapPen pen, float x, float y, double above, int color) {
        if (Math.abs(above) < SAME_HEIGHT) return;
        float way = above > 0 ? -1 : 1, half = ARROW_WIDTH * 0.5F;
        float base = y + way * (HEAD * 0.5F + HEAD_BORDER + ARROW_GAP), tip = base + way * ARROW_HEIGHT;
        float wide = half + ARROW_OUTLINE, under = base - way * ARROW_OUTLINE;
        pen.triangle(x, tip + way * ARROW_OUTLINE, x - wide, under, x + wide, under, OUTLINE);
        pen.triangle(x, tip, x - half, base, x + half, base, color);
    }

    /** A fireball and the way it flies on the map. */
    public static void fireball(MapPen pen, float x, float y, double velocityX, double velocityY) {
        double speed = Math.sqrt(velocityX * velocityX + velocityY * velocityY);
        if (speed > 1e-5) {
            float dx = (float) (velocityX / speed), dy = (float) (velocityY / speed);
            float tipX = x + dx * 6.4F, tipY = y + dy * 6.4F, baseX = x - dx * 1.8F, baseY = y - dy * 1.8F, wide = 2.6F + 0.8F;
            pen.triangle(tipX + dx, tipY + dy, baseX - dy * wide, baseY + dx * wide, baseX + dy * wide, baseY - dx * wide, 0xE0000000);
            pen.triangle(tipX, tipY, baseX - dy * 2.6F, baseY + dx * 2.6F, baseX + dy * 2.6F, baseY - dx * 2.6F, 0xFFFFF06A);
        }
        diamond(pen, x, y, 4.2F + 1.15F, 0xE0000000);
        diamond(pen, x, y, 4.2F, 0xFFFF661A);
        diamond(pen, x, y, 1.85F, 0xFFFFF06A);
    }

    /** Free below the map before the words there. The plate of a letter reaches into that. */
    public static float below(boolean compass) { return compass ? 5 : 2; }

    /** N, E, S and W where they are around the map. sin and cos are those of the map's turn. */
    public static void compass(MapPen pen, float x, float y, float radius, boolean round, double sin, double cos, double depth, int color) {
        direction(pen, 'N', x, y, radius, round, sin, cos * depth, color);
        direction(pen, 'E', x, y, radius, round, -cos, sin * depth, color);
        direction(pen, 'S', x, y, radius, round, -sin, -cos * depth, color);
        direction(pen, 'W', x, y, radius, round, cos, -sin * depth, color);
    }

    private static void direction(MapPen pen, char letter, float x, float y, float radius, boolean round, double dx, double dy, int color) {
        float fit = fit(dx, dy, radius, round), atX = Math.round((x + (float) dx * fit) * 2) / 2F, atY = Math.round((y + (float) dy * fit) * 2) / 2F;
        pen.stamp((long) letter << 32 | color & 0xFFFFFFFFL, atX, atY, (to, px, py) -> {
            to.rect(px - 4.5F, py - 3.5F, px + 4.5F, py + 3.5F, 0xFF15151F);
            to.rect(px - 3.5F, py - 4.5F, px + 3.5F, py + 4.5F, 0xFF15151F);
            MapLetters.draw(to, letter, px, py, color);
        });
    }

    /** What brings a place exactly to the edge. */
    private static float fit(double x, double y, float limit, boolean round) {
        double away = round ? Math.sqrt(x * x + y * y) : Math.max(Math.abs(x), Math.abs(y));
        return away < 1e-6 ? 0 : (float) (limit / away);
    }

    /**
     * A waypoint: on its place, or at the edge with a tip that points to it. dx, dy and dz count blocks from the middle of the map, scale is
     * map pixels per block. far says whether those beyond the edge are shown.
     */
    public static void waypoint(MapPen pen, MapMark mark, float x, float y, float radius, boolean round, MapProjection view, double dx, double dy, double dz, double sin, double cos, float scale, boolean far) {
        double across = (-dx * cos - dz * sin) * scale, ground = (dx * sin - dz * cos) * scale, down = view.screenY(ground, dy * scale);
        float limit = radius - MARK_EDGE;
        boolean out = fit(across, down, limit, round) < 1 && fit(across, down, limit, round) > 0;
        // The height would turn the way to a far place, so it does not count there.
        if (out) down = view.depth * ground;
        mark.shown = !out || far;
        if (!mark.shown) return;
        float fit = out ? fit(across, down, limit, round) : 1;
        float atX = mark.shownX = x + (float) across * fit, atY = mark.shownY = y + (float) down * fit;
        int color = 0xFF000000 | mark.color, ink = MapMark.light(mark.color) > 0.55 ? 0xFF15151F : 0xFFFFFFFF;
        if (out) {
            float away = (float) Math.sqrt(across * across + down * down), wayX = (float) across / away, wayY = (float) down / away, base = MARK - 1;
            float tipX = atX + wayX * (MARK + MARK_TIP), tipY = atY + wayY * (MARK + MARK_TIP);
            pen.triangle(tipX + wayX, tipY + wayY, atX - wayY * (base + 1), atY + wayX * (base + 1), atX + wayY * (base + 1), atY - wayX * (base + 1), OUTLINE);
            pen.triangle(tipX, tipY, atX - wayY * base, atY + wayX * base, atX + wayY * base, atY - wayX * base, color);
        }
        char letter = mark.letter;
        pen.stamp(1L << 48 | (long) letter << 32 | color & 0xFFFFFFFFL, atX, atY, (to, px, py) -> {
            // A square without its corners.
            to.rect(px - MARK - 1, py - MARK, px + MARK + 1, py + MARK, OUTLINE);
            to.rect(px - MARK, py - MARK - 1, px + MARK, py + MARK + 1, OUTLINE);
            square(to, px, py, MARK, color);
            MapLetters.draw(to, letter, px, py, ink);
        });
    }

    /** An animal or a monster, only ever in the player's own world. */
    public static void creature(MapPen pen, float x, float y, boolean hostile) {
        pen.stamp(3L << 48 | (hostile ? 1 : 0), x, y, (to, atX, atY) -> {
            square(to, atX, atY, 2, OUTLINE);
            square(to, atX, atY, 1.25F, hostile ? 0xFFFF5C5C : 0xFFB9F27C);
        });
    }

    private static void diamond(MapPen pen, float x, float y, float radius, int argb) {
        pen.quad(x, y - radius, x + radius, y, x, y + radius, x - radius, y, argb);
    }

    /** The player in the middle, with a double keyline that stands out from snow and from the void. turn is zero while the map turns along. */
    public static void self(MapPen pen, float x, float y, double turn) {
        if (turn == 0) pen.stamp(2L << 48, x, y, (to, px, py) -> arrow(to, px, py, 0));
        else arrow(pen, x, y, turn);
    }

    private static void arrow(MapPen pen, float x, float y, double turn) {
        float sin = (float) Math.sin(turn), cos = (float) Math.cos(turn);
        wings(pen, x, y, sin, cos, 9, 7, 6, 3, 0xFF07131F, 0xFF07131F);
        wings(pen, x, y, sin, cos, 6.5F, 5, 4, 1.5F, 0xFFFFFFFF, 0xFFFFFFFF);
        wings(pen, x, y, sin, cos, 4.5F, 3.2F, 2.3F, 0, 0xFF4EEBFF, 0xFF008BBE);
    }

    private static void wings(MapPen pen, float x, float y, float sin, float cos, float tip, float span, float tail, float notch, int left, int right) {
        float tipX = x + tip * sin, tipY = y - tip * cos, notchX = x - notch * sin, notchY = y + notch * cos;
        pen.triangle(tipX, tipY, x - span * cos - tail * sin, y - span * sin + tail * cos, notchX, notchY, left);
        pen.triangle(tipX, tipY, notchX, notchY, x + span * cos - tail * sin, y + span * sin + tail * cos, right);
    }
}
