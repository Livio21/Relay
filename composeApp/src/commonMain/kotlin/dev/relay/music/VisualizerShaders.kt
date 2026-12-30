package dev.relay.music

import dev.relay.music.settings.VisualizerChoice

/** How many numbers [visualizerShader] takes. The functions at its top say what each of them is. */
internal const val VISUALIZER_NUMBERS = 48

/** The side of the square picture that holds the cover. */
internal const val VISUALIZER_COVER_SIDE = 160

/**
 * Each visualizer is one pass over the picture without any memory of its own: what it needs to know
 * of the last seconds is in the picture `sound` that [SoundMemory] makes. Null for the ones that
 * are drawn some other way.
 */
internal fun visualizerShader(choice: VisualizerChoice): String? = when (choice) {
    VisualizerChoice.BARS -> BARS
    VisualizerChoice.STRINGS -> STRINGS
    VisualizerChoice.TUNNEL -> TUNNEL
    VisualizerChoice.HALO -> HALO
    VisualizerChoice.HILLS -> HILLS
    VisualizerChoice.KALEIDO -> KALEIDO
    VisualizerChoice.SPARKS -> SPARKS
    VisualizerChoice.OFF, VisualizerChoice.FLOW -> null
}?.let { SHADER_START + it + SHADER_END }

private const val SHADER_START = """
uniform float v[48];
uniform shader sound;
uniform shader cover;

float time() { return v[5]; }
float bass() { return v[6]; }
float middle() { return v[7]; }
float treble() { return v[8]; }
float kick() { return v[9]; }
float energy() { return v[10]; }
float own() { return v[11]; }
float whole() { return v[13]; }
float3 one() { return float3(v[14], v[15], v[16]); }
float3 two() { return float3(v[17], v[18], v[19]); }
float3 three() { return float3(v[20], v[21], v[22]); }

// How loud the notes at x, from low to high, were some thirtieths of a second ago.
float ago(float x, float rows) {
    float row = max(0.0, rows - v[12] + 1.0) * step(0.001, rows);
    return sound.eval(float2(clamp(x, 0.02, 0.98) * 64.0, min(row, 61.0) + 0.5)).r;
}
float band(float x) { return ago(x, 0.0); }
float wave(float x) { return sound.eval(float2(clamp(x, 0.01, 0.99) * 64.0, 62.5)).r * 2.0 - 1.0; }
float peak(float x) { return sound.eval(float2(clamp(x, 0.02, 0.98) * 64.0, 63.5)).r; }
float3 ofCover(float2 at) { return cover.eval(clamp(at, 0.0, 1.0) * 159.0 + 0.5).rgb; }
float3 shade(float x) {
    x = clamp(x, 0.0, 1.0);
    return x < 0.5 ? mix(one(), two(), x * 2.0) : mix(two(), three(), x * 2.0 - 1.0);
}
float chance(float n) { return fract(sin(n * 91.7) * 4375.85); }
float2 turned(float2 p, float by) {
    float c = cos(by);
    float s = sin(by);
    return float2(c * p.x - s * p.y, s * p.x + c * p.y);
}
"""

private const val SHADER_END = """
half4 main(float2 at) {
    float2 p = (at - float2(v[2], v[3])) / v[4];
    p.y = -p.y;
    // The bars and the strings use the whole of a wide place.
    p.x /= v[46];
    // Under a finger the picture is drawn towards it.
    float2 finger = p - float2(v[27], v[28]);
    p -= finger * v[29] * 0.75 * exp(-dot(finger, finger) * 3.0);
    float3 light = max(picture(p), float3(0.0));
    light /= 1.0 + max(0.0, max(light.r, max(light.g, light.b)) - 0.85) * 0.8;
    light = min(light, float3(1.0));
    float amount = max(light.r, max(light.g, light.b));
    float rest = v[26] * (1.0 - amount);
    return half4(half3(float3(v[23], v[24], v[25]) * rest + light), half(rest + amount));
}
"""

private const val BARS = """
float3 picture(float2 p) {
    float n = own();
    float x = p.x * 0.5 / 0.94 + 0.5;
    if (x < 0.0 || x > 1.0) return float3(0.0);
    float id = (floor(x * n) + 0.5) / n;
    float across = abs(fract(x * n) - 0.5) * 2.0;
    float high = band(id);
    float tallest = 1.15 + 0.95 * whole();
    float y = p.y + 0.42 + 0.55 * whole();
    float inside = smoothstep(0.78, 0.66, across);
    float top = tallest * high + 0.02;
    float body = inside * step(0.0, y) * smoothstep(top + 0.012, top, y);
    float3 c = shade(y / tallest * 0.9 + 0.1) * body * (0.55 + 0.6 * y / max(top, 0.05));
    float mark = tallest * peak(id) + 0.045;
    c += shade(0.95) * inside * smoothstep(0.014, 0.006, abs(y - mark)) * 0.9;
    float mirrored = inside * step(0.0, -y) * smoothstep(top * 0.6 + 0.02, top * 0.6, -y) * exp(min(y, 0.0) * 4.5);
    c += shade(0.15) * mirrored * 0.5;
    c += shade(id) * high * high * 0.22 * exp(-abs(y - top * 0.5) * 2.2) * (0.7 + 0.5 * kick());
    return c;
}
"""

