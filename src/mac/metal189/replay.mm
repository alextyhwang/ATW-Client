// Headless legacy CGL lab. Only replay private recordings from this build, never untrusted input.
#include "trace.h"
#include <array>
#include <fstream>
#include <sstream>
#include <deque>
#include <time.h>
#include <cstdlib>
#include <dlfcn.h>
#include <string>
#include <unordered_map>
#include <zlib.h>

using namespace trace;
static unsigned frame, ordinal;
static const char* current = "startup";
[[noreturn]] static void fail(const char* message) {
    fprintf(stderr, "frame %u call %u (%s): %s\n", frame, ordinal, current, message);
    exit(2);
}

static void* library;
static void* procs[functions];
static void* symbol(const char* name) {
    void* p = dlsym(library, name);
    if (!p) fail(name);
    return p;
}

#define GL(name) reinterpret_cast<decltype(&name)>(symbol(#name))
#define ENTRY(i, name, count, mask) constexpr unsigned op_##name = i;
#include "entries.inc"
#undef ENTRY


struct Command {
    unsigned op, ordinal;
    uint64_t args[10];
};
static std::vector<Command> tape;
static bool prepare;

static inline uint64_t dispatch(unsigned op, const uint64_t* a) {
    switch (op) {
#include "replay.inc"
        default: fail("unknown function");
    }
}

#include "extract.inc"
static bool nativeScene;
static uint64_t invoke(unsigned op, const uint64_t* a) {
    if (!procs[op]) procs[op] = symbol(entries[op].name.data());
    if (prepare) {
        if (entries[op].count>10) fail("too many arguments");
        auto& cmd=tape.emplace_back();
        cmd.op=op;
        cmd.ordinal=ordinal;
        std::copy_n(a,entries[op].count,cmd.args);
    }
    if (nativeScene && op!=op_glEnd) extract::capture(op,a);
    uint64_t result=dispatch(op,a);
    if (nativeScene && op==op_glEnd) extract::capture(op,a);
    return result;
}

static uint64_t now() { return clock_gettime_nsec_np(CLOCK_UPTIME_RAW); }
static void repeat(unsigned times, bool apple) {
    auto finish=GL(glFinish);
    auto begin=GL(glBeginQuery);
    auto end=GL(glEndQuery);
    auto result=apple?GL(glGetQueryObjectui64vEXT):GL(glGetQueryObjectui64v);
    GLuint timer;
    GL(glGenQueries)(1,&timer);
    finish();
    std::array<uint64_t,functions> counts{}, ns{};
    for (auto& cmd:tape) ++counts[cmd.op];
    fprintf(stderr,"prepared %zu calls\n",tape.size());
    for (int r=-24;r<int(times);++r) @autoreleasepool {
        auto start=now();
        for (const auto& cmd:tape) dispatch(cmd.op,cmd.args);
        auto issued=now();
        finish();
        auto done=now();
        if (GL(glGetError)()) fail("nonrepeatable frame or driver error");
        if (r>=0) printf("calls %llu %llu\n",issued-start,done-start);
    }
    // Queries may change command buffer submission. Measure them in a separate pass.
    for (unsigned r=0;r<std::min(times,64u);++r) @autoreleasepool {
        begin(GL_TIME_ELAPSED,timer);
        for (const auto& cmd:tape) dispatch(cmd.op,cmd.args);
        end(GL_TIME_ELAPSED);
        finish();
        GLuint64 elapsed=0;
        result(timer,GL_QUERY_RESULT,&elapsed);
        if (GL(glGetError)() || !elapsed) {
            fprintf(stderr,"no valid GPU time\n");
            break;
        }
        printf("gpu %llu\n",elapsed);
    }
    unsigned samples=std::min(times,32u);
    for (unsigned r=0;r<samples;r++) @autoreleasepool {
        for (const auto& cmd:tape) {
            auto start=now();
            dispatch(cmd.op,cmd.args);
            ns[cmd.op]+=now()-start;
        }
        finish();
    }
    for (unsigned i=0;i<functions;i++) if (counts[i])
        printf("profile %s %llu %llu\n",entries[i].name.data(),counts[i],ns[i]/samples);
    GL(glDeleteQueries)(1,&timer);
}


