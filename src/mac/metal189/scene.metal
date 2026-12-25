#include <metal_stdlib>
using namespace metal;

struct State {
    float4x4 view,projection;
    float4 light[2],diffuse[2],ambient,lightUV,fog,params;
    float4 map[4];
    uint flags,pose,pad[2];
};
enum Flags : uint { Texture=1, Lightmap=2, Lighting=4, Posed=8, Fog=16 };
struct Vertex {
    packed_float4 position;
    packed_float2 uv;
    packed_float4 color;
    packed_float3 normal;
    uint state;
};
struct Tile {
    packed_float3 position;
    uchar4 color;
    packed_float2 uv;
    short2 light;
    uint state;
};
struct Out {
    float4 position [[position]];
    float4 color;
    float2 uv,light;
    float fog;
    uint state [[flat]];
};
float4 clip(float4 p) {
    return float4(p.x,-p.y,(p.z+p.w)*0.5f,p.w);
}

vertex Out world(uint id [[vertex_id]],const device Tile* vertices [[buffer(0)]],
                 const device State* states [[buffer(1)]]) {
    const device Tile& v=vertices[id];
    const device State& s=states[v.state];
    Out o;
    o.state=v.state;
    o.position=clip(s.projection*(s.view*float4(float3(v.position),1)));
    o.uv=v.uv;
    o.light=(float2(v.light)+8.0f)/256.0f;
    o.color=float4(v.color)/255.0f;
    o.fog=1;
    return o;
}

// The compatibility stencil shader receives affine 3x4 matrices. Body poses use angles.
vertex float4 maskPosition(uint id [[vertex_id]],const device Vertex* vertices [[buffer(0)]],
                           const device State* states [[buffer(1)]],const device float4* rows [[buffer(2)]]) {
    const device Vertex& v=vertices[id];
    const device State& s=states[v.state];
    float4 source=v.position;
    uint i=s.pose+uint(source.w);
    float4 p=float4(source.xyz,1);
    float4 world=float4(dot(rows[i],p),dot(rows[i+1],p),dot(rows[i+2],p),1);
    return clip((s.projection*s.view)*world);
}

vertex Out wideLine(uint id [[vertex_id]],const device Vertex* vertices [[buffer(0)]],
                    const device State* states [[buffer(1)]]) {
    const device Vertex& v=vertices[id];
    const device State& s=states[v.state];
    float4 source=v.position;
    float4 here=clip(s.projection*(s.view*float4(source.xyz,1)));
    float4 other=clip(s.projection*(s.view*float4(float3(v.normal),1)));
    float2 size=s.map[0].xy;
    float2 delta=abs((here.xy/here.w-other.xy/other.w)*size);
    float2 axis=delta.x>delta.y?float2(0,1):float2(1,0);
    here.xy+=axis*source.w*s.map[0].z*here.w/size;
    Out o={};
    o.position=here;
    o.color=v.color;
    o.state=v.state;
    return o;
}

static Out fixedBody(uint id,const device Vertex* vertices,const device State* states,const device float4* rows) {
    const device Vertex& v=vertices[id];
    const device State& s=states[v.state];
    float4 source=v.position;
    float3 point=source.xyz,normal=v.normal;
    if (s.flags&Posed) {
        uint i=s.pose+uint(source.w);
        float4 t=rows[i],a=rows[i+1],b=rows[i+2];
        float3 x=float3(a.x*a.z,t.w*a.z,-a.y);
        float3 down=float3(a.x*a.y,t.w*a.y,a.z);
        float3 y=float3(-t.w,a.x,0.0f)*b.x+down*a.w;
        float3 z=float3(t.w,-a.x,0.0f)*a.w+down*b.x;
        float3x3 turn(x,y,z);
        point=turn*point+t.xyz+b.yzw;
        normal=turn*normal;
    }
    Out o;
    o.color=v.color;
    if (s.flags&Lighting) {
        float3 n=normalize((s.view*float4(normal,0)).xyz);
        float3 light=s.ambient.rgb;
        for (uint i=0;i<2;i++) light+=s.diffuse[i].rgb*max(0.0f,dot(n,s.light[i].xyz));
        o.color.rgb=min(o.color.rgb*light,1.0f);
    }
    float4 eye=s.view*float4(point,1);
    o.position=clip(s.projection*eye);
    o.state=v.state;
    o.uv=v.uv;
    o.light=s.lightUV.xy;
    o.fog=abs(eye.z);
    return o;
}

