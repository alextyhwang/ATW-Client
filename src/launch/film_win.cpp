//
// The film on Windows: Media Foundation decodes on the graphics card, its video processor scales, and one small shader blends
// neighbouring pictures and lays title and bar on top. The flight has any speed and the monitor any rate, so nearly every picture on
// screen lies between two of the film; showing the nearest one instead would stutter. Every system library is loaded when needed: "N" editions of Windows have no Media
// Foundation, and the launcher must start there too.
//

#include "film.h"

#include <QRect>

#include <atomic>
#include <chrono>
#include <cmath>
#include <condition_variable>
#include <deque>
#include <mutex>
#include <thread>
#include <vector>

#define COBJMACROS_OFF
#include <initguid.h>
#include <windows.h>
#include <mmsystem.h>
#include <d3d10.h>
#include <d3d11.h>
#include <d3dcompiler.h>
#include <dxgi1_2.h>
#include <mfapi.h>
#include <mfidl.h>
#include <mferror.h>
#include <mfreadwrite.h>

namespace {
// Missing in this compiler's headers.
const GUID kHardware = {0xa634a91c, 0x822b, 0x41b9, {0xa4, 0x94, 0x4d, 0xe4, 0x64, 0x36, 0x12, 0xb0}};    // MF_READWRITE_ENABLE_HARDWARE_TRANSFORMS
const GUID kNoGuid = {};

template <class T> class Ref {      // a COM pointer
public:
    Ref() = default;
    Ref(const Ref& other) : p(other.p) { if (p) p->AddRef(); }
    Ref(Ref&& other) noexcept : p(other.p) { other.p = nullptr; }
    Ref& operator=(Ref other) noexcept { std::swap(p, other.p); return *this; }
    ~Ref() { reset(); }
    void reset() { if (p) p->Release(); p = nullptr; }
    T** put() { reset(); return &p; }
    void** any() { return reinterpret_cast<void**>(put()); }
    T* get() const { return p; }
    T* operator->() const { return p; }
    explicit operator bool() const { return p; }
private:
    T* p = nullptr;
};

struct Library {
    HRESULT(WINAPI* device)(IDXGIAdapter*, D3D_DRIVER_TYPE, HMODULE, UINT, const D3D_FEATURE_LEVEL*, UINT, UINT, ID3D11Device**, D3D_FEATURE_LEVEL*, ID3D11DeviceContext**) = nullptr;
    HRESULT(WINAPI* compile)(LPCVOID, SIZE_T, LPCSTR, const D3D_SHADER_MACRO*, ID3DInclude*, LPCSTR, LPCSTR, UINT, UINT, ID3DBlob**, ID3DBlob**) = nullptr;
    HRESULT(WINAPI* startup)(ULONG, DWORD) = nullptr;
    HRESULT(WINAPI* shutdown)() = nullptr;
    HRESULT(WINAPI* manager)(UINT*, IMFDXGIDeviceManager**) = nullptr;
    HRESULT(WINAPI* attributes)(IMFAttributes**, UINT32) = nullptr;
    HRESULT(WINAPI* type)(IMFMediaType**) = nullptr;
    HRESULT(WINAPI* reader)(LPCWSTR, IMFAttributes*, IMFSourceReader**) = nullptr;

    bool load() {
        auto from = [](const wchar_t* name) { return LoadLibraryExW(name, nullptr, LOAD_LIBRARY_SEARCH_SYSTEM32); };
        auto get = [](HMODULE module, const char* name, auto& to) { to = module ? reinterpret_cast<std::remove_reference_t<decltype(to)>>(reinterpret_cast<void*>(GetProcAddress(module, name))) : nullptr; return to != nullptr; };
        const HMODULE d3d = from(L"d3d11.dll"), shaders = from(L"d3dcompiler_47.dll"), platform = from(L"mfplat.dll"), read = from(L"mfreadwrite.dll");
        return get(d3d, "D3D11CreateDevice", device) && get(shaders, "D3DCompile", compile) && get(platform, "MFStartup", startup) && get(platform, "MFShutdown", shutdown)
            && get(platform, "MFCreateDXGIDeviceManager", manager) && get(platform, "MFCreateAttributes", attributes) && get(platform, "MFCreateMediaType", type)
            && get(read, "MFCreateSourceReaderFromURL", reader);
    }
};

const char* const kShader = R"(
cbuffer Place : register(b0) { float4 box; float4 look; };
Texture2D image : register(t0);
SamplerState smooth : register(s0);
struct Point { float4 at : SV_Position; float2 uv : TEXCOORD; };
Point across(uint id : SV_VertexID) { Point p; p.uv = float2(id & 1, id >> 1); p.at = float4(lerp(box.xy, box.zw, p.uv), 0, 1); return p; }
float4 colors(Point p) : SV_Target { return image.Sample(smooth, p.uv) * look.x; }
)";

