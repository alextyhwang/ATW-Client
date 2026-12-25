package com.atw.optimalzone.crowd;

import com.atw.fast.crowd.*;
import com.atw.optimalzone.OptimalZoneMod;
import com.atw.optimalzone.render.AfterShaders;
import com.atw.optimalzone.render.RenderOptions;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.renderer.WorldRenderer;
import net.minecraft.client.renderer.entity.Render;
import net.minecraft.client.renderer.entity.RendererLivingEntity;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.scoreboard.ScoreObjective;
import net.minecraft.scoreboard.ScorePlayerTeam;
import net.minecraft.scoreboard.Scoreboard;
import net.minecraft.scoreboard.Team;
import net.minecraft.util.IntHashMap;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;

import java.lang.reflect.Field;
import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Objects;

/**
 * The names above heads in two draws for all of them. Lunar's own code still decides what stands there: a name is drawn in the old way with its end cut off,
 * and we write down the plate and the texts instead of drawing them ({@link CrowdHook}). That happens within 50 ms after anything a name is made of has changed, and after
 * half a second in any case, up to two seconds for a name that stays the same. One that changes for a reason we do not know (moving colors) is asked every 50 ms from then on. In the frames between, only its place moves.
 */
public final class Names {
    /** The switch. Can change at any time. */
    public static boolean on = RenderOptions.CROWD_NAMES;
    /** Without this, all names are asked every 50 ms. */
    public static boolean calm = RenderOptions.CROWD_CALM;
    /** Without this, each name is asked twice a second. */
    public static boolean patient = true;
    private static final long FRESH = 50_000_000L, SURE = 500_000_000L, SUREST = 2_000_000_000L, LIVELY = 5_000_000_000L, REFUSED = 1_000_000_000L, GONE = 3_000_000_000L;

    private static final class Line {
        float x, y, z;
        Quads quads;
        int label = -1;
        final ArrayList<int[]> places = new ArrayList<>(2);    // page, first quad, quads
    }

    static final class Tag {
        final int id;
        Entity who;
        Line[] lines = {};
        /** What another mod of ours puts over the name, and what it is made of. */
        Line[] level = {};
        String first, second;
        int colors;
        /** When it was asked, when the signs were looked at, when it was on screen, and until when it is asked all the time. */
        long read, looked, seen, lively;
        /** How long the name stays good without a sign of change: longer each time nothing was new. */
        long sure = SURE;
        boolean refused, gone;
        String reason;
        /** What the name was made of when it was asked. */
        String custom, prefix, suffix;
        Team.EnumVisible visible;
        int signs, score;
        Tag(int id) { this.id = id; }

        /** Compares the signs with the last ones and keeps them. */
        boolean same(Entity who) {
            String name = null, before = null, after = null;
            Team.EnumVisible seen = null;
            int points = 0, now = global * 32 + Float.floatToRawIntBits(who.height);
            Minecraft game = Minecraft.getMinecraft();
            if (who.isInvisible()) now ^= 1;
            if (who.riddenByEntity != null) now ^= 2;
            if (game.getRenderManager().pointedEntity == who) now ^= 4;
            Entity eye = game.getRenderManager().livingPlayer;
            double far = eye == null ? 0 : who.getDistanceSqToEntity(eye);
            if (far < 100) now ^= 8;
            if (far < 4096) now ^= 16;
            if (who instanceof EntityPlayer player) {
                Team team = player.getTeam();
                if (team != null) seen = team.getNameTagVisibility();
                if (team instanceof ScorePlayerTeam mine) { before = mine.getColorPrefix(); after = mine.getColorSuffix(); }
                if (far < 100 && below != null) points = player.getWorldScoreboard().getValueFromObjective(player.getName(), below).getScorePoints();
            } else {
                name = who.getCustomNameTag();
                if (who.getAlwaysRenderNameTag()) now ^= 1 << 31;
            }
            boolean same = now == signs && points == score && seen == visible && Objects.equals(name, custom) && Objects.equals(before, prefix) && Objects.equals(after, suffix);
            signs = now; score = points; visible = seen; custom = name; prefix = before; suffix = after;
            return same;
        }
    }

