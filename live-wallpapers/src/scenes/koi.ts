import { shaderPass } from "../gl";
import { H, type Scene, TAU, W, clamp, fract, layer, lerp, rng } from "../lib";

/** Estanque visto desde arriba: piedras, cáusticas y koi en ronda alrededor del reloj. */

interface Koi {
  readonly len: number;
  readonly phase: number;
  readonly rx: number;
  readonly ry: number;
  readonly wob: number;
  readonly beats: number;
  readonly base: string;
  readonly patch: string;
  readonly fin: string;
  /** Manchas en coordenadas del cuerpo: [u a lo largo, v de lado, radio u, radio v]. */
  readonly spots: readonly (readonly [number, number, number, number])[];
}

const WHITE = "#fbf6ee";
const KOI: readonly Koi[] = [
  { len: 330, phase: 0.0, rx: 640, ry: 335, wob: 0.0, beats: 17, base: WHITE, patch: "#f2602a", fin: "255,246,236", spots: [[0.12, 0, 0.1, 0.9], [0.36, 0.1, 0.12, 1], [0.62, -0.2, 0.1, 0.9], [0.82, 0, 0.06, 1]] },
  { len: 300, phase: 0.13, rx: 545, ry: 270, wob: 0.31, beats: 19, base: "#f58a2c", patch: "#ffe9cf", fin: "245,138,44", spots: [[0.08, 0, 0.09, 0.8], [0.4, 0, 0.13, 0.55], [0.68, 0.1, 0.09, 0.6]] },
  { len: 345, phase: 0.25, rx: 655, ry: 350, wob: 0.62, beats: 16, base: WHITE, patch: "#23262f", fin: "240,242,246", spots: [[0.16, 0.15, 0.13, 0.9], [0.45, -0.25, 0.11, 0.8], [0.68, 0.2, 0.12, 0.9]] },
  { len: 285, phase: 0.36, rx: 560, ry: 285, wob: 0.17, beats: 20, base: WHITE, patch: "#dc2f27", fin: "255,240,238", spots: [[0.1, 0, 0.09, 1], [0.34, -0.15, 0.09, 0.9], [0.52, 0.2, 0.08, 0.8], [0.74, 0, 0.08, 0.9]] },
  { len: 350, phase: 0.49, rx: 660, ry: 345, wob: 0.83, beats: 16, base: "#f6b93b", patch: "#fff1cc", fin: "246,185,59", spots: [[0.06, 0, 0.09, 0.9], [0.38, 0.1, 0.09, 0.5], [0.58, -0.1, 0.08, 0.5]] },
  { len: 310, phase: 0.61, rx: 550, ry: 275, wob: 0.45, beats: 18, base: WHITE, patch: "#e23a2b", fin: "255,240,238", spots: [[0.15, 0, 0.14, 0.75], [0.5, 0.15, 0.13, 0.95], [0.78, 0, 0.05, 1]] },
  { len: 325, phase: 0.74, rx: 650, ry: 340, wob: 0.05, beats: 17, base: "#f0701f", patch: "#fff3e3", fin: "240,112,31", spots: [[0.28, 0.2, 0.08, 0.6], [0.5, -0.1, 0.11, 0.6]] },
  { len: 290, phase: 0.88, rx: 555, ry: 262, wob: 0.7, beats: 19, base: WHITE, patch: "#f2602a", fin: "255,246,236", spots: [[0.09, 0, 0.08, 0.7], [0.3, 0.1, 0.1, 1], [0.6, -0.1, 0.14, 0.9]] },
];

type P = readonly [number, number];

const path = (k: Koi, s: number): P => {
  const a = s * TAU;
  const wob = 1 + 0.06 * Math.sin(3 * a + k.wob * TAU) + 0.04 * Math.sin(2 * a + k.wob * 9);
  return [W / 2 + Math.cos(a) * k.rx * wob, H * 0.485 + Math.sin(a) * k.ry * wob];
};

/** Medio ancho del cuerpo según la distancia a la cabeza (0) y la base de la cola (1). */
const girth = (u: number): number => {
  const head = Math.sqrt(clamp(u / 0.16));
  const taper = u < 0.3 ? 1 : 1 - 0.86 * Math.pow((u - 0.3) / 0.7, 1.35);
  return head * taper;
};

