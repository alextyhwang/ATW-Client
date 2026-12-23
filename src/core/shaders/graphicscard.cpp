#include "graphicscard.h"

#ifdef _WIN32
#include <windows.h>
#include <dxgi.h>
#endif

#ifdef _WIN32
// MinGW 8 has neither of these.
constexpr UINT kSoftware = 2;       // DXGI_ADAPTER_FLAG_SOFTWARE
const IID kFactory1 = {0x770aae78, 0xf26f, 0x4dba, {0xa8, 0x29, 0x25, 0x3c, 0x83, 0xd1, 0xb3, 0x87}};     // IID_IDXGIFactory1
#endif

const GraphicsCard& GraphicsCard::best() {
    static const GraphicsCard card = [] {
        GraphicsCard found;
#ifdef _WIN32
        // Loaded by hand, so that a computer without it still starts the launcher.
        const HMODULE library = LoadLibraryW(L"dxgi.dll");
        using Create = HRESULT(WINAPI*)(REFIID, void**);
        const auto create = library ? reinterpret_cast<Create>(reinterpret_cast<void*>(GetProcAddress(library, "CreateDXGIFactory1"))) : nullptr;
        IDXGIFactory1* factory = nullptr;
        if (create && SUCCEEDED(create(kFactory1, reinterpret_cast<void**>(&factory)))) {
            IDXGIAdapter1* adapter = nullptr;
            for (UINT i = 0; factory->EnumAdapters1(i, &adapter) == S_OK; ++i) {
                DXGI_ADAPTER_DESC1 about{};
                if (SUCCEEDED(adapter->GetDesc1(&about)) && !(about.Flags & kSoftware)) {
                    const int megabytes = int(about.DedicatedVideoMemory / (1024 * 1024));
                    if (megabytes > found.megabytes) {
                        found.megabytes = megabytes;
                        found.amd = about.VendorId == 0x1002;
                    }
                }
                adapter->Release();
            }
            factory->Release();
        }
#endif
        return found;
    }();
    return card;
}
