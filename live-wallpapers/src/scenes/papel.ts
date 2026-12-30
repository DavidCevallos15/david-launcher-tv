import { H, type Layer, type Scene, type SceneFactory, TAU, W, fract, layer, lerp, noise1, paperGrain, rng } from "../lib";

/** Diorama de cartulina recortada. La misma maqueta cambia de papel y de "confeti" según la estación. */

interface Season {
  readonly sky: readonly [string, string];
  readonly sun: string;
  readonly halo: string;
  readonly hills: readonly string[];
  readonly leaf: readonly [string, string, string];
  readonly trunk: string;
  readonly pine: readonly [string, string];
  readonly cloud: string;
  readonly bare: boolean;
  readonly bits: readonly string[];
  readonly bit: "petal" | "leaf" | "snow" | "butterfly";
  readonly count: number;
}

// Tonos algo más profundos que en papel real: el reloj del launcher es blanco y va encima.
const SEASONS = {
  primavera: {
    sky: ["#b9688a", "#e39aa8"], sun: "#ffe2a6", halo: "#ffd9b8",
    hills: ["#c97492", "#a8567c", "#7fa268", "#5c8f57", "#3f7a4b", "#2a5f3f"],
    leaf: ["#f59ab8", "#ee7ea4", "#fbb9cd"], trunk: "#5d2f3a", pine: ["#2f6b4d", "#24573f"],
    cloud: "#fff3f1", bare: false, bits: ["#ffc4d6", "#f98fb2", "#ffe0e9"], bit: "petal", count: 46,
  },
  verano: {
    sky: ["#1f7f93", "#5db8ae"], sun: "#ffd154", halo: "#ffe28a",
    hills: ["#3d9c96", "#2f8a7d", "#3f9160", "#2f7f4f", "#226a43", "#175437"],
    leaf: ["#7cc35d", "#5fae4c", "#9ad672"], trunk: "#4d3526", pine: ["#1f6a4c", "#17553d"],
    cloud: "#f6fffb", bare: false, bits: ["#ffd75e", "#fff4e0", "#ff9d6b"], bit: "butterfly", count: 7,
  },
  otono: {
    sky: ["#b5522f", "#e8955a"], sun: "#ffcf78", halo: "#ffb163",
    hills: ["#c9683a", "#b04f2f", "#a03f2a", "#8a3127", "#712524", "#561b20"],
    leaf: ["#f0a63a", "#dd8128", "#f7c25b"], trunk: "#43201f", pine: ["#5c5a3f", "#474732"],
    cloud: "#fff0dc", bare: false, bits: ["#f3b13f", "#d9482b", "#f07f2e"], bit: "leaf", count: 40,
  },
  invierno: {
    sky: ["#27365f", "#5f7bab"], sun: "#f4f0df", halo: "#a9bfe0",
    hills: ["#536f9f", "#6d8ab6", "#87a3c9", "#9fb8d8", "#b7cbe4", "#cbdaed"],
    leaf: ["#dfe9f6", "#c9d8ec", "#f3f8fd"], trunk: "#33334f", pine: ["#3f6473", "#33525f"],
    cloud: "#dfe8f5", bare: true, bits: ["#ffffff", "#eaf2fc", "#ffffff"], bit: "snow", count: 90,
  },
} as const satisfies Record<string, Season>;

export type SeasonName = keyof typeof SEASONS;

interface Sprite {
  readonly img: HTMLCanvasElement;
  readonly ax: number;
  readonly ay: number;
}

const SHADOW = "rgba(20,8,24,0.42)";
const shadow = (c: CanvasRenderingContext2D, blur: number, y: number, x = 0): void => {
  c.shadowColor = SHADOW;
  c.shadowBlur = blur;
  c.shadowOffsetX = x;
  c.shadowOffsetY = y;
};
const flat = (c: CanvasRenderingContext2D): void => {
  c.shadowColor = "transparent";
  c.shadowBlur = c.shadowOffsetX = c.shadowOffsetY = 0;
};