/** Our own library says itself when a frame ends and how long the chip took. */
static void (*ours)();
static void streamOurs(unsigned times) {
    auto chip=reinterpret_cast<uint64_t(*)()>(symbol("atwChipTime"));
    for (int i=0;i<30;++i) @autoreleasepool { for (const auto& cmd:tape) dispatch(cmd.op,cmd.args); ours(); }
    GL(glFinish)();
    auto before=chip(),start=now(); uint64_t issue=0;
    for (unsigned i=0;i<times;++i) @autoreleasepool { auto a=now(); for (const auto& cmd:tape) dispatch(cmd.op,cmd.args); issue+=now()-a; ours(); }
    GL(glFinish)();
    printf("stream %llu\nissue %llu\ngpu %llu\n",(now()-start)/times,issue/times,(chip()-before)/times);
}
static void stream(unsigned times, bool apple) {
    if (ours) { streamOurs(times); return; }
    auto finish=GL(glFinish);
    auto flush=GL(glFlush);
    auto begin=GL(glBeginQuery);
    auto end=GL(glEndQuery);
    auto result=apple?GL(glGetQueryObjectui64vEXT):GL(glGetQueryObjectui64v);
    constexpr unsigned depth=3;
    GLuint queries[depth];
    GL(glGenQueries)(depth,queries);
    auto issue=[&] {
        for (auto& cmd:tape) dispatch(cmd.op,cmd.args);
    };
    auto drain=[&](unsigned i,bool report) {
        GLuint64 ns=0;
        result(queries[i%depth],GL_QUERY_RESULT,&ns);
        if (!ns || GL(glGetError)()) fail("timer unavailable");
        if (report) printf("gpu %llu\n",ns);
    };
    for (unsigned i=0;i<32;i++) @autoreleasepool {
        issue();
        flush();
        if (i%depth==depth-1) finish();
    }
    finish();
    // Uninstrumented throughput. Bound the in-flight work using GL sync objects.
    auto fence=GL(glFenceSync);
    auto wait=GL(glClientWaitSync);
    auto release=GL(glDeleteSync);
    GLsync ring[depth]={};
    auto start=now();
    for (unsigned i=0;i<times;i++) @autoreleasepool {
        auto& old=ring[i%depth];
        if (old) {
            GLenum status=wait(old,GL_SYNC_FLUSH_COMMANDS_BIT,1000000000);
            if (status!=GL_ALREADY_SIGNALED && status!=GL_CONDITION_SATISFIED) fail("sync failed");
            release(old);
        }
        auto t0=now();
        issue();
        auto t1=now();
        old=fence(GL_SYNC_GPU_COMMANDS_COMPLETE,0);
        flush();
        printf("issue %llu\n",t1-t0);
    }
    finish();
    printf("stream %llu\n",(now()-start)/times);
    for (auto f:ring) if (f) release(f);
    if (GL(glGetError)()) fail("stream error");
    if (getenv("ATW_REPLAY_CASES")) {
        GL(glDeleteQueries)(depth,queries);
        return;
    }
    // The query pass uses its own ring, which avoids serializing every frame on a readback.
    for (unsigned i=0;i<times+depth;i++) @autoreleasepool {
        if (i>=depth) drain(i,i>=depth+8);
        if (i>=times) continue;
        begin(GL_TIME_ELAPSED,queries[i%depth]);
        issue();
        end(GL_TIME_ELAPSED);
        flush();
    }
    GL(glDeleteQueries)(depth,queries);
}


// Diagnostic only. Copy the recorded 28-byte region ranges once. Translation becomes part of
// each vertex so the original order can be drawn with one array per layer.
static void combineRegions(unsigned layers,std::vector<GLuint>& temporary) {
    struct Vertex { float xyz[3]; uint8_t rest[16]; };
    static_assert(sizeof(Vertex)==28);
    struct Layer {
        size_t first=0,last=0;
        std::vector<Vertex> data;
    };
    std::vector<Layer> groups;
    GLint saved=0;
    GL(glGetIntegerv)(GL_ARRAY_BUFFER_BINDING,&saved);
    for (size_t i=0;i<tape.size();++i) {
        if (tape[i].op!=op_glMultiDrawArrays) continue;
        constexpr unsigned pattern[]={op_glPushMatrix,op_glTranslatef,op_glBindBuffer,op_glVertexPointer,
            op_glColorPointer,op_glTexCoordPointer,op_glClientActiveTexture,op_glTexCoordPointer,
            op_glClientActiveTexture,op_glMultiDrawArrays,op_glPopMatrix};
        if (i<9 || i+1==tape.size()) fail("incomplete region draw");
        auto* begin=&tape[i-9];
        for (unsigned j=0;j<std::size(pattern);j++) if (begin[j].op!=pattern[j]) fail("unexpected region layout");
        if (begin[3].args[2]!=28 || begin[3].args[3] || tape[i].args[0]!=GL_QUADS) fail("unexpected vertex format");
        if (groups.empty() || groups.back().last!=i-9) {
            groups.emplace_back();
            groups.back().first=i-9;
        }
        groups.back().last=i+2;
        auto& data=groups[layers==1 ? 0 : groups.size()-1].data;
        GL(glBindBuffer)(GL_ARRAY_BUFFER,begin[2].args[1]);
        auto* start=unpack<const GLint*>(tape[i].args[1]);
        auto* count=unpack<const GLsizei*>(tape[i].args[2]);
        for (size_t k=0;k<tape[i].args[3];k++) {
            if (start[k]<0 || count[k]<0 || count[k]%4) fail("invalid quad range");
            size_t off=data.size();
            data.resize(off+count[k]);
            GL(glGetBufferSubData)(GL_ARRAY_BUFFER,sizeof(Vertex)*start[k],sizeof(Vertex)*count[k],data.data()+off);
            for (size_t j=off;j<data.size();++j) for (int axis=0;axis<3;axis++)
                data[j].xyz[axis]+=unpack<float>(begin[1].args[axis]);
        }
    }
    if (groups.empty()) fail("no region draws");
    for (auto it=groups.rbegin();it!=groups.rend();++it) {
        auto& layer=*it;
        auto begin=tape.begin()+layer.first;
        if (layer.data.empty()) {
            tape.erase(begin,tape.begin()+layer.last);
            continue;
        }
        GLuint id;
        GL(glGenBuffers)(1,&id);
        temporary.push_back(id);
        GL(glBindBuffer)(GL_ARRAY_BUFFER,id);
        GL(glBufferData)(GL_ARRAY_BUFFER,layer.data.size()*sizeof(Vertex),layer.data.data(),GL_STATIC_DRAW);
        for (int axis=0;axis<3;axis++) begin[1].args[axis]=bits(0.0f);
        begin[2].args[1]=id;
        begin[9]={op_glDrawArrays,begin[9].ordinal,{GL_QUADS,0,layer.data.size()}};
        tape.erase(begin+11,tape.begin()+layer.last);
        fprintf(stderr,"merged %zu vertices\n",layer.data.size());
    }
    GL(glBindBuffer)(GL_ARRAY_BUFFER,saved);
    if (GL(glGetError)()) fail("cannot merge regions");
}

