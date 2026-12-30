import { shaderPass } from "../gl";
import { type RGB, type Scene, type SceneFactory, TAU, clamp, fract, layer, lerp, rng } from "../lib";

/** Suéter nórdico: cada punto de la malla es un "píxel" y el dibujo se vuelve a tejer en cada fotograma. */

const COLS = 96;
const ROWS = 68;

const PALETTE = {
  sol: { bg: [176, 72, 52], dark: [122, 30, 26], accent: [244, 186, 62], light: [250, 236, 214], dot: [208, 104, 74] },
  lluvia: { bg: [44, 98, 86], dark: [20, 58, 54], accent: [236, 168, 138], light: [240, 232, 216], dot: [74, 134, 116] },
  nieve: { bg: [30, 74, 128], dark: [16, 40, 82], accent: [132, 190, 232], light: [242, 246, 250], dot: [62, 112, 168] },
} as const satisfies Record<string, Record<string, RGB>>;

export type KnitName = keyof typeof PALETTE;

const FRAG = `
uniform sampler2D uPattern;
const vec2 G = vec2(${COLS}., ${ROWS}.);
vec3 yarn(ivec2 id){ return texelFetch(uPattern, clamp(id, ivec2(0), ivec2(G)-1), 0).rgb; }

void main(){
  vec2 px = vec2(gl_FragCoord.x, R.y-gl_FragCoord.y);
  // La tela respira: ondas largas que desplazan los puntos y cambian cómo les da la luz.
  vec2 w = px/R; w.x *= 1.78;
  float a = TAU*t;
  float hA = sin(w.x*3.1 + w.y*1.7 - a), hB = sin(w.x*1.3 - w.y*3.9 + a + 1.4), hC = sin(w.x*5.3 + w.y*2.3 - 2.*a + .6);
  vec2 slope = vec2(3.1*cos(w.x*3.1+w.y*1.7-a) + .5*1.3*cos(w.x*1.3-w.y*3.9+a+1.4) + .16*5.3*cos(w.x*5.3+w.y*2.3-2.*a+.6),
                    1.7*cos(w.x*3.1+w.y*1.7-a) - .5*3.9*cos(w.x*1.3-w.y*3.9+a+1.4) + .16*2.3*cos(w.x*5.3+w.y*2.3-2.*a+.6));
  vec2 q = px + vec2(hB*5. + hC*2., hA*6. + hC*2.);
  q += (vec2(vnoise(px/70.), vnoise(px/70.+30.))-.5)*7.;       // tensión desigual de tejido a mano
  vec2 cell = R/G, g = q/cell;
  float best = -1.; vec3 col = vec3(0.); vec3 nrm = vec3(0.,0.,1.); float fib = 0.; float along = 0.;
  ivec2 base = ivec2(floor(g));
  for(int dy=-1; dy<=1; dy++) for(int sd=0; sd<2; sd++){
    ivec2 id = base + ivec2(0,dy);
    vec2 f = g - vec2(id) - vec2(.5);                          // -.5..5 dentro del punto
    float s = sd==0 ? -1. : 1.;
    // Media "V": hebra inclinada, de afuera-arriba a centro-abajo.
    vec2 c = vec2(f.x - s*.25, f.y)*vec2(1., cell.y/cell.x);
    float an = s*.42; mat2 m = mat2(cos(an), -sin(an), sin(an), cos(an));
    vec2 l = m*c;
    vec2 e = l/vec2(.262, .66);
    float d = dot(e,e);
    if(d>=1.) continue;
    float z = sqrt(1.-d) + float(dy)*-.12 + l.y*-.30;          // cada fila monta sobre la anterior
    if(z>best){
      best = z; col = yarn(id); along = e.y;
      vec3 n = vec3(e.x*.95, e.y*.55, sqrt(1.-d)+.25);
      n.xy = n.xy*m; nrm = normalize(n);
      float tw = sin((l.y*15. + e.x*2.1*s + h1(float(id.x), float(id.y))*6.)*2.2);     // torsión de la lana
      float hair = vnoise(vec2(l.x*46., l.y*9.) + vec2(id)*3.7);
      fib = tw*.5 + (hair-.5)*1.1;
      col *= .93 + .14*h1(float(id.x)+.5, float(id.y)+float(sd)*40.);
    }
  }
  vec3 L = normalize(vec3(-.45,-.62,.72));
  if(best<-.5){ col = yarn(base)*.16; }
  else {
    vec3 n = normalize(nrm + vec3(-slope*.055, 0.) + vec3(fib*.10, fib*.05, 0.));
    float dif = clamp(dot(n,L),0.,1.);
    float ao = smoothstep(-.35, .75, best);
    col *= (.30 + .92*dif)*mix(.38, 1.08, ao)*(1.+fib*.13);
    col += vec3(1.,.95,.88)*pow(1.-clamp(nrm.z,0.,1.), 3.)*.035;   // pelusilla en el contorno
  }
  col *= 1. + .14*(hA*.6+hB*.4);
  vec2 u = px/R-.5; col *= 1.05 - .62*dot(u,u)*1.4;
  fragColor = vec4(pow(clamp(col,0.,1.), vec3(.94)), 1.);
}`;