constexpr UINT kVideo = UINT(MF_SOURCE_READER_FIRST_VIDEO_STREAM);
constexpr size_t kAhead = 24;       // pictures waiting, 0.4 s: Java keeps the processor from the reader now and then
constexpr size_t kReady = 8;        // and as many where it may go on later

struct Picture { double at; Ref<ID3D11Texture2D> texture; };

double now() { return std::chrono::duration<double>(std::chrono::steady_clock::now().time_since_epoch()).count(); }
}

struct Film::Player {
    FilmPlan plan;
    QString file;
    QImage last;
    HWND window = nullptr;
    int width = 0, height = 0;

    std::thread thread;
    std::atomic<bool> stop{false}, isReady{false}, hasFailed{false}, visible{false}, hasArrived{false}, hurried{false};
    std::atomic<double> expected{-1};
    std::atomic<bool> sure{false};
    std::mutex lock;
    struct Over { QImage image; QPoint at; bool changed = false; } over[kLayers];
    QString said;

    Library api;
    Ref<ID3D11Device> device;
    Ref<ID3D11DeviceContext> context;
    Ref<ID3D11VideoDevice> videoDevice;
    Ref<ID3D11VideoContext> videoContext;
    Ref<ID3D11VideoProcessorEnumerator> kinds;
    Ref<ID3D11VideoProcessor> processor;
    Ref<IDXGISwapChain1> chain;
    Ref<IMFDXGIDeviceManager> manager;
    Ref<ID3D11VertexShader> vertex;
    Ref<ID3D11PixelShader> pixel;
    Ref<ID3D11SamplerState> sampler;
    Ref<ID3D11BlendState> blend;
    Ref<ID3D11Buffer> constants;
    struct Layer { Ref<ID3D11Texture2D> texture; Ref<ID3D11ShaderResourceView> view; QSize size; QPoint at; } overlays[kLayers], final;
    // The two pictures of the film around the present place, as colours in the window's size; and two more for the scene before, which
    // fades out over a change: the gaps are the same, but specks in the water or a flame are not.
    struct Frame { Layer layer; double at = -1; const void* tape = nullptr; } frames[4];

    // One place in the file that is being read, by a thread of its own: reading takes longer now and then, drawing must not.
    struct Tape {
        Ref<IMFSourceReader> reader;
        double from = 0;
        size_t ahead = kReady;
        std::vector<Ref<ID3D11Texture2D>> spare;
        std::mutex lock;
        std::condition_variable more, room;
        std::deque<Picture> pictures;
        bool ended = false, failed = false, stop = false;
    };
    using TapeRef = std::shared_ptr<Tape>;
    std::vector<std::thread> readers;
    TapeRef tape, next, old;
    double nextAt = -1;                 // where the second one stands
    double oldPlace = 0, oldLeft = 0;   // the scene before: its place in the film, and how much of it is still seen
    UINT filmWidth = 0, filmHeight = 0;
    int shown = 0, late = 0;
    int longestAt = 0;                  // after so many pictures
    double longest = 0, reading = 0, showing = 0;      // the longest between two pictures, for one of the film, and until the monitor took one

    static LRESULT CALLBACK messages(HWND window, UINT message, WPARAM w, LPARAM l) {
        // Keys and clicks belong to the launcher's window.
        return message == WM_NCHITTEST ? HTTRANSPARENT : message == WM_ERASEBKGND ? 1 : DefWindowProcW(window, message, w, l);
    }

    bool say(const char* what, HRESULT result = S_OK) {
        if (SUCCEEDED(result) && !what)
            return true;
        std::lock_guard<std::mutex> hold(lock);
        said = QStringLiteral("no film: %1 (%2)").arg(QLatin1String(what)).arg(quint32(result), 8, 16, QLatin1Char('0'));
        return false;
    }

    // ---- Setting up, in the film's thread ----

