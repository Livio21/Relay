/* Three of the app's visualisers, taken from its own code (VisualizerShaders.kt). */
export const LOOK_START = `varying vec2 u;uniform float v[8],own,w;uniform vec3 c[3];uniform vec4 at;uniform sampler2D sound,cover;
#define time() v[0]
#define bass() v[1]
#define kick() v[2]
#define energy() v[3]
// How loud the notes at x, from low to high, were some thirtieths of a second ago.
float ago(float x,float rows){float row=max(0.,rows-v[4]+1.)*step(.001,rows);return texture2D(sound,(vec2(clamp(x,.02,.98)*64.,min(row,61.)+.5))/64.).r;}
float band(float x){return ago(x,0.);}
vec3 ofCover(vec2 p){p=clamp(p,0.,1.);return pow(texture2D(cover,vec2(p.x,1.-p.y)).rgb,vec3(1./2.2));}
vec3 one(){return c[0];} vec3 two(){return c[1];} vec3 three(){return c[2];}
vec3 shade(float x){x=clamp(x,0.,1.);return x<.5?mix(one(),two(),x*2.):mix(two(),three(),x*2.-1.);}
float chance(float n){return fract(sin(n*91.7)*4375.85);}
vec2 turned(vec2 p,float by){float c=cos(by),s=sin(by);return vec2(c*p.x-s*p.y,s*p.x+c*p.y);}
`;
export const LOOK_END = `
void main(){
  vec3 light=max(picture((u-at.xy)*at.zw),vec3(0.));
  light/=1.+max(0.,max(light.r,max(light.g,light.b))-.85)*.8;
  light=min(light,vec3(1.));
  float amount=max(light.r,max(light.g,light.b));
  gl_FragColor=vec4(vec3(.02)*(1.-amount)+light,w);
}`;
export const HALO = `
vec3 picture(vec2 p) {
    float r = length(p);
    float ring = own * (1.0 + 0.05 * kick() + 0.05 * bass());
    float m = abs(atan(p.x, p.y)) / 3.14159;
    float id = (floor(m * 44.0) + 0.5) / 44.0;
    float across = abs(fract(m * 44.0) - 0.5) * 2.0;
    float longest = 0.03 + 0.5 * band(id * 0.94);
    float d = r - ring;
    float ray = smoothstep(0.72, 0.5, across) * smoothstep(-0.004, 0.004, d - 0.02) * smoothstep(longest + 0.03, longest + 0.015, d);
    vec3 c = shade(id * 0.5 + d * 1.1) * ray * (0.6 + 0.8 * d / longest);
    float soft = ago(m * 0.94, max(0.0, d) * 26.0 + 1.0);
    c += shade(m * 0.8 + 0.1) * soft * soft * 0.75 * exp(-max(d, 0.0) * 2.1) * smoothstep(-0.02, 0.05, d);
    c += shade(0.6) * 0.010 / (abs(d) + 0.012) * (0.5 + 0.5 * energy());
    if (d < 0.0 && true) {
        vec2 q = turned(p, time() * 0.12) / ring * 0.5 + 0.5;
        c = mix(c, ofCover(vec2(q.x, 1.0 - q.y)) * (0.8 + 0.15 * energy()), smoothstep(0.0, -0.012, d));
    }
    return c;
}
`;
export const HILLS = `
vec3 picture(vec2 p) {
    float horizon = 0.34;
    vec3 c = mix(one() * 0.22, two() * 0.55, exp(-abs(p.y - horizon) * 2.4)) * (0.55 + 0.5 * energy());
    float sun = length(p - vec2(0.0, horizon + 0.42));
    float size = 0.24 + 0.05 * bass() + 0.03 * kick();
    c += three() * (smoothstep(size + 0.008, size, sun) * 0.8 + 0.055 / (sun * sun + 0.09) * (0.6 + 0.6 * bass()));
    for (int i = 0; i < 30; i++) {
        float f = float(i);
        float z = 0.52 + f * (0.10 + f * 0.011);
        float x = p.x * z * 0.33;
        float m = abs(x);
        float g = ago(m * 1.05, f * 1.7);
        float y = horizon - 1.05 / z + own * g * (0.25 + smoothstep(0.02, 0.5, m)) / z * 0.95
            + 0.03 * sin(x * 9.0 + f * 0.9 + time() * 0.2) / z;
        if (p.y < y) {
            float fog = exp(-f * 0.075);
            vec3 ground = mix(shade(0.15 + g * 0.85), one() * 0.35, clamp((y - p.y) * z * 1.5, 0.0, 1.0));
            c = mix(two() * 0.35 + three() * 0.12, ground * (0.35 + 0.95 * g), fog);
            c += shade(0.9) * smoothstep(0.022, 0.0, (y - p.y) * z) * (0.12 + 0.5 * g) * fog;
            break;
        }
    }
    return c;
}
`;
export const TUNNEL = `
vec3 picture(vec2 p) {
    p -= 0.16 * vec2(sin(time() * 0.31), cos(time() * 0.27));
    float r = length(p) + 0.0001;
    float a = atan(p.y, p.x) + time() * 0.09 + 0.25 * sin(time() * 0.2 + 1.2 / (r + 0.4));
    float n = own;
    float s = (a / 6.28318 + 0.5) * n;
    float id = mod(floor(s), n);
    float m = abs(id / n * 2.0 - 1.0);
    float z = (0.55 / r + time() * 0.55) * 3.0;
    float h = ago(m * 0.9 + 0.03, clamp(r * 22.0, 0.0, 58.0));
    h *= h * 1.35;
    float panel = smoothstep(0.5, 0.40, abs(fract(s) - 0.5)) * smoothstep(0.5, 0.36, abs(fract(z) - 0.5));
    float fog = smoothstep(0.03, 0.5, r);
    float lit = panel * (0.08 + h * (1.5 + 0.35 * chance(id + mod(floor(z), 97.0) * 7.0))) * fog;
    vec3 c = shade(m * 0.6 + 0.4 * h) * lit * 1.6;
    c += shade(0.7) * (0.018 + 0.05 * bass() + 0.03 * kick()) / (r * r + 0.05) * 0.5;
    return c + shade(m) * h * h * 0.25 * fog;
}
`;
