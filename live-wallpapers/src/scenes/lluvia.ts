import { shaderPass } from "../gl";
import { H, type Scene, TAU, W, fract, layer, rng } from "../lib";

/** Ventana empañada de noche: la ciudad queda detrás del vaho y las gotas la refractan. */

const HORIZON = 640;

const drawCity = (c: CanvasRenderingContext2D): void => {
  const sky = c.createLinearGradient(0, 0, 0, HORIZON + 60);
  sky.addColorStop(0, "#1b1746");
  sky.addColorStop(0.45, "#4a2f86");
  sky.addColorStop(0.78, "#a04790");
  sky.addColorStop(1, "#e8687f");
  c.fillStyle = sky;
  c.fillRect(0, 0, W, H);
  c.fillStyle = "#ffeccb";
  c.beginPath();
  c.arc(1420, 215, 62, 0, TAU);
  c.fill();

  const r = rng(44);
  const row = (base: number, min: number, max: number, color: string, lit: number): void => {
    let x = -20;
    while (x < W) {
      const w = 62 + r() * 105;
      const h = min + r() * (max - min);
      c.fillStyle = color;
      c.fillRect(x, base - h, w, H);
      if (r() > 0.7) c.fillRect(x + w * 0.45, base - h - 34, 7, 36);
      for (let wy = base - h + 16; wy < base - 12; wy += 23)
        for (let wx = x + 11; wx < x + w - 14; wx += 20)
          if (r() < lit) {
            c.fillStyle = ["#ffd98a", "#ffc46b", "#9fd4ff", "#fff0c9"][Math.floor(r() * 4)]!;
            c.globalAlpha = 0.45 + r() * 0.55;
            c.fillRect(wx, wy, 9, 12);
            c.globalAlpha = 1;
          }
      x += w + r() * 9;
    }
  };
  row(HORIZON + 20, 90, 280, "#3f2c78", 0.16);
  row(HORIZON + 70, 60, 210, "#231b52", 0.34);
  const street = c.createLinearGradient(0, HORIZON + 40, 0, H);
  street.addColorStop(0, "#1a1744");
  street.addColorStop(1, "#0b0a20");
  c.fillStyle = street;
  c.fillRect(0, HORIZON + 62, W, H);
};

interface Light {
  readonly x: number;
  readonly y: number;
  readonly r: number;
  readonly c: string;
  readonly f: number;
  /** Vueltas de pantalla por bucle: 0 = farola fija, ±1 = coche. */
  readonly v: number;
}

