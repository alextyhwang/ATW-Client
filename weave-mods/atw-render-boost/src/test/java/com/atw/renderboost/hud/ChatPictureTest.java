package com.atw.renderboost.hud;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

public class ChatPictureTest {
    private static final long MS = 1_000_000;

    /** Frames of that length, the HUD every 50 ms and both in the same frame at first. */
    private static int together(double frame, int frames) {
        double chat = 0, hud = 0;
        int both = 0, chats = 0;
        for (int i = 1; i <= frames; i++) {
            double now = i * frame;
            // The chat comes before the world, the HUD after it.
            boolean drawsChat = ChatPicture.due((long) ((now - chat) * MS), (long) ((now - hud) * MS)), drawsHud = now - hud >= 50;
            if (drawsChat) { chat = now; chats++; }
            if (drawsHud) hud = now;
            if (drawsChat && drawsHud) both++;
        }
        assertTrue(chats * 80 >= frames * frame, "at least every 80 ms at " + frame + ": " + chats);
        assertTrue(chats * 50 <= frames * frame + 50, "not more often than every 50 ms");
        return both;
    }

    @Test void neverInTheHudsFrameOnceApart() {
        for (double frame : new double[]{0.8, 1.2, 2.5, 4.17, 6.9, 8.33}) assertTrue(together(frame, 5000) <= 1, frame + " ms");
    }

    @Test void whereFramesAreLongItStillComes() { for (double frame : new double[]{16.7, 33.3}) together(frame, 500); }

    @Test void withoutAHudItKeepsItsOwnTime() {
        assertFalse(ChatPicture.due(49 * MS, 500 * MS));
        assertTrue(ChatPicture.due(50 * MS, 500 * MS));
    }
}
