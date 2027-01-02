// Escenas del tutorial. Cada escena declara su duración, las teclas del control que se pulsan
// (en frames locales) y los subtítulos; el componente deriva todo su estado de esas teclas.
import React from "react";
import { AbsoluteFill, interpolate } from "remotion";
import { Phone } from "../Hero";
import { WALLPAPERS } from "../Wallpapers";
import {
  ACCENT, AMBER, APPS, AppTile, BLUE, Dialog, FakeQr, Glass, Header, ICON, K, KeyEv, ListItem, Row, RoundButton,
  Scrim, SectionLabel, TILE_W, Toast, Wallpaper, WeatherCard, fade, track, typed, DP_W, DP_H,
} from "./ui";

export const FPS = 30;
const s = (sec: number) => Math.round(sec * FPS);
const at = (sec: number, k: K): KeyEv => [s(sec), k];
const many = (from: number, step: number, n: number, k: K): KeyEv[] => Array.from({ length: n }, (_, i) => at(from + i * step, k));
const hit = (keys: KeyEv[], f: number, k: K, from = 0, to = Infinity) => keys.some(([a, kk]) => kk === k && a <= f && a >= from && a < to);
const afterSec = (f: number, sec: number) => f >= s(sec);

export type SceneProps = { f: number; keys: KeyEv[] };
export type Scene = {
  id: string;
  dur: number;
  chapters: [number, string][]; // [segundo local, título]
  captions: [number, string][]; // [segundo local, texto]
  keys: KeyEv[];
  tv: boolean; // false = tarjeta a pantalla completa (intro / cierre)
  C: React.FC<SceneProps>;
};

const GREETING = "Buenas noches, David";
/** Fondo que elige "Automático" hoy (Atardecer: no choca con el reloj ni con el clima). */
const DEFAULT_WALL = 1;

// ================================================================== intro y requisitos

const TitleCard: React.FC<{ f: number; kicker: string; title: string; sub: string; foot?: string }> = ({ f, kicker, title, sub, foot }) => {
  const a = fade(f, 0, 18);
  return (
    <AbsoluteFill style={{ display: "grid", placeItems: "center", fontFamily: "Roboto, sans-serif", color: "#fff" }}>
      <div style={{ textAlign: "center", opacity: a, transform: `translateY(${(1 - a) * 24}px)` }}>
        <div style={{ fontSize: 30, letterSpacing: 10, color: BLUE, fontWeight: 500 }}>{kicker}</div>
        <div style={{ fontSize: 112, fontWeight: 300, marginTop: 18, letterSpacing: -2 }}>{title}</div>
        <div style={{ fontSize: 38, opacity: 0.8, marginTop: 14, fontWeight: 300 }}>{sub}</div>
        {foot && <div style={{ fontSize: 26, opacity: 0.55, marginTop: 48 }}>{foot}</div>}
      </div>
    </AbsoluteFill>
  );
};

const Intro: React.FC<SceneProps> = ({ f }) => (
  <TitleCard f={f} kicker="TUTORIAL" title="David Launcher TV" sub="Instalación desde cero y recorrido completo" foot="Android TV · Google TV · sin root" />
);

const Requirements: React.FC<SceneProps> = ({ f }) => {
  const items = [
    ["📺", "TV o TV box con Android TV / Google TV", "Android 5.0 o posterior. No sirve en Samsung (Tizen) ni LG (webOS)."],
    ["⬇️", "La app Downloader", "Gratis en Google Play. Sirve para descargar el APK escribiendo una dirección corta."],
    ["📱", "Opcional: tu celular en el mismo Wi-Fi", "Para subir fondos y usarlo como control (Android o iPhone)."],
  ];
  return (
    <AbsoluteFill style={{ fontFamily: "Roboto, sans-serif", color: "#fff", padding: "110px 200px" }}>
      <div style={{ fontSize: 30, letterSpacing: 8, color: BLUE, fontWeight: 500, opacity: fade(f, 0, 12) }}>ANTES DE EMPEZAR</div>
      <div style={{ fontSize: 72, fontWeight: 300, marginTop: 10, opacity: fade(f, 4, 18) }}>Qué necesitas</div>
      <div style={{ marginTop: 50 }}>
        {items.map(([ico, t, d], i) => {
          const a = fade(f, 20 + i * 14, 36 + i * 14);
          return (
            <div key={t} style={{ display: "flex", gap: 34, alignItems: "center", marginBottom: 34, opacity: a, transform: `translateX(${(1 - a) * 40}px)` }}>
              <div style={{ width: 110, height: 110, borderRadius: 28, background: "rgba(255,255,255,.08)", display: "grid", placeItems: "center", fontSize: 54 }}>{ico}</div>
              <div>
                <div style={{ fontSize: 40 }}>{t}</div>
                <div style={{ fontSize: 27, opacity: 0.65, marginTop: 6 }}>{d}</div>
              </div>
            </div>
          );
        })}
      </div>
    </AbsoluteFill>
  );
};

// ================================================================== instalación

const URL = "davidcevallos.me/tv";

