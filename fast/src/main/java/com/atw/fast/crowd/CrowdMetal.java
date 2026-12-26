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
    /** The same with {@link People}, by their place in {@link #people}. */
    public static final int P_SHAPE = 0, P_GAP = 1, P_BODY = 2, P_SHINE = 3, P_CLOSED = 4, P_SIDES = 5;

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

    public static int[] people() {
        int[] whole = Handed.state(1, 0, 1, 0, 515, true);
        whole[0] = 0;
        return new int[]{
                Handed.make(TEXT, "peopleShapeVertex", "shapePixel", Handed.once(Handed.state(770, 771, 1, 0, 516, false))),
                Handed.make(TEXT, "peopleGapVertex", "shapePixel", Handed.once(Handed.state(770, 771, 1, 0, 515, true))),
                Handed.make(TEXT, "peopleBodyVertex", "bodyPixel", Handed.state(770, 771, 770, 771, 515, true)),
                Handed.make(TEXT, "peopleShineVertex", "bodyPixel", Handed.state(768, 1, 768, 1, 514, false)),
                Handed.make(TEXT, "peopleClosedVertex", "closedPixel", whole),
                Handed.make(TEXT, "peopleSidesVertex", "closedPixel", whole)};
    }

    /** The same as {@link #body} for people. apart: only the sides with a hole. */
    public static float[] people(float[] flash, boolean apart, float atlas) { return body(flash, apart ? 1 : 0, 0, 0, atlas); }

    /** Of the shapes of people: how much larger than somebody, and whether it is their edge. */
    public static float[] grown(float size, boolean edge) { return new float[]{size, edge ? 1 : 0}; }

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
            + "struct Box { packed_float4 row[3]; ushort2 place, origin; uchar4 size; ushort2 scale; uchar4 color, state, hidden; float ground; };\n"
            + "struct Thing { packed_float4 row[3]; uchar4 state; };\n"
            + "struct Point { packed_float3 at; uchar4 paint; packed_float2 uv; packed_char3 normal; char none; };\n"
            + "struct Letter { packed_float2 at, uv; uchar4 tint; ushort label, kind; };\n"
            + "static_assert(sizeof(Box)==80 && sizeof(Thing)==52 && sizeof(Point)==28 && sizeof(Letter)==24,\"a record\");\n"
            + "struct Bodies { float4 flash, way; float2 atlas; };\n"
            + "struct Names { float4 right, down; float places; };\n"
            + "static float4 project(float4 p) { return float4(p.x,-p.y,(p.z+p.w)*0.5f,p.w); }\n"
            + "template<class T> static float4 stand(T r,float3 at) { float4 c=float4(at,1); return float4(dot(float4(r.row[0]),c),dot(float4(r.row[1]),c),dot(float4(r.row[2]),c),1); }\n"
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
            + "static ShapeOut shape(thread const Box& r,uint id,constant Builtin& b,texture2d<float> light,sampler s) {\n"
            + "    float4 world=stand(r,float3(uint3(" + STRIP_X + "," + STRIP_Y + "," + STRIP_Z + ")>>id&1)); world.y=max(world.y,r.ground); ShapeOut o; o.position=project(b.both*world); o.color=float4(r.color)/255.0f; o.color.rgb*=bright(light,s,r.state);\n"
            + "    o.away=abs((b.modelView*world).z); return o;\n"
            + "}\n"
            + "vertex ShapeOut shapeVertex(uint id [[vertex_id]],uint copy [[instance_id]],const device Box* boxes [[buffer(0)]],constant Builtin& b [[buffer(29)]],\n"
            + "                            texture2d<float> light [[texture(0)]],sampler s [[sampler(0)]]) { Box r=boxes[copy]; return shape(r,id,b,light,s); }\n"
            // Only who is nothing but a shape.
            + "vertex ShapeOut gapVertex(uint id [[vertex_id]],uint copy [[instance_id]],const device Box* boxes [[buffer(0)]],constant Builtin& b [[buffer(29)]],\n"
            + "                          texture2d<float> light [[texture(0)]],sampler s [[sampler(0)]]) {\n"
            + "    Box r=boxes[copy]; ShapeOut o=shape(r,id,b,light,s); if (r.state.w<" + Boxes.WHOLE + ") o.position=float4(0,0,-1,1); return o;\n"
            + "}\n"
            + "fragment float4 shapePixel(ShapeOut in [[stage_in]],constant Builtin& b [[buffer(29)]]) { return float4(foggy(in.color.rgb,in.away,b),in.color.a); }\n"

            + "struct BodyOut { float4 position [[position,invariant]]; float2 uv; float4 color; float3 bright; float flash,solid,away; };\n"
            + "static BodyOut body(thread const Box& r,uint id,constant Builtin& b,texture2d<float> light,sampler s,thread float2& texel) {\n"
            + "    constant Corner& c=cube[id%24]; float4 world=stand(r,c.at); world.y=max(world.y,r.ground); float4 clip=b.both*world; BodyOut o;\n"
            + "    clip.z-=(float(r.state.w&1)*" + BoxShader.NEAR + "f+float(r.size.w)*0.0000004f)*clip.w; o.position=project(clip);\n"
            + "    float3 n=normalize(b.normal*float3(dot(float4(r.row[0]).xyz,c.normal),dot(float4(r.row[1]).xyz,c.normal),dot(float4(r.row[2]).xyz,c.normal)));\n"
            + "    float4 tint=float4(r.color)/255.0f; o.color=float4(min(tint.rgb*lamps(n,b),1.0f),tint.a);\n"
            + "    float3 size=float3(r.size.xyz); texel=float2(r.origin)+float2(c.coef.x*size.z+c.coef.y*size.x,c.coef.z*size.z+c.coef.w*size.y);\n"
            + "    o.uv=0; o.bright=bright(light,s,r.state); o.flash=float(r.state.z)/255.0f; o.solid=r.state.w&" + Boxes.SOLID + "?1:0; o.away=abs((b.modelView*world).z); return o;\n"
            + "}\n"
            + "static BodyOut skin(thread const Box& r,uint id,constant Builtin& b,constant Bodies& p,texture2d<float> light,sampler s) {\n"
            + "    float2 texel; BodyOut o=body(r,id,b,light,s,texel); o.uv=(float2(r.place)+texel*float2(r.scale)/256.0f+cube[id%24].inset*0.02f)/p.atlas; return o;\n"
            + "}\n"
            + "vertex BodyOut bodyVertex(uint id [[vertex_id]],uint copy [[instance_id]],const device Box* boxes [[buffer(0)]],constant Builtin& b [[buffer(29)]],constant Bodies& p [[buffer(30)]],\n"
            + "                          texture2d<float> light [[texture(1)]],sampler s [[sampler(1)]]) { Box r=boxes[copy]; return skin(r,id,b,p,light,s); }\n"
            // A solid box from outside: of each two sides that face each other the one toward the eye, 12 corners.
            + "static uint toward(thread const Box& r,uint id,constant Builtin& b) {\n"
            + "    uint side=id/4*8; constant Corner& c=cube[side];\n"
            + "    float3 out=c.normal,away=float3(dot(float4(r.row[0]).xyz,out),dot(float4(r.row[1]).xyz,out),dot(float4(r.row[2]).xyz,out));\n"
            + "    return side+(dot((b.modelView*float4(away,0)).xyz,(b.modelView*stand(r,c.at)).xyz)>0?4:0)+id%4;\n"
            + "}\n"
            + "vertex BodyOut closedVertex(uint id [[vertex_id]],uint copy [[instance_id]],const device Box* boxes [[buffer(0)]],constant Builtin& b [[buffer(29)]],constant Bodies& p [[buffer(30)]],\n"
            + "                            texture2d<float> light [[texture(1)]],sampler s [[sampler(1)]]) { Box r=boxes[copy]; return skin(r,toward(r,id,b),b,p,light,s); }\n"
            + "fragment float4 closedPixel(BodyOut in [[stage_in]],constant Builtin& b [[buffer(29)]],constant Bodies& p [[buffer(30)]],texture2d<float> skins [[texture(0)]],sampler s [[sampler(0)]]) {\n"
            + "    float3 c=skins.sample(s,in.uv).rgb*in.color.rgb; return float4(foggy(mix(c,p.flash.rgb,p.flash.a*in.flash)*in.bright,in.away,b),1);\n"
            + "}\n"
            // Over the armor at exactly the same depth. Where the place in the atlas stands is the time in ticks, and the scale is the size of the model's picture.
            + "static BodyOut shine(thread const Box& r,uint id,constant Builtin& b,constant Bodies& p,texture2d<float> light,sampler s) {\n"
            + "    float2 texel; BodyOut o=body(r,id,b,light,s,texel); o.color=float4(r.color)/255.0f;\n"
            + "    float2 at=texel/float2(r.scale)+float2(0,(float(r.place.x)+float(r.place.y)/65536.0f)*p.way.z);\n"
            + "    o.uv=float2(p.way.x*at.x-p.way.y*at.y,p.way.y*at.x+p.way.x*at.y)/3.0f; return o;\n"
            + "}\n"
            + "vertex BodyOut shineVertex(uint id [[vertex_id]],uint copy [[instance_id]],const device Box* boxes [[buffer(0)]],constant Builtin& b [[buffer(29)]],constant Bodies& p [[buffer(30)]],\n"
            + "                           texture2d<float> light [[texture(1)]],sampler s [[sampler(1)]]) { Box r=boxes[copy]; return shine(r,id,b,p,light,s); }\n"
            + "fragment float4 bodyPixel(BodyOut in [[stage_in]],constant Builtin& b [[buffer(29)]],constant Bodies& p [[buffer(30)]],texture2d<float> skins [[texture(0)]],sampler s [[sampler(0)]]) {\n"
            + "    float4 c=skins.sample(s,in.uv)*in.color; if (c.a<=0.1f) discard_fragment();\n"
            + "    c.rgb=foggy(mix(c.rgb,p.flash.rgb,p.flash.a*in.flash)*in.bright,in.away,b); if (in.solid>0.5f) c.a=1; return c;\n"
            + "}\n"

            // People: the matrix the game's own code would make of how a part hangs and is turned (Pose.stand and Pose.part), then the box in it.
            + "struct Still { packed_float3 from, size, moved; ushort2 place, origin; uchar4 size8; ushort2 scale; uchar4 color, part, sides; };\n"
            + "struct Person { packed_float3 at; float scale; packed_float2 turn; uchar4 state; uint ticks; uchar4 fill, edge; uint first; float middle, ground, inner; float2 none; };\n"
            + "struct Part { float4 at, turn; };\n"
            + "static_assert(sizeof(Still)==64 && sizeof(Person)==64 && sizeof(Part)==32,\"a record of people\");\n"
            + "static Box person(const device Still& q,const device Person& w,const device Part* parts) {\n"
            + "    const device Part& part=parts[w.first+q.part.x]; float3 c,s=precise::sincos(part.turn.xyz,c);\n"
            + "    float3x3 turn=float3x3(float3(c.z*c.y,s.z*c.y,-s.y),float3(c.z*s.y*s.x-s.z*c.x,s.z*s.y*s.x+c.z*c.x,c.y*s.x),float3(c.z*s.y*c.x+s.z*s.x,s.z*s.y*c.x-c.z*s.x,c.y*c.x));\n"
            + "    float2 way=float2(w.turn)*w.scale; float3x3 stand=float3x3(float3(-way.x,0,way.y),float3(0,-w.scale,0),float3(way.y,0,way.x));\n"
            + "    float3x3 all=stand*turn; float3 at=stand*(part.at.xyz+float3(q.moved))+float3(w.at)+all*float3(q.from),size=float3(q.size); Box r;\n"
            + "    for (int i=0;i<3;++i) r.row[i]=float4(all[0][i]*size.x,all[1][i]*size.y,all[2][i]*size.z,at[i]);\n"
            + "    r.place=q.place; r.origin=q.origin; r.size=q.size8; r.scale=q.scale; r.color=q.color; r.state=uchar4(w.state.xy,w.state.z&q.part.z,q.part.y); r.hidden=0; r.ground=-1e9f; return r;\n"
            + "}\n"
            + "static Box outline(const device Still& q,const device Person& w,const device Part* parts,float2 p) {\n"
            + "    Box r=person(q,w,parts); float3 mid=float3(w.at[0],w.middle,w.at[2])*(1-p.x);\n"
            + "    for (int i=0;i<3;++i) r.row[i]=float4(r.row[i])*p.x+float4(0,0,0,mid[i]);\n"
            + "    r.color=p.y>0.5f?w.edge:w.fill; r.state=w.state; r.ground=p.y>0.5f?w.ground:w.inner; return r;\n"
            + "}\n"
            + "vertex ShapeOut peopleShapeVertex(uint id [[vertex_id]],uint copy [[instance_id]],const device Still* stills [[buffer(0)]],const device Person* persons [[buffer(1)]],const device Part* parts [[buffer(2)]],const device uint* pairs [[buffer(3)]],constant Builtin& b [[buffer(29)]],\n"
            + "                            constant float2& p [[buffer(30)]],texture2d<float> light [[texture(0)]],sampler s [[sampler(0)]]) {\n"
            + "    const uint pair=pairs[copy]; Box r=outline(stills[pair&65535],persons[pair>>16],parts,p); return shape(r,id,b,light,s);\n"
            + "}\n"
            + "vertex ShapeOut peopleGapVertex(uint id [[vertex_id]],uint copy [[instance_id]],const device Still* stills [[buffer(0)]],const device Person* persons [[buffer(1)]],const device Part* parts [[buffer(2)]],const device uint* pairs [[buffer(3)]],constant Builtin& b [[buffer(29)]],\n"
            + "                            constant float2& p [[buffer(30)]],texture2d<float> light [[texture(0)]],sampler s [[sampler(0)]]) {\n"
            + "    const uint pair=pairs[copy]; Box r=outline(stills[pair&65535],persons[pair>>16],parts,p); ShapeOut o=shape(r,id,b,light,s); if (r.state.w<" + Boxes.WHOLE + ") o.position=float4(0,0,-1,1); return o;\n"
            + "}\n"
            + "static BodyOut nowhere() { BodyOut o; o.position=float4(0,0,-1,1); o.uv=0; o.color=0; o.bright=0; o.flash=o.solid=o.away=0; return o; }\n"
            + "vertex BodyOut peopleBodyVertex(uint id [[vertex_id]],uint copy [[instance_id]],const device Still* stills [[buffer(0)]],const device Person* persons [[buffer(1)]],const device Part* parts [[buffer(2)]],const device uint* pairs [[buffer(3)]],constant Builtin& b [[buffer(29)]],\n"
            + "                            constant Bodies& p [[buffer(30)]],texture2d<float> light [[texture(1)]],sampler s [[sampler(1)]]) {\n"
            + "    const uint pair=pairs[copy]; if (p.way.x>0.5f && !(stills[pair&65535].sides.y>>(id/4)&1)) return nowhere(); Box r=person(stills[pair&65535],persons[pair>>16],parts); return skin(r,id,b,p,light,s);\n"
            + "}\n"
            + "vertex BodyOut peopleSidesVertex(uint id [[vertex_id]],uint copy [[instance_id]],const device Still* stills [[buffer(0)]],const device Person* persons [[buffer(1)]],const device Part* parts [[buffer(2)]],const device uint* pairs [[buffer(3)]],constant Builtin& b [[buffer(29)]],\n"
            + "                            constant Bodies& p [[buffer(30)]],texture2d<float> light [[texture(1)]],sampler s [[sampler(1)]]) {\n"
            + "    const uint pair=pairs[copy]; if (!(stills[pair&65535].sides.x>>(id/4)&1)) return nowhere(); Box r=person(stills[pair&65535],persons[pair>>16],parts); return skin(r,id,b,p,light,s);\n"
            + "}\n"
            + "vertex BodyOut peopleClosedVertex(uint id [[vertex_id]],uint copy [[instance_id]],const device Still* stills [[buffer(0)]],const device Person* persons [[buffer(1)]],const device Part* parts [[buffer(2)]],const device uint* pairs [[buffer(3)]],constant Builtin& b [[buffer(29)]],\n"
            + "                            constant Bodies& p [[buffer(30)]],texture2d<float> light [[texture(1)]],sampler s [[sampler(1)]]) {\n"
            + "    const uint pair=pairs[copy]; Box r=person(stills[pair&65535],persons[pair>>16],parts); return skin(r,toward(r,id,b),b,p,light,s);\n"
            + "}\n"
            + "vertex BodyOut peopleShineVertex(uint id [[vertex_id]],uint copy [[instance_id]],const device Still* stills [[buffer(0)]],const device Person* persons [[buffer(1)]],const device Part* parts [[buffer(2)]],const device uint* pairs [[buffer(3)]],constant Builtin& b [[buffer(29)]],\n"
            + "                            constant Bodies& p [[buffer(30)]],texture2d<float> light [[texture(1)]],sampler s [[sampler(1)]]) {\n"
            + "    const uint pair=pairs[copy]; Box r=person(stills[pair&65535],persons[pair>>16],parts); r.place=as_type<ushort2>(persons[pair>>16].ticks); return shine(r,id,b,p,light,s);\n"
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
