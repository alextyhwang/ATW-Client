//
// The film on Windows. It is H.265, half the size of H.264, which Windows itself often cannot play. Nearly every graphics card since
// 2015 can, so its decoder is used directly: pack.py has written down what it has to know about each picture, and this only hands that on.
// The card's video processor scales, and one small shader blends neighbouring pictures and lays title and bar on top. The flight has any
// speed and the monitor any rate, so nearly every picture on screen lies between two of the film; showing the nearest one would stutter.
//

#include "filmplayer.h"

#include <QCryptographicHash>

#include <chrono>
#include <cmath>
#include <cstring>

#define COBJMACROS_OFF
#include <initguid.h>
#include <windows.h>
#include <mmsystem.h>
#include <d3d10.h>
#include <d3d11.h>
#include <d3dcompiler.h>
#include <dxgi1_2.h>
#include <dxva.h>

namespace {
// Missing in this compiler's headers: D3D11_DECODER_PROFILE_HEVC_VLD_MAIN.
const GUID kProfile = {0x5b11d51b, 0x2f4c, 0x4452, {0xbc, 0xc3, 0x09, 0xf2, 0xa1, 0x16, 0x0c, 0xc0}};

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

    bool load() {
        auto from = [](const wchar_t* name) { return LoadLibraryExW(name, nullptr, LOAD_LIBRARY_SEARCH_SYSTEM32); };
        auto get = [](HMODULE module, const char* name, auto& to) { to = module ? reinterpret_cast<std::remove_reference_t<decltype(to)>>(reinterpret_cast<void*>(GetProcAddress(module, name))) : nullptr; return to != nullptr; };
        const HMODULE d3d = from(L"d3d11.dll"), shaders = from(L"d3dcompiler_47.dll");
        return get(d3d, "D3D11CreateDevice", device) && get(shaders, "D3DCompile", compile);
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

static_assert(sizeof(DXVA_PicParams_HEVC) == sizeof(HevcPicture) && sizeof(DXVA_Slice_HEVC_Short) == 10, "as pack.py writes them");
}

class FilmWindows : public FilmPlayer {
    HWND window = nullptr;
    Library api;
    Ref<ID3D11Device> device;
    Ref<ID3D11DeviceContext> context;
    Ref<ID3D11VideoDevice> videoDevice;
    Ref<ID3D11VideoContext> videoContext;
    Ref<ID3D11VideoProcessorEnumerator> kinds;
    Ref<ID3D11VideoProcessor> processor;
    Ref<IDXGISwapChain1> chain;
    Ref<ID3D10Multithread> threads;
    Ref<ID3D11VertexShader> vertex;
    Ref<ID3D11PixelShader> pixel;
    Ref<ID3D11SamplerState> sampler;
    Ref<ID3D11BlendState> blend;
    Ref<ID3D11Buffer> constants;
    struct Layer { Ref<ID3D11Texture2D> texture; Ref<ID3D11ShaderResourceView> view; QSize size; QPoint at; } overlays[Film::kLayers], final;
    // The two pictures of the film around the present place, as colours in the window's size; and two more for the scene before, which
    // fades out over a change: the gaps are the same, but specks in the water or a flame are not.
    struct Frame { Layer layer; double at = -1; const void* tape = nullptr; } frames[2 * (kBlur + 1)];

    struct Reader : Tape {
        Ref<ID3D11VideoDecoder> decoder;
        Ref<ID3D11Texture2D> places;     // the pictures others lean on
        std::vector<Ref<ID3D11VideoDecoderOutputView>> views;
    };
    static ID3D11Texture2D* texture(const Picture& p) { return static_cast<ID3D11Texture2D*>(p.image.get()); }

public:
    bool attach(quintptr parent, const QRect& place) override {
        static const wchar_t* const name = L"ATWFilm";
        WNDCLASSEXW kind{};
        kind.cbSize = sizeof kind;
        kind.lpfnWndProc = messages;
        kind.hInstance = GetModuleHandleW(nullptr);
        kind.lpszClassName = name;
        RegisterClassExW(&kind);
        window = CreateWindowExW(WS_EX_NOPARENTNOTIFY | WS_EX_TRANSPARENT, name, L"", WS_CHILD | WS_DISABLED, place.x(), place.y(), place.width(), place.height(), HWND(parent), nullptr, kind.hInstance, nullptr);
        return window;
    }
    void appear() override { SetWindowPos(window, HWND_TOP, 0, 0, 0, 0, SWP_NOMOVE | SWP_NOSIZE | SWP_NOACTIVATE | SWP_SHOWWINDOW); }
    void vanish() override { ShowWindow(window, SW_HIDE); }
    void detach() override { DestroyWindow(window); }

private:
    static LRESULT CALLBACK messages(HWND window, UINT message, WPARAM w, LPARAM l) {
        // Keys and clicks belong to the launcher's window.
        return message == WM_NCHITTEST ? HTTRANSPARENT : message == WM_ERASEBKGND ? 1 : DefWindowProcW(window, message, w, l);
    }

