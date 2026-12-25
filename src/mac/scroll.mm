// libatw-scroll.dylib, for 1.8.9 on the Mac. At the end: all pixels of a Retina screen for its window. Before that: how far fingers moved on the trackpad, in points, as macOS says it. LWJGL 2 only passes on
// whole numbers of "lines", without their kind and without telling the momentum from the fingers. It listens beside the game and takes
// nothing away. MacScroll.java asks once a frame; each number is what came since then, up is positive.
//
// And the left click with Control held. LWJGL 2 makes a right click of it, as Macs do in menus. In the game Control sprints, so whoever ran
// at somebody could not hit them. While the game has the mouse, the click goes on without its Control. MacScroll.playing says when.
//
// And Space while the game loads, for the launcher over it (Show.listen): macOS tells no other program what is pressed here, and it tells this one at once, however busy the game is.
//
// The functions only take and return numbers, so jni.h is not needed.
#import <AppKit/AppKit.h>
#import <os/lock.h>
#include <atomic>
#include <objc/runtime.h>

static os_unfair_lock lock = OS_UNFAIR_LOCK_INIT;
static double fingers, after, wheel;
static std::atomic<bool> playing{false};
static std::atomic<int> spaces{0};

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
        (void)[NSEvent addLocalMonitorForEventsMatchingMask:NSEventMaskLeftMouseDown handler:^NSEvent*(NSEvent* event) {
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
        (void)[NSEvent addLocalMonitorForEventsMatchingMask:NSEventMaskKeyDown handler:^NSEvent*(NSEvent* event) {
            if (event.keyCode == 49 && !event.isARepeat)
                ++spaces;
            return event;
        }];
    });
}

extern "C" __attribute__((visibility("default"))) void Java_com_atw_rebrand_skin_MacScroll_playing(void* env, void* self, unsigned char on) { playing = on != 0; }

JAVA(int, spaces) { return spaces.exchange(0); }
JAVA(double, finger) { return take(&fingers); }
JAVA(double, momentum) { return take(&after); }
JAVA(double, lines) { return take(&wheel); }

#pragma clang diagnostic ignored "-Wdeprecated-declarations"

// LWJGL's view for OpenGL, wherever it is in its window: in full screen macOS puts another window around it.
static NSView* gameView(NSView* view) {
    if ([NSStringFromClass(view.class) isEqualToString:@"MacOSXOpenGLView"])
        return view;
    for (NSView* each in view.subviews)
        if (NSView* found = gameView(each))
            return found;
    return nil;
}

// macOS renews the surface of a window whose size changes at once, on its main thread. The game's thread may be handing over a picture just then, and Java ended with a crash in Apple's
// driver, now and then while somebody dragged the window's corner. So this renewal waits until the game's thread asks for it between two pictures (Retina.renew), which then stands still for it.
static std::atomic<bool> renewed{true}, held{false};
static bool renewing;       // main thread only
static void (*renewNow)(id, SEL);

static void renewLater(NSOpenGLContext* context, SEL name) {
    if (held && !renewing && NSThread.isMainThread && context.view && gameView(context.view) == context.view)
        renewed = false;
    else
        renewNow(context, name);
}

static void hold() {
    static dispatch_once_t once;
    dispatch_once(&once, ^{
        Method update = class_getInstanceMethod(NSOpenGLContext.class, @selector(update));
        renewNow = (void (*)(id, SEL))method_getImplementation(update);
        method_setImplementation(update, (IMP)renewLater);
        held = true;
    });
}

static void renew(NSView* view) {
    if (![view respondsToSelector:@selector(openGLContext)])
        return;
    renewing = true;
    [(NSOpenGLContext*)[(id)view openGLContext] update];
    renewing = false;
}

extern "C" __attribute__((visibility("default"))) void Java_com_atw_rebrand_render_Retina_renew(void* env, void* self) {
    if (renewed.exchange(true))
        return;
    dispatch_sync(dispatch_get_main_queue(), ^{
        for (NSWindow* window in NSApp.windows)
            if (NSView* view = gameView(window.contentView))
                renew(view);
    });
}

// Pixels per point in percent, 0 without a window. LWJGL has a switch for this, but Lunar's build for Apple Silicon always says NO here, whatever the switch says.
// Retina.java calls it on the game's thread right after LWJGL made a window, as LWJGL itself does: the main thread is free then.
extern "C" __attribute__((visibility("default"))) int Java_com_atw_rebrand_render_Retina_sharpen(void* env, void* self) {
    __block int percent = 0;
    void (^sharpen)(void) = ^{
        for (NSWindow* window in NSApp.windows) {
            NSView* view = gameView(window.contentView);
            if (!view)
                continue;
            view.wantsBestResolutionOpenGLSurface = YES;
            // A window that is made anew keeps its context, which has to hear of it.
            hold();
            renew(view);
            percent = int(lround([view convertSizeToBacking:NSMakeSize(100, 100)].width));
        }
    };
    if (NSThread.isMainThread)
        sharpen();
    else
        dispatch_sync(dispatch_get_main_queue(), sharpen);
    return percent;
}
