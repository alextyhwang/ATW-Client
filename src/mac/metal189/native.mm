#import <Metal/Metal.h>
#include "native.h"
#include <array>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <time.h>

namespace metal {
static void check(bool ok,const char* step,NSError* error=nil) {
    if (!ok) {
        fprintf(stderr,"Metal %s: %s\n",step,error.localizedDescription.UTF8String ?: "failed");
        exit(2);
    }
}
static uint64_t clockNs() { return clock_gettime_nsec_np(CLOCK_UPTIME_RAW); }

struct Engine {
    id<MTLDevice> device=MTLCreateSystemDefaultDevice();
    id<MTLCommandQueue> queue=[device newCommandQueue];
    id<MTLLibrary> library;
    id<MTLRenderPipelineState> pipeline;
    id<MTLDepthStencilState> depth;
    id<MTLBuffer> meshes,indices;
    id<MTLTexture> skins,light,canvas,z;
    MTLRenderPassDescriptor* pass=[MTLRenderPassDescriptor renderPassDescriptor];
    struct Frame {
        id<MTLBuffer> poses;
        id<MTLCommandBuffer> pending;
    };
    std::array<Frame,2> frames{};

    id<MTLTexture> texture(unsigned w,unsigned h,unsigned count,MTLPixelFormat format,bool render) {
        auto desc=[MTLTextureDescriptor texture2DDescriptorWithPixelFormat:format width:w height:h mipmapped:NO];
        desc.usage=render ? MTLTextureUsageRenderTarget : MTLTextureUsageShaderRead;
        desc.storageMode=render && format!=MTLPixelFormatRGBA8Unorm ? MTLStorageModePrivate : MTLStorageModeShared;
        if (count) { desc.textureType=MTLTextureType2DArray;desc.arrayLength=count; }
        auto result=[device newTextureWithDescriptor:desc];
        check(result!=nil,"texture");
        return result;
    }
    void upload(id<MTLTexture> target,const Image& src,unsigned slice) {
        check(src.width==target.width && src.height==target.height &&
              src.pixels.size()==src.width*src.height*4,"texture dimensions");
        [target replaceRegion:MTLRegionMake2D(0,0,src.width,src.height) mipmapLevel:0 slice:slice
            withBytes:src.pixels.data() bytesPerRow:4*src.width bytesPerImage:src.pixels.size()];
    }