const texturize = ({ canvas, ctx }: Layer, grain: HTMLCanvasElement): HTMLCanvasElement => {
  // soft-light respeta el color y "source-atop" implícito: solo donde ya hay papel.
  const tmp = layer(canvas.width, canvas.height);
  tmp.ctx.drawImage(grain, 0, 0);
  tmp.ctx.globalCompositeOperation = "destination-in";
  tmp.ctx.drawImage(canvas, 0, 0);
  ctx.globalCompositeOperation = "soft-light";
  ctx.drawImage(tmp.canvas, 0, 0);
  ctx.globalCompositeOperation = "source-over";
  return canvas;
};

const roundTree = (s: Season, size: number, seed: number, grain: HTMLCanvasElement): Sprite => {
  const l = layer(Math.ceil(size * 2.4), Math.ceil(size * 2.6));
  const c = l.ctx;
  const r = rng(seed);
  const ax = l.canvas.width / 2;
  const ay = l.canvas.height - 14;
  shadow(c, 9, 4, 3);
  c.strokeStyle = s.trunk;
  c.lineCap = "round";
  const limb = (x: number, y: number, a: number, len: number, w: number, depth: number): void => {
    const x2 = x + Math.cos(a) * len;
    const y2 = y + Math.sin(a) * len;
    c.lineWidth = w;
    c.beginPath();
    c.moveTo(x, y);
    c.quadraticCurveTo(lerp(x, x2, 0.5) + (r() - 0.5) * len * 0.2, lerp(y, y2, 0.5), x2, y2);
    c.stroke();
    if (!depth) return;
    const n = s.bare ? 3 : 2;
    for (let i = 0; i < n; i++) limb(x2, y2, a + (i - (n - 1) / 2) * 0.62 + (r() - 0.5) * 0.3, len * (0.6 + r() * 0.12), w * 0.6, depth - 1);
  };
  limb(ax, ay, -Math.PI / 2 + (r() - 0.5) * 0.08, size * (s.bare ? 0.74 : 0.86), size * 0.085, s.bare ? 3 : 1);
  if (s.bare) {
    c.fillStyle = s.leaf[2];
    c.beginPath();
    c.ellipse(ax, ay, size * 0.26, size * 0.045, 0, 0, TAU);
    c.fill();
  } else {
    const disc = (dx: number, dy: number, rad: number, color: string): void => {
      shadow(c, 15, 7, 4);
      c.fillStyle = color;
      c.beginPath();
      // Círculo cortado con tijera: casi perfecto, no del todo.
      const wob = noise1(Math.floor(r() * 1e6));
      for (let i = 0; i <= 44; i++) {
        const a = (i / 44) * TAU;
        const q = rad * (1 + 0.022 * wob(((i % 44) / 44) * 9));
        c.lineTo(ax + dx + Math.cos(a) * q, ay + dy + Math.sin(a) * q);
      }
      c.closePath();
      c.fill();
      flat(c);
      c.strokeStyle = "rgba(255,255,255,0.28)";
      c.lineWidth = 1.6;
      c.stroke();
    };
    const side = r() > 0.5 ? 1 : -1;
    disc(-0.33 * size * side, -1.16 * size, 0.4 * size, s.leaf[1]);
    disc(0.36 * size * side, -1.12 * size, 0.37 * size, s.leaf[1]);
    disc(0.02 * size, -1.52 * size, 0.54 * size, s.leaf[0]);
    disc(-0.14 * size * side, -1.7 * size, 0.25 * size, s.leaf[2]);
  }
  return { img: texturize(l, grain), ax, ay };
};

