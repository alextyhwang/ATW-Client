#include <metal_stdlib>
using namespace metal;

// The position and UV are inside a tightly packed 36-byte legacy vertex. Read through scalar
// storage so the next vertex has no implicit 16-byte alignment.
struct Pose {
    float4x4 view, projection;
    float4 rows[36];
    float4 light[2], diffuse[2], ambient, tint, lightUV;
    uint mesh, skin;
    float cutoff, pad;
};
struct Out {
    float4 position [[position]];
    float2 uv;
    float4 color;
    float2 lightUV;
    uint skin [[flat]];
    float cutoff [[flat]];
};

vertex Out body(uint vid [[vertex_id]], uint iid [[instance_id]],
                const device float* vertices [[buffer(0)]], const device Pose* actors [[buffer(1)]]) {
    const device Pose& p=actors[iid];
    const device float* v=vertices+(p.mesh+vid)*9;
    uint i=uint(v[3]);
    float4 t=p.rows[i], a=p.rows[i+1], b=p.rows[i+2];
    float3 x=float3(a.x*a.z,t.w*a.z,-a.y);
    float3 down=float3(a.x*a.y,t.w*a.y,a.z);
    float3 y=float3(-t.w,a.x,0.0f)*b.x+down*a.w;
    float3 z=float3(t.w,-a.x,0.0f)*a.w+down*b.x;
    float3x3 turn(x,y,z);
    float4 pos=float4(turn*float3(v[0],v[1],v[2])+t.xyz+b.yzw,1);
    float3 n=normalize((p.view*float4(turn*float3(v[6],v[7],v[8]),0)).xyz);
    float3 light=p.ambient.xyz;
    for (uint l=0;l<2;l++) light+=p.diffuse[l].xyz*max(0.0f,dot(n,p.light[l].xyz));
    float4 clip=p.projection*p.view*pos;
    clip.y=-clip.y;
    clip.z=(clip.z+clip.w)*0.5f;
    Out o;
    o.position=clip;
    o.color=float4(min(p.tint.rgb*light,1.0f),p.tint.a);
    o.uv=float2(v[4],v[5]);
    o.lightUV=p.lightUV.xy;
    o.skin=p.skin;
    o.cutoff=p.cutoff;
    return o;
}
fragment float4 shade(Out o [[stage_in]], texture2d_array<float> skin [[texture(0)]],
                      texture2d<float> light [[texture(1)]]) {
    constexpr sampler nearestFilter(coord::normalized, address::repeat, filter::nearest);
    constexpr sampler linearFilter(coord::normalized, address::clamp_to_edge, filter::linear);
    float4 color=skin.sample(nearestFilter,o.uv,o.skin)*o.color*light.sample(linearFilter,o.lightUV);
    if (color.a<=o.cutoff) discard_fragment();
    return color;
}