static void experiments(const char* file, unsigned times, bool apple) {
    auto full=tape;
    std::ifstream spec(file);
    if (!spec) fail("cannot open experiment list");
    std::string line;
    while (std::getline(spec,line)) @autoreleasepool {
        std::istringstream fields(line);
        std::string label;
        if (!(fields>>label) || label.starts_with("#")) continue;
        std::vector<bool> omit(ordinal+1);
        unsigned first,last;
        while (fields>>first) {
            if (!(fields>>last) || first<1 || first>last || last>=ordinal) fail("invalid omission range");
            for (unsigned i=first;i<=last;i++) omit[i]=true;
        }
        tape=full;
        std::vector<GLuint> temporary;
        if (label=="merged" || label=="one") combineRegions(label=="one"?1:0,temporary);
        std::erase_if(tape,[&](const Command& cmd){return omit[cmd.ordinal];});
        printf("case %s %zu\n",label.c_str(),tape.size());
        stream(times,apple);
        if (!temporary.empty()) GL(glDeleteBuffers)(temporary.size(),temporary.data());
        fflush(stdout);
    }
}
static GLuint screen;
static bool halfSize;
static void start(const char* driver, int width, int height) {
    const char* path = !strcmp(driver, "apple") ? "/System/Library/Frameworks/OpenGL.framework/OpenGL" : driver;
    library = dlopen(path, RTLD_NOW | RTLD_LOCAL | RTLD_FIRST);
    if (!library) fail(dlerror());
    // Use the legacy profile, including the CGL offline-renderer flag. No NSWindow or drawable.
    int attributes[] = {73, 8, 24, 12, 24, 96, 0};
    int n = 0;
    void *format = nullptr, *context = nullptr;
    auto choose = reinterpret_cast<int(*)(int*,void**,int*)>(symbol("CGLChoosePixelFormat"));
    auto create = reinterpret_cast<int(*)(void*,void*,void**)>(symbol("CGLCreateContext"));
    auto select = reinterpret_cast<int(*)(void*)>(symbol("CGLSetCurrentContext"));
    if (choose(attributes,&format,&n) || !n || create(format,nullptr,&context) || select(context))
        fail("cannot create legacy CGL context");
    ours=reinterpret_cast<void(*)()>(dlsym(library,"atwFrame"));
    fprintf(stderr,"%s / %s\n",GL(glGetString)(GL_RENDERER),GL(glGetString)(GL_VERSION));

    GLuint rb[2];
    GL(glGenFramebuffers)(1,&screen);
    GL(glBindFramebuffer)(GL_FRAMEBUFFER,screen);
    GL(glGenRenderbuffers)(2,rb);
    GL(glBindRenderbuffer)(GL_RENDERBUFFER,rb[0]);
    GL(glRenderbufferStorage)(GL_RENDERBUFFER,GL_RGBA8,width,height);
    GL(glFramebufferRenderbuffer)(GL_FRAMEBUFFER,GL_COLOR_ATTACHMENT0,GL_RENDERBUFFER,rb[0]);
    GL(glBindRenderbuffer)(GL_RENDERBUFFER,rb[1]);
    GL(glRenderbufferStorage)(GL_RENDERBUFFER,GL_DEPTH24_STENCIL8,width,height);
    for (auto attachment : {GL_DEPTH_ATTACHMENT, GL_STENCIL_ATTACHMENT})
        GL(glFramebufferRenderbuffer)(GL_FRAMEBUFFER,attachment,GL_RENDERBUFFER,rb[1]);
    GL(glBindRenderbuffer)(GL_RENDERBUFFER,0);
    if (GL(glCheckFramebufferStatus)(GL_FRAMEBUFFER) != GL_FRAMEBUFFER_COMPLETE || GL(glGetError)())
        fail("cannot allocate offscreen framebuffer");
    GL(glViewport)(0,0,width,height);
}

