// Capture only in a private, account-free game. The trace contains textures and shader sources.
#include <dlfcn.h>
#include "trace.h"
#include <jni.h>
#include <zlib.h>
#include <mutex>
#include <unordered_map>
#include <unordered_set>

using namespace trace;
static void* original[functions];
static gzFile file;
static std::mutex lock;
static std::unordered_set<std::string> missed;
struct ClientState {
    struct Array { bool enabled; const char* pointer; unsigned stride, width; } arrays[arrayEnd]{};
    unsigned unit = 0, alignment = 4, row = 0, skipRows = 0, skipPixels = 0;
    unsigned arrayBuffer = 0, elements = 0, unpack = 0;
};
static thread_local struct State : ClientState {
    std::vector<std::pair<unsigned,ClientState>> saved;
    struct Range { const void* ptr; size_t size; };
    std::unordered_map<unsigned, unsigned> binding, sizes;
    std::unordered_map<unsigned, Range> maps;
} state;
static thread_local std::vector<uint8_t> packet;

struct Call {
    Header h{};
    uint64_t a[24]{};
    unsigned mask;
    unsigned copied = 0;
    std::string_view name;

    template<class... Args> explicit Call(unsigned op, Args... args)
        : a{bits(args)...}, mask(entries[op].pointers), name(base(entries[op].name)) {
        static_assert(sizeof...(Args) <= 24);
        h.op = op;
        packet.resize(sizeof h + sizeof...(args) * 8);
        if (!mask && !op) return;
        auto& s = state;
        if (name == "glBindBuffer") s.binding[a[0]] = a[1];
        if (name == "glPushClientAttrib") {
            s.arrayBuffer = s.binding[GL_ARRAY_BUFFER];
            s.elements = s.binding[GL_ELEMENT_ARRAY_BUFFER];
            s.unpack = s.binding[GL_PIXEL_UNPACK_BUFFER];
            s.saved.emplace_back(a[0],s);
        }
        if (name == "glPopClientAttrib") {
            if (s.saved.empty()) { h.missing=1; return; }
            auto& [flags,prev] = s.saved.back();
            if (flags & GL_CLIENT_VERTEX_ARRAY_BIT) {
                std::copy_n(prev.arrays,arrayEnd,s.arrays);
                s.unit = prev.unit;
                s.binding[GL_ARRAY_BUFFER] = prev.arrayBuffer;
                s.binding[GL_ELEMENT_ARRAY_BUFFER] = prev.elements;
            }
            if (flags & GL_CLIENT_PIXEL_STORE_BIT) {
                s.alignment=prev.alignment; s.row=prev.row;
                s.skipRows=prev.skipRows; s.skipPixels=prev.skipPixels;
                s.binding[GL_PIXEL_UNPACK_BUFFER]=prev.unpack;
            }
            s.saved.pop_back();
        }
        if (name == "glClientActiveTexture") s.unit = a[0] - GL_TEXTURE0;
        if (name == "glPixelStorei") {
            switch (a[0]) {
                case GL_UNPACK_ALIGNMENT: if (a[1] && a[1] <= 8) s.alignment = a[1]; break;
                case GL_UNPACK_ROW_LENGTH: s.row = a[1]; break;
                case GL_UNPACK_SKIP_ROWS: s.skipRows = a[1]; break;
                case GL_UNPACK_SKIP_PIXELS: s.skipPixels = a[1]; break;
            }
        }
        if (name == "glEnableClientState" || name == "glDisableClientState") {
            unsigned index = a[0] == GL_VERTEX_ARRAY ? position : a[0] == GL_COLOR_ARRAY ? color :
                a[0] == GL_NORMAL_ARRAY ? normal : a[0] == GL_TEXTURE_COORD_ARRAY && s.unit < 8 ? tex0 + s.unit : 0;
            if (index) s.arrays[index].enabled = name == "glEnableClientState";
            else h.missing = 1;
        }
        if ((name == "glEnableVertexAttribArray" || name == "glDisableVertexAttribArray") && a[0] < 16)
            s.arrays[attribute + a[0]].enabled = name == "glEnableVertexAttribArray";
        if (name == "glDrawArrays" || name == "glDrawArraysInstanced") arrays(a[1]+a[2]);
        if (name == "glUnmapBuffer") {
            auto& range = s.maps[s.binding[a[0]]];
            if (range.ptr) blob(mapped,range.ptr,range.size);
            range = {};
        }
        if (!mask) return;
        if (name == "glVertexPointer") array(position,a[0],a[1],a[2],3);
        else if (name == "glColorPointer") array(color,a[0],a[1],a[2],3);
        else if (name == "glNormalPointer") array(normal,3,a[0],a[1],2);
        else if (name == "glTexCoordPointer" && s.unit < 8) array(tex0+s.unit,a[0],a[1],a[2],3);
        else if (name == "glVertexAttribPointer" && a[0] < 16) array(attribute+a[0],a[1],a[2],a[4],5);
        else if (name == "glBufferData") {
            s.sizes[s.binding[a[0]]] = a[1];
            input(2,a[1]);
        } else if (name == "glBufferSubData") input(3,a[2]);
        else if (name == "glDrawBuffers" || name.starts_with("glDelete")) input(1,a[0]*4);
        else if (name == "glMultiDrawArrays") {
            input(1,a[3]*4);
            input(2,a[3]*4);
            if (a[3] && a[3] < 1000000) {
                unsigned end = 0;
                for (size_t i=0;i<a[3];i++)
                    end = std::max(end, ((unsigned*)a[1])[i]+((unsigned*)a[2])[i]);
                arrays(end);
            }
        } else if (name == "glDrawElements" || name == "glDrawElementsInstanced") {
            if (s.binding[GL_ELEMENT_ARRAY_BUFFER]) mask = 0;
            else {
                int width = bytes(a[2]);
                input(3,a[1]*width);
                unsigned end = 0;
                if (a[3] && width && width <= 4 && a[1]<10000000) {
                    for (size_t i=0; i<a[1]; i++) {
                        unsigned idx=0;
                        memcpy(&idx,(char*)a[3]+i*width,width);
                        end=std::max(end,idx+1);
                    }
                    arrays(end);
                }
            }
        } else if (name == "glTexImage2D" || name == "glTexSubImage2D") {
            if (s.binding[GL_PIXEL_UNPACK_BUFFER]) mask = 0;
            else {
                unsigned i = name == "glTexImage2D" ? 3 : 4;
                size_t w=a[i], rows=a[i+1], b=pixel(a[6],a[7]);
                size_t stride = ((s.row ? s.row : w)*b + s.alignment-1) & ~size_t(s.alignment-1);
                if (!a[8] || a[0]==GL_PROXY_TEXTURE_2D) { a[8]=0; mask=0; }
                else if (b && rows && w) input(8, (s.skipRows+rows-1)*stride + (s.skipPixels+w)*b);
            }
        } else if (name == "glShaderSource") {
            auto strings = (const char*const*)a[2];
            auto lengths = (const GLint*)a[3];
            if (a[1]<65536 && strings) {
                for (size_t i=0;i<a[1];i++)
                    blob(source, strings[i], lengths && lengths[i]>=0 ? size_t(lengths[i]) : strlen(strings[i]));
                a[2]=a[3]=0;
                mask=0;
            }
        } else if (name == "glGetUniformLocation" || name == "glGetAttribLocation") string(1);
        else if (name == "glBindAttribLocation" || name == "glBindFragDataLocation") string(2);
        else if (name.starts_with("glUniformMatrix") && name.size() > 15) {
            int dim=name[15]-'0';
            if (dim>=2 && dim<=4 && name.ends_with("fv")) input(3,a[1]*dim*dim*4);
        } else if (name.starts_with("glUniform") && name.ends_with("v") && name[9]>='1' && name[9]<='4')
            input(2,a[1]*(name[9]-'0')*4);
        else if (name == "glMultMatrixf" || name == "glLoadMatrixf") input(0,64);
        else if (name == "glMultMatrixd" || name == "glLoadMatrixd") input(0,128);
        else if (name == "glFogfv" || name == "glLightModelfv") input(1,(a[0]==GL_FOG_COLOR || a[0]==GL_LIGHT_MODEL_AMBIENT)?16:4);
        else if (name == "glLightfv" || name == "glMaterialfv" || name == "glTexEnvfv" || name == "glTexGenfv" || name == "glTexParameterfv")
            input(2, a[1]==GL_SPOT_DIRECTION ? 12 : a[1]==GL_POSITION || a[1]==GL_AMBIENT || a[1]==GL_DIFFUSE ||
                a[1]==GL_SPECULAR || a[1]==GL_EMISSION || a[1]==GL_AMBIENT_AND_DIFFUSE || a[1]==GL_TEXTURE_ENV_COLOR ||
                a[1]==GL_TEXTURE_BORDER_COLOR || a[1]==GL_OBJECT_PLANE || a[1]==GL_EYE_PLANE ? 16:4);
        else if (name == "glCallLists") input(2,a[0]*bytes(a[1]));
        else if (name == "glClipPlane") input(1,32);
        else if (name.starts_with("glGet") || name == "glReadPixels") {
            for (unsigned i=0;i<entries[op].count;i++) if (mask & (1u<<i)) a[i]=0;
            mask=0;
        }
    }

