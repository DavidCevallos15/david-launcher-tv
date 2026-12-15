import React from "react";

/**
 * Fondos procedurales (SVG puro, sin fotos de terceros) que imitan los fondos que
 * el usuario pone en el launcher. Todos usan viewBox 1600x900 (16:9 del TV).
 * `f` es el frame local, para movimiento sutil (estrellas, olas, aurora).
 */
export type WallpaperProps = { f: number };

const W = 1600;
const H = 900;

/** PRNG determinista: mismos "random" en cada frame del render. */
const rand = (seed: number): number => {
  const x = Math.sin(seed * 12.9898) * 43758.5453;
  return x - Math.floor(x);
};

const Stars: React.FC<{ f: number; count: number; maxY: number }> = ({ f, count, maxY }) => (
  <g>
    {Array.from({ length: count }, (_, i) => {
      const tw = 0.45 + 0.55 * Math.abs(Math.sin(f / 18 + i * 1.7));
      return <circle key={i} cx={rand(i) * W} cy={rand(i + 99) * maxY} r={0.6 + rand(i + 7) * 1.6} fill="#fff" opacity={tw * 0.9} />;
    })}
  </g>
);

/** Silueta de montañas a partir de picos. */
const ridge = (base: number, peaks: [number, number][]): string =>
  `M0 ${H} L0 ${base} ` + peaks.map(([x, y]) => `L${x} ${y}`).join(" ") + ` L${W} ${base} L${W} ${H} Z`;

export const MountainsNight: React.FC<WallpaperProps> = ({ f }) => (
  <svg viewBox={`0 0 ${W} ${H}`} width="100%" height="100%" preserveAspectRatio="xMidYMid slice">
    <defs>
      <linearGradient id="mn-sky" x1="0" y1="0" x2="0" y2="1">
        <stop offset="0" stopColor="#050b24" />
        <stop offset="0.55" stopColor="#1b3a78" />
        <stop offset="1" stopColor="#5b7fc4" />
      </linearGradient>
      <linearGradient id="mn-fog" x1="0" y1="0" x2="0" y2="1">
        <stop offset="0" stopColor="#9fb7e8" stopOpacity="0" />
        <stop offset="1" stopColor="#9fb7e8" stopOpacity="0.45" />
      </linearGradient>
    </defs>
    <rect width={W} height={H} fill="url(#mn-sky)" />
    <Stars f={f} count={90} maxY={420} />
    <circle cx={1260} cy={170} r={46} fill="#e8eeff" opacity={0.92} />
    <path d={ridge(560, [[180, 470], [420, 520], [760, 300], [880, 340], [1080, 260], [1320, 430], [1500, 400]])} fill="#2a4783" />
    <path d={ridge(640, [[220, 560], [520, 610], [700, 500], [980, 590], [1200, 520], [1450, 600]])} fill="#1b2f5e" />
    <rect y={560} width={W} height={180} fill="url(#mn-fog)" />
    <path d={ridge(760, [[160, 690], [380, 730], [640, 650], [900, 740], [1180, 670], [1420, 720]])} fill="#0d1838" />
  </svg>
);

export const SunsetDunes: React.FC<WallpaperProps> = ({ f }) => {
  const dune = (y: number, amp: number, phase: number): string => {
    let d = `M0 ${H} L0 ${y}`;
    for (let x = 0; x <= W; x += 40) d += ` L${x} ${y + Math.sin(x / 260 + phase) * amp}`;
    return d + ` L${W} ${H} Z`;
  };
  return (
    <svg viewBox={`0 0 ${W} ${H}`} width="100%" height="100%" preserveAspectRatio="xMidYMid slice">
      <defs>
        <linearGradient id="sd-sky" x1="0" y1="0" x2="0" y2="1">
          <stop offset="0" stopColor="#2a1257" />
          <stop offset="0.45" stopColor="#c2417a" />
          <stop offset="0.75" stopColor="#ff9a4d" />
          <stop offset="1" stopColor="#ffd08a" />
        </linearGradient>
        <radialGradient id="sd-sun" cx="0.5" cy="0.5" r="0.5">
          <stop offset="0" stopColor="#fff4d6" />
          <stop offset="0.6" stopColor="#ffc46b" />
          <stop offset="1" stopColor="#ff8a3d" stopOpacity="0" />
        </radialGradient>
      </defs>
      <rect width={W} height={H} fill="url(#sd-sky)" />
      <circle cx={980} cy={500 - f * 0.05} r={210} fill="url(#sd-sun)" />
      <path d={dune(560, 26, 0.4)} fill="#b5476a" />
      <path d={dune(640, 34, 2.1)} fill="#7d2c5b" />
      <path d={dune(740, 40, 4.0)} fill="#3e1640" />
    </svg>
  );
};