private const val STRINGS = """
float3 picture(float2 p) {
    float3 c = float3(0.0);
    float held = smoothstep(1.05, 0.55, abs(p.x));
    for (int i = 0; i < 12; i++) {
        float f = float(i);
        if (f >= own()) break;
        float g = (f + 0.5) / own();
        float loud = band(g * 0.85);
        float reach = (0.07 + 0.75 * loud) * held;
        float sway = (wave(fract((p.x * 0.5 + 0.5) * 0.9 + f * 0.037)) * 0.55
            + 0.55 * sin(p.x * (2.0 + f * 0.55) + time() * (0.9 + 0.13 * f) + f * 1.7)) * reach;
        float y = p.y - (g - 0.5) * (1.1 + 1.2 * whole()) * (1.0 + 0.12 * kick()) - sway * (0.42 + 0.25 * whole());
        float away = abs(y);
        c += shade(g) * (0.004 * (1.0 + 2.2 * loud) / (away + 0.004) + 0.10 * loud * exp(-away * 9.0)) * (0.35 + 0.65 * held);
    }
    return c;
}
"""

private const val TUNNEL = """
float3 picture(float2 p) {
    p -= 0.16 * float2(sin(time() * 0.31), cos(time() * 0.27));
    float r = length(p) + 0.0001;
    float a = atan(p.y, p.x) + time() * 0.09 + 0.25 * sin(time() * 0.2 + 1.2 / (r + 0.4));
    float n = own();
    float s = (a / 6.28318 + 0.5) * n;
    float id = mod(floor(s), n);
    float m = abs(id / n * 2.0 - 1.0);
    float z = (0.55 / r + time() * 0.55) * 3.0;
    float h = ago(m * 0.9 + 0.03, clamp(r * 22.0, 0.0, 58.0));
    h *= h * 1.35;
    float panel = smoothstep(0.5, 0.40, abs(fract(s) - 0.5)) * smoothstep(0.5, 0.36, abs(fract(z) - 0.5));
    float fog = smoothstep(0.03, 0.5, r);
    float lit = panel * (0.08 + h * (1.5 + 0.35 * chance(id + mod(floor(z), 97.0) * 7.0))) * fog;
    float3 c = shade(m * 0.6 + 0.4 * h) * lit * 1.6;
    c += shade(0.7) * (0.018 + 0.05 * bass() + 0.03 * kick()) / (r * r + 0.05) * 0.5;
    return c + shade(m) * h * h * 0.25 * fog;
}
"""

private const val HALO = """
float3 picture(float2 p) {
    float r = length(p);
    float ring = own() * (1.0 + 0.05 * kick() + 0.05 * bass());
    float m = abs(atan(p.x, p.y)) / 3.14159;
    float id = (floor(m * 44.0) + 0.5) / 44.0;
    float across = abs(fract(m * 44.0) - 0.5) * 2.0;
    float longest = 0.03 + 0.5 * band(id * 0.94);
    float d = r - ring;
    float ray = smoothstep(0.72, 0.5, across) * smoothstep(-0.004, 0.004, d - 0.02) * smoothstep(longest + 0.03, longest + 0.015, d);
    float3 c = shade(id * 0.5 + d * 1.1) * ray * (0.6 + 0.8 * d / longest);
    float soft = ago(m * 0.94, max(0.0, d) * 26.0 + 1.0);
    c += shade(m * 0.8 + 0.1) * soft * soft * 0.75 * exp(-max(d, 0.0) * 2.1) * smoothstep(-0.02, 0.05, d);
    c += shade(0.6) * 0.010 / (abs(d) + 0.012) * (0.5 + 0.5 * energy());
    if (d < 0.0 && whole() > 0.0) {
        float2 q = turned(p, time() * 0.12) / ring * 0.5 + 0.5;
        c = mix(c, ofCover(float2(q.x, 1.0 - q.y)) * (0.8 + 0.15 * energy()), smoothstep(0.0, -0.012, d));
    }
    return c;
}
"""

