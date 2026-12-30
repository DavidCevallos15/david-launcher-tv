/** Tamaño del panel del TV. Todas las escenas dibujan en estas coordenadas. */
export const W = 1920;
export const H = 1080;
export const TAU = Math.PI * 2;

/**
 * Un fondo animado. `draw` recibe la fase del bucle en [0, 1): para que el corte no se note,
 * todo movimiento debe ser periódico en `t` (armónicos enteros, vueltas completas).
 */
export interface Scene {
  readonly seconds: number;
  /** Canvas que contiene el fotograma terminado tras cada `draw`. */
  readonly canvas: HTMLCanvasElement;
  draw(t: number): void;
}

export type SceneFactory = () => Scene;
export type RGB = readonly [number, number, number];

export const clamp = (x: number, a = 0, b = 1): number => Math.min(b, Math.max(a, x));
export const lerp = (a: number, b: number, k: number): number => a + (b - a) * k;
export const fract = (x: number): number => x - Math.floor(x);
export const smooth = (a: number, b: number, x: number): number => {
  const k = clamp((x - a) / (b - a));
  return k * k * (3 - 2 * k);
};

/** PRNG determinista (mulberry32): el mismo fondo sale idéntico en cada render. */
export const rng = (seed: number): (() => number) => {
  let a = seed >>> 0;
  return () => {
    a = (a + 0x6d2b79f5) | 0;
    let x = Math.imul(a ^ (a >>> 15), 1 | a);
    x = (x + Math.imul(x ^ (x >>> 7), 61 | x)) ^ x;
    return ((x ^ (x >>> 14)) >>> 0) / 4294967296;
  };
};

export interface Layer {
  readonly canvas: HTMLCanvasElement;
  readonly ctx: CanvasRenderingContext2D;
}

export const layer = (w = W, h = H): Layer => {
  const canvas = document.createElement("canvas");
  canvas.width = w;
  canvas.height = h;
  const ctx = canvas.getContext("2d");
  if (!ctx) throw new Error("Canvas 2D no disponible");
  return { canvas, ctx };
};

/** Ruido 1D suave y repetible, para siluetas recortadas a mano. */
export const noise1 = (seed: number): ((x: number) => number) => {
  const r = rng(seed);
  const v = Array.from({ length: 256 }, () => r() * 2 - 1);
  return (x) => {
    const i = Math.floor(x);
    const f = x - i;
    const k = f * f * (3 - 2 * f);
    return lerp(v[i & 255]!, v[(i + 1) & 255]!, k);
  };
};

/** Grano de cartulina: fibras cortas y ruido fino en gris medio, para mezclar con "soft-light". */
export const paperGrain = (seed: number, strength = 1): HTMLCanvasElement => {
  const { canvas, ctx } = layer();
  const r = rng(seed);
  const img = ctx.createImageData(W, H);
  for (let i = 0; i < img.data.length; i += 4) {
    const v = 128 + (r() - 0.5) * 46 * strength;
    img.data[i] = img.data[i + 1] = img.data[i + 2] = v;
    img.data[i + 3] = 255;
  }
  ctx.putImageData(img, 0, 0);
  // Un desenfoque mínimo quita el "ruido de TV", que además no comprime.
  const soft = layer();
  soft.ctx.filter = "blur(1.1px) contrast(1.5)";
  soft.ctx.drawImage(canvas, 0, 0);
  soft.ctx.filter = "none";
  soft.ctx.lineWidth = 1;
  for (let i = 0; i < 5200; i++) {
    const x = r() * W;
    const y = r() * H;
    const a = r() * TAU;
    const l = 5 + r() * 16;
    soft.ctx.strokeStyle = r() > 0.5 ? `rgba(255,255,255,${0.13 * strength})` : `rgba(0,0,0,${0.11 * strength})`;
    soft.ctx.beginPath();
    soft.ctx.moveTo(x, y);
    soft.ctx.quadraticCurveTo(x + Math.cos(a) * l, y + Math.sin(a) * l, x + Math.cos(a + 0.5) * l * 1.6, y + Math.sin(a + 0.5) * l * 1.6);
    soft.ctx.stroke();
  }
  return soft.canvas;
};
