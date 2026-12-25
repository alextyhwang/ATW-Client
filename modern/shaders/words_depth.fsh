#version 330
//#if MC >= 260100
#extension GL_ARB_separate_shader_objects : require
//#endif

// Everything, the solid world alone, and everything before the hand. Where the first and the last differ, there is the hand.
uniform sampler2D Sampler0;
uniform sampler2D Sampler1;
uniform sampler2D Sampler2;

//#if MC >= 260100
layout(location = 0) in vec2 texCoord;
//#else
in vec2 texCoord;
out vec4 fragColor;
//#endif

void main() {
    //#if MC < 260100
    fragColor = vec4(0.0);
    //#endif
    float all = texture(Sampler0, texCoord).r;
    gl_FragDepth = all != texture(Sampler2, texCoord).r ? all : texture(Sampler1, texCoord).r;
}
