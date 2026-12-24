// Prototype. Draws the baked world: OpenGL 3.3, five short passes.
#pragma once
#include "world.h"
#include <QOpenGLContext>
#include <QOpenGLExtraFunctions>
#include <QOpenGLShaderProgram>

#undef near
#undef far

#ifndef GL_TIME_ELAPSED
#define GL_TIME_ELAPSED 0x88BF
#endif
#ifndef GL_R11F_G11F_B10F
#define GL_R11F_G11F_B10F 0x8C3A
#endif

using GL = QOpenGLExtraFunctions;

static const char* kScreenVs = R"(#version 330 core
out vec2 uv;
void main() { uv = vec2(gl_VertexID & 1, gl_VertexID >> 1) * 2.0; gl_Position = vec4(uv * 2.0 - 1.0, 0.0, 1.0); }
)";
static const char* kBlockVs = R"(#version 330 core
layout(location = 0) in vec3 at;
layout(location = 1) in vec2 texel;
layout(location = 2) in uint layer;
layout(location = 3) in uvec2 kind;
layout(location = 4) in vec4 light;
layout(location = 5) in vec4 tint;
uniform mat4 view, sunView;
uniform float flipAt;
out vec3 place; out vec2 uv; flat out uint tile; flat out uvec2 sort; out vec3 baked; out vec3 dye; out vec3 shade;
const vec3 normals[7] = vec3[7](vec3(0,-1,0), vec3(0,1,0), vec3(0,0,-1), vec3(0,0,1), vec3(-1,0,0), vec3(1,0,0), vec3(0));
void main() {
    place = at; uv = texel * (65535.0 / 32768.0); tile = layer; sort = kind; baked = light.rgb * light.rgb * 8.0; dye = pow(tint.rgb, vec3(2.2));
    vec4 s = sunView * vec4(at + normals[kind.x] * 0.04, 1.0);
    shade = s.xyz * 0.5 + 0.5;
    gl_Position = view * vec4(at, 1.0);
    gl_ClipDistance[0] = flipAt > 0.0 ? at.y - flipAt : 1.0;
}
)";
static const char* kBlockFs = R"(#version 330 core
in vec3 place; in vec2 uv; flat in uint tile; flat in uvec2 sort; in vec3 baked; in vec3 dye; in vec3 shade;
uniform sampler2DArray blocks;
uniform sampler2DShadow sunMap;
uniform vec3 sun, sunColor;
uniform int keys;                   // 0: baked light only; 1, 2: pictures laid over the blocks
uniform sampler2D keyColor[2];
uniform sampler2DShadow keyDepth[2];
uniform mat4 keyView[2];
uniform float keyShare;
uniform float exposure;
out vec4 color;
const vec3 normals[7] = vec3[7](vec3(0,-1,0), vec3(0,1,0), vec3(0,0,-1), vec3(0,0,1), vec3(-1,0,0), vec3(1,0,0), vec3(0));
float key(int i, vec4 p, out vec2 at) {
    vec3 q = p.xyz / p.w * 0.5 + 0.5; at = q.xy;
    if (p.w < 0.05 || any(lessThan(q.xy, vec2(0.004))) || any(greaterThan(q.xy, vec2(0.996)))) return 0.0;
    vec2 e = min(q.xy, 1.0 - q.xy);
    float seen = i == 0 ? texture(keyDepth[0], vec3(q.xy, q.z)) : texture(keyDepth[1], vec3(q.xy, q.z));
    return seen * clamp(min(e.x, e.y) * 14.0, 0.0, 1.0);
}
void main() {
    vec4 t = texture(blocks, vec3(uv, float(tile)));
    if (t.a < 0.4) discard;
    vec3 surface = t.rgb * dye;
    float slope = sort.x < 6u ? max(dot(normals[sort.x], sun), 0.0) : 0.55;
    float open = slope > 0.0 ? texture(sunMap, shade) : 0.0;
    vec3 light = baked + sunColor * slope * open;
    vec3 c = surface * light;
    if ((sort.y & 1u) != 0u) c += surface * surface * (sort.y > 0u && surface.r > surface.b ? 2.6 : 0.35);
    if (keys > 0) {
        vec2 a, b; vec4 pa = keyView[0] * vec4(place, 1.0), pb = keyView[1] * vec4(place, 1.0);
        float wa = key(0, pa, a) * (1.0 - keyShare), wb = key(1, pb, b) * keyShare, sum = wa + wb;
        // A picture only fades where the other one can stand in; else it keeps its place alone.
        float ka = key(0, pa, a), kb = key(1, pb, b);
        if (sum < 0.999) { float ra = ka * (1.0 - keyShare + (1.0 - kb) * keyShare), rb = kb * (keyShare + (1.0 - ka) * (1.0 - keyShare)); wa = ra; wb = rb; sum = wa + wb; }
        vec3 p = wa > 0.0 ? texture(keyColor[0], vec2(a.x, 1.0 - a.y)).rgb * wa : vec3(0.0);
        if (wb > 0.0) p += texture(keyColor[1], vec2(b.x, 1.0 - b.y)).rgb * wb;
        // The pictures are finished colours already: marked with alpha, so the last pass leaves them alone.
        float share = clamp(sum, 0.0, 1.0);
        vec3 own = c * exposure * vec3(0.85, 0.95, 1.1); own = pow(own / (own + 0.6), vec3(1.0 / 2.2));
        color = vec4(mix(own, p / max(sum, 0.001), share), 0.0);
        return;
    }
    color = vec4(c, 1.0);
}
)";
static const char* kDepthFs = R"(#version 330 core
in vec2 uv; flat in uint tile;
uniform sampler2DArray blocks;
void main() { if (texture(blocks, vec3(uv, float(tile))).a < 0.4) discard; }
)";
static const char* kWaterFs = R"(#version 330 core
in vec3 place; in vec3 baked; in vec3 shade;
uniform sampler2D mirror;
uniform sampler2DShadow sunMap;
uniform vec3 eye, sunColor; uniform vec2 size; uniform float time; uniform float lake;
out vec4 color;
void main() {
    vec2 w = vec2(sin(place.x * 1.7 + time * 1.3) + sin(place.z * 2.3 - time * 1.1), cos(place.z * 1.9 + time * 0.9) + cos(place.x * 2.7 - time * 1.6)) * 0.5;
    vec3 d = place - eye; float far = length(d); d /= far;
    float f = 0.03 + 0.97 * pow(1.0 - max(-d.y, 0.0), 5.0);
    vec2 at = gl_FragCoord.xy / size + w * vec2(0.012, 0.02) / (1.0 + far * 0.05);
    vec3 back = abs(place.y - lake) < 0.5 ? texture(mirror, at).rgb : baked * 0.5;
    vec3 deep = vec3(0.012, 0.035, 0.085) * (baked * 1.5 + sunColor * 0.05 * texture(sunMap, shade)) + vec3(0.001, 0.003, 0.008);
    color = vec4(mix(deep, back, clamp(f * 1.25, 0.0, 1.0)), 0.62 + 0.38 * f);
}
)";
// The air: baked light in it, summed along the view. A quarter of the picture's points are enough.
static const char* kAirFs = R"(#version 330 core
in vec2 uv; out vec4 color;
uniform sampler2D depth; uniform sampler3D air;
uniform mat4 unview; uniform vec3 eye, sun, sunColor, box; uniform float thick; uniform int steps;
void main() {
    vec4 p = unview * vec4(vec3(uv, texture(depth, uv).r) * 2.0 - 1.0, 1.0);
    vec3 way = p.xyz / p.w - eye; float far = length(way); way /= far; far = min(far, 170.0);
    float jitter = fract(52.9829189 * fract(dot(gl_FragCoord.xy, vec2(0.06711056, 0.00583715))));
    float phase = 0.25 + 1.5 * pow(max(dot(way, sun), 0.0), 5.0);
    vec3 sum = vec3(0.0); float left = 1.0, last = 0.0;
    for (int i = 0; i < steps; ++i) {
        float t = (float(i) + jitter) / float(steps); t = far * t * t; float len = t - last; last = t;
        vec3 q = (eye + way * t).xzy / box;
        vec4 a = all(greaterThan(q, vec3(0.0))) && all(lessThan(q, vec3(1.0))) ? texture(air, q) : vec4(0.25, 0.33, 0.45, 1.0);
        float keep = exp(-thick * len);
        sum += left * (1.0 - keep) * (a.rgb * a.rgb * 4.0 * 0.9 + sunColor * vec3(0.36, 0.62, 1.0) * a.a * phase * 0.42);
        left *= keep;
    }
    color = vec4(sum, left);
}
)";
static const char* kSmallFs = R"(#version 330 core
in vec2 uv; out vec4 color;
uniform sampler2D from; uniform vec2 px; uniform float cut;
void main() {
    vec3 c = texture(from, uv + px * vec2(-1, -1)).rgb + texture(from, uv + px * vec2(1, -1)).rgb + texture(from, uv + px * vec2(-1, 1)).rgb + texture(from, uv + px * vec2(1, 1)).rgb;
    c *= 0.25; color = vec4(cut > 0.0 ? c * smoothstep(cut * 0.5, cut * 1.5, max(c.r, max(c.g, c.b))) : c, 1.0);
}
)";
static const char* kLastFs = R"(#version 330 core
in vec2 uv; out vec4 color;
uniform sampler2D scene, depth, air, glow0, glow1, glow2;
uniform mat4 unview, before; uniform vec2 size; uniform float exposure, blur, fog; uniform vec3 skyLow, skyHigh, sun, eye; uniform int taps; uniform int pictures; uniform float cold; uniform sampler2D key, key0; uniform mat4 keyView, keyView0;
void main() {
    float z = texture(depth, uv).r;
    vec4 p = unview * vec4(vec3(uv, z) * 2.0 - 1.0, 1.0); p /= p.w;
    vec2 slide = vec2(0.0);
    if (blur > 0.0) { vec4 q = before * p; slide = (uv - (q.xy / q.w * 0.5 + 0.5)) * blur; float l = length(slide * size); slide *= min(1.0, size.y * 0.045 / max(l, 0.001)); }
    float jitter = fract(52.9829189 * fract(dot(gl_FragCoord.xy, vec2(0.06711056, 0.00583715)))) - 0.5;
    int n = dot(slide * size, slide * size) > 1.0 ? taps : 1;
    vec3 c = vec3(0.0); vec4 a = vec4(0.0);
    for (int i = 0; i < n; ++i) {
        vec2 at = uv - slide * ((float(i) + 0.5 + (n > 1 ? jitter : 0.0)) / float(n) - 0.5);
        vec3 s = texture(scene, at).rgb;
        if (texture(depth, at).r >= 1.0 && pictures == 0) { vec4 q = unview * vec4(at * 2.0 - 1.0, 1.0, 1.0); vec3 d = normalize(q.xyz / q.w - eye); s = 0.8 * mix(skyLow, skyHigh, clamp(d.y * 1.6, 0.0, 1.0)) + vec3(1.0, 0.9, 0.7) * pow(max(dot(d, sun), 0.0), 40.0) * 4.0; }
        else if (pictures > 0 && texture(depth, at).r >= 1.0) { vec4 f = unview * vec4(at * 2.0 - 1.0, 1.0, 1.0); f /= f.w; vec4 q = keyView * f, r = keyView0 * f; s = max(texture(key, vec2(q.x, -q.y) / q.w * 0.5 + 0.5).rgb, texture(key0, vec2(r.x, -r.y) / r.w * 0.5 + 0.5).rgb); }
        c += s; a += texture(air, at);
    }
    c /= float(n); a /= float(n);
    if (pictures > 0) { color = vec4(c, 1.0); return; }
    if (fog > 0.0) c = c * a.a + a.rgb;
    c += (texture(glow0, uv).rgb * 0.5 + texture(glow1, uv).rgb * 0.6 + texture(glow2, uv).rgb * 0.7) * 0.16;
    vec2 e = uv - 0.5; if (cold > 0.0) c = max(c * mat3(0.90, 0.07, 0.03,  0.05, 0.88, 0.07,  0.04, 0.10, 0.80), 0.0); c *= exposure * (1.0 - dot(e, e) * 0.55);
    if (cold > 0.0) c = clamp((c * (2.51 * c + 0.03)) / (c * (2.43 * c + 0.59) + 0.14), 0.0, 1.0);
    else { vec3 q = c * c; c = c / sqrt(sqrt(1.0 + q * q)); }
    c = pow(c, vec3(1.0 / 2.2));
    float g = dot(c, vec3(0.3, 0.59, 0.11)); if (cold > 0.0) { c = mix(vec3(g), c, 0.80); c = mix(c, c * c * (3.0 - 2.0 * c), 0.35); }
    color = vec4(c + (jitter / 255.0), 1.0);
}
)";

