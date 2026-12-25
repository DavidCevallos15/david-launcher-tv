export const VERSION = "0.9.1";

const REPO = "https://github.com/DavidCevallos15/david-launcher-tv";

export const links = {
  repo: REPO,
  releases: `${REPO}/releases`,
  releaseNotes: `${REPO}/releases/tag/v${VERSION}`,
  installGuide: `${REPO}/blob/main/docs/INSTALLATION.md`,
  tvApk: `${REPO}/releases/latest/download/david-launcher-tv.apk`,
  remoteApk: `${REPO}/releases/latest/download/tv-remote.apk`,
  tvPage: "tv/",
  celPage: "cel/",
  shortTv: "davidcevallos.me/tv",
} as const;

/** Ruta a un archivo de public/ respetando la base relativa de Vite. */
export const asset = (p: string): string => `${import.meta.env.BASE_URL}${p.replace(/^\//, "")}`;
