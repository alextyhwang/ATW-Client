//
// The film on the Mac. Every Mac this launcher runs on decodes H.265 in its media engine, which VideoToolbox drives, and Metal reads the
// pictures where they were decoded. The film's files leave out what the stream says about itself, because Windows takes it from the table of
// each picture; VideoToolbox wants it the usual way, so it is written down again here.
//

#include "filmplayer.h"

#include <QCryptographicHash>
#include <QFile>
#include <QGuiApplication>

#include <algorithm>
#include <cmath>
#include <cstring>
#include <map>

#import <AppKit/AppKit.h>
#import <CoreVideo/CoreVideo.h>
#import <Metal/Metal.h>
#import <QuartzCore/QuartzCore.h>
#import <VideoToolbox/VideoToolbox.h>
#include <pthread.h>
#include <sys/sysctl.h>

// Over the launcher's picture, and never in the way of a click.
@interface AtwFilmView : NSView
@end
@implementation AtwFilmView
- (CALayer*)makeBackingLayer { return [CAMetalLayer layer]; }
- (NSView*)hitTest:(NSPoint)point { return nil; }
- (BOOL)isFlipped { return YES; }
@end

namespace {
// The parameter sets of an H.265 stream (ITU-T H.265, 7.3.2), bit by bit.
class Bits {
public:
    Bits(int kind) { u(kind << 1, 8); u(1, 8); }
    Bits& u(quint32 value, int bits) {
        for (int i = bits - 1; i >= 0; --i) {
            part = quint8(part << 1 | (value >> i & 1));
            if (++filled == 8) {
                // Two zero bytes and a small one would look like the start of a picture.
                if (zeros == 2 && part <= 3) {
                    bytes.push_back(3);
                    zeros = 0;
                }
                zeros = part ? 0 : zeros + 1;
                bytes.push_back(part);
                part = 0;
                filled = 0;
            }
        }
        return *this;
    }
    Bits& ue(quint32 value) {
        int size = 0;
        while ((value + 1) >> (size + 1))
            ++size;
        return u(0, size).u(value + 1, size + 1);
    }
    Bits& se(int value) { return ue(value > 0 ? quint32(2 * value - 1) : quint32(-2 * value)); }
    const std::vector<quint8>& end() {
        u(1, 1);
        while (filled)
            u(0, 1);
        return bytes;
    }
private:
    std::vector<quint8> bytes;
    quint8 part = 0;
    int filled = 0, zeros = 0;
};

void profile(Bits& b) {
    b.u(1, 8).u(0x60000000, 32);        // Main
    b.u(0b1011, 4).u(0, 32).u(0, 12);   // whole pictures, not interlaced
    b.u(153, 8);                        // level 5.1
}

// What every picture of a part of a film says about it: only this may be another one in the next part, which begins with a picture of its own.
QByteArray kind(const HevcPicture& p) {
    HevcPicture same = p;
    same.place = same.lean = 0;
    same.setBits = 0;
    same.more &= 0xffffu;       // not whether a picture begins a group
    same.number = 0;
    memset(same.rest, 0, sizeof same.rest);
    return QByteArray(reinterpret_cast<const char*>(&same), sizeof same);
}

// The same as an H.265 stream says it. pack.py lets nothing else through: no tiles, scaling lists, PCM or long term references, and no lists of references that
// belong to the stream.
CMVideoFormatDescriptionRef describe(const Reel& reel, const HevcPicture& p) {
    if (p.sets || p.longSets)
        return nullptr;
    const auto tool = [&p](int bit) { return p.tools >> bit & 1; };
    const auto more = [&p](int bit) { return p.more >> bit & 1; };
    const quint32 reorder = 2;

    Bits v(32);
    v.u(0, 4).u(3, 2).u(0, 6).u(0, 3).u(1, 1).u(0xffff, 16);
    profile(v);
    v.u(1, 1).ue(p.buffering).ue(reorder).ue(0).u(0, 6).ue(0).u(0, 1).u(0, 1);

    Bits s(33);
    s.u(0, 4).u(0, 3).u(1, 1);
    profile(s);
    s.ue(0).ue(1).ue(reel.head.width).ue(reel.head.height).u(0, 1).ue(0).ue(0).ue(p.format >> 9 & 15);
    s.u(1, 1).ue(p.buffering).ue(reorder).ue(0);
    s.ue(p.minBlock).ue(p.moreBlock).ue(p.minTransform).ue(p.moreTransform).ue(p.depthInter).ue(p.depthIntra);
    s.u(0, 1).u(tool(1), 1).u(tool(2), 1).u(0, 1).ue(0).u(0, 1).u(tool(18), 1).u(tool(19), 1);
    s.u(1, 1).u(0, 2).u(1, 1).u(5, 3).u(0, 1).u(1, 1).u(1, 8).u(1, 8).u(1, 8).u(0, 8);      // BT.709, and nothing more to say
    s.u(0, 1);

    Bits c(34);
    c.ue(0).ue(0).u(tool(20), 1).u(tool(21), 1).u(p.tools >> 22 & 7, 3).u(tool(25), 1).u(tool(26), 1).ue(p.active0).ue(p.active1).se(p.quality);
    c.u(more(0), 1).u(more(1), 1).u(more(2), 1);
    if (more(2))
        c.ue(p.qualityDepth);
    c.se(p.blueQuality).se(p.redQuality).u(more(3), 1).u(more(4), 1).u(more(5), 1).u(more(6), 1).u(0, 1).u(more(8), 1).u(more(11), 1);
    const bool deblocking = more(12) || more(13) || p.beta || p.tc;
    c.u(deblocking, 1);
    if (deblocking) {
        c.u(more(12), 1).u(more(13), 1);
        if (!more(13))
            c.se(p.beta).se(p.tc);
    }
    c.u(0, 1).u(more(14), 1).ue(p.parallelMerge).u(more(15), 1).u(0, 1);

    const auto &a = v.end(), &b = s.end(), &d = c.end();
    const quint8* const sets[] = {a.data(), b.data(), d.data()};
    const size_t sizes[] = {a.size(), b.size(), d.size()};
    CMVideoFormatDescriptionRef made = nullptr;
    CMVideoFormatDescriptionCreateFromHEVCParameterSets(kCFAllocatorDefault, 3, sets, sizes, 4, nullptr, &made);
    return made;
}

NSString* const kShader = @R"(
#include <metal_stdlib>
using namespace metal;
struct Place { float4 box, part; float solid, chroma; };
struct Point { float4 at [[position]]; float2 uv; };
vertex Point across(uint id [[vertex_id]], constant Place& p [[buffer(0)]]) {
    const float2 k(id & 1, id >> 1);
    return {float4(mix(p.box.xy, p.box.zw, k), 0, 1), mix(p.part.xy, p.part.zw, k)};
}
constexpr sampler smooth(filter::linear, address::clamp_to_edge);
fragment float4 image(Point p [[stage_in]], constant Place& how [[buffer(0)]], texture2d<float> from [[texture(0)]]) { return from.sample(smooth, p.uv) * how.solid; }
fragment float4 film(Point p [[stage_in]], constant Place& how [[buffer(0)]], texture2d<float> bright [[texture(0)]], texture2d<float> tint [[texture(1)]]) {
    const float y = (bright.sample(smooth, p.uv).r * 255 - 16) / 219;
    const float2 c = (tint.sample(smooth, p.uv + float2(how.chroma, 0)).rg * 255 - 128) / 224;
    const float3 rgb = saturate(float3(y + 1.5748 * c.y, y - .1873 * c.x - .4681 * c.y, y + 1.8556 * c.x));
    return float4(rgb, 1) * how.solid;
}
)";
struct Place { float box[4], part[4], solid, chroma, unused[2]; };
}

