import { shaderPass } from "../gl";
import { type Scene, type SceneFactory, TAU, smooth } from "../lib";

/** Bolita de plastilina modelada a mano. De día saluda y parpadea; de noche duerme. */

const FRAG = `
uniform float uNight, uBlink, uBob, uBreath; uniform vec2 uLook;
const vec2 C = vec2(1478., 505.);
mat2 rot(float a){ float c=cos(a), s=sin(a); return mat2(c,-s,s,c); }
float smin(float a, float b, float k){ float h = clamp(.5+.5*(b-a)/k,0.,1.); return mix(b,a,h)-k*h*(1.-h); }
float ell(vec3 p, vec3 r){ float k0=length(p/r), k1=length(p/(r*r)); return k0*(k0-1.)/k1; }
float cap(vec3 p, vec3 a, vec3 b, float r){ vec3 pa=p-a, ba=b-a; float h=clamp(dot(pa,ba)/dot(ba,ba),0.,1.); return length(pa-ba*h)-r; }
// Arco en el plano de la cara, abierto hacia arriba (sonrisa) si up=1.
float arc(vec2 p, vec2 c, float r, float ap, float up){
  p = (p-c)*vec2(1.,-up); p.x = abs(p.x); vec2 e = vec2(sin(ap),cos(ap));
  return (e.y*p.x > e.x*p.y) ? length(p-e*r) : abs(length(p)-r);
}
float mouth2(vec2 q){                       // boca abierta: media luna redondeada
  vec2 p = (q-vec2(0.,-.17));
  float d = length(p*vec2(1.,1.18))-.37;
  return max(d, p.y+.02+.10*(1.-p.x*p.x*7.));
}
float bumps(vec3 p){                        // huellas y pellizcos
  float b = vnoise3(p*3.1)*.050 + vnoise3(p*7.3+9.)*.020;
  float ridge = sin(vnoise3(p*1.6+21.)*85.);                    // surcos de huella dactilar, por zonas
  return b + ridge*.0020*smoothstep(.52,.72,vnoise3(p*1.9+3.)) + vnoise3(p*32.)*.0035;
}
vec3 face(vec3 p){                          // cuerpo -> coordenadas de la cara (sigue la mirada)
  p.xz = rot(uLook.x)*p.xz; p.yz = rot(uLook.y)*p.yz; return p;
}
vec2 opU(vec2 a, vec2 b){ return a.x<b.x ? a : b; }
vec2 map(vec3 w){
  vec3 p = w - vec3(0.,uBob,0.); p.y /= 1.+uBreath; p.xz /= 1.-uBreath*.45;
  float d = ell(p, vec3(1.02,.985,1.));
  d = d>.16 ? d-.06 : d-bumps(p)+.03;                       // lejos basta la cota: el relieve es lo caro
  vec3 f = face(p);
  vec2 q = f.xy; vec2 res;
  if(uNight<.5){
    if(f.z>0.) d += .13*smoothstep(.03,-.09,mouth2(q));
    res = vec2(d, 1.);
    vec3 m = vec3(abs(f.x), f.yz);
    float open = mix(1., .10, uBlink);
    res = opU(res, vec2(ell(m-vec3(.335,.19,.905), vec3(.112,.158*open,.085)), 2.));
    float br = cap(m, vec3(.235,.525,.845), vec3(.45,.50,.765), .042);
    res = opU(res, vec2(br, 4.));
    if(f.z>0.) res = opU(res, vec2(max(ell(f-vec3(0.,-.47,.80), vec3(.20,.10,.10)), mouth2(q)+.012), 5.));
  } else {
    res = vec2(d, 1.);
    float s = sqrt(max(1.-dot(q,q),0.));
    vec2 m = vec2(abs(q.x), q.y);
    if(f.z>0.){
      float lid = arc(m, vec2(.34,.205), .135, 1.15, 1.);
      res = opU(res, vec2(length(vec2(lid, f.z-s*1.0))-.050, 2.));
      float mo = arc(q, vec2(.0,-.13), .13, .85, 1.);
      res = opU(res, vec2(length(vec2(mo, f.z-s*1.0))-.044, 3.));
    }
    vec3 b = vec3(abs(f.x), f.yz);
    res = opU(res, vec2(cap(b, vec3(.245,.47,.875), vec3(.455,.43,.80), .038), 4.));
    // Tres "Z" de plastilina que suben y se deshacen.
    for(int k=0;k<3;k++){
      float ph = fract(t*2. + float(k)/3.);
      float sc = .135*(.45+.75*ph)*smoothstep(0.,.14,ph)*smoothstep(1.,.80,ph);
      if(sc<.012) continue;
      vec3 z = w - vec3(.86+.34*ph+.07*sin(TAU*(ph*1.5+float(k)*.3)), .68+.86*ph, .35);
      z.xy = rot(-.22+.22*sin(TAU*ph+float(k)))*z.xy;
      float zz = min(min(cap(z, vec3(-.5,.6,0.)*sc, vec3(.5,.6,0.)*sc, .16*sc), cap(z, vec3(.5,.6,0.)*sc, vec3(-.5,-.6,0.)*sc, .16*sc)), cap(z, vec3(-.5,-.6,0.)*sc, vec3(.5,-.6,0.)*sc, .16*sc));
      res = opU(res, vec2(zz, 6.));
    }
  }
  return res;
}
vec3 normalAt(vec3 p){
  vec2 e = vec2(.0025,-.0025);
  return normalize(e.xyy*map(p+e.xyy).x + e.yyx*map(p+e.yyx).x + e.yxy*map(p+e.yxy).x + e.xxx*map(p+e.xxx).x);
}
float shadow(vec3 o, vec3 d){
  float r = 1., s = .05;
  for(int i=0;i<18;i++){ float h = map(o+d*s).x; r = min(r, 9.*h/s); s += clamp(h,.03,.2); if(r<.01||s>2.6) break; }
  return clamp(r,0.,1.);
}
void main(){
  vec2 px = vec2(gl_FragCoord.x, R.y-gl_FragCoord.y);
  vec2 u = vec2(px.x-C.x, C.y-px.y)/292.;
  vec3 bgA = mix(vec3(.93,.60,.30), vec3(.20,.22,.46), uNight), bgB = mix(vec3(.66,.29,.17), vec3(.055,.06,.17), uNight);
  vec3 col = mix(bgA, bgB, smoothstep(.1, 4.9, length((u-vec2(0.,.4))*vec2(.82,1.05))));
  col *= .975 + .05*vnoise(px/3.5);
  // Sombra en la "mesa".
  float lift = uBob*1.1;
  float sh = exp(-pow(length((u-vec2(.05,-1.40))*vec2(.80,4.6))/(1.+lift), 2.)*1.25);
  col *= 1.-.58*sh*(1.-lift);
  if(uNight>.5){                             // estrellitas de plastilina en el fondo
    vec2 g = px/170.; vec2 id = floor(g); vec2 h = h2(id);
    vec2 d = (fract(g)-.5-(h-.5)*.6)*170.;
    float rr = 3.+5.*h.x; float on = step(.52, h1(id.x+5.,id.y))*step(px.y, 760.);
    float tw = .55+.45*sin(TAU*(t*2.+h.y));
    col = mix(col*(1.-.35*on*tw*smoothstep(rr+8.,rr-2.,length(d-vec2(2.,5.)))), vec3(1.,.90,.66), on*tw*smoothstep(rr+1.,rr-1.,length(d)));
  }
  if(length(u-vec2(0.,uBob))<1.16 || (uNight>.5 && u.x>.6 && u.x<1.6 && u.y>.4)){
    vec3 ro = vec3(u*.985, 4.), rd = normalize(vec3(u*.012, -1.));
    float s = 2.3; vec2 h = vec2(1.,0.); bool hit = false; float near = 9.;
    for(int i=0;i<80;i++){ h = map(ro+rd*s); near = min(near, h.x); if(h.x<.0016){ hit = true; break; } s += h.x*.78; if(s>5.2) break; }
    if(hit){
      vec3 p = ro+rd*s, n = normalAt(p);
      vec3 b = p-vec3(0.,uBob,0.); vec3 f = face(b);
      vec3 al; float gloss = .10, pw = 14.;
      if(h.y<1.5){
        al = mix(vec3(.99,.74,.13), vec3(.36,.47,.92), uNight);
        al = mix(al, al*vec3(1.05,.80,.62), .35*smoothstep(.2,-1.,b.y));
        vec2 c = vec2(abs(f.x)-.575, f.y+.135); float ck = smoothstep(.215,.05,length(c))*step(0.,f.z);
        al = mix(al, mix(vec3(.98,.43,.30), vec3(.80,.46,.86), uNight), ck*.78);
        if(uNight<.5 && f.z>0.) al = mix(al, vec3(.34,.03,.06), smoothstep(.012,-.022,mouth2(f.xy)));
      } else if(h.y<2.5){ al = uNight>.5 ? vec3(.09,.09,.24) : vec3(.035,.03,.05); gloss = uNight>.5 ? .12 : .9; pw = uNight>.5 ? 16. : 90.; }
      else if(h.y<3.5) al = vec3(.09,.09,.24);
      else if(h.y<4.5) al = mix(vec3(.55,.30,.07), vec3(.15,.20,.52), uNight);
      else if(h.y<5.5) al = vec3(.93,.38,.40);
      else al = vec3(.93,.90,1.);
      vec3 L = normalize(vec3(-.55,.78,.72));
      float dif = clamp(dot(n,L)*.62+.38,0.,1.); dif *= mix(.55, 1., shadow(p+n*.02, L));
      float ao = clamp(map(p+n*.12).x/.12, 0., 1.);
      vec3 warm = mix(vec3(1.10,1.02,.92), vec3(.86,.92,1.16), uNight);
      vec3 c = al*(warm*dif*1.02 + mix(bgB,bgA,.6)*(.24+.24*clamp(-n.y,0.,1.)))*mix(.55,1.,ao);
      c += al*pow(1.-clamp(n.z,0.,1.), 2.5)*.28;                  // la luz se mete un poco en el borde
      c += gloss*pow(clamp(dot(n, normalize(L+vec3(0.,0.,1.))),0.,1.), pw);
      if(h.y>1.5 && h.y<2.5 && uNight<.5 && uBlink<.5){          // brillo en los ojos
        vec2 e = vec2(f.x-sign(f.x)*.335, f.y-.19);
        c = mix(c, vec3(1.), smoothstep(.040,.030,length(e-vec2(-.036,.062)))+.6*smoothstep(.02,.012,length(e-vec2(.034,-.05))));
      }
      col = c;
    } else col *= mix(.9, 1., smoothstep(0.,.05,near));
  }
  vec2 v = px/R-.5; col *= 1.03-.42*dot(v,v);
  fragColor = vec4(pow(clamp(col,0.,1.), vec3(.96)),1.);
}`;

