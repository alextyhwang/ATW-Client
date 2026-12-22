package com.atw.rebrand.skin;

import static org.junit.jupiter.api.Assertions.*;

import java.util.UUID;
import org.junit.jupiter.api.Test;

class LookInGameTest {
    @Test void sessionIdsBecomePlayerIds() {
        UUID id = UUID.fromString("01234567-89ab-cdef-0123-456789abcdef");
        assertEquals(id, LookInGame.id("0123456789abcdef0123456789abcdef"));
        assertEquals(id, LookInGame.id(id.toString()));
        assertEquals(new UUID(0, 0), LookInGame.id("offline"));
    }
}
