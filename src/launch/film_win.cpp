//
// The film on Windows. It is H.265, half the size of H.264, which Windows itself often cannot play. Nearly every graphics card since
// 2015 can, so its decoder is used directly: pack.py has written down what it has to know about each picture, and this only hands that on.
// The card's video processor scales, and one small shader blends neighbouring pictures and lays title and bar on top. The flight has any
// speed and the monitor any rate, so nearly every picture on screen lies between two of the film; showing the nearest one would stutter.
//

#include "film.h"

#include <QCryptographicHash>
#include <QFile>
#include <QRect>

#include <atomic>
#include <chrono>
#include <cmath>
#include <condition_variable>
#include <deque>
#include <map>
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

constexpr size_t kAhead = 24;       // pictures waiting, 0.4 s: Java keeps the processor from the reader now and then
constexpr size_t kReady = 8;        // and as many where it may go on later

struct Picture { double at; Ref<ID3D11Texture2D> texture; };

// A file of pack.py, read once and used by every reader.
#pragma pack(push, 1)
struct Head { char name[8]; quint16 width, height, rate, places; quint32 count, check; char print[16]; quint32 table; };
struct Entry { quint32 at, size, number; DXVA_PicParams_HEVC about; };      // in decoding order; number as shown
#pragma pack(pop)
static_assert(sizeof(DXVA_PicParams_HEVC) == 232 && sizeof(Entry) == 244 && sizeof(DXVA_Slice_HEVC_Short) == 10, "as pack.py writes them");

struct Reel {
    QByteArray all, table;
    Head head{};
    const char* data = nullptr;
    const Entry* entry(quint32 i) const { return reinterpret_cast<const Entry*>(table.constData()) + i; }

    bool load(const QString& path) {
        QFile file(path);
        if (!file.open(QIODevice::ReadOnly))
            return false;
        all = file.readAll();
        if (size_t(all.size()) < sizeof head)
            return false;
        memcpy(&head, all.constData(), sizeof head);
        if (memcmp(head.name, "ATWFILM1", 8) || head.table > quint32(all.size()) - sizeof head || !head.width || !head.height || !head.rate || !head.places || head.places > 16)
            return false;
        table = qUncompress(reinterpret_cast<const uchar*>(all.constData()) + sizeof head, int(head.table));
        data = all.constData() + sizeof head + head.table;
        const quint64 size = quint64(all.constData() + all.size() - data);
        if (!head.count || quint64(table.size()) != head.count * sizeof(Entry))
            return false;
        for (quint32 i = 0; i < head.count; ++i)
            if (quint64(entry(i)->at) + entry(i)->size > size || entry(i)->number >= head.count || entry(i)->about.CurrPic.Index7Bits >= head.places)
                return false;
        return true;
    }
    // Where to begin decoding for a place in the film: the last picture before it that needs no other.
    quint32 before(quint32 number) const {
        quint32 found = 0;
        for (quint32 i = 0; i < head.count; ++i)
            if (entry(i)->about.IdrPicFlag && entry(i)->number <= number)
                found = i;
        return found;
    }
};

double now() { return std::chrono::duration<double>(std::chrono::steady_clock::now().time_since_epoch()).count(); }
}

struct Film::Player {
    FilmPlan plan;
    QString file;
    QImage last;
    HWND window = nullptr;
    int width = 0, height = 0;

    std::thread thread;
    std::atomic<bool> stop{false}, isReady{false}, hasFailed{false}, visible{false}, hasArrived{false}, hurried{false}, toSpawn{false};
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
    Ref<ID3D10Multithread> threads;
    std::shared_ptr<const Reel> reel;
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
        Ref<ID3D11VideoDecoder> decoder;
        Ref<ID3D11Texture2D> places;     // the pictures others lean on
        std::vector<Ref<ID3D11VideoDecoderOutputView>> views;
        quint32 at = 0, show = 0;       // the next one to decode, and to show
        std::map<quint32, Ref<ID3D11Texture2D>> early;      // decoded before their turn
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

