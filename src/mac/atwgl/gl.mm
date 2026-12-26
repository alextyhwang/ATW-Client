// OpenGL 2.1 as Minecraft 1.8.9, OptiFine, Lunar and our mods use it, on Metal. What is missing is told by name (see stubs in build.py) and never guessed.
#define GL_SILENCE_DEPRECATION
#include "frame.h"
#include "glsl.h"
#include "window.h"
#include <OpenGL/gl.h>
#include <OpenGL/glext.h>
#include <algorithm>
#include <functional>
#include <future>
#include <mutex>
#include <set>
#include <memory>
#include <time.h>
#include <sys/stat.h>
#include <compression.h>
#include <simd/simd.h>
#ifndef GL_COPY_READ_BUFFER
#define GL_COPY_READ_BUFFER 0x8F36
#define GL_COPY_WRITE_BUFFER 0x8F37
#endif
#define API extern "C" __attribute__((visibility("default")))
using namespace atw;
using Mat=simd_float4x4; using V4=simd_float4; using V3=simd_float3;

static void fit();
namespace { id<MTLRenderPipelineState> other(uint32_t,bool); atw::Draw wipe(float,int,int,int); }
namespace { std::string folder; void recall(); }
/** What stands before each of our own Metal functions, also before those that ground and crowd hand over. */
static const char* const HEAD=R"msl(#include <metal_stdlib>
using namespace metal;
struct FogState { float4 color; float density,start,end,scale; };
struct LightState { float4 ambient,diffuse,position; };
struct Builtin {
    float4x4 modelView,projection,both; float3x3 normal; float4x4 texture[2];
    LightState light[2]; float4 ambient; FogState fog;
    float4 color,normalNow,uv[2],matAmbient,matDiffuse,line; float cutoff,rescale; float pad[2]; // pad: how fog grows (0 straight, 1 exp, 2 exp2), and 1 when there is fog
};
)msl";
static const char* const FIXED=R"msl(
constant bool hasColor [[function_constant(0)]]; constant bool hasUv0 [[function_constant(1)]]; constant bool hasUv1 [[function_constant(2)]]; constant bool hasUv1i [[function_constant(3)]];
constant bool hasNormal [[function_constant(4)]]; constant bool tex0 [[function_constant(5)]]; constant bool tex1 [[function_constant(6)]]; constant bool lit [[function_constant(7)]];
constant bool fog [[function_constant(8)]]; constant bool test [[function_constant(9)]]; constant bool material [[function_constant(10)]];
constant bool combine [[function_constant(11)]];
constant bool litNormal=lit&&hasNormal;
// Colors have eight bits a channel, so half precision is enough for them. The combiner, the generated coordinates and the logic operations keep the full one.
constant bool full [[function_constant(15)]]; constant bool lean=!full; constant bool shaded=lean&&tex1&&hasUv1i; constant bool fine=tex1&&!shaded;
struct Env { int4 what,rgb,rgbOf,alpha,alphaOf; float4 color; };
struct Extra { Env env[3]; int4 how; float4 object[4],eye[4]; };
constant bool logic [[function_constant(12)]]; constant bool makes [[function_constant(13)]]; constant int logicOp [[function_constant(14)]];
struct In { float4 position [[attribute(16)]]; float4 color [[attribute(17),function_constant(hasColor)]]; float3 normal [[attribute(18),function_constant(litNormal)]];
    float4 uv0 [[attribute(19),function_constant(hasUv0)]]; float4 uv1 [[attribute(20),function_constant(hasUv1)]]; int2 uv1i [[attribute(21),function_constant(hasUv1i)]]; };
struct Out { float4 position [[position,invariant]]; float4 color [[function_constant(full)]]; half4 tint [[function_constant(lean)]]; float2 uv0 [[function_constant(tex0)]]; float2 uv1 [[function_constant(fine)]]; half2 light [[function_constant(shaded)]]; float away [[function_constant(fog)]]; float4 made [[function_constant(makes)]]; };
vertex Out fixedVertex(In in [[stage_in]],constant Builtin& b [[buffer(29)]],constant Extra& extra [[buffer(30),function_constant(makes)]]) {
    Out o; float4 p=b.both*in.position; o.position=float4(p.x,-p.y,(p.z+p.w)*0.5f,p.w);
    float4 c=hasColor?in.color:b.color;
    if (lit) {
        float3 n=b.normal*(litNormal?in.normal:b.normalNow.xyz)*b.rescale;
        float4 dark=material?c:b.matAmbient,bright=material?c:b.matDiffuse;
        float3 sum=dark.rgb*b.ambient.rgb;
        for (int i=0;i<2;++i) sum+=dark.rgb*b.light[i].ambient.rgb+bright.rgb*b.light[i].diffuse.rgb*max(0.0f,dot(n,b.light[i].position.xyz));
        c=float4(saturate(sum),bright.a);
    }
    if (full) o.color=c; else o.tint=half4(c);
    if (tex0) o.uv0=(b.texture[0]*(hasUv0?in.uv0:b.uv[0])).xy;
    if (makes) { float4 uv=hasUv0?in.uv0:b.uv[0],eye=b.modelView*in.position; for (int i=0;i<4;++i) if (extra.how[i]) uv[i]=extra.how[i]==0x2401?dot(in.position,extra.object[i]):dot(eye,extra.eye[i]); o.made=b.texture[0]*uv; }
    if (tex1) { float2 uv=(b.texture[1]*(hasUv1i?float4(float2(in.uv1i),0,1):hasUv1?in.uv1:b.uv[1])).xy; if (shaded) o.light=half2(uv); else o.uv1=uv; }
    if (fog) o.away=abs((b.modelView*in.position).z);
    return o;
}
// The combiner of 2001. Minecraft makes the red flash of a hit with it.
static float4 part(int from,int unit,float4 t0,float4 t1,float4 first,float4 last,float4 always) { return from==0x1702?(unit==0?t0:t1):from==0x84C0?t0:from==0x84C1?t1:from==0x8576?always:from==0x8577?first:last; }
static float3 of(float4 c,int how) { return how==0x300?c.rgb:how==0x301?1-c.rgb:how==0x302?c.aaa:1-c.aaa; }
template<class T> static T mixed(int how,T a,T b,T c) { return how==0x1E01?a:how==0x2100?a*b:how==0x104?a+b:how==0x8574?a+b-0.5f:how==0x8575?a*c+b*(1-c):a-b; }
fragment float4 fixedPixel(Out in [[stage_in]],constant Builtin& b [[buffer(29)]],texture2d<float> t0 [[texture(0),function_constant(tex0)]],texture2d<float> t1 [[texture(1),function_constant(tex1)]],
                           sampler s0 [[sampler(0),function_constant(tex0)]],sampler s1 [[sampler(1),function_constant(tex1)]],constant Extra& extra [[buffer(30),function_constant(combine)]],float4 under [[color(0),function_constant(logic)]]) {
    float4 c=in.color,a=1,two=1;
    if (tex0) a=t0.sample(s0,makes?in.made.xy/in.made.w:in.uv0);
    if (tex1) two=t1.sample(s1,in.uv1);
    if (combine) for (int u=0;u<3;++u) {
        constant Env& e=extra.env[u]; if (!e.what.x) continue; if (e.what.y) { c*=u==0?a:two; continue; }
        float3 x[3]; float y[3]; for (int i=0;i<3;++i) { x[i]=of(part(e.rgb[i],u,a,two,in.color,c,e.color),e.rgbOf[i]); y[i]=of(part(e.alpha[i],u,a,two,in.color,c,e.color),e.alphaOf[i]).x; }
        c=saturate(float4(mixed(e.what.z,x[0],x[1],x[2]),mixed(e.what.w,y[0],y[1],y[2])));
    } else { if (tex0) c*=a; if (tex1) c*=two; }
    if (test && c.a<=b.cutoff) discard_fragment();
    if (fog) { float thick=b.fog.density*in.away; c.rgb=mix(b.fog.color.rgb,c.rgb,saturate(b.pad[0]==0?(b.fog.end-in.away)*b.fog.scale:exp(b.pad[0]==1?-thick:-thick*thick))); }
    if (logic) { uint4 x=uint4(round(saturate(c)*255)),d=uint4(round(under*255)),z; switch (logicOp) { case 0:z=0;break; case 1:z=x&d;break; case 2:z=x&~d;break; case 3:z=x;break; case 4:z=~x&d;break; case 5:z=d;break; case 6:z=x^d;break; case 7:z=x|d;break;
        case 8:z=~(x|d);break; case 9:z=~(x^d);break; case 10:z=~d;break; case 11:z=x|~d;break; case 12:z=~x;break; case 13:z=~x|d;break; case 14:z=~(x&d);break; default:z=255; } c=float4(z&255)/255; }
    return c;
}
fragment half4 leanPixel(Out in [[stage_in]],constant Builtin& b [[buffer(29)]],texture2d<half> t0 [[texture(0),function_constant(tex0)]],texture2d<half> t1 [[texture(1),function_constant(tex1)]],
                         sampler s0 [[sampler(0),function_constant(tex0)]],sampler s1 [[sampler(1),function_constant(tex1)]]) {
    half4 c=in.tint; if (tex0) c*=t0.sample(s0,in.uv0); if (tex1) c*=t1.sample(s1,shaded?float2(in.light):in.uv1);
    if (test && c.a<=half(b.cutoff)) discard_fragment();
    if (fog) { float thick=b.fog.density*in.away; c.rgb=mix(half3(b.fog.color.rgb),c.rgb,half(saturate(b.pad[0]==0?(b.fog.end-in.away)*b.fog.scale:exp(b.pad[0]==1?-thick:-thick*thick)))); }
    return c;
}
/** A picture over the whole screen that is mostly empty, as Lunar's HUD: only its squares that hold something. The arguments of the draw stand before the list. */
struct Tiles { atomic_uint corners,many; uint first,none; uint at[1]; };
struct Flat { float4 color; float2 size; float z,none; };
kernel void findTiles(texture2d<float,access::read> t [[texture(0)]],device Tiles& o [[buffer(0)]],uint2 at [[thread_position_in_grid]]) {
    uint2 from=at*32,until=min(from+32,uint2(t.get_width(),t.get_height()));
    for (uint y=from.y;y<until.y;++y) for (uint x=from.x;x<until.x;++x) if (any(t.read(uint2(x,y))!=0)) { o.at[atomic_fetch_add_explicit(&o.many,1,memory_order_relaxed)]=at.y<<16|at.x; return; }
}
vertex Out tileVertex(uint id [[vertex_id]],uint n [[instance_id]],constant Flat& f [[buffer(0)]],const device uint* list [[buffer(1)]]) {
    uint k=list[4+n]; uint2 corner=uint2(id==1||id==2||id==4,id==2||id==4||id==5); float2 p=min(float2((uint2(k&0xffff,k>>16)+corner)*32),f.size)/f.size;
    Out o; o.position=float4(p.x*2-1,1-p.y*2,f.z,1); if (full) o.color=f.color; else o.tint=half4(f.color); if (tex0) o.uv0=p; return o;
}
struct ClearOut { float4 position [[position]]; };
vertex ClearOut clearVertex(uint id [[vertex_id]],constant Builtin& b [[buffer(29)]]) { return {float4(id==2?3.0f:-1.0f,id==1?3.0f:-1.0f,b.cutoff,1)}; }
fragment float4 clearPixel(constant Builtin& b [[buffer(29)]]) { return b.color; }
)msl";