struct Target {
    GLuint frame = 0, color = 0, depth = 0; int w = 0, h = 0;
    void make(GL* gl, int width, int height, GLenum format, bool deep, bool linear = true, bool compare = false) {
        w = width; h = height;
        gl->glGenFramebuffers(1, &frame); gl->glBindFramebuffer(GL_FRAMEBUFFER, frame);
        auto set = [&](GLint filter) { gl->glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, filter); gl->glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, filter); gl->glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE); gl->glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE); };
        if (format) {
            gl->glGenTextures(1, &color); gl->glBindTexture(GL_TEXTURE_2D, color);
            gl->glTexImage2D(GL_TEXTURE_2D, 0, GLint(format), w, h, 0, GL_RGBA, format == GL_RGBA8 ? GL_UNSIGNED_BYTE : GL_FLOAT, nullptr); set(linear ? GL_LINEAR : GL_NEAREST);
            gl->glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, color, 0);
        } else { GLenum none = GL_NONE; gl->glDrawBuffers(1, &none); gl->glReadBuffer(GL_NONE); }
        if (deep) {
            gl->glGenTextures(1, &depth); gl->glBindTexture(GL_TEXTURE_2D, depth);
            gl->glTexImage2D(GL_TEXTURE_2D, 0, GL_DEPTH_COMPONENT24, w, h, 0, GL_DEPTH_COMPONENT, GL_UNSIGNED_INT, nullptr); set(compare ? GL_LINEAR : GL_NEAREST);
            if (compare) { gl->glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_COMPARE_MODE, GL_COMPARE_REF_TO_TEXTURE); gl->glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_COMPARE_FUNC, GL_LEQUAL); }
            gl->glFramebufferTexture2D(GL_FRAMEBUFFER, GL_DEPTH_ATTACHMENT, GL_TEXTURE_2D, depth, 0);
        }
    }
    void use(GL* gl) const { gl->glBindFramebuffer(GL_FRAMEBUFFER, frame); gl->glViewport(0, 0, w, h); }
};

