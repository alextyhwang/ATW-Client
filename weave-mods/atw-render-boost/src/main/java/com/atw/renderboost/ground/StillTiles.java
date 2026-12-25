package com.atw.renderboost.ground;

import com.atw.fast.crowd.Letters;
import com.atw.fast.crowd.Quads;
import com.atw.fast.still.*;
import java.nio.ByteBuffer;
import java.util.*;
import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.GuiUtilRenderComponents;
import net.minecraft.client.model.*;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.tileentity.*;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.init.Blocks;
import net.minecraft.tileentity.*;
import net.minecraft.util.*;
import net.minecraft.world.World;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL15;

/**
 * Signs, banners and closed chests from one buffer, in a draw for each picture. Minecraft sets its two lamps, a few matrices and a texture for every single one and
 * draws each board and each line of text by itself. They never turn, so the lamps are worked out once and are part of the color.
 *
 * Minecraft's own way still runs for each of them a few times a second, up to the point where it would draw: Lunar may hide some, and light and text may have changed.
 * What is not drawn here goes on through that way.
 */
public final class StillTiles {
    public static boolean on = !"false".equals(System.getProperty("atw.ground.tiles"));
    /** For tests. */
    public static long shown, looked, written, cloths, draws;
    private static final long FRESH = 100_000_000L, REFUSED = 1_000_000_000L, GONE = 3_000_000_000L;
    /** Blocks. Farther from the point all places are counted from, single numbers get too coarse. */
    private static final int FAR = 1024;
    private static final double RADIAN = Math.PI / 180;
    private static final float SCALE = 0.0625F, SIGN = 0.6666667F, TEXT = 0.015625F * SIGN;

    private static final class Range { Part part; int first, count; }

    /** All quads of one picture that are in view in this frame. */
    private static final class Part {
        final ResourceLocation picture;
        final boolean text;
        final Ground.Group group = new Ground.Group();
        /** The cloth of banners with this picture, which moves. */
        final List<Tile> cloth = new ArrayList<>();
        Part(ResourceLocation picture, boolean text) { this.picture = picture; this.text = text; }
    }

    private static final class Tile {
        final TileEntity who;
        long read, seen;
        boolean refused, hidden;
        // What it was made of.
        int light = -1, turn = -1, kind = -1;
        Block block;
        ResourceLocation picture;
        final IChatComponent[] lines = new IChatComponent[4];
        // What came of it.
        final List<Range> board = new ArrayList<>(1), text = new ArrayList<>(1);
        Pose cloth;
        Part clothPart;
        Tile(TileEntity who) { this.who = who; }
    }

    private static final Map<TileEntity, Tile> TILES = new IdentityHashMap<>();
    private static final ArrayList<Tile> ALL = new ArrayList<>();
    private static final Map<ResourceLocation, Part> BOARDS = new HashMap<>(), TEXTS = new HashMap<>();
    private static final List<Part> PARTS = new ArrayList<>();
    private static final QuadBank BANK = new QuadBank();
    private static final Pen PEN = new Pen();
    private static final Quads LETTERS = new Quads();
    private static WorldRenderer moving;
    private static int buffer, generation = -1, fromX, fromY, fromZ, mark, budget;
    private static World world;
    private static FontRenderer font;
    private static GameFont letters;
    private static boolean open;
    private static Ground.Group[] groups = {};
    private static long now, last;
    private static float part;
    /** The one Minecraft's way is being asked about. */
    private static Tile asked;
    private static boolean answered;

    private StillTiles() {}

    // ---- Called by the hooks ----

    /** The world's entities begin. */
    static void open() {
        open = on && !OptiFine.changesModels();
        if (!open) return;
        now = System.nanoTime();
        budget = 1 + (int) Math.min(ALL.size(), ALL.size() * (double) (now - last) / FRESH);
        last = now;
        Minecraft game = Minecraft.getMinecraft();
        int marked = letters == null ? 0 : letters.mark();
        boolean far = Math.abs(TileEntityRendererDispatcher.staticPlayerX - fromX) > FAR || Math.abs(TileEntityRendererDispatcher.staticPlayerZ - fromZ) > FAR;
        if (world == game.theWorld && font == game.fontRendererObj && mark == marked && !far) return;
        clear();
        world = game.theWorld;
        font = game.fontRendererObj;
        letters = font == null ? null : GameFont.of(font);
        mark = letters == null ? 0 : letters.mark();
        fromX = (int) TileEntityRendererDispatcher.staticPlayerX;
        fromY = 64;
        fromZ = (int) TileEntityRendererDispatcher.staticPlayerZ;
    }