vertex Out fixed(uint id [[vertex_id]],const device Vertex* vertices [[buffer(0)]],
                 const device State* states [[buffer(1)]],const device float4* rows [[buffer(2)]]) { return fixedBody(id,vertices,states,rows); }

fragment float4 surface(Out o [[stage_in]],const device State* states [[buffer(1)]],
                        texture2d<float> tex [[texture(0)]],texture2d<float> light [[texture(1)]],
                        sampler filter0 [[sampler(0)]],sampler filter1 [[sampler(1)]]) {
    const device State& s=states[o.state];
    float4 c=o.color;
    if (s.flags&Texture) c*=tex.sample(filter0,o.uv);
    if (s.flags&Lightmap) c*=light.sample(filter1,o.light);
    if (c.a<=s.params.x) discard_fragment();
    if (s.flags&Fog) c.rgb=mix(s.fog.rgb,c.rgb,saturate((s.params.z-o.fog)/(s.params.z-s.params.y)));
    return c;
}
fragment float4 ground(Out o [[stage_in]],const device State* states [[buffer(1)]],
                       texture2d<float> tex [[texture(0)]],texture2d<float> light [[texture(1)]],
                       sampler filter0 [[sampler(0)]],sampler filter1 [[sampler(1)]]) {
    float4 c=tex.sample(filter0,o.uv)*o.color;
    if (c.a<=states[o.state].params.x) discard_fragment();
    return c*light.sample(filter1,o.light);
}

vertex float4 full(uint id [[vertex_id]]) {
    return float4(id==2?3.0f:-1.0f,id==1?3.0f:-1.0f,1,1);
}
fragment float4 clearColor(constant float4& value [[buffer(0)]]) { return value; }
fragment float4 copyColor(float4 p [[position]],texture2d<float,access::read> source [[texture(0)]],
                          constant float4& modulate [[buffer(0)]]) {
    return source.read(uint2(p.xy))*modulate;
}
fragment float4 history(float4 p [[position]],texture2d<float,access::read> source [[texture(0)]],
                        texture2d<float,access::read> previous [[texture(1)]],constant float4& fade [[buffer(0)]]) {
    float4 c=source.read(uint2(p.xy)),prev=previous.read(uint2(p.xy));
    return float4(mix(c.rgb,prev.rgb,fade.x),1.0f);
}

fragment float4 groundSolid(Out o [[stage_in]],texture2d<float> tex [[texture(0)]],texture2d<float> light [[texture(1)]],
                            sampler filter0 [[sampler(0)]],sampler filter1 [[sampler(1)]]) {
    return tex.sample(filter0,o.uv)*o.color*light.sample(filter1,o.light);
}

constant bool hasTexture [[function_constant(0)]]; constant bool hasLight [[function_constant(1)]]; constant bool hasFog [[function_constant(2)]]; constant bool hasTest [[function_constant(3)]];
fragment float4 surfaceLean(Out o [[stage_in]],const device State* states [[buffer(1)]],
                        texture2d<float> tex [[texture(0),function_constant(hasTexture)]],texture2d<float> light [[texture(1),function_constant(hasLight)]],
                        sampler filter0 [[sampler(0)]],sampler filter1 [[sampler(1)]]) {
    float4 c=o.color;
    if (hasTexture) c*=tex.sample(filter0,o.uv);
    if (hasLight) c*=light.sample(filter1,o.light);
    if (hasTest && c.a<=states[o.state].params.x) discard_fragment();
    if (hasFog) { const device State& s=states[o.state]; c.rgb=mix(s.fog.rgb,c.rgb,saturate((s.params.z-o.fog)/(s.params.z-s.params.y))); }
    return c;
}

// Sky after the ground: at the far end of the depth, so that only what nothing covers is worked out.
vertex Out fixedFar(uint id [[vertex_id]],const device Vertex* vertices [[buffer(0)]],const device State* states [[buffer(1)]],const device float4* rows [[buffer(2)]]) {
    Out o=fixedBody(id,vertices,states,rows); o.position.z=o.position.w; return o;
}
// The motion trail without a pass of its own: the picture so far is still in the tile.
struct Trail { float4 picture [[color(0)]]; float4 history [[color(1)]]; };
fragment Trail trailTile(float4 p [[position]],float4 now [[color(0)]],texture2d<float,access::read> previous [[texture(1)]],constant float4& fade [[buffer(0)]]) {
    float4 c=float4(mix(now.rgb,previous.read(uint2(p.xy)).rgb,fade.x),1); return {c,c};
}

// The build appends the shared angled map function in Metal syntax here.
