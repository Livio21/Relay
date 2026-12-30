package dev.relay.music.ui

/**
 * The materials that can lie on a cover, lit by one lamp that stays where it is while
 * the cover turns. It is drawn once for what it hides and once for the light it adds, because
 * light that is brighter than its own opacity is not drawn alike on every phone.
 */
internal const val COVER_MATERIAL_SHADER = """
uniform float v[11];
// 0,1 size in pixels   2,3 tilt in radians, right side and bottom sinking
// 4,5 how far the light has followed the finger, -1 to 1   6 material, 0 for none   7 shine, 1 is normal
// 8 is -1 for the dirt and rubbed spots, which stay as they are however the light falls, 0 for what the material hides of the cover, 1 for the light it adds, and above 2 for its
// brightest parts alone, 1 more than how bright they get (1 is normal white)
// 9 how worn it is, 0 to 1   10 which pattern of wear

float speck(float2 p) {
    float3 q = fract(float3(p.x, p.y, p.x) * 0.1031);
    q += dot(q, q.yzx + 33.33);
    return fract((q.x + q.y) * q.z);
}
float cloud(float2 p) {
    float2 i = floor(p);
    float2 f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    return mix(mix(speck(i), speck(i + float2(1.0, 0.0)), f.x),
               mix(speck(i + float2(0.0, 1.0)), speck(i + float2(1.0, 1.0)), f.x), f.y);
}
float pane(float2 r, float2 middle, float2 reach, float blur) {
    float2 d = abs(r - middle) - reach;
    return (1.0 - smoothstep(-blur, blur, d.x)) * (1.0 - smoothstep(-blur, blur, d.y));
}
// How near a spot is to a line from a to b, in cover widths.
float line(float2 u, float2 a, float2 b) {
    float2 along = b - a;
    float2 to = u - a;
    return length(to - along * clamp(dot(to, along) / dot(along, along), 0.0, 1.0));
}
float uneven(float2 p) {
    return 0.55 * cloud(p) + 0.28 * cloud(p * 2.03 + 17.0) + 0.17 * cloud(p * 4.1 + 31.0);
}
// Hairlines: one short bent scratch in some of the squares of a turned grid. x how much of one is here, y and z which way it runs.
float3 hairline(float2 u, float turn, float many, float n, float often) {
    float2x2 round = float2x2(cos(turn), sin(turn), -sin(turn), cos(turn));
    float2 g = round * u * many + n;
    float2 cell = floor(g);
    float2 f = fract(g) - 0.5;
    if (speck(cell + 5.0) > often) return float3(0.0);
    float lean = (speck(cell + 11.0) - 0.5) * 2.4;
    float2 way = float2(cos(lean), sin(lean));
    float2 side = float2(-way.y, way.x);
    float along = dot(f, way);
    float reach = 0.10 + 0.34 * speck(cell + 23.0);
    float bow = (speck(cell + 37.0) - 0.5) * 0.7;
    float off = abs(dot(f, side) - (speck(cell + 41.0) - 0.5) * 0.3 - bow * along * along);
    float thin = many * (0.00045 + 0.0008 * speck(cell + 53.0));
    // It is pressed in hardest in the middle and runs out at both ends.
    float press = max(0.0, 1.0 - along * along / (reach * reach));
    float mark = (1.0 - smoothstep(thin * 0.3, thin * 1.7, off)) * press * (0.35 + 0.65 * speck(cell + 67.0));
    return float3(mark, cos(turn) * way.x - sin(turn) * way.y, sin(turn) * way.x + cos(turn) * way.y);
}
float glow(float2 d, float wide) { return exp(-dot(d, d) / (wide * wide)); }

bool isHard(float kind) { return (kind > 0.5 && kind < 1.5) || (kind > 3.5 && kind < 4.5) || (kind > 6.5 && kind < 8.5); }
// Most is worn near the edges, where a hand or a shelf rubs, and in a few patches.
float handling(float2 p, float edge) {
    return smoothstep(0.38, 0.72, 0.65 * cloud(p * 1.7 + v[10]) + 0.35 * cloud(p * 4.3 + v[10])) + 0.7 * (1.0 - smoothstep(0.0, 0.16, edge));
}
// A fold across a corner: how near it is, and which way it runs. It is straight unless the spot was bent before.
float3 fold(float2 u, float n) {
    float2 c = float2(step(0.5, speck(float2(n, 4.4))), step(0.5, speck(float2(n, 8.8))));
    float2 inward = 1.0 - 2.0 * c;
    float one = 0.10 + 0.26 * speck(float2(n, 6.1));
    float two = 0.10 + 0.26 * speck(float2(n, 2.6));
    return float3(line(u, c + float2(inward.x * one, 0.0), c + float2(0.0, inward.y * two)), normalize(float2(inward.x * two, inward.y * one)));
}
float2 bentLine(float2 uv, float n) { return uv + 0.045 * (float2(cloud(uv * 5.0 + n), cloud(uv * 5.0 + n + 30.0)) - 0.5); }
float4 over(float4 below, float3 colour, float much) { return below * (1.0 - much) + float4(colour * much, much); }

float4 dirt(float2 uv, float2 p, float edge) {
    float worn = v[9];
    float seed = v[10];
    float kind = v[6];
    float2 corner = max(abs(p) - 0.90, float2(0.0));
    float rough = 0.45 * cloud(p * 7.0 + seed) + 0.33 * cloud(p * 34.0 + seed) + 0.22 * cloud(p * 90.0 + seed);
    float smear = smoothstep(0.42, 0.78, uneven(float2(p.x * 2.0 + p.y * 1.4, p.y * 6.0 - p.x * 3.0) + seed + 20.0));
    float4 all = float4(0.0);
    if (isHard(kind)) {
        // A greasy film where a hand held it, dirt along the edges, in the corners and in the hinge, and dust on the rest.
        float film = smoothstep(0.46, 0.74, uneven(p * 1.3 + seed + 60.0)) * (0.7 + 0.3 * cloud(p * 46.0 + seed));
        all = over(all, float3(0.13, 0.13, 0.12), 0.20 * film * worn);
        float settles = exp(-edge * 46.0) + 0.8 * smoothstep(0.02, 0.15, corner.x + corner.y);
        if (kind < 1.5) settles += 0.9 * exp(-abs(uv.x - 0.086) * 210.0) + 0.35 * step(uv.x, 0.082);
        float grit = uneven(p * 9.0 + seed + 90.0) * (0.55 + 0.45 * cloud(p * 120.0 + seed));
        float grime = clamp((settles * (0.25 + 1.5 * grit) + 0.34 * smear * (0.5 + grit)) * worn, 0.0, 0.9);
        all = over(all, float3(0.110, 0.090, 0.066), 0.72 * grime);
        float2 grid = uv * 150.0 + seed;
        float2 mote = fract(grid) - 0.2 - 0.6 * float2(speck(floor(grid) + 3.0), speck(floor(grid) + 9.0));
        float dusty = step(1.0 - 0.10 * worn * (0.4 + handling(p, edge)), speck(floor(grid) + 71.0)) * (1.0 - smoothstep(0.06, 0.20, length(mote)));
        all = over(all, float3(0.62, 0.60, 0.55), 0.30 * dusty);
        float nick = (1.0 - smoothstep(0.0, 0.007 * worn, edge + 0.006 * rough)) * smoothstep(0.60, 0.72, cloud(p * 13.0 + seed + 40.0));
        return over(all, float3(0.85), 0.40 * nick);
    }
    // Card has darkened unevenly, most where it was held, with a few spots of age.
    float held = exp(-edge * 9.0) + 0.8 * smoothstep(0.0, 0.10, corner.x + corner.y);
    float stain = smoothstep(0.34, 0.72, uneven(p * 2.1 + seed + 90.0));
    float spots = smoothstep(0.80, 0.93, cloud(p * 15.0 + seed + 70.0)) * smoothstep(0.45, 0.7, cloud(p * 3.0 + seed + 9.0));
    float grime = clamp((0.16 + 0.50 * held) * stain + 0.20 * smear + 0.30 * spots, 0.0, 0.75) * worn;
    all = over(all, float3(0.18, 0.14, 0.09), 0.72 * grime);
    // The print goes first at the edges and corners, then along a few folds and over the record.
    float reach = 0.022 * worn;
    float bare = 1.0 - smoothstep(0.35 * reach, reach, edge + 0.020 * (rough - 0.42));
    bare = max(bare, smoothstep(0.10, 0.16, corner.x + corner.y + 0.10 * (rough - 0.5) + 0.07 * worn - 0.04));
    float2 shakes = 0.008 * (float2(cloud(uv * 40.0 + seed), cloud(uv * 40.0 + seed + 30.0)) - 0.5);
    for (int i = 0; i < 3; i++) {
        float n = float(i) + seed;
        float there = smoothstep(0.25 + 0.25 * float(i), 0.45 + 0.25 * float(i), worn);
        if (there > 0.0) {
            float off = fold(bentLine(uv, n) + shakes, n).x;
            bare = max(bare, there * (1.0 - smoothstep(0.0004, 0.0012 + 0.0045 * rough * rough, off)) * smoothstep(0.22, 0.62, rough));
        }
    }
    float away = length(p);
    float ring = exp(-(away - 0.88) * (away - 0.88) * 1100.0) + 0.3 * exp(-(away - 0.30) * (away - 0.30) * 1800.0);
    bare = max(bare, ring * (0.35 + 0.65 * smoothstep(0.35, 0.75, rough)) * smoothstep(0.25, 0.7, cloud(p * 38.0 + seed)) * smoothstep(0.35, 1.0, worn) * 0.42);
    float3 card = float3(0.88, 0.84, 0.76) * (0.80 + 0.20 * uneven(p * 30.0)) * (1.0 - 0.55 * grime);
    return over(all, card, clamp(bare, 0.0, 1.0) * 0.86);
}

half4 main(float2 at) {
    float2 uv = at / float2(v[0], v[1]);
    float2 p = uv * 2.0 - 1.0;
    if (v[8] < -0.5) return half4(dirt(uv, p, min(min(uv.x, 1.0 - uv.x), min(uv.y, 1.0 - uv.y))));
    float cx = cos(v[2]); float sx = sin(v[2]);
    float cy = cos(v[3]); float sy = sin(v[3]);
    float3 across = float3(cx, 0.0, -sx);
    float3 down = float3(-sx * sy, cy, -cx * sy);
    float3 up = float3(sx * cy, sy, cx * cy);
    float3 eye = normalize(float3(0.0, 0.0, 4.2) - across * p.x - down * p.y);
    float2 lamp = float2(-0.08, -0.1) + 0.52 * float2(v[4], v[5]);
    float edge = min(min(uv.x, 1.0 - uv.x), min(uv.y, 1.0 - uv.y));

    // Each material bends the surface a little before the room is mirrored in it.
    float2 bend = float2(0.0);
    float kind = v[6];
    float grain = 0.0;
    float crease = 0.0;
    float spine = 0.0;
    if (kind < 0.5) {
        bend = float2(0.0);
    } else if (kind < 1.5) {
        spine = 1.0 - smoothstep(0.082, 0.085, uv.x);
        bend.x += spine * 0.34 * sin(uv.x * 480.0) * step(0.02, uv.x);
        float lip = 1.0 - smoothstep(0.0, 0.012, edge);
        bend += lip * 0.3 * float2(sign(p.x) * step(abs(p.y), abs(p.x)), sign(p.y) * step(abs(p.x), abs(p.y)));
        bend += 0.006 * (float2(cloud(p * 1.6), cloud(p * 1.6 + 7.0)) - 0.5);
    } else if (kind < 2.5) {
        float2 g = p * 130.0;
        grain = cloud(g) + 0.6 * cloud(float2(g.x * 2.7 + g.y, g.y * 1.9));
        bend = float2(grain - cloud(g + float2(0.7, 0.0)) - 0.6 * cloud(float2(g.x * 2.7 + g.y + 1.9, g.y * 1.9)),
                      grain - cloud(g + float2(0.0, 0.7)) - 0.6 * cloud(float2(g.x * 2.7 + g.y + 0.7, g.y * 1.9 + 1.3)));
    } else if (kind > 3.5 && kind < 4.5) {
        grain = 0.6 * cloud(float2(p.x * 2.2, p.y * 210.0)) + 0.4 * cloud(float2(p.x * 7.0 + 31.0, p.y * 430.0));
        bend.x = 0.11 * (grain - 0.5);
    } else if (kind > 5.5 && kind < 6.5) {
        // Linen: threads that go over and under each other.
        float2 t = uv * 88.0;
        float2 n = floor(t);
        float2 f = fract(t) - 0.5;
        float over = mod(n.x + n.y, 2.0);
        float slub = 0.75 + 0.5 * cloud(over > 0.5 ? float2(n.x * 1.7, uv.y * 9.0) : float2(uv.x * 9.0 + 50.0, n.y * 1.7));
        bend = over > 0.5 ? float2(f.x * 1.5, f.y * 0.5) : float2(f.x * 0.5, f.y * 1.5);
        grain = slub * (1.0 - 1.7 * (over > 0.5 ? f.x * f.x : f.y * f.y) - 1.2 * (over > 0.5 ? f.y * f.y : f.x * f.x));
    } else if (kind > 6.5 && kind < 7.5) {
        // Shrink wrap: pulled into folds that run out from the corners.
        for (int i = 0; i < 4; i++) {
            float2 c = float2(i == 1 || i == 3 ? 1.0 : 0.0, i > 1 ? 1.0 : 0.0);
            float2 q = abs(uv - c);
            float far = length(q);
            float turn = atan(q.y, q.x + 0.0001);
            float fold = cloud(float2(turn * 9.0 + float(i) * 13.0, far * 2.5)) - 0.5;
            float fades = exp(-far * far * 9.0) * smoothstep(0.0, 0.05, far);
            bend += float2(-sin(turn), cos(turn)) * (1.0 - 2.0 * c) * fold * fades * 0.9;
        }
        bend += 0.05 * (float2(cloud(float2(p.x * 1.4, p.y * 5.0)), cloud(float2(p.x * 5.0 + 9.0, p.y * 1.4))) - 0.5);
    } else if (kind > 7.5 && kind < 8.5) {
        // Glass: flat, with a wide ground edge.
        float rim = 1.0 - smoothstep(0.036, 0.040, edge);
        bend = rim * 0.24 * float2(sign(p.x) * step(abs(p.y), abs(p.x)), sign(p.y) * step(abs(p.x), abs(p.y)));
        spine = rim;
    } else if (kind > 8.5) {
        bend = 0.05 * (float2(cloud(p * 1.3 + 3.0), cloud(p * 1.3 + 17.0)) - 0.5);
    } else if (kind > 4.5) {
        float a = uv.x * 0.93 + uv.y * 0.36 + 0.02 * cloud(p * 5.0) - 1.13;
        float b = uv.x * -0.55 + uv.y * 0.83 + 0.015 * cloud(p * 6.0 + 4.0) - 0.7;
        crease = exp(-a * a * 90000.0) + exp(-b * b * 90000.0) * (1.0 - smoothstep(0.05, 0.35, uv.x));
        bend = float2(0.93, 0.36) * a * 26.0 * exp(-a * a * 9000.0) + float2(-0.55, 0.83) * b * 26.0 * exp(-b * b * 9000.0) * (1.0 - smoothstep(0.05, 0.35, uv.x));
        bend += 0.05 * (float2(cloud(p * 3.0), cloud(p * 3.0 + 9.0)) - 0.5);
    }
    float3 face = normalize(up + across * bend.x + down * bend.y);
    float3 back = 2.0 * dot(face, eye) * face - eye;
    // Where in the room this spot of the cover is looking.
    float2 r = back.xy / max(back.z, 0.2);
    float2 d = r - lamp;

    float3 light = float3(0.0);
    float cover = 0.0;

    if (kind < 0.5) {
        cover = 0.0;
    } else if (kind < 1.5) {
        // CD case: hard plastic. The lamp runs over it in one slanted streak, with a thin second one from the
        // back of the lid. One side of the streak ends sooner than the other, as light on flat plastic does.
        float beside = d.x * 0.88 + d.y * 0.47;
        float along = d.y * 0.88 - d.x * 0.47;
        float streak = exp(-beside * beside / (beside < 0.0 ? 0.0011 : 0.0085)) * (0.35 + 0.65 * exp(-along * along / 0.16));
        float second = exp(-(beside - 0.19) * (beside - 0.19) / 0.00045) * exp(-along * along / 0.30);
        float core = glow(d, 0.075);
        float near = glow(d, 0.24);
        float2 turned = float2(p.x * 0.8 + p.y * 0.6, p.y * 0.8 - p.x * 0.6);
        float scratch = smoothstep(0.985, 1.0, cloud(float2(turned.x * 2.0, turned.y * 260.0))) + smoothstep(0.985, 1.0, cloud(float2(turned.y * 1.6 + 5.0, turned.x * 240.0)));
        light = float3(0.96, 0.98, 1.0) * (0.30 * streak + 0.13 * second + 0.16 * core + 0.10 * near + 0.5 * scratch * near + 0.018);
        cover = 0.14 * streak + 0.42 * spine + 0.5 * (smoothstep(0.079, 0.084, uv.x) - smoothstep(0.086, 0.092, uv.x));
    } else if (kind < 2.5) {
        // Paper: no mirror, only fibres and a wide faint sheen.
        float side = dot(bend, normalize(lamp - 0.5 * p + float2(0.001)));
        float sheen = glow(d, 0.42);
        light = float3(1.0, 0.98, 0.94) * (0.05 + 0.15 * sheen + max(side, 0.0) * 0.06);
        cover = 0.09 + max(-side, 0.0) * 0.08 + 0.1 * (1.0 - smoothstep(0.0, 0.02, edge));
    } else if (kind < 3.5) {
        // Foil: small shards, each one splitting the light in its own direction.
        float2 g = p * 10.0;
        float2 cell = floor(g);
        float first = 9.0;
        float second = 9.0;
        float2 mine = float2(0.0);
        for (int y = -1; y <= 1; y++) {
            for (int x = -1; x <= 1; x++) {
                float2 c = cell + float2(float(x), float(y));
                float2 o = c + float2(speck(c + 40.0), speck(c + 83.0)) - g;
                float far = dot(o, o);
                if (far < first) { second = first; first = far; mine = c; }
                else if (far < second) { second = far; }
            }
        }
        float turn = 6.2832 * speck(mine + 61.0);
        float2 way = float2(cos(turn), sin(turn));
        float order = dot(d, way) * 3.6 + 2.2 * length(d) + 0.22 * speck(mine + 17.0);
        float3 bands = 0.5 + 0.5 * cos(6.2832 * (order + float3(0.0, 0.33, 0.67)));
        float flash = pow(0.5 + 0.5 * cos(dot(d, way) * 21.0 + turn), 3.0);
        float seam = 1.0 - smoothstep(0.0, 0.05, sqrt(second) - sqrt(first));
        float near = 0.22 + 0.78 * glow(d, 0.34);
        light = (0.12 + 0.88 * bands) * near * (0.07 + 0.5 * flash) + 0.24 * glow(d, 0.08) + 0.05 * seam * near;
        cover = 0.08 + 0.3 * near * flash;
    } else if (kind < 4.5) {
        // Metal: brushed sideways, so the light is pulled out into an upright band.
        float band = exp(-d.x * d.x / 0.0032) * (0.55 + 0.45 * glow(float2(0.0, d.y), 0.3));
        float wide = exp(-d.x * d.x / 0.05);
        float other = exp(-(d.x - 0.44) * (d.x - 0.44) / 0.006);
        float line = 0.55 + 0.9 * grain;
        light = float3(0.95, 0.97, 1.0) * line * (0.5 * band + 0.17 * wide + 0.3 * other + 0.03);
        cover = 0.2 + 0.2 * (1.0 - grain) - 0.1 * band;
        light += 0.35 * (1.0 - smoothstep(0.0, 0.006, edge)) * (0.3 + wide);
    } else if (kind > 5.5 && kind < 6.5) {
        // The picture is printed on cloth: the gaps between the threads are dark, and nothing is mirrored.
        float sheen = glow(d, 0.5);
        light = float3(1.0, 0.98, 0.95) * clamp(grain, 0.0, 1.0) * (0.05 + 0.13 * sheen);
        cover = 0.06 + 0.42 * (1.0 - clamp(grain, 0.0, 1.0)) + 0.12 * (1.0 - smoothstep(0.0, 0.03, edge));
    } else if (kind > 6.5 && kind < 7.5) {
        float sharp = glow(d, 0.055);
        float other = glow(d - float2(0.5, 0.14), 0.05) + glow(d + float2(0.42, 0.3), 0.045);
        light = float3(0.97, 0.99, 1.0) * (0.75 * sharp + 0.45 * other + 0.10 * glow(d, 0.3) + 0.025);
        cover = 0.25 * sharp;
    } else if (kind > 7.5 && kind < 8.5) {
        // One wide window goes over it, and the ground edge catches the lamp on its own.
        float2 w = float2(d.x + 0.45 * d.y, d.y);
        float window = pane(w, float2(0.0, 0.0), float2(0.075, 0.9), 0.012) + 0.6 * pane(w, float2(0.13, 0.0), float2(0.02, 0.9), 0.01);
        float rimLine = smoothstep(0.034, 0.037, edge) - smoothstep(0.039, 0.043, edge);
        light = float3(0.92, 0.98, 1.0) * (0.26 * window * (1.0 - spine) + spine * (0.05 + 0.75 * glow(d, 0.16)) + 0.12 * rimLine);
        light += float3(0.03, 0.10, 0.08) * (1.0 - smoothstep(0.0, 0.008, edge));
        cover = 0.12 * window * (1.0 - spine) + 0.22 * spine + 0.15 * rimLine;
    } else if (kind > 8.5) {
        // Pearl: one soft colour that runs into the next.
        float order = d.x * 1.5 + d.y * 1.1 + 0.35 * cloud(p * 1.1 + 5.0);
        float3 bands = 0.72 + 0.28 * cos(6.2832 * (order + float3(0.0, 0.33, 0.67)));
        float near = 0.35 + 0.65 * glow(d, 0.45);
        light = bands * near * 0.30 + 0.30 * glow(d, 0.14);
        cover = 0.14 * near;
    } else {
        // Worn sleeve: laminated card with the record's ring rubbed through.
        float away = length(p);
        float patches = cloud(p * 4.0) * 0.6 + cloud(p * 17.0) * 0.4;
        float dust = cloud(p * 120.0);
        float ring = exp(-(away - 0.9) * (away - 0.9) * 900.0) + 0.35 * exp(-(away - 0.84) * (away - 0.84) * 400.0);
        ring += 0.4 * exp(-(away - 0.3) * (away - 0.3) * 1800.0);
        float rub = ring * smoothstep(0.3, 0.72, patches) * (0.45 + 0.55 * dust);
        float2 corner = max(abs(p) - 0.93, float2(0.0));
        float worn = 0.8 - 0.8 * smoothstep(0.0, 0.012, edge + 0.014 * (cloud(p * 26.0) - 0.4) + 0.016 * (cloud(p * 3.0 + 20.0) - 0.45)) + smoothstep(0.02, 0.075, corner.x + corner.y + 0.03 * dust);
        worn = clamp(worn, 0.0, 1.0);
        float gloss = glow(d, 0.13) * 0.26 + glow(d, 0.34) * 0.13;
        float bare = clamp(rub * 0.6 + worn * 0.75 + crease * 0.6, 0.0, 0.85);
        light = float3(0.95, 0.92, 0.86) * bare + float3(1.0, 0.98, 0.94) * gloss * (1.0 - bare) * (0.8 + 0.35 * dust);
        cover = bare + 0.05;
    }
    float much = v[7];
    cover = clamp(cover * min(much, 1.0), 0.0, 1.0);
    light = clamp(light * much, 0.0, 1.0);
    float worn = v[9];
    if (worn > 0.0 && v[8] > 0.5) {
        float seed = v[10];
        if (isHard(kind)) {
            // Fine scratches. Like real ones they light up where they run across the way to the lamp, and all but
            // vanish elsewhere.
            float2 lit = normalize(d + float2(0.0001));
            float handled = handling(p, edge);
            float often = clamp(worn * (0.03 + 0.85 * handled * handled), 0.0, 0.95);
            float near = 0.10 + 0.90 * glow(d, 0.40);
            for (int i = 0; i < 5; i++) {
                float n = float(i);
                float3 h = hairline(uv, 0.7 + n * 1.27 + seed, 2.2 + n * n * 1.9, seed + n * 19.0, often * (0.55 + 0.11 * n));
                float faces = abs(dot(lit, float2(-h.z, h.y)));
                light += float3(0.97, 0.98, 1.0) * h.x * (0.14 + 0.86 * faces * faces) * near * 0.62;
            }
        } else {
            // The card stands up a little on both sides of a fold.
            for (int i = 0; i < 3; i++) {
                float n = float(i) + seed;
                float there = smoothstep(0.25 + 0.25 * float(i), 0.45 + 0.25 * float(i), worn);
                if (there > 0.0) {
                    float3 f = fold(bentLine(uv, n), n);
                    light += there * 0.16 * glow(d, 0.5) * exp(-f.x * f.x * 1600.0) * (0.5 + 0.5 * dot(f.yz, normalize(lamp - p + float2(0.001))));
                }
            }
        }
    }
    if (v[8] < 0.5) return half4(0.0, 0.0, 0.0, half(cover));
    if (v[8] > 1.5) {
        // Only what mirrors the lamp: the hard and shiny materials.
        float most = max(light.r, max(light.g, light.b));
        // The window in the glass is faint, so it is taken for more than it is.
        float shows = smoothstep(0.16, 0.6, (kind > 7.5 && kind < 8.5) ? most * 2.4 : most);
        if (kind < 0.5 || (kind > 1.5 && kind < 2.5) || (kind > 4.5 && kind < 6.5)) shows = 0.0;
        float3 tint = mix(light / max(most, 0.001), float3(1.0), 0.45);
        // The CD case only glows where the lamp itself is mirrored, so the cover stays in sight.
        float covers = 0.75;
        if (kind < 1.5 || (kind > 7.5 && kind < 8.5)) { shows *= exp(-dot(d, d) / 0.010); covers = 0.65; }
        // Comes in with the brightness, so nothing jumps when the screen starts to allow more.
        shows *= min((v[8] - 2.0) / 0.1, 1.0);
        return half4(half3(tint * (v[8] - 2.0 + covers) * shows), half(covers * shows));
    }
    return half4(half3(clamp(light, 0.0, 1.0)), 1.0);
}
"""