    private static final IntHashMap<Tag> TAGS = new IntHashMap<>();
    private static final ArrayList<Tag> ALL = new ArrayList<>();
    private static final IntHashMap<LabelBank> BANKS = new IntHashMap<>();
    static final ArrayList<Integer> PAGES = new ArrayList<>();
    private static float[] places = new float[256 * 4];
    private static boolean[] taken = new boolean[256];
    private static int labels, shown;
    private static long now, last;
    /** How many names may be looked at in this frame, and how many asked without a sign. The rest of a name goes over to the next frame. */
    private static double looks, asks;
    /** Changes with whatever counts for all names, and what stands below them. */
    private static int global;
    private static ScoreObjective below;
    private static boolean open, skip, reported, moved;
    private static Object world, font;
    private static int fontMark;

    // What is being written down.
    private static boolean writing, broken;
    private static String reason;
    private static double baseX, baseY, baseZ;
    private static final ArrayList<Line> found = new ArrayList<>();
    private static final Quads solid = new Quads(), faint = new Quads();

    private Names() {}

    static LabelBank bank(int page) { return BANKS.lookup(page + 1); }

    static void begin() {
        open = false;
        // Nobody sees names in a shadow map.
        skip = AfterShaders.shadowMap();
        if (skip || !on || !Labels.possible()) return;
        Minecraft game = Minecraft.getMinecraft();
        now = System.nanoTime();
        int mark = Font.mark(game.fontRendererObj);
        if (world != game.theWorld || font != game.fontRendererObj || mark != fontMark) {
            clear();
            world = game.theWorld;
            font = game.fontRendererObj;
            fontMark = mark;
        }
        // The same share of all names in every frame, so that no frame is longer than the others.
        looks = share(looks, ALL.size(), now - last, FRESH);
        asks = share(asks, ALL.size(), now - last, SURE);
        last = now;
        Scoreboard board = game.theWorld == null ? null : game.theWorld.getScoreboard();
        below = board == null ? null : board.getObjectiveInDisplaySlot(2);
        Team own = game.thePlayer == null ? null : game.thePlayer.getTeam();
        global = (below == null ? 0 : below.getDisplayName().hashCode()) * 31 + System.identityHashCode(own) * 4 + (game.gameSettings.hideGUI ? 1 : 0) + (game.gameSettings.thirdPersonView != 0 ? 2 : 0);
        for (int i = 3; i < labels * 4; i += 4) places[i] = LabelShader.HIDDEN;
        shown = 0;
        open = true;
    }

    /** What may be done in this frame so that everybody has their turn once in that time: never two rounds at once, and never nothing for long. */
    static double share(double left, int many, long passed, long time) { return Math.min(many + 1, Math.min(1, left) + Math.max(1, many) * Math.min(1, (double) passed / time)); }

    /** Names for the game to draw, once the bodies stand: before that, they would shine through whoever comes later. */
    private static final class Old {
        final Render<Entity> render;
        final Entity who;
        final double x, y, z;
        final int block = Game.light(true), sky = Game.light(false);
        Old(Render<Entity> render, Entity who, double x, double y, double z) { this.render = render; this.who = who; this.x = x; this.y = y; this.z = z; }
    }

    private static final ArrayList<Old> OLD = new ArrayList<>();

    private static void old(Render<Entity> render, Entity who, double x, double y, double z) {
        if (Clock.ON) Clock.why("name " + (!open ? "closed" : writing ? "writing" : !(render instanceof RendererLivingEntity) ? render.getClass().getSimpleName() : who.isSneaking() ? "sneaks" : "refused: " + reason));
        if (Bodies.waiting()) OLD.add(new Old(render, who, x, y, z));
        else render.renderName(who, x, y, z);
    }

