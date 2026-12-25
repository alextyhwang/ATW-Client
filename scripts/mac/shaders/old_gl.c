// old_gl apple|wmgl OUT.ppm: a scene in the OpenGL 1.8.9 uses (display lists, glBegin, light, fog, alpha test, GLSL 1.20), into memory. No window.
// clang -IWineMetalGL/include -framework OpenGL old_gl.c -o old_gl; old_gl wmgl OUT.ppm libwinemetalgl.dylib
#define GL_SILENCE_DEPRECATION
#include <OpenGL/OpenGL.h>
#include <OpenGL/gl.h>
#include <OpenGL/glext.h>
#include <dlfcn.h>
#include <math.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <time.h>
#include "winemetalgl/driver.h"
static void *lib; static void *(*wproc)(const char *); static void *get(const char *n) { void *p = wproc ? wproc(n) : dlsym(lib, n); if (!p) { printf("missing %s\n", n); exit(2); } return p; }
#define F(name) __typeof__(&name) p_##name = (__typeof__(&name))get(#name)
static double now(void) { struct timespec t; clock_gettime(CLOCK_MONOTONIC, &t); return t.tv_sec * 1e3 + t.tv_nsec / 1e6; }
int main(int c, char **a) {
    int wm = !strcmp(a[1], "wmgl"), W = 640, H = 360;
    if (wm) { lib = dlopen(a[3], RTLD_NOW); if (!lib) { puts(dlerror()); return 1; }
#define D(r, n, ...) r (*n)(__VA_ARGS__) = (r (*)(__VA_ARGS__))dlsym(lib, #n)
        D(int, wmgl_initialize, unsigned); D(wmgl_context *, wmgl_context_create, int, wmgl_context *, const int *, int *); D(wmgl_surface *, wmgl_surface_create_pbuffer, int, int, int); D(int, wmgl_make_current, wmgl_context *, wmgl_surface *, wmgl_surface *);
        wproc = (void *(*)(const char *))dlsym(lib, "wmgl_get_proc_address"); int e = 0; if (wmgl_initialize(WMGL_DRIVER_ABI_VERSION)) return 1;
        wmgl_context *x = wmgl_context_create(1, NULL, NULL, &e); wmgl_surface *s = wmgl_surface_create_pbuffer(1, W, H); if (!x || !s) { printf("no context %d\n", e); return 1; } wmgl_make_current(x, s, s);
    } else { lib = dlopen("/System/Library/Frameworks/OpenGL.framework/OpenGL", RTLD_NOW); CGLPixelFormatAttribute at[] = {kCGLPFAAccelerated, kCGLPFAColorSize, 24, kCGLPFADepthSize, 24, kCGLPFAAllowOfflineRenderers, 0}; CGLPixelFormatObj f; GLint n; CGLChoosePixelFormat(at, &f, &n); CGLContextObj x; if (CGLCreateContext(f, NULL, &x)) return 1; CGLSetCurrentContext(x); }
    F(glGetString); F(glGenFramebuffersEXT); F(glBindFramebufferEXT); F(glGenTextures); F(glBindTexture); F(glTexImage2D); F(glTexParameteri); F(glFramebufferTexture2DEXT); F(glGenRenderbuffersEXT); F(glBindRenderbufferEXT); F(glRenderbufferStorageEXT); F(glFramebufferRenderbufferEXT); F(glCheckFramebufferStatusEXT);
    F(glViewport); F(glClearColor); F(glClear); F(glMatrixMode); F(glLoadIdentity); F(glFrustum); F(glTranslatef); F(glRotatef); F(glPushMatrix); F(glPopMatrix); F(glEnable); F(glDisable); F(glLightfv); F(glColorMaterial); F(glFogi); F(glFogf); F(glFogfv); F(glAlphaFunc); F(glGenLists); F(glNewList); F(glEndList); F(glCallList); F(glBegin); F(glEnd); F(glVertex3f); F(glNormal3f); F(glTexCoord2f); F(glColor4f); F(glFinish); F(glReadPixels); F(glGetError);
    F(glCreateShader); F(glShaderSource); F(glCompileShader); F(glGetShaderiv); F(glCreateProgram); F(glAttachShader); F(glLinkProgram); F(glGetProgramiv); F(glUseProgram); F(glPixelStorei);
    GLuint fb, t, d, tex; p_glGenFramebuffersEXT(1, &fb); p_glBindFramebufferEXT(GL_FRAMEBUFFER_EXT, fb); p_glGenTextures(1, &t); p_glBindTexture(GL_TEXTURE_2D, t); p_glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST); p_glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, W, H, 0, GL_RGBA, GL_UNSIGNED_BYTE, NULL);
    p_glFramebufferTexture2DEXT(GL_FRAMEBUFFER_EXT, GL_COLOR_ATTACHMENT0_EXT, GL_TEXTURE_2D, t, 0); p_glGenRenderbuffersEXT(1, &d); p_glBindRenderbufferEXT(GL_RENDERBUFFER_EXT, d); p_glRenderbufferStorageEXT(GL_RENDERBUFFER_EXT, GL_DEPTH_COMPONENT24, W, H); p_glFramebufferRenderbufferEXT(GL_FRAMEBUFFER_EXT, GL_DEPTH_ATTACHMENT_EXT, GL_RENDERBUFFER_EXT, d);
    int fbo = p_glCheckFramebufferStatusEXT(GL_FRAMEBUFFER_EXT) == GL_FRAMEBUFFER_COMPLETE_EXT;
    unsigned char px[16 * 16 * 4]; for (int i = 0; i < 256; i++) { int on = ((i % 16) / 4 + i / 64) % 2; px[i * 4] = on ? 230 : 120; px[i * 4 + 1] = 190; px[i * 4 + 2] = on ? 90 : 160; px[i * 4 + 3] = (i % 16 > 5 && i % 16 < 10 && i / 16 > 5 && i / 16 < 10) ? 0 : 255; }
    p_glGenTextures(1, &tex); p_glBindTexture(GL_TEXTURE_2D, tex); p_glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST); p_glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST); p_glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, 16, 16, 0, GL_RGBA, GL_UNSIGNED_BYTE, px);
    const char *vs = "#version 120\nvarying vec2 uv; varying float f; void main(){ gl_Position = ftransform(); uv = gl_MultiTexCoord0.st; f = gl_NormalMatrix[2].z; gl_FrontColor = gl_Color; }", *fs = "#version 120\nuniform sampler2D s; varying vec2 uv; varying float f; void main(){ gl_FragData[0] = vec4(texture2D(s, uv).bgr * gl_Color.rgb * (0.6 + 0.4 * abs(f)), 1.0); }";
    GLuint v = p_glCreateShader(GL_VERTEX_SHADER), g = p_glCreateShader(GL_FRAGMENT_SHADER), pr = p_glCreateProgram(); GLint ok; p_glShaderSource(v, 1, &vs, NULL); p_glCompileShader(v); p_glShaderSource(g, 1, &fs, NULL); p_glCompileShader(g); p_glAttachShader(pr, v); p_glAttachShader(pr, g); p_glLinkProgram(pr); p_glGetProgramiv(pr, GL_LINK_STATUS, &ok);
    GLuint box = p_glGenLists(1); p_glNewList(box, GL_COMPILE); p_glBegin(GL_QUADS); static const float N[6][3] = {{0,0,1},{0,0,-1},{1,0,0},{-1,0,0},{0,1,0},{0,-1,0}};
    for (int f = 0; f < 6; f++) { float *n = (float *)N[f], u[3] = {n[1], n[2], n[0]}, w[3] = {n[1]*u[2]-n[2]*u[1], n[2]*u[0]-n[0]*u[2], n[0]*u[1]-n[1]*u[0]}; p_glNormal3f(n[0], n[1], n[2]); for (int k = 0; k < 4; k++) { float s = k == 1 || k == 2 ? 1 : -1, q = k > 1 ? 1 : -1; p_glTexCoord2f(s > 0, q > 0); p_glVertex3f((n[0]+u[0]*s+w[0]*q)*.4f, (n[1]+u[1]*s+w[1]*q)*.4f, (n[2]+u[2]*s+w[2]*q)*.4f); } } p_glEnd(); p_glEndList();
    float pos[] = {.4f, 1, .6f, 0}, fog[] = {.6f, .75f, .9f, 1}; double cpu = 0, all = 0;
    for (int frame = 0; frame < 120; frame++) { double t0 = now(); p_glViewport(0, 0, W, H); p_glClearColor(fog[0], fog[1], fog[2], 1); p_glClear(GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT); p_glMatrixMode(GL_PROJECTION); p_glLoadIdentity(); p_glFrustum(-.16, .16, -.09, .09, .1, 100); p_glMatrixMode(GL_MODELVIEW); p_glLoadIdentity(); p_glRotatef(20, 1, 0, 0); p_glTranslatef(0, -5, -12);
        p_glEnable(GL_DEPTH_TEST); p_glEnable(GL_TEXTURE_2D); p_glEnable(GL_LIGHTING); p_glEnable(GL_LIGHT0); p_glLightfv(GL_LIGHT0, GL_POSITION, pos); p_glEnable(GL_COLOR_MATERIAL); p_glColorMaterial(GL_FRONT_AND_BACK, GL_AMBIENT_AND_DIFFUSE); p_glEnable(GL_FOG); p_glFogi(GL_FOG_MODE, GL_LINEAR); p_glFogf(GL_FOG_START, 10); p_glFogf(GL_FOG_END, 45); p_glFogfv(GL_FOG_COLOR, fog); p_glEnable(GL_ALPHA_TEST); p_glAlphaFunc(GL_GREATER, .1f);
        for (int i = 0; i < 2000; i++) { p_glPushMatrix(); p_glTranslatef((i % 50) - 25, 0, -(i / 50)); p_glRotatef(i * 7, 0, 1, 0); p_glColor4f(.5f + (i % 3) * .25f, .8f, .6f + (i % 5) * .1f, 1); p_glUseProgram(i % 10 == 0 ? pr : 0); p_glCallList(box); p_glPopMatrix(); } p_glUseProgram(0);
        double t1 = now(); p_glFinish(); if (frame >= 40) { cpu += t1 - t0; all += now() - t0; } }
    unsigned char *o = malloc(W * H * 4); p_glPixelStorei(GL_PACK_ALIGNMENT, 1); p_glReadPixels(0, 0, W, H, GL_RGBA, GL_UNSIGNED_BYTE, o); FILE *f = fopen(a[2], "wb"); fprintf(f, "P6 %d %d 255\n", W, H); for (int y = H - 1; y >= 0; y--) for (int x = 0; x < W; x++) fwrite(o + (y * W + x) * 4, 1, 3, f); fclose(f);
    printf("%s: %s, framebuffer %d, GLSL 1.20 %d, error 0x%x, calls %.2f ms, whole frame %.2f ms for 2000 lists\n", a[1], p_glGetString(GL_VERSION), fbo, ok, p_glGetError(), cpu / 80, all / 80); return 0; }
