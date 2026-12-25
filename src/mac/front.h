// Who has the keyboard on the Mac, and the one rule about it for all our programs: they come to the front when the player asks for them, never by themselves.
#pragma once
#import <AppKit/AppKit.h>
#include <dlfcn.h>
#include <objc/runtime.h>
#include <unistd.h>

namespace Front {

// NSWorkspace only hears of a change while the program's first thread waits for events, and Java's does that rarely. This old call asks the system itself; it is looked up by name because
// Apple may take it away.
inline NSRunningApplication* program() {
    struct Serial { UInt32 high, low; } serial{};
    static const auto front = (OSStatus (*)(Serial*))dlsym(RTLD_DEFAULT, "GetFrontProcess");
    static const auto number = (OSStatus (*)(const Serial*, pid_t*))dlsym(RTLD_DEFAULT, "GetProcessPID");
    pid_t pid = 0;
    if (front && number && !front(&serial) && !number(&serial, &pid) && pid > 0)
        if (NSRunningApplication* found = [NSRunningApplication runningApplicationWithProcessIdentifier:pid])
            return found;
    return NSWorkspace.sharedWorkspace.frontmostApplication;
}

// Our bundles are local.atw.*: launcher, starting program and game.
inline bool ours() {
    NSRunningApplication* front = program();
    return !front || front.processIdentifier == getpid() || [front.bundleIdentifier hasPrefix:@"local.atw."];
}

inline void (*activateNow)(id, SEL, BOOL);
inline bool (*allowed)() = ours;

inline void activateIfAllowed(id self, SEL name, BOOL others) {
    if (allowed())
        activateNow(self, name, others);
}

// Qt and Java both ask for the front as soon as they run, whatever the player is doing by then. Before their first window.
inline void onlyWhenAllowed() {
    if (activateNow)
        return;
    const Method method = class_getInstanceMethod(NSApplication.class, @selector(activateIgnoringOtherApps:));
    activateNow = (void (*)(id, SEL, BOOL))method_getImplementation(method);
    method_setImplementation(method, (IMP)activateIfAllowed);
}

} // namespace Front
