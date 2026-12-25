//
// The game's window and a few habits of the Mac: gamewindow.h and macdesktop.h. Only what any program may ask without
// the user's permission is used here, so no question of macOS's ever comes up because of the launcher.
//

#include "gamewindow.h"
#include "macdesktop.h"
#include "mac/front.h"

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

bool GameWindow::shown(quintptr window) { return about(window).shown; }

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

// The program that had the front before the one that has it now, whether it was one of ours, and when that changed. A program that ended does not say any more what it was.
static NSRunningApplication* before;
static NSRunningApplication* now;
static bool beforeOurs, nowOurs, endedThen;
static NSDate* changed;
constexpr double kEnds = .4;        // seconds until macOS says of a program that it ended

void MacDesktop::waitToBeAsked(bool beside) {
    if (beside)
        Front::allowed = []() { return false; };
    Front::onlyWhenAllowed();
    now = NSWorkspace.sharedWorkspace.frontmostApplication;
    nowOurs = Front::ours();
    [NSWorkspace.sharedWorkspace.notificationCenter addObserverForName:NSWorkspaceDidActivateApplicationNotification object:nil queue:NSOperationQueue.mainQueue usingBlock:^(NSNotification* note) {
        before = now;
        beforeOurs = nowOurs;
        now = note.userInfo[NSWorkspaceApplicationKey];
        nowOurs = [now.bundleIdentifier hasPrefix:@"local.atw."];
        NSDate* const moment = changed = NSDate.date;
        // Whether that program ended with the change, and not some time after the player had left it.
        dispatch_after(dispatch_time(DISPATCH_TIME_NOW, int64_t(kEnds * NSEC_PER_SEC)), dispatch_get_main_queue(), ^{
            if (changed == moment)
                endedThen = before.terminated;
        });
    }];
}

bool MacDesktop::inFront() {
    @autoreleasepool {
        if (Front::ours())
            return true;
        // The game ended, and macOS gave the front to whichever program was next. The player did not go there.
        const double since = -changed.timeIntervalSinceNow;
        return beforeOurs && since < 5 && (since < kEnds ? before.terminated : endedThen);
    }
}

static NSWindow* windowOf(QWidget* widget) { return ((__bridge NSView*)reinterpret_cast<void*>(widget->winId())).window; }

void MacDesktop::ordinary(QWidget* widget, bool fillsScreen) {
    if (!onScreen())
        return;
    NSWindow* window = windowOf(widget);
    window.level = NSNormalWindowLevel;
    window.collectionBehavior = NSWindowCollectionBehaviorManaged | NSWindowCollectionBehaviorParticipatesInCycle | NSWindowCollectionBehaviorFullScreenAuxiliary;
    window.hasShadow = NO;
    window.animationBehavior = NSWindowAnimationBehaviorNone;
    NSApp.presentationOptions = fillsScreen ? NSApplicationPresentationAutoHideDock | NSApplicationPresentationAutoHideMenuBar : NSApplicationPresentationDefault;
}

quintptr MacDesktop::number(QWidget* widget) { return onScreen() ? quintptr(windowOf(widget).windowNumber) : 0; }

bool MacDesktop::above(quintptr window, quintptr that) {
    const CFArrayRef over = CGWindowListCreate(kCGWindowListOptionOnScreenAboveWindow, CGWindowID(that));
    if (!over)
        return false;
    const bool found = CFArrayContainsValue(over, CFRangeMake(0, CFArrayGetCount(over)), reinterpret_cast<const void*>(window));
    CFRelease(over);
    return found;
}

void MacDesktop::putOver(QWidget* widget, quintptr window) {
    if (onScreen())
        [windowOf(widget) orderWindow:NSWindowAbove relativeTo:NSInteger(window)];
}

void MacDesktop::putUnder(QWidget* widget, quintptr window) {
    if (onScreen())
        [windowOf(widget) orderWindow:NSWindowBelow relativeTo:NSInteger(window)];
}

void MacDesktop::putAway(QWidget* widget, bool away) {
    if (onScreen())
        away ? [windowOf(widget) orderOut:nil] : [windowOf(widget) orderFront:nil];
}

void MacDesktop::hold(QWidget* widget, bool on) {
    if (onScreen())
        windowOf(widget).level = on ? NSFloatingWindowLevel : NSNormalWindowLevel;
}

void MacDesktop::stayAwake(bool on) {
    static id<NSObject> awake;
    if (on == (awake != nil))
        return;
    if (!on)
        [NSProcessInfo.processInfo endActivity:awake];
    if (!on && onScreen())
        NSApp.presentationOptions = NSApplicationPresentationDefault;
    awake = on ? [NSProcessInfo.processInfo beginActivityWithOptions:NSActivityUserInitiated | NSActivityLatencyCritical reason:@"starting the game"] : nil;
}

void MacDesktop::callForPlayer() {
    if (onScreen())
        [NSApp requestUserAttention:NSInformationalRequest];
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
    if (Front::activateNow)
        Front::activateNow(NSApp, @selector(activateIgnoringOtherApps:), YES);
    else
        [NSApp activateIgnoringOtherApps:YES];
}
