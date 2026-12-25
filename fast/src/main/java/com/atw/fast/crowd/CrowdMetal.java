package com.atw.fast.crowd;

import com.atw.fast.Handed;

/**
 * What {@link BoxShader}, {@link ThingShader} and {@link LabelShader} do, as functions of Metal for {@link Handed}. They read the same records, by number instead of through
 * attributes. The library puts its own header before the text: Builtin b holds OpenGL's matrices, lamps and fog, b.pad[1] whether there is fog.
 */
public final class CrowdMetal {
    private CrowdMetal() {}

    /** Ways of drawing, by their place in {@link #recipes}. */
    public static final int SHAPE = 0, GAP = 1, BODY = 2, SHINE = 3, THING = 4, THING_SHINE = 5, NAME_FAINT = 6, NAME = 7, CLOSED = 8, PLATE = 9, ALL = 10;

    /** Asks for all of them. A 0 among them means that OpenGL draws. */
    public static int[] recipes() {
        int[] r = new int[ALL];
        r[SHAPE] = Handed.make(TEXT, "shapeVertex", "shapePixel", Handed.once(Handed.state(770, 771, 1, 0, 516, false)));
        r[GAP] = Handed.make(TEXT, "gapVertex", "shapePixel", Handed.once(Handed.state(770, 771, 1, 0, 515, true)));
        r[BODY] = Handed.make(TEXT, "bodyVertex", "bodyPixel", Handed.state(770, 771, 770, 771, 515, true));
        r[SHINE] = Handed.make(TEXT, "shineVertex", "bodyPixel", Handed.state(768, 1, 768, 1, 514, false));
        r[THING] = Handed.make(TEXT, "thingVertex", "thingPixel", Handed.state(770, 771, 1, 0, 515, true));
        r[THING_SHINE] = Handed.make(TEXT, "thingShineVertex", "thingPixel", Handed.state(768, 1, 768, 1, 514, false));
        // Faint only where something hides the letter: elsewhere the solid one covers it. Both stand at the same depth, so each point of a letter is worked on once.
        r[NAME_FAINT] = Handed.make(TEXT, "faintVertex", "namePixel", Handed.state(770, 771, 1, 0, 516, false));
        r[PLATE] = Handed.make(TEXT, "faintVertex", "namePixel", Handed.state(770, 771, 1, 0, 0, false));
        r[NAME] = Handed.make(TEXT, "nameVertex", "namePixel", Handed.state(770, 771, 1, 0, 515, true));
        // Nothing to mix and no holes: then the chip need not work out what somebody stands before.
        int[] whole = Handed.state(1, 0, 1, 0, 515, true);
        whole[0] = 0;
        r[CLOSED] = Handed.make(TEXT, "closedVertex", "closedPixel", whole);
        return r;
    }

    /** Parameters of bodies and their shine. way: cosine and sine of the picture's turn, and how fast it moves. */
    public static float[] body(float[] flash, float cos, float sin, float speed, float atlas) { return new float[]{flash[0], flash[1], flash[2], flash[3], cos, sin, speed, 0, atlas, atlas}; }
    /** Of what shines in hands: the picture's turn and how far it has moved. Its color lies among the records, four floats for each kind of thing. */
    public static float[] shine(float cos, float sin, float moved) { return new float[]{0, 0, 0, 0, cos, sin, moved, 0}; }
    /** Of names: to the right and down on the screen, and how many places there are. */
    public static float[] names(float[] right, float[] down, int places) { return new float[]{right[0], right[1], right[2], 0, down[0], down[1], down[2], 0, places}; }

    /** A whole box in one strip of triangles, for what has one color and needs no sides: bit i is where corner i stands. */
    static final int STRIP_X = 0x287A, STRIP_Y = 0x02AF, STRIP_Z = 0x31E3;
    public static final int STRIP_CORNERS = 14;

