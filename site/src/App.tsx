import { CustomCursor } from "@/components/motion/CustomCursor";
import { FloatingCta } from "@/components/layout/FloatingCta";
import { SiteHeader } from "@/components/layout/SiteHeader";
import { Actualizar } from "@/sections/Actualizar";
import { Footer } from "@/sections/Footer";
import { Hero } from "@/sections/Hero";
import { Instalar } from "@/sections/Instalar";
import { Novedades } from "@/sections/Novedades";

export function App() {
  return (
    <>
      <SiteHeader />
      <main>
        <Hero />
        <Novedades />
        <Actualizar />
        <Instalar />
      </main>
      <Footer />
      <FloatingCta />
      <CustomCursor />
    </>
  );
}