const pineTree = (s: Season, size: number, seed: number, grain: HTMLCanvasElement): Sprite => {
  const l = layer(Math.ceil(size * 1.6), Math.ceil(size * 2.5));
  const c = l.ctx;
  const r = rng(seed);
  const ax = l.canvas.width / 2;
  const ay = l.canvas.height - 14;
  c.fillStyle = s.trunk;
  c.fillRect(ax - size * 0.05, ay - size * 0.4, size * 0.1, size * 0.4);
  for (let i = 0; i < 4; i++) {
    const w = size * (0.56 - i * 0.105);
    const y = ay - size * (0.3 + i * 0.42);
    const h = size * 0.7;
    shadow(c, 11, 7, 3);
    c.fillStyle = i % 2 ? s.pine[0] : s.pine[1];
    c.beginPath();
    c.moveTo(ax + (r() - 0.5) * 4, y - h);
    c.lineTo(ax + w, y);
    c.quadraticCurveTo(ax, y - size * 0.09, ax - w, y + (r() - 0.5) * 5);
    c.closePath();
    c.fill();
    flat(c);
    if (s.bare) {
      // Nieve recortada sobre cada rama.
      c.fillStyle = "#eef4fb";
      c.beginPath();
      c.moveTo(ax, y - h);
      c.lineTo(ax + w * 0.52, y - h * 0.48);
      c.quadraticCurveTo(ax + w * 0.2, y - h * 0.58, ax + w * 0.08, y - h * 0.4);
      c.quadraticCurveTo(ax - w * 0.12, y - h * 0.62, ax - w * 0.5, y - h * 0.5);
      c.closePath();
      c.fill();
    } else {
      c.strokeStyle = "rgba(255,255,255,0.2)";
      c.lineWidth = 1.5;
      c.stroke();
    }
  }
  return { img: texturize(l, grain), ax, ay };
};

const cloudSprite = (color: string, size: number, seed: number, grain: HTMLCanvasElement): Sprite => {
  const l = layer(Math.ceil(size * 2.5), Math.ceil(size * 1.5));
  const c = l.ctx;
  const r = rng(seed);
  const ax = l.canvas.width / 2;
  const ay = size * 1.05;
  shadow(c, 24, 14, 4);
  c.fillStyle = color;
  c.beginPath();
  for (const [dx, dy, q] of [[-0.62, 0, 0.26], [-0.28, -0.2, 0.36], [0.16, -0.3, 0.44], [0.58, -0.07, 0.32], [0.86, 0.04, 0.2]] as const) {
    const rad = size * q * (0.93 + r() * 0.14);
    c.moveTo(ax + dx * size + rad, ay + dy * size);
    c.arc(ax + dx * size, ay + dy * size, rad, 0, TAU);
  }
  c.rect(ax - size * 0.64, ay - size * 0.06, size * 1.5, size * 0.3);
  c.fill();
  flat(c);
  c.clearRect(0, ay + size * 0.2, l.canvas.width, size);
  // Base recta con su propia sombra.
  const o = layer(l.canvas.width, l.canvas.height);
  shadow(o.ctx, 18, 12, 3);
  o.ctx.drawImage(texturize(l, grain), 0, 0);
  return { img: o.canvas, ax, ay };
};