namespace {
struct LightState { V4 ambient,diffuse,position; };
struct Builtin {
    Mat modelView,projection,both; simd_float3x3 normal; Mat texture[2];
    LightState light[2]; V4 ambient,fogColor; float density,start,end,scale;
    V4 color,normalNow,uv[2],matAmbient,matDiffuse,line; float cutoff,rescale,pad[2];
};
static_assert(sizeof(Builtin)%16==0);

/** Depth that no draw has used is only a note of how it was cleared last. */
struct Render { id<MTLTexture> t=nil; int w=0,h=0; bool depth=false,fresh=true; float z=1; int stencil=0; };
id<MTLTexture> real(Texture& t); id<MTLTexture> real(Render& r);
/** A picture ends. Its address may belong to another one next, so nothing may remember it. */
void ends(id<MTLTexture> t);
struct Attachment { Texture* texture=nullptr; Render* render=nullptr; id<MTLTexture> t() const { return texture?real(*texture):render?real(*render):nil; } id<MTLTexture> there() const { return texture?texture->t:render?render->t:nil; } bool any() const { return texture?texture->w>0:render&&render->w>0; } };
struct Fbo { Attachment color[2],depth; int outputs=1; };
struct Array { bool on=false; int size=4; unsigned type=GL_FLOAT; bool unit=false; int stride=0; const char* at=nullptr; unsigned vbo=0; int step=0; };
struct Corner { float x,y,z; uint8_t color[4]; float nx,ny,nz,u,v,u1,v1; };
struct Mesh { V4 after{}; bool sets=false; std::vector<Corner> corners; id<MTLBuffer> b=nil; uint32_t at=0; uint8_t has=0; unsigned mode=0; };
/** A list can go while a frame that drew it is still being written down. */
std::shared_ptr<Mesh> mesh() { return {new Mesh,[](Mesh* m) { if (m->b && !frame.over) frame.keep.push_back(m->b); delete m; }}; }
struct ShaderObject { unsigned type; std::string source; };
struct ProgramObject {
    std::vector<unsigned> shaders; std::map<std::string,int> places; glsl::Program code; bool linked=false;
    std::vector<char> values; std::vector<int> units; bool dirty=true; Piece at{}; uint64_t atFrame=0; uint64_t hash=0;
};
struct State {
    bool alpha=false,blend=false,depth=false,cull=false,fog=false,lighting=false,stencil=false,scissor=false,offset=false,rescale=false,normalize=false,material=false,light[8]={},tex[8]={};
    unsigned src=1,dst=0,sa=1,da=0,alphaFunc=GL_ALWAYS,depthFunc=GL_LESS,cullFace=GL_BACK,fogMode=GL_EXP,stencilFunc=GL_ALWAYS,fail=GL_KEEP,zfail=GL_KEEP,zpass=GL_KEEP,shade=GL_SMOOTH;
    float cutoff=0,slope=0,units=0,line=1,clear[4]={0,0,0,0},z=1; int reference=0,referenceBack=0,stencilClear=0; unsigned stencilBack=GL_ALWAYS,readBack=~0u,read=~0u,written=~0u; bool depthWrite=true; uint8_t mask=15;
    int view[4]={0,0,1,1},scissorBox[4]={0,0,1,1};
    V4 color{1,1,1,1},normal{0,0,1,0},uv[8]; V4 fogColor{0,0,0,0}; float density=1,start=0,end=1; LightState lights[8]; V4 ambient{.2f,.2f,.2f,1},matAmbient{.2f,.2f,.2f,1},matDiffuse{.8f,.8f,.8f,1};
    unsigned matrixMode=GL_MODELVIEW,unit=0,materialOf=GL_AMBIENT_AND_DIFFUSE; Texture* bound[8]={};
    State() { for (auto& u:uv) u=V4{0,0,0,1}; for (int i=0;i<8;++i) lights[i]={V4{0,0,0,1},i?V4{0,0,0,1}:V4{1,1,1,1},V4{0,0,1,0}}; }
};
struct EnvState { int mode=GL_MODULATE,rgb=GL_MODULATE,alpha=GL_MODULATE,from[3]={GL_TEXTURE,GL_PREVIOUS,GL_CONSTANT},of[3]={GL_SRC_COLOR,GL_SRC_COLOR,GL_SRC_ALPHA},alphaFrom[3]={GL_TEXTURE,GL_PREVIOUS,GL_CONSTANT},alphaOf[3]={GL_SRC_ALPHA,GL_SRC_ALPHA,GL_SRC_ALPHA}; V4 color{0,0,0,0};
    /** Texture times what comes in, however it is written. */
    bool plain(int unit) const { if (mode==GL_MODULATE) return true; if (mode!=GL_COMBINE||rgb!=GL_MODULATE||alpha!=GL_MODULATE) return false; auto t=[&](int f) { return f==GL_TEXTURE||f==GL_TEXTURE0+unit; }; auto c=[&](int f) { return f==GL_PREVIOUS||(unit==0&&f==GL_PRIMARY_COLOR); };
        return ((t(from[0])&&c(from[1]))||(c(from[0])&&t(from[1])))&&of[0]==GL_SRC_COLOR&&of[1]==GL_SRC_COLOR&&((t(alphaFrom[0])&&c(alphaFrom[1]))||(c(alphaFrom[0])&&t(alphaFrom[1])))&&alphaOf[0]==GL_SRC_ALPHA&&alphaOf[1]==GL_SRC_ALPHA; } };
struct Env { int what[4],rgb[4],rgbOf[4],alpha[4],alphaOf[4]; V4 color; }; struct Extra { Env env[3]; int how[4]; V4 object[4],eye[4]; };
bool logic=false,gen[4]={}; int logicOp=GL_COPY,genHow[4]={GL_EYE_LINEAR,GL_EYE_LINEAR,GL_EYE_LINEAR,GL_EYE_LINEAR}; V4 genObject[4]={{1,0,0,0},{0,1,0,0},{0,0,0,0},{0,0,0,0}},genEye[4]={{1,0,0,0},{0,1,0,0},{0,0,0,0},{0,0,0,0}};
EnvState envs[8];
struct Clients { Array a[Attributes]; unsigned unit=0,vbo=0; };

State s; std::vector<std::pair<unsigned,State>> kept; Clients c; std::vector<std::pair<unsigned,Clients>> keptClients;
std::vector<Mat> stacks[10];    // model view, projection, then one for each texture unit
bool dirty=true; Piece builtinAt{}; uint64_t builtinFrame=0;
std::unordered_map<unsigned,std::unique_ptr<Texture>> textures; std::unordered_map<unsigned,Buffer> buffers; std::unordered_map<unsigned,Fbo> fbos; std::unordered_map<unsigned,Render> renders;
std::unordered_map<unsigned,ShaderObject> shaders; std::unordered_map<unsigned,ProgramObject> programs; std::unordered_map<unsigned,std::vector<std::function<void()>>> lists; std::unordered_map<unsigned,std::vector<uint64_t>> queries;
unsigned names=1,shaderNames=1,listBase=0,elementBuffer=0,framebuffer=0,renderbuffer=0,program=0,compiling=0; std::vector<std::function<void()>>* list=nullptr; GLenum error=0;
/** Numbers as other drivers give them: the lowest free one. Minecraft and Lunar keep some past their end and count on it. */
struct Numbers { unsigned next=1; std::set<unsigned> free; unsigned take() { if (free.empty()) return next++; unsigned n=*free.begin(); free.erase(free.begin()); return n; } void give(unsigned n) { if (n && n<next) free.insert(n); } void mine(unsigned n) { free.erase(n); while (next<=n) { if (next<n) free.insert(next); ++next; } } };
Numbers textureNumbers,bufferNumbers,listNumbers,fboNumbers,renderNumbers;
int windowW=1,windowH=1; Fbo window; Render windowColor,windowDepth; struct { int row=0,skipRows=0,skipPixels=0,align=4; } unpack,pack;
Mesh now; bool drawing=false; Texture white;
std::vector<Layout> layouts; std::unordered_map<std::string,uint32_t> layoutIds; std::unordered_map<std::string,id<MTLRenderPipelineState>> pipelines; std::unordered_map<std::string,id<MTLDepthStencilState>> depths; std::unordered_map<unsigned,id<MTLSamplerState>> samplers;
id<MTLLibrary> fixedLibrary;

void ready() {
    static bool once=false; if (once) return; once=true; @autoreleasepool {
    frame.start(); frame.other=other; frame.wipe=wipe; { const char* j=getenv("ATW_GL_JOIN"); frame.joins=!j||*j!='0'; }
    NSError* e=nil; auto o=[MTLCompileOptions new]; o.mathMode=MTLMathModeSafe;
    fixedLibrary=[frame.dev newLibraryWithSource:@((std::string(HEAD)+FIXED).c_str()) options:o error:&e]; if (!fixedLibrary) fail("fixed shader",e);
    for (auto& k:stacks) k.push_back(matrix_identity_float4x4);
    if (const char* f=getenv("ATW_GL_FOLDER")) folder=f; if (folder.empty()) folder=home(); recall();
    layouts.push_back(Layout{});
    auto d=[MTLTextureDescriptor texture2DDescriptorWithPixelFormat:MTLPixelFormatBGRA8Unorm width:1 height:1 mipmapped:NO]; d.storageMode=MTLStorageModeShared;
    if (auto f=[fixedLibrary newFunctionWithName:@"findTiles"]) frame.finder=[frame.dev newComputePipelineStateWithFunction:f error:&e]; if (!frame.finder) fail("looking through pictures",e);
    white.t=[frame.dev newTextureWithDescriptor:d]; uint32_t all=~0u; [white.t replaceRegion:MTLRegionMake2D(0,0,1,1) mipmapLevel:0 withBytes:&all bytesPerRow:4]; white.w=white.h=1; }
}
template<class T> std::string key(const T& v) { return {(const char*)&v,sizeof v}; }
Mat& top() { auto& k=stacks[s.matrixMode==GL_MODELVIEW?0:s.matrixMode==GL_PROJECTION?1:2+s.unit]; return k.back(); }
Fbo& target() { return framebuffer?fbos[framebuffer]:window; }

// ---- Textures ----
id<MTLTexture> make(int w,int h,int levels,MTLPixelFormat f) { @autoreleasepool { // Java's threads have none
    auto d=[MTLTextureDescriptor texture2DDescriptorWithPixelFormat:f width:w height:h mipmapped:NO]; d.mipmapLevelCount=levels; d.storageMode=MTLStorageModePrivate; d.usage=MTLTextureUsageShaderRead|MTLTextureUsageRenderTarget;
    auto t=[frame.dev newTextureWithDescriptor:d]; if (!t) fail("texture"); return t;
} }
id<MTLSamplerState> sampler(Texture& t) {
    if (t.sampler) return t.sampler;
    unsigned k=(t.min&7)|(t.min>=0x2700?8:0)|(t.mag&1)<<4|(t.s==GL_REPEAT?0:32)|(t.r==GL_REPEAT?0:64)|unsigned(t.aniso)<<8;
    auto& r=samplers[k];
    if (!r) { auto d=[MTLSamplerDescriptor new]; bool linear=t.min==0x2601||t.min==0x2701||t.min==0x2703;
        d.minFilter=linear?MTLSamplerMinMagFilterLinear:MTLSamplerMinMagFilterNearest; d.magFilter=t.mag==0x2601?MTLSamplerMinMagFilterLinear:MTLSamplerMinMagFilterNearest;
        d.mipFilter=t.min<0x2700?MTLSamplerMipFilterNotMipmapped:t.min>=0x2702?MTLSamplerMipFilterLinear:MTLSamplerMipFilterNearest;
        d.sAddressMode=t.s==GL_REPEAT?MTLSamplerAddressModeRepeat:MTLSamplerAddressModeClampToEdge; d.tAddressMode=t.r==GL_REPEAT?MTLSamplerAddressModeRepeat:MTLSamplerAddressModeClampToEdge; d.maxAnisotropy=std::max(1,int(t.aniso));
        r=[frame.dev newSamplerStateWithDescriptor:d]; }
    return t.sampler=r;
}
Texture* bound() { return s.bound[s.unit]; }
void upload(Texture& t,int level,int x,int y,int w,int h,GLenum format,GLenum type,const void* data) { if (t.drawn) t.drawn=frame.number;
    if (!data || w<=0 || h<=0) return;
    int size=format==GL_RGB||format==GL_BGR?3:format==GL_ALPHA||format==GL_LUMINANCE||format==GL_RED?1:4;
    if (type!=GL_UNSIGNED_BYTE && type!=GL_UNSIGNED_INT_8_8_8_8_REV) { doubt("pixels of type "+std::to_string(type)); return; }
    size_t from=((unpack.row?unpack.row:w)*size+unpack.align-1)&~size_t(unpack.align-1); auto* in=(const uint8_t*)data+unpack.skipRows*from+unpack.skipPixels*size;
    auto write=[&](uint8_t* to) { for (int j=0;j<h;++j,in+=from) { auto* out=to+size_t(j)*w*4;
        if (format==GL_BGRA) memcpy(out,in,size_t(w)*4);
        else for (int i=0;i<w;++i) { const uint8_t* q=in+i*size; uint8_t* o=out+i*4;
            if (size==4) { o[0]=q[2];o[1]=q[1];o[2]=q[0];o[3]=q[3]; } else if (size==3) { bool b=format==GL_BGR; o[0]=q[b?0:2];o[1]=q[1];o[2]=q[b?2:0];o[3]=255; } else { o[0]=o[1]=o[2]=format==GL_ALPHA?255:q[0]; o[3]=format==GL_ALPHA?q[0]:255; } }
        if (t.opaque) for (int i=0;i<w;++i) out[i*4+3]=255; } };
    if (!t.t && t.waiting.size()<64) {
        auto one=std::make_shared<Waiting>(); one->level=level; one->x=x; one->y=y; one->w=w; one->h=h; one->bytes.resize(size_t(w)*4*h); write(one->bytes.data()); t.waiting.push_back(one);
        static dispatch_queue_t packing=dispatch_queue_create("atw.metal.packing",dispatch_queue_attr_make_with_qos_class(DISPATCH_QUEUE_SERIAL,QOS_CLASS_UTILITY,0));
        if (one->bytes.size()>65536) dispatch_after(dispatch_time(DISPATCH_TIME_NOW,3*NSEC_PER_SEC),packing,^{ std::lock_guard<std::mutex> l(one->busy); if (one->bytes.empty()||one->packed) return; std::vector<uint8_t> small(one->bytes.size()); size_t n=compression_encode_buffer(small.data(),small.size(),one->bytes.data(),one->bytes.size(),nullptr,COMPRESSION_LZ4); if (n && n<small.size()*9/10) { small.resize(n); small.shrink_to_fit(); one->bytes.swap(small); one->packed=true; } });
        return;
    }
    real(t); auto p=frame.room(size_t(w)*4*h,256); write((uint8_t*)p.cpu);
    Move m{}; m.fromBuffer=p.b; m.from=p.at; m.row=size_t(w)*4; m.toTexture=t.t; m.level=level; m.x=x;m.y=y;m.w=w;m.h=h;
    frame.move(m,t.used!=frame.number);
}
id<MTLTexture> alphaless(Texture& t) { return t.opaque?[t.t newTextureViewWithPixelFormat:t.t.pixelFormat textureType:MTLTextureType2D levels:NSMakeRange(0,t.levels) slices:NSMakeRange(0,1) swizzle:MTLTextureSwizzleChannelsMake(MTLTextureSwizzleRed,MTLTextureSwizzleGreen,MTLTextureSwizzleBlue,MTLTextureSwizzleOne)]:nil; }
/** The texture on the chip, made now if nobody has needed it before. */
id<MTLTexture> real(Texture& t) {
    if (t.t || !t.w) return t.t;
    t.t=make(t.w,t.h,t.levels,t.depth?MTLPixelFormatDepth32Float_Stencil8:MTLPixelFormatBGRA8Unorm); t.seen=alphaless(t); if (t.depth) return t.t;
    auto put=[&](int level,int x,int y,int w,int h,const std::function<void(char*)>& fill) { auto p=frame.room(size_t(w)*4*h,256); fill(p.cpu); Move m{}; m.fromBuffer=p.b; m.from=p.at; m.row=size_t(w)*4; m.toTexture=t.t; m.level=level; m.x=x;m.y=y;m.w=w;m.h=h; frame.move(m,t.used!=frame.number); };
    // What was never written is empty, as with other drivers, and not whatever lay there.
    for (int l=0;l<t.levels;++l) { int w=std::max(1,t.w>>l),h=std::max(1,t.h>>l); bool whole=false; for (auto& o:t.waiting) whole|=o->level==l&&o->x==0&&o->y==0&&o->w==w&&o->h==h; if (!whole) put(l,0,0,w,h,[&](char* to) { memset(to,0,size_t(w)*4*h); }); }
    for (auto& o:t.waiting) { std::lock_guard<std::mutex> l(o->busy); size_t n=size_t(o->w)*4*o->h; put(o->level,o->x,o->y,o->w,o->h,[&](char* to) { if (o->packed) { if (compression_decode_buffer((uint8_t*)to,n,o->bytes.data(),o->bytes.size(),nullptr,COMPRESSION_LZ4)!=n) doubt("a packed texture"); } else memcpy(to,o->bytes.data(),n); }); std::vector<uint8_t>().swap(o->bytes); }
    t.waiting.clear(); return t.t;
}
id<MTLTexture> real(Render& r) { if (!r.t && r.w) { r.t=make(r.w,r.h,1,r.depth?MTLPixelFormatDepth32Float_Stencil8:MTLPixelFormatBGRA8Unorm); r.fresh=true; } return r.t; }
void storage(Texture& t,int w,int h,int levels,bool opaque,bool depth=false) {
    if (t.w==w && t.h==h && t.levels>=levels && t.opaque==opaque && t.depth==depth) return;
    if (!t.t || !(t.w==w && t.h==h && t.opaque==opaque && t.depth==depth)) { // another picture, or none on the chip yet
        if (t.drawn) t.drawn=frame.number; if (!(t.w==w && t.h==h && t.opaque==opaque)) t.waiting.clear(); if (t.t) { ends(t.t); frame.keep.push_back(t.t); } if (t.seen) frame.keep.push_back(t.seen); t.t=t.seen=nil; t.w=w;t.h=h;t.levels=levels;t.opaque=opaque;t.depth=depth; t.used=0; return; }
    auto old=t.t; int had=t.levels; bool grow=old && t.w==w && t.h==h && t.depth==depth && !depth;
    if (old) { ends(old); frame.keep.push_back(old); }
    t.t=make(w,h,levels,depth?MTLPixelFormatDepth32Float_Stencil8:MTLPixelFormatBGRA8Unorm); t.w=w;t.h=h;t.levels=levels;t.opaque=opaque;t.depth=depth;
    if (t.seen) frame.keep.push_back(t.seen); t.seen=alphaless(t);
    if (grow) for (int i=0;i<had;++i) { // level by level through memory: a frame may have filled them just now
        int a=std::max(1,w>>i),b=std::max(1,h>>i); auto p=frame.room(size_t(a)*4*b,256); Move m{}; m.fromTexture=old; m.toBuffer=p.b; m.to=p.at; m.row=size_t(a)*4; m.level=i; m.w=a; m.h=b; bool first=t.used!=frame.number; frame.move(m,first);
        Move n{}; n.fromBuffer=p.b; n.from=p.at; n.row=m.row; n.toTexture=t.t; n.level=i; n.w=a; n.h=b; frame.move(n,first); }
}

// ---- Pipelines ----
MTLBlendFactor factor(unsigned f,bool alpha) {
    switch (f) { case 0:return MTLBlendFactorZero; case 1:return MTLBlendFactorOne; case 0x300:return alpha?MTLBlendFactorSourceAlpha:MTLBlendFactorSourceColor; case 0x301:return alpha?MTLBlendFactorOneMinusSourceAlpha:MTLBlendFactorOneMinusSourceColor;
        case 0x302:return MTLBlendFactorSourceAlpha; case 0x303:return MTLBlendFactorOneMinusSourceAlpha; case 0x304:return MTLBlendFactorDestinationAlpha; case 0x305:return MTLBlendFactorOneMinusDestinationAlpha;
        case 0x306:return alpha?MTLBlendFactorDestinationAlpha:MTLBlendFactorDestinationColor; case 0x307:return alpha?MTLBlendFactorOneMinusDestinationAlpha:MTLBlendFactorOneMinusDestinationColor; case 0x308:return MTLBlendFactorSourceAlphaSaturated; }
    doubt("blend factor "+std::to_string(f)); return MTLBlendFactorOne;
}
MTLCompareFunction compare(unsigned f) { return MTLCompareFunction(f-GL_NEVER); }
MTLStencilOperation operation(unsigned f) { switch (f) { case GL_ZERO:return MTLStencilOperationZero; case GL_REPLACE:return MTLStencilOperationReplace; case GL_INCR:return MTLStencilOperationIncrementClamp; case GL_DECR:return MTLStencilOperationDecrementClamp; case GL_INVERT:return MTLStencilOperationInvert; } return MTLStencilOperationKeep; }

/** What was asked for lately, found by its bytes and without a text on the heap: most draws look like one just before. */
template<class K,class V> struct Near {
    static_assert(sizeof(K)%4==0); struct { K k; V v; bool on=false; } all[256];
    static uint32_t at(const K& k) { uint32_t w[sizeof(K)/4]; memcpy(w,&k,sizeof k); uint64_t h=0x9E3779B97F4A7C15ull; for (auto x:w) h=(h^x)*0xff51afd7ed558ccdull,h^=h>>29; return h&255; }
    template<class F> V get(const K& k,F make) { auto& e=all[at(k)]; if (!e.on || memcmp(&e.k,&k,sizeof k)) { V v=make(); e.k=k; e.v=v; e.on=true; } return e.v; }
};
uint32_t layoutOf(const Layout& l);
uint32_t layout(const Layout& l) { static Near<Layout,uint32_t> near; return near.get(l,[&]{ return layoutOf(l); }); }
uint32_t layoutOf(const Layout& l) { auto k=key(l); auto f=layoutIds.find(k); if (f!=layoutIds.end()) return f->second; layouts.push_back(l); return layoutIds[k]=layouts.size()-1; }

/** What a pipeline is made of, without the numbers of this session: written down, so that the next start builds it before it is needed. */
struct Recipe { uint64_t code; Look look; Layout layout; };
std::mutex gate; std::unordered_map<std::string,std::shared_future<id<MTLRenderPipelineState>>> made; std::unordered_map<std::string,std::shared_future<id<MTLLibrary>>> sources; std::vector<Recipe> known,fresh; struct Built { Recipe r; std::string text; std::shared_future<id<MTLRenderPipelineState>> beside[2]; __unsafe_unretained id<MTLRenderPipelineState> there[2]={}; }; std::vector<Built> built; std::unordered_map<std::string,uint32_t> builtIds; uint32_t lastBuilt=0; std::unordered_map<uint64_t,std::string> texts; std::unordered_map<uint64_t,bool> stored;
dispatch_queue_t builders() { static dispatch_queue_t q=dispatch_queue_create("atw.metal.pipelines",dispatch_queue_attr_make_with_qos_class(DISPATCH_QUEUE_CONCURRENT,QOS_CLASS_USER_INITIATED,0)); return q; }
uint64_t hashOf(const std::string& t) { uint64_t h=1469598103934665603ull; for (unsigned char c:t) h=(h^c)*1099511628211ull; return h; }
std::string name(uint64_t h) { char b[24]; snprintf(b,sizeof b,"%016llx.metal",h); return b; }
std::string headOf(const Look& k,const Layout& l) {
    std::string head; for (int i=0;i<16;++i) if (k.whole>>i&1 && l.format[i]) { auto f=MTLVertexFormat(l.format[i]); bool sign=f==MTLVertexFormatShort2||f==MTLVertexFormatShort4||f==MTLVertexFormatChar4; int n=f==MTLVertexFormatUShort2||f==MTLVertexFormatShort2||f==MTLVertexFormatUChar2?2:4; head+="#define INT_"+std::to_string(i)+(sign?" int":" uint")+std::to_string(n)+"\n"; }
    for (int i=0;i<8;++i) if (k.whole>>(24+i)&1) head+="#define DEEP_"+std::to_string(i)+"\n";
    if (l.format[Color]) head+="#define HAS_COLOR\n"; if (l.format[Normal]) head+="#define HAS_NORMAL\n"; if (l.format[Uv0]) head+="#define HAS_UV0\n"; return head;
}
/** One text is compiled once, whoever asks first. */
id<MTLLibrary> library(const std::string& text) {
    std::promise<id<MTLLibrary>> own; std::shared_future<id<MTLLibrary>> there; bool mine=false;
    { std::lock_guard<std::mutex> l(gate); auto f=sources.find(text); if (f!=sources.end()) there=f->second; else { there=sources[text]=own.get_future().share(); mine=true; } }
    if (!mine) return there.get();
    NSError* e=nil; auto o=[MTLCompileOptions new]; o.mathMode=MTLMathModeSafe; id<MTLLibrary> lib=[frame.dev newLibraryWithSource:@(text.c_str()) options:o error:&e];
    if (!lib) { doubt(std::string("a shader does not compile: ")+(e.localizedDescription.UTF8String?:"")); if (const char* f=getenv("ATW_GL_SHADERS")) if (auto* out=fopen((std::string(f)+"/failed.metal").c_str(),"w")) { fputs(text.c_str(),out); fclose(out); } }
    own.set_value(lib); return lib;
}
id<MTLRenderPipelineState> build(const Recipe& r,const std::string& text) { @autoreleasepool {
    const Look& k=r.look; const Layout& l=r.layout; NSError* e=nil; auto d=[MTLRenderPipelineDescriptor new];
    if (k.program==~0u) { d.vertexFunction=[fixedLibrary newFunctionWithName:@"clearVertex"]; if (k.mask) d.fragmentFunction=[fixedLibrary newFunctionWithName:@"clearPixel"]; }
    else if (!k.program || k.program==3) {
        auto v=[MTLFunctionConstantValues new]; for (int i=0;i<14;++i) { bool b=k.fixed>>i&1; [v setConstantValue:&b type:MTLDataTypeBool atIndex:i]; } int op=k.fixed>>16&15; [v setConstantValue:&op type:MTLDataTypeInt atIndex:14]; bool full=!(k.fixed&16384); [v setConstantValue:&full type:MTLDataTypeBool atIndex:15];
        d.vertexFunction=[fixedLibrary newFunctionWithName:k.program?@"tileVertex":@"fixedVertex" constantValues:v error:&e]; d.fragmentFunction=[fixedLibrary newFunctionWithName:full?@"fixedPixel":@"leanPixel" constantValues:v error:&e];
    } else if (k.program==2) { auto end=text.find('\n'),gap=text.find(' '); auto lib=library(HEAD+text.substr(end+1)); if (!lib) return nil; d.vertexFunction=[lib newFunctionWithName:@(text.substr(0,gap).c_str())]; d.fragmentFunction=[lib newFunctionWithName:@(text.substr(gap+1,end-gap-1).c_str())];
    } else { auto lib=library(((k.color&4)?"#define TILE\n":"")+headOf(k,l)+text); if (!lib) return nil; d.vertexFunction=[lib newFunctionWithName:@"vertexMain"]; d.fragmentFunction=[lib newFunctionWithName:@"fragmentMain"]; }
    if (!d.vertexFunction) { doubt(std::string("no such function: ")+(e.localizedDescription.UTF8String?:"")); return nil; }
    for (int i=0;i<k.colors;++i) { auto a=d.colorAttachments[i]; a.pixelFormat=MTLPixelFormatBGRA8Unorm; a.writeMask=((k.mask&1)?MTLColorWriteMaskRed:0)|((k.mask&2)?MTLColorWriteMaskGreen:0)|((k.mask&4)?MTLColorWriteMaskBlue:0)|((k.mask&8)?MTLColorWriteMaskAlpha:0);
        if (k.blend) { a.blendingEnabled=YES; a.sourceRGBBlendFactor=factor(k.src,false);a.destinationRGBBlendFactor=factor(k.dst,false);a.sourceAlphaBlendFactor=factor(k.sa,true);a.destinationAlphaBlendFactor=factor(k.da,true); } }
    if (k.color&2) { d.colorAttachments[1].pixelFormat=MTLPixelFormatBGRA8Unorm; d.colorAttachments[1].writeMask=MTLColorWriteMaskNone; }
    if (k.color&1) d.depthAttachmentPixelFormat=d.stencilAttachmentPixelFormat=MTLPixelFormatDepth32Float_Stencil8;
    if (k.program!=~0u && k.program!=2 && k.program!=3) { auto v=[MTLVertexDescriptor new];
        for (int i=0;i<Attributes;++i) if (l.format[i]) { v.attributes[i].format=MTLVertexFormat(l.format[i]); v.attributes[i].offset=l.offset[i]; v.attributes[i].bufferIndex=l.buffer[i]; }
        for (int i=0;i<4;++i) if (l.stride[i]) { v.layouts[i].stride=l.stride[i]; if (l.step[i]==255) { v.layouts[i].stepFunction=MTLVertexStepFunctionConstant; v.layouts[i].stepRate=0; } else if (l.step[i]) { v.layouts[i].stepFunction=MTLVertexStepFunctionPerInstance; v.layouts[i].stepRate=l.step[i]; } }
        d.vertexDescriptor=v; }
    id<MTLRenderPipelineState> p=[frame.dev newRenderPipelineStateWithDescriptor:d error:&e]; if (!p) doubt(std::string("a pipeline cannot be made: ")+(e.localizedDescription.UTF8String?:""));
    return p;
} }
void prepare(const Recipe& r,const std::string& text) {
    auto own=std::make_shared<std::promise<id<MTLRenderPipelineState>>>(); { std::lock_guard<std::mutex> l(gate); auto k=key(r); if (made.count(k)) return; made[k]=own->get_future().share(); }
    // Copies of its own: a block keeps references as they are, and what they point to may be gone by then.
    Recipe mine=r; std::string words=text; dispatch_async(builders(),^{ own->set_value(build(mine,words)); });
}
const char VERSION[]="ATW3";
void recall() {
    if (folder.empty()) return; auto* f=fopen((folder+"/looks").c_str(),"rb"); if (!f) return; char v[4]; uint32_t size=0; if (fread(v,4,1,f)==1 && !memcmp(v,VERSION,4) && fread(&size,4,1,f)==1 && size==sizeof(Recipe)) { Recipe r; while (known.size()<4000 && fread(&r,sizeof r,1,f)==1) known.push_back(r); } fclose(f);
    // With the texts beside the list everything is built while the game still loads, a first start too when the package brings both.
    for (auto& r:known) if (r.code && !texts.count(r.code)) { auto& t=texts[r.code]; if (auto* f=fopen((folder+"/shaders/"+name(r.code)).c_str(),"rb")) { char b[4096]; size_t n; while ((n=fread(b,1,sizeof b,f))>0) t.append(b,n); fclose(f); if (hashOf(t)!=r.code) t.clear(); } }
    for (auto& r:known) if (!r.code) prepare(r,""); else if (!texts[r.code].empty()) prepare(r,texts[r.code]);
}
void note() {
    if (fresh.empty()||folder.empty()) { fresh.clear(); return; } auto path=folder+"/looks"; bool there=false; if (!known.empty()) if (auto* f=fopen(path.c_str(),"rb")) { there=true; fclose(f); }
    if (auto* f=fopen(path.c_str(),there?"ab":"wb")) { if (!there) { uint32_t size=sizeof(Recipe); fwrite(VERSION,4,1,f); fwrite(&size,4,1,f); } fwrite(fresh.data(),sizeof(Recipe),fresh.size(),f); fclose(f); }
    mkdir((folder+"/shaders").c_str(),0755); for (auto& r:fresh) if (r.code && !stored[r.code]) { stored[r.code]=true; if (auto own=texts.find(r.code); r.look.program==2 && own!=texts.end()) { if (auto* f=fopen((folder+"/shaders/"+name(r.code)).c_str(),"wb")) { fwrite(own->second.data(),1,own->second.size(),f); fclose(f); } continue; } for (auto& [n,p]:programs) if (p.hash==r.code) { if (auto* f=fopen((folder+"/shaders/"+name(r.code)).c_str(),"wb")) { fwrite(p.code.source.data(),1,p.code.source.size(),f); fclose(f); } break; } }
     known.insert(known.end(),fresh.begin(),fresh.end()); fresh.clear();
}
struct Found { __unsafe_unretained id<MTLRenderPipelineState> p; uint32_t recipe; };
Found pipelineOf(const Look& k);
Near<Look,Found> nearLooks;
/** A program is gone or linked anew: what was found for it counts no more. */
void unlearn(unsigned n) { for (auto& e:nearLooks.all) if (e.on && e.k.program==n) e.on=false; }
id<MTLRenderPipelineState> pipeline(const Look& k) { auto f=nearLooks.get(k,[&]{ return pipelineOf(k); }); lastBuilt=f.recipe; return f.p; }
Found pipelineOf(const Look& k) {
    auto asked=key(k); auto f=pipelines.find(asked); if (f!=pipelines.end()) return {f->second,builtIds[asked]};
    Recipe r; memset(&r,0,sizeof r); r.look=k; r.look.layout=0; r.layout=k.program==~0u?layouts[0]:layouts[k.layout]; std::string text; if (k.program && k.program!=~0u && k.program!=3) { auto& p=programs[k.program]; r.code=p.hash; r.look.program=1; text=p.code.source; }
    std::shared_future<id<MTLRenderPipelineState>> there; { std::lock_guard<std::mutex> l(gate); auto g=made.find(key(r)); if (g!=made.end()) there=g->second; }
    auto from=clock_gettime_nsec_np(CLOCK_UPTIME_RAW); id<MTLRenderPipelineState> p=there.valid()?there.get():build(r,text); float ms=(clock_gettime_nsec_np(CLOCK_UPTIME_RAW)-from)/1e6f;
    if (!there.valid()) { std::promise<id<MTLRenderPipelineState>> own; own.set_value(p); std::lock_guard<std::mutex> l(gate); made[key(r)]=own.get_future().share(); fresh.push_back(r); }
    if (ms>3) fprintf(stderr,"[ATW Metal] late: a pipeline took %.0f ms in frame %llu (%s, %s)\n",ms,frame.frames,k.program==~0u?"clear":k.program?"shader":"fixed",there.valid()?"waited":"new");
    static std::unordered_map<std::string,uint32_t> byRecipe; auto [at,first]=byRecipe.try_emplace(key(r),built.size()); if (first) built.push_back({r,text,{}}); builtIds[asked]=lastBuilt=at->second;
    pipelines[asked]=p; return {p,at->second};
}
/** The same draw in a pass with a second picture, or reading its own pixel out of the tile. Built beside the game; nil until it is there. */
id<MTLRenderPipelineState> other(uint32_t n,bool tile) {
    auto& b=built[n]; if (b.there[tile]) return b.there[tile]; auto& f=b.beside[tile]; if (!f.valid()) { Recipe r=b.r; r.look.color|=tile?5:2; auto own=std::make_shared<std::promise<id<MTLRenderPipelineState>>>(); f=own->get_future().share(); auto text=b.text; dispatch_async(builders(),^{ own->set_value(build(r,text)); }); return nil; }
    if (f.wait_for(std::chrono::seconds(0))!=std::future_status::ready) return nil; return b.there[tile]=f.get();
}
id<MTLDepthStencilState> depthOf(const Depth& k);
id<MTLDepthStencilState> depthState(const Depth& k) { struct Same { Depth k; uint8_t none[(4-sizeof(Depth)%4)%4+4]; } s; memset(&s,0,sizeof s); s.k=k; static Near<Same,__unsafe_unretained id<MTLDepthStencilState>> near; return near.get(s,[&]{ return depthOf(k); }); }
id<MTLDepthStencilState> depthOf(const Depth& k) {
    auto& r=depths[key(k)]; if (r) return r;
    auto d=[MTLDepthStencilDescriptor new]; d.depthCompareFunction=k.test?compare(k.func):MTLCompareFunctionAlways; d.depthWriteEnabled=k.test&&k.write;
    if (k.on) { auto f=[MTLStencilDescriptor new]; f.stencilCompareFunction=compare(k.stencil); f.stencilFailureOperation=operation(k.fail); f.depthFailureOperation=operation(k.zfail); f.depthStencilPassOperation=operation(k.pass); f.readMask=k.read; f.writeMask=k.written; d.frontFaceStencil=d.backFaceStencil=f; if (k.two) { f=[f copy]; f.stencilCompareFunction=compare(k.stencilBack); f.readMask=k.readBack; d.backFaceStencil=f; } }
    return r=[frame.dev newDepthStencilStateWithDescriptor:d];
}

// ---- Draws ----
void back(); bool screenWide(const Draw& d,const Layout& l);
void anew(id<MTLTexture> t) { auto& l=frame.left; for (size_t i=0;i<l.size();++i) if (l[i].picture==(__bridge const void*)t) { l.erase(l.begin()+i); return; } }
void ends(id<MTLTexture> t) { static const bool say=getenv("ATW_GL_WATCH")!=nullptr; if (say) for (auto& o:frame.left) if (o.picture==(__bridge const void*)t) fprintf(stderr,"[ATW Metal] watch: a picture that was left in the tiles ends, frame %llu\n",frame.frames); anew(t); }
/** A picture that stayed in the tiles is asked for after all. It gets what the blur wrote beside it in the same frame: the same world, a little of the frame before in it. */
void gone(id<MTLTexture> t) {
    auto& l=frame.left; auto at=[&](id<MTLTexture> x) { return std::find_if(l.begin(),l.end(),[&](auto& o) { return o.picture==(__bridge const void*)x; }); }; auto f=at(t); if (f==l.end()) return;
    id<MTLTexture> like=f->like; for (int i=0;i<4 && like;++i) { auto g=at(like); if (g==l.end()) break; like=g->like; if (i==3) like=nil; } anew(t);
    if (!like || like==t || like.width!=t.width || like.height!=t.height || like.pixelFormat!=t.pixelFormat) { frame.joins=false; doubt("a picture that was left in the tiles"); return; }
    tell("a picture that was left in the tiles is asked for, and gets the one beside it"); Move k{}; k.fromTexture=like; k.toTexture=t; k.w=t.width; k.h=t.height; frame.keep.push_back(like); frame.move(k,false);
}
Target where(bool cleared=false,bool deep=true) {
    auto& f=target(); if (frame.moved && f.color[0].there()==frame.moved) { if (cleared) frame.moved=nil; else back(); } Target t{}; Attachment* first=&f.color[0]; for (int i=0;i<f.outputs&&i<2;++i) t.color[i]=f.color[i].t(); t.depth=deep?f.depth.t():f.depth.there(); id<MTLTexture> any=first->t()?first->t():f.depth.t(); if (any) { t.w=any.width; t.h=any.height; }
    for (auto& a:f.color) if (a.texture) { a.texture->used=a.texture->drawn=frame.number; if (!frame.left.empty()) anew(a.texture->t); }
    return t;
}
Piece builtin() {
    if (!dirty && builtinFrame==frame.number) return builtinAt;
    Builtin b; b.modelView=stacks[0].back(); b.projection=stacks[1].back(); b.both=matrix_multiply(b.projection,b.modelView); b.texture[0]=stacks[2].back(); b.texture[1]=stacks[3].back();
    simd_float3x3 m{b.modelView.columns[0].xyz,b.modelView.columns[1].xyz,b.modelView.columns[2].xyz}; auto in=simd_inverse(m); b.normal=simd_transpose(in); b.rescale=s.rescale?1/simd_length(V3{in.columns[0].z,in.columns[1].z,in.columns[2].z}):1;
    for (int i=0;i<2;++i) b.light[i]=s.light[i]?s.lights[i]:LightState{};
    b.ambient=s.ambient; b.fogColor=s.fogColor; b.density=s.density; b.start=s.start; b.end=s.end; b.scale=s.end==s.start?0:1/(s.end-s.start);
    b.color=s.color; b.normalNow=s.normal; b.uv[0]=s.uv[0]; b.uv[1]=s.uv[1]; b.matAmbient=s.matAmbient; b.matDiffuse=s.matDiffuse; b.line=V4{s.line,0,0,0}; b.cutoff=s.cutoff; b.pad[0]=s.fogMode==GL_LINEAR?0:s.fogMode==GL_EXP?1:2; b.pad[1]=s.fog;
    builtinAt=frame.room(sizeof b,256); memcpy(builtinAt.cpu,&b,sizeof b); builtinFrame=frame.number; dirty=false;
    return builtinAt;
}
MTLVertexFormat format(const Array& a,bool& whole) {
    whole=false; int n=a.size;
    switch (a.type) {
        case GL_FLOAT:return n==1?MTLVertexFormatFloat:n==2?MTLVertexFormatFloat2:n==3?MTLVertexFormatFloat3:MTLVertexFormatFloat4;
        case GL_UNSIGNED_BYTE:if (a.unit) return n==4?MTLVertexFormatUChar4Normalized:n==3?MTLVertexFormatUChar3Normalized:MTLVertexFormatUChar2Normalized; whole=true; return n==2?MTLVertexFormatUChar2:MTLVertexFormatUChar4;
        case GL_BYTE:if (a.unit) return n==4?MTLVertexFormatChar4Normalized:n==3?MTLVertexFormatChar3Normalized:MTLVertexFormatChar2Normalized; whole=true; return MTLVertexFormatChar4;
        case GL_UNSIGNED_SHORT:if (a.unit) return n==4?MTLVertexFormatUShort4Normalized:MTLVertexFormatUShort2Normalized; whole=true; return n==2?MTLVertexFormatUShort2:MTLVertexFormatUShort4;
        case GL_SHORT:if (a.unit) return n==4?MTLVertexFormatShort4Normalized:MTLVertexFormatShort2Normalized; whole=true; return n==2?MTLVertexFormatShort2:MTLVertexFormatShort4;
    }
    doubt("array of type "+std::to_string(a.type)); return MTLVertexFormatFloat4;
}
int width(unsigned type) { return type==GL_FLOAT||type==GL_INT||type==GL_UNSIGNED_INT?4:type==GL_SHORT||type==GL_UNSIGNED_SHORT?2:type==GL_DOUBLE?8:1; }
bool sampled() { if (program) return false; return s.tex[0]||s.tex[1]; }

/** Does this quad lie corner on corner over the whole target, with the whole picture, white, upright? Its corners are in the frame's own memory. */
bool fills(const Draw& d,const Layout& l) {
    if (!l.format[Position] || !l.format[Uv0] || l.format[Position]!=MTLVertexFormatFloat3 || l.format[Uv0]!=MTLVertexFormatFloat2) return false;
    Mat both=matrix_multiply(stacks[1].back(),stacks[0].back()); auto* p=(const char*)d.vertex[l.buffer[Position]].contents; if (!p) return false; int seen=0;
    for (int i=0;i<4;++i) { auto* at=p+d.offset[l.buffer[Position]]+size_t(d.first+i)*l.stride[l.buffer[Position]]+l.offset[Position]; auto* uv=(const float*)((const char*)d.vertex[l.buffer[Uv0]].contents+d.offset[l.buffer[Uv0]]+size_t(d.first+i)*l.stride[l.buffer[Uv0]]+l.offset[Uv0]); auto* x=(const float*)at;
        V4 c=matrix_multiply(both,V4{x[0],x[1],x[2],1}),t=matrix_multiply(stacks[2].back(),V4{uv[0],uv[1],0,1}); if (l.format[Color]) { auto* q=(const uint8_t*)d.vertex[l.buffer[Color]].contents+d.offset[l.buffer[Color]]+size_t(d.first+i)*l.stride[l.buffer[Color]]+l.offset[Color]; if (q[0]!=255||q[1]!=255||q[2]!=255) return false; } else if (s.color.x<1||s.color.y<1||s.color.z<1) return false;
        if (fabsf(fabsf(c.x)-1)>1e-4f||fabsf(fabsf(c.y)-1)>1e-4f||fabsf(c.w-1)>1e-4f||fabsf(t.x-(c.x+1)/2)>1e-4f||fabsf(t.y-(c.y+1)/2)>1e-4f) return false; seen|=1<<((c.x>0?1:0)+(c.y>0?2:0)); }
    return seen==15;
}
/** Do these four corners go over the whole target, with OutSize as its size? Then the place on the screen is the pixel. */
bool screenWide(const Draw& d,const Layout& l) {
    auto& p=programs[program]; const float *size=nullptr,*proj=nullptr; for (auto& u:p.code.uniforms) { if (u.name=="OutSize") size=(const float*)(p.values.data()+u.offset); if (u.name=="ProjMat") proj=(const float*)(p.values.data()+u.offset); }
    if (!size||!proj||int(size[0])!=s.view[2]||int(size[1])!=s.view[3]||l.format[0]!=MTLVertexFormatFloat3) return false; Mat m; memcpy(&m,proj,64); int seen=0; auto* at=(const char*)d.vertex[l.buffer[0]].contents; if (!at) return false;
    for (int i=0;i<4;++i) { auto* x=(const float*)(at+d.offset[l.buffer[0]]+size_t(d.first+i)*l.stride[l.buffer[0]]+l.offset[0]); V4 c=matrix_multiply(m,V4{x[0],x[1],0,1}); float u=x[0]/size[0],v=1-x[1]/size[1]; if (fabsf(u-(c.x+1)/2)>1e-4f||fabsf(v-(c.y+1)/2)>1e-4f||fabsf(fabsf(c.x)-1)>1e-4f||fabsf(fabsf(c.y)-1)>1e-4f) return false; seen|=1<<((c.x>0?1:0)+(c.y>0?2:0)); }
    return seen==15;
}
Draw wipe(float z,int stencil,int w,int h) {
    Draw d; memset(&d,0,sizeof d); Look k; memset(&k,0,sizeof k); k.program=~0u; k.color=3; k.colors=1; d.pipeline=pipeline(k); d.recipe=lastBuilt; d.own=-1; Depth q; memset(&q,0,sizeof q); q.test=1; q.func=GL_ALWAYS; q.write=1; q.on=1; q.stencil=GL_ALWAYS; q.fail=q.zfail=q.pass=GL_REPLACE; q.read=q.written=255; d.reference=d.referenceBack=stencil; d.depth=depthState(q);
    Builtin b{}; b.cutoff=z; auto at=frame.room(sizeof b,256); memcpy(at.cpu,&b,sizeof b); d.builtin=at.b; d.builtinAt=at.at; d.view[2]=d.scissor[2]=w; d.view[3]=d.scissor[3]=h; d.count=3; d.instances=1; d.layer=Draw::ODD; return d;
}
/** Somebody looks at the game's picture after its frame has gone straight to the window. */
void back() {
    if (!frame.moved) return; __unsafe_unretained id<MTLTexture> m=frame.moved; id<MTLTexture> from=frame.movedTo; frame.moved=nil; if (!from) return; Move k{}; k.fromTexture=from; k.toTexture=m; k.w=m.width; k.h=m.height; frame.keep.push_back(from); frame.move(k,false);
}

/** The same as the draw before, with corners right behind its own: then it only gets longer. */
bool goesOn(Draw& a,const Draw& d,uint32_t stride) {
    if ((d.kind!=4&&d.kind!=0) || d.buffers!=1 || d.instances!=1 || d.rangeCount || d.copies || d.own>=0 || a.kind!=d.kind || a.vertex[0]!=d.vertex[0] || a.builtinAt!=d.builtinAt || a.offset[0]+size_t(a.first+a.count)*stride!=d.offset[0]+size_t(d.first)*stride || (d.kind==4&&a.count%4)) return false;
    Draw b=d; b.first=a.first; b.count=a.count; b.offset[0]=a.offset[0]; if (memcmp(&a,&b,sizeof b)) return false; a.count+=d.count; if (a.kind==4) frame.quadIndices(a.count/4+1); return true;
}
/** Lays a mostly empty picture over the whole target: true when only the squares that hold something need to be drawn. In the frame that draws the picture itself everything is as asked. */
Texture* t0Bound() { return s.tex[0]?s.bound[0]:nullptr; }
bool sparse(Draw& d,const Layout& l,Look& k,Texture* t,const Target& to) {
    if (!(frame.better&8) || program || d.kind!=4 || d.count!=4 || d.rangeCount || d.textures!=1 || !t || !t->drawn || t->drawn==frame.number || t->seen || t->t.width!=NSUInteger(to.w) || t->t.height!=NSUInteger(to.h) || !s.blend || s.dst!=GL_ONE_MINUS_SRC_ALPHA || (s.da!=GL_ONE_MINUS_SRC_ALPHA&&s.da!=GL_ONE) || (s.src!=GL_ONE&&s.src!=GL_SRC_ALPHA)
        || (k.fixed&~(1u|2u|16u|32u|512u|1024u|16384u)) || s.view[0] || s.view[1] || s.view[2]!=to.w || s.view[3]!=to.h || !fills(d,l)) return false;
    auto corner=[&](int i,int a) { return (const char*)d.vertex[l.buffer[a]].contents+d.offset[l.buffer[a]]+size_t(d.first+i)*l.stride[l.buffer[a]]+l.offset[a]; };
    struct { V4 color; float w,h,z,none; } flat{s.color,float(to.w),float(to.h),0,0}; Mat both=matrix_multiply(stacks[1].back(),stacks[0].back()); for (int i=0;i<4;++i) { auto* x=(const float*)corner(i,Position); V4 c=matrix_multiply(both,V4{x[0],x[1],x[2],1}); if (i && (c.z+1)/2!=flat.z) return false; flat.z=(c.z+1)/2; }
    if (l.format[Color]) { uint32_t q[4]; for (int i=0;i<4;++i) memcpy(q+i,corner(i,Color),4); if (l.format[Color]!=MTLVertexFormatUChar4Normalized || q[0]!=q[1] || q[0]!=q[2] || q[0]!=q[3]) return false; for (int i=0;i<4;++i) flat.color[i]=(q[0]>>i*8&255)/255.f; }
    if (t->looked<=t->drawn || !t->tiles) {
        size_t room=16+size_t((to.w+Frame::TILE-1)/Frame::TILE)*((to.h+Frame::TILE-1)/Frame::TILE)*4; if (t->tiles) frame.keep.push_back(t->tiles); t->tiles=[frame.dev newBufferWithLength:room options:MTLResourceStorageModeShared]; auto* head=(uint32_t*)t->tiles.contents; head[0]=6; head[1]=head[2]=head[3]=0;
        Move m{}; m.look=true; m.fromTexture=t->t; m.toBuffer=t->tiles; m.w=to.w; m.h=to.h; frame.move(m,true); t->looked=frame.number;
    }
    auto p=frame.room(sizeof flat,16); memcpy(p.cpu,&flat,sizeof flat); d.kind=8; d.buffers=2; d.vertex[0]=p.b; d.offset[0]=p.at; d.vertex[1]=t->tiles; d.offset[1]=0; d.index=t->tiles; d.cull=0; k.program=3; k.layout=0; k.fixed&=~1u; return true;
}
/** Everything but where the corners come from. */
void finish(Draw& d,Layout& l,uint32_t whole) {
    Target to=where(false,s.depth||s.stencil); if (!to.color[0] && !to.depth) return;
    Look k; memset(&k,0,sizeof k); k.program=program; k.layout=layout(l); k.whole=whole; k.mask=s.mask; k.blend=s.blend; if (s.blend) { k.src=s.src;k.dst=s.dst;k.sa=s.sa;k.da=s.da; } k.color=to.depth?1:0; k.colors=(to.color[0]?1:0)+(to.color[1]?1:0);
    d.textures=0;
    auto put=[&](int at,Texture* t) { if (!t || !t->w) t=&white; real(*t); if (t->t==frame.moved) back(); if (!frame.left.empty()) gone(t->t); t->used=frame.number; d.tex[at]=t->seen?t->seen:t->t; d.sampler[at]=sampler(*t); d.textures=at+1; };
    if (program) {
        auto& p=programs[program]; if (!p.linked) return;
        for (size_t i=0;i<p.units.size();++i) { auto* t=s.bound[p.units[i]&7]; put(i,t); if (t&&t->w&&t->depth&&i<8) k.whole|=1u<<(24+i); }
        if (p.dirty || p.atFrame!=frame.number) { p.at=frame.room(p.values.size(),256); memcpy(p.at.cpu,p.values.data(),p.values.size()); p.dirty=false; p.atFrame=frame.number; }
        d.uniforms=p.at.b; d.uniformsAt=p.at.at;
    } else {
        bool t0=s.tex[0]&&s.bound[0]&&s.bound[0]->w,t1=s.tex[1]&&s.bound[1]&&s.bound[1]->w;
        k.fixed=(l.format[Color]?1:0)|(l.format[Uv0]&&t0?2:0)|(l.format[Uv1]&&t1?4:0)|(l.format[Uv1Whole]&&t1?8:0)|(l.format[Normal]?16:0)|(t0?32:0)|(t1?64:0)|(s.lighting?128:0)|(s.fog?256:0)|(s.alpha&&s.alphaFunc!=GL_ALWAYS?512:0)|(s.material?1024:0);
        if (s.alpha && s.alphaFunc!=GL_GREATER && s.alphaFunc!=GL_ALWAYS) doubt("alpha test "+std::to_string(s.alphaFunc));
        if ((t0&&s.bound[0]->depth)||(t1&&s.bound[1]->depth)) doubt("depth as a picture");
        if (s.lighting && s.material && s.materialOf!=GL_AMBIENT_AND_DIFFUSE) doubt("color material "+std::to_string(s.materialOf));
        if (frame.untested && d.rangeCount && t1 && !s.blend) k.fixed&=~512u;
        if (logic) { k.fixed|=4096|(logicOp-GL_CLEAR&15)<<16; k.blend=0; k.src=k.dst=k.sa=k.da=0; }
        bool combines=s.tex[2] || (t0&&!envs[0].plain(0)) || (t1&&!envs[1].plain(1)),makes=t0&&(gen[0]||gen[1]||gen[2]||gen[3]);
        if (combines||makes) {
            k.fixed|=(combines?2048:0)|(makes?8192:0); auto p=frame.room(sizeof(Extra),256); auto* x=(Extra*)p.cpu; memset(x,0,sizeof(Extra)); auto* o=x->env; for (int i=0;i<4;++i) { x->how[i]=gen[i]?genHow[i]:0; x->object[i]=genObject[i]; x->eye[i]=genEye[i]; } d.uniforms=p.b; d.uniformsAt=p.at;
            for (int u=0;u<3;++u) { auto& e=envs[u]; o[u].what[0]=u==0?t0:u==1?t1:s.tex[2]; o[u].what[1]=e.plain(u); o[u].what[2]=e.rgb; o[u].what[3]=e.alpha; o[u].color=e.color; for (int i=0;i<3;++i) { o[u].rgb[i]=e.from[i]; o[u].rgbOf[i]=e.of[i]; o[u].alpha[i]=e.alphaFrom[i]; o[u].alphaOf[i]=e.alphaOf[i]; }
                if (o[u].what[0] && (e.mode!=GL_COMBINE&&e.mode!=GL_MODULATE)) doubt("texture environment "+std::to_string(e.mode));
                if (u==2 && o[u].what[0]) { bool own=e.plain(2); for (int i=0;i<2;++i) own|=e.from[i]==GL_TEXTURE||e.from[i]==GL_TEXTURE2; if (own) doubt("a third texture"); } }
        }
        if ((frame.better&4) && !(k.fixed&(2048|4096|8192))) k.fixed|=16384;
        if (t0) put(0,s.bound[0]); if (t1) { if (!t0) { d.tex[0]=white.t; d.sampler[0]=sampler(white); } put(1,s.bound[1]); }
    }
    Depth z; memset(&z,0,sizeof z); z.test=s.depth&&to.depth; if (z.test) { z.func=s.depthFunc; z.write=s.depthWrite; } if (s.stencil&&to.depth) { z.on=1; z.stencil=s.stencilFunc; z.fail=s.fail; z.zfail=s.zfail; z.pass=s.zpass; z.read=s.read; z.written=s.written; if (s.stencilBack!=s.stencilFunc || uint8_t(s.readBack)!=z.read) { z.two=1; z.stencilBack=s.stencilBack; z.readBack=s.readBack; } }
    bool few=!z.on && !logic && sparse(d,l,k,t0Bound(),to);
    d.pipeline=pipeline(k); if (!d.pipeline) return; d.recipe=lastBuilt; d.own=program?programs[program].code.own:-1; if (d.own>=0 && !(d.count==4 && d.instances==1 && !s.scissor && s.view[0]==0 && s.view[1]==0 && s.view[2]==to.w && s.view[3]==to.h && !s.blend && s.mask==15 && screenWide(d,l))) d.own=-1; d.depth=depthState(z); auto b=builtin(); d.builtin=b.b; d.builtinAt=b.at;
    memcpy(d.view,s.view,sizeof d.view); if (s.scissor) memcpy(d.scissor,s.scissorBox,sizeof d.scissor); else { d.scissor[0]=d.scissor[1]=0; d.scissor[2]=to.w; d.scissor[3]=to.h; }
    d.cull=few||!s.cull?0:s.cullFace==GL_BACK?1:2; d.bias=s.offset?s.units:0; d.slope=s.offset?s.slope:0; d.reference=s.reference; d.referenceBack=s.referenceBack;
    d.copies=!program && d.kind==4 && !d.rangeCount && d.count==4 && d.textures==1 && !s.blend && !z.test && !z.on && !s.scissor && (s.mask&7)==7 && !(k.fixed&~(1u|2u|16u|32u|1024u|16384u)) && d.tex[0].width==NSUInteger(to.w) && d.tex[0].height==NSUInteger(to.h) && s.view[0]==0 && s.view[1]==0 && s.view[2]==to.w && s.view[3]==to.h && fills(d,l);
    d.layer=(z.test&&(z.func==GL_LEQUAL||z.func==GL_LESS)?Draw::NEARER:z.test?Draw::ODD:0)|(z.write?Draw::WRITES:0)|(z.on?Draw::ODD:0)|(!s.blend&&k.mask==15&&!logic?Draw::SOLID:0);
    if (omits) { char b[260]; auto& t=d.tex[0]; snprintf(b,sizeof b,"%s %016llx%s%s%s%s%s, %s, depth %s%s%s%s, first picture %dx%d of %d",program?"shader":"fixed",program?programs[program].hash:(uint64_t)k.fixed,!program&&k.fixed&512?" tests alpha":"",!program&&k.fixed&256?" fog":"",!program&&k.fixed&128?" lit":"",!program&&k.fixed&64?" lightmap":"",!program&&k.fixed&2048?" combines":"",
            s.blend?("blend "+std::to_string(k.src)+"/"+std::to_string(k.dst)).c_str():"solid",z.test?(z.func==GL_ALWAYS?"always":"tests"):"off",z.write?" writes":"",z.on?" stencil":"",k.mask!=15?" mask":"",d.textures?int(t.width):0,d.textures?int(t.height):0,d.textures); if (to.w!=windowW||to.h!=windowH) strncat(b," into another picture",30); d.sort=sortOf(b); }
    auto& pass=frame.pass(to); if (auto* z=target().depth.render; z && z->t && z->fresh) { if (pass.from==frame.draws.size()) { pass.clearDepth=true; pass.z=z->z; pass.stencil=z->stencil; } z->fresh=false; }
    if (frame.draws.size()>pass.from && goesOn(frame.draws.back(),d,l.stride[0])) return;
    frame.draws.push_back(d);
}
uint8_t kind(unsigned mode) { switch (mode) { case GL_TRIANGLES:return 0; case GL_TRIANGLE_STRIP:return 1; case GL_LINES:return 2; case GL_LINE_STRIP:return 3; case GL_QUADS:return 4; case GL_TRIANGLE_FAN:case GL_POLYGON:return 5; case GL_QUAD_STRIP:return 1; } doubt("primitive "+std::to_string(mode)); return 0; }

void arrays(unsigned mode,int first,int count,int instances,const GLint* firsts=nullptr,const GLsizei* counts=nullptr,int many=0,const std::vector<uint32_t>* list=nullptr) {
    ready(); Draw d; memset(&d,0,sizeof d); Layout l; memset(&l,0,sizeof l); uint32_t whole=0,none=0;
    int end=first+count; for (int i=0;i<many;++i) end=std::max(end,firsts[i]+counts[i]); if (list) for (auto i:*list) end=std::max(end,int(i)+1);
    struct Source { const char* at; int stride; unsigned vbo; int step; } from[4]; int n=0;
    bool aliased=program && !c.a[0].on && c.a[Position].on;
    auto take=[&](int slot,const Array& a) {
        int stride=a.stride?a.stride:a.size*width(a.type); int b=0;
        for (;b<n;++b) if (from[b].vbo==a.vbo && from[b].stride==stride && from[b].step==a.step && std::abs(a.at-from[b].at)<stride) break;
        if (b==n) { if (n==4) { doubt("more than four sources of corners"); return; } from[n++]={a.at,stride,a.vbo,a.step}; }
        if (a.at<from[b].at) from[b].at=a.at;
        bool w; l.format[slot]=format(a,w); l.buffer[slot]=b; if (w) whole|=1u<<slot;
    };
    if (program) { auto& p=programs[program]; for (auto& a:p.code.attributes) { if (c.a[a.location].on) take(a.location,c.a[a.location]); else if (aliased && a.location==0) take(0,c.a[Position]); else none|=1u<<a.location; } }
    static const int old[]={Position,Color,Normal,Uv0,Uv1}; for (int i:old) if (c.a[i].on && !(program && i==Uv1)) { auto& a=c.a[i]; int slot=i; bool w=false; if (i==Uv1) { format(a,w); if (w) slot=Uv1Whole; } if (i==Uv0 && a.type!=GL_FLOAT) { doubt("whole coordinates"); continue; } take(slot,a); }
    if (!n) return;
    // An attribute without an array is the same for all corners: 0, 0, 0, 1.
    int alike=-1; if (none) { if (n==4) { doubt("no room for attributes without an array"); return; } alike=n++; from[alike]={nullptr,16,0,255}; for (int i=0;i<16;++i) if (none>>i&1) { l.format[i]=MTLVertexFormatFloat4; l.buffer[i]=alike; } }
    const Array* of[Attributes]; for (int i=0;i<Attributes;++i) of[i]=&c.a[i==Uv1Whole?Uv1:i];
    if (aliased) of[0]=&c.a[Position];
    for (int i=0;i<Attributes;++i) if (l.format[i] && l.buffer[i]!=alike) l.offset[i]=of[i]->at-from[l.buffer[i]].at;
    // Arrays in the game's memory are copied from their first corner that is used.
    int base=0; if (!list) { base=many?end:first; for (int i=0;i<many;++i) base=std::min(base,int(firsts[i])); for (int b=0;b<n;++b) if (b!=alike && from[b].vbo && !from[b].step) base=0; }
    for (int b=0;b<n;++b) { l.stride[b]=from[b].stride; l.step[b]=from[b].step;
        if (b==alike) { static const float zero[4]={0,0,0,1}; auto p=frame.room(16,16); memcpy(p.cpu,zero,16); d.vertex[b]=p.b; d.offset[b]=p.at; }
        else if (from[b].vbo) { auto& v=buffers[from[b].vbo]; if (!v.b) return; v.used=frame.number; d.vertex[b]=v.b; d.offset[b]=uint32_t(uintptr_t(from[b].at)); }
        else { size_t skip=from[b].step?0:base,bytes=size_t(from[b].stride)*(from[b].step?instances:end-base); auto p=frame.room(bytes,16); memcpy(p.cpu,from[b].at+skip*from[b].stride,bytes); d.vertex[b]=p.b; d.offset[b]=p.at; } }
    d.buffers=n; d.kind=kind(mode); d.first=many?0:first-base; d.count=count; d.instances=instances;
    if (many) { d.ranges=frame.ranges.size(); d.rangeCount=many; int most=0; for (int i=0;i<many;++i) { most=std::max(most,counts[i]); frame.ranges.push_back({uint32_t(firsts[i]-base),uint32_t(counts[i])}); } count=most; }
    if (list) { auto p=frame.room(list->size()*4,4); memcpy(p.cpu,list->data(),list->size()*4); d.index=p.b; d.indexAt=p.at; d.kind=d.kind==1?7:6; }
    if (d.kind==4) frame.quadIndices(count/4+1);
    finish(d,l,whole);
}
/** Metal's lines are one pixel wide. OpenGL widens a line up and down when it runs more sideways, else left and right. */
bool thick(const Mesh& m) {
    if (s.line<=1.01f || (m.mode!=GL_LINES && m.mode!=GL_LINE_STRIP) || program) return false;
    struct Wide { V4 at; uint8_t color[4]; float rest[3]; }; Mat both=matrix_multiply(stacks[1].back(),stacks[0].back()),back=simd_inverse(both); std::vector<Wide> out; size_t step=m.mode==GL_LINES?2:1;
    for (size_t i=0;i+1<m.corners.size();i+=step) { const Corner* e[]={&m.corners[i],&m.corners[i+1]}; V4 c[2]; for (int k=0;k<2;++k) c[k]=matrix_multiply(both,V4{e[k]->x,e[k]->y,e[k]->z,1});
        // The part behind the eye has no place on the screen.
        const float near=1e-4f; if (c[0].w<near && c[1].w<near) continue; for (int k=0;k<2;++k) if (c[k].w<near) c[k]=c[k]+(c[1-k]-c[k])*((near-c[k].w)/(c[1-k].w-c[k].w));
        float dx=fabsf(c[0].x/c[0].w-c[1].x/c[1].w)*s.view[2],dy=fabsf(c[0].y/c[0].w-c[1].y/c[1].w)*s.view[3]; V4 side=dx>dy?V4{0,s.line/s.view[3],0,0}:V4{s.line/s.view[2],0,0,0}; Wide q[4];
        for (int k=0;k<4;++k) { int at=k==0||k==3?0:1; q[k].at=matrix_multiply(back,c[at]+side*(c[at].w*(k<2?-1:1))); memcpy(q[k].color,e[at]->color,4); } int six[]={0,1,2,0,2,3}; for (int k:six) out.push_back(q[k]); }
    if (out.empty()) return true;
    Draw d; memset(&d,0,sizeof d); Layout l; memset(&l,0,sizeof l); l.stride[0]=sizeof(Wide); l.format[Position]=MTLVertexFormatFloat4; if (m.has&1) { l.format[Color]=MTLVertexFormatUChar4Normalized; l.offset[Color]=16; }
    auto p=frame.room(out.size()*sizeof(Wide),16); memcpy(p.cpu,out.data(),out.size()*sizeof(Wide)); d.vertex[0]=p.b; d.offset[0]=p.at; d.buffers=1; d.count=out.size(); d.instances=1; bool cull=s.cull; s.cull=false; finish(d,l,0); s.cull=cull; return true;
}
const Layout& cornerLayout(uint8_t has) {
    static Layout all[32]; auto& l=all[has]; if (l.stride[0]) return l; l.stride[0]=sizeof(Corner); l.format[Position]=MTLVertexFormatFloat3; if (has&1) { l.format[Color]=MTLVertexFormatUChar4Normalized; l.offset[Color]=12; } if (has&2) { l.format[Normal]=MTLVertexFormatFloat3; l.offset[Normal]=16; }
    if (has&4) { l.format[Uv0]=MTLVertexFormatFloat2; l.offset[Uv0]=28; } if (has&8) { l.format[Uv1]=MTLVertexFormatFloat2; l.offset[Uv1]=36; } return l;
}
void show(const Mesh& m) {
    ready(); size_t n=m.corners.size(); if (!n || thick(m)) return; Draw d; memset(&d,0,sizeof d); Layout l=cornerLayout(m.has);
    if (program) { auto& p=programs[program]; for (auto& a:p.code.attributes) if (a.location==0) { l.format[0]=l.format[Position]; } }
    if (m.b) { d.vertex[0]=m.b; d.offset[0]=0; } else { auto p=frame.room(n*sizeof(Corner),16); memcpy(p.cpu,m.corners.data(),n*sizeof(Corner)); d.vertex[0]=p.b; d.offset[0]=p.at; }
    d.buffers=1; d.kind=kind(m.mode); d.count=n; d.instances=1; if (d.kind==4) frame.quadIndices(n/4+1); if (d.kind==5 && n>255) { doubt("a large fan"); d.count=255; }
    finish(d,l,0);
}
/** The corners of the arrays as they are now. */
void gather(Mesh* m,unsigned mode,int first,int count) {
    m->mode=mode; auto get=[&](int i,int at,float* out) { auto& a=c.a[i]; const char* p=a.vbo?(const char*)buffers[a.vbo].b.contents+uintptr_t(a.at):a.at; p+=size_t(a.stride?a.stride:a.size*width(a.type))*at;
        for (int k=0;k<a.size&&k<4;++k) switch (a.type) { case GL_FLOAT:out[k]=((const float*)p)[k]; break; case GL_UNSIGNED_BYTE:out[k]=((const uint8_t*)p)[k]/255.f; break; case GL_BYTE:out[k]=((const int8_t*)p)[k]/127.f; break; case GL_SHORT:out[k]=((const int16_t*)p)[k]; break; default:doubt("array in a list"); } };
    m->has=(c.a[Color].on?1:0)|(c.a[Normal].on?2:0)|(c.a[Uv0].on?4:0)|(c.a[Uv1].on?8:0);
    for (int i=0;i<count;++i) { Corner q{}; float v[4]={}; get(Position,first+i,v); q.x=v[0];q.y=v[1];q.z=v[2]; if (m->has&1) { get(Color,first+i,v); for (int k=0;k<4;++k) q.color[k]=v[k]*255+.5f; } if (m->has&2) { get(Normal,first+i,v); q.nx=v[0];q.ny=v[1];q.nz=v[2]; } if (m->has&4) { get(Uv0,first+i,v); q.u=v[0];q.v=v[1]; } if (m->has&8) { get(Uv1,first+i,v); q.u1=v[0];q.v1=v[1]; } m->corners.push_back(q); }
}
/** Squares that follow each other in a list with nothing between them are one draw. The game writes the six sides of a box one by one. */
std::shared_ptr<Mesh> tail; size_t tailAt=0; std::vector<std::shared_ptr<Mesh>> unsent;
void listed(const std::shared_ptr<Mesh>& m) {
    if (m->corners.empty() && !m->sets) return;
    if (tail && tailAt==list->size() && tail->mode==m->mode && tail->has==m->has && tail->sets==m->sets && (m->mode==GL_QUADS||m->mode==GL_TRIANGLES)) { tail->corners.insert(tail->corners.end(),m->corners.begin(),m->corners.end()); tail->after=m->after; return; }
    tail=m; unsent.push_back(m); list->push_back([m]{ show(*m); if (m->sets) { s.color=m->after; dirty=true; } }); tailAt=list->size();
}
/** Arrays inside a list are read now, not when the list is drawn. */
void bake(unsigned mode,int first,int count) {
    auto m=mesh(); gather(m.get(),mode,first,count);
    listed(m);
}
#define LISTED(call) if (list) { list->push_back([=]{ call; }); return; }

void clear(unsigned what) {
    ready(); if (!framebuffer&&!windowColor.t) fit(); Target to=where((what&GL_COLOR_BUFFER_BIT)&&s.mask==15&&!s.scissor,s.scissor); if (auto* z=target().depth.render; z && !z->t && (what&GL_DEPTH_BUFFER_BIT) && s.depthWrite) { z->z=s.z; z->stencil=s.stencilClear; }
    bool color=(what&GL_COLOR_BUFFER_BIT)&&to.color[0]&&s.mask,depth=(what&(GL_DEPTH_BUFFER_BIT|GL_STENCIL_BUFFER_BIT))&&to.depth; if (!color&&!depth) return;
    bool full=!s.scissor||(s.scissorBox[0]<=0&&s.scissorBox[1]<=0&&s.scissorBox[2]>=to.w&&s.scissorBox[3]>=to.h); auto& p=frame.pass(to);
    if (p.from==frame.draws.size() && full && (!color||s.mask==15) && (!depth||(what&GL_DEPTH_BUFFER_BIT))) { if (color) { p.clearColor=true; memcpy(p.color,s.clear,16); } if (depth) { p.clearDepth=true; p.z=s.z; p.stencil=s.stencilClear; } return; }
    Draw d; memset(&d,0,sizeof d); Look k; memset(&k,0,sizeof k); k.program=~0u; k.mask=color?s.mask:0; k.color=to.depth?1:0; k.colors=(to.color[0]?1:0)+(to.color[1]?1:0);
    Depth z; memset(&z,0,sizeof z); if (depth && (what&GL_DEPTH_BUFFER_BIT)) { z.test=1; z.func=GL_ALWAYS; z.write=s.depthWrite; } if (depth && (what&GL_STENCIL_BUFFER_BIT)) { z.on=1; z.stencil=GL_ALWAYS; z.fail=z.zfail=z.pass=GL_REPLACE; z.read=255; z.written=s.written; d.reference=d.referenceBack=s.stencilClear; }
    d.pipeline=pipeline(k); d.recipe=lastBuilt; d.own=-1; d.depth=depthState(z); Builtin b{}; b.color=V4{s.clear[0],s.clear[1],s.clear[2],s.clear[3]}; b.cutoff=s.z; auto at=frame.room(sizeof b,256); memcpy(at.cpu,&b,sizeof b); d.builtin=at.b; d.builtinAt=at.at;
    d.view[2]=to.w; d.view[3]=to.h; if (s.scissor) memcpy(d.scissor,s.scissorBox,sizeof d.scissor); else { d.scissor[2]=to.w; d.scissor[3]=to.h; } d.count=3; d.instances=1; frame.draws.push_back(d);
}
void read(id<MTLTexture> t,int level,int x,int y,int w,int h,void* out) {
    if (t==frame.moved) back(); if (!frame.left.empty()) gone(t);
    auto b=[frame.dev newBufferWithLength:size_t(w)*4*h options:MTLResourceStorageModeShared]; Move m{}; m.fromTexture=t; m.toBuffer=b; m.row=size_t(w)*4; m.level=level; m.fx=x;m.fy=y;m.w=w;m.h=h; frame.move(m,false); frame.keep.push_back(b); frame.send(false,true);
    int row=(pack.row?pack.row:w)*4; for (int j=0;j<h;++j) memcpy((char*)out+size_t(j+pack.skipRows)*row+pack.skipPixels*4,(const char*)b.contents+size_t(j)*w*4,size_t(w)*4);
}
bool* flag(unsigned what) {
    switch (what) { case GL_ALPHA_TEST:return &s.alpha; case GL_BLEND:return &s.blend; case GL_DEPTH_TEST:return &s.depth; case GL_CULL_FACE:return &s.cull; case GL_FOG:return &s.fog; case GL_LIGHTING:return &s.lighting; case GL_STENCIL_TEST:return &s.stencil; case GL_SCISSOR_TEST:return &s.scissor;
        case GL_POLYGON_OFFSET_FILL:return &s.offset; case GL_RESCALE_NORMAL:return &s.rescale; case GL_NORMALIZE:return &s.normalize; case GL_COLOR_MATERIAL:return &s.material; case GL_COLOR_LOGIC_OP:return &logic; case GL_TEXTURE_GEN_S:return &gen[0]; case GL_TEXTURE_GEN_T:return &gen[1]; case GL_TEXTURE_GEN_R:return &gen[2]; case GL_TEXTURE_GEN_Q:return &gen[3]; case GL_TEXTURE_2D:return &s.tex[s.unit]; }
    if (what>=GL_LIGHT0 && what<GL_LIGHT0+8) return &s.light[what-GL_LIGHT0];
    return nullptr;
}
int slotOf(unsigned what) { return what==GL_VERTEX_ARRAY?Position:what==GL_COLOR_ARRAY?Color:what==GL_NORMAL_ARRAY?Normal:what==GL_TEXTURE_COORD_ARRAY&&c.unit<2?Uv0+int(c.unit):-1; }
void point(int slot,int size,unsigned type,bool unit,int stride,const void* at) { if (slot<0) return; auto& a=c.a[slot]; a.size=size; a.type=type; a.unit=unit; a.stride=stride; a.at=(const char*)at; a.vbo=c.vbo; }
void multiply(const Mat& m) { auto& t=top(); t=matrix_multiply(t,m); dirty=true; }
void corner(float x,float y,float z) { auto& v=s; Corner q{x,y,z,{uint8_t(simd_clamp(v.color.x,0.f,1.f)*255+.5f),uint8_t(simd_clamp(v.color.y,0.f,1.f)*255+.5f),uint8_t(simd_clamp(v.color.z,0.f,1.f)*255+.5f),uint8_t(simd_clamp(v.color.w,0.f,1.f)*255+.5f)},v.normal.x,v.normal.y,v.normal.z,v.uv[0].x,v.uv[0].y,v.uv[1].x,v.uv[1].y}; now.corners.push_back(q); }
void set(int at,const float* v,size_t n) { if (at<0 || !program) return; auto& p=programs[program]; if (at>=int(p.code.uniforms.size())) { int i=at-1000; if (i>=0 && i<int(p.units.size())) p.units[i]=int(v[0]); return; } auto& u=p.code.uniforms[at]; memcpy(p.values.data()+u.offset,v,std::min(n*4,size_t(u.size))); p.dirty=true; }
void whole(int at,int v) { if (at>=1000) { float f=v; set(at,&f,1); return; } if (at<0||!program) return; auto& u=programs[program].code.uniforms[at]; if (u.type=="float") { float f=v; set(at,&f,1); } else set(at,(const float*)&v,1); }
int uniformPlace(ProgramObject& p,const std::string& asked) { std::string name=asked.substr(0,asked.find('[')); for (size_t i=0;i<p.code.uniforms.size();++i) if (p.code.uniforms[i].name==name) return i; for (size_t i=0;i<p.code.samplers.size();++i) if (p.code.samplers[i].name==name) return 1000+i; return -1; }
} // namespace

