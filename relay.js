/* Relay website. One scroll position moves everything: titles, words, colours and the 3D stage. */
import * as T from "./three.module.min.js";
import { LOOK_START, LOOK_END, HALO, HILLS, TUNNEL } from "./visuals.js";
import { themes, themed, songs, drawCover, wallCover, hueOf, real, screens, coloursOf, rolls, wheelFace, wheelDisc, wheelKeys, clickWheel, brushed, wear, sheen } from "./pictures.js";

const $ = (s, e = document) => e.querySelector(s),
  $$ = (s, e = document) => [...e.querySelectorAll(s)],
  { sin, cos, PI, abs, min, max, floor, hypot } = Math,
  clamp = (v, a = 0, b = 1) => max(a, min(b, v)),
  mix = (a, b, f) => a + (b - a) * f,
  ease = (v) => ((v = clamp(v)), v * v * (3 - 2 * v)),
  rnd = (i, k = 1) => {
    const s = sin(i * 127.1 + k * 311.7) * 43758.5453;
    return s - floor(s);
  },
  calm = matchMedia("(prefers-reduced-motion:reduce)").matches;

/* ---------- the stops: written in index.html, one button is one stop ---------- */
const root = document.documentElement,
  tx = $$(".tx"),
  tb = $$("#ts a"),
  ids = tx.map((t) => t.id),
  steps = tx.map((t) => $$(".steps button", t)),
  /* show, mat and player are lists of names that take turns: n is the one showing, e how far the next one has come */
  stops = tx.flatMap((t, i) =>
    (steps[i].length ? steps[i] : [t]).map((b, j) => {
      const [show, mat, player] = ["show", "mat", "player"].map((k) => b.dataset[k]?.split(" ") || []);
      return { i, j, show, mat, player, ground: b.dataset.ground || t.dataset.ground, turns: max(show.length, mat.length, player.length), n: 0, e: 0, since: 0 };
    }),
  ),
  coming = (s, k) => s[k][(s.n + 1) % s[k].length],
  share = (s, k, name) => (s[k][s.n % s[k].length] === name ? 1 - ease(s.e) : 0) + (coming(s, k) === name ? ease(s.e) : 0),
  first = ids.map((_, i) => stops.findIndex((s) => s.i === i));

/* ---------- 3D stage ---------- */
let gl;
try {
  gl = new T.WebGLRenderer({ canvas: $("#gl"), antialias: true, powerPreference: "high-performance" });
} catch {
  root.classList.remove("js"); // no 3D here: the page becomes a plain column of the same words
  throw new Error("Relay: this browser has no WebGL");
}
gl.toneMapping = T.NeutralToneMapping;
const scene = new T.Scene(),
  FOV = 26,
  camera = new T.PerspectiveCamera(FOV, 1, 5, 120),
  DIST = 5 / Math.tan((FOV * PI) / 360); // 10 units tall at depth 0

/* a photo studio made of soft boxes, for reflections */
{
  const room = new T.Scene(),
    wall = (c, x, y, z, w, h) => {
      const m = new T.Mesh(new T.PlaneGeometry(w, h), new T.MeshBasicMaterial({ color: new T.Color(c, c, c * 1.04), side: T.DoubleSide }));
      m.position.set(x, y, z);
      m.lookAt(0, 0, 0);
      room.add(m);
    };
  room.add(new T.Mesh(new T.SphereGeometry(30, 24, 16), new T.MeshBasicMaterial({ color: new T.Color(0.32, 0.34, 0.38), side: T.BackSide })));
  wall(7, 0, 12, 4, 14, 5);
  wall(4, -13, 3, 6, 4, 12);
  wall(3, 13, 1, 5, 3, 14);
  wall(2.2, 2, -6, 14, 16, 2);
  wall(5, 7, 7, 12, 3, 3);
  scene.environment = new T.PMREMGenerator(gl).fromScene(room, 0.03).texture;
  scene.environmentIntensity = 0.75;
}
const key = new T.DirectionalLight(0xffffff, 1.9);
key.position.set(-5, 8, 12);
scene.add(key);

/* flat ground: the next section's colour opens as a circle from the thing in focus, its edge moved by the song */
const ground = new T.Mesh(
  new T.PlaneGeometry(2, 2),
  new T.ShaderMaterial({
    depthTest: false,
    depthWrite: false,
    uniforms: { a: { value: new T.Color() }, b: { value: new T.Color() }, r: { value: 0 }, o: { value: new T.Vector2() }, asp: { value: 1 }, size: { value: 0 }, t: { value: 0 }, k: { value: 0 }, ring: { value: new T.Vector4() }, rc: { value: new T.Color() } },
    vertexShader: "varying vec2 u;void main(){u=uv;gl_Position=vec4(position.xy,1.,1.);}",
    fragmentShader: `varying vec2 u;uniform vec3 a,b,rc;uniform vec2 o;uniform vec4 ring;uniform float r,asp,t,k,size;
      void main(){vec2 d=(u-o)*vec2(asp,1.);float l=length(d),g=atan(d.y,d.x);
      float w=(sin(g*7.+t*2.)+sin(g*13.-t*3.)*.6)*k*.02*min(r*3.,1.);
      float e=fwidth(l);vec3 c=mix(b,a,smoothstep(-e,e,l-r-w));
      for(int i=0;i<4;i++){float q=ring[i];if(q>0.&&q<1.){float s=size*(.75+q*.75),h=.007*(1.-q);c=mix(c,rc,(1.-smoothstep(h,h+e,abs(l-s)))*(1.-q)*(1.-q)*.7);}}
      gl_FragColor=vec4(c,1.);
      #include <colorspace_fragment>
      }`,
  }),
);
ground.frustumCulled = false;
ground.renderOrder = -10;
scene.add(ground);

/* ---------- pictures as textures ---------- */
const canvas = (w, h = w) => Object.assign(document.createElement("canvas"), { width: w, height: h });
function picture(w, h, colour = true) {
  const c = canvas(w, h),
    t = new T.CanvasTexture(c);
  if (colour) t.colorSpace = T.SRGBColorSpace;
  t.anisotropy = 8;
  return { g: c.getContext("2d"), t, w, h };
}
const cover = picture(1024),
  small = picture(256),
  std = picture(780, 1676),
  whl = picture(780, 1676),
  pock = picture(978, 738),
  tape = picture(1210, 580),
  card = picture(960, 1200),
  mac = picture(1440, 900),
  shelf = [0, 1].map(() => picture(780, 1676)), // the community, inside the app
  skins = themes.map(() => picture(585, 1257)),
  wearT = picture(1024),
  sheenT = picture(512),
  /* pictures wait here and are drawn one a frame, so opening the page and changing the song never make it stop */
  once = [[wearT, () => wear(wearT.g, 1024)]],
  drawn = (w, h, draw) => {
    // a picture that never changes
    const p = picture(w, h);
    once.push([p, () => draw(p.g, w, h)]);
    return p.t;
  };
let screensLeft = [];
function drawNext() {
  const next = screensLeft.shift() || once.shift();
  if (!next) return false;
  next[1]();
  next[0].t.needsUpdate = true;
  gl.initTexture(next[0].t); // on the graphics card now, not when it first comes into view
  return true;
}
sheen(sheenT.g, 512);

