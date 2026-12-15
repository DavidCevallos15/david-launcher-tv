export type Feature = {
  id: string;
  title: string;
  chip?: string;
  sub: string;
  points: string[];
};

/** Changelog de v0.7.0, tal cual las notas del release. */
export const FEATURES: Feature[] = [
  {
    id: "iphone",
    title: "Control desde iPhone y iPad",
    chip: "Sin App Store · gratis",
    sub: "Un control nuevo para Safari que se instala como app desde Compartir → Agregar a pantalla de inicio.",
    points: [
      "Tema claro, oscuro o automático, a pantalla completa en cualquier iPhone.",
      "Panel táctil: desliza para moverte, mantén el dedo en un borde para avanzar seguido y toca el centro para OK.",
      "El volumen se repite mientras lo mantienes pulsado, y tienes botones de Inicio, Atrás, reproducir/pausa y silencio.",
      "Pestaña Apps: abre cualquier app del TV desde el celular, con buscador.",
      "Pestaña Fondos: sube fotos y videos, y elige, borra o pon en automático tus fondos.",
      "Se vincula una vez con el PIN del TV y se reconecta solo cuando vuelves a la app.",
    ],
  },
  {
    id: "adb",
    title: "Control completo",
    chip: "Opcional",
    sub: "Se activa en el TV.",
    points: [
      "ADB local: flechas, OK, Atrás, Menú y teclado funcionan dentro de cualquier app, incluido YouTube, casi al instante.",
      "Con ADB local también puedes abrir apps aunque haya otra en pantalla.",
      "Accesibilidad: Atrás e Inicio en todo el TV, y escribir con ñ y tildes exactas.",
      "El control te muestra en qué modo estás y qué teclas tienes disponibles.",
    ],
  },
  {
    id: "fondos",
    title: "Fondos",
    sub: "Tus fotos y videos, al instante.",
    points: [
      "El fondo que eliges, desde el celular o desde la pantalla Fondos, se aplica al instante.",
      "Sube fondos escaneando un QR, o desde un USB o tus archivos.",
      "Puedes renombrarlos, borrarlos o volver a los de fábrica.",
    ],
  },
  {
    id: "launcher",
    title: "Launcher",
    sub: "Más fácil de configurar con el control del TV.",
    points: [
      "Guía de primer arranque y ayuda paso a paso para dejarlo como pantalla de inicio.",
      "Editor del dock que se maneja solo con las flechas del control.",
      "Nombre del saludo configurable.",
      "Buscar actualizaciones en Personalizar: instala las versiones nuevas encima, sin perder tus ajustes ni tus fondos.",
    ],
  },
  {
    id: "remote",
    title: "TV Remote para Android",
    chip: "0.4.0",
    sub: "La app del control para celulares Android.",
    points: ["Modo Air Mouse (beta): mueve el cursor moviendo el celular.", "Accesos directos configurables.", "Envío de fondos al TV desde el celular."],
  },
];