class FilmMac : public FilmPlayer {
    AtwFilmView* view = nil;
    CAMetalLayer* layer = nil;
    double rate = 60;               // of the monitor

    id<MTLDevice> device = nil;
    id<MTLCommandQueue> queue = nil;
    id<MTLRenderPipelineState> forFilm = nil, forImage = nil;
    CVMetalTextureCacheRef cache = nullptr;
    struct Layer { id<MTLTexture> texture = nil; QPoint at; } layers[Film::kLayers + 1];
    float part[4] = {0, 0, 1, 1};   // of the film's picture that the window shows
    std::map<QByteArray, CMVideoFormatDescriptionRef> about;        // of each kind of part in this file
    const Reel* aboutReel = nullptr;
    bool presented = false;

    struct Reader : Tape {
        VTDecompressionSessionRef session = nullptr;
        QByteArray kind;
    };

public:
    ~FilmMac() override {
        forget();
        if (cache)
            CFRelease(cache);
    }

    bool attach(quintptr parent, const QRect& place) override {
        if (QGuiApplication::platformName() != QLatin1String("cocoa"))
            return false;       // a test without a screen has no view
        NSView* const over = (__bridge NSView*)reinterpret_cast<void*>(parent);
        if (!over.window)
            return false;
        const double scale = over.window.backingScaleFactor;
        rate = over.window.screen.maximumFramesPerSecond;
        view = [[AtwFilmView alloc] initWithFrame:NSMakeRect(place.x() / scale, place.y() / scale, place.width() / scale, place.height() / scale)];
        view.wantsLayer = YES;
        view.hidden = YES;
        layer = (CAMetalLayer*)view.layer;
        layer.contentsScale = scale;
        layer.drawableSize = CGSizeMake(place.width(), place.height());
        layer.pixelFormat = MTLPixelFormatBGRA8Unorm;
        // The same colors as its window (LaunchShow::appear). macOS 27 gives a new layer sRGB whatever the window has, and all colors would change where the film ends.
        layer.colorspace = over.window.colorSpace.CGColorSpace;
        layer.maximumDrawableCount = 2;
        layer.opaque = NO;          // until there is a picture; the launcher's own is below
        [over addSubview:view];
        return true;
    }
    void appear() override { view.hidden = NO; }
    void vanish() override { view.hidden = YES; }
    void detach() override { [view removeFromSuperview]; view = nil; }

private:
    void forget() {
        for (const auto& each : about)
            if (each.second)
                CFRelease(each.second);
        about.clear();
    }
    void beginThread(bool) override { pthread_set_qos_class_self_np(QOS_CLASS_USER_INTERACTIVE, 0); }
    void endThread(bool) override {}