/* ---------- shapes ---------- */
function rounded(w, h, r, S = T.Shape) {
  const s = new S(),
    x = -w / 2,
    y = -h / 2;
  s.moveTo(x + r, y);
  s.lineTo(x + w - r, y);
  s.absarc(x + w - r, y + r, r, -PI / 2, 0);
  s.lineTo(x + w, y + h - r);
  s.absarc(x + w - r, y + h - r, r, 0, PI / 2);
  s.lineTo(x + r, y + h);
  s.absarc(x + r, y + h - r, r, PI / 2, PI);
  s.lineTo(x, y + r);
  s.absarc(x + r, y + r, r, PI, PI * 1.5);
  return s;
}
/* a slab with soft edges, its front at z = d / 2 */
function slab(w, h, d, r, bevel = 0.03, holes = []) {
  const s = rounded(w - bevel * 2, h - bevel * 2, max(0.01, r - bevel));
  s.holes = holes;
  const g = new T.ExtrudeGeometry(s, { depth: d - bevel * 2, bevelThickness: bevel, bevelSize: bevel, bevelSegments: 4, curveSegments: 20 });
  g.translate(0, 0, -d / 2 + bevel);
  return g;
}
/* a flat sheet with rounded corners and the picture stretched over it */
function sheet(w, h, r) {
  const g = new T.ShapeGeometry(rounded(w, h, r), 16),
    p = g.attributes.position,
    u = g.attributes.uv;
  for (let i = 0; i < p.count; i++) u.setXY(i, p.getX(i) / w + 0.5, p.getY(i) / h + 0.5);
  return g;
}
const std3 = (o) => new T.MeshPhysicalMaterial(o),
  put = (g, geo, mat, x = 0, y = 0, z = 0) => {
    const m = new T.Mesh(geo, mat);
    m.position.set(x, y, z);
    g.add(m);
    return m;
  },
  lit = (t) => new T.MeshBasicMaterial({ map: t, toneMapped: false });

/* ---------- the album: a sleeve, its record, and three things it can be made of ---------- */
const album = new T.Group(),
  disc = new T.Group();
const edge = std3({ roughness: 0.6 }),
  face = std3({ map: cover.t, roughness: 0.5, envMapIntensity: 0.8 });
put(album, slab(2, 2, 0.07, 0.03, 0.012), edge);
put(album, new T.PlaneGeometry(1.975, 1.975), face, 0, 0, 0.0365);
const caseG = new T.Group(),
  wornM = new T.Mesh(new T.PlaneGeometry(1.975, 1.975), std3({ map: wearT.t, transparent: true, roughness: 1 }));
wornM.position.z = 0.039;
album.add(caseG, wornM);
{
  const clear = std3({ color: 0xffffff, transparent: true, opacity: 0.13, roughness: 0.04, clearcoat: 1, clearcoatRoughness: 0.02, depthWrite: false }),
    dark = std3({ color: 0x101215, roughness: 0.25, clearcoat: 1 });
  put(caseG, slab(2.3, 2.08, 0.17, 0.035, 0.018), clear, -0.1, 0, 0.0);
  put(caseG, slab(0.19, 2.04, 0.1, 0.01, 0.008), dark, -1.13, 0, 0);
  for (let i = 0; i < 26; i++) put(caseG, new T.BoxGeometry(0.1, 0.016, 0.02), dark, -1.15, -0.94 + i * 0.075, 0.055);
  for (const y of [0.55, -0.55]) for (const s of [1, -1]) put(caseG, slab(0.24, 0.035, 0.02, 0.012, 0.004), clear, 0.55 * s, y > 0 ? 1.0 : -1.0, 0.07);
}
{
  const vinyl = std3({ color: 0x0b0c0e, roughness: 0.34, clearcoat: 0.6, clearcoatRoughness: 0.25 }),
    groove = new T.MeshBasicMaterial({ color: 0x2b2f34 });
  const spin = new T.Group();
  const body = put(spin, new T.CylinderGeometry(0.95, 0.95, 0.018, 96), vinyl);
  body.rotation.x = PI / 2;
  for (const r of [0.9, 0.74, 0.62, 0.5, 0.4]) put(spin, new T.RingGeometry(r, r + 0.004, 96), groove, 0, 0, 0.0105);
  put(spin, new T.CircleGeometry(0.32, 64), lit(small.t), 0, 0, 0.011);
  put(spin, new T.CircleGeometry(0.022, 24), new T.MeshBasicMaterial({ color: 0x0b0c0e }), 0, 0, 0.012);
  disc.add(spin);
  put(disc, new T.RingGeometry(0.33, 0.945, 96), new T.MeshBasicMaterial({ map: sheenT.t, transparent: true, blending: T.AdditiveBlending, depthWrite: false }), 0, 0, 0.0125);
  disc.userData.spin = spin;
  album.add(disc);
}
/* light sliding over the front: a white band on plastic, or the app's foil, small shards that each split the light their own way */
const shine = new T.Mesh(
  new T.PlaneGeometry(1.975, 1.975),
  new T.ShaderMaterial({
    transparent: true,
    depthWrite: false,
    blending: T.CustomBlending,
    blendSrc: T.OneFactor,
    blendDst: T.OneMinusSrcAlphaFactor,
    uniforms: { foil: { value: 0 }, k: { value: 0 }, tilt: { value: new T.Vector2() } },
    vertexShader: "varying vec2 u;void main(){u=uv;gl_Position=projectionMatrix*modelViewMatrix*vec4(position,1.);}",
    fragmentShader: `varying vec2 u;uniform float foil,k;uniform vec2 tilt;
      float speck(vec2 p){vec3 q=fract(vec3(p.x,p.y,p.x)*.1031);q+=dot(q,q.yzx+33.33);return fract((q.x+q.y)*q.z);}
      float glow(vec2 d,float w){return exp(-dot(d,d)/(w*w));}
      void main(){vec3 c;float hides=0.;
      if(foil>.5){
        vec2 p=(u*2.-1.)*vec2(1.,-1.),d=p*.3+tilt*.6+vec2(.08,.1),g=p*10.,cell=floor(g),mine;float first=9.,second=9.;
        for(int y=-1;y<=1;y++)for(int x=-1;x<=1;x++){vec2 q=cell+vec2(x,y),o=q+vec2(speck(q+40.),speck(q+83.))-g;float far=dot(o,o);
          if(far<first){second=first;first=far;mine=q;}else if(far<second)second=far;}
        float turn=6.2832*speck(mine+61.);vec2 way=vec2(cos(turn),sin(turn));
        float order=dot(d,way)*3.6+2.2*length(d)+.22*speck(mine+17.);
        vec3 bands=.5+.5*cos(6.2832*(order+vec3(0.,.33,.67)));
        float flash=pow(.5+.5*cos(dot(d,way)*21.+turn),3.),seam=1.-smoothstep(0.,.05,sqrt(second)-sqrt(first)),near=.3+.9*glow(d,.4);
        c=(.12+.88*bands)*near*(.12+.75*flash)+.24*glow(d,.08)+.05*seam*near;hides=.08+.3*near*flash;
      }else{float s=u.x*.8+u.y*.45+tilt.x*1.7+tilt.y*.7;
        float a=smoothstep(.0,.13,s)*(1.-smoothstep(.2,.34,s)),b=smoothstep(.42,.45,s)*(1.-smoothstep(.47,.52,s));c=vec3(a*.2+b*.12);}
      gl_FragColor=vec4(c*k,hides*k);}`,
  }),
);
album.add(shine);
scene.add(album);

/* ---------- the players ---------- */
const metal = std3({ color: 0x9aa1a9, metalness: 1, roughness: 0.28 }),
  black = std3({ color: 0x0a0b0d, roughness: 0.22, clearcoat: 1, clearcoatRoughness: 0.08 }),
  cream = std3({ color: 0xede8dc, roughness: 0.5 }),
  flatPic = (t) => new T.MeshBasicMaterial({ map: t, transparent: true, toneMapped: false, depthWrite: false });
