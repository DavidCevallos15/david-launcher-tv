import type { CSSProperties, ReactNode } from "react";
import { ArrowUpRight } from "lucide-react";
import { Reveal } from "@/components/motion/Reveal";
import { SectionHead } from "@/components/SectionHead";
import { cn } from "@/lib/cn";
import { FEATURES, LIVE_WALLPAPERS, type Feature } from "@/lib/content";
import { VERSION, asset, links } from "@/lib/links";

const byId = (id: string): Feature => {
  const f = FEATURES.find((x) => x.id === id);
  if (!f) throw new Error(`feature ${id}`);
  return f;
};

function Tile({ className, delay, children }: { className?: string; delay: number; children: ReactNode }) {
  return (
    <Reveal delay={delay} className={cn("h-full", className)}>
      <article className="group relative flex h-full flex-col overflow-hidden rounded-[var(--radius-card)] border border-line bg-linear-to-b from-card-2 to-card motion-interactive transition-[border-color,transform] hover:-translate-y-0.5 hover:border-accent-2/35">
        {children}
      </article>
    </Reveal>
  );
}

function Copy({ f, size = "md", className }: { f: Feature; size?: "md" | "lg"; className?: string }) {
  return (
    <div className={cn("relative p-6 md:p-7", className)}>
      {f.chip && <span className="mb-3 inline-block rounded-full bg-accent/15 px-2.5 py-1 text-[12px] font-semibold text-accent-2">{f.chip}</span>}
      <h3 className={cn("font-semibold tracking-[-0.03em]", size === "lg" ? "text-[clamp(28px,3vw,40px)] leading-[1.05]" : "text-[22px] leading-tight")}>{f.title}</h3>
      <p className="mt-2 text-[15px] text-muted">{f.sub}</p>
      <ul className={cn("mt-4 space-y-2 text-fg/80", size === "lg" ? "text-[16px]" : "text-[15px]")}>
        {f.points.map((p) => (
          <li key={p} className="flex gap-2.5">
            <span className="mt-[9px] size-1.5 shrink-0 rounded-full bg-accent-2" />
            <span>{p}</span>
          </li>
        ))}
      </ul>
    </div>
  );
}

/** D-pad que se ilumina tecla por tecla (CSS puro). */
function Dpad() {
  const key = (label: string, cls: string, i: number) => (
    <span
      className={cn("absolute grid size-12 place-items-center rounded-2xl border border-line text-[18px] font-semibold animate-key", cls)}
      style={{ animationDelay: `${i * 0.64}s` } as CSSProperties}
    >
      {label}
    </span>
  );
  return (
    <div aria-hidden className="relative mx-auto mt-6 size-[164px] rounded-full border border-line bg-bg/60">
      {key("↑", "left-1/2 top-2 -translate-x-1/2", 0)}
      {key("→", "right-2 top-1/2 -translate-y-1/2", 1)}
      {key("↓", "bottom-2 left-1/2 -translate-x-1/2", 2)}
      {key("←", "left-2 top-1/2 -translate-y-1/2", 3)}
      {key("OK", "left-1/2 top-1/2 -translate-x-1/2 -translate-y-1/2 rounded-full text-[14px]", 4)}
    </div>
  );
}

/** Los 4 fondos de fábrica en fundido continuo. */
function WallCycle() {
  return (
    <div aria-hidden className="relative mx-6 mt-6 aspect-video overflow-hidden rounded-2xl border border-line md:mx-7">
      {[0, 1, 2, 3].map((i) => (
        <img
          key={i}
          src={asset(`assets/bento/wall-${i}.webp`)}
          alt=""
          loading="lazy"
          className="absolute inset-0 size-full object-cover opacity-0 animate-wall"
          style={{ animationDelay: `${i * 3}s` }}
        />
      ))}
      <span className="absolute left-3 top-3 flex items-center gap-1.5 rounded-full bg-bg/70 px-2.5 py-1 text-[12px] backdrop-blur">
        <span className="size-1.5 rounded-full bg-ok" /> Fondo aplicado
      </span>
    </div>
  );
}

/** Los fondos animados de la app, con su nombre. */
function LiveGallery() {
  return (
    <ul className="grid grid-cols-2 gap-3 px-6 pb-6 md:grid-cols-3 md:px-7 md:pb-7">
      {LIVE_WALLPAPERS.map(({ id, name, hint }) => (
        <li key={id}>
          <img src={asset(`assets/bento/live-${id}.webp`)} alt="" loading="lazy" width={640} height={360} className="block aspect-video w-full rounded-2xl border border-line object-cover" />
          <p className="mt-2 text-[15px] font-semibold leading-tight">{name}</p>
          {hint && <p className="mt-0.5 text-[14px] text-muted">{hint}</p>}
        </li>
      ))}
    </ul>
  );
}