    private static String cube() {
        StringBuilder out = new StringBuilder("constant Corner cube[24]={");
        float[] m = Shape.mesh();
        for (int i = 0; i < m.length; i += 12) {
            if (i > 0) out.append(',');
            out.append("{{").append(m[i]).append(',').append(m[i + 1]).append(',').append(m[i + 2]).append("},{").append(m[i + 3]).append(',').append(m[i + 4]).append(',').append(m[i + 5]).append(',').append(m[i + 6])
                    .append("},{").append(m[i + 7]).append(',').append(m[i + 8]).append(',').append(m[i + 9]).append("},{").append(m[i + 10]).append(',').append(m[i + 11]).append("}}");
        }
        return out.append("};\n").toString();
    }

    public static final String TEXT = "struct Corner { float3 at; float4 coef; float3 normal; float2 inset; };\n" + cube()
            // Boxes, Things and LabelBank say what is where.
            + "struct Box { packed_float4 row[3]; ushort2 place, origin; uchar4 size; ushort2 scale; uchar4 color, state, hidden; };\n"
            + "struct Thing { packed_float4 row[3]; uchar4 state; };\n"
            + "struct Point { packed_float3 at; uchar4 paint; packed_float2 uv; packed_char3 normal; char none; };\n"
            + "struct Letter { packed_float2 at, uv; uchar4 tint; ushort label, kind; };\n"
            + "static_assert(sizeof(Box)==76 && sizeof(Thing)==52 && sizeof(Point)==28 && sizeof(Letter)==24,\"a record\");\n"
            + "struct Bodies { float4 flash, way; float2 atlas; };\n"
            + "struct Names { float4 right, down; float places; };\n"
            + "static float4 project(float4 p) { return float4(p.x,-p.y,(p.z+p.w)*0.5f,p.w); }\n"
            + "template<class T> static float4 stand(const device T& r,float3 at) { float4 c=float4(at,1); return float4(dot(float4(r.row[0]),c),dot(float4(r.row[1]),c),dot(float4(r.row[2]),c),1); }\n"
            + "static float3 bright(texture2d<float> light,sampler s,uchar4 state) { return light.sample(s,(float2(state.xy)+8.0f)/256.0f,level(0)).rgb; }\n"
            + "static float3 lamps(float3 n,constant Builtin& b) {\n"
            + "    float3 sum=b.ambient.rgb; for (int i=0;i<2;++i) sum+=b.light[i].diffuse.rgb*max(0.0f,dot(n,b.light[i].position.xyz)); return sum;\n"
            + "}\n"
            + "static float3 foggy(float3 c,float away,constant Builtin& b) {\n"
            + "    if (b.pad[1]<0.5f) return c;\n"
            + "    float thick=away*b.fog.density,left=b.pad[0]==0?(b.fog.end-away)*b.fog.scale:exp(b.pad[0]==1?-thick:-thick*thick);\n"
            + "    return mix(b.fog.color.rgb,c,saturate(left));\n"
            + "}\n"

            + "struct ShapeOut { float4 position [[position,invariant]]; float4 color; float away; };\n"
            + "static ShapeOut shape(const device Box& r,uint id,constant Builtin& b,texture2d<float> light,sampler s) {\n"
            + "    float4 world=stand(r,float3(uint3(" + STRIP_X + "," + STRIP_Y + "," + STRIP_Z + ")>>id&1)); ShapeOut o; o.position=project(b.both*world); o.color=float4(r.color)/255.0f; o.color.rgb*=bright(light,s,r.state);\n"
            + "    o.away=abs((b.modelView*world).z); return o;\n"
            + "}\n"
            + "vertex ShapeOut shapeVertex(uint id [[vertex_id]],uint copy [[instance_id]],const device Box* boxes [[buffer(0)]],constant Builtin& b [[buffer(29)]],\n"
            + "                            texture2d<float> light [[texture(0)]],sampler s [[sampler(0)]]) { return shape(boxes[copy],id,b,light,s); }\n"
            // Only who is nothing but a shape.
            + "vertex ShapeOut gapVertex(uint id [[vertex_id]],uint copy [[instance_id]],const device Box* boxes [[buffer(0)]],constant Builtin& b [[buffer(29)]],\n"
            + "                          texture2d<float> light [[texture(0)]],sampler s [[sampler(0)]]) {\n"
            + "    ShapeOut o=shape(boxes[copy],id,b,light,s); if (boxes[copy].state.w<" + Boxes.WHOLE + ") o.position=float4(0,0,-1,1); return o;\n"
            + "}\n"
            + "fragment float4 shapePixel(ShapeOut in [[stage_in]],constant Builtin& b [[buffer(29)]]) { return float4(foggy(in.color.rgb,in.away,b),in.color.a); }\n"

