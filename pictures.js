/* Every picture on the page is drawn here, after the screens of the app. These albums and artists are invented:
   each stands for one genre, and is what shows until a real song of that genre plays. */
const PI = Math.PI,
  TAU = PI * 2;
export const songs = [
  { g: "Ambient", t: "Low tide", n: "Marin", d: "#07182c", m: "#1550c0", l: "#a9dbf4", a: "#f3dcab", hue: 210 },
  { g: "Electronic", t: "Night market", n: "Suda", d: "#1a0b33", m: "#5e2ab8", l: "#ffb6da", a: "#ffd27a", hue: 270 },
  { g: "Folk", t: "Greenhouse", n: "Ola Rey", d: "#08221a", m: "#117350", l: "#d8ee88", a: "#ffc2a6", hue: 150 },
  { g: "Rock", t: "Slow engine", n: "Anva", d: "#290c09", m: "#c0301c", l: "#ffc4a3", a: "#a9d8f2", hue: 8 },
];
const FONT = (w, s) => `${w} ${s}px Inter, sans-serif`;
const circle = (g, x, y, r, c) => {
  g.fillStyle = c;
  g.beginPath();
  g.arc(x, y, r, 0, TAU);
  g.fill();
};
const box = (g, x, y, w, h, c) => {
  g.fillStyle = c;
  g.fillRect(x, y, w, h);
};
const poly = (g, c, ...p) => {
  g.fillStyle = c;
  g.beginPath();
  p.forEach(([x, y], i) => (i ? g.lineTo(x, y) : g.moveTo(x, y)));
  g.fill();
};
function wave(g, y, amp, len, ph, c) {
  g.fillStyle = c;
  g.beginPath();
  g.moveTo(0, 100);
  for (let x = 0; x <= 100; x += 1) g.lineTo(x, y + Math.sin((x / len) * TAU + ph) * amp);
  g.lineTo(100, 100);
  g.fill();
}
/* the four albums, in a 100 by 100 space */
const art = [
  (g) => {
    box(g, 0, 0, 100, 100, "#123f96");
    for (let i = 5; i > 0; i--) circle(g, 62, 40, 17 + i * 6.5, `rgba(120,180,240,${0.1})`);
    circle(g, 62, 40, 17, "#f6e4b8");
    const sea = ["#1c5fc4", "#2f7fd8", "#58a5e6", "#8ac8f2", "#c4e6f8"];
    sea.forEach((c, i) => wave(g, 54 + i * 9.5, 2.6 + i * 0.35, 44 + i * 7, i * 1.9, c));
    for (let i = 0; i < 7; i++) box(g, 62 - (15 - i * 1.7), 57 + i * 5.6, (15 - i * 1.7) * 2, 1.3, "#f6e4b8");
  },
  (g) => {
    box(g, 0, 0, 100, 100, "#3d1b7d");
    circle(g, 74, 24, 11, "#ffd9ec");
    [[0, 44, 16], [17, 34, 13], [31, 52, 15], [47, 28, 17], [65, 46, 14], [80, 38, 20]].forEach(([x, y, w], i) => {
      box(g, x, y, w, 80, i % 2 ? "#27104f" : "#2e1460");
      for (let a = 0; a < 3; a++) for (let b = 0; b < 7; b++) if ((a * 7 + b * 5 + i * 3) % 4 < 2) box(g, x + 2.4 + a * 4, y + 5 + b * 7, 2, 3, b % 3 ? "#ffd27a" : "#ff9fd0");
    });
    g.strokeStyle = "#ffd3e8";
    g.lineWidth = 0.6;
    for (const [y, s] of [[8, 0], [66, 1]]) {
      g.beginPath();
      g.moveTo(-5, y);
      g.quadraticCurveTo(50, y + 24, 105, y);
      g.stroke();
      for (let i = 0; i < 6; i++) {
        const x = 8 + i * 17,
          t = (x + 5) / 110,
          yy = y + 48 * t * (1 - t);
        circle(g, x, yy + 5, 4.4, (i + s) % 2 ? "#ff8fc4" : "#ffd27a");
        box(g, x - 0.4, yy, 0.8, 2, "#ffd3e8");
      }
    }
  },
  (g) => {
    box(g, 0, 0, 100, 100, "#125c43");
    for (let i = 0; i < 5; i++) box(g, i * 25 - 0.5, 0, 1, 100, "#1b7556");
    for (let i = 0; i < 4; i++) box(g, 0, i * 25 + 24.5, 100, 1, "#1b7556");
    circle(g, 50, 24, 13, "#ffc2a6");
    const leaf = (x, y, a, s, c, v) => {
      g.save();
      g.translate(x, y);
      g.rotate(a);
      g.scale(s, s);
      g.fillStyle = c;
      g.beginPath();
      g.moveTo(0, 0);
      g.bezierCurveTo(-13, -12, -11, -32, 0, -42);
      g.bezierCurveTo(11, -32, 13, -12, 0, 0);
      g.fill();
      box(g, -0.4, -38, 0.8, 38, v);
      g.restore();
    };
    [[-1.15, 1.15, "#1e8a63"], [1.15, 1.15, "#1e8a63"], [-0.78, 1.25, "#5fb35f"], [0.78, 1.25, "#5fb35f"], [-0.38, 1.35, "#a5d45f"], [0.38, 1.35, "#a5d45f"], [0, 1.42, "#e2f29a"]].forEach(([a, s, c]) => leaf(50, 98, a, s, c, "#0d4936"));
  },
  (g) => {
    box(g, 0, 0, 100, 100, "#c23320");
    ["#d9502f", "#ea7a4d", "#f6a97a", "#ffd4b4"].forEach((c, i) => circle(g, 60, 46, 40 - i * 9, c));
    circle(g, 60, 46, 5, "#c23320");
    box(g, 0, 74, 100, 26, "#4a120b");
    for (let i = 0; i < 9; i++) box(g, i * 12 - 2, 82, 7, 1.6, "#ffc4a3");
    box(g, 12, 58, 34, 12, "#4a120b");
    box(g, 34, 47, 12, 12, "#4a120b");
    box(g, 16, 48, 5, 11, "#4a120b");
    [18, 29, 40].forEach((x) => {
      circle(g, x, 71.5, 4.8, "#ffd4b4");
      circle(g, x, 71.5, 1.8, "#4a120b");
    });
    [[18, 42, 3], [14, 35, 4], [8, 27, 5]].forEach(([x, y, r]) => circle(g, x, y, r, "#ffd4b4"));
  },
];
export function drawCover(g, s, song, titled = true) {
  if (song.img) return g.drawImage(song.img, 0, 0, s, s);
  g.save();
  g.scale(s / 100, s / 100);
  art[songs.findIndex((o) => o.g === song.g)](g);
  if (titled) {
    g.fillStyle = "#fff";
    g.font = FONT(300, 8);
    g.textBaseline = "alphabetic";
    g.fillText(song.t.toLowerCase(), 5.5, 12.5);
  }
  g.restore();
}
/* more covers for the shelves: ten designs in thirteen sets of colours */
const shades = [
  [205, "#0b2a4a", "#1f5f9e", "#6fb3e0", "#e6f3fb"],
  [215, "#0a1f44", "#2746a8", "#7d9bea", "#ffd9a8"],
  [190, "#07323b", "#14798a", "#6cc7cf", "#f4f1de"],
  [235, "#17164a", "#3d3aa6", "#8f8df0", "#ffc9de"],
  [265, "#251046", "#5f3a9e", "#b093e6", "#f7e6b5"],
  [172, "#08332e", "#1d7a69", "#7ccab4", "#fbe3c0"],
  [198, "#123540", "#2d8fb5", "#a6dcec", "#ff9a76"],
  [330, "#3f0f2b", "#a83a6c", "#ec8fb1", "#fde4d3"],
  [12, "#3d120c", "#b8432b", "#ee8f6b", "#ffe2c4"],
  [38, "#3e2708", "#c98a25", "#f2c25f", "#fff3d6"],
  [222, "#20273a", "#55627f", "#a7b4cc", "#f2c25f"],
  [150, "#12301d", "#3f7d4d", "#9bc98a", "#f7efc9"],
  [28, "#402013", "#c86a3b", "#f3b184", "#24435c"],
];
/* the songs whose real covers take these places, once they are here */
export const real = [];
export const hueOf = (i) => (real[i]?.hue ?? shades[(i * 7) % shades.length][0]) + i * 0.01;
export function wallCover(g, s, i) {
  if (real[i]) return g.drawImage(real[i].img, 0, 0, s, s);
  const [d, a, b, c] = shades[(i * 7) % shades.length].slice(1),
    k = floorMod(i * 3 + ((i / 10) | 0), 10);
  g.save();
  g.scale(s / 100, s / 100);
  box(g, 0, 0, 100, 100, a);
  [
    () => [38, 29, 20, 10].forEach((r, j) => circle(g, 50, 50, r, [b, d, c, a][j])),
    () => (poly(g, b, [0, 100], [50, 22], [100, 100]), poly(g, c, [50, 100], [75, 58], [100, 100]), circle(g, 24, 24, 9, c)),
    () => (circle(g, 66, 40, 20, c), wave(g, 58, 4, 60, i, b), wave(g, 76, 4, 48, i * 2, d)),
    () => [0, 1, 2, 3, 4, 5, 6].forEach((j) => box(g, 12 + j * 11, 50 - ((j * 37 + i * 13) % 36), 6, 2 * ((j * 37 + i * 13) % 36) + 6, j % 3 ? b : c)),
    () => (box(g, 0, 0, 50, 50, b), box(g, 50, 50, 50, 50, d), circle(g, 75, 25, 15, c), circle(g, 25, 75, 15, c)),
    () => {
      for (let j = 0; j < 12; j++) {
        const t = (j / 12) * TAU;
        poly(g, j % 2 ? b : c, [50, 50], [50 + Math.cos(t) * 90, 50 + Math.sin(t) * 90], [50 + Math.cos(t + 0.27) * 90, 50 + Math.sin(t + 0.27) * 90]);
      }
      circle(g, 50, 50, 14, d);
    },
    () => (circle(g, 38, 50, 26, b), circle(g, 62, 50, 26, c), box(g, 48.5, 14, 3, 72, d)),
    () => {
      for (let y = 0; y < 5; y++) for (let x = 0; x < 5; x++) circle(g, 18 + x * 16, 18 + y * 16, 2 + ((x * y + i) % 5), (x + y) % 2 ? b : c);
    },
    () => (box(g, 0, 62, 100, 38, d), circle(g, 50, 62, 26, c), box(g, 0, 62, 100, 38, d), [70, 78, 86].forEach((y, j) => box(g, 26 + j * 6, y, 48 - j * 12, 2.4, b))),
    () => (poly(g, b, [0, 0], [100, 0], [0, 100]), poly(g, d, [100, 100], [100, 36], [36, 100]), circle(g, 50, 50, 12, c)),
  ][k]();
  g.restore();
}
const floorMod = (a, b) => ((a % b) + b) % b;

