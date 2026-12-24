package com.atw.modern.game;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ConcurrentModificationException;
import java.util.Set;
import net.minecraft.client.gui.font.FontManager;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.client.resources.model.ModelManager;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.server.packs.resources.ReloadInstance;
import net.minecraft.server.packs.resources.SimpleReloadInstance;

/** Which of its files the game is loading, in words for the loading screen. It loads many kinds at once; the one that takes longest gives the name. */
public final class Steps {
    private static Field waiting;
    private static boolean off;
    private static String last = "";

    private Steps() {}

    public static String of(ReloadInstance reload) {
        if (off || !(reload instanceof SimpleReloadInstance)) return "";
        try {
            if (waiting == null) waiting = find();
            Set<?> kinds = (Set<?>) waiting.get(reload);
            boolean models = false, letters = false, sounds = false;
            for (Object kind : kinds.toArray()) {
                models |= kind instanceof ModelManager || kind instanceof TextureManager;
                letters |= kind instanceof FontManager;
                sounds |= kind instanceof SoundManager;
            }
            last = models ? "Loading textures" : letters ? "Loading letters" : sounds ? "Loading sounds" : kinds.isEmpty() ? "Setting up the game" : "Loading Minecraft";
        } catch (ConcurrentModificationException | ArrayIndexOutOfBoundsException busy) {
            // Another thread has just finished one; the next picture knows more.
        } catch (ReflectiveOperationException | RuntimeException | LinkageError unusual) {
            off = true;
            return "";
        }
        return last;
    }

    /** The kinds that are still being read. Its only set. */
    private static Field find() throws NoSuchFieldException {
        for (Field field : SimpleReloadInstance.class.getDeclaredFields())
            if (Set.class.isAssignableFrom(field.getType()) && !Modifier.isStatic(field.getModifiers())) {
                field.setAccessible(true);
                return field;
            }
        throw new NoSuchFieldException();
    }
}
