#pragma once
#include <map>
#include <string>
#include <vector>

/** GLSL 1.10 and 1.20, as Minecraft, Lunar and our own mods write it, into Metal's language. Each shader becomes a struct: its globals are members, so its functions need no change. */
namespace glsl {
struct Input { std::string name, type; int location=-1; };
struct Uniform { std::string name, type; int count=1, offset=0, size=0; std::vector<float> first; };
struct Program {
    std::string error, source;
    std::vector<Input> attributes;
    std::vector<Uniform> uniforms, samplers;
    int bytes=16, outputs=1;
    bool depth=false, place=false;
    /** The sampler that is only read at the pixel being drawn, when the corners fill the target; -1 for none. Its picture may still lie in the tile. */
    int own=-1;
};
Program link(const std::string& vertex,const std::string& fragment,const std::map<std::string,int>& places);
}