    /** In place of the call in RenderGlobal. */
    public static void draw(TileEntityRendererDispatcher how, TileEntity who, float partial, int broken) {
        if (!open || broken >= 0 || !known(who)) { how.renderTileEntity(who, partial, broken); return; }
        part = partial;
        Tile tile = TILES.get(who);
        if (tile == null) {
            TILES.put(who, tile = new Tile(who));
            ALL.add(tile);
        }
        tile.seen = now;
        long age = now - tile.read;
        if (tile.refused) {
            if (age < REFUSED) { how.renderTileEntity(who, partial, broken); return; }
        } else if (tile.read != 0 && same(tile) && (age < FRESH || age < REFUSED && budget-- <= 0)) {
            // As the dispatcher asks: what is too far away is not drawn.
            if (!tile.hidden && who.getDistanceSq(how.entityX, how.entityY, how.entityZ) < who.getMaxRenderDistanceSquared()) show(tile);
            return;
        }
        looked++;
        asked = tile;
        answered = false;
        tile.refused = false;
        try { how.renderTileEntity(who, partial, broken); }
        finally { asked = null; }
        tile.read = now;
        // Nobody came as far as drawing it: too far away, or Lunar does not want it.
        tile.hidden = !answered;
    }

    /** Inside the dispatcher, where it hands the tile to its renderer. */
    public static void at(TileEntityRendererDispatcher how, TileEntity who, double x, double y, double z, float partial, int broken) {
        Tile tile = asked;
        if (tile != null && tile.who == who && broken < 0) {
            answered = true;
            asked = null;
            try { tile.refused = !look(tile, how); }
            catch (LinkageError other) { off(other); tile.refused = true; }
            if (!tile.refused) { show(tile); return; }
        }
        how.renderTileEntityAt(who, x, y, z, partial, broken);
    }

    /** Another mod of ours was built from an older state of the code both share. */
    private static void off(LinkageError why) {
        on = open = false;
        System.out.println("[ATW Render Boost] Signs and chests in the old way: " + why);
    }

    // ---- One tile ----

    private static boolean known(TileEntity who) {
        Class<?> type = who.getClass();
        return type == TileEntitySign.class || type == TileEntityBanner.class || type == TileEntityChest.class || type == TileEntityEnderChest.class;
    }

    /** What may change from one frame to the next. */
    private static boolean same(Tile tile) {
        if (tile.kind == 0) {
            TileEntitySign sign = (TileEntitySign) tile.who;
            IChatComponent[] now = sign.signText;
            return sign.lineBeingEdited < 0 && tile.lines[0] == now[0] && tile.lines[1] == now[1] && tile.lines[2] == now[2] && tile.lines[3] == now[3];
        }
        if (tile.kind == 2) { TileEntityChest chest = (TileEntityChest) tile.who; return chest.lidAngle == 0 && chest.prevLidAngle == 0; }
        if (tile.kind == 3) { TileEntityEnderChest chest = (TileEntityEnderChest) tile.who; return chest.lidAngle == 0 && chest.prevLidAngle == 0; }
        return true;
    }