struct Pose { QVector3D eye; float yaw = 0, pitch = 0, roll = 0, fov = 70; };
inline QMatrix4x4 lookOf(const Pose& p) {
    QMatrix4x4 m;                       // Minecraft: yaw 0 looks to +z, pitch down is positive
    m.rotate(-p.roll, 0, 0, 1);
    m.rotate(p.pitch, 1, 0, 0);
    m.rotate(p.yaw + 180, 0, 1, 0);
    m.translate(-p.eye);
    return m;
}
inline QMatrix4x4 viewOf(const Pose& p, float shape, float near = .06f, float far = 600) { QMatrix4x4 m; m.perspective(p.fov, shape, near, far); return m * lookOf(p); }

struct Key { Pose pose; QString file; float along = 0; };
struct KeySlot { int key = -1; GLuint color = 0; Target depth; QMatrix4x4 view; int w = 0, h = 0; };

struct Painter {
    GL* gl = nullptr;
    QOpenGLShaderProgram block, deep, wet, air, small, last;
    GLuint empty = 0, vao = 0, vbo = 0, ibo = 0, wetVao = 0, wetVbo = 0, blocks = 0, airTex = 0;
    int layerSize = 16, layerCount = 0;
    std::vector<int> layers;            // first layer of each texture
    Target sunMap, scene, mirror, half, glow[3];
    QMatrix4x4 sunView;
    std::vector<Piece> pieces; int wetCount = 0;
    int W = 0, H = 0;
    float exposure = 1.0f, thick = .020f, lake = 11.89f; bool fog = true, bloom = true, reflect = true, cold = true; int taps = 8, steps = 20;
    KeySlot slot[2];
    int drawn = 0;

