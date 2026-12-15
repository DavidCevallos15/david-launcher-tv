import { motion, useReducedMotion } from "motion/react";
import { ArrowUpRight, Download, Smartphone } from "lucide-react";
import { Reveal } from "@/components/motion/Reveal";
import { ease } from "@/lib/motion";
import { VERSION, asset, links } from "@/lib/links";

const btn =
  "inline-flex items-center gap-2 whitespace-nowrap rounded-[var(--radius-pill)] px-5 py-3 text-[16px] font-semibold motion-micro transition-transform hover:scale-[1.03] active:scale-[0.98]";

const WORDS = ["DAVID", "LAUNCHER", "TV"] as const;

/** Wordmark gigante: cada palabra sube desde una máscara (clip-path) al entrar en viewport. */
function Wordmark() {
  const reduce = useReducedMotion();
  return (
    // El trigger va en el padre: un hijo con clip-path inset(100%) no cuenta como visible para IntersectionObserver.
    <motion.p
      aria-label="David Launcher TV"
      initial={reduce ? false : "hidden"}
      whileInView="shown"
      viewport={{ once: true, amount: 0.5 }}
      transition={{ staggerChildren: 0.12 }}
      className="flex select-none flex-wrap justify-center gap-x-[0.22em] px-2 text-[17vw] font-bold leading-[0.84] tracking-[-0.06em] sm:flex-nowrap sm:text-[9.4vw]"
    >
      {WORDS.map((w) => (
        <motion.span
          key={w}
          aria-hidden
          variants={{
            hidden: { clipPath: "inset(100% 0 0 0)", y: "0.35em" },
            shown: { clipPath: "inset(0% 0 0 0)", y: "0em", transition: { duration: 1.2, ease: ease.reveal } },
          }}
          className="block bg-linear-to-b from-fg via-fg/70 to-fg/[0.04] bg-clip-text pb-[0.06em] text-transparent"
        >
          {w}
        </motion.span>
      ))}
    </motion.p>
  );
}

export function Footer() {
  return (
    <footer id="cta-final" className="relative overflow-hidden pt-[var(--spacing-section-y)]">
      {/* glow de fondo */}
      <div
        aria-hidden
        className="pointer-events-none absolute left-1/2 top-[30%] -z-10 h-[680px] w-[min(1100px,120vw)] -translate-x-1/2 rounded-full bg-[radial-gradient(closest-side,rgba(61,90,254,.28),transparent)] blur-2xl"
      />

      <div className="mx-auto max-w-[1180px] px-[var(--spacing-section-x)]">
        <Reveal className="text-center">
          <p className="text-[13px] font-semibold uppercase tracking-[0.18em] text-accent-2">Versión {VERSION} · gratis</p>
          <h2 className="mx-auto mt-4 max-w-[900px] text-balance text-[clamp(36px,7vw,96px)] font-semibold leading-[0.95] tracking-[-0.045em]">
            <span className="block">Instálalo en tu TV.</span>
            <span className="block text-fg/35">Sin anuncios. Tuyo.</span>
          </h2>
        </Reveal>

        <Reveal delay={0.1} className="mt-10 flex flex-wrap justify-center gap-3">
          <a className={`${btn} bg-accent text-white shadow-[0_12px_40px_rgba(61,90,254,.45)]`} href={links.tvPage}>
            <Download className="size-4" /> Descargar para el TV
          </a>
          <a className={`${btn} border border-line bg-card/60 backdrop-blur`} href={links.celPage}>
            <Smartphone className="size-4" /> TV Remote (Android)
          </a>
        </Reveal>

        <div className="mx-auto mt-12 grid max-w-[880px] grid-cols-1 gap-4 md:grid-cols-[minmax(0,1.4fr)_minmax(0,1fr)] [&>*]:min-w-0">
          <Reveal delay={0.05} className="flex flex-col justify-center rounded-[var(--radius-card)] border border-line bg-card/70 p-6 backdrop-blur md:p-8">
            <p className="text-[13px] font-semibold uppercase tracking-[0.14em] text-muted">Desde el TV, en Downloader</p>
            <p className="mt-3 font-mono text-[clamp(19px,5.4vw,34px)] font-semibold tracking-tight text-fg [overflow-wrap:anywhere]">{links.shortTv}</p>
            <p className="mt-2 text-[15px] text-muted">Escríbelo tal cual y pulsa Ir. Los pasos completos están más arriba.</p>
          </Reveal>
          <Reveal delay={0.12} className="flex items-center gap-4 rounded-[var(--radius-card)] border border-line bg-card/70 p-5 backdrop-blur sm:gap-5 sm:p-6">
            <img src={asset("assets/qr/cel.svg")} alt="QR para descargar TV Remote en el celular" className="w-[88px] shrink-0 rounded-xl bg-white p-1.5 sm:w-[112px] sm:p-2" width={222} height={222} loading="lazy" />
            <p className="text-[15px] leading-snug text-fg/80">
              <b className="text-fg">Control en el celular.</b> Escanéalo con la cámara de tu Android.
            </p>
          </Reveal>
        </div>
      </div>

      <div className="mb-6 mt-[clamp(64px,10vw,140px)]">
        <Wordmark />
      </div>

      <div className="mx-auto max-w-[1180px] border-t border-line/70 px-[var(--spacing-section-x)] pb-28 pt-8 text-[14px] text-muted">
        <p className="max-w-[760px]">
          Probado en un TCL con Google TV; debería funcionar en cualquier Android TV o Google TV (Sony, Xiaomi, Hisense, TV box). No es compatible con Samsung (Tizen) ni LG (webOS). Desinstalar es como cualquier otra app.
        </p>
        <div className="mt-6 flex flex-col gap-4 sm:flex-row sm:items-center sm:justify-between">
          <nav aria-label="Enlaces" className="flex flex-wrap gap-x-5">
            {[
              [`Notas de la v${VERSION}`, links.releaseNotes],
              ["Guía y solución de problemas", links.installGuide],
              ["Todas las versiones", links.releases],
              ["Código fuente", links.repo],
            ].map(([label, href]) => (
              <a key={href} href={href} className="group inline-flex min-h-11 items-center gap-1 text-fg/80 motion-micro transition-colors hover:text-fg">
                {label}
                <ArrowUpRight className="size-3.5 opacity-50 motion-micro transition-transform group-hover:-translate-y-px group-hover:translate-x-px" />
              </a>
            ))}
          </nav>
          <p>© 2026 David Cevallos · Licencia MIT</p>
        </div>
      </div>
    </footer>
  );
}