// A list must retain strided client data, apply the caller's color and matrix, and restore client state.
static void testLists() {
    struct Point { float x,y; int pad; } vertices[] = {{0,0},{-1,-1},{0,-1},{0,1},{-1,1}};
    GL(glClearColor)(0,0,0,1);
    GL(glClear)(GL_COLOR_BUFFER_BIT);
    GL(glEnableClientState)(GL_VERTEX_ARRAY);
    GL(glVertexPointer)(2,GL_FLOAT,sizeof(Point),vertices);
    GLuint list = GL(glGenLists)(1);
    GL(glNewList)(list,GL_COMPILE);
    GL(glDrawArrays)(GL_QUADS,1,4);
    GL(glEndList)();
    memset(vertices,0,sizeof vertices);
    GL(glDisableClientState)(GL_VERTEX_ARRAY);
    GL(glColor4f)(1,0,0,1);
    GL(glTranslatef)(1,0,0);
    GL(glCallList)(list);
    unsigned char left[4], right[4];
    GL(glReadPixels)(8,16,1,1,GL_RGBA,GL_UNSIGNED_BYTE,left);
    GL(glReadPixels)(24,16,1,1,GL_RGBA,GL_UNSIGNED_BYTE,right);
    if (left[0] || right[0]!=255 || right[1] || right[2] || GL(glIsEnabled)(GL_VERTEX_ARRAY) || GL(glGetError)())
        fail("compiled client array did not draw only on the right in red");
    puts("display list OK");
}

struct Packet {
    Header h;
    std::vector<uint64_t> words;
    uint64_t* a;
    unsigned pending;
    std::vector<const GLchar*> strings;
    std::vector<GLint> lengths;
    struct Slot { unsigned index; uint8_t* data; };
    std::vector<Slot> slots;

    static void read(gzFile in, void* dst, unsigned bytes) {
        if (gzread(in,dst,bytes) != int(bytes)) fail("incomplete recording");
    }
    static void checkRegistry(gzFile in) {
        uint32_t format;
        read(in,&format,4);
        if (format!=magic) fail("wrong trace format");
        for (auto& e:entries) {
            for (char ch:e.name) if (gzgetc(in)!=ch) fail("wrong recording registry");
            if (gzgetc(in)) fail("bad name");
        }
        if (gzgetc(in)) fail("wrong registry size");
    }
    void next(gzFile in) {
        read(in,&h,sizeof h);
        if (h.op>=functions) fail("invalid opcode");
        auto& e=entries[h.op];
        current=e.name.data();
        if (h.missing || h.size<sizeof h+8*e.count || h.size>maxChunk || h.size%8)
            fail("missing or invalid captured argument");
        words.resize((h.size-sizeof h)/8);
        read(in,words.data(),words.size()*8);
        a=words.data();
        pending=e.pointers;
        slots.clear(); strings.clear(); lengths.clear();
        for (size_t i=e.count;i<words.size();) {
            auto b=unpack<Blob>(a[i++]);
            if (aligned(b.size)/8>words.size()-i) fail("truncated payload");
            auto* data=(uint8_t*)(a+i);
            if (b.index<e.count && (pending & (1u<<b.index))) {
                a[b.index]=bits(data);
                pending &= ~(1u<<b.index);
            } else if (b.index==source && h.op==op_glShaderSource) {
                strings.push_back((const char*)data);
                lengths.push_back(b.size);
            } else if (b.index>=position && b.index<arrayEnd) {
                slots.push_back({b.index,data});
            } else fail("unsupported payload");
            i+=aligned(b.size)/8;
        }
    }
};

struct Names {
    std::unordered_map<GLuint,GLuint> ids;
    GLuint get(GLuint recorded) const {
        if (!recorded) return 0;
        auto it=ids.find(recorded);
        if (it==ids.end()) {
            fprintf(stderr,"unmapped object %u\n",recorded);
            fail("missing creation");
        }
        return it->second;
    }
};