/* ---------- the app: its colours, its small drawings and its screens ---------- */
export const APP = { ink: "#050505", panel: "#0e0e0e", line: "#414141", paper: "#fbfbf5", muted: "#c4c4ba", signal: "#ff4f00" };
const MONO = (s) => `400 ${s}px ui-monospace, "Roboto Mono", Menlo, monospace`;
const say = (g, text, x, y, w, size, weight, c = APP.paper) => {
  // one line, cut with dots where it does not fit
  g.font = FONT(weight, size);
  g.fillStyle = c;
  let v = text;
  while (v.length > 1 && g.measureText(v === text ? v : v + "…").width > w) v = v.slice(0, -1).trimEnd();
  g.fillText(v === text ? v : v + "…", x, y);
};
const mono = (g, text, x, y, size, c = APP.muted) => {
  g.font = MONO(size);
  g.fillStyle = c;
  g.fillText(text, x, y);
};
const lines = (g, c, w, ...all) => {
  g.strokeStyle = c;
  g.lineWidth = w;
  g.lineCap = g.lineJoin = "round";
  for (const p of all) {
    g.beginPath();
    p.forEach(([x, y], i) => (i ? g.lineTo(x, y) : g.moveTo(x, y)));
    g.stroke();
  }
};
/* icons, s wide, around x y */
const icon = {
  play: (g, x, y, s, c) => poly(g, c, [x - 0.24 * s, y - 0.34 * s], [x + 0.36 * s, y], [x - 0.24 * s, y + 0.34 * s]),
  pause: (g, x, y, s, c) => [-0.24, 0.07].forEach((q) => box(g, x + q * s, y - 0.32 * s, 0.17 * s, 0.64 * s, c)),
  skip: (g, x, y, s, c, d) => {
    poly(g, c, [x - d * 0.28 * s, y - 0.29 * s], [x + d * 0.17 * s, y], [x - d * 0.28 * s, y + 0.29 * s]);
    box(g, x + (d > 0 ? 0.2 : -0.28) * s, y - 0.29 * s, 0.08 * s, 0.58 * s, c);
  },
  shuffle: (g, x, y, s, c) => lines(g, c, 1.8, [[x - 10, y - 6], [x - 5, y - 6], [x + 4, y + 6], [x + 10, y + 6]], [[x - 10, y + 6], [x - 5, y + 6], [x + 4, y - 6], [x + 10, y - 6]], [[x + 7, y - 9], [x + 10, y - 6], [x + 7, y - 3]], [[x + 7, y + 3], [x + 10, y + 6], [x + 7, y + 9]]),
  queue: (g, x, y, s, c) => lines(g, c, 1.8, [[x - 9, y - 6], [x + 9, y - 6]], [[x - 9, y], [x + 9, y]], [[x - 9, y + 6], [x + 2, y + 6]]),
  lyrics: (g, x, y, s, c) => lines(g, c, 1.8, [[x - 9, y - 7], [x + 9, y - 7], [x + 9, y + 5], [x - 3, y + 5], [x - 7, y + 9], [x - 7, y + 5], [x - 9, y + 5], [x - 9, y - 7]], [[x - 5, y - 3], [x + 5, y - 3]], [[x - 5, y + 1], [x + 2, y + 1]]),
  options: (g, x, y, s, c) => [-7, 0, 7].forEach((d) => circle(g, x + d, y, 1.9, c)),
  repeat: (g, x, y, s, c) => lines(g, c, 1.8, [[x - 9, y + 1], [x - 9, y - 5], [x + 9, y - 5]], [[x + 6, y - 8], [x + 9, y - 5], [x + 6, y - 2]], [[x + 9, y - 1], [x + 9, y + 5], [x - 9, y + 5]], [[x - 6, y + 2], [x - 9, y + 5], [x - 6, y + 8]]),
  cross: (g, x, y, s, c) => lines(g, c, s * 0.12, [[x - 0.3 * s, y - 0.3 * s], [x + 0.3 * s, y + 0.3 * s]], [[x + 0.3 * s, y - 0.3 * s], [x - 0.3 * s, y + 0.3 * s]]),
};
/* theme packs change the app's colours and nothing else. These three are made up. */
export const themes = [
  { ink: "#f3efe6", panel: "#e6e0d3", line: "#c9c2b3", paper: "#17161a", muted: "#5f5a52", signal: "#d6245c" },
  { ink: "#06231d", panel: "#0d342b", line: "#2d5a4e", paper: "#eefaf3", muted: "#a2c9ba", signal: "#4fe0a0" },
  { ink: "#1d1038", panel: "#2a1a4d", line: "#4b3a73", paper: "#fbf4ff", muted: "#c0b0da", signal: "#ffb62e" },
];
export const themed = (theme, draw) => {
  const own = { ...APP };
  Object.assign(APP, theme);
  draw();
  Object.assign(APP, own);
};
/* a canvas used in the app's own measures, w of them across */
const inUnits = (g, w, across, draw) => {
  g.save();
  g.scale(w / across, w / across);
  g.textBaseline = "alphabetic";
  draw();
  g.restore();
};
const bar = (g, x, y, w, h, part, back = APP.line) => (box(g, x, y, w, h, back), box(g, x, y, w * part, h, APP.signal));
export const PART = 0.38; // how far into the song the screens show
export const screens = {
  standard: (g, w, h, s, cover) =>
    inUnits(g, w, 390, () => {
      box(g, 0, 0, 390, 900, APP.ink);
      g.drawImage(cover, 0, 0, 390, 390);
      say(g, s.t, 16, 442, 358, 40, 200);
      // the small moving picture beside the artist
      circle(g, 40, 487, 24, APP.panel);
      for (let i = 0; i < 9; i++) box(g, 23 + i * 4, 487 - (4 + ((i * 7) % 11)), 2.4, 2 * (4 + ((i * 7) % 11)), i % 3 ? s.l : APP.signal);
      say(g, s.n, 78, 495, 296, 25, 300, APP.muted);
      bar(g, 16, 548, 358, 3, PART);
      circle(g, 16 + 358 * PART, 549.5, 7, APP.signal);
      mono(g, "01:32", 16, 576, 12);
      mono(g, "04:03", 338, 576, 12);
      ["shuffle", "queue", "lyrics", "options", "repeat"].forEach((k, i) => icon[k](g, 79 + i * 58, 626, 24, i ? APP.muted : APP.signal));
      circle(g, 195, 718, 44, APP.signal);
      icon.pause(g, 195, 718, 42, APP.ink);
      icon.skip(g, 76, 718, 42, APP.paper, -1);
      icon.skip(g, 314, 718, 42, APP.paper, 1);
    }),
  wheel: (g, w, h, s, cover) =>
    inUnits(g, w, 390, () => {
      box(g, 0, 0, 390, 900, APP.ink);
      box(g, 21, 92, 348, 212, APP.panel);
      g.drawImage(cover, 36, 107, 117, 117);
      say(g, s.t, 168, 140, 186, 26, 200);
      say(g, s.n, 168, 166, 186, 18, 300, APP.muted);
      icon.options(g, 178, 206, 24, APP.muted);
      mono(g, "SONG", 36, 262, 11);
      mono(g, "01:32 / 04:03", 263, 262, 11);
      bar(g, 36, 276, 318, 3, PART);
    }),
  pocket: (g, w, h, s, cover) =>
    inUnits(g, w, 326, () => {
      box(g, 0, 0, 326, 246, APP.ink);
      box(g, 0, 0, 326, 28, APP.panel);
      say(g, "now playing", 12, 19, 200, 14, 400);
      icon.play(g, 306, 14, 14, APP.signal);
      g.drawImage(cover, 12, 44, 138, 138);
      say(g, s.t, 164, 74, 150, 20, 400);
      say(g, s.n, 164, 97, 150, 14, 400, APP.muted);
      say(g, "1 of 12", 164, 176, 150, 12, 400, APP.muted);
      bar(g, 12, 202, 302, 5, PART);
      mono(g, "1:32", 12, 226, 11);
      mono(g, "-2:31", 280, 226, 11);
    }),
  /* the paper label of the cassette */
  tape: (g, w, h, s, cover) =>
    inUnits(g, w, 242, () => {
      box(g, 0, 0, 242, 116, "#efe9dc");
      g.drawImage(cover, 5, 5, 42, 42);
      say(g, s.t, 54, 20, 180, 16, 500, "#17171a");
      say(g, s.n, 54, 40, 180, 12, 400, "#4b4a45");
      box(g, 54, 24.5, 182, 0.7, "#b9b2a2");
      box(g, 54, 45, 182, 0.7, "#b9b2a2");
      [1, 0.62, 0.32].forEach((q, i) => {
        g.globalAlpha = q;
        box(g, 0, 61 + i * 11, 242, 8, APP.signal);
      });
      g.globalAlpha = 1;
      g.fillStyle = "#ece5d6";
      g.beginPath();
      g.roundRect(36, 48, 170, 56, 28);
      g.fill();
    }),
  /* the community inside the app: the themes, and the visuals */
  shelf: (g, w, h, page) =>
    inUnits(g, w, 390, () => {
      box(g, 0, 0, 390, 900, APP.ink);
      say(g, "community", 16, 74, 360, 48, 200);
      let x = 16;
      ["themes", "visuals", "extensions"].forEach((t, i) => {
        say(g, t, x, 122, 200, 18, i === page ? 600 : 400, i === page ? APP.paper : APP.muted);
        const wide = g.measureText(t).width;
        if (i === page) box(g, x, 133, wide, 2, APP.signal);
        x += wide + 26;
      });
      box(g, 0, 135, 390, 1, APP.line);
      for (let i = 0; i < 6; i++) {
        const s = 173,
          cx = 16 + (i % 2) * (s + 12),
          cy = 156 + ((i / 2) | 0) * 232,
          k = songs[(i * 3 + 1) % songs.length],
          t = themes[i % 3];
        g.save();
        g.beginPath();
        g.rect(cx, cy, s, s);
        g.clip();
        if (page) {
          box(g, cx, cy, s, s, "#000");
          for (let n = 0; n < 24; n++) {
            const a = 0.5 + 0.5 * Math.sin(n * (0.5 + i * 0.23) + i * 2),
              c = n % 2 ? k.l : k.m;
            if (i % 3 === 0) box(g, cx + 8 + n * 6.6, cy + s / 2 - 10 - a * 55, 4, 20 + a * 110, c);
            else {
              g.strokeStyle = c;
              g.lineWidth = 2.5;
              g.beginPath();
              if (i % 3 === 1) g.arc(cx + s / 2 + a * 14, cy + s / 2, 4 + n * 5, 0, TAU);
              else for (let q = 0; q <= s; q += 4) g.lineTo(cx + q, cy + 20 + n * 6 + Math.sin(q / 22 + n * 0.3 + i) * 10 * a);
              g.stroke();
            }
          }
        } else {
          box(g, cx, cy, s, s, t.ink);
          g.save();
          g.translate(cx + 14, cy + 14);
          g.beginPath();
          g.rect(0, 0, 84, 84);
          g.clip();
          drawCover(g, 84, k, false);
          g.restore();
          box(g, cx + 14, cy + 112, 100, 9, t.paper);
          box(g, cx + 14, cy + 129, 64, 6, t.muted);
          box(g, cx + 14, cy + 151, s - 28, 3, t.line);
          box(g, cx + 14, cy + 151, 58, 3, t.signal);
          circle(g, cx + 136, cy + 56, 20, t.signal);
        }
        g.restore();
        say(g, (page ? ["Rain", "Ripple", "Tide", "Static", "Orbit", "Dunes"] : ["Paper", "Fern", "Plum", "Linen", "Moss", "Dusk"])[i], cx, cy + s + 22, s, 16, 600);
        say(g, page ? "visuals" : "theme", cx, cy + s + 41, s, 13, 400, APP.muted);
      }
    }),
  /* the library on a Mac: artists, albums, songs, and the bar on top */
  mac: (g, w, h, s, cover) =>
    inUnits(g, w, 960, () => {
      const line = (x, y, a, b) => box(g, x, y, a, b, APP.line),
        head = (t, x) => mono(g, t, x, 150, 10, APP.signal),
        time = (i) => `${2 + (i % 4)}:${String((i * 17 + 11) % 60).padStart(2, "0")}`;
      box(g, 0, 0, 960, 600, APP.ink);
      box(g, 0, 0, 960, 62, APP.panel);
      ["#ff5f57", "#febc2e", "#28c840"].forEach((c, i) => circle(g, 16 + i * 16, 14, 5, c));
      g.drawImage(cover, 74, 10, 42, 42);
      say(g, s.t, 128, 29, 230, 13, 600);
      say(g, s.n, 128, 45, 230, 11, 400, APP.muted);
      icon.skip(g, 436, 24, 22, APP.paper, -1);
      icon.pause(g, 480, 24, 24, APP.signal);
      icon.skip(g, 524, 24, 22, APP.paper, 1);
      bar(g, 350, 47, 260, 3, PART);
      line(0, 62, 960, 1);
      let x = 20;
      ["library", "playlists", "playing"].forEach((t, i) => {
        say(g, t, x, 112, 300, 38, 200, i ? "#6f6f69" : APP.paper);
        x += g.measureText(t).width + 24;
      });
      line(0, 130, 960, 1);
      line(160, 130, 1, 470);
      line(370, 130, 1, 470);
      ["ARTISTS", "ALBUMS", "SONGS"].forEach((t, i) => head(t, [16, 174, 386][i]));
      box(g, 0, 162, 160, 26, "#1d1d1c");
      box(g, 0, 162, 3, 26, APP.signal);
      const names = [...new Set([...songs, ...real].map((o) => o.n))].slice(0, 15);
      ["All artists", ...names].forEach((t, i) => say(g, t, 16, 179 + i * 26, 136, 12, i ? 400 : 600, i ? APP.muted : APP.paper));
      for (let i = 0; i < 9; i++) {
        const o = songs[i % songs.length],
          y = 162 + i * 48;
        g.save();
        g.translate(174, y);
        g.beginPath();
        g.rect(0, 0, 38, 38);
        g.clip();
        i < songs.length ? drawCover(g, 38, o) : wallCover(g, 38, i);
        g.restore();
        say(g, i < songs.length ? o.t : real[i]?.t || MORE[i], 222, y + 17, 138, 12, 600);
        say(g, i < songs.length ? o.n : real[i]?.n || names[i % names.length], 222, y + 32, 138, 10.5, 400, APP.muted);
      }
      for (let i = 0; i < 18; i++) {
        const y = 179 + i * 24;
        say(g, i ? real[i + 8]?.t || MORE[i % MORE.length] : s.t, 386, y, 250, 12, 600, i ? APP.paper : APP.signal);
        say(g, i ? real[i + 8]?.n || names[i % names.length] : s.n, 650, y, 180, 11, 400, APP.muted);
        mono(g, time(i), 890, y, 10.5);
        box(g, 386, y + 7, 556, 0.6, "#262625");
      }
    }),
  /* the picture the app makes of a year. The numbers are made up. */
  year: (g, w, h, s, cover) =>
    inUnits(g, w, 320, () => {
      box(g, 0, 0, 320, 400, s.d);
      g.drawImage(cover, 0, 0, 320, 320);
      const f = g.createLinearGradient(0, 90, 0, 300);
      f.addColorStop(0, s.d + "00");
      f.addColorStop(0.75, s.d);
      f.addColorStop(1, s.d);
      g.fillStyle = f;
      g.fillRect(0, 90, 320, 232);
      say(g, "2026", 18, 50, 200, 44, 200);
      say(g, "1,284", 18, 284, 284, 64, 200);
      say(g, "plays, about 76 hours of music", 20, 306, 284, 14, 400, APP.muted);
      [["songs", "t"], ["artists", "n"]].forEach(([name, k], i) => {
        say(g, name, 20 + i * 146, 332, 130, 11, 400, s.l);
        songs.slice(0, 3).forEach((o, j) => say(g, o[k], 20 + i * 146, 349 + j * 16, 130, 13, 400));
      });
      say(g, "relay", 272, 388, 60, 13, 300, APP.muted);
    }),
};
/* behind the cassette's window: two rolls of tape, and the marks on the glass */
export function rolls(g, w) {
  inUnits(g, w, 160, () => {
    box(g, 0, 0, 160, 46, "#0d0d0f");
    [[23, 56], [137, 34]].forEach(([x, r]) => {
      circle(g, x, 23, r, "#35231b");
      for (let q = 20; q < r; q += 3) {
        g.strokeStyle = q % 2 ? "#442e24" : "#2a1b15";
        g.lineWidth = 0.6;
        g.beginPath();
        g.arc(x, 23, q, 0, TAU);
        g.stroke();
      }
    });
    for (let i = 0; i < 9; i++) box(g, 56 + i * 6, 36, 0.7, i % 4 ? 4 : 7, "rgba(255,255,255,.55)");
  });
}
/* the wheel: two rings around a ridged disc. The small ring is the volume, the lit one the place in the song. */
export function wheelFace(g, s) {
  inUnits(g, s, 322, () => {
    circle(g, 161, 161, 161, APP.panel);
    const gap = (24 * PI) / 180;
    [[0.457, PART, 1], [0.4, 0.7, 0]].forEach(([r, part, on]) => {
      const a = -PI / 2 + gap,
        len = TAU - gap * 2,
        c = on ? APP.signal : "rgba(251,251,245,.55)";
      g.lineCap = "round";
      g.lineWidth = on ? 7.7 : 3.5;
      g.strokeStyle = "rgba(196,196,186,.24)";
      g.beginPath();
      g.arc(161, 161, r * 322, a, a + len);
      g.stroke();
      g.strokeStyle = c;
      g.beginPath();
      g.arc(161, 161, r * 322, a, a + len * part);
      g.stroke();
      circle(g, 161 + Math.cos(a + len * part) * r * 322, 161 + Math.sin(a + len * part) * r * 322, on ? 7.6 : 4, on ? APP.signal : APP.paper);
    });
    g.textAlign = "center";
    mono(g, "song", 161, 18, 11, APP.signal);
    mono(g, "volume", 161, 36, 9);
    g.textAlign = "left";
  });
}
export function wheelDisc(g, s) {
  g.clearRect(0, 0, s, s);
  inUnits(g, s, 226, () => {
    circle(g, 113, 113, 113, "#0a0a0a");
    for (let i = 0; i < 30; i++) {
      const a = (i / 30) * TAU;
      lines(g, "rgba(196,196,186,.55)", 1.5, [[113 + Math.cos(a) * 103, 113 + Math.sin(a) * 103], [113 + Math.cos(a) * 109, 113 + Math.sin(a) * 109]]);
    }
  });
}
/* what stays still on top of the disc */
export function wheelKeys(g, s) {
  g.clearRect(0, 0, s, s);
  inUnits(g, s, 322, () => {
    icon.skip(g, 70, 161, 34, APP.paper, -1);
    icon.skip(g, 252, 161, 34, APP.paper, 1);
    circle(g, 161, 161, 50, APP.ink);
    icon.pause(g, 161, 161, 40, APP.paper);
  });
}
/* the pocket player's dark wheel, ridged at the edge */
export function clickWheel(g, s) {
  g.clearRect(0, 0, s, s);
  inUnits(g, s, 306, () => {
    const f = g.createLinearGradient(60, 0, 246, 306);
    f.addColorStop(0, "#1d1e20");
    f.addColorStop(0.5, "#2b2d30");
    f.addColorStop(1, "#37393d");
    circle(g, 153, 153, 153, f);
    for (let i = 0; i < 60; i++) {
      const a = (i / 60) * TAU;
      lines(g, i % 5 ? "rgba(233,234,236,.28)" : "rgba(233,234,236,.7)", 1.3, [[153 + Math.cos(a) * 143, 153 + Math.sin(a) * 143], [153 + Math.cos(a) * 149, 153 + Math.sin(a) * 149]]);
    }
    g.textAlign = "center";
    say(g, "menu", 153, 42, 100, 17, 500);
    g.textAlign = "left";
    icon.skip(g, 34, 153, 26, APP.paper, -1);
    icon.skip(g, 272, 153, 26, APP.paper, 1);
    icon.play(g, 146, 272, 22, APP.paper);
    icon.pause(g, 164, 272, 20, APP.paper);
  });
}
/* brushed silver, with the two small keys at the bottom */
export function brushed(g, w, h) {
  const f = g.createLinearGradient(0, 0, w, h);
  [[0, "#e4e6e8"], [0.35, "#c6c9cd"], [0.6, "#d4d7da"], [1, "#9a9ea4"]].forEach(([p, c]) => f.addColorStop(p, c));
  g.fillStyle = f;
  g.fillRect(0, 0, w, h);
  for (let y = 0; y < h; y += 2) box(g, noise(y) * w * 0.3, y, w * (0.5 + 0.5 * noise(y + 0.5)), 1, noise(y + 0.2) > 0.5 ? "rgba(255,255,255,.16)" : "rgba(40,44,52,.09)");
  const u = w / 358;
  icon.cross(g, 28 * u, h - 28 * u, 15 * u, "#3b3e43");
  [-6, 0, 6].forEach((d) => circle(g, w - 28 * u + d * u, h - 28 * u, 1.9 * u, "#3b3e43"));
}

