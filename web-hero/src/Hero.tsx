import React from "react";
import { AbsoluteFill, Easing, interpolate, staticFile, useCurrentFrame, continueRender, delayRender } from "remotion";
import { WALLPAPERS } from "./Wallpapers";

export const HERO_FPS = 30;
/** 12 s en bucle perfecto: todo lo que se mueve es periódico en HERO_DURATION. */
export const HERO_DURATION = 360;

const SLOT = HERO_DURATION / WALLPAPERS.length; // 90 frames por fondo
const FADE = 18; // crossfade entre fondos
const DOCK_STEP = 60; // el foco del dock avanza cada 2 s
const TAU = Math.PI * 2;

type Layout = "desktop" | "mobile";
export type HeroProps = { layout?: Layout };

// ---------------------------------------------------------------- fuente
const fontHandle = typeof window !== "undefined" ? delayRender("poppins") : null;
if (typeof window !== "undefined") {
  const face = new FontFace("PoppinsLight", `url(${staticFile("poppins_light.ttf")})`);
  face
    .load()
    .then((f) => document.fonts.add(f))
    .finally(() => fontHandle !== null && continueRender(fontHandle));
}
const UI_FONT = "Inter, PoppinsLight, system-ui, sans-serif";

// ---------------------------------------------------------------- utilidades
const loop = (f: number, period = HERO_DURATION, phase = 0): number => Math.sin((f / period) * TAU + phase);
const ease = Easing.bezier(0.33, 0, 0.2, 1);

// ---------------------------------------------------------------- íconos del dock (genéricos)
const ICONS: Record<string, React.ReactNode> = {
  play: <path d="M9 6.5v11l9-5.5z" fill="currentColor" />,
  music: <path d="M10 17.5a2.5 2.5 0 1 1-2.5-2.5c.9 0 1.5.3 2 .7V5l9-2v11.5a2.5 2.5 0 1 1-2.5-2.5c.9 0 1.5.3 2 .7V6.2l-7 1.6z" fill="currentColor" />,
  grid: (
    <g fill="none" stroke="currentColor" strokeWidth={1.8}>
      <rect x="4" y="4" width="6.5" height="6.5" rx="1.6" />
      <rect x="13.5" y="4" width="6.5" height="6.5" rx="1.6" />
      <rect x="4" y="13.5" width="6.5" height="6.5" rx="1.6" />
      <rect x="13.5" y="13.5" width="6.5" height="6.5" rx="1.6" />
    </g>
  ),
  photo: (
    <g fill="none" stroke="currentColor" strokeWidth={1.8}>
      <rect x="3.5" y="5" width="17" height="14" rx="2.5" />
      <path d="M5 17l4.5-5 3.5 3.5 2.5-2.5L19 17" />
      <circle cx="15.5" cy="9.5" r="1.6" />
    </g>
  ),
  globe: (
    <g fill="none" stroke="currentColor" strokeWidth={1.8}>
      <circle cx="12" cy="12" r="8.5" />
      <path d="M3.5 12h17M12 3.5c2.6 2.4 3.6 5.3 3.6 8.5s-1 6.1-3.6 8.5c-2.6-2.4-3.6-5.3-3.6-8.5s1-6.1 3.6-8.5z" />
    </g>
  ),
  gear: (
    <g fill="none" stroke="currentColor" strokeWidth={1.8}>
      <circle cx="12" cy="12" r="3.2" />
      <path d="M12 3v2.6M12 18.4V21M3 12h2.6M18.4 12H21M5.6 5.6l1.9 1.9M16.5 16.5l1.9 1.9M5.6 18.4l1.9-1.9M16.5 7.5l1.9-1.9" strokeLinecap="round" />
    </g>
  ),
};
const DOCK: { icon: keyof typeof ICONS; label: string }[] = [
  { icon: "play", label: "Video" },
  { icon: "music", label: "Música" },
  { icon: "grid", label: "Apps" },
  { icon: "photo", label: "Fotos" },
  { icon: "globe", label: "Navegador" },
  { icon: "gear", label: "Ajustes" },
];

// ---------------------------------------------------------------- pantalla del launcher
export const SCREEN_W = 1280;
export const SCREEN_H = 720;

