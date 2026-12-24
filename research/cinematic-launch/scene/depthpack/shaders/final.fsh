#version 330 compatibility
// Not a look: the distance along the view, as 24 bits in red, green and blue. 1.0 is 512 blocks.
uniform sampler2D depthtex0;
uniform mat4 gbufferProjectionInverse;
in vec2 uv;
void main() {
    vec4 v = gbufferProjectionInverse * vec4(vec3(uv, texture(depthtex0, uv).r) * 2.0 - 1.0, 1.0);
    float z = clamp(-v.z / v.w / 512.0, 0.0, 0.999999) * 16777215.0;
    gl_FragData[0] = vec4(floor(z / 65536.0), floor(mod(z, 65536.0) / 256.0), floor(mod(z, 256.0)), 255.0) / 255.0;
}
