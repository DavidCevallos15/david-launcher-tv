import { Composition } from "remotion";
import { Hero, HERO_DURATION, HERO_FPS } from "./Hero";
import { Scrub, SCRUB_FRAMES } from "./Scrub";
import { MockPhone, MockTv, MockWallpaper } from "./Mockups";
import { Tutorial, FPS as TUTORIAL_FPS, TOTAL_FRAMES as TUTORIAL_FRAMES } from "./tutorial/Tutorial";

export const Root: React.FC = () => (
  <>
    <Composition id="Hero" component={Hero} durationInFrames={HERO_DURATION} fps={HERO_FPS} width={1920} height={1080} />
    {/* Versión vertical para el hero en celulares */}
    <Composition id="HeroMobile" component={Hero} durationInFrames={HERO_DURATION} fps={HERO_FPS} width={1080} height={1350} defaultProps={{ layout: "mobile" as const }} />
    {/* Secuencias para el hero scrubbeado por scroll (se exportan como frames WebP) */}
    <Composition id="Scrub" component={Scrub} durationInFrames={SCRUB_FRAMES} fps={30} width={1920} height={1080} />
    <Composition id="ScrubMobile" component={Scrub} durationInFrames={SCRUB_FRAMES} fps={30} width={1080} height={2000} defaultProps={{ layout: "mobile" as const }} />
    {/* Mockups estáticos para el bento */}
    <Composition id="MockPhone" component={MockPhone} durationInFrames={1} fps={30} width={760} height={1380} />
    <Composition id="MockTv" component={MockTv} durationInFrames={1} fps={30} width={1280} height={720} />
    {[0, 1, 2, 3].map((i) => (
      <Composition key={i} id={`MockWallpaper${i}`} component={MockWallpaper} durationInFrames={1} fps={30} width={800} height={450} defaultProps={{ index: i }} />
    ))}
    {/* Tutorial simulado de instalación y recorrido (YouTube) */}
    <Composition id="Tutorial" component={Tutorial} durationInFrames={TUTORIAL_FRAMES} fps={TUTORIAL_FPS} width={1920} height={1080} />
  </>
);
