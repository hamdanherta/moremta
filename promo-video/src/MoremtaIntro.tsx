import React from 'react';
import { Audio, Sequence, staticFile } from 'remotion';
import {
  Scene1Hook,
  Scene2PurposeSplit,
  Scene3HeroReveal,
  Scene4FullBleedControl,
  Scene5FeatureWheel,
} from './scenes/ScenesPart1';
import {
  Scene6GpsCenterFlank,
  Scene7DualPlatform,
  Scene8PinSecurity,
  Scene8SecurityOrbit,
  Scene9Outro,
} from './scenes/ScenesPart2';

export const MoremtaIntro: React.FC = () => {
  return (
    <div style={{ width: 1080, height: 1920, position: 'relative', overflow: 'hidden', background: '#FFFFFF' }}>
      <Audio src={staticFile('soundtrack.wav')} volume={1} />

      {/* 128.5714 BPM @ 30fps -> EXACTLY 14 frames = 1 beat, 56 frames = 1 bar */}
      {/* Total: 1694 frames = 56.47s (121 beats) + Energetic Indonesian Female VO */}
      <Sequence from={0} durationInFrames={140}>
        <Scene1Hook />
      </Sequence>
      <Sequence from={140} durationInFrames={140}>
        <Scene2PurposeSplit />
      </Sequence>
      <Sequence from={280} durationInFrames={140}>
        <Scene3HeroReveal />
      </Sequence>
      <Sequence from={420} durationInFrames={168}>
        <Scene4FullBleedControl />
      </Sequence>
      <Sequence from={588} durationInFrames={168}>
        <Scene5FeatureWheel />
      </Sequence>
      <Sequence from={756} durationInFrames={168}>
        <Scene6GpsCenterFlank />
      </Sequence>
      <Sequence from={924} durationInFrames={168}>
        <Scene7DualPlatform />
      </Sequence>
      <Sequence from={1092} durationInFrames={196}>
        <Scene8PinSecurity />
      </Sequence>
      <Sequence from={1288} durationInFrames={196}>
        <Scene8SecurityOrbit />
      </Sequence>
      <Sequence from={1484} durationInFrames={210}>
        <Scene9Outro />
      </Sequence>
    </div>
  );
};