const drawKoi = (c: CanvasRenderingContext2D, k: Koi, t: number): void => {
  const N = 40;
  const perim = TAU * Math.sqrt((k.rx * k.rx + k.ry * k.ry) / 2);
  const head = k.phase + t;
  const spine: P[] = [];
  const normal: P[] = [];
  const at = (u: number): P => path(k, head - (u * k.len) / perim);
  for (let i = 0; i <= N; i++) {
    const u = (i / N) * 1.42; // más allá de 1 es la aleta de la cola
    const p = at(u);
    const q = at(u + 0.02);
    const dx = p[0] - q[0];
    const dy = p[1] - q[1];
    const l = Math.hypot(dx, dy) || 1;
    const n: P = [-dy / l, dx / l];
    const sway = k.len * (0.008 + 0.06 * u * u) * Math.sin(TAU * (k.beats * t - u * 0.85 + k.wob));
    spine.push([p[0] + n[0] * sway, p[1] + n[1] * sway]);
    normal.push(n);
  }
  const half = k.len * 0.128;
  /** (u, v) del cuerpo -> pantalla; v = ±1 es el borde a ancho completo. */
  const pt = (u: number, v: number): P => {
    const x = clamp(u / 1.42, 0, 0.9999) * N;
    const i = Math.floor(x);
    const f = x - i;
    const a = spine[i]!;
    const b = spine[i + 1]!;
    const n = normal[i]!;
    return [lerp(a[0], b[0], f) + n[0] * v * half, lerp(a[1], b[1], f) + n[1] * v * half];
  };
  const poly = (pts: readonly P[]): void => {
    c.beginPath();
    pts.forEach((p, i) => (i ? c.lineTo(p[0], p[1]) : c.moveTo(p[0], p[1])));
    c.closePath();
  };
  const range = (n: number): number[] => Array.from({ length: n + 1 }, (_, i) => i / n);

  // Aletas pectorales y ventrales: abanicos translúcidos con radios.
  const fan = (u0: number, side: number, len: number, spread: number, flap: number): void => {
    const root = pt(u0, side * 0.75 * girth(u0));
    const tip = (a: number, r: number): P => {
      const back = pt(u0 + Math.cos(a) * r, side * (0.75 * girth(u0) + Math.sin(a) * r * 7.8));
      return back;
    };
    const a0 = 0.35 + flap;
    const edge = range(14).map((x) => tip(a0 + x * spread, len * (0.72 + 0.28 * Math.sin(Math.PI * (0.18 + x * 0.72)))));
    poly([root, ...edge]);
    const g = c.createRadialGradient(root[0], root[1], 2, root[0], root[1], k.len * len * 1.1);
    g.addColorStop(0, `rgba(${k.fin},0.92)`);
    g.addColorStop(1, `rgba(${k.fin},0.42)`);
    c.fillStyle = g;
    c.fill();
    c.strokeStyle = "rgba(255,255,255,0.28)";
    c.lineWidth = 1.3;
    for (let i = 2; i < edge.length - 1; i += 2) {
      c.beginPath();
      c.moveTo(root[0], root[1]);
      c.lineTo(edge[i]![0], edge[i]![1]);
      c.stroke();
    }
  };
  const flap = 0.16 * Math.sin(TAU * (Math.round(k.beats / 2) * t + k.wob));
  for (const s of [-1, 1]) {
    fan(0.25, s, 0.235, 1.15, flap * s);
    fan(0.6, s, 0.13, 0.95, -flap * s * 0.6);
  }

  // Cola: dos lóbulos largos que siguen la ondulación.
  for (const s of [-1, 1]) {
    const outer = range(16).map((x) => pt(0.95 + x * 0.45, s * (0.12 + 1.28 * Math.pow(x, 0.95))));
    const inner = range(16).map((x) => pt(1.4 - x * 0.24, s * 1.4 * Math.pow(1 - x, 1.25)));
    poly([...outer, ...inner]);
    const a = pt(0.95, 0);
    const g = c.createRadialGradient(a[0], a[1], 4, a[0], a[1], k.len * 0.46);
    g.addColorStop(0, `rgba(${k.fin},0.95)`);
    g.addColorStop(1, `rgba(${k.fin},0.4)`);
    c.fillStyle = g;
    c.fill();
    c.strokeStyle = "rgba(255,255,255,0.25)";
    c.lineWidth = 1.2;
    for (const m of [0.35, 0.6, 0.82]) {
      c.beginPath();
      range(12).forEach((x, i) => {
        const p = pt(0.98 + x * (0.2 + 0.2 * m), s * (0.05 + 1.25 * m * Math.pow(x, 1.05)));
        if (i) c.lineTo(p[0], p[1]);
        else c.moveTo(p[0], p[1]);
      });
      c.stroke();
    }
  }

  // Cuerpo, manchas y volumen, todo recortado a la silueta.
  const left = range(46).map((x) => pt(x, girth(x)));
  const right = range(46).map((x) => pt(1 - x, -girth(1 - x)));
  poly([...left, ...right]);
  c.save();
  c.fillStyle = k.base;
  c.fill();
  c.clip();
  c.fillStyle = k.patch;
  k.spots.forEach(([u, v, ru, rv], j) => {
    poly(
      range(28).map((x) => {
        const a = x * TAU;
        const rough = 1 + 0.16 * Math.sin(3 * a + j * 2.1 + k.wob * 7) + 0.09 * Math.sin(5 * a + j);
        return pt(clamp(u + Math.cos(a) * ru * rough, 0, 1.1), v + Math.sin(a) * rv * rough);
      }),
    );
    c.fill();
  });
  c.lineJoin = "round";
  c.filter = "blur(7px)";
  c.strokeStyle = "rgba(24,38,58,0.5)";
  c.lineWidth = 15;
  poly([...left, ...right]);
  c.stroke();
  c.strokeStyle = "rgba(255,255,255,0.6)";
  c.lineWidth = 9;
  c.beginPath();
  range(20).forEach((x, i) => {
    const p = pt(0.08 + x * 0.72, 0.1);
    if (i) c.lineTo(p[0], p[1]);
    else c.moveTo(p[0], p[1]);
  });
  c.stroke();
  c.filter = "none";
  // Escamas: arcos muy tenues, solo se notan de cerca.
  c.strokeStyle = "rgba(60,40,30,0.13)";
  c.lineWidth = 1.2;
  for (let u = 0.24; u < 0.94; u += 0.032) {
    for (let v = -0.9; v <= 0.9; v += 0.3) {
      const o = Math.round(u / 0.032) % 2 ? 0.15 : 0;
      const a = pt(u, (v + o - 0.15) * girth(u));
      const m = pt(u + 0.026, (v + o) * girth(u));
      const b = pt(u, (v + o + 0.15) * girth(u));
      c.beginPath();
      c.moveTo(a[0], a[1]);
      c.quadraticCurveTo(m[0], m[1], b[0], b[1]);
      c.stroke();
    }
  }
  c.restore();

  // Aleta dorsal y ojos.
  poly([...range(14).map((x) => pt(0.32 + x * 0.36, 0.05)), ...range(14).map((x) => pt(0.7 - x * 0.38, 0.05 + 0.34 * Math.sin(Math.PI * Math.pow(1 - x, 0.7))))]);
  c.fillStyle = `rgba(${k.fin},0.4)`;
  c.fill();
  for (const s of [-1, 1]) {
    const e = pt(0.075, s * 0.52);
    c.fillStyle = "#14161c";
    c.beginPath();
    c.arc(e[0], e[1], k.len * 0.0135, 0, TAU);
    c.fill();
    c.fillStyle = "rgba(255,255,255,0.85)";
    c.beginPath();
    c.arc(e[0] - 1.2, e[1] - 1.4, k.len * 0.0045, 0, TAU);
    c.fill();
  }
};