// ---- Switches and simple state ----
static void turn(unsigned what,bool on) { if (auto* f=flag(what)) { if (*f!=on) { *f=on; dirty=true; } } else if (what!=GL_LINE_SMOOTH && what!=GL_DITHER && what!=GL_MULTISAMPLE) doubt("switch "+std::to_string(what)); }
API void glEnable(GLenum w) { LISTED(glEnable(w)); turn(w,true); }
API void glDisable(GLenum w) { LISTED(glDisable(w)); turn(w,false); }
API GLboolean glIsEnabled(GLenum w) { auto* f=flag(w); return f && *f; }
API void glBlendFunc(GLenum a,GLenum b) { LISTED(glBlendFunc(a,b)); s.src=s.sa=a; s.dst=s.da=b; }
API void glBlendFuncSeparate(GLenum a,GLenum b,GLenum x,GLenum y) { LISTED(glBlendFuncSeparate(a,b,x,y)); s.src=a;s.dst=b;s.sa=x;s.da=y; }
API void glBlendEquation(GLenum e) { if (e!=GL_FUNC_ADD) doubt("blend equation "+std::to_string(e)); }
API void glAlphaFunc(GLenum f,GLclampf r) { LISTED(glAlphaFunc(f,r)); s.alphaFunc=f; if (s.cutoff!=r) { s.cutoff=r; dirty=true; } }
API void glDepthFunc(GLenum f) { LISTED(glDepthFunc(f)); s.depthFunc=f; }
API void glDepthMask(GLboolean m) { LISTED(glDepthMask(m)); s.depthWrite=m; }
API void glColorMask(GLboolean r,GLboolean g,GLboolean b,GLboolean a) { LISTED(glColorMask(r,g,b,a)); s.mask=(r?1:0)|(g?2:0)|(b?4:0)|(a?8:0); }
API void glCullFace(GLenum f) { LISTED(glCullFace(f)); s.cullFace=f; }
API void glFrontFace(GLenum f) { if (f!=GL_CCW) doubt("front face"); }
API void glShadeModel(GLenum m) { LISTED(glShadeModel(m)); s.shade=m; }
// Apple's OpenGL draws lines of 16 pixels at most, and Lunar asks for 20.
API void glLineWidth(GLfloat w) { LISTED(glLineWidth(w)); s.line=std::min(w,16.f); }
API void glPolygonOffset(GLfloat f,GLfloat u) { LISTED(glPolygonOffset(f,u)); s.slope=f; s.units=u; }
API void glPolygonMode(GLenum,GLenum m) { if (m!=GL_FILL) doubt("polygon mode"); }
API void glHint(GLenum,GLenum) {}
API void glStencilFunc(GLenum f,GLint r,GLuint m) { s.stencilFunc=s.stencilBack=f; s.reference=s.referenceBack=r; s.read=s.readBack=m; }
API void glStencilFuncSeparate(GLenum side,GLenum f,GLint r,GLuint m) { if (side!=GL_BACK) { s.stencilFunc=f; s.reference=r; s.read=m; } if (side!=GL_FRONT) { s.stencilBack=f; s.referenceBack=r; s.readBack=m; } }
API void glStencilOp(GLenum f,GLenum z,GLenum p) { s.fail=f; s.zfail=z; s.zpass=p; }
API void glStencilMask(GLuint m) { s.written=m; }
API void glClearStencil(GLint v) { s.stencilClear=v; }
API void glClearColor(GLclampf r,GLclampf g,GLclampf b,GLclampf a) { s.clear[0]=r;s.clear[1]=g;s.clear[2]=b;s.clear[3]=a; }
API void glClearDepth(GLclampd z) { s.z=z; }
API void glClear(GLbitfield w) { LISTED(glClear(w)); clear(w); }
API void glViewport(GLint x,GLint y,GLsizei w,GLsizei h) { s.view[0]=x;s.view[1]=y;s.view[2]=w;s.view[3]=h; }
API void glScissor(GLint x,GLint y,GLsizei w,GLsizei h) { s.scissorBox[0]=x;s.scissorBox[1]=y;s.scissorBox[2]=w;s.scissorBox[3]=h; }
API void glFogi(GLenum p,GLint v) { if (p==GL_FOG_MODE) s.fogMode=v; else if (p!=0x855A) glFogf(p,v); dirty=true; }
API void glFogf(GLenum p,GLfloat v) { if (p==GL_FOG_MODE) s.fogMode=v; else if (p==GL_FOG_START) s.start=v; else if (p==GL_FOG_END) s.end=v; else if (p==GL_FOG_DENSITY) s.density=v; dirty=true; }
API void glFogfv(GLenum p,const GLfloat* v) { if (p==GL_FOG_COLOR) { s.fogColor=V4{v[0],v[1],v[2],v[3]}; dirty=true; } else glFogf(p,v[0]); }
API void glLightfv(GLenum l,GLenum p,const GLfloat* v) { auto& q=s.lights[l-GL_LIGHT0&7]; V4 a{v[0],v[1],v[2],v[3]}; if (p==GL_AMBIENT) q.ambient=a; else if (p==GL_DIFFUSE) q.diffuse=a; else if (p==GL_POSITION) q.position=matrix_multiply(stacks[0].back(),a); dirty=true; if (p==GL_POSITION && v[3]==0) q.position.xyz=simd_normalize(q.position.xyz); }
API void glLightModelfv(GLenum p,const GLfloat* v) { if (p==GL_LIGHT_MODEL_AMBIENT) { s.ambient=V4{v[0],v[1],v[2],v[3]}; dirty=true; } }
API void glColorMaterial(GLenum,GLenum m) { s.materialOf=m; }
API void glMaterialfv(GLenum,GLenum p,const GLfloat* v) { V4 a{v[0],v[1],v[2],v[3]}; if (p==GL_AMBIENT||p==GL_AMBIENT_AND_DIFFUSE) s.matAmbient=a; if (p==GL_DIFFUSE||p==GL_AMBIENT_AND_DIFFUSE) s.matDiffuse=a; dirty=true; }
API void glPushAttrib(GLbitfield m) { kept.push_back({m,s}); }
API void glPopAttrib(void) {
    if (kept.empty()) return; auto [m,o]=kept.back(); kept.pop_back(); State n=s;
    if (m&GL_ENABLE_BIT) { n.alpha=o.alpha;n.blend=o.blend;n.depth=o.depth;n.cull=o.cull;n.fog=o.fog;n.lighting=o.lighting;n.stencil=o.stencil;n.scissor=o.scissor;n.offset=o.offset;n.rescale=o.rescale;n.normalize=o.normalize;n.material=o.material; memcpy(n.light,o.light,sizeof n.light); memcpy(n.tex,o.tex,sizeof n.tex); }
    if (m&GL_COLOR_BUFFER_BIT) { n.alpha=o.alpha;n.alphaFunc=o.alphaFunc;n.cutoff=o.cutoff;n.blend=o.blend;n.src=o.src;n.dst=o.dst;n.sa=o.sa;n.da=o.da;n.mask=o.mask; memcpy(n.clear,o.clear,sizeof n.clear); }
    if (m&GL_DEPTH_BUFFER_BIT) { n.depth=o.depth;n.depthFunc=o.depthFunc;n.depthWrite=o.depthWrite;n.z=o.z; } if (m&GL_VIEWPORT_BIT) memcpy(n.view,o.view,sizeof n.view); if (m&GL_TRANSFORM_BIT) n.matrixMode=o.matrixMode; if (m&GL_CURRENT_BIT) { n.color=o.color;n.normal=o.normal; for (int i=0;i<8;++i) n.uv[i]=o.uv[i]; }
    if (m&GL_TEXTURE_BIT) { n.unit=o.unit; memcpy(n.bound,o.bound,sizeof n.bound); memcpy(n.tex,o.tex,sizeof n.tex); } if (m&GL_LIGHTING_BIT) { n.lighting=o.lighting;n.material=o.material;n.shade=o.shade;n.ambient=o.ambient; memcpy(n.light,o.light,sizeof n.light); for (int i=0;i<8;++i) n.lights[i]=o.lights[i]; }
    if (m&GL_FOG_BIT) { n.fog=o.fog;n.fogMode=o.fogMode;n.fogColor=o.fogColor;n.start=o.start;n.end=o.end;n.density=o.density; } if (m&GL_STENCIL_BUFFER_BIT) { n.stencil=o.stencil;n.stencilFunc=o.stencilFunc;n.reference=o.reference;n.read=o.read;n.stencilBack=o.stencilBack;n.referenceBack=o.referenceBack;n.readBack=o.readBack;n.written=o.written;n.fail=o.fail;n.zfail=o.zfail;n.zpass=o.zpass;n.stencilClear=o.stencilClear; }
    if (m&GL_SCISSOR_BIT) { n.scissor=o.scissor; memcpy(n.scissorBox,o.scissorBox,sizeof n.scissorBox); } if (m&GL_POLYGON_BIT) { n.cull=o.cull;n.cullFace=o.cullFace;n.offset=o.offset;n.slope=o.slope;n.units=o.units; } if (m&GL_LINE_BIT) n.line=o.line;
    s=n; dirty=true;
}

