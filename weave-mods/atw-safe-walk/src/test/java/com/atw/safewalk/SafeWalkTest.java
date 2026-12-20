package com.atw.safewalk;

import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.entity.player.PlayerCapabilities;
import net.weavemc.api.Hook;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;
import org.objectweb.asm.tree.analysis.Analyzer;
import org.objectweb.asm.tree.analysis.BasicVerifier;

import java.io.InputStream;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class SafeWalkTest {
    @Test
    void mappedMovementHasOneVerifiableGuardEvenOnRepeat() throws Exception {
        ClassNode entity = new ClassNode();
        try (InputStream stream = getClass().getResourceAsStream("/net/minecraft/entity/Entity.class")) {
            assertNotNull(stream);
            new ClassReader(stream).accept(entity, 0);
        }
        LedgeHook hook = new LedgeHook();
        Hook.AssemblerConfig config = mock(Hook.AssemblerConfig.class);
        hook.transform(entity, config);
        hook.transform(entity, config);
        int guards = 0;
        for (MethodNode method : entity.methods) {
            for (AbstractInsnNode instruction : method.instructions) {
                if (instruction instanceof MethodInsnNode call && call.name.equals("guardEdge")) {
                    assertEquals("moveEntity", method.name);
                    assertEquals(3, ((VarInsnNode) call.getPrevious()).var);
                    assertEquals(Opcodes.DLOAD, call.getPrevious().getOpcode());
                    new Analyzer<>(new BasicVerifier()).analyze(entity.name, method);
                    guards++;
                }
            }
        }
        assertEquals(1, guards);
    }

    @Test
    void toggleProtectsLocalWalkingButAllowsJumpFlightRidingAndSpectating() {
        try (var game = mockStatic(Minecraft.class)) {
            Minecraft client = mock(Minecraft.class);
            game.when(Minecraft::getMinecraft).thenReturn(client);
            EntityPlayerSP player = mock(EntityPlayerSP.class);
            client.thePlayer = player;
            player.capabilities = new PlayerCapabilities();
            SafeWalk.apply("off");
            assertFalse(SafeWalk.guardEdge(false, player, 0));
            assertTrue(SafeWalk.guardEdge(true, player, 0));
            SafeWalk.apply("toggle");
            assertTrue(SafeWalk.guardEdge(false, player, -0.08));
            assertTrue(SafeWalk.guardEdge(false, player, 0));
            assertFalse(SafeWalk.guardEdge(false, new Object(), 0));
            assertFalse(SafeWalk.guardEdge(false, mock(EntityPlayerSP.class), 0));
            assertFalse(SafeWalk.guardEdge(false, player, 0.42));
            player.capabilities.isFlying = true;
            assertFalse(SafeWalk.guardEdge(false, player, 0));
            player.capabilities.isFlying = false;
            when(player.isRiding()).thenReturn(true);
            assertFalse(SafeWalk.guardEdge(false, player, 0));
            when(player.isRiding()).thenReturn(false);
            when(player.isSpectator()).thenReturn(true);
            assertFalse(SafeWalk.guardEdge(false, player, 0));
            assertTrue(SafeWalk.guardEdge(true, player, 0));
            SafeWalk.apply("off");
        }
    }
}
