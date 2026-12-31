/* Relay website. One scroll position moves everything: titles, words, colours and the 3D stage. */
import * as T from "./three.module.min.js";
import { songs, drawCover, wallCover, hueOf, label, screens, wear, foilBumps, sheen } from "./pictures.js";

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
  stops = tx.flatMap((t, i) => (steps[i].length ? steps[i] : [t]).map((b, j) => ({ i, j, show: b.dataset.show, mat: b.dataset.mat, player: b.dataset.player }))),
  first = ids.map((_, i) => stops.findIndex((s) => s.i === i)),
  grounds = tx.map((t) => t.dataset.ground);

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
  camera = new T.PerspectiveCamera(FOV, 1, 0.1, 120),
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
  std = picture(512, 1066),
  whl = picture(512, 1066),
  pock = picture(640, 480),
  tape = picture(1024, 520),
  wearT = picture(1024),
  bumps = picture(512, 512, false),
  sheenT = picture(512);
wear(wearT.g, 1024);
foilBumps(bumps.g, 512);
sheen(sheenT.g, 512);
bumps.t.wrapS = bumps.t.wrapT = T.RepeatWrapping;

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
  face = std3({ map: cover.t, roughness: 0.5, bumpMap: bumps.t, bumpScale: 0 });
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
/* light sliding over the front: a white band on plastic, a whole rainbow on foil */
const shine = new T.Mesh(
  new T.PlaneGeometry(1.975, 1.975),
  new T.ShaderMaterial({
    transparent: true,
    depthWrite: false,
    blending: T.AdditiveBlending,
    uniforms: { foil: { value: 0 }, k: { value: 0 }, tilt: { value: new T.Vector2() }, bump: { value: bumps.t } },
    vertexShader: "varying vec2 u;void main(){u=uv;gl_Position=projectionMatrix*modelViewMatrix*vec4(position,1.);}",
    fragmentShader: `varying vec2 u;uniform float foil,k;uniform vec2 tilt;uniform sampler2D bump;
      void main(){float w=(texture2D(bump,u*1.5).r-.5)*foil;
      float s=u.x*.8+u.y*.45+tilt.x*1.7+tilt.y*.7+w*1.1;
      float a=smoothstep(.0,.13,s)*(1.-smoothstep(.2,.34,s)),b=smoothstep(.42,.45,s)*(1.-smoothstep(.47,.52,s));
      vec3 white=vec3(a*.2+b*.12);
      vec3 rain=.5+.5*cos(6.283*(s*1.35+vec3(0.,.33,.67)));
      float glow=.3+.7*pow(.5+.5*cos(6.283*(s*.9+.1)),3.);
      gl_FragColor=vec4(mix(white,rain*rain*glow*.6,foil)*k,1.);}`,
  }),
);
album.add(shine);
scene.add(album);

/* ---------- the players ---------- */
const accent = std3({ roughness: 0.35, clearcoat: 0.6 }),
  shell = std3({ roughness: 0.3, clearcoat: 0.8, clearcoatRoughness: 0.15 }),
  metal = std3({ color: 0x9aa1a9, metalness: 1, roughness: 0.28 }),
  black = std3({ color: 0x0a0b0d, roughness: 0.22, clearcoat: 1, clearcoatRoughness: 0.08 }),
  cream = std3({ color: 0xf3f1ea, roughness: 0.5 });
