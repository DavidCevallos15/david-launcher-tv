// Vista previa en el navegador con recarga al guardar.
import { context } from "esbuild";

const ctx = await context({ entryPoints: ["src/main.ts"], bundle: true, outfile: "out/dev/main.js", sourcemap: true });
await ctx.watch();
const { port } = await ctx.serve({ servedir: ".", port: 5178 });
console.log(`http://localhost:${port}/#koi   (← → cambia de fondo)`);
