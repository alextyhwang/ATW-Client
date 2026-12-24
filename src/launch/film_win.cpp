//
// The film on Windows: Media Foundation decodes on the graphics card, its video processor scales, and one small shader lays
// title and bar on top. Every system library is loaded when needed: "N" editions of Windows have no Media
// Foundation, and the launcher must start there too.
//

#include "film.h"

#include <QRect>

#include <atomic>
#include <chrono>
#include <cmath>
#include <deque>
#include <mutex>
#include <thread>

#define COBJMACROS_OFF
#include <initguid.h>
#include <windows.h>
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
const GUID kTenBits = {MAKEFOURCC('P', '0', '1', '0'), 0x0000, 0x0010, {0x80, 0x00, 0x00, 0xaa, 0x00, 0x38, 0x9b, 0x71}};     // MFVideoFormat_P010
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
constexpr int kAhead = 5;           // decoded pictures waiting

struct Picture { double at; Ref<IMFSample> sample; Ref<ID3D11Texture2D> texture; UINT slice; };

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

    // One place in the file that is being read.
    struct Tape {
        Ref<IMFSourceReader> reader;
        std::deque<Picture> pictures;
        double from = 0;
        bool ended = false;
    } tape, next;
    UINT filmWidth = 0, filmHeight = 0;
    int shown = 0, late = 0;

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
        // Java needs the graphics card and the processor more than this does.
        dxgi->SetGPUThreadPriority(-2);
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
        to = Tape();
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
        // Ten bits for each colour, which keeps dark walls smooth, else eight.
        r = E_FAIL;
        for (const GUID& kind : {kTenBits, MFVideoFormat_NV12}) {
            type->SetGUID(MF_MT_SUBTYPE, kind);
            if (SUCCEEDED(r = to.reader->SetCurrentMediaType(kVideo, nullptr, type.get())))
                break;
        }
        if (FAILED(r))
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

    // One more picture. False when it does not work on the graphics card.
    bool read(Tape& from) {
        for (int tries = 0; tries < 240 && !from.ended; ++tries) {
            DWORD flags = 0;
            LONGLONG time = 0;
            Ref<IMFSample> sample;
            const HRESULT r = from.reader->ReadSample(kVideo, 0, nullptr, &flags, &time, sample.put());
            if (FAILED(r) || flags & MF_SOURCE_READERF_ERROR)
                return say("decoding stopped", r);
            from.ended = flags & MF_SOURCE_READERF_ENDOFSTREAM;
            // A jump starts at the key picture before.
            if (!sample || double(time) / 1e7 < from.from - .008)
                continue;
            Ref<IMFMediaBuffer> buffer;
            Ref<IMFDXGIBuffer> card;
            Picture p;
            p.at = double(time) / 1e7;
            if (FAILED(sample->GetBufferByIndex(0, buffer.put())) || FAILED(buffer->QueryInterface(IID_IMFDXGIBuffer, card.any())) || FAILED(card->GetResource(IID_ID3D11Texture2D, p.texture.any())))
                return say("the processor would have to decode");
            card->GetSubresourceIndex(&p.slice);
            p.sample = sample;
            from.pictures.push_back(std::move(p));
            return true;
        }
        return true;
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

    bool draw(const Picture& p, float toLast) {
        Ref<ID3D11Texture2D> back;
        if (FAILED(chain->GetBuffer(0, IID_ID3D11Texture2D, back.any())))
            return false;
        D3D11_VIDEO_PROCESSOR_INPUT_VIEW_DESC in{};
        in.ViewDimension = D3D11_VPIV_DIMENSION_TEXTURE2D;
        in.Texture2D.ArraySlice = p.slice;
        D3D11_VIDEO_PROCESSOR_OUTPUT_VIEW_DESC out{};
        out.ViewDimension = D3D11_VPOV_DIMENSION_TEXTURE2D;
        Ref<ID3D11VideoProcessorInputView> from;
        Ref<ID3D11VideoProcessorOutputView> to;
        HRESULT r = videoDevice->CreateVideoProcessorInputView(p.texture.get(), kinds.get(), &in, from.put());
        if (FAILED(r) || FAILED(r = videoDevice->CreateVideoProcessorOutputView(back.get(), kinds.get(), &out, to.put())))
            return say("video view", r);
        D3D11_VIDEO_PROCESSOR_STREAM stream{};
        stream.Enable = TRUE;
        stream.pInputSurface = from.get();
        if (FAILED(r = videoContext->VideoProcessorBlt(processor.get(), to.get(), 0, 1, &stream)))
            return say("video blit", r);
        Ref<ID3D11RenderTargetView> target;
        if (FAILED(r = device->CreateRenderTargetView(back.get(), nullptr, target.put())))
            return say("target", r);
        lay(target.get(), final, QSize(width, height), toLast);
        for (const Layer& layer : overlays)
            lay(target.get(), layer, layer.size, 1);
        r = chain->Present(1, 0);
        return FAILED(r) ? say("present", r) : true;
    }

    // ---- The film's thread ----

    void run() {
        CoInitializeEx(nullptr, COINIT_MULTITHREADED);
        const bool works = film();
        tape = Tape();
        next = Tape();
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
        if (!open(tape, plan.start))
            return false;
        for (int i = 0; i < 3; ++i)
            if (!read(tape))
                return false;
        const double from = now();
        const int count = 24;
        std::deque<Picture> kept;
        std::swap(kept, tape.pictures);
        for (int i = 0; i < count && !stop; ++i) {
            if (!read(tape))
                return false;
            if (kept.size() < kAhead)
                kept.push_back(tape.pictures.front());
            tape.pictures.clear();
        }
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
        // Again from its first picture; the ending waits beside it.
        if (!open(tape, plan.start) || !read(tape) || !prepareProcessor() || !open(next, plan.ending) || !read(next))
            return false;
        fill(final, last, QPoint());
        {
            std::lock_guard<std::mutex> hold(lock);
            said = QStringLiteral("film %1 x %2%4 decoded by the graphics card, %3 times as fast as needed").arg(filmWidth).arg(filmHeight).arg(speed, 0, 'f', 1).arg(file.contains(QLatin1String(".av1.")) ? QStringLiteral(" AV1") : QStringLiteral(" H.264"));
        }
        isReady = true;
        FilmPace pace(plan);
        double before = 0, fade = 0;
        int jumps = 0;
        bool nextIsEnding = true;
        Picture current = tape.pictures.front();
        double drawn = -1;
        while (!stop) {
            // Drawn once before it is shown, so that nobody sees an empty window.
            const double t = now(), dt = before > 0 && visible ? std::min(.1, t - before) : 0;
            before = t;
            if (expected >= 0)
                pace.expect(expected.exchange(-1));
            if (hurried)
                pace.hurry();
            if (visible && fade <= 0)
                pace.step(dt);
            if (fade > 0 || (visible && pace.tooFar()))
                fade += dt / .45;
            if (pace.jumps() != jumps) {
                // The other tape already stands at the place it goes to.
                jumps = pace.jumps();
                if (nextIsEnding != pace.inEnding()) {
                    if (!open(next, pace.at()) || !read(next))
                        return false;
                }
                std::swap(tape, next);
                next = Tape();
                nextIsEnding = !pace.inEnding();
                if (!pace.inEnding() && (!open(next, plan.ending) || !read(next)))
                    return false;
                nextIsEnding = true;
            }
            while (int(tape.pictures.size()) < kAhead && !tape.ended && !stop)
                if (!read(tape))
                    return false;
            bool other = drawn < 0;
            int passed = 0;
            while (!tape.pictures.empty() && tape.pictures.front().at <= pace.at() + .004) {
                current = tape.pictures.front();
                tape.pictures.pop_front();
                other = true;
                ++passed;
            }
            if (passed && passed > 1 + int(pace.speed()))
                ++late;
            {
                std::lock_guard<std::mutex> hold(lock);
                for (int i = 0; i < kLayers; ++i)
                    if (over[i].changed) {
                        fill(overlays[i], over[i].image, over[i].at);
                        over[i].changed = false;
                        other = true;
                    }
            }
            if (other || fade > 0) {
                if (!draw(current, float(std::min(1., fade))))
                    return false;
                drawn = current.at;
                ++shown;
            } else {
                Sleep(2);
            }
            if (visible && (fade >= 1 || (pace.arrived() && (tape.ended || tape.pictures.empty()))))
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

void Film::expect(double seconds) { if (player) player->expected = std::max(0., seconds); }
void Film::hurry() { if (player) player->hurried = true; }
bool Film::arrived() const { return player && player->hasArrived; }

QString Film::report() const {
    if (!player)
        return {};
    std::lock_guard<std::mutex> hold(player->lock);
    return player->said + (player->shown ? QStringLiteral(", %1 pictures shown, %2 late").arg(player->shown).arg(player->late) : QString());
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
