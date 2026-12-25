#include "glsl.h"
#include <regex>
#include <set>
#include <cstdlib>

namespace glsl {
namespace {
using std::string;
struct Name { string name; int count=0; string first; };
struct Part { string code; std::vector<std::pair<string,Name>> attributes,varyings,uniforms; };

string replace(const string& s,const char* what,const char* with) { return std::regex_replace(s,std::regex(what),with); }

string plain(const string& s) {
    string out; out.reserve(s.size());
    for (size_t i=0;i<s.size();++i) {
        if (s[i]=='/' && i+1<s.size() && s[i+1]=='/') { while (i<s.size() && s[i]!='\n') ++i; out+='\n'; }
        else if (s[i]=='/' && i+1<s.size() && s[i+1]=='*') { i+=2; while (i+1<s.size() && !(s[i]=='*' && s[i+1]=='/')) ++i; ++i; out+=' '; }
        else if (s[i]!='\r') out+=s[i];
    }
    return out;
}

/** Numbers behind #define, for the sizes of arrays. */
int number(const string& s,const std::map<string,string>& defined) {
    string at=s;
    for (int i=0;i<8;++i) { auto f=defined.find(at); if (f==defined.end()) break; at=f->second; }
    return std::atoi(at.c_str());
}

Part take(const string& source) {
    Part part;
    string s=plain(source), rest;
    std::map<string,string> defined;
    std::regex define(R"(^[ \t]*#[ \t]*define[ \t]+(\w+)[ \t]+(\S+)[ \t]*$)",std::regex::multiline);
    for (std::sregex_iterator i(s.begin(),s.end(),define),end;i!=end;++i) defined[(*i)[1]]=(*i)[2];
    s=replace(s,R"((^|\n)[ \t]*#[ \t]*(version|extension|line)[^\n]*)","\n");
    s=replace(s,R"(\binvariant\s+gl_Position\s*;)","");
    s=replace(s,R"(\binvariant\s+varying\b)","varying");
    s=replace(s,R"(\b(lowp|mediump|highp)\b)","");
    s=replace(s,R"(\bprecision\s+\w+\s*;)","");
    std::regex global(R"(\b(attribute|varying|uniform)\s+(\w+)\s+([^;]+);)");
    size_t last=0;
    for (std::sregex_iterator i(s.begin(),s.end(),global),end;i!=end;++i) {
        rest+=s.substr(last,i->position()-last); last=i->position()+i->length();
        string kind=(*i)[1],type=(*i)[2],names=(*i)[3];
        auto& to=kind=="attribute"?part.attributes:kind=="varying"?part.varyings:part.uniforms;
        int deep=0; string one; names+=',';
        for (char c:names) {
            if (c=='(') ++deep; if (c==')') --deep;
            if (c!=',' || deep) { one+=c; continue; }
            std::smatch m;
            if (std::regex_match(one,m,std::regex(R"(\s*(\w+)\s*(?:\[\s*(\w+)\s*\])?\s*(?:=\s*([\s\S]*))?)"))) to.push_back({type,{m[1],m[2].matched?number(m[2],defined):0,m[3]}});
            one.clear();
        }
    }
    rest+=s.substr(last);
    rest=replace(rest,R"(\b(inout|out)\s+(\w+)\s+(\w+))","thread $2& $3");
    rest=replace(rest,R"(([(,]\s*)in\s+)","$1");
    rest=replace(rest,R"(\bdiscard\b)","discard_fragment()");
    // Tables outside functions live in the program, not in each pixel.
    rest=replace(rest,R"((^|\n)[ \t]*const\s+(\w+)\s+(\w+)\s*=)","$1    const $2 $3 =");
    part.code=rest;
    return part;
}

string metal(const string& type) { return type=="bool"?"int":type; }
int width(const string& type) { return type=="mat4"?64:type=="mat3"?48:16; }
int parts(const string& type) { char c=type.back(); return type=="float"||type=="int"||type=="bool"?1:c-'0'; }
bool has(const string& s,const char* word) { return std::regex_search(s,std::regex(string("\\b")+word+"\\b")); }
} // namespace

const char* const HEAD=R"msl(#include <metal_stdlib>
using namespace metal;
typedef float2 vec2; typedef float3 vec3; typedef float4 vec4; typedef int2 ivec2; typedef int3 ivec3; typedef int4 ivec4; typedef bool2 bvec2; typedef bool3 bvec3; typedef bool4 bvec4;
typedef float2x2 mat2; typedef float3x3 mat3; typedef float4x4 mat4;
inline float mod(float a,float b) { return a-b*floor(a/b); }
#define ATW_MOD(T) inline T mod(T a,T b) { return a-b*floor(a/b); } inline T mod(T a,float b) { return a-b*floor(a/b); }
ATW_MOD(float2) ATW_MOD(float3) ATW_MOD(float4)
inline float atan(float y,float x) { return atan2(y,x); }
template<class T> inline T inversesqrt(T a) { return rsqrt(a); }
template<class T> inline T dFdx(T a) { return dfdx(a); }
template<class T> inline T dFdy(T a) { return dfdy(a); }
template<class T> inline auto greaterThan(T a,T b) { return a>b; }
template<class T> inline auto lessThan(T a,T b) { return a<b; }
template<class T> inline auto greaterThanEqual(T a,T b) { return a>=b; }
template<class T> inline auto lessThanEqual(T a,T b) { return a<=b; }
inline float4 wide(float4 a) { return a; } inline float4 wide(int4 a) { return float4(a); } inline float4 wide(uint4 a) { return float4(a); }
inline float4 wide(int2 a) { return float4(float2(a),0,1); } inline float4 wide(uint2 a) { return float4(float2(a),0,1); }
struct sampler2D { texture2d<float> t; sampler s; };
struct Tile { float4 c; };
struct Deep { depth2d<float> t; sampler s; };
struct FogState { float4 color; float density,start,end,scale; };
struct LightState { float4 ambient,diffuse,position; };
struct ModelState { float4 ambient; };
struct Builtin {
    float4x4 modelView,projection,both; float3x3 normal; float4x4 texture[2];
    LightState light[2]; ModelState model; FogState fog;
    float4 color,normalNow,uv[2],matAmbient,matDiffuse,line; float cutoff,rescale; float pad[2];
};
struct Fixed0 { float4 position [[attribute(16)]]; };
)msl";