            + "struct BodyOut { float4 position [[position,invariant]]; float2 uv; float4 color; float3 bright; float flash,solid,away; };\n"
            + "static BodyOut body(const device Box& r,uint id,constant Builtin& b,texture2d<float> light,sampler s,thread float2& texel) {\n"
            + "    constant Corner& c=cube[id%24]; float4 world=stand(r,c.at),clip=b.both*world; BodyOut o;\n"
            + "    clip.z-=(float(r.state.w&1)*" + BoxShader.NEAR + "f+float(r.size.w)*0.0000004f)*clip.w; o.position=project(clip);\n"
            + "    float3 n=normalize(b.normal*float3(dot(float4(r.row[0]).xyz,c.normal),dot(float4(r.row[1]).xyz,c.normal),dot(float4(r.row[2]).xyz,c.normal)));\n"
            + "    float4 tint=float4(r.color)/255.0f; o.color=float4(min(tint.rgb*lamps(n,b),1.0f),tint.a);\n"
            + "    float3 size=float3(r.size.xyz); texel=float2(r.origin)+float2(c.coef.x*size.z+c.coef.y*size.x,c.coef.z*size.z+c.coef.w*size.y);\n"
            + "    o.uv=0; o.bright=bright(light,s,r.state); o.flash=float(r.state.z)/255.0f; o.solid=r.state.w&" + Boxes.SOLID + "?1:0; o.away=abs((b.modelView*world).z); return o;\n"
            + "}\n"
            + "vertex BodyOut bodyVertex(uint id [[vertex_id]],uint copy [[instance_id]],const device Box* boxes [[buffer(0)]],constant Builtin& b [[buffer(29)]],constant Bodies& p [[buffer(30)]],\n"
            + "                          texture2d<float> light [[texture(1)]],sampler s [[sampler(1)]]) {\n"
            + "    const device Box& r=boxes[copy]; float2 texel; BodyOut o=body(r,id,b,light,s,texel);\n"
            + "    o.uv=(float2(r.place)+texel*float2(r.scale)/256.0f+cube[id%24].inset*0.02f)/p.atlas; return o;\n"
            + "}\n"
            // A solid box from outside: of each two sides that face each other the one toward the eye, 12 corners.
            + "vertex BodyOut closedVertex(uint id [[vertex_id]],uint copy [[instance_id]],const device Box* boxes [[buffer(0)]],constant Builtin& b [[buffer(29)]],constant Bodies& p [[buffer(30)]],\n"
            + "                            texture2d<float> light [[texture(1)]],sampler s [[sampler(1)]]) {\n"
            + "    const device Box& r=boxes[copy]; uint axis=id/4,side=axis*8; constant Corner& c=cube[side]; float2 texel;\n"
            + "    float3 out=c.normal,away=float3(dot(float4(r.row[0]).xyz,out),dot(float4(r.row[1]).xyz,out),dot(float4(r.row[2]).xyz,out));\n"
            + "    if (dot((b.modelView*float4(away,0)).xyz,(b.modelView*stand(r,c.at)).xyz)>0) side+=4;\n"
            + "    side+=id%4; BodyOut o=body(r,side,b,light,s,texel); o.uv=(float2(r.place)+texel*float2(r.scale)/256.0f+cube[side].inset*0.02f)/p.atlas; return o;\n"
            + "}\n"
            + "fragment float4 closedPixel(BodyOut in [[stage_in]],constant Builtin& b [[buffer(29)]],constant Bodies& p [[buffer(30)]],texture2d<float> skins [[texture(0)]],sampler s [[sampler(0)]]) {\n"
            + "    float3 c=skins.sample(s,in.uv).rgb*in.color.rgb; return float4(foggy(mix(c,p.flash.rgb,p.flash.a*in.flash)*in.bright,in.away,b),1);\n"
            + "}\n"
            // Over the armor at exactly the same depth. Where the place in the atlas stands is the time in ticks, and the scale is the size of the model's picture.
            + "vertex BodyOut shineVertex(uint id [[vertex_id]],uint copy [[instance_id]],const device Box* boxes [[buffer(0)]],constant Builtin& b [[buffer(29)]],constant Bodies& p [[buffer(30)]],\n"
            + "                           texture2d<float> light [[texture(1)]],sampler s [[sampler(1)]]) {\n"
            + "    const device Box& r=boxes[copy]; float2 texel; BodyOut o=body(r,id,b,light,s,texel); o.color=float4(r.color)/255.0f;\n"
            + "    float2 at=texel/float2(r.scale)+float2(0,(float(r.place.x)+float(r.place.y)/65536.0f)*p.way.z);\n"
            + "    o.uv=float2(p.way.x*at.x-p.way.y*at.y,p.way.y*at.x+p.way.x*at.y)/3.0f; return o;\n"
            + "}\n"
            + "fragment float4 bodyPixel(BodyOut in [[stage_in]],constant Builtin& b [[buffer(29)]],constant Bodies& p [[buffer(30)]],texture2d<float> skins [[texture(0)]],sampler s [[sampler(0)]]) {\n"
            + "    float4 c=skins.sample(s,in.uv)*in.color; if (c.a<=0.1f) discard_fragment();\n"
            + "    c.rgb=foggy(mix(c.rgb,p.flash.rgb,p.flash.a*in.flash)*in.bright,in.away,b); if (in.solid>0.5f) c.a=1; return c;\n"
            + "}\n"

