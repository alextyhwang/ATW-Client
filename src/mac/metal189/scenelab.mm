// scenelab SCENE SHADER ROUNDS VARIANT... : one prepared frame, drawn in different ways in turns. A variant is a list with +.
#include "scene.mm"
#include <set>
#include <fstream>
#include <sstream>
#include <string>
#include <algorithm>
using namespace metal;
static double med(std::vector<double> v) { if(v.empty()) return 0; std::sort(v.begin(),v.end()); return v[v.size()/2]; }

struct Lab : Renderer {
    std::set<std::string> on; std::string name;
    id<MTLCounterSampleBuffer> stamps; std::vector<double> total; std::vector<std::array<std::vector<double>,2>> parts;
    std::vector<int> kinds; bool pass1=false;
    bool has(const char* s) const { return on.count(s); }
    Lab(const Scene& s,const char* shader,std::string n):Renderer(s,shader),name(n) {
        size_t at=0; while(at<=n.size()) { auto e=n.find('+',at); if(e==std::string::npos) e=n.size(); on.insert(n.substr(at,e-at)); at=e+1; }
        MTLCounterSampleBufferDescriptor* d=[MTLCounterSampleBufferDescriptor new];
        for(id<MTLCounterSet> set in dev.counterSets) if([set.name isEqualToString:MTLCommonCounterSetTimestamp]) d.counterSet=set;
        d.storageMode=MTLStorageModeShared; d.sampleCount=passes.size()*4; NSError* e=nil;
        stamps=[dev newCounterSampleBufferWithDescriptor:d error:&e]; require(stamps,"counters",e);
        parts.resize(passes.size());
        if(has("private")) privately();
        if(has("nostore")) unused();
        if(has("solid")||has("split")) solids();
        if(has("lean")) lean();
        if(has("late")) skyLate();
        if(has("one")) onePass();
        for(size_t i=0;i<passes.size();++i) {
            auto a=passes[i].desc.sampleBufferAttachments[0]; a.sampleBuffer=stamps;
            a.startOfVertexSampleIndex=i*4;a.endOfVertexSampleIndex=i*4+1;a.startOfFragmentSampleIndex=i*4+2;a.endOfFragmentSampleIndex=i*4+3;
        }
        if(has("noground")) drop([](const Work& w){return w.draw.pipeline.mode==Mode::Terrain;});
        if(has("nocutout")) drop([&](const Work& w){return w.draw.pipeline.mode==Mode::Terrain && cutoff(w.draw)>=0;});
        if(has("onlyground")) drop([](const Work& w){return w.draw.pipeline.mode!=Mode::Terrain;});
        if(has("nofixed")) drop([](const Work& w){return w.draw.pipeline.mode==Mode::Fixed;});
        for(auto& v:on) if(v.rfind("no:",0)==0) { std::ifstream f(getenv("ATW_SCENE_CASES")?:"cases.txt"); std::string line; while(std::getline(f,line)) { std::istringstream w(line); std::string label; w>>label; if(label!=v.substr(3)) continue;
            std::vector<unsigned> r; unsigned x; while(w>>x) r.push_back(x); size_t before=0,after=0; for(auto& p:passes) before+=p.commands.size();
            drop([&](const Work& k){ for(size_t i=0;i+1<r.size();i+=2) if(k.draw.call>=r[i]&&k.draw.call<=r[i+1]) return true; return false; }); for(auto& p:passes) after+=p.commands.size(); fprintf(stderr,"%s: %zu draws fewer\n",v.c_str(),before-after); } }
        if(has("cull")) for(auto& p:passes) for(auto& w:p.commands) if(w.draw.pipeline.mode==Mode::Terrain) w.draw.cull=true;
    }
    float cutoff(const Draw& d) const { return scene.states[scene.tiles[scene.indices[d.first]].state].params.x; }
    template<class F> void drop(F f) { for(auto& p:passes) p.commands.erase(std::remove_if(p.commands.begin(),p.commands.end(),f),p.commands.end()); }
    void swap(id<MTLTexture> from,id<MTLTexture> to) {
        for(auto& p:passes) { if(p.desc.colorAttachments[0].texture==from) p.desc.colorAttachments[0].texture=to; for(auto& w:p.commands) for(auto& t:w.tex) if(t==from) t=to; }
        for(auto& [k,t]:textures) if(t==from) t=to;
        if(output==from) output=to;
    }
    // Textures only the chip touches: it may pack them without loss.
    void privately() {
        auto cb=[queue commandBuffer]; auto b=[cb blitCommandEncoder]; std::vector<std::pair<id<MTLTexture>,id<MTLTexture>>> all;
        for(auto& [k,t]:textures) { auto d=[MTLTextureDescriptor texture2DDescriptorWithPixelFormat:t.pixelFormat width:t.width height:t.height mipmapped:NO];
            d.mipmapLevelCount=t.mipmapLevelCount; d.storageMode=MTLStorageModePrivate; d.usage=t.usage&(MTLTextureUsageShaderRead|MTLTextureUsageRenderTarget);
            auto n=[dev newTextureWithDescriptor:d]; [b copyFromTexture:t toTexture:n]; all.push_back({t,n}); }
        [b endEncoding];[cb commit];[cb waitUntilCompleted];
        for(auto& [a,c]:all) swap(a,c);
    }
    // Depth lives in the tiles alone: every pass clears it and nobody reads it.
    void unused() {
        auto d=[MTLTextureDescriptor texture2DDescriptorWithPixelFormat:MTLPixelFormatDepth32Float_Stencil8 width:scene.width height:scene.height mipmapped:NO];
        d.storageMode=MTLStorageModeMemoryless; d.usage=MTLTextureUsageRenderTarget; z=[dev newTextureWithDescriptor:d];
        for(auto& p:passes) p.desc.depthAttachment.texture=p.desc.stencilAttachment.texture=z;
    }
    id<MTLRenderPipelineState> solidState(MTLPixelFormat f) {
        auto d=[MTLRenderPipelineDescriptor new]; d.vertexFunction=[library newFunctionWithName:@"world"]; d.fragmentFunction=[library newFunctionWithName:@"groundSolid"];
        d.colorAttachments[0].pixelFormat=f; d.depthAttachmentPixelFormat=d.stencilAttachmentPixelFormat=MTLPixelFormatDepth32Float_Stencil8;
        NSError* e=nil; auto r=[dev newRenderPipelineStateWithDescriptor:d error:&e]; require(r,"solid",e); recipes[(__bridge const void*)r]=d; return r;
    }
    // Layers without an alpha test get a shader that cannot discard; with split also those quads of the others whose piece of the texture has no gap.
    void solids() {
        auto solid=solidState(MTLPixelFormatRGBA8Unorm); std::vector<uint32_t> more=scene.indices; size_t full=0,holes=0,bare=0;
        for(auto& p:passes) { std::vector<Work> next; for(auto& w:p.commands) {
            if(w.draw.pipeline.mode!=Mode::Terrain || w.draw.pipeline.src || w.draw.pipeline.dst) { next.push_back(w); continue; }
                        auto& atlas=scene.textures.at(w.draw.tex[0])[0]; std::vector<uint32_t> a,b; std::map<uint64_t,bool> known;
            for(unsigned i=0;i<w.draw.count;i+=6) { const uint32_t* q=&scene.indices[w.draw.first+i]; float u0=9,u1=-9,v0=9,v1=-9;
                for(int k=0;k<6;++k) { auto& t=scene.tiles[q[k]]; u0=std::min(u0,t.u);u1=std::max(u1,t.u);v0=std::min(v0,t.v);v1=std::max(v1,t.v); }
                if(scene.states[scene.tiles[q[0]].state].params.x<0) { a.insert(a.end(),q,q+6); ++bare; continue; } if(!has("split")) { b.insert(b.end(),q,q+6); continue; }
                int x0=floor(u0*atlas.width+.05),x1=ceil(u1*atlas.width-.05),y0=floor(v0*atlas.height+.05),y1=ceil(v1*atlas.height-.05);
                uint64_t key=uint64_t(x0&65535)|uint64_t(x1&65535)<<16|uint64_t(y0&65535)<<32|uint64_t(y1&65535)<<48; auto f=known.find(key); bool ok;
                if(f!=known.end()) ok=f->second; else { ok=x0>=0&&y0>=0&&x1<=int(atlas.width)&&y1<=int(atlas.height); for(int y=y0;ok&&y<y1;++y) for(int x=x0;x<x1;++x) if(atlas.pixels[(y*atlas.width+x)*4+3]!=255) { ok=false; break; } known[key]=ok; }
                auto& to=ok?a:b; to.insert(to.end(),q,q+6); }
            full+=a.size()/6;holes+=b.size()/6;
            Work one=w,two=w; one.pipeline=solid; one.draw.first=more.size();one.draw.count=a.size();more.insert(more.end(),a.begin(),a.end());
            two.draw.first=more.size();two.draw.count=b.size();more.insert(more.end(),b.begin(),b.end());
            if(a.size()) next.push_back(one); if(b.size()) next.push_back(two);
        } p.commands=next; }
        indices=allocate(more.size()*4,more.data());
        fprintf(stderr,"%s: %zu quads solid (%zu of a layer without a test), %zu tested\n",name.c_str(),full,bare,holes);
    }
    // The one shader for everything, cut to what each draw needs. Without a test it cannot discard.
    void lean() {
        std::map<std::pair<Pipeline,unsigned>,id<MTLRenderPipelineState>> made;
        for(auto& p:passes) for(auto& w:p.commands) { if(w.draw.pipeline.mode!=Mode::Fixed || !w.draw.count) continue;
            const State& st=scene.states[scene.vertices[scene.indices[w.draw.first]].state]; unsigned flags=(st.flags&(Texture|Lightmap|Fog))|(st.params.x>=0?64:0);
            auto& r=made[{w.draw.pipeline,flags}];
            if(!r) { auto c=[MTLFunctionConstantValues new]; bool v[4]={bool(flags&Texture),bool(flags&Lightmap),bool(flags&Fog),bool(flags&64)}; for(int i=0;i<4;++i) [c setConstantValue:&v[i] type:MTLDataTypeBool atIndex:i];
                NSError* e=nil; auto d=[MTLRenderPipelineDescriptor new]; d.vertexFunction=[library newFunctionWithName:@"fixed"]; d.fragmentFunction=[library newFunctionWithName:@"surfaceLean" constantValues:c error:&e]; require(d.fragmentFunction,"lean",e);
                auto t=d.colorAttachments[0]; auto& k=w.draw.pipeline; t.pixelFormat=MTLPixelFormatRGBA8Unorm; t.writeMask=MTLColorWriteMask(k.mask);
                if(k.src||k.dst||k.sa||k.da) { t.blendingEnabled=YES; t.sourceRGBBlendFactor=blend(k.src,false);t.destinationRGBBlendFactor=blend(k.dst,false);t.sourceAlphaBlendFactor=blend(k.sa,true);t.destinationAlphaBlendFactor=blend(k.da,true); }
                d.depthAttachmentPixelFormat=d.stencilAttachmentPixelFormat=MTLPixelFormatDepth32Float_Stencil8; r=[dev newRenderPipelineStateWithDescriptor:d error:&e]; require(r,"lean",e); recipes[(__bridge const void*)r]=d; }
            w.pipeline=r; }
        fprintf(stderr,"lean: %zu pipelines\n",made.size());
    }
    std::map<std::pair<const void*,int>,id<MTLRenderPipelineState>> again;
    id<MTLRenderPipelineState> remake(id<MTLRenderPipelineState> old,int how) { auto& r=again[{(__bridge const void*)old,how}]; if(r) return r;
        MTLRenderPipelineDescriptor* d=[recipes.at((__bridge const void*)old) copy]; NSError* e=nil;
        if(how&1) { d.colorAttachments[1].pixelFormat=MTLPixelFormatRGBA8Unorm; d.colorAttachments[1].writeMask=(how&4)?MTLColorWriteMaskAll:MTLColorWriteMaskNone; }
        if(how&2) d.vertexFunction=[library newFunctionWithName:@"fixedFar"];
        if(how&4) { d.vertexFunction=[library newFunctionWithName:@"full"]; d.fragmentFunction=[library newFunctionWithName:@"trailTile"]; }
        r=[dev newRenderPipelineStateWithDescriptor:d error:&e]; require(r,"again",e); recipes[(__bridge const void*)r]=d; return r; }
    // The sky (its calls in this recording) behind the solid ground and the leaves.
    void skyLate() { unsigned from=0,to=0; if(const char* r=getenv("ATW_SCENE_SKY")) sscanf(r,"%u %u",&from,&to); require(to,"ATW_SCENE_SKY: first and last call of the sky"); auto& c=passes[1].commands; std::vector<Work> sky,rest; for(auto& w:c) if(w.draw.call>=from&&w.draw.call<=to&&w.draw.pipeline.mode==Mode::Fixed) { w.pipeline=remake(w.pipeline,2); w.depth=depth({0x203,false,0,0}); sky.push_back(w); } else rest.push_back(w);
        size_t at=0; for(size_t i=0;i<rest.size();++i) if(rest[i].draw.pipeline.mode==Mode::Terrain && !rest[i].draw.pipeline.src) at=i+1; rest.insert(rest.begin()+at,sky.begin(),sky.end()); fprintf(stderr,"sky: %zu draws after %zu\n",sky.size(),at); c=rest; }
    // From the sky to the HUD in one pass, into the last picture itself.
    void onePass() { Pass big{[passes[1].desc copy],passes[1].commands},layer=passes[5]; Work trail=passes[2].commands[0]; Work clear{}; for(auto& w:passes[4].commands) if(w.draw.pipeline.mode==Mode::Clear) { clear=w; break; }
        auto d=[MTLTextureDescriptor texture2DDescriptorWithPixelFormat:MTLPixelFormatRGBA8Unorm width:scene.width height:scene.height mipmapped:NO]; d.storageMode=MTLStorageModePrivate; d.usage=MTLTextureUsageRenderTarget|MTLTextureUsageShaderRead; auto history=[dev newTextureWithDescriptor:d];
        big.commands.push_back(trail); size_t cut=big.commands.size()-1;
        for(size_t i=1;i<passes[4].commands.size();++i) big.commands.push_back(passes[4].commands[i]);
        big.commands.push_back(clear); for(auto& w:passes[6].commands) big.commands.push_back(w);
        for(size_t i=0;i<big.commands.size();++i) big.commands[i].pipeline=remake(big.commands[i].pipeline,i==cut?5:1);
        big.desc.colorAttachments[0].texture=output; big.desc.colorAttachments[0].loadAction=MTLLoadActionClear; auto h=big.desc.colorAttachments[1]; h.texture=history; h.loadAction=MTLLoadActionDontCare; h.storeAction=MTLStoreActionStore;
        passes={layer,big}; parts.resize(2); }
    // How large and how blended the draws of a pass are.
    void tell() { for(auto& p:passes) { std::map<std::string,std::array<size_t,2>> k; for(auto& w:p.commands) if(w.draw.pipeline.mode==Mode::Fixed) { auto& st=scene.states[scene.vertices[scene.indices[w.draw.first]].state]; char b[99]; snprintf(b,99,"blend %x/%x flags %u test %d write %d depth %x stencil %x/%x",w.draw.pipeline.src,w.draw.pipeline.dst,st.flags,st.params.x>=0,w.draw.z.write,w.draw.z.depth,w.draw.z.stencil,w.draw.z.op); auto& a=k[b]; ++a[0]; a[1]+=w.draw.count/3; } for(auto& [n,a]:k) printf("   %s: %zu draws, %zu triangles\n",n.c_str(),a[0],a[1]); puts("   --"); } }
    void once(bool count) { @autoreleasepool {
        submit(ring[0]); [ring[0].buffer waitUntilCompleted]; require(ring[0].buffer.status==MTLCommandBufferStatusCompleted,"work",ring[0].buffer.error);
        if(!count) return;
        total.push_back((ring[0].buffer.GPUEndTime-ring[0].buffer.GPUStartTime)*1e3);
        NSData* data=[stamps resolveCounterRange:NSMakeRange(0,passes.size()*4)]; auto t=(const MTLCounterResultTimestamp*)data.bytes;
        for(size_t i=0;i<passes.size();++i) { parts[i][0].push_back((t[i*4+1].timestamp-t[i*4].timestamp)/1e6); parts[i][1].push_back((t[i*4+3].timestamp-t[i*4+2].timestamp)/1e6); }
    } }
    void picture(const char* path) {
        if(output.storageMode==MTLStorageModePrivate) { auto d=[MTLTextureDescriptor texture2DDescriptorWithPixelFormat:output.pixelFormat width:output.width height:output.height mipmapped:NO]; d.storageMode=MTLStorageModeShared; auto n=[dev newTextureWithDescriptor:d];
            auto cb=[queue commandBuffer];auto b=[cb blitCommandEncoder];[b copyFromTexture:output toTexture:n];[b endEncoding];[cb commit];[cb waitUntilCompleted]; output=n; save(path); } else save(path);
    }
};
int main(int n,char** a) { @autoreleasepool {
    Scene s; keep(s,a[1],true); int rounds=atoi(a[3]); std::vector<std::unique_ptr<Lab>> all; for(int i=4;i<n;++i) all.push_back(std::make_unique<Lab>(s,a[2],a[i]));
    for(size_t i=0;i<all[0]->passes.size();++i) { auto& p=all[0]->passes[i]; size_t tris[3]{},k[8]{}; for(auto& w:p.commands) { ++k[int(w.draw.pipeline.mode)]; if(w.draw.pipeline.mode==Mode::Terrain) tris[all[0]->cutoff(w.draw)>=0?1:0]+=w.draw.count/3; else tris[2]+=w.draw.count/3; }
        printf("pass %zu %lux%lu load=%lu draws=%zu (fixed %zu, ground %zu, mask %zu, trail %zu, copy %zu, map %zu) triangles solid %zu, tested %zu, other %zu\n",i,p.desc.colorAttachments[0].texture.width,p.desc.colorAttachments[0].texture.height,(unsigned long)p.desc.colorAttachments[0].loadAction,p.commands.size(),k[0],k[1],k[2],k[4],k[5],k[6],tris[0],tris[1],tris[2]); }
    if(getenv("TELL")) all[0]->tell();
    if(getenv("LIST")) for(size_t i=2;i<all[0]->passes.size();++i) { auto& p=all[0]->passes[i]; unsigned target=0; for(auto& [k,t]:all[0]->textures) if(t==p.desc.colorAttachments[0].texture) target=k; printf("pass %zu into %u\n",i,target); size_t n=0;
        for(auto& w:p.commands) if(++n<9||n+3>p.commands.size()) { auto& st=s.states[s.vertices[s.indices[w.draw.first]].state]; printf("   call %u mode %d tex %u %u blend %x/%x/%x/%x mask %u z %x/%d st %x count %u map0 %.2f %.2f %.2f %.2f\n",w.draw.call,int(w.draw.pipeline.mode),w.draw.tex[0],w.draw.tex[1],w.draw.pipeline.src,w.draw.pipeline.dst,w.draw.pipeline.sa,w.draw.pipeline.da,w.draw.pipeline.mask,w.draw.z.depth,w.draw.z.write,w.draw.z.stencil,w.draw.count,st.map[0].x,st.map[0].y,st.map[0].z,st.map[0].w); } }
    for(auto& l:all) { l->once(false); l->picture((l->name+".ppm").c_str()); }
    // Blocks of 10 frames, forwards then backwards, so that warmth and clock speed do not decide.
    for(int r=0;r<rounds;++r) for(size_t k=0;k<all.size();++k) { auto& l=all[r%2?all.size()-1-k:k]; for(int i=0;i<12;++i) l->once(i>1); }
    for(auto& l:all) { printf("%-34s chip %.3f ms |",l->name.c_str(),med(l->total)); for(auto& p:l->parts) printf(" %.2f/%.2f",med(p[0]),med(p[1])); puts(""); }
} }