const turning = []; // things that turn with the song
function phone(map) {
  const g = new T.Group();
  put(g, slab(2.06, 4.22, 0.2, 0.3, 0.05), metal);
  put(g, slab(2.0, 4.16, 0.02, 0.27, 0.004), black, 0, 0, 0.1);
  put(g, sheet(1.88, 4.04, 0.22), lit(map), 0, 0, 0.1125);
  put(g, new T.CircleGeometry(0.045, 24), black, 0, 1.9, 0.114);
  // its back, seen while it turns
  put(g, slab(0.62, 1.16, 0.06, 0.2, 0.02), black, -0.6, 1.38, -0.12);
  for (const y of [1.66, 1.1]) {
    put(g, new T.CylinderGeometry(0.2, 0.2, 0.05, 32), metal, -0.6, y, -0.16).rotation.x = PI / 2;
    put(g, new T.CylinderGeometry(0.15, 0.15, 0.06, 32), black, -0.6, y, -0.165).rotation.x = PI / 2;
  }
  for (const y of [0.95, 0.45]) put(g, slab(0.05, y > 0.9 ? 0.3 : 0.55, 0.08, 0.02, 0.01), metal, 1.045, y, 0);
  return g;
}
const players = {};
players.standard = phone(std.t);
players.wheel = phone(whl.t);
{
  // the app's wheel, standing a little out of the screen
  const w = new T.Group();
  put(w, new T.CircleGeometry(0.776, 96), flatPic(drawn(1024, 1024, wheelFace)));
  const kn = new T.Group();
  put(kn, new T.CylinderGeometry(0.545, 0.55, 0.05, 96), black).rotation.x = PI / 2;
  put(kn, new T.CircleGeometry(0.543, 96), flatPic(drawn(1024, 1024, wheelDisc)), 0, 0, 0.0255);
  w.add(kn);
  turning.push([kn, 0.5]);
  put(w, new T.CircleGeometry(0.776, 96), flatPic(drawn(1024, 1024, wheelKeys)), 0, 0, 0.027);
  w.position.set(0, -0.86, 0.118);
  players.wheel.add(w);
}
{
  /* the cassette, in the app's own measures: 268 by 172, dark grey, the cover on its label */
  const g = (players.cassette = new T.Group()),
    k = 4.1 / 268,
    px = (x) => (x - 134) * k,
    py = (y) => (86 - y) * k,
    grey = std3({ color: 0x3a3c40, roughness: 0.42, clearcoat: 0.35, clearcoatRoughness: 0.4 }),
    darker = std3({ color: 0x25272a, roughness: 0.4, clearcoat: 0.3 });
  put(g, slab(4.1, 172 * k, 0.32, 9 * k, 0.045), grey);
  put(g, sheet(242 * k, 116 * k, 4 * k), std3({ map: tape.t, roughness: 0.8 }), px(134), py(69), 0.163);
  put(g, sheet(160 * k, 46 * k, 22.9 * k), lit(drawn(1280, 368, rolls)), px(134), py(87), 0.166);
  for (const x of [77, 191]) {
    const reel = new T.Group();
    put(reel, new T.CylinderGeometry(16.6 * k, 16.6 * k, 0.05, 48), cream).rotation.x = PI / 2;
    put(reel, new T.CylinderGeometry(10.6 * k, 10.6 * k, 0.054, 40), black).rotation.x = PI / 2;
    for (let i = 0; i < 6; i++) put(reel, new T.BoxGeometry(3.4 * k, 4.9 * k, 0.058), cream, sin((i * PI) / 3) * 8.6 * k, cos((i * PI) / 3) * 8.6 * k, 0).rotation.z = (-i * PI) / 3;
    reel.position.set(px(x), py(87), 0.185);
    g.add(reel);
    turning.push([reel, 1.4]);
  }
  put(g, sheet(160 * k, 46 * k, 22.9 * k), std3({ color: 0xffffff, transparent: true, opacity: 0.1, roughness: 0.03, clearcoat: 1, depthWrite: false }), px(134), py(87), 0.225);
  const trap = new T.Shape([[58, 171], [210, 171], [202, 136], [66, 136]].map(([x, y]) => new T.Vector2(px(x), py(y))));
  put(g, new T.ExtrudeGeometry(trap, { depth: 0.05, bevelThickness: 0.02, bevelSize: 0.02 }), darker, 0, 0, 0.15);
  for (const x of [84, 184]) put(g, new T.CircleGeometry(4.6 * k, 28), black, px(x), py(157), 0.2215);
  for (const x of [108, 160]) put(g, new T.PlaneGeometry(7.2 * k, 7.2 * k), black, px(x), py(158), 0.2215);
  for (const [x, y, z] of [[7, 7, 0.16], [261, 7, 0.16], [7, 165, 0.16], [261, 165, 0.16], [134, 146, 0.22]]) {
    put(g, new T.CylinderGeometry(0.06, 0.06, 0.03, 20), metal, px(x), py(y), z).rotation.x = PI / 2;
    for (const a of [0.7, 0.7 + PI / 2]) put(g, new T.BoxGeometry(0.075, 0.014, 0.01), black, px(x), py(y), z + 0.014).rotation.z = a;
  }
}
{
  /* the pocket player: 358 by 652, brushed silver */
  const g = (players.pocket = new T.Group()),
    k = 2.3 / 358,
    silver = std3({ color: 0xcfd2d6, metalness: 0.85, roughness: 0.34 });
  put(g, slab(2.3, 652 * k, 0.36, 24 * k, 0.05), silver);
  put(g, sheet(2.2, 652 * k - 0.1, 16 * k), std3({ map: drawn(716, 1304, brushed), metalness: 0.25, roughness: 0.42 }), 0, 0, 0.181);
  put(g, sheet(332 * k, 252 * k, 14 * k), black, 0, 187 * k, 0.1825);
  put(g, sheet(320 * k, 240 * k, 7 * k), lit(pock.t), 0, 187 * k, 0.1845);
  const w = new T.Group();
  put(w, new T.CylinderGeometry(153 * k, 154 * k, 0.03, 96), black).rotation.x = PI / 2;
  put(w, new T.CircleGeometry(152.5 * k, 96), flatPic(drawn(1024, 1024, clickWheel)), 0, 0, 0.0155);
  put(w, new T.CylinderGeometry(50 * k, 51 * k, 0.045, 64), black).rotation.x = PI / 2;
  put(w, new T.CylinderGeometry(48 * k, 48 * k, 0.05, 64), silver).rotation.x = PI / 2;
  w.position.set(0, -117 * k, 0.185);
  g.add(w);
}
{
  /* the picture of your year */
  const g = (players.year = new T.Group());
  put(g, slab(3.36, 4.2, 0.06, 0.03, 0.012), black);
  put(g, sheet(3.32, 4.15, 0.02), lit(card.t), 0, 0, 0.0315);
}
/* phones side by side */
const row = (gap, ...maps) => {
  const g = new T.Group();
  maps.forEach((m, i) => {
    const p = phone(m),
      x = i - (maps.length - 1) / 2;
    p.position.set(x * gap, 0, -abs(x) * 0.4);
    p.rotation.y = -x * 0.22;
    g.add(p);
  });
  return g;
};
players.two = row(2.7, std.t, skins[1].t);
players.gallery = row(2.7, ...shelf.map((p) => p.t));
players.themes = row(2.35, ...skins.map((p) => p.t));
/* a laptop, open on a desk: y is up and the front edge is towards you */
function laptop(map) {
  const g = new T.Group(),
    lid = new T.Group(),
    alu = std3({ color: 0xdfe2e6, metalness: 0.7, roughness: 0.45 }),
    keyM = std3({ color: 0x141518, roughness: 0.6 }),
    flat = (geo, mat, y, z) => (put(g, geo, mat, 0, y, z).rotation.x = -PI / 2);
  flat(slab(4.9, 3.2, 0.14, 0.18, 0.04), alu, 0, 0);
  flat(sheet(1.76, 1.04, 0.07), std3({ color: 0x7d8289, metalness: 0.6, roughness: 0.5 }), 0.0712, 0.93); // the trackpad and its thin edge
  flat(sheet(1.73, 1.01, 0.06), std3({ color: 0xcdd1d6, metalness: 0.7, roughness: 0.38 }), 0.0722, 0.93);
  flat(sheet(0.7, 0.05, 0.02), black, 0.0712, 1.575); // where a finger opens it
  /* the keys: how wide each one is, row by row, 14.5 to a row */
  const one = (n) => Array(n).fill(1),
    rows = [Array(14).fill(14.5 / 14), [...one(13), 1.5], [1.5, ...one(13)], [1.75, ...one(11), 1.75], [2.25, ...one(10), 2.25], [1, 1, 1, 1.25, 5, 1.25, 1, 1, 1, 1]],
    u = 4.3 / 14.5,
    keys = new T.InstancedMesh(new T.BoxGeometry(1, 0.03, 1), keyM, rows.flat().length),
    m = new T.Matrix4();
  let n = 0,
    z = -1.34;
  rows.forEach((r, j) => {
    const d = j ? 0.28 : 0.17;
    let x = -2.15;
    for (const w of r) {
      m.makeScale(w * u - 0.045, 1, d - 0.045).setPosition(x + (w * u) / 2, 0.083, z + d / 2);
      keys.setMatrixAt(n++, m);
      x += w * u;
    }
    z += d;
  });
  g.add(keys);
  put(g, new T.CylinderGeometry(0.065, 0.065, 4.1, 20), black, 0, 0.06, -1.55).rotation.z = PI / 2;
  put(lid, slab(4.9, 3.14, 0.09, 0.18, 0.03), alu, 0, 1.6, 0);
  put(lid, sheet(4.84, 3.08, 0.15), black, 0, 1.6, 0.0455);
  put(lid, sheet(4.66, 2.91, 0.07), lit(map), 0, 1.6, 0.0475);
  put(lid, new T.CircleGeometry(0.02, 16), keyM, 0, 3.095, 0.047);
  lid.position.set(0, 0.06, -1.56);
  lid.rotation.x = -0.34; // leaning back
  g.add(lid);
  return g;
}
{
  // a laptop and a phone, with the same library
  const g = (players.devices = new T.Group()),
    l = laptop(mac.t),
    p = phone(std.t);
  l.position.set(-0.55, -1.15, 0);
  l.rotation.x = 0.36; // seen from a little above, so the keyboard shows
  p.scale.setScalar(0.5);
  p.position.set(2.5, -0.9, 1.5);
  p.rotation.y = -0.2;
  g.add(l, p);
}
/* how wide each one is; those not named are as wide as they are tall */
const wide = { cassette: 4.3, two: 5.1, gallery: 5.1, themes: 6.7, devices: 7 },
  pnames = Object.keys(players);