    bool start() {
        if (!api.load())
            return say("this Windows has no Media Foundation");
        const D3D_FEATURE_LEVEL levels[] = {D3D_FEATURE_LEVEL_11_0, D3D_FEATURE_LEVEL_10_1, D3D_FEATURE_LEVEL_10_0};
        HRESULT r = api.device(nullptr, D3D_DRIVER_TYPE_HARDWARE, nullptr, D3D11_CREATE_DEVICE_VIDEO_SUPPORT | D3D11_CREATE_DEVICE_BGRA_SUPPORT, levels, 3, D3D11_SDK_VERSION, device.put(), nullptr, context.put());
        if (FAILED(r))
            return say("no graphics driver with video", r);
        if (FAILED(device->QueryInterface(IID_ID3D11VideoDevice, videoDevice.any())) || FAILED(context->QueryInterface(IID_ID3D11VideoContext, videoContext.any())))
            return say("no video device");
        Ref<ID3D10Multithread> threads;     // Media Foundation decodes in threads of its own
        if (SUCCEEDED(device->QueryInterface(IID_ID3D10Multithread, threads.any())))
            threads->SetMultithreadProtected(TRUE);

        Ref<IDXGIDevice1> dxgi;
        Ref<IDXGIAdapter> adapter;
        Ref<IDXGIFactory2> factory;
        if (FAILED(device->QueryInterface(IID_IDXGIDevice1, dxgi.any())) || FAILED(dxgi->GetAdapter(adapter.put())) || FAILED(adapter->GetParent(IID_IDXGIFactory2, factory.any())))
            return say("no window for it");
        dxgi->SetMaximumFrameLatency(1);
        DXGI_SWAP_CHAIN_DESC1 d{};
        d.Width = UINT(width);
        d.Height = UINT(height);
        d.Format = DXGI_FORMAT_B8G8R8A8_UNORM;
        d.SampleDesc.Count = 1;
        d.BufferUsage = DXGI_USAGE_RENDER_TARGET_OUTPUT;
        d.BufferCount = 2;
        d.SwapEffect = DXGI_SWAP_EFFECT_FLIP_SEQUENTIAL;
        r = factory->CreateSwapChainForHwnd(device.get(), window, &d, nullptr, nullptr, chain.put());
        if (FAILED(r))
            return say("no swap chain", r);
        factory->MakeWindowAssociation(window, DXGI_MWA_NO_WINDOW_CHANGES | DXGI_MWA_NO_ALT_ENTER);

        Ref<ID3DBlob> code[2], errors;
        for (int i = 0; i < 2; ++i)
            if (FAILED(r = api.compile(kShader, strlen(kShader), nullptr, nullptr, nullptr, i ? "colors" : "across", i ? "ps_4_0" : "vs_4_0", 0, 0, code[i].put(), errors.put())))
                return say(errors ? static_cast<const char*>(errors->GetBufferPointer()) : "shader", r);
        device->CreateVertexShader(code[0]->GetBufferPointer(), code[0]->GetBufferSize(), nullptr, vertex.put());
        device->CreatePixelShader(code[1]->GetBufferPointer(), code[1]->GetBufferSize(), nullptr, pixel.put());
        D3D11_SAMPLER_DESC s{};
        s.Filter = D3D11_FILTER_MIN_MAG_MIP_LINEAR;
        s.AddressU = s.AddressV = s.AddressW = D3D11_TEXTURE_ADDRESS_CLAMP;
        device->CreateSamplerState(&s, sampler.put());
        D3D11_BLEND_DESC b{};
        b.RenderTarget[0] = {TRUE, D3D11_BLEND_ONE, D3D11_BLEND_INV_SRC_ALPHA, D3D11_BLEND_OP_ADD, D3D11_BLEND_ONE, D3D11_BLEND_INV_SRC_ALPHA, D3D11_BLEND_OP_ADD, D3D11_COLOR_WRITE_ENABLE_ALL};
        device->CreateBlendState(&b, blend.put());
        D3D11_BUFFER_DESC c{32, D3D11_USAGE_DEFAULT, D3D11_BIND_CONSTANT_BUFFER, 0, 0, 0};
        device->CreateBuffer(&c, nullptr, constants.put());
        if (!vertex || !pixel || !sampler || !blend || !constants)
            return say("shader");

        if (FAILED(r = api.startup(MF_VERSION, MFSTARTUP_LITE)))
            return say("Media Foundation did not start", r);
        UINT token = 0;
        if (FAILED(r = api.manager(&token, manager.put())) || FAILED(r = manager->ResetDevice(device.get(), token)))
            return say("Media Foundation does not take the graphics card", r);
        return true;
    }

    bool open(Tape& to, double from) {
        to.from = from;
        Ref<IMFAttributes> wants;
        api.attributes(wants.put(), 3);
        wants->SetUnknown(MF_SOURCE_READER_D3D_MANAGER, manager.get());
        wants->SetUINT32(kHardware, TRUE);
        HRESULT r = api.reader(reinterpret_cast<LPCWSTR>(file.utf16()), wants.get(), to.reader.put());
        if (FAILED(r))
            return say("the file cannot be read", r);
        to.reader->SetStreamSelection(DWORD(MF_SOURCE_READER_ALL_STREAMS), FALSE);
        to.reader->SetStreamSelection(kVideo, TRUE);
        Ref<IMFMediaType> type;
        api.type(type.put());
        type->SetGUID(MF_MT_MAJOR_TYPE, MFMediaType_Video);
        type->SetGUID(MF_MT_SUBTYPE, MFVideoFormat_NV12);
        if (FAILED(r = to.reader->SetCurrentMediaType(kVideo, nullptr, type.get())))
            return say("no decoder", r);
        if (SUCCEEDED(to.reader->GetNativeMediaType(kVideo, 0, type.put()))) {
            UINT64 size = 0;
            type->GetUINT64(MF_MT_FRAME_SIZE, &size);
            filmWidth = UINT(size >> 32);
            filmHeight = UINT(size);
        }
        PROPVARIANT where;
        PropVariantInit(&where);
        where.vt = VT_I8;
        where.hVal.QuadPart = LONGLONG(std::llround(from * 1e7));
        r = to.reader->SetCurrentPosition(kNoGuid, where);
        return FAILED(r) ? say("the film cannot jump", r) : true;
    }