API void glLogicOp(GLenum o) { LISTED(glLogicOp(o)); logicOp=o; }
API void glPointSize(GLfloat) {}
API void glDepthRange(GLclampd a,GLclampd b) { if (a!=0||b!=1) doubt("depth range"); }
API void glPixelTransferi(GLenum,GLint v) { if (v) doubt("pixel transfer"); }
API void glTexGeni(GLenum c,GLenum p,GLint v) { LISTED(glTexGeni(c,p,v)); if (p!=GL_TEXTURE_GEN_MODE||(v!=GL_EYE_LINEAR&&v!=GL_OBJECT_LINEAR)) { doubt("made coordinates "+std::to_string(v)); return; } genHow[c-GL_S&3]=v; }
API void glTexGenfv(GLenum c,GLenum p,const GLfloat* v) { V4 a{v[0],v[1],v[2],v[3]}; if (list) { doubt("made coordinates in a list"); return; } if (p==GL_OBJECT_PLANE) genObject[c-GL_S&3]=a; else if (p==GL_EYE_PLANE) genEye[c-GL_S&3]=matrix_multiply(simd_transpose(simd_inverse(stacks[0].back())),a); else glTexGeni(c,p,int(v[0])); }

// ---- Matrices ----
API void glMatrixMode(GLenum m) { LISTED(glMatrixMode(m)); s.matrixMode=m; }
API void glLoadIdentity(void) { LISTED(glLoadIdentity()); ready(); top()=matrix_identity_float4x4; dirty=true; }
API void glPushMatrix(void) { LISTED(glPushMatrix()); ready(); auto& k=stacks[s.matrixMode==GL_MODELVIEW?0:s.matrixMode==GL_PROJECTION?1:2+s.unit]; Mat m=k.back(); k.push_back(m); }
API void glPopMatrix(void) { LISTED(glPopMatrix()); auto& k=stacks[s.matrixMode==GL_MODELVIEW?0:s.matrixMode==GL_PROJECTION?1:2+s.unit]; if (k.size()>1) k.pop_back(); else error=GL_STACK_UNDERFLOW; dirty=true; }
API void glRotated(GLdouble a,GLdouble x,GLdouble y,GLdouble z);
API void glMultMatrixf(const GLfloat* v) { Mat m; memcpy(&m,v,64); if (list) { list->push_back([m]{ multiply(m); }); return; } multiply(m); }
API void glLoadMatrixf(const GLfloat* v) { Mat m; memcpy(&m,v,64); if (list) { list->push_back([m]{ top()=m; dirty=true; }); return; } top()=m; dirty=true; }
API void glTranslatef(GLfloat x,GLfloat y,GLfloat z) { LISTED(glTranslatef(x,y,z)); auto& m=top(); m.columns[3]=m.columns[0]*x+m.columns[1]*y+m.columns[2]*z+m.columns[3]; dirty=true; }
API void glTranslated(GLdouble x,GLdouble y,GLdouble z) { glTranslatef(x,y,z); }
API void glScalef(GLfloat x,GLfloat y,GLfloat z) { LISTED(glScalef(x,y,z)); auto& m=top(); m.columns[0]*=x; m.columns[1]*=y; m.columns[2]*=z; dirty=true; }
API void glScaled(GLdouble x,GLdouble y,GLdouble z) { glScalef(x,y,z); }
API void glRotatef(GLfloat a,GLfloat x,GLfloat y,GLfloat z) { LISTED(glRotatef(a,x,y,z)); float l=sqrtf(x*x+y*y+z*z); if (l==0) return; x/=l;y/=l;z/=l; float r=a*float(M_PI)/180,co=cosf(r),si=sinf(r),o=1-co;
    Mat m; m.columns[0]=V4{x*x*o+co,y*x*o+z*si,x*z*o-y*si,0}; m.columns[1]=V4{x*y*o-z*si,y*y*o+co,y*z*o+x*si,0}; m.columns[2]=V4{x*z*o+y*si,y*z*o-x*si,z*z*o+co,0}; m.columns[3]=V4{0,0,0,1}; multiply(m); }
