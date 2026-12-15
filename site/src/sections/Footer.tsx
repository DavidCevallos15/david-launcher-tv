import { links } from "@/lib/links";

// Provisional: el CTA final y el wordmark llegan en la siguiente entrega.
export function Footer() {
  return (
    <footer id="cta-final" className="mx-auto max-w-[1180px] px-[var(--spacing-section-x)] pb-16 pt-4 text-[15px] text-muted">
      <p>
        Probado en un TCL con Google TV; debería funcionar en cualquier Android TV o Google TV (Sony, Xiaomi, Hisense, TV box). No es compatible con Samsung (Tizen) ni LG (webOS). Desinstalar es como cualquier otra app.
      </p>
      <p className="mt-3 flex flex-wrap gap-x-4 gap-y-1 [&_a]:text-accent-2 [&_a:hover]:underline">
        <a href={links.releaseNotes}>Notas de la v0.7.0</a>
        <a href={links.installGuide}>Guía detallada y solución de problemas</a>
        <a href={links.releases}>Todas las versiones</a>
        <a href={links.repo}>Código fuente</a>
      </p>
    </footer>
  );
}
