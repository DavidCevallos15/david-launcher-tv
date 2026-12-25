import type { ReactNode } from "react";
import { Reveal } from "@/components/motion/Reveal";
import { SectionHead } from "@/components/SectionHead";
import { asset, links } from "@/lib/links";

const Kbd = ({ children }: { children: ReactNode }) => (
  <kbd className="rounded-md border border-line bg-card-2 px-1.5 py-px font-sans font-bold">{children}</kbd>
);

const Steps = ({ items }: { items: ReactNode[] }) => (
  <ol className="mt-5 space-y-4">
    {items.map((it, i) => (
      <Reveal key={i} delay={i * 0.06} y={14}>
        <li className="flex gap-4">
          <span className="grid size-8 shrink-0 place-items-center rounded-full bg-accent/15 text-[14px] font-bold text-accent-2">{i + 1}</span>
          <div className="pt-0.5 text-[17px] leading-relaxed text-fg/85">{it}</div>
        </li>
      </Reveal>
    ))}
  </ol>
);

const btn = "inline-block rounded-[var(--radius-pill)] px-5 py-3 text-[16px] font-semibold motion-micro transition-transform hover:scale-[1.03] active:scale-[0.98]";

export function Instalar() {
  return (
    <section className="mx-auto max-w-[1180px] px-[var(--spacing-section-x)] py-[var(--spacing-section-y)]">
      <SectionHead id="instalar" eyebrow="Instalación" title="Instálalo en dos pasos." dim="Primero el TV, luego el celular." />

      <div className="grid grid-cols-1 gap-5 lg:grid-cols-[minmax(0,1.35fr)_minmax(0,1fr)] [&>*]:min-w-0">
        <Reveal>
          <section aria-labelledby="paso-tv" className="h-full rounded-[var(--radius-card)] border border-line bg-card p-5 sm:p-6 md:p-8">
            <p className="text-[13px] font-semibold uppercase tracking-[0.14em] text-muted">Paso 1 · En el televisor</p>
            <h3 id="paso-tv" className="mt-2 text-[26px] font-semibold tracking-tight">Instalar en el TV</h3>
            <Steps
              items={[
                <>En el TV abre <b>Google Play</b>, busca <b>Downloader</b> (ícono naranja, de AFTVnews) e instálala.</>,
                <>Abre <b>Downloader</b>. Si pide permiso para archivos, elige <b>Permitir</b>.</>,
                <>
                  En el cuadro de dirección escribe esto y pulsa <Kbd>Ir</Kbd>:
                  <span className="my-2 block rounded-xl border border-dashed border-line bg-card-2 px-3 py-3 font-mono text-[clamp(14px,4.2vw,21px)] font-semibold whitespace-nowrap text-fg sm:px-4">{links.shortTv}</span>
                  <span className="text-[15px] text-muted">Escríbelo tal cual, sin espacios. No hace falta poner https://</span>
                </>,
                <>Cuando termine la descarga pulsa <b>Instalar</b>. Si el TV dice que no puede instalar apps desconocidas, entra a <b>Ajustes</b> desde ese aviso, activa <b>Downloader</b> y vuelve.</>,
                <>Pulsa <b>Abrir</b>. Para que aparezca siempre al encender: pulsa <Kbd>Home</Kbd> en el control y elige <b>David Launcher TV</b> → <b>Siempre</b>.</>,
              ]}
            />
            <p className="mt-5 text-[15px] leading-relaxed text-muted">
              <b className="text-fg">¿Tienes un celular Android?</b> También puedes instalarlo desde ahí: abre <b className="text-fg">TV Remote</b>, toca <b className="text-fg">Instalar David Launcher en el TV</b> y sigue los pasos. El TV necesita la depuración por red activada.
            </p>
            <div className="mt-6 flex flex-wrap gap-3">
              <a className={`${btn} bg-accent text-white`} href={links.tvPage}>Descargar para el TV</a>
              <a className={`${btn} border border-line`} href={links.tvApk}>Enlace directo (.apk)</a>
            </div>
          </section>
        </Reveal>

        <Reveal delay={0.08}>
          <section aria-labelledby="paso-cel" className="h-full rounded-[var(--radius-card)] border border-line bg-card p-5 sm:p-6 md:p-8">
            <p className="text-[13px] font-semibold uppercase tracking-[0.14em] text-muted">Paso 2 · Opcional, en el celular</p>
            <h3 id="paso-cel" className="mt-2 text-[26px] font-semibold tracking-tight">Control remoto en tu celular</h3>
            <p className="mt-3 text-[17px] text-fg/80">Escanea con la cámara del celular (Android 8 o superior):</p>
            <img src={asset("assets/qr/cel.svg")} alt="QR para descargar TV Remote en el celular" className="my-4 w-[min(220px,70%)] rounded-2xl bg-white p-2.5" width={222} height={222} />
            <Steps
              items={[
                <>Abre el enlace y descarga <b>TV Remote</b>. Si el celular lo pide, permite instalar desde el navegador.</>,
                <>Abre la app con el celular en el <b>mismo WiFi</b> que el TV y elige tu TV.</>,
                <>Escribe el <b>código de 6 caracteres</b> que aparece en el televisor. Solo se hace una vez.</>,
              ]}
            />
            <a className={`${btn} mt-6 bg-accent text-white`} href={links.celPage}>Descargar TV Remote (Android)</a>
            <p className="mt-5 text-[15px] leading-relaxed text-muted">
              <b className="text-fg">¿Usas iPhone o iPad?</b> No necesitas App Store: en el inicio del TV pulsa <b className="text-fg">Conectar celular</b> y escanea el QR con la cámara; ábrelo en Safari y elige <b className="text-fg">Compartir → Agregar a pantalla de inicio</b>. Te vinculas una vez con el PIN del TV y desde ahí se reconecta solo.
            </p>
          </section>
        </Reveal>
      </div>

      <Reveal>
        <div className="mt-5 flex flex-col gap-4 rounded-[var(--radius-card)] border-l-4 border-ok bg-[#0f1d17] p-5 sm:flex-row sm:items-center">
          <img src={asset("assets/qr/pasos.svg")} alt="QR para abrir estas instrucciones en el celular" className="w-[130px] rounded-xl bg-white p-2" width={222} height={222} />
          <p className="text-[16px] text-fg/85">¿Estás leyendo esto en el TV? Escanea este código con tu celular para tener los pasos a mano.</p>
        </div>
      </Reveal>
    </section>
  );
}
