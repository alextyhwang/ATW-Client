package com.atw.modern.old;

import com.atw.modern.game.Canvas;
import com.atw.modern.game.Mc;
import com.atw.modern.game.PackList;
import java.io.IOException;
import java.io.InputStream;

/**
 * What the menus shared with the 1.8.9 client ask the game for, under the names 1.8.9 uses.
 * build.py points their imports at this package, so weave-mods/atw-rebrand stays the one source.
 */
public final class Minecraft {
    private static final Minecraft GAME = new Minecraft();
    /** Where the frame being drawn goes. */
    public static Canvas canvas;

    public final GameText fontRendererObj = new GameText();
    public GameSettings gameSettings = new GameSettings();
    public GuiScreen currentScreen;
    private final Session session = new Session();
    private final ResourcePackRepository packs = new ResourcePackRepository();

    public static final class GameText {
        public int getStringWidth(String text) {
            return Canvas.textWidth(text);
        }

        public void drawStringWithShadow(String text, float x, float y, int argb) {
            canvas.text(text, Math.round(x), Math.round(y), argb, true);
        }
    }

    public static final class Loaded {
        private final int number;

        Loaded(int number) {
            this.number = number;
        }

        public int getGlTextureId() {
            return number;
        }
    }

    public static final class TextureManager {
        public void bindTexture(ResourceLocation name) {}

        public Loaded getTexture(ResourceLocation name) {
            return new Loaded(Textures.game(name.name));
        }
    }

    public static final class Resource {
        private final InputStream in;

        Resource(InputStream in) {
            this.in = in;
        }

        public InputStream getInputStream() {
            return in;
        }
    }

    public static final class ResourceManager {
        public Resource getResource(ResourceLocation name) throws IOException {
            InputStream in = Mc.resource(name.name);
            if (in == null) throw new IOException("No " + name.name);
            return new Resource(in);
        }
    }

    public static Minecraft getMinecraft() {
        // Shared pages read and then change these lists before the packs load.
        return GAME;
    }

    public Session getSession() {
        return session;
    }

    public TextureManager getTextureManager() {
        return new TextureManager();
    }

    public ResourceManager getResourceManager() {
        return new ResourceManager();
    }

    public ResourcePackRepository getResourcePackRepository() {
        return packs;
    }

    public void refreshResources() {
        PackList.use(gameSettings.resourcePacks);
        gameSettings = new GameSettings();
    }

    /** Looks again at the packs in use, which the game may have changed. */
    public void refreshSettings() {
        gameSettings = new GameSettings();
    }

    public void displayGuiScreen(GuiScreen screen) {
        if (screen != null) screen.open.run();
    }

    public void addScheduledTask(Runnable task) {
        Mc.mc().execute(task);
    }
}
