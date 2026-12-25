#include "gl/context.h"
#include "gl/objects.h"
#include "gl/texture.h"
#include "mtl/device.h"
#include <Metal/Metal.h>
#include <algorithm>
#include <cstring>
#include <mutex>

namespace {
static const char* atwCrowdShader = R"msl(#include <metal_stdlib>
using namespace metal;

struct Params {
    float4x4 view, projection;
    float4 fogColor;
    float4 lamps[2], diffuse[2], ambient, flash, right, down;
    float fogStart, fogEnd, density;
    uint fogMode, count, round, pad0, pad1;
    texture2d<float> atlas, light;
    depth2d<float,access::read> depth;
};
struct Box {
    packed_float4 row[3];
    ushort2 place, origin;
    uchar4 size;
    ushort2 scale;
    uchar4 color, marks, hidden;
};
struct Corner {
    packed_float3 corner;
    packed_float4 coef;
    packed_float3 normal;
    packed_float2 inset;
};
struct Glyph {
    packed_float2 point,uv;
    uchar4 color;
    ushort label,kind;
};
static_assert(sizeof(Box)==76 && sizeof(Corner)==48 && sizeof(Glyph)==24);
constexpr sampler linearLight(filter::linear,address::clamp_to_edge);
constexpr sampler nearest(filter::nearest,address::clamp_to_edge);
constexpr uint order[6]={0,1,2,0,2,3};

float4 project(float4 clip) { return float4(clip.x,-clip.y,(clip.z+clip.w)*0.5f,clip.w); }
float distanceToEye(float4 eye,constant Params& p) { return p.round?length(eye.xyz):abs(eye.z); }
float3 fog(float3 c,float away,constant Params& p) {
    if (!p.fogMode) return c;
    float x=away*p.density;
    float left=p.fogMode==9729 ? (p.fogEnd-away)/(p.fogEnd-p.fogStart) : exp(p.fogMode==2049?-x*x:-x);
    return mix(p.fogColor.rgb,c,saturate(left));
}
float4 stand(const device Box& b,float3 xyz) {
    float4 c=float4(xyz,1);
    return float4(dot(float4(b.row[0]),c),dot(float4(b.row[1]),c),dot(float4(b.row[2]),c),1);
}
struct BoxOut {
    float4 position [[position]];
    float2 uv,depth;
    float4 color,hidden;
    float3 brightness;
    float away;
    uint flags [[flat]];
    float flash [[flat]];
};

vertex BoxOut boxVertex(uint vid [[vertex_id]],uint iid [[instance_id]],
                        const device Box* boxes [[buffer(0)]],constant Params& p [[buffer(1)]],
                        const device Corner* mesh [[buffer(2)]]) {
    const device Box& b=boxes[iid];
    const device Corner& v=mesh[vid/6*4+order[vid%6]];
    float4 world=stand(b,v.corner),eye=p.view*world;
    float4 clip=p.projection*eye;
    BoxOut o;
    o.depth=clip.zw;
    o.flags=b.marks.w;
    clip.z-=(o.flags&1?0.13113f:0.0f)*clip.w; clip.z-=float(b.size.w)*4e-7f*clip.w;
    o.position=project(clip);
    float3 normal=v.normal;
    float3 n=normalize((p.view*float4(dot(float4(b.row[0]).xyz,normal),
        dot(float4(b.row[1]).xyz,normal),dot(float4(b.row[2]).xyz,normal),0)).xyz);
    float3 lamps=p.ambient.rgb;
    for (uint j=0;j<2;j++) lamps+=p.diffuse[j].rgb*max(0.0f,dot(n,p.lamps[j].xyz));
    float4 tint=float4(b.color)/255.0f;
    o.color=float4(min(tint.rgb*lamps,1.0f),tint.a);
    float4 coef=v.coef;
    float3 size=float3(b.size.xyz);
    float2 uv=float2(b.origin)+float2(dot(coef.xy,size.zx),dot(coef.zw,size.zy));
    o.uv=(float2(b.place)+uv*float2(b.scale)/256.0f+float2(v.inset)*0.02f)/
        float2(p.atlas.get_width(),p.atlas.get_height());
    o.brightness=light.sample(lightSampler,(float2(b.marks.xy)+8.0f)/256.0f,level(0)).rgb;
    o.flash=b.marks.z/255.0f;
    o.hidden=float4(b.hidden)/255.0f;
    o.away=distanceToEye(eye,p);
    return o;
}
fragment float4 boxPixel(BoxOut o [[stage_in]],constant Params& p [[buffer(1)]], texture2d<float> atlas [[texture(0)]], texture2d<float> light [[texture(1)]], depth2d<float,access::read> depth [[texture(2)]], sampler atlasSampler [[sampler(0)]], sampler lightSampler [[sampler(1)]]) {
    float4 c=atlas.sample(atlasSampler,o.uv)*o.color;
    if (c.a<=0.1f) discard_fragment();
    c.rgb=fog(mix(c.rgb,p.flash.rgb,p.flash.a*o.flash)*o.brightness,o.away,p);
    if (o.hidden.a>0 && o.depth.x/o.depth.y*0.5f+0.5f>depth.read(uint2(o.position.xy)))
        c.rgb=mix(c.rgb,o.hidden.rgb*o.brightness,o.hidden.a);
    if (o.flags&2) c.a=1;
    return c;
}

struct OutlineOut {
    float4 position [[position]];
    float4 color;
    float2 depth;
    float away;
    uint compare [[flat]];
};
vertex OutlineOut outlineVertex(uint vid [[vertex_id]],uint iid [[instance_id]],
                                const device Box* boxes [[buffer(0)]],constant Params& p [[buffer(1)]],
                                const device Corner* mesh [[buffer(2)]]) {
    bool others=iid>=p.count;
    const device Box& b=boxes[others?iid-p.count:iid];
    float4 eye=p.view*stand(b,mesh[vid/6*4+order[vid%6]].corner);
    float4 clip=p.projection*eye;
    OutlineOut o;
    o.depth=clip.zw;
    bool always=b.marks.w>=4;
    float3 middle=as_type<float3>(uint3(as_type<uint>(b.place),as_type<uint>(b.origin),as_type<uint>(b.size)));
    float z=(p.view*float4(middle,1)).z;
    float4 plane=p.projection*float4(0,0,others?min(z+1.0f,-0.06f):z-1.0f,1);
    clip.z=(always?-0.999f:max(-0.999f,plane.z/plane.w-0.13113f))*clip.w;
    o.position=project(clip);
    o.color=float4(b.color)/255.0f;
    o.color.rgb*=light.sample(lightSampler,(float2(b.marks.xy)+8.0f)/256.0f,level(0)).rgb;
    o.compare=!always&&!others;
    o.away=distanceToEye(eye,p);
    return o;
}
fragment float4 outlinePixel(OutlineOut o [[stage_in]],constant Params& p [[buffer(1)]], depth2d<float,access::read> depth [[texture(2)]]) {
    if (o.compare && o.depth.x/o.depth.y*0.5f+0.5f<=depth.read(uint2(o.position.xy))) discard_fragment();
    return float4(fog(o.color.rgb,o.away,p),o.color.a);
}

vertex float4 clearStencil(uint i [[vertex_id]]) {
    return float4(i==2?3.0f:-1.0f,i==1?3.0f:-1.0f,1,1);
}

struct LabelOut {
    float4 position [[position]];
    float4 color;
    float2 uv;
    float away;
    uint letter [[flat]];
};
vertex LabelOut labelVertex(uint vid [[vertex_id]],uint pass [[instance_id]],
                            const device float4* places [[buffer(0)]],constant Params& p [[buffer(1)]],
                            const device Glyph* glyphs [[buffer(2)]]) {
    const device Glyph& v=glyphs[vid/6*4+order[vid%6]];
    uint kind=v.kind&15;
    bool faint=pass==0;
    LabelOut o={};
    o.position=float4(0,0,-1,1);
    if (v.label>=p.count || (faint?kind>=8:kind==0)) return o;
    float4 place=places[v.label];
    if (place.w<0) return o;
    float rise=(float(v.kind>>4)-2048.0f)/256.0f;
    float3 world=place.xyz+p.right.xyz*v.point.x+p.down.xyz*v.point.y;
    if (!faint) world+=cross(p.right.xyz,p.down.xyz)*(rise/length(p.right.xyz));
    float4 eye=p.view*float4(world,1);
    float4 clip=p.projection*eye;
    if (!faint && (kind&4)) clip.z+=0.000002f*clip.w;
    o.position=project(clip);
    o.away=distanceToEye(eye,p);
    uint light=uint(place.w);
    float2 uv=(float2(light>>4,light&15)+0.5f)/16.0f;
    o.color=float4(v.color)/255.0f;
    o.color.rgb*=p.light.sample(linearLight,uv,level(0)).rgb;
    if (!faint) o.color.a=1;
    o.letter=(kind&3)==1;
    o.uv=v.uv;
    return o;
}
fragment float4 labelPixel(LabelOut o [[stage_in]],constant Params& p [[buffer(1)]]) {
    float4 c=o.color;
    if (o.letter) c*=p.atlas.sample(nearest,o.uv);
    if (c.a<=0.1f) discard_fragment();
    return float4(fog(c.rgb,o.away,p),c.a);
})msl";
struct CrowdParams {
    float view[16], projection[16], fogColor[4];
    float lamps[8], diffuse[8], ambient[4], flash[4], right[4], down[4];
    float fogStart, fogEnd, density;
    uint32_t fogMode,count,round,pad0,pad1;
};
static_assert(sizeof(CrowdParams)==304);
struct CrowdCache {
    id<MTLDevice> device=nil; id<MTLLibrary> library=nil; id<MTLRenderPipelineState> body=nil; id<MTL4ArgumentTable> table=nil;
    id<MTLBuffer> mesh=nil; id<MTLRenderPipelineState> last=nil;
    MTLPixelFormat color=MTLPixelFormatInvalid,depth=MTLPixelFormatInvalid,stencil=MTLPixelFormatInvalid;
    bool failed=false;
    void reset(Context* ctx) {
        if (device==ctx->dev->mtl) return;
        device=ctx->dev->mtl; library=nil;body=nil;mesh=nil;table=nil;failed=false;
    }
    id<MTLRenderPipelineState> pipeline(Context* ctx) {
        reset(ctx); if(failed || !ctx->curPass.color[0].tex || !ctx->curPass.depth.tex) return nil;
        auto c=ctx->curPass.color[0].tex.pixelFormat,d=ctx->curPass.depth.tex.pixelFormat,s=ctx->curPass.stencil.tex.pixelFormat;
        if(body && (c!=color || d!=depth || s!=stencil)) body=nil;
        color=c;depth=d;stencil=s;
        NSError* error=nil;
        if(!library) {
            auto o=[MTLCompileOptions new]; o.mathMode=MTLMathModeSafe;
            library=[device newLibraryWithSource:[NSString stringWithUTF8String:atwCrowdShader] options:o error:&error];
        }
        if(!body && library) {
            auto p=[MTLRenderPipelineDescriptor new];
            p.vertexFunction=[library newFunctionWithName:@"boxVertex"];
            p.fragmentFunction=[library newFunctionWithName:@"boxPixel"];
            auto a=p.colorAttachments[0]; a.pixelFormat=c; a.blendingEnabled=YES;
            a.sourceRGBBlendFactor=a.sourceAlphaBlendFactor=MTLBlendFactorSourceAlpha;
            a.destinationRGBBlendFactor=a.destinationAlphaBlendFactor=MTLBlendFactorOneMinusSourceAlpha;
            p.depthAttachmentPixelFormat=d; p.stencilAttachmentPixelFormat=s;
            body=[device newRenderPipelineStateWithDescriptor:p error:&error];
        }
        if(!body) { failed=true; fprintf(stderr,"ATW crowd pipeline: %s\n",error.localizedDescription.UTF8String ?: "failed"); }
        return body;
    }
    id<MTLBuffer> geometry(Context* ctx) {
        reset(ctx); if(mesh) return mesh;
        mesh=ctx->dev->newBuffer(sizeof(float)*288);
        return mesh;
    }
};
thread_local CrowdCache crowdCache;
}
extern "C" __attribute__((visibility("default"))) bool atwMetalBatch(const void* hptr,size_t hc,const void* dptr,size_t dc) {
    MGL_CTX_RET(false);
    if(!hptr || !dptr || hc<256 || dc<256) return false;
    const uint8_t* h=(const uint8_t*)hptr; const uint8_t* data=(const uint8_t*)dptr;
    uint32_t layout,offset,count,atlasName,lightName;
    memcpy(&layout,h,4);memcpy(&offset,h+4,4);memcpy(&count,h+8,4);memcpy(&atlasName,h+12,4);memcpy(&lightName,h+16,4);
    if(layout!=0x02010001u || !count || offset<256 || offset>dc || uint64_t(offset)+uint64_t(count)*76>dc) return false;
    if(ctx->program || ctx->pipeline || ctx->rasterizerDiscard || ctx->stencilTest || ctx->cullFace ||
       !ctx->drawFb || ctx->curPass.samples!=1 || !ctx->curPass.color[0].tex || !ctx->curPass.depth.tex) return false;
    Texture* atlas=ctx->share->textures.get(atlasName),*light=ctx->share->textures.get(lightName);
    if(!atlas || !light || !atlas->mtl || !light->mtl) return false;
    bool ac=false,lc=false; __unsafe_unretained id<MTLTexture> av=nil,lv=nil;
    textureSamplingViewInto(ctx,atlas,GL_TEXTURE_2D,false,&ac,&av);
    textureSamplingViewInto(ctx,light,GL_TEXTURE_2D,false,&lc,&lv);
    if(!av || !lv || !ac || !lc) return false;
    __unsafe_unretained id<MTLSamplerState> as=nil,ls=nil; MTLResourceID ar,lr;
    samplerStateInto(atlas->sampler,false,&as,&ar); samplerStateInto(light->sampler,false,&ls,&lr);
    if(!as || !ls) return false;
    auto pso=crowdCache.pipeline(ctx); if(!pso) return false;
    auto encoder=ctx->renderEncoder(); if(!encoder || ctx->renderEnc!=encoder) return false;
    auto box=ctx->upload(size_t(count)*76,16), params=ctx->upload(sizeof(CrowdParams),16);
    if(!box.cpu || !params.cpu) return false;
    memcpy(box.cpu,data+offset,size_t(count)*76);
    CrowdParams p{};
    memcpy(p.view,h+64,64);memcpy(p.projection,h+128,64);memcpy(p.fogColor,h+192,16);
    memcpy(p.lamps,data+0,32);memcpy(p.diffuse,data+32,32);memcpy(p.ambient,data+64,16);memcpy(p.flash,data+80,16);
    p.fogStart=*(float*)(h+40);p.fogEnd=*(float*)(h+44);p.density=*(float*)(h+48);
    p.fogMode=*(uint32_t*)(h+20);p.count=count;p.round=0;
    
    memcpy(params.cpu,&p,sizeof p);
    auto mesh=crowdCache.geometry(ctx); if(!mesh) return false;
    // Shape.mesh() packed in the first 24 corners, generated in the build helper.
    static std::once_flag once;
    std::call_once(once,[&] {
        float* out=(float*)mesh.contents;
        const float cube[] = { 1.00000000f,0.00000000f,1.00000000f,2.00000000f,1.00000000f,1.00000000f,0.00000000f,1.00000000f,0.00000000f,0.00000000f,-1.00000000f,1.00000000f,1.00000000f,0.00000000f,0.00000000f,1.00000000f,1.00000000f,1.00000000f,0.00000000f,1.00000000f,0.00000000f,0.00000000f,1.00000000f,1.00000000f,1.00000000f,1.00000000f,0.00000000f,1.00000000f,1.00000000f,1.00000000f,1.00000000f,1.00000000f,0.00000000f,0.00000000f,1.00000000f,-1.00000000f,1.00000000f,1.00000000f,1.00000000f,2.00000000f,1.00000000f,1.00000000f,1.00000000f,1.00000000f,0.00000000f,0.00000000f,-1.00000000f,-1.00000000f,0.00000000f,0.00000000f,0.00000000f,1.00000000f,0.00000000f,1.00000000f,0.00000000f,-1.00000000f,0.00000000f,0.00000000f,-1.00000000f,1.00000000f,0.00000000f,0.00000000f,1.00000000f,0.00000000f,0.00000000f,1.00000000f,0.00000000f,-1.00000000f,0.00000000f,0.00000000f,1.00000000f,1.00000000f,0.00000000f,1.00000000f,1.00000000f,0.00000000f,0.00000000f,1.00000000f,1.00000000f,-1.00000000f,0.00000000f,0.00000000f,1.00000000f,-1.00000000f,0.00000000f,1.00000000f,0.00000000f,1.00000000f,0.00000000f,1.00000000f,1.00000000f,-1.00000000f,0.00000000f,0.00000000f,-1.00000000f,-1.00000000f,1.00000000f,0.00000000f,1.00000000f,1.00000000f,1.00000000f,0.00000000f,0.00000000f,0.00000000f,-1.00000000f,0.00000000f,-1.00000000f,1.00000000f,0.00000000f,0.00000000f,1.00000000f,1.00000000f,0.00000000f,0.00000000f,0.00000000f,0.00000000f,-1.00000000f,0.00000000f,1.00000000f,1.00000000f,0.00000000f,0.00000000f,0.00000000f,1.00000000f,0.00000000f,1.00000000f,0.00000000f,0.00000000f,-1.00000000f,0.00000000f,1.00000000f,-1.00000000f,1.00000000f,0.00000000f,0.00000000f,1.00000000f,1.00000000f,1.00000000f,0.00000000f,0.00000000f,-1.00000000f,0.00000000f,-1.00000000f,-1.00000000f,1.00000000f,1.00000000f,0.00000000f,1.00000000f,2.00000000f,1.00000000f,0.00000000f,0.00000000f,1.00000000f,0.00000000f,-1.00000000f,-1.00000000f,0.00000000f,1.00000000f,0.00000000f,1.00000000f,1.00000000f,1.00000000f,0.00000000f,0.00000000f,1.00000000f,0.00000000f,1.00000000f,-1.00000000f,0.00000000f,1.00000000f,1.00000000f,1.00000000f,1.00000000f,0.00000000f,0.00000000f,0.00000000f,1.00000000f,0.00000000f,1.00000000f,1.00000000f,1.00000000f,1.00000000f,1.00000000f,1.00000000f,2.00000000f,0.00000000f,0.00000000f,0.00000000f,1.00000000f,0.00000000f,-1.00000000f,1.00000000f,1.00000000f,0.00000000f,0.00000000f,1.00000000f,1.00000000f,1.00000000f,0.00000000f,0.00000000f,0.00000000f,-1.00000000f,-1.00000000f,1.00000000f,0.00000000f,0.00000000f,0.00000000f,1.00000000f,0.00000000f,1.00000000f,0.00000000f,0.00000000f,0.00000000f,-1.00000000f,1.00000000f,1.00000000f,0.00000000f,1.00000000f,0.00000000f,1.00000000f,0.00000000f,1.00000000f,1.00000000f,0.00000000f,0.00000000f,-1.00000000f,1.00000000f,-1.00000000f,1.00000000f,1.00000000f,0.00000000f,1.00000000f,1.00000000f,1.00000000f,1.00000000f,0.00000000f,0.00000000f,-1.00000000f,-1.00000000f,-1.00000000f,0.00000000f,0.00000000f,1.00000000f,2.00000000f,2.00000000f,1.00000000f,0.00000000f,0.00000000f,0.00000000f,1.00000000f,-1.00000000f,1.00000000f,1.00000000f,0.00000000f,1.00000000f,2.00000000f,1.00000000f,1.00000000f,0.00000000f,0.00000000f,0.00000000f,1.00000000f,1.00000000f,1.00000000f,1.00000000f,1.00000000f,1.00000000f,2.00000000f,1.00000000f,1.00000000f,1.00000000f,0.00000000f,0.00000000f,1.00000000f,1.00000000f,-1.00000000f,0.00000000f,1.00000000f,1.00000000f,2.00000000f,2.00000000f,1.00000000f,1.00000000f,0.00000000f,0.00000000f,1.00000000f,-1.00000000f,-1.00000000f };
        memcpy(out,cube,sizeof cube);
    });
    if(!crowdCache.table) { auto td=[MTL4ArgumentTableDescriptor new]; td.maxBufferBindCount=3; td.maxTextureBindCount=3; td.maxSamplerStateBindCount=2; NSError* e=nil; crowdCache.table=[ctx->dev->mtl newArgumentTableWithDescriptor:td error:&e]; if(!crowdCache.table) return false; }
    [encoder setArgumentTable:crowdCache.table atStages:MTLRenderStageVertex|MTLRenderStageFragment];
    [encoder setRenderPipelineState:pso];
    ctx->enc.pipeline=pso;
    auto ds=[MTLDepthStencilDescriptor new];ds.depthCompareFunction=MTLCompareFunctionLessEqual;ds.depthWriteEnabled=YES;
    auto depth=[ctx->dev->mtl newDepthStencilStateWithDescriptor:ds];[encoder setDepthStencilState:depth];ctx->enc.depthStencil=depth;
    [encoder setCullMode:MTLCullModeNone];[encoder setDepthBias:0 slopeScale:0 clamp:0];
    MTLViewport vp{ctx->viewport[0][0],ctx->viewport[0][1],ctx->viewport[0][2],ctx->viewport[0][3],ctx->depthRange[0][0],ctx->depthRange[0][1]};
    [encoder setViewport:vp];
    MTLScissorRect sc{0,0,(NSUInteger)ctx->curPass.width,(NSUInteger)ctx->curPass.height};
    if(ctx->scissorEnabled&1) { sc.x=std::max(0,ctx->scissor[0][0]);sc.y=std::max(0,ctx->scissor[0][1]);
       sc.width=(NSUInteger)std::max(0,std::min(ctx->curPass.width,ctx->scissor[0][0]+ctx->scissor[0][2])-int(sc.x));
       sc.height=(NSUInteger)std::max(0,std::min(ctx->curPass.height,ctx->scissor[0][1]+ctx->scissor[0][3])-int(sc.y)); }
    [encoder setScissorRect:sc]; [encoder setFrontFacingWinding:MTLWindingClockwise];
    auto table=crowdCache.table; [table setAddress:box.gpu atIndex:0]; [table setAddress:params.gpu atIndex:1]; [table setAddress:mesh.gpuAddress atIndex:2];
    [table setTexture:av.gpuResourceID atIndex:0]; [table setTexture:lv.gpuResourceID atIndex:1]; [table setTexture:ctx->curPass.depth.tex.gpuResourceID atIndex:2]; [table setSamplerState:ar atIndex:0]; [table setSamplerState:lr atIndex:1];
    atlas->lastUse=light->lastUse=ctx->serial();
    [encoder drawPrimitives:MTLPrimitiveTypeTriangle vertexStart:0 vertexCount:24*6 instanceCount:count baseInstance:0];
    [encoder setArgumentTable:ctx->renderArgTable atStages:MTLRenderStageVertex|MTLRenderStageFragment];
    ctx->enc.pipeline=nil; ctx->enc.depthStencil=nil; ctx->enc.fsTableSplit=false;
    return true;
}
