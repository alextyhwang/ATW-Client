#pragma once

#include <algorithm>
#include <cstdint>
#include <cstdio>
#include <cstring>
#include <string_view>
#include <vector>
#include "glapi.h"

namespace trace {
struct Entry {
    std::string_view name;
    unsigned count, pointers;
};
constexpr Entry entries[] = {
    {"swap", 0, 0},
#define ENTRY(i, name, count, mask) {#name, count, mask},
#include "entries.inc"
#undef ENTRY
};
constexpr unsigned functions = sizeof entries / sizeof *entries;
constexpr uint32_t magic = 0x41545731;
constexpr size_t maxChunk = 256 << 20;
struct Header {
    uint32_t size;
    uint16_t op, missing;
    uint64_t result;
};
struct Blob { uint32_t index, size; };
enum { position = 32, normal, color, tex0, attribute = tex0 + 8, arrayEnd = attribute + 16, mapped = arrayEnd, source };
constexpr size_t aligned(size_t n) { return (n + 7) & ~size_t(7); }

template<class T> uint64_t bits(T value) {
    static_assert(sizeof(T) <= 8);
    uint64_t word = 0;
    memcpy(&word, &value, sizeof value);
    return word;
}

template<class T> T unpack(uint64_t word) {
    T value;
    memcpy(&value, &word, sizeof value);
    return value;
}

inline std::string_view base(std::string_view n) {
    for (auto suffix : {"ARB", "EXT"}) if (n.ends_with(suffix)) n.remove_suffix(3);
    return n;
}

// Texture transfer sizes and vertex component sizes. Unknown layouts invalidate the call.
inline int bytes(GLenum type) {
    switch (type) {
        case GL_BYTE: case GL_UNSIGNED_BYTE: return 1;
        case GL_SHORT: case GL_UNSIGNED_SHORT: case GL_HALF_FLOAT: return 2;
        case GL_INT: case GL_UNSIGNED_INT: case GL_FLOAT: return 4;
        case GL_DOUBLE: return 8;
        default: return 0;
    }
}

inline int pixel(GLenum format, GLenum type) {
    switch (type) {
        case GL_UNSIGNED_INT_8_8_8_8: case GL_UNSIGNED_INT_8_8_8_8_REV:
        case GL_UNSIGNED_INT_24_8: case GL_UNSIGNED_INT_10_10_10_2: return 4;
        case GL_UNSIGNED_SHORT_5_6_5: case GL_UNSIGNED_SHORT_4_4_4_4: case GL_UNSIGNED_SHORT_5_5_5_1: return 2;
    }
    int b = bytes(type);
    switch (format) {
        case GL_RED: case GL_ALPHA: case GL_LUMINANCE: case GL_DEPTH_COMPONENT: case GL_STENCIL_INDEX: return b;
        case GL_RG: case GL_LUMINANCE_ALPHA: return b * 2;
        case GL_RGB: case GL_BGR: return b * 3;
        case GL_RGBA: case GL_BGRA: return b * 4;
        default: return 0;
    }
}
} // namespace trace
