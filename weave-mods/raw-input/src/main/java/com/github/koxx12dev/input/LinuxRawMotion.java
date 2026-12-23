package com.github.koxx12dev.input;

import com.sun.jna.Function;
import com.sun.jna.Memory;
import com.sun.jna.NativeLong;
import com.sun.jna.Pointer;

/**
 * The mouse as it moves on a Linux desktop, before the desktop's speed and acceleration: raw motion of X11's XInput 2, which the
 * newer Minecraft versions read as well. Xwayland passes it on while the game holds the pointer. It has a connection and a
 * thread of its own and never touches the game's window.
 */
final class LinuxRawMotion {
    private static final int GENERIC_EVENT = 35, RAW_MOTION = 17, ALL_MASTERS = 1;
    private double x, y;
    private volatile boolean moved;

    /** False when this display has no XInput 2. The caller then keeps Minecraft's own reading. */
    boolean start() {
        Pointer display = call("X11", "XOpenDisplay").invokePointer(new Object[] {null});
        if (display == null) return false;
        // From 2.1 on raw motion also arrives while another connection, here the game's, holds the pointer. With 2.0 it does not.
        int[] opcode = new int[1], major = {2}, minor = {2};
        if (call("X11", "XQueryExtension").invokeInt(new Object[] {display, "XInputExtension", opcode, new int[1], new int[1]}) == 0
                || call("Xi", "XIQueryVersion").invokeInt(new Object[] {display, major, minor}) != 0) {
            call("X11", "XCloseDisplay").invokeInt(new Object[] {display});
            return false;
        }
        Memory bits = new Memory(4), mask = new Memory(16);
        if (major[0] < 2 || major[0] == 2 && minor[0] < 1) {
            call("X11", "XCloseDisplay").invokeInt(new Object[] {display});
            return false;
        }
        bits.setInt(0, 0);
        bits.setByte(RAW_MOTION >> 3, (byte) (1 << (RAW_MOTION & 7)));
        mask.setInt(0, ALL_MASTERS);
        mask.setInt(4, 4);
        mask.setPointer(8, bits);
        NativeLong root = (NativeLong) call("X11", "XDefaultRootWindow").invoke(NativeLong.class, new Object[] {display});
        call("Xi", "XISelectEvents").invokeInt(new Object[] {display, root, mask, 1});
        call("X11", "XFlush").invokeInt(new Object[] {display});
        Thread thread = new Thread(() -> read(display, opcode[0]), "ATW raw mouse");
        thread.setDaemon(true);
        thread.start();
        return true;
    }

    private static Function call(String library, String name) {
        // The names of the libraries that are there without a developer's package.
        return Function.getFunction(library.equals("Xi") ? "libXi.so.6" : "libX11.so.6", name);
    }

    private void read(Pointer display, int opcode) {
        Function next = call("X11", "XNextEvent"), data = call("X11", "XGetEventData"), free = call("X11", "XFreeEventData");
        Memory event = new Memory(192);
        while (true) {
            next.invokeInt(new Object[] {display, event});
            // XGenericEventCookie: type 0, extension 32, kind 36, data 48.
            if (event.getInt(0) != GENERIC_EVENT || event.getInt(32) != opcode || data.invokeInt(new Object[] {display, event}) == 0) continue;
            if (event.getInt(36) == RAW_MOTION) take(event.getPointer(48));
            free.invokeVoid(new Object[] {display, event});
        }
    }

    /** XIRawEvent: length of the mask 64, mask 72, raw values 88. Only axes that moved have a value. */
    private void take(Pointer motion) {
        int length = motion.getInt(64);
        if (length <= 0) return;
        int axes = motion.getPointer(72).getByte(0);
        Pointer values = motion.getPointer(88);
        double across = (axes & 1) != 0 ? values.getDouble(0) : 0, down = (axes & 2) != 0 ? values.getDouble((axes & 1) != 0 ? 8 : 0) : 0;
        add(across, down);
    }

    synchronized void add(double across, double down) {
        x += across;
        y += down;
        moved = true;
    }

    /** Whether anything has arrived since the last {@link #forget}. */
    boolean moved() { return moved; }

    /** Whole counts since the last call; what is left of them stays for the next one. */
    synchronized long take() {
        int wholeX = (int) x, wholeY = (int) y;
        x -= wholeX;
        y -= wholeY;
        return (long) wholeX << 32 | wholeY & 0xFFFFFFFFL;
    }

    synchronized void forget() {
        x = y = 0;
        moved = false;
    }
}
