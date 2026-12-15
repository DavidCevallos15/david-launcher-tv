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
npm run render                    # videos y pósters en ../site/assets/
```

- `REMOTION_BROWSER=/ruta/a/chrome-headless-shell` usa un Chrome ya instalado. Si no lo defines, Remotion descarga el suyo.
- Los videos se commitean ya renderizados: el workflow `pages` solo publica `site/` y no renderiza nada.
- Archivos fuente: `src/Hero.tsx` (escena, TV, dock y celular) y `src/Wallpapers.tsx` (los 4 fondos procedurales).