const turning = []; // things that turn with the song
function phone(map) {
  const g = new T.Group();
  put(g, slab(2.06, 4.22, 0.2, 0.3, 0.05), metal);
  put(g, slab(2.0, 4.16, 0.02, 0.27, 0.004), black, 0, 0, 0.1);
  put(g, sheet(1.88, 4.04, 0.22), lit(map), 0, 0, 0.1125);
  for (const y of [0.95, 0.45]) put(g, slab(0.05, y > 0.9 ? 0.3 : 0.55, 0.08, 0.02, 0.01), metal, 1.045, y, 0);
  return g;
}
const players = {};
players.standard = phone(std.t);
players.wheel = phone(whl.t);
{
  const w = new T.Group();
  put(w, new T.TorusGeometry(0.74, 0.05, 16, 96), new T.MeshBasicMaterial({ color: 0x33383e }));
  const arc = put(w, new T.TorusGeometry(0.74, 0.052, 16, 96, PI * 1.25), accent);
  arc.rotation.z = PI / 2 - PI * 1.25;
  const kn = new T.Group();
  put(kn, new T.CylinderGeometry(0.58, 0.6, 0.09, 72), black).rotation.x = PI / 2;
  put(kn, new T.SphereGeometry(0.06, 20, 14), accent, 0, 0.42, 0.05);
  w.add(kn);
  turning.push([kn, 0.5]);
  put(w, new T.CylinderGeometry(0.24, 0.24, 0.1, 48), accent, 0, 0, 0.02).rotation.x = PI / 2;
  const tri = new T.Shape([new T.Vector2(-0.06, -0.09), new T.Vector2(0.1, 0), new T.Vector2(-0.06, 0.09)]);
  put(w, new T.ShapeGeometry(tri), new T.MeshBasicMaterial({ color: 0x0a0b0c }), 0, 0, 0.074);
  w.scale.setScalar(0.94);
  w.position.set(0, -1.06, 0.13);
  players.wheel.add(w);
}
{
  const g = (players.cassette = new T.Group()),
    hole = (x) => new T.Path().absarc(x, 0.02, 0.2, 0, PI * 2);
  put(g, slab(4.1, 2.6, 0.32, 0.14, 0.04, [hole(-0.85), hole(0.85)]), shell);
  {
    const s = rounded(3.6, 1.84, 0.07);
    s.holes = [rounded(2.3, 0.62, 0.3, T.Path)];
    const geo = new T.ShapeGeometry(s, 20),
      p = geo.attributes.position,
      u = geo.attributes.uv;
    for (let i = 0; i < p.count; i++) u.setXY(i, p.getX(i) / 3.6 + 0.5, p.getY(i) / 1.84 + 0.5);
    put(g, geo, std3({ map: tape.t, roughness: 0.75 }), 0, 0.12, 0.163);
  }
  const glass = std3({ color: 0xffffff, transparent: true, opacity: 0.14, roughness: 0.03, clearcoat: 1, depthWrite: false });
  put(g, sheet(2.28, 0.6, 0.29), black, 0, 0.12, 0.1605);
  for (const s of [-1, 1]) {
    const reel = new T.Group();
    put(reel, new T.CylinderGeometry(0.2, 0.2, 0.05, 40), cream).rotation.x = PI / 2;
    put(reel, new T.CylinderGeometry(0.12, 0.12, 0.054, 32), black).rotation.x = PI / 2;
    for (let i = 0; i < 6; i++) {
      const t = put(reel, new T.BoxGeometry(0.035, 0.07, 0.056), cream, sin((i * PI) / 3) * 0.105, cos((i * PI) / 3) * 0.105, 0);
      t.rotation.z = (-i * PI) / 3;
    }
    reel.position.set(s * 0.82, 0.12, 0.2);
    g.add(reel);
    turning.push([reel, 1.4]);
  }
  /* the tape itself, seen through the window */
  const brown = std3({ color: 0x4a3226, roughness: 0.4 });
  const wind = new T.Shape().absarc(0, 0, 0.28, 0, PI * 2);
  put(g, new T.ShapeGeometry(wind, 48), brown, -0.82, 0.12, 0.166);
  put(g, new T.ShapeGeometry(new T.Shape().absarc(0, 0, 0.235, 0, PI * 2), 48), brown, 0.82, 0.12, 0.166);
  put(g, sheet(2.28, 0.6, 0.29), glass, 0, 0.12, 0.235);
  const trap = new T.Shape([new T.Vector2(-1.35, -1.29), new T.Vector2(1.35, -1.29), new T.Vector2(1.16, -0.9), new T.Vector2(-1.16, -0.9)]);
  put(g, new T.ExtrudeGeometry(trap, { depth: 0.05, bevelThickness: 0.02, bevelSize: 0.02 }), shell, 0, 0, 0.15);
  for (const x of [-0.8, -0.35, 0.35, 0.8]) put(g, new T.CircleGeometry(0.055, 24), black, x, -1.1, 0.222);
  for (const x of [-1.88, 1.88])
    for (const y of [-1.14, 1.14]) {
      put(g, new T.CylinderGeometry(0.065, 0.065, 0.03, 20), metal, x, y, 0.158).rotation.x = PI / 2;
      put(g, new T.BoxGeometry(0.09, 0.016, 0.01), black, x, y, 0.175).rotation.z = 0.7;
    }
}
{
  const g = (players.pocket = new T.Group());
  put(g, slab(2.5, 4.16, 0.4, 0.26, 0.09), shell);
  put(g, slab(2.12, 1.62, 0.02, 0.09, 0.004), black, 0, 1.05, 0.2);
  put(g, sheet(1.98, 1.48, 0.05), lit(pock.t), 0, 1.05, 0.2125);
  const w = new T.Group(),
    face2 = picture(512);
  label(face2.g, 512);
  put(w, new T.CylinderGeometry(0.9, 0.92, 0.05, 80), black).rotation.x = PI / 2;
  put(w, new T.CircleGeometry(0.88, 80), new T.MeshBasicMaterial({ map: face2.t, transparent: true, toneMapped: false }), 0, 0, 0.027);
  put(w, new T.CylinderGeometry(0.33, 0.34, 0.07, 48), shell).rotation.x = PI / 2;
  const kn = new T.Group();
  put(kn, new T.SphereGeometry(0.045, 16, 12), accent, 0, 0.8, 0.025);
  w.add(kn);
  turning.push([kn, 0.5]);
  w.position.set(0, -0.95, 0.205);
  g.add(w);
}
const pnames = Object.keys(players);
pnames.forEach((k) => scene.add(players[k]));

