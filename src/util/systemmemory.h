#ifndef ATW_SYSTEM_MEMORY_H
#define ATW_SYSTEM_MEMORY_H

#ifdef _WIN32
#ifndef NOMINMAX
#define NOMINMAX
#endif
#ifndef WIN32_LEAN_AND_MEAN
#define WIN32_LEAN_AND_MEAN
#endif
#include <windows.h>
#else
#include <unistd.h>
#endif

namespace Atw {

// Physical RAM in bytes, or 0 when it cannot be read.
inline unsigned long long systemMemoryBytes() {
#ifdef _WIN32
    MEMORYSTATUSEX status;
    status.dwLength = sizeof(status);
    return GlobalMemoryStatusEx(&status) ? status.ullTotalPhys : 0ULL;
#else
    long pages = sysconf(_SC_PHYS_PAGES);
    long pageSize = sysconf(_SC_PAGE_SIZE);
    return pages > 0 && pageSize > 0 ? (unsigned long long)pages * (unsigned long long)pageSize : 0ULL;
#endif
}

// Default Java heap (MiB) for a PC with this much RAM. Hypixel play measured a
// ~0.8 GB live set, and the process needs roughly another 1.5-2.5 GB outside
// the heap, so small machines get a small heap instead of swapping. Thresholds
// sit just above 4/8/12 GB because Windows reports slightly less than installed RAM.
inline int recommendedHeapMb(unsigned long long totalBytes) {
    const unsigned long long gib = 1024ULL * 1024ULL * 1024ULL;
    if (totalBytes == 0) return 3072;
    if (totalBytes < 5 * gib) return 1536;
    if (totalBytes < 9 * gib) return 2048;
    if (totalBytes < 13 * gib) return 2560;
    return 3072;
}

// The heap of one start. Java's ZGC, which 26.x runs with, needs more room to work beside the game: with 4 GB instead of 3 the laptop had half as many
// long frames (docs/SPEED_LOG.md). Only while the player has left the memory as we recommend it, and only where the computer has it to spare.
inline int heapMb(int chosen, unsigned long long totalBytes, bool zgc) {
    return zgc && chosen == 3072 && totalBytes >= 13ULL * 1024 * 1024 * 1024 ? 4096 : chosen;
}

} // namespace Atw

#endif // ATW_SYSTEM_MEMORY_H