const pad = (c: CanvasRenderingContext2D, x: number, y: number, r: number, rot: number): void => {
  c.save();
  c.translate(x, y);
  c.rotate(rot);
  c.beginPath();
  c.moveTo(0, 0);
  c.arc(0, 0, r, 0.24, TAU - 0.24);
  c.closePath();
  c.shadowColor = "rgba(0,25,30,0.55)";
  c.shadowBlur = 34;
  c.shadowOffsetX = 16;
  c.shadowOffsetY = 24;
  const g = c.createRadialGradient(-r * 0.15, -r * 0.1, r * 0.05, 0, 0, r);
  g.addColorStop(0, "#a5d267");
  g.addColorStop(0.55, "#57a84c");
  g.addColorStop(1, "#2f7f42");
  c.fillStyle = g;
  c.fill();
  c.shadowColor = "transparent";
  c.clip();
  c.strokeStyle = "rgba(214,240,160,0.5)";
  c.lineWidth = 2.2;
  for (let i = 0; i < 17; i++) {
    const a = 0.24 + ((TAU - 0.48) * (i + 0.5)) / 17;
    c.beginPath();
    c.moveTo(0, 0);
    c.quadraticCurveTo(Math.cos(a + 0.08) * r * 0.5, Math.sin(a + 0.08) * r * 0.5, Math.cos(a) * r, Math.sin(a) * r);
    c.stroke();
  }
  c.strokeStyle = "rgba(205,240,150,0.75)";
  c.lineWidth = 6;
  c.beginPath();
  c.arc(0, 0, r - 1, 0.24, TAU - 0.24);
  c.stroke();
  c.restore();
};

