#pragma once
#import <Metal/Metal.h>
#include <array>
#include <atomic>
#include <cstdint>
#include <cstring>
#include <map>
#include <memory>
#include <mutex>
#include <string>
#include <unordered_map>
#include <vector>

/** A frame of draws, kept until its end and then given to Metal. Knows nothing of OpenGL's functions. */
namespace atw {
[[noreturn]] void fail(const char* what,NSError* e=nil);
void tell(const std::string& once);
/** Something we do not know or cannot do. It is written down, and the next start takes Apple's OpenGL by itself. */
void doubt(const std::string& why);
/** While one of these lives, the game's thread waits for something of ours. */
struct Waits { static std::atomic<const char*> what; static std::atomic<uint64_t> times; Waits(const char* w) { ++times; what=w; } ~Waits() { what=nullptr; } };
/** Looks from a thread of its own whether frames still come. */
void watchOver();
/** The folder of this library, for what is kept from start to start. */
std::string home();

/** Pixels of a texture nobody has drawn yet. Packed on another thread, as most of them wait for ever. */
struct Waiting { int level,x,y,w,h; std::vector<uint8_t> bytes; bool packed=false; std::mutex busy; };
struct Texture {
    unsigned name=0;
    id<MTLTexture> t=nil,seen=nil;    // seen: without an alpha channel OpenGL reads 1 there
    int w=0,h=0,levels=1,most=1000;
    bool opaque=false,depth=false;
    unsigned min=0x2702,mag=0x2601,s=0x2901,r=0x2901; float aniso=1;
    __unsafe_unretained id<MTLSamplerState> sampler=nil;
    uint64_t used=0;    // the frame that last drew with it or into it
    uint64_t drawn=0,looked=0; id<MTLBuffer> tiles=nil;    // when it last changed as a target, when somebody looked where it holds something, and what they found
    std::vector<std::shared_ptr<Waiting>> waiting;    // while t is nil: w and h say that it exists all the same
};
struct Buffer { id<MTLBuffer> b=nil; size_t size=0; uint64_t used=0; std::vector<char> shadow; };

enum Attribute { Position=16, Color, Normal, Uv0, Uv1, Uv1Whole, Attributes };
/** Where the corners come from. Compared byte by byte, so always cleared first. */
struct Layout {
    uint8_t format[Attributes], buffer[Attributes], step[4];
    uint16_t offset[Attributes], stride[4];
};
struct Look {    // everything a pipeline is made of
    uint32_t program, layout, fixed;    // program 0 is the fixed one, whose switches are in fixed; ~0u clears
    uint16_t src,dst,sa,da;
    uint8_t mask,blend,color,colors;
    uint32_t whole;    // attributes that are whole numbers
};
/** `two`: the back of a face is held against `stencilBack` and `readBack`. */
struct Depth { uint16_t func,stencil,fail,zfail,pass,stencilBack; uint8_t test,write,on,read,written,two,readBack; };

struct Draw {
    __unsafe_unretained id<MTLRenderPipelineState> pipeline; __unsafe_unretained id<MTLDepthStencilState> depth;
    __unsafe_unretained id<MTLBuffer> vertex[4]; uint32_t offset[4];
    __unsafe_unretained id<MTLBuffer> builtin,uniforms; uint32_t builtinAt,uniformsAt;
    __unsafe_unretained id<MTLTexture> tex[8]; __unsafe_unretained id<MTLSamplerState> sampler[8];
    __unsafe_unretained id<MTLBuffer> index; uint32_t indexAt;
    uint8_t textures,buffers,kind,cull; // kind: 0 triangles, 1 strip, 2 lines, 3 line strip, 4 quads, 5 fan, 6 numbered triangles, 7 numbered strip, 8 as many as `index` says
    uint32_t first,count,instances,ranges,rangeCount;
    int view[4],scissor[4]; float bias,slope; uint8_t reference,referenceBack;
    /** Fills its target with its first picture, corner on corner, and changes no color: a copy. */
    bool copies;
    /** Which recipe its pipeline comes from, and the texture it reads only at its own pixel, or -1. */
    uint32_t recipe; int8_t own;
    /** What `skyLast` has to know, and whether this one is drawn only where nothing lies in front of the sky. */
    enum : uint8_t { NEARER=1, WRITES=2, ODD=4, SOLID=8 }; uint8_t layer; bool behind;
    uint16_t sort;    // for ATW_GL_OMIT: which kind of draw this is
};
struct Target {
    __unsafe_unretained id<MTLTexture> color[2],depth; int w,h;
    bool operator==(const Target& o) const { return color[0]==o.color[0] && color[1]==o.color[1] && depth==o.depth; }
};
struct Pass { Target to; bool clearColor,clearDepth; float color[4],z; uint8_t stencil; uint32_t from,until; /** The pass whose draws come next in the same one, or 0. */ uint32_t more; };
struct Move { // between textures and buffers
    __unsafe_unretained id<MTLTexture> toTexture,fromTexture; __unsafe_unretained id<MTLBuffer> toBuffer,fromBuffer;
    size_t from,to,bytes,row; int level,x,y,fx,fy,w,h; bool depth; /** No copy: writes down which squares of the picture hold something. */ bool look;
};
struct Step { bool move; uint32_t at; };
struct Piece { id<MTLBuffer> b; size_t at; char* cpu; };

/** What the writing thread gets: everything a frame drew. */
struct Job { std::vector<Step> steps; std::vector<Pass> passes; std::vector<Draw> draws; std::vector<Move> moves,early; std::vector<std::array<uint32_t,2>> ranges; std::vector<id> keep;
    id<MTLBuffer> quads; id<MTLTexture> into,window; void* shown; bool end; int slot,mode; uint64_t frame; id<MTLCommandBuffer> work; };

struct Frame {
    static constexpr int RING=3;
    id<MTLDevice> dev; id<MTLCommandQueue> queue;
    uint64_t number=1; int slot=0; std::atomic<uint64_t> chipTime{0}; uint64_t frames=0;
    struct Slot { dispatch_semaphore_t free;    // taken from the first draw until the chip is done
        std::vector<id<MTLBuffer>> pages; size_t page=0,at=0; int idle=0; } slots[RING];
    std::vector<Step> steps; std::vector<Pass> passes; std::vector<Draw> draws; std::vector<Move> moves,early; std::vector<std::array<uint32_t,2>> ranges;
    std::vector<id> keep;    // replaced or deleted while this frame still needs it
    /** Which improvements are on, a bit each: 1 the sky last, 2 the one pass, 4 half precision, 8 the empty squares. */
    uint32_t better=~0u;
    /** For ATW_GL_COMPARE=16: ground with holes without its test, to learn the most that sorting out sides without holes can bring. The picture is wrong then. */
    bool untested=false;
    /** The program ends: nothing new for the writer, and nothing to keep. */
    bool over=false;
    bool open=false; id<MTLBuffer> quads=nil; uint32_t quadRoom=0; id<MTLBuffer> fans=nil;
    /** Stands for the window's next picture, which is asked for only when the frame is complete. */
    id<MTLTexture> window=nil;
    /** The game's own picture went straight to the window in the last frame. Whoever wants to read it finds it there. */
    __unsafe_unretained id<MTLTexture> moved=nil; id<MTLTexture> movedTo=nil; bool straight=true;