    // One more picture. False at the end, or when it does not work on the graphics card (then failed is set).
    bool read(Tape& from, Picture& p) {
        from.failed = true;
        for (int tries = 0; tries < 1000 && !from.stop; ++tries) {
            DWORD flags = 0;
            LONGLONG time = 0;
            Ref<IMFSample> sample;
            const HRESULT r = from.reader->ReadSample(kVideo, 0, nullptr, &flags, &time, sample.put());
            if (FAILED(r) || flags & MF_SOURCE_READERF_ERROR)
                return say("decoding stopped", r);
            if (flags & MF_SOURCE_READERF_ENDOFSTREAM) {
                from.failed = false;
                return false;
            }
            // A jump starts at the key picture before.
            if (!sample || double(time) / 1e7 < from.from - .008)
                continue;
            Ref<IMFMediaBuffer> buffer;
            Ref<IMFDXGIBuffer> card;
            p.at = double(time) / 1e7;
            Ref<ID3D11Texture2D> decoded;
            if (FAILED(sample->GetBufferByIndex(0, buffer.put())) || FAILED(buffer->QueryInterface(IID_IMFDXGIBuffer, card.any())) || FAILED(card->GetResource(IID_ID3D11Texture2D, decoded.any())))
                return say("the processor would have to decode");
            UINT slice = 0;
            card->GetSubresourceIndex(&slice);
            // Copied, for the decoder has about ten pictures of its own and stands still while they are all in use.
            {
                std::lock_guard<std::mutex> hold(from.lock);
                if (!from.spare.empty()) {
                    p.texture = from.spare.back();
                    from.spare.pop_back();
                }
            }
            if (!p.texture) {
                D3D11_TEXTURE2D_DESC d;
                decoded->GetDesc(&d);
                d.ArraySize = d.MipLevels = 1;
                d.MiscFlags = 0;
                const HRESULT made = device->CreateTexture2D(&d, nullptr, p.texture.put());
                if (FAILED(made))
                    return say("no room for its pictures", made);
            }
            context->CopySubresourceRegion(p.texture.get(), 0, 0, 0, 0, decoded.get(), slice, nullptr);
            from.failed = false;
            return true;
        }
        return false;
    }

    TapeRef play(double from) {
        auto to = std::make_shared<Tape>();
        readers.emplace_back([this, to, from] {
            CoInitializeEx(nullptr, COINIT_MULTITHREADED);
            SetThreadPriority(GetCurrentThread(), THREAD_PRIORITY_HIGHEST);
            bool good = open(*to, from);
            while (good) {
                Picture p;
                good = read(*to, p);
                std::unique_lock<std::mutex> hold(to->lock);
                if (good)
                    to->pictures.push_back(std::move(p));
                to->more.notify_all();
                to->room.wait(hold, [&] { return to->stop || !good || to->pictures.size() < to->ahead; });
                good = good && !to->stop;
            }
            {
                std::lock_guard<std::mutex> hold(to->lock);
                to->ended = true;
                if (to->stop)
                    to->pictures.clear();
            }
            to->more.notify_all();
            to->reader.reset();
            CoUninitialize();
        });
        return to;
    }

    // This one is seen now: its full reserve.
    static void ahead(const TapeRef& which) {
        if (!which)
            return;
        std::lock_guard<std::mutex> hold(which->lock);
        which->ahead = kAhead;
        which->room.notify_all();
    }

    static void end(TapeRef& which) {
        if (which) {
            std::lock_guard<std::mutex> hold(which->lock);
            which->stop = true;
            which->pictures.clear();
        }
        if (which)
            which->room.notify_all();
        which.reset();
    }

    // Waits until so many pictures are there. False when they never will be.
    static bool waitFor(const TapeRef& which, size_t count) {
        std::unique_lock<std::mutex> hold(which->lock);
        which->more.wait_for(hold, std::chrono::seconds(3), [&] { return which->ended || which->pictures.size() >= count; });
        return which->pictures.size() >= count;
    }