/** Gestor de descargas genérico (la app real se llama Downloader; aquí no se imita su marca). */
const DownloaderScene: React.FC<SceneProps> = ({ f, keys }) => {
  const typingStart = s(1.6);
  const text = typed(URL, f, typingStart, 3);
  const go = hit(keys, f, "OK", s(4.5));
  const progress = interpolate(f, [s(6.2), s(12)], [0, 1], { extrapolateLeft: "clamp", extrapolateRight: "clamp" });
  const kbOpen = f >= s(1.2) && !go;
  const sidebar = ["Inicio", "Navegador", "Archivos", "Favoritos", "Ajustes"];
  return (
    <AbsoluteFill style={{ background: "#16181d" }}>
      <div style={{ position: "absolute", left: 0, top: 0, bottom: 0, width: 190, background: "#0f1114", padding: "28px 0" }}>
        <div style={{ padding: "0 24px 22px", fontSize: 18, fontWeight: 500 }}>Downloader</div>
        {sidebar.map((it, i) => (
          <div key={it} style={{ padding: "11px 24px", fontSize: 15, background: i === 0 ? "rgba(255,255,255,.08)" : "transparent", opacity: i === 0 ? 1 : 0.6 }}>{it}</div>
        ))}
      </div>
      <div style={{ position: "absolute", left: 230, right: 40, top: 60 }}>
        <div style={{ fontSize: 17, opacity: 0.8 }}>Escribe la URL o el código de búsqueda que quieres descargar:</div>
        <div style={{ display: "flex", gap: 12, marginTop: 16 }}>
          <div style={{ flex: 1, height: 46, borderRadius: 6, background: "#fff", color: "#111", fontSize: 19, padding: "0 14px", display: "flex", alignItems: "center", outline: !go && f >= s(0.8) ? "3px solid #8ab4f8" : "none" }}>
            {text || <span style={{ color: "#888" }}>https://</span>}
            {kbOpen && f % 30 < 15 && <span style={{ width: 2, height: 22, background: "#111", marginLeft: 1 }} />}
          </div>
          <div style={{ width: 90, height: 46, borderRadius: 6, background: go ? "#8ab4f8" : "#3a3d44", display: "grid", placeItems: "center", fontSize: 17, fontWeight: 500 }}>Ir</div>
        </div>
        {go && f < s(6.2) && <div style={{ marginTop: 40, fontSize: 18, opacity: 0.8 }}>Conectando con el servidor…</div>}
        {f >= s(6.2) && (
          <div style={{ marginTop: 40, background: "#22252c", borderRadius: 10, padding: 22 }}>
            <div style={{ fontSize: 18 }}>{progress < 1 ? "Descargando archivo…" : "Descarga completa"}</div>
            <div style={{ fontSize: 14, opacity: 0.6, marginTop: 4 }}>david-launcher-tv.apk</div>
            <div style={{ height: 8, background: "#3a3d44", borderRadius: 4, marginTop: 18 }}>
              <div style={{ width: `${progress * 100}%`, height: "100%", background: "#8ab4f8", borderRadius: 4 }} />
            </div>
            <div style={{ fontSize: 14, opacity: 0.6, marginTop: 8 }}>{(progress * 4.8).toFixed(1)} MB de 4.8 MB · {Math.round(progress * 100)} %</div>
          </div>
        )}
      </div>
      {kbOpen && f >= s(1.2) && <Keyboard />}
    </AbsoluteFill>
  );
};

const Keyboard: React.FC = () => {
  const rows = ["1234567890", "qwertyuiop", "asdfghjklñ", "zxcvbnm.-/"];
  return (
    <div style={{ position: "absolute", left: 0, right: 0, bottom: 0, height: 210, background: "#202124", padding: "16px 120px" }}>
      {rows.map((r) => (
        <div key={r} style={{ display: "flex", gap: 6, justifyContent: "center", marginBottom: 6 }}>
          {r.split("").map((c) => (
            <div key={c} style={{ width: 52, height: 38, borderRadius: 6, background: "#3c4043", display: "grid", placeItems: "center", fontSize: 17 }}>{c}</div>
          ))}
        </div>
      ))}
    </div>
  );
};

const UnknownSources: React.FC<SceneProps> = ({ f, keys }) => {
  const inSettings = hit(keys, f, "OK", 0, s(3));
  const toggled = hit(keys, f, "OK", s(3));
  const back = hit(keys, f, "BACK");
  const bg = <AbsoluteFill style={{ background: "#16181d" }} />;
  if (back) {
    return (
      <AbsoluteFill>
        {bg}
        <Dialog title="Instalar david-launcher-tv.apk" buttons={["Cancelar", "Instalar"]} focusBtn={1} opacity={fade(f, s(5.6), s(6))}>
          <div style={{ fontSize: 15, opacity: 0.8 }}>Downloader ya puede instalar apps. Volviendo al instalador…</div>
        </Dialog>
      </AbsoluteFill>
    );
  }
  if (!inSettings) {
    return (
      <AbsoluteFill>
        {bg}
        <Dialog title="Instalación bloqueada" buttons={["Cancelar", "Configuración"]} focusBtn={1} opacity={fade(f, 0, 10)}>
          <div style={{ fontSize: 15, opacity: 0.8, lineHeight: 1.5 }}>Por seguridad, tu TV no puede instalar apps desconocidas de esta fuente.</div>
        </Dialog>
      </AbsoluteFill>
    );
  }
  return (
    <AbsoluteFill>
      {bg}
      <div style={{ position: "absolute", right: 0, top: 0, bottom: 0, width: 400, background: "#202124", padding: "40px 32px" }}>
        <div style={{ fontSize: 13, opacity: 0.6 }}>Apps › Seguridad y restricciones</div>
        <div style={{ fontSize: 24, marginTop: 8 }}>Instalar apps desconocidas</div>
        <div style={{ marginTop: 26 }}>
          {["Downloader", "Navegador", "Archivos"].map((n, i) => (
            <div key={n} style={{ display: "flex", justifyContent: "space-between", alignItems: "center", padding: "12px 14px", borderRadius: 8, background: i === 0 ? "#e8eaed" : "transparent", color: i === 0 ? "#111" : "#e8eaed", fontSize: 17 }}>
              <span>{n}</span>
              <span style={{ width: 38, height: 20, borderRadius: 99, background: i === 0 && toggled ? "#1a73e8" : "#5f6368", position: "relative" }}>
                <span style={{ position: "absolute", top: 2, left: i === 0 && toggled ? 20 : 2, width: 16, height: 16, borderRadius: 99, background: "#fff" }} />
              </span>
            </div>
          ))}
        </div>
        <div style={{ fontSize: 13, opacity: 0.6, marginTop: 18 }}>{toggled ? "Permitido para Downloader" : "No permitido"}</div>
      </div>
    </AbsoluteFill>
  );
};

const Installer: React.FC<SceneProps> = ({ f, keys }) => {
  const started = hit(keys, f, "OK", 0, s(3));
  const done = f >= s(5);
  const onOpen = hit(keys, f, "DOWN", s(5));
  const opened = hit(keys, f, "OK", s(6));
  const spin = (f * 12) % 360;
  if (opened) {
    const a = fade(f, s(7.3), s(7.9));
    return (
      <AbsoluteFill>
        <Wallpaper index={DEFAULT_WALL} f={f} />
        <AbsoluteFill style={{ background: "rgba(0,0,0,.6)", display: "grid", placeItems: "center", opacity: a }}>
          <div style={{ textAlign: "center" }}>
            <div style={{ fontSize: 60, fontWeight: 300 }}>Bienvenido</div>
            <div style={{ width: 120 * a, height: 3, background: "#fff", margin: "18px auto 0" }} />
          </div>
        </AbsoluteFill>
      </AbsoluteFill>
    );
  }
  return (
    <AbsoluteFill style={{ background: "#202124" }}>
      <div style={{ position: "absolute", left: 80, top: 150, width: 330, textAlign: "center" }}>
        <div style={{ width: 120, height: 120, margin: "0 auto", borderRadius: 28, background: "linear-gradient(135deg,#0B1220,#1B2A4A 50%,#2E1A47)", display: "grid", placeItems: "center", fontSize: 54, fontWeight: 300 }}>D</div>
        <div style={{ fontSize: 26, marginTop: 20 }}>David Launcher TV</div>
      </div>
      <div style={{ position: "absolute", left: 480, top: 150, right: 80 }}>
        {!started && <div style={{ fontSize: 22 }}>¿Quieres instalar esta aplicación?</div>}
        {started && !done && (
          <div style={{ display: "flex", alignItems: "center", gap: 14, fontSize: 22 }}>
            <svg width={26} height={26} viewBox="0 0 24 24" style={{ transform: `rotate(${spin}deg)` }}>
              <circle cx="12" cy="12" r="9" fill="none" stroke="#8ab4f8" strokeWidth={3} strokeDasharray="40 20" />
            </svg>
            Instalando…
          </div>
        )}
        {done && <div style={{ fontSize: 22 }}>✓ Se instaló la app.</div>}
        <div style={{ marginTop: 34, width: 260 }}>
          {!done ? (
            <>
              <ListItem label="Instalar" focus={!started} />
              <ListItem label="Cancelar" focus={false} />
            </>
          ) : (
            <>
              <ListItem label="Listo" focus={!onOpen} />
              <ListItem label="Abrir" focus={onOpen} />
            </>
          )}
        </div>
      </div>
    </AbsoluteFill>
  );
};

// ================================================================== guía de primer arranque

type Step = { title: string; body: string; rows: [string, string, boolean?][] };

const steps = (name: string): Step[] => [
  {
    title: "Bienvenido a David Launcher TV",
    body: `Tu pantalla de inicio limpia y rápida para Android TV.\n\nSaludo actual: «${name ? `Bienvenido, ${name}` : "Bienvenido"}».\nPuedes personalizar tu nombre ahora o cambiarlo cuando quieras en Personalizar.`,
    rows: [["Escribir mi nombre en el saludo", name || "Opcional"], ["Siguiente", "▶", true], ["Omitir guía", "OK"]],
  },
  {
    title: "Tus apps favoritas en el inicio",
    body: "Detectamos 7 aplicaciones instaladas para tu dock.\n\nPuedes añadir, quitar o reordenar cualquier app usando únicamente las flechas y OK del control.",
    rows: [["Configurar apps del inicio ahora", "OK"], ["Siguiente", "▶", true], ["Anterior", "◀"]],
  },
  {
    title: "Controles esenciales del D-pad",
    body: "• ▲ desde la primera fila: oculta el menú para disfrutar tu fondo, reloj grande y música.\n• ◀ sobre la primera app: muestra el botón Editar.\n• Mantener OK sobre una app: mover, cambiar de sección o quitar.\n• Botón Fondos (abajo): degradados, fotos y videos propios.",
    rows: [["Siguiente", "▶", true], ["Anterior", "◀"]],
  },
  {
    title: "Fondos propios y control desde iPhone o Android",
    body: "Sube tus fotos y videos cortos directamente desde el navegador de tu iPhone o Android escaneando un código QR — sin instalar nada ni usar computador.\n\nTambién puedes activar el Control Web para iPhone desde Personalizar.",
    rows: [["Subir mi primer fondo ahora (QR)", "OK"], ["Siguiente", "▶", true], ["Anterior", "◀"]],
  },
  {
    title: "Establecer como inicio predeterminado",
    body: "Para que el botón Home del control abra siempre David Launcher TV, configúralo como aplicación de inicio predeterminada.\n\nSi tu TV (como algunos TCL) oculta la opción, te mostraremos la guía paso a paso y la alternativa por ADB.",
    rows: [["Configurar inicio predeterminado", "OK"], ["Empezar a usar David Launcher TV", "✓", true], ["Anterior", "◀"]],
  },
];

// Momentos clave de la guía (segundos locales)
const OB = { nameUp: 1.6, nameOk: 2.6, typeAt: 3.3, kbBack: 5.2, toBtns: 5.8, toSave: 6.4, save: 7.2, n1: 9, n2: 14, n3: 20, n4: 25.5, up5: 28, ok5: 29, guideBack: 37.5, finish: 39 };

const onboardingKeys: KeyEv[] = [
  at(OB.nameUp, "UP"), at(OB.nameOk, "OK"), at(OB.kbBack, "BACK"), at(OB.toBtns, "DOWN"), at(OB.toSave, "RIGHT"), at(OB.save, "OK"),
  at(OB.n1, "OK"), at(OB.n2, "OK"), at(OB.n3, "OK"), at(OB.n4, "OK"), at(OB.up5, "UP"), at(OB.ok5, "OK"), at(OB.guideBack, "BACK"), at(OB.finish, "OK"),
];

const Onboarding: React.FC<SceneProps> = ({ f }) => {
  const sec = f / FPS;
  const step = sec < OB.n1 ? 0 : sec < OB.n2 ? 1 : sec < OB.n3 ? 2 : sec < OB.n4 ? 3 : 4;
  const name = sec >= OB.save ? "David" : "";
  const st = steps(name)[step];
  const nextIdx = st.rows.findIndex((r) => r[2]);
  let focus = nextIdx;
  if (step === 0 && sec >= OB.nameUp && sec < OB.save) focus = 0;
  if (step === 4 && sec >= OB.up5) focus = 0;
  if (step === 4 && sec >= OB.guideBack) focus = nextIdx;
  const dialogOpen = sec >= OB.nameOk && sec < OB.save;
  const guideOpen = sec >= OB.ok5 && sec < OB.guideBack;
  const out = fade(f, s(OB.finish + 0.3), s(OB.finish + 1));

  return (
    <AbsoluteFill style={{ opacity: 1 - out }}>
      <Wallpaper index={DEFAULT_WALL} f={f} />
      <Scrim />
      <div
        style={{
          position: "absolute",
          left: 72,
          right: 72,
          top: 44,
          bottom: 44,
          padding: 36,
          borderRadius: 28,
          border: "1px solid rgba(255,255,255,.25)",
          background: "linear-gradient(180deg, rgba(11,16,32,.85), rgba(6,9,20,.93))",
          display: "flex",
          flexDirection: "column",
        }}
      >
        <div style={{ color: BLUE, fontSize: 14, fontWeight: 700, letterSpacing: 2.2 }}>PASO {step + 1} DE 5</div>
        <div style={{ fontSize: 34, fontWeight: 300, marginTop: 8 }}>{st.title}</div>
        <div style={{ fontSize: 18, marginTop: 16, flex: 1, whiteSpace: "pre-line", lineHeight: 1.5, opacity: 0.9 }}>{st.body}</div>
        <div>
          {st.rows.map(([label, value, accent], i) => (
            <Row key={label} label={label} value={value} valueColor={accent ? ACCENT : undefined} focus={i === focus ? 1 : 0} />
          ))}
        </div>
      </div>

      {dialogOpen && (
        <>
          <Dialog title="¿Cómo te llamas?" buttons={["Cancelar", "Guardar"]} focusBtn={sec >= OB.toSave ? 1 : sec >= OB.toBtns ? 0 : -1} opacity={fade(f, s(OB.nameOk), s(OB.nameOk) + 8)}>
            <div style={{ borderBottom: "2px solid #8ab4f8", padding: "6px 2px", fontSize: 18 }}>
              {typed("David", f, s(OB.typeAt), 5) || <span style={{ opacity: 0.4 }}>Déjalo vacío para saludar sin nombre</span>}
            </div>
          </Dialog>
          {sec >= OB.nameOk + 0.3 && sec < OB.kbBack && <Keyboard />}
        </>
      )}
      {guideOpen && <DefaultLauncherGuide f={f - s(OB.ok5)} />}
    </AbsoluteFill>
  );
};

const DefaultLauncherGuide: React.FC<{ f: number }> = ({ f }) => (
  <AbsoluteFill style={{ background: "#0b1020", opacity: fade(f, 0, 8), padding: "34px 48px" }}>
    <div style={{ fontSize: 30, fontWeight: 300 }}>Launcher predeterminado</div>
    <div style={{ color: AMBER, fontSize: 15, marginTop: 6 }}>Sin inicio fijo todavía — pulsa el botón Home y elige Siempre</div>
    <div style={{ display: "flex", gap: 28, marginTop: 20 }}>
      <div style={{ flex: 1.1, fontSize: 13.5, lineHeight: 1.45, whiteSpace: "pre-line", opacity: 0.9 }}>
        {"Opción 1 (rápida):\nPulsa el botón Home del control. Si aparece el selector, elige David Launcher TV → Siempre.\n\nOpción 2 (Ajustes del TV):\nPulsa «Abrir ajustes de inicio» o entra a Ajustes → Apps → Aplicaciones predeterminadas → Aplicación de inicio.\n\nOpción 3 (TVs TCL / Google TV que ocultan la opción):\nUsa los comandos ADB de la derecha desde un computador en el mismo Wi-Fi. No requiere root y es 100 % reversible."}
        <div style={{ marginTop: 16 }}>
          <Row label="Abrir ajustes de inicio" focus={1} />
          <Row label="Abrir ajustes del TV" focus={0} />
          <Row label="Volver" focus={0} />
        </div>
      </div>
      <Glass r={16} style={{ flex: 1, padding: 18, background: "rgba(255,255,255,.07)" }}>
        <div style={{ fontSize: 15, fontWeight: 500 }}>Alternativa por ADB (TCL y TVs bloqueados)</div>
        <div style={{ fontFamily: "'DejaVu Sans Mono', monospace", fontSize: 11.5, background: "rgba(0,0,0,.45)", borderRadius: 8, padding: 12, marginTop: 10, lineHeight: 1.6 }}>
          adb connect IP_DEL_TV:5555
          <br />
          adb shell cmd package set-home-activity \
          <br />
          &nbsp;&nbsp;dev.davidcevallos.launchertv/.MainActivity
        </div>
        <div style={{ display: "flex", alignItems: "center", gap: 14, marginTop: 16 }}>
          <FakeQr size={92} seed={7} />
          <div style={{ fontSize: 13, opacity: 0.8 }}>Escanea para ver la guía completa</div>
        </div>
      </Glass>
    </div>
  </AbsoluteFill>
);

const HomeChooser: React.FC<SceneProps> = ({ f, keys }) => {
  const shown = hit(keys, f, "HOME");
  const sel = hit(keys, f, "DOWN") ? 1 : 0;
  const picked = hit(keys, f, "OK", 0, s(4.5));
  const always = hit(keys, f, "RIGHT");
  const done = hit(keys, f, "OK", s(4.5));
  if (done) {
    return (
      <AbsoluteFill style={{ opacity: fade(f, s(5.1), s(5.7)) }}>
        <Wallpaper index={DEFAULT_WALL} f={f} />
        <Scrim />
        <Header greeting={GREETING} />
      </AbsoluteFill>
    );
  }
  return (
    <AbsoluteFill>
      <AbsoluteFill style={{ background: "#1a1c22" }} />
      {shown && (
        <Dialog title="Selecciona una app de inicio" width={420} buttons={picked ? ["Solo una vez", "Siempre"] : []} focusBtn={picked ? (always ? 1 : 0) : -1} opacity={fade(f, s(1), s(1.3))}>
          <ListItem label="Inicio de Google TV" focus={!picked && sel === 0} />
          <div style={{ padding: "11px 14px", borderRadius: 6, fontSize: 17, background: !picked && sel === 1 ? "#e8eaed" : picked ? "rgba(138,180,248,.18)" : "transparent", color: !picked && sel === 1 ? "#111" : "#e8eaed" }}>
            David Launcher TV {picked ? "✓" : ""}
          </div>
        </Dialog>
      )}
    </AbsoluteFill>
  );
};

// ================================================================== pantalla de inicio

type HomeState = {
  row: number; // 0 = primera sección, 1 = Sistema
  col: number;
  menu: number; // 1 = visible, 0 = oculto (suave)
  wall: number;
  order?: number[];
  lifted?: number; // índice de la app en modo mover
  edit?: number; // 0..1, tarjeta Editar visible
  hint?: string;
  hintT?: number;
  appsFocusCol?: number;
};

const SYSTEM = [
  { label: "Apps", icon: ICON.grid },
  { label: "Fondos", icon: ICON.wall },
  { label: "Ajustes", icon: ICON.gear },
];

const HomeView: React.FC<{ f: number; st: HomeState }> = ({ f, st }) => {
  const order = st.order ?? APPS.map((_, i) => i);
  const rowOffset = st.row; // suave
  const editW = (st.edit ?? 0) * (TILE_W + 24);
  return (
    <AbsoluteFill>
      <Wallpaper index={st.wall} f={f} />
      <Scrim opacity={0.35 + 0.65 * st.menu} />
      <Header greeting={GREETING} opacity={st.menu} />
      {/* vista "solo fondo": reloj grande centrado */}
      <AbsoluteFill style={{ opacity: 1 - st.menu, display: "grid", placeItems: "center" }}>
        <div style={{ textAlign: "center", transform: `translateY(${-30 + st.menu * 20}px)` }}>
          <div style={{ fontSize: 130, fontWeight: 300, lineHeight: 1, letterSpacing: -3 }}>20:30</div>
          <div style={{ fontSize: 24, marginTop: 8, opacity: 0.9 }}>martes, 15 de diciembre · {GREETING}</div>
          <WeatherCard big style={{ margin: "22px auto 0" }} />
        </div>
      </AbsoluteFill>
      {st.hintT !== undefined && st.hintT > 0 && (
        <div style={{ position: "absolute", bottom: 34, width: "100%", textAlign: "center", fontSize: 16, opacity: 0.8 * st.hintT }}>Pulsa cualquier botón para abrir el menú</div>
      )}
      {/* menú: una fila por sección; el scroll muestra una a la vez */}
      <div style={{ position: "absolute", left: 0, right: 0, bottom: 20, height: 190, overflow: "hidden", opacity: st.menu, transform: `translateY(${(1 - st.menu) * 60}px)` }}>
        <div style={{ transform: `translateY(${-rowOffset * 190}px)` }}>
          <div style={{ height: 190, padding: "18px 64px 0" }}>
            <div style={{ fontSize: 15, letterSpacing: 1.5, opacity: 0.75, marginBottom: 14, fontWeight: 500 }}>INICIO</div>
            <div style={{ position: "relative", height: 130 }}>
              {(st.edit ?? 0) > 0.01 && (
                <div style={{ position: "absolute", left: 0, top: 0, opacity: st.edit }}>
                  <div style={{ width: TILE_W, textAlign: "center" }}>
                    <div style={{ position: "relative", width: TILE_W, height: 84, borderRadius: 16, background: "rgba(255,255,255,.16)", display: "grid", placeItems: "center", transform: `scale(${1 + 0.08 * Math.max(0, -st.col)})` }}>
                      <svg width={34} height={34} viewBox="0 0 24 24">{ICON.edit}</svg>
                      <div style={{ position: "absolute", inset: -1, borderRadius: 17, border: `2.5px solid ${ACCENT}`, opacity: Math.max(0, -st.col) }} />
                    </div>
                    <div style={{ marginTop: 14, fontSize: 16 }}>Editar</div>
                  </div>
                </div>
              )}
              {order.map((appIdx, pos) => {
                const a = APPS[appIdx];
                const lifted = st.lifted === appIdx;
                const focus = st.row < 0.5 && !lifted ? Math.max(0, 1 - Math.abs(st.col - pos)) * Math.max(0, 1 - st.row * 2) : 0;
                return (
                  <div key={a.name} style={{ position: "absolute", top: 0, left: editW + pos * (TILE_W + 24), transition: "none", zIndex: lifted ? 5 : focus > 0.5 ? 4 : 1 }}>
                    <AppTile {...a} focus={focus} lifted={lifted} />
                  </div>
                );
              })}
            </div>
          </div>
          <div style={{ height: 190, padding: "26px 64px 0" }}>
            <div style={{ fontSize: 15, letterSpacing: 1.5, opacity: 0.75, marginBottom: 18, fontWeight: 500 }}>SISTEMA</div>
            <div style={{ display: "flex", gap: 28 }}>
              {SYSTEM.map((b, i) => (
                <RoundButton key={b.label} label={b.label} icon={b.icon} focus={st.row > 0.5 ? Math.max(0, 1 - Math.abs((st.appsFocusCol ?? 0) - i)) * Math.max(0, st.row * 2 - 1) : 0} />
              ))}
            </div>
          </div>
        </div>
      </div>
      {st.hint && (
        <div style={{ position: "absolute", bottom: 232, left: "50%", transform: "translateX(-50%)", padding: "10px 22px", borderRadius: 999, background: "rgba(0,0,0,.6)", fontSize: 15, whiteSpace: "pre" }}>{st.hint}</div>
      )}
    </AbsoluteFill>
  );
};

const homeTourKeys: KeyEv[] = [at(2, "RIGHT"), at(3, "RIGHT"), at(4, "RIGHT"), at(5.5, "LEFT"), at(6.2, "LEFT"), at(6.9, "LEFT"), at(8.5, "DOWN"), at(11, "UP")];
const HomeTour: React.FC<SceneProps> = ({ f, keys }) => {
  const col = track(keys, f, (v, k) => (k === "RIGHT" ? v + 1 : k === "LEFT" ? Math.max(0, v - 1) : v)).smooth;
  const row = track(keys, f, (v, k) => (k === "DOWN" ? 1 : k === "UP" ? 0 : v)).smooth;
  return <HomeView f={f} st={{ row, col, menu: 1, wall: DEFAULT_WALL }} />;
};

const hideKeys: KeyEv[] = [at(1.5, "UP"), at(7.5, "DOWN")];
const HideMenu: React.FC<SceneProps> = ({ f, keys }) => {
  const menu = track(keys, f, (v, k) => (k === "UP" ? 0 : k === "DOWN" ? 1 : v), 1).smooth;
  const hintT = interpolate(f, [s(2), s(2.5), s(5.5), s(6.2)], [0, 1, 1, 0], { extrapolateLeft: "clamp", extrapolateRight: "clamp" });
  return <HomeView f={f + s(14)} st={{ row: 0, col: 0, menu, wall: DEFAULT_WALL, hintT }} />;
};

const moveKeys: KeyEv[] = [at(1, "LEFT"), at(3, "RIGHT"), at(4.5, "OK_LONG"), at(6.8, "OK"), at(8.3, "RIGHT"), at(9.3, "RIGHT"), at(11.3, "OK")];
const EditMove: React.FC<SceneProps> = ({ f, keys }) => {
  const sec = f / FPS;
  const editShown = interpolate(f, [s(1), s(1.3), s(3), s(3.4)], [0, 1, 1, 0], { extrapolateLeft: "clamp", extrapolateRight: "clamp" });
  const colEdit = track(keys.filter(([a]) => a < s(4)), f, (v, k) => (k === "LEFT" ? -1 : k === "RIGHT" ? 0 : v)).smooth;
  const moves = track(keys, f, (v, k, i) => (k === "RIGHT" && keys[i][0] >= s(8) && keys[i][0] < s(11) ? v + 1 : v)).value;
  const order = [0, 1, 2, 3, 4, 5, 6];
  for (let m = 0; m < moves; m++) [order[m], order[m + 1]] = [order[m + 1], order[m]];
  const moving = sec >= 6.8 && sec < 11.3;
  const dialog = sec >= 4.5 && sec < 6.8;
  const col = sec < 4 ? colEdit : sec >= 11.3 ? moves : 0;
  return (
    <AbsoluteFill>
      <HomeView
        f={f + s(23)}
        st={{
          row: 0,
          col: moving ? 99 : col,
          menu: 1,
          wall: DEFAULT_WALL,
          order,
          lifted: moving ? 0 : undefined,
          edit: editShown,
          hint: moving ? "Moviendo YouTube   ◀ ▶ mover   ▲ ▼ cambiar de sección   OK listo   MENÚ quitar" : undefined,
        }}
      />
      {dialog && (
        <Dialog title="YouTube" opacity={fade(f, s(4.5), s(4.5) + 6)} width={380}>
          {["Mover / Reordenar", "Quitar del inicio", "Configurar apps del inicio", "Cancelar"].map((o, i) => (
            <ListItem key={o} label={o} focus={i === 0} />
          ))}
        </Dialog>
      )}
    </AbsoluteFill>
  );
};

const ALL_APPS = [...APPS.map((a) => a.name), "Downloader", "Navegador", "Play Store", "Archivos", "TV en vivo"];
const appsKeys: KeyEv[] = [at(1, "DOWN"), at(2.2, "OK"), at(3.8, "RIGHT"), at(4.5, "RIGHT"), at(5.3, "DOWN"), at(7.6, "BACK")];
const AllApps: React.FC<SceneProps> = ({ f, keys }) => {
  const open = hit(keys, f, "OK") && !hit(keys, f, "BACK");
  const row = track(keys, f, (v, k) => (k === "DOWN" && !hit(keys, f, "OK") ? 1 : v)).smooth;
  const gx = track(keys, f, (v, k, i) => (k === "RIGHT" ? v + 1 : v)).value;
  const gy = hit(keys, f, "DOWN", s(5)) ? 1 : 0;
  if (!open) return <HomeView f={f + s(37)} st={{ row: hit(keys, f, "BACK") ? 1 : row, col: 0, menu: 1, wall: DEFAULT_WALL, order: [1, 2, 0, 3, 4, 5, 6], appsFocusCol: 0 }} />;
  const cols = 5;
  return (
    <AbsoluteFill style={{ opacity: fade(f, s(2.2), s(2.2) + 6) }}>
      <Wallpaper index={DEFAULT_WALL} f={f} dim={0.55} />
      <div style={{ position: "absolute", left: 64, top: 40, right: 64 }}>
        <div style={{ fontSize: 30, fontWeight: 300 }}>Apps</div>
        <div style={{ fontSize: 14, opacity: 0.7, marginTop: 4 }}>Mantén OK sobre una app para fijarla o quitarla de inicio · la marca verde indica que está en inicio</div>
        <div style={{ display: "grid", gridTemplateColumns: `repeat(${cols}, 150px)`, gap: "30px 24px", marginTop: 30 }}>
          {ALL_APPS.map((n, i) => {
            const base = APPS.find((a) => a.name === n) ?? { c1: "#202634", c2: "#36405a" };
            const focus = i === gy * cols + gx ? 1 : 0;
            return <AppTile key={n} name={n} c1={base.c1} c2={base.c2} focus={focus} check={i < APPS.length} />;
          })}
        </div>
      </div>
    </AbsoluteFill>
  );
};

// ================================================================== fondos

const WALL_ITEMS = ["Automático", ...WALLPAPERS.map((w) => w.name)];
const wallKeys: KeyEv[] = [at(0.6, "RIGHT"), at(1.6, "OK"), at(3.2, "RIGHT"), at(5, "RIGHT"), at(6.8, "RIGHT"), at(8.8, "OK"), at(11, "BACK"), at(12.2, "UP"), at(12.7, "UP"), at(15.2, "DOWN")];
const Wallpapers: React.FC<SceneProps> = ({ f, keys }) => {
  const sec = f / FPS;
  const open = sec >= 1.6 && sec < 11;
  const sel = track(keys.filter(([a]) => a > s(2) && a < s(8.5)), f, (v, k) => (k === "RIGHT" ? v + 1 : v)).smooth;
  const applied = sec >= 8.8;
  const wallIdx = applied ? 2 : DEFAULT_WALL; // Aurora
  if (!open) {
    const row = sec < 11 ? 1 : track(keys.filter(([a]) => a > s(11)), f, (v, k) => (k === "UP" ? Math.max(0, v - 1) : k === "DOWN" ? v + 1 : v), 1).smooth;
    const menu = sec < 12.7 ? 1 : track(keys.filter(([a]) => a >= s(12.7)), f, (v, k) => (k === "UP" ? 0 : k === "DOWN" ? 1 : v), 1).smooth;
    const col = sec < 0.6 ? 0 : 1;
    return <HomeView f={f + s(50)} st={{ row: Math.min(1, row), col: 0, menu, wall: wallIdx, order: [1, 2, 0, 3, 4, 5, 6], appsFocusCol: track(keys, Math.min(f, s(1)), (v, k) => (k === "RIGHT" ? 1 : v)).smooth * col }} />;
  }
  const preview = Math.max(0, Math.round(sel) - 1);
  const toast = interpolate(f, [s(8.8), s(9.1), s(10.4), s(10.8)], [0, 1, 1, 0], { extrapolateLeft: "clamp", extrapolateRight: "clamp" });
  return (
    <AbsoluteFill>
      <Wallpaper index={Math.round(sel) === 0 ? DEFAULT_WALL : preview} f={f} />
      <AbsoluteFill style={{ background: "linear-gradient(0deg, rgba(0,0,0,.92) 0%, rgba(0,0,0,.2) 55%, rgba(0,0,0,.35) 100%)" }} />
      <div style={{ position: "absolute", left: 64, top: 40 }}>
        <div style={{ fontSize: 30, fontWeight: 300 }}>Fondos</div>
        <div style={{ fontSize: 14, opacity: 0.75, marginTop: 4 }}>OK aplica el fondo · OK largo sobre un fondo propio para renombrar o borrar</div>
      </div>
      <div style={{ position: "absolute", left: 64, bottom: 46, display: "flex", gap: 20 }}>
        {[...WALL_ITEMS, "Subir fondo", "Restablecer"].map((n, i) => {
          const focus = Math.max(0, 1 - Math.abs(sel - i));
          const isWall = i >= 1 && i <= WALLPAPERS.length;
          const C = isWall ? WALLPAPERS[i - 1].C : null;
          return (
            <div key={n} style={{ width: 128, textAlign: "center" }}>
              <div style={{ position: "relative", width: 128, height: 72, borderRadius: 14, overflow: "hidden", transform: `scale(${1 + 0.1 * focus})`, background: "rgba(255,255,255,.14)", display: "grid", placeItems: "center", fontSize: 13 }}>
                {C ? <C f={0} /> : i === 0 ? "AUTO" : "+"}
                {applied && i === 3 && <div style={{ position: "absolute", top: 6, right: 6, width: 18, height: 18, borderRadius: 99, background: "#34D399", fontSize: 11, display: "grid", placeItems: "center" }}>✓</div>}
                <div style={{ position: "absolute", inset: 0, borderRadius: 14, border: `2.5px solid ${ACCENT}`, opacity: focus }} />
              </div>
              <div style={{ fontSize: 13, marginTop: 10, opacity: 0.6 + 0.4 * focus }}>{n}</div>
              <div style={{ fontSize: 10.5, opacity: 0.5 * focus }}>{i === 0 ? "Un fondo distinto cada día" : isWall ? "Degradado integrado" : ""}</div>
            </div>
          );
        })}
      </div>
      <Toast text="Fondo aplicado: Aurora" t={toast} />
    </AbsoluteFill>
  );
};

const UploadWallpaper: React.FC<SceneProps> = ({ f }) => {
  const sec = f / FPS;
  const phoneIn = fade(f, s(2.5), s(3.5));
  const status = sec < 6 ? "Esperando conexión en red local…" : sec < 8 ? "Celular conectado · recibiendo «playa.jpg»" : sec < 9.5 ? "Procesando archivo…" : "✓ Fondo guardado: playa.jpg";
  const up = interpolate(f, [s(6), s(8)], [0, 1], { extrapolateLeft: "clamp", extrapolateRight: "clamp" });
  return (
    <AbsoluteFill>
      <Wallpaper index={2} f={f} dim={0.6} />
      <div style={{ position: "absolute", left: 64, top: 48, width: 430 }}>
        <div style={{ fontSize: 30, fontWeight: 300 }}>Subir fondo desde tu celular</div>
        <div style={{ fontSize: 15, lineHeight: 1.6, marginTop: 16, whiteSpace: "pre-line", opacity: 0.9 }}>
          {"1. Conecta tu iPhone o Android al mismo Wi-Fi que este TV.\n2. Escanea el QR con la cámara (o abre la dirección en tu navegador e ingresa el PIN).\n3. Sube fotos o videos cortos (máx. 30 s, 1080p). El servidor se apaga al cerrar esta pantalla."}
        </div>
        <div style={{ marginTop: 22, fontSize: 16, color: sec >= 9.5 ? "#34D399" : "#fff" }}>{status}</div>
        <div style={{ marginTop: 22 }}>
          <Row label="Generar nuevo PIN" focus={0} />
          <Row label="Elegir desde USB / archivos del TV" focus={0} />
          <Row label="Listo · Cerrar servidor" focus={1} />
        </div>
      </div>
      <div style={{ position: "absolute", left: 528, top: 70, textAlign: "center" }}>
        <FakeQr size={190} seed={11} />
        <div style={{ marginTop: 12, fontSize: 15 }}>http://192.168.1.50:8765</div>
        <div style={{ fontSize: 22, marginTop: 4, letterSpacing: 4 }}>PIN 4821</div>
      </div>
      {/* celular subiendo la foto */}
      <div style={{ position: "absolute", right: 14, bottom: -20, transform: `translateY(${(1 - phoneIn) * 300}px) scale(.56)`, transformOrigin: "bottom right", opacity: phoneIn }}>
        <div style={{ width: 300, height: 620, borderRadius: 52, padding: 12, background: "linear-gradient(160deg,#3a3f52,#11131b)" }}>
          <div style={{ width: "100%", height: "100%", borderRadius: 42, background: "#f2f2f7", color: "#111", padding: "60px 22px", boxSizing: "border-box" }}>
            <div style={{ fontSize: 22, fontWeight: 500 }}>Subir fondo</div>
            <div style={{ fontSize: 14, opacity: 0.6 }}>TV de la sala · conectado</div>
            <div style={{ marginTop: 22, height: 180, borderRadius: 16, overflow: "hidden", position: "relative" }}>
              <AbsoluteFill style={{ background: "linear-gradient(180deg,#7ec8f0,#f7d6a0 60%,#e0b070)" }} />
              <div style={{ position: "absolute", bottom: 0, left: 0, right: 0, height: 60, background: "#1d6fa3", opacity: 0.8 }} />
            </div>
            <div style={{ fontSize: 14, marginTop: 10 }}>playa.jpg · 2.1 MB</div>
            <div style={{ height: 8, background: "#d1d1d6", borderRadius: 4, marginTop: 14 }}>
              <div style={{ width: `${up * 100}%`, height: "100%", background: "#0a84ff", borderRadius: 4 }} />
            </div>
            <div style={{ marginTop: 18, height: 46, borderRadius: 14, background: "#0a84ff", color: "#fff", display: "grid", placeItems: "center", fontSize: 16 }}>{up >= 1 ? "Enviado ✓" : "Enviar al TV"}</div>
          </div>
        </div>
      </div>
    </AbsoluteFill>
  );
};

// ================================================================== personalizar

type CRow = { section?: string; label?: string; value?: string; color?: string; arrows?: boolean };
const COLORS = ["Blanco", "Azul", "Cian"];
const CUSTOM_ROWS: CRow[] = [
  { section: "RELOJ Y FECHA" },
  { label: "Fuente del reloj", value: "Ligera", arrows: true },
  { label: "Tamaño del reloj", value: "Mediano", arrows: true },
  { label: "Fuente de fecha y saludo", value: "Ligera", arrows: true },
  { label: "Formato de hora", value: "Según el TV", arrows: true },
  { section: "WIDGETS" },
  { label: "Reloj", value: "Sí", arrows: true },
  { label: "Fecha", value: "Sí", arrows: true },
  { label: "Saludo según la hora", value: "Sí", arrows: true },
  { label: "Tu nombre en el saludo", value: "David · OK para cambiarlo" },
  { label: "Clima en tiempo real", value: "Sí", arrows: true },
  { label: "Ciudad del clima", value: "Automática (por internet)", arrows: true },
  { label: "Unidades", value: "Celsius °C", arrows: true },
  { section: "REPRODUCTOR (música en segundo plano)" },
  { label: "Mostrar qué suena y sus controles", value: "Sí", arrows: true },
  { label: "Permiso para controlar la música", value: "Falta · OK para activarlo", color: AMBER },
  { section: "COLORES" },
  { label: "Color de acento", value: "Blanco", arrows: true },
  { label: "Color del reloj y la fecha", value: "Blanco", arrows: true },
  { label: "Estilo de las tarjetas de widgets", value: "Cristal claro", arrows: true },
  { section: "TAMAÑOS" },
  { label: "Zoom de toda la interfaz", value: "100 %", arrows: true },
  { label: "Tamaño de las tarjetas del menú", value: "100 %", arrows: true },
  { section: "MENÚ" },
  { label: "Configurar apps del inicio", value: "OK para elegir o quitar" },
  { label: "Secciones (Streaming, Música, Juegos…)", value: "OK para editar" },
  { label: "Organizar apps del inicio", value: "OK para empezar" },
  { section: "COMPORTAMIENTO" },
  { label: "Establecer como launcher predeterminado", value: "Activo ✓" },
  { label: "Control desde iPhone / navegador (PWA)", value: "Desactivado · OK" },
  { label: "Ocultar el menú solo", value: "Nunca", arrows: true },
  { label: "Al apagar el TV", value: "Cerrar apps y detener música", arrows: true },
  { label: "Buscar actualizaciones", value: "v0.7.0 · OK" },
];
const focusables = CUSTOM_ROWS.map((r, i) => (r.label ? i : -1)).filter((i) => i >= 0);
const ACCENT_ROW = CUSTOM_ROWS.findIndex((r) => r.label === "Color de acento");
const WEB_ROW = CUSTOM_ROWS.findIndex((r) => r.label?.startsWith("Control desde iPhone"));
const accentFocusIdx = focusables.indexOf(ACCENT_ROW);
const webFocusIdx = focusables.indexOf(WEB_ROW);

const customKeys: KeyEv[] = [
  at(0.8, "MENU"),
  ...many(2.2, 0.32, accentFocusIdx, "DOWN"),
  at(7.6, "RIGHT"),
  at(8.6, "RIGHT"),
  ...many(10.2, 0.3, webFocusIdx - accentFocusIdx, "DOWN"),
  at(15.4, "OK"),
];
const accentColor = (i: number) => ["#FFFFFF", "#4DA3FF", "#22D3EE"][i] ?? "#FFFFFF";

const Customize: React.FC<SceneProps> = ({ f, keys }) => {
  const sec = f / FPS;
  const open = sec >= 0.8;
  const fi = track(keys, f, (v, k) => (k === "DOWN" ? Math.min(focusables.length - 1, v + 1) : v));
  const colorIdx = track(keys, f, (v, k) => (k === "RIGHT" ? v + 1 : v)).value;
  const accent = accentColor(colorIdx);
  if (!open) return <HomeView f={f + s(66)} st={{ row: 0, col: 0, menu: 1, wall: 2, order: [1, 2, 0, 3, 4, 5, 6] }} />;
  const focusedRow = focusables[fi.value];
  // desplazamiento: mantiene la fila enfocada en la mitad de la lista
  const rowY = (i: number) => CUSTOM_ROWS.slice(0, i).reduce((h, r) => h + (r.section ? 42 : 52), 0);
  const lo = Math.floor(fi.smooth);
  const hi = Math.min(focusables.length - 1, Math.ceil(fi.smooth));
  const y = rowY(focusables[lo]) + (rowY(focusables[hi]) - rowY(focusables[lo])) * (fi.smooth - lo);
  const scroll = Math.max(0, y - 150);
  return (
    <AbsoluteFill style={{ opacity: fade(f, s(0.8), s(0.8) + 6) }}>
      <Wallpaper index={2} f={f} />
      <AbsoluteFill style={{ background: "rgba(5,8,18,.55)" }} />
      {/* vista previa en vivo, arriba */}
      <div style={{ position: "absolute", left: 64, top: 28 }}>
        <div style={{ fontSize: 44, fontWeight: 300, lineHeight: 1 }}>20:30</div>
        <div style={{ fontSize: 15, marginTop: 4, opacity: 0.9 }}>martes, 15 de diciembre · {GREETING}</div>
        <div style={{ display: "flex", gap: 12, marginTop: 14 }}>
          {[0, 1, 2].map((i) => (
            <div key={i} style={{ position: "relative", width: 96, height: 54, borderRadius: 11, background: `linear-gradient(135deg, ${APPS[i].c1}, ${APPS[i].c2})`, display: "grid", placeItems: "center", fontSize: 12 }}>
              {APPS[i].name}
              {i === 0 && <div style={{ position: "absolute", inset: -1, borderRadius: 12, border: `2.5px solid ${accent}` }} />}
            </div>
          ))}
        </div>
      </div>
      <div style={{ position: "absolute", right: 64, top: 30, textAlign: "right" }}>
        <div style={{ fontSize: 28, fontWeight: 300 }}>Personalizar</div>
        <div style={{ fontSize: 13, opacity: 0.7 }}>◀ ▶ cambia el valor · se ve al instante arriba</div>
      </div>
      <div style={{ position: "absolute", left: 64, right: 64, top: 160, bottom: 0, overflow: "hidden", maskImage: "linear-gradient(180deg, transparent 0, #000 24px, #000 85%, transparent)" }}>
        <div style={{ transform: `translateY(${-scroll}px)` }}>
          {CUSTOM_ROWS.map((r, i) =>
            r.section ? (
              <SectionLabel key={r.section}>{r.section}</SectionLabel>
            ) : (
              <Row
                key={r.label}
                label={r.label!}
                value={i === ACCENT_ROW ? COLORS[Math.min(colorIdx, 2)] : r.value}
                valueColor={i === ACCENT_ROW ? accent : r.color}
                arrows={r.arrows}
                focus={i === focusedRow ? 1 : 0}
              />
            ),
          )}
        </div>
      </div>
      {sec >= 15.4 && <WebRemote f={f - s(15.4)} />}
    </AbsoluteFill>
  );
};

const WebRemote: React.FC<{ f: number }> = ({ f }) => {
  const on = f >= s(1.6);
  const phoneIn = fade(f, s(3), s(4));
  return (
    <AbsoluteFill style={{ background: "#0b1020", opacity: fade(f, 0, 6), padding: "40px 60px" }}>
      <div style={{ fontSize: 30, fontWeight: 300 }}>Control desde iPhone / navegador</div>
      <div style={{ fontSize: 15, opacity: 0.8, marginTop: 8, width: 520, lineHeight: 1.5 }}>
        Escanea el QR con la cámara de tu iPhone (Safari) o Android. Toca Compartir → Agregar a pantalla de inicio para tener un control tipo app gratis, sin App Store.
      </div>
      <div style={{ marginTop: 22, width: 520 }}>
        <Row label="Servidor de Control Web (LAN)" value={on ? "Activo ✓" : "Apagado"} valueColor={on ? "#34D399" : undefined} focus={1} />
        <Row label="Control completo por ADB local" value={on ? "ADB local: activo ✓" : "OK"} focus={0} />
        <Row label="Permitir Inicio y abrir apps desde el iPhone" value="Sí" focus={0} />
      </div>
      {on && <div style={{ fontSize: 14, color: "#34D399", marginTop: 10, width: 520 }}>Control completo activo ✓ (flechas, volumen, teclado, apps y fondos)</div>}
      <div style={{ position: "absolute", left: 620, top: 70, textAlign: "center", opacity: on ? 1 : 0.25 }}>
        <FakeQr size={170} seed={23} />
        <div style={{ fontSize: 14, marginTop: 10 }}>http://192.168.1.50:8080</div>
      </div>
      <div style={{ position: "absolute", right: 40, bottom: -50, transform: `translateY(${(1 - phoneIn) * 300}px) scale(.6) rotate(-4deg)`, transformOrigin: "bottom right", opacity: phoneIn }}>
        <Phone f={f + 30} shadow={false} />
      </div>
    </AbsoluteFill>
  );
};

const Outro: React.FC<SceneProps> = ({ f }) => (
  <TitleCard f={f} kicker="DESCÁRGALO GRATIS" title="davidcevallos.me/tv" sub="Escríbelo en Downloader · código abierto en GitHub" foot="github.com/DavidCevallos15/david-launcher-tv" />
);

// ================================================================== línea de tiempo

export const SCENES: Scene[] = [
  { id: "intro", dur: s(5), tv: false, chapters: [[0, "Intro"]], captions: [], keys: [], C: Intro },
  { id: "req", dur: s(8), tv: false, chapters: [[0, "Qué necesitas"]], captions: [], keys: [], C: Requirements },
  {
    id: "downloader",
    dur: s(13.5),
    tv: true,
    chapters: [[0, "Descargar con Downloader"]],
    captions: [[0, "En el TV abre la app Downloader (gratis en Google Play)"], [1.4, "En el campo de dirección escribe: davidcevallos.me/tv"], [4.5, "Pulsa Ir: el atajo siempre apunta a la última versión"], [6.4, "Se descarga el APK del launcher (unos 5 MB)"]],
    keys: [at(0.8, "OK"), at(4.5, "OK")],
    C: DownloaderScene,
  },
  {
    id: "sources",
    dur: s(7.4),
    tv: true,
    chapters: [[0, "Permitir la instalación"]],
    captions: [[0, "La primera vez, Android bloquea la instalación: entra a Configuración"], [2, "Activa «Instalar apps desconocidas» solo para Downloader"], [5.2, "Vuelve con Atrás y sigue con la instalación"]],
    keys: [at(1.4, "OK"), at(3.6, "OK"), at(5.6, "BACK")],
    C: UnknownSources,
  },
  {
    id: "installer",
    dur: s(10.5),
    tv: true,
    chapters: [[0, "Instalar el APK"]],
    captions: [[0, "Elige Instalar"], [2, "Tarda unos segundos…"], [5, "Listo: ahora elige Abrir"], [8.4, "Primer arranque: aparece el saludo de bienvenida"]],
    keys: [at(1.4, "OK"), at(6, "DOWN"), at(7, "OK")],
    C: Installer,
  },
  {
    id: "onboarding",
    dur: s(40.5),
    tv: true,
    chapters: [[0, "Guía de primer arranque"], [OB.n4, "Launcher predeterminado"]],
    captions: [
      [0, "Se abre sola una guía de 5 pasos, 100 % con el control"],
      [OB.nameUp, "Paso 1: escribe tu nombre para el saludo (opcional)"],
      [OB.save + 0.4, "El saludo ya dice «Bienvenido, David». Siguiente…"],
      [OB.n1, "Paso 2: detecta tus apps de streaming y las pone en el inicio"],
      [OB.n2, "Paso 3: los atajos del D-pad que vas a usar siempre"],
      [OB.n3, "Paso 4: fondos propios y control desde el celular"],
      [OB.n4, "Paso 5: hacer que el botón Home abra el launcher"],
      [OB.ok5, "La guía muestra las 3 opciones, incluida la alternativa ADB para TCL"],
      [OB.guideBack, "Atrás y «Empezar a usar David Launcher TV»"],
    ],
    keys: onboardingKeys,
    C: Onboarding,
  },
  {
    id: "home-chooser",
    dur: s(6.4),
    tv: true,
    chapters: [[0, "Botón Home → Siempre"]],
    captions: [[0, "Pulsa Home en el control"], [1.4, "Si tu TV muestra el selector: David Launcher TV → Siempre"], [5, "Desde ahora el botón Home abre tu nuevo inicio"]],
    keys: [at(0.8, "HOME"), at(2.2, "DOWN"), at(3.2, "OK"), at(4.2, "RIGHT"), at(5, "OK")],
    C: HomeChooser,
  },
  {
    id: "home",
    dur: s(13),
    tv: true,
    chapters: [[0, "La pantalla de inicio"]],
    captions: [[0, "Reloj, fecha, saludo y clima arriba; tus apps abajo"], [2, "◀ ▶ recorre las apps de la sección"], [8.5, "▼ baja a Sistema: Apps, Fondos y Ajustes del TV"], [11, "▲ vuelve a tus apps"]],
    keys: homeTourKeys,
    C: HomeTour,
  },
  {
    id: "hide",
    dur: s(9),
    tv: true,
    chapters: [[0, "Ocultar el menú"]],
    captions: [[0, "▲ desde la primera fila oculta el menú"], [2, "Queda tu fondo con el reloj grande y el clima"], [7.5, "▼ o Atrás vuelve a abrir el menú"]],
    keys: hideKeys,
    C: HideMenu,
  },
  {
    id: "move",
    dur: s(13),
    tv: true,
    chapters: [[0, "Editar y reordenar apps"]],
    captions: [[0, "◀ sobre la primera app muestra el botón Editar"], [4.5, "Mantén OK sobre una app: Mover, Quitar o Configurar"], [6.8, "◀ ▶ la mueve, ▲ ▼ la cambia de sección"], [11.3, "OK la deja en su sitio"]],
    keys: moveKeys,
    C: EditMove,
  },
  {
    id: "apps",
    dur: s(9),
    tv: true,
    chapters: [[0, "Todas las apps"]],
    captions: [[0, "En Sistema → Apps están todas las apps instaladas"], [3.5, "La marca verde indica que la app está en el inicio"], [5.5, "Mantén OK sobre cualquiera para fijarla o quitarla"]],
    keys: appsKeys,
    C: AllApps,
  },
  {
    id: "walls",
    dur: s(16.5),
    tv: true,
    chapters: [[0, "Cambiar el fondo"]],
    captions: [[0, "Sistema → Fondos"], [3, "◀ ▶ previsualiza en vivo cada fondo"], [8.8, "OK lo aplica al instante"], [12.2, "Oculta el menú para disfrutarlo"]],
    keys: wallKeys,
    C: Wallpapers,
  },
  {
    id: "upload",
    dur: s(11),
    tv: true,
    chapters: [[0, "Subir tus fotos desde el celular"]],
    captions: [[0, "«Subir fondo» muestra un QR con un PIN de un solo uso"], [3, "Escanéalo con tu iPhone o Android en el mismo Wi-Fi"], [6, "Elige una foto o un video corto y envíalo"], [9.5, "Aparece en Fondos, sin cables ni computador"]],
    keys: [],
    C: UploadWallpaper,
  },
  {
    id: "customize",
    dur: s(24),
    tv: true,
    chapters: [[0, "Personalizar"], [15.4, "Control desde iPhone"]],
    captions: [
      [0, "Botón MENÚ: Personalizar"],
      [2.2, "Fuentes, tamaños, widgets, clima, música y más"],
      [7.6, "◀ ▶ cambia el valor y se ve al instante arriba"],
      [10.2, "También: secciones, zoom de la interfaz y actualizaciones"],
      [15.4, "Control desde iPhone: activa el servidor y escanea el QR"],
      [19, "Agrégalo a la pantalla de inicio: control gratis, sin App Store"],
    ],
    keys: customKeys,
    C: Customize,
  },
  { id: "outro", dur: s(7), tv: false, chapters: [[0, "Descarga"]], captions: [], keys: [], C: Outro },
];

/** Capítulos de la descripción de YouTube: agrupan escenas para que cada uno dure al menos 10 s. */
export const YT_CHAPTERS: [string, number, string][] = [
  ["intro", 0, "Intro y qué necesitas"],
  ["downloader", 0, "Descargar e instalar con Downloader"],
  ["onboarding", 0, "Guía de primer arranque"],
  ["onboarding", OB.n4, "Launcher predeterminado y botón Home"],
  ["home", 0, "Pantalla de inicio y ocultar el menú"],
  ["move", 0, "Editar y reordenar apps"],
  ["apps", 0, "Todas las apps y cambiar el fondo"],
  ["upload", 0, "Subir fotos desde el celular"],
  ["customize", 0, "Personalizar"],
  ["customize", 15.4, "Control desde iPhone y descarga"],
];

export const TOTAL_FRAMES = SCENES.reduce((n, sc) => n + sc.dur, 0);
export { DP_W, DP_H };