    void array(unsigned i, unsigned components, GLenum type, unsigned stride, int param) {
        auto& v = state.arrays[i];
        v.width=components*bytes(type);
        v.stride=stride?stride:v.width;
        bool vbo = state.binding[GL_ARRAY_BUFFER] != 0;
        if (!v.width || (vbo && a[param]>UINT32_MAX)) h.missing=1;
        v.pointer=vbo ? nullptr : (const char*)a[param];
        if (!vbo) a[param]=0;
        mask=0;
    }

    void arrays(size_t n) {
        if (!n) return;
        for (unsigned i=position;i<arrayEnd;i++) {
            auto& v=state.arrays[i];
            if (v.enabled && v.pointer) blob(i,v.pointer,(n-1)*v.stride+v.width);
        }
    }

    void blob(unsigned i, const void* data, size_t n) {
        if (!data || n>maxChunk || packet.size()+aligned(n)+8>maxChunk) { h.missing=1; return; }
        auto at=packet.size();
        packet.resize(at+8+aligned(n));
        Blob b{i,uint32_t(n)};
        memcpy(packet.data()+at,&b,8);
        memcpy(packet.data()+at+8,data,n);
    }

    void input(int i, size_t size) {
        if (a[i]) blob(i,(void*)a[i],size);
        copied |= 1u<<i;
        mask &= ~(1u<<i);
    }