const FRAG = `
uniform sampler2D uSharp; uniform sampler2D uFog;
vec3 sharp(vec2 px){ return texture(uSharp, clamp(px/R, .002, .998)).rgb; }

// Gota como lente: refracta la ciudad invertida, con borde oscuro y brillo arriba a la izquierda.
vec3 lens(vec2 px, vec2 d, float r){
  float k = clamp(dot(d,d),0.,1.);
  vec3 c = sharp(vec2(px.x - d.x*r*7., mix(px.y, 560., .55) - d.y*250.));
  c *= mix(1.18, .42, smoothstep(.45, 1., k));
  c += vec3(.85,.88,1.)*smoothstep(.34,.0, length(d-vec2(-.38,-.45)))*.75;
  c += vec3(.55,.5,.75)*smoothstep(.30,.0, length(d-vec2(.35,.55)))*.28;
  return c;
}
vec4 beads(vec2 px, float cell, float density, float seed){   // rgb + cobertura
  vec2 q = px/cell + seed; vec2 id = floor(q), f = fract(q)-.5, h = h2(id);
  float on = step(h1(id.x+91., id.y+seed), density);
  float grow = .82 + .18*sin(TAU*(t + h.x*5.));
  float r = (.10 + .24*h.y*h.y)*grow;
  vec2 c = (h2(id+17.)-.5)*(1.-2.*r-.08);
  vec2 d = (f-c)/r; d.x *= 1.+.18*sin(h.x*40.)*d.y;
  float k = length(d);
  return vec4(lens(px, d, r*cell), on*smoothstep(1., 1.-1.6/(r*cell), k));
}
float pathX(float col, float y, float w){
  float s = h1(col, 3.);
  return (col+.5)*w + w*.24*sin(y*.0058*(1.+s)+s*30.) + w*.09*sin(y*.021+s*70.) + (s-.5)*w*.3;
}
void main(){
  vec2 px = vec2(gl_FragCoord.x, R.y-gl_FragCoord.y), uv = px/R;
  vec3 fog = texture(uFog, uv).rgb;
  float wipe = 0.; vec4 run = vec4(0.);
  // Dos familias de gotas que resbalan, cada una en su columna.
  for(int fam=0; fam<2; fam++){
    float w = fam==0 ? 148. : 97.; float sd = fam==0 ? 0. : 50.;
    float c0 = floor(px.x/w);
    for(int o=-1;o<=1;o++){
      float col = c0+float(o); float s = h1(col+sd, 1.), s2 = h1(col+sd, 2.);
      if(s > (fam==0 ? .78 : .5)) continue;
      float ph = fract(t + s2);
      // Avanza a tirones: se frena, junta agua y vuelve a caer. Sale bien abajo para que la estela muera fuera.
      float prog = ph + .030*sin(TAU*ph*3.+s*9.) + .016*sin(TAU*ph*7.+s2*5.);
      float y = mix(-60., R.y*1.75, prog);
      float r = (fam==0 ? 15. : 9.5)*(.8+.5*s2);
      float x = pathX(col+sd, px.y, w) - (sd>0. ? sd*w : 0.);
      float dx = px.x-x, dy = px.y-y;
      float trail = smoothstep(0.,-14.,dy)*smoothstep(-640.,-60.,dy);
      float tw = r*(.34+.36*trail) + 2.*vnoise(vec2(px.y*.05, col));
      wipe = max(wipe, trail*smoothstep(tw+2.5, tw-1.5, abs(dx)));
      // Cuentas pequeñas que la gota va dejando en la estela.
      float seg = floor(px.y/31.); vec2 b = vec2(h1(seg, col+sd)-.5, h1(col+sd, seg+9.)-.5);
      float br = r*(.16+.26*h1(seg+3., col+sd))*trail;
      vec2 bd = vec2(dx-b.x*r*.8, px.y-(seg+.5)*31.-b.y*12.)/max(br,.01);
      float bm = smoothstep(1.,.75,length(bd))*step(1.6,br);
      if(bm > run.a) run = vec4(lens(px, bd, br), bm);
      float hx = pathX(col+sd, y, w) - (sd>0. ? sd*w : 0.);
      vec2 d = vec2(px.x-hx, dy)/r; d.y *= dy<0. ? .62 : .95; d.x *= dy<0. ? 1.+.35*-d.y : 1.;
      float m = smoothstep(1., .9, length(d));
      if(m > run.a) run = vec4(lens(px, d, r), m);
      wipe = max(wipe, smoothstep(1.25,1.,length(d)));
    }
  }
  vec3 col = mix(fog, sharp(px)*.8 + fog*.1, wipe*.72);
  vec4 b;
  b = beads(px, 17., .55, 3.);  col = mix(col, b.rgb, b.a*(1.-wipe)*.85);
  b = beads(px, 34., .50, 11.); col = mix(col, b.rgb, b.a*(1.-wipe)*.95);
  b = beads(px, 71., .30, 23.); col = mix(col, b.rgb, b.a*(1.-wipe));
  col = mix(col, run.rgb, run.a);
  float v = length((uv-.5)*vec2(.95,.9)); col *= 1.05 - .6*v*v;
  fragColor = vec4(col,1.);
}`;

