import React from "react";
import { AbsoluteFill } from "remotion";
import { LauncherScreen, Phone } from "./Hero";
import { WALLPAPERS } from "./Wallpapers";

/** Mockups estáticos para el bento de la página (se exportan como WebP). */

// iPhone con el control (vista Control), fondo transparente
export const MockPhone: React.FC = () => (
  <AbsoluteFill style={{ display: "grid", placeItems: "center", background: "transparent" }}>
    <div style={{ transform: "scale(2.05) rotate(-6deg)" }}>
      <Phone f={8} shadow={false} />
    </div>
  </AbsoluteFill>
);

// pantalla del launcher (fondo Atardecer, foco en Apps)
export const MockTv: React.FC = () => <LauncherScreen f={130} />;

export const MockWallpaper: React.FC<{ index: number }> = ({ index }) => {
  const { C } = WALLPAPERS[index];
  return (
    <AbsoluteFill>
      <C f={40} />
    </AbsoluteFill>
  );
};