const lotus = (c: CanvasRenderingContext2D, x: number, y: number, r: number, rot: number): void => {
  const rings: readonly (readonly [number, number, string, string])[] = [
    [10, 1, "#e0709f", "#fbd3e2"],
    [9, 0.78, "#ea86ae", "#fde2ec"],
    [7, 0.54, "#f3a3c2", "#fff0f5"],
  ];
  c.save();
  c.translate(x, y);
  c.rotate(rot);
  rings.forEach(([n, s, dark, light], ri) => {
    for (let i = 0; i < n; i++) {
      c.save();
      c.rotate((i / n) * TAU + ri * 0.33);
      const l = r * s;
      c.beginPath();
      c.moveTo(0, 0);
      c.bezierCurveTo(l * 0.32, -l * 0.3, l * 0.78, -l * 0.2, l, 0);
      c.bezierCurveTo(l * 0.78, l * 0.2, l * 0.32, l * 0.3, 0, 0);
      c.shadowColor = "rgba(70,10,45,0.42)";
      c.shadowBlur = 12;
      c.shadowOffsetY = 5;
      const g = c.createLinearGradient(0, 0, l, 0);
      g.addColorStop(0, light);
      g.addColorStop(1, dark);
      c.fillStyle = g;
      c.fill();
      c.restore();
    }
  });
  const r2 = rng(5);
  for (let i = 0; i < 34; i++) {
    const a = r2() * TAU;
    const d = Math.sqrt(r2()) * r * 0.19;
    c.fillStyle = i % 3 ? "#f8c63d" : "#e79c1f";
    c.beginPath();
    c.arc(Math.cos(a) * d, Math.sin(a) * d, r * 0.032, 0, TAU);
    c.fill();
  }
  c.restore();
};

