package com.atw.modern.game;

/** 1.8.9's colour codes under their old names, for the shared stats code. */
public enum EnumChatFormatting {
    BLACK('0'), DARK_BLUE('1'), DARK_GREEN('2'), DARK_AQUA('3'), DARK_RED('4'), DARK_PURPLE('5'), GOLD('6'), GRAY('7'), DARK_GRAY('8'), BLUE('9'),
    GREEN('a'), AQUA('b'), RED('c'), LIGHT_PURPLE('d'), YELLOW('e'), WHITE('f'), OBFUSCATED('k'), BOLD('l'), STRIKETHROUGH('m'), UNDERLINE('n'),
    ITALIC('o'), RESET('r');

    private final String code;

    EnumChatFormatting(char code) {
        this.code = "\u00a7" + code;
    }

    @Override
    public String toString() {
        return code;
    }
}
