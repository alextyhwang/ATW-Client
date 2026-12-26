// The game as an ordinary program of the Mac, for every version. Part of libatw-scroll.dylib, which the launcher gives to Java as an agent (-agentpath): so it is there before Java's own
// window code, which takes the front as soon as it runs.
//
// While the launcher's loading window is there, that window stands for both: the game neither takes the front nor has an icon in the Dock. It gets its icon right before the launcher gives it the
// keyboard: the menu bar only goes to a program with an icon, and when the launcher hides while it still has the menu bar, macOS puts a third program in front.
// Afterwards the game is an ordinary program, and still never comes to the front while the player is in another one.
//
// And none of its windows lies over another program the player went to. GLFW, SDL and Java put a full-screen window over everything, the menu bar too, and leave it there: SDL only
// lowers it by putting it into the Dock, which we forbid (SDL_VIDEO_MINIMIZE_ON_FOCUS_LOSS in modernlaunch.cpp). So a window is above the others only while the game is the program in use.
#include "front.h"

#include <atomic>

static NSString* folder;        // of the files launcher and game leave for each other (src/launch/launchshow.h); nil without the loading window
static std::atomic<bool> covered{false};
static id<NSObject> awake;
static BOOL (*policyNow)(id, SEL, NSInteger);

static bool has(NSString* name) { return [NSFileManager.defaultManager fileExistsAtPath:[folder stringByAppendingPathComponent:name]]; }

static bool mayComeForward() { return !covered && Front::ours(); }

static BOOL setPolicy(id self, SEL name, NSInteger policy) {
    return policyNow(self, name, covered && policy == NSApplicationActivationPolicyRegular ? NSApplicationActivationPolicyAccessory : policy);
}

static void (*levelNow)(id, SEL, NSWindowLevel);
static const char kWanted = 0;      // the level a window asked for while the game was not in use, or had when the player left

static void want(NSWindow* window, NSNumber* level) { objc_setAssociatedObject(window, &kWanted, level, OBJC_ASSOCIATION_RETAIN_NONATOMIC); }

static void setLevel(NSWindow* self, SEL name, NSWindowLevel level) {
    const bool waits = level > NSNormalWindowLevel && ![NSApp isActive];
    want(self, waits ? @(level) : nil);
    levelNow(self, name, waits ? NSNormalWindowLevel : level);
}

static void onlyAboveWhileInUse() {
    const Method method = class_getInstanceMethod(NSWindow.class, @selector(setLevel:));
    levelNow = (void (*)(id, SEL, NSWindowLevel))method_getImplementation(method);
    method_setImplementation(method, (IMP)setLevel);
    NSNotificationCenter* const center = NSNotificationCenter.defaultCenter;
    [center addObserverForName:NSApplicationDidResignActiveNotification object:nil queue:nil usingBlock:^(NSNotification*) {
        for (NSWindow* window in [NSApp windows])
            if (const NSWindowLevel level = window.level; level > NSNormalWindowLevel) {
                want(window, @(level));
                levelNow(window, @selector(setLevel:), NSNormalWindowLevel);
                // A window that comes down a level is the first one there, over the program the player just went to.
                if (NSRunningApplication* front = Front::program(); front && front.processIdentifier != getpid())
                    [window orderBack:nil];
            }
    }];
    [center addObserverForName:NSApplicationDidBecomeActiveNotification object:nil queue:nil usingBlock:^(NSNotification*) {
        for (NSWindow* window in [NSApp windows])
            if (NSNumber* level = objc_getAssociatedObject(window, &kWanted)) {
                want(window, nil);
                levelNow(window, @selector(setLevel:), level.integerValue);
            }
    }];
}

// Until the launcher's window is gone, or gave up without a word.
static void look(int drawnFor, int times) {
    if (!drawnFor && has(@"drawn"))
        drawnFor = 1;
    const bool over = has(@"gone") || drawnFor > 240 || times > 12000;
    if (over)
        covered = false;
    // Java makes the application object itself, so only once it is there.
    if (NSApp) {
        const NSInteger wanted = over || has(@"front") ? NSApplicationActivationPolicyRegular : NSApplicationActivationPolicyAccessory;
        if ([NSApp activationPolicy] != wanted) {
            const bool had = [NSApp isActive];
            policyNow(NSApp, @selector(setActivationPolicy:), wanted);
            // macOS may hand the front to another program while the game becomes one with an icon. The game had it a moment ago, so it takes it back, whoever has it now; later only from ours.
            if (over && had)
                for (int ms = 30; ms < 600; ms += 90)
                    dispatch_after(dispatch_time(DISPATCH_TIME_NOW, ms * NSEC_PER_MSEC), dispatch_get_main_queue(), ^{
                        if ([NSApp isActive])
                            return;
                        ms < 200 ? Front::activateNow(NSApp, @selector(activateIgnoringOtherApps:), YES) : [NSApp activateIgnoringOtherApps:YES];
                    });
        }
    }
    if (over) {
        if (awake)
            [NSProcessInfo.processInfo endActivity:awake];
        awake = nil;
        return;
    }
    dispatch_after(dispatch_time(DISPATCH_TIME_NOW, 50 * NSEC_PER_MSEC), dispatch_get_main_queue(), ^{ look(drawnFor ? drawnFor + 1 : 0, times + 1); });
}

extern "C" __attribute__((visibility("default"))) int Agent_OnLoad(void* machine, char* options, void* reserved) {
    @autoreleasepool {
        Front::allowed = mayComeForward;
        Front::onlyWhenAllowed();
        onlyAboveWhileInUse();
        if (options && *options) {
            folder = [NSString stringWithUTF8String:options];
            covered = true;
            // macOS asks the bundle what it is when Java's window code starts. As an ordinary program for even a moment, it would be the first in Cmd+Tab from then on.
            NSMutableDictionary* about = (NSMutableDictionary*)NSBundle.mainBundle.infoDictionary;
            if ([about isKindOfClass:NSMutableDictionary.class])
                about[@"LSUIElement"] = @"1";
            const Method method = class_getInstanceMethod(NSApplication.class, @selector(setActivationPolicy:));
            policyNow = (BOOL (*)(id, SEL, NSInteger))method_getImplementation(method);
            method_setImplementation(method, (IMP)setPolicy);
            // macOS slows a program down that is not in front and has no icon.
            awake = [NSProcessInfo.processInfo beginActivityWithOptions:NSActivityUserInitiated | NSActivityLatencyCritical reason:@"starting"];
            dispatch_async(dispatch_get_main_queue(), ^{ look(0, 0); });
        }
    }
    return 0;
}
