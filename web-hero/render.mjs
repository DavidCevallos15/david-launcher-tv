// Renderiza el hero de la página (site/assets/) desde la composición Remotion.
//   node render.mjs            -> videos + posters
//   node render.mjs --stills   -> solo frames de revisión en out/
import path from "node:path";
import fs from "node:fs";
import { bundle } from "@remotion/bundler";
import { renderMedia, renderStill, selectComposition } from "@remotion/renderer";

const root = path.dirname(new URL(import.meta.url).pathname);
const outSite = path.resolve(root, "../site/assets");
const outDev = path.resolve(root, "out");
fs.mkdirSync(outSite, { recursive: true });
fs.mkdirSync(outDev, { recursive: true });

// Navegador: REMOTION_BROWSER si existe; si no, Remotion descarga el suyo.
const browserExecutable = process.env.REMOTION_BROWSER || null;
const stillsOnly = process.argv.includes("--stills");

const serveUrl = await bundle({ entryPoint: path.join(root, "src/index.ts") });

for (const id of ["Hero", "HeroMobile"]) {
  const composition = await selectComposition({ serveUrl, id, browserExecutable });
  const base = id === "Hero" ? "hero" : "hero-mobile";

  if (stillsOnly) {
    for (const frame of [0, 75, 150, 300]) {
      await renderStill({ composition, serveUrl, browserExecutable, frame, output: path.join(outDev, `${base}-${frame}.png`) });
    }
    continue;
  }

  await renderStill({ composition, serveUrl, browserExecutable, frame: 30, imageFormat: "jpeg", jpegQuality: 82, output: path.join(outSite, `${base}-poster.jpg`) });
  await renderMedia({ composition, serveUrl, browserExecutable, codec: "vp9", crf: 36, outputLocation: path.join(outSite, `${base}.webm`), muted: true });
  await renderMedia({ composition, serveUrl, browserExecutable, codec: "h264", crf: 26, outputLocation: path.join(outSite, `${base}.mp4`), muted: true, x264Preset: "slow" });
  console.log(`✓ ${base}`);
}