/** Parpadeo: 1 = ojo cerrado. */
const blink = (t: number, at: number): number => {
  const d = Math.abs(t - at) * 10;
  return 1 - smooth(0.05, 0.17, d);
};

export const plastilina = (when: "dia" | "noche"): SceneFactory => (): Scene => {
  const pass = shaderPass(FRAG);
  const night = when === "noche";
  return {
    seconds: 10,
    canvas: pass.canvas,
    draw(t) {
      // Mira a un lado, al otro, y vuelve al centro.
      const look = 0.3 * (smooth(0.18, 0.24, t) - smooth(0.4, 0.46, t)) - 0.26 * (smooth(0.62, 0.68, t) - smooth(0.84, 0.9, t));
      pass.render({
        t,
        uNight: night ? 1 : 0,
        uBlink: Math.max(blink(t, 0.21), blink(t, 0.43), blink(t, 0.65), blink(t, 0.69), blink(t, 0.87)),
        uBob: night ? 0.015 * Math.sin(TAU * 2 * t) : 0.05 + 0.05 * Math.sin(TAU * 2 * t),
        uBreath: night ? 0.028 * Math.sin(TAU * 2 * t) : 0.014 * Math.sin(TAU * 2 * t + 1.2),
        uLook: night ? [0.05, 0.1] : [look, 0.03 * Math.sin(TAU * t)],
      });
    },
  };
};
