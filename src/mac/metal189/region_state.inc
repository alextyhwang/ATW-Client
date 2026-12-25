// Compiled in the compatibility translation unit of the pinned lab driver.
bool atwRegionState(Context* ctx, float* matrices, float& cutoff) {
    auto* s=ctx->compat;
    if (!s || s->inBegin || s->compilingList || s->fog || s->lighting || s->colorSum ||
        s->shadeModel!=GL_SMOOTH || (s->alphaTest && s->alphaFunc!=GL_GREATER)) return false;
    for (int unit=0;unit<8;++unit) {
        if (s->texEnabled[unit]!=(unit<2?2u:0u)) return false;
        if (unit<2) {
            if (s->texEnv[unit].mode!=GL_MODULATE) return false;
            for (bool generate:s->texGen[unit].enabled) if (generate) return false;
        }
    }
    const auto array=[&](int slot,int n,GLenum type,uintptr_t offset) {
        auto& a=s->arrays[slot];
        return a.enabled && a.buffer==ctx->arrayBuffer && a.size==n && a.type==type &&
            a.stride==28 && uintptr_t(a.pointer)==offset;
    };
    if (!array(CA_VERTEX,3,GL_FLOAT,0) || !array(CA_COLOR,4,GL_UNSIGNED_BYTE,12) ||
        !array(CA_TEX0,2,GL_FLOAT,16) || !array(CA_TEX0+1,2,GL_SHORT,24)) return false;
    memcpy(matrices,s->modelview.back().m,64);
    memcpy(matrices+16,s->projection.back().m,64);
    memcpy(matrices+32,s->texture[0].back().m,64);
    memcpy(matrices+48,s->texture[1].back().m,64);
    cutoff=s->alphaTest?s->alphaRef:-1;
    return true;
}
