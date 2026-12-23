package com.github.koxx12dev.input;

import net.minecraft.util.MouseHelper;

/** Raw movement while there is some, Minecraft's own otherwise. The two are never added. */
public final class LinuxMouseHelper extends MouseHelper {
    /** So many looks in which Minecraft saw the mouse move and raw motion did not: it does not work here after all. */
    private static final int PATIENCE = 20;
    private final LinuxRawMotion motion;
    private int silent;
    private boolean told;

    LinuxMouseHelper(LinuxRawMotion motion) { this.motion = motion; }

    /** Installs itself, or leaves Minecraft's helper when this display cannot do it. */
    public static MouseHelper orElse(MouseHelper before) {
        try {
            LinuxRawMotion motion = new LinuxRawMotion();
            if (motion.start()) return new LinuxMouseHelper(motion);
            System.out.println("[RawInput] This display has no raw mouse movement; Minecraft reads the mouse.");
        } catch (RuntimeException | LinkageError unavailable) {
            System.out.println("[RawInput] Raw mouse movement is not available: " + unavailable);
        }
        return before;
    }

    @Override
    public void grabMouseCursor() {
        super.grabMouseCursor();
        // What happened in a menu does not turn the player.
        motion.forget();
        silent = 0;
    }

    @Override
    public void mouseXYChange() {
        super.mouseXYChange();
        choose();
    }

    void choose() {
        long pair = motion.take();
        int across = (int) (pair >> 32), down = (int) pair;
        if (across != 0 || down != 0) silent = 0;
        else if ((deltaX != 0 || deltaY != 0) && ++silent > PATIENCE) return;
        if (!motion.moved()) return;
        if (!told) System.out.println("[RawInput] Reading raw mouse movement.");
        told = true;
        deltaX = across;
        deltaY = -down;
    }

    public boolean works() { return motion.moved() && silent <= PATIENCE; }
}
