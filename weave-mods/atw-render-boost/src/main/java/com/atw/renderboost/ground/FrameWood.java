package com.atw.renderboost.ground;

import com.atw.renderboost.MacOptions;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.renderer.BlockModelRenderer;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.resources.model.IBakedModel;
import net.minecraft.util.EnumFacing;
import org.lwjgl.opengl.GL11;

/** The wood of item frames, kept on the graphics card. Minecraft writes it corner by corner and makes a draw of each of its sides, for every frame on a wall anew. */
public final class FrameWood {
    /** Not on a Mac: there a frame takes a little longer with it. */
    public static boolean on = !"false".equals(System.getProperty("atw.ground.frames", String.valueOf(!MacOptions.mac())));
    /** For tests. */
    public static long kept, made;
    private static final int MOST = 16;
    /** A list for each model. 0: this one is drawn as before. A pack that is loaded brings new models. */
    private static final Map<IBakedModel, Integer> LISTS = new IdentityHashMap<>();

    private FrameWood() {}

    /** In place of the call in RenderItemFrame. */
    public static void draw(BlockModelRenderer how, IBakedModel model, float brightness, float red, float green, float blue) {
        if (!on || brightness != 1 || red != 1 || green != 1 || blue != 1 || OptiFine.shaders()) { how.renderModelBrightnessColor(model, brightness, red, green, blue); return; }
        Integer list = LISTS.get(model);
        if (list == null) list = make(how, model);
        if (list == 0) { how.renderModelBrightnessColor(model, brightness, red, green, blue); return; }
        GL11.glCallList(list);
        // The list leaves the color of its last corner, which Minecraft does not know about.
        GL11.glColor4f(1, 1, 1, 1);
        GlStateManager.resetColor();
        kept++;
    }

    private static int make(BlockModelRenderer how, IBakedModel model) {
        if (LISTS.size() >= MOST) {
            for (int old : LISTS.values()) if (old != 0) GL11.glDeleteLists(old, 1);
            LISTS.clear();
        }
        int list = still(model) && !OptiFine.manyTextures() ? GL11.glGenLists(1) : 0;
        if (list != 0) {
            GL11.glNewList(list, GL11.GL_COMPILE);
            try { how.renderModelBrightnessColor(model, 1, 1, 1, 1); }
            finally { GL11.glEndList(); }
            made++;
        }
        LISTS.put(model, list);
        return list;
    }

    /** OptiFine only moves the pictures it saw being drawn, and does not see into a list. */
    private static boolean still(IBakedModel model) {
        for (EnumFacing face : EnumFacing.values()) if (!still(model.getFaceQuads(face))) return false;
        return still(model.getGeneralQuads());
    }

    private static boolean still(List<BakedQuad> quads) {
        for (BakedQuad quad : quads) if (OptiFine.moves(quad)) return false;
        return true;
    }

    /** One line for the lab. */
    public static String report() { String line = "kept=" + kept + " made=" + made + " models=" + LISTS; kept = made = 0; return line; }
}