API void glOrtho(GLdouble l,GLdouble r,GLdouble b,GLdouble t,GLdouble n,GLdouble f) { LISTED(glOrtho(l,r,b,t,n,f)); Mat m{}; m.columns[0].x=2/(r-l); m.columns[1].y=2/(t-b); m.columns[2].z=-2/(f-n); m.columns[3]=V4{float(-(r+l)/(r-l)),float(-(t+b)/(t-b)),float(-(f+n)/(f-n)),1}; multiply(m); }

API void glRotated(GLdouble a,GLdouble x,GLdouble y,GLdouble z) { glRotatef(a,x,y,z); }
API void glMultMatrixd(const GLdouble* v) { float f[16]; for (int i=0;i<16;++i) f[i]=v[i]; glMultMatrixf(f); }
API void glLoadMatrixd(const GLdouble* v) { float f[16]; for (int i=0;i<16;++i) f[i]=v[i]; glLoadMatrixf(f); }

// ---- Corners one by one, and lists ----
API void glColor4f(GLfloat r,GLfloat g,GLfloat b,GLfloat a) { if (drawing) now.has|=1; else LISTED(glColor4f(r,g,b,a)); s.color=V4{r,g,b,a}; dirty=true; }
API void glColor3f(GLfloat r,GLfloat g,GLfloat b) { glColor4f(r,g,b,1); }
API void glColor4ub(GLubyte r,GLubyte g,GLubyte b,GLubyte a) { glColor4f(r/255.f,g/255.f,b/255.f,a/255.f); }
API void glNormal3f(GLfloat x,GLfloat y,GLfloat z) { if (drawing) now.has|=2; else LISTED(glNormal3f(x,y,z)); s.normal=V4{x,y,z,0}; dirty=true; }
API void glTexCoord2f(GLfloat u,GLfloat v) { if (drawing) now.has|=4; else LISTED(glTexCoord2f(u,v)); s.uv[0]=V4{u,v,0,1}; dirty=true; }
API void glMultiTexCoord2f(GLenum t,GLfloat u,GLfloat v) { if (drawing) now.has|=t==GL_TEXTURE0?4:8; else LISTED(glMultiTexCoord2f(t,u,v)); s.uv[(t-GL_TEXTURE0)&7]=V4{u,v,0,1}; dirty=true; }
API void glBegin(GLenum m) { ready(); now.corners.clear(); now.has=0; now.mode=m; drawing=true; }
API void glVertex3f(GLfloat x,GLfloat y,GLfloat z) { corner(x,y,z); }
API void glVertex2f(GLfloat x,GLfloat y) { corner(x,y,0); }
API void glVertex3d(GLdouble x,GLdouble y,GLdouble z) { corner(x,y,z); }
API void glVertex2d(GLdouble x,GLdouble y) { corner(x,y,0); }
API void glVertex2i(GLint x,GLint y) { corner(x,y,0); }
API void glVertex3i(GLint x,GLint y,GLint z) { corner(x,y,z); }
API void glTexCoord2d(GLdouble u,GLdouble v) { glTexCoord2f(u,v); }
API void glColor3d(GLdouble r,GLdouble g,GLdouble b) { glColor4f(r,g,b,1); }
API void glColor4d(GLdouble r,GLdouble g,GLdouble b,GLdouble a) { glColor4f(r,g,b,a); }
API void glColor3ub(GLubyte r,GLubyte g,GLubyte b) { glColor4ub(r,g,b,255); }
API void glNormal3b(GLbyte x,GLbyte y,GLbyte z) { glNormal3f(x/127.f,y/127.f,z/127.f); }
API void glNormal3d(GLdouble x,GLdouble y,GLdouble z) { glNormal3f(x,y,z); }
API void glMultiTexCoord2s(GLenum t,GLshort u,GLshort v) { glMultiTexCoord2f(t,u,v); }
API void glMultiTexCoord2d(GLenum t,GLdouble u,GLdouble v) { glMultiTexCoord2f(t,u,v); }
API GLboolean glIsList(GLuint n) { return lists.count(n); }
API void glCallLists(GLsizei n,GLenum t,const GLvoid* p) { for (int i=0;i<n;++i) glCallList(listBase+(t==GL_UNSIGNED_INT||t==GL_INT?((const GLuint*)p)[i]:t==GL_UNSIGNED_SHORT||t==GL_SHORT?((const GLushort*)p)[i]:((const GLubyte*)p)[i])); }
API void glListBase(GLuint b) { listBase=b; }
API void glEnd(void) { drawing=false; if (!list) { show(now); return; } auto m=mesh(); *m=now; m->after=s.color; m->sets=m->has&1; listed(m); }
API GLuint glGenLists(GLsizei n) { GLuint f; if (n==1) f=listNumbers.take(); else { f=listNumbers.next; listNumbers.next+=n; } for (GLsizei i=0;i<n;++i) lists[f+i]; return f; }
API void glNewList(GLuint n,GLenum m) { ready(); if (m!=GL_COMPILE) doubt("lists that draw at once"); lists[n].clear(); list=&lists[n]; compiling=n; }
API void glEndList(void) { for (auto& m:unsent) if (!m->corners.empty()) m->b=[frame.dev newBufferWithBytes:m->corners.data() length:m->corners.size()*sizeof(Corner) options:MTLResourceStorageModeShared]; unsent.clear(); tail=nullptr; list=nullptr; compiling=0; }
API void glCallList(GLuint n) { LISTED(glCallList(n)); auto f=lists.find(n); if (f==lists.end()) return; for (size_t i=0;i<f->second.size();++i) f->second[i](); }
API void glDeleteLists(GLuint n,GLsizei many) { for (GLsizei i=0;i<many;++i) if (lists.erase(n+i)) listNumbers.give(n+i); }

