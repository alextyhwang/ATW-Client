#include "graphicscard.h"

#ifdef _WIN32
#include <windows.h>
#include <dxgi.h>
#elif defined(__APPLE__)
#include <sys/sysctl.h>
#elif defined(__linux__)
#include <QDir>
#include <QFile>
#include <QLibrary>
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
        DEVMODEW screen{};
        screen.dmSize = sizeof(screen);
        // A rate of 0 or 1 stands for "the usual one".
        if (EnumDisplaySettingsW(nullptr, ENUM_CURRENT_SETTINGS, &screen)) {
            found.screen = double(screen.dmPelsWidth) * screen.dmPelsHeight / 1e6;
            found.rate = screen.dmDisplayFrequency > 1 ? int(screen.dmDisplayFrequency) : 60;
        }
#elif defined(__APPLE__)
        // Apple's chips share the computer's memory, and macOS lets the graphics use about two thirds of it.
        unsigned long long bytes = 0;
        size_t length = sizeof(bytes);
        if (sysctlbyname("hw.memsize", &bytes, &length, nullptr, 0) == 0)
            found.megabytes = int(bytes / 3 * 2 / (1024 * 1024));
#elif defined(__linux__)
        // AMD's driver says how much there is. Intel's cards in the processor have none of their own.
        const QString cards = QStringLiteral("/sys/class/drm/");
        const auto number = [](const QString& path) {
            QFile file(path);
            return file.open(QIODevice::ReadOnly) ? file.readAll().trimmed() : QByteArray();
        };
        for (const QString& name : QDir(cards).entryList({QStringLiteral("card?"), QStringLiteral("card??")}, QDir::Dirs)) {
            const int megabytes = int(number(cards + name + QStringLiteral("/device/mem_info_vram_total")).toLongLong() / (1024 * 1024));
            if (megabytes > found.megabytes) {
                found.megabytes = megabytes;
                found.amd = number(cards + name + QStringLiteral("/device/vendor")) == "0x1002";
            }
        }
        // NVIDIA's own driver answers through its library, which is there with it.
        QLibrary nvidia(QStringLiteral("nvidia-ml"), 1);
        if (QFile::exists(QStringLiteral("/proc/driver/nvidia/version")) && nvidia.load()) {
            struct Memory { unsigned long long total, free, used; } memory{};
            void* device = nullptr;
            const auto start = reinterpret_cast<int (*)()>(nvidia.resolve("nvmlInit_v2"));
            const auto take = reinterpret_cast<int (*)(unsigned, void**)>(nvidia.resolve("nvmlDeviceGetHandleByIndex_v2"));
            const auto ask = reinterpret_cast<int (*)(void*, Memory*)>(nvidia.resolve("nvmlDeviceGetMemoryInfo"));
            if (start && take && ask && start() == 0 && take(0, &device) == 0 && ask(device, &memory) == 0 && int(memory.total / (1024 * 1024)) > found.megabytes) {
                found.megabytes = int(memory.total / (1024 * 1024));
                found.amd = false;
            }
        }
#endif
        return found;
    }();
    return card;
}