    Engine(const Crowd& data,const char* shader) {
        check(device && queue,"device");
        NSError* error=nil;
        auto source=[NSString stringWithContentsOfFile:[NSString stringWithUTF8String:shader]
            encoding:NSUTF8StringEncoding error:&error];
        check(source!=nil,"read shaders",error);
        auto opts=[MTLCompileOptions new];
        opts.mathMode=MTLMathModeSafe;
        library=[device newLibraryWithSource:source options:opts error:&error];
        check(library!=nil,"compile",error);
        auto desc=[MTLRenderPipelineDescriptor new];
        desc.vertexFunction=[library newFunctionWithName:@"body"];
        desc.fragmentFunction=[library newFunctionWithName:@"shade"];
        auto target=desc.colorAttachments[0];
        target.pixelFormat=MTLPixelFormatRGBA8Unorm;
        target.blendingEnabled=YES;
        target.sourceRGBBlendFactor=target.sourceAlphaBlendFactor=MTLBlendFactorSourceAlpha;
        target.destinationRGBBlendFactor=target.destinationAlphaBlendFactor=MTLBlendFactorOneMinusSourceAlpha;
        desc.depthAttachmentPixelFormat=desc.stencilAttachmentPixelFormat=MTLPixelFormatDepth32Float_Stencil8;
        pipeline=[device newRenderPipelineStateWithDescriptor:desc error:&error];
        check(pipeline!=nil,"pipeline",error);
        auto depthDesc=[MTLDepthStencilDescriptor new];
        depthDesc.depthCompareFunction=MTLCompareFunctionLessEqual;
        depthDesc.depthWriteEnabled=YES;
        depth=[device newDepthStencilStateWithDescriptor:depthDesc];
        canvas=texture(data.width,data.height,0,target.pixelFormat,true);
        z=texture(data.width,data.height,0,desc.depthAttachmentPixelFormat,true);
        auto color=pass.colorAttachments[0];
        color.texture=canvas;
        color.loadAction=MTLLoadActionClear;
        color.clearColor=MTLClearColorMake(0,0,0,1);
        color.storeAction=MTLStoreActionStore;
        pass.depthAttachment.texture=pass.stencilAttachment.texture=z;
        pass.depthAttachment.loadAction=pass.stencilAttachment.loadAction=MTLLoadActionClear;
        pass.depthAttachment.storeAction=pass.stencilAttachment.storeAction=MTLStoreActionDontCare;
        pass.depthAttachment.clearDepth=1.0;
        auto& first=data.skins.front();
        skins=texture(first.width,first.height,data.skins.size(),target.pixelFormat,false);
        for (unsigned i=0;i<data.skins.size();++i) upload(skins,data.skins[i],i);
        light=texture(data.light.width,data.light.height,0,target.pixelFormat,false);
        upload(light,data.light,0);
        meshes=[device newBufferWithBytes:data.vertices.data() length:data.vertices.size()*sizeof(PartVertex)
                                options:MTLResourceStorageModeShared];
        uint16_t order[432];
        for (int i=0;i<72;i++) {
            constexpr int corners[]={0,1,2,0,2,3};
            for (int c=0;c<6;c++) order[i*6+c]=i*4+corners[c];
        }
        indices=[device newBufferWithBytes:order length:sizeof order options:MTLResourceStorageModeShared];
        for (auto& slot:frames) {
            slot.poses=[device newBufferWithLength:sizeof(Pose)*data.poses.size() options:MTLResourceStorageModeShared];
            check(meshes && indices && depth && slot.poses,"geometry");
        }
    }
    void submit(const Crowd& data,Frame& slot) {
        memcpy(slot.poses.contents,data.poses.data(),data.poses.size()*sizeof(Pose));
        slot.pending=[queue commandBuffer];
        auto encoder=[slot.pending renderCommandEncoderWithDescriptor:pass];
        check(encoder!=nil,"encoder");
        [encoder setRenderPipelineState:pipeline];
        [encoder setDepthStencilState:depth];
        [encoder setDepthBias:data.bias slopeScale:data.slope clamp:0.0f];
        [encoder setVertexBuffer:meshes offset:0 atIndex:0];
        [encoder setVertexBuffer:slot.poses offset:0 atIndex:1];
        [encoder setFragmentTexture:skins atIndex:0];
        [encoder setFragmentTexture:light atIndex:1];
        [encoder drawIndexedPrimitives:MTLPrimitiveTypeTriangle indexCount:432 indexType:MTLIndexTypeUInt16
            indexBuffer:indices indexBufferOffset:0 instanceCount:data.poses.size()];
        [encoder endEncoding];
        [slot.pending commit];
    }
    void save(const char* path) {
        auto w=canvas.width,h=canvas.height;
        std::vector<uint8_t> pixels(w*h*4);
        [canvas getBytes:pixels.data() bytesPerRow:w*4 fromRegion:MTLRegionMake2D(0,0,w,h) mipmapLevel:0];
        auto file=fopen(path,"wb");
        check(file,"open picture");
        fprintf(file,"P6\n%zu %zu\n255\n",size_t(w),size_t(h));
        for (size_t y=h;y>0;--y) for (size_t x=0;x<w;++x)
            fwrite(&pixels[((y-1)*w+x)*4],1,3,file);
        check(fclose(file)==0,"save picture");
    }
};

void draw(const Crowd& data,const char* shader,const char* path,unsigned repeats) {
    Engine engine(data,shader);
    auto collect=[](Engine::Frame& slot) {
        [slot.pending waitUntilCompleted];
        check(slot.pending.status==MTLCommandBufferStatusCompleted,"execution",slot.pending.error);
        return uint64_t((slot.pending.GPUEndTime-slot.pending.GPUStartTime)*1e9);
    };
    for (int i=0;i<20;++i) @autoreleasepool {
        engine.submit(data,engine.frames[0]);
        collect(engine.frames[0]);
    }
    engine.save(path);
    std::vector<uint64_t> cpu(repeats),gpu(repeats);
    auto start=clockNs();
    for (unsigned i=0;i<repeats+2;++i) @autoreleasepool {
        auto& slot=engine.frames[i%2];
        if (i>=2) gpu[i-2]=collect(slot);
        if (i>=repeats) continue;
        auto before=clockNs();
        engine.submit(data,slot);
        cpu[i]=clockNs()-before;
    }
    auto end=clockNs();
    fprintf(stderr,"native bodies %zu, skins %zu, meshes %zu, draws 1\n",
        data.poses.size(),data.skins.size(),data.vertices.size()/288);
    if (!repeats) return;
    printf("stream %llu\n",(end-start)/repeats);
    for (size_t i=0;i<repeats;i++) printf("issue %llu\ngpu %llu\n",cpu[i],gpu[i]);
}
} // namespace metal