export const Aurora: React.FC<WallpaperProps> = ({ f }) => {
  const band = (i: number): string => {
    let d = "";
    for (let x = -100; x <= W + 100; x += 50) {
      const y = 230 + i * 55 + Math.sin(x / 220 + f / 30 + i) * 60;
      d += `${x === -100 ? "M" : "L"}${x} ${y} `;
    }
    return d;
  };
  return (
    <svg viewBox={`0 0 ${W} ${H}`} width="100%" height="100%" preserveAspectRatio="xMidYMid slice">
      <defs>
        <linearGradient id="au-sky" x1="0" y1="0" x2="0" y2="1">
          <stop offset="0" stopColor="#020617" />
          <stop offset="1" stopColor="#0b2a3a" />
        </linearGradient>
        <filter id="au-blur" x="-20%" y="-50%" width="140%" height="200%">
          <feGaussianBlur stdDeviation="28" />
        </filter>
      </defs>
      <rect width={W} height={H} fill="url(#au-sky)" />
      <Stars f={f} count={120} maxY={700} />
      <g filter="url(#au-blur)" fill="none" strokeLinecap="round">
        <path d={band(0)} stroke="#2bffb1" strokeWidth={70} opacity={0.65} />
        <path d={band(1)} stroke="#21d4fd" strokeWidth={60} opacity={0.5} />
        <path d={band(2)} stroke="#8b5cf6" strokeWidth={50} opacity={0.45} />
      </g>
      <path d={ridge(720, [[200, 660], [460, 700], [700, 620], [980, 690], [1260, 640], [1500, 700]])} fill="#020a12" />
    </svg>
  );
};

export const OceanDusk: React.FC<WallpaperProps> = ({ f }) => (
  <svg viewBox={`0 0 ${W} ${H}`} width="100%" height="100%" preserveAspectRatio="xMidYMid slice">
    <defs>
      <linearGradient id="oc-sky" x1="0" y1="0" x2="0" y2="1">
        <stop offset="0" stopColor="#0f2350" />
        <stop offset="0.6" stopColor="#4e6fb8" />
        <stop offset="1" stopColor="#f3a6b8" />
      </linearGradient>
      <linearGradient id="oc-sea" x1="0" y1="0" x2="0" y2="1">
        <stop offset="0" stopColor="#2b4f8f" />
        <stop offset="1" stopColor="#081633" />
      </linearGradient>
    </defs>
    <rect width={W} height={H} fill="url(#oc-sky)" />
    <Stars f={f} count={40} maxY={300} />
    <circle cx={1180} cy={300} r={70} fill="#fff1e0" opacity={0.95} />
    <rect y={540} width={W} height={H - 540} fill="url(#oc-sea)" />
    {/* reflejo de la luna */}
    {Array.from({ length: 14 }, (_, i) => {
      const w = 160 - i * 9 + Math.sin(f / 10 + i) * 18;
      return <rect key={i} x={1180 - w / 2} y={560 + i * 22} width={w} height={4} rx={2} fill="#ffe9d6" opacity={0.55 - i * 0.03} />;
    })}
    {/* olas */}
    {Array.from({ length: 9 }, (_, i) => {
      const y = 600 + i * 34;
      let d = `M0 ${y}`;
      for (let x = 0; x <= W; x += 40) d += ` L${x} ${y + Math.sin(x / 90 + f / 14 + i) * (3 + i)}`;
      return <path key={i} d={d} stroke="#9cc3ff" strokeOpacity={0.12 + i * 0.015} strokeWidth={2} fill="none" />;
    })}
  </svg>
);

export const WALLPAPERS: { name: string; C: React.FC<WallpaperProps> }[] = [
  { name: "Montañas", C: MountainsNight },
  { name: "Atardecer", C: SunsetDunes },
  { name: "Aurora", C: Aurora },
  { name: "Océano", C: OceanDusk },
];
