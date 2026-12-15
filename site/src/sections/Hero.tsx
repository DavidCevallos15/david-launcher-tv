import { motion, useReducedMotion, useScroll, useTransform, type MotionValue } from "motion/react";
import { useCallback, useEffect, useState } from "react";
import { ArrowDown, ArrowRight } from "lucide-react";
import { ScrollSequence } from "@/components/motion/ScrollSequence";
import { dur, ease } from "@/lib/motion";
import { asset, VERSION } from "@/lib/links";

const SETS = {
  desktop: { frames: 120, dir: "desktop" },
  mobile: { frames: 60, dir: "mobile" },
} as const;

const useIsMobile = (): boolean => {
  const query = "(max-width: 859px)";
  const [mobile, setMobile] = useState(() => window.matchMedia(query).matches);
  useEffect(() => {
    const mq = window.matchMedia(query);
    const on = () => setMobile(mq.matches);
    mq.addEventListener("change", on);
    return () => mq.removeEventListener("change", on);
  }, []);
  return mobile;
};

/** Texto que aparece y desaparece en un tramo del scroll. */
function Caption({ progress, range, title, body }: { progress: MotionValue<number>; range: [number, number, number, number]; title: string; body: string }) {
  const opacity = useTransform(progress, range, [0, 1, 1, 0]);
  const y = useTransform(progress, range, [24, 0, 0, -24]);
  return (
    <motion.div style={{ opacity, y }} className="absolute inset-x-0 bottom-[9svh] px-[var(--spacing-section-x)] md:bottom-[12svh] md:left-[max(var(--spacing-section-x),calc((100vw-1180px)/2))] md:right-auto md:max-w-[440px] md:px-0">
      <p className="text-[clamp(24px,3vw,38px)] font-semibold leading-[1.08] tracking-[-0.03em]">{title}</p>
      <p className="mt-2 text-[17px] text-fg/65">{body}</p>
    </motion.div>
  );
}

function HeroCopy({ progress, reduce }: { progress: MotionValue<number>; reduce: boolean }) {
  const opacity = useTransform(progress, [0, 0.2], [1, 0]);
  const y = useTransform(progress, [0, 0.2], [0, -60]);
  const item = (i: number) =>
    reduce
      ? {}
      : {
          initial: { opacity: 0, y: 28, filter: "blur(8px)" },
          animate: { opacity: 1, y: 0, filter: "blur(0px)" },
          transition: { duration: dur.reveal, ease: ease.reveal, delay: 0.15 + i * 0.08 },
        };

  return (
    <motion.div style={reduce ? undefined : { opacity, y }} className="relative z-10 mx-auto flex h-full w-full max-w-[1180px] flex-col justify-end px-[var(--spacing-section-x)] pb-[12svh] md:justify-center md:pb-0">
      <div className="max-w-[560px]">
        <motion.a
          {...item(0)}
          href="#novedades"
          className="inline-flex min-h-11 items-center gap-2.5 rounded-[var(--radius-pill)] border border-line/80 bg-card/60 py-1.5 pl-1.5 pr-3.5 text-[14px] backdrop-blur-md motion-micro transition-colors hover:border-accent-2/60"
        >
          <span className="rounded-[var(--radius-pill)] bg-accent px-2.5 py-0.5 text-[12px] font-bold uppercase tracking-wider">v{VERSION}</span>
          Control desde iPhone, fondos al instante
          <ArrowRight className="size-3.5 opacity-70" />
        </motion.a>
        <motion.p {...item(1)} className="mt-7 text-[15px] font-medium uppercase tracking-[0.18em] text-accent-2">
          David Launcher TV
        </motion.p>
        <h1 className="mt-3 text-[clamp(46px,6.6vw,96px)] font-semibold leading-[0.95] tracking-[-0.045em]">
          <motion.span {...item(2)} className="block">
            Tu TV,
          </motion.span>
          <motion.span {...item(3)} className="block text-fg/35">
            a tu manera.
          </motion.span>
        </h1>
        <motion.p {...item(4)} className="mt-6 max-w-[460px] text-[clamp(17px,1.5vw,20px)] leading-relaxed text-fg/70">
          Una pantalla de inicio limpia para tu Android TV, con un control remoto en tu celular. Sin computador, en unos minutos.
        </motion.p>
        <motion.div {...item(5)} className="mt-8 flex flex-wrap gap-3">
          <a href="#instalar" className="rounded-[var(--radius-pill)] bg-accent px-6 py-3.5 text-[16px] font-semibold text-white shadow-[0_10px_40px_rgba(61,90,254,.45)] motion-micro transition-transform hover:scale-[1.03] active:scale-[0.98]">
            Instalar en el TV
          </a>
          <a href="#novedades" className="rounded-[var(--radius-pill)] border border-line bg-card/50 px-6 py-3.5 text-[16px] font-semibold backdrop-blur-md motion-micro transition-colors hover:border-fg/40">
            Qué hay de nuevo
          </a>
        </motion.div>
      </div>
    </motion.div>
  );
}