    bool start() override {
        @autoreleasepool {
            if (NSProcessInfo.processInfo.thermalState >= NSProcessInfoThermalStateSerious)
                return say("this Mac is too hot");
            int pressure = 0;
            size_t size = sizeof pressure;
            if (!sysctlbyname("kern.memorystatus_vm_pressure_level", &pressure, &size, nullptr, 0) && pressure >= 4)
                return say("too little memory is free");
            if (!VTIsHardwareDecodeSupported(kCMVideoCodecType_HEVC))
                return say("this Mac does not decode H.265");
            device = MTLCreateSystemDefaultDevice();
            queue = [device newCommandQueue];
            NSError* error = nil;
            id<MTLLibrary> code = [device newLibraryWithSource:kShader options:nil error:&error];
            if (!code)
                return say(error ? error.localizedDescription.UTF8String : "no Metal");
            for (const bool film : {false, true}) {
                MTLRenderPipelineDescriptor* d = [MTLRenderPipelineDescriptor new];
                d.vertexFunction = [code newFunctionWithName:@"across"];
                d.fragmentFunction = [code newFunctionWithName:film ? @"film" : @"image"];
                MTLRenderPipelineColorAttachmentDescriptor* to = d.colorAttachments[0];
                to.pixelFormat = MTLPixelFormatBGRA8Unorm;
                to.blendingEnabled = YES;
                to.sourceRGBBlendFactor = to.sourceAlphaBlendFactor = MTLBlendFactorOne;
                to.destinationRGBBlendFactor = to.destinationAlphaBlendFactor = MTLBlendFactorOneMinusSourceAlpha;
                (film ? forFilm : forImage) = [device newRenderPipelineStateWithDescriptor:d error:&error];
            }
            if (!forFilm || !forImage || CVMetalTextureCacheCreate(kCFAllocatorDefault, nullptr, device, nullptr, &cache) != kCVReturnSuccess)
                return say("shader");
            layer.device = device;
            return true;
        }
    }