    /** In place of the call that draws an entity's name. */
    public static void draw(Render<Entity> render, Entity who, double x, double y, double z) {
        if (skip) return;
        if (!open || writing || !(render instanceof RendererLivingEntity) || who.isSneaking()) { old(render, who, x, y, z); return; }
        draw(tag(who), render, who, x, y, z, Game.light(true), Game.light(false));
    }

    private static Tag tag(Entity who) {
        Tag tag = TAGS.lookup(who.getEntityId());
        if (tag == null) {
            tag = new Tag(who.getEntityId());
            TAGS.addKey(tag.id, tag);
            ALL.add(tag);
        }
        return tag;
    }

    /** For somebody whose body is ours: they know their name's record and their light. */
    @SuppressWarnings("unchecked")
    static void draw(Bodies.Rig rig, double x, double y, double z, int block, int sky) {
        if (skip) return;
        Render<Entity> render = (Render<Entity>) (Render<?>) rig.render;
        if (!open || writing || rig.sneaks) { old(render, rig.who, x, y, z); return; }
        if (rig.tag == null || rig.tag.gone) rig.tag = tag(rig.who);
        draw(rig.tag, render, rig.who, x, y, z, block, sky);
    }

    private static void draw(Tag tag, Render<Entity> render, Entity who, double x, double y, double z, int block, int sky) {
        tag.seen = now;
        boolean other = tag.who != who;
        if (tag.refused && !other && now - tag.read < REFUSED) { reason = tag.reason; old(render, who, x, y, z); return; }
        boolean ask = other || tag.refused, unknown = false;
        if (!ask && now - tag.looked > FRESH && looks >= 1) {
            looks--;
            tag.looked = now;
            Clock.in(Clock.SAME);
            ask = !calm || !tag.same(who) || now < tag.lively;
            Clock.out(Clock.SAME);
            if (!ask && now - tag.read > (patient ? tag.sure : SURE) && asks >= 1) { asks--; ask = unknown = true; }
        }
        if (ask) {
            if (other) { tag.same(who); tag.looked = now; }
            tag.who = who;
            tag.read = now;
            moved = false;
            Clock.in(Clock.NAME_ASK);
            tag.refused = !write(tag, render, who, x, y, z);
            Clock.out(Clock.NAME_ASK);
            if (tag.refused) { old(render, who, x, y, z); return; }
            if (moved && (unknown || now < tag.lively)) tag.lively = now + LIVELY;
            tag.sure = unknown && !moved ? Math.min(SUREST, tag.sure * 2) : SURE;
        }
        if (tag.lines.length == 0) return;
        float light = LabelShader.light(block, sky);
        for (Line line : tag.lines) show(line, x, y, z, light);
    }

