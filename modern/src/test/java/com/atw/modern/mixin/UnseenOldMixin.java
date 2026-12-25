//#only MC == 12111
package com.atw.modern.mixin;

import com.atw.modern.test.Bench;
import com.mojang.blaze3d.systems.RenderSystem;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.GL32C;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Only in test jars. The same as UnseenMixin for 1.21.11: with "unseen on" a frame is drawn and handed over, but not shown, and at most two wait for the graphics card, as when the window is shown. */
@Mixin(RenderSystem.class)
public abstract class UnseenOldMixin {
    private static final long[] ATW$DONE = new long[2];
    private static int atw$at;

    @Redirect(method = "flipFrame", at = @At(value = "INVOKE", target = "Lorg/lwjgl/glfw/GLFW;glfwSwapBuffers(J)V"))
    private static void atw$unseen(long window) {
        if (!Bench.unseen) {
            GLFW.glfwSwapBuffers(window);
            return;
        }
        int at = atw$at = 1 - atw$at;
        if (ATW$DONE[at] != 0) {
            GL32C.glClientWaitSync(ATW$DONE[at], GL32C.GL_SYNC_FLUSH_COMMANDS_BIT, 1_000_000_000L);
            GL32C.glDeleteSync(ATW$DONE[at]);
        }
        ATW$DONE[at] = GL32C.glFenceSync(GL32C.GL_SYNC_GPU_COMMANDS_COMPLETE, 0);
        GL32C.glFlush();
    }
}