    /** Looks at the tile and writes it anew where something is another. False: Minecraft has to draw it. */
    private static boolean look(Tile tile, TileEntityRendererDispatcher how) {
        TileEntity who = tile.who;
        TileEntitySpecialRenderer<?> renderer = how.getSpecialRenderer(who);
        BlockPos at = who.getPos();
        int light = how.worldObj.getCombinedLight(at, 0), turn = who.getBlockMetadata(), kind;
        Block block = who.getBlockType();
        ResourceLocation picture;
        ModelChest chest = null;
        double wide = 0;
        if (who instanceof TileEntitySign) {
            TileEntitySign sign = (TileEntitySign) who;
            if (renderer == null || renderer.getClass() != TileEntitySignRenderer.class || sign.lineBeingEdited >= 0 || letters == null || font.getBidiFlag()) return false;
            kind = 0;
            picture = TileEntitySignRenderer.SIGN_TEXTURE;
        } else if (who instanceof TileEntityBanner) {
            if (renderer == null || renderer.getClass() != TileEntityBannerRenderer.class) return false;
            kind = 1;
            picture = ((TileEntityBannerRenderer) renderer).func_178463_a((TileEntityBanner) who);
        } else if (who instanceof TileEntityChest) {
            TileEntityChest one = (TileEntityChest) who;
            // Without a direction Minecraft first looks for one.
            if (renderer == null || renderer.getClass() != TileEntityChestRenderer.class || turn == 0 || one.lidAngle != 0 || one.prevLidAngle != 0) return false;
            one.checkForAdjacentChests();
            TileEntityChestRenderer from = (TileEntityChestRenderer) renderer;
            boolean large = one.adjacentChestXPos != null || one.adjacentChestZPos != null, trap = one.getChestType() == 1;
            kind = 2;
            chest = large ? from.largeChest : from.simpleChest;
            if (one.adjacentChestXNeg != null || one.adjacentChestZNeg != null) picture = null;    // The other half draws both.
            else if (large) picture = from.isChristmas ? TileEntityChestRenderer.textureChristmasDouble : trap ? TileEntityChestRenderer.textureTrappedDouble : TileEntityChestRenderer.textureNormalDouble;
            else picture = from.isChristmas ? TileEntityChestRenderer.textureChristmas : trap ? TileEntityChestRenderer.textureTrapped : TileEntityChestRenderer.textureNormal;
            // Bits above those of the direction, so that a neighbor that comes or goes counts as a change.
            if (turn == 2 && one.adjacentChestXPos != null) wide = 1;
            if (turn == 5 && one.adjacentChestZPos != null) wide = -1;
        } else {
            TileEntityEnderChest one = (TileEntityEnderChest) who;
            if (renderer == null || renderer.getClass() != TileEntityEnderChestRenderer.class || one.lidAngle != 0 || one.prevLidAngle != 0) return false;
            kind = 3;
            chest = ((TileEntityEnderChestRenderer) renderer).field_147521_c;
            picture = TileEntityEnderChestRenderer.ENDER_CHEST_TEXTURE;
        }
        int turned = turn + (wide > 0 ? 64 : wide < 0 ? 128 : 0);
        if (tile.kind == kind && tile.light == light && tile.turn == turned && tile.block == block && tile.picture == picture && same(tile)) return true;
        written++;
        drop(tile);
        tile.kind = kind;
        tile.light = light;
        tile.turn = turned;
        tile.block = block;
        tile.picture = picture;
        Pose pose = new Pose().move(at.getX() - fromX, at.getY() - fromY, at.getZ() - fromZ);
        PEN.begin(light);
        if (kind == 0) {
            if (sign(tile, (TileEntitySign) who, ((TileEntitySignRenderer) renderer).model, pose, turn, light)) return true;
            // Nothing half done may stay.
            drop(tile);
            return false;
        }
        if (kind == 1) { banner(tile, ((TileEntityBannerRenderer) renderer).bannerModel, pose, turn); return true; }
        if (picture == null) return true;
        pose.move(0, 1, 1).size(1, -1, -1).move(0.5, 0.5, 0.5).move(wide > 0 ? 1 : 0, 0, wide < 0 ? -1 : 0).turnY(turn == 2 ? Math.PI : turn == 4 ? Math.PI / 2 : turn == 5 ? -Math.PI / 2 : 0).move(-0.5, -0.5, -0.5);
        chest.chestLid.rotateAngleX = chest.chestKnob.rotateAngleX = 0;
        model(chest.chestLid, pose);
        model(chest.chestKnob, pose);
        model(chest.chestBelow, pose);
        keep(tile.board, board(picture));
        return true;
    }