            + "struct ThingOut { float4 position [[position,invariant]]; float2 uv; float4 color; float3 bright; float away; };\n"
            + "static ThingOut thing(const device Point& c,const device Thing& r,constant Builtin& b,texture2d<float> light,sampler s) {\n"
            + "    float4 world=stand(r,float3(c.at)),clip=b.both*world; ThingOut o; clip.z-=float(r.state.w&1)*" + BoxShader.NEAR + "f*clip.w; o.position=project(clip);\n"
            + "    float3 x=float4(r.row[0]).xyz,y=float4(r.row[1]).xyz,z=float4(r.row[2]).xyz,across=cross(y,z),normal=max(float3(char3(c.normal))/127.0f,-1.0f);\n"
            + "    float3 n=normalize(b.normal*(float3(dot(across,normal),dot(cross(z,x),normal),dot(cross(x,y),normal))*sign(dot(x,across))));\n"
            + "    float4 paint=float4(c.paint)/255.0f; o.color=float4(min(paint.rgb*lamps(n,b),1.0f),paint.a); o.uv=float2(c.uv); o.bright=bright(light,s,r.state); o.away=abs((b.modelView*world).z); return o;\n"
            + "}\n"
            + "vertex ThingOut thingVertex(uint id [[vertex_id]],uint copy [[instance_id]],const device Point* corners [[buffer(0)]],const device Thing* things [[buffer(1)]],constant Builtin& b [[buffer(29)]],\n"
            + "                            texture2d<float> light [[texture(1)]],sampler s [[sampler(1)]]) { return thing(corners[id],things[copy],b,light,s); }\n"
            + "vertex ThingOut thingShineVertex(uint id [[vertex_id]],uint copy [[instance_id]],const device Point* corners [[buffer(0)]],const device Thing* things [[buffer(1)]],\n"
            + "                                 const device float4& tint [[buffer(2)]],constant Builtin& b [[buffer(29)]],constant Bodies& p [[buffer(30)]],texture2d<float> light [[texture(1)]],sampler s [[sampler(1)]]) {\n"
            + "    ThingOut o=thing(corners[id],things[copy],b,light,s); float2 at=o.uv; o.color=tint; o.uv=8.0f*float2(p.way.x*at.x-p.way.y*at.y+p.way.z,p.way.y*at.x+p.way.x*at.y); return o;\n"
            + "}\n"
            + "fragment float4 thingPixel(ThingOut in [[stage_in]],constant Builtin& b [[buffer(29)]],texture2d<float> blocks [[texture(0)]],sampler s [[sampler(0)]]) {\n"
            + "    float4 c=blocks.sample(s,in.uv)*in.color; if (c.a<=0.1f) discard_fragment(); return float4(foggy(c.rgb*in.bright,in.away,b),c.a);\n"
            + "}\n"

