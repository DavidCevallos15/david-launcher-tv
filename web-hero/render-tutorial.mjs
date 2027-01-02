// Renderiza el tutorial simulado (composición "Tutorial") a out/tutorial/.
//   node render-tutorial.mjs            -> tutorial.mp4 + capitulos.txt + subtitulos.srt
//   node render-tutorial.mjs --stills   -> un PNG por escena para revisar
import path from "node:path";
import fs from "node:fs";
import { bundle } from "@remotion/bundler";
import { renderMedia, renderStill, selectComposition } from "@remotion/renderer";
import esbuild from "esbuild";

const root = path.dirname(new URL(import.meta.url).pathname);
const out = path.resolve(root, "out/tutorial");
fs.mkdirSync(out, { recursive: true });

const browserExecutable = process.env.REMOTION_BROWSER || null;
const stillsOnly = process.argv.includes("--stills");

const serveUrl = await bundle({ entryPoint: path.join(root, "src/index.ts") });
const composition = await selectComposition({ serveUrl, id: "Tutorial", browserExecutable });

// Capítulos y subtítulos salen de la misma línea de tiempo que dibuja el video (src/tutorial/scenes.tsx).
const timelineFile = path.join(out, ".timeline.mjs");
await esbuild.build({
  entryPoints: [path.join(root, "src/tutorial/scenes.tsx")],
  bundle: true,
  format: "esm",
  platform: "node",
  jsx: "automatic",
  loader: { ".css": "empty", ".woff": "empty", ".woff2": "empty", ".ttf": "empty" },
  external: ["react", "react/jsx-runtime", "remotion"],
  outfile: timelineFile,
  logLevel: "error",
});
const { SCENES, FPS, YT_CHAPTERS } = await import(timelineFile);

const stamp = (sec, srt = false) => {
  const h = Math.floor(sec / 3600);
  const m = Math.floor((sec % 3600) / 60);
  const s = Math.floor(sec % 60);
  const ms = Math.round((sec % 1) * 1000);
  const pad = (n, w = 2) => String(n).padStart(w, "0");
  return srt ? `${pad(h)}:${pad(m)}:${pad(s)},${pad(ms, 3)}` : `${h ? h + ":" : ""}${pad(m)}:${pad(s)}`;
};

{
  let start = 0;
  const chapters = [];
  const subs = [];
  for (const sc of SCENES) {
    const t0 = start / FPS;
    for (const [id, t, title] of YT_CHAPTERS) if (id === sc.id) chapters.push(`${stamp(t0 + t)} ${title}`);
    sc.captions.forEach(([t, text], i) => {
      const end = i + 1 < sc.captions.length ? sc.captions[i + 1][0] : sc.dur / FPS;
      subs.push(`${subs.length + 1}\n${stamp(t0 + t, true)} --> ${stamp(t0 + end - 0.05, true)}\n${text}\n`);
    });
    start += sc.dur;
  }
  fs.writeFileSync(path.join(out, "capitulos.txt"), chapters.join("\n") + "\n");
  fs.writeFileSync(path.join(out, "subtitulos.srt"), subs.join("\n"));
  console.log("✓ capitulos.txt y subtitulos.srt");
}

if (stillsOnly) {
  const frames = (process.env.FRAMES ?? "").split(",").filter(Boolean).map(Number);
  for (const frame of frames) {
    await renderStill({ composition, serveUrl, browserExecutable, frame, output: path.join(out, `still-${String(frame).padStart(5, "0")}.png`) });
  }
  console.log(`✓ ${frames.length} stills`);
} else {
  await renderMedia({
    composition,
    serveUrl,
    browserExecutable,
    codec: "h264",
    crf: 20,
    x264Preset: "medium",
    outputLocation: path.join(out, "tutorial.mp4"),
    muted: true,
    concurrency: Number(process.env.CONCURRENCY ?? 0) || null,
    onProgress: ({ progress }) => process.stdout.write(`\r${Math.round(progress * 100)} %`),
  });
  console.log("\n✓ tutorial.mp4");
}