    void string(int i) { if (a[i]) input(i,strlen((char*)a[i])+1); }

    void finish(uint64_t result=0) {
        if (name.starts_with("glGen") && mask==2) input(1,a[0]*4);
        if (name=="glMapBuffer" || name=="glMapBufferRange") {
            auto id=state.binding[a[0]];
            state.maps[id]={(void*)result,name=="glMapBuffer" ? state.sizes[id] : size_t(a[2])};
            result=0;
        }
        if (name=="glGetString" || name=="glGetStringi") result=0;
        if (mask) h.missing=1;
        for (unsigned i=0;copied;i++,copied>>=1) if (copied&1) a[i]=0;
        h.result=result;
        h.size=packet.size();
        memcpy(packet.data(),&h,sizeof h);
        memcpy(packet.data()+sizeof h,a,entries[h.op].count*8);
        std::lock_guard guard(lock);
        if (!file) return;
        if (h.missing && missed.emplace(name).second) fprintf(stderr,"[ATW Metal] missing data %s\n",entries[h.op].name.data());
        if (gzwrite(file,packet.data(),h.size)!=int(h.size) || (!h.op && gzoffset(file) > (int64_t(3)<<30))) {
            fprintf(stderr,"[ATW Metal] recording stopped (size limit or write failure)\n");
            gzclose(file);
            file=nullptr;
        }
        if (!h.op && file) gzflush(file,Z_SYNC_FLUSH);
    }
};

#include "wrap.inc"
static void* wrappers[] = {nullptr,
#define ENTRY(i, name, count, mask) (void*)&wrap_##name,
#include "entries.inc"
#undef ENTRY
};

extern "C" JNIEXPORT void JNICALL Java_com_atw_metal_Bridge_open(JNIEnv* e,jclass,jstring path) {
    auto p=e->GetStringUTFChars(path,nullptr);
    file=gzopen(p,"wb1");
    e->ReleaseStringUTFChars(path,p);
    if (!file) { e->ThrowNew(e->FindClass("java/io/IOException"),"Cannot create private trace"); return; }
    gzbuffer(file,1<<20);
    gzwrite(file,&magic,4);
    for (auto& entry:entries) gzwrite(file,entry.name.data(),entry.name.size()+1);
    gzputc(file,0);
    atexit([]{ if (file) gzclose(file); });
}

extern "C" JNIEXPORT jlong JNICALL Java_com_atw_metal_Bridge_address(JNIEnv* e,jclass,jlong real,jstring key) {
    if (!real) return 0;
    auto n=e->GetStringUTFChars(key,nullptr);
    auto entry=std::lower_bound(entries+1,entries+functions,n,[](Entry e,const char* name){return e.name<name;});
    if (entry!=entries+functions && entry->name==n) {
        size_t i=entry-entries;
        original[i]=(void*)real;
        real=(jlong)wrappers[i];
    } else {
        std::lock_guard guard(lock);
        if (missed.emplace(n).second) fprintf(stderr,"[ATW Metal] lookup outside capture registry: %s\n",n);
    }
    e->ReleaseStringUTFChars(key,n);
    return real;
}

extern "C" JNIEXPORT void JNICALL Java_com_atw_metal_Bridge_frame(JNIEnv*,jclass) { Call(0).finish(); }

extern "C" JNIEXPORT jboolean JNICALL Java_com_atw_metal_Bridge_batch(JNIEnv* e,jclass,jobject header,jobject data) {
    using BatchFn=bool(*)(const void*,size_t,const void*,size_t);
    static BatchFn fn=nullptr;
    static bool looked=false;
    if (!looked) { looked=true; fn=(BatchFn)dlsym(RTLD_DEFAULT,"atwMetalBatch"); }
    if (!fn || !header || !data) return JNI_FALSE;
    auto* h=e->GetDirectBufferAddress(header);
    auto* d=e->GetDirectBufferAddress(data);
    auto hc=e->GetDirectBufferCapacity(header), dc=e->GetDirectBufferCapacity(data);
    if (!h || !d || hc<0 || dc<0) return JNI_FALSE;
    return fn(h,size_t(hc),d,size_t(dc)) ? JNI_TRUE : JNI_FALSE;
}
