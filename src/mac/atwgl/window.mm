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
/** LWJGL makes a new view when the game goes to full screen and back. The layer goes along. */
bool openWindow() {
    NSView* v=NSOpenGLContext.currentContext.view; if (!v) return layer!=nil; if (layer && v==under) return true;
    bool first=!layer; static NSView* top; static std::vector<id> watched; under=v;
    if (first) { layer=[CAMetalLayer layer];
        layer.device=frame.dev; layer.pixelFormat=MTLPixelFormatBGRA8Unorm; layer.framebufferOnly=YES; layer.opaque=YES; layer.maximumDrawableCount=3; layer.displaySyncEnabled=NO; layer.allowsNextDrawableTimeout=YES; }
    void (^make)(void)=^{
        auto all=NSNotificationCenter.defaultCenter;
        if (first) { top=[[AtwView alloc] initWithFrame:v.bounds]; top.autoresizingMask=NSViewWidthSizable|NSViewHeightSizable; top.wantsLayer=YES;
            layer.autoresizingMask=kCALayerWidthSizable|kCALayerHeightSizable; [top.layer addSublayer:layer];
            [all addObserverForName:NSWindowDidChangeBackingPropertiesNotification object:nil queue:nil usingBlock:^(NSNotification*) { measure(); }]; }
        else { [top removeFromSuperview]; top.frame=v.bounds; tell("the window has a new view, and our layer went along"); }
        layer.frame=top.bounds; [v addSubview:top];
        for (id w:watched) [all removeObserver:w]; watched.clear(); v.postsFrameChangedNotifications=YES;
        watched.push_back([all addObserverForName:NSViewFrameDidChangeNotification object:v queue:nil usingBlock:^(NSNotification*) { measure(); }]);
        measure();
    };
    if (first) watchOver();
    Waits w("the window"); if (NSThread.isMainThread) make(); else dispatch_sync(dispatch_get_main_queue(),make);
    return true;
}
bool windowSize(int& w,int& h) { int64_t s=size; if (!s) return false; w=int(s>>32); h=int(s&0xffffffff); return true; }
// The game never waits for the display. Each frame is drawn into a picture of ours. A thread of its own asks the layer for a place, takes the newest finished picture,
// and shows it. Frames in between are drawn and never seen, as with Apple's OpenGL.
struct Picture { id<MTLTexture> t; enum { Free, Drawn, Ready, Shown } state=Free; uint64_t number=0; };
static Picture pictures[5]; static uint64_t counted; static NSCondition* changed; static Picture* shownLast;
static std::atomic<uint64_t> seen{0};
static void show() {
    id<MTLCommandQueue> queue=[layer.device newCommandQueue]; NSError* wrong=nil;
    // OpenGL counts its rows from below, the screen from above.
    auto code=[layer.device newLibraryWithSource:@"#include <metal_stdlib>\nusing namespace metal;\nvertex float4 whole(uint i [[vertex_id]]) { return float4(i==2?3.0f:-1.0f,i==1?3.0f:-1.0f,0,1); }\n"
        "fragment float4 turned(float4 p [[position]],texture2d<float,access::read> t [[texture(0)]]) { return float4(t.read(uint2(uint(p.x),t.get_height()-1-uint(p.y))).rgb,1); }" options:nil error:&wrong];
    auto d=[MTLRenderPipelineDescriptor new]; d.vertexFunction=[code newFunctionWithName:@"whole"]; d.fragmentFunction=[code newFunctionWithName:@"turned"]; d.colorAttachments[0].pixelFormat=layer.pixelFormat;
    id<MTLRenderPipelineState> turned=[layer.device newRenderPipelineStateWithDescriptor:d error:&wrong]; if (!turned) fail("picture",wrong);
    for (;;) @autoreleasepool {
        id<CAMetalDrawable> next=[layer nextDrawable]; if (!next) { usleep(2000); continue; }
        [changed lock]; Picture* best=nullptr;
        for (;;) { for (auto& p:pictures) if (p.state==Picture::Ready && (!best||p.number>best->number)) best=&p; if (best) break; [changed wait]; }
        for (auto& p:pictures) if (p.state==Picture::Ready && &p!=best) p.state=Picture::Free;
        best->state=Picture::Shown; id<MTLTexture> t=best->t; [changed broadcast]; [changed unlock];
        bool fits=next.texture.width==t.width && next.texture.height==t.height; if (!fits) layer.drawableSize=CGSizeMake(t.width,t.height);
        if (layer.displaySyncEnabled!=sync) layer.displaySyncEnabled=sync;
        id<MTLCommandBuffer> work=[queue commandBuffer];
        if (fits) {
            auto pass=[MTLRenderPassDescriptor renderPassDescriptor]; pass.colorAttachments[0].texture=next.texture; pass.colorAttachments[0].loadAction=MTLLoadActionDontCare; pass.colorAttachments[0].storeAction=MTLStoreActionStore;
            auto e=[work renderCommandEncoderWithDescriptor:pass]; [e setRenderPipelineState:turned]; [e setFragmentTexture:t atIndex:0]; [e drawPrimitives:MTLPrimitiveTypeTriangle vertexStart:0 vertexCount:3]; [e endEncoding];
            uint64_t made=best->number; [next addPresentedHandler:^(id<MTLDrawable> on) { if (on.presentedTime>0 && ++seen==1000) tell("the screen showed 1000 pictures of "+std::to_string(made)+" drawn"); }];
            [work presentDrawable:next]; }
        [work addCompletedHandler:^(id<MTLCommandBuffer>) { [changed lock]; best->state=Picture::Free; [changed broadcast]; [changed unlock]; }];
        [work commit];
    }
}
void* picture(int w,int h,id<MTLTexture>* into) {
    if (!layer) return nullptr;
    if (!changed) { changed=[NSCondition new]; layer.drawableSize=CGSizeMake(w,h); auto t=[[NSThread alloc] initWithBlock:^{ show(); }]; t.name=@"ATW pictures"; t.qualityOfService=NSQualityOfServiceUserInteractive; [t start]; }
    Waits w0("a picture of the window"); [changed lock]; Picture* p=nullptr;
    while (!p) { for (auto& q:pictures) if (q.state==Picture::Free) { p=&q; break; } if (!p) for (auto& q:pictures) if (q.state==Picture::Ready && (!p||q.number<p->number)) p=&q; if (!p) [changed wait]; }
    p->state=Picture::Drawn; p->number=++counted; [changed unlock];
    if (!p->t || int(p->t.width)!=w || int(p->t.height)!=h) { auto d=[MTLTextureDescriptor texture2DDescriptorWithPixelFormat:MTLPixelFormatBGRA8Unorm width:w height:h mipmapped:NO]; d.storageMode=MTLStorageModePrivate; d.usage=MTLTextureUsageShaderRead|MTLTextureUsageRenderTarget; p->t=[layer.device newTextureWithDescriptor:d]; }
    *into=p->t; return p;
}
void finished(void* which) { auto* p=(Picture*)which; [changed lock]; p->state=Picture::Ready; [changed broadcast]; [changed unlock]; }
/** With vsync the game goes on when its picture has got its place, or a newer one. */
void waitShown(void* which) { if (!sync||!which) return; Waits w0("the screen"); auto* p=(Picture*)which; auto n=p->number; [changed lock]; auto until=[NSDate dateWithTimeIntervalSinceNow:.1]; while (p->number==n && (p->state==Picture::Ready||p->state==Picture::Drawn)) if (![changed waitUntilDate:until]) break; [changed unlock]; }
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
int atwMake(const std::string& text,const std::string& vertex,const std::string& pixel,const int* state); bool atwHand(const char* list,size_t listed,const char* records,size_t recorded);
extern "C" __attribute__((visibility("default"))) jint Java_com_atw_metal_Gl_make(JNIEnv* env,jclass,jobjectArray words,jintArray state) {
    std::string w[3]; for (int i=0;i<3;++i) { auto s=(jstring)env->GetObjectArrayElement(words,i); const char* c=env->GetStringUTFChars(s,nullptr); w[i]=c; env->ReleaseStringUTFChars(s,c); } jint o[16]; env->GetIntArrayRegion(state,0,16,o); return atwMake(w[0],w[1],w[2],o);
}
extern "C" __attribute__((visibility("default"))) jint Java_com_atw_metal_Gl_hand(JNIEnv* env,jclass,jobject list,jobject records) {
    auto* l=(const char*)env->GetDirectBufferAddress(list); auto* r=(const char*)env->GetDirectBufferAddress(records); return l&&r&&atwHand(l,env->GetDirectBufferCapacity(list),r,env->GetDirectBufferCapacity(records));
}
extern "C" void atwFrame(void);
extern "C" __attribute__((visibility("default"))) void Java_com_atw_metal_Gl_frame(JNIEnv*,jclass) { @autoreleasepool { atwFrame(); } }
extern "C" __attribute__((visibility("default"))) void Java_com_atw_metal_Gl_sync(JNIEnv*,jclass,jboolean on) { atw::windowSync(on); }