    // ---- Decoding ----

    TapeRef blank() override {
        // Called by the film's thread alone, before any reader has this file.
        if (aboutReel != reel.get()) {
            forget();
            for (quint32 i = 0; i < reel->head.count; ++i)
                if (const HevcPicture& p = reel->entry(i)->about; p.begins())
                    if (const QByteArray one = kind(p); !about.count(one))
                        about[one] = describe(*reel, p);
            aboutReel = reel.get();
        }
        return std::make_shared<Reader>();
    }

    bool open(Tape& tape) override { return begin(static_cast<Reader&>(tape), reel->entry(tape.at)->about); }

    // A decoder for the part that begins with this picture.
    bool begin(Reader& to, const HevcPicture& first) {
        @autoreleasepool {
            to.kind = kind(first);
            const auto found = about.find(to.kind);
            if (found == about.end() || !found->second)
                return say("the film does not say what it is");
            if (to.session && VTDecompressionSessionCanAcceptFormatDescription(to.session, found->second))
                return true;
            shut(to);
            NSDictionary* how = @{(id)kVTVideoDecoderSpecification_RequireHardwareAcceleratedVideoDecoder: @YES};
            NSDictionary* pictures = @{(id)kCVPixelBufferPixelFormatTypeKey: @(kCVPixelFormatType_420YpCbCr8BiPlanarVideoRange), (id)kCVPixelBufferMetalCompatibilityKey: @YES,
                                       (id)kCVPixelBufferIOSurfacePropertiesKey: @{}};
            const OSStatus r = VTDecompressionSessionCreate(kCFAllocatorDefault, found->second, (__bridge CFDictionaryRef)how, (__bridge CFDictionaryRef)pictures, nullptr, &to.session);
            if (r)
                return say("no H.265 decoder", r);
            VTSessionSetProperty(to.session, kVTDecompressionPropertyKey_RealTime, kCFBooleanTrue);
            return true;
        }
    }

    void shut(Tape& tape) override {
        auto& from = static_cast<Reader&>(tape);
        if (!from.session)
            return;
        VTDecompressionSessionInvalidate(from.session);
        CFRelease(from.session);
        from.session = nullptr;
    }