// ---- Arrays and buffers ----
static unsigned copyFrom,copyTo;
API void glClientActiveTexture(GLenum t) { c.unit=t-GL_TEXTURE0; }
API void glEnableClientState(GLenum w) { int i=slotOf(w); if (i>=0) c.a[i].on=true; }
API void glDisableClientState(GLenum w) { int i=slotOf(w); if (i>=0) c.a[i].on=false; }
API void glVertexPointer(GLint n,GLenum t,GLsizei st,const GLvoid* p) { point(Position,n,t,false,st,p); }
API void glColorPointer(GLint n,GLenum t,GLsizei st,const GLvoid* p) { point(Color,n,t,true,st,p); }
API void glNormalPointer(GLenum t,GLsizei st,const GLvoid* p) { point(Normal,3,t,true,st,p); }
API void glTexCoordPointer(GLint n,GLenum t,GLsizei st,const GLvoid* p) { point(slotOf(GL_TEXTURE_COORD_ARRAY),n,t,false,st,p); }
API void glEnableVertexAttribArray(GLuint i) { if (i<16) c.a[i].on=true; }
API void glDisableVertexAttribArray(GLuint i) { if (i<16) c.a[i].on=false; }
API void glVertexAttribPointer(GLuint i,GLint n,GLenum t,GLboolean unit,GLsizei st,const GLvoid* p) { if (i<16) point(i,n,t,unit,st,p); }
API void glVertexAttribDivisorARB(GLuint i,GLuint d) { if (i<16) c.a[i].step=d; }
API void glPushClientAttrib(GLbitfield m) { keptClients.push_back({m,c}); }
API void glPopClientAttrib(void) { if (keptClients.empty()) return; if (keptClients.back().first&GL_CLIENT_VERTEX_ARRAY_BIT) c=keptClients.back().second; keptClients.pop_back(); }
API void glDrawArrays(GLenum m,GLint f,GLsizei n) { if (n<=0) return; if (list) { bake(m,f,n); return; } if ((m==GL_LINES||m==GL_LINE_STRIP) && s.line>1.01f && !program) { Mesh e; gather(&e,m,f,n); thick(e); return; } arrays(m,f,n,1); }
API void glMultiDrawArrays(GLenum m,const GLint* f,const GLsizei* n,GLsizei many) { if (many>0) arrays(m,0,0,1,f,n,many); }
API void glDrawArraysInstancedARB(GLenum m,GLint f,GLsizei n,GLsizei many) { if (n>0&&many>0) arrays(m,f,n,many); }
API void glDrawElements(GLenum m,GLsizei n,GLenum t,const GLvoid* p) { if (n<=0) return; if (list) { doubt("numbered corners in a list"); return; } if (m==GL_LINES||m==GL_LINE_STRIP) { doubt("numbered lines"); return; }
    const char* at=(const char*)p; if (elementBuffer) { auto& b=buffers[elementBuffer]; if (!b.b) return; at=(const char*)b.b.contents+uintptr_t(p); } auto get=[&](int i) -> uint32_t { return t==GL_UNSIGNED_INT?((const uint32_t*)at)[i]:t==GL_UNSIGNED_SHORT?((const uint16_t*)at)[i]:((const uint8_t*)at)[i]; };
    std::vector<uint32_t> o; if (m==GL_QUADS) { for (int i=0;i+3<n;i+=4) for (int k:{0,1,2,0,2,3}) o.push_back(get(i+k)); m=GL_TRIANGLES; } else if (m==GL_TRIANGLE_FAN||m==GL_POLYGON) { for (int i=1;i+1<n;++i) { o.push_back(get(0)); o.push_back(get(i)); o.push_back(get(i+1)); } m=GL_TRIANGLES; } else for (int i=0;i<n;++i) o.push_back(get(i));
    arrays(m,0,int(o.size()),1,nullptr,nullptr,0,&o); }
API void glCopyBufferSubData(GLenum a,GLenum b,GLintptr from,GLintptr to,GLsizeiptr n) { ready(); auto& x=buffers[a==GL_COPY_READ_BUFFER?copyFrom:a==GL_ELEMENT_ARRAY_BUFFER?elementBuffer:c.vbo]; auto& y=buffers[b==GL_COPY_WRITE_BUFFER?copyTo:b==GL_ELEMENT_ARRAY_BUFFER?elementBuffer:c.vbo]; if (!x.b||!y.b||n<=0) return;
    // In order with this frame's draws, and through memory in between, as the ranges of one buffer may overlap.
    auto q=frame.room(n,256); bool first=x.used!=frame.number&&y.used!=frame.number; Move m{}; m.fromBuffer=x.b; m.from=from; m.toBuffer=q.b; m.to=q.at; m.bytes=n; frame.move(m,first); Move k{}; k.fromBuffer=q.b; k.from=q.at; k.toBuffer=y.b; k.to=to; k.bytes=n; frame.move(k,first); 
    // What comes later in this frame, to either of them, has to stay behind this copy: a write that went to the front of the frame would be copied over.
    x.used=std::max<uint64_t>(x.used,first?1:frame.number); y.used=std::max<uint64_t>(y.used,first?1:frame.number); }
API GLboolean glIsBuffer(GLuint b) { return buffers.count(b); }
API void glGenBuffers(GLsizei n,GLuint* o) { for (int i=0;i<n;++i) { o[i]=bufferNumbers.take(); buffers[o[i]]; } }
API void glDeleteBuffers(GLsizei n,const GLuint* o) { for (int i=0;i<n;++i) { auto f=buffers.find(o[i]); if (f==buffers.end()) continue; if (f->second.b) frame.keep.push_back(f->second.b); buffers.erase(f); bufferNumbers.give(o[i]); if (c.vbo==o[i]) c.vbo=0; if (elementBuffer==o[i]) elementBuffer=0; } }
API void glBindBuffer(GLenum t,GLuint b) { if (t==GL_COPY_READ_BUFFER) copyFrom=b; else if (t==GL_COPY_WRITE_BUFFER) copyTo=b; else if (t==GL_ARRAY_BUFFER) c.vbo=b; else if (t==GL_ELEMENT_ARRAY_BUFFER) elementBuffer=b; else doubt("buffer for "+std::to_string(t)); }
static Buffer& buffer(GLenum t) { return buffers[t==GL_ELEMENT_ARRAY_BUFFER?elementBuffer:t==GL_COPY_READ_BUFFER?copyFrom:t==GL_COPY_WRITE_BUFFER?copyTo:c.vbo]; }
API void glBufferData(GLenum t,GLsizeiptr n,const GLvoid* p,GLenum) { ready(); @autoreleasepool { auto& b=buffer(t); if (b.b) frame.keep.push_back(b.b); b.size=n; b.b=[frame.dev newBufferWithLength:std::max<size_t>(n,16) options:MTLResourceStorageModeShared]; if (!b.b) fail("buffer"); if (p) memcpy(b.b.contents,p,n); b.used=0; } }
API void glBufferSubData(GLenum t,GLintptr at,GLsizeiptr n,const GLvoid* p) { auto& b=buffer(t); if (!b.b||n<=0) return;
    // Frames on their way may still read the old bytes, so the new ones go in with this frame's work.
    if (!b.used) { memcpy((char*)b.b.contents+at,p,n); return; } auto q=frame.room(n,16); memcpy(q.cpu,p,n); Move m{}; m.fromBuffer=q.b; m.from=q.at; m.toBuffer=b.b; m.to=at; m.bytes=n; frame.move(m,b.used!=frame.number); }
API void glGetBufferSubData(GLenum t,GLintptr at,GLsizeiptr n,GLvoid* p) { auto& b=buffer(t); if (!b.b) return; if (b.used) frame.send(false,true); memcpy(p,(char*)b.b.contents+at,n); }

// ---- Textures ----
API void glActiveTexture(GLenum t) { LISTED(glActiveTexture(t)); s.unit=(t-GL_TEXTURE0)&7; }
API void glGenTextures(GLsizei n,GLuint* o) { for (int i=0;i<n;++i) { o[i]=textureNumbers.take(); auto t=std::make_unique<Texture>(); t->name=o[i]; t->min=0x2702; textures[o[i]]=std::move(t); } }
API void glBindTexture(GLenum k,GLuint n) { LISTED(glBindTexture(k,n)); if (k!=GL_TEXTURE_2D) { doubt("texture of kind "+std::to_string(k)); return; } if (!n) { s.bound[s.unit]=nullptr; return; } auto& t=textures[n]; if (!t) { t=std::make_unique<Texture>(); t->name=n; textureNumbers.mine(n); } s.bound[s.unit]=t.get(); }
API void glDeleteTextures(GLsizei n,const GLuint* o) { for (int i=0;i<n;++i) { auto f=textures.find(o[i]); if (f==textures.end()) continue; auto* t=f->second.get(); for (auto& b:s.bound) if (b==t) b=nullptr; for (auto& k:kept) for (auto& b:k.second.bound) if (b==t) b=nullptr; for (auto& k:fbos) for (auto& a:k.second.color) if (a.texture==t) a.texture=nullptr; if (t->t && t->t==frame.moved) frame.moved=nil; if (t->t) { ends(t->t); frame.keep.push_back(t->t); } if (t->seen) frame.keep.push_back(t->seen); if (t->tiles) frame.keep.push_back(t->tiles); textures.erase(f); textureNumbers.give(o[i]); } }
API void glTexParameterf(GLenum,GLenum p,GLfloat v) { auto* t=bound(); if (!t) return; unsigned i=v; switch (p) { case GL_TEXTURE_MIN_FILTER:t->min=i; break; case GL_TEXTURE_MAG_FILTER:t->mag=i; break; case GL_TEXTURE_WRAP_S:t->s=i; break; case GL_TEXTURE_WRAP_T:t->r=i; break; case GL_TEXTURE_MAX_LEVEL:t->most=i; break; case 0x84FE:t->aniso=v; break; case 0x884C:if (i) doubt("texture that compares"); break; case GL_TEXTURE_MIN_LOD:case GL_TEXTURE_MAX_LOD:case GL_TEXTURE_LOD_BIAS:if (p==GL_TEXTURE_LOD_BIAS&&v!=0) doubt("texture bias"); break; default:doubt("texture parameter "+std::to_string(p)); } t->sampler=nil; }
API void glTexParameteri(GLenum k,GLenum p,GLint v) { glTexParameterf(k,p,v); }
static int proxyW,proxyH;
API void glTexImage2D(GLenum k,GLint level,GLint f,GLsizei w,GLsizei h,GLint,GLenum format,GLenum type,const GLvoid* p) { ready(); if (k==GL_PROXY_TEXTURE_2D) { bool fits=w<=16384&&h<=16384; proxyW=fits?w:0; proxyH=fits?h:0; return; } auto* t=bound(); if (!t||w<=0||h<=0) return;
    bool opaque=f==GL_RGB||f==GL_RGB8||f==3; if (f==GL_DEPTH_COMPONENT||format==GL_DEPTH_COMPONENT) { doubt("depth texture from memory"); return; }
    if (level==0) storage(*t,w,h,t->most<1000?t->most+1:1,opaque); else if (level>=t->levels) storage(*t,t->w,t->h,level+1,opaque); upload(*t,level,0,0,w,h,format,type,p); }