/* ---------- surfaces ---------- */
const noise = (i) => {
  const v = Math.sin(i * 78.233) * 43758.5453;
  return v - Math.floor(v);
};
/* a sleeve that was loved for years: the mark of the record inside, rubbed edges, small creases */
export function wear(g, s) {
  g.clearRect(0, 0, s, s);
  g.lineCap = "round";
  for (let i = 0; i < 900; i++) {
    const a = noise(i) * TAU,
      r = s * (0.435 + (noise(i + 0.3) - 0.5) * 0.03);
    g.strokeStyle = `rgba(250,244,232,${0.1 + 0.3 * noise(i + 0.6)})`;
    g.lineWidth = 0.6 + noise(i + 0.1) * 2;
    g.beginPath();
    g.arc(s / 2, s / 2, r, a, a + 0.03 + noise(i + 0.9) * 0.14);
    g.stroke();
  }
  for (let i = 0; i < 9000; i++) {
    const side = i % 4,
      t = noise(i + 0.2) * s,
      worn = 0.35 + 0.65 * Math.abs(Math.sin(t * 0.013 + side * 2)) + (Math.min(t, s - t) < s * 0.07 ? 1.6 : 0),
      far = noise(i + 0.7) ** 3 * s * 0.017 * worn,
      x = side < 2 ? t : side === 2 ? far : s - far,
      y = side >= 2 ? t : side ? far : s - far;
    circle(g, x, y, 0.6 + noise(i + 0.4) * 1.9, `rgba(250,244,232,${0.3 + 0.6 * noise(i + 0.5)})`);
  }
  const crease = (...p) => {
    for (const [o, c, w] of [[2, "rgba(20,14,8,.35)", 3], [0, "rgba(255,250,240,.75)", 2.2]]) {
      g.strokeStyle = c;
      g.lineWidth = w;
      g.beginPath();
      p.forEach(([x, y], i) => (i ? g.lineTo(x * s + o, y * s + o) : g.moveTo(x * s + o, y * s + o)));
      g.stroke();
    }
  };
  crease([0.8, 0], [0.87, 0.07], [0.93, 0.1], [1, 0.19]);
  crease([0, 0.86], [0.06, 0.9], [0.13, 1]);
  crease([0.03, 0], [0, 0.05]);
}
/* the two bright wedges that light makes on a record */
export function sheen(g, s) {
  const c = g.createConicGradient(0.5, s / 2, s / 2),
    k = (p, a) => c.addColorStop(p, `rgba(210,225,245,${a})`);
  k(0, 0.42); k(0.05, 0.12); k(0.11, 0); k(0.4, 0); k(0.46, 0.14); k(0.5, 0.5); k(0.54, 0.14); k(0.6, 0); k(0.9, 0); k(0.96, 0.12); k(1, 0.42); // prettier-ignore
  g.clearRect(0, 0, s, s);
  g.fillStyle = c;
  g.fillRect(0, 0, s, s);
}