    /** Another pipeline for the same draw, or nil while it is being built: with a second picture it leaves alone, and reading its own pixel from the tile. */
    id<MTLRenderPipelineState> (*other)(uint32_t recipe,bool tile)=nullptr;
    /** A draw that only clears depth, for the middle of a pass. */
    Draw (*wipe)(float z,int stencil,int w,int h)=nullptr;
    /** Pictures that were never written to memory, as nobody read them, and the one that shows the same world: what the blur wrote beside it. They go from the list when somebody draws into them or deletes them. */
    struct Left { const void* picture; id<MTLTexture> like; }; std::vector<Left> left; bool joins=true;

    static constexpr int TILE=32; id<MTLComputePipelineState> finder=nil;
    void start();
    Piece room(size_t bytes,size_t align);
    Pass& pass(const Target& to);
    void move(const Move& m,bool first);
    /** Everything so far to the chip. The end of a frame lets go of depth that the next one clears. */
    id<MTLCommandBuffer> send(bool end,bool wait);
    id<MTLBuffer> quadIndices(uint32_t quads);
private:
    Job jobs[2]; int turn=0; dispatch_queue_t writer;
    void write(Job& j);
    void skyLast(Pass& p); id<MTLDepthStencilState> uncovered=nil;
    void lighten();
    void direct();
    void join();
    bool only(__unsafe_unretained id<MTLTexture> m,size_t from,size_t until,std::vector<size_t>& into);
    void encode(id<MTLRenderCommandEncoder> e,const Pass& p,const Job& j);
    void encode(id<MTLBlitCommandEncoder> e,const Move& m);
};
/** ATW_GL_OMIT=1 leaves out one kind of draw at a time and says what the chip saves. */
extern const bool omits; uint16_t sortOf(const std::string& what);
extern Frame frame;
} // namespace atw
