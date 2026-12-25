#pragma once
#include <simd/simd.h>
#include <vector>
#include <cstdint>

namespace metal {
using Vec = simd_float4;
using Mat = simd_float4x4;

struct PartVertex {
    float x,y,z,part,u,v,nx,ny,nz;
};
static_assert(sizeof(PartVertex)==36);

struct Pose {
    Mat view, projection;
    Vec rows[36];
    Vec light[2], diffuse[2], ambient, tint, lightUV;
    uint32_t mesh, skin;
    float cutoff, pad;
};
static_assert(sizeof(Pose)==832);

struct Image {
    unsigned width, height;
    std::vector<uint8_t> pixels;
};
struct Crowd {
    unsigned width,height;
    float slope, bias;
    std::vector<Pose> poses;
    std::vector<PartVertex> vertices;
    Image light;
    std::vector<Image> skins;
};
void draw(const Crowd& crowd, const char* shader, const char* path, unsigned repeats);
} // namespace metal
