import { RefreshCw, Download } from "lucide-react";
import { Reveal } from "@/components/motion/Reveal";
import { VERSION, links } from "@/lib/links";

export function Actualizar() {
  const cards = [
    {
      icon: RefreshCw,
      title: "¿Ya tienes el launcher?",
      body: (
        <>
          En el TV ve a <b className="text-fg">Personalizar → Buscar actualizaciones</b> e instala la v{VERSION} encima. Tus ajustes, el dock y tus fondos se conservan.
        </>
      ),
    },
    {
      icon: Download,
      title: "¿Lo instalaste con Downloader?",
      body: (
        <>
          Vuelve a escribir <b className="text-fg">{links.shortTv}</b> en Downloader: siempre descarga la última versión.
        </>
      ),
    },
  ];
  return (
    <section id="actualizar" className="mx-auto max-w-[1180px] scroll-mt-28 px-[var(--spacing-section-x)]">
      <div className="grid grid-cols-1 gap-4 md:grid-cols-2 [&>*]:min-w-0">
        {cards.map(({ icon: Icon, title, body }, i) => (
          <Reveal key={title} delay={i * 0.08}>
            <div className="flex h-full gap-4 rounded-[var(--radius-card)] border border-line bg-card p-6">
              <span className="grid size-11 shrink-0 place-items-center rounded-2xl bg-accent/15 text-accent-2">
                <Icon className="size-5" />
              </span>
              <div>
                <h3 className="text-[19px] font-semibold">{title}</h3>
                <p className="mt-1 text-[16px] text-fg/70">{body}</p>
              </div>
            </div>
          </Reveal>
        ))}
      </div>
    </section>
  );
}
