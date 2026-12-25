#pragma once
#include "native.h"
#include <map>

// Prepared frames. Geometry, textures and draw state have no dependencies on the replay context.
namespace metal {
struct Tile {
    float x,y,z;
    uint8_t color[4];
    float u,v;
    int16_t light[2];
    uint32_t state;
};
static_assert(sizeof(Tile)==32);
struct Vertex {
    float x=0,y=0,z=0,part=0,u=0,v=0;
    float r=1,g=1,b=1,a=1,nx=0,ny=0,nz=0;
    uint32_t state=0;
};
static_assert(sizeof(Vertex)==56);
struct State {
    Mat view,projection;
    Vec light[2],diffuse[2],ambient,lightUV,fog,params;
    Vec map[4];
    uint32_t flags, pose, pad[2];
};
static_assert(sizeof(State)==336);

enum Flags : unsigned { Texture=1, Lightmap=2, Lighting=4, Posed=8, Fog=16, VertexColor=32 };
enum class Mode { Fixed, Terrain, Mask, Clear, Trail, Copy, Map, Lines };
struct Pipeline {
    Mode mode=Mode::Fixed;
    unsigned src=0,dst=0,sa=0,da=0,mask=15;
    auto operator<=>(const Pipeline&) const = default;
};
struct ZState {
    unsigned depth=0;
    bool write=false;
    unsigned stencil=0,op=0;
    auto operator<=>(const ZState&) const = default;
};
struct Draw {
    Pipeline pipeline;
    ZState z;
    unsigned target=0, tex[2]{}, samplers[2]{};
    unsigned first=0,count=0,front=0,back=0;
    unsigned scissor[4]{};
    bool cull=false;
    float bias=0,slope=0;
    Vec clear{};
    unsigned call=0;
};
struct Scene {
    unsigned width,height,output=0;
    std::map<unsigned,std::vector<Image>> textures;
    std::vector<Draw> draws;
    std::vector<State> states;
    std::vector<Vec> poses;
    std::vector<Vertex> vertices;
    std::vector<Tile> tiles;
    std::vector<uint32_t> indices;
};
void render(const Scene& scene,const char* shader,const char* path,unsigned iterations);
}
