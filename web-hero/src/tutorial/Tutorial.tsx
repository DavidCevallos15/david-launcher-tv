// Video tutorial simulado: instalación desde cero y recorrido de David Launcher TV.
// El TV ocupa el cuadro superior; abajo van el capítulo, el subtítulo y el control remoto con la tecla pulsada.
import React from "react";
import { AbsoluteFill, Sequence, interpolate, useCurrentFrame } from "remotion";
import { Bokeh } from "../Hero";
import { FONT, K, KeyEv, TvCanvas, fade } from "./ui";
import { FPS, SCENES, Scene } from "./scenes";

export { FPS, TOTAL_FRAMES } from "./scenes";

const TV = { x: 144, y: 24, w: 1632, h: 918 };
const TV_SCALE = TV.w / 960;
const BAND_Y = TV.y + TV.h;

/** Inicio global (en frames) de cada escena. */
export const SCENE_STARTS = SCENES.reduce<number[]>((acc, sc, i) => [...acc, i === 0 ? 0 : acc[i - 1] + SCENES[i - 1].dur], []);

const KEY_LABEL: Record<K, string> = {
  UP: "▲ Arriba",
  DOWN: "▼ Abajo",
  LEFT: "◀ Izquierda",
  RIGHT: "▶ Derecha",
  OK: "OK",
  OK_LONG: "Mantener OK",
  BACK: "Atrás",
  HOME: "Inicio",
  MENU: "Menú",
};

const lastKey = (keys: KeyEv[], f: number): { k: K; age: number } | null => {
  let best: KeyEv | null = null;
  for (const ev of keys) if (ev[0] <= f && (!best || ev[0] >= best[0])) best = ev;
  return best ? { k: best[1], age: f - best[0] } : null;
};

/** Control remoto minimalista con la tecla activa iluminada. */
const Remote: React.FC<{ keys: KeyEv[]; f: number }> = ({ keys, f }) => {
  const lk = lastKey(keys, f);
  const glow = (k: K | K[]) => {
    if (!lk) return 0;
    const ks = Array.isArray(k) ? k : [k];
    if (!ks.includes(lk.k)) return 0;
    const hold = lk.k === "OK_LONG" ? 24 : 10;
    return interpolate(lk.age, [0, 2, hold, hold + 8], [0.6, 1, 1, 0], { extrapolateLeft: "clamp", extrapolateRight: "clamp" });
  };
  const lit = (g: number) => `rgba(77,163,255,${0.15 + g * 0.85})`;
  const label = lk && lk.age < 40 ? KEY_LABEL[lk.k] : "";
  const labelA = lk ? interpolate(lk.age, [0, 3, 30, 40], [0, 1, 1, 0], { extrapolateLeft: "clamp", extrapolateRight: "clamp" }) : 0;
  const R = 46;
  return (
    <div style={{ display: "flex", alignItems: "center", gap: 18 }}>
      <div style={{ fontSize: 26, fontWeight: 500, color: "#4DA3FF", opacity: labelA, minWidth: 150, textAlign: "right" }}>{label}</div>
      <svg width={R * 2 + 4} height={R * 2 + 4} viewBox={`${-R - 2} ${-R - 2} ${R * 2 + 4} ${R * 2 + 4}`}>
        <circle r={R} fill="#1b1f2a" stroke="rgba(255,255,255,.18)" />
        {(
          [
            ["UP", 0, -30],
            ["DOWN", 0, 30],
            ["LEFT", -30, 0],
            ["RIGHT", 30, 0],
          ] as [K, number, number][]
        ).map(([k, x, y]) => (
          <circle key={k} cx={x} cy={y} r={11} fill={lit(glow(k))} />
        ))}
        <circle r={16} fill={lit(glow(["OK", "OK_LONG"]))} stroke="rgba(255,255,255,.25)" />
        <text y={5} textAnchor="middle" fontSize={13} fill="#fff" fontFamily={FONT}>OK</text>
      </svg>
      <div style={{ display: "flex", flexDirection: "column", gap: 6 }}>
        {(["BACK", "HOME", "MENU"] as K[]).map((k) => (
          <div key={k} style={{ fontSize: 15, padding: "3px 12px", borderRadius: 99, background: lit(glow(k)), textAlign: "center" }}>
            {KEY_LABEL[k]}
          </div>
        ))}
      </div>
    </div>
  );
};

