// Exporta los mockups del bento a site/public/assets/bento/*.webp
import path from "node:path";
import fs from "node:fs";
import { execFileSync } from "node:child_process";
import { bundle } from "@remotion/bundler";
import { renderStill, selectComposition } from "@remotion/renderer";

const root = path.dirname(new URL(import.meta.url).pathname);
const out = path.resolve(root, "../site/public/assets/bento");
const tmp = path.resolve(root, "out/bento");
const browserExecutable = process.env.REMOTION_BROWSER || null;
fs.mkdirSync(out, { recursive: true });
fs.mkdirSync(tmp, { recursive: true });

const JOBS = [
  { id: "MockPhone", file: "phone", alpha: true, width: 600 },
  { id: "MockTv", file: "tv", alpha: false, width: 1280 },
  ...[0, 1, 2, 3].map((i) => ({ id: `MockWallpaper${i}`, file: `wall-${i}`, alpha: false, width: 640 })),
];

const serveUrl = await bundle({ entryPoint: path.join(root, "src/index.ts") });
for (const j of JOBS) {
  const composition = await selectComposition({ serveUrl, id: j.id, browserExecutable });
  const png = path.join(tmp, `${j.file}.png`);
  await renderStill({ composition, serveUrl, browserExecutable, output: png, imageFormat: "png" });
  const args = ["-v", "error", "-y", "-i", png, "-vf", `scale=${j.width}:-2`, "-c:v", "libwebp", "-quality", "80", "-compression_level", "6"];
  if (j.alpha) args.push("-pix_fmt", "yuva420p");
  execFileSync("ffmpeg", [...args, path.join(out, `${j.file}.webp`)]);
  console.log(`✓ ${j.file}`);
}
