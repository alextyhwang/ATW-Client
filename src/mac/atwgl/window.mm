// The game's window. LWJGL keeps its own NSOpenGLContext, which nobody draws with any more; a Metal layer lies over its view.
#import <AppKit/AppKit.h>
#import <QuartzCore/CAMetalLayer.h>
#include "frame.h"
#include "window.h"
#include <atomic>
#include <dlfcn.h>
#include <jni.h>
#include <unistd.h>
#include <string>

/** Shows the picture and is no target for the mouse. */
@interface AtwView : NSView
@end
@implementation AtwView
- (NSView*)hitTest:(NSPoint)point { return nil; }
- (BOOL)wantsUpdateLayer { return YES; }
@end

namespace atw {
static CAMetalLayer* layer;
static std::atomic<int64_t> size{0};
static std::atomic<bool> sync{false};
static __weak NSView* under;

static void measure() { // on the main thread
    NSView* v=under; if (!v) return;
    double scale=v.window.backingScaleFactor ?: 1; CGSize s=[v convertRectToBacking:v.bounds].size; if (![v wantsBestResolutionOpenGLSurface]) { s=v.bounds.size; scale=1; }
    layer.contentsScale=scale; size=int64_t(s.width)<<32|int64_t(s.height);
}
bool openWindow() {
    if (layer) return true;
    NSView* v=NSOpenGLContext.currentContext.view; if (!v) return false;
    under=v; layer=[CAMetalLayer layer];
    layer.device=frame.dev; layer.pixelFormat=MTLPixelFormatBGRA8Unorm; layer.framebufferOnly=NO; layer.opaque=YES; layer.maximumDrawableCount=3; layer.displaySyncEnabled=NO; layer.allowsNextDrawableTimeout=YES;
    // OpenGL counts its rows from below. The window server turns the picture round for nothing.
    layer.transform=CATransform3DMakeScale(1,-1,1);
    void (^make)(void)=^{
        auto top=[[AtwView alloc] initWithFrame:v.bounds]; top.autoresizingMask=NSViewWidthSizable|NSViewHeightSizable; top.wantsLayer=YES;
        layer.frame=top.bounds; layer.autoresizingMask=kCALayerWidthSizable|kCALayerHeightSizable; [top.layer addSublayer:layer]; [v addSubview:top];
        v.postsFrameChangedNotifications=YES;
        [NSNotificationCenter.defaultCenter addObserverForName:NSViewFrameDidChangeNotification object:v queue:nil usingBlock:^(NSNotification*) { measure(); }];
        [NSNotificationCenter.defaultCenter addObserverForName:NSWindowDidChangeBackingPropertiesNotification object:nil queue:nil usingBlock:^(NSNotification*) { measure(); }];
        measure();
    };
    if (NSThread.isMainThread) make(); else dispatch_sync(dispatch_get_main_queue(),make);
    return true;
}
bool windowSize(int& w,int& h) { int64_t s=size; if (!s) return false; w=int(s>>32); h=int(s&0xffffffff); return true; }
// The game never waits for the display. Each frame is drawn into a picture of ours. A thread of its own asks the layer for a place, takes the newest finished picture,
// and shows it. Frames in between are drawn and never seen, as with Apple's OpenGL.
struct Picture { id<MTLTexture> t; enum { Free, Drawn, Ready, Shown } state=Free; uint64_t number=0; };
static Picture pictures[5]; static uint64_t counted; static NSCondition* changed; static Picture* shownLast;
static void show() {
    id<MTLCommandQueue> queue=[layer.device newCommandQueue];
    for (;;) @autoreleasepool {
        id<CAMetalDrawable> next=[layer nextDrawable]; if (!next) { usleep(2000); continue; }
        [changed lock]; Picture* best=nullptr;
        for (;;) { for (auto& p:pictures) if (p.state==Picture::Ready && (!best||p.number>best->number)) best=&p; if (best) break; [changed wait]; }
        for (auto& p:pictures) if (p.state==Picture::Ready && &p!=best) p.state=Picture::Free;
        best->state=Picture::Shown; id<MTLTexture> t=best->t; [changed broadcast]; [changed unlock];
        bool fits=next.texture.width==t.width && next.texture.height==t.height; if (!fits) layer.drawableSize=CGSizeMake(t.width,t.height);
        if (layer.displaySyncEnabled!=sync) layer.displaySyncEnabled=sync;
        id<MTLCommandBuffer> work=[queue commandBuffer];
        if (fits) { auto e=[work blitCommandEncoder]; [e copyFromTexture:t toTexture:next.texture]; [e endEncoding]; [work presentDrawable:next]; }
        [work addCompletedHandler:^(id<MTLCommandBuffer>) { [changed lock]; best->state=Picture::Free; [changed broadcast]; [changed unlock]; }];
        [work commit];
    }
}
void* picture(int w,int h,id<MTLTexture>* into) {
    if (!layer) return nullptr;
    if (!changed) { changed=[NSCondition new]; layer.drawableSize=CGSizeMake(w,h); auto t=[[NSThread alloc] initWithBlock:^{ show(); }]; t.name=@"ATW pictures"; t.qualityOfService=NSQualityOfServiceUserInteractive; [t start]; }
    [changed lock]; Picture* p=nullptr;
    while (!p) { for (auto& q:pictures) if (q.state==Picture::Free) { p=&q; break; } if (!p) for (auto& q:pictures) if (q.state==Picture::Ready && (!p||q.number<p->number)) p=&q; if (!p) [changed wait]; }
    p->state=Picture::Drawn; p->number=++counted; [changed unlock];
    if (!p->t || int(p->t.width)!=w || int(p->t.height)!=h) { auto d=[MTLTextureDescriptor texture2DDescriptorWithPixelFormat:MTLPixelFormatBGRA8Unorm width:w height:h mipmapped:NO]; d.storageMode=MTLStorageModePrivate; d.usage=MTLTextureUsageShaderRead|MTLTextureUsageRenderTarget; p->t=[layer.device newTextureWithDescriptor:d]; }
    *into=p->t; return p;
}
void finished(void* which) { auto* p=(Picture*)which; [changed lock]; p->state=Picture::Ready; [changed broadcast]; [changed unlock]; }
/** With vsync the game goes on when its picture has got its place, or a newer one. */
void waitShown(void* which) { if (!sync||!which) return; auto* p=(Picture*)which; auto n=p->number; [changed lock]; auto until=[NSDate dateWithTimeIntervalSinceNow:.1]; while (p->number==n && (p->state==Picture::Ready||p->state==Picture::Drawn)) if (![changed waitUntilDate:until]) break; [changed unlock]; }
void windowSync(bool on) { sync=on; }
} // namespace atw

// Gl.java
extern "C" __attribute__((visibility("default"))) jlong Java_com_atw_metal_Gl_address(JNIEnv* env,jclass,jstring name) {
    static void* self=[] { Dl_info i; dladdr((void*)&Java_com_atw_metal_Gl_address,&i); return dlopen(i.dli_fname,RTLD_NOW|RTLD_LOCAL); }();
    const char* n=env->GetStringUTFChars(name,nullptr); void* p=strncmp(n,"gl",2)?nullptr:dlsym(self,n);
    // The names with a suffix that Apple has and LWJGL asks for are the same functions.
    if (!p) { std::string s=n; for (auto end:{"ARB","EXT"}) if (s.size()>3 && s.ends_with(end)) { p=dlsym(self,s.substr(0,s.size()-3).c_str()); break; } }
    env->ReleaseStringUTFChars(name,n); return (jlong)p;
}
extern "C" void atwFrame(void);
extern "C" __attribute__((visibility("default"))) void Java_com_atw_metal_Gl_frame(JNIEnv*,jclass) { @autoreleasepool { atwFrame(); } }
extern "C" __attribute__((visibility("default"))) void Java_com_atw_metal_Gl_sync(JNIEnv*,jclass,jboolean on) { atw::windowSync(on); }
