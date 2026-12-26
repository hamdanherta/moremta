import React from 'react';
import { Composition } from 'remotion';
import { MoremtaIntro } from './MoremtaIntro';

export const RemotionRoot: React.FC = () => {
  return (
    <Composition
      id="MoremtaIntro"
      component={MoremtaIntro}
      durationInFrames={1320}
      fps={30}
      width={1080}
      height={1920}
    />
  );
};
