import { Reveal } from "@/components/motion/Reveal";

export function SectionHead({ id, eyebrow, title, dim, body }: { id: string; eyebrow: string; title: string; dim?: string; body?: string }) {
  return (
    <Reveal id={id} className="mb-10 scroll-mt-28 md:mb-14">
      <p className="text-[13px] font-semibold uppercase tracking-[0.18em] text-accent-2">{eyebrow}</p>
      <h2 className="mt-3 text-balance text-[clamp(34px,5vw,64px)] font-semibold leading-[1] tracking-[-0.04em]">
        <span className="block">{title}</span>
        {dim && <span className="block text-fg/35">{dim}</span>}
      </h2>
      {body && <p className="mt-4 max-w-[560px] text-[17px] text-fg/65">{body}</p>}
    </Reveal>
  );
}