/* ---------- 365 tiles, one for every day of a year, play every other part ---------- */
const N = 365,
  COLS = 10,
  WALL = 96,
  atlas = picture(2000);
for (let i = 0; i < WALL; i++) {
  atlas.g.save();
  atlas.g.translate((i % COLS) * 200, floor(i / COLS) * 200);
  atlas.g.beginPath();
  atlas.g.rect(0, 0, 200, 200);
  atlas.g.clip();
  wallCover(atlas.g, 200, i);
  atlas.g.restore();
}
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
  cur = 0,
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
function play(v) {
  on = v;
  document.body.classList.toggle("playing", on);
  $("#pp").setAttribute("aria-pressed", on);
  $("#pp").setAttribute("aria-label", on ? "Pause" : "Play");
  who();
  if (!audio.dataset.playlist && !audio.getAttribute("src")) return;
  if (!on) return audio.pause();
  if (!ac) {
    ac = new (window.AudioContext || window.webkitAudioContext)();
    an = ac.createAnalyser();
    an.fftSize = 1024;
    an.smoothingTimeConstant = 0.6;
    bins = new Uint8Array(an.frequencyBinCount);
    ac.createMediaElementSource(audio).connect(an).connect(ac.destination);
  }
  ac.resume();
  audio.play().catch(() => {});
  if (audio.dataset.playlist && !queue) {
    queue = [];
    import("./songs.js")
      .then((m) => m.playlist(audio.dataset.playlist))
      .then((p) => {
        queue = p.songs;
        nextTrack();
      })
      .catch(() => (queue = null)); // no songs today: the steady pulse carries on, and the next press tries again
  }
}
/* random songs from a playlist, credited in the bar */
let queue = null,
  track = null,
  misses = 0;
