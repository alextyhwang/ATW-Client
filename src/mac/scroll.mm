// libatw-scroll.dylib, for 1.8.9 on the Mac: how far fingers moved on the trackpad, in points, as macOS says it. LWJGL 2 only passes on
// whole numbers of "lines", without their kind and without telling the momentum from the fingers. It listens beside the game and takes
// nothing away. MacScroll.java asks once a frame; each number is what came since then, up is positive.
//
// And the left click with Control held. LWJGL 2 makes a right click of it, as Macs do in menus. In the game Control sprints, so whoever ran
// at somebody could not hit them. While the game has the mouse, the click goes on without its Control. MacScroll.playing says when.
//
// The functions only take and return numbers, so jni.h is not needed.
#import <AppKit/AppKit.h>
#import <os/lock.h>
#include <atomic>

static os_unfair_lock lock = OS_UNFAIR_LOCK_INIT;
static double fingers, after, wheel;
static std::atomic<bool> playing{false};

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
        static id clicking;
        clicking = [NSEvent addLocalMonitorForEventsMatchingMask:NSEventMaskLeftMouseDown handler:^NSEvent*(NSEvent* event) {
            if (!playing || !(event.modifierFlags & NSEventModifierFlagControl))
                return event;
            NSEvent* plain = [NSEvent mouseEventWithType:event.type
                                                location:event.locationInWindow
                                           modifierFlags:event.modifierFlags & ~NSEventModifierFlagControl
                                               timestamp:event.timestamp
                                            windowNumber:event.windowNumber
                                                 context:nil
                                             eventNumber:event.eventNumber
                                              clickCount:event.clickCount
                                                pressure:event.pressure];
            return plain ? plain : event;
        }];
    });
}

extern "C" __attribute__((visibility("default"))) void Java_com_atw_rebrand_skin_MacScroll_playing(void* env, void* self, unsigned char on) { playing = on != 0; }

JAVA(double, finger) { return take(&fingers); }
JAVA(double, momentum) { return take(&after); }
JAVA(double, lines) { return take(&wheel); }
