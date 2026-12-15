import { Reveal } from "@/components/motion/Reveal";
import { SectionHead } from "@/components/SectionHead";
import { FEATURES } from "@/lib/content";

// Provisional: se reemplaza por el bento grid en la siguiente entrega.
export function Novedades() {
  return (
    <section className="mx-auto max-w-[1180px] px-[var(--spacing-section-x)] py-[var(--spacing-section-y)]">
      <SectionHead id="novedades" eyebrow="Versión 0.7.0" title="Qué hay de nuevo." dim="En el TV y en el celular." />
      <div className="grid gap-4 md:grid-cols-2 lg:grid-cols-3">
        {FEATURES.map((f, i) => (
          <Reveal key={f.id} delay={i * 0.08} className={i === 0 ? "lg:col-span-2" : undefined}>
            <article className="h-full rounded-[var(--radius-card)] border border-line bg-linear-to-b from-card-2 to-card p-6">
              <div className="flex items-start justify-between gap-3">
                <h3 className="text-[21px] font-semibold tracking-tight">{f.title}</h3>
                {f.chip && <span className="shrink-0 rounded-full bg-accent/15 px-2.5 py-1 text-[12px] font-semibold text-accent-2">{f.chip}</span>}
              </div>
              <p className="mt-1 text-[15px] text-muted">{f.sub}</p>
              <ul className="mt-4 space-y-2 pl-5 text-[16px] marker:text-accent-2 [list-style:disc]">
                {f.points.map((p) => (
                  <li key={p}>{p}</li>
                ))}
              </ul>
            </article>
          </Reveal>
        ))}
      </div>
    </section>
  );
}