    private static double wall(int turn) { return turn == 2 ? 180 : turn == 4 ? 90 : turn == 5 ? -90 : 0; }

    private static boolean sign(Tile tile, TileEntitySign sign, ModelSign model, Pose pose, int turn, int light) {
        boolean standing = tile.block == Blocks.standing_sign;
        pose.move(0.5, 0.75F * SIGN, 0.5).turnY(-(standing ? turn * 360 / 16.0 : wall(turn)) * RADIAN);
        if (!standing) pose.move(0, -0.3125, -0.4375);
        Pose board = pose.copy().size(SIGN, -SIGN, -SIGN);
        model(model.signBoard, board);
        if (standing) model(model.signStick, board);
        keep(tile.board, board(tile.picture));
        pose.move(0, 0.5F * SIGN, 0.07F * SIGN).size(TEXT, -TEXT, TEXT);
        float shade = pose.shade(0, 0, -1, TEXT);
        int color = 0xFF000000 | OptiFine.signText() & 0xFFFFFF;
        LETTERS.clear();
        for (int i = 0; i < 4; i++) {
            tile.lines[i] = sign.signText[i];
            if (sign.signText[i] == null) continue;
            List<IChatComponent> parts = GuiUtilRenderComponents.splitText(sign.signText[i], 90, font, false, true);
            String line = parts != null && !parts.isEmpty() ? parts.get(0).getFormattedText() : "";
            if (!Letters.lay(LETTERS, letters, line, -font.getStringWidth(line) / 2, i * 10 - 20, color, false, 0)) return false;
        }
        for (int from = 0; from < LETTERS.count(); from++) {
            int page = LETTERS.page(from);
            boolean had = false;
            for (int i = 0; i < from && !had; i++) had = LETTERS.page(i) == page;
            if (had) continue;
            PEN.begin(light);
            for (int i = from; i < LETTERS.count(); i++) {
                if (LETTERS.page(i) != page) continue;
                // A line under the text has no picture. Rare on signs, so Minecraft draws those.
                if (!LETTERS.letter(i)) return false;
                int dark = Pen.shaded(LETTERS.color(i), shade);
                for (int c = 0; c < 4; c++) PEN.corner(pose, LETTERS.corner(i, c, 0), LETTERS.corner(i, c, 1), 0, LETTERS.corner(i, c, 2), LETTERS.corner(i, c, 3), dark);
            }
            ResourceLocation picture = GameFont.picture(font, page);
            Part text = TEXTS.get(picture);
            if (text == null) { TEXTS.put(picture, text = new Part(picture, true)); PARTS.add(text); }
            keep(tile.text, text);
        }
        return true;
    }

    private static void banner(Tile tile, ModelBanner model, Pose pose, int turn) {
        boolean standing = tile.block == Blocks.standing_banner;
        if (standing) pose.move(0.5, 0.75F * SIGN, 0.5).turnY(-turn * 360 / 16.0 * RADIAN);
        else pose.move(0.5, -0.25F * SIGN, 0.5).turnY(-wall(turn) * RADIAN).move(0, -0.3125, -0.4375);
        pose.size(SIGN, -SIGN, -SIGN);
        if (tile.picture == null) return;
        if (standing) model(model.bannerStand, pose);
        model(model.bannerTop, pose);
        keep(tile.board, board(tile.picture));
        tile.cloth = pose.move(0, -32 * SCALE, 0);
        tile.clothPart = board(tile.picture);
    }

    private static void model(ModelRenderer part, Pose pose) {
        model(PEN, part, part.rotationPointX == 0 && part.rotationPointY == 0 && part.rotationPointZ == 0 ? pose : pose.copy().move(part.rotationPointX * SCALE, part.rotationPointY * SCALE, part.rotationPointZ * SCALE));
    }

