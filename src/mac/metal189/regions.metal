#include <metal_stdlib>
using namespace metal;

struct Corner {
    packed_float3 position;
    uchar4 color;
    packed_float2 uv;
    short2 light;
};
static_assert(sizeof(Corner)==28);
struct Params {
    float4x4 view,projection,uv,light;
    texture2d<float> atlas,lightmap;
    sampler blockFilter,lightFilter;
    float cutoff;
};
struct Out {
    float4 position [[position]];
    float4 color;
    float2 uv,light;
};
vertex Out regionVertex(uint id [[vertex_id]],const device Corner* vertices [[buffer(0)]],
                        constant Params& p [[buffer(1)]]) {
    constexpr uint quad[6]={0,1,2,0,2,3};
    const device Corner& v=vertices[(id/6)*4+quad[id%6]];
    float4 clip=p.projection*(p.view*float4(float3(v.position),1));
    Out o;
    o.position=float4(clip.x,-clip.y,(clip.z+clip.w)*0.5f,clip.w);
    o.uv=(p.uv*float4(float2(v.uv),0,1)).xy;
    o.light=(p.light*float4(float2(v.light),0,1)).xy;
    o.color=float4(v.color)/255.0f;
    return o;
}
fragment float4 regionPixel(Out o [[stage_in]],constant Params& p [[buffer(1)]]) {
    float4 result=p.atlas.sample(p.blockFilter,o.uv)*o.color;
    if (result.a<=p.cutoff) discard_fragment();
    return result*p.lightmap.sample(p.lightFilter,o.light);
}
