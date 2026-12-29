package dev.relay.music.ui

/**
 * The materials that can lie on a cover, lit by one lamp and a window that stay where they are while
 * the cover turns. It is drawn twice, once for what it hides and once for the light it adds, because
 * light that is brighter than its own opacity is not drawn alike on every phone.
 */
internal const val COVER_MATERIAL_SHADER = """
uniform float v[9];
// 0,1 size in pixels   2,3 tilt in radians, right side and bottom sinking
// 4,5 how far the light has followed the finger, -1 to 1   6 material, 1 to 5   7 shine, 1 is normal
// 8 is 0 for what the material hides of the cover, 1 for the light it adds, and above 2 for its
// brightest parts alone, 1 more than how bright they get (1 is normal white)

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
    if (kind < 1.5) {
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

    if (kind < 1.5) {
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
    if (v[8] < 0.5) return half4(0.0, 0.0, 0.0, half(clamp(cover * min(much, 1.0), 0.0, 1.0)));
    if (v[8] > 1.5) {
        // Only what mirrors the lamp: the CD case, the foil and the metal.
        float most = max(light.r, max(light.g, light.b)) * much;
        float shows = smoothstep(0.16, 0.6, most);
        if ((kind > 1.5 && kind < 2.5) || kind > 4.5) shows = 0.0;
        float3 tint = mix(light * much / max(most, 0.001), float3(1.0), 0.45);
        // The CD case only glows where the lamp stands in its window, so the cover stays in sight.
        float covers = 0.75;
        if (kind < 1.5) { shows *= exp(-dot(d, d) / 0.010); covers = 0.65; }
        // Comes in with the brightness, so nothing jumps when the screen starts to allow more.
        shows *= min((v[8] - 2.0) / 0.1, 1.0);
        return half4(half3(tint * (v[8] - 2.0 + covers) * shows), half(covers * shows));
    }
    return half4(half3(clamp(light * much, 0.0, 1.0)), 1.0);
}
"""
