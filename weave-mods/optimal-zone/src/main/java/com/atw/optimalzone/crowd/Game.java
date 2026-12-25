package com.atw.optimalzone.crowd;

import com.atw.optimalzone.OptimalZoneMod;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.model.ModelRenderer;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL20;

import java.lang.invoke.*;
import java.lang.reflect.Method;

/** What a crowd asks of 1.8.9, OptiFine and OpenGL. {@link CrowdHook} calls begin and end around the living things of a frame. */
public final class Game {
    /** The light the game asked for last. OptiFine's fields, so only by name; constants, so that Java makes plain reads of them. */
    private static final MethodHandle BLOCK = light("lastBrightnessX"), SKY = light("lastBrightnessY");
    private static MethodHandle shaders, pages;

    static final ResourceLocation SHINE = new ResourceLocation("textures/misc/enchanted_item_glint.png");

    private Game() {}

    public static void use(OptimalZoneMod mod) { Bodies.mod = mod; Direct.prepare(); }

    public static void begin() { Names.begin(); Bodies.begin(); }

    public static void end() { Bodies.end(); Names.end(); Clock.frame(); }

    /** The game deletes a texture. */
    public static void gone(int texture) { GlBoxes.gone(texture); Covers.gone(texture); }

    private static MethodHandle light(String name) {
        try { return MethodHandles.publicLookup().findStaticGetter(OpenGlHelper.class, name, float.class); }
        catch (ReflectiveOperationException other) { Names.on = false; return MethodHandles.constant(float.class, 240F); }
    }

    static int light(boolean block) {
        try { return (int) (block ? (float) BLOCK.invokeExact() : (float) SKY.invokeExact()); }
        catch (Throwable impossible) { return 240; }
    }

    /** A shader pack is on: it draws the world with programs of its own, and we stay away. */
    static boolean shaders() {
        try {
            if (shaders == null) shaders = MethodHandles.publicLookup().findStatic(Class.forName("net.optifine.Config"), "isShaders", MethodType.methodType(boolean.class));
            return (boolean) shaders.invokeExact();
        } catch (Throwable unknown) { return true; }
    }

    private static java.lang.reflect.Field light;

    /** The texture with the light of each level. */
    static int lightmap() {
        try {
            if (light == null) { light = net.minecraft.client.renderer.EntityRenderer.class.getDeclaredField("lightmapTexture"); light.setAccessible(true); }
            return ((net.minecraft.client.renderer.texture.AbstractTexture) light.get(Minecraft.getMinecraft().entityRenderer)).getGlTextureId();
        } catch (ReflectiveOperationException other) { throw new IllegalStateException(other); }
    }

    private static MethodHandle glowing, custom;

    /** A pack brings models of its own or parts that glow. */
    static boolean custom() {
        try {
            if (custom == null) {
                MethodType yes = MethodType.methodType(boolean.class);
                glowing = MethodHandles.publicLookup().findStatic(Class.forName("net.optifine.EmissiveTextures"), "isActive", yes);
                custom = MethodHandles.publicLookup().findStatic(Class.forName("net.optifine.entity.model.CustomEntityModels"), "isActive", yes);
            }
            return (boolean) glowing.invokeExact() || (boolean) custom.invokeExact();
        } catch (Throwable unknown) { return true; }
    }

    /** OptiFine can give a part a texture, sprites, a script or a scale of its own. */
    static boolean altered(ModelRenderer part) {
        try {
            for (String name : new String[]{"textureLocation", "modelUpdater"}) if (ModelRenderer.class.getField(name).get(part) != null) return true;
            for (String name : new String[]{"scaleX", "scaleY", "scaleZ"}) if (ModelRenderer.class.getField(name).getFloat(part) != 1) return true;
            return !((java.util.List<?>) ModelRenderer.class.getField("spriteList").get(part)).isEmpty();
        } catch (ReflectiveOperationException other) { return true; }
    }

    static int texture(ResourceLocation of) {
        net.minecraft.client.renderer.texture.TextureManager all = Minecraft.getMinecraft().getTextureManager();
        if (all.getTexture(of) == null) all.bindTexture(of);
        return all.getTexture(of).getGlTextureId();
    }

    static ResourceLocation letters(int page) {
        FontRenderer font = Minecraft.getMinecraft().fontRendererObj;
        if (page < 0) return font.locationFontTexture;
        try {
            if (pages == null) {
                Method asked = null;
                for (Method m : FontRenderer.class.getDeclaredMethods()) if (m.getName().equals("getUnicodePageLocation") && m.getParameterCount() == 1) asked = m;
                asked.setAccessible(true);
                pages = MethodHandles.lookup().unreflect(asked);
            }
            return (ResourceLocation) pages.invoke(font, page);
        } catch (Throwable unknown) { throw new IllegalStateException("pages of the font", unknown); }
    }

    static int program(String vertex, String fragment, String... attributes) {
        int v = GL20.glCreateShader(GL20.GL_VERTEX_SHADER), f = GL20.glCreateShader(GL20.GL_FRAGMENT_SHADER), program = GL20.glCreateProgram();
        try {
            for (int part : new int[]{v, f}) {
                GL20.glShaderSource(part, part == v ? vertex : fragment);
                GL20.glCompileShader(part);
                if (GL20.glGetShaderi(part, GL20.GL_COMPILE_STATUS) == GL11.GL_FALSE) throw new IllegalStateException(GL20.glGetShaderInfoLog(part, 900));
                GL20.glAttachShader(program, part);
            }
            for (int i = 0; i < attributes.length; i++) GL20.glBindAttribLocation(program, i, attributes[i]);
            GL20.glLinkProgram(program);
            if (GL20.glGetProgrami(program, GL20.GL_LINK_STATUS) == GL11.GL_FALSE) throw new IllegalStateException(GL20.glGetProgramInfoLog(program, 900));
            return program;
        } finally {
            GL20.glDeleteShader(v);
            GL20.glDeleteShader(f);
        }
    }
}