    static void end() {
        if (skip) { skip = false; return; }
        for (Old name : OLD) {
            OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit, name.block, name.sky);
            name.render.renderName(name.who, name.x, name.y, name.z);
        }
        OLD.clear();
        if (!open) return;
        open = false;
        if (shown > 0) {
            if (!reported) {
                reported = true;
                OptimalZoneMod.log("[ATW Overlay] Names of a crowd in one buffer");
            }
            Clock.in(Clock.NAME_DRAW);
            if (AfterShaders.active()) AfterShaders.add(() -> send(true));
            else send(false);
            Clock.out(Clock.NAME_DRAW);
        }
        for (int i = ALL.size() - 1, looked = 0; i >= 0 && looked < 8; i--, looked++) {
            // A few in each frame, the list turns by itself.
            Tag tag = ALL.get(i);
            if (now - tag.seen > GONE) { ALL.remove(i); TAGS.removeObject(tag.id); tag.gone = true; drop(tag.lines); drop(tag.level); }
        }
        if (ALL.size() > 8) ALL.add(0, ALL.remove(ALL.size() - 1));
    }

    /** Nothing about the names changes until the next frame begins. */
    private static void send(boolean late) {
        try { if (late) Labels.after(places, labels); else Labels.draw(places, labels); }
        catch (RuntimeException | LinkageError error) {
            on = false;
            OptimalZoneMod.log("[ATW Overlay] Names in the old way: " + error);
        }
    }

    static void clear() {
        for (Tag tag : ALL) { TAGS.removeObject(tag.id); tag.gone = true; }
        ALL.clear();
        for (int page : PAGES) bank(page).clear();
        Arrays.fill(taken, false);
        labels = 0;
    }

    private static void drop(Line[] lines) {
        for (Line line : lines) {
            for (int[] at : line.places) bank(at[0]).free(at[1], at[2]);
            taken[line.label] = false;
            places[line.label * 4 + 3] = LabelShader.HIDDEN;
        }
        while (labels > 0 && !taken[labels - 1]) labels--;
    }

    private static boolean write(Tag tag, Render<Entity> render, Entity who, double x, double y, double z) {
        found.clear();
        solid.clear();
        faint.clear();
        baseX = x; baseY = y; baseZ = z;
        writing = true;
        broken = false;
        try { render.renderName(who, x, y, z); }
        finally { writing = false; }
        finish();
        tag.reason = broken ? reason : null;
        if (broken) { drop(tag.lines); tag.lines = new Line[0]; return false; }
        boolean same = found.size() == tag.lines.length;
        for (int i = 0; same && i < found.size(); i++) same = found.get(i).quads.same(tag.lines[i].quads);
        if (same) {
            for (int i = 0; i < tag.lines.length; i++) {
                Line a = tag.lines[i], b = found.get(i);
                moved |= Math.abs(a.x - b.x) + Math.abs(a.y - b.y) + Math.abs(a.z - b.z) > 1e-3;
                tag.lines[i].x = found.get(i).x; tag.lines[i].y = found.get(i).y; tag.lines[i].z = found.get(i).z;
            }
            return true;
        }
        moved = true;
        drop(tag.lines);
        tag.lines = found.toArray(new Line[0]);
        for (Line line : tag.lines) keep(line);
        return true;
    }

    /** Gives a finished label its number and its places in the buffers. */
    private static void keep(Line line) {
        int label = 0;
        while (label < labels && taken[label]) label++;
        if (label == taken.length) {
            taken = Arrays.copyOf(taken, label * 2);
            places = Arrays.copyOf(places, label * 8);
        }
        taken[label] = true;
        labels = Math.max(labels, label + 1);
        line.label = label;
        for (int i = 0; i < line.quads.count(); i++) {
            int page = line.quads.page(i), quads = 0;
            boolean had = false;
            for (int[] at : line.places) had |= at[0] == page;
            if (had) continue;
            for (int k = i; k < line.quads.count(); k++) if (line.quads.page(k) == page) quads++;
            if (bank(page) == null) { BANKS.addKey(page + 1, new LabelBank()); PAGES.add(page == Quads.PLATES ? 0 : PAGES.size(), page); }
            line.places.add(new int[]{page, bank(page).put(line.quads, page, label), quads});
        }
    }

    private static void show(Line line, double x, double y, double z, float light) {
        int at = line.label * 4;
        places[at] = (float) (x + line.x);
        places[at + 1] = (float) (y + line.y);
        places[at + 2] = (float) (z + line.z);
        places[at + 3] = light;
        shown++;
    }

    /**
     * For LevelHead: a line of two texts over a name, drawn with all others. Its middle stands at x y z from the eye. False when it has to be drawn in the old way.
     * Faint and without a shadow through walls, solid with a shadow in view, as LevelHead does it.
     */
    public static boolean level(Entity who, double x, double y, double z, String first, int firstColor, String second, int secondColor, boolean plate) {
        if (skip) return true;
        if (!open || writing) { Clock.why("level closed"); return false; }
        Tag tag = TAGS.lookup(who.getEntityId());
        if (tag == null || tag.who != who) { Clock.why("level " + (tag == null ? "no tag" : "other")); return false; }
        int colors = firstColor * 31 + secondColor * 2 + (plate ? 1 : 0);
        if (tag.level.length == 0 || !first.equals(tag.first) || !second.equals(tag.second) || colors != tag.colors) {
            drop(tag.level);
            tag.level = new Line[0];
            FontRenderer letters = (FontRenderer) font;
            int width = letters.getStringWidth(first + second) / 2, next = letters.getStringWidth(first) - width;
            Line line = new Line();
            line.quads = new Quads();
            if (plate) line.quads.plate(-width - 2, -1, width + 2, 9, 63 << 24);
            for (int pass = 0; pass < 2; pass++) for (int part = 0; part < 2; part++) {
                String text = part == 0 ? first : second;
                int rgb = part == 0 ? firstColor : secondColor, at = part == 0 ? -width : next;
                // First the shadow, which is only there in view, then the letters for both.
                boolean fine = pass == 0 ? Letters.lay(line.quads, Font.of(letters), text, at + 1, 1, 0xFF000000 | (rgb & 0xFCFCFC) >> 2, true, Quads.CLEAR)
                        : Letters.lay(line.quads, Font.of(letters), text, at, 0, 0x35000000 | rgb & 0xFFFFFF, false, 0);
                if (!fine) { Clock.why("level letters " + text); return false; }
            }
            keep(line);
            tag.level = new Line[]{line};
            tag.first = first;
            tag.second = second;
            tag.colors = colors;
        }
        show(tag.level[0], x, y, z, LabelShader.light(Game.light(true), Game.light(false)));
        return true;
    }

    /** One label is complete: its plate, then the same letters faint and solid. */
    private static void finish() {
        if (found.isEmpty()) { if (solid.count() + faint.count() > 0) no("nowhere"); return; }
        Line line = found.get(found.size() - 1);
        int plates = 0;
        while (plates < faint.count() && faint.page(plates) == Quads.PLATES && plates < 1) plates++;
        if (faint.count() != plates + solid.count() || !Quads.same(solid, 0, solid.count(), faint, plates)) no("passes differ " + solid.count() + "+" + plates + "/" + faint.count());
        if (!broken) faint.raise(solid, plates);
        line.quads = faint.copy();
        solid.clear();
        faint.clear();
    }

    private static void no(String why) { if (!broken) reason = why; broken = true; }

    // ---- Called by the hooks while a name is written down ----

    public static boolean writing() { return writing; }

    /** The next label begins, here. */
    public static void place(double x, double y, double z) {
        if (!writing) return;
        if (!found.isEmpty()) finish();
        Line line = new Line();
        line.x = (float) (x - baseX);
        line.y = (float) (y - baseY);
        line.z = (float) (z - baseZ);
        found.add(line);
    }

    public static void text(Object renderer, String text, boolean shadow) {
        FontRenderer letters = (FontRenderer) renderer;
        boolean see = letters.alpha < .5F;
        int color = (see ? (int) (letters.alpha * 255 + .5F) : 255) << 24 | (int) (letters.red * 255 + .5F) << 16 | (int) (letters.blue * 255 + .5F) << 8 | (int) (letters.green * 255 + .5F);
        int lift = lift();
        // The game's own numbers are far smaller than eight pixels, and nothing stands before its plate in the first pass.
        if (see ? lift != 0 : Math.abs(lift) > 2000) no("lift");
        solid.lift = see ? 0 : lift;
        if (!see && letters.alpha < .999F) no("alpha");
        else if (renderer != font) no("font");
        else if (!Letters.lay(see ? faint : solid, Font.of(letters), text, letters.posX, letters.posY, color, shadow, 0)) no("letters");
    }

    private static final FloatBuffer matrix = BufferUtils.createFloatBuffer(16);
    private static final float[] flat = new float[6];

    /** How far the text now stands before its plate: Lunar lifts letters over their shadows. */
    private static int lift() {
        GL11.glGetFloat(GL11.GL_MODELVIEW_MATRIX, matrix);
        float way = 0, long2 = 0;
        for (int i = 0; i < 3; i++) { way += (matrix.get(12 + i) - flat[i]) * flat[3 + i]; long2 += flat[3 + i] * flat[3 + i]; }
        return Math.round(way / long2 * 256);
    }

    public static void plate(float left, float top, float right, float bottom, float opacity) {
        if (faint.count() > 0) no("two plates");
        GL11.glGetFloat(GL11.GL_MODELVIEW_MATRIX, matrix);
        for (int i = 0; i < 3; i++) { flat[i] = matrix.get(12 + i); flat[3 + i] = matrix.get(8 + i); }
        faint.lift = solid.lift = 0;
        faint.plate(left, top, right, bottom, (int) (opacity * 255) << 24);
    }

    /** A plate that goes the ordinary way through the game's buffer. */
    public static void drawn(WorldRenderer quads) {
        ByteBuffer data = quads.getByteBuffer();
        if (quads.getVertexCount() == 4 && quads.getVertexFormat() == DefaultVertexFormats.POSITION_COLOR)
            plate(data.getFloat(0), data.getFloat(4), data.getFloat(32), data.getFloat(20), (data.get(15) & 255) / 255F + .001F);
        else no("quads");
        quads.finishDrawing();
        quads.reset();
    }

    /** The game's font as our layout sees it. Lunar changes some fields, so they are asked by name. */
    static final class Font implements Letters.Font {
        private static Font last;
        private static Field widths, bold;
        private final FontRenderer from;
        private final float[] advance;
        private final float thick;
        private final float[][] points;
        private Font(FontRenderer from) throws ReflectiveOperationException {
            this.from = from;
            if (widths == null) {
                widths = FontRenderer.class.getField("charWidthFloat");
                bold = FontRenderer.class.getField("offsetBold");
            }
            advance = (float[]) widths.get(from);
            thick = bold.getFloat(from);
            points = look(from);
        }

        /** Once for each font. Whole squares when its picture cannot be read. */
        private static float[][] look(FontRenderer from) {
            try (java.io.InputStream in = Minecraft.getMinecraft().getResourceManager().getResource(from.locationFontTexture).getInputStream()) {
                java.awt.image.BufferedImage image = javax.imageio.ImageIO.read(in);
                int width = image.getWidth(), height = image.getHeight();
                return width % 16 != 0 || height % 16 != 0 ? null : Letters.points(image.getRGB(0, 0, width, height, null, 0, width), width, height);
            } catch (java.io.IOException | RuntimeException other) { return null; }
        }
        @Override public float[] points(int letter) { return points == null ? null : points[letter]; }
        static Font of(FontRenderer font) { return last; }

        /** Changes when the font does: another pack, Unicode on or off. */
        static int mark(FontRenderer font) {
            try {
                if (last == null || last.from != font || last.advance != widths.get(font) || last.thick != bold.getFloat(font)) last = new Font(font);
            } catch (ReflectiveOperationException unknown) { on = false; return 0; }
            return System.identityHashCode(last) * 31 + (Arrays.hashCode(last.advance) * 2 + (font.getUnicodeFlag() ? 1 : 0)) * 31 + (font.getBidiFlag() ? 1 : 0);
        }
        @Override public float advance(int letter) { return advance[letter]; }
        @Override public int columns(char sign) { return from.glyphWidth[sign] & 255; }
        @Override public boolean pagesOnly() { return from.getUnicodeFlag(); }
        @Override public float bold() { return thick; }
        @Override public int code(int number) { return from.colorCode[number]; }
    }
}