    bool prepareProcessor() {
        D3D11_VIDEO_PROCESSOR_CONTENT_DESC d{};
        d.InputFrameFormat = D3D11_VIDEO_FRAME_FORMAT_PROGRESSIVE;
        d.InputFrameRate = d.OutputFrameRate = {60, 1};
        d.InputWidth = filmWidth;
        d.InputHeight = filmHeight;
        d.OutputWidth = UINT(width);
        d.OutputHeight = UINT(height);
        d.Usage = D3D11_VIDEO_USAGE_PLAYBACK_NORMAL;
        HRESULT r = videoDevice->CreateVideoProcessorEnumerator(&d, kinds.put());
        if (FAILED(r) || FAILED(r = videoDevice->CreateVideoProcessor(kinds.get(), 0, processor.put())))
            return say("no video processor", r);
        D3D11_VIDEO_PROCESSOR_COLOR_SPACE film{}, screen{};
        film.YCbCr_Matrix = 1;          // BT.709
        film.Nominal_Range = D3D11_VIDEO_PROCESSOR_NOMINAL_RANGE_16_235;
        screen.Nominal_Range = D3D11_VIDEO_PROCESSOR_NOMINAL_RANGE_0_255;
        videoContext->VideoProcessorSetStreamColorSpace(processor.get(), 0, &film);
        videoContext->VideoProcessorSetOutputColorSpace(processor.get(), &screen);
        videoContext->VideoProcessorSetStreamAutoProcessingMode(processor.get(), 0, FALSE);
        // Fill the window as the menu's picture does: cut off what is too much.
        const double scale = std::max(width / double(filmWidth), height / double(filmHeight));
        const LONG w = LONG(std::lround(width / scale)), h = LONG(std::lround(height / scale)), x = (LONG(filmWidth) - w) / 2, y = (LONG(filmHeight) - h) / 2;
        const RECT part{std::max<LONG>(0, x), std::max<LONG>(0, y), std::min<LONG>(LONG(filmWidth), x + w), std::min<LONG>(LONG(filmHeight), y + h)}, all{0, 0, width, height};
        videoContext->VideoProcessorSetStreamSourceRect(processor.get(), 0, TRUE, &part);
        videoContext->VideoProcessorSetStreamDestRect(processor.get(), 0, TRUE, &all);
        videoContext->VideoProcessorSetOutputTargetRect(processor.get(), TRUE, &all);
        return true;
    }

    // ---- Drawing ----

    void fill(Layer& layer, const QImage& image, const QPoint& at) {
        const QImage p = image.convertToFormat(QImage::Format_ARGB32_Premultiplied);
        if (!layer.texture || layer.size != p.size()) {
            D3D11_TEXTURE2D_DESC d{};
            d.Width = UINT(p.width());
            d.Height = UINT(p.height());
            d.MipLevels = d.ArraySize = d.SampleDesc.Count = 1;
            d.Format = DXGI_FORMAT_B8G8R8A8_UNORM;
            d.BindFlags = D3D11_BIND_SHADER_RESOURCE;
            if (FAILED(device->CreateTexture2D(&d, nullptr, layer.texture.put())) || FAILED(device->CreateShaderResourceView(layer.texture.get(), nullptr, layer.view.put())))
                return;
            layer.size = p.size();
        }
        context->UpdateSubresource(layer.texture.get(), 0, nullptr, p.constBits(), UINT(p.bytesPerLine()), 0);
        layer.at = at;
    }

    void lay(ID3D11RenderTargetView* target, const Layer& layer, const QSize& size, float solid) {
        if (!layer.view || solid <= 0)
            return;
        const float x = float(layer.at.x()) / float(width) * 2 - 1, y = 1 - float(layer.at.y()) / float(height) * 2;
        const float place[8] = {x, y, x + float(size.width()) / float(width) * 2, y - float(size.height()) / float(height) * 2, solid, 0, 0, 0};
        context->UpdateSubresource(constants.get(), 0, nullptr, place, 0, 0);
        const D3D11_VIEWPORT view{0, 0, float(width), float(height), 0, 1};
        ID3D11Buffer* buffer = constants.get();
        ID3D11ShaderResourceView* image = layer.view.get();
        ID3D11SamplerState* how = sampler.get();
        context->OMSetRenderTargets(1, &target, nullptr);
        context->OMSetBlendState(blend.get(), nullptr, 0xFFFFFFFF);
        context->RSSetViewports(1, &view);
        context->IASetPrimitiveTopology(D3D11_PRIMITIVE_TOPOLOGY_TRIANGLESTRIP);
        context->VSSetShader(vertex.get(), nullptr, 0);
        context->VSSetConstantBuffers(0, 1, &buffer);
        context->PSSetShader(pixel.get(), nullptr, 0);
        context->PSSetConstantBuffers(0, 1, &buffer);
        context->PSSetShaderResources(0, 1, &image);
        context->PSSetSamplers(0, 1, &how);
        context->Draw(4, 0);
        ID3D11ShaderResourceView* none = nullptr;
        ID3D11RenderTargetView* nowhere = nullptr;
        context->PSSetShaderResources(0, 1, &none);
        context->OMSetRenderTargets(1, &nowhere, nullptr);
    }

