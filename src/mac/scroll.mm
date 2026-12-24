// libatw-scroll.dylib, for 1.8.9 on the Mac: how far fingers moved on the trackpad, in points, as macOS says it. LWJGL 2 only passes on
// whole numbers of "lines", without their kind and without telling the momentum from the fingers. It listens beside the game and takes
// nothing away. MacScroll.java asks once a frame; each number is what came since then, up is positive.
// The functions only return numbers, so jni.h is not needed.
#import <AppKit/AppKit.h>
#import <os/lock.h>

static os_unfair_lock lock = OS_UNFAIR_LOCK_INIT;
static double fingers, after, wheel;

static double take(double* from) {
    os_unfair_lock_lock(&lock);
    const double value = *from;
    *from = 0;
    os_unfair_lock_unlock(&lock);
    return value;
}

#define JAVA(type, name) extern "C" __attribute__((visibility("default"))) type Java_com_atw_rebrand_skin_MacScroll_##name(void* env, void* self)

JAVA(void, start) {
    dispatch_async(dispatch_get_main_queue(), ^{
        static id listening;
        if (listening)
            return;
        listening = [NSEvent addLocalMonitorForEventsMatchingMask:NSEventMaskScrollWheel handler:^NSEvent*(NSEvent* event) {
            const double up = event.scrollingDeltaY;
            os_unfair_lock_lock(&lock);
            if (!event.hasPreciseScrollingDeltas)
                wheel += up;
            else if (event.momentumPhase != NSEventPhaseNone)
                after += up;
            else
                fingers += up;
            os_unfair_lock_unlock(&lock);
            return event;
        }];
    });
}

JAVA(double, finger) { return take(&fingers); }
JAVA(double, momentum) { return take(&after); }
JAVA(double, lines) { return take(&wheel); }
