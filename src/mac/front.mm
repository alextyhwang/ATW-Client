// The game as an ordinary program of the Mac, for every version. Part of libatw-scroll.dylib, which the launcher gives to Java as an agent (-agentpath): so it is there before Java's own
// window code, which takes the front as soon as it runs.
//
// While the launcher's loading window is there, that window stands for both: the game neither takes the front nor has an icon in the Dock. It gets its icon right before the launcher gives it the
// keyboard: the menu bar only goes to a program with an icon, and when the launcher hides while it still has the menu bar, macOS puts a third program in front.
// Afterwards the game is an ordinary program, and still never comes to the front while the player is in another one.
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

// For WindowMode.start.
extern "C" __attribute__((visibility("default"))) unsigned char Java_com_atw_rebrand_render_WindowMode_front(void* env, void* self) {
    @autoreleasepool { return Front::ours(); }
}
