package com.atw.measure;

import com.mojang.authlib.GameProfile;
import java.awt.image.BufferedImage;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.multiplayer.GuiConnecting;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.network.NetworkPlayerInfo;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.util.ResourceLocation;

/** The game's side of scripts/benchmarks/lobby_server.py: the camera's way through a round, and what a real lobby gets from the internet: skins, levels, marks. */
final class Lobby {
    static final String[] PARTS = {"stand", "turn", "walk", "fight", "list"};
    /** The world's age is the tick in the round, so it falls back once in 20 seconds. */
    private static long age = -1, began;
    private static boolean on, listed;
    private static int swung;
    private static final Map<String, ResourceLocation> SKINS = new HashMap<String, ResourceLocation>();
    private static final Set<String> KNOWN = new HashSet<String>();
    private static Field skin, type;

    private Lobby() {}

    static void connect(Minecraft game, String address) {
        // The server list would be Lunar's sign-in page here.
        game.displayGuiScreen(new GuiConnecting(new GuiScreen() {}, game, new ServerData("t", address, false)));
        on = true;
    }

    static void tick(Minecraft game) {
        if (!on || game.theWorld == null || game.thePlayer == null) return;
        long now = game.theWorld.getTotalWorldTime();
        // The first round begins with the connection; the camera joins in once the ground is there.
        if (age > 300 && now < 100 || began == 0 && now >= 40) began = System.nanoTime() - now * 50_000_000L;
        age = now;
        try { dress(game); } catch (ReflectiveOperationException error) { Measure.say("ERROR dress: " + error); on = false; }
        if (part() == 3 && ++swung % 3 == 0) game.thePlayer.swingItem();
    }

    static long began() { return began; }

    static boolean round() { return began != 0; }

    /** Seconds in this round. */
    static double at() { return (System.nanoTime() - began) / 1e9; }

    static int part() { return !on || began == 0 ? -1 : (int) Math.min(4, at() / 4); }

    /** Before every frame, as the mouse turns the camera before the world is drawn. Everything follows the clock, so a faster game sees the same way in more steps. */
    static void camera(Minecraft game, EntityPlayerSP me) {
        if (!on || began == 0) return;
        double t = at(), z = -11, yaw = 0, pitch = 4;
        int part = part();
        double inside = t - part * 4;
        if (part == 0) yaw = 12 * Math.sin(inside * Math.PI / 2);
        else if (part == 1) yaw = 90 * inside;
        else if (part == 2) { z = -11 + 5.5 * inside; yaw = 10 * Math.sin(inside * Math.PI); }
        else { z = 11; yaw = 180 + (part == 3 ? 25 * Math.sin(inside * 3) : 8 * Math.sin(inside * Math.PI / 2)); pitch = part == 3 ? 8 : 4; }
        me.capabilities.isFlying = true;
        me.motionX = me.motionY = me.motionZ = 0;
        me.setPosition(.5, 72, z);
        me.prevPosX = me.lastTickPosX = me.posX;
        me.prevPosY = me.lastTickPosY = me.posY;
        me.prevPosZ = me.lastTickPosZ = me.posZ;
        me.rotationYaw = me.prevRotationYaw = (float) yaw;
        me.rotationPitch = me.prevRotationPitch = (float) pitch;
        if ((part == 4) != listed) KeyBinding.setKeyBindState(game.gameSettings.keyBindPlayerList.getKeyCode(), listed = part == 4);
    }

    // ---- What else comes from other computers ----

    private static void dress(Minecraft game) throws ReflectiveOperationException {
        if (skin == null) {
            skin = NetworkPlayerInfo.class.getDeclaredField("locationSkin"); skin.setAccessible(true);
            type = NetworkPlayerInfo.class.getDeclaredField("skinType"); type.setAccessible(true);
        }
        for (Object each : game.getNetHandler().getPlayerInfoMap()) {
            NetworkPlayerInfo info = (NetworkPlayerInfo) each;
            GameProfile who = info.getGameProfile();
            if (!who.getName().startsWith("Rival") || skin.get(info) != null) continue;
            int number = Integer.parseInt(who.getName().substring(5));
            ResourceLocation made = SKINS.get(who.getName());
            if (made == null) SKINS.put(who.getName(), made = game.getTextureManager().getDynamicTextureLocation("lobby" + number, new DynamicTexture(painted(number))));
            skin.set(info, made);
            type.set(info, number % 2 == 0 ? "default" : "slim");
            if (KNOWN.add(who.getName())) known(who.getId(), number);
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void known(UUID id, int number) throws ReflectiveOperationException {
        Class<?> level = Class.forName("com.atw.levelhead.ATWLevelHead"), tag = Class.forName("com.atw.levelhead.data.LevelTag");
        Object mod = level.getMethod("getInstance").invoke(null);
        Constructor<?> made = tag.getConstructor(UUID.class, String.class, String.class);
        ((Map) read(level, "cache", mod)).put("level:" + id, made.newInstance(id, "&bLevel: ", "&e" + (number * 37 % 250 + 1)));
        // It only looks at the address, and this one is not the large server's.
        Field there = level.getDeclaredField("hypixel"); there.setAccessible(true); there.setBoolean(mod, true);
        Object[] marks = Class.forName("com.atw.rebrand.marks.Mark").getEnumConstants();
        if (number % 4 == 0) ((Map) read(Class.forName("com.atw.rebrand.marks.Marks"), "SHOWN", null)).put(id, marks[number / 4 % 2]);
    }

    private static Object read(Class<?> from, String name, Object of) throws ReflectiveOperationException {
        Field field = from.getDeclaredField(name);
        field.setAccessible(true);
        return field.get(of);
    }

    /** A skin nobody has: every part of the body in colors of its own, with a second layer that has holes. */
    private static BufferedImage painted(int number) {
        BufferedImage image = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
        Random dice = new Random(number);
        int[][] parts = {{0, 0, 32, 16, 0}, {32, 0, 32, 16, 1}, {0, 16, 16, 16, 0}, {16, 16, 24, 16, 0}, {40, 16, 24, 16, 0}, {0, 32, 64, 16, 1}, {0, 48, 16, 16, 1}, {16, 48, 32, 16, 0}, {48, 48, 16, 16, 1}};
        for (int[] part : parts) {
            int color = dice.nextInt(0x1000000);
            for (int x = part[0]; x < part[0] + part[2]; x++) for (int y = part[1]; y < part[1] + part[3]; y++) {
                int light = dice.nextInt(40) - 20, out = 0;
                for (int shift = 0; shift < 24; shift += 8) out |= Math.max(0, Math.min(255, (color >> shift & 255) + light)) << shift;
                image.setRGB(x, y, part[4] == 1 && (x / 2 + y / 3 + number) % 3 != 0 ? 0 : 0xFF000000 | out);
            }
        }
        return image;
    }
}
