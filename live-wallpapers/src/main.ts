import type { Scene, SceneFactory } from "./lib";
import { dalia } from "./scenes/dalia";
import { koi } from "./scenes/koi";
import { lana } from "./scenes/lana";
import { lluvia } from "./scenes/lluvia";
import { papel } from "./scenes/papel";
import { plastilina } from "./scenes/plastilina";

/** Cada clave es un archivo `<clave>.mp4` / `<clave>.webp` en los assets del launcher. */
export const SCENES: Readonly<Record<string, SceneFactory>> = {
  koi,
  lluvia,
  papel_primavera: papel("primavera"),
  papel_verano: papel("verano"),
  papel_otono: papel("otono"),
  papel_invierno: papel("invierno"),
  lana_sol: lana("sol"),
  lana_lluvia: lana("lluvia"),
  lana_nieve: lana("nieve"),
  dalia,
  plastilina_dia: plastilina("dia"),
  plastilina_noche: plastilina("noche"),
};

declare global {
  interface Window {
    /** API que usa render.mjs desde Playwright. */
    live: {
      names: string[];
      open(name: string): number;
      frame(t: number, type: string, quality: number): Promise<string>;
    };
  }
}

let scene: Scene | null = null;

const show = (name: string): Scene => {
  const make = SCENES[name];
  if (!make) throw new Error(`No existe el fondo "${name}"`);
  scene = make();
  document.body.replaceChildren(scene.canvas);
  return scene;
};

window.live = {
  names: Object.keys(SCENES),
  open: (name) => show(name).seconds,
  async frame(t, type, quality) {
    if (!scene) throw new Error("Primero open()");
    scene.draw(t);
    const { canvas } = scene;
    const blob = await new Promise<Blob | null>((ok) => canvas.toBlob(ok, type, quality));
    if (!blob) throw new Error("No se pudo exportar el fotograma");
    const bytes = new Uint8Array(await blob.arrayBuffer());
    let bin = "";
    for (let i = 0; i < bytes.length; i += 0x8000) bin += String.fromCharCode(...bytes.subarray(i, i + 0x8000));
    return btoa(bin);
  },
};

// Vista previa en vivo: npm run dev → http://localhost:5178/#koi  (← → cambia de fondo)
if (location.protocol.startsWith("http")) {
  const play = (): void => {
    const s = show(location.hash.slice(1) || window.live.names[0]!);
    const t0 = performance.now();
    const tick = (): void => {
      if (scene !== s) return;
      s.draw((((performance.now() - t0) / 1000) % s.seconds) / s.seconds);
      requestAnimationFrame(tick);
    };
    tick();
  };
  addEventListener("hashchange", play);
  addEventListener("keydown", (e) => {
    const step = e.key === "ArrowRight" ? 1 : e.key === "ArrowLeft" ? -1 : 0;
    if (!step) return;
    const { names } = window.live;
    const i = names.indexOf(location.hash.slice(1) || names[0]!);
    location.hash = names[(i + step + names.length) % names.length]!;
  });
  play();
}
