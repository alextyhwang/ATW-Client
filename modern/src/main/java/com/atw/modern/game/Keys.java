package com.atw.modern.game;

/** Key numbers. Settings keep GLFW's; Minecraft 26.3 moved to SDL3, which counts keys by their place on the board. */
public final class Keys {
    private static final int[][] SDL = {
        {48, 39}, {256, 41}, {257, 40}, {258, 43}, {259, 42}, {32, 44}, {45, 45}, {61, 46}, {91, 47}, {93, 48}, {92, 49}, {59, 51}, {39, 52}, {96, 53},
        {44, 54}, {46, 55}, {47, 56}, {280, 57}, {260, 73}, {268, 74}, {266, 75}, {261, 76}, {269, 77}, {267, 78}, {262, 79}, {263, 80}, {264, 81}, {265, 82},
        {341, 224}, {340, 225}, {342, 226}, {345, 228}, {344, 229}, {346, 230}, {334, 87}, {333, 86}, {335, 88},
        {281, 71}, {282, 83}, {283, 70}, {284, 72}, {320, 98}, {330, 99}, {331, 84}, {332, 85}, {336, 103}, {343, 227}, {347, 231},
    };

    /** Lunar's names, which are those of 1.8.9, without KEY_. */
    private static final java.util.Map<String, Integer> NAMES = new java.util.HashMap<>();
    static {
        String names = "SPACE 32 APOSTROPHE 39 COMMA 44 MINUS 45 PERIOD 46 SLASH 47 SEMICOLON 59 EQUALS 61 LBRACKET 91 BACKSLASH 92 RBRACKET 93 GRAVE 96"
            + " ESCAPE 256 RETURN 257 TAB 258 BACK 259 INSERT 260 DELETE 261 RIGHT 262 LEFT 263 DOWN 264 UP 265 PGUP 266 PGDOWN 267 HOME 268 END 269"
            + " CAPITAL 280 SCROLL 281 NUMLOCK 282 PRINTSC 283 PAUSE 284 DECIMAL 330 DIVIDE 331 MULTIPLY 332 SUBTRACT 333 ADD 334 NUMPADENTER 335 NUMPADEQUALS 336"
            + " LSHIFT 340 LCONTROL 341 LMENU 342 LWINDOWS 343 RSHIFT 344 RCONTROL 345 RMENU 346 RWINDOWS 347";
        String[] each = names.split(" ");
        for (int i = 0; i < each.length; i += 2) NAMES.put(each[i], Integer.valueOf(each[i + 1]));
        for (char c = 'A'; c <= 'Z'; c++) NAMES.put(String.valueOf(c), (int) c);
        for (int i = 0; i < 10; i++) {
            NAMES.put(String.valueOf(i), 48 + i);
            NAMES.put("NUMPAD" + i, 320 + i);
        }
        for (int i = 1; i <= 25; i++) NAMES.put("F" + i, 289 + i);
    }

    private Keys() {}

    /** Lunar's name for a key, or null. */
    public static String name(int key) {
        for (java.util.Map.Entry<String, Integer> each : NAMES.entrySet()) if (each.getValue() == key) return each.getKey();
        return null;
    }

    /** The key of a Lunar setting, or 0: none, or a mouse button. */
    public static int named(String name) {
        return NAMES.getOrDefault(name.replace("KEY_", ""), 0);
    }

    static int toSdl(int glfw) {
        if (glfw >= 65 && glfw <= 90) return glfw - 61;
        if (glfw >= 49 && glfw <= 57) return glfw - 19;
        if (glfw >= 290 && glfw <= 301) return glfw - 232;
        if (glfw >= 321 && glfw <= 329) return glfw - 232;
        for (int[] pair : SDL) if (pair[0] == glfw) return pair[1];
        return 0;
    }

    static int fromSdl(int sdl) {
        if (sdl >= 4 && sdl <= 29) return sdl + 61;
        if (sdl >= 30 && sdl <= 38) return sdl + 19;
        if (sdl >= 58 && sdl <= 69) return sdl + 232;
        if (sdl >= 89 && sdl <= 97) return sdl + 232;
        for (int[] pair : SDL) if (pair[1] == sdl) return pair[0];
        return 0;
    }

    /** Left is 0, right 1 and the middle 2 for us, as before 26.3. Since then the game counts left 1, middle 2, right 3. */
    public static int mouseFromGame(int button) {
        //#if MC >= 260300
        return button == 1 ? 0 : button == 3 ? 1 : button == 2 ? 2 : button - 1;
        //#else
        return button;
        //#endif
    }

    public static int mouseToGame(int button) {
        //#if MC >= 260300
        return button == 0 ? 1 : button == 1 ? 3 : button == 2 ? 2 : button + 1;
        //#else
        return button;
        //#endif
    }

    /** As in {@link com.atw.modern.old.Keyboard#held}. */
    public static int heldFromGame(int mods) {
        //#if MC >= 260300
        return ((mods & 3) != 0 ? 1 : 0) | ((mods & 0xC0) != 0 ? 2 : 0) | ((mods & 0x300) != 0 ? 4 : 0) | ((mods & 0xC00) != 0 ? 8 : 0);
        //#else
        return mods & 15;
        //#endif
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