/** Cursor de Air Mouse recorriendo una pantalla. */
function AirMouse() {
  return (
    <div aria-hidden className="relative mx-6 mt-6 h-[130px] overflow-hidden rounded-2xl border border-line bg-[radial-gradient(120%_120%_at_30%_20%,#1b2550,#0a0e1d)] md:mx-7">
      <div className="absolute inset-x-6 bottom-5 flex gap-2.5">
        {[0, 1, 2, 3, 4].map((i) => (
          <span key={i} className="h-10 flex-1 rounded-xl border border-white/10 bg-white/5" />
        ))}
      </div>
      <span className="absolute left-8 top-6 animate-airmouse">
        <svg width="22" height="22" viewBox="0 0 24 24" className="drop-shadow-[0_0_12px_rgba(143,168,255,.9)]">
          <path d="M4 3l15 8-6.5 1.6L10 19z" fill="#fff" stroke="#0a0e1d" strokeWidth="1.2" strokeLinejoin="round" />
        </svg>
      </span>
    </div>
  );
}

export function Novedades() {
  return (
    <section className="mx-auto max-w-[1180px] px-[var(--spacing-section-x)] py-[var(--spacing-section-y)]">
      <SectionHead id="novedades" eyebrow={`Versión ${VERSION}`} title="Qué hay de nuevo." dim="En el TV y en el celular." />

      <div className="grid grid-cols-1 gap-4 md:grid-cols-2 lg:grid-cols-3 [&>*]:min-w-0">
        {/* Lo nuevo de esta versión */}
        <Tile delay={0} className="md:col-span-2 lg:col-span-3">
          <Copy f={byId("animados")} size="lg" className="md:[&_ul]:grid md:[&_ul]:grid-cols-2 md:[&_ul]:gap-x-10" />
          <LiveGallery />
        </Tile>
        <Tile delay={0} className="md:col-span-2 lg:col-span-3">
          <Copy f={byId("nuevo")} size="lg" className="md:[&_ul]:grid md:[&_ul]:grid-cols-2 md:[&_ul]:gap-x-10" />
        </Tile>

        {/* Control desde iPhone */}
        <Tile delay={0} className="md:col-span-2 lg:row-span-2">
          <div className="pointer-events-none absolute -right-24 -top-24 size-80 rounded-full bg-accent/25 blur-3xl" />
          <div className="relative flex h-full flex-col sm:block">
            <Copy f={byId("iphone")} size="lg" className="sm:max-w-[58%] lg:pt-9" />
            <div className="relative flex justify-center px-6 pb-2 sm:absolute sm:inset-y-0 sm:-right-6 sm:w-[50%] sm:items-center sm:px-0 sm:pb-0">
              <img
                src={asset("assets/bento/phone.webp")}
                alt="El control de David Launcher TV abierto en un iPhone"
                loading="lazy"
                width={600}
                height={1090}
                className="w-[min(280px,78%)] animate-float drop-shadow-[0_30px_60px_rgba(0,0,0,.5)] sm:w-full sm:max-w-[420px]"
              />
            </div>
          </div>
        </Tile>

        {/* Launcher */}
        <Tile delay={0.08}>
          <div className="relative mx-6 mt-6 overflow-hidden rounded-2xl border-[6px] border-[#151925] shadow-[0_20px_50px_rgba(0,0,0,.5)] md:mx-7">
            <img src={asset("assets/bento/tv.webp")} alt="Pantalla de inicio de David Launcher TV" loading="lazy" width={1280} height={720} className="block w-full" />
          </div>
          <Copy f={byId("launcher")} />
        </Tile>

        {/* ADB */}
        <Tile delay={0.16}>
          <Dpad />
          <Copy f={byId("adb")} />
        </Tile>

        {/* Fondos */}
        <Tile delay={0.24}>
          <WallCycle />
          <Copy f={byId("fondos")} />
        </Tile>

        {/* TV Remote Android */}
        <Tile delay={0.08}>
          <AirMouse />
          <Copy f={byId("remote")} />
        </Tile>

        {/* Código abierto */}
        <Tile delay={0.16} className="md:col-span-2 lg:col-span-1">
          <div className="flex h-full flex-col justify-between gap-8 bg-[radial-gradient(90%_120%_at_100%_0%,rgba(61,90,254,.28),transparent_60%)] p-6 md:p-7">
            <div>
              <p className="text-[13px] font-semibold uppercase tracking-[0.18em] text-accent-2">Gratis · código abierto</p>
              <p className="mt-3 text-[clamp(26px,2.6vw,34px)] font-semibold leading-[1.08] tracking-[-0.03em]">
                Sin anuncios ni recomendaciones.
                <span className="block text-fg/35">Licencia MIT, código abierto.</span>
              </p>
            </div>
            <div className="flex flex-wrap gap-3">
              <a href={links.releaseNotes} className="inline-flex items-center gap-1.5 rounded-[var(--radius-pill)] bg-fg px-4 py-2.5 text-[15px] font-semibold text-bg motion-micro transition-transform hover:scale-[1.03]">
                Notas de la v{VERSION} <ArrowUpRight className="size-4" />
              </a>
              <a href={links.repo} className="inline-flex items-center gap-1.5 rounded-[var(--radius-pill)] border border-line px-4 py-2.5 text-[15px] font-semibold motion-micro transition-colors hover:border-fg/40">
                Código fuente <ArrowUpRight className="size-4" />
              </a>
            </div>
          </div>
        </Tile>
      </div>
      <p className="mt-5 text-[13px] text-muted/80">Las imágenes de esta página son ilustraciones de la interfaz generadas en código, no capturas de pantalla.</p>
    </section>
  );
}
