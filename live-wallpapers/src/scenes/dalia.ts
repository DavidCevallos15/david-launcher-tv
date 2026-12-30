import { H, type Scene, TAU, W, clamp, layer, lerp, paperGrain, smooth } from "../lib";

/** Dalia de papel que respira: 4 s se abre, 2 s se queda, 6 s se cierra. Sirve de guía de respiración. */

const CX = 1460;
const CY = 520;

interface Ring {
  readonly n: number;
  readonly len: number;
  readonly width: number;
  readonly sprite: HTMLCanvasElement;
}

const mix = (a: readonly number[], b: readonly number[], k: number): string => `rgb(${a.map((v, i) => Math.round(lerp(v, b[i]!, k))).join(",")})`;

/** Pétalo doblado por la mitad, con sombra incluida. La base queda en (30, alto/2). */
const petal = (len: number, width: number, k: number, grain: HTMLCanvasElement): HTMLCanvasElement => {
  const l = layer(Math.ceil(len + 60), Math.ceil(width + 60));
  const c = l.ctx;
  const cy = l.canvas.height / 2;
  const shape = (side?: 1 | -1): void => {
    const w = width / 2;
    c.beginPath();
    c.moveTo(30, cy);
    if (side !== 1) c.bezierCurveTo(30 + len * 0.3, cy - w * 1.25, 30 + len * 0.72, cy - w * 1.1, 30 + len, cy);
    else c.lineTo(30 + len, cy);
    if (side !== -1) c.bezierCurveTo(30 + len * 0.72, cy + w * 1.1, 30 + len * 0.3, cy + w * 1.25, 30, cy);
    c.closePath();
  };
  const outer = mix([238, 122, 118], [196, 44, 88], k);
  const inner = mix([190, 48, 84], [126, 14, 58], k);
  const g = c.createLinearGradient(30, 0, 30 + len, 0);
  g.addColorStop(0, inner);
  g.addColorStop(0.55, outer);
  g.addColorStop(1, mix([255, 176, 160], [226, 84, 112], k));
  shape();
  c.shadowColor = "rgba(50,0,24,0.55)";
  c.shadowBlur = 11;
  c.shadowOffsetX = 2;
  c.shadowOffsetY = 5;
  c.fillStyle = g;
  c.fill();
  c.shadowColor = "transparent";
  shape(1);
  c.fillStyle = "rgba(90,0,40,0.17)";
  c.fill();
  shape();
  c.strokeStyle = "rgba(255,220,212,0.5)";
  c.lineWidth = 1.4;
  c.stroke();
  c.save();
  c.clip();
  c.globalCompositeOperation = "soft-light";
  c.drawImage(grain, 0, 0);
  c.restore();
  return l.canvas;
};

const leafSprite = (len: number, grain: HTMLCanvasElement): HTMLCanvasElement => {
  const l = layer(len + 80, Math.ceil(len * 0.62) + 80);
  const c = l.ctx;
  const cy = l.canvas.height / 2;
  const w = len * 0.31;
  const half = (s: 1 | -1, color: string): void => {
    c.beginPath();
    c.moveTo(40, cy);
    c.bezierCurveTo(40 + len * 0.25, cy + s * w * 1.25, 40 + len * 0.7, cy + s * w * 1.1, 40 + len, cy);
    c.closePath();
    c.fillStyle = color;
    c.fill();
  };
  c.shadowColor = "rgba(0,14,8,0.6)";
  c.shadowBlur = 24;
  c.shadowOffsetX = 7;
  c.shadowOffsetY = 14;
  half(-1, "#4c9a5f");
  half(1, "#37804c");
  c.shadowColor = "transparent";
  half(-1, "#4c9a5f");
  half(1, "#37804c");
  // Las nervaduras se recortan a la hoja para que no pinten sobre su sombra.
  c.beginPath();
  c.moveTo(40, cy);
  c.bezierCurveTo(40 + len * 0.25, cy - w * 1.25, 40 + len * 0.7, cy - w * 1.1, 40 + len, cy);
  c.bezierCurveTo(40 + len * 0.7, cy + w * 1.1, 40 + len * 0.25, cy + w * 1.25, 40, cy);
  c.clip();
  c.strokeStyle = "rgba(200,240,190,0.32)";
  c.lineWidth = 2;
  for (let i = 1; i < 7; i++) {
    const x = 40 + (len * i) / 7.6;
    const e = w * Math.sin((Math.PI * i) / 7.6) * 0.82;
    for (const s of [-1, 1]) {
      c.beginPath();
      c.moveTo(x, cy);
      c.quadraticCurveTo(x + len * 0.06, cy + s * e * 0.6, x + len * 0.12, cy + s * e);
      c.stroke();
    }
  }
  c.globalAlpha = 0.16;
  c.drawImage(grain, 0, 0);
  return l.canvas;
};