    private static void model(Pen pen, ModelRenderer part, Pose pose) {
        for (ModelBox box : part.cubeList) for (TexturedQuad quad : box.quadList) {
            PositionTextureVertex[] corners = quad.vertexPositions;
            Vec3 a = corners[1].vector3D.subtractReverse(corners[0].vector3D), b = corners[1].vector3D.subtractReverse(corners[2].vector3D), way = b.crossProduct(a);
            double sign = quad.invertNormal ? -1 : 1;
            int color = Pen.gray(pose.shade(way.xCoord * sign, way.yCoord * sign, way.zCoord * sign, 1));
            for (PositionTextureVertex c : corners) pen.corner(pose, c.vector3D.xCoord * SCALE, c.vector3D.yCoord * SCALE, c.vector3D.zCoord * SCALE, c.texturePositionX, c.texturePositionY, color);
        }
    }

    private static Part board(ResourceLocation picture) {
        Part part = BOARDS.get(picture);
        if (part == null) { BOARDS.put(picture, part = new Part(picture, false)); PARTS.add(0, part); }
        return part;
    }

    private static void keep(List<Range> to, Part part) {
        if (PEN.count() == 0) return;
        Range range = new Range();
        range.part = part;
        range.count = PEN.count();
        range.first = BANK.put(PEN.quads(), range.count);
        to.add(range);
    }

    private static void drop(Tile tile) {
        for (Range range : tile.board) BANK.free(range.first, range.count);
        for (Range range : tile.text) BANK.free(range.first, range.count);
        tile.board.clear();
        tile.text.clear();
        tile.cloth = null;
        tile.kind = -1;
    }

    private static void show(Tile tile) {
        shown++;
        for (Range range : tile.board) range.part.group.add(range.first * 4, range.count * 4, false);
        if (!tile.text.isEmpty() && OptiFine.readable((TileEntitySign) tile.who)) for (Range range : tile.text) range.part.group.add(range.first * 4, range.count * 4, false);
        if (tile.cloth != null) tile.clothPart.cloth.add(tile);
    }

    // ---- All of them ----

    /** After the last sign, before the cracks in blocks somebody breaks, which lie on top. */
    public static void close() {
        if (!open) return;
        open = false;
        boolean any = false;
        for (Part part : PARTS) any |= part.group.n > 0 || !part.cloth.isEmpty();
        if (any) try { draw(); } catch (LinkageError other) { off(other); }
        for (int i = ALL.size() - 1, n = 0; i >= 0 && n < 8; i--, n++) {
            Tile tile = ALL.get(i);
            if (now - tile.seen <= GONE) continue;
            ALL.remove(i);
            TILES.remove(tile.who);
            drop(tile);
        }
        // The list turns by itself, so that all of them come up.
        if (ALL.size() > 8) Collections.rotate(ALL, 8);
    }

