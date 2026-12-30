# Fondos animados (código → video)

Los fondos animados del launcher están escritos en TypeScript (Canvas 2D y GLSL) y se exportan como bucles H.264 a `app/src/main/assets/live/`. No usan imágenes, fuentes ni modelos de terceros.

| Escena | Técnica | Archivos | Cómo elige el launcher |
|---|---|---|---|
| `koi.ts` | Canvas 2D (peces) + shader de agua | `koi` | — |
| `lluvia.ts` | Canvas 2D (ciudad) + shader de gotas | `lluvia` | — |
| `papel.ts` | Canvas 2D | `papel_{primavera,verano,otono,invierno}` | Mes |
| `lana.ts` | Patrón por punto + shader de tejido | `lana_{sol,lluvia,nieve}` | Clima |
| `dalia.ts` | Canvas 2D | `dalia` | — |
| `plastilina.ts` | Raymarching (SDF) | `plastilina_{dia,noche}` | Día / noche |

**¿Por qué video y no un shader en el TV?** El decodificador de hardware escribe directo a la pantalla; la GPU de muchos TV no mueve estos shaders a 1080p. Así el launcher usa el mismo reproductor que tus videos propios.

```bash
cd live-wallpapers
npm install
npx playwright install chromium    # o CHROMIUM_PATH=/ruta/a/chrome
npm run dev                        # vista previa en http://localhost:5178/#koi  (← → cambia)
npm run stills -- koi              # fotogramas de revisión en out/
npm run render                     # exporta todos (necesita ffmpeg)
npm run render -- lana_sol dalia   # solo algunos
```

Cada clip pasa por un máster en `out/`. Para cambiar solo el peso, sin volver a renderizar: `MAXRATE=1200k npm run render -- --encode`.

## Añadir un fondo

1. Crea `src/scenes/<nombre>.ts` que devuelva una `Scene` y regístrala en `src/main.ts`.
2. Todo movimiento debe ser periódico en `t` (0 → 1): armónicos enteros o vueltas completas. Si no, se nota el corte del bucle.
3. Exporta y añade la entrada en `LiveWallpaper.ALL`.

Para que se lea la interfaz: el reloj es blanco y, con el menú oculto, va en el centro; el menú tapa la parte baja. Mantén el centro en tonos medios u oscuros y el protagonista a la derecha.
