package com.atw.modern.game;

/** Key numbers. Settings keep GLFW's; Minecraft 26.3 moved to SDL3, which counts keys by their place on the board. */
public final class Keys {
    private static final int[][] SDL = {
        {48, 39}, {256, 41}, {257, 40}, {258, 43}, {259, 42}, {32, 44}, {45, 45}, {61, 46}, {91, 47}, {93, 48}, {92, 49}, {59, 51}, {39, 52}, {96, 53},
        {44, 54}, {46, 55}, {47, 56}, {280, 57}, {260, 73}, {268, 74}, {266, 75}, {261, 76}, {269, 77}, {267, 78}, {262, 79}, {263, 80}, {264, 81}, {265, 82},
        {341, 224}, {340, 225}, {342, 226}, {345, 228}, {344, 229}, {346, 230}, {334, 87}, {333, 86}, {335, 88},
    };

    private Keys() {}

    static int toSdl(int glfw) {
        if (glfw >= 65 && glfw <= 90) return glfw - 61;
        if (glfw >= 49 && glfw <= 57) return glfw - 19;
        if (glfw >= 290 && glfw <= 301) return glfw - 232;
        for (int[] pair : SDL) if (pair[0] == glfw) return pair[1];
        return 0;
    }

    static int fromSdl(int sdl) {
        if (sdl >= 4 && sdl <= 29) return sdl + 61;
        if (sdl >= 30 && sdl <= 38) return sdl + 19;
        if (sdl >= 58 && sdl <= 69) return sdl + 232;
        for (int[] pair : SDL) if (pair[1] == sdl) return pair[0];
        return 0;
    }

    /** What this Minecraft calls the key. */
    public static int toGame(int key) {
        //#if MC >= 260300
        return toSdl(key);
        //#else
        return key;
        //#endif
    }

    public static int fromGame(int key) {
        //#if MC >= 260300
        return fromSdl(key);
        //#else
        return key;
        //#endif
    }
}