    static void build(QOpenGLShaderProgram& p, const char* v, const char* f) {
        if (!p.addShaderFromSourceCode(QOpenGLShader::Vertex, v) || !p.addShaderFromSourceCode(QOpenGLShader::Fragment, f) || !p.link()) qFatal("shader: %s", qPrintable(p.log()));
    }
    void start(GL* with) {
        gl = with;
        build(block, kBlockVs, kBlockFs); build(deep, kBlockVs, kDepthFs); build(wet, kBlockVs, kWaterFs);
        build(air, kScreenVs, kAirFs); build(small, kScreenVs, kSmallFs); build(last, kScreenVs, kLastFs);
        gl->glGenVertexArrays(1, &empty);
    }
    void resize(int w, int h) {
        W = w; H = h;
        scene.make(gl, w, h, GL_RGBA16F, true); half.make(gl, w / 2, h / 2, GL_RGBA16F, false); mirror.make(gl, w / 2, h / 2, GL_R11F_G11F_B10F, true);
        for (int i = 0; i < 3; ++i) glow[i].make(gl, w >> (i + 2), h >> (i + 2), GL_R11F_G11F_B10F, false);
    }
    // All textures as layers of one size. 64 is enough for a flight, 128 for looking at packs.
    void textures(const Assets& a, int most) {
        layers.clear(); layerCount = 0; layerSize = 16;
        for (const Texture& t : a.textures) { layers.push_back(layerCount++); layerSize = std::max(layerSize, std::min(most, t.image.width())); }
        int size = 16; while (size < layerSize) size *= 2; layerSize = size;
        const int levels = int(std::log2(layerSize)) + 1;
        if (!blocks) gl->glGenTextures(1, &blocks);
        gl->glBindTexture(GL_TEXTURE_2D_ARRAY, blocks);
        for (int l = 0; l < levels; ++l) gl->glTexImage3D(GL_TEXTURE_2D_ARRAY, l, GL_SRGB8_ALPHA8, layerSize >> l, layerSize >> l, layerCount, 0, GL_RGBA, GL_UNSIGNED_BYTE, nullptr);
        for (size_t i = 0; i < a.textures.size(); ++i) frame(a, int(i), 0);
        gl->glGenerateMipmap(GL_TEXTURE_2D_ARRAY);
        gl->glTexParameteri(GL_TEXTURE_2D_ARRAY, GL_TEXTURE_MIN_FILTER, GL_NEAREST_MIPMAP_LINEAR);
        gl->glTexParameteri(GL_TEXTURE_2D_ARRAY, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
        gl->glTexParameterf(GL_TEXTURE_2D_ARRAY, 0x84FE, 8.f);
    }
    void frame(const Assets& a, int i, int tick, bool mips = false) {
        const Texture& t = a.textures[size_t(i)];
        const int count = int(t.frames.size()), f = tick / t.ticks % count;
        QImage one = t.image.copy(0, t.frames[size_t(f)] * t.tall, t.image.width(), std::min(t.tall, t.image.height()));
        if (t.blend && count > 1) {
            const float share = float(tick % t.ticks) / float(t.ticks);
            const QImage two = t.image.copy(0, t.frames[size_t((f + 1) % count)] * t.tall, t.image.width(), t.tall);
            for (int y = 0; y < one.height(); ++y) { uchar* o = one.scanLine(y); const uchar* n = two.constScanLine(y); for (int x = 0; x < one.width() * 4; ++x) o[x] = uchar(o[x] + (n[x] - o[x]) * share); }
        }
        if (one.width() != layerSize || one.height() != layerSize) one = one.scaled(layerSize, layerSize, Qt::IgnoreAspectRatio, one.width() > layerSize ? Qt::SmoothTransformation : Qt::FastTransformation).convertToFormat(QImage::Format_RGBA8888);
        gl->glBindTexture(GL_TEXTURE_2D_ARRAY, blocks);
        gl->glTexSubImage3D(GL_TEXTURE_2D_ARRAY, 0, 0, 0, layers[size_t(i)], layerSize, layerSize, 1, GL_RGBA, GL_UNSIGNED_BYTE, one.constBits());
        if (mips) gl->glGenerateMipmap(GL_TEXTURE_2D_ARRAY);
    }
    void attributes() {
        const int s = sizeof(Vertex); auto o = [](size_t n) { return reinterpret_cast<const void*>(n); };
        for (GLuint i = 0; i < 6; ++i) gl->glEnableVertexAttribArray(i);
        gl->glVertexAttribPointer(0, 3, GL_FLOAT, GL_FALSE, s, o(0));
        gl->glVertexAttribPointer(1, 2, GL_UNSIGNED_SHORT, GL_TRUE, s, o(12));
        gl->glVertexAttribIPointer(2, 1, GL_UNSIGNED_SHORT, s, o(16));
        gl->glVertexAttribIPointer(3, 2, GL_UNSIGNED_BYTE, s, o(18));
        gl->glVertexAttribPointer(4, 4, GL_UNSIGNED_BYTE, GL_TRUE, s, o(20));
        gl->glVertexAttribPointer(5, 4, GL_UNSIGNED_BYTE, GL_TRUE, s, o(24));
    }
    void load(const Mesh& m) {
        pieces = m.pieces; wetCount = int(m.water.size());
        const size_t quads = std::max(m.solid.size(), m.water.size()) / 4;
        std::vector<quint32> index(quads * 6);
        for (size_t q = 0; q < quads; ++q) { const quint32 b = quint32(q * 4); const quint32 six[6] = {b, b + 3, b + 2, b, b + 2, b + 1}; std::copy(six, six + 6, &index[q * 6]); }
        if (!vao) { gl->glGenVertexArrays(1, &vao); gl->glGenBuffers(1, &vbo); gl->glGenBuffers(1, &ibo); gl->glGenVertexArrays(1, &wetVao); gl->glGenBuffers(1, &wetVbo); }
        gl->glBindVertexArray(vao); gl->glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, ibo); gl->glBufferData(GL_ELEMENT_ARRAY_BUFFER, qsizetype(index.size() * 4), index.data(), GL_STATIC_DRAW);
        gl->glBindBuffer(GL_ARRAY_BUFFER, vbo); gl->glBufferData(GL_ARRAY_BUFFER, qsizetype(m.solid.size() * sizeof(Vertex)), m.solid.data(), GL_STATIC_DRAW); attributes();
        gl->glBindVertexArray(wetVao); gl->glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, ibo);
        gl->glBindBuffer(GL_ARRAY_BUFFER, wetVbo); gl->glBufferData(GL_ARRAY_BUFFER, qsizetype(m.water.size() * sizeof(Vertex)), m.water.data(), GL_STATIC_DRAW); attributes();
        gl->glBindVertexArray(0);
    }
    void loadAir(const Light& l) {
        if (!airTex) gl->glGenTextures(1, &airTex);
        gl->glBindTexture(GL_TEXTURE_3D, airTex);
        // y and z lie swapped in the file: x, z, y
        gl->glTexImage3D(GL_TEXTURE_3D, 0, GL_RGBA8, l.ax, l.az, l.ay, 0, GL_RGBA, GL_UNSIGNED_BYTE, l.air.data());
        for (GLenum p : {GL_TEXTURE_MIN_FILTER, GL_TEXTURE_MAG_FILTER}) gl->glTexParameteri(GL_TEXTURE_3D, p, GL_LINEAR);
        for (GLenum p : {GL_TEXTURE_WRAP_S, GL_TEXTURE_WRAP_T, GL_TEXTURE_WRAP_R}) gl->glTexParameteri(GL_TEXTURE_3D, p, GL_CLAMP_TO_EDGE);
    }
    void parts(const QMatrix4x4& view, bool all = false) {
        gl->glBindVertexArray(vao);
        QVector4D plane[6];
        for (int i = 0; i < 6; ++i) plane[i] = view.row(3) + view.row(i / 2) * (i % 2 ? -1.f : 1.f);
        int from = -1, to = 0;
        auto flush = [&] { if (from >= 0) { gl->glDrawElements(GL_TRIANGLES, (to - from) / 4 * 6, GL_UNSIGNED_INT, reinterpret_cast<const void*>(size_t(from) / 4 * 6 * 4)); drawn += (to - from) / 4; } from = -1; };
        for (const Piece& p : pieces) {
            bool seen = true;
            if (!all) for (const QVector4D& q : plane) seen &= q.x() * (q.x() > 0 ? p.high.x() : p.low.x()) + q.y() * (q.y() > 0 ? p.high.y() : p.low.y()) + q.z() * (q.z() > 0 ? p.high.z() : p.low.z()) + q.w() > 0;
            if (!seen) { flush(); continue; }
            if (from < 0) from = p.first;
            to = p.first + p.count;
        }
        flush();
    }
    void bind(int unit, GLenum kind, GLuint texture) { gl->glActiveTexture(GLenum(GL_TEXTURE0 + unit)); gl->glBindTexture(kind, texture); }

    // Once: the sun never moves.
    void shadows(const World& w, int size) {
        if (!sunMap.frame) sunMap.make(gl, size, size, 0, true, true, true);
        QMatrix4x4 look; const QVector3D middle(w.X / 2.f, w.Y / 2.f, w.Z / 2.f); look.lookAt(middle + w.sun * 300, middle, QVector3D(0, 1, 0));
        QVector3D low(1e9f, 1e9f, 1e9f), high = -low;
        for (const Piece& p : pieces) for (int k = 0; k < 8; ++k) { const QVector3D c = look.map(QVector3D(k & 1 ? p.high.x() : p.low.x(), k & 2 ? p.high.y() : p.low.y(), k & 4 ? p.high.z() : p.low.z())); for (int i = 0; i < 3; ++i) { low[i] = std::min(low[i], c[i]); high[i] = std::max(high[i], c[i]); } }
        QMatrix4x4 box; box.ortho(low.x(), high.x(), low.y(), high.y(), -high.z() - 1, -low.z() + 1);
        sunView = box * look;
        depthOnly(sunMap, sunView);
    }
    void depthOnly(const Target& to, const QMatrix4x4& view) {
        to.use(gl); gl->glEnable(GL_DEPTH_TEST); gl->glDepthMask(GL_TRUE); gl->glClear(GL_DEPTH_BUFFER_BIT); gl->glDisable(GL_CULL_FACE);
        gl->glEnable(GL_POLYGON_OFFSET_FILL); gl->glPolygonOffset(1.5f, 3.f);
        deep.bind(); deep.setUniformValue("view", view); deep.setUniformValue("sunView", sunView); deep.setUniformValue("flipAt", 0.f); deep.setUniformValue("blocks", 0);
        bind(0, GL_TEXTURE_2D_ARRAY, blocks); parts(view, false);
        gl->glDisable(GL_POLYGON_OFFSET_FILL);
    }

    // A picture made by the game with shaders, to be laid over the blocks.
    void put(int which, int number, const Pose& pose, const QImage& image) {
        KeySlot& s = slot[which];
        s.key = number; s.view = viewOf(pose, float(image.width()) / float(image.height()));
        gl->glActiveTexture(GL_TEXTURE0);
        if (!s.color) gl->glGenTextures(1, &s.color);
        gl->glBindTexture(GL_TEXTURE_2D, s.color);
        gl->glPixelStorei(GL_UNPACK_ALIGNMENT, 4);
        if (s.w != image.width()) gl->glTexImage2D(GL_TEXTURE_2D, 0, GL_RGB8, image.width(), image.height(), 0, GL_BGRA, GL_UNSIGNED_BYTE, image.constBits());
        else gl->glTexSubImage2D(GL_TEXTURE_2D, 0, 0, 0, image.width(), image.height(), GL_BGRA, GL_UNSIGNED_BYTE, image.constBits());
        s.w = image.width();
        for (GLenum p : {GL_TEXTURE_MIN_FILTER, GL_TEXTURE_MAG_FILTER}) gl->glTexParameteri(GL_TEXTURE_2D, p, GL_LINEAR);
        for (GLenum p : {GL_TEXTURE_WRAP_S, GL_TEXTURE_WRAP_T}) gl->glTexParameteri(GL_TEXTURE_2D, p, GL_CLAMP_TO_EDGE);
        if (!s.depth.frame) s.depth.make(gl, 1600, 900, 0, true, true, true);
        depthOnly(s.depth, s.view);
    }

    void draw(const World& w, const Pose& pose, const Pose& was, GLuint to, float time, float blur, float keyShare = -1) {
        const float shape = float(W) / float(H);
        const QMatrix4x4 view = viewOf(pose, shape), before = viewOf(was, shape);
        const bool pictures = keyShare >= 0;
        drawn = 0;
        auto blocksPass = [&](const QMatrix4x4& v, float flip) {
            block.bind(); block.setUniformValue("view", v); block.setUniformValue("sunView", sunView); block.setUniformValue("flipAt", flip);
            block.setUniformValue("blocks", 0); block.setUniformValue("sunMap", 1); block.setUniformValue("sun", w.sun); block.setUniformValue("sunColor", w.sunColor); block.setUniformValue("exposure", exposure);
            block.setUniformValue("keys", pictures ? 2 : 0);
            const GLint color[2] = {2, 3}, depth[2] = {4, 5};
            block.setUniformValueArray("keyColor", color, 2); block.setUniformValueArray("keyDepth", depth, 2);
            if (pictures) { const QMatrix4x4 k[2] = {slot[0].view, slot[1].view}; block.setUniformValueArray("keyView", k, 2); block.setUniformValue("keyShare", keyShare); for (int i = 0; i < 2; ++i) { bind(2 + i, GL_TEXTURE_2D, slot[i].color); bind(4 + i, GL_TEXTURE_2D, slot[i].depth.depth); } }
            bind(0, GL_TEXTURE_2D_ARRAY, blocks); bind(1, GL_TEXTURE_2D, sunMap.depth);
            parts(v);
        };
        gl->glEnable(GL_DEPTH_TEST); gl->glDepthFunc(GL_LEQUAL); gl->glDepthMask(GL_TRUE); gl->glDisable(GL_BLEND); gl->glClearColor(0, 0, 0, 1);
        const bool mirrored = !pictures && reflect && wetCount && pose.eye.x() > 186;
        if (mirrored) {
            Pose p = pose; QMatrix4x4 flip; flip.translate(0, 2 * lake, 0); flip.scale(1, -1, 1);
            const QMatrix4x4 v = viewOf(p, shape) * flip;
            mirror.use(gl); gl->glClearColor(.10f, .22f, .42f, 1); gl->glClear(GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT); gl->glEnable(0x3000 /* GL_CLIP_DISTANCE0 */);
            // seen from below the lake, so what is below it stays out
            blocksPass(v, lake + .02f);
            gl->glDisable(0x3000); gl->glClearColor(0, 0, 0, 1);
        }
        scene.use(gl); gl->glClear(GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT);
        blocksPass(view, 0);
        if (wetCount && !pictures) {
            gl->glEnable(GL_BLEND); gl->glBlendFuncSeparate(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA, GL_ZERO, GL_ONE);
            wet.bind(); wet.setUniformValue("view", view); wet.setUniformValue("sunView", sunView); wet.setUniformValue("flipAt", 0.f); wet.setUniformValue("mirror", 0); wet.setUniformValue("sunMap", 1); wet.setUniformValue("eye", pose.eye); wet.setUniformValue("sunColor", w.sunColor);
            wet.setUniformValue("size", QVector2D(float(W), float(H))); wet.setUniformValue("time", time); wet.setUniformValue("lake", mirrored ? lake : -99.f);
            bind(0, GL_TEXTURE_2D, mirror.color); bind(1, GL_TEXTURE_2D, sunMap.depth);
            gl->glBindVertexArray(wetVao); gl->glDrawElements(GL_TRIANGLES, wetCount / 4 * 6, GL_UNSIGNED_INT, nullptr);
            gl->glDisable(GL_BLEND);
        } else if (wetCount && pictures) {      // the pictures hold the water already
            gl->glBindVertexArray(wetVao); block.bind(); block.setUniformValue("view", view); gl->glDrawElements(GL_TRIANGLES, wetCount / 4 * 6, GL_UNSIGNED_INT, nullptr);
        }
        gl->glDisable(GL_DEPTH_TEST); gl->glBindVertexArray(empty);
        const QMatrix4x4 un = view.inverted();
        if (!pictures && fog) {
            half.use(gl); air.bind(); air.setUniformValue("depth", 0); air.setUniformValue("air", 1); air.setUniformValue("unview", un); air.setUniformValue("eye", pose.eye); air.setUniformValue("sun", w.sun); air.setUniformValue("sunColor", w.sunColor);
            air.setUniformValue("box", QVector3D(float(w.X), float(w.Z), float(w.Y))); air.setUniformValue("thick", thick); air.setUniformValue("steps", steps);
            bind(0, GL_TEXTURE_2D, scene.depth); bind(1, GL_TEXTURE_3D, airTex); gl->glDrawArrays(GL_TRIANGLES, 0, 3);
        }
        if (!pictures && bloom) {
            small.bind(); small.setUniformValue("from", 0);
            for (int i = 0; i < 3; ++i) {
                glow[i].use(gl); small.setUniformValue("cut", i ? 0.f : 1.0f);
                const Target& f = i ? glow[i - 1] : scene; small.setUniformValue("px", QVector2D(1.f / f.w, 1.f / f.h));
                bind(0, GL_TEXTURE_2D, f.color); gl->glDrawArrays(GL_TRIANGLES, 0, 3);
            }
        }
        gl->glBindFramebuffer(GL_FRAMEBUFFER, to); gl->glViewport(0, 0, W, H);
        last.bind(); const char* names[] = {"scene", "depth", "air", "glow0", "glow1", "glow2"}; const GLuint tex[] = {scene.color, scene.depth, half.color, glow[0].color, glow[1].color, glow[2].color};
        for (int i = 0; i < 6; ++i) { last.setUniformValue(names[i], i); bind(i, GL_TEXTURE_2D, tex[i]); }
        last.setUniformValue("unview", un); last.setUniformValue("before", before); last.setUniformValue("size", QVector2D(float(W), float(H))); last.setUniformValue("exposure", exposure); last.setUniformValue("blur", blur); last.setUniformValue("fog", fog ? 1.f : 0.f);
        last.setUniformValue("cold", cold ? 1.f : 0.f); last.setUniformValue("skyLow", cold ? QVector3D(.34f, .84f, 1.5f) : QVector3D(.62f, .80f, 1.05f)); last.setUniformValue("skyHigh", cold ? QVector3D(.20f, .45f, 1.1f) : QVector3D(.22f, .42f, .85f)); last.setUniformValue("sun", w.sun); last.setUniformValue("eye", pose.eye); last.setUniformValue("taps", taps); last.setUniformValue("pictures", pictures ? 1 : 0);
        last.setUniformValue("key", 6); if (pictures) { last.setUniformValue("keyView", slot[1].view); bind(6, GL_TEXTURE_2D, slot[1].color); last.setUniformValue("keyView0", slot[0].view); bind(7, GL_TEXTURE_2D, slot[0].color); }
        last.setUniformValue("key0", 7);
        gl->glDrawArrays(GL_TRIANGLES, 0, 3);
    }
};
