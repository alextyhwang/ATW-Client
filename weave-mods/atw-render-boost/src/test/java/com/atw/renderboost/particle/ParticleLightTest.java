package com.atw.renderboost.particle;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ParticleLightTest {
    @Test void missesOnHashCollisionAndWorldChange() {
        ParticleLight light = new ParticleLight();
        Object world = new Object();
        int slot = ~light.lookup(world, 0L);
        assertTrue(slot >= 0);
        light.put(slot, 0L, 42);
        assertEquals(slot, light.lookup(world, 0L));
        long other = 1;
        while (other < 65536 && light.lookup(world, other) != ~slot) other++;
        assertEquals(~slot, light.lookup(world, other));
        light.put(slot, other, 32);
        assertEquals(~slot, light.lookup(world, 0L));
        assertEquals(slot, light.lookup(world, other));
        assertEquals(~slot, light.lookup(new Object(), other));
        assertEquals(~slot, light.lookup(world, other));
    }
}
