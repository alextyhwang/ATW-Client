#import <Metal/Metal.h>
#include "scene.h"
#include <cstdio>
#include <array>
#include <cstring>
#include <time.h>

namespace metal {
namespace {
void require(bool ok,const char* step,NSError* e=nil) {
    if (!ok) {
        fprintf(stderr,"scene %s: %s\n",step,e.localizedDescription.UTF8String ?: "failed");
        exit(2);
    }
}

MTLBlendFactor blend(unsigned factor,bool alpha) {
    switch(factor) {
        case 0:return MTLBlendFactorZero;
        case 1:return MTLBlendFactorOne;
        case 0x300:return alpha?MTLBlendFactorSourceAlpha:MTLBlendFactorSourceColor;
        case 0x301:return alpha?MTLBlendFactorOneMinusSourceAlpha:MTLBlendFactorOneMinusSourceColor;
        case 0x302:return MTLBlendFactorSourceAlpha;
        case 0x303:return MTLBlendFactorOneMinusSourceAlpha;
        case 0x306:return alpha?MTLBlendFactorDestinationAlpha:MTLBlendFactorDestinationColor;
        default:require(false,"blend factor");return MTLBlendFactorZero;
    }
}

// How each pipeline was made, for the variants of scenelab.
std::map<const void*,MTLRenderPipelineDescriptor*> recipes;
struct Work {
    Draw draw;
    id<MTLRenderPipelineState> pipeline;
    id<MTLDepthStencilState> depth;
    id<MTLTexture> tex[2];
    id<MTLSamplerState> sampler[2];
};
struct Pass {
    MTLRenderPassDescriptor* desc;
    std::vector<Work> commands;
};
struct Renderer {
    id<MTLDevice> dev=MTLCreateSystemDefaultDevice();
    id<MTLCommandQueue> queue=[dev newCommandQueue];
    id<MTLLibrary> library;
    id<MTLBuffer> vertices,tiles,indices;
    id<MTLTexture> output,z;
    std::map<unsigned,id<MTLTexture>> textures;
    std::map<unsigned,id<MTLSamplerState>> samplers;
    std::map<Pipeline,id<MTLRenderPipelineState>> pipelines;
    std::map<ZState,id<MTLDepthStencilState>> depths;
    std::vector<Pass> passes;
    struct Slot {
        id<MTLBuffer> states,poses;
        id<MTLCommandBuffer> buffer;
    };
    std::array<Slot,2> ring{};
    const Scene& scene;

    id<MTLSamplerState> sampler(unsigned key) {
        auto& result=samplers[key];
        if (!result) {
            auto d=[MTLSamplerDescriptor new];
            d.sAddressMode=(key&4)?MTLSamplerAddressModeClampToEdge:MTLSamplerAddressModeRepeat;
            d.tAddressMode=(key&8)?MTLSamplerAddressModeClampToEdge:MTLSamplerAddressModeRepeat;
            d.minFilter=d.magFilter=(key&1)?MTLSamplerMinMagFilterLinear:MTLSamplerMinMagFilterNearest;
            if (key&2) d.mipFilter=MTLSamplerMipFilterLinear;
            result=[dev newSamplerStateWithDescriptor:d];
            require(result,"sampler");
        }
        return result;
    }

    id<MTLRenderPipelineState> pipeline(Pipeline key) {
        auto& result=pipelines[key];
        if (result) return result;
        NSString* vs=@"fixed",*fs=@"surface";
        switch(key.mode) {
            case Mode::Terrain:vs=@"world";fs=@"ground";break;
            case Mode::Clear:vs=@"full";fs=@"clearColor";break;
            case Mode::Trail:vs=@"full";fs=@"history";break;
            case Mode::Copy:vs=@"full";fs=@"copyColor";break;
            case Mode::Map:fs=@"mapColor";break;
            case Mode::Lines:vs=@"wideLine";break;
            case Mode::Mask:vs=@"maskPosition";fs=nil;break;
            default:break;
        }
        auto d=[MTLRenderPipelineDescriptor new];
        d.vertexFunction=[library newFunctionWithName:vs];
        if (fs) d.fragmentFunction=[library newFunctionWithName:fs];
        auto target=d.colorAttachments[0];
        target.pixelFormat=MTLPixelFormatRGBA8Unorm;
        target.writeMask=MTLColorWriteMask(key.mask);
        if (key.src || key.dst || key.sa || key.da) {
            target.blendingEnabled=YES;
            target.sourceRGBBlendFactor=blend(key.src,false);
            target.destinationRGBBlendFactor=blend(key.dst,false);
            target.sourceAlphaBlendFactor=blend(key.sa,true);
            target.destinationAlphaBlendFactor=blend(key.da,true);
        }
        d.depthAttachmentPixelFormat=d.stencilAttachmentPixelFormat=MTLPixelFormatDepth32Float_Stencil8;
        NSError* err=nil;
        result=[dev newRenderPipelineStateWithDescriptor:d error:&err];
        require(result,"pipeline",err);
        recipes[(__bridge const void*)result]=d;
        return result;
    }

