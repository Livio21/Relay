package dev.relay.music.ui

/**
 * The materials that can lie on a cover, lit by one lamp and a window that stay where they are while
 * the cover turns. It is drawn twice, once for what it hides and once for the light it adds, because
 * light that is brighter than its own opacity is not drawn alike on every phone.
 */
internal const val COVER_MATERIAL_SHADER = """
uniform float v[11];
// 0,1 size in pixels   2,3 tilt in radians, right side and bottom sinking
// 4,5 how far the light has followed the finger, -1 to 1   6 material, 0 for none   7 shine, 1 is normal
// 8 is 0 for what the material hides of the cover, 1 for the light it adds, and above 2 for its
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
float glow(float2 d, float wide) { return exp(-dot(d, d) / (wide * wide)); }

half4 main(float2 at) {
    float2 uv = at / float2(v[0], v[1]);
    float2 p = uv * 2.0 - 1.0;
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
        // CD case: hard plastic, so the window is mirrored with sharp edges.
        float2 w = float2(d.x + 0.22 * d.y, d.y);
        float window = pane(w, float2(-0.043, -0.05), float2(0.036, 0.043), 0.004) + pane(w, float2(0.043, -0.05), float2(0.036, 0.043), 0.004)
                     + pane(w, float2(-0.043, 0.05), float2(0.036, 0.043), 0.004) + pane(w, float2(0.043, 0.05), float2(0.036, 0.043), 0.004);
        float strip = pane(w, float2(0.42, 0.0), float2(0.02, 0.5), 0.006);
        float near = glow(d, 0.24);
        float2 turned = float2(p.x * 0.8 + p.y * 0.6, p.y * 0.8 - p.x * 0.6);
        float scratch = smoothstep(0.985, 1.0, cloud(float2(turned.x * 2.0, turned.y * 260.0))) + smoothstep(0.985, 1.0, cloud(float2(turned.y * 1.6 + 5.0, turned.x * 240.0)));
        light = float3(0.96, 0.98, 1.0) * (0.42 * window + 0.22 * strip + 0.13 * near + 0.5 * scratch * near + 0.018);
        cover = 0.3 * window + 0.42 * spine + 0.5 * (smoothstep(0.079, 0.084, uv.x) - smoothstep(0.086, 0.092, uv.x));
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
    float bare = 0.0;
    if (worn > 0.0) {
        float seed = v[10];
        bool hard = (kind > 0.5 && kind < 1.5) || (kind > 3.5 && kind < 4.5) || (kind > 6.5 && kind < 8.5);
        float2 corner = max(abs(p) - 0.90, float2(0.0));
        float rough = 0.6 * cloud(p * 7.0 + seed) + 0.4 * cloud(p * 34.0 + seed);
        if (hard) {
            // Scratches show where the light passes over them, and the corners get dull.
            float2 lit = normalize(d + float2(0.0001));
            for (int i = 0; i < 14; i++) {
                float n = float(i) + seed;
                float there = step((float(i) + 0.5) / 14.0, worn);
                float2 a = float2(speck(float2(n, 1.3)), speck(float2(n, 7.9)));
                float turn = 6.2832 * speck(float2(n, 3.1));
                float size = 0.06 + 0.34 * speck(float2(n, 5.7)) * speck(float2(n, 9.2));
                float2 way = float2(cos(turn), sin(turn));
                float2 to = a + way * size + 0.02 * float2(-way.y, way.x) * sin(uv.x * 9.0);
                float thin = 0.0007 + 0.0011 * speck(float2(n, 2.2));
                float mark = 1.0 - smoothstep(thin * 0.4, thin * 1.8, line(uv, a, to));
                float catches = 0.12 + 0.88 * abs(dot(lit, float2(-way.y, way.x))) * glow(d, 0.42);
                light += there * mark * catches * 0.55;
            }
            float dull = smoothstep(0.03, 0.12, corner.x + corner.y + 0.05 * rough) * worn;
            float nick = (1.0 - smoothstep(0.0, 0.010 * worn, edge)) * smoothstep(0.62, 0.70, cloud(p * 11.0 + seed + 40.0));
            light = mix(light, float3(0.34), 0.5 * dull) + 0.45 * nick;
            cover = clamp(cover + 0.25 * dull + 0.3 * nick, 0.0, 1.0);
        } else {
            // Card: the print goes first at the edges and corners, then along a few folds and over the record.
            float reach = 0.022 * worn;
            bare = 1.0 - smoothstep(0.35 * reach, reach, edge + 0.020 * (rough - 0.42));
            bare = max(bare, smoothstep(0.10, 0.16, corner.x + corner.y + 0.10 * (rough - 0.5) + 0.07 * worn - 0.04));
            for (int i = 0; i < 3; i++) {
                float n = float(i) + seed;
                float there = smoothstep(0.25 + 0.25 * float(i), 0.45 + 0.25 * float(i), worn);
                float2 c = float2(step(0.5, speck(float2(n, 4.4))), step(0.5, speck(float2(n, 8.8))));
                float2 in2 = 1.0 - 2.0 * c;
                float one = 0.10 + 0.26 * speck(float2(n, 6.1));
                float two = 0.10 + 0.26 * speck(float2(n, 2.6));
                float2 bent = uv + 0.006 * (float2(cloud(uv * 14.0 + seed), cloud(uv * 14.0 + seed + 30.0)) - 0.5);
                float off = line(bent, c + float2(in2.x * one, 0.0), c + float2(0.0, in2.y * two));
                bare = max(bare, there * (1.0 - smoothstep(0.0006, 0.0034, off)) * (0.35 + 0.65 * rough));
                float2 across2 = normalize(float2(in2.x * two, in2.y * one));
                light += there * 0.16 * glow(d, 0.5) * exp(-off * off * 1600.0) * (0.5 + 0.5 * dot(across2, normalize(lamp - p + float2(0.001))));
            }
            float away = length(p);
            float ring = exp(-(away - 0.88) * (away - 0.88) * 1100.0) + 0.3 * exp(-(away - 0.30) * (away - 0.30) * 1800.0);
            bare = max(bare, ring * (0.35 + 0.65 * smoothstep(0.35, 0.75, rough)) * smoothstep(0.25, 0.7, cloud(p * 38.0 + seed)) * smoothstep(0.35, 1.0, worn) * 0.42);
            bare = clamp(bare, 0.0, 1.0) * 0.86;
            light = light * (1.0 - bare) + float3(0.90, 0.87, 0.81) * bare * (0.86 + 0.14 * cloud(p * 60.0));
            cover = max(cover, bare);
        }
    }
    if (v[8] < 0.5) return half4(0.0, 0.0, 0.0, half(cover));
    if (v[8] > 1.5) {
        // Only what mirrors the lamp: the hard and shiny materials.
        float most = max(light.r, max(light.g, light.b)) * (1.0 - bare);
        // The window in the glass is faint, so it is taken for more than it is.
        float shows = smoothstep(0.16, 0.6, (kind > 7.5 && kind < 8.5) ? most * 2.4 : most);
        if (kind < 0.5 || (kind > 1.5 && kind < 2.5) || (kind > 4.5 && kind < 6.5)) shows = 0.0;
        float3 tint = mix(light / max(most, 0.001), float3(1.0), 0.45);
        // The CD case only glows where the lamp stands in its window, so the cover stays in sight.
        float covers = 0.75;
        if (kind < 1.5 || (kind > 7.5 && kind < 8.5)) { shows *= exp(-dot(d, d) / 0.010); covers = 0.65; }
        // Comes in with the brightness, so nothing jumps when the screen starts to allow more.
        shows *= min((v[8] - 2.0) / 0.1, 1.0);
        return half4(half3(tint * (v[8] - 2.0 + covers) * shows), half(covers * shows));
    }
    return half4(half3(clamp(light, 0.0, 1.0)), 1.0);
}
"""
