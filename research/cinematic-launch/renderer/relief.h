// Prototype. One picture and its distances: the camera starts inside the picture and comes to rest exactly on it.
#pragma once
#include "draw.h"

static const char* kReliefVs = R"(#version 330 core
uniform sampler2D far; uniform mat4 view, un; uniform vec3 from; uniform ivec2 grid; out vec2 uv; out float gap;
float depthAt(vec2 at) { return min(textureLod(far, at, 0.0).r * 512.0, 260.0); }
void main() {
    int cell = gl_VertexID / 6, k = gl_VertexID % 6; ivec2 c = ivec2(cell % (grid.x - 1), cell / (grid.x - 1));
    ivec2 o = k == 0 ? ivec2(0) : k == 1 || k == 4 ? ivec2(1, 0) : k == 2 || k == 3 ? ivec2(0, 1) : ivec2(1);
    vec2 px = 1.0 / vec2(grid - 1); uv = vec2(c + o) * px;
    gap = 0.0; for (int i = 0; i < 4; ++i) gap += mod(floor(textureLod(far, vec2(c + ivec2(i & 1, i >> 1)) * px, 0.0).r * 65535.0 + 0.5), 2.0);
    vec4 p = un * vec4(vec2(uv.x, 1.0 - uv.y) * 2.0 - 1.0, 1.0, 1.0); vec3 way = p.xyz / p.w;     // from the picture's camera, z = -1
    gl_Position = view * vec4(way * (depthAt(uv) / -way.z), 1.0);
}
)";
static const char* kReliefFs = R"(#version 330 core
in vec2 uv; in float gap; uniform sampler2D color; uniform float cut; out vec4 c;
void main() { if (gap > cut) discard; c = vec4(texture(color, uv).rgb, 1.0); }
)";
struct Relief {
    QOpenGLShaderProgram p; GLuint tex[4] = {0, 0, 0, 0}, vao = 0; float fov = 74; QMatrix4x4 un; QSize grid{960, 540};
    void start(GL* gl, const QString& name, float f, float shape) {
        if (!vao) { Painter::build(p, kReliefVs, kReliefFs); gl->glGenVertexArrays(1, &vao); gl->glGenTextures(4, tex); }
        fov = f; QMatrix4x4 m; m.perspective(fov, shape, .5f, 1.f); un = m.inverted();
        const char* files[] = {"-color.jpg", "-depth.png", "-back.jpg", "-backdepth.png"};
        for (int i = 0; i < 4; ++i) {
            const QImage im = QImage(name + files[i]).convertToFormat(i % 2 ? QImage::Format_Grayscale16 : QImage::Format_RGB32);
            if (im.isNull()) qFatal("no %s%s", qPrintable(name), files[i]);
            gl->glBindTexture(GL_TEXTURE_2D, tex[i]); gl->glPixelStorei(GL_UNPACK_ALIGNMENT, 4);
            if (i % 2) gl->glTexImage2D(GL_TEXTURE_2D, 0, 0x822A /* R16 */, im.width(), im.height(), 0, GL_RED, GL_UNSIGNED_SHORT, im.constBits());
            else gl->glTexImage2D(GL_TEXTURE_2D, 0, GL_RGB8, im.width(), im.height(), 0, GL_BGRA, GL_UNSIGNED_BYTE, im.constBits());
            for (GLenum q : {GL_TEXTURE_MIN_FILTER, GL_TEXTURE_MAG_FILTER}) gl->glTexParameteri(GL_TEXTURE_2D, q, i % 2 ? GL_NEAREST : GL_LINEAR);
            for (GLenum q : {GL_TEXTURE_WRAP_S, GL_TEXTURE_WRAP_T}) gl->glTexParameteri(GL_TEXTURE_2D, q, GL_CLAMP_TO_EDGE);
        }
    }
    void draw(GL* gl, GLuint to, int W, int H, const QVector3D& at, float yaw, float roll, float zoom, bool whole = false) {
        gl->glBindFramebuffer(GL_FRAMEBUFFER, to); gl->glViewport(0, 0, W, H); gl->glEnable(GL_DEPTH_TEST); gl->glDepthMask(GL_TRUE); gl->glDisable(GL_CULL_FACE); gl->glDisable(GL_BLEND); gl->glClearColor(0, 0, 0, 1); gl->glClear(GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT);
        QMatrix4x4 v; v.perspective(fov * zoom, float(W) / float(H), .1f, 1200.f); v.rotate(roll, 0, 0, 1); v.rotate(yaw, 0, 1, 0); v.translate(-at);
        p.bind(); p.setUniformValue("view", v); p.setUniformValue("un", un); p.setUniformValue("far", 1); p.setUniformValue("color", 0);
        const int g[2] = {grid.width(), grid.height()}; gl->glUniform2i(p.uniformLocation("grid"), g[0], g[1]);
        gl->glBindVertexArray(vao);
        for (int layer = 1; layer >= 0; --layer) {
            gl->glActiveTexture(GL_TEXTURE0); gl->glBindTexture(GL_TEXTURE_2D, tex[layer * 2]); gl->glActiveTexture(GL_TEXTURE1); gl->glBindTexture(GL_TEXTURE_2D, tex[layer * 2 + 1]);
            p.setUniformValue("cut", layer || whole ? 1e9f : .5f);
            if (!layer) gl->glClear(0);
            gl->glDrawArrays(GL_TRIANGLES, 0, (g[0] - 1) * (g[1] - 1) * 6);
        }
    }
};
