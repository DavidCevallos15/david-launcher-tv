import React from "react";
import { AbsoluteFill, Easing, interpolate, useCurrentFrame } from "remotion";
import { Bokeh, LauncherScreen, Phone, SCREEN_H, SCREEN_W } from "./Hero";

/**
 * Secuencia para el hero scrubbeado por scroll (no es un bucle: va de 0 a 1).
 * Cada frame se exporta como imagen y la página elige el frame según el scroll.
 *
 *  0.00–0.20  TV apagado, de perfil, en penumbra
 *  0.18–0.34  se enciende: destello, logo y aparece la UI del launcher
 *  0.30–0.95  la cámara gira hacia el frente; cambian fondos y se mueve el foco del dock
 *  0.58–0.86  entra el iPhone con el control y elige el fondo siguiente
 */
export const SCRUB_FRAMES = 120;

type Layout = "desktop" | "mobile";

const clamp = { extrapolateLeft: "clamp", extrapolateRight: "clamp" } as const;
const ease = Easing.bezier(0.32, 0.04, 0.18, 1);

export const Scrub: React.FC<{ layout?: Layout }> = ({ layout = "desktop" }) => {
  const frame = useCurrentFrame();
  const p = frame / (SCRUB_FRAMES - 1);
  const mobile = layout === "mobile";

  const cam = interpolate(p, [0, 1], [0, 1], { ...clamp, easing: ease });
  const rotY = interpolate(cam, [0, 1], [-46, -9]);
  const rotX = interpolate(cam, [0, 1], [14, 3]);
  const scale = mobile ? interpolate(cam, [0, 1], [0.46, 0.56]) : interpolate(cam, [0, 1], [0.56, 0.84]);
  const left = mobile ? 50 : interpolate(cam, [0, 1], [70, 52]);
  const top = mobile ? interpolate(cam, [0, 1], [24, 22]) : interpolate(cam, [0, 1], [52, 47]);

  const power = interpolate(p, [0.27, 0.4], [0, 1], clamp);
  const flash = interpolate(p, [0.18, 0.22, 0.3], [0, 1, 0], clamp);
  const logo = interpolate(p, [0.19, 0.23, 0.29, 0.33], [0, 1, 1, 0], clamp);

  // tiempo "interno" del launcher: hace avanzar fondos, dock y celular
  const f = interpolate(p, [0.3, 0.97], [0, 250], clamp);

  const phoneIn = interpolate(p, [0.58, 0.86], [0, 1], { ...clamp, easing: ease });

  return (
    <AbsoluteFill style={{ background: "radial-gradient(120% 90% at 60% 45%, #121c40 0%, #080c1e 45%, #04060d 100%)", overflow: "hidden" }}>
      <AbsoluteFill style={{ opacity: 0.4 + power * 0.6 }}>
        <Bokeh f={frame * 2} />
      </AbsoluteFill>

      {/* halo que se enciende con el TV */}
      <div
        style={{
          position: "absolute",
          left: `${left}%`,
          top: `${top}%`,
          width: 1700,
          height: 1000,
          transform: "translate(-50%,-50%)",
          background: "radial-gradient(closest-side, rgba(80,120,255,.42), transparent)",
          filter: "blur(50px)",
          opacity: 0.15 + power * 0.85,
        }}
      />

      <div style={{ position: "absolute", left: `${left}%`, top: `${top}%`, perspective: 2400, transform: `translate(-50%,-50%) scale(${scale})` }}>
        <div style={{ position: "relative", width: SCREEN_W + 40, height: SCREEN_H + 40, transformStyle: "preserve-3d", transform: `rotateX(${rotX}deg) rotateY(${rotY}deg)` }}>
          {/* grosor */}
          {[30, 24, 18, 12, 6].map((z) => (
            <div key={z} style={{ position: "absolute", inset: 0, borderRadius: 26, background: z > 20 ? "#05070b" : "#0a0d14", transform: `translateZ(${-z}px)` }} />
          ))}
          <div
            style={{
              position: "absolute",
              inset: 0,
              borderRadius: 26,
              padding: 20,
              background: "linear-gradient(145deg,#2c3242,#0c0e14 40%,#0c0e14 70%,#262b3c)",
              boxShadow: `0 60px 140px rgba(0,0,0,.7), 0 0 ${120 * power}px rgba(90,130,255,${0.35 * power}), 0 0 0 1px rgba(255,255,255,.07)`,
              WebkitBoxReflect: "below 26px linear-gradient(transparent 74%, rgba(255,255,255,.07))",
            }}
          >
            <div style={{ position: "relative", width: SCREEN_W, height: SCREEN_H, borderRadius: 8, overflow: "hidden", background: "#020306" }}>
              {/* cristal apagado: reflejo diagonal */}
              <AbsoluteFill style={{ background: "linear-gradient(125deg, rgba(255,255,255,.07) 0%, rgba(255,255,255,0) 35%, rgba(255,255,255,.03) 60%, rgba(255,255,255,0) 100%)" }} />
              <AbsoluteFill style={{ opacity: power }}>
                <LauncherScreen f={f} />
              </AbsoluteFill>
              {/* logo de arranque */}
              <AbsoluteFill style={{ display: "grid", placeItems: "center", opacity: logo }}>
                <div style={{ fontFamily: "Inter, sans-serif", fontWeight: 700, fontSize: 64, letterSpacing: -2, color: "#fff" }}>
                  David <span style={{ color: "#8fa8ff" }}>Launcher</span> TV
                </div>
              </AbsoluteFill>
              <AbsoluteFill style={{ background: "radial-gradient(closest-side, rgba(200,215,255,.95), rgba(120,150,255,.35) 60%, transparent)", opacity: flash, mixBlendMode: "screen" }} />
            </div>
          </div>
          <div style={{ position: "absolute", left: "50%", bottom: -70, width: 440, height: 16, marginLeft: -220, borderRadius: 8, background: "linear-gradient(#2a2f3d,#0c0e14)", transform: "translateZ(-40px)" }} />

          <div
            style={{
              position: "absolute",
              right: mobile ? 300 : -150,
              bottom: mobile ? -720 : -160,
              opacity: phoneIn,
              transform: `translateZ(${260 + (1 - phoneIn) * 200}px) translateX(${(1 - phoneIn) * 520}px) translateY(${(1 - phoneIn) * 160}px) rotateY(${12 + (1 - phoneIn) * 30}deg) rotateZ(${-4 + (1 - phoneIn) * 10}deg) scale(${mobile ? 1.35 : 1})`,
            }}
          >
            <Phone f={f} />
          </div>
        </div>
      </div>

      <AbsoluteFill style={{ background: "radial-gradient(140% 100% at 55% 50%, transparent 60%, rgba(0,0,0,.55) 100%)" }} />
    </AbsoluteFill>
  );
};