struct Replay {
    Names tex, buffer, fb, rb, list, shader, program;
    std::unordered_map<uint64_t,GLint> uniforms;
    GLuint prog=0;
    struct Descriptor {
        unsigned op=0, param=0;
        uint64_t args[6]{};
        bool enabled=false, client=false;
    };
    struct Client {
        std::array<Descriptor,arrayEnd> arrays{};
        unsigned unit=0, vbo=0;
    } client;
    std::vector<std::pair<unsigned,Client>> saved;
    std::vector<uint8_t> output;
    std::array<uint8_t,4096> scratch{};
    unsigned width,height;
    bool captured=false;
    const char* path;

    Replay(unsigned w,unsigned h,const char* out):width(w),height(h),path(out) {}

    void picture() {
        output.resize(size_t(width)*height*4);
        GL(glPushClientAttrib)(GL_CLIENT_PIXEL_STORE_BIT);
        GL(glPixelStorei)(GL_PACK_ALIGNMENT,1);
        GL(glPixelStorei)(GL_PACK_ROW_LENGTH,0);
        GL(glPixelStorei)(GL_PACK_SKIP_ROWS,0);
        GL(glPixelStorei)(GL_PACK_SKIP_PIXELS,0);
        GL(glReadPixels)(0,0,width,height,GL_RGBA,GL_UNSIGNED_BYTE,output.data());
        GL(glPopClientAttrib)();
        if (GL(glGetError)()) fail("readback failed");
        auto* f=fopen(path,"wb");
        if (!f) fail("cannot open output");
        fprintf(f,"P6\n%u %u\n255\n",width,height);
        std::vector<uint8_t> row(width*3);
        for (unsigned y=height;y>0;--y) {
            const auto* src=output.data()+(y-1)*width*4;
            for (unsigned x=0;x<width;x++) memcpy(row.data()+3*x,src+x*4,3);
            if (fwrite(row.data(),1,row.size(),f)!=row.size()) fail("writing picture");
        }
        if (fclose(f)) fail("closing picture");
        captured=true;
    }

    unsigned index(GLenum what) {
        switch (what) {
            case GL_VERTEX_ARRAY:return position;
            case GL_COLOR_ARRAY:return color;
            case GL_NORMAL_ARRAY:return normal;
            case GL_TEXTURE_COORD_ARRAY:if (client.unit<8) return tex0+client.unit;
        }
        fail("unsupported legacy array");
    }

    void point(Packet& p,unsigned i,unsigned param) {
        auto& d=client.arrays[i];
        d.op=p.h.op; d.param=param; d.client=!client.vbo;
        std::copy_n(p.a,param+1,d.args);
        if (d.client && p.a[param]) fail("uncaptured client pointer");
        if (!d.client && p.a[param]>UINT32_MAX) fail("invalid VBO offset");
        if (!d.client) invoke(d.op,p.a);
    }

    void arrays(Packet& p) {
        unsigned active=client.unit;
        unsigned supplied=0;
        auto setUnit=[](unsigned unit) {
            uint64_t args[]={GL_TEXTURE0+unit};
            invoke(op_glClientActiveTexture,args);
        };
        auto bind=[](unsigned id) {
            uint64_t args[]={GL_ARRAY_BUFFER,id};
            invoke(op_glBindBuffer,args);
        };
        if (!p.slots.empty() && client.vbo) bind(0);
        for (auto& slot:p.slots) {
            auto& d=client.arrays[slot.index];
            if (!d.enabled || !d.op || !d.client) fail("unexpected array payload");
            if (slot.index>=tex0 && slot.index<attribute && active!=slot.index-tex0) {
                active=slot.index-tex0;
                setUnit(active);
            }
            supplied |= 1u<<(slot.index-position);
            d.args[d.param]=bits(slot.data);
            invoke(d.op,d.args);
        }
        if (active!=client.unit) setUnit(client.unit);
        if (!p.slots.empty() && client.vbo) bind(client.vbo);
        for (unsigned i=position;i<arrayEnd;++i) {
            auto& d=client.arrays[i];
            if (d.enabled && (!d.op || (d.client && !(supplied&(1u<<(i-position))))))
                fail("enabled client array was not captured");
        }
    }

    void objects(Packet& p, Names& map, bool gen) {
        if (p.pending || p.a[0]>maxChunk/4) fail("object names missing");
        auto* names=(GLuint*)p.a[1];
        if (gen) {
            std::vector<GLuint> actual(p.a[0]);
            p.a[1]=bits(actual.data());
            invoke(p.h.op,p.a);
            for (size_t i=0;i<actual.size();++i) map.ids[names[i]]=actual[i];
        } else {
            for (size_t i=0;i<p.a[0];++i) {
                auto saved=names[i];
                auto it=map.ids.find(saved);
                names[i]=it==map.ids.end() ? 0 : it->second;
                if (it!=map.ids.end()) map.ids.erase(it);
            }
            invoke(p.h.op,p.a);
        }
    }