    id<MTLDepthStencilState> depth(ZState key) {
        auto& result=depths[key];
        if (result) return result;
        auto d=[MTLDepthStencilDescriptor new];
        d.depthWriteEnabled=key.write;
        d.depthCompareFunction=key.depth?MTLCompareFunction(key.depth-0x200):MTLCompareFunctionAlways;
        if (key.stencil) {
            auto stencil=[MTLStencilDescriptor new];
            stencil.stencilCompareFunction=MTLCompareFunction(key.stencil-0x200);
            switch(key.op) {
                case 0:stencil.depthStencilPassOperation=MTLStencilOperationZero;break;
                case 0x1e00:stencil.depthStencilPassOperation=MTLStencilOperationKeep;break;
                case 0x1e01:stencil.depthStencilPassOperation=MTLStencilOperationReplace;break;
                default:require(false,"stencil operation");
            }
            d.frontFaceStencil=d.backFaceStencil=stencil;
        }
        result=[dev newDepthStencilStateWithDescriptor:d];
        require(result,"depth state");
        return result;
    }

    void image(unsigned name,const std::vector<Image>& levels,bool render) {
        auto& base=levels.front();
        auto desc=[MTLTextureDescriptor texture2DDescriptorWithPixelFormat:MTLPixelFormatRGBA8Unorm
            width:base.width height:base.height mipmapped:NO];
        desc.mipmapLevelCount=levels.size();
        desc.storageMode=MTLStorageModeShared;
        desc.usage=MTLTextureUsageShaderRead | (render?MTLTextureUsageRenderTarget:MTLTextureUsageUnknown);
        auto tex=[dev newTextureWithDescriptor:desc];
        require(tex,"texture");
        for (size_t i=0;i<levels.size();++i) {
            auto& level=levels[i];
            if (!level.pixels.empty()) [tex replaceRegion:MTLRegionMake2D(0,0,level.width,level.height)
                mipmapLevel:i withBytes:level.pixels.data() bytesPerRow:level.width*4];
        }
        textures[name]=tex;
    }
    id<MTLBuffer> allocate(size_t bytes,const void* data=nullptr) {
        auto buf=[dev newBufferWithLength:std::max(bytes,size_t(16)) options:MTLResourceStorageModeShared];
        require(buf,"geometry");
        if (data && bytes) memcpy(buf.contents,data,bytes);
        return buf;
    }

