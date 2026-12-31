/* Every picture on the page is drawn here. The albums and the artists are invented. */
const PI = Math.PI,
  TAU = PI * 2;
export const songs = [
  { t: "Low tide", n: "Marin", d: "#07182c", m: "#1550c0", l: "#a9dbf4", a: "#f3dcab", hue: 210 },
  { t: "Night market", n: "Suda", d: "#1a0b33", m: "#5e2ab8", l: "#ffb6da", a: "#ffd27a", hue: 270 },
  { t: "Greenhouse", n: "Ola Rey", d: "#08221a", m: "#117350", l: "#d8ee88", a: "#ffc2a6", hue: 150 },
  { t: "Slow engine", n: "Anva", d: "#290c09", m: "#c0301c", l: "#ffc4a3", a: "#a9d8f2", hue: 8 },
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
export function drawCover(g, s, song) {
  g.save();
  g.scale(s / 100, s / 100);
  art[songs.indexOf(song)](g);
  g.fillStyle = "#fff";
  g.font = FONT(300, 8);
  g.textBaseline = "alphabetic";
  g.fillText(song.t.toLowerCase(), 5.5, 12.5);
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
export const hueOf = (i) => shades[(i * 7) % shades.length][0] + i * 0.01;
export function wallCover(g, s, i) {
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

/* ---------- what is on the players' screens ---------- */
const fit = (g, text, w, size, weight) => {
  g.font = FONT(weight, size);
  const m = g.measureText(text).width;
  if (m > w) g.font = FONT(weight, (size * w) / m);
};
const controls = (g, x, y, s, c, ink) => {
  circle(g, x, y, 0.62 * s, c);
  poly(g, ink, [x - 0.17 * s, y - 0.27 * s], [x + 0.29 * s, y], [x - 0.17 * s, y + 0.27 * s]);
  for (const d of [-1, 1]) {
    const q = x + d * 1.7 * s;
    poly(g, "#f8f8f3", [q - d * 0.2 * s, y - 0.25 * s], [q + d * 0.2 * s, y], [q - d * 0.2 * s, y + 0.25 * s]);
    box(g, q + d * 0.2 * s - 0.03 * s, y - 0.25 * s, 0.07 * s, 0.5 * s, "#f8f8f3");
  }
};
export const screens = {
  standard(g, w, h, s, cover) {
    box(g, 0, 0, w, h, s.d);
    g.fillStyle = "#f8f8f3";
    fit(g, "now playing", w - 72, 92, 200);
    g.fillText("now playing", 32, 142);
    g.drawImage(cover, 32, 200, w - 64, w - 64);
    g.fillStyle = "#f8f8f3";
    fit(g, s.t, w - 64, 58, 300);
    g.fillText(s.t, 32, 728);
    g.fillStyle = s.l;
    g.font = FONT(400, 30);
    g.fillText(s.n, 32, 776);
    box(g, 32, 826, w - 64, 5, "rgba(255,255,255,.25)");
    box(g, 32, 826, (w - 64) * 0.38, 5, s.l);
    controls(g, w / 2, 936, 88, s.l, "#0a0b0c");
  },
  wheel(g, w, h, s, cover) {
    box(g, 0, 0, w, h, s.d);
    g.drawImage(cover, 0, 0, w, w);
    g.fillStyle = "#f8f8f3";
    g.textAlign = "center";
    fit(g, s.t, w - 80, 46, 300);
    g.fillText(s.t, w / 2, 572);
    g.textAlign = "left";
  },
  pocket(g, w, h, s, cover) {
    box(g, 0, 0, w, h, s.d);
    box(g, 0, 0, w, 62, "rgba(255,255,255,.1)");
    g.fillStyle = "#f8f8f3";
    g.font = FONT(400, 32);
    g.fillText("now playing", 26, 43);
    g.drawImage(cover, 26, 94, 256, 256);
    fit(g, s.t, 300, 46, 400);
    g.fillText(s.t, 310, 200);
    g.fillStyle = s.l;
    g.font = FONT(400, 34);
    g.fillText(s.n, 310, 252);
    box(g, 26, 404, w - 52, 12, "rgba(255,255,255,.22)");
    box(g, 26, 404, (w - 52) * 0.38, 12, s.l);
  },
  tape(g, w, h, s) {
    box(g, 0, 0, w, h, "#f3efe4");
    box(g, 0, h * 0.74, w, h * 0.09, s.m);
    box(g, 0, h * 0.83, w, h * 0.07, s.l);
    box(g, 0, h * 0.9, w, h * 0.1, s.d);
    box(g, 44, 128, w - 88, 3, "rgba(10,11,12,.35)");
    g.fillStyle = "#0a0b0c";
    fit(g, s.t, w * 0.6, 84, 300);
    g.fillText(s.t, 44, 106);
    g.textAlign = "right";
    g.font = FONT(400, 40);
    g.fillText(s.n, w - 44, 104);
    g.textAlign = "left";
  },
};
/* the face of the click wheel */
export function label(g, s) {
  g.clearRect(0, 0, s, s);
  g.fillStyle = "#f8f8f3";
  g.textAlign = "center";
  g.font = FONT(500, 40);
  g.fillText("menu", s / 2, s * 0.19);
  g.textAlign = "left";
  for (const d of [-1, 1]) {
    const x = s / 2 + d * s * 0.345,
      y = s / 2;
    for (const o of [0, 15]) poly(g, "#f8f8f3", [x + d * (o - 14), y - 13], [x + d * (o + 3), y], [x + d * (o - 14), y + 13]);
  }
  const y = s * 0.85;
  poly(g, "#f8f8f3", [s / 2 - 22, y - 13], [s / 2 - 1, y], [s / 2 - 22, y + 13]);
  box(g, s / 2 + 6, y - 13, 6, 26, "#f8f8f3");
  box(g, s / 2 + 17, y - 13, 6, 26, "#f8f8f3");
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
export function foilBumps(g, s) {
  box(g, 0, 0, s, s, "#808080");
  for (let i = 0; i < 260; i++) {
    const v = Math.round(90 + noise(i) * 90),
      x = noise(i + 0.31) * s,
      y = noise(i + 0.62) * s,
      r = 14 + noise(i + 0.93) * 46;
    for (const dx of [-s, 0, s]) for (const dy of [-s, 0, s]) circle(g, x + dx, y + dy, r, `rgba(${v},${v},${v},.13)`);
  }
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