            + "struct NameOut { float4 position [[position,invariant]]; float4 color; float2 uv; float letter,away; };\n"
            + "static NameOut name(const device Letter& c,const device float4* places,constant Builtin& b,constant Names& p,texture2d<float> light,sampler s,bool faint) {\n"
            + "    NameOut o; o.position=float4(0,0,-1,1); o.color=0; o.uv=0; o.letter=o.away=0; uint sort=c.kind&15;\n"
            + "    if (float(c.label)>=p.places || (faint && sort>7)) return o;\n"
            + "    float4 place=places[c.label]; if (place.w<0) return o;\n"
            + "    float3 right=p.right.xyz,down=p.down.xyz,at=place.xyz+right*c.at[0]+down*c.at[1];\n"
            + "    at+=cross(right,down)/length(right)*((float(c.kind>>4)-2048.0f)/256.0f);\n"
            + "    float4 world=float4(at,1),clip=b.both*world; if (sort&4) clip.z+=0.000002f*clip.w;\n"
            + "    o.position=project(clip); o.away=abs((b.modelView*world).z); float block=floor(place.w/16.0f);\n"
            + "    float3 lit=light.sample(s,float2(block+0.5f,place.w-block*16.0f+0.5f)/16.0f,level(0)).rgb; float4 tint=float4(c.tint)/255.0f;\n"
            + "    o.color=float4(tint.rgb*lit,faint?tint.a:1.0f); o.letter=(sort&3)==1?1:0; o.uv=float2(c.uv); return o;\n"
            + "}\n"
            + "vertex NameOut faintVertex(uint id [[vertex_id]],const device Letter* letters [[buffer(0)]],const device float4* places [[buffer(1)]],constant Builtin& b [[buffer(29)]],constant Names& p [[buffer(30)]],\n"
            + "                           texture2d<float> light [[texture(1)]],sampler s [[sampler(1)]]) { return name(letters[id],places,b,p,light,s,true); }\n"
            + "vertex NameOut nameVertex(uint id [[vertex_id]],const device Letter* letters [[buffer(0)]],const device float4* places [[buffer(1)]],constant Builtin& b [[buffer(29)]],constant Names& p [[buffer(30)]],\n"
            + "                          texture2d<float> light [[texture(1)]],sampler s [[sampler(1)]]) { return name(letters[id],places,b,p,light,s,false); }\n"
            + "fragment float4 namePixel(NameOut in [[stage_in]],constant Builtin& b [[buffer(29)]],texture2d<float> letters [[texture(0)]],sampler s [[sampler(0)]]) {\n"
            + "    float4 c=in.color; if (in.letter>0.5f) c*=letters.sample(s,in.uv); if (c.a<=0.1f) discard_fragment(); return float4(foggy(c.rgb,in.away,b),c.a);\n"
            + "}\n";
}
