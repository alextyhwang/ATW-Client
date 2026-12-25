//
// The game's window and a few habits of the Mac: gamewindow.h and macdesktop.h. Only what any program may ask without
// the user's permission is used here, so no question of macOS's ever comes up because of the launcher.
//

#include "gamewindow.h"
#include "macdesktop.h"

#include <QGuiApplication>
#include <QTimer>
#include <QWidget>

#import <AppKit/AppKit.h>
#include <unistd.h>

@interface AtwOpenedAgain : NSObject {
@public
    std::function<void()> opened;
}
@end

@implementation AtwOpenedAgain
- (void)hear:(NSAppleEventDescriptor*)event reply:(NSAppleEventDescriptor*)reply {
    // After the event: macOS brings the program to the front meanwhile.
    QTimer::singleShot(0, opened);
}
@end

namespace {
// Tests without a screen have no such windows and no place in the Dock.
bool onScreen() { return QGuiApplication::platformName() == QLatin1String("cocoa"); }

// Java's programs draw their title bar as it was before macOS 26, whatever macOS they run on.
constexpr int kTitleBar = 28;

struct Found {
    CGWindowID window = 0;
    pid_t owner = 0;
    CGRect frame = CGRectZero;
    bool shown = false;
};

Found read(NSDictionary* about) {
    Found found;
    found.window = [about[(id)kCGWindowNumber] unsignedIntValue];
    found.owner = [about[(id)kCGWindowOwnerPID] intValue];
    found.shown = [about[(id)kCGWindowIsOnscreen] boolValue];
    CGRectMakeWithDictionaryRepresentation((CFDictionaryRef)about[(id)kCGWindowBounds], &found.frame);
    return found;
}

Found about(quintptr window) {
    @autoreleasepool {
        const void* numbers[] = {reinterpret_cast<const void*>(window)};
        const CFArrayRef wanted = CFArrayCreate(nullptr, numbers, 1, nullptr);
        NSArray* list = CFBridgingRelease(CGWindowListCreateDescriptionFromArray(wanted));
        CFRelease(wanted);
        return window && list.count ? read(list[0]) : Found();
    }
}

bool fillsScreen(const CGRect& frame) {
    for (NSScreen* screen in NSScreen.screens)
        if (NSWidth(screen.frame) == frame.size.width && frame.size.height >= NSHeight(screen.frame) - screen.safeAreaInsets.top)
            return true;
    return false;
}
}

quintptr GameWindow::find(qint64 pid) {
    @autoreleasepool {
        NSArray* list = CFBridgingRelease(CGWindowListCopyWindowInfo(kCGWindowListOptionOnScreenOnly | kCGWindowListExcludeDesktopElements, kCGNullWindowID));
        Found best;
        for (NSDictionary* each in list) {
            const Found found = read(each);
            // Tooltips and helper windows are small.
            if (found.owner == pid && found.frame.size.width >= 200 && found.frame.size.height >= 150
                    && found.frame.size.width * found.frame.size.height > best.frame.size.width * best.frame.size.height)
                best = found;
        }
        return best.window;
    }
}

bool GameWindow::exists(quintptr window) {
    return about(window).window != 0;
}

QRect GameWindow::area(quintptr window) {
    const Found found = about(window);
    if (!found.window)
        return {};
    CGRect inside = found.frame;
    if (!fillsScreen(inside)) {
        inside.origin.y += kTitleBar;
        inside.size.height -= kTitleBar;
    }
    // Quartz counts in points from the top left corner of the main screen, as Qt does.
    const qreal pixels = NSScreen.screens.count ? NSScreen.screens[0].backingScaleFactor : 1;
    return QRectF(inside.origin.x * pixels, inside.origin.y * pixels, inside.size.width * pixels, inside.size.height * pixels).toRect();
}

qint64 GameWindow::activePid() {
    @autoreleasepool {
        return NSWorkspace.sharedWorkspace.frontmostApplication.processIdentifier;
    }
}

quintptr GameWindow::active() {
    return find(activePid());
}

bool GameWindow::spaceDown() { return CGEventSourceKeyState(kCGEventSourceStateCombinedSessionState, 49); }

void GameWindow::activate(quintptr window) {
    @autoreleasepool {
        const pid_t owner = about(window).owner;
        if (owner == getpid())
            return [NSApp activateIgnoringOtherApps:YES];
        // The program in front has to agree, and until now that is this one.
        NSRunningApplication* game = [NSRunningApplication runningApplicationWithProcessIdentifier:owner];
        if (game && NSApp)
            [NSApp yieldActivationToApplication:game];
        [game activateWithOptions:NSApplicationActivateAllWindows];
    }
}

void GameWindow::hide(quintptr window) {
    @autoreleasepool {
        [[NSRunningApplication runningApplicationWithProcessIdentifier:about(window).owner] hide];
    }
}

// The name comes from the program (JavaHost) and the picture from the game: no program may change another's window here.
void GameWindow::brand(quintptr, const QString&, const QVector<QImage>&) {}

// macOS would ask the player whether ATW may record the screen. A closing animation is not worth that question.
QImage GameWindow::picture(quintptr) { return {}; }

bool GameWindow::composited() { return true; }

bool MacDesktop::reducedMotion() {
    return NSWorkspace.sharedWorkspace.accessibilityDisplayShouldReduceMotion;
}

void MacDesktop::renewShadow(QWidget* widget) {
    if (!onScreen())
        return;
    [((__bridge NSView*)reinterpret_cast<void*>(widget->winId())).window invalidateShadow];
}

void MacDesktop::standardColors(QWidget* widget) {
    if (onScreen())
        ((__bridge NSView*)reinterpret_cast<void*>(widget->winId())).window.colorSpace = NSColorSpace.sRGBColorSpace;
}

void MacDesktop::coverEverything(QWidget* widget) {
    if (!onScreen())
        return;
    NSWindow* window = ((__bridge NSView*)reinterpret_cast<void*>(widget->winId())).window;
    window.level = NSScreenSaverWindowLevel;
    window.collectionBehavior = NSWindowCollectionBehaviorCanJoinAllSpaces | NSWindowCollectionBehaviorFullScreenAuxiliary | NSWindowCollectionBehaviorStationary;
    window.hasShadow = NO;
    window.animationBehavior = NSWindowAnimationBehaviorNone;
}

void MacDesktop::lift(QWidget* widget) {
    if (onScreen())
        [((__bridge NSView*)reinterpret_cast<void*>(widget->winId())).window orderFrontRegardless];
}

void MacDesktop::showInDock(bool on) {
    if (onScreen())
        [NSApp setActivationPolicy:on ? NSApplicationActivationPolicyRegular : NSApplicationActivationPolicyAccessory];
}

void MacDesktop::whenOpenedAgain(const std::function<void()>& opened) {
    if (!onScreen())
        return;
    static AtwOpenedAgain* const ear = [AtwOpenedAgain new];
    ear->opened = opened;
    // Once the program runs: AppKit sets its own answer while it starts.
    QTimer::singleShot(0, []() {
        [NSAppleEventManager.sharedAppleEventManager setEventHandler:ear andSelector:@selector(hear:reply:)
                                                       forEventClass:kCoreEventClass andEventID:kAEReopenApplication];
    });
}

void MacDesktop::openGamesStill() {
    const CFStringRef bundle = CFSTR("local.atw.game");
    CFPreferencesSetAppValue(CFSTR("NSAutomaticWindowAnimationsEnabled"), kCFBooleanFalse, bundle);
    CFPreferencesAppSynchronize(bundle);
}

void MacDesktop::comeForward() {
    [NSApp activateIgnoringOtherApps:YES];
}