API void glTexSubImage2D(GLenum,GLint level,GLint x,GLint y,GLsizei w,GLsizei h,GLenum format,GLenum type,const GLvoid* p) { ready(); auto* t=bound(); if (t&&t->w&&level<t->levels) upload(*t,level,x,y,w,h,format,type,p); }
static void copyIn(int level,int x,int y,int fx,int fy,int w,int h) { auto* t=bound(); auto& f=target(); if (!t||!t->w) return; real(*t); Move m{}; m.w=w; m.h=h; m.x=x; m.y=y; m.fx=fx; m.fy=fy; m.level=level;
    if (t->depth) { m.fromTexture=f.depth.there(); m.toTexture=t->t; if (!m.fromTexture) return; if (fx||fy||x||y||w!=int(m.fromTexture.width)||h!=int(m.fromTexture.height)||w!=t->w||h!=t->h) { doubt("a part of the depth"); return; } }
    else { m.fromTexture=f.color[0].t(); if (!m.fromTexture) return; if (m.fromTexture==frame.moved) back(); m.toTexture=t->t; if (t->drawn) t->drawn=frame.number; }
    t->used=frame.number; frame.move(m,false); }
API void glCopyTexImage2D(GLenum,GLint level,GLenum f,GLint x,GLint y,GLsizei w,GLsizei h,GLint) { ready(); auto* t=bound(); if (!t) return; bool depth=f==GL_DEPTH_COMPONENT||f==0x81A5||f==0x81A6||f==0x81A7||f==0x88F0||f==0x84F9; storage(*t,w,h,1,false,depth); copyIn(level,0,0,x,y,w,h); }
API void glCopyTexSubImage2D(GLenum,GLint level,GLint x,GLint y,GLint fx,GLint fy,GLsizei w,GLsizei h) { ready(); copyIn(level,x,y,fx,fy,w,h); }
API void glPixelStorei(GLenum p,GLint v) { switch (p) { case GL_UNPACK_ROW_LENGTH:unpack.row=v; break; case GL_UNPACK_SKIP_ROWS:unpack.skipRows=v; break; case GL_UNPACK_SKIP_PIXELS:unpack.skipPixels=v; break; case GL_UNPACK_ALIGNMENT:unpack.align=v; break; case GL_PACK_ROW_LENGTH:pack.row=v; break; case GL_PACK_SKIP_ROWS:pack.skipRows=v; break; case GL_PACK_SKIP_PIXELS:pack.skipPixels=v; break; case GL_PACK_ALIGNMENT:pack.align=v; break; default:tell("pixel store"); } }
static void swizzle(GLenum format,void* p,size_t n) { if (format==GL_RGBA) { auto* q=(uint8_t*)p; for (size_t i=0;i<n;++i,q+=4) std::swap(q[0],q[2]); } else if (format!=GL_BGRA) doubt("reading format "+std::to_string(format)); }
API void glReadPixels(GLint x,GLint y,GLsizei w,GLsizei h,GLenum f,GLenum,GLvoid* p) { ready(); auto t=target().color[0].t(); if (!t) return; read(t,0,x,y,w,h,p); swizzle(f,p,size_t(w)*h); }
API void glGetTexImage(GLenum,GLint level,GLenum f,GLenum,GLvoid* p) { ready(); auto* t=bound(); if (!t||!t->w) return; real(*t); int w=std::max(1,t->w>>level),h=std::max(1,t->h>>level); read(t->t,level,0,0,w,h,p); swizzle(f,p,size_t(w)*h); }
API void glReadBuffer(GLenum) {}
API void glDrawBuffer(GLenum) {}
API void glDrawBuffers(GLsizei n,const GLenum*) { target().outputs=std::min(n,2); }

API void glTexEnvi(GLenum t,GLenum p,GLint v) { if (t!=GL_TEXTURE_ENV) { if (v) doubt("texture environment of "+std::to_string(t)); return; } auto& e=envs[s.unit]; if (list) { doubt("texture environment in a list"); return; }
    if (p==GL_TEXTURE_ENV_MODE) e.mode=v; else if (p==GL_COMBINE_RGB) e.rgb=v; else if (p==GL_COMBINE_ALPHA) e.alpha=v; else if (p>=GL_SOURCE0_RGB&&p<GL_SOURCE0_RGB+3) e.from[p-GL_SOURCE0_RGB]=v; else if (p>=GL_SOURCE0_ALPHA&&p<GL_SOURCE0_ALPHA+3) e.alphaFrom[p-GL_SOURCE0_ALPHA]=v;
    else if (p>=GL_OPERAND0_RGB&&p<GL_OPERAND0_RGB+3) e.of[p-GL_OPERAND0_RGB]=v; else if (p>=GL_OPERAND0_ALPHA&&p<GL_OPERAND0_ALPHA+3) e.alphaOf[p-GL_OPERAND0_ALPHA]=v; else if ((p==GL_RGB_SCALE||p==GL_ALPHA_SCALE)&&v==1) {} else doubt("texture environment "+std::to_string(p)); }
API void glTexEnvf(GLenum t,GLenum p,GLfloat v) { glTexEnvi(t,p,int(v)); }
API void glTexEnvfv(GLenum t,GLenum p,const GLfloat* v) { if (p==GL_TEXTURE_ENV_COLOR) envs[s.unit].color=V4{v[0],v[1],v[2],v[3]}; else glTexEnvi(t,p,int(v[0])); }
API void glGetTexEnviv(GLenum,GLenum p,GLint* o) { *o=p==GL_TEXTURE_ENV_MODE?envs[s.unit].mode:0; }

// ---- Framebuffers ----
API void glGenFramebuffers(GLsizei n,GLuint* o) { for (int i=0;i<n;++i) { o[i]=fboNumbers.take(); fbos[o[i]]; } }
API void glBindFramebuffer(GLenum,GLuint f) { ready(); framebuffer=f; if (!f&&!windowColor.t) fit(); }
API void glDeleteFramebuffers(GLsizei n,const GLuint* o) { for (int i=0;i<n;++i) { if (fbos.erase(o[i])) fboNumbers.give(o[i]); if (framebuffer==o[i]) framebuffer=0; } }
API void glFramebufferTexture2D(GLenum,GLenum a,GLenum,GLuint t,GLint) { auto& f=target(); Texture* x=t&&textures.count(t)?textures[t].get():nullptr; if (a==GL_DEPTH_ATTACHMENT) f.depth={x,nullptr}; else if (a-GL_COLOR_ATTACHMENT0<2) f.color[a-GL_COLOR_ATTACHMENT0]={x,nullptr}; }
API void glGenRenderbuffers(GLsizei n,GLuint* o) { for (int i=0;i<n;++i) { o[i]=renderNumbers.take(); renders[o[i]]; } }
API void glBindRenderbuffer(GLenum,GLuint r) { renderbuffer=r; }
API void glRenderbufferStorage(GLenum,GLenum f,GLsizei w,GLsizei h) { ready(); auto& r=renders[renderbuffer]; if (r.t) frame.keep.push_back(r.t); r.depth=f!=GL_RGBA8&&f!=GL_RGBA; r.w=w; r.h=h; r.t=nil; r.fresh=true; r.z=1; r.stencil=0; }
API void glFramebufferRenderbuffer(GLenum,GLenum a,GLenum,GLuint r) { auto& f=target(); Render* x=r?&renders[r]:nullptr; if (a==GL_COLOR_ATTACHMENT0) f.color[0]={nullptr,x}; else if (a==GL_DEPTH_ATTACHMENT||a==GL_DEPTH_STENCIL_ATTACHMENT) f.depth={nullptr,x}; }
API void glDeleteRenderbuffers(GLsizei n,const GLuint* o) { for (int i=0;i<n;++i) { auto f=renders.find(o[i]); if (f==renders.end()) continue; for (auto& k:fbos) if (k.second.depth.render==&f->second) k.second.depth={}; if (f->second.t) frame.keep.push_back(f->second.t); renders.erase(f); renderNumbers.give(o[i]); } }
API GLenum glCheckFramebufferStatus(GLenum) { return target().color[0].any()?GL_FRAMEBUFFER_COMPLETE:GL_FRAMEBUFFER_INCOMPLETE_ATTACHMENT; }

// ---- Programs ----
API GLuint glCreateShader(GLenum t) { shaders[shaderNames]={t,""}; return shaderNames++; }
API void glShaderSource(GLuint n,GLsizei many,const GLchar* const* p,const GLint* l) { std::string all; for (int i=0;i<many;++i) all+=l&&l[i]>=0?std::string(p[i],l[i]):std::string(p[i]); shaders[n].source=all; }
API void glCompileShader(GLuint) {}
API void glGetShaderiv(GLuint n,GLenum p,GLint* o) { *o=p==GL_SHADER_TYPE?shaders[n].type:p==GL_SHADER_SOURCE_LENGTH?shaders[n].source.size()+1:p==GL_INFO_LOG_LENGTH?0:1; }
API void glGetShaderSource(GLuint n,GLsizei m,GLsizei* l,GLchar* o) { auto& t=shaders[n].source; int k=std::min<int>(m-1,t.size()); memcpy(o,t.data(),k); o[k]=0; if (l) *l=k; }
API void glDeleteShader(GLuint n) { for (auto& [k,p]:programs) for (auto i:p.shaders) if (i==n) return; shaders.erase(n); }    // Goes with the program that still holds it.
API GLuint glCreateProgram(void) { programs[shaderNames]; return shaderNames++; }
API void glAttachShader(GLuint p,GLuint n) { programs[p].shaders.push_back(n); }
API void glDetachShader(GLuint p,GLuint n) { auto& v=programs[p].shaders; v.erase(std::remove(v.begin(),v.end(),n),v.end()); }
API void glGetAttachedShaders(GLuint p,GLsizei m,GLsizei* n,GLuint* o) { auto& v=programs[p].shaders; int k=std::min<int>(m,v.size()); for (int i=0;i<k;++i) o[i]=v[i]; if (n) *n=k; }
API void glBindAttribLocation(GLuint p,GLuint i,const GLchar* n) { programs[p].places[n]=i; }
API void glLinkProgram(GLuint n) { ready(); auto& p=programs[n]; std::string v,f; for (auto i:p.shaders) (shaders[i].type==GL_VERTEX_SHADER?v:f)+=shaders[i].source; p.code=glsl::link(v,f,p.places); p.linked=p.code.error.empty(); // One with corners only is refused: our mods then draw the way the game does.
    if (!p.linked && !f.empty()) doubt("a shader is not understood: "+p.code.error);
    p.values.assign(std::max(16,p.code.bytes),0); for (auto& u:p.code.uniforms) memcpy(p.values.data()+u.offset,u.first.data(),std::min(u.first.size()*4,size_t(u.size))); p.units.assign(p.code.samplers.size(),0); p.dirty=true; p.hash=hashOf(p.code.source);
    // Built from now on, beside the loading: the game links long before its first draw. So the list is enough, the texts need not come with it.
    if (p.linked) for (auto& r:known) if (r.code==p.hash) prepare(r,p.code.source);
    unlearn(n); std::vector<std::string> old; for (auto& [k,q]:pipelines) if (((const Look*)k.data())->program==n) old.push_back(k); for (auto& k:old) pipelines.erase(k); }
API void glGetProgramiv(GLuint n,GLenum w,GLint* o) { auto& p=programs[n]; *o=w==GL_LINK_STATUS||w==GL_VALIDATE_STATUS?p.linked:w==GL_ACTIVE_UNIFORMS?p.code.uniforms.size()+p.code.samplers.size():w==GL_ACTIVE_ATTRIBUTES?p.code.attributes.size():w==GL_ATTACHED_SHADERS?p.shaders.size():w==GL_ACTIVE_UNIFORM_MAX_LENGTH||w==GL_ACTIVE_ATTRIBUTE_MAX_LENGTH?64:0; }
/** Every change of packs makes all programs anew. The pipelines themselves stay: the next program with the same text takes them. */
API void glDeleteProgram(GLuint n) { auto f=programs.find(n); if (f==programs.end() || n==program) return; auto held=f->second.shaders; programs.erase(f); for (auto i:held) glDeleteShader(i);
    unlearn(n); std::vector<std::string> old; for (auto& [k,q]:pipelines) if (((const Look*)k.data())->program==n) old.push_back(k); for (auto& k:old) { pipelines.erase(k); builtIds.erase(k); } }
API void glUseProgram(GLuint p) { program=p; }
API void glValidateProgram(GLuint) {}
API GLint glGetUniformLocation(GLuint p,const GLchar* n) { return uniformPlace(programs[p],n); }
API GLint glGetAttribLocation(GLuint p,const GLchar* n) { for (auto& a:programs[p].code.attributes) if (a.name==n) return a.location; return -1; }
API void glUniform1i(GLint l,GLint a) { whole(l,a); }
API void glUniform2i(GLint l,GLint a,GLint b) { GLint v[]={a,b}; set(l,(float*)v,2); }
API void glUniform1f(GLint l,GLfloat a) { set(l,&a,1); }
API void glUniform2f(GLint l,GLfloat a,GLfloat b) { float v[]={a,b}; set(l,v,2); }
API void glUniform3f(GLint l,GLfloat a,GLfloat b,GLfloat d) { float v[]={a,b,d}; set(l,v,3); }
API void glUniform4f(GLint l,GLfloat a,GLfloat b,GLfloat d,GLfloat e) { float v[]={a,b,d,e}; set(l,v,4); }
API void glUniform1fv(GLint l,GLsizei n,const GLfloat* v) { set(l,v,1); if (n>1) doubt("array of float"); }
API void glUniform2fv(GLint l,GLsizei n,const GLfloat* v) { set(l,v,2); if (n>1) doubt("array of vec2"); }
API void glUniform3fv(GLint l,GLsizei n,const GLfloat* v) { if (n==1) { set(l,v,3); return; } std::vector<float> w(n*4); for (int i=0;i<n;++i) memcpy(&w[i*4],v+i*3,12); set(l,w.data(),w.size()); }
API void glUniform4fv(GLint l,GLsizei n,const GLfloat* v) { set(l,v,size_t(n)*4); }
API void glUniformMatrix4fv(GLint l,GLsizei n,GLboolean t,const GLfloat* v) { if (!t) { set(l,v,size_t(n)*16); return; } float w[16]; for (int i=0;i<16;++i) w[i]=v[(i%4)*4+i/4]; set(l,w,16); }
API void glUniformMatrix3fv(GLint l,GLsizei n,GLboolean t,const GLfloat* v) { if (n!=1) { doubt("array of mat3"); return; } float w[12]={}; for (int i=0;i<9;++i) w[i/3*4+i%3]=t?v[i%3*3+i/3]:v[i]; set(l,w,12); }
API void glUniformMatrix2fv(GLint l,GLsizei n,GLboolean t,const GLfloat* v) { if (n!=1) { doubt("array of mat2"); return; } float w[4]={v[0],t?v[2]:v[1],t?v[1]:v[2],v[3]}; set(l,w,4); }
API void glUniform3i(GLint l,GLint a,GLint b,GLint d) { GLint v[]={a,b,d}; set(l,(float*)v,3); }
API void glUniform4i(GLint l,GLint a,GLint b,GLint d,GLint e) { GLint v[]={a,b,d,e}; set(l,(float*)v,4); }
API void glUniform1iv(GLint l,GLsizei n,const GLint* v) { for (int i=0;i<n;++i) whole(l+i,v[i]); if (n>1&&l<1000) doubt("array of int"); }
API void glUniform2iv(GLint l,GLsizei,const GLint* v) { set(l,(const float*)v,2); }
API void glUniform3iv(GLint l,GLsizei,const GLint* v) { set(l,(const float*)v,3); }
API void glUniform4iv(GLint l,GLsizei,const GLint* v) { set(l,(const float*)v,4); }
API void glGetVertexAttribiv(GLuint i,GLenum p,GLint* o) { auto& a=c.a[i&15]; *o=p==GL_VERTEX_ATTRIB_ARRAY_ENABLED?a.on:p==GL_VERTEX_ATTRIB_ARRAY_SIZE?a.size:p==GL_VERTEX_ATTRIB_ARRAY_STRIDE?a.stride:p==GL_VERTEX_ATTRIB_ARRAY_TYPE?a.type:p==GL_VERTEX_ATTRIB_ARRAY_NORMALIZED?a.unit:p==GL_VERTEX_ATTRIB_ARRAY_BUFFER_BINDING?a.vbo:p==GL_VERTEX_ATTRIB_ARRAY_DIVISOR_ARB?a.step:0; }
API void glGetVertexAttribPointerv(GLuint i,GLenum,GLvoid** o) { *o=(void*)c.a[i&15].at; }
API void glGetBufferParameteriv(GLenum t,GLenum p,GLint* o) { *o=p==GL_BUFFER_SIZE?GLint(buffer(t).size):0; }
API void glGetUniformfv(GLuint n,GLint l,GLfloat* o) { auto& p=programs[n]; if (l>=0 && l<int(p.code.uniforms.size())) memcpy(o,p.values.data()+p.code.uniforms[l].offset,std::min(p.code.uniforms[l].size,64)); }
static GLenum typeOf(const std::string& t) { return t=="float"?GL_FLOAT:t=="vec2"?GL_FLOAT_VEC2:t=="vec3"?GL_FLOAT_VEC3:t=="vec4"?GL_FLOAT_VEC4:t=="mat4"?GL_FLOAT_MAT4:t=="mat3"?GL_FLOAT_MAT3:t=="sampler2D"?GL_SAMPLER_2D:GL_INT; }
API void glGetActiveUniform(GLuint n,GLuint i,GLsizei m,GLsizei* l,GLint* size,GLenum* type,GLchar* o) { auto& p=programs[n].code; auto& u=i<p.uniforms.size()?p.uniforms[i]:p.samplers[i-p.uniforms.size()]; int k=std::min<int>(m-1,u.name.size()); memcpy(o,u.name.data(),k); o[k]=0; if (l) *l=k; *size=u.count; *type=typeOf(u.type); }
API void glGetActiveAttrib(GLuint n,GLuint i,GLsizei m,GLsizei* l,GLint* size,GLenum* type,GLchar* o) { auto& a=programs[n].code.attributes[i]; int k=std::min<int>(m-1,a.name.size()); memcpy(o,a.name.data(),k); o[k]=0; if (l) *l=k; *size=1; *type=typeOf(a.type); }
API void glGetShaderInfoLog(GLuint,GLsizei m,GLsizei* l,GLchar* o) { if (m>0) *o=0; if (l) *l=0; }
API void glGetProgramInfoLog(GLuint n,GLsizei m,GLsizei* l,GLchar* o) { auto& t=programs[n].code.error; int k=std::max(0,std::min<int>(m-1,t.size())); memcpy(o,t.data(),k); if (m>0) o[k]=0; if (l) *l=k; }

// ---- Questions ----
API GLenum glGetError(void) { auto e=error; error=0; return e; }
API void glGetFloatv(GLenum p,GLfloat* o) { ready(); auto four=[&](V4 v) { for (int i=0;i<4;++i) o[i]=v[i]; }; switch (p) { case GL_MODELVIEW_MATRIX:memcpy(o,&stacks[0].back(),64); return; case GL_PROJECTION_MATRIX:memcpy(o,&stacks[1].back(),64); return; case GL_TEXTURE_MATRIX:memcpy(o,&stacks[2+s.unit].back(),64); return; case GL_CURRENT_COLOR:four(s.color); return; case GL_FOG_COLOR:four(s.fogColor); return; case GL_LIGHT_MODEL_AMBIENT:four(s.ambient); return;
        case GL_FOG_START:*o=s.start; return; case GL_FOG_END:*o=s.end; return; case GL_FOG_DENSITY:*o=s.density; return; case GL_LINE_WIDTH:*o=s.line; return; case GL_COLOR_CLEAR_VALUE:memcpy(o,s.clear,16); return; case GL_ALPHA_TEST_REF:*o=s.cutoff; return; case GL_POLYGON_OFFSET_FACTOR:*o=s.slope; return; case GL_POLYGON_OFFSET_UNITS:*o=s.units; return; case 0x84FF:*o=16; return; }
    GLint v[16]={}; glGetIntegerv(p,v); int n=p==GL_VIEWPORT||p==GL_SCISSOR_BOX?4:1; for (int i=0;i<n;++i) o[i]=v[i]; }