    // A picture of the film as colours, in one of the two frames. Each is made once.
    Frame* colours(const Picture& p, const void* of, const Frame* keep, int pair) {
        for (Frame& f : frames)
            if (f.at == p.at && f.tape == of)
                return &f;
        Frame& to = &frames[pair] == keep ? frames[pair + 1] : frames[pair];
        if (!to.layer.texture) {
            D3D11_TEXTURE2D_DESC d{};
            d.Width = UINT(width);
            d.Height = UINT(height);
            d.MipLevels = d.ArraySize = d.SampleDesc.Count = 1;
            d.Format = DXGI_FORMAT_B8G8R8A8_UNORM;
            d.BindFlags = D3D11_BIND_SHADER_RESOURCE | D3D11_BIND_RENDER_TARGET;
            to.layer.size = QSize(width, height);
            if (FAILED(device->CreateTexture2D(&d, nullptr, to.layer.texture.put())) || FAILED(device->CreateShaderResourceView(to.layer.texture.get(), nullptr, to.layer.view.put())))
                return nullptr;
        }
        D3D11_VIDEO_PROCESSOR_INPUT_VIEW_DESC in{};
        in.ViewDimension = D3D11_VPIV_DIMENSION_TEXTURE2D;
        in.Texture2D.ArraySlice = 0;
        D3D11_VIDEO_PROCESSOR_OUTPUT_VIEW_DESC out{};
        out.ViewDimension = D3D11_VPOV_DIMENSION_TEXTURE2D;
        Ref<ID3D11VideoProcessorInputView> from;
        Ref<ID3D11VideoProcessorOutputView> view;
        HRESULT r = videoDevice->CreateVideoProcessorInputView(p.texture.get(), kinds.get(), &in, from.put());
        if (FAILED(r) || FAILED(r = videoDevice->CreateVideoProcessorOutputView(to.layer.texture.get(), kinds.get(), &out, view.put()))) {
            say("video view", r);
            return nullptr;
        }
        D3D11_VIDEO_PROCESSOR_STREAM stream{};
        stream.Enable = TRUE;
        stream.pInputSurface = from.get();
        if (FAILED(r = videoContext->VideoProcessorBlt(processor.get(), view.get(), 0, 1, &stream))) {
            say("video blit", r);
            return nullptr;
        }
        to.at = p.at;
        to.tape = of;
        return &to;
    }

    // The film at a place: the two pictures around it, one over the other. solid: how much of it is seen over what is there.
    bool drawPlace(ID3D11RenderTargetView* target, const TapeRef& from, const Picture& first, const Picture& second, double place, int pair, float solid) {
        const double gap = second.at - first.at;
        const float between = gap > 0 ? float(std::min(1., std::max(0., (place - first.at) / gap))) : 0.f;
        const Frame* one = colours(first, from.get(), nullptr, pair);
        const Frame* two = one && between > .004f ? colours(second, from.get(), one, pair) : one;
        if (!one || !two)
            return false;
        // Over another scene both parts have to add up to solid: the lower one is drawn stronger for what the upper one takes away.
        const float upper = two == one ? 0 : between * solid;
        lay(target, one->layer, one->layer.size, solid >= 1 ? 1 : (solid - upper) / (1 - upper));
        if (two != one)
            lay(target, two->layer, two->layer.size, upper);
        return true;
    }

    // The pictures around a place. False when there is nothing (any more).
    bool around(const TapeRef& from, double place, Picture& first, Picture& second) {
        std::unique_lock<std::mutex> hold(from->lock);
        auto& all = from->pictures;
        for (;;) {
            while (all.size() > 1 && all[1].at <= place) {
                from->spare.push_back(all.front().texture);     // drawn, so it can be written over
                all.pop_front();
                from->room.notify_all();
            }
            if (from->ended || all.size() > 1 || stop || from->more.wait_for(hold, std::chrono::milliseconds(400)) == std::cv_status::timeout)
                break;
        }
        if (all.empty())
            return false;
        first = all[0];
        second = all.size() > 1 ? all[1] : all[0];
        return true;
    }