    // The film's thread has little to do, but at the right moment, while Java keeps every core busy.
    void beginThread(bool drawing) override {
        CoInitializeEx(nullptr, COINIT_MULTITHREADED);
        SetThreadPriority(GetCurrentThread(), drawing ? THREAD_PRIORITY_TIME_CRITICAL : THREAD_PRIORITY_HIGHEST);
        if (drawing)
            timeBeginPeriod(1);
    }
    void endThread(bool drawing) override {
        if (drawing)
            timeEndPeriod(1);
        CoUninitialize();
    }

    // ---- Setting up, in the film's thread ----

    bool start() override {
        if (!api.load())
            return say("no Direct3D 11");
        const D3D_FEATURE_LEVEL levels[] = {D3D_FEATURE_LEVEL_11_0, D3D_FEATURE_LEVEL_10_1, D3D_FEATURE_LEVEL_10_0};
        HRESULT r = api.device(nullptr, D3D_DRIVER_TYPE_HARDWARE, nullptr, D3D11_CREATE_DEVICE_VIDEO_SUPPORT | D3D11_CREATE_DEVICE_BGRA_SUPPORT, levels, 3, D3D11_SDK_VERSION, device.put(), nullptr, context.put());
        if (FAILED(r))
            return say("no graphics driver with video", r);
        if (FAILED(device->QueryInterface(IID_ID3D11VideoDevice, videoDevice.any())) || FAILED(context->QueryInterface(IID_ID3D11VideoContext, videoContext.any())))
            return say("no video device");
        if (FAILED(device->QueryInterface(IID_ID3D10Multithread, threads.any())))
            return say("one thread only");
        threads->SetMultithreadProtected(TRUE);     // each reader decodes in its own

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

        return true;
    }

    TapeRef blank() override { return std::make_shared<Reader>(); }
    void shut(Tape& tape) override { static_cast<Reader&>(tape).decoder.reset(); }

    bool open(Tape& tape) override {
        auto& to = static_cast<Reader&>(tape);
        const ReelHead& head = reel->head;
        BOOL can = FALSE;
        if (FAILED(videoDevice->CheckVideoDecoderFormat(&kProfile, DXGI_FORMAT_NV12, &can)) || !can)
            return say("this graphics card does not decode H.265");
        D3D11_VIDEO_DECODER_DESC d{kProfile, head.width, head.height, DXGI_FORMAT_NV12};
        UINT count = 0;
        videoDevice->GetVideoDecoderConfigCount(&d, &count);
        HRESULT r = E_FAIL;
        for (UINT i = 0; i < count && !to.decoder; ++i) {
            D3D11_VIDEO_DECODER_CONFIG how{};
            // 1: the card reads the stream itself.
            if (SUCCEEDED(videoDevice->GetVideoDecoderConfig(&d, i, &how)) && how.ConfigBitstreamRaw == 1)
                r = videoDevice->CreateVideoDecoder(&d, &how, to.decoder.put());
        }
        if (!to.decoder)
            return say("no H.265 decoder", r);
        D3D11_TEXTURE2D_DESC t{};
        t.Width = (head.width + 127u) & ~127u;      // H.265 decoders want whole blocks of 128
        t.Height = (head.height + 127u) & ~127u;
        t.MipLevels = 1;
        t.ArraySize = head.places;
        t.Format = DXGI_FORMAT_NV12;
        t.SampleDesc.Count = 1;
        t.BindFlags = D3D11_BIND_DECODER;
        if (FAILED(r = device->CreateTexture2D(&t, nullptr, to.places.put())))
            return say("no room to decode", r);
        to.views.resize(head.places);
        for (UINT i = 0; i < head.places; ++i) {
            D3D11_VIDEO_DECODER_OUTPUT_VIEW_DESC v{};
            v.DecodeProfile = kProfile;
            v.ViewDimension = D3D11_VDOV_DIMENSION_TEXTURE2D;
            v.Texture2D.ArraySlice = i;
            if (FAILED(r = videoDevice->CreateVideoDecoderOutputView(to.places.get(), &v, to.views[i].put())))
                return say("no room to decode", r);
        }
        return true;
    }

