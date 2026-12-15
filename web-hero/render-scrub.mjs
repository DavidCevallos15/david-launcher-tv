// Exporta las secuencias del hero scrubbeado como frames WebP para la página.
//   node render-scrub.mjs            -> site/public/assets/scrub/{desktop,mobile}/NNN.webp + poster
//   node render-scrub.mjs --stills   -> frames de revisión en out/
//   --only=desktop|mobile            -> solo una de las dos secuencias
import path from "node:path";
import fs from "node:fs";
import { execFileSync } from "node:child_process";
import { bundle } from "@remotion/bundler";
import { renderMedia, renderStill, selectComposition } from "@remotion/renderer";

const root = path.dirname(new URL(import.meta.url).pathname);
const outSite = path.resolve(root, "../site/public/assets/scrub");
const outDev = path.resolve(root, "out");
const browserExecutable = process.env.REMOTION_BROWSER || null;
const stillsOnly = process.argv.includes("--stills");

// desktop: 120 frames a 1600 px · móvil: 60 frames (uno de cada dos) a 900 px
const TARGETS = [
  { id: "Scrub", dir: "desktop", width: 1600, every: 1 },
  { id: "ScrubMobile", dir: "mobile", width: 900, every: 2 },
];

const serveUrl = await bundle({ entryPoint: path.join(root, "src/index.ts") });
fs.mkdirSync(outDev, { recursive: true });

const only = process.argv.find((a) => a.startsWith("--only="))?.slice(7);
for (const t of TARGETS.filter((x) => !only || x.dir === only)) {
  const composition = await selectComposition({ serveUrl, id: t.id, browserExecutable });

  if (stillsOnly) {
    for (const frame of [0, 30, 45, 70, 100, 119]) {
      await renderStill({ composition, serveUrl, browserExecutable, frame, output: path.join(outDev, `${t.dir}-${frame}.png`) });
    }
    continue;
  }

  const master = path.join(outDev, `${t.id}.mp4`);
  await renderMedia({ composition, serveUrl, browserExecutable, codec: "h264", crf: 12, outputLocation: master, muted: true });

  const dir = path.join(outSite, t.dir);
  fs.rmSync(dir, { recursive: true, force: true });
  fs.mkdirSync(dir, { recursive: true });
  const select = t.every > 1 ? `select='not(mod(n\\,${t.every}))',` : "";
  execFileSync("ffmpeg", ["-v", "error", "-i", master, "-vf", `${select}scale=${t.width}:-2`, "-fps_mode", "vfr", "-c:v", "libwebp", "-quality", "74", "-compression_level", "6", path.join(dir, "%03d.webp")]);
  // póster = último frame (estado final), es lo que ve quien tiene reduced-motion
  const files = fs.readdirSync(dir).sort();
  fs.copyFileSync(path.join(dir, files[files.length - 1]), path.join(outSite, `poster-${t.dir}.webp`));
  // primer frame aparte: es el LCP del hero
  fs.copyFileSync(path.join(dir, files[0]), path.join(outSite, `first-${t.dir}.webp`));
  console.log(`✓ ${t.dir}: ${files.length} frames`);
}
