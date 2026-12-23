// The angled map: one pass over the two textures of TerrainCache. Every Minecraft compiles this text with a few lines of its own
// before it (DioramaShader for 1.8.9 and 1.16.5, modern/shaders for the others), which give it
//   vec4 columnAt(vec2 cell)   the column's color, and its height in alpha and the lowest bit of blue
//   vec4 spanAt(vec2 cell)     its thickness, the floor's color as RGB565, and the gap between the two
//   vec4 sideAt(vec2 cell)     the color of its side, and the floor's thickness in alpha
// for a cell of the 256 by 256 ring, wrapping at its edges.

float byteOf(float part) {
    return floor(part * 255.0 + 0.5);
}

// origin: the place on the ring under this pixel, at the height of the player's feet
// towardCamera: the way to the camera; elevation: feet, texels per block, nearest and farthest offsets
// ring: unwrapped center and populated half-width in texels; cutout: player position and squared radius, negative outdoors
vec4 diorama(vec2 origin, vec2 towardCamera, vec4 elevation, vec3 ring, vec3 cutout) {
    vec4 ground = columnAt(floor(origin));
    if (elevation.y == 0.0) return vec4(ground.rgb, 240.0 / 255.0); // seen from straight above
    // Walk cell boundaries front to back so a diagonal, one-texel bridge cannot be skipped.
    // Intersect the ray with the populated square before sampling. The
    // texture repeats across physical seams, never across the world cache.
    vec2 stride = 1.0 / max(abs(towardCamera), vec2(0.000001));
    vec2 axis = step(vec2(0.0), towardCamera) * 2.0 - 1.0;
    vec2 delta = (ring.xy - origin) * axis;
    vec2 front = (delta + ring.z) * stride;
    vec2 back = (delta - ring.z) * stride;
    float entry = min(elevation.z, min(front.x, front.y));
    float exitAt = max(elevation.w, max(back.x, back.y));
    // A tall wall in front of an indoor player must not cover the opening.
    vec2 local = origin - cutout.xy;
    bool opened = dot(local, local) < cutout.z;
    // Whether the ray comes from where nothing is known: from beyond the map's square, or from chunks that are not loaded.
    bool unknown = entry < elevation.z && !opened;
    if (opened) entry = min(entry, 2.001 * elevation.y);
    vec2 start = origin + entry * towardCamera;
    vec2 cell = floor(start);
    vec2 stepDir = -sign(towardCamera);
    vec2 edge = (0.5 + stepDir * (cell + 0.5 - start)) * stride;
    // The sun stands in the west: sides facing it are bright, the others lie in shade.
    vec2 sides = vec2(towardCamera.x < 0.0 ? 0.82 : 0.54, 0.70);
    float first = entry;
    float light = 1.0;
    // The world's 384 layers cross at most (384 + 1.502) * 0.5 * sqrt(2) + 3 cells.
    // Normally the occupied range is much shorter.
    for (int i = 0; i < 276; ++i) {
        if (entry < exitAt) break;
        float leave = first - min(edge.x, edge.y);
        vec4 column = columnAt(cell);
        float upper = byteOf(column.a);
        float height = upper * 2.0 + mod(byteOf(column.b), 2.0) - elevation.x;
        float top = height * elevation.y;
        if (upper > 0.0 && top >= leave) {
            float below = top - entry;
            // Beside unknown places the ground is only cut off, not a cliff, so its side fades out instead of reaching down to bedrock.
            if (unknown && below > 14.4 * elevation.y) break;
            // Top faces and the first block of a wall need no second fetch.
            if (below > elevation.y) {
                vec4 span = floor(spanAt(cell) * 255.0 + 0.5);
                vec4 side = sideAt(cell);
                float under = height - span.r;
                if (entry < under * elevation.y) {
                    // We are under the deck. Either hit its floor or keep
                    // tracing through the opening to the next column.
                    float floorTop = under - span.a;
                    top = floorTop * elevation.y;
                    if (span.a == 0.0 || entry < (floorTop - byteOf(side.a)) * elevation.y) {
                        top = leave - 1.0;
                    } else if (top >= leave) {
                        float rgb = span.g * 256.0 + span.b;
                        column.rgb = vec3(floor(rgb / 2048.0), mod(floor(rgb / 32.0), 64.0), mod(rgb, 32.0)) / vec3(31.0, 63.0, 31.0);
                        // What lies under a deck lies in its shade.
                        below = top - entry;
                        if (below <= 0.0001) column.rgb *= 0.72;
                    }
                } else {
                    column.rgb = side.rgb;
                }
                // Darken crevices relative to the hit surface, never
                // the tallest column elsewhere on the map.
                light *= 1.0 - 0.27 * clamp(below / (12.0 * elevation.y), 0.0, 1.0);
            }
            if (top >= leave) {
                vec3 color = column.rgb * (below > 0.0001 ? light : 1.0);
                if (unknown) color = mix(color, vec3(24.0, 24.0, 32.0) / 255.0, clamp(below / (9.0 * elevation.y) - 0.6, 0.0, 1.0));
                return vec4(color, 240.0 / 255.0);
            }
        }
        // The void is darker than what is not loaded, see TerrainCache.
        unknown = upper == 0.0 && column.r > 0.08;
        entry = leave;
        light = edge.x < edge.y ? sides.x : sides.y;
        vec2 crossed = step(edge.xy, edge.yx);
        cell += crossed * stepDir;
        edge += crossed * stride;
    }
    if (unknown) return vec4(24.0 / 255.0, 24.0 / 255.0, 32.0 / 255.0, 240.0 / 255.0);
    if (any(greaterThan(abs(origin - ring.xy), vec2(ring.z)))) ground = vec4(1.0);
    return vec4(ground.a == 0.0 ? ground.rgb : vec3(16.0, 16.0, 24.0) / 255.0, 240.0 / 255.0);
}
