// Primitivas de la UI del launcher para el tutorial simulado.
// Todo se dibuja en un lienzo de 960×540 "dp" (TV 1080p a densidad 2) y se escala ×2:
// así los tamaños se copian tal cual de los layouts reales (activity_main.xml, widgets_header.xml…).
import React from "react";
import { AbsoluteFill, Easing, interpolate } from "remotion";
import "@fontsource/roboto/300.css";
import "@fontsource/roboto/400.css";
import "@fontsource/roboto/500.css";
import { WALLPAPERS } from "../Wallpapers";

export const DP_W = 960;
export const DP_H = 540;
export const FONT = "Roboto, 'DejaVu Sans', sans-serif";
export const ACCENT = "#FFFFFF"; // color de acento por defecto (Blanco)
export const BLUE = "#4DA3FF"; // contador de pasos de la guía
export const AMBER = "#FBBF24";
export const ease = Easing.bezier(0.33, 0, 0.2, 1);

// ------------------------------------------------------------------ teclas del control

export type K = "UP" | "DOWN" | "LEFT" | "RIGHT" | "OK" | "OK_LONG" | "BACK" | "HOME" | "MENU";
export type KeyEv = [number, K];

/** Estado derivado de las teclas pulsadas hasta el frame f, con transición suave de 6 frames. */
export function track(keys: KeyEv[], f: number, reduce: (v: number, k: K, i: number) => number, init = 0) {
  let v = init;
  let prev = init;
  let lastAt = -999;
  keys.forEach(([at, k], i) => {
    if (at > f) return;
    const nv = reduce(v, k, i);
    if (nv !== v) {
      prev = v;
      lastAt = at;
    }
    v = nv;
  });
  const t = interpolate(f - lastAt, [0, 6], [0, 1], { extrapolateLeft: "clamp", extrapolateRight: "clamp", easing: ease });
  return { value: v, smooth: prev + (v - prev) * t };
}

export const fade = (f: number, a: number, b: number) =>
  interpolate(f, [a, b], [0, 1], { extrapolateLeft: "clamp", extrapolateRight: "clamp", easing: ease });

export const typed = (text: string, f: number, start: number, perChar = 4) =>
  text.slice(0, Math.max(0, Math.min(text.length, Math.floor((f - start) / perChar))));

// ------------------------------------------------------------------ lienzo del TV

/** Pantalla del TV: lienzo de 960×540 dp escalado para ocupar el cuadro del video. */
export const TvCanvas: React.FC<{ scale: number; children: React.ReactNode }> = ({ scale, children }) => (
  <div style={{ position: "absolute", inset: 0, overflow: "hidden", background: "#000" }}>
    <div style={{ position: "absolute", width: DP_W, height: DP_H, transform: `scale(${scale})`, transformOrigin: "0 0", fontFamily: FONT, color: "#fff", overflow: "hidden" }}>
      {children}
    </div>
  </div>
);

export const Wallpaper: React.FC<{ index: number; f: number; dim?: number }> = ({ index, f, dim = 0 }) => {
  const { C } = WALLPAPERS[((index % WALLPAPERS.length) + WALLPAPERS.length) % WALLPAPERS.length];
  return (
    <AbsoluteFill>
      <AbsoluteFill style={{ transform: `scale(${1.04 + f * 0.00012})` }}>
        <C f={f} />
      </AbsoluteFill>
      {dim > 0 && <AbsoluteFill style={{ background: `rgba(0,0,0,${dim})` }} />}
    </AbsoluteFill>
  );
};

/** scrim.xml: degradado oscuro abajo (menú), suave arriba (reloj). */
export const Scrim: React.FC<{ opacity?: number }> = ({ opacity = 1 }) => (
  <AbsoluteFill style={{ opacity, background: "linear-gradient(0deg, rgba(0,0,0,.95) 0%, rgba(0,0,0,.15) 50%, rgba(0,0,0,.45) 100%)" }} />
);