Program link(const string& vertex,const string& fragment,const std::map<string,int>& places) {
    Program p;
    // Without a vertex shader the corners go the fixed way.
    Part v=take(vertex.empty()?"void main() { gl_Position = ftransform(); gl_TexCoord[0] = gl_TextureMatrix[0] * gl_MultiTexCoord0; gl_FrontColor = gl_Color; }":vertex),f=take(fragment);
    if (fragment.empty()) { p.error="no fragment shader"; return p; }
    string s=HEAD;
    // Uniforms of both shaders with one name are one.
    std::set<string> known;
    for (auto* part:{&v,&f}) for (auto& [type,n]:part->uniforms) if (known.insert(n.name).second) {
        Uniform u; u.name=n.name; u.type=type; u.count=n.count?n.count:1;
        if (type=="sampler2D") { p.samplers.push_back(u); continue; }
        if (type.rfind("sampler",0)==0) { p.error="sampler type "+type; return p; }
        if (n.count && type!="vec4" && type!="mat4" && type!="vec3") { p.error="array of "+type; return p; }
        u.offset=p.bytes==16 && p.uniforms.empty()?0:p.bytes; u.size=width(type)*u.count; p.bytes=u.offset+u.size;
        std::regex digits(R"([-+]?(?:\d+\.\d*|\.\d+|\b\d+\b)(?:[eE][-+]?\d+)?)");
        string first=std::regex_replace(n.first,std::regex(R"(\b\w*vec\d|\bmat\d)"),"");
        for (std::sregex_iterator i(first.begin(),first.end(),digits),end;i!=end;++i) u.first.push_back(std::strtof(i->str().c_str(),nullptr));
        if (u.first.size()==1 && parts(type)<=4 && type!="mat3" && type!="mat4") u.first.resize(parts(type),u.first[0]);
        p.uniforms.push_back(u);
    }
    s+="struct U {\n";
    for (auto& u:p.uniforms) s+="    alignas(16) "+metal(u.type)+" "+u.name+(u.count>1?"["+std::to_string(u.count)+"]":"")+";\n";
    s+=p.uniforms.empty()?"    float4 none;\n};\n":"};\n";
    // Attributes: asked places first, then the free ones.
    std::set<int> used;
    for (auto& [type,n]:v.attributes) { Input a{n.name,type,-1}; auto at=places.find(n.name); if (at!=places.end()) { a.location=at->second; used.insert(a.location); } p.attributes.push_back(a); }
    for (auto& a:p.attributes) if (a.location<0) { int at=0; while (used.count(at)) ++at; a.location=at; used.insert(at); }
    bool oldPosition=has(v.code,"gl_Vertex")||has(v.code,"ftransform"),oldColor=has(v.code,"gl_Color"),oldNormal=has(v.code,"gl_Normal"),oldUv=has(v.code,"gl_MultiTexCoord0"),oldLight=has(v.code,"gl_MultiTexCoord1");
    bool coords=has(v.code,"gl_TexCoord")||has(f.code,"gl_TexCoord"),front=has(v.code,"gl_FrontColor")||has(f.code,"gl_Color");
    p.depth=has(f.code,"gl_FragDepth"); p.place=has(f.code,"gl_FragCoord");
    // Position / OutSize with y turned round, as in all screen effects of the game: the place on the screen, from 0 to 1. A shader that reads a picture only there reads its own pixel.
    std::smatch at_; if (std::regex_search(v.code,at_,std::regex(R"((\w+)\s*=\s*Position\.xy\s*/\s*OutSize\s*;\s*(\w+)\.y\s*=\s*1\.0\s*-\s*(\w+)\.y\s*;)")) && at_[1]==at_[2] && at_[1]==at_[3]) {
        string place=at_[1]; for (size_t i=0;i<p.samplers.size()&&p.own<0;++i) { string n=p.samplers[i].name; std::regex any("\\b"+n+"\\b"),fine("\\btexture2D\\s*\\(\\s*"+n+"\\s*,\\s*"+place+"\\s*\\)");
            auto count=[&](std::regex& r) { return std::distance(std::sregex_iterator(f.code.begin(),f.code.end(),r),std::sregex_iterator()); }; if (count(any)>0 && count(any)==count(fine)) p.own=i; } }
    std::regex data(R"(gl_FragData\s*\[\s*(\d)\s*\])");
    for (std::sregex_iterator i(f.code.begin(),f.code.end(),data),end;i!=end;++i) p.outputs=std::max(p.outputs,std::atoi((*i)[1].str().c_str())+1);
    // A type of whole numbers for arrays of them: INT_n is set by whoever knows the arrays.
    s+="struct VertexIn {\n";
    for (auto& a:p.attributes) { string n=std::to_string(a.location); s+="#ifdef INT_"+n+"\n    INT_"+n+" a"+n+" [[attribute("+n+")]];\n#else\n    float4 a"+n+" [[attribute("+n+")]];\n#endif\n"; }
    if (oldPosition) s+="    float4 position [[attribute(16)]];\n";
    if (oldColor) s+="#ifdef HAS_COLOR\n    float4 color [[attribute(17)]];\n#endif\n";
    if (oldNormal) s+="#ifdef HAS_NORMAL\n    float3 normal [[attribute(18)]];\n#endif\n";
    if (oldUv) s+="#ifdef HAS_UV0\n    float4 uv0 [[attribute(19)]];\n#endif\n";
    s+="    uint id [[vertex_id]];\n};\n";
    s=replace(s,R"(    uint id \[\[vertex_id\]\];\n)","");
    s+="struct Between {\n    float4 position [[position,invariant]];\n";
    int at=0;
    for (auto& [type,n]:v.varyings) for (int i=0;i<std::max(1,n.count);++i) s+="    "+type+" "+n.name+(n.count?"_"+std::to_string(i):"")+" [[user(v"+std::to_string(at++)+")]];\n";
    if (coords) s+="    float4 coord0 [[user(coord0)]]; float4 coord1 [[user(coord1)]];\n";
    if (front) s+="    float4 frontColor [[user(front)]];\n";
    s+="};\n";
    auto body=[&](Part& part,const char* name,bool isVertex) {
        s+=string("struct ")+name+" {\n";
        if (isVertex) s+="    static float4 texture2DLod(sampler2D m,float2 uv,float l) { return m.t.sample(m.s,uv,level(l)); }\n    static float4 texture2D(sampler2D m,float2 uv) { return m.t.sample(m.s,uv,level(0)); }\n    static float4 texture2D(Deep m,float2 uv) { float d=m.t.sample(m.s,uv,level(0)); return float4(d,d,d,1); }\n";
        else s+="    static float4 texture2DLod(sampler2D m,float2 uv,float l) { return m.t.sample(m.s,uv,level(l)); }\n    static float4 texture2D(sampler2D m,float2 uv) { return m.t.sample(m.s,uv); }\n    static float4 texture2D(sampler2D m,float2 uv,float b) { return m.t.sample(m.s,uv,bias(b)); }\n    static float4 texture2D(Tile m,float2) { return m.c; }\n    static float4 texture2D(Deep m,float2 uv) { float d=m.t.sample(m.s,uv); return float4(d,d,d,1); }\n    static float4 texture2DLod(Deep m,float2 uv,float l) { float d=m.t.sample(m.s,uv,level(l)); return float4(d,d,d,1); }\n";
        for (auto& u:p.uniforms) s+="    constant "+metal(u.type)+(u.count>1?" (&"+u.name+")["+std::to_string(u.count)+"];\n":"& "+u.name+";\n");
        for (size_t i=0;i<p.samplers.size();++i) if (!(!isVertex && int(i)==p.own)) s+="#ifdef DEEP_"+std::to_string(i)+"\n    Deep "+p.samplers[i].name+";\n#else\n    sampler2D "+p.samplers[i].name+";\n#endif\n"; else s+="#ifdef TILE\n    Tile "+p.samplers[i].name+";\n#else\n    sampler2D "+p.samplers[i].name+";\n#endif\n";
        s+="    constant float4x4 &gl_ModelViewMatrix,&gl_ProjectionMatrix,&gl_ModelViewProjectionMatrix; constant float3x3& gl_NormalMatrix; constant float4x4 (&gl_TextureMatrix)[2];\n"
           "    constant LightState (&gl_LightSource)[2]; constant ModelState& gl_LightModel; constant FogState& gl_Fog;\n";
        if (isVertex) { for (auto& a:p.attributes) s+="    "+a.type+" "+a.name+";\n"; s+="    float4 gl_Position,gl_Vertex,gl_Color,gl_MultiTexCoord0,gl_MultiTexCoord1,gl_FrontColor; float3 gl_Normal; float4 ftransform() { return gl_ModelViewProjectionMatrix*gl_Vertex; }\n"; }
        else s+="    float4 gl_FragCoord,gl_FragColor,gl_Color; float4 gl_FragData[4]; float gl_FragDepth; bool gl_FrontFacing;\n";
        s+="    float4 gl_TexCoord[2];\n";
        // The fragment shader may leave out what the vertex shader sends, never the other way round.
        for (auto& [type,n]:v.varyings) s+="    "+type+" "+n.name+(n.count?"["+std::to_string(n.count)+"]":"")+";\n";
        s+=part.code+"\n};\n#undef main\n#undef gl_FragColor\n";
    };
    auto refs=[&](bool isVertex) { string r; for (auto& u:p.uniforms) r+="u."+u.name+","; int i=0; for (auto& t:p.samplers) { (void)t; string plain="{t"+std::to_string(i)+",s"+std::to_string(i)+"},"; r+=!isVertex&&i==p.own?"\n#ifdef TILE\n{tile},\n#else\n"+plain+"\n#endif\n":plain; ++i; }
        return r+"b.modelView,b.projection,b.both,b.normal,b.texture,b.light,b.model,b.fog"; };
    string textures; for (size_t i=0;i<p.samplers.size();++i) { string n=std::to_string(i); textures+="\n#ifdef DEEP_"+n+"\n,depth2d<float> t"+n+" [[texture("+n+")]]\n#else\n,texture2d<float> t"+n+" [[texture("+n+")]]\n#endif\n,sampler s"+n+" [[sampler("+n+")]]"; }
    body(v,"VertexCode",true);
    s+="vertex Between vertexMain(VertexIn in [[stage_in]],constant U& u [[buffer(30)]],constant Builtin& b [[buffer(29)]]"+textures+") {\n    VertexCode c{"+refs(true)+"};\n";
    for (auto& a:p.attributes) s+="    c."+a.name+"="+a.type+"("+(a.type=="float"?"wide(in.a"+std::to_string(a.location)+").x":"wide(in.a"+std::to_string(a.location)+")"+(a.type=="vec2"?".xy":a.type=="vec3"?".xyz":""))+");\n";
    if (oldPosition) s+="    c.gl_Vertex=in.position;\n";
    s+="    c.gl_Color=b.color; c.gl_Normal=b.normalNow.xyz; c.gl_MultiTexCoord0=b.uv[0]; c.gl_MultiTexCoord1=b.uv[1]; c.gl_FrontColor=float4(1);\n";
    if (oldColor) s+="#ifdef HAS_COLOR\n    c.gl_Color=in.color;\n#endif\n";
    if (oldNormal) s+="#ifdef HAS_NORMAL\n    c.gl_Normal=in.normal;\n#endif\n";
    if (oldUv) s+="#ifdef HAS_UV0\n    c.gl_MultiTexCoord0=in.uv0;\n#endif\n";
    s+="    c.main();\n    Between o; o.position=float4(c.gl_Position.x,-c.gl_Position.y,(c.gl_Position.z+c.gl_Position.w)*0.5f,c.gl_Position.w);\n";
    for (auto& [type,n]:v.varyings) for (int i=0;i<std::max(1,n.count);++i) s+="    o."+n.name+(n.count?"_"+std::to_string(i):"")+"=c."+n.name+(n.count?"["+std::to_string(i)+"]":"")+";\n";
    if (coords) s+="    o.coord0=c.gl_TexCoord[0]; o.coord1=c.gl_TexCoord[1];\n";
    if (front) s+="    o.frontColor=c.gl_FrontColor;\n";
    s+="    return o;\n}\n";
    body(f,"FragmentCode",false);
    s+="struct Out {\n"; for (int i=0;i<p.outputs;++i) s+="    float4 c"+std::to_string(i)+" [[color("+std::to_string(i)+")]];\n"; if (p.depth) s+="    float depth [[depth(any)]];\n"; s+="};\n";
    s+="fragment Out fragmentMain(Between in [[stage_in]],constant U& u [[buffer(30)]],constant Builtin& b [[buffer(29)]]"+textures+"\n#ifdef TILE\n,float4 tile [[color(0)]]\n#endif\n) {\n    FragmentCode c{"+refs(false)+"};\n    c.gl_FragCoord=float4(in.position.xyz,in.position.w);\n";
    if (p.depth) s+="    c.gl_FragDepth=in.position.z;\n";
    for (auto& [type,n]:v.varyings) for (int i=0;i<std::max(1,n.count);++i) s+="    c."+n.name+(n.count?"["+std::to_string(i)+"]":"")+"=in."+n.name+(n.count?"_"+std::to_string(i):"")+";\n";
    if (coords) s+="    c.gl_TexCoord[0]=in.coord0; c.gl_TexCoord[1]=in.coord1;\n";
    if (front) s+="    c.gl_Color=in.frontColor;\n";
    bool many=has(f.code,"gl_FragData");
    s+="    c.main();\n    Out o;\n"; for (int i=0;i<p.outputs;++i) s+="    o.c"+std::to_string(i)+(many?"=c.gl_FragData["+std::to_string(i)+"];\n":"=c.gl_FragColor;\n"); if (p.depth) s+="    o.depth=c.gl_FragDepth;\n";
    s+="    return o;\n}\n";
    for (auto& [type,n]:f.varyings) { bool there=false; for (auto& w:v.varyings) there|=w.second.name==n.name; if (!there) { p.error="varying "+n.name+" is never written"; return p; } }
    p.source=s;
    return p;
}
} // namespace glsl
