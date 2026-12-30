import { AnimatePresence, motion, useMotionValueEvent, useScroll } from "motion/react";
import { useEffect, useState } from "react";
import { Download } from "lucide-react";
import { dur, ease } from "@/lib/motion";
import { VERSION, links } from "@/lib/links";

/**
 * CTA fijo abajo: aparece al salir del hero y se oculta cuando el CTA final
 * (id="cta-final") está en pantalla, para no duplicar botones.
 */
export function FloatingCta() {
  const { scrollY } = useScroll();
  const [pastHero, setPastHero] = useState(false);
  const [finalVisible, setFinalVisible] = useState(false);

  useMotionValueEvent(scrollY, "change", () => {
    const hero = document.getElementById("top");
    if (hero) setPastHero(hero.getBoundingClientRect().bottom < window.innerHeight * 0.4);
  });

  useEffect(() => {
    const el = document.getElementById("cta-final");
    if (!el) return;
    const io = new IntersectionObserver(([e]) => setFinalVisible(e.isIntersecting), { threshold: 0.1 });
    io.observe(el);
    return () => io.disconnect();
  }, []);

  const show = pastHero && !finalVisible;

  return (
    <AnimatePresence>
      {show && (
        <motion.aside
          initial={{ opacity: 0, y: 24, filter: "blur(6px)" }}
          animate={{ opacity: 1, y: 0, filter: "blur(0px)" }}
          exit={{ opacity: 0, y: 24, filter: "blur(6px)" }}
          transition={{ duration: dur.disclosure, ease: ease.disclosure }}
          className="fixed bottom-5 left-1/2 z-[90] -translate-x-1/2"
        >
          <div className="flex items-center gap-2 rounded-[var(--radius-pill)] border border-line/80 bg-card/80 p-1.5 pl-4 shadow-[0_20px_60px_rgba(0,0,0,.55)] backdrop-blur-xl">
            <span className="hidden text-[14px] text-muted sm:inline">
              Versión <b className="text-fg">{VERSION}</b>
            </span>
            <a
              href={links.tvPage}
              className="flex items-center gap-2 whitespace-nowrap rounded-[var(--radius-pill)] bg-accent px-4 py-2 text-[15px] font-semibold text-white motion-micro transition-transform hover:scale-[1.03] active:scale-[0.98]"
            >
              <Download className="size-4" /> Descargar para el TV
            </a>
          </div>
        </motion.aside>
      )}
    </AnimatePresence>
  );
}