API void glGetDoublev(GLenum p,GLdouble* o) { float v[16]={}; glGetFloatv(p,v); int n=p==GL_MODELVIEW_MATRIX||p==GL_PROJECTION_MATRIX||p==GL_TEXTURE_MATRIX?16:p==GL_CURRENT_COLOR||p==GL_FOG_COLOR||p==GL_VIEWPORT||p==GL_COLOR_CLEAR_VALUE?4:1; for (int i=0;i<n;++i) o[i]=v[i]; }
API void glGetIntegerv(GLenum p,GLint* o) { ready(); switch (p) {
    case GL_CURRENT_PROGRAM:*o=program; break; case GL_TEXTURE_BINDING_2D:*o=bound()?bound()->name:0; break; case GL_VIEWPORT:memcpy(o,s.view,16); break; case GL_SCISSOR_BOX:memcpy(o,s.scissorBox,16); break; case GL_LIST_INDEX:*o=compiling; break; case GL_DEPTH_FUNC:*o=s.depthFunc; break; case GL_STENCIL_BITS:*o=8; break; case GL_DEPTH_BITS:*o=24; break;
    case GL_MAX_TEXTURE_IMAGE_UNITS:case GL_MAX_VERTEX_TEXTURE_IMAGE_UNITS:*o=16; break; case GL_MAX_COMBINED_TEXTURE_IMAGE_UNITS:*o=32; break; case GL_MAX_TEXTURE_UNITS:case GL_MAX_TEXTURE_COORDS:*o=8; break; case GL_MAX_VERTEX_ATTRIBS:*o=16; break; case GL_MAX_VERTEX_UNIFORM_COMPONENTS:case GL_MAX_FRAGMENT_UNIFORM_COMPONENTS:*o=4096; break; case GL_MAX_VARYING_FLOATS:*o=64; break; case GL_MAX_DRAW_BUFFERS:case GL_MAX_COLOR_ATTACHMENTS:*o=2; break; case GL_MAX_TEXTURE_SIZE:case GL_MAX_RENDERBUFFER_SIZE:*o=16384; break; case GL_MAX_ARRAY_TEXTURE_LAYERS_EXT:*o=2048; break;
    case GL_ACTIVE_TEXTURE:*o=GL_TEXTURE0+s.unit; break; case GL_CLIENT_ACTIVE_TEXTURE:*o=GL_TEXTURE0+c.unit; break; case GL_MATRIX_MODE:*o=s.matrixMode; break; case GL_COLOR_MATERIAL_PARAMETER:*o=s.materialOf; break; case GL_COLOR_MATERIAL_FACE:*o=GL_FRONT_AND_BACK; break; case GL_READ_FRAMEBUFFER_BINDING:*o=framebuffer; break; case GL_FRAMEBUFFER_BINDING:*o=framebuffer; break; case GL_ARRAY_BUFFER_BINDING:*o=c.vbo; break; case GL_ELEMENT_ARRAY_BUFFER_BINDING:*o=elementBuffer; break; case GL_BLEND_SRC:case GL_BLEND_SRC_RGB:*o=s.src; break; case GL_BLEND_DST:case GL_BLEND_DST_RGB:*o=s.dst; break; case GL_BLEND_SRC_ALPHA:*o=s.sa; break; case GL_BLEND_DST_ALPHA:*o=s.da; break;
    case GL_FOG_MODE:*o=s.fogMode; break; case GL_SHADE_MODEL:*o=s.shade; break; case GL_ALPHA_TEST_FUNC:*o=s.alphaFunc; break; case GL_CULL_FACE_MODE:*o=s.cullFace; break; case GL_FRONT_FACE:*o=GL_CCW; break; case GL_MODELVIEW_STACK_DEPTH:*o=stacks[0].size(); break; case GL_PROJECTION_STACK_DEPTH:*o=stacks[1].size(); break; case GL_TEXTURE_STACK_DEPTH:*o=stacks[2+s.unit].size(); break; case GL_MAX_TEXTURE_STACK_DEPTH:*o=10; break; case GL_STENCIL_FUNC:*o=s.stencilFunc; break; case GL_STENCIL_REF:*o=s.reference; break; case GL_STENCIL_VALUE_MASK:*o=s.read; break; case GL_STENCIL_WRITEMASK:*o=s.written; break; case GL_STENCIL_FAIL:*o=s.fail; break; case GL_STENCIL_PASS_DEPTH_FAIL:*o=s.zfail; break; case GL_STENCIL_PASS_DEPTH_PASS:*o=s.zpass; break; case GL_STENCIL_CLEAR_VALUE:*o=s.stencilClear; break;
    case GL_DEPTH_WRITEMASK:*o=s.depthWrite; break; case GL_UNPACK_ROW_LENGTH:*o=unpack.row; break; case GL_UNPACK_ALIGNMENT:*o=unpack.align; break; case GL_UNPACK_SKIP_ROWS:*o=unpack.skipRows; break; case GL_UNPACK_SKIP_PIXELS:*o=unpack.skipPixels; break; case GL_PACK_ALIGNMENT:*o=pack.align; break; case GL_READ_BUFFER:case GL_DRAW_BUFFER:*o=framebuffer?GL_COLOR_ATTACHMENT0:GL_BACK; break; case GL_MAX_SAMPLES:*o=1; break; case GL_SAMPLES:case GL_SAMPLE_BUFFERS:case GL_VERTEX_ARRAY_BINDING_APPLE:case GL_PIXEL_UNPACK_BUFFER_BINDING:*o=0; break;
    default:if (auto* f=flag(p)) *o=*f; else { *o=0; doubt("question "+std::to_string(p)); } } }
API void glGetBooleanv(GLenum p,GLboolean* o) { if (p==GL_COLOR_WRITEMASK) { for (int i=0;i<4;++i) o[i]=s.mask>>i&1; return; } GLint v[16]={}; glGetIntegerv(p,v); *o=v[0]!=0; }
API void glGetLightfv(GLenum l,GLenum p,GLfloat* o) { auto& q=s.lights[l-GL_LIGHT0&7]; V4 v=p==GL_AMBIENT?q.ambient:p==GL_DIFFUSE?q.diffuse:q.position; for (int i=0;i<4;++i) o[i]=v[i]; }
API void glGetTexLevelParameteriv(GLenum k,GLint level,GLenum p,GLint* o) { if (k==GL_PROXY_TEXTURE_2D) { *o=p==GL_TEXTURE_WIDTH?proxyW:p==GL_TEXTURE_HEIGHT?proxyH:0; return; } auto* t=bound(); *o=!t||!t->w||level>=t->levels?0:p==GL_TEXTURE_WIDTH?std::max(1,t->w>>level):p==GL_TEXTURE_HEIGHT?std::max(1,t->h>>level):p==GL_TEXTURE_INTERNAL_FORMAT?(t->opaque?GL_RGB8:GL_RGBA8):0; }
API void glGetTexParameteriv(GLenum,GLenum p,GLint* o) { auto* t=bound(); *o=!t?0:p==GL_TEXTURE_MIN_FILTER?t->min:p==GL_TEXTURE_MAG_FILTER?t->mag:p==GL_TEXTURE_WRAP_S?t->s:p==GL_TEXTURE_WRAP_T?t->r:p==GL_TEXTURE_MAX_LEVEL?t->most:0; }
API GLboolean glIsTexture(GLuint n) { return textures.count(n); }
API const GLubyte* glGetString(GLenum n) { switch (n) { case GL_VENDOR:return (const GLubyte*)"ATW"; case GL_RENDERER:return (const GLubyte*)"ATW Metal"; case GL_VERSION:return (const GLubyte*)"2.1 ATW Metal"; case GL_SHADING_LANGUAGE_VERSION:return (const GLubyte*)"1.20";
    case GL_EXTENSIONS:return (const GLubyte*)"GL_ARB_vertex_buffer_object GL_ARB_multitexture GL_ARB_texture_env_combine GL_ARB_framebuffer_object GL_EXT_framebuffer_object GL_EXT_blend_func_separate GL_ARB_shader_objects GL_ARB_vertex_shader GL_ARB_fragment_shader GL_ARB_shading_language_100 GL_ARB_draw_instanced GL_ARB_instanced_arrays GL_EXT_bgra GL_EXT_texture_filter_anisotropic GL_EXT_timer_query GL_ARB_texture_non_power_of_two GL_EXT_packed_depth_stencil GL_ARB_copy_buffer"; } return nullptr; }

// ---- Draws handed over in one piece ----
/** Ground and crowd bring their own Metal functions and draw with one call what took them dozens. OpenGL's state stays as it is. */
namespace {
struct Direct { uint32_t recipe; std::string key; id<MTLDepthStencilState> depth; uint8_t cull,layer; };
std::vector<Direct> directs;
int makeDirect(const std::string& text,const std::string& vertex,const std::string& pixel,const int* o) {
    ready(); Recipe r; memset(&r,0,sizeof r); std::string all=vertex+" "+pixel+"\n"+text; r.code=hashOf(all); auto& k=r.look; k.program=2; k.colors=1; k.color=1; k.mask=o[7]; k.blend=o[0]; if (k.blend) { k.src=o[1]; k.dst=o[2]; k.sa=o[3]; k.da=o[4]; }
    Depth z; memset(&z,0,sizeof z); if (o[5]) { z.test=1; z.func=o[5]; z.write=o[6]; } if (o[8]) { z.on=1; z.stencil=o[9]; z.fail=o[10]; z.zfail=o[11]; z.pass=o[12]; z.read=o[13]; z.written=o[14]; }
    texts[r.code]=all; bool there; { std::lock_guard<std::mutex> l(gate); there=made.count(key(r)); } if (!there) { prepare(r,all); fresh.push_back(r); }
    built.push_back({r,all,{}}); directs.push_back({uint32_t(built.size()-1),key(r),depthState(z),uint8_t(o[15]),uint8_t((o[5]==GL_LEQUAL||o[5]==GL_LESS?Draw::NEARER:o[5]?Draw::ODD:0)|(z.write?Draw::WRITES:0)|(z.on?Draw::ODD:0)|(!k.blend&&k.mask==15?Draw::SOLID:0))}); return directs.size();
}
id<MTLSamplerState> sharp() { static id<MTLSamplerState> r=[] { auto d=[MTLSamplerDescriptor new]; d.sAddressMode=d.tAddressMode=MTLSamplerAddressModeRepeat; return [frame.dev newSamplerStateWithDescriptor:d]; }(); return r; }
struct Entry { int recipe,kind,corners,first,instances,ranges,rangeCount,own; struct { int name,at; } from[4]; int picture[4],sharp,reference,none[2]; }; static_assert(sizeof(Entry)==96);
/** All or nothing: whether every entry can be drawn is known before the first one is. */
bool handDirect(const char* list,size_t listed,const char* records,size_t recorded) {
    auto* head=(const int*)list; if (listed<16 || head[0]!=1 || head[1]<0 || listed<16+size_t(head[1])*96 || head[2]<0 || size_t(head[2])>recorded) { doubt("a list of draws that is cut off"); return false; }
    ready(); int n=head[1]; size_t bytes=head[2]; auto* e=(const Entry*)(list+16); static std::vector<id<MTLRenderPipelineState>> pipes; pipes.assign(n,nil);
    for (int i=0;i<n;++i) { auto& x=e[i]; if (!x.recipe) continue; if (x.recipe<0||size_t(x.recipe)>directs.size()||(x.kind!=0&&x.kind!=1&&x.kind!=4)) { doubt("an unknown recipe"); return false; }
        { auto& q=directs[x.recipe-1]; std::shared_future<id<MTLRenderPipelineState>> f; { std::lock_guard<std::mutex> l(gate); f=made[q.key]; } if (!f.valid() || f.wait_for(std::chrono::seconds(0))!=std::future_status::ready) return false; pipes[i]=f.get(); if (!pipes[i]) return false; }
        if (x.ranges>=0 && (x.rangeCount<1 || size_t(x.ranges)+size_t(x.rangeCount)*8>bytes)) { doubt("ranges outside the records"); return false; } if (x.own>=0 && ((x.own&255)||size_t(x.own)>=bytes)) { doubt("parameters outside the records"); return false; }
        for (auto& b:x.from) { if (b.name>0) { auto f=buffers.find(b.name); if (f==buffers.end()||!f->second.b) return false; } else if (!b.name && (b.at<0||size_t(b.at)>=bytes)) { doubt("a buffer outside the records"); return false; } }
        for (int p:x.picture) if (p) { auto f=textures.find(p); if (f==textures.end()||!f->second->w) return false; } }
    Target to=where(); if (!to.color[0] || to.color[1] || !to.depth) return false; Piece own{}; if (bytes) { own=frame.room(bytes,256); memcpy(own.cpu,records,bytes); } auto constants=builtin();
    for (int i=0;i<n;++i) { auto& x=e[i]; Draw d; memset(&d,0,sizeof d);
        if (!x.recipe) { d=wipe(0,0,to.w,to.h); Depth q; memset(&q,0,sizeof q); q.on=1; q.stencil=GL_ALWAYS; q.fail=q.zfail=q.pass=GL_REPLACE; q.read=q.written=255; d.depth=depthState(q); d.layer=Draw::ODD; }
        else { auto& q=directs[x.recipe-1]; d.pipeline=pipes[i]; d.recipe=q.recipe; d.own=-1; d.depth=q.depth; d.cull=q.cull; d.layer=q.layer; d.reference=d.referenceBack=x.reference; d.kind=x.kind; d.count=x.corners; d.first=x.first; d.instances=x.instances; d.builtin=constants.b; d.builtinAt=constants.at;
            if (x.own>=0) { d.uniforms=own.b; d.uniformsAt=own.at+x.own; }
            for (int k=0;k<4;++k) if (x.from[k].name>=0) { if (x.from[k].name) { auto& b=buffers[x.from[k].name]; b.used=frame.number; d.vertex[k]=b.b; d.offset[k]=x.from[k].at; } else { d.vertex[k]=own.b; d.offset[k]=own.at+x.from[k].at; } d.buffers=k+1; } else { d.vertex[k]=constants.b; d.offset[k]=constants.at; }
            for (int k=0;k<4;++k) { auto* t=x.picture[k]?textures[x.picture[k]].get():&white; if (!x.picture[k] && !(x.picture[0]|x.picture[1]|x.picture[2]|x.picture[3])) break; real(*t); if (t->t==frame.moved) back(); if (!frame.left.empty()) gone(t->t); t->used=frame.number; d.tex[k]=t->seen?t->seen:t->t; d.sampler[k]=x.sharp>>k&1?sharp():sampler(*t); if (x.picture[k]) d.textures=k+1; }
            int most=x.first+x.corners; if (x.ranges>=0) { d.ranges=frame.ranges.size(); d.rangeCount=x.rangeCount; auto* r=(const uint32_t*)(records+x.ranges); int many=0; for (int k=0;k<x.rangeCount;++k) { frame.ranges.push_back({r[k*2],r[k*2+1]}); many=std::max(many,int(r[k*2+1])); } most=many; }
            if (d.kind==4) frame.quadIndices(most/4+1);
            memcpy(d.view,s.view,sizeof d.view); if (s.scissor) memcpy(d.scissor,s.scissorBox,sizeof d.scissor); else { d.scissor[2]=to.w; d.scissor[3]=to.h; }
            if (omits) d.sort=sortOf("handed over: "+built[q.recipe].text.substr(0,built[q.recipe].text.find('\n'))); }
        auto& pass=frame.pass(to); if (auto* z=target().depth.render; z && z->t && z->fresh) { if (pass.from==frame.draws.size()) { pass.clearDepth=true; pass.z=z->z; pass.stencil=z->stencil; } z->fresh=false; }
        frame.draws.push_back(d); }
    return true;
}
} // namespace
int atwMake(const std::string& text,const std::string& vertex,const std::string& pixel,const int* state) { @autoreleasepool { return makeDirect(text,vertex,pixel,state); } }
bool atwHand(const char* list,size_t listed,const char* records,size_t recorded) { return handDirect(list,listed,records,recorded); }

// ---- Ends of frames, and clocks for tests ----
API void glFlush(void) {}
API void glFinish(void) { ready(); frame.send(false,true); }
/** The window's framebuffer has the size of its pixels, and one of its own only until the frame ends. */
static void fit() {
    int w,h; if (!openWindow()||!windowSize(w,h)||w<1||h<1||(w==windowW&&h==windowH)) return; bool first=windowW==1&&windowH==1; windowW=w; windowH=h;
    if (windowColor.t) { frame.keep.push_back(windowColor.t); if (windowDepth.t) frame.keep.push_back(windowDepth.t); }
    windowColor.t=make(w,h,1,MTLPixelFormatBGRA8Unorm); windowColor.w=w; windowColor.h=h; windowDepth.t=nil; windowDepth.w=w; windowDepth.h=h; windowDepth.depth=windowDepth.fresh=true; window.color[0].render=&windowColor; window.depth.render=&windowDepth; frame.window=windowColor.t;
    if (first) { s.view[2]=s.scissorBox[2]=w; s.view[3]=s.scissorBox[3]=h; }
}
/** The frame is complete. In a test without a window that is all. */
API void atwFrame(void) { ready(); frame.send(true,false); fit();
    // For long runs: does anything grow?
    static const bool watch=getenv("ATW_GL_WATCH")!=nullptr; static uint64_t next=0; if (watch) { auto t=clock_gettime_nsec_np(CLOCK_UPTIME_RAW); if (t>next) { next=t+30000000000ull; size_t pages=0; for (auto& k:frame.slots) for (auto b:k.pages) pages+=b.length;
        size_t all=0,unseen=0,count=0,store=0; std::map<size_t,int> large; for (auto& [n,x]:textures) if (!x->t) { ++count; for (auto& o:x->waiting) unseen+=o->bytes.size(); } else { size_t b=x->t.allocatedSize; all+=b; if (b>4000000) ++large[b>>20]; } for (auto& [n,b]:buffers) if (b.b) store+=b.b.length; std::string big; for (auto& [m,n]:large) big+=" "+std::to_string(n)+"x"+std::to_string(m);
        fprintf(stderr,"[ATW Metal] watch: textures %zu MB, %zu wait packed with %zu MB, buffers %zu MB, large ones (count x MB)%s\n",all>>20,count,unseen>>20,store>>20,big.c_str());
        fprintf(stderr,"[ATW Metal] watch: frame %llu, %zu textures, %zu buffers, %zu lists, %zu framebuffers, %zu programs, %zu pipelines, frame memory %zu MB, Metal %zu MB\n",frame.frames,textures.size(),buffers.size(),lists.size(),fbos.size(),programs.size(),pipelines.size(),pages>>20,size_t(frame.dev.currentAllocatedSize>>20)); } }
    if (frame.frames==600) if (auto* f=fopen((home()+"/running").c_str(),"r+")) { fputs("playing ",f); fclose(f); } if (!fresh.empty() && frame.frames%256==0) note(); }
API uint64_t atwChipTime(void) { return frame.chipTime; }
static uint64_t clockFrom;
API void glGenQueries(GLsizei n,GLuint* o) { for (int i=0;i<n;++i) o[i]=names++; }
API void glDeleteQueries(GLsizei,const GLuint*) {}
API void glBeginQuery(GLenum,GLuint) { glFinish(); clockFrom=frame.chipTime; }
API void glEndQuery(GLenum) { glFinish(); }
API void glGetQueryObjectui64v(GLuint,GLenum,GLuint64* o) { *o=frame.chipTime-clockFrom; }
API void glGetQueryObjectui64vEXT(GLuint,GLenum,GLuint64* o) { *o=frame.chipTime-clockFrom; }
API void glGetQueryObjectiv(GLuint,GLenum,GLint* o) { *o=1; }
API int CGLChoosePixelFormat(const int*,void** o,int* n) { *o=(void*)1; *n=1; return 0; }
API int CGLCreateContext(void*,void*,void** o) { *o=(void*)1; return 0; }
API int CGLSetCurrentContext(void*) { ready(); return 0; }