    bool open(Tape& to, double from) {
        const Head& head = reel->head;
        to.show = quint32(std::lround(from * head.rate));
        to.at = reel->before(to.show);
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

    HRESULT decode(Tape& from, const Entry& entry) {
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
                r = videoContext->DecoderBeginFrame(decoder, from.views[entry.about.CurrPic.Index7Bits].get(), 0, nullptr);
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

    // One more picture. False at the end, or when it does not work (then failed is set).
    bool read(Tape& from, Picture& p) {
        const Head& head = reel->head;
        from.failed = true;
        while (!from.stop) {
            const auto ready = from.early.find(from.show);
            if (ready != from.early.end()) {
                p.at = from.show++ / double(head.rate);
                p.texture = ready->second;
                from.early.erase(ready);
                from.failed = false;
                return true;
            }
            if (from.at >= head.count) {
                from.failed = false;
                return false;
            }
            const Entry& entry = *reel->entry(from.at++);
            HRESULT r = decode(from, entry);
            if (FAILED(r))
                return say("decoding stopped", r);
            if (entry.number < from.show)
                continue;       // only there for others to lean on
            // Copied, for its place is soon needed again.
            Ref<ID3D11Texture2D> copy;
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
                if (FAILED(r = device->CreateTexture2D(&d, nullptr, copy.put())))
                    return say("no room for its pictures", r);
            }
            const D3D11_BOX part{0, 0, 0, head.width, head.height, 1};
            context->CopySubresourceRegion(copy.get(), 0, 0, 0, 0, from.places.get(), entry.about.CurrPic.Index7Bits, &part);
            from.early[entry.number] = copy;
        }
        return false;
    }

    // Decoding is exact, so a picture is either the one pack.py saw or wrong.
    bool same(const Picture& p) {
        D3D11_TEXTURE2D_DESC d;
        p.texture->GetDesc(&d);
        d.Usage = D3D11_USAGE_STAGING;
        d.BindFlags = 0;
        d.CPUAccessFlags = D3D11_CPU_ACCESS_READ;
        Ref<ID3D11Texture2D> copy;
        D3D11_MAPPED_SUBRESOURCE seen{};
        HRESULT r = device->CreateTexture2D(&d, nullptr, copy.put());
        if (FAILED(r))
            return say("its pictures cannot be checked", r);
        context->CopyResource(copy.get(), p.texture.get());
        if (FAILED(r = context->Map(copy.get(), 0, D3D11_MAP_READ, 0, &seen)))
            return say("its pictures cannot be checked", r);
        QCryptographicHash print(QCryptographicHash::Md5);
        for (UINT y = 0; y < d.Height; y += 8)
            print.addData(static_cast<const char*>(seen.pData) + size_t(y) * seen.RowPitch, int(d.Width));
        context->Unmap(copy.get(), 0);
        return print.result() == QByteArray::fromRawData(reel->head.print, 16) || say("this graphics card decodes it wrong");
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
            to->early.clear();
            to->decoder.reset();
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

    // What is in the picture right now, for the window that takes over.
    void keep(ID3D11Texture2D* from) {
        D3D11_TEXTURE2D_DESC d;
        from->GetDesc(&d);
        d.Usage = D3D11_USAGE_STAGING;
        d.BindFlags = d.MiscFlags = 0;
        d.CPUAccessFlags = D3D11_CPU_ACCESS_READ;
        Ref<ID3D11Texture2D> copy;
        D3D11_MAPPED_SUBRESOURCE in{};
        if (FAILED(device->CreateTexture2D(&d, nullptr, copy.put())))
            return;
        context->CopyResource(copy.get(), from);
        if (FAILED(context->Map(copy.get(), 0, D3D11_MAP_READ, 0, &in)))
            return;
        QImage image = QImage(static_cast<const uchar*>(in.pData), int(d.Width), int(d.Height), int(in.RowPitch), QImage::Format_RGB32).copy();
        context->Unmap(copy.get(), 0);
        std::lock_guard<std::mutex> hold(lock);
        kept = image;
    }
    QImage kept;

    bool draw(double place, float toLast, bool there) {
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
        if (there)
            keep(back.get());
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
        CoUninitialize();
    }

    // Until the card has done all it was asked for.
    void finish() {
        D3D11_QUERY_DESC d{D3D11_QUERY_EVENT, 0};
        Ref<ID3D11Query> done;
        if (FAILED(device->CreateQuery(&d, done.put())))
            return;
        context->End(done.get());
        BOOL yes = FALSE;
        while (!stop && context->GetData(done.get(), &yes, sizeof yes, 0) == S_FALSE)
            std::this_thread::sleep_for(std::chrono::microseconds(300));
    }

    // The first pictures tell how fast this computer is: too close to the film's own pace is too slow beside a starting game.
    bool quick(const QString& path) {
        speed = 0;
        auto file = std::make_shared<Reel>();
        if (!file->load(path))
            return say("the file cannot be read");
        reel = file;
        filmWidth = file->head.width;
        filmHeight = file->head.height;
        const double first = file->head.check / double(file->head.rate);
        Tape trial;
        Picture p;
        // From the check picture's group on, up to it. The first ones wake the card up and do not count.
        if (!open(trial, first))
            return false;
        trial.show = file->entry(trial.at)->number;
        const quint32 begin = trial.show + 6;
        double from = 0;
        do {
            if (trial.show == begin) {
                finish();
                from = now();
            }
            if (stop || !read(trial, p))
                return false;
            if (trial.show <= file->head.check) {
                std::lock_guard<std::mutex> hold(trial.lock);
                trial.spare.push_back(p.texture);
            }
        } while (trial.show <= file->head.check);
        finish();
        speed = from > 0 ? (file->head.check - begin + 1) / std::max(1e-4, now() - from) / file->head.rate : 0;
        return same(p);
    }
    double speed = 0;

    bool film() {
        if (!start())
            return false;
        // The best file this card decodes with ease.
        bool found = false;
        for (const QString& each : plan.files(height))
            // Something else may have used the card just then: up to three tries.
            for (int tries = 0; tries < 3 && !found && !stop && quick(each); ++tries)
                found = speed >= 1.5;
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
            said = QStringLiteral("film %1 x %2, H.265 decoded by the graphics card, %3 times as fast as needed").arg(filmWidth).arg(filmHeight).arg(speed, 0, 'f', 1);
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
            pace.finale(toSpawn);
            if (hurried)
                pace.hurry();
            const double before = pace.at();
            if (fade <= 0)
                pace.step(dt);
            // Too far from the menu's picture: fade to it. Too far from the spawn: the game itself comes next, from any picture.
            const bool enough = seen && pace.tooFar() && toSpawn;
            if (fade > 0 || (seen && pace.tooFar() && !enough))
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
            const bool there = seen && !hasArrived && (enough || fade >= 1 || pace.arrived());
            if (!draw(pace.at(), float(std::min(1., fade)), there))
                return false;
            ++shown;
            if (there)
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
void Film::finale(bool atSpawn) { if (player) player->toSpawn = atSpawn; }

QImage Film::seen() const {
    if (!player)
        return {};
    std::lock_guard<std::mutex> hold(player->lock);
    return player->kept;
}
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