pnames.forEach((k) => scene.add(players[k]));

/* ---------- the app's own visualisers, over the whole stage ---------- */
const SIDE = 64, // rows of sound: the newest, then the last two seconds
  sound = new T.DataTexture(new Uint8Array(SIDE * SIDE), SIDE, SIDE, T.RedFormat);
sound.minFilter = sound.magFilter = T.LinearFilter;
const looks = Object.fromEntries(
    Object.entries({ halo: [HALO, 0.5], hills: [HILLS, 0.8], tunnel: [TUNNEL, 24] }).map(([k, [body, own]]) => [
      k,
      new T.ShaderMaterial({
        transparent: true,
        depthTest: false,
        depthWrite: false,
        uniforms: { v: { value: new Float32Array(8) }, c: { value: [0, 1, 2].map(() => new T.Vector3()) }, sound: { value: sound }, cover: { value: small.t }, own: { value: own }, at: { value: new T.Vector4() }, w: { value: 0 } },
        vertexShader: "varying vec2 u;void main(){u=uv;gl_Position=vec4(position.xy,1.,1.);}",
        fragmentShader: LOOK_START + body + LOOK_END,
      }),
    ]),
  ),
  stageG = new T.PlaneGeometry(2, 2);
for (const k in looks) {
  const m = (looks[k].mesh = new T.Mesh(stageG, looks[k]));
  m.frustumCulled = false;
  m.renderOrder = -9;
  scene.add(m);
}
let sinceRow = 0;
/* what the visualisers hear */
function remember(dt) {
  const d = sound.image.data;
  sinceRow += dt * 30;
  for (let n = min(61, floor(sinceRow)); n > 0; n--) d.copyWithin(SIDE * 2, SIDE, SIDE * 62);
  const fresh = sinceRow >= 1;
  sinceRow %= 1;
  for (let x = 0; x < SIDE; x++) {
    const v = calm ? 0.45 : clamp((heard(x / (SIDE - 1)) - 0.12) * mix(2.4, 1.15, power)) ** 1.25;
    d[x] = v * 255;
    if (fresh) d[SIDE + x] = d[x];
  }
  sound.needsUpdate = true;
}

/* ---------- the shelves: every small cover on the page ---------- */
const N = 170,
  COLS = 10,
  WALL = 96,
  atlas = picture(2000);
function shelve(i) {
  atlas.g.save();
  atlas.g.translate((i % COLS) * 200, floor(i / COLS) * 200);
  atlas.g.beginPath();
  atlas.g.rect(0, 0, 200, 200);
  atlas.g.clip();
  wallCover(atlas.g, 200, i);
  atlas.g.restore();
}
for (let i = 0; i < WALL; i++) shelve(i);
const tileG = new T.BoxGeometry(1, 1, 1),
  aCov = new T.InstancedBufferAttribute(new Float32Array(N), 1),
  aUv = new T.InstancedBufferAttribute(new Float32Array(N * 2), 2);
for (let i = 0; i < N; i++) {
  const k = i % WALL;
  aUv.setXY(i, (k % COLS) / COLS, 1 - (floor(k / COLS) + 1) / COLS);
}
tileG.setAttribute("cov", aCov);
tileG.setAttribute("cuv", aUv);
const tileM = std3({ roughness: 0.42, clearcoat: 0.35, clearcoatRoughness: 0.3 });
tileM.onBeforeCompile = (s) => {
  s.uniforms.atlas = { value: atlas.t };
  s.vertexShader = s.vertexShader
    .replace("#include <common>", "#include <common>\nattribute float cov;attribute vec2 cuv;varying float vC;varying vec2 vU;varying float vF;")
    .replace("#include <begin_vertex>", "#include <begin_vertex>\nvC=cov;vU=cuv+uv/10.;vF=step(.5,normal.z);");
  s.fragmentShader = s.fragmentShader
    .replace("#include <common>", "#include <common>\nuniform sampler2D atlas;varying float vC;varying vec2 vU;varying float vF;")
    .replace("#include <color_fragment>", "#include <color_fragment>\ndiffuseColor.rgb=mix(diffuseColor.rgb,texture2D(atlas,vU).rgb,vC*vF);");
};
const tiles = new T.InstancedMesh(tileG, tileM, N);
tiles.frustumCulled = false;
tiles.setColorAt(0, new T.Color());
scene.add(tiles);

/* ---------- the song ---------- */
let on = false,
  cur = songs[0],
  time = 0,
  beat = 0,
  soft = 0,
  kick = 0,
  power = 0,
  hits = [0, 0, 0, 0],
  hitI = 0,
  lastBeat = -1,
  slow = 0,
  spinA = 0;
const spec = new Float32Array(32),
  audio = $("#song");
let ac, an, bins;
/* with a track in the page, everything follows it. Without one, a steady pulse keeps time. */
function listen(dt) {
  power = mix(power, on ? 1 : 0.16, 1 - 0.02 ** dt);
  time += dt * mix(0.35, 1, power);
  let hit = false;
  if (on && an && !audio.paused && audio.readyState > 2) {
    an.getByteFrequencyData(bins);
    let low = 0;
    for (let k = 0; k < 32; k++) {
      const a = floor(1.17 ** k * 1.6),
        b = max(a + 1, floor(1.17 ** (k + 1) * 1.6));
      let m = 0;
      for (let q = a; q < b && q < bins.length; q++) m = max(m, bins[q]);
      spec[k] = mix(spec[k], (m / 255) ** 1.6, 0.5);
      if (k < 5) low += m / 255 / 5;
    }
    slow = mix(slow, low, 0.04);
    if (low > slow * 1.12 + 0.02 && time - lastBeat > 0.24) {
      hit = true;
      lastBeat = time;
    }
  } else {
    const b = time * 1.9,
      n = floor(b),
      ph = b - n;
    if (n !== lastBeat) {
      lastBeat = n;
      hit = true;
    }
    for (let k = 0; k < 32; k++) {
      const off = k < 6 ? Math.exp(-4 * ph) : Math.exp(-5 * ((b * (1 + (k % 3)) + rnd(k)) % 1)) * (0.45 + 0.55 * rnd(k + n * 3));
      spec[k] = mix(spec[k], (0.18 + 0.82 * off) * (1 - k * 0.012), 0.35);
    }
  }
  if (hit) {
    kick = 1;
    if (on && !calm) hits[hitI++ % 4] = 0.001;
  }
  kick *= 0.012 ** dt;
  beat = calm ? 0 : kick * power;
  soft = mix(soft, beat, 1 - 0.002 ** dt); // eased, for the things people are reading or looking at
  hits = hits.map((h) => (h > 0 ? h + dt * 0.75 : 0)).map((h) => (h >= 1 ? 0 : h));
}
const heard = (v) => {
  // loudness at a place in the sound, 0 low to 1 high
  const x = clamp(v) * 30.99,
    k = floor(x);
  return calm ? 0.35 : mix(0.25, mix(spec[k], spec[k + 1], x - k), power);
};
const speaker = () => {
  ac ||= new (window.AudioContext || window.webkitAudioContext)();
  ac.resume();
};
function play(v) {
  on = v;
  document.body.classList.toggle("playing", on);
  $("#pp").setAttribute("aria-pressed", on);
  $("#pp").setAttribute("aria-label", on ? "Pause" : "Play");
  who();
  if (!from() && !audio.getAttribute("src")) return;
  if (!on) return audio.pause();
  speaker();
  if (!an) {
    an = ac.createAnalyser();
    an.fftSize = 1024;
    an.smoothingTimeConstant = 0.6;
    bins = new Uint8Array(an.frequencyBinCount);
    ac.createMediaElementSource(audio).connect(an).connect(ac.destination);
  }
  audio.play().catch(() => {});
  if (from() && !track) nextTrack();
  fill();
}
/* each genre has its own songs, credited in the bar. Its invented album stands in until the first one is here */
const kinds = $$("#kinds button"),
  lists = {};