    // Hands one part of what the decoder needs over; the stream's end is filled up to 128 bytes, as it wants it.
    HRESULT give(ID3D11VideoDecoder* decoder, D3D11_VIDEO_DECODER_BUFFER_TYPE kind, const void* data, UINT size, UINT full, D3D11_VIDEO_DECODER_BUFFER_DESC& about) {
        UINT room = 0;
        void* to = nullptr;
        const HRESULT r = videoContext->GetDecoderBuffer(decoder, kind, &room, &to);
        if (FAILED(r))
            return r;
        const bool fits = to && room >= full;
        if (fits) {
            memcpy(to, data, size);
            memset(static_cast<char*>(to) + size, 0, full - size);
        }
        about.BufferType = kind;
        about.DataSize = full;
        const HRESULT back = videoContext->ReleaseDecoderBuffer(decoder, kind);
        return fits ? back : E_OUTOFMEMORY;
    }

    HRESULT hand(Reader& from, const ReelEntry& entry) {
        struct Alone {      // the context is one for all threads
            ID3D10Multithread* all;
            explicit Alone(ID3D10Multithread* all) : all(all) { all->Enter(); }
            ~Alone() { all->Leave(); }
        };
        ID3D11VideoDecoder* const decoder = from.decoder.get();
        HRESULT r = E_PENDING;
        for (int tries = 0; tries < 200 && !from.stop; ++tries) {
            {
                Alone alone(threads.get());
                r = videoContext->DecoderBeginFrame(decoder, from.views[entry.about.place & 127].get(), 0, nullptr);
                if (SUCCEEDED(r)) {
                    const UINT full = (entry.size + 127) & ~127u;
                    const DXVA_Slice_HEVC_Short slice{0, full, 0};
                    D3D11_VIDEO_DECODER_BUFFER_DESC parts[3] = {};
                    if (SUCCEEDED(r = give(decoder, D3D11_VIDEO_DECODER_BUFFER_PICTURE_PARAMETERS, &entry.about, sizeof entry.about, sizeof entry.about, parts[0]))
                        && SUCCEEDED(r = give(decoder, D3D11_VIDEO_DECODER_BUFFER_BITSTREAM, reel->data + entry.at, entry.size, full, parts[1]))
                        && SUCCEEDED(r = give(decoder, D3D11_VIDEO_DECODER_BUFFER_SLICE_CONTROL, &slice, sizeof slice, sizeof slice, parts[2])))
                        r = videoContext->SubmitDecoderBuffers(decoder, 3, parts);
                    const HRESULT end = videoContext->DecoderEndFrame(decoder);
                    return FAILED(r) ? r : end;
                }
            }
            if (r != E_PENDING)
                break;
            std::this_thread::sleep_for(std::chrono::milliseconds(1));      // it is busy
        }
        return r;
    }

    bool decode(Tape& tape, const ReelEntry& entry) override {
        auto& from = static_cast<Reader&>(tape);
        const ReelHead& head = reel->head;
        HRESULT r = hand(from, entry);
        if (FAILED(r))
            return say("decoding stopped", r);
        if (entry.number < from.show)
            return true;        // only there for others to lean on
        // Copied, for its place is soon needed again.
        Image copy;
        {
            std::lock_guard<std::mutex> hold(from.lock);
            if (!from.spare.empty()) {
                copy = from.spare.back();
                from.spare.pop_back();
            }
        }
        if (!copy) {
            D3D11_TEXTURE2D_DESC d{};
            d.Width = head.width;
            d.Height = head.height;
            d.MipLevels = d.ArraySize = 1;
            d.Format = DXGI_FORMAT_NV12;
            d.SampleDesc.Count = 1;
            d.BindFlags = D3D11_BIND_DECODER;       // what every driver takes as the video processor's input
            ID3D11Texture2D* made = nullptr;
            if (FAILED(r = device->CreateTexture2D(&d, nullptr, &made)))
                return say("no room for its pictures", r);
            copy = Image(made, [](void* it) { static_cast<ID3D11Texture2D*>(it)->Release(); });
        }
        const D3D11_BOX part{0, 0, 0, head.width, head.height, 1};
        context->CopySubresourceRegion(static_cast<ID3D11Texture2D*>(copy.get()), 0, 0, 0, 0, from.places.get(), entry.about.place & 127, &part);
        from.early[entry.number] = copy;
        return true;
    }

