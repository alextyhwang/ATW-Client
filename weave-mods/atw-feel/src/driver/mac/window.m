// libwindow.dylib: puts the game's window somewhere, in points from the upper left. LWJGL 2 always opens it in the middle, where dialogs of macOS lie.
#import <AppKit/AppKit.h>
__attribute__((visibility("default"))) void Java_com_atw_feeldrive_Drive_window(void* env, void* self, int x, int y) {
    dispatch_async(dispatch_get_main_queue(), ^{
        for (NSWindow* one in NSApp.windows) if (one.visible && one.frame.size.width > 300)
            [one setFrameTopLeftPoint:NSMakePoint(x, NSMaxY(NSScreen.screens[0].frame) - y)];
    });
}