    void execute(Packet& p,bool target) {
        const unsigned op=p.h.op;
        auto name=base(entries[op].name);
        auto* a=p.a;
        if (halfSize) {
            // Diagnostic only. Retain logical camera, vertices, sampling and uniform inputs.
            int i = op==op_glCopyTexSubImage2D ? 6 : op==op_glTexImage2D ? 3 : op==op_glRenderbufferStorage ||
                    op==op_glViewport || op==op_glReadPixels ? 2 : -1;
            if (i>=0 && a[i]==width*2 && a[i+1]==height*2) {
                if (op==op_glTexImage2D && a[8]) fail("populated target needs resampling");
                a[i]/=2; a[i+1]/=2;
            }
            if (op==op_glScissor)
                for (int j=0;j<4;++j) a[j]=bits(GLint(a[j])/2);
        }
        switch (op) {
            case op_glGenTextures:return objects(p,tex,true);
            case op_glGenFramebuffers:return objects(p,fb,true);
            case op_glGenRenderbuffers:return objects(p,rb,true);
            case op_glGenBuffers:return objects(p,buffer,true);
            case op_glDeleteTextures:return objects(p,tex,false);
            case op_glDeleteFramebuffers:return objects(p,fb,false);
            case op_glDeleteRenderbuffers:return objects(p,rb,false);
            case op_glDeleteBuffers:return objects(p,buffer,false);
            case op_glGenLists:{
                GLuint start=invoke(op,a);
                if (a[0]>1000000 || (!start && a[0])) fail("list allocation");
                for (unsigned i=0;i<a[0];++i) list.ids[p.h.result+i]=start+i;
                return;
            }
            case op_glNewList:a[0]=list.get(a[0]);break;
            case op_glCallList:
                // A call on an undefined name is a no-op. Never alias an unrelated mapped list.
                if (!list.ids.count(a[0])) return;
                a[0]=list.get(a[0]);break;
            case op_glDeleteLists:
                if (a[1]>1000000) fail("list range");
                for (unsigned i=0;i<a[1];++i) {
                    if (!list.ids.count(a[0]+i)) continue;
                    GL(glDeleteLists)(list.get(a[0]+i),1);
                    list.ids.erase(a[0]+i);
                }
                return;
            case op_glBindTexture:
                // Legacy bindings can create names, including immediately after glDeleteTextures.
                if (a[1] && !tex.ids.count(a[1])) GL(glGenTextures)(1,&tex.ids[a[1]]);
                a[1]=tex.get(a[1]);break;
            case op_glBindBuffer:
                a[1]=buffer.get(a[1]);
                if (a[0]==GL_ARRAY_BUFFER) client.vbo=a[1];
                else if (a[0]==GL_PIXEL_PACK_BUFFER || a[0]==GL_PIXEL_UNPACK_BUFFER)
                    fail("pixel buffers unsupported");
                break;
            case op_glBindRenderbuffer:a[1]=rb.get(a[1]);break;
            case op_glBindFramebuffer:a[1]=a[1]?fb.get(a[1]):screen;break;
            case op_glFramebufferTexture2D:a[3]=tex.get(a[3]);break;
            case op_glFramebufferRenderbuffer:a[3]=rb.get(a[3]);break;
            case op_glReadBuffer:
                if (a[0]==GL_BACK || a[0]==GL_FRONT) a[0]=GL_COLOR_ATTACHMENT0;
                break;
            case op_glCheckFramebufferStatus:
                if (invoke(op,a)!=p.h.result) fail("framebuffer status changed");
                return;
            case op_glCreateProgram:program.ids[p.h.result]=invoke(op,a);return;
            case op_glCreateShader:shader.ids[p.h.result]=invoke(op,a);return;
            case op_glAttachShader:case op_glDetachShader:
                a[0]=program.get(a[0]);a[1]=shader.get(a[1]);break;
            case op_glShaderSource:
                if (p.strings.size()!=a[1]) fail("missing shader source");
                a[0]=shader.get(a[0]);a[2]=bits(p.strings.data());a[3]=bits(p.lengths.data());
                p.pending=0;
                break;
            case op_glCompileShader:case op_glDeleteShader:case op_glGetShaderiv:
                a[0]=shader.get(a[0]);break;
            case op_glLinkProgram:case op_glGetProgramiv:case op_glGetAttribLocation:case op_glBindAttribLocation:
                a[0]=program.get(a[0]);break;
            case op_glUseProgram:prog=a[0];a[0]=program.get(prog);break;
            case op_glGetUniformLocation:{
                if (p.pending) fail("uniform name missing");
                uint64_t key=(a[0]<<32)|GLuint(p.h.result);
                a[0]=program.get(a[0]);
                GLint actual=invoke(op,a);
                if (GLint(p.h.result)>=0) uniforms[key]=actual;
                return;
            }
            case op_glPushClientAttrib:saved.emplace_back(a[0],client);break;
            case op_glPopClientAttrib:
                if (saved.empty()) fail("client stack underflow");
                if (saved.back().first & GL_CLIENT_VERTEX_ARRAY_BIT) client=saved.back().second;
                saved.pop_back();
                break;
            case op_glClientActiveTexture:client.unit=a[0]-GL_TEXTURE0;break;
            case op_glEnableClientState:case op_glDisableClientState:
                client.arrays[index(a[0])].enabled=op==op_glEnableClientState;break;
            case op_glVertexPointer:return point(p,position,3);
            case op_glNormalPointer:return point(p,normal,2);
            case op_glColorPointer:return point(p,color,3);
            case op_glTexCoordPointer:return point(p,index(GL_TEXTURE_COORD_ARRAY),3);
            case op_glVertexAttribPointer:
                if (a[0]>=16) fail("attribute index");
                return point(p,attribute+a[0],4);
            case op_glEnableVertexAttribArray:case op_glDisableVertexAttribArray:
                if (a[0]<16) client.arrays[attribute+a[0]].enabled=op==op_glEnableVertexAttribArray;
                break;
            case op_glDrawArrays:case op_glMultiDrawArrays:
                if (a[op==op_glDrawArrays?2:3]) arrays(p);
                break;
            case op_glReadPixels:
                if (!captured && a[2]==width && a[3]==height) {
                    if (target) picture();
                    else if (getenv("ATW_REPLAY_PICTURES")) {
                        auto* saved=path;
                        auto name=std::string(saved)+"."+std::to_string(frame)+".ppm";
                        path=name.c_str();picture();path=saved;
                    }
                }
                return; // the readback is a measurement, not game work
            case op_glGetError:{
                unsigned error=invoke(op,a);
                // Apple reports INVALID_VALUE when probing oversized proxy textures.
                if (error!=p.h.result && (error || p.h.result!=GL_INVALID_VALUE)) {
                    fprintf(stderr,"GL error 0x%x, expected 0x%llx\n",error,p.h.result);
                    fail("unexpected GL error");
                }
                return;
            }
            default:
                if (name.starts_with("glUniform") && GLint(a[0])>=0) {
                    auto it=uniforms.find((uint64_t(prog)<<32)|GLuint(a[0]));
                    if (it==uniforms.end()) fail("unknown uniform location");
                    a[0]=bits(it->second);
                }
        }
        if (p.pending) {
            switch (op) {
                case op_glGetIntegerv:case op_glGetBooleanv:case op_glGetFloatv:
                case op_glGetShaderiv:case op_glGetProgramiv:case op_glGetBufferParameteriv:
                case op_glGetTexLevelParameteriv:
                    a[entries[op].count-1]=bits(scratch.data());
                    break;
                case op_glGetBufferSubData:
                    if (a[2]>maxChunk) fail("buffer query too large");
                    output.resize(a[2]);a[3]=bits(output.data());break;
                case op_glTexImage2D:case op_glBufferData:
                    if (a[op==op_glBufferData ? 2 : 8]) fail("unrecorded storage data");
                    break;
                case op_glDrawElements:case op_glDrawElementsInstanced:break; // an offset in the bound buffer
                default:
                    if (name.starts_with("glGet")) return; // a question changes nothing
                    fail("missing or unsupported pointer");
            }
        }
        auto answer=invoke(op,a);
        // The game ends itself over a wrong answer here, and no picture shows it.
        if (op==op_glCheckFramebufferStatus && GLuint(answer)!=GLuint(p.h.result)) { fprintf(stderr,"framebuffer 0x%x, recorded 0x%x\n",GLuint(answer),GLuint(p.h.result)); fail("another answer about a framebuffer"); }
        if (op==op_glCompileShader || op==op_glLinkProgram) {
            GLint ok=0;
            if (op==op_glCompileShader) GL(glGetShaderiv)(a[0],GL_COMPILE_STATUS,&ok);
            else GL(glGetProgramiv)(a[0],GL_LINK_STATUS,&ok);
            if (!ok) fail("shader compilation or link failed");
        }
    }
};

