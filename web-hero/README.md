# Hero animado de la página (Remotion)

Este proyecto genera el video de fondo del hero en `site/index.html`: un TV en 3D con la UI del launcher, fondos que van cambiando y el control del iPhone flotando delante. Todo se dibuja con SVG y CSS, sin fotos de terceros. El video dura 12 s y hace un bucle perfecto a 30 fps.

| Composición | Tamaño | Salida en `site/assets/` |
|---|---|---|
| `Hero` | 1920×1080 | `hero.webm`, `hero.mp4`, `hero-poster.jpg` |
| `HeroMobile` | 1080×1350 | `hero-mobile.webm`, `hero-mobile.mp4`, `hero-mobile-poster.jpg` |

```bash
cd web-hero
npm install
npm run studio                    # editar con vista previa en vivo
node render.mjs --stills          # frames de revisión en out/
npm run render                    # video en bucle (ya no lo usa la página; queda como material para redes)
```

- `REMOTION_BROWSER=/ruta/a/chrome-headless-shell` usa un Chrome ya instalado. Si no lo defines, Remotion descarga el suyo.
- Los frames se commitean ya renderizados en `site/public/assets/scrub/`: el workflow `pages` compila la web pero no renderiza nada con Remotion.
- Archivos fuente: `src/Hero.tsx` (escena, TV, dock y celular) y `src/Wallpapers.tsx` (los 4 fondos procedurales).

## Hero scrubbeado por scroll

La composición `Scrub` (desktop, 1920×1080) y `ScrubMobile` (1080×2000) muestran el TV encendiéndose, los fondos y la entrada del iPhone. No son bucles: se exportan como frames WebP y la página dibuja en un canvas el frame que corresponde al scroll.

```bash
node render-scrub.mjs --stills            # revisión en out/
node render-scrub.mjs                     # ../site/public/assets/scrub/{desktop,mobile}/NNN.webp
node render-scrub.mjs --only=mobile       # solo una secuencia
```

Presupuesto: desktop tiene 120 frames a 1600 px (~2.1 MB) y móvil 60 frames a 900 px (~0.9 MB).

## Tutorial simulado para YouTube

La composición `Tutorial` (1920×1080, ~3 min) recrea la instalación desde cero y el recorrido del launcher: Downloader → permitir apps desconocidas → instalador → guía de 5 pasos → botón Home → inicio, ocultar menú, mover apps, Apps, Fondos, subir fotos por QR, Personalizar y control desde iPhone. Los textos y el orden de las pantallas salen del código de la app (`strings.xml`, `OnboardingActivity`, `CustomizeActivity`…); las apps de ejemplo son tarjetas genéricas sin logotipos y los QR son ilustrativos.

```bash
node render-tutorial.mjs --stills                      # FRAMES=75,500,1500 elige los frames de revisión
node render-tutorial.mjs                               # out/tutorial/tutorial.mp4
```

Además del MP4 deja `capitulos.txt` (para la descripción de YouTube, cada capítulo ≥ 10 s) y `subtitulos.srt`. Todo sale de la misma línea de tiempo (`src/tutorial/scenes.tsx`): cada escena declara su duración, las teclas del control que se pulsan y los subtítulos, y la pantalla se deriva de esas teclas.