    private static void draw() {
        double x = fromX - TileEntityRendererDispatcher.staticPlayerX, y = fromY - TileEntityRendererDispatcher.staticPlayerY, z = fromZ - TileEntityRendererDispatcher.staticPlayerZ;
        Minecraft game = Minecraft.getMinecraft();
        GlStateManager.disableLighting();
        GlStateManager.enableCull();
        GlStateManager.depthMask(true);
        GlStateManager.color(1, 1, 1, 1);
        GlStateManager.pushMatrix();
        GlStateManager.translate((float) x, (float) y, (float) z);
        for (Part part : PARTS) if (!part.cloth.isEmpty()) {
            game.getTextureManager().bindTexture(part.picture);
            cloth(part);
        }
        send();
        GL11.glEnableClientState(GL11.GL_VERTEX_ARRAY);
        GL11.glEnableClientState(GL11.GL_COLOR_ARRAY);
        GL11.glEnableClientState(GL11.GL_TEXTURE_COORD_ARRAY);
        GL11.glVertexPointer(3, GL11.GL_FLOAT, 28, 0L);
        GL11.glColorPointer(4, GL11.GL_UNSIGNED_BYTE, 28, 12L);
        GL11.glTexCoordPointer(2, GL11.GL_FLOAT, 28, 16L);
        OpenGlHelper.setClientActiveTexture(OpenGlHelper.lightmapTexUnit);
        GL11.glEnableClientState(GL11.GL_TEXTURE_COORD_ARRAY);
        GL11.glTexCoordPointer(2, GL11.GL_SHORT, 28, 24L);
        OpenGlHelper.setClientActiveTexture(OpenGlHelper.defaultTexUnit);
        boolean writes = true;
        int used = 0;
        if (groups.length < PARTS.size()) groups = new Ground.Group[PARTS.size() * 2];
        for (Part part : PARTS) if (part.group.n > 0) groups[used++] = part.group;
        boolean triangles = GroundIndirect.begin(groups, used);
        for (Part part : PARTS) {
            if (part.group.n == 0) continue;
            // Boards come first in the list, their words after all of them.
            if (part.text && writes) { GlStateManager.depthMask(false); writes = false; }
            game.getTextureManager().bindTexture(part.picture);
            if (triangles) GroundIndirect.draw(part.group); else GroundArrays.draw(part.group);
            part.group.n = 0;
            draws++;
        }
        if (triangles) GroundIndirect.end();
        if (!writes) GlStateManager.depthMask(true);
        GL11.glDisableClientState(GL11.GL_VERTEX_ARRAY);
        GL11.glDisableClientState(GL11.GL_COLOR_ARRAY);
        GL11.glDisableClientState(GL11.GL_TEXTURE_COORD_ARRAY);
        OpenGlHelper.setClientActiveTexture(OpenGlHelper.lightmapTexUnit);
        GL11.glDisableClientState(GL11.GL_TEXTURE_COORD_ARRAY);
        OpenGlHelper.setClientActiveTexture(OpenGlHelper.defaultTexUnit);
        GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, 0);
        GlStateManager.popMatrix();
        GlStateManager.resetColor();
        GlStateManager.color(1, 1, 1, 1);
        GlStateManager.enableLighting();
    }

    private static final Pen CLOTH = new Pen();
    private static final WorldVertexBufferUploader SEND = new WorldVertexBufferUploader();

    /** All cloths with one picture. They sway, so their corners are written for each frame. */
    private static void cloth(Part part) {
        TileEntityBannerRenderer from = (TileEntityBannerRenderer) (TileEntitySpecialRenderer<?>) TileEntityRendererDispatcher.instance.getSpecialRendererByClass(TileEntityBanner.class);
        ModelRenderer slate = from.bannerModel.bannerSlate;
        if (moving == null) moving = new WorldRenderer(1 << 13);
        moving.begin(7, DefaultVertexFormats.BLOCK);
        long time = world.getTotalWorldTime();
        for (Tile tile : part.cloth) {
            BlockPos at = tile.who.getPos();
            float when = (float) (at.getX() * 7 + at.getY() * 9 + at.getZ() * 13) + (float) time + StillTiles.part;
            float angle = (-0.0125F + 0.01F * MathHelper.cos(when * (float) Math.PI * 0.02F)) * (float) Math.PI;
            model(CLOTH.begin(tile.light), slate, tile.cloth.copy().turnX(angle));
            moving.addVertexData(Arrays.copyOf(CLOTH.quads(), CLOTH.count() * QuadBank.QUAD));
            cloths++;
        }
        part.cloth.clear();
        moving.finishDrawing();
        SEND.draw(moving);
        draws++;
    }

    private static void send() {
        if (buffer == 0) buffer = GL15.glGenBuffers();
        GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, buffer);
        if (generation != BANK.generation()) {
            generation = BANK.generation();
            GL15.glBufferData(GL15.GL_ARRAY_BUFFER, BANK.all(), GL15.GL_DYNAMIC_DRAW);
            return;
        }
        ByteBuffer changed = BANK.changed();
        if (changed != null) GL15.glBufferSubData(GL15.GL_ARRAY_BUFFER, changed.position(), changed);
    }

    private static void clear() {
        TILES.clear();
        ALL.clear();
        BOARDS.clear();
        TEXTS.clear();
        PARTS.clear();
        BANK.clear();
    }

    /** One line for the lab. */
    public static String report() {
        String line = "shown=" + shown + " looked=" + looked + " written=" + written + " cloths=" + cloths + " draws=" + draws + " kept=" + ALL.size() + " parts=" + PARTS.size();
        shown = looked = written = cloths = draws = 0;
        return line;
    }
}
