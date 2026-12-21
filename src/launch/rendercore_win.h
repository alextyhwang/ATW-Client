#pragma once

#include <windows.h>
#include <processtopologyapi.h>
#include <tlhelp32.h>
#include <QSettings>
#include <cstddef>
#include <cwchar>
#include <memory>
#include <vector>

namespace RenderCore {
constexpr int clientPending = -2;
constexpr DWORD_PTR all = 0xffff;
constexpr DWORD_PTR client = 1u << 6;

// This layout has only been measured on the single-CCD 7800X3D. Discover
// CPU 6's sibling from the OS instead of assuming adjacent SMT numbering.
inline DWORD_PTR measuredCore() {
    const QSettings cpu(QStringLiteral("HKEY_LOCAL_MACHINE\\HARDWARE\\DESCRIPTION\\System\\CentralProcessor\\0"),
                        QSettings::NativeFormat);
    if (cpu.value(QStringLiteral("ProcessorNameString")).toString().simplified()
            != QStringLiteral("AMD Ryzen 7 7800X3D 8-Core Processor"))
        return 0;
    alignas(SYSTEM_LOGICAL_PROCESSOR_INFORMATION_EX) unsigned char data[2048];
    DWORD bytes = sizeof(data);
    if (!GetLogicalProcessorInformationEx(RelationProcessorCore,
            reinterpret_cast<PSYSTEM_LOGICAL_PROCESSOR_INFORMATION_EX>(data), &bytes))
        return 0;
    DWORD_PTR found = 0, occupied = 0;
    constexpr size_t minimum = offsetof(SYSTEM_LOGICAL_PROCESSOR_INFORMATION_EX, Processor)
                               + sizeof(PROCESSOR_RELATIONSHIP);
    for (DWORD offset = 0; offset < bytes;) {
        if (bytes - offset < minimum)
            return 0;
        const auto entry = reinterpret_cast<PSYSTEM_LOGICAL_PROCESSOR_INFORMATION_EX>(data + offset);
        const auto& core = entry->Processor;
        if (entry->Size < minimum || entry->Size > bytes - offset || entry->Relationship != RelationProcessorCore
                || core.GroupCount != 1 || core.GroupMask[0].Group != 0 || !(core.Flags & LTP_PC_SMT))
            return 0;
        const DWORD_PTR mask = core.GroupMask[0].Mask;
        const DWORD_PTR other = mask & (mask - 1);
        if (!other || (other & (other - 1)) || (mask & occupied))
            return 0;
        if (mask & client)
            found = mask;
        occupied |= mask;
        offset += entry->Size;
    }
    return occupied == all ? found : 0;
}

// Dynamic lookup keeps the launcher loadable on older versions of Windows.
using CpuSets = BOOL (WINAPI *)(HANDLE, PULONG, ULONG, PULONG);
using Description = HRESULT (WINAPI *)(HANDLE, PWSTR*);
using Handle = std::unique_ptr<void, decltype(&CloseHandle)>;

inline bool unrestricted(CpuSets query, HANDLE handle) {
    ULONG count = 0;
    return query && query(handle, nullptr, 0, &count) && count == 0;
}

inline int apply(HANDLE game, DWORD_PTR core) {
    const auto kernel = GetModuleHandleW(L"kernel32.dll");
    const auto processSets = reinterpret_cast<CpuSets>(GetProcAddress(kernel, "GetProcessDefaultCpuSets"));
    const auto threadSets = reinterpret_cast<CpuSets>(GetProcAddress(kernel, "GetThreadSelectedCpuSets"));
    const auto description = reinterpret_cast<Description>(GetProcAddress(kernel, "GetThreadDescription"));
    DWORD_PTR allowed = 0, system = 0;
    const DWORD pid = GetProcessId(game);
    if (!pid || !description || !threadSets || WaitForSingleObject(game, 0) != WAIT_TIMEOUT
            || !GetProcessAffinityMask(game, &allowed, &system) || allowed != all || system != all
            || !unrestricted(processSets, game))
        return -1;

    const HANDLE raw = CreateToolhelp32Snapshot(TH32CS_SNAPTHREAD, 0);
    if (raw == INVALID_HANDLE_VALUE)
        return -1;
    Handle snapshot(raw, CloseHandle), renderer(nullptr, CloseHandle);
    std::vector<Handle> workers;
    THREADENTRY32 entry{};
    entry.dwSize = sizeof(entry);
    if (!Thread32First(snapshot.get(), &entry))
        return -1;
    do {
        if (entry.th32OwnerProcessID != pid)
            continue;
        Handle thread(OpenThread(THREAD_QUERY_INFORMATION | THREAD_SET_INFORMATION,
                                 FALSE, entry.th32ThreadID), CloseHandle);
        if (!thread || GetProcessIdOfThread(thread.get()) != pid)
            continue;
        PWSTR name = nullptr;
        if (FAILED(description(thread.get(), &name)))
            continue;
        const bool isClient = name && std::wcscmp(name, L"Client thread") == 0;
        LocalFree(name);
        GROUP_AFFINITY group{};
        if (!GetThreadGroupAffinity(thread.get(), &group) || group.Group != 0
                || !unrestricted(threadSets, thread.get()))
            continue;
        if (isClient) {
            if (renderer || (group.Mask != all && group.Mask != client))
                return -1;
            renderer = std::move(thread);
        } else if (group.Mask == all) {
            workers.push_back(std::move(thread));
        }
    } while (Thread32Next(snapshot.get(), &entry));

    if (!renderer)
        return clientPending;
    if (WaitForSingleObject(game, 0) != WAIT_TIMEOUT
            || !SetThreadAffinityMask(renderer.get(), client))
        return -1;
    int moved = 0;
    for (const auto& worker : workers)
        if (SetThreadAffinityMask(worker.get(), all & ~core))
            ++moved;
    return moved;
}
}