    bool draw(double place, float toLast) {
        Picture first, second;
        double from = now();
        if (!around(tape, place, first, second))
            return stop ? true : say("the film stopped");
        if (visible)
            reading = std::max(reading, now() - from);
        Ref<ID3D11Texture2D> back;
        Ref<ID3D11RenderTargetView> target;
        HRESULT r = chain->GetBuffer(0, IID_ID3D11Texture2D, back.any());
        if (FAILED(r) || FAILED(r = device->CreateRenderTargetView(back.get(), nullptr, target.put())))
            return say("target", r);
        if (!drawPlace(target.get(), tape, first, second, place, 0, 1))
            return false;
        if (old && around(old, oldPlace, first, second) && !drawPlace(target.get(), old, first, second, oldPlace, 2, float(oldLeft)))
            return false;
        lay(target.get(), final, QSize(width, height), toLast);
        for (const Layer& layer : overlays)
            lay(target.get(), layer, layer.size, 1);
        from = now();
        r = chain->Present(every, 0);
        if (visible)
            showing = std::max(showing, now() - from);
        return FAILED(r) ? say("present", r) : true;
    }
    UINT every = 1;                     // refreshes of the monitor for each picture
    double period = 1 / 60.;            // seconds between two of them

    // 60 to 144 pictures a second, or up to 75 where the card has less to spare while a game starts.
    void meetMonitor() {
        MONITORINFOEXW info{};
        info.cbSize = sizeof info;
        DEVMODEW mode{};
        mode.dmSize = sizeof mode;
        double rate = 60;
        if (GetMonitorInfoW(MonitorFromWindow(window, MONITOR_DEFAULTTOPRIMARY), &info) && EnumDisplaySettingsW(info.szDevice, ENUM_CURRENT_SETTINGS, &mode) && mode.dmDisplayFrequency > 24)
            rate = mode.dmDisplayFrequency;
        // The film's own 60 a second or a little more: twice that on a fast monitor made the game start seconds later.
        every = UINT(std::min(4., std::max(1., std::floor(rate / 55))));
        period = every / rate;
    }

    // ---- The film's thread ----

    void run() {
        CoInitializeEx(nullptr, COINIT_MULTITHREADED);
        // It has little to do, but at the right moment, while Java keeps every core busy.
        SetThreadPriority(GetCurrentThread(), THREAD_PRIORITY_TIME_CRITICAL);
        timeBeginPeriod(1);
        const bool works = film();
        timeEndPeriod(1);
        end(tape);
        end(next);
        end(old);
        for (std::thread& reader : readers)
            reader.join();
        hasFailed = !works;
        if (manager) {
            manager.reset();
            api.shutdown();
        }
        CoUninitialize();
    }

    // The first pictures tell how fast this computer is: slower than twice the film's own pace is too slow beside a starting game.
    bool quick(const QString& path) {
        file = path;
        speed = 0;
        Tape trial;
        Picture p;
        if (!open(trial, plan.start))
            return false;
        for (int i = 0; i < 3; ++i)
            if (!read(trial, p))
                return false;
        const double from = now();
        const int count = 24;
        for (int i = 0; i < count && !stop; ++i)
            if (!read(trial, p))
                return false;
        speed = count / std::max(1e-4, now() - from) / 60;
        return true;
    }
    double speed = 0;