    bool decode(Tape& tape, const ReelEntry& entry) override {
        @autoreleasepool {
            auto& from = static_cast<Reader&>(tape);
            if (entry.about.begins() && kind(entry.about) != from.kind && !begin(from, entry.about))
                return false;
            {
                std::lock_guard<std::mutex> hold(from.lock);
                from.spare.clear();     // the decoder has a pool of its own and takes them back
            }
            // The size of the picture instead of the three bytes it starts with.
            const quint32 bytes = entry.size - 3, size = bytes + 4, big = CFSwapInt32HostToBig(bytes);
            CMBlockBufferRef block = nullptr;
            CMSampleBufferRef sample = nullptr;
            const size_t whole = size;
            OSStatus r = CMBlockBufferCreateWithMemoryBlock(kCFAllocatorDefault, nullptr, size, kCFAllocatorDefault, nullptr, 0, size, kCMBlockBufferAssureMemoryNowFlag, &block);
            if (!r)
                r = CMBlockBufferReplaceDataBytes(&big, block, 0, 4);
            if (!r)
                r = CMBlockBufferReplaceDataBytes(reel->data + entry.at + 3, block, 4, bytes);
            if (!r)
                r = CMSampleBufferCreateReady(kCFAllocatorDefault, block, about.at(from.kind), 1, 0, nullptr, 1, &whole, &sample);
            if (!r) {
                __block CVImageBufferRef seen = nullptr;
                __block OSStatus done = noErr;
                r = VTDecompressionSessionDecodeFrameWithOutputHandler(from.session, sample, 0, nullptr, ^(OSStatus status, VTDecodeInfoFlags, CVImageBufferRef image, CMTime, CMTime) {
                    done = status;
                    seen = image ? CVBufferRetain(image) : nullptr;
                });
                if (!r)
                    r = done;
                if (!r && seen && entry.number >= from.show)
                    from.early[entry.number] = Image(CVBufferRetain(seen), [](void* it) { CVBufferRelease(static_cast<CVBufferRef>(it)); });
                if (!r && !seen)
                    r = kVTVideoDecoderMalfunctionErr;
                if (seen)
                    CVBufferRelease(seen);
            }
            if (sample)
                CFRelease(sample);
            if (block)
                CFRelease(block);
            return !r || say("decoding stopped", r);
        }
    }

    static CVPixelBufferRef buffer(const Picture& p) { return static_cast<CVPixelBufferRef>(p.image.get()); }

    QByteArray print(const Picture& p) override {
        if (CVPixelBufferLockBaseAddress(buffer(p), kCVPixelBufferLock_ReadOnly)) {
            say("its pictures cannot be checked");
            return {};
        }
        QCryptographicHash print(QCryptographicHash::Md5);
        const char* const rows = static_cast<const char*>(CVPixelBufferGetBaseAddressOfPlane(buffer(p), 0));
        for (int y = 0; y < filmHeight; y += 8)
            print.addData(QByteArray::fromRawData(rows + size_t(y) * CVPixelBufferGetBytesPerRowOfPlane(buffer(p), 0), filmWidth));
        CVPixelBufferUnlockBaseAddress(buffer(p), kCVPixelBufferLock_ReadOnly);
        return print.result();
    }

    // ---- Drawing ----

    bool prepare() override {
        // Fill the window as the menu's picture does: cut off what is too much.
        const double scale = std::max(width / double(filmWidth), height / double(filmHeight));
        const float w = float(width / scale / filmWidth), h = float(height / scale / filmHeight);
        part[0] = (1 - w) / 2;
        part[1] = (1 - h) / 2;
        part[2] = 1 - part[0];
        part[3] = 1 - part[1];
        return true;
    }

    // About 60 pictures a second, also where the monitor shows 120: every other one would only make the Mac warm.
    void meetMonitor() override {
        rate = rate > 24 ? rate : 60;
        period = std::min(4., std::max(1., std::floor(rate / 55))) / rate;
    }

    void fill(int which, const QImage& image, const QPoint& at) override {
        const QImage p = image.convertToFormat(QImage::Format_ARGB32_Premultiplied);
        if (p.isNull())
            return;
        MTLTextureDescriptor* d = [MTLTextureDescriptor texture2DDescriptorWithPixelFormat:MTLPixelFormatBGRA8Unorm width:NSUInteger(p.width()) height:NSUInteger(p.height()) mipmapped:NO];
        // A new one each time: the last may still be read by the card.
        layers[which].texture = [device newTextureWithDescriptor:d];
        [layers[which].texture replaceRegion:MTLRegionMake2D(0, 0, NSUInteger(p.width()), NSUInteger(p.height())) mipmapLevel:0 withBytes:p.constBits() bytesPerRow:NSUInteger(p.bytesPerLine())];
        layers[which].at = at;
    }