let genre = 0,
  track = null,
  misses = 0;
const from = (g = genre) => audio.dataset.songs && kinds[g].dataset.from;
/* the songs of a genre, in a random order */
const listOf = (g) =>
  (lists[g] ??= import("./songs.js")
    .then((m) => m.songsFrom(from(g)))
    .then((all) => all.map((t) => [Math.random(), { ...t }]).sort((a, b) => a[0] - b[0]).map((p) => p[1]))
    .catch((e) => (delete lists[g], Promise.reject(e))));
async function nextTrack(back) {
  const g = genre;
  if (!from()) return;
  try {
    const list = await listOf(g);
    if (g !== genre || !on || !list.length) return;
    // the song that plays is the last of the list
    if (back) list.unshift(list.pop());
    else list.push(list.shift());
    track = list.at(-1);
  } catch {
    return; // no songs today: the steady pulse carries on, and the next press tries again
  }
  const t = track;
  audio.src = t.src;
  audio.play().catch(() => {});
  who();
  if (!t.d) await dress(t, g);
  if (t === track) setSong(t);
}
/* a real cover, and the page's colours from it */
async function dress(t, g) {
  const { d, m, l, a, hue } = songs[g];
  Object.assign(t, { g: songs[g].g, d, m, l, a, hue }, await seen(t.art));
}
async function seen(urls) {
  const img = await (await import("./songs.js")).picture(urls);
  if (!img) return {};
  const p = canvas(48).getContext("2d");
  p.drawImage(img, 0, 0, 48, 48);
  return { img, ...coloursOf(p.getImageData(0, 0, 48, 48).data) };
}
/* real covers everywhere: first the next song of each genre in place of its invented album, then the shelves,
   with the genres taking turns. Where Audius does not answer, the invented ones stay. */
let filled = false,
  opened = false;
async function albums() {
  if (!audio.dataset.songs) return;
  const all = await Promise.all(kinds.map((_, g) => listOf(g).catch(() => [])));
  await Promise.all(
    all.map(async ([t], g) => {
      if (!t) return;
      if (!t.d) await dress(t, g);
      if (!t.img) return;
      if (opened && cur === songs[g]) cur = { ...cur }; // too late for this one: the album in view stays until the song changes
      Object.assign(songs[g], t);
    }),
  );
}
async function fill() {
  if (filled || !audio.dataset.songs) return;
  filled = true;
  await early;
  await albums();
  const m = await import("./songs.js"),
    rows = await Promise.all(kinds.map((_, g) => m.songsFrom(from(g)).catch(() => []))), // as Audius ranks them, so the kept copies are used again
    want = port ? WALL / 2 : WALL,
    queue = rows[0] && Array.from({ length: want * 2 }, (_, i) => rows[i % rows.length][floor(i / rows.length)]).filter((t) => t?.tile.length);
  const worker = async () => {
    for (let t; real.length < want && (t = queue.shift()); ) {
      const got = await seen(t.tile);
      if (!got.img || real.length >= want) continue;
      shelve(real.push({ t: t.t, n: t.n, link: t.link, img: got.img, hue: got.hue }) - 1);
    }
  };
  await Promise.all([1, 2, 3, 4, 5, 6].map(worker));
  const n = real.length;
  if (n < 12) filled = false; // hardly any came: try again at the next press
  else for (let i = n; i < WALL; i++) shelve(real.push(real[i % n]) - 1);
  /* all at once: the small covers draw in, and come back out as the real ones */
  swap = () => {
    atlas.t.needsUpdate = true;
    setSong(cur);
  };
}
let swap = null,
  turned = 0;
function setGenre(k) {
  genre = (k + kinds.length) % kinds.length;
  kinds.forEach((b, i) => b.setAttribute("aria-pressed", i === genre));
  $("#kinds").style.setProperty("--i", genre);
  track = null;
  if (audio.dataset.songs) audio.pause();
  setSong(songs[genre]);
  if (on) nextTrack();
}
audio.addEventListener("playing", () => (misses = 0));
audio.addEventListener("ended", () => nextTrack());
audio.addEventListener("error", () => {
  if (!track) return;
  track = null;
  who();
  if (from() && ++misses < 4) nextTrack();
});

/* ---------- colours of the album ---------- */
const C = {};
["d", "m", "l", "a", "ink", "paper"].forEach((k) => (C[k] = new T.Color()));
C.ink.set("#0a0b0c");
C.paper.set("#f8f8f3");
let goal = {};
const lightGround = { l: 1, a: 1 };
/* three tile colours that stand out on each ground */
const inks = { d: ["m", "l", "a"], m: ["l", "d", "a"], l: ["m", "d", "paper"], a: ["m", "d", "paper"] };
let sorted = [],
  shown = WALL;
const bare = canvas(640).getContext("2d");
function setSong(s) {
  cur = s;
  drawCover(cover.g, 1024, s);
  drawCover(small.g, 256, s);
  drawCover($("#cv").getContext("2d"), 168, s);
  drawCover($("#bk").getContext("2d"), 96, s);
  cover.t.needsUpdate = small.t.needsUpdate = true;
  const on = (p, name) => [p, () => screens[name](p.g, p.w, p.h, s, cover.g.canvas)];
  screensLeft = [
    on(whl, "wheel"),
    on(std, "standard"),
    on(tape, "tape"),
    on(pock, "pocket"),
    ...skins.map((p, i) => [p, () => themed(themes[i], on(p, "standard")[1])]),
    [card, () => (drawCover(bare, 640, s, false), screens.year(card.g, card.w, card.h, s, bare.canvas))], // the year has words of its own
    ...shelf.map((p, i) => [p, () => screens.shelf(p.g, p.w, p.h, i)]),
    on(mac, "mac"),
  ];
  for (const k of ["d", "m", "l", "a"]) goal[k] = new T.Color(s[k]);
  arrange();
  who();
}
/* the shelves in the order of the colour wheel, starting from the album that is playing */
function arrange() {
  const h = (i) => (hueOf(i) - cur.hue + 380) % 360;
  sorted = [];
  Array.from({ length: shown }, (_, i) => i)
    .sort((a, b) => h(a) - h(b))
    .forEach((id, place) => (sorted[id] = place));
}
function who() {
  const b = $("#who b"),
    n = $("#who span");
  const s = track || cur;
  if (s.link) {
    const a = document.createElement("a");
    a.href = s.link;
    a.target = "_blank";
    a.rel = "noopener";
    a.textContent = s.t;
    b.replaceChildren(a);
    n.textContent = s.n + ", on Audius";
  } else {
    b.textContent = on ? cur.t : "Press play";
    n.textContent = on ? cur.n : "and watch it listen";
  }
}

