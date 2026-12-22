package com.atw.rebrand.skin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiTextField;

/** Typing for our own pages: Minecraft's text field does the editing, the skin draws it. */
final class TextBox {
    private final GuiTextField field = new GuiTextField(0, Minecraft.getMinecraft().fontRendererObj, 0, 0, 0, 0);

    TextBox() { field.setMaxStringLength(100); }

    String text() { return field.getText(); }

    void clear() { field.setText(""); }

    boolean focused() { return field.isFocused(); }

    void focus(boolean on) { field.setFocused(on); }

    void key(char typed, int code) { field.textboxKeyTyped(typed, code); }

    /** hidden shows a star for each letter. */
    void draw(float x, float y, float room, float size, boolean hidden) {
        String text = hidden ? "*".repeat(text().length()) : text();
        ModsWindow.typed(text, Math.min(text.length(), field.getCursorPosition()), Math.min(text.length(), field.getSelectionEnd()), focused(), x, y, room, size);
    }
}
