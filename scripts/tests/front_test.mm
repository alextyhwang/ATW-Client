// A game on the Mac lies over other programs only while it is in use (src/mac/front.mm).
// front_test: with the rule. OLD=1 front_test: without it, which has to fail.
#import <AppKit/AppKit.h>
#include <objc/runtime.h>
// Windows nobody can see (alpha 0, no front, no icon): only the numbers of the window list count.
extern "C" int Agent_OnLoad(void*, char*, void*);
static BOOL active; static BOOL isActive(id, SEL) { return active; }
static int bad; static void is(const char* what, long got, long want) { printf("%s %s: %ld, wanted %ld\n", got == want ? "ok  " : "FAIL", what, got, want); bad += got != want; }
static long real(NSWindow* w) { NSArray* l = CFBridgingRelease(CGWindowListCopyWindowInfo(kCGWindowListOptionIncludingWindow, (CGWindowID)w.windowNumber)); return l.count ? [l[0][(id)kCGWindowLayer] longValue] : -99; }
static void turn(double s) { [NSRunLoop.mainRunLoop runUntilDate:[NSDate dateWithTimeIntervalSinceNow:s]]; }
int main() { @autoreleasepool {
  [NSApplication sharedApplication]; [NSApp setActivationPolicy:NSApplicationActivationPolicyAccessory];
  const bool fixed = !getenv("OLD"); if (fixed) Agent_OnLoad(nullptr, nullptr, nullptr);
  method_setImplementation(class_getInstanceMethod(NSApplication.class, @selector(isActive)), (IMP)isActive);
  NSWindow* w = [[NSWindow alloc] initWithContentRect:NSMakeRect(0, 0, 40, 40) styleMask:NSWindowStyleMaskBorderless backing:NSBackingStoreBuffered defer:NO];
  w.alphaValue = 0; w.ignoresMouseEvents = YES; [w orderBack:nil]; const long top = kCGMainMenuWindowLevel + 1; NSNotificationCenter* c = NSNotificationCenter.defaultCenter;
  active = YES; [w setLevel:top]; turn(.2); is("in use, full screen", real(w), top);
  active = NO; [c postNotificationName:NSApplicationDidResignActiveNotification object:NSApp]; turn(.2); is("player clicked away", real(w), 0);
  [w setLevel:top]; turn(.2); is("game asks again while away", real(w), 0);
  active = YES; [c postNotificationName:NSApplicationDidBecomeActiveNotification object:NSApp]; turn(.2); is("player is back", real(w), top);
  [w setLevel:0]; active = NO; [c postNotificationName:NSApplicationDidResignActiveNotification object:NSApp]; active = YES; [c postNotificationName:NSApplicationDidBecomeActiveNotification object:NSApp]; turn(.2); is("a window that was ordinary stays so", real(w), 0);
  printf("%d failed\n", bad); return bad; } }
