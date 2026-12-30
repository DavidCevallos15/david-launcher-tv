import { H, W } from "./lib";

type UniformValue = number | readonly number[];

export interface ShaderPass {
  readonly canvas: HTMLCanvasElement;
  /** Sube (o vuelve a subir) un canvas como textura. `mip` permite desenfocar con textureLod. */
  texture(name: string, source: HTMLCanvasElement, opts?: { nearest?: boolean; mip?: boolean }): void;
  render(uniforms: Readonly<Record<string, UniformValue>>): void;
}

const VERT = `#version 300 es
in vec2 a; void main(){ gl_Position = vec4(a, 0., 1.); }`;

/** Ruido compartido por los shaders. `loopNoise` evoluciona en el tiempo y vuelve exacto al inicio. */
const PRELUDE = `#version 300 es
precision highp float;
precision highp int;
out vec4 fragColor;
uniform float t;            // fase del bucle, 0..1
const vec2 R = vec2(${W}., ${H}.);
const float TAU = 6.28318530718;

uint hashu(uvec4 q){
  q = q * 1664525u + 1013904223u;
  q.x += q.y*q.w; q.y += q.z*q.x; q.z += q.x*q.y; q.w += q.y*q.z;
  q ^= q >> 16u;
  q.x += q.y*q.w; q.y += q.z*q.x; q.z += q.x*q.y; q.w += q.y*q.z;
  return q.x ^ q.w;
}
float h4(ivec4 p){ return float(hashu(uvec4(p + 20000)) >> 8u) / 16777215.; }
// Versión barata para el ruido 3D/4D, que la llama 8 o 16 veces por muestra.
float hf(ivec4 p){
  uint n = uint(p.x)*0x9E3779B1u ^ uint(p.y)*0x85EBCA77u ^ uint(p.z)*0xC2B2AE3Du ^ uint(p.w)*0x27D4EB2Fu;
  n = (n ^ (n >> 15u))*0x2C1B3C6Du; n = (n ^ (n >> 12u))*0x297A2D39u; n ^= n >> 15u;
  return float(n >> 8u) / 16777215.;
}
float h1(float a, float b){ return h4(ivec4(int(floor(a)), int(floor(b)), 7, 3)); }
vec2 h2(vec2 p){ ivec2 i = ivec2(floor(p)); return vec2(h4(ivec4(i, 11, 5)), h4(ivec4(i, 23, 9))); }

float vnoise(vec2 p){
  ivec2 i = ivec2(floor(p)); vec2 f = fract(p); f = f*f*(3.-2.*f);
  return mix(mix(h4(ivec4(i,0,0)), h4(ivec4(i+ivec2(1,0),0,0)), f.x),
             mix(h4(ivec4(i+ivec2(0,1),0,0)), h4(ivec4(i+ivec2(1,1),0,0)), f.x), f.y);
}
float vnoise3(vec3 p){
  ivec3 i = ivec3(floor(p)); vec3 f = fract(p); f = f*f*(3.-2.*f);
  float r = 0.;
  for(int k=0;k<8;k++){ ivec3 o = ivec3(k&1,(k>>1)&1,(k>>2)&1);
    vec3 w = mix(1.-f, f, vec3(o)); r += w.x*w.y*w.z*hf(ivec4(i+o, 1)); }
  return r;
}
float vnoise4(vec4 p){
  ivec4 i = ivec4(floor(p)); vec4 f = fract(p); f = f*f*(3.-2.*f);
  float r = 0.;
  for(int k=0;k<16;k++){ ivec4 o = ivec4(k&1,(k>>1)&1,(k>>2)&1,(k>>3)&1);
    vec4 w = mix(1.-f, f, vec4(o)); r += w.x*w.y*w.z*w.w*hf(i+o); }
  return r;
}
float loopNoise(vec2 p, float radius, float phase){
  float a = TAU*(t + phase);
  return vnoise4(vec4(p, vec2(cos(a), sin(a))*radius + 40.));
}
`;

export const shaderPass = (fragment: string): ShaderPass => {
  const canvas = document.createElement("canvas");
  canvas.width = W;
  canvas.height = H;
  const gl = canvas.getContext("webgl2", { preserveDrawingBuffer: true, antialias: false, alpha: false });
  if (!gl) throw new Error("WebGL2 no disponible");

  const compile = (type: number, src: string): WebGLShader => {
    const s = gl.createShader(type)!;
    gl.shaderSource(s, src);
    gl.compileShader(s);
    if (!gl.getShaderParameter(s, gl.COMPILE_STATUS)) throw new Error(gl.getShaderInfoLog(s) ?? "shader");
    return s;
  };
  const prog = gl.createProgram()!;
  gl.attachShader(prog, compile(gl.VERTEX_SHADER, VERT));
  gl.attachShader(prog, compile(gl.FRAGMENT_SHADER, PRELUDE + fragment));
  gl.linkProgram(prog);
  if (!gl.getProgramParameter(prog, gl.LINK_STATUS)) throw new Error(gl.getProgramInfoLog(prog) ?? "link");
  gl.useProgram(prog);
  gl.bindBuffer(gl.ARRAY_BUFFER, gl.createBuffer());
  gl.bufferData(gl.ARRAY_BUFFER, new Float32Array([-1, -1, 3, -1, -1, 3]), gl.STATIC_DRAW);
  const loc = gl.getAttribLocation(prog, "a");
  gl.enableVertexAttribArray(loc);
  gl.vertexAttribPointer(loc, 2, gl.FLOAT, false, 0, 0);

  const units = new Map<string, { unit: number; tex: WebGLTexture }>();
  return {
    canvas,
    texture(name, source, { nearest = false, mip = false } = {}) {
      let slot = units.get(name);
      if (!slot) {
        slot = { unit: units.size, tex: gl.createTexture()! };
        units.set(name, slot);
        gl.uniform1i(gl.getUniformLocation(prog, name), slot.unit);
      }
      gl.activeTexture(gl.TEXTURE0 + slot.unit);
      gl.bindTexture(gl.TEXTURE_2D, slot.tex);
      gl.pixelStorei(gl.UNPACK_PREMULTIPLY_ALPHA_WEBGL, true);
      gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGBA, gl.RGBA, gl.UNSIGNED_BYTE, source);
      const min = nearest ? gl.NEAREST : mip ? gl.LINEAR_MIPMAP_LINEAR : gl.LINEAR;
      gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MIN_FILTER, min);
      gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MAG_FILTER, nearest ? gl.NEAREST : gl.LINEAR);
      gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_S, gl.CLAMP_TO_EDGE);
      gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_T, gl.CLAMP_TO_EDGE);
      if (mip) gl.generateMipmap(gl.TEXTURE_2D);
    },
    render(uniforms) {
      gl.viewport(0, 0, W, H);
      for (const [k, v] of Object.entries(uniforms)) {
        const u = gl.getUniformLocation(prog, k);
        if (!u) continue;
        const a = typeof v === "number" ? [v] : v;
        if (a.length === 1) gl.uniform1f(u, a[0]!);
        else if (a.length === 2) gl.uniform2fv(u, a as number[]);
        else if (a.length === 3) gl.uniform3fv(u, a as number[]);
        else gl.uniform4fv(u, a as number[]);
      }
      gl.drawArrays(gl.TRIANGLES, 0, 3);
      gl.finish();
    },
  };
};