export const Glass: React.FC<{ style?: React.CSSProperties; children?: React.ReactNode; r?: number }> = ({ style, children, r = 24 }) => (
  <div style={{ background: "rgba(255,255,255,.18)", borderRadius: r, ...style }}>{children}</div>
);

// ------------------------------------------------------------------ cabecera: reloj, fecha, saludo, clima

export const Header: React.FC<{ greeting: string; opacity?: number }> = ({ greeting, opacity = 1 }) => (
  <div style={{ position: "absolute", left: 64, right: 64, top: 32, opacity }}>
    <div style={{ position: "absolute", left: 0, top: 0 }}>
      <div style={{ fontSize: 56, fontWeight: 300, lineHeight: 1 }}>20:30</div>
      <div style={{ fontSize: 19, marginTop: 4, opacity: 0.9 }}>martes, 15 de diciembre</div>
    </div>
    <div style={{ position: "absolute", right: 0, top: 0, textAlign: "right" }}>
      {greeting && <div style={{ fontSize: 26, fontWeight: 300 }}>{greeting}</div>}
      <WeatherCard style={{ marginTop: 14, marginLeft: "auto" }} />
    </div>
  </div>
);

export const WeatherCard: React.FC<{ style?: React.CSSProperties; big?: boolean }> = ({ style, big }) => (
  <Glass r={18} style={{ display: "flex", alignItems: "center", gap: 10, padding: big ? "14px 22px" : "10px 16px", width: "fit-content", ...style }}>
    <svg width={big ? 40 : 30} height={big ? 40 : 30} viewBox="0 0 24 24" fill="none" stroke="#fff" strokeWidth={1.4}>
      <circle cx="15" cy="8" r="3" />
      <path d="M6.5 19h10a3.5 3.5 0 0 0 0-7 4.8 4.8 0 0 0-9.2 1.3A3 3 0 0 0 6.5 19z" fill="rgba(255,255,255,.15)" />
    </svg>
    <div style={{ textAlign: "left" }}>
      <div style={{ fontSize: big ? 28 : 20, lineHeight: 1.1 }}>18°</div>
      <div style={{ fontSize: big ? 14 : 12, opacity: 0.8 }}>Parcialmente nublado · Quito</div>
    </div>
  </Glass>
);

// ------------------------------------------------------------------ tarjetas del menú

/** Apps de ejemplo: tarjetas genéricas con el nombre, sin logotipos de terceros. */
export const APPS: { name: string; c1: string; c2: string }[] = [
  { name: "YouTube", c1: "#3a0d10", c2: "#7a1d22" },
  { name: "Netflix", c1: "#1a0606", c2: "#4a0d0d" },
  { name: "Prime Video", c1: "#0c2233", c2: "#1d4f73" },
  { name: "Disney+", c1: "#0b1640", c2: "#1f3a8a" },
  { name: "Spotify", c1: "#06281a", c2: "#11603c" },
  { name: "Plex", c1: "#2a2108", c2: "#6a5212" },
  { name: "Kodi", c1: "#08263a", c2: "#17608a" },
];

export const TILE_W = 150;
export const TILE_H = 84;

export const AppTile: React.FC<{ name: string; c1: string; c2: string; focus: number; lifted?: boolean; check?: boolean }> = ({ name, c1, c2, focus, lifted, check }) => {
  const scale = lifted ? 1.16 : 1 + 0.08 * focus;
  return (
    <div style={{ width: TILE_W, flex: "none", textAlign: "center" }}>
      <div
        style={{
          position: "relative",
          width: TILE_W,
          height: TILE_H,
          borderRadius: 16,
          background: `linear-gradient(135deg, ${c1}, ${c2})`,
          transform: `scale(${scale})`,
          boxShadow: `0 ${8 + focus * 10}px ${18 + focus * 16}px rgba(0,0,0,${0.35 + focus * 0.25})`,
          display: "grid",
          placeItems: "center",
        }}
      >
        <div style={{ fontSize: 20, fontWeight: 500, letterSpacing: 0.3 }}>{name}</div>
        <div style={{ position: "absolute", inset: -1, borderRadius: 17, border: `2.5px solid ${ACCENT}`, opacity: lifted ? 1 : focus }} />
        {check && (
          <div style={{ position: "absolute", top: 8, right: 8, width: 22, height: 22, borderRadius: 99, background: "#34D399", display: "grid", placeItems: "center", fontSize: 13 }}>✓</div>
        )}
      </div>
      <div style={{ marginTop: 14, fontSize: 16, opacity: 0.6 + focus * 0.4 }}>{name}</div>
    </div>
  );
};