const SceneFrame: React.FC<{ sc: Scene; index: number }> = ({ sc, index }) => {
  const f = useCurrentFrame();
  const C = sc.C;
  const cap = [...sc.captions].reverse().find(([t]) => f >= Math.round(t * FPS));
  const capStart = cap ? Math.round(cap[0] * FPS) : 0;
  const capA = cap ? fade(f, capStart, capStart + 6) : 0;
  const chapter = [...sc.chapters].reverse().find(([t]) => f >= Math.round(t * FPS));
  const step = SCENES.slice(0, index + 1).filter((x) => x.tv).length;
  const tvScenes = SCENES.filter((x) => x.tv).length;

  if (!sc.tv) {
    const out = interpolate(f, [sc.dur - 10, sc.dur], [1, 0], { extrapolateLeft: "clamp", extrapolateRight: "clamp" });
    return (
      <AbsoluteFill style={{ opacity: Math.min(fade(f, 0, 10), out) }}>
        <C f={f} keys={sc.keys} />
      </AbsoluteFill>
    );
  }

  return (
    <AbsoluteFill>
      {/* marco del TV */}
      <div style={{ position: "absolute", left: TV.x - 10, top: TV.y - 10, width: TV.w + 20, height: TV.h + 20, borderRadius: 18, background: "#05060a", boxShadow: "0 30px 80px rgba(0,0,0,.6), 0 0 0 1px rgba(255,255,255,.08)" }} />
      <div style={{ position: "absolute", left: TV.x, top: TV.y, width: TV.w, height: TV.h, borderRadius: 8, overflow: "hidden" }}>
        <TvCanvas scale={TV_SCALE}>
          <C f={f} keys={sc.keys} />
        </TvCanvas>
      </div>
      {/* franja inferior: capítulo + subtítulo + control */}
      <div style={{ position: "absolute", left: TV.x, right: 1920 - TV.x - TV.w, top: BAND_Y + 14, height: 1080 - BAND_Y - 14, display: "flex", alignItems: "center", gap: 28, fontFamily: FONT, color: "#fff" }}>
        <div style={{ flex: "none", width: 250 }}>
          <div style={{ fontSize: 16, letterSpacing: 3, color: "#4DA3FF", fontWeight: 500 }}>PASO {step} DE {tvScenes}</div>
          <div style={{ fontSize: 22, marginTop: 4, opacity: 0.85, whiteSpace: "nowrap", overflow: "hidden", textOverflow: "ellipsis" }}>{chapter?.[1]}</div>
        </div>
        <div style={{ width: 2, alignSelf: "stretch", margin: "14px 0", background: "rgba(255,255,255,.15)" }} />
        <div style={{ flex: 1, fontSize: 34, lineHeight: 1.2, opacity: capA, transform: `translateY(${(1 - capA) * 8}px)` }}>{cap?.[1]}</div>
        <Remote keys={sc.keys} f={f} />
      </div>
    </AbsoluteFill>
  );
};

export const Tutorial: React.FC = () => {
  const f = useCurrentFrame();
  return (
    <AbsoluteFill style={{ background: "radial-gradient(120% 90% at 50% 30%, #121c3d 0%, #080c1c 50%, #04050b 100%)", fontFamily: FONT }}>
      <Bokeh f={f} />
      {SCENES.map((sc, i) => (
        <Sequence key={sc.id} from={SCENE_STARTS[i]} durationInFrames={sc.dur} name={sc.id}>
          <SceneFrame sc={sc} index={i} />
        </Sequence>
      ))}
    </AbsoluteFill>
  );
};
