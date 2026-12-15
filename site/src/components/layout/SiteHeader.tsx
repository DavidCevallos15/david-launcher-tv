import { motion, useMotionValueEvent, useScroll } from "motion/react";
import { useState } from "react";
import { cn } from "@/lib/cn";
import { links } from "@/lib/links";

const GithubIcon = ({ className }: { className?: string }) => (
  <svg viewBox="0 0 24 24" fill="currentColor" aria-hidden className={className}>
    <path d="M12 .5a11.5 11.5 0 0 0-3.64 22.41c.58.1.79-.25.79-.56v-2c-3.2.7-3.88-1.37-3.88-1.37-.52-1.33-1.28-1.69-1.28-1.69-1.05-.72.08-.7.08-.7 1.16.08 1.77 1.19 1.77 1.19 1.03 1.77 2.7 1.26 3.36.96.1-.75.4-1.26.73-1.55-2.55-.29-5.24-1.28-5.24-5.69 0-1.26.45-2.28 1.19-3.09-.12-.29-.52-1.46.11-3.05 0 0 .97-.31 3.17 1.18a11 11 0 0 1 5.77 0c2.2-1.49 3.17-1.18 3.17-1.18.63 1.59.23 2.76.11 3.05.74.81 1.19 1.83 1.19 3.09 0 4.42-2.69 5.39-5.26 5.68.41.36.78 1.06.78 2.14v3.17c0 .31.21.67.8.56A11.5 11.5 0 0 0 12 .5z" />
  </svg>
);

const NAV = [
  { href: "#novedades", label: "Novedades" },
  { href: "#actualizar", label: "Actualizar" },
  { href: "#instalar", label: "Instalar" },
];

/** Header pill flotante: transparente sobre el hero y con fondo blur al hacer scroll. */
export function SiteHeader() {
  const { scrollY } = useScroll();
  const [solid, setSolid] = useState(false);
  useMotionValueEvent(scrollY, "change", (v) => setSolid(v > 40));

  return (
    <header className="pointer-events-none fixed inset-x-0 top-0 z-50 flex justify-center px-3 pt-3 sm:pt-4">
      <motion.nav
        aria-label="Principal"
        initial={false}
        animate={{ y: 0 }}
        className={cn(
          "pointer-events-auto flex items-center gap-1 rounded-[var(--radius-pill)] border p-1.5 motion-interactive transition-[background-color,border-color,box-shadow,backdrop-filter]",
          solid ? "border-line/80 bg-card/70 shadow-[0_10px_40px_rgba(0,0,0,.45)] backdrop-blur-xl" : "border-transparent bg-transparent",
        )}
      >
        <a href="#top" className="flex items-center gap-2 rounded-[var(--radius-pill)] px-3 py-1.5 text-[15px] font-semibold tracking-tight">
          <span className="grid size-7 place-items-center rounded-full bg-accent text-[12px] font-bold">DL</span>
          <span className="hidden sm:inline">David Launcher TV</span>
        </a>
        <span className="mx-1 hidden h-5 w-px bg-line md:block" />
        {NAV.map((n) => (
          <a
            key={n.href}
            href={n.href}
            className="hidden rounded-[var(--radius-pill)] px-3.5 py-1.5 text-[15px] text-fg/75 motion-micro transition-colors hover:bg-white/8 hover:text-fg md:block"
          >
            {n.label}
          </a>
        ))}
        <a
          href={links.repo}
          aria-label="Código fuente en GitHub"
          className="grid size-9 place-items-center rounded-full text-fg/75 motion-micro transition-colors hover:bg-white/8 hover:text-fg"
        >
          <GithubIcon className="size-[18px]" />
        </a>
        <a
          href="#instalar"
          className="rounded-[var(--radius-pill)] bg-fg px-4 py-1.5 text-[15px] font-semibold text-bg motion-micro transition-transform hover:scale-[1.03] active:scale-[0.98]"
        >
          Instalar
        </a>
      </motion.nav>
    </header>
  );
}