export const RoundButton: React.FC<{ label: string; icon: React.ReactNode; focus: number }> = ({ label, icon, focus }) => (
  <div style={{ width: 112, flex: "none", textAlign: "center" }}>
    <div
      style={{
        position: "relative",
        width: 68,
        height: 68,
        margin: "0 auto",
        borderRadius: 99,
        background: "rgba(255,255,255,.22)",
        transform: `scale(${1 + 0.14 * focus})`,
        display: "grid",
        placeItems: "center",
      }}
    >
      <svg width={34} height={34} viewBox="0 0 24 24">
        {icon}
      </svg>
      <div style={{ position: "absolute", inset: 0, borderRadius: 99, border: `2.5px solid ${ACCENT}`, opacity: focus }} />
    </div>
    <div style={{ marginTop: 8, fontSize: 14, opacity: 0.7 + 0.3 * focus }}>{label}</div>
  </div>
);

export const ICON = {
  grid: (
    <g fill="none" stroke="#fff" strokeWidth={1.8}>
      <rect x="4" y="4" width="6.5" height="6.5" rx="1.6" />
      <rect x="13.5" y="4" width="6.5" height="6.5" rx="1.6" />
      <rect x="4" y="13.5" width="6.5" height="6.5" rx="1.6" />
      <rect x="13.5" y="13.5" width="6.5" height="6.5" rx="1.6" />
    </g>
  ),
  wall: (
    <g fill="none" stroke="#fff" strokeWidth={1.8}>
      <rect x="3.5" y="5" width="17" height="14" rx="2.5" />
      <path d="M5 17l4.5-5 3.5 3.5 2.5-2.5L19 17" />
      <circle cx="15.5" cy="9.5" r="1.6" />
    </g>
  ),
  gear: (
    <g fill="none" stroke="#fff" strokeWidth={1.8}>
      <circle cx="12" cy="12" r="3.2" />
      <path d="M12 3v2.6M12 18.4V21M3 12h2.6M18.4 12H21M5.6 5.6l1.9 1.9M16.5 16.5l1.9 1.9M5.6 18.4l1.9-1.9M16.5 7.5l1.9-1.9" strokeLinecap="round" />
    </g>
  ),
  edit: <path d="M5 19h3l9.5-9.5-3-3L5 16v3zM14.5 6.5l3 3" fill="none" stroke="#fff" strokeWidth={1.8} strokeLinejoin="round" />,
};

// ------------------------------------------------------------------ listas y diálogos

/** SettingRow: fila de ajustes con etiqueta a la izquierda y valor a la derecha. */
export const Row: React.FC<{ label: string; value?: string; valueColor?: string; focus: number; arrows?: boolean }> = ({ label, value, valueColor, focus, arrows }) => (
  <div
    style={{
      display: "flex",
      alignItems: "center",
      justifyContent: "space-between",
      height: 46,
      padding: "0 20px",
      borderRadius: 14,
      background: `rgba(255,255,255,${0.04 + focus * 0.16})`,
      outline: focus > 0.5 ? `2px solid rgba(255,255,255,${focus * 0.9})` : "none",
      marginBottom: 6,
      fontSize: 17,
    }}
  >
    <span>{label}</span>
    <span style={{ color: valueColor ?? "rgba(255,255,255,.75)", fontSize: 16 }}>
      {arrows && focus > 0.5 ? "◀  " : ""}
      {value}
      {arrows && focus > 0.5 ? "  ▶" : ""}
    </span>
  </div>
);