    void lay(id<MTLRenderCommandEncoder> to, id<MTLTexture> image, const QPoint& at, const QSize& size, float solid) const {
        if (!image || solid <= 0)
            return;
        const float x = float(at.x()) / float(width) * 2 - 1, y = 1 - float(at.y()) / float(height) * 2;
        const Place place{{x, y, x + float(size.width()) / float(width) * 2, y - float(size.height()) / float(height) * 2}, {0, 0, 1, 1}, solid, 0, {}};
        [to setRenderPipelineState:forImage];
        [to setVertexBytes:&place length:sizeof place atIndex:0];
        [to setFragmentBytes:&place length:sizeof place atIndex:0];
        [to setFragmentTexture:image atIndex:0];
        [to drawPrimitives:MTLPrimitiveTypeTriangleStrip vertexStart:0 vertexCount:4];
    }

    // held keeps what the card reads until it is done.
    bool lay(id<MTLRenderCommandEncoder> to, const Picture& p, float solid, NSMutableArray* held) {
        if (solid <= 0)
            return true;
        const Place place{{-1, 1, 1, -1}, {part[0], part[1], part[2], part[3]}, solid, .5f / float(filmWidth), {}};
        [to setRenderPipelineState:forFilm];
        [to setVertexBytes:&place length:sizeof place atIndex:0];
        [to setFragmentBytes:&place length:sizeof place atIndex:0];
        [held addObject:(__bridge id)buffer(p)];
        for (const size_t plane : {0, 1}) {
            CVMetalTextureRef texture = nullptr;
            const CVReturn r = CVMetalTextureCacheCreateTextureFromImage(kCFAllocatorDefault, cache, buffer(p), nullptr, plane ? MTLPixelFormatRG8Unorm : MTLPixelFormatR8Unorm,
                                                                         CVPixelBufferGetWidthOfPlane(buffer(p), plane), CVPixelBufferGetHeightOfPlane(buffer(p), plane), plane, &texture);
            if (r != kCVReturnSuccess)
                return say("its pictures cannot be drawn", r);
            [held addObject:CFBridgingRelease(texture)];
            [to setFragmentTexture:CVMetalTextureGetTexture(texture) atIndex:plane];
        }
        [to drawPrimitives:MTLPrimitiveTypeTriangleStrip vertexStart:0 vertexCount:4];
        return true;
    }

    bool paint(id<MTLCommandBuffer> work, id<MTLTexture> target, const std::vector<Scene>& scenes, float toLast, bool withLayers, NSMutableArray* held) {
        MTLRenderPassDescriptor* pass = [MTLRenderPassDescriptor renderPassDescriptor];
        pass.colorAttachments[0].texture = target;
        pass.colorAttachments[0].loadAction = MTLLoadActionClear;
        pass.colorAttachments[0].clearColor = MTLClearColorMake(0, 0, 0, 1);
        pass.colorAttachments[0].storeAction = MTLStoreActionStore;
        id<MTLRenderCommandEncoder> to = [work renderCommandEncoderWithDescriptor:pass];
        bool good = true;
        for (const Scene& scene : scenes) {
            // Over another scene both parts have to add up to solid: the lower one is drawn stronger for what the upper one takes away.
            const float upper = scene.between > .004f ? scene.between * scene.solid : 0;
            good = good && lay(to, scene.first, scene.solid >= 1 ? 1 : (scene.solid - upper) / (1 - upper), held) && lay(to, scene.second, upper, held);
        }
        lay(to, layers[kFinal].texture, QPoint(), QSize(width, height), toLast);
        for (int i = 0; withLayers && i < Film::kLayers; ++i)
            if (layers[i].texture)
                lay(to, layers[i].texture, layers[i].at, QSize(int(layers[i].texture.width), int(layers[i].texture.height)), 1);
        [to endEncoding];
        return good;
    }