    QByteArray print(const Picture& p) override {
        D3D11_TEXTURE2D_DESC d;
        texture(p)->GetDesc(&d);
        d.Usage = D3D11_USAGE_STAGING;
        d.BindFlags = 0;
        d.CPUAccessFlags = D3D11_CPU_ACCESS_READ;
        Ref<ID3D11Texture2D> copy;
        D3D11_MAPPED_SUBRESOURCE seen{};
        HRESULT r = device->CreateTexture2D(&d, nullptr, copy.put());
        if (SUCCEEDED(r))
            context->CopyResource(copy.get(), texture(p));
        if (FAILED(r) || FAILED(r = context->Map(copy.get(), 0, D3D11_MAP_READ, 0, &seen))) {
            say("its pictures cannot be checked", r);
            return {};
        }
        QCryptographicHash print(QCryptographicHash::Md5);
        for (UINT y = 0; y < d.Height; y += 8)
            print.addData(static_cast<const char*>(seen.pData) + size_t(y) * seen.RowPitch, int(d.Width));
        context->Unmap(copy.get(), 0);
        return print.result();
    }

    bool prepare() override {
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

    void fill(int which, const QImage& image, const QPoint& at) override {
        Layer& layer = which == kFinal ? final : overlays[which];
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
        HRESULT r = videoDevice->CreateVideoProcessorInputView(texture(p), kinds.get(), &in, from.put());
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

    bool lay(ID3D11RenderTargetView* target, const Scene& scene, int pair) {
        const Frame* one = colours(scene.first, scene.tape, nullptr, pair);
        const Frame* two = one && scene.between > .004f ? colours(scene.second, scene.tape, one, pair) : one;
        if (!one || !two)
            return false;
        // Over another scene both parts have to add up to solid: the lower one is drawn stronger for what the upper one takes away.
        const float upper = two == one ? 0 : scene.between * scene.solid;
        lay(target, one->layer, one->layer.size, scene.solid >= 1 ? 1 : (scene.solid - upper) / (1 - upper));
        if (two != one)
            lay(target, two->layer, two->layer.size, upper);
        return true;
    }

    QImage picture(ID3D11Texture2D* from) {
        D3D11_TEXTURE2D_DESC d;
        from->GetDesc(&d);
        d.Usage = D3D11_USAGE_STAGING;
        d.BindFlags = d.MiscFlags = 0;
        d.CPUAccessFlags = D3D11_CPU_ACCESS_READ;
        Ref<ID3D11Texture2D> copy;
        D3D11_MAPPED_SUBRESOURCE in{};
        if (FAILED(device->CreateTexture2D(&d, nullptr, copy.put())))
            return {};
        context->CopyResource(copy.get(), from);
        if (FAILED(context->Map(copy.get(), 0, D3D11_MAP_READ, 0, &in)))
            return {};
        const QImage image = QImage(static_cast<const uchar*>(in.pData), int(d.Width), int(d.Height), int(in.RowPitch), QImage::Format_RGB32).copy();
        context->Unmap(copy.get(), 0);
        return image;
    }

    bool draw(const std::vector<Scene>& scenes, float toLast, bool there) override {
        Ref<ID3D11Texture2D> back;
        Ref<ID3D11RenderTargetView> target;
        HRESULT r = chain->GetBuffer(0, IID_ID3D11Texture2D, back.any());
        if (FAILED(r) || FAILED(r = device->CreateRenderTargetView(back.get(), nullptr, target.put())))
            return say("target", r);
        for (size_t i = 0; i < scenes.size(); ++i)
            if (!lay(target.get(), scenes[i], int(i) * 2))
                return false;
        lay(target.get(), final, QSize(width, height), toLast);
        if (there)
            keep(picture(back.get()));
        for (const Layer& layer : overlays)
            lay(target.get(), layer, layer.size, 1);
#ifdef ATW_TESTING
        if (wantsFilm())
            filmIt(picture(back.get()), scenes);
#endif
        r = chain->Present(every, 0);
        return SUCCEEDED(r) || say("present", r);
    }
    UINT every = 1;                     // refreshes of the monitor for each picture

    // 60 to 144 pictures a second, or up to 75 where the card has less to spare while a game starts.
    void meetMonitor() override {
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

    void finish() override {
        D3D11_QUERY_DESC d{D3D11_QUERY_EVENT, 0};
        Ref<ID3D11Query> done;
        if (FAILED(device->CreateQuery(&d, done.put())))
            return;
        context->End(done.get());
        BOOL yes = FALSE;
        while (!stop && context->GetData(done.get(), &yes, sizeof yes, 0) == S_FALSE)
            std::this_thread::sleep_for(std::chrono::microseconds(300));
    }
};

std::unique_ptr<FilmPlayer> FilmPlayer::make() { return std::make_unique<FilmWindows>(); }