private const val HILLS = """
float3 picture(float2 p) {
    float horizon = 0.34;
    float3 c = mix(one() * 0.22, two() * 0.55, exp(-abs(p.y - horizon) * 2.4)) * (0.55 + 0.5 * energy());
    float sun = length(p - float2(0.0, horizon + 0.42));
    float size = 0.24 + 0.05 * bass() + 0.03 * kick();
    c += three() * (smoothstep(size + 0.008, size, sun) * 0.8 + 0.055 / (sun * sun + 0.09) * (0.6 + 0.6 * bass()));
    for (int i = 0; i < 30; i++) {
        float f = float(i);
        float z = 0.52 + f * (0.10 + f * 0.011);
        float x = p.x * z * 0.33;
        float m = abs(x);
        float g = ago(m * 1.05, f * 1.7);
        float y = horizon - 1.05 / z + own() * g * (0.25 + smoothstep(0.02, 0.5, m)) / z * 0.95
            + 0.03 * sin(x * 9.0 + f * 0.9 + time() * 0.2) / z;
        if (p.y < y) {
            float fog = exp(-f * 0.075);
            float3 ground = mix(shade(0.15 + g * 0.85), one() * 0.35, clamp((y - p.y) * z * 1.5, 0.0, 1.0));
            c = mix(two() * 0.35 + three() * 0.12, ground * (0.35 + 0.95 * g), fog);
            c += shade(0.9) * smoothstep(0.022, 0.0, (y - p.y) * z) * (0.12 + 0.5 * g) * fog;
            break;
        }
    }
    return c;
}
"""

private const val KALEIDO = """
float3 picture(float2 p) {
    float n = own();
    p = turned(p, time() * 0.07);
    float r = length(p);
    float slice = 6.28318 / n;
    float a = abs(mod(atan(p.y, p.x), slice) - slice * 0.5);
    r *= 1.0 - 0.16 * ago(0.1, r * 20.0) - 0.05 * kick();
    float2 q = turned(float2(cos(a), sin(a)) * r, time() * 0.11 + 0.35 * middle()) * 0.62 + float2(sin(time() * 0.17), cos(time() * 0.13)) * 0.42;
    float3 seen = ofCover(abs(fract(q * 0.5 + 0.25) * 2.0 - 1.0));
    float g = dot(seen, float3(0.3, 0.6, 0.1));
    float3 c = mix(seen, shade(g * 1.2) * (g * 1.1 + 0.15), 0.35);
    c *= 0.42 + 0.95 * ago(a / slice * 1.8, r * 16.0) + 0.2 * energy();
    return c + shade(0.8) * pow(max(0.0, 1.0 - abs(sin(a * n * 0.5 + r * 5.0 - time() * 0.6))), 10.0) * (0.12 + 0.8 * treble());
}
"""

private const val SPARKS = """
float3 picture(float2 p) {
    float3 c = float3(0.0);
    for (int l = 0; l < 3; l++) {
        float f = float(l);
        float z = fract(f / 3.0 + time() * 0.05);
        float2 g = turned(p, f * 2.1 + time() * 0.02) * (6.0 * (1.0 - z) + 0.6);
        float n = chance(dot(floor(g), float2(1.3, 7.1)) + f * 13.0);
        float2 o = fract(g) - 0.5 - 0.55 * (float2(n, chance(n * 9.0)) - 0.5);
        float loud = band(n);
        c += shade(n) * 0.0045 / (dot(o, o) + 0.0022) * step(0.55, n) * (0.10 + 1.1 * loud * loud)
            * smoothstep(0.0, 0.3, z) * smoothstep(1.0, 0.7, z) * smoothstep(0.5, 0.3, max(abs(o.x), abs(o.y)));
    }
    for (int j = 0; j < 4; j++) {
        float2 from = float2(v[30 + j * 4], v[31 + j * 4]);
        float t = v[32 + j * 4];
        float strong = v[33 + j * 4];
        if (t >= 1.6) continue;
        float fade = 1.0 - t / 1.6;
        fade *= fade;
        float2 q = p - from;
        float d = length(q);
        float reach = (1.0 - exp(-t * 2.4)) * 1.15 * (0.5 + 0.7 * strong);
        if (d > reach + 0.35) continue;
        for (int i = 0; i < 18; i++) {
            float f = float(i);
            if (f >= own()) break;
            float n = chance(f + from.x * 37.0 + from.y * 11.0);
            float a = 6.28318 * (f + n * 0.7) / own();
            float2 o = q - float2(cos(a), sin(a)) * reach * (0.45 + 0.55 * chance(n * 7.0)) + float2(0.0, 0.22 * t * t);
            c += shade(n) * 0.0024 / (dot(o, o) + 0.0005) * fade * 0.6;
        }
        c += shade(0.7) * 0.10 * fade * exp(-d * 3.5) * strong * smoothstep(reach + 0.35, reach, d);
    }
    return c + shade(0.3) * (0.05 + 0.22 * bass()) * exp(-length(p) * 1.6) * 0.6;
}
"""