    // The picture as it is drawn, for whoever wants to have it.
    QImage look(const std::vector<Scene>& scenes, float toLast, bool withLayers) {
        MTLTextureDescriptor* d = [MTLTextureDescriptor texture2DDescriptorWithPixelFormat:MTLPixelFormatBGRA8Unorm width:NSUInteger(width) height:NSUInteger(height) mipmapped:NO];
        d.usage = MTLTextureUsageRenderTarget;
        d.storageMode = MTLStorageModeShared;
        id<MTLTexture> picture = [device newTextureWithDescriptor:d];
        id<MTLCommandBuffer> work = [queue commandBuffer];
        NSMutableArray* held = [NSMutableArray array];
        if (!picture || !paint(work, picture, scenes, toLast, withLayers, held))
            return {};
        [work commit];
        [work waitUntilCompleted];
        QImage image(width, height, QImage::Format_RGB32);
        [picture getBytes:image.bits() bytesPerRow:NSUInteger(image.bytesPerLine()) fromRegion:MTLRegionMake2D(0, 0, NSUInteger(width), NSUInteger(height)) mipmapLevel:0];
        return image;
    }

#ifdef ATW_TESTING
    // ATW_FILM_OUT names a folder: a picture of every second, and when the monitor showed which.
    int drawn = 0;
    void watch(const std::vector<Scene>& scenes, float toLast, id<CAMetalDrawable> drawable) {
        if (out.isEmpty())
            return;
        const int number = drawn++;
        const double place = scenes[0].first.at + scenes[0].between * (scenes[0].second.at - scenes[0].first.at), asked = CACurrentMediaTime();
        [drawable addPresentedHandler:^(id<MTLDrawable> shown) {
            static std::mutex one;
            std::lock_guard<std::mutex> hold(one);
            QFile file(out + QStringLiteral("/shown.txt"));
            if (file.open(QIODevice::Append))
                file.write(QStringLiteral("%1 %2 %3 %4\n").arg(number).arg(place, 0, 'f', 4).arg(asked, 0, 'f', 5).arg(shown.presentedTime, 0, 'f', 5).toUtf8());
        }];
        if (wantsFilm())
            filmIt(look(scenes, toLast, true), scenes);
        else if (!every_ && number % 60 == 0)
            look(scenes, toLast, true).scaledToWidth(1000, Qt::SmoothTransformation).save(out + QStringLiteral("/%1.jpg").arg(number, 4, 10, QLatin1Char('0')));
    }
#endif

    bool draw(const std::vector<Scene>& scenes, float toLast, bool there) override {
        @autoreleasepool {
            if (there)
                keep(look(scenes, toLast, false));
            // Nobody takes the pictures of a hidden layer away, and the next one would wait for that.
            if (!visible)
                return true;
            id<CAMetalDrawable> drawable = [layer nextDrawable];
            if (!drawable)
                return true;        // the player is somewhere else, so the window is not on the screen
            id<MTLCommandBuffer> work = [queue commandBuffer];
            NSMutableArray* held = [NSMutableArray array];
            const bool good = paint(work, drawable.texture, scenes, toLast, true, held);
            [work addCompletedHandler:^(id<MTLCommandBuffer>) { (void)held.count; }];
#ifdef ATW_TESTING
            watch(scenes, toLast, drawable);
#endif
            [work presentDrawable:drawable afterMinimumDuration:period * .9];
            [work commit];
            if (!presented) {
                presented = true;
                CAMetalLayer* const shown = layer;
                dispatch_after(dispatch_time(DISPATCH_TIME_NOW, 100 * NSEC_PER_MSEC), dispatch_get_main_queue(), ^{ shown.opaque = YES; });
            }
            return good;
        }
    }
};

std::unique_ptr<FilmPlayer> FilmPlayer::make() { return std::make_unique<FilmMac>(); }
