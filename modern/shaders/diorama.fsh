//#if MC >= 12111
#version 330
//#else
#version 150
//#endif
//#if MC >= 260300
#extension GL_ARB_separate_shader_objects : require
//#endif

// The angled map. build.py puts weave-mods/optimal-zone's diorama.glsl, which 1.8.9 uses as well, where it is named below.
// It is drawn with Minecraft's own vertex shader for textured shapes in the interface.

uniform sampler2D Sampler0; // columns
uniform sampler2D Sampler1; // what is under them, two texels each
//#if MC >= 12105
uniform sampler2D Sampler2; // this frame's numbers
//#else
uniform vec4 Look0; // this frame's numbers, see TerrainCache.look
uniform vec4 Look1;
uniform vec4 Look2;
//#endif

//#if MC >= 260300
layout(location = 0) in vec2 texCoord0; // in texels of the ring
layout(location = 1) in vec4 vertexColor;

layout(location = 0) out vec4 fragColor;
//#else
in vec2 texCoord0; // in texels of the ring
in vec4 vertexColor;

out vec4 fragColor;
//#endif

ivec2 ringAt(vec2 cell) {
    return ivec2(mod(cell, 256.0));
}

vec4 columnAt(vec2 cell) {
    return texelFetch(Sampler0, ringAt(cell), 0);
}

vec4 spanAt(vec2 cell) {
    ivec2 at = ringAt(cell);
    return texelFetch(Sampler1, ivec2(at.x * 2, at.y), 0);
}

vec4 sideAt(vec2 cell) {
    ivec2 at = ringAt(cell);
    return texelFetch(Sampler1, ivec2(at.x * 2 + 1, at.y), 0);
}

//#shared

//#if MC >= 12105
// A number from -32768 to 32768, in steps of 1/65536: two bytes before the point and two after it.
float number(int index) {
    vec4 part = floor(texelFetch(Sampler2, ivec2(index, 0), 0) * 255.0 + 0.5);
    return part.r * 256.0 + part.g - 32768.0 + (part.b * 256.0 + part.a) / 65536.0;
}

void main() {
    // The turn and the slope are small, so they come enlarged.
    vec2 towardCamera = vec2(number(0), number(1)) / 4096.0;
    vec4 elevation = vec4(number(2), number(3) / 4096.0, number(4), number(5));
    fragColor = diorama(texCoord0, towardCamera, elevation, vec3(number(6), number(7), number(8)), vec3(number(9), number(10), number(11))) * vertexColor;
}
//#else
void main() {
    fragColor = diorama(texCoord0, Look0.xy, vec4(Look0.zw, Look1.xy), vec3(Look1.zw, Look2.x), Look2.yzw) * vertexColor;
}
//#endif