/* ---------- where things go ---------- */
let W, H, port, X, Y, R, hw, hh, L, up;
/* a tile's place: x y z, size x y z, turn x y z, how much cover, which colour */
const flat = (o, x, y, z, a, b, c, rx, ry, rz, cov, ink) => {
  o[0] = x; o[1] = y; o[2] = z; o[3] = a; o[4] = b; o[5] = c; o[6] = rx; o[7] = ry; o[8] = rz; o[9] = cov; o[10] = ink; // prettier-ignore
};
const hide = (o, x = X, y = Y, z = -1) => flat(o, x, y, z, 0, 0, 0, 0, 0, 0, 0, 0);
const grid = (n, w, h) => {
  // the columns that give the biggest squares
  let best = [1, 0];
  for (let c = 1; c <= n; c++) {
    if (n % c) continue; // full rows only
    const s = min(w / c, h / Math.ceil(n / c));
    if (s > best[1]) best = [c, s];
  }
  return best;
};
const TAU = PI * 2;
const places = {
  /* a ring of albums around the one you hold */
  orbit(o, i) {
    if (i >= 66) return hide(o);
    const lane = i % 3,
      a = (i / 66) * TAU + time * (0.22 - lane * 0.03) + lane,
      r = R * (0.98 + lane * 0.13) * (1 + beat * 0.04 * (1 + lane)),
      tl = 0.36,
      s = R * (0.13 + 0.04 * rnd(i, 3)) * (1 + heard(rnd(i, 7)) * 0.2 * power),
      x = cos(a) * r,
      z = sin(a) * r;
    flat(o, X + x * (port ? 0.7 : 0.98) + z * 0.1, Y - z * sin(tl) + x * 0.2 + (rnd(i, 5) - 0.5) * R * 0.14, z * cos(tl), s, s, s * 0.08, 0.2 * sin(a), 0.45 * cos(a + i), 0.2, 1, 0);
  },
  none(o) {
    hide(o);
  },
  /* three collections, each on its own */
  apart(o, i) {
    if (i >= shown) return hide(o);
    const g = i % 3,
      n = shown / 3,
      k = floor(i / 3),
      y = 1 - (2 * (k + 0.5)) / n,
      q = Math.sqrt(1 - y * y),
      a = k * 2.399 + time * (0.35 + g * 0.08) * (g % 2 ? -1 : 1),
      w = min(wall.w * 0.155, wall.h * 0.3),
      gx = wall.x + (g - 1) * wall.w * 0.325,
      gy = wall.y + (g % 2 ? 1 : -1) * wall.h * 0.12 + sin(time * 0.8 + g * 2) * 0.12,
      s = w * (port ? 0.52 : 0.36) * (1 + soft * 0.03);
    flat(o, gx + cos(a) * q * w, gy + y * w, sin(a) * q * w, s, s, s * 0.08, -y * 0.5, cos(a) * q * 0.9, 0, 1, 0);
  },
  together(o, i, at = i) {
    if (i >= shown) return hide(o);
    const [c, s] = wall.g,
      row = floor(at / c),
      rows = Math.ceil(shown / c),
      x = (at % c) - (c - 1) / 2,
      y = (rows - 1) / 2 - row,
      v = heard(((at % c) / c + row * 0.07) % 1) * power,
      z = v * 0.55 + (x / c) ** 2 * 2.2;
    flat(o, wall.x + x * s, wall.y + y * s, z, s * 0.9, s * 0.9, s * 0.1, 0, (-x / c) * 0.42, 0, 1, 0);
  },
  colour(o, i) {
    places.together(o, i, sorted[i] ?? 0);
  },
  /* one collection, all of it */
  own(o, i) {
    if (i >= shown) return hide(o);
    const y = 1 - (2 * (i + 0.5)) / shown,
      q = Math.sqrt(1 - y * y),
      a = i * 2.399 + time * 0.25,
      s = R * (port ? 0.27 : 0.2) * (1 + soft * 0.03),
      r = R * 0.8;
    flat(o, X + cos(a) * q * r, Y + y * r, sin(a) * q * r, s, s, s * 0.08, -y * 0.5, cos(a) * q * 0.9, 0, 1, 0);
  },
  /* covers on their way from one phone to the other */
  between(o, i) {
    if (i >= 10) return hide(o);
    const t = (time * 0.13 + i / 10) % 1,
      dir = i % 2 ? 1 : -1,
      s = R * 0.24 * ease(min(t, 1 - t) * 5);
    flat(o, X + dir * mix(-0.5, 0.5, t) * R, Y - dir * R * (0.12 + sin(t * PI) * 0.3), R * (0.25 + sin(t * PI) * 0.35), s, s, s * 0.08, 0, dir * cos(t * PI) * 0.7, 0, 1, 0);
  },
};
let wall = {};
/* where the album is at each stop: x y z size, turn y, how far the record is out */
function albumAt(s) {
  if (s.show[0] === "orbit") return [X - R * 0.12 * (0.6 + power * 0.4), Y, 0, R * 0.56, -0.42, 0.55 + 0.35 * power];
  if (s.mat.length) return [X, Y, 0, R * 0.8, 0, 0];
  return [X, Y, -1.5, 0.0001, 1.2, 0];
}
/* how tall the words of a section are, without the strip of tabs under them */
const wordsOf = (t) => {
  const all = [...t.children].filter((e) => !e.matches(".steps,.foot") && e.offsetHeight);
  return all.at(-1).offsetTop + all.at(-1).offsetHeight - all[0].offsetTop;
};
function measure() {
  W = root.clientWidth;
  H = $("#stage").clientHeight;
  port = W < H || (W <= 760 && H > 520);
  const flatPhone = !port && H <= 520;
  hh = 5;
  hw = (5 * W) / H;
  const u = 10 / H,
    top = tb[0].offsetHeight + H * 0.03,
    tall = tx.map(wordsOf),
    words = port ? max(...tall.slice(1, -1)) : 0,
    foot = H - (port ? 142 + words + 10 : flatPhone ? 64 : 104),
    x0 = port ? 0 : W * (flatPhone ? 0.44 : 0.38),
    cy = (top + foot) / 2;
  X = ((port ? 0.5 : flatPhone ? 0.71 : 0.675) * W - W / 2) * u;
  Y = (H / 2 - cy) * u;
  R = min((foot - top) / 2, port ? W * 0.47 : W * 0.29) * u;
  up = port ? (max(0, tall.at(-1) - words) / 2) * u : 0; // the last section has more words below its picture
  const ww = (W - x0 - W * (port ? 0.08 : 0.05)) * u,
    wh = (foot - top) * u * 0.94;
  wall = { x: ((x0 + W * (port ? 1 : 0.97)) / 2 - W / 2) * u, y: Y, w: ww, h: wh };
  shown = port ? 48 : WALL;
  wall.g = grid(shown, ww * 0.94, wh);
  setVar("--words", port ? tall[ids.indexOf("looks")] : 0);
  arrange();
  camera.aspect = W / H;
  camera.updateProjectionMatrix();
  gl.setPixelRatio(min(devicePixelRatio || 1, port ? 1.75 : 2));
  gl.setSize(W, H, false);
  ground.material.uniforms.asp.value = W / H;
  L = H * 0.9;
  $("#track").style.height = L * (stops.length - 1) + H + "px";
  lefts = tb.map((b) => b.offsetLeft);
}
let lefts = [];

/* ---------- every frame ---------- */
let q = -1,
  near = -1,
  px = 0,
  py = 0,
  gx = 0,
  gy = 0,
  turn = 0,
  turnV = 0,
  held = null;
const A = new Float32Array(11),
  B = new Float32Array(11),
  M = new T.Matrix4(),
  V = new T.Vector3(),
  S = new T.Vector3(),
  Q = new T.Quaternion(),
  E3 = new T.Euler(),
  ca = new T.Color(),
  cb = new T.Color(),
  now = [new T.Color(), new T.Color(), new T.Color()];