const WallpaperStack: React.FC<{ f: number }> = ({ f }) => {
  const cur = Math.floor(f / SLOT) % WALLPAPERS.length;
  const next = (cur + 1) % WALLPAPERS.length;
  const local = f % SLOT;
  const nextOpacity = interpolate(local, [SLOT - FADE, SLOT], [0, 1], { extrapolateLeft: "clamp", extrapolateRight: "clamp", easing: ease });

  const layer = (i: number, opacity: number) => {
    // "edad" del fondo desde que empieza a aparecer: continua también al cerrar el bucle
    const age = (f - (i * SLOT - FADE) + HERO_DURATION) % HERO_DURATION;
    const { C } = WALLPAPERS[i];
    return (
      <AbsoluteFill key={i} style={{ opacity, transform: `scale(${1.03 + age * 0.0007}) translateX(${-age * 0.08}px)` }}>
        <C f={age} />
      </AbsoluteFill>
    );
  };

  return (
    <AbsoluteFill>
      {layer(cur, 1)}
      {nextOpacity > 0 && layer(next, nextOpacity)}
    </AbsoluteFill>
  );
};

/** Índice de foco del dock con desplazamiento suave (continuo en el bucle). */
const dockFocus = (f: number): number => {
  const step = Math.floor(f / DOCK_STEP);
  const cur = step % DOCK.length;
  const prev = (cur - 1 + DOCK.length) % DOCK.length;
  const p = interpolate(f % DOCK_STEP, [0, 12], [0, 1], { extrapolateRight: "clamp", easing: ease });
  return prev + (cur - prev) * p;
};

export const LauncherScreen: React.FC<{ f: number }> = ({ f }) => {
  const focus = dockFocus(f);
  const tile = 150;
  const gap = 26;
  const dockW = DOCK.length * tile + (DOCK.length - 1) * gap;

  // aviso "Fondo aplicado" cuando entra un fondo nuevo (novedad de v0.7.0)
  const local = f % SLOT;
  const nextIdx = (Math.floor(f / SLOT) + 1) % WALLPAPERS.length;
  const showFor = local >= SLOT - FADE ? nextIdx : Math.floor(f / SLOT) % WALLPAPERS.length;
  const toastT = local >= SLOT - FADE ? local - (SLOT - FADE) : local + FADE;
  const toast = interpolate(toastT, [0, 8, 44, 56], [0, 1, 1, 0], { extrapolateLeft: "clamp", extrapolateRight: "clamp" });

  return (
    <AbsoluteFill style={{ fontFamily: UI_FONT, color: "#fff", overflow: "hidden" }}>
      <WallpaperStack f={f} />
      {/* scrim para legibilidad, como en el launcher */}
      <AbsoluteFill style={{ background: "linear-gradient(180deg, rgba(0,0,0,.35) 0%, rgba(0,0,0,0) 35%, rgba(0,0,0,0) 55%, rgba(0,0,0,.55) 100%)" }} />

      <div style={{ position: "absolute", left: 64, top: 48 }}>
        <div style={{ fontFamily: "PoppinsLight, Inter, sans-serif", fontSize: 96, lineHeight: 1, letterSpacing: -1 }}>20:30</div>
        <div style={{ fontSize: 26, opacity: 0.85, marginTop: 10 }}>Buenas noches, David</div>
      </div>
      <div style={{ position: "absolute", right: 64, top: 56, display: "flex", alignItems: "center", gap: 14, fontSize: 30 }}>
        <svg width={52} height={52} viewBox="0 0 24 24" fill="none" stroke="#fff" strokeWidth={1.4}>
          <circle cx="15" cy="8" r="3" />
          <path d="M6.5 19h10a3.5 3.5 0 0 0 0-7 4.8 4.8 0 0 0-9.2 1.3A3 3 0 0 0 6.5 19z" fill="rgba(255,255,255,.12)" />
        </svg>
        18°
      </div>

      {/* toast */}
      <div
        style={{
          position: "absolute",
          left: "50%",
          top: 60,
          transform: `translateX(-50%) translateY(${(1 - toast) * -20}px)`,
          opacity: toast,
          padding: "14px 26px",
          borderRadius: 999,
          background: "rgba(10,14,30,.62)",
          border: "1px solid rgba(255,255,255,.18)",
          backdropFilter: "blur(10px)",
          fontSize: 22,
          display: "flex",
          gap: 12,
          alignItems: "center",
          whiteSpace: "nowrap",
        }}
      >
        <span style={{ width: 10, height: 10, borderRadius: 99, background: "#34c759" }} />
        Fondo aplicado · {WALLPAPERS[showFor].name}
      </div>

      {/* dock */}
      <div style={{ position: "absolute", left: (SCREEN_W - dockW) / 2, bottom: 70, width: dockW, height: tile + 44 }}>
        <div
          style={{
            position: "absolute",
            left: focus * (tile + gap) - 8,
            top: -8,
            width: tile + 16,
            height: tile + 16,
            borderRadius: 30,
            border: "4px solid #fff",
            boxShadow: "0 0 40px rgba(120,160,255,.65)",
          }}
        />
        {DOCK.map((d, i) => {
          const near = Math.max(0, 1 - Math.abs(focus - i));
          return (
            <div key={d.label} style={{ position: "absolute", left: i * (tile + gap), top: 0, width: tile, textAlign: "center" }}>
              <div
                style={{
                  width: tile,
                  height: tile,
                  borderRadius: 24,
                  display: "grid",
                  placeItems: "center",
                  color: "#fff",
                  background: `rgba(${40 + near * 30},${60 + near * 60},${120 + near * 120},${0.45 + near * 0.35})`,
                  border: "1px solid rgba(255,255,255,.18)",
                  backdropFilter: "blur(12px)",
                  transform: `scale(${1 + near * 0.08})`,
                }}
              >
                <svg width={64} height={64} viewBox="0 0 24 24">
                  {ICONS[d.icon]}
                </svg>
              </div>
              <div style={{ marginTop: 14, fontSize: 20, opacity: 0.55 + near * 0.45 }}>{d.label}</div>
            </div>
          );
        })}
      </div>

      {/* reflejo de luz que barre el cristal */}
      <AbsoluteFill
        style={{
          background: "linear-gradient(105deg, transparent 0%, rgba(255,255,255,0) 40%, rgba(255,255,255,.10) 50%, rgba(255,255,255,0) 60%, transparent 100%)",
          transform: `translateX(${interpolate(f % 180, [0, 180], [-120, 120])}%)`,
        }}
      />
    </AbsoluteFill>
  );
};