const FRAG = `
uniform sampler2D uFish; uniform sampler2D uTop;
vec2 heightGrad(vec2 p){           // pendiente del agua: desvía la luz y la imagen del fondo
  const float e = .06;
  float a = loopNoise(p, .9, 0.), b = loopNoise(p*2.3+7., 1.3, .3)*.45;
  float ax = loopNoise(p+vec2(e,0.), .9, 0.), bx = loopNoise((p+vec2(e,0.))*2.3+7., 1.3, .3)*.45;
  float ay = loopNoise(p+vec2(0.,e), .9, 0.), by = loopNoise((p+vec2(0.,e))*2.3+7., 1.3, .3)*.45;
  return vec2(ax+bx-a-b, ay+by-a-b)/e;
}
vec3 stones(vec2 p){
  vec2 i = floor(p), f = fract(p); float d1 = 9., d2 = 9.; vec2 id = vec2(0.);
  for(int y=-1;y<=1;y++) for(int x=-1;x<=1;x++){
    vec2 g = vec2(x,y), o = .5 + .38*(h2(i+g)*2.-1.);
    float d = length(g+o-f);
    if(d<d1){ d2=d1; d1=d; id=i+g; } else if(d<d2) d2=d;
  }
  return vec3(d2-d1, h2(id+31.));
}
float caustic(vec2 p){
  vec2 w = vec2(loopNoise(p*.8, .8, .1), loopNoise(p*.8+19., .8, .55))*1.7;
  float a = 1.-abs(loopNoise(p*1.15+w, .9, .2)*2.-1.);
  float b = 1.-abs(loopNoise(p*1.9-w*.8+5., 1.1, .7)*2.-1.);
  return pow(a, 9.)*.85 + pow(b, 11.)*.5;
}
void main(){
  vec2 px = vec2(gl_FragCoord.x, R.y-gl_FragCoord.y), uv = px/R, p = px/270.;
  vec2 g = heightGrad(p*.9);
  vec2 q = px + g*13.;
  vec3 s = stones(q/68. + vnoise(q/90.)*.5);
  float gap = smoothstep(.02, .2, s.x);
  vec3 floorC = mix(vec3(.045,.235,.255), vec3(.115,.42,.415), .25+.6*s.y);
  floorC = mix(floorC, vec3(.10,.36,.30), s.z*.45);
  floorC *= mix(.62, 1., gap) * (.86 + .28*vnoise(q/9.));
  floorC = mix(floorC, vec3(.06,.33,.345), .34 + .3*vnoise(px/420.));   // profundidad: el agua tiñe el fondo
  // Sombra de los peces sobre las piedras: el alfa desplazado y desenfocado con mipmaps.
  vec2 so = (q + vec2(-26., -46.))/R;
  float sh = 0.;
  for(int k=0;k<8;k++){ float a = float(k)*TAU/8.; sh += textureLod(uFish, so + vec2(cos(a),sin(a))*11./R, 3.).a; }
  floorC *= 1. - .52*sh/8.;
  float ca = caustic(p*.72 + g*.1);
  vec3 col = floorC + vec3(.36,.62,.52)*ca*.62;
  vec4 f = texture(uFish, (px + g*5.)/R);
  col = mix(col, f.rgb/max(f.a,.001)*(.86+.42*ca)*vec3(.95,1.,.99), f.a*.97);
  col += vec3(.75,.95,.9)*pow(clamp(dot(normalize(vec3(-g*.75,1.)), normalize(vec3(-.42,-.6,.68))),0.,1.), 26.)*.16;
  vec4 tp = texture(uTop, uv);
  col = col*(1.-tp.a) + tp.rgb;
  float v = length((uv-.5)*vec2(1.,.85));
  col *= 1.06 - .75*v*v;
  fragColor = vec4(col,1.);
}`;

export const koi = (): Scene => {
  const pass = shaderPass(FRAG);
  const fish = layer();
  const top = layer();
  const r = rng(12);
  const petals = Array.from({ length: 13 }, () => ({ x: r() * W, y: r() * H, a: r() * TAU, d: 24 + r() * 36, s: 0.8 + r() * 0.5, f: r() }));
  return {
    seconds: 20,
    canvas: pass.canvas,
    draw(t) {
      fish.ctx.clearRect(0, 0, W, H);
      for (const k of KOI) drawKoi(fish.ctx, k, t);
      const c = top.ctx;
      c.clearRect(0, 0, W, H);
      const bob = (f: number, amp: number): number => amp * Math.sin(TAU * (t + f));
      pad(c, 1592 + bob(0.1, 5), 66 + bob(0.4, 4), 104, 0.95 + bob(0.2, 0.025));
      pad(c, 1802 + bob(0.5, 6), 168 + bob(0.75, 5), 172, 2.35 + bob(0.6, 0.02));
      lotus(c, 1800 + bob(0.5, 6), 160 + bob(0.75, 5), 108, 0.2 + bob(0.6, 0.02));
      pad(c, 88 + bob(0.3, 6), 956 + bob(0.1, 5), 178, -0.7 + bob(0.8, 0.02));
      pad(c, 1786 + bob(0.9, 5), 968 + bob(0.2, 5), 136, -2.0 + bob(0.45, 0.025));
      for (const p of petals) {
        const a = TAU * fract(t + p.f);
        c.save();
        c.translate(p.x + Math.cos(a) * p.d, p.y + Math.sin(a) * p.d * 0.7);
        c.rotate(p.a + 0.5 * Math.sin(a));
        c.scale(p.s, p.s);
        c.shadowColor = "rgba(0,30,35,0.5)";
        c.shadowBlur = 8;
        c.shadowOffsetX = 5;
        c.shadowOffsetY = 8;
        c.fillStyle = "#f9c4da";
        c.beginPath();
        c.ellipse(0, 0, 17, 10, 0, 0, TAU);
        c.fill();
        c.restore();
      }
      pass.texture("uFish", fish.canvas, { mip: true });
      pass.texture("uTop", top.canvas);
      pass.render({ t });
    },
  };
};