export function Hero() {
  const reduce = !!useReducedMotion();
  const mobile = useIsMobile();
  const set = mobile ? SETS.mobile : SETS.desktop;
  const [wrap, setWrap] = useState<HTMLElement | null>(null);
  const { scrollYProgress } = useScroll({ target: wrap ? { current: wrap } : undefined, offset: ["start start", "end end"] });
  const hintOpacity = useTransform(scrollYProgress, [0, 0.04], [1, 0]);
  const src = useCallback((i: number) => asset(`assets/scrub/${set.dir}/${String(i + 1).padStart(3, "0")}.webp`), [set.dir]);

  // Con reduced-motion: una sola pantalla con el estado final, sin scroll largo.
  if (reduce) {
    return (
      <section id="top" className="relative h-svh min-h-[640px] overflow-hidden">
        <img src={asset(`assets/scrub/poster-${set.dir}.webp`)} alt="" className="absolute inset-0 size-full object-cover" />
        <div className="absolute inset-0 bg-[linear-gradient(90deg,rgba(5,7,15,.92)_0%,rgba(5,7,15,.6)_40%,transparent_70%)] max-md:bg-[linear-gradient(180deg,transparent_30%,rgba(5,7,15,.95)_75%)]" />
        <HeroCopy progress={scrollYProgress} reduce />
      </section>
    );
  }

  return (
    <section id="top" ref={setWrap} className="relative h-[300svh] max-md:h-[240svh]">
      <div className="sticky top-0 h-svh overflow-hidden">
        <div className="absolute inset-0 bg-cover bg-center" style={{ backgroundImage: `url(${asset(`assets/scrub/first-${set.dir}.webp`)})` }}>
          <ScrollSequence key={set.dir} progress={scrollYProgress} frames={set.frames} src={src} />
        </div>
        {/* oscurecido para que el texto se lea sobre el canvas */}
        <div className="pointer-events-none absolute inset-0 bg-[linear-gradient(90deg,rgba(5,7,15,.85)_0%,rgba(5,7,15,.35)_35%,transparent_55%)] max-md:bg-[linear-gradient(180deg,transparent_35%,rgba(5,7,15,.9)_78%)]" />
        <div className="pointer-events-none absolute inset-x-0 bottom-0 h-32 bg-linear-to-b from-transparent to-bg" />

        <HeroCopy progress={scrollYProgress} reduce={false} />

        <Caption progress={scrollYProgress} range={[0.24, 0.32, 0.44, 0.52]} title="Se enciende y listo." body="Tu pantalla de inicio: reloj, saludo y tus apps, sin anuncios ni ruido." />
        <Caption progress={scrollYProgress} range={[0.52, 0.6, 0.7, 0.78]} title="Fondos al instante." body="Elige o sube un fondo desde el celular y el TV lo aplica en el momento." />
        <Caption progress={scrollYProgress} range={[0.78, 0.86, 1, 1.01]} title="El control, en tu iPhone." body="Sin App Store: se agrega a la pantalla de inicio desde Safari y se vincula con un PIN." />

        <motion.a
          href="#novedades"
          style={{ opacity: hintOpacity }}
          className="absolute bottom-6 left-1/2 hidden -translate-x-1/2 items-center gap-2 px-4 py-3 text-[13px] uppercase tracking-[0.2em] text-fg/60 md:flex"
        >
          Desliza <ArrowDown className="size-4 animate-hint" />
        </motion.a>
      </div>
    </section>
  );
}