export const dalia = (): Scene => {
  const out = layer();
  const grain = paperGrain(8);
  const bg = layer();
  const g = bg.ctx.createRadialGradient(CX, CY - 60, 80, CX, CY, 1500);
  g.addColorStop(0, "#5f8a6b");
  g.addColorStop(0.42, "#2f5b48");
  g.addColorStop(1, "#12302a");
  bg.ctx.fillStyle = g;
  bg.ctx.fillRect(0, 0, W, H);
  bg.ctx.globalCompositeOperation = "soft-light";
  bg.ctx.drawImage(grain, 0, 0);

  const RINGS = 11;
  const rings: Ring[] = Array.from({ length: RINGS }, (_, i) => {
    const k = i / (RINGS - 1);
    const len = lerp(292, 62, Math.pow(k, 0.86));
    const width = lerp(74, 25, Math.pow(k, 0.8));
    return { n: Math.round(lerp(30, 13, k)), len, width, sprite: petal(len, width, k, grain) };
  });
  const leaf = leafSprite(330, grain);

  const breath = (t: number): number => {
    const s = t * 12;
    return s < 4 ? smooth(0, 4, s) : s < 6 ? 1 : 1 - smooth(6, 12, s);
  };

  return {
    seconds: 12,
    canvas: out.canvas,
    draw(t) {
      const c = out.ctx;
      const o = breath(t);
      c.drawImage(bg.canvas, 0, 0);

      // Anillo de cuentas: se enciende al inhalar y se apaga al soltar.
      const DOTS = 60;
      for (let i = 0; i < DOTS; i++) {
        const a = -Math.PI / 2 + (i / DOTS) * TAU;
        const on = clamp(o * (DOTS + 1) - i);
        c.fillStyle = on > 0 ? mix([120, 160, 135], [246, 128, 128], on) : "rgb(120,160,135)";
        c.globalAlpha = lerp(0.42, 1, on);
        c.beginPath();
        c.arc(CX + Math.cos(a) * 404, CY + Math.sin(a) * 404, lerp(3.6, 7, on), 0, TAU);
        c.fill();
      }
      c.globalAlpha = 1;

      const stamp = (img: HTMLCanvasElement, a: number, base: number, sx: number, sy: number, off: number): void => {
        c.save();
        c.translate(CX, CY);
        c.rotate(a);
        c.translate(off, 0);
        c.scale(sx, sy);
        c.drawImage(img, -base, -img.height / 2);
        c.restore();
      };
      const sway = 0.02 * Math.sin(TAU * t);
      for (let i = 0; i < 7; i++) stamp(leaf, (i / 7) * TAU + 0.25 + sway * 2, 40, lerp(0.84, 1.03, o), lerp(0.9, 1, o), 18);
      rings.forEach((ring, i) => {
        // Se abre de afuera hacia adentro, con un pequeño retardo por anillo.
        const k = i / (RINGS - 1);
        const local = smooth(k * 0.28, 0.72 + k * 0.28, o);
        const s = lerp(0.56 + 0.2 * k, 1, local);
        const twist = i * 0.37 + (1 - local) * 0.13 + sway;
        for (let j = 0; j < ring.n; j++) stamp(ring.sprite, (j / ring.n) * TAU + twist, 30, s, lerp(0.8, 1, local), lerp(1, 5, local));
      });
      const core = c.createRadialGradient(CX, CY, 2, CX, CY, 250);
      core.addColorStop(0, "rgba(84,0,40,0.5)");
      core.addColorStop(1, "rgba(84,0,40,0)");
      c.fillStyle = core;
      c.beginPath();
      c.arc(CX, CY, lerp(170, 250, o), 0, TAU);
      c.fill();
    },
  };
};