// ---------------------------------------------------------------- control en el celular (PWA)
export const Phone: React.FC<{ f: number; shadow?: boolean }> = ({ f, shadow = true }) => {
  const local = f % SLOT;
  // a mitad de cada fondo el celular pasa a la pestaña Fondos y elige el siguiente
  const fondos = interpolate(local, [40, 48, 82, 90], [0, 1, 1, 0], { extrapolateLeft: "clamp", extrapolateRight: "clamp" });
  const tap = interpolate(local, [60, 66, 74], [0, 1, 0], { extrapolateLeft: "clamp", extrapolateRight: "clamp" });
  const nextIdx = (Math.floor(f / SLOT) + 1) % WALLPAPERS.length;

  const stepLocal = f % DOCK_STEP;
  const ripple = interpolate(stepLocal, [0, 22], [0, 1], { extrapolateRight: "clamp" });
  const swipeX = interpolate(stepLocal, [0, 14], [-40, 40], { extrapolateRight: "clamp", easing: ease });

  const tabs = ["Control", "Apps", "Fondos"];
  const activeTab = fondos > 0.5 ? 2 : 0;

  return (
    <div
      style={{
        width: 300,
        height: 620,
        borderRadius: 52,
        padding: 12,
        background: "linear-gradient(160deg,#3a3f52,#11131b)",
        boxShadow: shadow ? "0 40px 80px rgba(0,0,0,.6), inset 0 0 0 2px rgba(255,255,255,.08)" : "inset 0 0 0 2px rgba(255,255,255,.08)",
      }}
    >
      <div style={{ position: "relative", width: "100%", height: "100%", borderRadius: 42, overflow: "hidden", background: "#0d1120", fontFamily: UI_FONT, color: "#fff" }}>
        <div style={{ position: "absolute", top: 12, left: "50%", width: 90, height: 26, marginLeft: -45, borderRadius: 20, background: "#000" }} />
        <div style={{ position: "absolute", top: 54, left: 22, right: 22, fontSize: 15, opacity: 0.7, display: "flex", justifyContent: "space-between" }}>
          <span>Sala · TV</span>
          <span style={{ color: "#34c759" }}>● ADB local</span>
        </div>

        {/* vista Control */}
        <div style={{ position: "absolute", inset: "90px 18px 80px", opacity: 1 - fondos }}>
          <div style={{ position: "relative", height: 290, borderRadius: 28, background: "linear-gradient(180deg,#1b2238,#141a2c)", border: "1px solid rgba(255,255,255,.08)", overflow: "hidden" }}>
            <div
              style={{
                position: "absolute",
                left: "50%",
                top: "50%",
                width: 200,
                height: 200,
                margin: -100,
                borderRadius: 999,
                border: "2px solid rgba(140,170,255,.7)",
                transform: `scale(${0.2 + ripple})`,
                opacity: 1 - ripple,
              }}
            />
            <div
              style={{
                position: "absolute",
                left: "50%",
                top: "50%",
                width: 34,
                height: 34,
                margin: -17,
                borderRadius: 99,
                background: "rgba(255,255,255,.85)",
                transform: `translateX(${swipeX}px)`,
                opacity: interpolate(stepLocal, [0, 4, 16, 22], [0, 1, 1, 0], { extrapolateRight: "clamp" }),
              }}
            />
            <div style={{ position: "absolute", bottom: 14, width: "100%", textAlign: "center", fontSize: 13, opacity: 0.45 }}>Desliza · toca para OK</div>
          </div>
          <div style={{ display: "flex", justifyContent: "space-between", marginTop: 22 }}>
            {["⌂", "↩", "⏯", "🔇"].map((k) => (
              <div key={k} style={{ width: 54, height: 54, borderRadius: 18, background: "#1b2238", display: "grid", placeItems: "center", fontSize: 22 }}>
                {k}
              </div>
            ))}
          </div>
          <div style={{ display: "flex", gap: 12, marginTop: 16 }}>
            {["Vol −", "Vol +"].map((k) => (
              <div key={k} style={{ flex: 1, height: 48, borderRadius: 16, background: "#1b2238", display: "grid", placeItems: "center", fontSize: 16 }}>
                {k}
              </div>
            ))}
          </div>
        </div>

        {/* vista Fondos */}
        <div style={{ position: "absolute", inset: "90px 18px 80px", opacity: fondos }}>
          <div style={{ fontSize: 20, marginBottom: 14 }}>Fondos</div>
          <div style={{ display: "grid", gridTemplateColumns: "1fr 1fr", gap: 12 }}>
            {WALLPAPERS.map(({ C, name }, i) => (
              <div
                key={name}
                style={{
                  position: "relative",
                  height: 120,
                  borderRadius: 16,
                  overflow: "hidden",
                  outline: i === nextIdx ? `3px solid rgba(255,255,255,${0.4 + tap * 0.6})` : "none",
                  transform: i === nextIdx ? `scale(${1 - tap * 0.06})` : undefined,
                }}
              >
                <C f={0} />
                <div style={{ position: "absolute", left: 8, bottom: 6, fontSize: 12, textShadow: "0 1px 4px #000" }}>{name}</div>
              </div>
            ))}
          </div>
          <div style={{ marginTop: 16, height: 46, borderRadius: 16, border: "1px dashed rgba(255,255,255,.3)", display: "grid", placeItems: "center", fontSize: 15, opacity: 0.8 }}>
            + Subir foto o video
          </div>
        </div>

        {/* tab bar */}
        <div style={{ position: "absolute", left: 0, right: 0, bottom: 0, height: 70, display: "flex", borderTop: "1px solid rgba(255,255,255,.08)", background: "#0a0e1a" }}>
          {tabs.map((t, i) => (
            <div key={t} style={{ flex: 1, display: "grid", placeItems: "center", fontSize: 14, color: i === activeTab ? "#8fa8ff" : "rgba(255,255,255,.5)", fontWeight: i === activeTab ? 700 : 400 }}>
              {t}
            </div>
          ))}
        </div>
      </div>
    </div>
  );
};