    bool film() {
        if (!start())
            return false;
        // The best file this card decodes with ease.
        bool found = false;
        for (const QString& each : plan.files(height))
            if ((found = quick(each) && speed >= 2) || stop)
                break;
        if (!found)
            return stop ? false : speed > 0 ? say("decoding is too slow") : false;
        // Again from its first picture. Where it may go on after this room waits beside it.
        FilmPace pace(plan);
        tape = play(plan.start);
        next = play(nextAt = pace.other());
        // Seen only with its reserve full: starting two decoders beside Java takes a while, and the first pictures would wait for it.
        ahead(tape);
        if (!waitFor(tape, kAhead) || !waitFor(next, kReady))
            return !stop && said.isEmpty() ? say("its first pictures took too long") : false;
        if (!prepareProcessor())
            return false;
        meetMonitor();
        fill(final, last, QPoint());
        {
            std::lock_guard<std::mutex> hold(lock);
            said = QStringLiteral("film %1 x %2 decoded by the graphics card, %3 times as fast as needed").arg(filmWidth).arg(filmHeight).arg(speed, 0, 'f', 1);
        }
        isReady = true;
        double clock = now(), fade = 0;
        int jumps = 0;
        bool seen = false;
        int counted = 0, slow = 0;
        double spent = 0;
        while (!stop) {
            // Whole steps of the monitor, not the measured time: that wavers by a few milliseconds while Java starts, and the camera would too.
            const double t = now();
            if (t < clock + period - .0015)
                std::this_thread::sleep_for(std::chrono::duration<double>(clock + period - .001 - t));
            const double real = now() - clock, steps = std::max(1., std::round(real / period));
            clock += steps * period + (real - steps * period) * .05;
            if (seen) {
                late += steps > 1;
                if (real > longest) {
                    longest = real;
                    longestAt = shown;
                }
                spent += real;
                slow += steps > 1;
                if (++counted == 40) {
                    // The monitor is slower than it says, such as while saving power: its real pace from now on.
                    if (slow > 16)
                        period = spent / counted;
                    counted = slow = 0;
                    spent = 0;
                }
            }
            const double dt = seen ? std::min(.1, steps * period) : 0;
            seen = visible;
            if (expected >= 0)
                pace.expect(expected.exchange(-1), sure);
            if (hurried)
                pace.hurry();
            const double before = pace.at();
            if (fade <= 0)
                pace.step(dt);
            if (fade > 0 || (seen && pace.tooFar()))
                fade += dt / .3;
            if (pace.jumps() != jumps) {
                jumps = pace.jumps();
                end(old);
                old = tape;
                oldPlace = before;
                oldLeft = 1;
                tape = next;
                next = nullptr;
                ahead(tape);
            }
            if (old) {
                // Both fly on through the same gap while one gives way to the other.
                oldPlace += pace.speed() * dt;
                if ((oldLeft -= dt / .45) <= 0)
                    end(old);
            }
            if (!pace.inEnding() && (!next || nextAt != pace.other())) {
                end(next);
                next = play(nextAt = pace.other());
            }
            {
                std::lock_guard<std::mutex> hold(lock);
                for (int i = 0; i < kLayers; ++i)
                    if (over[i].changed) {
                        fill(overlays[i], over[i].image, over[i].at);
                        over[i].changed = false;
                    }
            }
            if (!draw(pace.at(), float(std::min(1., fade))))
                return false;
            ++shown;
            if (seen && (fade >= 1 || pace.arrived()))
                hasArrived = true;
        }
        return true;
    }
};

Film::Film() = default;
Film::~Film() { close(); }

bool Film::open(const FilmPlan& plan, quintptr parent, const QRect& place, const QImage& last) {
    close();
    if (!plan.valid() || last.isNull() || place.isEmpty())
        return false;
    static const wchar_t* const name = L"ATWFilm";
    WNDCLASSEXW kind{};
    kind.cbSize = sizeof kind;
    kind.lpfnWndProc = Player::messages;
    kind.hInstance = GetModuleHandleW(nullptr);
    kind.lpszClassName = name;
    RegisterClassExW(&kind);
    player = std::make_unique<Player>();
    player->plan = plan;
    player->last = last;
    player->width = place.width();
    player->height = place.height();
    player->window = CreateWindowExW(WS_EX_NOPARENTNOTIFY | WS_EX_TRANSPARENT, name, L"", WS_CHILD | WS_DISABLED, place.x(), place.y(), place.width(), place.height(), HWND(parent), nullptr, kind.hInstance, nullptr);
    if (!player->window) {
        player.reset();
        return false;
    }
    player->thread = std::thread([p = player.get()] { p->run(); });
    return true;
}

bool Film::ready() const { return player && player->isReady && !player->hasFailed; }
bool Film::failed() const { return !player || player->hasFailed; }

void Film::show() {
    if (!player || player->visible)
        return;
    SetWindowPos(player->window, HWND_TOP, 0, 0, 0, 0, SWP_NOMOVE | SWP_NOSIZE | SWP_NOACTIVATE | SWP_SHOWWINDOW);
    player->visible = true;
}

void Film::overlay(int layer, const QImage& image, const QPoint& at) {
    if (!player || layer < 0 || layer >= kLayers)
        return;
    std::lock_guard<std::mutex> hold(player->lock);
    player->over[layer] = {image, at, true};
}

void Film::expect(double seconds, bool sure) {
    if (!player)
        return;
    player->sure = sure;
    player->expected = std::max(0., seconds);
}
void Film::hurry() { if (player) player->hurried = true; }
bool Film::arrived() const { return player && player->hasArrived; }

QString Film::report() const {
    if (!player)
        return {};
    std::lock_guard<std::mutex> hold(player->lock);
    return player->said + (player->shown ? QStringLiteral(", %1 pictures at %2 a second, %3 late, longest %4 ms at %7 (reading %5, showing %6)").arg(player->shown).arg(qRound(1 / player->period)).arg(player->late).arg(qRound(player->longest * 1000)).arg(qRound(player->reading * 1000)).arg(qRound(player->showing * 1000)).arg(player->longestAt) : QString());
}

void Film::hide() {
    if (!player)
        return;
    player->stop = true;
    ShowWindow(player->window, SW_HIDE);
}

void Film::close() {
    if (!player)
        return;
    player->stop = true;
    if (player->thread.joinable())
        player->thread.join();
    DestroyWindow(player->window);
    player.reset();
}
