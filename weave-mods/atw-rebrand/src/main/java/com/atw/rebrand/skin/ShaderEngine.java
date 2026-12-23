package com.atw.rebrand.skin;

import java.io.File;

/**
 * What draws shaders in this game: OptiFine on 1.8.9, Iris on every other version. GameShaders is the one of each
 * client; {@link Shaders} and {@link ShadersPage} are the same in both.
 */
interface ShaderEngine {
    /** False when the mod is missing or switched off. */
    boolean present();

    String version();

    File gameFolder();

    /** What draws now: opengl or vulkan, zink on 1.8.9 without shaders, apple or metal on a Mac. */
    String renderer();

    /** The pack chosen, by file name, or empty. */
    String pack();

    /** Uses a pack, or none if empty, with its settings as they are on disk. Blocks while it is built. later: only remembers it. */
    void use(String pack, boolean later) throws Exception;

    /** Whether the pack really draws. Only meaningful in a world. */
    boolean works();

    /** From the next start on. */
    void wantRenderer(String name);

    /** The engine's own page. */
    void openSettings() throws Exception;

    /** A world is on screen, menus or not. */
    boolean inWorld();

    /** Nothing covers the world and the window is in front, so frames per second mean something. */
    boolean playing();

    int fps();

    /** The game is being closed as usual, not falling over. */
    boolean leaving();

    /** Shows {@link ShaderTry}'s bar over the world. */
    void showTry();

    /** Back to the world. */
    void closeScreen();

    /** A line in the chat that only this player sees. */
    void say(String text);
}
