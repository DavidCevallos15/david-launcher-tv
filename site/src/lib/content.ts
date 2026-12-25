export type Feature = {
  id: string;
  title: string;
  chip?: string;
  sub: string;
  points: string[];
};

/** Lo nuevo de la versión publicada (id "nuevo") y lo que ya hacía el launcher. */
export const FEATURES: Feature[] = [
  {
    id: "nuevo",
    title: "Conecta tu celular desde el inicio",
    chip: "Nuevo en la 0.9",
    sub: "Pulsa Conectar celular en el TV, escanea el QR y listo. Funciona con iPhone y Android.",
    points: [
      "Conectar celular está en la fila Sistema del inicio: enciende el control y muestra el QR y el PIN.",
      "El TV te pide los permisos que falten una sola vez, y solo desde esa pantalla.",
      "Si una actualización apaga la accesibilidad del control, el launcher la vuelve a encender (con la depuración por red autorizada).",
      "Desde un celular Android, TV Remote instala David Launcher en el TV por tu Wi-Fi.",
      "La fila Sistema del inicio ya no sale cortada.",
    ],
  },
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
      "Se desvincula con un botón, para usarlo en otro televisor de tu Wi-Fi.",
    ],
  },
  {
    id: "adb",
    title: "Control completo",
    chip: "Opcional",
    sub: "Se activa una vez, al abrir Conectar celular en el TV.",
    points: [
      "Con la depuración por red: flechas, OK, Atrás, Menú y teclado funcionan dentro de cualquier app, incluido YouTube, casi al instante.",
      "Con ella también puedes abrir apps aunque haya otra en pantalla.",
      "Sin depuración, por accesibilidad: Atrás e Inicio en todo el TV, y escribir con ñ y tildes exactas.",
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
      "El control web guarda una copia en tu teléfono: si se borran los datos del launcher, la restauras con un toque.",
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
    chip: "0.5.0",
    sub: "La app del control para celulares Android.",
    points: ["Instala David Launcher en el TV por tu Wi-Fi.", "Modo Air Mouse (beta): mueve el cursor moviendo el celular.", "Accesos directos configurables.", "Envío de fondos al TV desde el celular."],
  },
];
