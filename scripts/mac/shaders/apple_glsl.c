// apple_glsl FOLDER...: do the finished shaders of OptiFine (-Dshaders.debug.save=true writes them to shaderpacks/debug) compile and link with Apple's OpenGL 2.1,
// the one 1.8.9 gets? Without a window. clang -framework OpenGL apple_glsl.c -o apple_glsl
#define GL_SILENCE_DEPRECATION
#include <OpenGL/OpenGL.h>
#include <OpenGL/gl.h>
#include <ftw.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
static int good, bad;
static GLuint one(const char *path, GLenum kind) {
    FILE *f = fopen(path, "rb"); if (!f) return 0;
    fseek(f, 0, SEEK_END); long n = ftell(f); rewind(f); char *text = calloc(n + 1, 1); fread(text, 1, n, f); fclose(f);
    GLuint s = glCreateShader(kind); GLint ok; glShaderSource(s, 1, (const char **)&text, NULL); glCompileShader(s); glGetShaderiv(s, GL_COMPILE_STATUS, &ok); free(text);
    if (!ok) { char log[1500] = ""; glGetShaderInfoLog(s, sizeof log, NULL, log); printf("COMPILE %s\n%s\n", path, log); }
    return ok ? s : 0;
}
static int each(const char *path, const struct stat *st, int type, struct FTW *w) {
    size_t n = strlen(path); if (type != FTW_F || n < 4 || strcmp(path + n - 4, ".fsh")) return 0;
    char other[2048]; snprintf(other, sizeof other, "%.*s.vsh", (int)n - 4, path);
    GLuint f = one(path, GL_FRAGMENT_SHADER), v = one(other, GL_VERTEX_SHADER); GLint ok = 0;
    if (f && v) {
        GLuint p = glCreateProgram(); glAttachShader(p, f); glAttachShader(p, v); glLinkProgram(p); glGetProgramiv(p, GL_LINK_STATUS, &ok);
        if (!ok) { char log[1500] = ""; glGetProgramInfoLog(p, sizeof log, NULL, log); printf("LINK %s\n%s\n", path, log); }
        glDeleteProgram(p);
    }
    if (f) glDeleteShader(f); if (v) glDeleteShader(v);
    if (ok) good++; else bad++;
    return 0;
}
int main(int c, char **a) {
    CGLPixelFormatAttribute want[] = {kCGLPFAAccelerated, kCGLPFAColorSize, 24, 0}; CGLPixelFormatObj format; GLint n; CGLContextObj context;
    if (CGLChoosePixelFormat(want, &format, &n) || CGLCreateContext(format, NULL, &context)) return 2;
    CGLSetCurrentContext(context); printf("%s\n", glGetString(GL_VERSION));
    for (int i = 1; i < c; i++) { good = bad = 0; nftw(a[i], each, 32, FTW_PHYS); printf("%s: %d work, %d do not\n", a[i], good, bad); }
    return 0;
}