#include "native_bodies.inc"
int main(int argc,char** argv) {
    if (argc!=2 && argc!=7 && argc!=8) {
        fprintf(stderr,"replay apple|DRIVER [TRACE FRAME WIDTH HEIGHT OUT.ppm [REPEATS]]\n");
        return 1;
    }
    @autoreleasepool {
        if (argc==2) {
            start(argv[1],32,32);
            testLists();
            return 0;
        }
        int target=atoi(argv[3]), width=atoi(argv[4]), height=atoi(argv[5]);
        if (target<0 || width<1 || height<1 || width>8192 || height>8192) fail("bad dimensions or frame");
        gzFile in=gzopen(argv[2],"rb");
        if (!in) fail("cannot open trace");
        gzbuffer(in,1<<20);
        Packet::checkRegistry(in);
        halfSize=getenv("ATW_REPLAY_HALF")!=nullptr;
        if (halfSize) { width/=2; height/=2; }
        start(argv[1],width,height);
        Replay replay(width,height,argv[6]);
        Packet temp;
        std::deque<Packet> storage;
        int iterations=argc>7 ? atoi(argv[7]) : 0;
        if (iterations<0 || iterations>5000) fail("invalid iteration count");
        const char* sceneShader=getenv("ATW_NATIVE_SCENE");
        nativeScene=sceneShader!=nullptr;
        if (nativeScene) {
            if (strcmp(argv[1],"apple") || !iterations) fail("scene test requires Apple and a repeat count");
            extract::scene.width=width;extract::scene.height=height;
            if (auto* value=getenv("ATW_SCENE_END")) extract::limit=atoi(value);
        }
        bool bodies=getenv("ATW_NATIVE_BODIES")!=nullptr;
        if (bodies && (strcmp(argv[1],"apple") || !iterations)) fail("body test requires Apple and a repeat count");
        for (frame=0;frame<=unsigned(target);frame++) @autoreleasepool {
            replay.captured=getenv("ATW_REPLAY_AFTER")!=nullptr;
            for (ordinal=1;;++ordinal) {
                extract::active=nativeScene && frame==unsigned(target);
                if (extract::active && extract::limit && ordinal>extract::limit) break;
                prepare=!nativeScene && frame==unsigned(target) && iterations;
                auto& packet=prepare ? storage.emplace_back() : temp;
                packet.next(in);
                if (!packet.h.op) break;
                if (prepare) {
                    auto n=entries[packet.h.op].name;
                    if (n.starts_with("glGen") || n.starts_with("glDelete") || n.starts_with("glCreate")
                        || n=="glNewList" || n=="glShaderSource" || n=="glGetBufferSubData")
                        fail("choose a frame without object churn for timing");
                }
                replay.execute(packet,frame==unsigned(target));
                // Which call the driver refuses. Slow, for looking only.
                static const bool each=getenv("ATW_REPLAY_ERRORS")!=nullptr;
                if (each && entries[packet.h.op].name!="glGetError" && entries[packet.h.op].name!="glBegin") if (auto wrong=GL(glGetError)()) {
                    fprintf(stderr,"frame %u call %u %s: GL error 0x%x, arguments",frame,ordinal,entries[packet.h.op].name.data(),wrong);
                    for (unsigned i=0;i<entries[packet.h.op].count;i++) fprintf(stderr," %llx",packet.a[i]);
                    fputc('\n',stderr);
                }
            }
            // Our library changes the last passes of a frame when it ends, so this looks at the window after that.
            static const bool after=getenv("ATW_REPLAY_AFTER")!=nullptr;
            if (after) replay.captured=true;
            else if (frame==unsigned(target) && !replay.captured) replay.picture();
            if (ours) ours(); else GL(glFlush)();
            if (after && frame==unsigned(target)) { GL(glBindFramebuffer)(GL_FRAMEBUFFER,screen); replay.picture(); }
            if (auto error=GL(glGetError)()) {
                fprintf(stderr,"GL error 0x%x\n",error);
                fail("unexpected error at end of frame");
            }
            if (frame%100==0 || frame==unsigned(target))
                fprintf(stderr,"frame %u: %u calls\n",frame,ordinal-1);
        }
        GL(glFinish)();
        gzclose(in);
        if (iterations) {
            prepare=false;
            if (nativeScene) {
                auto dest=std::string(replay.path)+".metal.ppm";
                metal::render(extract::scene,sceneShader,dest.c_str(),iterations);
                return 0;
            }
            if (bodies) { captureBodies(replay,iterations); return 0; }
            if (getenv("ATW_REPLAY_DUMP")) {
                for (const auto& cmd:tape) {
                    auto& e=entries[cmd.op];
                    printf("%u %s",cmd.ordinal,e.name.data());
                    for (unsigned i=0;i<e.count;i++) printf(" %llu",(e.pointers&(1<<i)) ? 0ull : cmd.args[i]);
                    puts("");
                }
                return 0;
            }
            if (const char* list=getenv("ATW_REPLAY_CASES")) experiments(list,iterations,!strcmp(argv[1],"apple"));
            else if (getenv("ATW_REPLAY_STREAM")) stream(iterations,!strcmp(argv[1],"apple"));
            else repeat(iterations,!strcmp(argv[1],"apple"));
        }
    }
}
