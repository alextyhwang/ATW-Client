package com.atw.rebrand.marks;

/** The client a player uses. Its mark is a letter of a font of ours (scripts/generate_marks.py), so it is placed, dimmed and drawn with the name. */
public enum Mark {
    ATW('\uf5a0'), LUNAR('\uf5a2'), DAWN('\uf5a4');

    public final char letter;

    Mark(char letter) { this.letter = letter; }
}