export const papel = (name: SeasonName): SceneFactory => (): Scene => {
  const s: Season = SEASONS[name];
  const out = layer();
  const grain = paperGrain(3);
  const r = rng(77);

  const sky = layer();
  const g = sky.ctx.createLinearGradient(0, 0, 0, 760);
  g.addColorStop(0, s.sky[0]);
  g.addColorStop(1, s.sky[1]);
  sky.ctx.fillStyle = g;
  sky.ctx.fillRect(0, 0, W, H);
  texturize(sky, grain);

  // Cerros: seis cartulinas con el filo claro, cada una más ancha que la pantalla para poder moverse.
  const PADX = 40;
  const hills = s.hills.map((color, i) => {
    const l = layer(W + PADX * 2, H);
    const c = l.ctx;
    const n = noise1(100 + i * 7);
    const fine = noise1(300 + i);
    const base = [505, 600, 690, 775, 868, 965][i]!;
    const amp = [135, 85, 62, 48, 36, 24][i]!;
    const freq = [300, 380, 420, 470, 560, 640][i]!;
    const top = (x: number): number => base - amp * n(x / freq + i * 3.7) - amp * 0.28 * n(x / (freq * 0.36) + 40) - 2.2 * fine(x / 9);
    const trace = (): void => {
      c.beginPath();
      for (let x = -10; x <= l.canvas.width + 10; x += 5) c.lineTo(x, top(x));
    };
    trace();
    c.lineTo(l.canvas.width + 10, H + 10);
    c.lineTo(-10, H + 10);
    c.closePath();
    c.fillStyle = color;
    c.fill();
    // Se oscurece un poco hacia la base, como si la siguiente lámina le hiciera sombra.
    const dim = c.createLinearGradient(0, base - amp, 0, base + 230);
    dim.addColorStop(0, "rgba(20,8,30,0)");
    dim.addColorStop(1, "rgba(20,8,30,0.3)");
    c.fillStyle = dim;
    c.fill();
    trace();
    c.strokeStyle = "rgba(255,255,255,0.4)";
    c.lineWidth = 2.6;
    c.stroke();
    texturize(l, grain);
    // Sombra propia de la lámina, precalculada (las sombras de canvas por fotograma son caras).
    const shaded = layer(l.canvas.width, H);
    shadow(shaded.ctx, 34, -9, 5);
    shaded.ctx.drawImage(l.canvas, 0, 0);
    return { img: shaded.canvas, top };
  });

  interface Tree { readonly sp: Sprite; readonly x: number; readonly y: number; readonly hill: number; readonly f: number; readonly amp: number }
  const trees: Tree[] = [];
  const plant = (hill: number, n: number, min: number, max: number): void => {
    for (let i = 0; i < n; i++) {
      const x = PADX + ((i + 0.15 + r() * 0.7) / n) * W;
      const size = lerp(min, max, r());
      const pine = r() < 0.42;
      const sp = (pine ? pineTree : roundTree)(s, size, Math.floor(r() * 1e6), grain);
      trees.push({ sp, x, y: hills[hill]!.top(x) + size * 0.22, hill, f: r(), amp: pine ? 0.009 : 0.021 });
    }
  };
  plant(2, 15, 34, 50);
  plant(3, 13, 52, 76);
  plant(4, 10, 82, 116);

  const clouds = [
    { sp: cloudSprite(s.cloud, 118, 1, grain), x: 1510, y: 265, a: 46, f: 0.1, o: 1 },
    { sp: cloudSprite(s.cloud, 84, 2, grain), x: 690, y: 175, a: 34, f: 0.55, o: 0.82 },
    { sp: cloudSprite(s.cloud, 66, 3, grain), x: 1170, y: 118, a: 28, f: 0.8, o: 0.65 },
  ];

  const bits = Array.from({ length: s.count }, (_, i) => ({
    x: r() * W, y: r(), f: r(), k: r() > 0.72 ? 2 : 1, a: 26 + r() * 60,
    size: (s.bit === "snow" ? 4 + r() * 8 : 9 + r() * 9) * (i % 9 === 0 ? 1.45 : 1),
    c: s.bits[i % s.bits.length]!, spin: r() > 0.5 ? 1 : -1, z: i % 3,
  }));

  const drawBit = (c: CanvasRenderingContext2D, b: (typeof bits)[number], t: number): void => {
    if (s.bit === "butterfly") {
      const a = TAU * (t + b.f);
      const x = b.x + Math.sin(a) * 150 + Math.sin(2 * a + b.f * 9) * 50;
      const y = 430 + b.y * 360 + Math.cos(a) * 60 + Math.sin(3 * a) * 24;
      const flap = 0.3 + 0.7 * Math.abs(Math.sin(TAU * (t * 22 + b.f)));
      c.save();
      c.translate(x, y);
      c.rotate(0.35 * Math.sin(a) + 0.2);
      c.shadowColor = SHADOW;
      c.shadowBlur = 10;
      c.shadowOffsetY = 9;
      c.fillStyle = b.c;
      for (const sd of [-1, 1]) {
        c.beginPath();
        c.ellipse(sd * 12 * flap, -6, 12 * flap, 13, sd * 0.5, 0, TAU);
        c.ellipse(sd * 9 * flap, 9, 8.5 * flap, 9, -sd * 0.4, 0, TAU);
        c.fill();
      }
      flat(c);
      c.fillStyle = s.trunk;
      c.fillRect(-1.6, -12, 3.2, 26);
      c.restore();
      return;
    }
    const y = fract(b.y + t * b.k) * (H + 120) - 60;
    const sway = TAU * (t * b.k * 2 + b.f);
    const x = b.x + Math.sin(sway) * b.a * (s.bit === "snow" ? 0.45 : 1) + (fract(b.y + t * b.k) - 0.5) * 130;
    c.save();
    c.translate(x, y);
    c.shadowColor = SHADOW;
    c.shadowBlur = 7;
    c.shadowOffsetY = 7;
    c.shadowOffsetX = 2;
    c.fillStyle = b.c;
    c.beginPath();
    if (s.bit === "snow") c.arc(0, 0, b.size, 0, TAU);
    else {
      c.rotate(b.spin * TAU * (t * b.k + b.f) + 0.6 * Math.cos(sway));
      const fold = 0.45 + 0.55 * Math.abs(Math.cos(sway * 0.5));
      const l = b.size * (s.bit === "leaf" ? 1.5 : 1.15);
      c.moveTo(-l, 0);
      c.quadraticCurveTo(0, -b.size * fold, l, 0);
      c.quadraticCurveTo(0, b.size * fold, -l, 0);
    }
    c.fill();
    flat(c);
    if (s.bit === "leaf") {
      c.strokeStyle = "rgba(60,15,10,0.35)";
      c.lineWidth = 1.2;
      c.beginPath();
      c.moveTo(-b.size * 1.4, 0);
      c.lineTo(b.size * 1.4, 0);
      c.stroke();
    }
    c.restore();
  };

  const sun = (c: CanvasRenderingContext2D, t: number): void => {
    [4, 3, 2, 1, 0].forEach((i) => {
      const rad = 74 + i * 48 + (i ? 7 * Math.sin(TAU * (t - i * 0.13)) : 0);
      shadow(c, 20, 6);
      c.globalAlpha = i ? 0.34 - i * 0.045 : 1;
      c.fillStyle = i ? s.halo : s.sun;
      c.beginPath();
      c.arc(1440, 330, rad, 0, TAU);
      c.fill();
    });
    c.globalAlpha = 1;
    flat(c);
  };

  return {
    seconds: 12,
    canvas: out.canvas,
    draw(t) {
      const c = out.ctx;
      const pan = Math.sin(TAU * t);
      c.drawImage(sky.canvas, 0, 0);
      sun(c, t);
      const drift = (cl: (typeof clouds)[number]): void => {
        c.globalAlpha = cl.o;
        c.drawImage(cl.sp.img, cl.x - cl.sp.ax + Math.sin(TAU * (t + cl.f)) * cl.a, cl.y - cl.sp.ay + Math.sin(TAU * (2 * t + cl.f)) * 3);
        c.globalAlpha = 1;
      };
      drift(clouds[2]!);
      drift(clouds[1]!);
      hills.forEach((h, i) => {
        const dx = -PADX + pan * (1.5 + i * 3.2);
        for (const tr of trees)
          if (tr.hill === i) {
            c.save();
            c.translate(tr.x + dx, tr.y);
            c.rotate(tr.amp * (Math.sin(TAU * (2 * t - tr.x / 1500 + tr.f * 0.25)) + 0.4 * Math.sin(TAU * (5 * t + tr.f))));
            c.drawImage(tr.sp.img, -tr.sp.ax, -tr.sp.ay);
            c.restore();
          }
        c.drawImage(h.img, dx, 0);
        if (i === 0) drift(clouds[0]!);
        if (i === 1 || i === 3 || i === 5) for (const b of bits) if (b.z === (i - 1) / 2) drawBit(c, b, t);
      });
    },
  };
};
