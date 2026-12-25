#pragma once
#import <QuartzCore/CAMetalLayer.h>
namespace atw {
/** False when there is no window, as in tests. */
bool openWindow();
bool windowSize(int& w,int& h);
/** A picture for the window's next frame, null in tests; say when the chip has finished it. */
void* picture(int w,int h,id<MTLTexture>* into);
void finished(void* which);
void waitShown(void* which);
void windowSync(bool on);
}