/* ---------- the colours of a real cover ---------- */
const rgb = (h, s, l) => {
  const k = (n) => (n + h / 30) % 12,
    a = s * Math.min(l, 1 - l);
  return [0, 8, 4].map((n) => l - a * Math.max(-1, Math.min(k(n) - 3, 9 - k(n), 1)));
};
const hex = (c) => "#" + c.map((v) => Math.round(v * 255).toString(16).padStart(2, "0")).join("");
const bright = (c) => c.map((v) => (v > 0.04 ? ((v + 0.055) / 1.055) ** 2.4 : v / 12.92)).reduce((t, v, i) => t + v * [0.2126, 0.7152, 0.0722][i], 0);
/* the strongest colour of the cover, and the next one that is really another colour */
export function coloursOf(px) {
  const bins = Array.from({ length: 36 }, () => [0, 0]); // weight, saturation
  let all = 0;
  for (let i = 0; i < px.length; i += 4) {
    const c = [px[i] / 255, px[i + 1] / 255, px[i + 2] / 255],
      hi = Math.max(...c),
      lo = Math.min(...c),
      d = hi - lo,
      sat = d / (1 - Math.abs(hi + lo - 1) || 1);
    if (d < 0.06) continue;
    const h = 60 * (hi === c[0] ? floorMod((c[1] - c[2]) / d, 6) : hi === c[1] ? (c[2] - c[0]) / d + 2 : (c[0] - c[1]) / d + 4);
    const b = bins[Math.floor(h / 10) % 36];
    b[0] += d;
    b[1] += d * sat;
    all += d;
  }
  const near = (i) => bins[i][0] + 0.6 * (bins[(i + 1) % 36][0] + bins[(i + 35) % 36][0]),
    best = (ok) => bins.reduce((m, _, i) => (ok(i) && (m < 0 || near(i) > near(m)) ? i : m), -1),
    one = best(() => true),
    away = (i) => Math.min(floorMod(i - one, 36), floorMod(one - i, 36)),
    two = best((i) => away(i) > 4),
    hue = one * 10 + 5,
    grey = all / (px.length / 4) < 0.02,
    sat = grey ? 0.05 : Math.min(0.8, Math.max(0.35, bins[one][1] / bins[one][0])),
    hue2 = two >= 0 && near(two) > near(one) * 0.08 ? two * 10 + 5 : (hue + 170) % 360;
  let l = 0.46;
  while (l > 0.1 && 1.05 / (bright(rgb(hue, sat, l)) + 0.05) < 5.2) l -= 0.01; // white words have to stay easy to read
  return { hue, d: hex(rgb(hue, sat * 0.8, 0.075)), m: hex(rgb(hue, sat, l)), l: hex(rgb(hue, sat, 0.82)), a: hex(rgb(hue2, grey ? 0.05 : 0.75, 0.82)) };
}
/* song names for the lists, made up */
const MORE = ["Blue door", "Harbour lights", "First train home", "Paper boats", "Glass roof", "Long wave", "Tide pools", "Night market", "Soft launch", "Grey water", "North pier", "Lift", "Old rooms", "Fog horn", "Yellow field", "Last stall", "Mirror", "Countdown"];
