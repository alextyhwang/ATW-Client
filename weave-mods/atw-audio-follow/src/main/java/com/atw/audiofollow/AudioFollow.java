package com.atw.audiofollow;

import java.nio.IntBuffer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.audio.SoundHandler;
import net.weavemc.api.event.EventBus;
import net.weavemc.api.event.TickEvent;
import org.lwjgl.BufferUtils;
import org.lwjgl.openal.AL;
import org.lwjgl.openal.ALC10;
import org.lwjgl.openal.ALCdevice;

/**
 * Game side. Weave's TickEvent.Post fires at the end of Minecraft.runTick on the
 * client thread; every fifth tick this checks the AirSwitch signal file and the
 * OpenAL device's ALC_CONNECTED state, and reloads only the sound system when
 * either says the output moved.
 */
final class AudioFollow {
    /** ALC_CONNECTED from ALC_EXT_disconnect. */
    static final int ALC_CONNECTED = 0x313;
    private static final String DISCONNECT_EXTENSION = "ALC_EXT_disconnect";

    private final SignalFile signal = SignalFile.fromEnvironment();
    private volatile long touched = signal == null ? 0L : signal.mtime();
    private final ReloadPolicy policy = new ReloadPolicy(touched);
    private final IntBuffer connected = BufferUtils.createIntBuffer(1);
    private ALCdevice queriedDevice;
    private boolean disconnectSupported;
    private boolean narrowReloadFailed;

    void register() {
        if (signal != null) {
            Thread watch = new Thread(this::watch, "ATW sound output");
            watch.setDaemon(true);
            watch.start();
        }
        EventBus.subscribe(TickEvent.Post.class, this::onTick);
        ATWAudioFollow.log(signal == null
                ? "ProgramData is not set; only device-loss detection is active."
                : "Watching " + signal.file() + " and the OpenAL device state.");
    }

    private void onTick(TickEvent.Post event) {
        if (!policy.tick()) return;
        long now = System.nanoTime();
        long mtime = touched;
        // Skip the device query inside the debounce window: a reload may still be
        // reopening OpenAL on the sound system's starter thread.
        boolean lost = policy.canReload(now) && deviceLost();
        String reason = policy.check(now, mtime, lost);
        if (reason != null) reload(reason);
    }

    /** Beside the game: asking Windows for a file's date can take longer than everything else in a tick. */
    private void watch() {
        try {
            while (true) {
                Thread.sleep(250);
                touched = signal.mtime();
            }
        } catch (InterruptedException end) {
            Thread.currentThread().interrupt();
        }
    }

    private boolean deviceLost() {
        try {
            if (!AL.isCreated()) return false;
            ALCdevice device = AL.getDevice();
            if (device == null) return false;
            if (device != queriedDevice) {
                queriedDevice = device;
                disconnectSupported = ALC10.alcIsExtensionPresent(device, DISCONNECT_EXTENSION);
                if (!disconnectSupported) {
                    ATWAudioFollow.log(DISCONNECT_EXTENSION + " is not available; only the signal file is used.");
                }
            }
            if (!disconnectSupported) return false;
            connected.clear();
            ALC10.alcGetInteger(device, ALC_CONNECTED, connected);
            return connected.get(0) == 0;
        } catch (Throwable t) {
            // Missing extension, an ALC error or a device torn down mid-query.
            disconnectSupported = false;
            return false;
        }
    }

    private void reload(String reason) {
        ATWAudioFollow.log("Reloading sound system: " + reason + ".");
        try {
            Minecraft mc = Minecraft.getMinecraft();
            SoundHandler handler = mc.getSoundHandler();
            if (handler == null) return;
            if (!narrowReloadFailed) {
                try {
                    // Same first step as SoundHandler.onResourceManagerReload, without re-reading sounds.json.
                    handler.sndManager.reloadSoundSystem();
                    return;
                } catch (LinkageError e) {
                    narrowReloadFailed = true;
                    ATWAudioFollow.log("Narrow reload unavailable (" + e + "); using the full sound reload.");
                }
            }
            handler.onResourceManagerReload(mc.getResourceManager());
        } catch (Throwable t) {
            ATWAudioFollow.log("Sound reload failed: " + t);
        } finally {
            queriedDevice = null; // the reload opens a new device
        }
    }
}