function nextTrack() {
  if (!queue?.length) return;
  track = queue.shift();
  queue.push(track);
  audio.src = track.src;
  if (on) audio.play().catch(() => {});
  who();
}
audio.addEventListener("playing", () => (misses = 0));
audio.addEventListener("ended", nextTrack);
audio.addEventListener("error", () => {
  track = null;
  who();
  if (audio.dataset.playlist && ++misses < 4) nextTrack();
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
function setSong(k) {
  cur = (k + songs.length) % songs.length;
  const s = songs[cur];
  drawCover(cover.g, 1024, s);
  drawCover(small.g, 256, s);
  screens.standard(std.g, std.w, std.h, s, cover.g.canvas);
  screens.wheel(whl.g, whl.w, whl.h, s, cover.g.canvas);
  screens.pocket(pock.g, pock.w, pock.h, s, cover.g.canvas);
  screens.tape(tape.g, tape.w, tape.h, s);
  [cover, small, std, whl, pock, tape].forEach((p) => (p.t.needsUpdate = true));
  for (const k of ["d", "m", "l", "a"]) goal[k] = new T.Color(s[k]);
  arrange();
  who();
}
/* the shelves in the order of the colour wheel, starting from the album that is playing */
function arrange() {
  const h = (i) => (hueOf(i) - songs[cur].hue + 380) % 360;
  sorted = [];
  Array.from({ length: shown }, (_, i) => i)
    .sort((a, b) => h(a) - h(b))
    .forEach((id, place) => (sorted[id] = place));
}
function who() {
  const s = songs[cur],
    b = $("#who b"),
    n = $("#who span");
  if (on && track) {
    const a = document.createElement("a"),
      l = document.createElement("a");
    a.href = track.link;
    l.href = "https://openaudiofoundation.org/open-music-license.pdf";
    a.target = l.target = "_blank";
    a.rel = l.rel = "noopener";
    a.textContent = track.title;
    l.textContent = "Open Music License";
    b.replaceChildren(a);
    n.replaceChildren(track.artist + ", on Audius under the ", l);
  } else {
    b.textContent = on ? s.t : "Press play";
    n.textContent = on ? s.n : "and watch the page listen";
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
const heart = [];
{
  // whole covers set out in the shape of a heart
  const g = 0.153;
  for (let y = 1.3; y > -1.3; y -= g)
    for (let x = -8 * g; x <= 8.01 * g; x += g) {
      const a = x * x * 0.92 + y * y - 0.82;
      if (a * a * a - x * x * y * y * y * 1.02 < 0 && heart.length < N) heart.push([x, y]);
    }
}
const TAU = PI * 2;
const places = {
  /* a ring of albums around the one you hold */
  orbit(o, i) {
    const lane = i % 3,
      big = i < 66,
      a = (i / (big ? 66 : N)) * TAU * (big ? 1 : 5) + time * (0.22 - lane * 0.03) + lane,
      r = R * (big ? 0.98 + lane * 0.13 : 0.92 + rnd(i) * 0.42) * (1 + beat * 0.04 * (1 + lane)),
      tl = 0.36,
      s = R * (big ? 0.13 + 0.04 * rnd(i, 3) : 0.012 + 0.02 * rnd(i, 4)) * (1 + heard(rnd(i, 7)) * 0.2 * power),
      x = cos(a) * r,
      z = sin(a) * r;
    flat(o, X + x * (port ? 0.8 : 0.98) + z * 0.1, Y - z * sin(tl) + x * 0.2 + (rnd(i, 5) - 0.5) * R * 0.14, z * cos(tl), s, s, s * (big ? 0.08 : 1), 0.2 * sin(a), 0.45 * cos(a + i), 0.2 + (big ? 0 : a), big ? 1 : 0, i % 3);
  },
  /* bits of light thrown out while a player is in your hands */
  dust(o, i) {
    if (i > 70) return hide(o);
    const a = i * 2.399 + time * 0.07,
      r = R * (1.02 + 0.55 * rnd(i, 2)) * (1 + beat * 0.12),
      s = R * (0.012 + 0.035 * rnd(i, 3) * (0.6 + heard(rnd(i, 4))));
    flat(o, X + cos(a) * r * (port ? 0.95 : 1.12), Y + sin(a) * r * 0.92, -2 + rnd(i, 6) * 2, s, s, s, a, a * 2, 0, 0, i % 3);
  },
  none(o) {
    hide(o);
  },
  /* the sound, standing around the cover */
  halo(o, i) {
    const ring = i % 3,
      n = 121,
      k = floor(i / 3),
      a = ((k + ring / 3) / n) * TAU + time * 0.06 * (ring - 1),
      v = heard(abs(((k / n) * 2 + ring * 0.13) % 2 - 1)),
      r0 = R * (0.62 + ring * 0.05),
      len = R * (0.05 + v * (0.62 - ring * 0.12)),
      r = r0 + len / 2;
    flat(o, X + cos(a) * r, Y + sin(a) * r, -0.4 - ring * 0.5, len, R * 0.021, R * 0.05, 0, 0, a, 0, ring);
  },
  /* a landscape that the song raises */
  hills(o, i) {
    const nx = 28,
      x = i % nx,
      z = floor(i / nx),
      sp = (hw * 2.7) / nx,
      u = x / (nx - 1) - 0.5,
      far = z / 12,
      v = heard(abs(u) * 1.5 + far * 0.25) * (0.35 + 0.65 * sin(x * 0.55 + z * 0.7 + time * 1.4) ** 2),
      h = 0.25 + v * (1.2 + far * 3.4);
    if (z > 12) return hide(o, 0, -hh, -4);
    const y0 = -hh * (port ? 0.42 : 0.98) + far * 2.4;
    flat(o, u * sp * nx * (1 + far * 0.35), y0 + h / 2, 0.6 - far * 11, sp * 0.97, h, sp * 0.97, 0.12, 0, 0, 0, z < 5 ? 0 : z < 9 ? 2 : 1);
  },
  /* flying through it */
  tunnel(o, i) {
    const n = 20,
      ring = floor(i / n),
      a = ((i % n) / n) * TAU + ring * 0.09 + time * 0.12,
      z = ((ring * 2.6 + time * 5) % 47) - 36,
      v = heard((i % n) / n),
      r = R * 1.2 - v * R * 0.3 * power,
      grow = clamp((z + 36) / 10),
      see = (DIST - z) / DIST; // keeps the far end behind the cover
    flat(o, X * see + cos(a) * r, Y * see + sin(a) * r, z, R * 0.36 * grow, 0.1, 1.7 * grow, 0, 0, a + PI / 2, 0, ring % 3);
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
  /* nine favourites */
  collage(o, i) {
    if (i >= 9) return hide(o, X, Y, -2);
    const c = (R * 1.86) / 3,
      x = (i % 3) - 1,
      y = 1 - floor(i / 3),
      v = heard(rnd(i, 9)) * power;
    flat(o, X + x * c, Y + y * c, v * 0.5, c * 0.955, c * 0.955, 0.12, -y * 0.05, x * 0.05, 0, 1, 0);
  },
  /* one bar for every day of the year */
  year(o, i) {
    const a = PI / 2 - (i / N) * TAU - time * 0.03,
      sea = 0.45 + 0.3 * sin((i / N) * TAU * 2 + 1) + 0.25 * sin((i / N) * TAU * 5),
      day = clamp(0.12 + 0.6 * sea * (0.35 + 0.65 * rnd(i, 11)) + (i % 7 > 4 ? 0.14 : 0)),
      len = R * (0.05 + 0.44 * day) * (1 + heard(i / N) * 0.22 * power),
      r = R * 0.5 + len / 2;
    flat(o, X + cos(a) * r, Y + sin(a) * r, -0.1, len, R * 0.0092, R * 0.05, 0, 0, a, 0, floor((i / N) * 12) % 2);
  },
  /* your albums, glad to have you back */
  heart(o, i) {
    const r = R - up,
      y0 = Y + up;
    if (i >= heart.length) {
      const a = i * 2.399,
        q = (time * 0.12 + rnd(i)) % 1,
        s = r * 0.03 * sin(q * PI) * power * rnd(i, 8) * 1.6;
      return flat(o, X + cos(a) * r * (0.7 + q * 0.6), y0 + sin(a) * r * (0.6 + q * 0.5), 1 + q, s, s, s, a, q * 9, 0, 0, i % 3);
    }
    const [x, y] = heart[i],
      b = 1 + (calm ? 0 : 0.03 * sin(time * 2) * (1 - power)) + soft * 0.09,
      s = r * 0.135 * b;
    flat(o, X + x * r * 0.84 * b, y0 + (y - 0.06) * r * 0.84 * b, 0.7 * (1.3 - hypot(x, y)) + heard(rnd(i, 2)) * 0.35 * power, s, s, s * 0.12, y * 0.12, -x * 0.25, 0, 1, 0);
  },
};
let wall = {};
/* where the album is at each stop: x y z size, turn y, how far the record is out */
function albumAt(s) {
  switch (s.show) {
    case "orbit":
      return [X - R * 0.12 * (0.6 + power * 0.4), Y, 0, R * 0.56, -0.42, 0.55 + 0.35 * power];
    case "halo":
      return [X, Y, 0, R * 0.4, 0, 0];
    case "hills":
      return [X, Y + R * (port ? 0.42 : 0.3), 0, R * 0.42, -0.3, 0.5];
    case "tunnel":
      return [X, Y, -1.5, R * 0.42, 0, 0];
    case "year":
      return [X, Y, 0, R * 0.29, 0, 0];
    default:
      if (s.mat) return [X, Y, 0, R * 0.8, 0, 0];
      return [X, Y, -1.5, 0.0001, 1.2, 0];
  }
}
function measure() {
  W = root.clientWidth;
  H = $("#stage").clientHeight;
  port = W < H || (W <= 760 && H > 520);
  const flatPhone = !port && H <= 520;
  hh = 5;
  hw = (5 * W) / H;
  const u = 10 / H,
    top = tb[0].offsetHeight + H * 0.03,
    words = port ? max(...tx.slice(1, 6).map((t) => t.offsetHeight)) : 0,
    foot = H - (flatPhone ? 58 : 78) - (port ? words + 8 : flatPhone ? 6 : 20),
    x0 = port ? 0 : W * (flatPhone ? 0.44 : 0.38),
    cy = (top + foot) / 2;
  X = ((port ? 0.5 : flatPhone ? 0.71 : 0.675) * W - W / 2) * u;
  Y = (H / 2 - cy) * u;
  R = min((foot - top) / 2, port ? W * 0.47 : W * 0.29) * u;
  up = port ? (max(0, tx[6].offsetHeight - words) / 2) * u : 0; // the last section has more words below its picture
  const ww = (W - x0 - W * (port ? 0.08 : 0.05)) * u,
    wh = (foot - top) * u * 0.94;
  wall = { x: ((x0 + W * (port ? 1 : 0.97)) / 2 - W / 2) * u, y: Y, w: ww, h: wh };
  shown = port ? 48 : WALL;
  wall.g = grid(shown, ww * 0.94, wh);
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

  /* words, titles, colours */
  if (k !== near) {
    near = k;
    tb.forEach((b, i) => (i === at.i ? b.setAttribute("aria-current", "true") : b.removeAttribute("aria-current")));
    steps.forEach((l, i) => l.forEach((b, j) => b.setAttribute("aria-current", i === at.i && j === at.j)));
    const g = grounds[at.i],
      light = lightGround[g];
    setVar("--bg", `var(--${g})`);
    setVar("--fg", light ? "#0a0b0c" : "#f8f8f3");
    setVar("--go", light ? "var(--d)" : g === "m" ? "#f8f8f3" : "var(--l)");
    setVar("--on", light ? "#f8f8f3" : "#0a0b0c");
    $("meta[name=theme-color]").content = "#" + goal[g].getHexString();
  }
  const li = floor(p),
    lf = p - li,
    lx = mix(lefts[li], lefts[min(li + 1, lefts.length - 1)], ease(lf)) - lefts[0];
  $("#ts").style.transform = `translate3d(${-lx}px,0,0)`;
  tb.forEach((b, i) => {
    const w = clamp(1 - abs(i - p));
    b.style.opacity = 0.22 + 0.78 * w;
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
  $("#pr").style.transform = `scaleX(${q / (stops.length - 1)})`;

  for (const n in goal) C[n].lerp(goal[n], 1 - 0.002 ** dt);
  const U = ground.material.uniforms;
  U.a.value.copy(C[grounds[s0.i]]);
  U.b.value.copy(C[grounds[s1.i]]);
  U.r.value = f * (hypot(max(W / H, 1), 1) * 1.25);
  U.o.value.set((X / hw + 1) / 2, (Y / hh + 1) / 2);
  U.t.value = time;
  U.k.value = 0.6 + beat;
  U.size.value = R / 10;
  U.ring.value.fromArray(hits);
  const g0 = inks[grounds[s0.i]],
    g1 = inks[grounds[s1.i]];
  now.forEach((c, i) => c.copy(C[g0[i]]).lerp(C[g1[i]], f));
  U.rc.value.copy(now[0]);
  edge.color.copy(C.m).multiplyScalar(0.8);
  accent.color.copy(C.l);
  shell.color.copy(C.m);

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
    hop = s0.mat && s1.mat && k0 !== k1 ? f * TAU : 0;
  album.visible = pose[3] > 0.01;
  album.position.set(pose[0], pose[1] + sway * 0.03, pose[2]);
  album.scale.setScalar(pose[3] * (1 + soft * 0.012));
  const matW = mix(s0.mat ? 1 : 0, s1.mat ? 1 : 0, f);
  album.rotation.set(gy * 0.35 + lean * 0.04 + matW * lean * 0.1, pose[4] + turn + hop + gx * 0.5 + sway * mix(0.05, 0.26, matW), sway * 0.02);
  disc.position.set(pose[5] * 1.05, 0, -0.012);
  disc.visible = pose[5] > 0.01;
  disc.userData.spin.rotation.z = -spinA;
  const mat = (at.mat || "") + "";
  caseG.visible = mat === "cd";
  wornM.visible = mat === "worn";
  const su = shine.material.uniforms;
  shine.visible = mat === "cd" || mat === "foil";
  shine.position.z = mat === "cd" ? 0.088 : 0.038;
  su.foil.value = mat === "foil" ? 1 : 0;
  su.k.value = matW * (1 + soft * 0.15);
  su.tilt.value.set(album.rotation.y - 0.25, album.rotation.x);
  face.metalness = mat === "foil" ? 0.35 : 0;
  face.roughness = { foil: 0.2, worn: 0.95 }[mat] ?? 0.42;
  face.bumpScale = mat === "foil" ? 2.2 : 0;
  face.envMapIntensity = mat === "foil" ? 2.1 : 0.8;

  /* players arrive from the right, leave to the left, turning as they go */
  pnames.forEach((n) => {
    const o = players[n],
      w = mix(s0.player === n ? 1 : 0, s1.player === n ? 1 : 0, f),
      dir = s1.player === n && s0.player !== n ? 1 : -1;
    o.visible = w > 0.005;
    if (!o.visible) return;
    const out = 1 - w,
      size = ((R * 2) / (n === "cassette" ? (port ? 4.3 : 4.25) : 4.5)) * 0.97;
    o.position.set(X + dir * out * R * 1.5, Y + sway * 0.06, -out * 3);
    o.scale.setScalar(size * ease(w * 1.6) * (1 + soft * 0.008));
    o.rotation.set(0.1 + gy * 0.3 + lean * 0.05, -0.42 + dir * out * 2.4 + turn + gx * 0.5 + sway * 0.12, n === "cassette" ? 0.08 : 0.03);
  });
  turning.forEach(([o, r]) => (o.rotation.z = -spinA * r));

  /* tiles */
  const F0 = places[s0.show],
    F1 = places[s1.show],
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
    M.compose(V.set(A[0], A[1], A[2]), Q.setFromEuler(E3.set(A[6], A[7], A[8])), S.set(max(A[3], 1e-5), max(A[4], 1e-5), max(A[5], 1e-5)));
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
tb.forEach((b, i) =>
  b.addEventListener("click", (ev) => {
    ev.preventDefault();
    history.replaceState(null, "", b.getAttribute("href"));
    go(first[i]);
  }),
);
steps.forEach((l, i) => l.forEach((b, j) => b.addEventListener("click", () => go(first[i] + j))));
$("#pp").addEventListener("click", () => play(!on));
$("#nx").addEventListener("click", () => {
  nextTrack();
  setSong(cur + 1);
});
$$(".mac").forEach((a) => a.addEventListener("click", () => $(".note", a.closest(".tx")).classList.add("on")));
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
/* on phones, tilting the phone tilts what is in it */
addEventListener("deviceorientation", (ev) => {
  if (ev.gamma == null) return;
  px = clamp(ev.gamma / 60, -0.5, 0.5);
  py = clamp((ev.beta - 45) / 70, -0.5, 0.5);
});

/* ---------- start ---------- */
setSong(0);
for (const k in goal) C[k].copy(goal[k]);
setVar("--d", songs[0].d);
measure();
const named = () => {
  const i = ids.indexOf(location.hash.slice(1));
  if (i > 0) scrollTo({ top: first[i] * L + 1 });
};
addEventListener("resize", measure);
addEventListener("hashchange", named);
document.fonts?.ready.then(() => {
  setSong(cur); // draw the screens again with the real letters
  measure();
  named();
});
let last = 0;
gl.setAnimationLoop((t) => {
  const dt = clamp((t - last) / 1000, 0.001, 0.05);
  last = t;
  const s = songs[cur];
  if (root.dataset.song !== s.t) {
    root.dataset.song = s.t;
    for (const k of ["d", "m", "l", "a"]) setVar("--" + k, s[k]);
  }
  frame(dt);
});
root.classList.add("ready");