export const lluvia = (): Scene => {
  const pass = shaderPass(FRAG);
  const city = layer();
  drawCity(city.ctx);
  const cityFog = layer();
  cityFog.ctx.filter = "blur(11px) saturate(1.2)";
  cityFog.ctx.drawImage(city.canvas, -60, -60, W + 120, H + 120);
  cityFog.ctx.filter = "none";
  cityFog.ctx.fillStyle = "rgba(118,100,190,0.2)";
  cityFog.ctx.fillRect(0, 0, W, H);

  const r = rng(9);
  const COLORS = ["255,214,150", "255,240,220", "120,200,255", "255,96,140", "255,150,90", "120,235,215"];
  const lights: Light[] = [
    ...Array.from({ length: 30 }, (): Light => ({ x: r() * W, y: HORIZON + 40 + r() * 130, r: 20 + r() * 34, c: COLORS[Math.floor(r() * COLORS.length)]!, f: r(), v: 0 })),
    ...Array.from({ length: 5 }, (_, i): Light => ({ x: (i / 5) * W, y: HORIZON + 176, r: 30, c: "255,70,80", f: r(), v: 1 })),
    ...Array.from({ length: 5 }, (_, i): Light => ({ x: ((i + 0.4) / 5) * W, y: HORIZON + 216, r: 36, c: "255,244,220", f: r(), v: -1 })),
  ];
  const sharp = layer();
  const fog = layer();
  const SPAN = W + 200;
  const paint = (c: CanvasRenderingContext2D, t: number, scale: number, alpha: number): void => {
    c.globalCompositeOperation = "lighter";
    for (const l of lights) {
      // Los coches de una fila son iguales: basta avanzar un hueco (1/5) por bucle para que el corte no se vea.
      const x = l.v ? fract((l.x / W) + (l.v * t) / 5) * SPAN - 100 : l.x;
      const a = alpha * (l.v ? 0.9 : 0.62 + 0.3 * Math.sin(TAU * (t * 2 + l.f)));
      const rad = l.r * scale;
      const g = c.createRadialGradient(x, l.y, rad * 0.1, x, l.y, rad);
      g.addColorStop(0, `rgba(${l.c},${a * 0.75})`);
      g.addColorStop(0.82, `rgba(${l.c},${a * 0.6})`);
      g.addColorStop(1, `rgba(${l.c},0)`);
      c.fillStyle = g;
      c.beginPath();
      c.arc(x, l.y, rad, 0, TAU);
      c.fill();
      // Reflejo en el asfalto mojado.
      const g2 = c.createLinearGradient(0, l.y + 20, 0, l.y + 270);
      g2.addColorStop(0, `rgba(${l.c},${a * 0.26})`);
      g2.addColorStop(1, `rgba(${l.c},0)`);
      c.fillStyle = g2;
      c.fillRect(x - rad * 0.5, l.y + 20, rad, 250);
    }
    c.globalCompositeOperation = "source-over";
  };
  const fogLights = layer(W / 4, H / 4);
  return {
    seconds: 15,
    canvas: pass.canvas,
    draw(t) {
      sharp.ctx.drawImage(city.canvas, 0, 0);
      paint(sharp.ctx, t, 0.42, 1);
      fogLights.ctx.setTransform(1, 0, 0, 1, 0, 0);
      fogLights.ctx.clearRect(0, 0, W, H);
      fogLights.ctx.scale(0.25, 0.25);
      paint(fogLights.ctx, t, 1.4, 0.5);
      fog.ctx.drawImage(cityFog.canvas, 0, 0);
      fog.ctx.globalCompositeOperation = "lighter";
      fog.ctx.filter = "blur(5px)";
      fog.ctx.drawImage(fogLights.canvas, 0, 0, W, H);
      fog.ctx.filter = "none";
      fog.ctx.globalCompositeOperation = "source-over";
      pass.texture("uSharp", sharp.canvas);
      pass.texture("uFog", fog.canvas);
      pass.render({ t });
    },
  };
};