    Renderer(const Scene& s,const char* shader):scene(s) {
        require(dev && queue && !s.draws.empty(),"setup");
        NSError* err=nil;
        auto src=[NSString stringWithContentsOfFile:[NSString stringWithUTF8String:shader]
            encoding:NSUTF8StringEncoding error:&err];
        require(src,"read shader",err);
        auto options=[MTLCompileOptions new];options.mathMode=MTLMathModeSafe;
        library=[dev newLibraryWithSource:src options:options error:&err];
        require(library,"compile",err);
        vertices=allocate(s.vertices.size()*sizeof(Vertex),s.vertices.data());
        tiles=allocate(s.tiles.size()*sizeof(Tile),s.tiles.data());
        indices=allocate(s.indices.size()*sizeof(uint32_t),s.indices.data());
        for(auto& slot:ring) {
            slot.states=allocate(s.states.size()*sizeof(State));
            slot.poses=allocate(s.poses.size()*sizeof(Vec));
        }
        auto desc=[MTLTextureDescriptor texture2DDescriptorWithPixelFormat:MTLPixelFormatDepth32Float_Stencil8
            width:s.width height:s.height mipmapped:NO];
        desc.storageMode=MTLStorageModePrivate;
        desc.usage=MTLTextureUsageRenderTarget;
        z=[dev newTextureWithDescriptor:desc];
        require(z,"depth");
        for (auto& d:s.draws) if (!textures.count(d.target)) {
            if (s.textures.count(d.target)) image(d.target,s.textures.at(d.target),true);
            else image(d.target,{{s.width,s.height}},true);
        }
        for(auto& [name,levels]:s.textures) if (!textures.count(name)) image(name,levels,false);
        image(0,{{1,1,{255,255,255,255}}},false);
        output=textures.at(s.output);
        unsigned bound=0;
        for (auto& d:s.draws) {
            if (bound!=d.target) {
                bound=d.target;
                auto pass=[MTLRenderPassDescriptor renderPassDescriptor];
                auto color=pass.colorAttachments[0];
                color.texture=textures.at(bound);
                color.loadAction=MTLLoadActionLoad;
                color.storeAction=MTLStoreActionStore;
                pass.depthAttachment.texture=pass.stencilAttachment.texture=z;
                pass.depthAttachment.loadAction=pass.stencilAttachment.loadAction=MTLLoadActionClear;
                pass.depthAttachment.storeAction=pass.stencilAttachment.storeAction=MTLStoreActionDontCare;
                pass.depthAttachment.clearDepth=1;
                passes.push_back({pass});
                if (d.pipeline.mode==Mode::Clear && d.pipeline.mask==15) {
                    color.loadAction=MTLLoadActionClear;
                    color.clearColor=MTLClearColorMake(d.clear.x,d.clear.y,d.clear.z,d.clear.w);
                    continue;
                }
            }
            auto& cmd=passes.back().commands.emplace_back();
            cmd.draw=d;
            cmd.pipeline=pipeline(d.pipeline);
            cmd.depth=depth(d.z);
            for(int i=0;i<2;++i) {
                cmd.tex[i]=textures.at(d.tex[i]);
                cmd.sampler[i]=sampler(d.samplers[i]);
            }
            if (d.pipeline.mode==Mode::Copy || d.pipeline.mode==Mode::Trail)
                cmd.draw.clear=s.states.at(s.vertices.at(s.indices.at(d.first)).state).map[0];
        }
    }
    void submit(Slot& slot) {
        if (!scene.states.empty()) memcpy(slot.states.contents,scene.states.data(),scene.states.size()*sizeof(State));
        if (!scene.poses.empty()) memcpy(slot.poses.contents,scene.poses.data(),scene.poses.size()*sizeof(Vec));
        slot.buffer=[queue commandBuffer];
        for(auto& pass:passes) {
            auto enc=[slot.buffer renderCommandEncoderWithDescriptor:pass.desc];
            require(enc,"encoder");
            [enc setVertexBuffer:slot.states offset:0 atIndex:1];
            [enc setVertexBuffer:slot.poses offset:0 atIndex:2];
            [enc setFragmentBuffer:slot.states offset:0 atIndex:1];
            [enc setFrontFacingWinding:MTLWindingClockwise];
            const Work* last=nullptr;
            for (auto& work:pass.commands) {
                auto& d=work.draw;
                Mode mode=d.pipeline.mode;
                if (!last || last->pipeline!=work.pipeline) [enc setRenderPipelineState:work.pipeline];
                if (!last || last->depth!=work.depth) [enc setDepthStencilState:work.depth];
                if (!last || last->draw.front!=d.front || last->draw.back!=d.back)
                    [enc setStencilFrontReferenceValue:d.front backReferenceValue:d.back];
                if (!last || last->draw.cull!=d.cull) [enc setCullMode:d.cull?MTLCullModeBack:MTLCullModeNone];
                if (!last || last->draw.bias!=d.bias || last->draw.slope!=d.slope)
                    [enc setDepthBias:d.bias slopeScale:d.slope clamp:0];
                if (!last || memcmp(last->draw.scissor,d.scissor,sizeof d.scissor)) {
                    MTLScissorRect rect{d.scissor[0],d.scissor[1],d.scissor[2],d.scissor[3]};
                    [enc setScissorRect:rect];
                }
                if (!last || (last->draw.pipeline.mode==Mode::Terrain)!=(mode==Mode::Terrain))
                    [enc setVertexBuffer:mode==Mode::Terrain?tiles:vertices offset:0 atIndex:0];
                for (int i=0;i<2;++i) {
                    if (!last || last->tex[i]!=work.tex[i]) [enc setFragmentTexture:work.tex[i] atIndex:i];
                    if (!last || last->sampler[i]!=work.sampler[i]) [enc setFragmentSamplerState:work.sampler[i] atIndex:i];
                }
                last=&work;
                if (mode==Mode::Clear || mode==Mode::Trail || mode==Mode::Copy) {
                    [enc setFragmentBytes:&d.clear length:sizeof d.clear atIndex:0];
                    [enc drawPrimitives:MTLPrimitiveTypeTriangle vertexStart:0 vertexCount:3];
                } else {
                    [enc drawIndexedPrimitives:MTLPrimitiveTypeTriangle
                        indexCount:d.count indexType:MTLIndexTypeUInt32 indexBuffer:indices indexBufferOffset:d.first*4];
                }
            }
            [enc endEncoding];
        }
        [slot.buffer commit];
    }
    void save(const char* path) {
        size_t w=output.width,h=output.height;
        std::vector<uint8_t> pixels(w*h*4),line(w*3);
        [output getBytes:pixels.data() bytesPerRow:w*4 fromRegion:MTLRegionMake2D(0,0,w,h) mipmapLevel:0];
        auto file=fopen(path,"wb");
        require(file,"picture");
        fprintf(file,"P6\n%zu %zu\n255\n",w,h);
        for(size_t y=h;y>0;--y) {
            for(size_t x=0;x<w;++x) memcpy(&line[x*3],&pixels[((y-1)*w+x)*4],3);
            require(fwrite(line.data(),1,line.size(),file)==line.size(),"writing");
        }
        require(fclose(file)==0,"saving");
    }
};
} // namespace

namespace {
struct File {
    FILE* f; bool in;
    void raw(void* p,size_t n) { if (n && (in?fread(p,1,n,f):fwrite(p,1,n,f))!=n) { fprintf(stderr,"scene file\n"); exit(2); } }
    template<class T> void one(T& v) { raw(&v,sizeof v); }
    template<class T> void list(std::vector<T>& v) { size_t n=v.size(); one(n); if(in) v.resize(n); raw(v.data(),n*sizeof(T)); }
};
}
void keep(Scene& s,const char* path,bool load) {
    File f{fopen(path,load?"rb":"wb"),load}; if(!f.f) { fprintf(stderr,"scene file %s\n",path); exit(2); }
    f.one(s.width);f.one(s.height);f.one(s.output);f.list(s.draws);f.list(s.states);f.list(s.poses);f.list(s.vertices);f.list(s.tiles);f.list(s.indices);
    size_t n=s.textures.size(); f.one(n);
    auto it=s.textures.begin();
    for(size_t i=0;i<n;++i) {
        unsigned name=load?0:it->first; f.one(name); auto& levels=load?s.textures[name]:it->second; size_t k=levels.size(); f.one(k); if(load) levels.resize(k);
        for(auto& l:levels) { f.one(l.width); f.one(l.height); f.list(l.pixels); }
        if(!load) ++it;
    }
    fclose(f.f);
}

void render(const Scene& s,const char* shader,const char* path,unsigned iterations) {
    if (const char* file=getenv("ATW_SCENE_SAVE")) { keep(const_cast<Scene&>(s),file,false); return; }
    Renderer r(s,shader);
    fprintf(stderr,"%zu draws, %zu tiles, %zu corners, %zu states, %zu textures, %zu passes\n",
        s.draws.size(),s.tiles.size(),s.vertices.size(),s.states.size(),s.textures.size(),r.passes.size());
    auto collect=[](Renderer::Slot& slot) {
        [slot.buffer waitUntilCompleted];
        require(slot.buffer.status==MTLCommandBufferStatusCompleted,"GPU work",slot.buffer.error);
        return uint64_t((slot.buffer.GPUEndTime-slot.buffer.GPUStartTime)*1e9);
    };
    r.submit(r.ring[0]);
    collect(r.ring[0]);
    r.save(path);
    if (iterations==1) return;
    for (int i=0;i<20;++i) @autoreleasepool {
        r.submit(r.ring[0]);
        collect(r.ring[0]);
    }
    std::vector<uint64_t> cpu(iterations),gpu(iterations);
    auto ns=[](){ return clock_gettime_nsec_np(CLOCK_UPTIME_RAW); };
    auto start=ns();
    for(unsigned i=0;i<iterations+2;++i) @autoreleasepool {
        auto& slot=r.ring[i%2];
        if (i>=2) gpu[i-2]=collect(slot);
        if (i>=iterations) continue;
        auto before=ns();
        r.submit(slot);
        cpu[i]=ns()-before;
    }
    auto end=ns();
    printf("stream %llu\n",(end-start)/iterations);
    for (unsigned i=0;i<iterations;++i) printf("issue %llu\ngpu %llu\n",cpu[i],gpu[i]);
}
} // namespace metal