const setVar = (k, v) => root.style.setProperty(k, v);
function frame(dt) {
  listen(dt);
  const want = scrollY / L;
  q = q < 0 || calm ? want : mix(q, want, 1 - 0.0008 ** dt);
  q = clamp(q, 0, stops.length - 1);
  const k0 = min(floor(q), stops.length - 1),
    k1 = min(k0 + 1, stops.length - 1),
    f = calm ? (q - k0 > 0.5 ? 1 : 0) : ease((q - k0 - 0.22) / 0.56),
    s0 = stops[k0],
    s1 = stops[k1],
    p = mix(s0.i, s1.i, f),
    k = k0 + (f > 0.3), // words change colour as the new ground passes behind them
    at = stops[k];

  /* the things of one stop take turns while it is in view */
  if (at.turns > 1) {
    at.since += dt;
    if (at.since > 3.4) at.e += calm ? 1 : dt / 1.1;
    if (at.e >= 1) (at.n++, (at.e = at.since = 0));
  }

  /* words, titles, colours */
  if (k !== near) {
    near = k;
    tb.forEach((b, i) => (i === at.i ? b.setAttribute("aria-current", "true") : b.removeAttribute("aria-current")));
    steps[at.i].forEach((b, j) => b.setAttribute("aria-current", j === at.j));
    steps[at.i][0]?.parentNode.style.setProperty("--i", at.j);
    tx.forEach((t, i) => t.classList.toggle("on", i === at.i && at.show[0] in looks));
    $("#kinds").classList.toggle("off", steps[at.i].length > 0 || at.i === tx.length - 1);
    const g = at.ground,
      light = lightGround[g];
    setVar("--bg", `var(--${g})`);
    setVar("--fg", light ? "#0a0b0c" : "#f8f8f3");
    // the app's orange, or its paper where a cover is orange itself and the button would be lost
    const c = goal[g].clone().convertLinearToSRGB();
    setVar("--go", hypot(c.r - 1, c.g - 0.31, c.b) < 0.42 ? "var(--paper)" : "var(--signal)");
    $("meta[name=theme-color]").content = "#" + goal[g].getHexString();
  }
  const li = floor(p),
    lf = p - li,
    lx = mix(lefts[li], lefts[min(li + 1, lefts.length - 1)], ease(lf)) - lefts[0];
  $("#ts").style.transform = `translate3d(${-lx}px,0,0)`;
  tb.forEach((b, i) => {
    const w = clamp(1 - abs(i - p));
    b.style.opacity = 0.32 + 0.68 * w;
    if (!calm)
      letters[i].forEach((e, j) => {
        const v = w > 0.05 ? mix(e.v || 0, heard((j + 0.5) / letters[i].length) * power * w, 0.08) : 0;
        if (v > 0.002 || e.v) e.style.transform = `scaleY(${1 + (e.v = v < 0.002 || !on ? 0 : v) * 0.07})`;
      });
  });
  tx.forEach((t, i) => {
    const d = i - p,
      o = clamp(1 - abs(d) * 2.6);
    t.style.visibility = o > 0.01 ? "visible" : "hidden";
    t.style.opacity = o;
    t.style.setProperty("--tx", d * W * 0.42 + "px");
  });
  $("#pr i").style.transform = `scaleX(${q / (stops.length - 1)})`;

  for (const n in goal) C[n].lerp(goal[n], 1 - 0.002 ** dt);
  remember(dt);
  const sees = [["d", "m", 0.45], ["m", "l", 0.12], ["l", "a", 0.4]].map(([p, q, t]) => ca.copy(C[p]).lerp(C[q], t).clone().convertLinearToSRGB());
  for (const n in looks) {
    const u = looks[n].uniforms,
      w = mix(share(s0, "show", n), share(s1, "show", n), f);
    looks[n].mesh.visible = w > 0.003;
    if (w <= 0.003) continue;
    u.w.value = w;
    const near = R * (n === "halo" ? 1.2 : 1); // the ring fills its place, as the cover before it did
    u.at.value.set((X / hw + 1) / 2, (Y / hh + 1) / 2, (hw * 2) / near, (hh * 2) / near);
    u.v.value.set([calm ? 0 : time, sound.image.data[4] / 255, beat, clamp(0.25 + 0.6 * power), sinceRow]);
    u.c.value.forEach((v, i) => v.set(sees[i].r, sees[i].g, sees[i].b));
  }
  const U = ground.material.uniforms;
  U.a.value.copy(C[s0.ground]);
  U.b.value.copy(C[s1.ground]);
  U.r.value = f * (hypot(max(W / H, 1), 1) * 1.25);
  U.o.value.set((X / hw + 1) / 2, (Y / hh + 1) / 2);
  U.t.value = time;
  U.k.value = 0.6 + beat;
  U.size.value = R / 10;
  U.ring.value.fromArray(hits);
  const g0 = inks[s0.ground],
    g1 = inks[s1.ground];
  now.forEach((c, i) => c.copy(C[g0[i]]).lerp(C[g1[i]], f));
  U.rc.value.copy(now[0]);
  edge.color.copy(C.m).multiplyScalar(0.8);

  /* hand: the pointer leans things, a drag turns them */
  gx = mix(gx, px, 1 - 0.01 ** dt);
  gy = mix(gy, py, 1 - 0.01 ** dt);
  if (!held) {
    turnV *= 0.12 ** dt;
    turn += turnV * dt;
    const rest = Math.round(turn / TAU) * TAU;
    if (abs(turnV) < 1.5) turn = mix(turn, rest, 1 - 0.06 ** dt);
  }
  const sway = calm ? 0 : sin(time * 0.9),
    lean = calm ? 0 : cos(time * 0.7);
  camera.position.set(gx * 0.7, -gy * 0.5, DIST);
  camera.lookAt(0, 0, -2);
  spinA += dt * mix(0.35, 2.6, power) * (calm ? 0 : 1) + (held ? held.v * 0.02 : 0);

  /* album */
  const a0 = albumAt(s0),
    a1 = albumAt(s1),
    pose = a0.map((v, i) => mix(v, a1[i], f)),
    hop = at.mat.length ? ease(at.e) * TAU : 0;
  album.visible = pose[3] > 0.01;
  album.position.set(pose[0], pose[1] + sway * 0.03, pose[2]);
  album.scale.setScalar(pose[3] * (1 + soft * 0.012));
  const matW = mix(s0.mat.length && 1, s1.mat.length && 1, f);
  album.rotation.set(gy * 0.35 + lean * 0.04 + matW * lean * 0.1, pose[4] + turn + hop + gx * 0.5 + sway * mix(0.05, 0.26, matW), sway * 0.02);
  disc.position.set(pose[5] * 1.05, 0, -0.012);
  disc.visible = pose[5] > 0.01;
  disc.userData.spin.rotation.z = -spinA;
  const mat = (at.e > 0.5 ? coming(at, "mat") : at.mat[at.n % at.mat.length]) || "";
  caseG.visible = mat === "cd";
  wornM.visible = mat === "worn";
  const su = shine.material.uniforms;
  shine.visible = mat === "cd" || mat === "foil";
  shine.position.z = mat === "cd" ? 0.088 : 0.038;
  su.foil.value = mat === "foil" ? 1 : 0;
  su.k.value = matW * (1 + soft * 0.15);
  su.tilt.value.set(album.rotation.y - 0.25, album.rotation.x);
  face.metalness = mat === "foil" ? 0.2 : 0;
  face.roughness = { foil: 0.3, worn: 0.95 }[mat] ?? 0.42;

  /* players arrive from the right, leave to the left, turning as they go */
  pnames.forEach((n) => {
    const o = players[n],
      w0 = share(s0, "player", n),
      w1 = share(s1, "player", n),
      w = mix(w0, w1, f),
      dir = at.e > 0 && at.player.length > 1 ? (coming(at, "player") === n ? 1 : -1) : w1 > w0 ? 1 : -1;
    o.visible = w > 0.005;
    if (!o.visible) return;
    const out = 1 - w,
      last = n === "devices" ? up : 0, // the last section has more words below its picture
      size = min((wide[n] ? wall.w * (port ? 1.06 : 0.92) : 99) / (wide[n] || 1), ((R - last) * 2) / (n === "cassette" ? 4.3 : 4.5)) * 0.97;
    o.position.set(X + dir * out * R * 1.5, Y + last + sway * 0.06, -out * 3);
    o.scale.setScalar(size * ease(w * 1.6) * (1 + soft * 0.008));
    o.rotation.set(0.1 + gy * 0.3 + lean * 0.05, (wide[n] > 5 ? -0.12 : -0.42) + dir * out * 2.4 + turn + gx * 0.5 + sway * 0.12, n === "cassette" ? 0.08 : 0.03);
  });
  turning.forEach(([o, r]) => (o.rotation.z = -spinA * r));

  /* tiles */
  if (swap || turned) {
    turned = calm ? 1 : min(1, turned + dt / 0.9);
    if (turned >= 0.5) (swap?.(), (swap = null));
    if (turned === 1) turned = 0;
  }
  const big = turned ? ease(abs(turned * 2 - 1)) : 1;
  const F0 = places[s0.show[0]] || places.none,
    F1 = places[s1.show[0]] || places.none,
    moving = f > 0 && f < 1 && F0 !== F1;
  for (let i = 0; i < N; i++) {
    let t = f;
    if (moving) {
      t = ease(clamp(f * 1.5 - rnd(i, 21) * 0.5));
      F0(A, i);
      F1(B, i);
      for (let j = 0; j < 10; j++) A[j] = mix(A[j], B[j], t);
      const arc = sin(t * PI);
      A[2] += arc * 2.2 * rnd(i, 22);
      A[1] += arc * (rnd(i, 23) - 0.5) * 1.6;
      A[8] += arc * (rnd(i, 24) - 0.5) * 3;
      ca.copy(now[A[10] | 0]).lerp(cb.copy(now[B[10] | 0]), t);
    } else {
      (f < 0.5 ? F0 : F1)(A, i);
      ca.copy(now[A[10] | 0]);
    }
    M.compose(V.set(A[0], A[1], A[2]), Q.setFromEuler(E3.set(A[6], A[7], A[8])), S.set(max(A[3] * big, 1e-5), max(A[4] * big, 1e-5), max(A[5] * big, 1e-5)));
    tiles.setMatrixAt(i, M);
    tiles.setColorAt(i, ca);
    aCov.array[i] = A[9];
  }
  tiles.instanceMatrix.needsUpdate = tiles.instanceColor.needsUpdate = aCov.needsUpdate = true;
  gl.render(scene, camera);
}

