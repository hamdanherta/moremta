import React from 'react';
import { Audio, Sequence, staticFile } from 'remotion';
import {
  Scene1Hook,
  Scene2HeroReveal,
  Scene3DualPlatform,
  Scene4RemoteDesktop,
} from './scenes/ScenesPart1';
import {
  Scene5CameraMic,
  Scene6GpsBatteryLock,
  Scene7Security,
  Scene8Outro,
} from './scenes/ScenesPart2';

export const MoremtaIntro: React.FC = () => {
  return (
    <div style={{ width: 1080, height: 1920, position: 'relative', overflow: 'hidden' }}>
      <Audio src={staticFile('soundtrack.wav')} volume={1} />

      {/* 120 BPM @ 30fps -> 15 frames = 1 beat, 60 frames = 1 bar */}
      <Sequence from={0} durationInFrames={120}>
        <Scene1Hook />
      </Sequence>
      <Sequence from={120} durationInFrames={120}>
        <Scene2HeroReveal />
      </Sequence>
      <Sequence from={240} durationInFrames={150}>
        <Scene3DualPlatform />
      </Sequence>
      <Sequence from={390} durationInFrames={180}>
        <Scene4RemoteDesktop />
      </Sequence>
      <Sequence from={570} durationInFrames={150}>
        <Scene5CameraMic />
      </Sequence>
      <Sequence from={720} durationInFrames={180}>
        <Scene6GpsBatteryLock />
      </Sequence>
      <Sequence from={900} durationInFrames={180}>
        <Scene7Security />
      </Sequence>
      <Sequence from={1080} durationInFrames={240}>
        <Scene8Outro />
      </Sequence>
    </div>
  );
};