export const lana = (name: KnitName): SceneFactory => (): Scene => {
  const pal = PALETTE[name];
  const pass = shaderPass(FRAG);
  const grid = layer(COLS, ROWS);
  const img = grid.ctx.createImageData(COLS, ROWS);
  const set = (x: number, y: number, c: RGB, k = 1): void => {
    if (x < 0 || y < 0 || x >= COLS || y >= ROWS || k <= 0) return;
    const i = (Math.floor(y) * COLS + Math.floor(x)) * 4;
    for (let j = 0; j < 3; j++) img.data[i + j] = lerp(img.data[i + j]!, c[j]!, clamp(k));
  };

  const border = (y0: number, dir: 1 | -1): void => {
    const row = (n: number, f: (x: number) => RGB): void => {
      for (let x = 0; x < COLS; x++) set(x, y0 + dir * n, f(x));
    };
    const zig = (x: number, p: number): number => Math.abs((x % p) - p / 2);
    row(0, () => pal.light);
    row(1, (x) => (x % 2 ? pal.light : pal.dark));
    for (let n = 2; n <= 8; n++) row(n, (x) => (Math.abs(zig(x, 12) - (n - 2)) < 1 ? pal.accent : zig(x + 6, 12) + (n - 2) < 2 ? pal.light : pal.dark));
    row(9, (x) => (x % 4 < 2 ? pal.accent : pal.dark));
    row(10, () => pal.dark);
    row(11, (x) => (x % 2 ? pal.dark : pal.bg));
  };

  const background = (): void => {
    for (let y = 0; y < ROWS; y++)
      for (let x = 0; x < COLS; x++) {
        // "Lusekofte": puntitos salteados, el motivo clásico de relleno.
        const dot = y % 6 === 2 ? x % 8 === 2 : y % 6 === 5 ? x % 8 === 6 : false;
        set(x, y, dot ? pal.dot : pal.bg);
      }
    border(0, 1);
    border(ROWS - 1, -1);
  };

  const CX = 74;
  const CY = 32;
  // El motivo necesita un claro sin puntitos alrededor.
  const clearing = (rad: number): void => {
    for (let y = -rad; y <= rad; y++) for (let x = -rad - 3; x <= rad + 3; x++) if (Math.hypot(x * 0.85, y) < rad) set(CX + x, CY + y, pal.bg);
  };
  // Transición por punto: cambia de color con un fundido corto, como si se volviera a tejer.
  const step = (t: number, k: number): { i: number; mix: number } => {
    const p = t * k;
    return { i: Math.floor(p), mix: clamp((fract(p) - 0.55) / 0.45) };
  };

  const paintSun = (t: number): void => {
    clearing(17);
    const spin = (phase: number, k: number): void => {
      for (let y = -17; y <= 17; y++)
        for (let x = -20; x <= 20; x++) {
          const yy = y * 1.02;
          const d = Math.hypot(x * 0.8 * 1.25, yy);
          const a = Math.atan2(yy, x) + phase;
          const ray = Math.cos(a * 10);
          if (d > 10.6 && d < 16.2 && ray > 0.12 + (d - 10.6) * 0.13) set(CX + x, CY + y, d > 13.6 ? pal.accent : pal.light, k);
        }
    };
    const { i, mix } = step(t, 12);
    // Un rayo cada 36°, seis posiciones: dos ciclos por bucle.
    spin(((i % 6) / 6) * (TAU / 10), 1 - mix);
    spin((((i + 1) % 6) / 6) * (TAU / 10), mix);
    for (let y = -10; y <= 10; y++)
      for (let x = -10; x <= 10; x++) {
        const d = Math.hypot(x, y);
        if (d < 8.9) set(CX + x, CY + y, d > 7.7 ? pal.light : pal.accent);
      }
  };

  const falling = (t: number, seed: number, n: number, len: number, color: RGB, x0: number, x1: number, y0: number, y1: number, alpha: number): void => {
    const r = rng(seed);
    const span = y1 - y0 + len;
    for (let i = 0; i < n; i++) {
      const x = Math.floor(lerp(x0, x1, (i + r() * 0.8) / n));
      const head = fract(r() + t * (2 + (i % 2))) * span;
      for (let j = 0; j <= len; j++) {
        // La cabeza va entre dos filas: se reparte la intensidad para que baje suave.
        const y = Math.floor(head) - j;
        const k = j === 0 ? fract(head) : j === len ? 1 - fract(head) : 1;
        if (y >= 0 && y0 + y <= y1) set(x, y0 + y, color, k * alpha);
      }
    }
  };

  const paintCloud = (t: number): void => {
    clearing(17);
    falling(t, 5, 7, 3, pal.accent, CX - 11, CX + 12, CY + 4, CY + 19, 1);
    const puff: readonly (readonly [number, number, number])[] = [[-8, 1, 5.2], [-2, -4, 7.2], [6, -2, 6], [11, 2, 4]];
    for (let y = -13; y <= 6; y++)
      for (let x = -15; x <= 16; x++) {
        const inside = puff.some(([px, py, q]) => Math.hypot(x - px, y - py) < q) && y <= 5;
        if (!inside) continue;
        const low = !puff.some(([px, py, q]) => Math.hypot(x - px, y + 2 - py) < q) || y >= 4;
        set(CX + x, CY + y, low ? pal.accent : pal.light);
      }
  };

  const paintFlake = (t: number): void => {
    clearing(18);
    const pulse = 0.5 + 0.5 * Math.sin(TAU * 2 * t);
    const plot = (x: number, y: number, c: RGB): void => {
      for (const [a, b] of [[x, y], [-x, y], [x, -y], [-x, -y], [y, x], [-y, x], [y, -x], [-y, -x]] as const) set(CX + a, CY + b, c);
    };
    for (let i = 0; i <= 15; i++) plot(i, 0, pal.light);
    for (let i = 0; i <= 10; i++) plot(i, i, pal.light);
    for (const [at, l] of [[6, 3], [10, 4], [13, 2]] as const) for (let j = 1; j <= l; j++) plot(at + j * 0.99, j, pal.light);
    for (let j = 1; j <= 3; j++) { plot(7 + j, 7, pal.accent); plot(4 + j, 4, pal.accent); }
    const glow: RGB = [lerp(pal.accent[0], 255, pulse), lerp(pal.accent[1], 255, pulse), lerp(pal.accent[2], 255, pulse)];
    for (const [x, y] of [[0, 0], [1, 1], [2, 1], [15, 0], [10, 10], [3, 0]] as const) plot(x, y, glow);
  };

  return {
    seconds: 12,
    canvas: pass.canvas,
    draw(t) {
      background();
      if (name === "sol") paintSun(t);
      if (name === "lluvia") {
        falling(t, 21, 12, 2, pal.dot, 2, 58, 12, ROWS - 13, 0.9);
        paintCloud(t);
      }
      if (name === "nieve") {
        falling(t, 33, 17, 1, pal.light, 1, 95, 12, ROWS - 13, 0.85);
        paintFlake(t);
      }
      for (let i = 3; i < img.data.length; i += 4) img.data[i] = 255;
      grid.ctx.putImageData(img, 0, 0);
      pass.texture("uPattern", grid.canvas, { nearest: true });
      pass.render({ t });
    },
  };
};