/* ---------- hands ---------- */
const letters = tb.map((b) => {
  const w = b.textContent;
  b.setAttribute("aria-label", w);
  b.innerHTML = [...w].map((c) => (c === " " ? " " : `<i aria-hidden="true">${c}</i>`)).join("");
  return $$("i", b);
});
const go = (k) => scrollTo({ top: k * L + 1, behavior: calm ? "auto" : "smooth" });
let aim = { i: 0, t: -1e4 }; // where the page is on its way to, so swipes in a row count from there
const open = (i) => {
  aim = { i, t: performance.now() };
  history.replaceState(null, "", tb[i].getAttribute("href"));
  go(first[i]);
};
tb.forEach((b, i) =>
  b.addEventListener("click", (ev) => {
    ev.preventDefault();
    open(i);
  }),
);
steps.forEach((l, i) => {
  l[0]?.parentNode.style.setProperty("--n", l.length);
  l.forEach((b, j) =>
    b.addEventListener("click", () => {
      const k = first[i] + j;
      if (k === near) stops[k].since = 99; // pressed again: on to the next one
      go(k);
    }),
  );
});
$("#pp").addEventListener("click", () => play(!on));
$("#nx").addEventListener("click", () => (track ? nextTrack() : setGenre(genre + 1)));
$("#pv").addEventListener("click", () => (track ? nextTrack(true) : setGenre(genre - 1)));
$("#kinds").style.setProperty("--n", kinds.length);
kinds.forEach((b, i) => b.addEventListener("click", () => setGenre(i)));
$$(".mac").forEach((a) => a.addEventListener("click", () => $(".note", a.closest(".tx")).classList.add("on")));
/* the switch in the share section: one short tick of noise, lower when it opens again */
$(".click").addEventListener("click", ({ currentTarget: b }) => {
  const shut = b.getAttribute("aria-pressed") !== "true";
  b.setAttribute("aria-pressed", shut);
  speaker();
  const tick = ac.createBufferSource(),
    tone = ac.createBiquadFilter(),
    buf = ac.createBuffer(1, ac.sampleRate * 0.03, ac.sampleRate);
  buf.getChannelData(0).forEach((_, i, d) => (d[i] = (Math.random() * 2 - 1) * (1 - i / d.length) ** 8));
  tone.type = "bandpass";
  tone.frequency.value = shut ? 2600 : 1500;
  tick.buffer = buf;
  tick.connect(tone).connect(ac.destination);
  tick.start();
});
const stage = $("#stage");
stage.addEventListener("pointermove", (ev) => {
  if (ev.pointerType !== "touch") {
    px = ev.clientX / W - 0.5;
    py = ev.clientY / H - 0.5;
  }
  if (held && ev.pointerId === held.id) {
    const d = ev.clientX - held.x;
    held.far += abs(d);
    held.v = d;
    turn += (d / W) * (port ? 6 : 7);
    turnV = mix(turnV, ((d / W) * 7) / max(0.008, (ev.timeStamp - held.t) / 1000), 0.4);
    held.x = ev.clientX;
    held.t = ev.timeStamp;
  }
});
$("#gl").addEventListener("pointerdown", (ev) => {
  held = { id: ev.pointerId, x: ev.clientX, t: ev.timeStamp, far: 0, v: 0 };
  $("#gl").setPointerCapture?.(ev.pointerId);
  document.body.classList.add("held");
});
const drop = (ev) => {
  if (!held) return;
  if (ev.type === "pointerup" && held.far < 6) play(!on); // a tap on the picture plays and pauses
  held = null;
  document.body.classList.remove("held");
};
$("#gl").addEventListener("pointerup", drop);
$("#gl").addEventListener("pointercancel", drop);
/* a quick swipe sideways opens the next section, or the one before. A slow drag on the picture turns it, and the
   player and the genres are left alone. */
let swipe = null;
stage.addEventListener("pointerdown", (ev) => {
  swipe = ev.pointerType === "touch" && ev.isPrimary && !ev.target.closest("#bar,#kinds") ? { x: ev.clientX, y: ev.clientY, t: ev.timeStamp } : null;
});
stage.addEventListener("pointerup", (ev) => {
  if (!swipe) return;
  const dx = ev.clientX - swipe.x,
    quick = ev.timeStamp - swipe.t < 400;
  if (quick && abs(dx) > 45 && abs(dx) > 1.5 * abs(ev.clientY - swipe.y)) {
    const i = (performance.now() - aim.t < 900 ? aim.i : stops[near].i) - Math.sign(dx);
    if (tb[i]) open(i);
  }
  swipe = null;
});
stage.addEventListener("pointercancel", () => (swipe = null));
/* on phones, tilting the phone tilts what is in it */
addEventListener("deviceorientation", (ev) => {
  if (ev.gamma == null) return;
  px = clamp(ev.gamma / 60, -0.5, 0.5);
  py = clamp((ev.beta - 45) / 70, -0.5, 0.5);
});

/* ---------- start ---------- */
/* The words are already on the page. The album waits a moment for its letters and its real cover, so that it does not
   change in front of the visitor, and comes in when everything it needs is ready. */
const atMost = (ms, p) => Promise.race([p, new Promise((r) => setTimeout(r, ms))]),
  thrifty = navigator.connection?.saveData;
measure(); // the page has its full height at once, so a reload finds its place again
const early = thrifty ? null : albums().catch(() => {});
await atMost(1500, Promise.all([document.fonts?.load?.("400 16px Inter"), early]));
opened = true;
setGenre(0);
for (const k in goal) C[k].copy(goal[k]);
setVar("--d", songs[0].d);
measure();
const named = () => {
  const i = ids.indexOf(location.hash.slice(1));
  if (i > 0) scrollTo({ top: first[i] * L + 1 });
};
addEventListener("resize", measure);
addEventListener("hashchange", named);
named();
if (scrollY > H / 3) while (drawNext()); // opened further down: its pictures are needed now
await atMost(3000, gl.compileAsync(scene, camera));
let last = 0,
  frames = 0;
gl.setAnimationLoop((t) => {
  const dt = clamp((t - last) / 1000, 0.001, 0.05);
  last = t;
  const s = cur;
  if (root.dataset.song !== s.t) {
    root.dataset.song = s.t;
    for (const k of ["d", "m", "l", "a"]) setVar("--" + k, s[k]);
  }
  drawNext();
  frame(dt);
  if (++frames === 3) {
    root.classList.add("ready");
    if (!thrifty) fill();
  }
});
