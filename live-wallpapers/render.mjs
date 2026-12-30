// Exporta los fondos a app/src/main/assets/live/<nombre>.{mp4,webp}
//   node render.mjs                 todos
//   node render.mjs koi lluvia      solo esos
//   node render.mjs --stills koi    fotogramas de revisión en out/
import { spawn } from "node:child_process";
import { once } from "node:events";
import { mkdir, rename, stat, writeFile } from "node:fs/promises";
import path from "node:path";
import { fileURLToPath } from "node:url";
import { build } from "esbuild";
import { chromium } from "playwright";

const FPS = 30;
const root = path.dirname(fileURLToPath(import.meta.url));
const assets = path.join(root, "../app/src/main/assets/live");
const out = path.join(root, "out");
const args = process.argv.slice(2);
const stills = args.includes("--stills");
const only = args.filter((a) => !a.startsWith("--"));
await mkdir(out, { recursive: true });
await mkdir(assets, { recursive: true });

const bundle = await build({ entryPoints: [path.join(root, "src/main.ts")], bundle: true, write: false, format: "iife" });
const browser = await chromium.launch({
  executablePath: process.env.CHROMIUM_PATH || undefined,
  args: ["--use-angle=swiftshader", "--enable-unsafe-swiftshader", "--ignore-gpu-blocklist"],
});

const openPage = async () => {
  const page = await browser.newPage();
  page.on("pageerror", (e) => console.error(e.message));
  await page.setContent("<!doctype html><body></body>");
  await page.addScriptTag({ content: bundle.outputFiles[0].text });
  return page;
};
const probe = await openPage();
const names = (await probe.evaluate(() => window.live.names)).filter((n) => only.length === 0 || only.includes(n));
await probe.close();
if (!names.length) throw new Error(`Nada que exportar: ${only.join(", ")}`);

for (const name of names) {
  const page = await openPage();
  const seconds = await page.evaluate((n) => window.live.open(n), name);
  const frame = async (t, type, q) =>
    Buffer.from(await page.evaluate(([a, b, c]) => window.live.frame(a, b, c), [t, type, q]), "base64");
  const start = Date.now();

  if (stills) {
    for (const t of [0, 0.37, 0.7]) await writeFile(path.join(out, `${name}-${t}.png`), await frame(t, "image/png", 1));
  } else {
    // H.264 High 4.1 sin audio: lo decodifica por hardware cualquier Android TV.
    const file = path.join(out, `${name}.mp4`);
    const crf = process.env.CRF || "24";
    const ff = spawn("ffmpeg", [
      "-y", "-v", "error", "-f", "image2pipe", "-c:v", "mjpeg", "-framerate", String(FPS), "-i", "-",
      "-vf", "scale=out_color_matrix=bt709:out_range=tv,format=yuv420p",
      "-c:v", "libx264", "-preset", "veryslow", "-crf", crf, "-profile:v", "high", "-level", "4.1",
      "-maxrate", "5M", "-bufsize", "10M", "-g", String(FPS * 4),
      "-colorspace", "bt709", "-color_primaries", "bt709", "-color_trc", "bt709", "-color_range", "tv",
      "-an", "-map_metadata", "-1", "-movflags", "+faststart", file,
    ], { stdio: ["pipe", "inherit", "inherit"] });
    const total = Math.round(seconds * FPS);
    for (let i = 0; i < total; i++) {
      if (!ff.stdin.write(await frame(i / total, "image/jpeg", 0.98))) await once(ff.stdin, "drain");
      if (i % 60 === 0) console.log(`${name} ${i}/${total}`);
    }
    ff.stdin.end();
    const [code] = await once(ff, "close");
    if (code !== 0) throw new Error(`ffmpeg salió con ${code}`);
    await rename(file, path.join(assets, `${name}.mp4`));
    // El póster es el primer fotograma: al arrancar el video no hay salto.
    const png = path.join(out, `${name}.png`);
    await writeFile(png, await frame(0, "image/png", 1));
    const ffp = spawn("ffmpeg", ["-y", "-v", "error", "-i", png, "-vf", "scale=1280:720:flags=lanczos", "-c:v", "libwebp", "-quality", "80", path.join(assets, `${name}.webp`)], { stdio: "inherit" });
    await once(ffp, "close");
    console.log(`${name}: ${((await stat(path.join(assets, `${name}.mp4`))).size / 1e6).toFixed(2)} MB`);
  }
  console.log(`${name} listo en ${((Date.now() - start) / 1000).toFixed(0)} s`);
  await page.close();
}
await browser.close();
