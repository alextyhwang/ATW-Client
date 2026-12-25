#include "scene.h"
#include <cmath>

// This adapter runs only while preparing a private recording with Apple's GL. All GL reads
// happen before timing. The isolated body test has a separate control and instance format.
namespace extract {
using namespace metal;
static Scene scene;
static unsigned compiling,limit;
static bool active;
struct Mesh {
    unsigned primitive=0;
    std::vector<Vertex> vertices;
    bool colors=false;
};
static std::map<unsigned,std::vector<Mesh>> lists;
static Vertex immediate;
static Mesh open;
static float rows[144];
static bool posed;
static int get(GLenum p) { GLint v; GL(glGetIntegerv)(p,&v); return v; }
static bool enabled(GLenum p) { return GL(glIsEnabled)(p); }
static float scalar(GLenum p) { float v; GL(glGetFloatv)(p,&v); return v; }
static Vec vec(GLenum p) { Vec v{}; GL(glGetFloatv)(p,(float*)&v); return v; }
static void checkGL(const char* label) { if (GL(glGetError)()) fail(label); }

static unsigned target() {
    GLint name;
    GL(glGetFramebufferAttachmentParameteriv)(GL_FRAMEBUFFER,GL_COLOR_ATTACHMENT0,
                                             GL_FRAMEBUFFER_ATTACHMENT_OBJECT_NAME,&name);
    if (name<=0) fail("missing color target");
    return name;
}

static void sample(Draw& d,int slot) {
    unsigned id=d.tex[slot]=get(GL_TEXTURE_BINDING_2D);
    if (!id) fail("missing texture");
    // Earlier passes in this frame must supply their own color. Only history, sampled
    // before its first write, can carry pixels from a previous GL framebuffer.
    bool rendered=std::any_of(scene.draws.begin(),scene.draws.end(),[id](const Draw& draw){return draw.target==id;});
    if (id==d.target) fail("render feedback");
    auto param=[](unsigned p) { int v; GL(glGetTexParameteriv)(GL_TEXTURE_2D,p,&v); return v; };
    int filter=param(GL_TEXTURE_MIN_FILTER);
    unsigned level=filter==GL_NEAREST_MIPMAP_LINEAR ? param(GL_TEXTURE_MAX_LEVEL) : 0;
    if (filter!=GL_NEAREST && filter!=GL_LINEAR && filter!=GL_NEAREST_MIPMAP_LINEAR)
        fail("unsupported minification");
    d.samplers[slot]=(filter==GL_LINEAR ? 1 : level ? 2 : 0) | (param(GL_TEXTURE_WRAP_S)!=GL_REPEAT ? 4 : 0)
                     | (param(GL_TEXTURE_WRAP_T)!=GL_REPEAT ? 8 : 0);
    if (rendered) return;
    auto& images=scene.textures[id];
    if (!images.empty() && images.size()>level) return;
    GL(glPushClientAttrib)(GL_CLIENT_PIXEL_STORE_BIT);
    GL(glPixelStorei)(GL_PACK_ROW_LENGTH,0);
    GL(glPixelStorei)(GL_PACK_SKIP_ROWS,0);
    GL(glPixelStorei)(GL_PACK_SKIP_PIXELS,0);
    GL(glPixelStorei)(GL_PACK_ALIGNMENT,1);
    for (unsigned i=images.size();i<=level;++i) {
        GLint w,h;
        GL(glGetTexLevelParameteriv)(GL_TEXTURE_2D,i,GL_TEXTURE_WIDTH,&w);
        GL(glGetTexLevelParameteriv)(GL_TEXTURE_2D,i,GL_TEXTURE_HEIGHT,&h);
        if ((!w || !h) && i) break;
        if (w<1 || h<1 || w>8192 || h>8192) fail("invalid texture size");
        auto& img=images.emplace_back();
        img.width=w;img.height=h;img.pixels.resize(size_t(w)*h*4);
        GL(glGetTexImage)(GL_TEXTURE_2D,i,GL_RGBA,GL_UNSIGNED_BYTE,img.pixels.data());
        if (w==1 && h==1) break;
    }
    GL(glPopClientAttrib)();
    checkGL("reading texture");
}

// Read an array while its original pointer or its VBO is still live, including at list compilation.
static Mesh arrays(unsigned primitive,unsigned first,unsigned count) {
    Mesh m{primitive};
    if (count>1000000 || first>1000000) fail("oversize array");
    m.vertices.resize(count);
    auto field=[&](GLenum enable,GLenum pointer,GLenum size,GLenum type,GLenum stride,GLenum buffer,
                   unsigned offset,unsigned maxSize) {
        if (!enabled(enable)) return;
        unsigned n=size?get(size):3, kind=get(type), step=get(stride);
        if (n>maxSize || n<2) fail("array component count");
        unsigned bytes=kind==GL_FLOAT?4:kind==GL_UNSIGNED_BYTE || kind==GL_BYTE?1:0;
        if (!bytes) fail("array type");
        if (!step) step=n*bytes;
        void* ptr=nullptr;
        GL(glGetPointerv)(pointer,&ptr);
        unsigned name=get(buffer);
        std::vector<uint8_t> storage;
        const uint8_t* data;
        if (name) {
            int saved=get(GL_ARRAY_BUFFER_BINDING);
            GL(glBindBuffer)(GL_ARRAY_BUFFER,name);
            storage.resize((count-1)*step+n*bytes);
            GL(glGetBufferSubData)(GL_ARRAY_BUFFER,uintptr_t(ptr)+first*step,storage.size(),storage.data());
            GL(glBindBuffer)(GL_ARRAY_BUFFER,saved);
            data=storage.data();
        } else {
            if (!ptr) fail("missing client array pointer");
            data=(uint8_t*)ptr+first*step;
        }
        for (unsigned i=0;i<count;++i) {
            float values[4];
            auto* src=data+i*step;
            if (kind==GL_FLOAT) memcpy(values,src,4*n);
            else for (unsigned j=0;j<n;++j) values[j]=kind==GL_BYTE ? std::max(-1.f,int8_t(src[j])/127.f) : src[j]/255.f;
            memcpy((uint8_t*)&m.vertices[i]+offset,values,4*n);
        }
    };
    field(GL_VERTEX_ARRAY,GL_VERTEX_ARRAY_POINTER,GL_VERTEX_ARRAY_SIZE,GL_VERTEX_ARRAY_TYPE,GL_VERTEX_ARRAY_STRIDE,
          GL_VERTEX_ARRAY_BUFFER_BINDING,offsetof(Vertex,x),4);
    field(GL_NORMAL_ARRAY,GL_NORMAL_ARRAY_POINTER,0,GL_NORMAL_ARRAY_TYPE,GL_NORMAL_ARRAY_STRIDE,
          GL_NORMAL_ARRAY_BUFFER_BINDING,offsetof(Vertex,nx),3);
    field(GL_COLOR_ARRAY,GL_COLOR_ARRAY_POINTER,GL_COLOR_ARRAY_SIZE,GL_COLOR_ARRAY_TYPE,GL_COLOR_ARRAY_STRIDE,
          GL_COLOR_ARRAY_BUFFER_BINDING,offsetof(Vertex,r),4);
    m.colors=enabled(GL_COLOR_ARRAY);
    int saved=get(GL_CLIENT_ACTIVE_TEXTURE);
    GL(glClientActiveTexture)(GL_TEXTURE0);
    field(GL_TEXTURE_COORD_ARRAY,GL_TEXTURE_COORD_ARRAY_POINTER,GL_TEXTURE_COORD_ARRAY_SIZE,GL_TEXTURE_COORD_ARRAY_TYPE,
          GL_TEXTURE_COORD_ARRAY_STRIDE,GL_TEXTURE_COORD_ARRAY_BUFFER_BINDING,offsetof(Vertex,u),2);
    GL(glClientActiveTexture)(saved);
    checkGL("reading vertex array");
    return m;
}

static void indices(unsigned primitive,unsigned start,unsigned n) {
    auto& out=scene.indices;
    if (primitive==GL_QUADS) {
        if (n%4) fail("incomplete quad");
        for (unsigned j=start;j<start+n;j+=4) out.insert(out.end(),{j,j+1,j+2,j,j+2,j+3});
    } else if (primitive==GL_TRIANGLE_FAN || primitive==GL_TRIANGLE_STRIP) {
        for (unsigned j=2;j<n;++j) {
            unsigned a=primitive==GL_TRIANGLE_FAN?start:start+j-2, b=start+j-1;
            if (primitive==GL_TRIANGLE_STRIP && j%2) std::swap(a,b);
            out.insert(out.end(),{a,b,start+j});
        }
    } else if (primitive==GL_LINES) {
        for (unsigned j=0;j<n;++j) out.push_back(start+j);
    } else fail("unsupported primitive");
}
static Draw& begin(Mode mode) {
    auto& d=scene.draws.emplace_back();
    d.call=ordinal;
    d.target=scene.output=target();
    d.first=scene.indices.size();
    d.pipeline.mode=mode;
    d.scissor[2]=scene.width;
    d.scissor[3]=scene.height;
    if (enabled(GL_SCISSOR_TEST)) {
        GLint corners[4];
        GL(glGetIntegerv)(GL_SCISSOR_BOX,corners);
        for(int i=0;i<2;++i) {
            int full=d.scissor[i+2];
            d.scissor[i]=std::clamp(corners[i],0,full);
            d.scissor[i+2]=std::clamp(corners[i]+corners[i+2],int(d.scissor[i]),full)-d.scissor[i];
        }
    }
    return d;
}

static void clear(unsigned mask) {
    auto& d=begin(Mode::Clear);
    d.clear=vec(GL_COLOR_CLEAR_VALUE);
    if (!(mask&GL_COLOR_BUFFER_BIT)) d.pipeline.mask=0;
    if ((mask&GL_DEPTH_BUFFER_BIT) && get(GL_DEPTH_WRITEMASK)) {
        d.z.depth=GL_ALWAYS;d.z.write=true;
    }
    if (mask&GL_STENCIL_BUFFER_BIT) {
        d.z.stencil=GL_ALWAYS;d.z.op=GL_REPLACE;
        d.front=d.back=get(GL_STENCIL_CLEAR_VALUE);
    }
}

static State& state(Draw& d) {
    auto& s=scene.states.emplace_back();
    auto& p=d.pipeline;
    d.cull=enabled(GL_CULL_FACE);
    if (d.cull && (get(GL_CULL_FACE_MODE)!=GL_BACK || get(GL_FRONT_FACE)!=GL_CCW)) fail("unsupported culling");
    if (enabled(GL_DEPTH_TEST)) {
        d.z.depth=get(GL_DEPTH_FUNC);
        d.z.write=get(GL_DEPTH_WRITEMASK);
    }
    if (enabled(GL_POLYGON_OFFSET_FILL)) {
        d.bias=scalar(GL_POLYGON_OFFSET_UNITS);d.slope=scalar(GL_POLYGON_OFFSET_FACTOR);
    }
    if (enabled(GL_BLEND)) {
        p.src=get(GL_BLEND_SRC_RGB); p.dst=get(GL_BLEND_DST_RGB);
        p.sa=get(GL_BLEND_SRC_ALPHA); p.da=get(GL_BLEND_DST_ALPHA);
    }
    if (enabled(GL_STENCIL_TEST)) {
        d.z.stencil=get(GL_STENCIL_FUNC);
        d.z.op=get(GL_STENCIL_PASS_DEPTH_PASS);
        d.front=get(GL_STENCIL_REF);
        d.back=get(GL_STENCIL_BACK_REF);
        if (get(GL_STENCIL_FAIL)!=GL_KEEP || get(GL_STENCIL_PASS_DEPTH_FAIL)!=GL_KEEP ||
            get(GL_STENCIL_BACK_FUNC)!=int(d.z.stencil) || get(GL_STENCIL_BACK_PASS_DEPTH_PASS)!=int(d.z.op))
            fail("unsupported stencil");
    }
    GLboolean mask[4];GL(glGetBooleanv)(GL_COLOR_WRITEMASK,mask);
    p.mask=mask[0]*8+mask[1]*4+mask[2]*2+mask[3];
    GL(glGetFloatv)(GL_MODELVIEW_MATRIX,(float*)&s.view);
    GL(glGetFloatv)(GL_PROJECTION_MATRIX,(float*)&s.projection);
    if (enabled(GL_ALPHA_TEST) && get(GL_ALPHA_TEST_FUNC)!=GL_GREATER) fail("unsupported alpha test");
    s.params.x=enabled(GL_ALPHA_TEST)?scalar(GL_ALPHA_TEST_REF):-1;
    if (enabled(GL_FOG)) {
        if (get(GL_FOG_MODE)!=GL_LINEAR) fail("nonlinear fog");
        s.flags|=Fog;s.fog=vec(GL_FOG_COLOR);
        s.params.y=scalar(GL_FOG_START);s.params.z=scalar(GL_FOG_END);
    }
    if (enabled(GL_LIGHTING)) {
        s.flags|=Lighting;
        s.ambient=vec(GL_LIGHT_MODEL_AMBIENT);
        for(int i=0;i<2;++i) {
            GL(glGetLightfv)(GL_LIGHT0+i,GL_POSITION,(float*)&s.light[i]);
            GL(glGetLightfv)(GL_LIGHT0+i,GL_DIFFUSE,(float*)&s.diffuse[i]);
        }
    }
    unsigned program=get(GL_CURRENT_PROGRAM);
    if (program) {
        auto location=[&](const char* name){ return GL(glGetUniformLocation)(program,name); };
        auto uniform=[&](const char* name,Vec& v) {
            int loc=location(name);if (loc<0) fail("missing uniform");
            GL(glGetUniformfv)(program,loc,(float*)&v);
        };
        if (location("rows[0]")>=0) {
            if (!posed) fail("missing pose");
            s.flags|=Posed;
            s.pose=scene.poses.size();
            scene.poses.resize(s.pose+36);
            memcpy(scene.poses.data()+s.pose,rows,36*sizeof(Vec));
            if (!p.mask) p.mode=Mode::Mask;
        } else if (location("towardCamera")>=0) {
            p.mode=Mode::Map;
            uniform("towardCamera",s.map[0]); uniform("elevation",s.map[1]);
            uniform("ring",s.map[2]);uniform("cutout",s.map[3]);
        } else if (location("Phosphor")>=0) {
            p.mode=Mode::Trail;
            uniform("Phosphor",s.map[0]);uniform("LerpFactor",s.map[1]);
        } else if (location("ColorModulate")>=0 && location("DiffuseSampler")>=0) {
            p.mode=Mode::Copy; uniform("ColorModulate",s.map[0]);
        } else fail("unknown program");
    }
    int saved=get(GL_ACTIVE_TEXTURE);
    GL(glActiveTexture)(GL_TEXTURE0);
    if (enabled(GL_TEXTURE_2D)) {
        s.flags|=Texture;
        sample(d,0);
    }
    GL(glActiveTexture)(GL_TEXTURE1);
    if ((enabled(GL_TEXTURE_2D) && p.mode!=Mode::Copy) || p.mode==Mode::Map) {
        s.flags|=Lightmap;
        sample(d,1);
        Mat mat;
        GL(glGetFloatv)(GL_TEXTURE_MATRIX,(float*)&mat);
        s.lightUV=simd_mul(mat,vec(GL_CURRENT_TEXTURE_COORDS));
    }
    GL(glActiveTexture)(saved);
    checkGL("preparing native state");
    return s;
}

static void emit(const Mesh& mesh) {
    if (mesh.vertices.empty()) return;
    auto& d=begin(mesh.primitive==GL_LINES?Mode::Lines:Mode::Fixed);
    auto& s=state(d);
    Vec tint=vec(GL_CURRENT_COLOR);
    unsigned first=scene.vertices.size();
    if (mesh.primitive==GL_LINES) {
        d.cull=false; // GL line primitives have no front or back face.
        float widths[2];
        GL(glGetFloatv)(GL_ALIASED_LINE_WIDTH_RANGE,widths);
        s.map[0]=Vec{float(scene.width),float(scene.height),std::clamp(scalar(GL_LINE_WIDTH),widths[0],widths[1]),0};
        if (mesh.vertices.size()%2) fail("odd line endpoints");
        for (size_t i=0;i<mesh.vertices.size();i+=2) {
            for (int corner:{0,1,2,3}) {
                auto v=mesh.vertices[i+(corner==1 || corner==2)];
                auto& other=mesh.vertices[i+(corner==0 || corner==3)];
                v.nx=other.x;v.ny=other.y;v.nz=other.z;
                v.part=corner<2?-1:1;
                v.state=scene.states.size()-1;
                scene.vertices.push_back(v);
            }
        }
        indices(GL_QUADS,first,mesh.vertices.size()*2);
        d.count=scene.indices.size()-d.first;
        return;
    }
    for (auto v:mesh.vertices) {
        if (!mesh.colors) memcpy(&v.r,&tint,sizeof tint);
        v.state=scene.states.size()-1;
        scene.vertices.push_back(v);
    }
    indices(mesh.primitive,first,mesh.vertices.size());
    d.count=scene.indices.size()-d.first;
}

static void terrain(const uint64_t* a) {
    if (a[0]!=GL_QUADS || get(GL_VERTEX_ARRAY_STRIDE)!=28 || !get(GL_ARRAY_BUFFER_BINDING))
        fail("expected region vertices");
    auto& d=begin(Mode::Terrain);
    state(d);
    auto first=unpack<const GLint*>(a[1]), counts=unpack<const GLsizei*>(a[2]);
    std::vector<uint8_t> bytes;
    for (unsigned i=0;i<a[3];++i) {
        unsigned n=counts[i],start=scene.tiles.size();
        if (!n) continue;
        if (n>4000000 || first[i]<0) fail("invalid range");
        bytes.resize(28*n);
        GL(glGetBufferSubData)(GL_ARRAY_BUFFER,size_t(first[i])*28,bytes.size(),bytes.data());
        checkGL("reading region vertices");
        scene.tiles.resize(start+n);
        for(unsigned j=0;j<n;++j) {
            auto& tile=scene.tiles[start+j];
            memcpy(&tile,bytes.data()+28*j,28);
            tile.state=scene.states.size()-1;
        }
        indices(GL_QUADS,start,n);
    }
    d.count=scene.indices.size()-d.first;
    if (scene.draws.size()<2) return;
    auto& prev=scene.draws[scene.draws.size()-2];
    if (prev.pipeline==d.pipeline && prev.z==d.z && prev.tex[0]==d.tex[0] && prev.tex[1]==d.tex[1]
        && prev.samplers[0]==d.samplers[0] && prev.samplers[1]==d.samplers[1] && prev.target==d.target
        && prev.cull==d.cull && prev.bias==d.bias && prev.slope==d.slope
        && !memcmp(prev.scissor,d.scissor,sizeof d.scissor)) {
        prev.count+=d.count;
        scene.draws.pop_back();
    }
}
// Lists store their vertex bytes at compilation. Matrix, texture and lighting come from the call.
static void capture(unsigned op,const uint64_t* a) {
    if (op==op_glNewList) {
        compiling=a[0];
        lists[compiling].clear();
        return;
    }
    if (op==op_glEndList) { compiling=0; return; }
    if (!compiling && !active) return;
    auto consume=[](Mesh&& m) {
        if (compiling) lists[compiling].push_back(std::move(m));
        else emit(m);
    };
    auto f=[&](unsigned i) { return unpack<float>(a[i]); };
    if (!open.primitive) {
        switch (op) {
            case op_glCallList:
                if (!lists.count(a[0])) fail("unrecorded display list");
                for(auto& m:lists.at(a[0])) emit(m);
                break;
            case op_glUniform4fv:if (a[1]==36) { memcpy(rows,unpack<const float*>(a[2]),sizeof rows); posed=true; }break;
            case op_glClear:clear(a[0]);break;
            case op_glDrawArrays:if (a[2]) consume(arrays(a[0],a[1],a[2]));break;
            case op_glMultiDrawArrays:terrain(a);break;
            case op_glBegin:{
                open.primitive=a[0];open.colors=true;
                immediate={};
                Vec color=vec(GL_CURRENT_COLOR);
                memcpy(&immediate.r,&color,sizeof color);
                break;
            }
        }
        return;
    }
    switch (op) {
        case op_glEnd:consume(std::move(open));open={};break;
        case op_glColor4f:immediate.r=f(0);immediate.g=f(1);immediate.b=f(2);immediate.a=f(3);break;
        case op_glColor4ub:
            immediate.r=uint8_t(a[0])/255.f;immediate.g=uint8_t(a[1])/255.f;
            immediate.b=uint8_t(a[2])/255.f;immediate.a=uint8_t(a[3])/255.f;break;
        case op_glTexCoord2f:immediate.u=f(0);immediate.v=f(1);break;
        case op_glVertex2f:case op_glVertex3f:
            immediate.x=f(0);immediate.y=f(1);immediate.z=op==op_glVertex2f?0:f(2);
            open.vertices.push_back(immediate);break;
        default:fail("unsupported immediate call");
    }
}
} // namespace extract