export const SectionLabel: React.FC<{ children: React.ReactNode }> = ({ children }) => (
  <div style={{ fontSize: 13, letterSpacing: 2, opacity: 0.6, margin: "18px 4px 8px", fontWeight: 500 }}>{children}</div>
);

/** AlertDialog del sistema (tema oscuro de Android TV). */
export const Dialog: React.FC<{ title: string; children?: React.ReactNode; buttons?: string[]; focusBtn?: number; opacity?: number; width?: number }> = ({
  title,
  children,
  buttons = [],
  focusBtn = -1,
  opacity = 1,
  width = 440,
}) => (
  <AbsoluteFill style={{ background: `rgba(0,0,0,${0.55 * opacity})`, display: "grid", placeItems: "center", opacity }}>
    <div style={{ width, background: "#2b2d31", borderRadius: 10, padding: "22px 24px 14px", boxShadow: "0 20px 60px rgba(0,0,0,.6)", transform: `scale(${0.96 + 0.04 * opacity})` }}>
      <div style={{ fontSize: 20, marginBottom: 14 }}>{title}</div>
      {children}
      {buttons.length > 0 && (
        <div style={{ display: "flex", justifyContent: "flex-end", gap: 8, marginTop: 18 }}>
          {buttons.map((b, i) => (
            <div
              key={b}
              style={{
                padding: "8px 14px",
                borderRadius: 6,
                fontSize: 15,
                fontWeight: 500,
                letterSpacing: 0.4,
                color: i === focusBtn ? "#111" : "#8ab4f8",
                background: i === focusBtn ? "#e8eaed" : "transparent",
              }}
            >
              {b.toUpperCase()}
            </div>
          ))}
        </div>
      )}
    </div>
  </AbsoluteFill>
);

export const ListItem: React.FC<{ label: string; focus: boolean }> = ({ label, focus }) => (
  <div style={{ padding: "11px 14px", borderRadius: 6, fontSize: 17, background: focus ? "#e8eaed" : "transparent", color: focus ? "#111" : "#e8eaed" }}>{label}</div>
);

export const Toast: React.FC<{ text: string; t: number }> = ({ text, t }) => (
  <div
    style={{
      position: "absolute",
      left: "50%",
      bottom: 64,
      transform: `translateX(-50%) translateY(${(1 - t) * 12}px)`,
      opacity: t,
      padding: "10px 20px",
      borderRadius: 999,
      background: "rgba(40,40,44,.92)",
      fontSize: 15,
      whiteSpace: "nowrap",
    }}
  >
    {text}
  </div>
);

/** QR ilustrativo (patrón determinista, no codifica ninguna dirección). */
export const FakeQr: React.FC<{ size: number; seed?: number }> = ({ size, seed = 3 }) => {
  const n = 25;
  const cell = size / n;
  const r = (i: number) => {
    const x = Math.sin((i + seed * 977) * 12.9898) * 43758.5453;
    return x - Math.floor(x);
  };
  const finder = (x: number, y: number) =>
    (x < 7 && y < 7) || (x >= n - 7 && y < 7) || (x < 7 && y >= n - 7);
  const finderOn = (x: number, y: number) => {
    const fx = x >= n - 7 ? x - (n - 7) : x;
    const fy = y >= n - 7 ? y - (n - 7) : y;
    return fx === 0 || fx === 6 || fy === 0 || fy === 6 || (fx >= 2 && fx <= 4 && fy >= 2 && fy <= 4);
  };
  const cells: React.ReactNode[] = [];
  for (let y = 0; y < n; y++)
    for (let x = 0; x < n; x++) {
      const on = finder(x, y) ? finderOn(x, y) : r(y * n + x) > 0.52;
      if (on) cells.push(<rect key={`${x}-${y}`} x={x * cell} y={y * cell} width={cell + 0.3} height={cell + 0.3} fill="#000" />);
    }
  return (
    <svg width={size} height={size} style={{ background: "#fff", padding: cell * 1.5, borderRadius: 8, boxSizing: "content-box" }}>
      {cells}
    </svg>
  );
};
