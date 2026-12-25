// msl_check DIR: no window. Apple's compiler builds every *.v.metal and *.f.metal and links each pair into a pipeline.
// clang -fobjc-arc -framework Foundation -framework Metal msl_check.m -o msl_check
#import <Metal/Metal.h>
static NSString *firstLine(NSError *e) { for (NSString *l in [e.localizedDescription componentsSeparatedByString:@"\n"]) if ([l containsString:@"error"]) return l; return e.localizedDescription; }
static MTLVertexFormat formatOf(MTLDataType t) { switch (t) {
    case MTLDataTypeFloat: return MTLVertexFormatFloat; case MTLDataTypeFloat2: return MTLVertexFormatFloat2; case MTLDataTypeFloat3: return MTLVertexFormatFloat3; case MTLDataTypeFloat4: return MTLVertexFormatFloat4;
    case MTLDataTypeInt: return MTLVertexFormatInt; case MTLDataTypeInt2: return MTLVertexFormatInt2; case MTLDataTypeInt3: return MTLVertexFormatInt3; case MTLDataTypeInt4: return MTLVertexFormatInt4;
    case MTLDataTypeUInt: return MTLVertexFormatUInt; case MTLDataTypeUInt2: return MTLVertexFormatUInt2; case MTLDataTypeUInt3: return MTLVertexFormatUInt3; case MTLDataTypeUInt4: return MTLVertexFormatUInt4;
    default: return MTLVertexFormatFloat4; } }
int main(int argc, char **argv) { @autoreleasepool {
    id<MTLDevice> d = MTLCreateSystemDefaultDevice(); NSString *dir = @(argv[1]); NSFileManager *fm = NSFileManager.defaultManager;
    NSArray *names = [[fm contentsOfDirectoryAtPath:dir error:nil] filteredArrayUsingPredicate:[NSPredicate predicateWithFormat:@"self ENDSWITH '.v.metal'"]];
    __block int libs = 0, linked = 0; NSCountedSet *why = [NSCountedSet set]; NSOperationQueue *q = [NSOperationQueue new]; q.maxConcurrentOperationCount = 4; q.qualityOfService = NSQualityOfServiceBackground; NSDate *t0 = [NSDate date];
    for (NSString *n in names) [q addOperationWithBlock:^{ @autoreleasepool {
        NSString *base = [n substringToIndex:n.length - 8]; id<MTLFunction> fn[2]; NSString *src[2]; NSError *e = nil; BOOL good = YES;
        for (int i = 0; i < 2; i++) {
            src[i] = [NSString stringWithContentsOfFile:[NSString stringWithFormat:@"%@/%@.%@.metal", dir, base, i ? @"f" : @"v"] encoding:NSUTF8StringEncoding error:nil];
            MTLCompileOptions *o = [MTLCompileOptions new]; o.languageVersion = MTLLanguageVersion3_0; e = nil;
            id<MTLLibrary> l = [d newLibraryWithSource:src[i] options:o error:&e];
            if (l) { fn[i] = [l newFunctionWithName:l.functionNames.firstObject]; @synchronized (why) { libs++; } }
            else { good = NO; @synchronized (why) { [why addObject:[@"compile: " stringByAppendingString:firstLine(e)]]; printf("bad %s.%s\n", base.UTF8String, i ? "f" : "v"); } }
        }
        if (!good) return;
        MTLRenderPipelineDescriptor *p = [MTLRenderPipelineDescriptor new]; p.vertexFunction = fn[0]; p.fragmentFunction = fn[1];
        MTLVertexDescriptor *v = [MTLVertexDescriptor vertexDescriptor]; NSUInteger at = 0;
        for (MTLVertexAttribute *a in fn[0].vertexAttributes) if (a.active) { v.attributes[a.attributeIndex].format = formatOf(a.attributeType); v.attributes[a.attributeIndex].offset = at; v.attributes[a.attributeIndex].bufferIndex = 30; at += 16; }
        if (at) { v.layouts[30].stride = at; p.vertexDescriptor = v; }
        BOOL any = NO; for (int c = 0; c < 8; c++) if ([src[1] containsString:[NSString stringWithFormat:@"[[color(%d)]]", c]]) { any = YES;
            NSRange r = [src[1] rangeOfString:[NSString stringWithFormat:@"[[color(%d)]]", c]], line = [src[1] lineRangeForRange:r]; NSString *decl = [src[1] substringWithRange:line];
            p.colorAttachments[c].pixelFormat = [decl containsString:@"uint"] ? MTLPixelFormatRGBA32Uint : [decl containsString:@"int"] ? MTLPixelFormatRGBA32Sint : MTLPixelFormatRGBA16Float; }
        p.depthAttachmentPixelFormat = MTLPixelFormatDepth32Float; (void)any; e = nil;
        id<MTLRenderPipelineState> s = [d newRenderPipelineStateWithDescriptor:p error:&e];
        @synchronized (why) { if (s) linked++; else { [why addObject:[@"link: " stringByAppendingString:firstLine(e)]]; printf("unlinked %s\n", base.UTF8String); } }
    } }];
    [q waitUntilAllOperationsAreFinished];
    printf("%s on %s: %lu pairs, %d of %lu shaders compiled, %d pairs linked, %.0f s\n", dir.lastPathComponent.UTF8String, d.name.UTF8String, names.count, libs, names.count * 2, linked, -t0.timeIntervalSinceNow);
    for (NSString *w in why) printf("  %lu x %s\n", [why countForObject:w], [w substringToIndex:MIN(w.length, 300)].UTF8String);
} return 0; }
