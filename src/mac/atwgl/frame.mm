#include "frame.h"
#include "window.h"
#include <set>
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
            if (q.to.depth==p.to.depth || q.to.color[0]==p.to.color[0]) break;
            for (uint32_t d=q.from;d<q.until&&!looks;++d) for (int t=0;t<draws[d].textures;++t) looks|=draws[d].tex[t]==p.to.color[0]||(p.to.color[1]&&draws[d].tex[t]==p.to.color[1]);
            if (looks) break;
        }
    }
}

/**
 * The end of each frame copies the game's picture M into the window. When the pass before that drew into M, began by clearing it, and nothing reads M later, that pass can
 * draw into the window's picture itself. M is then old, which matters only to somebody who reads it before the next frame clears it: `moved` remembers where it is.
 */
void Frame::direct() {
    static const bool pretend=getenv("ATW_GL_WINDOW")!=nullptr; // tests have no window: the last target is one
    moved=nil; if (!straight || (!window && !pretend)) return; id<MTLTexture> window=this->window;
    int last=-1; for (int i=int(steps.size())-1;i>=0;--i) if (!steps[i].move && passes[steps[i].at].to.color[0]) { last=i; break; }
    if (last<1) return; Pass& w=passes[steps[last].at]; if (!window) window=w.to.color[0]; if (w.to.color[0]!=window || w.from==w.until || !draws[w.from].copies) return;
    __unsafe_unretained id<MTLTexture> m=draws[w.from].tex[0]; for (uint32_t d=w.from+1;d<w.until;++d) if (draws[d].count!=3) return; // only clears after it
    int from=-1; for (int i=last-1;i>=0;--i) { if (steps[i].move) { auto& k=moves[steps[i].at]; if (k.fromTexture==m||k.toTexture==m) return; continue; } if (passes[steps[i].at].to.color[0]==m) { from=i; break; } }
    if (from<0) return; Pass& p=passes[steps[from].at]; if (!p.clearColor || p.to.color[1] || p.to.w!=int(window.width) || p.to.h!=int(window.height) || m.pixelFormat!=window.pixelFormat) return;
    for (int i=from;i<last;++i) if (!steps[i].move) { auto& q=passes[steps[i].at]; for (uint32_t d=q.from;d<q.until;++d) for (int k=0;k<draws[d].textures;++k) if (draws[d].tex[k]==m) return; if (i>from && q.to.color[0]==window) return; }
    p.to.color[0]=window; w.to.color[0]=w.to.depth=nil; w.from=w.until; moved=m; movedTo=window;
}

id<MTLCommandBuffer> Frame::send(bool end,bool wait) { @autoreleasepool {
    if (open) { passes.back().until=draws.size(); open=false; }
    lighten(); if (end) direct();
    void* shown=nullptr; id<MTLTexture> into=nil;
    if (end && window) for (auto& p:passes) if (p.to.color[0]==window) { shown=picture(window.width,window.height,&into); break; }
    static const char* listing=getenv("ATW_GL_PASSES"); // the passes of this frame, for looking
    if (listing && frames==uint64_t(atoi(listing))) for (auto& s:steps) {
        if (s.move) { auto& m=moves[s.at]; fprintf(stderr,"  copy %s to %s %dx%d %zu bytes\n",m.fromTexture?(m.depth?"depth":"picture"):"memory",m.toTexture?"picture":"memory",m.w,m.h,m.bytes); continue; }
        auto& p=passes[s.at]; if (!p.to.color[0]&&!p.to.depth) continue; std::set<const void*> pipes; for (uint32_t i=p.from;i<p.until;++i) pipes.insert((__bridge const void*)draws[i].pipeline);
        fprintf(stderr,"  pass into %p%s depth %p %dx%d: %u draws, %zu pipelines, %s color, %s depth\n",p.to.color[0],p.to.color[1]?" and another":"",p.to.depth,p.to.w,p.to.h,p.until-p.from,pipes.size(),p.clearColor?"clears":"loads",p.clearDepth?"clears":"loads"); }
    id<MTLCommandBuffer> work=[queue commandBuffer];
    id<MTLBlitCommandEncoder> blit=nil;
    if (!early.empty()) { blit=[work blitCommandEncoder]; for (auto& m:early) encode(blit,m); }
    for (size_t i=0;i<steps.size();++i) {
        if (steps[i].move) { if (!blit) blit=[work blitCommandEncoder]; encode(blit,moves[steps[i].at]); continue; }
        if (blit) { [blit endEncoding]; blit=nil; }
        const Pass& p=passes[steps[i].at];
        if (!p.to.color[0] && !p.to.depth) continue;
        auto d=[MTLRenderPassDescriptor renderPassDescriptor];
        for (int c=0;c<2;++c) if (p.to.color[c]) {
            auto a=d.colorAttachments[c]; a.texture=shown&&p.to.color[c]==window?into:p.to.color[c]; a.loadAction=p.clearColor?MTLLoadActionClear:MTLLoadActionLoad; a.storeAction=MTLStoreActionStore;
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
        auto e=[work renderCommandEncoderWithDescriptor:d];
        encode(e,p);
        [e endEncoding];
    }
    if (blit) [blit endEncoding];
    if (shown) [work addCompletedHandler:^(id<MTLCommandBuffer>) { finished(shown); }];
    if (moved && into) movedTo=into;
    [work commit];
    if (shown) waitShown(shown);
    steps.clear(); passes.clear(); draws.clear(); moves.clear(); early.clear(); ranges.clear();
    auto count=[&](id<MTLCommandBuffer> b) { if (b.status==MTLCommandBufferStatusError) doubt(std::string("the chip gave up: ")+(b.error.localizedDescription.UTF8String?:"")); chipTime+=uint64_t((b.GPUEndTime-b.GPUStartTime)*1e9); };
    if (wait) { [work waitUntilCompleted]; count(work); keep.clear(); if (!end) return work; }
    slots[slot].work=wait?nil:work;
    if (!end) { // The same memory goes on being used: a frame in two parts.
        slot=(slot+1)%RING;
    } else { ++number; ++frames; slot=(slot+1)%RING; }
    auto& s=slots[slot];
    if (s.work) { [s.work waitUntilCompleted]; count(s.work); s.work=nil; }
    s.page=s.at=0;
    keep.clear();
    return work;
} }
} // namespace atw
