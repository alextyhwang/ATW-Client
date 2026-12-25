package com.atw.rebrand.skin;

import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.Map;
import javax.imageio.ImageIO;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.util.ResourceLocation;

/** The 24 x 24 color icons, and the player's own face. */
final class Sprites {
    private static final int SHADOW = 0xFF1D1C28;
    private static final Map<String, DynamicTexture[]> SPRITES = new HashMap<>();
    private static ResourceLocation skin;
    private static String skinOwner;

    private Sprites() {}

    static boolean has(String id) { return textures(id) != null; }

    /** shadow is the design's three-pixel hard shadow, used on the mod cards. */
    static void draw(String id, float x, float y, float size, boolean shadow) {
        DynamicTexture[] pair = textures(id);
        if (pair == null) pair = textures("missing");
        if (pair == null) return;
        if (shadow) Paint.texture(pair[1].getGlTextureId(), Math.round(x), Math.round(y + Math.min(Paint.cell(), Math.max(1, Math.round(size / 24)))), Math.round(size), Math.round(size), 0, 0, 1, 1, SHADOW);
        Paint.texture(pair[0].getGlTextureId(), Math.round(x), Math.round(y), Math.round(size), Math.round(size), 0, 0, 1, 1, 0xFFFFFFFF);
    }

    private static DynamicTexture[] textures(String id) {
        if (Paint.dry()) return null;
        if (SPRITES.containsKey(id)) return SPRITES.get(id);
        DynamicTexture[] pair = null;
        try (InputStream in = Sprites.class.getResourceAsStream("/atw-rebrand/icons/" + id + ".png")) {
            if (in != null) {
                BufferedImage image = ImageIO.read(in), shape = new BufferedImage(image.getWidth(), image.getHeight(), BufferedImage.TYPE_INT_ARGB);
                for (int y = 0; y < image.getHeight(); y++) for (int x = 0; x < image.getWidth(); x++) shape.setRGB(x, y, image.getRGB(x, y) | 0xFFFFFF);
                pair = new DynamicTexture[]{new DynamicTexture(image), new DynamicTexture(shape)};
            }
        } catch (java.io.IOException unreadable) { }
        SPRITES.put(id, pair);
        return pair;
    }

    /** The signed-in player's face in a dark frame of one GUI pixel, 36 design pixels in all; the stock avatar until it has loaded. */
    static void face(float x, float y, float size) {
        Minecraft game = Minecraft.getMinecraft();
        String name = game.getSession() == null ? null : game.getSession().getUsername();
        if (name != null && !name.equals(skinOwner)) {
            skinOwner = name;
            skin = null;
            requestSkin(game);
        }
        if (skin == null) { avatar(x, y, size); return; }
        float line = size / 18;
        Paint.begin();
        Paint.rect(x, y, size, size, 0xFF15151F);
        Paint.end();
        game.getTextureManager().bindTexture(skin);
        int id = game.getTextureManager().getTexture(skin).getGlTextureId();
        float in = line, side = size - 2 * line;
        Paint.texture(id, x + in, y + in, side, side, 8 / 64f, 8 / 64f, 16 / 64f, 16 / 64f, 0xFFFFFFFF);
        Paint.texture(id, x + in, y + in, side, side, 40 / 64f, 8 / 64f, 48 / 64f, 16 / 64f, 0xFFFFFFFF);
    }

    /** The stock face without its frame, 18 of its 24 pixels, in the place of a real one. */
    static void avatar(float x, float y, float size) {
        DynamicTexture[] pair = textures("avatar");
        if (pair != null) Paint.texture(pair[0].getGlTextureId(), Math.round(x), Math.round(y), size, size, 3 / 24f, 3 / 24f, 21 / 24f, 21 / 24f, 0xFFFFFFFF);
    }

    /** The Skin page changed it; the owner stays the same, so nothing asks for the old one again. */
    static void changed(ResourceLocation face) { skin = face; }

    /** Mojang's account library is not on the compile path, so its types are reached by reflection. */
    private static void requestSkin(Minecraft game) {
        try {
            Object profile = null, skins = game.getSkinManager();
            for (Method method : game.getSession().getClass().getMethods())
                if (method.getReturnType().getSimpleName().equals("GameProfile")) profile = method.invoke(game.getSession());
            if (profile == null || profile.getClass().getMethod("getId").invoke(profile) == null) return;
            for (Method method : skins.getClass().getMethods()) {
                Class<?>[] types = method.getParameterTypes();
                if (method.getReturnType() != void.class || types.length != 3 || !types[0].isInstance(profile) || !types[1].isInterface()) continue;
                Object callback = Proxy.newProxyInstance(types[1].getClassLoader(), new Class<?>[]{types[1]}, (self, called, args) -> {
                    if (called.getDeclaringClass() == Object.class) return called.getName().equals("hashCode") ? (Object) 1 : called.getName().equals("equals") ? (Object) (self == args[0]) : "ATW skin";
                    if (args[0].toString().equals("SKIN")) skin = (ResourceLocation) args[1];
                    return null;
                });
                method.invoke(skins, profile, callback, false);
                return;
            }
        } catch (ReflectiveOperationException | RuntimeException unavailable) {
            // The stock avatar stays.
        }
    }
}
