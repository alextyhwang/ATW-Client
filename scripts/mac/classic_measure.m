// For classic_measure.py: what the measurement of 1.8.9 asks macOS itself. clang -dynamiclib -framework AppKit -framework OpenGL
// The functions only take and return numbers, so jni.h is not needed.
#import <AppKit/AppKit.h>
#import <OpenGL/OpenGL.h>

#pragma clang diagnostic ignored "-Wdeprecated-declarations"

// OpenGL's work on a thread of its own, as Apple's guide describes it. 0 is yes.
__attribute__((visibility("default"))) int Java_com_atw_measure_Measure_engine(void* env, void* self, int on) {
    CGLContextObj context = CGLGetCurrentContext();
    if (!context) return -1;
    return on ? CGLEnable(context, kCGLCEMPEngine) : CGLDisable(context, kCGLCEMPEngine);
}

// macOS gives a window behind others fewer pictures.
__attribute__((visibility("default"))) void Java_com_atw_measure_Measure_front(void* env, void* self) {
    dispatch_async(dispatch_get_main_queue(), ^{ [NSApp activateIgnoringOtherApps:YES]; });
}

__attribute__((visibility("default"))) void Java_com_atw_measure_Measure_size(void* env, void* self, int width, int height) {
    dispatch_async(dispatch_get_main_queue(), ^{
        for (NSWindow* window in NSApp.windows)
            if (window.isVisible && window.contentView.frame.size.width >= 200)
                [window setContentSize:NSMakeSize(width, height)];
    });
}
