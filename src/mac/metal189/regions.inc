// Private Metal 4 fast path. The compatibility driver owns all resources and the open pass.
// A rejected draw continues through the driver's normal implementation without changing GL state.
bool atwRegionState(Context*,float*,float&);
namespace {
struct alignas(16) RegionParams {
    float matrices[64];
    MTLResourceID textures[2],samplers[2];
    float cutoff;
};
static_assert(offsetof(RegionParams,cutoff)==288);
struct RegionCache {
    id<MTLDevice> device=nil;
    id<MTLLibrary> library=nil;
    id<MTLBuffer> indices=nil;
    id<MTLRenderPipelineState> opaque=nil,water=nil;
    MTLPixelFormat color=MTLPixelFormatInvalid,depth=MTLPixelFormatInvalid,stencil=MTLPixelFormatInvalid;
    bool failed=false;
    unsigned long long calls=0,vertices=0;
    id<MTLRenderPipelineState> get(Context* ctx,bool blend) {
        const auto& pass=ctx->curPass;
        if (device!=ctx->dev->mtl) {
            *this=RegionCache{};
            device=ctx->dev->mtl;
        }
        if (failed || !pass.color[0].tex || pass.color[0].noAlpha || !pass.depth.tex ||
            pass.samples!=1 || pass.layers!=1) return nil;
        for(int i=1;i<kMaxDrawBuffers;++i) if(pass.color[i].tex) return nil;
        auto cf=pass.color[0].tex.pixelFormat,df=pass.depth.tex.pixelFormat,sf=pass.stencil.tex.pixelFormat;
        if (cf!=color || df!=depth || sf!=stencil) {
            opaque=water=nil;
            color=cf;depth=df;stencil=sf;
        }
        if (!indices) {
            // Reuse the same quad diagonal as the compatibility driver. Base vertex selects
            // a range in the bound VBO. The index buffer is shared by all draws on this device.
            indices=ctx->dev->newBuffer(6*16384*sizeof(uint16_t));
            if (!indices) return nil;
            auto* out=(uint16_t*)indices.contents;
            for (unsigned q=0;q<65536;q+=4)
                for (auto corner:{0,1,3,1,2,3}) *out++=q+corner;
        }
        auto& result=blend?water:opaque;
        if (result) return result;
        NSError* error=nil;
        if (!library) {
            auto opt=[MTLCompileOptions new];
            opt.mathMode=MTLMathModeSafe;
            library=[device newLibraryWithSource:[NSString stringWithUTF8String:atwRegionShader] options:opt error:&error];
        }
        if (library) {
            auto d=[MTLRenderPipelineDescriptor new];
            d.vertexFunction=[library newFunctionWithName:@"regionVertex"];
            d.fragmentFunction=[library newFunctionWithName:@"regionPixel"];
            auto target=d.colorAttachments[0];
            target.pixelFormat=color;
            if (blend) {
                target.blendingEnabled=YES;
                target.sourceRGBBlendFactor=MTLBlendFactorSourceAlpha;
                target.destinationRGBBlendFactor=MTLBlendFactorOneMinusSourceAlpha;
                target.sourceAlphaBlendFactor=MTLBlendFactorOne;
                target.destinationAlphaBlendFactor=MTLBlendFactorZero;
            }
            d.depthAttachmentPixelFormat=depth;
            d.stencilAttachmentPixelFormat=stencil;
            result=[device newRenderPipelineStateWithDescriptor:d error:&error];
        }
        if (!result) {
            failed=true;
            fprintf(stderr,"ATW Metal region pipeline: %s\n",error.localizedDescription.UTF8String ?: "failed");
        }
        return result;
    }
};
thread_local RegionCache regionCache;

bool atwRegions(Context* ctx,const GLint* first,const GLsizei* count,GLsizei ranges) {
    static const bool on=envFlag("ATW_METAL_REGIONS");
    if (!on || !ranges || !first || !count || ctx->program || ctx->pipeline || ctx->arbVertexProgram ||
        ctx->arbFragmentProgram || ctx->rasterizerDiscard || ctx->clipDistanceMask || ctx->colorLogicOp ||
        ctx->conditionalQuery || ctx->tessSeg.open || ctx->polygonMode!=GL_FILL || ctx->sampleAlphaToCoverage ||
        ctx->clipOrigin!=GL_LOWER_LEFT || ctx->clipDepthMode!=GL_NEGATIVE_ONE_TO_ONE || ctx->stencilTest ||
        !ctx->depthTest || ctx->samplers[0] || ctx->samplers[1] || ctx->framebufferSRGB) return false;
    for (auto& type:ctx->activeQueries) for(auto& query:type) if(query) return false;
    auto& b=ctx->blend[0];
    if (b.colorMask!=15 || (b.enabled && (b.srcRGB!=GL_SRC_ALPHA || b.dstRGB!=GL_ONE_MINUS_SRC_ALPHA ||
        b.srcA!=GL_ONE || b.dstA!=GL_ZERO || b.eqRGB!=GL_FUNC_ADD || b.eqA!=GL_FUNC_ADD))) return false;
    auto* mesh=ctx->arrayBuffer.get();
    if (!mesh || !mesh->mtl || mesh->mapped) return false;
    for(int i=0;i<ranges;++i) {
        if (first[i]<0 || count[i]<0 || first[i]%4 || count[i]%4 ||
            (uint64_t(first[i])+count[i])*28>uint64_t(mesh->size)) return false;
    }
    RegionParams params{};
    if (!atwRegionState(ctx,params.matrices,params.cutoff)) return false;
    Texture* textures[2];
    for (int i=0;i<2;++i) {
        auto* t=textures[i]=ctx->textures[i][texTargetIndex(GL_TEXTURE_2D)].get();
        if (!t || !t->mtl || t->target!=GL_TEXTURE_2D) return false;
        bool complete=false;
        __unsafe_unretained id<MTLTexture> view=nil;
        textureSamplingViewInto(ctx,t,GL_TEXTURE_2D,false,&complete,&view);
        if (!view || !complete) return false;
        params.textures[i]=t->resourceIDFor(view);
        __unsafe_unretained id<MTLSamplerState> filter=nil;
        samplerStateInto(t->sampler,false,&filter,&params.samplers[i]);
        if (!filter) return false;
    }
    auto encoder=ctx->renderEncoder();
    if (!encoder || ctx->curPass.color[0].tex==textures[0]->mtl || ctx->curPass.color[0].tex==textures[1]->mtl)
        return false;
    auto pipeline=regionCache.get(ctx,b.enabled);
    if (!pipeline) return false;
    auto block=ctx->upload(sizeof params);
    if (!block.cpu || ctx->renderEnc!=encoder) return false;
    memcpy(block.cpu,&params,sizeof params);
    auto serial=ctx->serial();
    mesh->lastUse=textures[0]->lastUse=textures[1]->lastUse=serial;
    auto table=ctx->renderArgTable;
    if (ctx->enc.fsTableSplit) {
        [encoder setArgumentTable:table atStages:MTLRenderStageFragment];
        ctx->enc.fsTableSplit=false;
    }
    if (ctx->enc.pipeline!=pipeline) {
        [encoder setRenderPipelineState:pipeline];
        ctx->enc.pipeline=pipeline;
    }
    applyDynamicState(ctx,encoder,GL_QUADS);
    [table setAddress:mesh->gpuAddress() atIndex:0];
    [table setAddress:block.gpu atIndex:1];
    for (int i=0;i<ranges;++i) if (count[i]) {
        auto indices=regionCache.indices;
        for (int64_t base=0;base<count[i];base+=65536) {
            auto corners=std::min<int64_t>(65536,count[i]-base);
            [encoder drawIndexedPrimitives:MTLPrimitiveTypeTriangle indexCount:corners/4*6
                indexType:MTLIndexTypeUInt16 indexBuffer:indices.gpuAddress indexBufferLength:indices.length
                instanceCount:1 baseVertex:first[i]+base baseInstance:0];
        }
        regionCache.vertices+=count[i];
    }
    if (!regionCache.calls++) MGL_INFO("ATW native regions active, GL textures %u and %u",
        textures[0]->name,textures[1]->name);
    return true;
}
} // namespace
API unsigned long long atwRegionCalls() { return regionCache.calls; }
API unsigned long long atwRegionVertices() { return regionCache.vertices; }
