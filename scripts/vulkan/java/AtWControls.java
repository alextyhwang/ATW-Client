package net.vulkanmod;

import net.minecraft.client.MinecraftClient;
import net.minecraft.text.LiteralText;
import org.lwjgl.input.Keyboard;

public final class AtWControls {
    public static boolean safeWalk;
    private static int lastFps, lastPing;
    private static String label;

    public static void key(MinecraftClient mc) {
        if (!Keyboard.getEventKeyState() || Keyboard.isRepeatEvent() || !mc.focused
                || mc.currentScreen != null || mc.player == null) return;
        if (Keyboard.getEventKey() == Keyboard.KEY_M) TerrainMap.toggle();
        if (Keyboard.getEventKey() == Keyboard.KEY_K) {
            safeWalk = !safeWalk;
            mc.player.addMessage(new LiteralText("Safe Walk " + (safeWalk ? "ON" : "OFF")));
        }
    }

    public static String stats(MinecraftClient mc) {
        int fps = MinecraftClient.getCurrentFps();
        int ping = -1;
        if (mc.player != null && !mc.isInSingleplayer() && mc.getNetworkHandler() != null) {
            var entry = mc.getNetworkHandler().getPlayerListEntry(mc.player.getUuid());
            if (entry != null) ping = entry.getLatency();
        }
        if (label == null || fps != lastFps || ping != lastPing) {
            lastFps = fps;
            lastPing = ping;
            label = fps + " FPS | " + (ping < 0 ? "--" : ping) + " ms";
        }
        return label;
    }
}
