#include "frame.h"
#include "window.h"
#include <set>
#include <algorithm>
#include <time.h>
#include <mutex>
#include <dlfcn.h>

namespace atw {
Frame frame;

void fail(const char* what,NSError* e) {
    fprintf(stderr,"[ATW Metal] %s %s\n",what,e.localizedDescription.UTF8String ?: ""); doubt(what);
    exit(3);
}
static std::mutex door;
void tell(const std::string& once) {
    static std::set<std::string> told; std::lock_guard<std::mutex> l(door);
    if (told.insert(once).second) fprintf(stderr,"[ATW Metal] %s\n",once.c_str());
}

std::string home() { static std::string at=[] { if (const char* f=getenv("ATW_GL_FOLDER")) return std::string(f); Dl_info i; dladdr((void*)&home,&i); std::string p=i.dli_fname; return p.substr(0,p.rfind('/')); }(); return at; }
void doubt(const std::string& why) {
    static std::mutex own; { std::lock_guard<std::mutex> l(own); static bool once=false; if (!once && getenv("ATW_GL_TRIAL")==nullptr) { once=true; if (auto* f=fopen((home()+"/apple").c_str(),"w")) { fputs(why.c_str(),f); fclose(f); } } }
    tell("not known: "+why+". The next start takes Apple's OpenGL.");
}

void Frame::start() {
    dev=MTLCreateSystemDefaultDevice(); queue=[dev newCommandQueue];
    if (!dev || !queue) fail("no Metal device");
    uint16_t all[3*254]; for (int i=0;i<254;++i) { all[i*3]=0; all[i*3+1]=i+1; all[i*3+2]=i+2; }
    fans=[dev newBufferWithBytes:all length:sizeof all options:MTLResourceStorageModeShared];
}

id<MTLBuffer> Frame::quadIndices(uint32_t n) {
    if (n<=quadRoom) return quads;
    if (quads) keep.push_back(quads);
    quadRoom=std::max(n*2,65536u);
    quads=[dev newBufferWithLength:size_t(quadRoom)*24 options:MTLResourceStorageModeShared];
    auto* p=(uint32_t*)quads.contents;
    for (uint32_t i=0;i<quadRoom;++i) { uint32_t v=i*4; uint32_t six[]={v,v+1,v+2,v,v+2,v+3}; memcpy(p+i*6,six,24); }
    return quads;
}

Piece Frame::room(size_t bytes,size_t align) {
    auto& s=slots[slot];
    s.at=(s.at+align-1)&~(align-1);
    while (s.page>=s.pages.size() || s.at+bytes>s.pages[s.page].length) {
        if (s.page<s.pages.size()) { ++s.page; s.at=0; if (s.page<s.pages.size() && bytes<=s.pages[s.page].length) break; }
        if (s.page>=s.pages.size()) { auto b=[dev newBufferWithLength:std::max(bytes,size_t(16)<<20) options:MTLResourceStorageModeShared]; if (!b) fail("no memory"); s.pages.push_back(b); s.at=0; }
    }
    Piece p{s.pages[s.page],s.at,(char*)s.pages[s.page].contents+s.at};
    s.at+=bytes;
    return p;
}

Pass& Frame::pass(const Target& to) {
    if (!open || !(passes.back().to==to)) {
        if (open) passes.back().until=draws.size();
        Pass p{}; p.to=to; p.from=draws.size();
        steps.push_back({false,(uint32_t)passes.size()});
        passes.push_back(p);
        open=true;
    }
    return passes.back();
}

void Frame::move(const Move& m,bool first) {
    if (first) { early.push_back(m); return; }
    if (open) { passes.back().until=draws.size(); open=false; }
    steps.push_back({true,(uint32_t)moves.size()});
    moves.push_back(m);
}

void Frame::encode(id<MTLBlitCommandEncoder> e,const Move& m) {
    if (m.fromBuffer && m.toBuffer) [e copyFromBuffer:m.fromBuffer sourceOffset:m.from toBuffer:m.toBuffer destinationOffset:m.to size:m.bytes];
    else if (m.fromBuffer) [e copyFromBuffer:m.fromBuffer sourceOffset:m.from sourceBytesPerRow:m.row sourceBytesPerImage:m.row*m.h sourceSize:MTLSizeMake(m.w,m.h,1)
        toTexture:m.toTexture destinationSlice:0 destinationLevel:m.level destinationOrigin:MTLOriginMake(m.x,m.y,0)];
    else if (m.toBuffer) [e copyFromTexture:m.fromTexture sourceSlice:0 sourceLevel:m.level sourceOrigin:MTLOriginMake(m.fx,m.fy,0) sourceSize:MTLSizeMake(m.w,m.h,1)
        toBuffer:m.toBuffer destinationOffset:m.to destinationBytesPerRow:m.row destinationBytesPerImage:m.row*m.h options:m.depth?MTLBlitOptionDepthFromDepthStencil:MTLBlitOptionNone];
    else [e copyFromTexture:m.fromTexture sourceSlice:0 sourceLevel:0 sourceOrigin:MTLOriginMake(m.fx,m.fy,0) sourceSize:MTLSizeMake(m.w,m.h,1)
        toTexture:m.toTexture destinationSlice:0 destinationLevel:m.level destinationOrigin:MTLOriginMake(m.x,m.y,0)];
}

void Frame::encode(id<MTLRenderCommandEncoder> e,const Pass& p) {
    [e setFrontFacingWinding:MTLWindingClockwise];
    const Draw* last=nullptr;
    __unsafe_unretained id<MTLTexture> tex[8]={}; __unsafe_unretained id<MTLSamplerState> samplers[8]={}; __unsafe_unretained id<MTLBuffer> bound[4]={}; uint32_t offsets[4]={};
    for (uint32_t i=p.from;i<p.until;++i) {
        const Draw& d=draws[i];
        int x0=std::max(0,d.scissor[0]),y0=std::max(0,d.scissor[1]),x1=std::min(p.to.w,d.scissor[0]+d.scissor[2]),y1=std::min(p.to.h,d.scissor[1]+d.scissor[3]);
        if (x1<=x0 || y1<=y0) continue;
        if (!last || last->pipeline!=d.pipeline) [e setRenderPipelineState:d.pipeline];
        if (!last || last->depth!=d.depth) [e setDepthStencilState:d.depth];
        if (!last || last->reference!=d.reference) [e setStencilReferenceValue:d.reference];
        if (!last || last->cull!=d.cull) [e setCullMode:d.cull==0?MTLCullModeNone:d.cull==1?MTLCullModeBack:MTLCullModeFront];
        if (!last || last->bias!=d.bias || last->slope!=d.slope) [e setDepthBias:d.bias slopeScale:d.slope clamp:0];
        if (!last || memcmp(last->view,d.view,sizeof d.view)) [e setViewport:{double(d.view[0]),double(d.view[1]),double(d.view[2]),double(d.view[3]),0,1}];
        if (!last || memcmp(last->scissor,d.scissor,sizeof d.scissor)) [e setScissorRect:{NSUInteger(x0),NSUInteger(y0),NSUInteger(x1-x0),NSUInteger(y1-y0)}];
        for (int k=0;k<d.buffers;++k) if (bound[k]!=d.vertex[k]) { [e setVertexBuffer:d.vertex[k] offset:d.offset[k] atIndex:k]; bound[k]=d.vertex[k]; offsets[k]=d.offset[k]; }
            else if (offsets[k]!=d.offset[k]) { [e setVertexBufferOffset:d.offset[k] atIndex:k]; offsets[k]=d.offset[k]; }
        if (d.builtin && (!last || last->builtin!=d.builtin || last->builtinAt!=d.builtinAt)) { [e setVertexBuffer:d.builtin offset:d.builtinAt atIndex:29]; [e setFragmentBuffer:d.builtin offset:d.builtinAt atIndex:29]; }
        if (d.uniforms && (!last || last->uniforms!=d.uniforms || last->uniformsAt!=d.uniformsAt)) { [e setVertexBuffer:d.uniforms offset:d.uniformsAt atIndex:30]; [e setFragmentBuffer:d.uniforms offset:d.uniformsAt atIndex:30]; }
        for (int k=0;k<d.textures;++k) {
            if (tex[k]!=d.tex[k]) { [e setFragmentTexture:d.tex[k] atIndex:k]; [e setVertexTexture:d.tex[k] atIndex:k]; tex[k]=d.tex[k]; }
            if (samplers[k]!=d.sampler[k]) { [e setFragmentSamplerState:d.sampler[k] atIndex:k]; [e setVertexSamplerState:d.sampler[k] atIndex:k]; samplers[k]=d.sampler[k]; }
        }
        last=&d;
        for (uint32_t r=0;r<std::max(1u,d.rangeCount);++r) {
            uint32_t first=d.rangeCount?ranges[d.ranges+r][0]:d.first,count=d.rangeCount?ranges[d.ranges+r][1]:d.count;
            if (!count) continue;
            if (d.kind==4) { if (count<4) continue; [e drawIndexedPrimitives:MTLPrimitiveTypeTriangle indexCount:count/4*6 indexType:MTLIndexTypeUInt32 indexBuffer:quads indexBufferOffset:0 instanceCount:d.instances baseVertex:first baseInstance:0]; }
            else if (d.kind==5) { if (count<3) continue; [e drawIndexedPrimitives:MTLPrimitiveTypeTriangle indexCount:(count-2)*3 indexType:MTLIndexTypeUInt16 indexBuffer:fans indexBufferOffset:0 instanceCount:d.instances baseVertex:first baseInstance:0]; }
            else if (d.kind>=6) [e drawIndexedPrimitives:d.kind==6?MTLPrimitiveTypeTriangle:MTLPrimitiveTypeTriangleStrip indexCount:count indexType:MTLIndexTypeUInt32 indexBuffer:d.index indexBufferOffset:d.indexAt instanceCount:d.instances baseVertex:0 baseInstance:0];
            else [e drawPrimitives:d.kind==0?MTLPrimitiveTypeTriangle:d.kind==1?MTLPrimitiveTypeTriangleStrip:d.kind==2?MTLPrimitiveTypeLine:MTLPrimitiveTypeLineStrip vertexStart:first vertexCount:count instanceCount:d.instances];
        }
    }
}

/** A pass that only clears gives that to the next one with the same pictures, when nobody looks at them before. */
void Frame::lighten() {
    for (size_t i=0;i<steps.size();++i) {
        if (steps[i].move) continue; Pass& p=passes[steps[i].at]; if (p.from!=p.until || (!p.clearColor&&!p.clearDepth)) continue;
        for (size_t k=i+1;k<steps.size();++k) {
            if (steps[k].move) { auto& m=moves[steps[k].at]; if (m.fromTexture==p.to.color[0]||m.fromTexture==p.to.depth||m.toTexture==p.to.color[0]) break; continue; }
            Pass& q=passes[steps[k].at]; bool looks=false;
            if (q.to==p.to) { if (!q.clearColor&&p.clearColor) { q.clearColor=true; memcpy(q.color,p.color,16); } if (!q.clearDepth&&p.clearDepth) { q.clearDepth=true; q.z=p.z; q.stencil=p.stencil; } p.clearColor=p.clearDepth=false; p.to.color[0]=p.to.color[1]=p.to.depth=nil; break; }
            auto shares=[&](id<MTLTexture> x) { return x && (q.to.color[0]==x||q.to.color[1]==x||q.to.depth==x); }; if (shares(p.to.color[0])||shares(p.to.color[1])||shares(p.to.depth)) break;
            for (uint32_t d=q.from;d<q.until&&!looks;++d) for (int t=0;t<draws[d].textures;++t) looks|=draws[d].tex[t]==p.to.color[0]||(p.to.color[1]&&draws[d].tex[t]==p.to.color[1]);
            if (looks) break;
        }
    }
}

/**
 * World, motion blur and HUD in one pass. The blur reads the world's picture M only at its own pixel and writes two pictures, N for the next frame and X, on which the HUD is drawn.
 * So M need never leave the tiles: the blur reads it there, writes X into the tile and N beside it, and the HUD goes on in the same tile.
 */
void Frame::join() {
    if (!joins || !other || !wipe) return;
    for (size_t i=0;i<steps.size();++i) {
        if (steps[i].move) continue; Pass a=passes[steps[i].at]; if (!a.to.color[0] || a.to.color[1] || a.from==a.until) continue;
        size_t at[2]; int n=0; for (size_t k=i+1;k<steps.size() && n<2;++k) { if (steps[k].move) break; auto& p=passes[steps[k].at]; if (p.to.color[0]) at[n++]=k; } if (n<2) continue;
        Pass b=passes[steps[at[0]].at],d=passes[steps[at[1]].at]; __unsafe_unretained id<MTLTexture> m=a.to.color[0];
        if (!b.to.color[1] || b.until-b.from!=1 || d.to.color[1] || d.clearColor || a.to.depth!=d.to.depth || a.to.w!=b.to.w || a.to.h!=b.to.h || d.to.w!=a.to.w || d.to.h!=a.to.h) continue;
        std::vector<size_t> world,none; if (!only(m,0,i+1,world) || world.empty() || !only(b.to.color[0],0,i+1,none) || !only(b.to.color[1],0,i+1,none) || !none.empty()) continue;
        const Draw& mix=draws[b.from]; if (mix.own<0 || mix.tex[mix.own]!=m || (d.to.color[0]!=b.to.color[0]&&d.to.color[0]!=b.to.color[1])) continue;
        bool looks=false; for (size_t k=at[1];k<steps.size()&&!looks;++k) { if (steps[k].move) { auto& v=moves[steps[k].at]; looks=v.fromTexture==m; continue; } auto& p=passes[steps[k].at]; for (uint32_t q=p.from;q<p.until&&!looks;++q) for (int t=0;t<draws[q].textures;++t) looks|=draws[q].tex[t]==m; } if (looks) continue;
        // All pipelines have to be there. Asking for them starts building.
        bool all=true; auto turn=[&](uint32_t from,uint32_t until,bool tile) { for (uint32_t q=from;q<until;++q) if (!other(draws[q].recipe,tile)) all=false; }; turn(a.from,a.until,false); turn(b.from,b.until,true); turn(d.from,d.until,false); if (!all) continue;
        uint32_t start=draws.size(); auto add=[&](uint32_t from,uint32_t until,bool tile) { for (uint32_t q=from;q<until;++q) { Draw x=draws[q]; x.pipeline=other(x.recipe,tile); if (tile) x.tex[x.own]=x.tex[x.own==0?1:0]; draws.push_back(x); } };
        add(a.from,a.until,false); add(b.from,b.until,true); if (d.clearDepth && a.to.depth) { Draw w=wipe(d.z,d.stencil,a.to.w,a.to.h); if (!w.pipeline) { draws.resize(start); continue; } draws.push_back(w); } add(d.from,d.until,false);
        for (size_t k:world) passes[steps[k].at].to.color[0]=d.to.color[0];
        Pass& to=passes[steps[i].at]; to.to.color[1]=d.to.color[0]==b.to.color[0]?b.to.color[1]:b.to.color[0]; to.from=start; to.until=draws.size();
        for (int k=0;k<2;++k) { auto& p=passes[steps[at[k]].at]; p.to.color[0]=p.to.color[1]=p.to.depth=nil; p.from=p.until; } left.push_back((__bridge const void*)m); return;
    }
}

/**
 * The end of each frame copies the game's picture M into the window. When the pass before that drew into M, began by clearing it, and nothing reads M later, that pass can
 * draw into the window's picture itself. M is then old, which matters only to somebody who reads it before the next frame clears it: `moved` remembers where it is.
 */
/** The passes into a picture among these steps, when nothing else has to do with it there and the first of them clears it. */
bool Frame::only(__unsafe_unretained id<MTLTexture> m,size_t from,size_t until,std::vector<size_t>& into) {
    for (size_t i=from;i<until;++i) {
        if (steps[i].move) { auto& k=moves[steps[i].at]; if (k.fromTexture==m||k.toTexture==m) return false; continue; }
        auto& p=passes[steps[i].at]; if (p.to.color[1]==m) return false; if (p.to.color[0]==m) { if (into.empty()&&!p.clearColor) return false; into.push_back(i); }
        for (uint32_t d=p.from;d<p.until;++d) for (int k=0;k<draws[d].textures;++k) if (draws[d].tex[k]==m) return false;
    }
    for (auto& k:early) if (k.fromTexture==m||k.toTexture==m) return false;
    return true;
}
void Frame::direct() {
    static const bool pretend=getenv("ATW_GL_WINDOW")!=nullptr; // tests have no window: the last target is one
    moved=nil; if (!straight || (!window && !pretend)) return; id<MTLTexture> window=this->window;
    int last=-1; for (int i=int(steps.size())-1;i>=0;--i) if (!steps[i].move && passes[steps[i].at].to.color[0]) { last=i; break; }
    if (last<1) return; Pass& w=passes[steps[last].at]; if (!window) window=w.to.color[0]; if (w.to.color[0]!=window || w.from==w.until || !draws[w.from].copies) return;
    __unsafe_unretained id<MTLTexture> m=draws[w.from].tex[0]; for (uint32_t d=w.from+1;d<w.until;++d) if (draws[d].count!=3) return; // only clears after it
    std::vector<size_t> into; if (m.pixelFormat!=window.pixelFormat || m.width!=window.width || m.height!=window.height || !only(m,0,last,into) || into.empty()) return;
    for (int i=0;i<last;++i) if (!steps[i].move && passes[steps[i].at].to.color[0]==window) return;
    for (size_t i:into) passes[steps[i].at].to.color[0]=window;
    w.to.color[0]=w.to.depth=nil; w.from=w.until; moved=m; movedTo=window;
}

/** ATW_GL_COMPARE=1 draws in one pass or not, at random every 16 frames, and says what the chip and the whole frame took. */
static struct { bool on=getenv("ATW_GL_COMPARE")!=nullptr; int mode=1; uint64_t last=0; std::vector<float> chip[2],wall[2]; } trial;
static float middle(std::vector<float>& v) { if (v.empty()) return 0; std::sort(v.begin(),v.end()); return v[v.size()/2]; }
static void compare(uint64_t frames) {
    auto t=clock_gettime_nsec_np(CLOCK_UPTIME_RAW); if (trial.last && frames%16>=3) trial.wall[trial.mode].push_back((t-trial.last)/1e6f); trial.last=t;
    if (frames%16==15) { trial.mode=arc4random()&1; frame.joins=trial.mode; }
    if (frames%4096==0) { std::lock_guard<std::mutex> l(door); fprintf(stderr,"[ATW Metal] watch: one pass off/on: chip %.3f/%.3f ms, frame %.3f/%.3f ms, %zu and %zu frames\n",middle(trial.chip[0]),middle(trial.chip[1]),middle(trial.wall[0]),middle(trial.wall[1]),trial.chip[0].size(),trial.chip[1].size()); for (int i=0;i<2;++i) { trial.chip[i].clear(); trial.wall[i].clear(); } }
}

/** ATW_GL_TIMES=1 says every five seconds where a frame goes: the game's thread between two frames and in here, what it waits for, and the chip by pass. */
static uint64_t clock() { return clock_gettime_nsec_np(CLOCK_UPTIME_RAW); }
static struct Times {
    bool on=getenv("ATW_GL_TIMES")!=nullptr; id<MTLCounterSet> set=nil; uint64_t since=0,left=0; int frames=0; double game=0,plan=0,encode=0,commit=0,room=0,picture=0,draws=0,passes=0,moved=0; int waits=0;
    std::map<std::string,std::pair<double,double>> chip; std::map<std::string,int> had; double busy=0,over=0; std::vector<float> walls;
    void begin(id<MTLDevice> dev) { if (set || !on) return; for (id<MTLCounterSet> s in dev.counterSets) if ([s.name isEqualToString:MTLCommonCounterSetTimestamp]) set=s; }
} times;
static void tellTimes() {
    auto now=clock(); if (!times.since) times.since=now; if (now-times.since<5000000000ull || !times.frames) return; std::lock_guard<std::mutex> l(door); double n=times.frames,k=1e6*n; std::sort(times.walls.begin(),times.walls.end());
    fprintf(stderr,"[ATW Metal] times: %.0f frames, %.3f ms each, half under %.3f, 99 %% under %.3f | game's thread outside the end of a frame %.3f, in it: plan %.3f encode %.3f commit %.3f | waits: a free frame %.3f (%d), a picture %.3f | %.0f draws, %.1f passes, %.1f copies | chip %.3f ms a frame\n",
        n,(now-times.since)/k,times.walls[times.walls.size()/2],times.walls[times.walls.size()*99/100],times.game/k,times.plan/k,times.encode/k,times.commit/k,times.room/k,times.waits,times.picture/k,times.draws/n,times.passes/n,times.moved/n,times.busy/n);
    std::vector<std::pair<double,std::string>> all; for (auto& c:times.chip) all.push_back({c.second.first+c.second.second,c.first}); std::sort(all.rbegin(),all.rend());
    for (size_t i=0;i<all.size()&&i<14;++i) { auto& c=times.chip[all[i].second]; fprintf(stderr,"[ATW Metal] times:   corners %.3f pixels %.3f ms, in %.2f of the frames: %s\n",c.first/n,c.second/n,times.had[all[i].second]/n,all[i].second.c_str()); }
    times=Times{}; times.since=now;
}

id<MTLCommandBuffer> Frame::send(bool end,bool wait) { @autoreleasepool {
    uint64_t t0=0,t1=0,t2=0,t3=0,shownFor=0; if (times.on) { times.begin(dev); t0=clock(); if (times.left) times.game+=t0-times.left; times.draws+=draws.size(); }
    if (open) { passes.back().until=draws.size(); open=false; }
    lighten(); if (end) { join(); direct(); }
    void* shown=nullptr; id<MTLTexture> into=nil;
    if (end && window) for (auto& p:passes) if (p.to.color[0]==window) { { uint64_t w=times.on?clock():0; shown=picture(window.width,window.height,&into); if (w) shownFor=clock()-w; } break; }
    static const char* listing=getenv("ATW_GL_PASSES"); // the passes of this frame, for looking
    if (listing && end && frames && frames%uint64_t(std::max(1,atoi(listing)))==0) for (auto& s:steps) {
        if (s.move) { auto& m=moves[s.at]; fprintf(stderr,"  copy %s to %s %dx%d %zu bytes\n",m.fromTexture?(m.depth?"depth":"picture"):"memory",m.toTexture?"picture":"memory",m.w,m.h,m.bytes); continue; }
        auto& p=passes[s.at]; if (!p.to.color[0]&&!p.to.depth) continue; std::set<const void*> pipes; for (uint32_t i=p.from;i<p.until;++i) pipes.insert((__bridge const void*)draws[i].pipeline);
        fprintf(stderr,"  pass into %p%s depth %p %dx%d: %u draws, %zu pipelines, %s color, %s depth\n",p.to.color[0],p.to.color[1]?" and another":"",p.to.depth,p.to.w,p.to.h,p.until-p.from,pipes.size(),p.clearColor?"clears":"loads",p.clearDepth?"clears":"loads"); }
    id<MTLCommandBuffer> work=[queue commandBuffer];
    id<MTLCounterSampleBuffer> marks=nil; std::vector<std::string> marked; if (times.on) { t1=clock(); times.plan+=t1-t0-shownFor; times.picture+=shownFor; if (times.set) { auto m=[MTLCounterSampleBufferDescriptor new]; m.counterSet=times.set; m.storageMode=MTLStorageModeShared; m.sampleCount=256; marks=[dev newCounterSampleBufferWithDescriptor:m error:nil]; } }
    id<MTLBlitCommandEncoder> blit=nil;
    if (!early.empty()) { blit=[work blitCommandEncoder]; for (auto& m:early) encode(blit,m); }
    for (size_t i=0;i<steps.size();++i) {
        if (steps[i].move) { if (!blit) blit=[work blitCommandEncoder]; encode(blit,moves[steps[i].at]); continue; }
        if (blit) { [blit endEncoding]; blit=nil; }
        const Pass& p=passes[steps[i].at];
        if (!p.to.color[0] && !p.to.depth) continue;
        bool whole=p.to.color[1] && p.until-p.from>1; // a joined pass: the blur writes all of its second picture
        auto d=[MTLRenderPassDescriptor renderPassDescriptor];
        for (int c=0;c<2;++c) if (p.to.color[c]) {
            auto a=d.colorAttachments[c]; a.texture=shown&&p.to.color[c]==window?into:p.to.color[c]; a.loadAction=p.clearColor?MTLLoadActionClear:MTLLoadActionLoad; a.storeAction=MTLStoreActionStore;
            if (c && whole) a.loadAction=MTLLoadActionDontCare; // written whole by the blur
            a.clearColor=MTLClearColorMake(p.color[0],p.color[1],p.color[2],p.color[3]);
        }
        if (p.to.depth) {
            // Depth is worth its memory only when somebody looks at it again before it is cleared.
            bool later=!end;
            for (size_t k=i+1;k<steps.size();++k) {
                if (steps[k].move) { if (moves[steps[k].at].fromTexture==p.to.depth) { later=true; break; } continue; }
                auto& q=passes[steps[k].at]; if (q.to.depth==p.to.depth) { later=!q.clearDepth; break; }
            }
            auto store=later?MTLStoreActionStore:MTLStoreActionDontCare; auto load=p.clearDepth?MTLLoadActionClear:MTLLoadActionLoad;
            d.depthAttachment.texture=p.to.depth; d.depthAttachment.loadAction=load; d.depthAttachment.storeAction=store; d.depthAttachment.clearDepth=p.z;
            d.stencilAttachment.texture=p.to.depth; d.stencilAttachment.loadAction=load; d.stencilAttachment.storeAction=store; d.stencilAttachment.clearStencil=p.stencil;
        }
        if (times.on) { ++times.passes; if (marks && marked.size()<64) { auto s=d.sampleBufferAttachments[0]; s.sampleBuffer=marks; NSUInteger at=marked.size()*4; s.startOfVertexSampleIndex=at; s.endOfVertexSampleIndex=at+1; s.startOfFragmentSampleIndex=at+2; s.endOfFragmentSampleIndex=at+3;
            uint32_t n=p.until-p.from; char name[160]; snprintf(name,sizeof name,"%dx%d%s%s, %s draws%s%s%s",p.to.w,p.to.h,p.to.color[0]?shown&&p.to.color[0]==window?" window":" color":"",p.to.color[1]?"+another":"",n<2?"0-1":n<10?"2-9":n<50?"10-49":n<200?"50-199":"200+",
                p.to.depth?d.depthAttachment.storeAction==MTLStoreActionStore?", depth kept":", depth let go":"",p.to.color[0]&&!p.clearColor?", loads color":"",p.to.depth&&!p.clearDepth?", loads depth":""); marked.push_back(name); } }
        auto e=[work renderCommandEncoderWithDescriptor:d];
        encode(e,p);
        [e endEncoding];
    }
    if (blit) [blit endEncoding];
    if (shown) [work addCompletedHandler:^(id<MTLCommandBuffer>) { finished(shown); }];
    if (moved && into) movedTo=into;
    if (end && trial.on && frames%16>=3) { int mode=trial.mode; [work addCompletedHandler:^(id<MTLCommandBuffer> b) { float ms=(b.GPUEndTime-b.GPUStartTime)*1e3; std::lock_guard<std::mutex> l(door); trial.chip[mode].push_back(ms); }]; }
    if (times.on) { t2=clock(); times.encode+=t2-t1; for (auto& s:steps) times.moved+=s.move; times.moved+=early.size();
        [work addCompletedHandler:^(id<MTLCommandBuffer> b) { NSData* got=marks&&!marked.empty()?[marks resolveCounterRange:NSMakeRange(0,marked.size()*4)]:nil; std::lock_guard<std::mutex> l(door); times.busy+=(b.GPUEndTime-b.GPUStartTime)*1e3; if (!got) return;
            auto* v=(const MTLCounterResultTimestamp*)got.bytes; for (size_t i=0;i<marked.size();++i) { auto took=[&](int a) { uint64_t x=v[i*4+a].timestamp,y=v[i*4+a+1].timestamp; return x==MTLCounterErrorValue||y==MTLCounterErrorValue||y<x||y-x>1000000000ull?0.0:(y-x)/1e6; }; auto& c=times.chip[marked[i]]; c.first+=took(0); c.second+=took(2); ++times.had[marked[i]]; } }]; }
    [work commit]; if (times.on) { t3=clock(); times.commit+=t3-t2; }
    if (end && trial.on) compare(frames);
    if (shown) waitShown(shown);
    steps.clear(); passes.clear(); draws.clear(); moves.clear(); early.clear(); ranges.clear();
    auto count=[&](id<MTLCommandBuffer> b) { if (b.status==MTLCommandBufferStatusError) doubt(std::string("the chip gave up: ")+(b.error.localizedDescription.UTF8String?:"")); chipTime+=uint64_t((b.GPUEndTime-b.GPUStartTime)*1e9); };
    if (wait) { [work waitUntilCompleted]; count(work); keep.clear(); if (!end) return work; }
    slots[slot].work=wait?nil:work;
    if (!end) { // The same memory goes on being used: a frame in two parts.
        slot=(slot+1)%RING;
    } else { ++number; ++frames; slot=(slot+1)%RING; }
    auto& s=slots[slot];
    if (s.work) { if (times.on) { auto w=clock(); times.waits+=s.work.status!=MTLCommandBufferStatusCompleted; [s.work waitUntilCompleted]; times.room+=clock()-w; } else [s.work waitUntilCompleted]; count(s.work); s.work=nil; }
    // Loading a world needs far more than a frame of play. What has lain idle for 120 rounds goes back, page by page.
    if (s.pages.size()>s.page+2) { if (++s.idle>120) s.pages.pop_back(); } else s.idle=0;
    s.page=s.at=0;
    keep.clear();
    if (times.on) { static uint64_t before=0; auto now=clock(); if (end) { if (before) times.walls.push_back((now-before)/1e6f); before=now; ++times.frames; } times.left=now; if (end) tellTimes(); }
    return work;
} }
} // namespace atw