// ---------------------------------------------------------------- escena
export const Bokeh: React.FC<{ f: number }> = ({ f }) => (
  <AbsoluteFill>
    {Array.from({ length: 26 }, (_, i) => {
      const x = ((i * 137) % 100) + loop(f, HERO_DURATION, i) * 2;
      const y = ((i * 61) % 100) + loop(f, HERO_DURATION / 2, i * 2) * 3;
      const s = 6 + ((i * 7) % 18);
      return (
        <div
          key={i}
          style={{
            position: "absolute",
            left: `${x}%`,
            top: `${y}%`,
            width: s,
            height: s,
            borderRadius: 99,
            background: i % 3 === 0 ? "#6f8cff" : "#9fb4ff",
            filter: "blur(2px)",
            opacity: 0.12 + 0.12 * (0.5 + 0.5 * loop(f, HERO_DURATION / 3, i)),
          }}
        />
      );
    })}
  </AbsoluteFill>
);

export const Hero: React.FC<HeroProps> = ({ layout = "desktop" }) => {
  const f = useCurrentFrame();
  const mobile = layout === "mobile";

  const rotY = -16 + loop(f) * 7;
  const rotX = 4 + loop(f, HERO_DURATION, Math.PI / 2) * 2;
  const floatY = loop(f, HERO_DURATION / 2) * 8;

  const stage = mobile
    ? { left: "50%", top: "28%", scale: 0.74 }
    : { left: "68%", top: "47%", scale: 0.66 };

  return (
    <AbsoluteFill style={{ background: "radial-gradient(120% 90% at 70% 40%, #16224a 0%, #0a0f24 45%, #05070f 100%)", overflow: "hidden" }}>
      <Bokeh f={f} />
      {/* halo detrás del TV que toma algo de color del fondo actual */}
      <div
        style={{
          position: "absolute",
          left: stage.left,
          top: stage.top,
          width: 1500,
          height: 900,
          transform: "translate(-50%,-50%)",
          background: "radial-gradient(closest-side, rgba(70,110,255,.35), transparent)",
          filter: "blur(40px)",
        }}
      />

      <div style={{ position: "absolute", left: stage.left, top: stage.top, perspective: 2400, transform: `translate(-50%,-50%) scale(${stage.scale})` }}>
        <div style={{ position: "relative", width: SCREEN_W + 40, height: SCREEN_H + 40, transformStyle: "preserve-3d", transform: `translateY(${floatY}px) rotateX(${rotX}deg) rotateY(${rotY}deg)` }}>
          {/* cuerpo del TV (grosor simulado con capas) */}
          {[18, 12, 6].map((z) => (
            <div key={z} style={{ position: "absolute", inset: 0, borderRadius: 26, background: "#07090f", transform: `translateZ(${-z}px)` }} />
          ))}
          <div
            style={{
              position: "absolute",
              inset: 0,
              borderRadius: 26,
              padding: 20,
              background: "linear-gradient(145deg,#2a2f3d,#0c0e14 40%,#0c0e14 70%,#232838)",
              boxShadow: "0 60px 120px rgba(0,0,0,.65), 0 0 0 1px rgba(255,255,255,.06)",
              WebkitBoxReflect: "below 26px linear-gradient(transparent 72%, rgba(255,255,255,.08))",
            }}
          >
            <div style={{ position: "relative", width: SCREEN_W, height: SCREEN_H, borderRadius: 8, overflow: "hidden" }}>
              <LauncherScreen f={f} />
            </div>
          </div>
          {/* pie del TV */}
          <div style={{ position: "absolute", left: "50%", bottom: -70, width: 420, height: 16, marginLeft: -210, borderRadius: 8, background: "linear-gradient(#2a2f3d,#0c0e14)", transform: "translateZ(-40px)" }} />

          {/* celular flotando delante, con más profundidad */}
          <div
            style={{
              position: "absolute",
              right: mobile ? 170 : -110,
              bottom: mobile ? -660 : -150,
              transform: `translateZ(260px) rotateY(${14 - loop(f) * 4}deg) rotateZ(${-4 + loop(f, HERO_DURATION / 2) * 2}deg) translateY(${loop(f, HERO_DURATION / 2, 1) * 12}px)`,
            }}
          >
            <Phone f={f} />
          </div>
        </div>
      </div>

      {/* viñeta y oscurecido a la izquierda para el texto de la página */}
      <AbsoluteFill
        style={{
          background: mobile
            ? "linear-gradient(180deg, rgba(5,7,15,0) 55%, rgba(5,7,15,.85) 100%)"
            : "linear-gradient(90deg, rgba(5,7,15,.92) 0%, rgba(5,7,15,.55) 30%, rgba(5,7,15,0) 50%), radial-gradient(140% 100% at 60% 50%, transparent 60%, rgba(0,0,0,.6) 100%)",
        }}
      />
    </AbsoluteFill>
  );
};
