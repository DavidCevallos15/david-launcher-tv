import { useMotionValueEvent, type MotionValue } from "motion/react";
import { useCallback, useEffect, useRef } from "react";
import { cn } from "@/lib/cn";

type Props = {
  /** progreso 0..1 que decide el frame (normalmente scrollYProgress del contenedor) */
  progress: MotionValue<number>;
  frames: number;
  src: (i: number) => string;
  className?: string;
};

/**
 * Canvas que dibuja el frame correspondiente al progreso (object-fit: cover).
 * Precarga el primer frame ya y el resto en segundo plano; si el frame pedido aún no
 * está, dibuja el más cercano ya cargado.
 */
export function ScrollSequence({ progress, frames, src, className }: Props) {
  const canvas = useRef<HTMLCanvasElement>(null);
  const imgs = useRef<HTMLImageElement[]>([]);
  const current = useRef(0);
  const raf = useRef(0);

  const nearestLoaded = (i: number): HTMLImageElement | undefined => {
    for (let d = 0; d < frames; d++) {
      for (const j of [i - d, i + d]) {
        const im = imgs.current[j];
        if (im?.complete && im.naturalWidth > 0) return im;
      }
    }
    return undefined;
  };

  const draw = useCallback(() => {
    raf.current = 0;
    const c = canvas.current;
    const img = nearestLoaded(current.current);
    if (!c || !img) return;
    const dpr = Math.min(window.devicePixelRatio || 1, 2);
    const w = Math.round(c.clientWidth * dpr);
    const h = Math.round(c.clientHeight * dpr);
    if (c.width !== w || c.height !== h) {
      c.width = w;
      c.height = h;
    }
    const s = Math.max(w / img.naturalWidth, h / img.naturalHeight);
    const dw = img.naturalWidth * s;
    const dh = img.naturalHeight * s;
    const ctx = c.getContext("2d");
    if (!ctx) return;
    ctx.imageSmoothingQuality = "high";
    ctx.drawImage(img, (w - dw) / 2, (h - dh) / 2, dw, dh);
  }, [frames]);

  const schedule = useCallback(() => {
    if (!raf.current) raf.current = requestAnimationFrame(draw);
  }, [draw]);

  useEffect(() => {
    const list: HTMLImageElement[] = [];
    imgs.current = list;
    const load = (i: number) => {
      const im = new Image();
      im.decoding = "async";
      im.onload = () => {
        if (Math.abs(i - current.current) <= 2) schedule();
      };
      im.src = src(i);
      list[i] = im;
    };
    load(0);
    // el resto cuando el navegador esté libre, en orden de reproducción
    const loadRest = () => {
      for (let i = 1; i < frames; i++) load(i);
    };
    const hasIdle = typeof window.requestIdleCallback === "function";
    const handle = hasIdle ? window.requestIdleCallback(loadRest, { timeout: 1500 }) : window.setTimeout(loadRest, 200);
    const ro = new ResizeObserver(schedule);
    if (canvas.current) ro.observe(canvas.current);
    return () => {
      ro.disconnect();
      if (hasIdle) window.cancelIdleCallback(handle);
      else window.clearTimeout(handle);
      cancelAnimationFrame(raf.current);
      raf.current = 0;
    };
  }, [frames, src, schedule]);

  useMotionValueEvent(progress, "change", (p) => {
    const i = Math.min(frames - 1, Math.max(0, Math.round(p * (frames - 1))));
    if (i !== current.current) {
      current.current = i;
      schedule();
    }
  });

  return <canvas ref={canvas} aria-hidden className={cn("block size-full", className)} />;
}
