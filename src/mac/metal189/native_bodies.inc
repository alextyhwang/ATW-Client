#include "native.h"
static metal::Image readTexture() {
    int w,h;
    GL(glGetTexLevelParameteriv)(GL_TEXTURE_2D,0,GL_TEXTURE_WIDTH,&w);
    GL(glGetTexLevelParameteriv)(GL_TEXTURE_2D,0,GL_TEXTURE_HEIGHT,&h);
    if (w<1 || h<1 || w>4096 || h>4096) fail("invalid texture");
    metal::Image tex{unsigned(w),unsigned(h)};
    tex.pixels.resize(4*w*h);
    GL(glGetTexImage)(GL_TEXTURE_2D,0,GL_RGBA,GL_UNSIGNED_BYTE,tex.pixels.data());
    return tex;
}

// Isolate the skinned body pass on both sides. The drawable, terrain, equipment, labels, overlays,
// post-processing and UI do not participate in this test. Input geometry is always read from GL.
static void captureBodies(Replay& replay,unsigned iterations) {
    metal::Crowd data{replay.width,replay.height};
    std::unordered_map<GLuint,unsigned> models,skins;
    const float* rows=nullptr;
    bool immediate=false;
    GLuint target=0;
    auto state=[](GLenum key) { GLint value; GL(glGetIntegerv)(key,&value); return value; };
    for (auto& cmd:tape) {
        if (cmd.op==op_glUniform4fv && cmd.args[1]==36) rows=unpack<const float*>(cmd.args[2]);
        if (cmd.op==op_glBegin) immediate=true;
        if (immediate) {
            if (cmd.op==op_glEnd) immediate=false;
            continue;
        }
        if (cmd.op==op_glDrawArrays || cmd.op==op_glMultiDrawArrays || cmd.op==op_glCallList || cmd.op==op_glClear) {
            if (cmd.op!=op_glDrawArrays || cmd.args[2]!=288 || cmd.args[0]!=GL_QUADS) continue;
            GLint stride,mesh,skin,fb;
            GL(glGetIntegerv)(GL_VERTEX_ARRAY_STRIDE,&stride);
            if (stride!=36) continue;
            GL(glGetIntegerv)(GL_FRAMEBUFFER_BINDING,&fb);
            GL(glGetIntegerv)(GL_ARRAY_BUFFER_BINDING,&mesh);
            GL(glGetIntegerv)(GL_TEXTURE_BINDING_2D,&skin);
            if (!mesh || !skin || !rows || cmd.args[1] || GL(glIsEnabled)(GL_FOG) || GL(glIsEnabled)(GL_STENCIL_TEST)
                || GL(glIsEnabled)(GL_CULL_FACE) || !GL(glIsEnabled)(GL_BLEND) || !GL(glIsEnabled)(GL_DEPTH_TEST)
                || !GL(glIsEnabled)(GL_ALPHA_TEST) || state(GL_ALPHA_TEST_FUNC)!=GL_GREATER
                || state(GL_BLEND_SRC_RGB)!=GL_SRC_ALPHA || state(GL_BLEND_DST_RGB)!=GL_ONE_MINUS_SRC_ALPHA
                || state(GL_DEPTH_FUNC)!=GL_LEQUAL || !state(GL_DEPTH_WRITEMASK))
                fail("unsupported player state");
            float slope=0, bias=0;
            if (GL(glIsEnabled)(GL_POLYGON_OFFSET_FILL)) {
                GL(glGetFloatv)(GL_POLYGON_OFFSET_FACTOR,&slope);
                GL(glGetFloatv)(GL_POLYGON_OFFSET_UNITS,&bias);
            }
            if (data.poses.empty()) {
                data.slope=slope;
                data.bias=bias;
                target=fb;
                GL(glClearColor)(0,0,0,1);
                GL(glClear)(GL_COLOR_BUFFER_BIT|GL_DEPTH_BUFFER_BIT);
            }
            if (data.slope!=slope || data.bias!=bias) fail("varying body depth bias");
            if (target!=GLuint(fb)) fail("multiple player targets");
            if (!models.count(mesh)) {
                unsigned offset=data.vertices.size();
                models[mesh]=offset;
                data.vertices.resize(offset+288);
                GL(glGetBufferSubData)(GL_ARRAY_BUFFER,0,sizeof(metal::PartVertex)*288,data.vertices.data()+offset);
                for (size_t k=offset;k<data.vertices.size();k++)
                    if (data.vertices[k].part!=float((k-offset)/24*3)) fail("unexpected part layout");
            }
            if (!skins.count(skin)) {
                skins[skin]=data.skins.size();
                data.skins.push_back(readTexture());
            }
            auto& actor=data.poses.emplace_back();
            actor.skin=skins.at(skin); actor.mesh=models.at(mesh);
            memcpy(actor.rows,rows,sizeof actor.rows);
            GL(glGetFloatv)(GL_MODELVIEW_MATRIX,(float*)&actor.view);
            GL(glGetFloatv)(GL_PROJECTION_MATRIX,(float*)&actor.projection);
            GL(glGetFloatv)(GL_LIGHT_MODEL_AMBIENT,(float*)&actor.ambient);
            GL(glGetFloatv)(GL_CURRENT_COLOR,(float*)&actor.tint);
            GL(glGetFloatv)(GL_ALPHA_TEST_REF,&actor.cutoff);
            for (int i=0;i<2;i++) {
                GL(glGetLightfv)(GL_LIGHT0+i,GL_POSITION,(float*)&actor.light[i]);
                GL(glGetLightfv)(GL_LIGHT0+i,GL_DIFFUSE,(float*)&actor.diffuse[i]);
            }
            GL(glActiveTexture)(GL_TEXTURE1);
            metal::Mat uv;
            GL(glGetFloatv)(GL_TEXTURE_MATRIX,(float*)&uv);
            GL(glGetFloatv)(GL_CURRENT_TEXTURE_COORDS,(float*)&actor.lightUV);
            actor.lightUV=simd_mul(uv,actor.lightUV);
            if (data.light.pixels.empty()) data.light=readTexture();
            GL(glActiveTexture)(GL_TEXTURE0);
            if (GL(glGetError)()) fail("capturing pose");
            dispatch(cmd.op,cmd.args);
        } else {
            if (target && (cmd.op==op_glBindFramebuffer || cmd.op==op_glMatrixMode)) break;
            dispatch(cmd.op,cmd.args);
        }
    }
    if (data.poses.empty()) fail("no skinned players");
    if (GL(glGetError)()) fail("Apple body control");
    replay.picture();
    auto dest=std::string(replay.path)+".metal.ppm";
    metal::draw(data,getenv("ATW_NATIVE_BODIES"),dest.c_str(),iterations);
}
