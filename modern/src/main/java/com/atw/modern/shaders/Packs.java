//#only MC >= 260300 || MC == 12111
package com.atw.modern.shaders;

/** Whether Iris is in the game. Its classes may only be touched after asking: our hooks in Minecraft and Sodium run without it too. */
public final class Packs {
    public static final boolean IRIS = there();

    private Packs() {}

    private static boolean there() {
        try {
            Class.forName("net.irisshaders.iris.Iris", false, Packs.class.getClassLoader());
            return true;
        } catch (ClassNotFoundException | LinkageError none) {
            return false;
        }
    }
}
