import { Composition } from "remotion";
import { Hero, HERO_DURATION, HERO_FPS } from "./Hero";

export const Root: React.FC = () => (
  <>
    <Composition id="Hero" component={Hero} durationInFrames={HERO_DURATION} fps={HERO_FPS} width={1920} height={1080} />
    {/* Versión vertical para el hero en celulares */}
    <Composition id="HeroMobile" component={Hero} durationInFrames={HERO_DURATION} fps={HERO_FPS} width={1080} height={1350} defaultProps={{ layout: "mobile" as const }} />
  </>
);
